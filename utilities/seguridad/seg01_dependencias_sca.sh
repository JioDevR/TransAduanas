#!/usr/bin/env bash
# =============================================================================
# SEG-01: Análisis de Dependencias y Composición de Software (SCA)
# TransAduanas - Suite de Seguridad Aplicativa
#
# Ejecuta:
#   1. Árbol de dependencias Maven en backend-sga (./mvnw dependency:tree)
#   2. Auditoría npm (npm audit --json) en app-sga, app-b2b y app-landing
#   3. Escaneo opcional con Trivy o Snyk si están instalados en el sistema
# =============================================================================

set -u

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
REPORTS_DIR="$SCRIPT_DIR/reportes"

mkdir -p "$REPORTS_DIR"

MAVEN_TREE_FILE="$REPORTS_DIR/seg01_maven_tree.txt"
SUMMARY_LINES=()

print_header() {
    echo ""
    echo "========================================================================"
    echo "  $1"
    echo "========================================================================"
}

print_header "SEG-01: Análisis de Dependencias (SCA) - TransAduanas"
echo "Proyecto: $PROJECT_ROOT"
echo "Reportes: $REPORTS_DIR"

# -----------------------------------------------------------------------------
# 1. Backend Maven (backend-sga)
# -----------------------------------------------------------------------------
print_header "1. Dependencias Maven (backend-sga)"
BACKEND_DIR="$PROJECT_ROOT/backend-sga"

if [[ -x "$BACKEND_DIR/mvnw" ]]; then
    echo "Ejecutando ./mvnw -B dependency:tree ..."
    MAVEN_LOG="$REPORTS_DIR/seg01_maven_cmd.log"
    if (cd "$BACKEND_DIR" && ./mvnw -B dependency:tree -DoutputFile="$MAVEN_TREE_FILE" >"$MAVEN_LOG" 2>&1); then
        DEP_COUNT="$(wc -l < "$MAVEN_TREE_FILE" 2>/dev/null || echo 0)"
        echo "[PASS] seg01-maven-tree: Árbol guardado en $MAVEN_TREE_FILE ($DEP_COUNT líneas)"
        SUMMARY_LINES+=("[PASS] backend-sga Maven tree: $DEP_COUNT líneas -> $(basename "$MAVEN_TREE_FILE")")
    else
        echo "[WARN] seg01-maven-tree: ./mvnw retornó error (revise $MAVEN_LOG; posible falta de red o caché local)"
        SUMMARY_LINES+=("[WARN] backend-sga Maven tree: error al ejecutar mvnw (ver $(basename "$MAVEN_LOG"))")
    fi
else
    echo "[SKIP] seg01-maven-tree: No se encontró ejecutable $BACKEND_DIR/mvnw"
    SUMMARY_LINES+=("[SKIP] backend-sga Maven tree: mvnw no encontrado")
fi

# -----------------------------------------------------------------------------
# 2. Frontends Node.js (app-sga, app-b2b, app-landing)
# -----------------------------------------------------------------------------
print_header "2. Auditoría npm (app-sga, app-b2b, app-landing)"

if command -v npm >/dev/null 2>&1; then
    for app in app-sga app-b2b app-landing; do
        APP_DIR="$PROJECT_ROOT/$app"
        AUDIT_FILE="$REPORTS_DIR/seg01_npm_audit_${app}.json"

        if [[ ! -f "$APP_DIR/package.json" ]]; then
            echo "[SKIP] seg01-npm-$app: No existe package.json en $APP_DIR"
            SUMMARY_LINES+=("[SKIP] $app: sin package.json")
            continue
        fi

        echo "Analizando $app ..."
        # npm audit retorna código distinto de 0 cuando detecta vulnerabilidades;
        # capturamos salida y código sin abortar el script.
        NPM_EXIT=0
        (cd "$APP_DIR" && npm audit --json >"$AUDIT_FILE" 2>"${AUDIT_FILE}.err") || NPM_EXIT=$?

        PARSED_SUMMARY="$(python3 - "$AUDIT_FILE" "$NPM_EXIT" <<'PY'
import json
import sys
from pathlib import Path

audit_path = Path(sys.argv[1])
exit_code = int(sys.argv[2])

try:
    raw = audit_path.read_text(encoding="utf-8", errors="replace").strip()
    data = json.loads(raw) if raw else {}
except Exception as exc:
    print(f"WARN|No se pudo parsear JSON de npm audit (exit={exit_code}): {exc}")
    sys.exit(0)

if isinstance(data, dict) and "error" in data and "metadata" not in data:
    err = data.get("error", {})
    code = err.get("code", "ERR")
    summary = err.get("summary", "Error desconocido")
    print(f"WARN|npm audit reportó {code}: {summary}")
    sys.exit(0)

