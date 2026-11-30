#!/usr/bin/env python3
"""Orquestador CLI de la suite de monitoreo y observabilidad de TransAduanas.

Modos soportados:
  - estatico : Ejecuta auditoría offline de configuraciones (MON-06), sin requerir Docker.
  - completo : Ejecuta MON-01 a MON-06 contra el stack Docker o local activo.

Genera un resumen consolidado en JSON y Markdown dentro de
``utilities/monitoreo/reportes/RESUMEN-EJECUCION.json`` y ``RESUMEN-EJECUCION.md``.
"""

from __future__ import annotations

import argparse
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
    GRAFANA_URL,
    PROMETHEUS_URL,
    REPORTS_DIR,
    check_backend_alive,
    print_result,
    print_section,
    save_report,
    utc_now_iso,
)

STATIC_SCRIPTS: list[tuple[str, str, str]] = [
    ("MON-06", "mon06_auditoria_config_monitoreo.py", "mon06_auditoria_config_monitoreo.json"),
]

ALL_SCRIPTS: list[tuple[str, str, str]] = [
    ("MON-01", "mon01_salud_y_seguridad_actuator.py", "mon01_salud_y_seguridad_actuator.json"),
    ("MON-02", "mon02_logs_json_y_correlacion.py", "mon02_logs_json_y_correlacion.json"),
    ("MON-03", "mon03_metricas_prometheus_grafana.py", "mon03_metricas_prometheus_grafana.json"),
    ("MON-04", "mon04_disponibilidad_blackbox_e_ingesta_loki.py", "mon04_disponibilidad_blackbox_e_ingesta_loki.json"),
    ("MON-05", "mon05_carga_umbrales_y_resiliencia.py", "mon05_carga_umbrales_y_resiliencia.json"),
    ("MON-06", "mon06_auditoria_config_monitoreo.py", "mon06_auditoria_config_monitoreo.json"),
]


def _read_counts(report_name: str) -> dict[str, int] | None:
    report_path = REPORTS_DIR / report_name
    if not report_path.is_file():
        return None
    try:
        data = json.loads(report_path.read_text(encoding="utf-8"))
        res = data.get("resumen")
        if isinstance(res, dict):
            return {k: int(res.get(k, 0)) for k in ("PASS", "FAIL", "WARN", "SKIP")}
    except (OSError, json.JSONDecodeError):
        return None
    return None


def main() -> int:
    parser = argparse.ArgumentParser(description="Orquestador de pruebas de monitoreo TransAduanas")
    parser.add_argument("--modo", choices=["estatico", "completo"], default="estatico", help="Modo de ejecución")
    parser.add_argument("--timeout", type=int, default=90, help="Timeout por script en segundos")
    args = parser.parse_args()

    print_section(f"Suite de Monitoreo TransAduanas — modo={args.modo}")
    scripts = STATIC_SCRIPTS if args.modo == "estatico" else ALL_SCRIPTS
    backend_up = check_backend_alive() if args.modo == "completo" else False

    executions: list[dict[str, Any]] = []
    for test_id, filename, report_name in scripts:
        script_path = SCRIPT_DIR / filename
        t0 = time.perf_counter()
        proc = subprocess.run([sys.executable, str(script_path)], timeout=args.timeout, check=False)
        elapsed = round(time.perf_counter() - t0, 2)
        counts = _read_counts(report_name)
        if proc.returncode != 0:
            state = "FAIL"
        elif counts and counts["SKIP"] > 0 and counts["PASS"] == 0 and counts["FAIL"] == 0:
            state = "SKIP"
        elif counts and counts["WARN"] > 0:
            state = "WARN"
        else:
            state = "PASS"
        executions.append({
            "id": test_id,
            "script": filename,
            "estado": state,
            "returncode": proc.returncode,
            "duracion_s": elapsed,
            "conteos": counts,
            "reporte_json": report_name,
        })

    totals = {"PASS": 0, "FAIL": 0, "WARN": 0, "SKIP": 0}
    for ex in executions:
        if ex["conteos"]:
            for k in totals:
                totals[k] += ex["conteos"][k]

    summary_json = {
        "modo": args.modo,
        "timestamp": utc_now_iso(),
        "entorno": {
            "backend_url": BACKEND_URL,
            "prometheus_url": PROMETHEUS_URL,
            "grafana_url": GRAFANA_URL,
            "backend_activo": backend_up,
        },
        "totales": totals,
        "ejecuciones": executions,
    }
    save_report("RESUMEN-EJECUCION.json", summary_json)

    md_lines = [
        "# Resumen de Ejecución — Pruebas de Monitoreo TransAduanas",
        "",
        f"- **Modo:** `{args.modo}`",
        f"- **Fecha (UTC-5):** `{summary_json['timestamp']}`",
        f"- **Backend activo:** `{'Sí' if backend_up else 'No / Offline'}`",
        "",
        "| ID | Script | Estado | Duración | PASS | WARN | FAIL | SKIP |",
        "| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: |",
    ]
    for ex in executions:
        c = ex["conteos"] or {"PASS": 0, "WARN": 0, "FAIL": 0, "SKIP": 0}
        md_lines.append(
            f"| **{ex['id']}** | `{ex['script']}` | `{ex['estado']}` | {ex['duracion_s']}s | {c['PASS']} | {c['WARN']} | {c['FAIL']} | {c['SKIP']} |"
        )
    md_lines.extend([
        "",
        f"**Totales:** PASS={totals['PASS']} · WARN={totals['WARN']} · FAIL={totals['FAIL']} · SKIP={totals['SKIP']}",
        "",
    ])
    (REPORTS_DIR / "RESUMEN-EJECUCION.md").write_text("\n".join(md_lines), encoding="utf-8")

    print_section("Resumen consolidado")
    for ex in executions:
        print_result(ex["id"], ex["estado"], f"{ex['script']} ({ex['duracion_s']}s)")
    print(f"\nReportes guardados en: {REPORTS_DIR}")
    return 1 if any(ex["returncode"] != 0 for ex in executions) else 0


if __name__ == "__main__":
    raise SystemExit(main())
