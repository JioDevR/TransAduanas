#!/usr/bin/env python3
"""Prueba de seguridad SEG-10: Carga Concurrente, Resiliencia y Rate Limiting.

Ejecuta ráfagas concurrentes con ThreadPoolExecutor sobre endpoints públicos y de
autenticación para medir latencias (min/avg/p95/max), tasa de errores 5xx y
presencia de controles HTTP 429 (Too Many Requests) frente a fuerza bruta/DoS.
"""

from __future__ import annotations

import argparse
import concurrent.futures
import json
import math
import sys
import time
from collections import Counter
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
    save_report,
)


def _record(
    results: list[dict[str, Any]],
    test_id: str,
    status: str,
    detail: str,
    extra: dict[str, Any] | None = None,
) -> None:
    print_result(test_id, status, detail)
    entry: dict[str, Any] = {"id": test_id, "estado": status, "detalle": detail}
    if extra:
        entry.update(extra)
    results.append(entry)


def _summarize(results: list[dict[str, Any]]) -> dict[str, int]:
    summary = {"PASS": 0, "FAIL": 0, "WARN": 0, "SKIP": 0}
    for item in results:
        estado = item.get("estado", "WARN")
        summary[estado] = summary.get(estado, 0) + 1
    return summary


def _percentile(sorted_values: list[float], pct: float) -> float:
    """Calcula el percentil solicitado sobre una lista ya ordenada."""
    if not sorted_values:
        return 0.0
    idx = max(0, min(len(sorted_values) - 1, math.ceil((pct / 100.0) * len(sorted_values)) - 1))
    return sorted_values[idx]


def _single_hit(
    method: str,
    url: str,
    headers: dict[str, str] | None,
    body: bytes | None,
    timeout: float,
) -> tuple[int, float]:
    """Ejecuta una petición individual retornando ``(status_code, latency_ms)``."""
    start = time.perf_counter()
    status, _, _ = http_request(method, url, headers=headers, body=body, timeout=timeout)
    latency_ms = (time.perf_counter() - start) * 1000.0
    return status, latency_ms


def _run_burst(
    name: str,
    method: str,
    url: str,
    total_requests: int,
    workers: int,
    headers: dict[str, str] | None = None,
    body: bytes | None = None,
    timeout: float = 10.0,
) -> dict[str, Any]:
    """Ejecuta una ráfaga concurrente y calcula métricas de latencia y errores."""
    latencies: list[float] = []
    status_counts: Counter[int] = Counter()

    wall_start = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=max(1, workers)) as executor:
        futures = [
            executor.submit(_single_hit, method, url, headers, body, timeout)
            for _ in range(total_requests)
        ]
        for fut in concurrent.futures.as_completed(futures):
            status, latency_ms = fut.result()
            status_counts[status] += 1
            latencies.append(latency_ms)
    wall_elapsed_s = max(0.001, time.perf_counter() - wall_start)

    latencies.sort()
    count = len(latencies)
    errors_5xx = sum(cnt for code, cnt in status_counts.items() if code >= 500)
    errors_net = status_counts.get(0, 0)
    total_errors = errors_5xx + errors_net
    error_rate_pct = (total_errors / total_requests * 100.0) if total_requests > 0 else 0.0
    rate_limited_429 = status_counts.get(429, 0)

    return {
        "escenario": name,
        "metodo": method,
        "url": url,
        "requests": total_requests,
        "workers": workers,
        "duracion_total_s": round(wall_elapsed_s, 3),
        "rps_aprox": round(total_requests / wall_elapsed_s, 2),
        "latencia_ms": {
            "min": round(latencies[0], 2) if count else 0.0,
            "avg": round(sum(latencies) / count, 2) if count else 0.0,
            "p95": round(_percentile(latencies, 95.0), 2),
            "max": round(latencies[-1], 2) if count else 0.0,
        },
        "codigos_http": {str(k): v for k, v in sorted(status_counts.items())},
        "errores_5xx": errors_5xx,
        "errores_red": errors_net,
        "tasa_error_pct": round(error_rate_pct, 2),
        "respuestas_429": rate_limited_429,
    }


