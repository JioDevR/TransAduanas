#!/usr/bin/env python3
"""Prueba de seguridad SEG-12: Auditoría Estática de Seguridad para CI/CD (Gate Offline).

Analiza archivos de configuración, infraestructura, pipelines y código fuente
sin requerir Docker ni servicios levantados:
- Nginx (app-sga, app-b2b, app-landing): cabeceras de seguridad y server_tokens.
- Backend Spring Boot (SecurityConfig, CorsConfig, application.properties).
- Pipeline CI/CD (.github/workflows/docker-publish.yml): controles SCA/secretos/contenedores.
- Orquestación Docker (docker-compose.yml): exposición de puertos 3306/8085 y TLS DB.
- Frontends (package.json y authStore.js): almacenamiento de JWT en localStorage y scripts.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    PROJECT_ROOT,
    print_result,
    print_section,
    save_report,
)

SEVERITY_TO_STATUS = {
    "ALTA": "FAIL",
    "MEDIA": "WARN",
    "BAJA": "WARN",
    "INFO": "PASS",
}


def _read_text(rel_path: str, root: Path) -> str | None:
    target = root / rel_path
    if not target.is_file():
        return None
    return target.read_text(encoding="utf-8", errors="replace")


def _add_finding(
    findings: list[dict[str, Any]],
    finding_id: str,
    severidad: str,
    categoria: str,
    archivo: str,
    detalle: str,
    recomendacion: str,
) -> None:
    sev = severidad.upper()
    status = SEVERITY_TO_STATUS.get(sev, "WARN")
    print_result(f"{finding_id} [{sev}]", status, f"{archivo}: {detalle}")
    findings.append(
        {
            "id": finding_id,
            "severidad": sev,
            "estado": status,
            "categoria": categoria,
            "archivo": archivo,
            "detalle": detalle,
            "recomendacion": recomendacion,
        }
    )


def _audit_nginx(root: Path, findings: list[dict[str, Any]]) -> None:
    print_section("SEG-12.1: Revisión Estática de Nginx (Frontends)")
    nginx_files = [
        "app-sga/nginx.conf",
        "app-b2b/nginx.conf",
        "app-landing/nginx.conf",
    ]
    required_headers = [
        ("X-Content-Type-Options", "MEDIA", "Falta cabecera X-Content-Type-Options: nosniff."),
        ("X-Frame-Options", "MEDIA", "Falta cabecera X-Frame-Options (riesgo Clickjacking)."),
        ("Content-Security-Policy", "MEDIA", "Falta cabecera Content-Security-Policy (mitigación XSS)."),
    ]

    for rel_path in nginx_files:
        content = _read_text(rel_path, root)
        tag = rel_path.split("/")[0].upper().replace("-", "_")
        if content is None:
            _add_finding(
                findings,
                f"NGINX-{tag}-MISSING",
                "INFO",
                "INFRAESTRUCTURA",
                rel_path,
                "Archivo no encontrado en el repositorio.",
                "Verificar ubicación de configuración Nginx.",
            )
            continue

        lower = content.lower()
        for header_name, sev, msg in required_headers:
            if header_name.lower() not in lower:
                _add_finding(
                    findings,
                    f"NGINX-{tag}-{header_name.upper().replace('-', '_')}",
                    sev,
                    "HEADERS_HTTP",
                    rel_path,
                    msg,
                    f"Agregar `add_header {header_name} ... always;` en el bloque server.",
                )
            else:
                _add_finding(
                    findings,
                    f"NGINX-{tag}-{header_name.upper().replace('-', '_')}",
                    "INFO",
                    "HEADERS_HTTP",
                    rel_path,
                    f"Cabecera {header_name} configurada.",
                    "Mantener política revisada.",
                )

        if not re.search(r"server_tokens\s+off\s*;", lower):
            _add_finding(
                findings,
                f"NGINX-{tag}-SERVER_TOKENS",
                "BAJA",
                "HARDENING_WEB",
                rel_path,
                "No se especifica `server_tokens off;` (expone versión de Nginx).",
                "Añadir `server_tokens off;` en el bloque server/http.",
            )
        else:
            _add_finding(
                findings,
                f"NGINX-{tag}-SERVER_TOKENS",
                "INFO",
                "HARDENING_WEB",
                rel_path,
                "`server_tokens off;` configurado correctamente.",
                "Sin acción requerida.",
            )


def _audit_backend_config(root: Path, findings: list[dict[str, Any]]) -> None:
    print_section("SEG-12.2: Revisión Estática de Backend Spring Boot")

    sec_path = "backend-sga/src/main/java/pe/sga/config/SecurityConfig.java"
    sec_content = _read_text(sec_path, root)
    if sec_content is not None:
        if "SessionCreationPolicy.STATELESS" in sec_content and "AbstractHttpConfigurer::disable" in sec_content:
            _add_finding(
                findings,
                "SPRING-SEC-STATELESS-CSRF",
                "INFO",
                "AUTENTICACION",
                sec_path,
                "CSRF deshabilitado acorde a arquitectura stateless con Bearer JWT.",
                "Asegurar que no se usen cookies de sesión sin protección CSRF.",
            )
        if ".headers(" not in sec_content:
            _add_finding(
                findings,
                "SPRING-SEC-HEADERS-EXPLICIT",
                "BAJA",
                "HEADERS_HTTP",
                sec_path,
                "SecurityFilterChain usa cabeceras por defecto sin Content-Security-Policy explícita.",
                "Configurar explícitamente headers de seguridad (CSP, Referrer-Policy, Permissions-Policy).",
            )
        if "permitAll()" in sec_content and "/api/v1/catalogos/**" in sec_content:
            _add_finding(
                findings,
                "SPRING-SEC-CATALOGOS-PUBLIC",
                "INFO",
                "CONTROL_ACCESO",
                sec_path,
                "Catálogos GET /api/v1/catalogos/** declarados públicos de solo lectura.",
                "Confirmar que ningún dato sensible sea expuesto en dichos catálogos.",
            )

    cors_path = "backend-sga/src/main/java/pe/sga/config/CorsConfig.java"
    cors_content = _read_text(cors_path, root)
    if cors_content is not None:
        has_wildcard = '"*"' in cors_content or "'*'" in cors_content
        has_creds = "setAllowCredentials(true)" in cors_content
        if has_wildcard and has_creds:
            _add_finding(
                findings,
                "SPRING-CORS-WILDCARD",
                "ALTA",
                "CORS",
                cors_path,
                "CORS permite comodín '*' junto con allowCredentials(true).",
                "Restringir allowedOriginPatterns a dominios explícitos.",
            )
        else:
            _add_finding(
                findings,
                "SPRING-CORS-ORIGINS",
                "INFO",
                "CORS",
                cors_path,
                "CorsConfig restringe orígenes mediante app.cors.allowed-origins sin comodín '*'.",
                "Asegurar que CORS_ALLOWED_ORIGINS en producción no incluya localhost.",
            )

    props_path = "backend-sga/src/main/resources/application.properties"
    props_content = _read_text(props_path, root)
    if props_content is not None:
        jwt_match = re.search(r"^jwt\.secret=\$\{JWT_SECRET:([^}]+)\}", props_content, re.MULTILINE)
        if jwt_match:
            _add_finding(
                findings,
                "SPRING-PROPS-JWT-FALLBACK",
                "ALTA",
                "GESTION_SECRETOS",
                props_path,
                f"jwt.secret posee valor por defecto embebido en código fuente (${{JWT_SECRET:...}}).",
                "Eliminar el fallback hardcodeado y exigir JWT_SECRET vía entorno.",
            )
        elif "jwt.secret=" in props_content:
            _add_finding(
                findings,
                "SPRING-PROPS-JWT-SECRET",
                "INFO",
                "GESTION_SECRETOS",
                props_path,
                "jwt.secret externalizado sin valor por defecto.",
                "Sin acción requerida.",
            )

        if re.search(r"spring\.jpa\.hibernate\.ddl-auto=.*\bupdate\b", props_content):
            _add_finding(
                findings,
                "SPRING-PROPS-DDL-AUTO",
                "MEDIA",
                "BASE_DE_DATOS",
                props_path,
                "hibernate.ddl-auto usa fallback `update` por defecto.",
                "Usar `validate` o `none` fuera de desarrollo local (como en application-staging.properties).",
            )

        if re.search(r"spring\.jpa\.show-sql=.*\btrue\b", props_content):
            _add_finding(
                findings,
                "SPRING-PROPS-SHOW-SQL",
                "BAJA",
                "LOGGING_DATOS",
                props_path,
                "spring.jpa.show-sql tiene fallback `true` (puede exponer consultas en logs).",
                "Establecer `false` por defecto en application.properties.",
            )

        if "useSSL=false" in props_content:
            _add_finding(
                findings,
                "SPRING-PROPS-DB-USESSL",
                "MEDIA",
                "CIFRADO_TRANSITO",
                props_path,
                "Cadena JDBC configura `useSSL=false` y `allowPublicKeyRetrieval=true`.",
                "Habilitar TLS (`useSSL=true`) en despliegues productivos.",
            )


def _audit_ci_and_docker(root: Path, findings: list[dict[str, Any]]) -> None:
    print_section("SEG-12.3: Revisión Estática de CI/CD y Docker Compose")

    wf_path = ".github/workflows/docker-publish.yml"
    wf_content = _read_text(wf_path, root)
    if wf_content is not None:
        wf_lower = wf_content.lower()
        has_sca = any(k in wf_lower for k in ("dependency-check", "npm audit", "snyk", "dependabot", "pip-audit"))
        has_secret_scan = any(k in wf_lower for k in ("gitleaks", "trufflehog", "secret-scan"))
        has_container_scan = any(k in wf_lower for k in ("trivy", "grype", "docker/scout", "snyk container"))

        if not has_sca:
            _add_finding(
                findings,
                "CI-MISSING-SCA",
                "MEDIA",
                "CI_CD_DEVSECOPS",
                wf_path,
                "El workflow no incluye análisis de dependencias (SCA: OWASP Dependency-Check / npm audit).",
                "Incorporar job SCA previo a la publicación de imágenes en GHCR.",
            )
        if not has_secret_scan:
            _add_finding(
                findings,
                "CI-MISSING-SECRET-SCAN",
                "MEDIA",
                "CI_CD_DEVSECOPS",
                wf_path,
                "El workflow no incluye escaneo automático de secretos (Gitleaks / TruffleHog).",
                "Añadir paso de detección de secretos en CI.",
            )
        if not has_container_scan:
            _add_finding(
                findings,
                "CI-MISSING-CONTAINER-SCAN",
                "ALTA",
                "CI_CD_DEVSECOPS",
                wf_path,
                "Las imágenes Docker se construyen y publican sin escaneo de vulnerabilidades (Trivy/Grype).",
                "Agregar análisis Trivy con bloqueo ante CVEs críticos/altos antes de push.",
            )
        if has_sca and has_secret_scan and has_container_scan:
            _add_finding(
                findings,
                "CI-DEVSECOPS-GATES",
                "INFO",
                "CI_CD_DEVSECOPS",
                wf_path,
                "Controles SCA, escaneo de secretos y escaneo de contenedores presentes.",
                "Mantener políticas actualizadas.",
            )

    dc_path = "docker-compose.yml"
    dc_content = _read_text(dc_path, root)
    if dc_content is not None:
        if "3306:3306" in dc_content:
            _add_finding(
                findings,
                "DOCKER-EXPOSED-MYSQL-3306",
                "ALTA",
                "EXPOSICION_RED",
                dc_path,
                "Puerto MySQL `3306:3306` publicado en todas las interfaces (0.0.0.0).",
                "Eliminar `ports` en mysql o enlazar únicamente a `127.0.0.1:3306:3306`.",
            )
        if "8085:8085" in dc_content:
            _add_finding(
                findings,
                "DOCKER-EXPOSED-BACKEND-8085",
                "MEDIA",
                "EXPOSICION_RED",
                dc_path,
                "Puerto backend `8085:8085` expuesto directamente fuera de la red interna Docker.",
                "En producción exponer solo a través de reverse proxy TLS o enlazar a `127.0.0.1:8085:8085`.",
            )
        if "useSSL=false" in dc_content:
            _add_finding(
                findings,
                "DOCKER-DB-USESSL-FALSE",
                "MEDIA",
                "CIFRADO_TRANSITO",
                dc_path,
                "DB_URL en docker-compose utiliza `useSSL=false`.",
                "Habilitar SSL entre backend y MySQL si la base sale del host local.",
            )


def _audit_frontends(root: Path, findings: list[dict[str, Any]]) -> None:
    print_section("SEG-12.4: Revisión Estática de Frontends (package.json y authStore.js)")

    pkg_files = [
        "app-sga/package.json",
        "app-b2b/package.json",
        "app-landing/package.json",
    ]
    for rel_path in pkg_files:
        raw = _read_text(rel_path, root)
        tag = rel_path.split("/")[0].upper().replace("-", "_")
        if raw is None:
            continue
        try:
            pkg = json.loads(raw)
        except json.JSONDecodeError:
            _add_finding(findings, f"PKG-{tag}-INVALID", "BAJA", "DEPENDENCIAS", rel_path, "JSON inválido.", "Corregir sintaxis.")
            continue

        scripts = pkg.get("scripts") or {}
        if not any("audit" in str(k).lower() or "audit" in str(v).lower() for k, v in scripts.items()):
            _add_finding(
                findings,
                f"PKG-{tag}-NO-AUDIT-SCRIPT",
                "BAJA",
                "DEPENDENCIAS",
                rel_path,
                "package.json no define script de auditoría (`npm audit`).",
                "Agregar script de auditoría o ejecutarlo en pipeline CI.",
            )
        if pkg.get("allowScripts"):
            _add_finding(
                findings,
                f"PKG-{tag}-ALLOWSCRIPTS",
                "INFO",
                "SUPPLY_CHAIN",
                rel_path,
                f"allowScripts restringido explícitamente a: {list(pkg['allowScripts'].keys())}.",
                "Revisar periódicamente la lista blanca de scripts post-install.",
            )

    auth_stores = [
        "app-sga/src/features/auth/stores/authStore.js",
        "app-b2b/src/core/stores/authStore.js",
    ]
    for rel_path in auth_stores:
        content = _read_text(rel_path, root)
        tag = rel_path.split("/")[0].upper().replace("-", "_")
        if content is None:
            continue
        if "localStorage" in content and "token" in content.lower():
            _add_finding(
                findings,
                f"FE-{tag}-LOCALSTORAGE-JWT",
                "MEDIA",
                "GESTION_SESION",
                rel_path,
                "El token JWT se almacena en `localStorage` (accesible ante cualquier XSS).",
                "Evaluar cookies HttpOnly/Secure/SameSite=Strict o endurecer CSP estricta en Nginx.",
            )
        else:
            _add_finding(
                findings,
                f"FE-{tag}-TOKEN-STORAGE",
                "INFO",
                "GESTION_SESION",
                rel_path,
                "No se detectó almacenamiento de token en localStorage.",
                "Sin acción requerida.",
            )


def run_checks(project_root: Path | None = None) -> dict[str, Any]:
    """Ejecuta la auditoría estática completa de forma 100% offline."""
    root = Path(project_root) if project_root else Path(PROJECT_ROOT)
    findings: list[dict[str, Any]] = []

    print_section("SEG-12: Auditoría Estática de Seguridad CI/CD (Modo Offline)")

    _audit_nginx(root, findings)
    _audit_backend_config(root, findings)
    _audit_ci_and_docker(root, findings)
    _audit_frontends(root, findings)

    sev_summary = {"ALTA": 0, "MEDIA": 0, "BAJA": 0, "INFO": 0}
    status_summary = {"PASS": 0, "FAIL": 0, "WARN": 0, "SKIP": 0}
    for item in findings:
        sev = item["severidad"]
        st = item["estado"]
        sev_summary[sev] = sev_summary.get(sev, 0) + 1
        status_summary[st] = status_summary.get(st, 0) + 1

    report = {
        "script": "seg12_auditoria_ci_estatica.py",
        "project_root": str(root),
        "resumen_severidades": sev_summary,
        "resumen": status_summary,
        "hallazgos": findings,
    }
    report_path = save_report("seg12_auditoria_ci_estatica.json", report)
    print(f"\nResumen severidades: {sev_summary}")
    print(f"Reporte guardado en: {report_path}")
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description="SEG-12: Auditoría estática de seguridad para CI/CD.")
    parser.add_argument("--root", default=str(PROJECT_ROOT), help="Ruta raíz del repositorio TransAduanas")
    parser.add_argument(
        "--fail-on-alta",
        action="store_true",
        help="Retorna código de salida 1 si existen hallazgos con severidad ALTA",
    )
    args = parser.parse_args()

    report = run_checks(project_root=Path(args.root))
    if args.fail_on_alta and report["resumen_severidades"].get("ALTA", 0) > 0:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
