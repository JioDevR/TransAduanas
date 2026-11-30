#!/usr/bin/env python3
"""SEG-05: Pruebas de Seguridad de JWT, Autenticación, Rate Limiting y Actuator.

Verifica contra el backend en ejecución:
  1. Protección sin token en /api/v1/usuarios (espera HTTP 401).
  2. Rechazo de tokens JWT manipulados (alg:none, firma corrupta, cabecera malformada).
  3. Sonda controlada de fuerza bruta (8 intentos fallidos rápidos) en login interno y portal.
  4. Exposición indebida de endpoints de Spring Boot Actuator en el puerto público.
"""

from __future__ import annotations

import base64
import json
import os
import sys
from pathlib import Path
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import (  # noqa: E402
    BACKEND_URL,
    INTERNAL_USERS,
    check_backend_alive,
    http_json,
    login_internal,
    print_result,
    print_section,
    save_report,
)


def _b64url(data: bytes) -> str:
    """Codifica bytes en Base64URL sin relleno '='."""
    return base64.urlsafe_b64encode(data).decode("ascii").rstrip("=")


def _build_alg_none_jwt() -> str:
    """Construye un JWT forjado con algoritmo 'none' y firma vacía."""
    header = _b64url(json.dumps({"alg": "none", "typ": "JWT"}, separators=(",", ":")).encode("utf-8"))
    payload = _b64url(
        json.dumps(
            {
                "sub": INTERNAL_USERS["ADMINISTRADOR_TI"],
                "role": "ADMINISTRADOR_TI",
                "exp": 9999999999,
            },
            separators=(",", ":"),
        ).encode("utf-8")
    )
    return f"{header}.{payload}."


def _corrupt_jwt_signature(token: str) -> str:
    """Corrompe los últimos caracteres de la firma de un JWT válido o sintético."""
    parts = token.split(".")
    if len(parts) != 3 or not parts[2]:
        header = _b64url(json.dumps({"alg": "HS256", "typ": "JWT"}, separators=(",", ":")).encode("utf-8"))
        payload = _b64url(json.dumps({"sub": "jramirez", "exp": 9999999999}, separators=(",", ":")).encode("utf-8"))
        return f"{header}.{payload}.firma_corrupta_invalida_123456"

    sig = parts[2]
    replacement = "B" if sig[-1] != "B" else "C"
    corrupted_sig = sig[:-4] + (replacement * min(4, len(sig)))
    return f"{parts[0]}.{parts[1]}.{corrupted_sig}"


def test_jwt_enforcement(base_url: str) -> list[dict[str, Any]]:
    """Valida que /api/v1/usuarios rechace peticiones sin token o con JWT inválidos."""
    target_url = f"{base_url.rstrip('/')}/api/v1/usuarios"
    results: list[dict[str, Any]] = []

    real_token = login_internal(INTERNAL_USERS["ADMINISTRADOR_TI"], base_url=base_url)
    corrupted_token = _corrupt_jwt_signature(real_token or "")
    corrupted_source = "token_real_corrompido" if real_token else "token_sintetico_corrompido"

    cases = [
        ("JWT-NO-TOKEN", "Petición sin cabecera Authorization", None),
        ("JWT-ALG-NONE", "JWT forjado con alg=none", _build_alg_none_jwt()),
        ("JWT-BAD-SIG", f"JWT con firma corrupta ({corrupted_source})", corrupted_token),
        (
            "JWT-MALFORMED-HDR",
            "JWT con cabecera Base64 malformada",
            "!!!cabecera_invalida!!!.eyJzdWIiOiJ0ZXN0In0.invalido",
        ),
    ]

    for test_id, description, token in cases:
        status_code, _, body = http_json("GET", target_url, token=token, timeout=6)
        if status_code == 401:
            result_status = "PASS"
            detail = f"{description} -> HTTP 401 rechazado correctamente"
        elif 200 <= status_code < 300:
            result_status = "FAIL"
            detail = f"{description} -> HTTP {status_code} (CRÍTICO: acceso permitido sin JWT válido)"
        elif status_code == 0:
            result_status = "SKIP"
            detail = f"{description} -> Sin conexión con {target_url}"
        else:
            result_status = "WARN"
            detail = f"{description} -> HTTP {status_code} (se esperaba 401)"

        print_result(test_id, result_status, detail)
        results.append(
            {
                "test_id": test_id,
                "description": description,
                "url": target_url,
                "http_status": status_code,
                "expected_status": 401,
                "status": result_status,
                "response_excerpt": str(body)[:160],
            }
        )

    return results


