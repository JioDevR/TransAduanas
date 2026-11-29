"""Configuración compartida y utilidades HTTP para la suite de seguridad de TransAduanas.

Provee constantes de entorno, cliente HTTP sin dependencias externas y helpers
para autenticación, generación de reportes JSON y salida estandarizada.
"""

from __future__ import annotations

import datetime
import json
import os
import sys
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any

PROJECT_ROOT: Path = Path(__file__).resolve().parents[2]
REPORTS_DIR: Path = Path(__file__).resolve().parent / "reportes"

BACKEND_URL: str = os.getenv("SGA_BACKEND_URL", "http://localhost:8085")
SGA_FRONTEND_URL: str = os.getenv("SGA_FRONTEND_URL", "http://localhost:5180")
B2B_FRONTEND_URL: str = os.getenv("B2B_FRONTEND_URL", "http://localhost:5174")
LANDING_URL: str = os.getenv("LANDING_URL", "http://localhost:5173")
MONITORING_URL: str = os.getenv("MONITORING_URL", "http://127.0.0.1:9090")

SEED_PASSWORD: str = os.getenv("SGA_SEED_PASSWORD", "Password123!")

INTERNAL_USERS: dict[str, str] = {
    "ADMINISTRADOR_TI": "jramirez",
    "GERENTE_GENERAL": "gerente",
    "AGENTE_COMERCIAL": "comercial",
    "CONTADOR": "contador",
}

PORTAL_USERS: dict[str, str] = {
    "cliente_a": "20370146994",
    "cliente_b": "20440058771",
}

_STATUS_COLORS: dict[str, str] = {
    "PASS": "\033[32m",
    "FAIL": "\033[31m",
    "WARN": "\033[33m",
    "SKIP": "\033[36m",
}
_RESET_COLOR = "\033[0m"


def http_request(
    method: str,
    url: str,
    headers: dict[str, str] | None = None,
    body: bytes | str | None = None,
    timeout: int | float = 10,
) -> tuple[int, dict[str, str], bytes]:
    """Ejecuta una petición HTTP sin lanzar excepciones por errores HTTP o de red.

    Retorna ``(status_code, resp_headers_dict, resp_bytes)``. En caso de error de
    conexión, timeout o URL inválida, retorna ``0`` como ``status_code``.
    """
    raw_body: bytes | None
    if isinstance(body, str):
        raw_body = body.encode("utf-8")
    else:
        raw_body = body

    req = urllib.request.Request(
        url=url,
        data=raw_body,
        headers=dict(headers) if headers else {},
        method=method.upper(),
    )

    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            resp_headers = {k: v for k, v in resp.headers.items()}
            return int(resp.status), resp_headers, resp.read()
    except urllib.error.HTTPError as exc:
        resp_headers = {k: v for k, v in exc.headers.items()} if exc.headers else {}
        try:
            err_body = exc.read() or b""
        except OSError:
            err_body = b""
        return int(exc.code), resp_headers, err_body
    except (urllib.error.URLError, TimeoutError, OSError, ValueError):
        return 0, {}, b""


def http_json(
    method: str,
    url: str,
    token: str | None = None,
    payload: Any = None,
    extra_headers: dict[str, str] | None = None,
    timeout: int | float = 10,
) -> tuple[int, dict[str, str], Any]:
    """Ejecuta una petición HTTP orientada a JSON y decodifica la respuesta.

    Retorna ``(status_code, resp_headers_dict, parsed_json_or_str)``.
    """
    headers: dict[str, str] = {"Accept": "application/json"}
    if extra_headers:
        headers.update(extra_headers)
    if token:
        headers["Authorization"] = f"Bearer {token}"

    body: bytes | None = None
    if payload is not None:
        if isinstance(payload, bytes):
            body = payload
        elif isinstance(payload, str):
            body = payload.encode("utf-8")
        else:
            body = json.dumps(payload).encode("utf-8")
        headers.setdefault("Content-Type", "application/json")

    status, resp_headers, resp_bytes = http_request(
        method=method,
        url=url,
        headers=headers,
        body=body,
        timeout=timeout,
    )

    if not resp_bytes:
        return status, resp_headers, ""

    text = resp_bytes.decode("utf-8", errors="replace")
    try:
        return status, resp_headers, json.loads(text)
    except json.JSONDecodeError:
        return status, resp_headers, text


def _login_endpoint(
    endpoint: str,
    username: str,
    password: str,
    base_url: str,
) -> str | None:
    """Autentica contra un endpoint de login y extrae el token JWT si existe."""
    url = f"{base_url.rstrip('/')}{endpoint}"
    status, _, data = http_json(
        method="POST",
        url=url,
        payload={"username": username, "password": password},
    )
    if status != 200 or not isinstance(data, dict):
        return None

    inner = data.get("data")
    if isinstance(inner, dict) and isinstance(inner.get("token"), str) and inner["token"]:
        return inner["token"]

    token = data.get("token")
    if isinstance(token, str) and token:
        return token

    return None


def login_internal(
    username: str,
    password: str = SEED_PASSWORD,
    base_url: str = BACKEND_URL,
) -> str | None:
    """Inicia sesión como usuario interno del SGA y retorna el token JWT o None."""
    return _login_endpoint("/api/v1/auth/login", username, password, base_url)


def login_portal(
    username: str,
    password: str = SEED_PASSWORD,
    base_url: str = BACKEND_URL,
) -> str | None:
    """Inicia sesión en el portal B2B de clientes y retorna el token JWT o None."""
    return _login_endpoint("/api/v1/portal/auth/login", username, password, base_url)


def check_backend_alive(base_url: str = BACKEND_URL) -> bool:
    """Verifica si el backend responde HTTP 200 en ``GET /api/v1/health``."""
    url = f"{base_url.rstrip('/')}/api/v1/health"
    status, _, _ = http_request("GET", url, timeout=5)
    return status == 200


def save_report(nombre_archivo: str, data_dict: dict[str, Any]) -> Path:
    """Guarda un diccionario como JSON formateado en ``REPORTS_DIR / nombre_archivo``."""
    REPORTS_DIR.mkdir(parents=True, exist_ok=True)
    target_path = REPORTS_DIR / nombre_archivo

    payload = dict(data_dict)
    payload.setdefault(
        "timestamp_utc",
        datetime.datetime.now(datetime.timezone.utc).isoformat(),
    )

    target_path.write_text(
        json.dumps(payload, indent=2, ensure_ascii=False) + "\n",
        encoding="utf-8",
    )
    return target_path


def print_section(title: str) -> None:
    """Imprime un encabezado visual de sección en salida estándar."""
    bar = "=" * 72
    print(f"\n{bar}")
    print(f"  {title}")
    print(f"{bar}", flush=True)


def print_result(test_id: str, status: str, detail: str) -> None:
    """Imprime una línea estandarizada de resultado (PASS/FAIL/WARN/SKIP)."""
    normalized = status.strip().upper()
    if normalized not in _STATUS_COLORS:
        normalized = "WARN"

    use_color = hasattr(sys.stdout, "isatty") and sys.stdout.isatty()
    if use_color:
        tag = f"{_STATUS_COLORS[normalized]}[{normalized}]{_RESET_COLOR}"
    else:
        tag = f"[{normalized}]"

    print(f"{tag} {test_id}: {detail}", flush=True)
