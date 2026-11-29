"""Configuración compartida y utilidades HTTP para la suite de monitoreo de TransAduanas.

Provee constantes de entorno, cliente HTTP stdlib, helpers para Prometheus,
Grafana (incluido proxy de Loki) y generación estandarizada de reportes JSON.
"""

from __future__ import annotations

import base64
import datetime
import json
import os
import shutil
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any

PROJECT_ROOT: Path = Path(__file__).resolve().parents[2]
MON_DIR: Path = Path(__file__).resolve().parent
CONFIG_DIR: Path = MON_DIR / "config"
REPORTS_DIR: Path = MON_DIR / "reportes"

BACKEND_URL: str = os.getenv("SGA_BACKEND_URL", "http://127.0.0.1:8085")
METRICS_URL: str = os.getenv("SGA_METRICS_URL", "http://127.0.0.1:9086")
SGA_FRONTEND_URL: str = os.getenv("SGA_FRONTEND_URL", "http://127.0.0.1:5180")
B2B_FRONTEND_URL: str = os.getenv("B2B_FRONTEND_URL", "http://127.0.0.1:5174")
LANDING_URL: str = os.getenv("LANDING_URL", "http://127.0.0.1:5173")

PROMETHEUS_URL: str = os.getenv("PROMETHEUS_URL", "http://127.0.0.1:9090")
GRAFANA_URL: str = os.getenv("GRAFANA_URL", "http://127.0.0.1:3000")
LOKI_URL: str = os.getenv("LOKI_URL", "http://127.0.0.1:3100")

GRAFANA_USER: str = os.getenv("GRAFANA_USER", "admin")
GRAFANA_PASSWORD: str = os.getenv("GRAFANA_ADMIN_PASSWORD", "")

SEED_USER: str = os.getenv("MONITOR_USERNAME", "jramirez")
SEED_PASSWORD: str = os.getenv("MONITOR_PASSWORD", os.getenv("SGA_SEED_PASSWORD", "Password123!"))

DEFAULT_LOG_PATHS: list[Path] = [
    PROJECT_ROOT / "backend-sga" / "logs" / "sga-backend.log",
    PROJECT_ROOT / "logs" / "sga-backend.log",
]

_STATUS_COLORS: dict[str, str] = {
    "PASS": "\033[32m",
    "FAIL": "\033[31m",
    "WARN": "\033[33m",
    "SKIP": "\033[36m",
}
_RESET_COLOR = "\033[0m"


def utc_now_iso() -> str:
    """Retorna timestamp ISO-8601 en zona horaria Lima (UTC-5)."""
    tz = datetime.timezone(datetime.timedelta(hours=-5))
    return datetime.datetime.now(tz).isoformat(timespec="seconds")


def http_request(
    method: str,
    url: str,
    headers: dict[str, str] | None = None,
    body: bytes | str | None = None,
    timeout: int | float = 8,
) -> tuple[int, dict[str, str], bytes]:
    """Ejecuta una petición HTTP sin lanzar excepciones por errores HTTP o de red."""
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
    timeout: int | float = 8,
) -> tuple[int, dict[str, str], Any]:
    """Ejecuta una petición HTTP orientada a JSON y decodifica la respuesta."""
    headers: dict[str, str] = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    body_bytes: bytes | None = None
    if payload is not None:
        headers["Content-Type"] = "application/json"
        body_bytes = json.dumps(payload).encode("utf-8")
    if extra_headers:
        headers.update(extra_headers)

    status, resp_headers, raw = http_request(method, url, headers=headers, body=body_bytes, timeout=timeout)
    text = raw.decode("utf-8", errors="replace").strip() if raw else ""
    if not text:
        return status, resp_headers, None
    try:
        return status, resp_headers, json.loads(text)
    except json.JSONDecodeError:
        return status, resp_headers, text


def grafana_headers() -> dict[str, str]:
    """Construye cabeceras Basic Auth para Grafana si se configuró contraseña."""
    if GRAFANA_PASSWORD:
        token = base64.b64encode(f"{GRAFANA_USER}:{GRAFANA_PASSWORD}".encode("utf-8")).decode("ascii")
        return {"Authorization": f"Basic {token}"}
    return {}


def check_backend_alive(timeout: float = 3.0) -> bool:
    """Comprueba si sga-backend responde en /api/v1/health."""
    status, _, _ = http_request("GET", f"{BACKEND_URL}/api/v1/health", timeout=timeout)
    return status == 200


