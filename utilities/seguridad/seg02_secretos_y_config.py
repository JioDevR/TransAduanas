#!/usr/bin/env python3
"""SEG-02: Auditoría estática de secretos y configuraciones inseguras (offline).

Escanea configuraciones del backend, docker-compose, frontends, archivos
rastreados en Git e historial de commits en busca de secretos expuestos y
parámetros de riesgo. Ejecuta opcionalmente gitleaks o trufflehog si están
disponibles en el sistema.
"""

from __future__ import annotations

import os
import re
import shutil
import subprocess
import sys
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import PROJECT_ROOT, REPORTS_DIR, print_result, print_section, save_report  # noqa: E402

EXCLUDED_DIRS = {
    ".git",
    "node_modules",
    "target",
    "build",
    "dist",
    "dist-ssr",
    "__pycache__",
    ".mvn",
    "uploads",
    "logs",
}

BINARY_EXTENSIONS = {
    ".png",
    ".jpg",
    ".jpeg",
    ".gif",
    ".ico",
    ".woff",
    ".woff2",
    ".ttf",
    ".eot",
    ".pdf",
    ".jar",
    ".war",
    ".zip",
    ".tar",
    ".gz",
    ".svg",
    ".mp4",
    ".webp",
    ".jrxml",
    ".jasper",
}

CONFIG_PATTERNS: list[tuple[str, str, re.Pattern[str], str]] = [
    (
        "CFG-JWT-FALLBACK",
        "HIGH",
        re.compile(r"jwt\.secret\s*=\s*\$\{[^:}]+:[^}]+\}", re.IGNORECASE),
        "Fallback hardcodeado en jwt.secret; si falta JWT_SECRET en entorno usa clave predecible",
    ),
    (
        "CFG-JWT-HARDCODED",
        "CRITICAL",
        re.compile(r"^\s*jwt\.secret\s*=\s*(?!\$\{)[^\s#]{8,}", re.IGNORECASE | re.MULTILINE),
        "jwt.secret definido directamente sin variable de entorno",
    ),
    (
        "CFG-MYSQL-PK-RETRIEVAL",
        "MEDIUM",
        re.compile(r"allowPublicKeyRetrieval\s*=\s*true", re.IGNORECASE),
        "allowPublicKeyRetrieval=true habilitado en cadena JDBC MySQL",
    ),
    (
        "CFG-MYSQL-NO-SSL",
        "MEDIUM",
        re.compile(r"useSSL\s*=\s*false", re.IGNORECASE),
        "useSSL=false desactiva cifrado TLS hacia MySQL",
    ),
    (
        "CFG-JPA-DDL-UPDATE",
        "MEDIUM",
        re.compile(r"ddl-auto\s*=\s*(?:\$\{[^:}]+:)?update\}?", re.IGNORECASE),
        "Hibernate ddl-auto=update activo o como fallback (riesgo de alteración automática de esquema)",
    ),
    (
        "CFG-JPA-SHOW-SQL",
        "LOW",
        re.compile(r"show-sql\s*=\s*(?:\$\{[^:}]+:)?true\}?|JPA_SHOW_SQL\s*:\s*[\"']?true", re.IGNORECASE),
        "show-sql=true activo o como fallback (exposición de consultas SQL en logs)",
    ),
]

SECRET_PATTERNS: list[tuple[str, str, re.Pattern[str], str]] = [
    (
        "SEC-PRIVATE-KEY",
        "CRITICAL",
        re.compile(r"-----BEGIN (?:RSA |EC |DSA |OPENSSH |PGP )?PRIVATE KEY-----"),
        "Posible clave privada PEM expuesta",
    ),
    (
        "SEC-AWS-ACCESS-KEY",
        "CRITICAL",
        re.compile(r"\b(?:AKIA|ASIA)[0-9A-Z]{16}\b"),
        "Posible AWS Access Key ID expuesto",
    ),
    (
        "SEC-GITHUB-TOKEN",
        "CRITICAL",
        re.compile(r"\b(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{36,}\b"),
        "Posible token de GitHub expuesto",
    ),
    (
        "SEC-API-TOKEN",
        "HIGH",
        re.compile(r"\b(?:sk_live_|pk_live_|AIza[0-9A-Za-z\-_]{35}|xox[baprs]-[0-9A-Za-z-]{10,})\b"),
        "Posible API key / token de servicio externo expuesto",
    ),
    (
        "SEC-HARDCODED-PASSWORD",
        "HIGH",
        re.compile(
            r"(?i)(?:db_password|mysql_root_password|mysql_password|jwt_secret|grafana_admin_password|password)\s*[:=]\s*[\"']?(?!\$\{|\{\{|\s*$|<|change_?me|tu_password|example|placeholder)([A-Za-z0-9!@#$%^&*._-]{6,})[\"']?"
        ),
        "Posible contraseña o secreto hardcodeado",
    ),
]


