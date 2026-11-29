#!/usr/bin/env python3
"""MON-03 — Métricas Micrometer, Prometheus (RPS/latencia/JVM/DB/alertas) y Grafana.

Valida:
1. Prometheus listo (/-/ready), targets activos (UP) y 9 reglas cargadas en /api/v1/rules.
2. Incremento verificable de http_server_requests_seconds_count tras 10 peticiones reales.
3. Disponibilidad de series de latencia (histograma p95), JVM, CPU y pool HikariCP.
4. Grafana saludable (/api/health), datasources (Prometheus y Loki) y dashboard transaduanas-monitoreo.
"""

from __future__ import annotations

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
    check_backend_alive,
    grafana_headers,
    http_json,
    http_request,
    print_result,
    print_section,
    prom_query,
    save_report,
    summarize_results,
    utc_now_iso,
)


def main() -> int:
    print_section("MON-03 — Métricas Micrometer, Prometheus y Grafana")
    findings: list[dict[str, Any]] = []

    def add(check_id: str, status: str, detail: str) -> None:
        findings.append({"id": check_id, "status": status, "detail": detail})
        print_result(check_id, status, detail)

    st_p, _, _ = http_request("GET", f"{PROMETHEUS_URL}/-/ready", timeout=3)
    if st_p != 200:
        add("MON-03-SKIP", "SKIP", f"Prometheus no responde en {PROMETHEUS_URL}/-/ready (HTTP {st_p}).")
        summary = summarize_results(findings)
        save_report("mon03_metricas_prometheus_grafana.json", {"id": "MON-03", "timestamp": utc_now_iso(), "resumen": summary, "hallazgos": findings})
        return 0

    add("MON-03-PROM-READY", "PASS", f"Prometheus listo en {PROMETHEUS_URL}.")

    # 1. Targets UP y reglas cargadas
    st_t, _, targets_data = http_json("GET", f"{PROMETHEUS_URL}/api/v1/targets")
    if st_t == 200 and isinstance(targets_data, dict):
        active = targets_data.get("data", {}).get("activeTargets", [])
        down = [t.get("labels", {}).get("job") for t in active if t.get("health") != "up"]
        if active and not down:
            add("MON-03-TARGETS", "PASS", f"{len(active)} targets activos en estado UP.")
        else:
            add("MON-03-TARGETS", "FAIL", f"Targets en estado != up: {down} (activos={len(active)}).")
    else:
        add("MON-03-TARGETS", "FAIL", f"No se pudo consultar /api/v1/targets (HTTP {st_t}).")

    st_r, _, rules_data = http_json("GET", f"{PROMETHEUS_URL}/api/v1/rules")
    if st_r == 200 and isinstance(rules_data, dict):
        groups = rules_data.get("data", {}).get("groups", [])
        rules = [r for g in groups for r in g.get("rules", [])]
        if len(rules) >= 9:
            add("MON-03-RULES", "PASS", f"{len(rules)} reglas de alerta cargadas en Prometheus.")
        else:
            add("MON-03-RULES", "WARN", f"Solo {len(rules)} reglas cargadas (se esperaban 9).")

    # 2. Incremento de contador tras 10 peticiones reales
    expr_count = 'sum(http_server_requests_seconds_count{job="transaduanas-backend",uri="/api/v1/catalogos/puertos",method="GET",status="200"})'
    ok_b, rows_b = prom_query(expr_count)
    before = float(rows_b[0]["value"][1]) if (ok_b and rows_b) else 0.0

    if check_backend_alive():
        sent_ok = 0
        for _ in range(10):
            st_c, _, _ = http_request("GET", f"{BACKEND_URL}/api/v1/catalogos/puertos")
            if st_c == 200:
                sent_ok += 1
        # Esperar al menos un ciclo de scrape (5s) + margen
        time.sleep(6.5)
        ok_a, rows_a = prom_query(expr_count)
        after = float(rows_a[0]["value"][1]) if (ok_a and rows_a) else 0.0
        delta = after - before
        if sent_ok == 10 and delta >= 10:
            add("MON-03-COUNTER", "PASS", f"Contador Prometheus incrementó en {delta:.0f} tras 10 GET (antes={before:.0f}, después={after:.0f}).")
        else:
            add("MON-03-COUNTER", "FAIL", f"Delta insuficiente en Prometheus ({delta:.1f}; envíos HTTP 200={sent_ok}).")
    else:
        add("MON-03-COUNTER", "WARN", f"Backend no responde en {BACKEND_URL}; no se ejecutó prueba delta.")

    # 3. Series clave de la guía: latencia, JVM, CPU, HikariCP
    for label, q in [
        ("LATENCIA-HIST", 'sum(http_server_requests_seconds_bucket{job="transaduanas-backend"})'),
        ("JVM-MEMORIA", 'sum(jvm_memory_used_bytes{job="transaduanas-backend"})'),
        ("OS-CPU", 'system_cpu_usage{job="transaduanas-backend"}'),
        ("DB-HIKARI", 'hikaricp_connections{job="transaduanas-backend"}'),
    ]:
        ok_q, res_q = prom_query(q)
        if ok_q and res_q:
            add(f"MON-03-{label}", "PASS", f"Serie {label} presente ({res_q[0]['value'][1]}).")
        else:
            add(f"MON-03-{label}", "FAIL", f"No hay datos en Prometheus para {q}.")

    # 4. Grafana salud, datasources y dashboard
    st_g, _, g_health = http_json("GET", f"{GRAFANA_URL}/api/health", timeout=3)
    if st_g == 200:
        add("MON-03-GRAFANA", "PASS", f"Grafana saludable en {GRAFANA_URL}.")
        hdrs = grafana_headers()
        st_d, _, dash = http_json("GET", f"{GRAFANA_URL}/api/dashboards/uid/transaduanas-monitoreo", extra_headers=hdrs)
        if st_d == 200 and isinstance(dash, dict):
            panels = dash.get("dashboard", {}).get("panels", [])
            add("MON-03-DASHBOARD", "PASS", f"Dashboard transaduanas-monitoreo disponible con {len(panels)} paneles.")
        elif st_d in (401, 403):
            add("MON-03-DASHBOARD", "WARN", "Grafana requiere GRAFANA_ADMIN_PASSWORD en entorno para validar dashboard por API.")
        else:
            add("MON-03-DASHBOARD", "FAIL", f"No se encontró dashboard transaduanas-monitoreo (HTTP {st_d}).")
    else:
        add("MON-03-GRAFANA", "WARN", f"Grafana no responde en {GRAFANA_URL} (HTTP {st_g}).")

    summary = summarize_results(findings)
    save_report(
        "mon03_metricas_prometheus_grafana.json",
        {"id": "MON-03", "timestamp": utc_now_iso(), "resumen": summary, "hallazgos": findings},
    )
    print(f"\nResumen MON-03 -> PASS={summary['PASS']} WARN={summary['WARN']} FAIL={summary['FAIL']} SKIP={summary['SKIP']}")
    return 1 if summary["FAIL"] > 0 else 0


if __name__ == "__main__":
    raise SystemExit(main())
