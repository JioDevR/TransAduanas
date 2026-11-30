#!/usr/bin/env bash
# =============================================================================
# SEG-11: Escaneo DAST Automatizado con OWASP ZAP (Baseline)
# TransAduanas - Suite de Seguridad Aplicativa
#
# Ejecuta zap-baseline.py (vía Docker ghcr.io/zaproxy/zaproxy:stable o binario
# local) sobre app-sga, app-b2b y sga-backend.
#
# Variables de entorno opcionales:
#   SGA_FRONTEND_URL   (default: http://localhost:5180)
#   B2B_FRONTEND_URL   (default: http://localhost:5174)
#   SGA_BACKEND_URL    (default: http://localhost:8085)
#   JWT_TOKEN          (opcional: inyecta Authorization: Bearer <JWT_TOKEN>)
#   ZAP_IMAGE          (default: ghcr.io/zaproxy/zaproxy:stable)
#   ZAP_DOCKER_NETWORK (default: host)
# =============================================================================

set -u

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPORTS_DIR="$SCRIPT_DIR/reportes"

SGA_URL="${SGA_FRONTEND_URL:-http://localhost:5180}"
B2B_URL="${B2B_FRONTEND_URL:-http://localhost:5174}"
BACKEND_URL="${SGA_BACKEND_URL:-http://localhost:8085}"
ZAP_IMAGE="${ZAP_IMAGE:-ghcr.io/zaproxy/zaproxy:stable}"
ZAP_DOCKER_NETWORK="${ZAP_DOCKER_NETWORK:-host}"
JWT_TOKEN="${JWT_TOKEN:-}"

mkdir -p "$REPORTS_DIR"

print_header() {
    echo ""
    echo "========================================================================"
    echo "  $1"
    echo "========================================================================"
}

print_instructions() {
    cat <<EOF

[SKIP] No se encontró un entorno operativo de OWASP ZAP (ni 'zap-baseline.py' local ni Docker en ejecución).

Instrucciones para ejecutar SEG-11 manualmente:
  1. Instalar Docker (y verificar que el demonio esté activo) o instalar OWASP ZAP:
       docker pull ${ZAP_IMAGE}
  2. Iniciar los servicios de TransAduanas (docker compose up -d) y opcionalmente exportar un JWT:
       export JWT_TOKEN="\$(python3 -c 'import sys; sys.path.insert(0, "utilities/seguridad"); import config; print(config.login_internal("jramirez") or "")')"
  3. Ejecutar nuevamente este script:
       ./utilities/seguridad/seg11_owasp_zap_scan.sh

Ejemplo manual directo con Docker:
  docker run --rm --network host -v "${REPORTS_DIR}:/zap/wrk:rw" \\
    -t ${ZAP_IMAGE} zap-baseline.py \\
    -t "${BACKEND_URL}/api/v1/health" \\
    -r seg11_zap_sga_backend.html -J seg11_zap_sga_backend.json
EOF
}

print_header "SEG-11: Escaneo DAST con OWASP ZAP - TransAduanas"
echo "Reportes: $REPORTS_DIR"
echo "Objetivos:"
echo "  - app-sga     : $SGA_URL"
echo "  - app-b2b     : $B2B_URL"
echo "  - sga-backend : $BACKEND_URL"

RUNNER_MODE=""
if command -v zap-baseline.py >/dev/null 2>&1; then
    RUNNER_MODE="local"
    echo "Modo detectado: zap-baseline.py local"
elif command -v docker >/dev/null 2>&1; then
    if docker info >/dev/null 2>&1; then
        RUNNER_MODE="docker"
        echo "Modo detectado: Docker ($ZAP_IMAGE, network=$ZAP_DOCKER_NETWORK)"
    else
        echo "[WARN] Docker está instalado, pero el demonio no responde o faltan permisos."
        print_instructions
        exit 0
    fi
else
    print_instructions
    exit 0
fi

# Construir parámetros opcionales de inyección JWT para ZAP Replacer
ZAP_AUTH_ARGS=()
if [[ -n "$JWT_TOKEN" ]]; then
    echo "Autenticación JWT: habilitada (cabecera Authorization inyectada vía replacer)"
    ZAP_Z_CONFIG="-config replacer.full_list(0).description=auth \
-config replacer.full_list(0).enabled=true \
-config replacer.full_list(0).matchtype=REQ_HEADER \
-config replacer.full_list(0).matchstr=Authorization \
-config replacer.full_list(0).regex=false \
-config replacer.full_list(0).replacement='Bearer ${JWT_TOKEN}'"
    ZAP_AUTH_ARGS=(-z "$ZAP_Z_CONFIG")
else
    echo "Autenticación JWT: no definida (escaneo anónimo; defina JWT_TOKEN para rutas protegidas)"
fi

run_zap_target() {
    local name="$1"
    local url="$2"
    local html_name="seg11_zap_${name}.html"
    local json_name="seg11_zap_${name}.json"

    print_header "Escaneando objetivo: $name ($url)"

    # Verificar conectividad previa para no esperar timeout completo de ZAP si está apagado
    if ! python3 - "$url" <<'PY'
import sys, urllib.request, urllib.error
url = sys.argv[1]
try:
    urllib.request.urlopen(url, timeout=4)
except urllib.error.HTTPError:
    pass
except Exception:
    sys.exit(1)
PY
    then
        echo "[SKIP] seg11-${name}: El servicio no responde en $url"
        return 0
    fi

    local zap_exit=0
    if [[ "$RUNNER_MODE" == "docker" ]]; then
        docker run --rm \
            --network "$ZAP_DOCKER_NETWORK" \
            -v "$REPORTS_DIR:/zap/wrk:rw" \
            "$ZAP_IMAGE" \
            zap-baseline.py \
            -t "$url" \
            -r "$html_name" \
            -J "$json_name" \
            "${ZAP_AUTH_ARGS[@]}" || zap_exit=$?
    else
        (
            cd "$REPORTS_DIR" && \
            zap-baseline.py \
                -t "$url" \
                -r "$html_name" \
                -J "$json_name" \
                "${ZAP_AUTH_ARGS[@]}"
        ) || zap_exit=$?
    fi

    # En zap-baseline.py: 0=PASS, 1=FAIL (alertas altas), 2=WARN (alertas medias/bajas)
    if [[ "$zap_exit" -eq 0 ]]; then
        echo "[PASS] seg11-${name}: Sin alertas reportadas -> $REPORTS_DIR/$html_name"
    elif [[ "$zap_exit" -eq 2 ]]; then
        echo "[WARN] seg11-${name}: Alertas de advertencia detectadas (exit=2) -> $REPORTS_DIR/$html_name"
    elif [[ "$zap_exit" -eq 1 ]]; then
        echo "[FAIL] seg11-${name}: Alertas críticas/fallos detectados (exit=1) -> $REPORTS_DIR/$html_name"
    else
        echo "[WARN] seg11-${name}: ZAP finalizó con código inesperado ($zap_exit)"
    fi
}

run_zap_target "app_sga" "$SGA_URL"
run_zap_target "app_b2b" "$B2B_URL"
run_zap_target "sga_backend" "${BACKEND_URL%/}/api/v1/health"

print_header "Resumen SEG-11"
echo "Reportes HTML y JSON generados en: $REPORTS_DIR"
exit 0