def _mask_secret(snippet: str) -> str:
    """Enmascara fragmentos sensibles para evitar filtrar secretos en el reporte."""
    clean = snippet.strip()
    if len(clean) <= 10:
        return clean[:2] + "***"
    return f"{clean[:4]}***{clean[-3:]}"


def _is_excluded_secret_path(rel_path: str) -> bool:
    """Indica si un archivo corresponde a semillas, plantillas de ejemplo o fixtures de prueba."""
    lower = rel_path.lower()
    name = Path(rel_path).name.lower()
    if lower.startswith("utilities/seguridad/"):
        return True
    if name == "seed.sql" or lower.endswith("db/seed.sql"):
        return True
    if ".example" in name or name.endswith(".sample") or name.endswith(".template"):
        return True
    if "/src/test/" in lower or "/__tests__/" in lower or ".test." in name or ".spec." in name:
        return True
    if name in {"casos-docente.json", "package-lock.json"}:
        return True
    return False


def _read_text_safe(path: Path) -> str | None:
    """Lee un archivo de texto ignorando binarios o archivos demasiado grandes."""
    if path.suffix.lower() in BINARY_EXTENSIONS:
        return None
    try:
        if path.stat().st_size > 2 * 1024 * 1024:
            return None
        return path.read_text(encoding="utf-8", errors="ignore")
    except OSError:
        return None


def _run_cmd(cmd: list[str], timeout: int = 30) -> tuple[int, str, str]:
    """Ejecuta un subproceso de forma segura capturando stdout y stderr."""
    try:
        proc = subprocess.run(
            cmd,
            cwd=str(PROJECT_ROOT),
            capture_output=True,
            text=True,
            timeout=timeout,
            check=False,
        )
        return proc.returncode, proc.stdout, proc.stderr
    except (OSError, subprocess.TimeoutExpired) as exc:
        return 1, "", str(exc)


def scan_configurations() -> list[dict[str, Any]]:
    """Audita archivos de configuración backend, docker-compose y frontends."""
    findings: list[dict[str, Any]] = []
    targets: list[Path] = []

    resources_dir = PROJECT_ROOT / "backend-sga" / "src" / "main" / "resources"
    if resources_dir.exists():
        targets.extend(sorted(p for p in resources_dir.rglob("*") if p.is_file()))

    for compose_name in ("docker-compose.yml", "docker-compose.monitoreo.yml"):
        compose_path = PROJECT_ROOT / compose_name
        if compose_path.is_file():
            targets.append(compose_path)

    for app_dir in sorted(PROJECT_ROOT.glob("app-*")):
        if not app_dir.is_dir():
            continue
        for root, dirs, files in os.walk(app_dir):
            dirs[:] = [d for d in dirs if d not in EXCLUDED_DIRS]
            for fname in files:
                if fname.endswith((".env", ".js", ".ts", ".jsx", ".tsx", ".json", ".conf", ".yml", ".yaml")):
                    targets.append(Path(root) / fname)

    for file_path in targets:
        content = _read_text_safe(file_path)
        if not content:
            continue
        rel = str(file_path.relative_to(PROJECT_ROOT))
        for line_num, line in enumerate(content.splitlines(), start=1):
            stripped = line.strip()
            if not stripped or stripped.startswith("#"):
                continue
            for rule_id, severity, pattern, description in CONFIG_PATTERNS:
                if pattern.search(line):
                    findings.append(
                        {
                            "rule_id": rule_id,
                            "severity": severity,
                            "file": rel,
                            "line": line_num,
                            "description": description,
                            "snippet": stripped[:140],
                        }
                    )
    return findings


