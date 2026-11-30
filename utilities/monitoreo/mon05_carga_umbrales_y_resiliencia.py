#!/usr/bin/env python3
"""MON-05 — Prueba de carga controlada y validación de umbrales SLA/KPI.

Ejecuta una ráfaga concurrente sobre endpoints de lectura para calibrar los umbrales
definidos en la guía y en reglas.yml:
- Error rate HTTP 5xx <= 1.0 %
- Latencia p95 <= 500 ms (p50, p95, p99 calculados)
- Opcionalmente contrasta con Prometheus (CPU < 85 %, sin alertas críticas disparadas).
"""

from __future__ import annotations

import argparse
import concurrent.futures
import math
import sys
import time
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    BACKEND_URL,
    check_backend_alive,
    http_request,
    print_result,
    print_section,
    prom_query,
    save_report,
    summarize_results,
    utc_now_iso,
)


def _percentile(sorted_vals: list[float], p: float) -> float:
    if not sorted_vals:
        return 0.0
    idx = max(0, min(len(sorted_vals) - 1, math.ceil(p * len(sorted_vals)) - 1))
    return sorted_vals[idx]


def main() -> int:
    parser = argparse.ArgumentParser(description="MON-05: Carga controlada y validación de umbrales")
    parser.add_argument("--workers", type=int, default=12, help="Hilos concurrentes (default: 12)")
    parser.add_argument("--requests", type=int, default=120, help="Total de peticiones GET (default: 120)")
    args = parser.parse_args()

    print_section(f"MON-05 — Prueba de carga y calibración de umbrales ({args.requests} req / {args.workers} hilos)")
    findings: list[dict[str, Any]] = []

    def add(check_id: str, status: str, detail: str) -> None:
        findings.append({"id": check_id, "status": status, "detail": detail})
        print_result(check_id, status, detail)

    if not check_backend_alive():
        add("MON-05-SKIP", "SKIP", f"Backend inactivo en {BACKEND_URL}.")
        summary = summarize_results(findings)
        save_report("mon05_carga_umbrales_y_resiliencia.json", {"id": "MON-05", "timestamp": utc_now_iso(), "resumen": summary, "hallazgos": findings})
        return 0

    endpoints = [
        f"{BACKEND_URL}/api/v1/health",
        f"{BACKEND_URL}/api/v1/catalogos/puertos",
        f"{BACKEND_URL}/api/v1/catalogos/tipos-carga",
    ]

    def hit(idx: int) -> tuple[int, float]:
        url = endpoints[idx % len(endpoints)]
        t0 = time.perf_counter()
        st, _, _ = http_request("GET", url, timeout=10)
        ms = (time.perf_counter() - t0) * 1000.0
        return st, ms

    t_start = time.perf_counter()
    statuses: list[int] = []
    latencies: list[float] = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as pool:
        for st, ms in pool.map(hit, range(args.requests)):
            statuses.append(st)
            latencies.append(ms)
    total_s = max(0.001, time.perf_counter() - t_start)

    latencies.sort()
    p50 = _percentile(latencies, 0.50)
    p95 = _percentile(latencies, 0.95)
    p99 = _percentile(latencies, 0.99)
    errors_5xx = sum(1 for s in statuses if s >= 500 or s == 0)
    err_rate_pct = (errors_5xx / max(1, len(statuses))) * 100.0
    rps = len(statuses) / total_s

    add("MON-05-THROUGHPUT", "PASS", f"Completadas {len(statuses)} peticiones en {total_s:.2f}s ({rps:.1f} RPS).")

    if err_rate_pct <= 1.0:
        add("MON-05-ERROR-RATE", "PASS", f"Tasa de errores 5xx/red = {err_rate_pct:.2f}% (umbral <= 1.0%).")
    else:
        add("MON-05-ERROR-RATE", "FAIL", f"Tasa de errores 5xx/red = {err_rate_pct:.2f}% supera umbral de 1.0%.")

    if p95 <= 500.0:
        add("MON-05-LATENCIA-P95", "PASS", f"Latencias cliente p50={p50:.1f}ms, p95={p95:.1f}ms, p99={p99:.1f}ms (umbral p95 <= 500ms).")
    else:
        add("MON-05-LATENCIA-P95", "WARN", f"Latencia p95={p95:.1f}ms superó 500ms (p50={p50:.1f}ms, p99={p99:.1f}ms).")

    ok_cpu, rows_cpu = prom_query('system_cpu_usage{job="transaduanas-backend"}')
    if ok_cpu and rows_cpu:
        cpu_pct = float(rows_cpu[0]["value"][1]) * 100.0
        add("MON-05-CPU-HOST", "PASS" if cpu_pct <= 85.0 else "WARN", f"CPU host tras carga: {cpu_pct:.1f}% (umbral 85%).")

    summary = summarize_results(findings)
    save_report(
        "mon05_carga_umbrales_y_resiliencia.json",
        {
            "id": "MON-05",
            "timestamp": utc_now_iso(),
            "metricas": {
                "requests": len(statuses),
                "workers": args.workers,
                "rps": round(rps, 2),
                "error_rate_pct": round(err_rate_pct, 2),
                "p50_ms": round(p50, 2),
                "p95_ms": round(p95, 2),
                "p99_ms": round(p99, 2),
            },
            "resumen": summary,
            "hallazgos": findings,
        },
    )
    print(f"\nResumen MON-05 -> PASS={summary['PASS']} WARN={summary['WARN']} FAIL={summary['FAIL']} SKIP={summary['SKIP']}")
    return 1 if summary["FAIL"] > 0 else 0


if __name__ == "__main__":
    raise SystemExit(main())
