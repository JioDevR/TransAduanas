#!/usr/bin/env bash
# =============================================================================
# SEG-03: Reconocimiento de Puertos y Servicios Expuestos
# TransAduanas - Suite de Seguridad Aplicativa
#
# Mapea los puertos del stack (3306, 5173, 5174, 5180, 8085, 9090, 9086) sobre
# TARGET_HOST (por defecto: localhost) mediante verificación TCP con Python,
# más nmap -sV y nikto si se encuentran instalados.
# =============================================================================

set -u

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPORTS_DIR="$SCRIPT_DIR/reportes"
OUTPUT_FILE="$REPORTS_DIR/seg03_reconocimiento.txt"
TARGET_HOST="${TARGET_HOST:-localhost}"
PORTS="3306,5173,5174,5180,8085,9090,9086"

mkdir -p "$REPORTS_DIR"

{
    echo "========================================================================"
    echo "  SEG-03: Reconocimiento de Puertos y Superficie de Red - TransAduanas"
    echo "========================================================================"
    echo "Fecha UTC   : $(date -u +"%Y-%m-%dT%H:%M:%SZ")"
    echo "Target Host : $TARGET_HOST"
    echo "Puertos     : $PORTS"
    echo ""

    echo "------------------------------------------------------------------------"
    echo "1. Verificación TCP mediante socket Python (sin dependencias externas)"
    echo "------------------------------------------------------------------------"

    python3 - "$TARGET_HOST" <<'PY'
import socket
import sys
import time
import urllib.error
import urllib.request

host = sys.argv[1]
services = [
    (3306, "MySQL InnoDB", "tcp"),
    (5173, "app-landing (Vite/Nginx)", "http"),
    (5174, "app-b2b (Portal B2B)", "http"),
    (5180, "app-sga (SGA Frontend)", "http"),
    (8085, "sga-backend (Spring Boot API)", "http"),
    (9090, "Prometheus", "http"),
    (9086, "Spring Actuator / Monitoreo", "http"),
]

for port, label, proto in services:
    start = time.monotonic()
    sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    sock.settimeout(2.0)
    try:
        err = sock.connect_ex((host, port))
        elapsed_ms = (time.monotonic() - start) * 1000.0
        if err == 0:
            banner = ""
            if proto == "http":
                try:
                    req = urllib.request.Request(f"http://{host}:{port}/", method="HEAD")
                    with urllib.request.urlopen(req, timeout=2.0) as resp:
                        srv = resp.headers.get("Server", "")
                        banner = f" | HTTP {resp.status}" + (f" | Server: {srv}" if srv else "")
                except urllib.error.HTTPError as http_exc:
                    srv = http_exc.headers.get("Server", "") if http_exc.headers else ""
                    banner = f" | HTTP {http_exc.code}" + (f" | Server: {srv}" if srv else "")
                except Exception:
                    banner = " | HTTP sin respuesta a HEAD /"
            else:
                try:
                    sock.settimeout(1.0)
                    raw = sock.recv(64)
                    if raw:
                        cleaned = "".join(ch if 32 <= ord(ch) <= 126 else "." for ch in raw.decode("latin1", errors="ignore"))
                        banner = f" | Banner: {cleaned[:40]}"
                except Exception:
                    pass
            print(f"[OPEN]   {port:>5}/tcp  {label:<32} ({elapsed_ms:5.1f} ms){banner}")
        else:
            print(f"[CLOSED] {port:>5}/tcp  {label:<32} ({elapsed_ms:5.1f} ms)")
    except OSError as exc:
        print(f"[ERROR]  {port:>5}/tcp  {label:<32} ({exc})")
    finally:
        sock.close()
PY

    echo ""
    echo "------------------------------------------------------------------------"
    echo "2. Escaneo de versiones con nmap (-sV)"
    echo "------------------------------------------------------------------------"
    if command -v nmap >/dev/null 2>&1; then
        nmap -sV -Pn -p "$PORTS" "$TARGET_HOST" || echo "[WARN] nmap finalizó con código distinto de 0"
    else
        echo "[SKIP] nmap no está instalado en el sistema (opcional: sudo apt install nmap)"
    fi

    echo ""
    echo "------------------------------------------------------------------------"
    echo "3. Análisis web básico con nikto"
    echo "------------------------------------------------------------------------"
    if command -v nikto >/dev/null 2>&1; then
        # Detectar si 8085 o algún puerto web está abierto antes de invocar nikto
        TARGET_WEB_PORT="$(python3 - "$TARGET_HOST" <<'PY'
import socket, sys
host = sys.argv[1]
for p in (8085, 5180, 5174, 5173):
    s = socket.socket()
    s.settimeout(1.5)
    try:
        if s.connect_ex((host, p)) == 0:
            print(p)
            break
    finally:
        s.close()
PY
)"
        if [[ -n "$TARGET_WEB_PORT" ]]; then
            echo "Ejecutando nikto sobre http://${TARGET_HOST}:${TARGET_WEB_PORT} (máx. 60s)..."
            nikto -h "http://${TARGET_HOST}:${TARGET_WEB_PORT}" -maxtime 60s || echo "[WARN] nikto finalizó con advertencias"
        else
            echo "[SKIP] Ningún puerto HTTP (8085/5180/5174/5173) está abierto en $TARGET_HOST para nikto"
        fi
    else
        echo "[SKIP] nikto no está instalado en el sistema (opcional)"
    fi

    echo ""
    echo "Reporte guardado en: $OUTPUT_FILE"
} 2>&1 | tee "$OUTPUT_FILE"

exit 0