def login_internal(username: str = SEED_USER, password: str = SEED_PASSWORD) -> str | None:
    """Autentica un usuario interno y devuelve el token JWT o None."""
    status, _, data = http_json(
        "POST",
        f"{BACKEND_URL}/api/v1/auth/login",
        payload={"username": username, "password": password},
    )
    if status == 200 and isinstance(data, dict):
        inner = data.get("data")
        if isinstance(inner, dict) and inner.get("token"):
            return str(inner["token"])
    return None


def prom_query(expr: str) -> tuple[bool, list[dict[str, Any]]]:
    """Ejecuta una consulta instantánea PromQL contra Prometheus."""
    url = f"{PROMETHEUS_URL}/api/v1/query?{urllib.parse.urlencode({'query': expr})}"
    status, _, data = http_json("GET", url, timeout=5)
    if status == 200 and isinstance(data, dict) and data.get("status") == "success":
        return True, list(data.get("data", {}).get("result", []))
    return False, []


def loki_query_range(logql: str, minutes: int = 10, limit: int = 50) -> tuple[bool, list[dict[str, Any]]]:
    """Consulta logs en Loki directamente o vía proxy de datasource en Grafana."""
    end_ns = int(datetime.datetime.now(datetime.timezone.utc).timestamp() * 1_000_000_000)
    start_ns = end_ns - (minutes * 60 * 1_000_000_000)
    qs = urllib.parse.urlencode({"query": logql, "start": str(start_ns), "end": str(end_ns), "limit": str(limit)})

    # 1. Loki directo (modo local o puerto expuesto)
    st, _, data = http_json("GET", f"{LOKI_URL}/loki/api/v1/query_range?{qs}", timeout=5)
    if st == 200 and isinstance(data, dict) and data.get("status") == "success":
        return True, list(data.get("data", {}).get("result", []))

    # 2. Proxy de Grafana (recomendado en Docker, donde :3100 es interno)
    proxy_url = f"{GRAFANA_URL}/api/datasources/proxy/uid/transaduanas-loki/loki/api/v1/query_range?{qs}"
    st_g, _, data_g = http_json("GET", proxy_url, extra_headers=grafana_headers(), timeout=5)
    if st_g == 200 and isinstance(data_g, dict) and data_g.get("status") == "success":
        return True, list(data_g.get("data", {}).get("result", []))

    return False, []


def detect_backend_log() -> Path | None:
    """Devuelve la ruta del archivo sga-backend.log local si existe."""
    env_path = os.getenv("SGA_BACKEND_LOG")
    if env_path:
        p = Path(env_path)
        if p.is_file():
            return p
    for candidate in DEFAULT_LOG_PATHS:
        if candidate.is_file():
            return candidate
    return None


def docker_compose_exec(service: str, cmd: list[str], timeout: int = 8) -> tuple[int, str]:
    """Ejecuta un comando dentro de un servicio Compose si docker está disponible."""
    if not shutil.which("docker"):
        return 127, "docker no instalado"
    full_cmd = [
        "docker",
        "compose",
        "-f",
        str(PROJECT_ROOT / "docker-compose.yml"),
        "-f",
        str(PROJECT_ROOT / "docker-compose.monitoreo.yml"),
        "exec",
        "-T",
        service,
        *cmd,
    ]
    try:
        proc = subprocess.run(full_cmd, capture_output=True, text=True, timeout=timeout, check=False)
        return proc.returncode, (proc.stdout or proc.stderr or "").strip()
    except (OSError, subprocess.TimeoutExpired) as exc:
        return 1, str(exc)


def print_section(title: str) -> None:
    """Imprime un encabezado legible para consola."""
    bar = "=" * 72
    print(f"\n{bar}\n  {title}\n{bar}")


def print_result(test_id: str, status: str, detail: str) -> None:
    """Imprime el resultado individual de un control."""
    use_color = sys.stdout.isatty()
    color = _STATUS_COLORS.get(status, "") if use_color else ""
    reset = _RESET_COLOR if (use_color and color) else ""
    print(f"[{color}{status:<4}{reset}] {test_id}: {detail}")


def summarize_results(results: list[dict[str, Any]]) -> dict[str, int]:
    """Calcula conteos agregados PASS/FAIL/WARN/SKIP."""
    counts = {"PASS": 0, "FAIL": 0, "WARN": 0, "SKIP": 0}
    for item in results:
        st = str(item.get("status", "SKIP")).upper()
        counts[st if st in counts else "SKIP"] += 1
    return counts


def save_report(filename: str, payload: dict[str, Any]) -> Path:
    """Persiste un reporte JSON dentro de utilities/monitoreo/reportes/."""
    REPORTS_DIR.mkdir(parents=True, exist_ok=True)
    out = REPORTS_DIR / filename
    out.write_text(json.dumps(payload, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return out