def _collect_tracked_files() -> tuple[list[Path], str]:
    """Obtiene archivos rastreados por git o hace recorrido filtrado del workspace."""
    git_bin = shutil.which("git")
    if git_bin and (PROJECT_ROOT / ".git").exists():
        rc, out, _ = _run_cmd([git_bin, "ls-files"])
        if rc == 0 and out.strip():
            files = [PROJECT_ROOT / line for line in out.splitlines() if line.strip()]
            return [f for f in files if f.is_file()], "git ls-files"

    collected: list[Path] = []
    for root, dirs, files in os.walk(PROJECT_ROOT):
        dirs[:] = [d for d in dirs if d not in EXCLUDED_DIRS]
        for fname in files:
            collected.append(Path(root) / fname)
    return collected, "filesystem-walk"


def scan_tracked_secrets() -> tuple[list[dict[str, Any]], str, int]:
    """Busca patrones de claves privadas, tokens y contraseñas hardcodeadas."""
    files, source_mode = _collect_tracked_files()
    findings: list[dict[str, Any]] = []
    scanned_count = 0

    for file_path in files:
        try:
            rel = str(file_path.relative_to(PROJECT_ROOT))
        except ValueError:
            continue

        # Detectar archivos sensibles que no deberían estar rastreados en Git
        fname = file_path.name
        if source_mode == "git ls-files" and (
            (fname == ".env" or (fname.startswith(".env.") and not fname.endswith(".example")))
            or (fname == "application-local.properties")
        ):
            findings.append(
                {
                    "rule_id": "SEC-TRACKED-ENV",
                    "severity": "CRITICAL",
                    "file": rel,
                    "line": 1,
                    "description": "Archivo de entorno o credenciales locales rastreado en Git",
                    "match_masked": fname,
                }
            )

        if _is_excluded_secret_path(rel):
            continue

        content = _read_text_safe(file_path)
        if not content:
            continue
        scanned_count += 1

        for line_num, line in enumerate(content.splitlines(), start=1):
            for rule_id, severity, pattern, description in SECRET_PATTERNS:
                match = pattern.search(line)
                if not match:
                    continue
                if rule_id == "SEC-HARDCODED-PASSWORD":
                    # Evitar falsos positivos en comparaciones o validaciones de código fuente
                    lower_line = line.lower()
                    if any(
                        kw in lower_line
                        for kw in (
                            "placeholder",
                            "label",
                            "message",
                            "required",
                            "minlength",
                            "getpassword",
                            "setpassword",
                            "encoder",
                            "dto",
                            "schema",
                            "regex",
                        )
                    ):
                        continue
                matched_text = match.group(1) if match.lastindex else match.group(0)
                findings.append(
                    {
                        "rule_id": rule_id,
                        "severity": severity,
                        "file": rel,
                        "line": line_num,
                        "description": description,
                        "match_masked": _mask_secret(matched_text),
                    }
                )
    return findings, source_mode, scanned_count


def scan_git_history() -> dict[str, Any]:
    """Inspecciona el historial de commits de Git en busca de secretos históricos."""
    git_bin = shutil.which("git")
    if not git_bin or not (PROJECT_ROOT / ".git").exists():
        return {"status": "SKIP", "detail": "Git no disponible o repositorio sin .git", "findings": []}

    history_patterns = [
        ("GIT-PRIVATE-KEY", r"-----BEGIN (?:RSA |EC |DSA |OPENSSH )?PRIVATE KEY-----"),
        ("GIT-AWS-KEY", r"(?:AKIA|ASIA)[0-9A-Z]{16}"),
        ("GIT-GITHUB-TOKEN", r"gh[pousr]_[A-Za-z0-9]{36,}"),
    ]
    findings: list[dict[str, str]] = []

    for rule_id, regex in history_patterns:
        rc, out, _ = _run_cmd(
            [git_bin, "log", "--all", "-n", "200", "-G", regex, "--oneline"],
            timeout=30,
        )
        if rc == 0 and out.strip():
            for line in out.splitlines()[:10]:
                findings.append({"rule_id": rule_id, "commit": line.strip()})

    # Verificar si archivos .env fueron commiteados alguna vez
    rc_env, out_env, _ = _run_cmd(
        [git_bin, "log", "--all", "--oneline", "--", ".env", "backend-sga/application-local.properties"],
        timeout=20,
    )
    if rc_env == 0 and out_env.strip():
        for line in out_env.splitlines()[:10]:
            findings.append({"rule_id": "GIT-SENSITIVE-FILE-HISTORY", "commit": line.strip()})

    status = "WARN" if findings else "PASS"
    detail = (
        f"{len(findings)} coincidencia(s) en historial Git"
        if findings
        else "Sin claves privadas, tokens ni .env detectados en los últimos 200 commits"
    )
    return {"status": status, "detail": detail, "findings": findings}


