# Catálogo de Casos de Prueba de Monitoreo (`MON-01` a `MON-06`) — TransAduanas

Especificación técnica de los **6 escenarios automatizados de observabilidad** en [`utilities/monitoreo/`](../../utilities/monitoreo/), diseñados para validar los 4 pilares de la guía (`Logs JSON`, `Métricas`, `Trazas/Correlación` y `OS Health`) con el mínimo de scripts necesarios.

> Consulta el [Plan Maestro de Monitoreo](README.md) y el [Manual de Ejecución](MANUAL-EJECUCION.md).

---

## MON-01 — Salud Operativa y Aislamiento de Actuator (`:8085` vs `:9086`)

| Campo | Detalle |
| :--- | :--- |
| **Pilar** | Disponibilidad y Seguridad de Observabilidad |
| **Script** | [`mon01_salud_y_seguridad_actuator.py`](../../utilities/monitoreo/mon01_salud_y_seguridad_actuator.py) |
| **Procedimiento** | 1. Verifica `GET /api/v1/health` en `:8085` (`200`).<br>2. Verifica que `/actuator/prometheus`, `/actuator/env` y `/actuator/heapdump` estén bloqueados en `:8085` (`401`/`403`/`404`).<br>3. Valida disponibilidad de `/actuator/prometheus` en `:9086` (directo en local o vía Prometheus/`docker compose exec` en Docker) y bloqueo de rutas sensibles (`/actuator/env`, `/actuator/heapdump`, `/actuator/mappings`). |
| **Criterio de Aceptación** | API de negocio saludable, puerto `:9086` aislado del exterior en Docker y cero endpoints sensibles expuestos. |

---

## MON-02 — Logs Estructurados JSON, Correlación (`requestId` / `jdbc_span_id`) y No-PII

| Campo | Detalle |
| :--- | :--- |
| **Pilar** | Logs Estructurados y Correlación de Trazas |
| **Script** | [`mon02_logs_json_y_correlacion.py`](../../utilities/monitoreo/mon02_logs_json_y_correlacion.py) |
| **Procedimiento** | 1. Envía petición `GET /api/v1/catalogos/puertos?secret=probe_no_log` con cabecera `X-Request-ID` en mayúsculas y verifica normalización a minúsculas en respuesta.<br>2. Ejecuta petición autenticada `GET /api/v1/clientes?soloActivos=true` con `X-Request-ID` propio.<br>3. Inspecciona `sga-backend.log` o Loki (`{job="transaduanas-logs", service_name="sga-backend"}`) validando JSON válido (`@timestamp`, `level`, `service`, `requestId`, `message`), spans `jdbc_query_completed` con `jdbc_span_id` y ausencia total de contraseñas, tokens JWT, query strings o SQL. |
| **Criterio de Aceptación** | 100% de correlación `requestId` → JDBC en JSON válido, sin fuga de PII ni secretos. |

---

## MON-03 — Métricas Micrometer, Reglas Prometheus y Dashboard Grafana

| Campo | Detalle |
| :--- | :--- |
| **Pilar** | Métricas de Aplicación, Alertas y OS Health |
| **Script** | [`mon03_metricas_prometheus_grafana.py`](../../utilities/monitoreo/mon03_metricas_prometheus_grafana.py) |
| **Procedimiento** | 1. Verifica `/-/ready` en Prometheus (`:9090`), targets activos en `UP` y al menos 9 reglas cargadas en `/api/v1/rules`.<br>2. Toma línea base de `http_server_requests_seconds_count`, envía 10 `GET /api/v1/catalogos/puertos` y comprueba incremento `>= 10` tras el ciclo de scrape.<br>3. Valida existencia de series `http_server_requests_seconds_bucket` (percentiles), `jvm_memory_used_bytes`, `system_cpu_usage` y `hikaricp_connections`.<br>4. Verifica Grafana (`/api/health`) y dashboard `transaduanas-monitoreo` (18 paneles). |
| **Criterio de Aceptación** | Targets `UP`, 9 reglas cargadas, delta `>= 10` exacto en Prometheus, series JVM/OS/BD presentes y dashboard operativo. |

---

## MON-04 — Disponibilidad HTTP (Blackbox Exporter) e Ingesta de Logs (Loki/Alloy)

| Campo | Detalle |
| :--- | :--- |
| **Pilar** | Disponibilidad Sintética y Agregación Centralizada de Logs |
| **Script** | [`mon04_disponibilidad_blackbox_e_ingesta_loki.py`](../../utilities/monitoreo/mon04_disponibilidad_blackbox_e_ingesta_loki.py) |
| **Procedimiento** | 1. Consulta `probe_success{job="transaduanas-http"}` en Prometheus validando los 4 sondeos (`app-landing`, `app-b2b`, `app-sga`, `api-catalogo-puertos`).<br>2. Verifica `up == 1` para `transaduanas-loki` y `transaduanas-alloy`.<br>3. Consulta Loki (`{job="transaduanas-logs"}`) directamente o vía proxy de Grafana confirmando recepción reciente de eventos. |
| **Criterio de Aceptación** | `probe_success == 1` en las 4 sondas, Alloy/Loki `UP` y eventos consultables en Loki. |

---

## MON-05 — Prueba de Carga Controlada y Calibración de Umbrales SLA/KPI

| Campo | Detalle |
| :--- | :--- |
| **Pilar** | Pruebas de Carga y Validación Continua (Paso 6 de la guía) |
| **Script** | [`mon05_carga_umbrales_y_resiliencia.py`](../../utilities/monitoreo/mon05_carga_umbrales_y_resiliencia.py) |
| **Procedimiento** | 1. Lanza ráfaga concurrente configurable (`--workers 12 --requests 120`) contra `/api/v1/health`, `/api/v1/catalogos/puertos` y `/api/v1/catalogos/tipos-carga`.<br>2. Calcula RPS, tasa de error `5xx`/red y percentiles cliente `p50`, `p95` y `p99`.<br>3. Si Prometheus está activo, contrasta `system_cpu_usage <= 85%`. |
| **Criterio de Aceptación** | Tasa de errores `<= 1.0%`, latencia `p95 <= 500 ms` y CPU host `<= 85%`. |

---

## MON-06 — Auditoría Estática de Configuración de Observabilidad (CI/CD Offline)

| Campo | Detalle |
| :--- | :--- |
| **Pilar** | Gobernanza, Seguridad y Retención (Pasos 2, 3 y 4) |
| **Script** | [`mon06_auditoria_config_monitoreo.py`](../../utilities/monitoreo/mon06_auditoria_config_monitoreo.py) |
| **Procedimiento** | 1. Verifica que todos los volúmenes montados en [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml) existan en el repo, que `:9086` no esté publicado al host y que Grafana no tenga acceso anónimo fijo.<br>2. Valida [`logback-spring.xml`](../../backend-sga/src/main/resources/logback-spring.xml) (formato JSON `StructuredLogEncoder`, retención `30d` app y `90d` errores) y [`application-monitoreo.properties`](../../backend-sga/src/main/resources/application-monitoreo.properties).<br>3. Valida las 9 alertas en [`reglas.yml`](../../utilities/monitoreo/config/prometheus/reglas.yml), el JSON de `transaduanas.json` (18 paneles) y configuraciones de Loki/Alloy/Blackbox. |
| **Criterio de Aceptación** | `0` hallazgos `FAIL` en modo offline/CI. |
