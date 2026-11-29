#!/usr/bin/env python3
"""Orquestador CLI de la suite de seguridad de TransAduanas.

Modos soportados:
  - estatico : Ejecuta pruebas offline (seg02, seg12 y opcionalmente seg01 con --con-sca).
  - completo : Ejecuta toda la suite aplicable contra servicios activos y archivos locales.

Genera un resumen consolidado en Markdown y JSON dentro de
``utilities/seguridad/reportes/RESUMEN-EJECUCION.md`` y ``RESUMEN-EJECUCION.json``.
"""

from __future__ import annotations

import argparse
import datetime
import json
import subprocess
import sys
import time
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    BACKEND_URL,
    REPORTS_DIR,
    check_backend_alive,
    print_result,
    print_section,
    save_report,
)

STATIC_SCRIPTS: list[tuple[str, str, str | None]] = [
    ("SEG-01", "seg01_dependencias_sca.sh", None),
    ("SEG-02", "seg02_secretos_y_config.py", "seg02_secretos_y_config.json"),
    ("SEG-12", "seg12_auditoria_ci_estatica.py", "seg12_auditoria_ci_estatica.json"),
]

ALL_SCRIPTS: list[tuple[str, str, str | None]] = [
    ("SEG-01", "seg01_dependencias_sca.sh", None),
    ("SEG-02", "seg02_secretos_y_config.py", "seg02_secretos_y_config.json"),
    ("SEG-03", "seg03_reconocimiento_puertos.sh", None),
    ("SEG-04", "seg04_cabeceras_y_cors.py", "seg04_cabeceras_y_cors.json"),
    ("SEG-05", "seg05_jwt_y_autenticacion.py", "seg05_jwt_y_autenticacion.json"),
    ("SEG-06", "seg06_rbac_y_idor.py", "seg06_rbac_y_idor.json"),
    ("SEG-07", "seg07_upload_y_preview.py", "seg07_upload_y_preview.json"),
    ("SEG-08", "seg08_inyecciones_sqli_xss_pdf.py", "seg08_inyecciones_sqli_xss_pdf.json"),
    ("SEG-09", "seg09_fuzzing_endpoints.py", "seg09_fuzzing_endpoints.json"),
    ("SEG-10", "seg10_carga_resiliencia.py", "seg10_carga_resiliencia.json"),
    ("SEG-11", "seg11_owasp_zap_scan.sh", None),
    ("SEG-12", "seg12_auditoria_ci_estatica.py", "seg12_auditoria_ci_estatica.json"),
]


def _extract_report_counts(report_file: Path | None) -> dict[str, int] | None:
    """Normaliza conteos PASS/FAIL/WARN/SKIP desde los JSON generados por cada script."""
    if not report_file or not report_file.is_file():
        return None
    try:
        data = json.loads(report_file.read_text(encoding="utf-8", errors="replace"))
    except (json.JSONDecodeError, OSError):
        return None

    if not isinstance(data, dict):
        return None

    # Formato SEG-06..SEG-10, SEG-12
    if isinstance(data.get("resumen"), dict):
        res = data["resumen"]
        return {
            "PASS": int(res.get("PASS", 0)),
            "FAIL": int(res.get("FAIL", 0)),
            "WARN": int(res.get("WARN", 0)),
            "SKIP": int(res.get("SKIP", 0)),
        }

    # Formato SEG-04, SEG-05
    if isinstance(data.get("summary"), dict):
        sm = data["summary"]
        if any(k in sm for k in ("pass", "warn", "fail", "skip")):
            return {
                "PASS": int(sm.get("pass", 0)),
                "FAIL": int(sm.get("fail", 0)),
                "WARN": int(sm.get("warn", 0)),
                "SKIP": int(sm.get("skip", 0)),
            }
        # Formato SEG-02
        if "config_findings_count" in sm or "secret_findings_count" in sm:
            cfg = int(sm.get("config_findings_count", 0))
            sec = int(sm.get("secret_findings_count", 0))
            git_f = int(sm.get("git_history_findings_count", 0))
            return {
                "PASS": 1 if (sec == 0 and git_f == 0) else 0,
                "FAIL": sec + git_f,
                "WARN": cfg,
                "SKIP": 0,
            }

    return None


def _run_script(script_id: str, filename: str, report_name: str | None, timeout_s: int) -> dict[str, Any]:
    """Ejecuta un script individual (.py o .sh) y recopila su resultado."""
    path = SCRIPT_DIR / filename
    if not path.is_file():
        print_result(script_id, "SKIP", f"Script no encontrado: {filename}")
        return {
            "id": script_id,
            "script": filename,
            "estado_ejecucion": "SKIP",
            "returncode": None,
            "duracion_s": 0.0,
            "conteos": None,
            "reporte_json": report_name,
        }

    cmd = [sys.executable, str(path)] if path.suffix == ".py" else ["bash", str(path)]
    print_section(f"Ejecutando {script_id}: {filename}")
    start = time.monotonic()
    try:
        proc = subprocess.run(cmd, cwd=str(SCRIPT_DIR.parent.parent), timeout=timeout_s, check=False)
        elapsed = round(time.monotonic() - start, 2)
        rc = proc.returncode
    except subprocess.TimeoutExpired:
        elapsed = round(time.monotonic() - start, 2)
        print_result(script_id, "FAIL", f"Timeout tras {timeout_s}s.")
        return {
            "id": script_id,
            "script": filename,
            "estado_ejecucion": "TIMEOUT",
            "returncode": -1,
            "duracion_s": elapsed,
            "conteos": None,
            "reporte_json": report_name,
        }

    report_path = (Path(REPORTS_DIR) / report_name) if report_name else None
    counts = _extract_report_counts(report_path)

    if counts:
        if counts["FAIL"] > 0:
            exec_status = "FAIL"
        elif counts["WARN"] > 0:
            exec_status = "WARN"
        elif counts["PASS"] > 0:
            exec_status = "PASS"
        elif counts["SKIP"] > 0:
            exec_status = "SKIP"
        else:
            exec_status = "PASS" if rc == 0 else "FAIL"
    else:
        exec_status = "PASS" if rc == 0 else "FAIL"

    print_result(script_id, exec_status, f"Finalizado en {elapsed}s (rc={rc}, conteos={counts})")
    return {
        "id": script_id,
        "script": filename,
        "estado_ejecucion": exec_status,
        "returncode": rc,
        "duracion_s": elapsed,
        "conteos": counts,
        "reporte_json": report_name,
    }


