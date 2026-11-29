#!/usr/bin/env python3
"""MON-04 — Disponibilidad HTTP (Blackbox Exporter) e ingesta de logs (Loki + Alloy).

Valida:
1. Sondeos Blackbox Exporter en Prometheus (probe_success == 1) para app-landing, app-b2b,
   app-sga y /api/v1/catalogos/puertos.
2. Estado UP de Alloy y Loki en Prometheus.
3. Ingesta activa de líneas recientes en Loki ({job="transaduanas-logs"}).
"""

from __future__ import annotations

import sys
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    PROMETHEUS_URL,
    http_request,
    loki_query_range,
    print_result,
    print_section,
    prom_query,
    save_report,
    summarize_results,
    utc_now_iso,
)


def main() -> int:
    print_section("MON-04 — Disponibilidad Blackbox e ingesta Loki/Alloy")
    findings: list[dict[str, Any]] = []

    def add(check_id: str, status: str, detail: str) -> None:
        findings.append({"id": check_id, "status": status, "detail": detail})
        print_result(check_id, status, detail)

    st_p, _, _ = http_request("GET", f"{PROMETHEUS_URL}/-/ready", timeout=3)
    if st_p != 200:
        add("MON-04-SKIP", "SKIP", f"Prometheus no responde en {PROMETHEUS_URL}; omitiendo pruebas Blackbox/Loki.")
        summary = summarize_results(findings)
        save_report("mon04_disponibilidad_blackbox_e_ingesta_loki.json", {"id": "MON-04", "timestamp": utc_now_iso(), "resumen": summary, "hallazgos": findings})
        return 0

    # 1. Blackbox Exporter probes
    ok_bb, rows_bb = prom_query('probe_success{job="transaduanas-http"}')
    if not ok_bb or not rows_bb:
        add("MON-04-BLACKBOX", "FAIL", "No existen series probe_success{job='transaduanas-http'} en Prometheus.")
    else:
        failed_probes = [
            f"{r.get('metric', {}).get('servicio', '?')} ({r.get('metric', {}).get('instance', '?')})"
            for r in rows_bb
            if r.get("value", [0, "0"])[1] != "1"
        ]
        if failed_probes:
            add("MON-04-BLACKBOX", "FAIL", f"Sondeos HTTP fallidos: {failed_probes}")
        else:
            add("MON-04-BLACKBOX", "PASS", f"Los {len(rows_bb)} sondeos Blackbox HTTP/API están en estado UP (probe_success=1).")

    # 2. Loki y Alloy UP
    for comp, job in [("LOKI", "transaduanas-loki"), ("ALLOY", "transaduanas-alloy")]:
        ok_c, rows_c = prom_query(f'up{{job="{job}"}}')
        if ok_c and rows_c and rows_c[0].get("value", [0, "0"])[1] == "1":
            add(f"MON-04-{comp}-UP", "PASS", f"{job} reporta up=1 en Prometheus.")
        else:
            add(f"MON-04-{comp}-UP", "FAIL", f"{job} no reporta up=1 en Prometheus.")

    # 3. Consulta real de logs en Loki (directo o vía proxy Grafana)
    ok_loki, streams = loki_query_range('{job="transaduanas-logs"}', minutes=15, limit=20)
    if ok_loki:
        total_lines = sum(len(s.get("values", [])) for s in streams)
        if total_lines > 0:
            services = sorted({s.get("stream", {}).get("service_name", "desconocido") for s in streams})
            add("MON-04-LOKI-LOGS", "PASS", f"Loki devolvió {total_lines} eventos recientes de servicios: {services}.")
        else:
            add("MON-04-LOKI-LOGS", "WARN", "Loki respondió correctamente pero sin líneas en los últimos 15 minutos.")
    else:
        add("MON-04-LOKI-LOGS", "WARN", "No se pudo consultar Loki directo ni vía proxy Grafana (revisa GRAFANA_ADMIN_PASSWORD).")

    summary = summarize_results(findings)
    save_report(
        "mon04_disponibilidad_blackbox_e_ingesta_loki.json",
        {"id": "MON-04", "timestamp": utc_now_iso(), "resumen": summary, "hallazgos": findings},
    )
    print(f"\nResumen MON-04 -> PASS={summary['PASS']} WARN={summary['WARN']} FAIL={summary['FAIL']} SKIP={summary['SKIP']}")
    return 1 if summary["FAIL"] > 0 else 0


if __name__ == "__main__":
    raise SystemExit(main())