def test_rate_limit(base_url: str, attempts: int = 8) -> list[dict[str, Any]]:
    """Realiza 8 intentos rápidos inválidos en login interno y portal para medir throttling."""
    probe_internal = os.getenv("SEG_PROBE_INTERNAL_USER", "seg_probe_ratelimit")
    probe_portal = os.getenv("SEG_PROBE_PORTAL_USER", "20999999999")

    endpoints = [
        ("RATE-LOGIN-INTERNAL", f"{base_url.rstrip('/')}/api/v1/auth/login", probe_internal),
        ("RATE-LOGIN-PORTAL", f"{base_url.rstrip('/')}/api/v1/portal/auth/login", probe_portal),
    ]

    results: list[dict[str, Any]] = []
    for test_id, url, probe_user in endpoints:
        statuses: list[int] = []
        lockout_detected = False

        for idx in range(attempts):
            code, _, body = http_json(
                "POST",
                url,
                payload={"username": probe_user, "password": f"ClaveInvalida!{idx}"},
                timeout=6,
            )
            statuses.append(code)
            body_text = json.dumps(body, ensure_ascii=False).lower() if isinstance(body, (dict, list)) else str(body).lower()
            if code in (423, 429) or any(kw in body_text for kw in ("bloquead", "locked", "demasiados intentos", "rate limit", "too many")):
                lockout_detected = True

        if all(s == 0 for s in statuses):
            result_status = "SKIP"
            detail = f"Sin conexión con {url}"
        elif 429 in statuses or lockout_detected:
            result_status = "PASS"
            detail = f"Throttling/bloqueo activado tras {attempts} intentos rápidos: códigos={statuses}"
        else:
            result_status = "WARN"
            detail = (
                f"Sin limitación (HTTP 429) ni bloqueo tras {attempts} intentos rápidos "
                f"(usuario sonda='{probe_user}', códigos={statuses})"
            )

        print_result(test_id, result_status, detail)
        results.append(
            {
                "test_id": test_id,
                "url": url,
                "probe_username": probe_user,
                "attempts": attempts,
                "http_statuses": statuses,
                "throttling_or_lockout_detected": 429 in statuses or lockout_detected,
                "status": result_status,
            }
        )

    return results


def test_actuator_exposure(base_url: str) -> list[dict[str, Any]]:
    """Verifica que endpoints sensibles de Actuator no estén expuestos en el puerto público."""
    endpoints = [
        ("ACT-ENV", "/actuator/env", True),
        ("ACT-HEAPDUMP", "/actuator/heapdump", True),
        ("ACT-BEANS", "/actuator/beans", True),
        ("ACT-HEALTH", "/actuator/health", False),
    ]

    results: list[dict[str, Any]] = []
    for test_id, path, is_sensitive in endpoints:
        url = f"{base_url.rstrip('/')}{path}"
        status_code, _, _ = http_json("GET", url, timeout=6)

        if status_code == 0:
            result_status = "SKIP"
            detail = f"Sin conexión con {url}"
        elif status_code in (401, 403, 404):
            result_status = "PASS"
            detail = f"{path} protegido/no expuesto en puerto público (HTTP {status_code})"
        elif status_code == 200 and is_sensitive:
            result_status = "FAIL"
            detail = f"{path} EXPUESTO públicamente con HTTP 200 (fuga de configuración/memoria)"
        elif status_code == 200:
            result_status = "WARN"
            detail = f"{path} responde HTTP 200 en puerto público (verificar si solo debe exponerse en puerto de monitoreo)"
        else:
            result_status = "WARN"
            detail = f"{path} respondió HTTP {status_code} inesperado"

        print_result(test_id, result_status, detail)
        results.append(
            {
                "test_id": test_id,
                "path": path,
                "url": url,
                "sensitive": is_sensitive,
                "http_status": status_code,
                "status": result_status,
            }
        )

    return results


def main() -> int:
    """Punto de entrada principal de SEG-05."""
    print_section("SEG-05: Seguridad JWT, Fuerza Bruta y Exposición Actuator")

    if not check_backend_alive(BACKEND_URL):
        msg = f"Backend no disponible en {BACKEND_URL}/api/v1/health; pruebas dinámicas omitidas."
        print_result("SEG05-BACKEND", "SKIP", msg)
        report_path = save_report(
            "seg05_jwt_y_autenticacion.json",
            {
                "test_suite": "SEG-05",
                "backend_url": BACKEND_URL,
                "backend_alive": False,
                "summary": {"pass": 0, "warn": 0, "fail": 0, "skip": 1},
                "note": msg,
                "jwt_tests": [],
                "rate_limit_tests": [],
                "actuator_tests": [],
            },
        )
        print(f"\nReporte guardado en: {report_path}")
        return 0

    jwt_results = test_jwt_enforcement(BACKEND_URL)
    print_section("SEG-05: Sonda de Rate Limiting en Autenticación")
    rate_results = test_rate_limit(BACKEND_URL, attempts=8)
    print_section("SEG-05: Verificación de Endpoints Actuator")
    actuator_results = test_actuator_exposure(BACKEND_URL)

    all_items = jwt_results + rate_results + actuator_results
    statuses = [item["status"] for item in all_items]
    summary = {
        "pass": statuses.count("PASS"),
        "warn": statuses.count("WARN"),
        "fail": statuses.count("FAIL"),
        "skip": statuses.count("SKIP"),
    }

    report_path = save_report(
        "seg05_jwt_y_autenticacion.json",
        {
            "test_suite": "SEG-05",
            "backend_url": BACKEND_URL,
            "backend_alive": True,
            "summary": summary,
            "jwt_tests": jwt_results,
            "rate_limit_tests": rate_results,
            "actuator_tests": actuator_results,
        },
    )
    print(f"\nResumen: {summary}")
    print(f"Reporte guardado en: {report_path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