vulns = data.get("metadata", {}).get("vulnerabilities", {})
if not vulns and isinstance(data.get("vulnerabilities"), dict):
    # Respaldo si solo viene el mapa de vulnerabilidades por paquete
    counts = {"critical": 0, "high": 0, "moderate": 0, "low": 0, "info": 0}
    for item in data["vulnerabilities"].values():
        sev = str(item.get("severity", "")).lower()
        if sev in counts:
            counts[sev] += 1
    vulns = counts
    vulns["total"] = sum(counts.values())

crit = int(vulns.get("critical", 0))
high = int(vulns.get("high", 0))
mod = int(vulns.get("moderate", 0))
low = int(vulns.get("low", 0))
info = int(vulns.get("info", 0))
total = int(vulns.get("total", crit + high + mod + low + info))

status = "PASS" if total == 0 else ("FAIL" if (crit > 0 or high > 0) else "WARN")
print(
    f"{status}|total={total} (critical={crit}, high={high}, moderate={mod}, low={low}, info={info})"
)
PY
)"
        STATUS_TAG="${PARSED_SUMMARY%%|*}"
        DETAIL_MSG="${PARSED_SUMMARY#*|}"
        echo "[$STATUS_TAG] seg01-npm-$app: $DETAIL_MSG (detalle en $AUDIT_FILE)"
        SUMMARY_LINES+=("[$STATUS_TAG] $app npm audit: $DETAIL_MSG")
    done
else
    echo "[SKIP] seg01-npm: 'npm' no está instalado en PATH"
    SUMMARY_LINES+=("[SKIP] npm audit: npm no disponible")
fi

# -----------------------------------------------------------------------------
# 3. Escáneres SCA opcionales (Trivy / Snyk)
# -----------------------------------------------------------------------------
print_header "3. Escáneres SCA opcionales (Trivy / Snyk)"

if command -v trivy >/dev/null 2>&1; then
    TRIVY_REPORT="$REPORTS_DIR/seg01_trivy_fs.json"
    echo "Ejecutando trivy fs sobre $PROJECT_ROOT ..."
    if trivy fs --scanners vuln --skip-dirs node_modules --skip-dirs target --skip-dirs dist \
        --format json --output "$TRIVY_REPORT" "$PROJECT_ROOT" >/dev/null 2>&1; then
        echo "[PASS] seg01-trivy: Escaneo completado -> $TRIVY_REPORT"
        SUMMARY_LINES+=("[PASS] Trivy fs: reporte en $(basename "$TRIVY_REPORT")")
    else
        echo "[WARN] seg01-trivy: Trivy finalizó con advertencias o error; revise $TRIVY_REPORT"
        SUMMARY_LINES+=("[WARN] Trivy fs: finalizó con código distinto de 0")
    fi
else
    echo "[SKIP] seg01-trivy: 'trivy' no instalado (opcional: https://trivy.dev)"
    SUMMARY_LINES+=("[SKIP] Trivy: no instalado")
fi

if command -v snyk >/dev/null 2>&1; then
    SNYK_REPORT="$REPORTS_DIR/seg01_snyk.json"
    echo "Ejecutando snyk test en backend-sga ..."
    SNYK_EXIT=0
    (cd "$BACKEND_DIR" && snyk test --json >"$SNYK_REPORT" 2>/dev/null) || SNYK_EXIT=$?
    if [[ "$SNYK_EXIT" -eq 0 ]]; then
        echo "[PASS] seg01-snyk: Sin vulnerabilidades reportadas -> $SNYK_REPORT"
        SUMMARY_LINES+=("[PASS] Snyk (backend-sga): sin vulnerabilidades")
    elif [[ "$SNYK_EXIT" -eq 1 ]]; then
        echo "[WARN] seg01-snyk: Vulnerabilidades detectadas -> $SNYK_REPORT"
        SUMMARY_LINES+=("[WARN] Snyk (backend-sga): vulnerabilidades detectadas")
    else
        echo "[WARN] seg01-snyk: Snyk requiere autenticación o falló (exit=$SNYK_EXIT)"
        SUMMARY_LINES+=("[WARN] Snyk: error de ejecución/autenticación (exit=$SNYK_EXIT)")
    fi
else
    echo "[SKIP] seg01-snyk: 'snyk' no instalado (opcional)"
    SUMMARY_LINES+=("[SKIP] Snyk: no instalado")
fi

# -----------------------------------------------------------------------------
# Resumen final
# -----------------------------------------------------------------------------
print_header "Resumen SEG-01 (SCA)"
for line in "${SUMMARY_LINES[@]}"; do
    echo "  - $line"
done
echo ""
echo "Archivos generados en: $REPORTS_DIR"
exit 0
