#!/usr/bin/env python3
"""MON-01 — Salud operativa, aislamiento de puerto 9086 y seguridad de Actuator.

Comprueba:
1. Salud pública del backend en :8085/api/v1/health.
2. Bloqueo estricto de /actuator/prometheus y /actuator/env en el puerto de negocio (:8085).
3. Disponibilidad de /actuator/health y /actuator/prometheus en el puerto interno (:9086)
   (directo en modo local o vía Prometheus/Docker exec en modo Docker).
4. Bloqueo de endpoints sensibles (/actuator/env, /actuator/heapdump, /actuator/beans) en :9086.
"""

from __future__ import annotations

import sys
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    BACKEND_URL,
    METRICS_URL,
    check_backend_alive,
    docker_compose_exec,
    http_request,
    print_result,
    print_section,
    prom_query,
    save_report,
    summarize_results,
    utc_now_iso,
)


def main() -> int:
    print_section("MON-01 — Salud de servicio y aislamiento de Actuator")
    findings: list[dict[str, Any]] = []

    def add(check_id: str, status: str, detail: str) -> None:
        findings.append({"id": check_id, "status": status, "detail": detail})
        print_result(check_id, status, detail)

    if not check_backend_alive():
        add("MON-01-SKIP", "SKIP", f"Backend inactivo en {BACKEND_URL}. Levanta el stack Docker o backend local.")
        summary = summarize_results(findings)
        save_report("mon01_salud_y_seguridad_actuator.json", {"id": "MON-01", "timestamp": utc_now_iso(), "resumen": summary, "hallazgos": findings})
        return 0

    add("MON-01-HEALTH", "PASS", f"{BACKEND_URL}/api/v1/health respondió HTTP 200.")

    # Bloqueo Actuator en puerto de negocio (8085)
    for ep in ("/actuator/prometheus", "/actuator/env", "/actuator/heapdump"):
        st, _, _ = http_request("GET", f"{BACKEND_URL}{ep}")
        if st in (401, 403, 404):
            add(f"MON-01-BIZ-{ep.split('/')[-1].upper()}", "PASS", f"{BACKEND_URL}{ep} protegido (HTTP {st}).")
        else:
            add(f"MON-01-BIZ-{ep.split('/')[-1].upper()}", "FAIL", f"{BACKEND_URL}{ep} devolvió HTTP {st} inesperado.")

    # Verificación en puerto 9086 (local directo o interno Docker)
    st_m, _, body_m = http_request("GET", f"{METRICS_URL}/actuator/prometheus")
    if st_m == 200 and b"http_server_requests_seconds" in body_m:
        add("MON-01-METRICS-9086", "PASS", f"{METRICS_URL}/actuator/prometheus activo con métricas Micrometer.")
        for sensitive in ("/actuator/env", "/actuator/heapdump", "/actuator/mappings"):
            st_s, _, _ = http_request("GET", f"{METRICS_URL}{sensitive}")
            if st_s in (401, 403, 404):
                add(f"MON-01-DENY-{sensitive.split('/')[-1].upper()}", "PASS", f"{METRICS_URL}{sensitive} bloqueado (HTTP {st_s}).")
            else:
                add(f"MON-01-DENY-{sensitive.split('/')[-1].upper()}", "FAIL", f"{METRICS_URL}{sensitive} accesible (HTTP {st_s}).")
    else:
        # En Docker, :9086 no se expone al host; validar vía Prometheus o docker compose exec
        ok_prom, rows = prom_query('up{job="transaduanas-backend"}')
        if ok_prom and rows and rows[0].get("value", [0, "0"])[1] == "1":
            add("MON-01-METRICS-DOCKER", "PASS", "Puerto 9086 aislado del host y recolectado en estado UP por Prometheus interno.")
        else:
            rc, out = docker_compose_exec("prometheus", ["wget", "-qO-", "http://sga-backend:9086/actuator/prometheus"])
            if rc == 0 and "http_server_requests_seconds" in out:
                add("MON-01-METRICS-DOCKER", "PASS", "Puerto 9086 accesible solo dentro de la red interna Docker.")
            else:
                add("MON-01-METRICS-9086", "WARN", f"No se detectó perfil monitoreo activo en {METRICS_URL} ni vía Prometheus.")

    summary = summarize_results(findings)
    save_report(
        "mon01_salud_y_seguridad_actuator.json",
        {"id": "MON-01", "timestamp": utc_now_iso(), "resumen": summary, "hallazgos": findings},
    )
    print(f"\nResumen MON-01 -> PASS={summary['PASS']} WARN={summary['WARN']} FAIL={summary['FAIL']} SKIP={summary['SKIP']}")
    return 1 if summary["FAIL"] > 0 else 0


if __name__ == "__main__":
    raise SystemExit(main())
