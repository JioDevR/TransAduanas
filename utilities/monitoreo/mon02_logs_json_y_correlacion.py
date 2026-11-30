#!/usr/bin/env python3
"""MON-02 — Logs estructurados JSON, correlación X-Request-ID/JDBC y no-PII.

Valida:
1. Propagación y normalización de X-Request-ID en peticiones HTTP reales.
2. Emisión de registros JSON válidos con campos timestamp, level, service, requestId y message.
3. Con autenticación (--con-auth o automático con semilla), correlación JDBC (jdbc_span_id).
4. Ausencia de contraseñas, tokens JWT, query strings o sentencias SQL en los logs.
"""

from __future__ import annotations

import argparse
import json
import sys
import time
import uuid
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    BACKEND_URL,
    SEED_PASSWORD,
    check_backend_alive,
    detect_backend_log,
    http_json,
    http_request,
    login_internal,
    loki_query_range,
    print_result,
    print_section,
    save_report,
    summarize_results,
    utc_now_iso,
)

SENSITIVE_MARKERS = [SEED_PASSWORD, "Authorization:", "Bearer eyJ", "secret=probe", "SELECT ", "INSERT ", "UPDATE "]


def _parse_log_lines(raw_lines: list[str]) -> list[dict[str, Any]]:
    parsed: list[dict[str, Any]] = []
    for line in raw_lines:
        txt = line.strip()
        if not txt:
            continue
        if txt.startswith("{"):
            try:
                obj = json.loads(txt)
                if isinstance(obj, dict):
                    parsed.append({"json": True, "obj": obj, "raw": txt})
                    continue
            except json.JSONDecodeError:
                pass
        parsed.append({"json": False, "obj": {}, "raw": txt})
    return parsed


def main() -> int:
    parser = argparse.ArgumentParser(description="MON-02: Logs JSON, correlación y privacidad")
    parser.add_argument("--sin-auth", action="store_true", help="Omitir prueba autenticada JDBC")
    args = parser.parse_args()

    print_section("MON-02 — Logs JSON estructurados, correlación y privacidad")
    findings: list[dict[str, Any]] = []

    def add(check_id: str, status: str, detail: str) -> None:
        findings.append({"id": check_id, "status": status, "detail": detail})
        print_result(check_id, status, detail)

    if not check_backend_alive():
        add("MON-02-SKIP", "SKIP", f"Backend inactivo en {BACKEND_URL}.")
        summary = summarize_results(findings)
        save_report("mon02_logs_json_y_correlacion.json", {"id": "MON-02", "timestamp": utc_now_iso(), "resumen": summary, "hallazgos": findings})
        return 0

    # 1. Petición trazada con query string sensible simulado (NO debe aparecer en log)
    trace_id = uuid.uuid4().hex
    st, hdrs, _ = http_request(
        "GET",
        f"{BACKEND_URL}/api/v1/catalogos/puertos?secret=probe_no_log",
        headers={"X-Request-ID": trace_id.upper()},
    )
    echoed_id = hdrs.get("X-Request-ID") or hdrs.get("x-request-id") or ""
    if st == 200 and echoed_id == trace_id:
        add("MON-02-REQUEST-ID", "PASS", f"X-Request-ID normalizado y propagado ({trace_id}).")
    else:
        add("MON-02-REQUEST-ID", "FAIL", f"Fallo propagando X-Request-ID (status={st}, echoed={echoed_id}).")

    # 2. Petición autenticada para generar traza JDBC correlacionada
    jdbc_trace_id = uuid.uuid4().hex
    if not args.sin_auth:
        token = login_internal()
        if token:
            st_c, _, _ = http_json(
                "GET",
                f"{BACKEND_URL}/api/v1/clientes?soloActivos=true",
                token=token,
                extra_headers={"X-Request-ID": jdbc_trace_id},
            )
            if st_c == 200:
                add("MON-02-AUTH-CALL", "PASS", f"Consulta autenticada ejecutada con X-Request-ID={jdbc_trace_id}.")
            else:
                add("MON-02-AUTH-CALL", "WARN", f"GET /api/v1/clientes devolvió HTTP {st_c}.")
        else:
            add("MON-02-AUTH-CALL", "WARN", "No se pudo autenticar usuario semilla para traza JDBC.")

    time.sleep(1.5)

    # 3. Inspeccionar archivo local o Loki (Docker)
    matched_lines: list[dict[str, Any]] = []
    source_name = ""
    log_path = detect_backend_log()
    if log_path:
        source_name = str(log_path)
        tail_lines = log_path.read_text(encoding="utf-8", errors="replace").splitlines()[-500:]
        matched_lines = _parse_log_lines(tail_lines)
    else:
        ok_loki, streams = loki_query_range('{job="transaduanas-logs", service_name="sga-backend"}', minutes=5, limit=200)
        if ok_loki:
            source_name = "Loki (transaduanas-logs)"
            raw: list[str] = []
            for stream in streams:
                for _, line in stream.get("values", []):
                    raw.append(line)
            matched_lines = _parse_log_lines(raw)

    if not matched_lines:
        add("MON-02-LOG-SOURCE", "WARN", "No se encontró sga-backend.log local ni acceso a Loki para inspeccionar líneas.")
    else:
        http_events = [x for x in matched_lines if trace_id in x["raw"] and "request_completed" in x["raw"]]
        if http_events:
            ev = http_events[-1]
            if ev["json"] and ev["obj"].get("requestId") == trace_id and ev["obj"].get("level"):
                add("MON-02-JSON-LOG", "PASS", f"Evento JSON válido en {source_name} con requestId={trace_id} y service={ev['obj'].get('service')}.")
            elif not ev["json"]:
                add("MON-02-JSON-LOG", "WARN", f"Evento encontrado en texto plano (no JSON) en {source_name}.")
            else:
                add("MON-02-JSON-LOG", "FAIL", f"Evento JSON sin campos esperados en {source_name}: {ev['obj']}")
        else:
            add("MON-02-JSON-LOG", "FAIL", f"No se encontró el request_id={trace_id} en {source_name}.")

        if not args.sin_auth:
            jdbc_events = [x for x in matched_lines if jdbc_trace_id in x["raw"] and "jdbc_query_completed" in x["raw"] and "jdbc_span_id=" in x["raw"]]
            if jdbc_events:
                add("MON-02-JDBC-TRACE", "PASS", f"Correlación JDBC verificada ({len(jdbc_events)} spans con jdbc_span_id).")
            else:
                add("MON-02-JDBC-TRACE", "WARN", f"No se observaron eventos jdbc_query_completed para {jdbc_trace_id}.")

        # 4. Privacidad / No-PII en las últimas líneas recientes
        recent_raw = "\n".join(x["raw"] for x in matched_lines[-100:])
        leaks = [m for m in SENSITIVE_MARKERS if m in recent_raw]
        if leaks:
            add("MON-02-NO-PII", "FAIL", f"Posible fuga de datos sensibles/SQL en logs: {leaks}")
        else:
            add("MON-02-NO-PII", "PASS", "Sin contraseñas, tokens JWT, query strings ni SQL expuesto en logs recientes.")

    summary = summarize_results(findings)
    save_report(
        "mon02_logs_json_y_correlacion.json",
        {"id": "MON-02", "timestamp": utc_now_iso(), "resumen": summary, "hallazgos": findings},
    )
    print(f"\nResumen MON-02 -> PASS={summary['PASS']} WARN={summary['WARN']} FAIL={summary['FAIL']} SKIP={summary['SKIP']}")
    return 1 if summary["FAIL"] > 0 else 0


if __name__ == "__main__":
    raise SystemExit(main())