def run_optional_scanners() -> dict[str, Any]:
    """Ejecuta gitleaks y trufflehog si se encuentran instalados."""
    results: dict[str, Any] = {}

    gitleaks_bin = shutil.which("gitleaks")
    if gitleaks_bin:
        out_path = REPORTS_DIR / "seg02_gitleaks.json"
        REPORTS_DIR.mkdir(parents=True, exist_ok=True)
        rc, _, err = _run_cmd(
            [
                gitleaks_bin,
                "detect",
                "--source",
                str(PROJECT_ROOT),
                "--report-format",
                "json",
                "--report-path",
                str(out_path),
                "--no-banner",
            ],
            timeout=90,
        )
        results["gitleaks"] = {
            "installed": True,
            "exit_code": rc,
            "status": "PASS" if rc == 0 else "WARN",
            "report": str(out_path),
            "detail": "Sin filtraciones detectadas" if rc == 0 else (err.strip()[:200] or "Hallazgos detectados"),
        }
    else:
        results["gitleaks"] = {
            "installed": False,
            "status": "SKIP",
            "detail": "gitleaks no instalado en PATH",
        }

    trufflehog_bin = shutil.which("trufflehog")
    if trufflehog_bin:
        rc, out, err = _run_cmd(
            [trufflehog_bin, "filesystem", str(PROJECT_ROOT), "--json", "--no-update"],
            timeout=90,
        )
        lines = [ln for ln in out.splitlines() if ln.strip()]
        results["trufflehog"] = {
            "installed": True,
            "exit_code": rc,
            "status": "WARN" if lines else "PASS",
            "findings_count": len(lines),
            "detail": f"{len(lines)} hallazgo(s) reportado(s)" if lines else (err.strip()[:200] or "Sin hallazgos"),
        }
    else:
        results["trufflehog"] = {
            "installed": False,
            "status": "SKIP",
            "detail": "trufflehog no instalado en PATH",
        }

    return results


def main() -> int:
    """Punto de entrada principal de SEG-02."""
    print_section("SEG-02: Auditoría Estática de Secretos y Configuración")

    config_findings = scan_configurations()
    if config_findings:
        for item in config_findings:
            level = "FAIL" if item["severity"] == "CRITICAL" else "WARN"
            print_result(
                item["rule_id"],
                level,
                f"{item['file']}:{item['line']} -> {item['description']}",
            )
    else:
        print_result("SEG02-CONFIG", "PASS", "Sin configuraciones inseguras detectadas")

    secret_findings, source_mode, scanned_files = scan_tracked_secrets()
    if secret_findings:
        for item in secret_findings:
            level = "FAIL" if item["severity"] == "CRITICAL" else "WARN"
            print_result(
                item["rule_id"],
                level,
                f"{item['file']}:{item['line']} ({item['match_masked']}) -> {item['description']}",
            )
    else:
        print_result(
            "SEG02-SECRETS",
            "PASS",
            f"Sin secretos expuestos en {scanned_files} archivos analizados ({source_mode})",
        )

    git_history = scan_git_history()
    print_result("SEG02-GIT-HIST", git_history["status"], git_history["detail"])

    optional_tools = run_optional_scanners()
    for tool_name, info in optional_tools.items():
        print_result(f"SEG02-{tool_name.upper()}", info["status"], info["detail"])

    report_data = {
        "test_suite": "SEG-02",
        "project_root": str(PROJECT_ROOT),
        "summary": {
            "config_findings_count": len(config_findings),
            "secret_findings_count": len(secret_findings),
            "git_history_findings_count": len(git_history["findings"]),
            "scanned_files": scanned_files,
            "scan_source": source_mode,
        },
        "config_findings": config_findings,
        "secret_findings": secret_findings,
        "git_history": git_history,
        "optional_scanners": optional_tools,
    }

    report_path = save_report("seg02_secretos_y_config.json", report_data)
    print(f"\nReporte guardado en: {report_path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