def _render_markdown(summary_data: dict[str, Any]) -> str:
    """Construye el documento Markdown RESUMEN-EJECUCION.md."""
    lines = [
        "# Resumen de Ejecución — Suite de Seguridad TransAduanas",
        "",
        f"- **Fecha UTC**: `{summary_data['timestamp_utc']}`",
        f"- **Modo de ejecución**: `{summary_data['modo']}`",
        f"- **Backend objetivo**: `{summary_data['backend_url']}` (disponible: `{'Sí' if summary_data['backend_alive'] else 'No'}`)",
        "",
        "## Totales Globales",
        "",
        f"- **PASS**: {summary_data['totales']['PASS']}",
        f"- **FAIL**: {summary_data['totales']['FAIL']}",
        f"- **WARN**: {summary_data['totales']['WARN']}",
        f"- **SKIP**: {summary_data['totales']['SKIP']}",
        "",
        "## Resultados por Script",
        "",
        "| ID | Script | Estado | Duración (s) | PASS | FAIL | WARN | SKIP | Reporte JSON |",
        "|---|---|---|---:|---:|---:|---:|---:|---|",
    ]

    for item in summary_data["ejecuciones"]:
        c = item.get("conteos") or {}
        rep = f"`{item['reporte_json']}`" if item.get("reporte_json") else "-"
        lines.append(
            f"| {item['id']} | `{item['script']}` | **{item['estado_ejecucion']}** | "
            f"{item['duracion_s']:.2f} | {c.get('PASS', '-')} | {c.get('FAIL', '-')} | "
            f"{c.get('WARN', '-')} | {c.get('SKIP', '-')} | {rep} |"
        )

    lines.append("")
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description="Orquestador de la suite de seguridad TransAduanas.")
    parser.add_argument(
        "--modo",
        choices=("estatico", "completo"),
        default="estatico",
        help="estatico (offline: seg02, seg12 y seg01 con --con-sca) o completo (toda la suite)",
    )
    parser.add_argument(
        "--con-sca",
        action="store_true",
        help="Incluye seg01_dependencias_sca.sh en modo estatico (y en completo si no se desactiva)",
    )
    parser.add_argument(
        "--sin-sca",
        action="store_true",
        help="Omite seg01_dependencias_sca.sh incluso en modo completo",
    )
    parser.add_argument("--timeout", type=int, default=300, help="Timeout por script en segundos (default: 300)")
    args = parser.parse_args()

    if args.modo == "estatico":
        plan = [entry for entry in STATIC_SCRIPTS if entry[0] != "SEG-01" or args.con_sca]
    else:
        plan = [entry for entry in ALL_SCRIPTS if entry[0] != "SEG-01" or not args.sin_sca]

    backend_alive = check_backend_alive(BACKEND_URL) if args.modo == "completo" else False

    executions: list[dict[str, Any]] = []
    for script_id, filename, report_name in plan:
        executions.append(_run_script(script_id, filename, report_name, args.timeout))

    totals = {"PASS": 0, "FAIL": 0, "WARN": 0, "SKIP": 0}
    for ex in executions:
        if ex.get("conteos"):
            for key in totals:
                totals[key] += ex["conteos"].get(key, 0)
        else:
            st = ex["estado_ejecucion"]
            if st in totals:
                totals[st] += 1
            elif st == "TIMEOUT":
                totals["FAIL"] += 1

    timestamp_utc = datetime.datetime.now(datetime.timezone.utc).isoformat()
    summary_data: dict[str, Any] = {
        "timestamp_utc": timestamp_utc,
        "modo": args.modo,
        "backend_url": BACKEND_URL,
        "backend_alive": backend_alive,
        "totales": totals,
        "ejecuciones": executions,
    }

    json_path = save_report("RESUMEN-EJECUCION.json", summary_data)
    md_path = Path(REPORTS_DIR) / "RESUMEN-EJECUCION.md"
    md_path.parent.mkdir(parents=True, exist_ok=True)
    md_path.write_text(_render_markdown(summary_data), encoding="utf-8")

    print_section("RESUMEN CONSOLIDADO DE EJECUCIÓN")
    print(f"Modo: {args.modo} | Totales: {totals}")
    print(f"Markdown: {md_path}")
    print(f"JSON    : {json_path}")

    return 1 if totals["FAIL"] > 0 else 0


if __name__ == "__main__":
    sys.exit(main())