def run_checks(
    base_url: str = BACKEND_URL,
    workers: int = 20,
    requests_count: int = 100,
) -> dict[str, Any]:
    """Ejecuta las pruebas de carga y resiliencia DoS."""
    results: list[dict[str, Any]] = []
    metrics: list[dict[str, Any]] = []
    base = base_url.rstrip("/")

    print_section(f"SEG-10: Carga Concurrente y Resiliencia (workers={workers}, requests={requests_count})")

    if not check_backend_alive(base):
        _record(results, "SEG10-CONN", "SKIP", f"Backend no disponible en {base}; pruebas omitidas.")
        report = {
            "script": "seg10_carga_resiliencia.py",
            "target": base,
            "config": {"workers": workers, "requests": requests_count},
            "metricas": metrics,
            "resumen": _summarize(results),
            "resultados": results,
        }
        save_report("seg10_carga_resiliencia.json", report)
        return report

    # Escenario 1: GET /api/v1/health
    m_health = _run_burst(
        name="HEALTH",
        method="GET",
        url=f"{base}/api/v1/health",
        total_requests=requests_count,
        workers=workers,
    )
    metrics.append(m_health)
    health_status = "PASS" if m_health["tasa_error_pct"] == 0.0 else (
        "WARN" if m_health["tasa_error_pct"] < 5.0 else "FAIL"
    )
    _record(
        results,
        "LOAD-HEALTH",
        health_status,
        (
            f"/api/v1/health: {requests_count} reqs | p95={m_health['latencia_ms']['p95']}ms | "
            f"avg={m_health['latencia_ms']['avg']}ms | 5xx/net={m_health['tasa_error_pct']}%"
        ),
        m_health,
    )

    # Escenario 2: GET /api/v1/catalogos/bancos
    m_bancos = _run_burst(
        name="CATALOGOS_BANCOS",
        method="GET",
        url=f"{base}/api/v1/catalogos/bancos",
        total_requests=requests_count,
        workers=workers,
    )
    metrics.append(m_bancos)
    bancos_status = "PASS" if m_bancos["tasa_error_pct"] == 0.0 else (
        "WARN" if m_bancos["tasa_error_pct"] < 5.0 else "FAIL"
    )
    _record(
        results,
        "LOAD-CATALOGOS-BANCOS",
        bancos_status,
        (
            f"/api/v1/catalogos/bancos: {requests_count} reqs | p95={m_bancos['latencia_ms']['p95']}ms | "
            f"avg={m_bancos['latencia_ms']['avg']}ms | 5xx/net={m_bancos['tasa_error_pct']}%"
        ),
        m_bancos,
    )

    # Escenario 3: Ráfaga controlada de login inválido para verificar rate limiting (429)
    login_burst_count = min(requests_count, 50)
    login_body = json.dumps({
        "username": "seg10_rate_limit_probe",
        "password": "InvalidPassword#2026",
    }).encode("utf-8")
    m_login = _run_burst(
        name="AUTH_LOGIN_BURST",
        method="POST",
        url=f"{base}/api/v1/auth/login",
        total_requests=login_burst_count,
        workers=min(workers, 15),
        headers={"Content-Type": "application/json"},
        body=login_body,
    )
    metrics.append(m_login)

    if m_login["errores_5xx"] > 0 or m_login["errores_red"] > 0:
        _record(
            results,
            "LOAD-AUTH-RESILIENCE",
            "FAIL",
            (
                f"Ráfaga /api/v1/auth/login produjo errores 5xx/red "
                f"({m_login['errores_5xx']} 5xx, {m_login['errores_red']} red)."
            ),
            m_login,
        )
    else:
        _record(
            results,
            "LOAD-AUTH-RESILIENCE",
            "PASS",
            (
                f"Ráfaga /api/v1/auth/login sin errores 5xx "
                f"(códigos={m_login['codigos_http']}, p95={m_login['latencia_ms']['p95']}ms)."
            ),
            m_login,
        )

    if m_login["respuestas_429"] > 0:
        _record(
            results,
            "RATELIMIT-AUTH-429",
            "PASS",
            f"Rate limiting activo en /api/v1/auth/login: {m_login['respuestas_429']} respuestas HTTP 429.",
            {"respuestas_429": m_login["respuestas_429"]},
        )
    else:
        _record(
            results,
            "RATELIMIT-AUTH-429",
            "WARN",
            (
                f"No se detectó HTTP 429 tras {login_burst_count} intentos concurrentes inválidos en "
                f"/api/v1/auth/login (códigos={m_login['codigos_http']})."
            ),
            {"codigos_http": m_login["codigos_http"]},
        )

    report = {
        "script": "seg10_carga_resiliencia.py",
        "target": base,
        "config": {"workers": workers, "requests": requests_count},
        "metricas": metrics,
        "resumen": _summarize(results),
        "resultados": results,
    }
    report_path = save_report("seg10_carga_resiliencia.json", report)
    print(f"\nReporte guardado en: {report_path}")
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description="SEG-10: Carga concurrente, resiliencia y rate limiting.")
    parser.add_argument("--url", default=BACKEND_URL, help="URL base del backend SGA")
    parser.add_argument("--workers", type=int, default=20, help="Hilos concurrentes (default: 20)")
    parser.add_argument("--requests", type=int, default=100, help="Total de peticiones por escenario (default: 100)")
    args = parser.parse_args()

    report = run_checks(base_url=args.url, workers=max(1, args.workers), requests_count=max(1, args.requests))
    return 1 if report["resumen"].get("FAIL", 0) > 0 else 0


if __name__ == "__main__":
    sys.exit(main())
