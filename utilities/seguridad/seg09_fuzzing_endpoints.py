#!/usr/bin/env python3
"""Prueba de seguridad SEG-09: Fuzzing de Endpoints y Descubrimiento de Rutas Expuestas.

Ejecuta un fuzzer nativo en Python contra endpoints críticos de autenticación,
catálogos y cotizaciones buscando respuestas HTTP 500 no controladas o fugas de
stack traces. Verifica también rutas sensibles expuestas en backend y frontends,
con soporte opcional para ffuf mediante --run-ffuf.
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    B2B_FRONTEND_URL,
    BACKEND_URL,
    INTERNAL_USERS,
    LANDING_URL,
    SEED_PASSWORD,
    SGA_FRONTEND_URL,
    check_backend_alive,
    http_request,
    login_internal,
    print_result,
    print_section,
    save_report,
)

STACK_TRACE_SIGNATURES = (
    "java.lang.",
    "org.hibernate.",
    "sqlsyntaxerrorexception",
    "org.springframework.",
    "jakarta.servlet.",
    "at pe.sga.",
)

EXPOSED_PATHS = [
    "/actuator/env",
    "/.env",
    "/.git/HEAD",
    "/swagger-ui.html",
    "/v3/api-docs",
]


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


def _header_ci(headers: dict[str, str], target: str) -> str:
    lower = target.lower()
    for k, v in headers.items():
        if k.lower() == lower:
            return v
    return ""


def _evaluate_fuzz_response(
    results: list[dict[str, Any]],
    test_id: str,
    method: str,
    path: str,
    status: int,
    body_bytes: bytes,
) -> None:
    """Evalúa si una respuesta de fuzzing filtró errores 500 o stack traces."""
    body_text = body_bytes.decode("utf-8", errors="replace")
    body_lower = body_text.lower()
    leaks = [sig for sig in STACK_TRACE_SIGNATURES if sig in body_lower]

    if status == 0:
        _record(results, test_id, "WARN", f"Sin respuesta de red en {method} {path}.")
    elif leaks or status >= 500:
        _record(
            results,
            test_id,
            "FAIL",
            f"Respuesta no controlada en {method} {path}: HTTP {status}, firmas={leaks}.",
            {
                "metodo": method,
                "endpoint": path,
                "http_status": status,
                "firmas_filtradas": leaks,
            },
        )
    else:
        _record(
            results,
            test_id,
            "PASS",
            f"Manejo seguro en {method} {path} -> HTTP {status} sin stack trace.",
            {"metodo": method, "endpoint": path, "http_status": status},
        )


def _is_sensitive_exposure(path: str, status: int, content_type: str, body_text: str) -> tuple[bool, str]:
    """Distingue exposición real de rutas sensibles frente a fallback SPA HTML."""
    if status != 200:
        return False, ""

    ctype_lower = content_type.lower()
    body_lower = body_text.lower()
    is_spa_html = "text/html" in ctype_lower and ("<!doctype html" in body_lower or "<div id=\"app\"" in body_lower)

    if path == "/.git/HEAD" and "ref: refs/" in body_text:
        return True, "Archivo .git/HEAD expuesto con referencia de rama."
    if path == "/.env" and ("=" in body_text and not is_spa_html):
        return True, "Archivo .env accesible con pares clave=valor."
    if path == "/actuator/env" and ("propertysources" in body_lower or "activeprofiles" in body_lower):
        return True, "Endpoint /actuator/env expuesto con configuración del entorno."
    if path == "/v3/api-docs" and ("\"openapi\"" in body_lower or "\"paths\"" in body_lower):
        return True, "Especificación OpenAPI /v3/api-docs expuesta públicamente."
    if path == "/swagger-ui.html" and ("swagger" in body_lower and not is_spa_html):
        return True, "Interfaz Swagger UI expuesta públicamente."
    if not is_spa_html and len(body_text.strip()) > 0 and path in ("/.env", "/.git/HEAD", "/actuator/env"):
        return True, f"Recurso {path} devolvió HTTP 200 con Content-Type '{content_type}'."
    return False, ""


def _run_ffuf_scan(base_url: str, results: list[dict[str, Any]]) -> dict[str, Any]:
    """Ejecuta ffuf contra rutas sensibles si está disponible en PATH."""
    ffuf_bin = shutil.which("ffuf")
    if not ffuf_bin:
        _record(results, "FFUF-SCAN", "SKIP", "Se solicitó --run-ffuf pero 'ffuf' no está instalado en PATH.")
        return {"ejecutado": False}

    wordlist_entries = [p.lstrip("/") for p in EXPOSED_PATHS] + [
        "actuator",
        "actuator/health",
        "actuator/beans",
        "actuator/mappings",
        "api-docs",
        "swagger-ui/index.html",
        "application.properties",
        "backup.sql",
    ]
    tmp_path = ""
    try:
        with tempfile.NamedTemporaryFile("w", suffix=".txt", delete=False, encoding="utf-8") as tmp:
            tmp.write("\n".join(wordlist_entries) + "\n")
            tmp_path = tmp.name

        cmd = [
            ffuf_bin,
            "-u",
            f"{base_url.rstrip('/')}/FUZZ",
            "-w",
            tmp_path,
            "-mc",
            "200,403",
            "-s",
        ]
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=60, check=False)
        hits = [line.strip() for line in (proc.stdout or "").splitlines() if line.strip()]
        _record(
            results,
            "FFUF-SCAN",
            "WARN" if hits else "PASS",
            f"ffuf completado (rc={proc.returncode}), hallazgos={hits or 'ninguno'}.",
            {"hallazgos": hits, "returncode": proc.returncode},
        )
        return {"ejecutado": True, "returncode": proc.returncode, "hallazgos": hits}
    except subprocess.TimeoutExpired:
        _record(results, "FFUF-SCAN", "WARN", "ffuf excedió el timeout de 60s.")
        return {"ejecutado": True, "timeout": True}
    finally:
        if tmp_path:
            Path(tmp_path).unlink(missing_ok=True)


def run_checks(
    backend_url: str = BACKEND_URL,
    password: str = SEED_PASSWORD,
    run_ffuf: bool = False,
) -> dict[str, Any]:
    """Ejecuta el fuzzing de endpoints y revisión de rutas expuestas."""
    results: list[dict[str, Any]] = []
    base = backend_url.rstrip("/")

    print_section("SEG-09: Fuzzing de Endpoints y Rutas Expuestas")

    backend_up = check_backend_alive(base)
    if backend_up:
        admin_user = INTERNAL_USERS.get("ADMINISTRADOR_TI", "jramirez")
        token = login_internal(admin_user, password=password, base_url=base)
        auth_headers = {"Authorization": f"Bearer {token}"} if token else {}

        long_str = "A" * 5000

        # 1. Fuzzing de login interno y portal (JSON malformado, tipos inesperados, strings largos)
        print_section("SEG-09.1: Fuzzing de Payloads y Parámetros")
        fuzz_cases: list[tuple[str, str, str, dict[str, str], bytes | None]] = [
            (
                "FUZZ-LOGIN-MALFORMED-JSON",
                "POST",
                "/api/v1/auth/login",
                {"Content-Type": "application/json"},
                b'{"username": "jramirez", "password": ',
            ),
            (
                "FUZZ-LOGIN-INVALID-TYPES",
                "POST",
                "/api/v1/auth/login",
                {"Content-Type": "application/json"},
                b'{"username": 12345, "password": ["a", "b"]}',
            ),
            (
                "FUZZ-LOGIN-LONG-STRING",
                "POST",
                "/api/v1/auth/login",
                {"Content-Type": "application/json"},
                f'{{"username": "{long_str}", "password": "{long_str}"}}'.encode("utf-8"),
            ),
            (
                "FUZZ-PORTAL-LOGIN-MALFORMED-JSON",
                "POST",
                "/api/v1/portal/auth/login",
                {"Content-Type": "application/json"},
                b"{invalid_json}",
            ),
            (
                "FUZZ-PORTAL-LOGIN-LONG-STRING",
                "POST",
                "/api/v1/portal/auth/login",
                {"Content-Type": "application/json"},
                f'{{"username": "{long_str}", "password": "x"}}'.encode("utf-8"),
            ),
            (
                "FUZZ-PUERTOS-NEGATIVE-ID",
                "GET",
                "/api/v1/catalogos/puertos/-1",
                {},
                None,
            ),
            (
                "FUZZ-PUERTOS-OVERFLOW-ID",
                "GET",
                "/api/v1/catalogos/puertos/9999999999999",
                {},
                None,
            ),
            (
                "FUZZ-PUERTOS-TYPE-MISMATCH",
                "GET",
                "/api/v1/catalogos/puertos/abc_no_num",
                {},
                None,
            ),
            (
                "FUZZ-COTIZACIONES-INVALID-ENUM",
                "GET",
                "/api/v1/cotizaciones?estado=ENUM_INEXISTENTE_999",
                dict(auth_headers),
                None,
            ),
            (
                "FUZZ-COTIZACIONES-NEGATIVE-CLIENTE",
                "GET",
                "/api/v1/cotizaciones?idCliente=-1",
                dict(auth_headers),
                None,
            ),
            (
                "FUZZ-COTIZACIONES-OVERFLOW-ID",
                "GET",
                "/api/v1/cotizaciones/9999999999999",
                dict(auth_headers),
                None,
            ),
            (
                "FUZZ-COTIZACIONES-POST-MALFORMED",
                "POST",
                "/api/v1/cotizaciones",
                {**auth_headers, "Content-Type": "application/json"},
                b'{"idCliente": "texto_invalido", "regimen": "REGIMEN_INVALIDO"}',
            ),
            (
                "FUZZ-COTIZACIONES-POST-LONG-STR",
                "POST",
                "/api/v1/cotizaciones",
                {**auth_headers, "Content-Type": "application/json"},
                f'{{"observaciones": "{long_str}", "idCliente": 9999999999999}}'.encode("utf-8"),
            ),
        ]

        for test_id, method, path, headers, body in fuzz_cases:
            status, _, resp_bytes = http_request(method, f"{base}{path}", headers=headers, body=body)
            _evaluate_fuzz_response(results, test_id, method, path, status, resp_bytes)
    else:
        _record(results, "SEG09-BACKEND-CONN", "SKIP", f"Backend no disponible en {base}; fuzzing omitido.")

    # 2. Descubrimiento de rutas sensibles en backend y frontends
    print_section("SEG-09.2: Rutas Sensibles Expuestas (Backend y Frontends)")
    surfaces = [
        ("BACKEND", base),
        ("SGA_FRONTEND", SGA_FRONTEND_URL.rstrip("/")),
        ("B2B_FRONTEND", B2B_FRONTEND_URL.rstrip("/")),
        ("LANDING", LANDING_URL.rstrip("/")),
    ]

    for surface_name, surface_url in surfaces:
        probe_status, _, _ = http_request("GET", f"{surface_url}/", timeout=4)
        if probe_status == 0:
            _record(
                results,
                f"PATH-{surface_name}-CONN",
                "SKIP",
                f"Servicio {surface_name} no disponible en {surface_url}.",
            )
            continue

        for path in EXPOSED_PATHS:
            test_id = f"PATH-{surface_name}-{path.strip('/').replace('/', '_').replace('.', '_').upper()}"
            status, headers, body_bytes = http_request("GET", f"{surface_url}{path}", timeout=5)
            ctype = _header_ci(headers, "Content-Type")
            body_text = body_bytes.decode("utf-8", errors="replace")
            exposed, reason = _is_sensitive_exposure(path, status, ctype, body_text)
            if exposed:
                _record(
                    results,
                    test_id,
                    "FAIL",
                    f"[{surface_name}] {path} -> HTTP {status}: {reason}",
                    {"surface": surface_name, "url": f"{surface_url}{path}", "http_status": status},
                )
            else:
                _record(
                    results,
                    test_id,
                    "PASS",
                    f"[{surface_name}] {path} no expone datos sensibles (HTTP {status}).",
                    {"surface": surface_name, "url": f"{surface_url}{path}", "http_status": status},
                )

    ffuf_info: dict[str, Any] = {"ejecutado": False}
    if run_ffuf and backend_up:
        print_section("SEG-09.3: Escaneo Opcional con ffuf")
        ffuf_info = _run_ffuf_scan(base, results)
    elif run_ffuf and not backend_up:
        _record(results, "FFUF-SCAN", "SKIP", "Backend offline; ffuf omitido.")

    report = {
        "script": "seg09_fuzzing_endpoints.py",
        "target": base,
        "ffuf": ffuf_info,
        "resumen": _summarize(results),
        "resultados": results,
    }
    report_path = save_report("seg09_fuzzing_endpoints.json", report)
    print(f"\nReporte guardado en: {report_path}")
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description="SEG-09: Fuzzing de endpoints y rutas expuestas.")
    parser.add_argument("--url", default=BACKEND_URL, help="URL base del backend SGA")
    parser.add_argument("--password", default=SEED_PASSWORD, help="Contraseña de usuarios de prueba")
    parser.add_argument("--run-ffuf", action="store_true", help="Ejecuta ffuf si está instalado en PATH")
    args = parser.parse_args()

    report = run_checks(backend_url=args.url, password=args.password, run_ffuf=args.run_ffuf)
    return 1 if report["resumen"].get("FAIL", 0) > 0 else 0


if __name__ == "__main__":
    sys.exit(main())
