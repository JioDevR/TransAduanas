#!/usr/bin/env python3
"""SEG-04: Verificación de Cabeceras de Seguridad HTTP y Política CORS.

Inspecciona los frontends (SGA, B2B, Landing) y el backend API en busca de
cabeceras de endurecimiento HTTP, fuga de versión en 'Server' y posibles
configuraciones inseguras de CORS ante orígenes no confiables.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    B2B_FRONTEND_URL,
    BACKEND_URL,
    LANDING_URL,
    SGA_FRONTEND_URL,
    http_request,
    print_result,
    print_section,
    save_report,
)

SECURITY_HEADERS = (
    "content-security-policy",
    "x-frame-options",
    "x-content-type-options",
    "referrer-policy",
    "strict-transport-security",
)

MALICIOUS_ORIGIN = "https://atacante.example"


def _lower_headers(headers: dict[str, str]) -> dict[str, str]:
    """Normaliza los nombres de cabeceras HTTP a minúsculas."""
    return {k.lower(): v for k, v in headers.items()}


def _has_version_leakage(server_header: str) -> bool:
    """Detecta si el encabezado Server expone números de versión (ej. nginx/1.25.3)."""
    if not server_header:
        return False
    return bool(re.search(r"/\d+\.\d+", server_header))


def check_endpoint_headers(name: str, url: str) -> dict[str, Any]:
    """Evalúa cabeceras de seguridad HTTP y exposición de versión en un endpoint."""
    status, raw_headers, _ = http_request("GET", url, timeout=6)
    if status == 0:
        print_result(f"HDR-{name}", "SKIP", f"Servicio fuera de línea o inaccesible ({url})")
        return {
            "name": name,
            "url": url,
            "status": "SKIP",
            "http_status": 0,
            "present_headers": {},
            "missing_headers": list(SECURITY_HEADERS),
            "server_header": None,
            "server_version_leak": False,
        }

    headers = _lower_headers(raw_headers)
    present: dict[str, str] = {}
    missing: list[str] = []

    for hdr in SECURITY_HEADERS:
        if hdr in headers and headers[hdr].strip():
            present[hdr] = headers[hdr].strip()
        else:
            missing.append(hdr)

    server_val = headers.get("server", "")
    powered_by = headers.get("x-powered-by", "")
    version_leak = _has_version_leakage(server_val)

    # HSTS solo es exigible bajo HTTPS; en HTTP local se reporta como ausencia informativa
    is_https = url.lower().startswith("https://")
    critical_missing = [h for h in missing if is_https or h != "strict-transport-security"]

    if not critical_missing and not version_leak and not powered_by:
        result_status = "PASS"
        detail = f"HTTP {status} - Todas las cabeceras evaluadas presentes sin fuga de versión"
    else:
        result_status = "WARN"
        notes: list[str] = []
        if missing:
            notes.append(f"faltantes={','.join(missing)}")
        if version_leak:
            notes.append(f"Server expone versión ({server_val})")
        if powered_by:
            notes.append(f"X-Powered-By expuesto ({powered_by})")
        detail = f"HTTP {status} - " + "; ".join(notes)

    print_result(f"HDR-{name}", result_status, f"{url} -> {detail}")
    return {
        "name": name,
        "url": url,
        "status": result_status,
        "http_status": status,
        "present_headers": present,
        "missing_headers": missing,
        "server_header": server_val or None,
        "x_powered_by": powered_by or None,
        "server_version_leak": version_leak,
    }


def check_cors_endpoint(name: str, url: str) -> dict[str, Any]:
    """Envía OPTIONS y GET con Origin no confiable para validar la política CORS."""
    preflight_headers = {
        "Origin": MALICIOUS_ORIGIN,
        "Access-Control-Request-Method": "GET",
        "Access-Control-Request-Headers": "Authorization, Content-Type",
    }
    opt_status, opt_raw, _ = http_request("OPTIONS", url, headers=preflight_headers, timeout=6)
    get_status, get_raw, _ = http_request("GET", url, headers={"Origin": MALICIOUS_ORIGIN}, timeout=6)

    if opt_status == 0 and get_status == 0:
        print_result(f"CORS-{name}", "SKIP", f"Backend fuera de línea ({url})")
        return {
            "name": name,
            "url": url,
            "status": "SKIP",
            "malicious_origin": MALICIOUS_ORIGIN,
            "options": {"http_status": 0},
            "get": {"http_status": 0},
        }

    opt_hdrs = _lower_headers(opt_raw)
    get_hdrs = _lower_headers(get_raw)

    def _inspect(hdrs: dict[str, str]) -> tuple[bool, bool, str, str]:
        acao = hdrs.get("access-control-allow-origin", "").strip()
        acac = hdrs.get("access-control-allow-credentials", "").strip().lower()
        reflected = acao == MALICIOUS_ORIGIN
        wildcard_with_creds = acao == "*" and acac == "true"
        return reflected, wildcard_with_creds, acao, acac

    opt_reflected, opt_wc_creds, opt_acao, opt_acac = _inspect(opt_hdrs)
    get_reflected, get_wc_creds, get_acao, get_acac = _inspect(get_hdrs)

    if opt_wc_creds or get_wc_creds or (
        (opt_reflected and opt_acac == "true") or (get_reflected and get_acac == "true")
    ):
        status = "FAIL"
        detail = (
            f"Origen malicioso reflejado con credenciales habilitadas "
            f"(OPTIONS ACAO='{opt_acao}', GET ACAO='{get_acao}')"
        )
    elif opt_reflected or get_reflected:
        status = "FAIL"
        detail = f"Origen no confiable reflejado en ACAO (OPTIONS='{opt_acao}', GET='{get_acao}')"
    elif opt_acao == "*" or get_acao == "*":
        status = "WARN"
        detail = f"Política CORS comodín '*' detectada sin credenciales (OPTIONS HTTP {opt_status}, GET HTTP {get_status})"
    else:
        status = "PASS"
        detail = (
            f"Origen '{MALICIOUS_ORIGIN}' rechazado/no reflejado "
            f"(OPTIONS HTTP {opt_status}, GET HTTP {get_status})"
        )

    print_result(f"CORS-{name}", status, f"{url} -> {detail}")
    return {
        "name": name,
        "url": url,
        "status": status,
        "malicious_origin": MALICIOUS_ORIGIN,
        "options": {
            "http_status": opt_status,
            "access_control_allow_origin": opt_acao or None,
            "access_control_allow_credentials": opt_acac or None,
        },
        "get": {
            "http_status": get_status,
            "access_control_allow_origin": get_acao or None,
            "access_control_allow_credentials": get_acac or None,
        },
    }


def main() -> int:
    """Punto de entrada principal de SEG-04."""
    print_section("SEG-04: Cabeceras de Seguridad HTTP y Validación CORS")

    header_targets = [
        ("SGA_FRONTEND", SGA_FRONTEND_URL),
        ("B2B_FRONTEND", B2B_FRONTEND_URL),
        ("LANDING", LANDING_URL),
        ("BACKEND_HEALTH", f"{BACKEND_URL.rstrip('/')}/api/v1/health"),
    ]
    header_results = [check_endpoint_headers(name, url) for name, url in header_targets]

    print_section("SEG-04: Pruebas CORS con Origen Malicioso")
    cors_targets = [
        ("HEALTH", f"{BACKEND_URL.rstrip('/')}/api/v1/health"),
        ("CATALOGO_BANCOS", f"{BACKEND_URL.rstrip('/')}/api/v1/catalogos/bancos"),
    ]
    cors_results = [check_cors_endpoint(name, url) for name, url in cors_targets]

    all_statuses = [r["status"] for r in header_results + cors_results]
    summary = {
        "pass": all_statuses.count("PASS"),
        "warn": all_statuses.count("WARN"),
        "fail": all_statuses.count("FAIL"),
        "skip": all_statuses.count("SKIP"),
    }

    report_path = save_report(
        "seg04_cabeceras_y_cors.json",
        {
            "test_suite": "SEG-04",
            "summary": summary,
            "headers": header_results,
            "cors": cors_results,
        },
    )
    print(f"\nResumen: {summary}")
    print(f"Reporte guardado en: {report_path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
