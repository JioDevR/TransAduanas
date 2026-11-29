# Suite de Seguridad Aplicativa — TransAduanas

Conjunto modular de scripts de auditoría estática y pruebas dinámicas de seguridad para el ecosistema **TransAduanas** (`backend-sga`, `app-sga`, `app-b2b`, `app-landing` e infraestructura Docker/CI).

## Inventario de Scripts

| Script / Archivo | Modo | Propósito | Reporte Principal |
|---|---|---|---|
| `config.py` | Base | Constantes de entorno, cliente HTTP stdlib (`urllib`), helpers JWT y salida estandarizada. | — |
| `seg01_dependencias_sca.sh` | Offline / SCA | Árbol Maven (`./mvnw dependency:tree`), `npm audit --json` y escaneo opcional con `trivy` / `snyk`. | `reportes/seg01_*` |
| `seg02_secretos_y_config.py` | Offline | Búsqueda de secretos hardcodeados, configuraciones inseguras, historial Git y `gitleaks`/`trufflehog` opcional. | `reportes/seg02_secretos_y_config.json` |
| `seg03_reconocimiento_puertos.sh` | Activo | Verificación TCP de puertos del stack (`3306`, `5173`, `5174`, `5180`, `8085`, `9090`, `9086`), `nmap` y `nikto` opcionales. | `reportes/seg03_reconocimiento.txt` |
| `seg04_cabeceras_y_cors.py` | Activo | Validación de cabeceras de seguridad HTTP (`X-Content-Type-Options`, `X-Frame-Options`, `CSP`, `Server`) y política CORS. | `reportes/seg04_cabeceras_y_cors.json` |
| `seg05_jwt_y_autenticacion.py` | Activo | Protección sin token (`401`), rechazo de JWT manipulados (`alg:none`/firma), ráfaga de login y exposición Actuator. | `reportes/seg05_jwt_y_autenticacion.json` |
| `seg06_rbac_y_idor.py` | Activo | RBAC vertical entre roles internos/portal (`403`) e IDOR/BOLA horizontal entre `cliente_a` y `cliente_b` (`403`/`404`). | `reportes/seg06_rbac_y_idor.json` |
| `seg07_upload_y_preview.py` | Activo | Subida multipart de SVG con `<script>`, HTML disfrazado, path traversal y magic bytes (`MZ` como `.pdf`), más `/preview` y limpieza `DELETE`. | `reportes/seg07_upload_y_preview.json` |
| `seg08_inyecciones_sqli_xss_pdf.py` | Activo + Dry-run | Sondas SQLi/XSS en endpoints de búsqueda, validación dry-run SSRF en OpenHTMLtoPDF y soporte `--run-sqlmap`. | `reportes/seg08_inyecciones_sqli_xss_pdf.json` |
| `seg09_fuzzing_endpoints.py` | Activo | Fuzzing de JSON malformado, IDs negativos/overflow, enums inválidos, strings largos, rutas sensibles expuestas y `--run-ffuf`. | `reportes/seg09_fuzzing_endpoints.json` |
| `seg10_carga_resiliencia.py` | Activo | Ráfagas concurrentes (`ThreadPoolExecutor`) sobre `/health`, `/catalogos/bancos` y `/auth/login` (latencias p95, `5xx` y `429`). | `reportes/seg10_carga_resiliencia.json` |
| `jmeter/transaduanas_seguridad_dos.jmx` | Activo (JMeter) | Plan Apache JMeter 5.6 (50 hilos x 5 iteraciones) con aserciones HTTP sobre `/health`, `/portal/auth/login` y `/catalogos/puertos`. | Salida JMeter `.jtl` |
| `seg11_owasp_zap_scan.sh` | Activo (DAST) | Escaneo baseline OWASP ZAP vía Docker o binario local sobre `app-sga`, `app-b2b` y `sga-backend`. | `reportes/` (HTML/JSON ZAP) |
| `seg12_auditoria_ci_estatica.py` | Offline (CI Gate) | Auditoría estática de `nginx.conf`, `SecurityConfig`, `CorsConfig`, `application.properties`, `docker-publish.yml`, `docker-compose.yml` y `authStore.js`. | `reportes/seg12_auditoria_ci_estatica.json` |
| `ejecutar_todas_seguridad.py` | Orquestador | Ejecuta en modo `estatico` o `completo` y genera resumen consolidado en Markdown y JSON. | `reportes/RESUMEN-EJECUCION.md` |

## Prerrequisitos

- **Obligatorios**: `python3` (3.10+, solo biblioteca estándar) y `bash` (para `.sh`).
- **Servicios activos (solo modo `completo` / scripts activos)**: backend SGA (`8085`), frontends (`5180`, `5174`, `5173`) y usuarios seed cargados en base de datos. Si el backend está apagado, los scripts activos omiten sus pruebas con estado `SKIP` sin fallar por conexión.
- **Herramientas externas opcionales**: `sqlmap` (`seg08 --run-sqlmap`), `ffuf` (`seg09 --run-ffuf`), `nmap` / `nikto` (`seg03`), `trivy` / `snyk` (`seg01`), `gitleaks` / `trufflehog` (`seg02`), `docker` / OWASP ZAP (`seg11`), Apache JMeter 5.6+ (`jmeter/transaduanas_seguridad_dos.jmx`).

## Variables de Entorno

| Variable | Valor por Defecto | Uso |
|---|---|---|
| `SGA_BACKEND_URL` | `http://localhost:8085` | URL base del backend Spring Boot |
| `SGA_FRONTEND_URL` | `http://localhost:5180` | URL del frontend interno SGA |
| `B2B_FRONTEND_URL` | `http://localhost:5174` | URL del portal B2B de clientes |
| `LANDING_URL` | `http://localhost:5173` | URL de la landing pública |
| `MONITORING_URL` | `http://127.0.0.1:9090` | URL de Prometheus / monitoreo |
| `SGA_SEED_PASSWORD` | `Password123!` | Contraseña de los usuarios seed de prueba |
| `TARGET_HOST` | `localhost` | Host objetivo para `seg03_reconocimiento_puertos.sh` |
| `JWT_TOKEN` | *(vacío)* | Token Bearer opcional para `seg11_owasp_zap_scan.sh` |

## Ejemplos de Uso

```bash
# 1. Auditoría estática offline (ideal para CI/CD sin Docker ni backend)
python3 utilities/seguridad/ejecutar_todas_seguridad.py --modo estatico

# 2. Auditoría estática incluyendo análisis SCA (Maven + npm)
python3 utilities/seguridad/ejecutar_todas_seguridad.py --modo estatico --con-sca

# 3. Gate estático estricto (retorna código 1 si existen hallazgos ALTA)
python3 utilities/seguridad/seg12_auditoria_ci_estatica.py --fail-on-alta

# 4. Suite completa contra entorno local levantado
python3 utilities/seguridad/ejecutar_todas_seguridad.py --modo completo

# 5. Ejecución individual de scripts específicos
python3 utilities/seguridad/seg06_rbac_y_idor.py
python3 utilities/seguridad/seg07_upload_y_preview.py
python3 utilities/seguridad/seg08_inyecciones_sqli_xss_pdf.py --run-sqlmap
python3 utilities/seguridad/seg09_fuzzing_endpoints.py --run-ffuf
python3 utilities/seguridad/seg10_carga_resiliencia.py --workers 20 --requests 100

# 6. Ejecución de plan JMeter en modo CLI (non-GUI)
jmeter -n -t utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx \
  -Jhost=localhost -Jport=8085 -l utilities/seguridad/reportes/seg10_jmeter.jtl
```
