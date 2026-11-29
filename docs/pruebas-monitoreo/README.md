# Plan Maestro de Monitoreo y Observabilidad — TransAduanas

Documentación técnica de observabilidad, monitoreo y respuesta ante incidentes para **TransAduanas** (`sga-backend`, SPAs `app-sga`, `app-b2b`, `app-landing` y `mysql`), alineada con la guía de referencia (**Fundamentos, Mejores Prácticas y Plan de Monitoreo en 6 Pasos**) y optimizada con **herramientas justas y necesarias en Docker**.

> **Documentos relacionados:**  
> [Catálogo de Pruebas (`MON-01` a `MON-06`)](CASOS-PRUEBA-MONITOREO.md) · [Manual de Ejecución](MANUAL-EJECUCION.md) · [Plan de Mantenimiento](../mantenimiento/README.md) · [Plan de Seguridad](../pruebas-seguridad/README.md) · [Guía de Instalación](../instalacion.md).

---

## 1. Estrategia Docker y Selección del Stack ("Justas y Necesarias")

Dado que TransAduanas ya se despliega íntegramente sobre contenedores en [`docker-compose.yml`](../../docker-compose.yml), **la mejor práctica es ejecutar también Prometheus, Grafana, Loki, Alloy y Blackbox dentro de Docker** mediante [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml):

- **Red interna aislada:** `sga-backend:9086`, `loki:3100` y `blackbox:9115` se comunican por DNS interno de Compose (`http://sga-backend:9086/actuator/prometheus`) **sin exponer puertos de administración al host**.
- **Cero mantenimiento de binarios locales:** no requiere descargar ejecutables por sistema operativo ni scripts de arranque/parada manuales.
- **Portabilidad total:** mismo comportamiento en Linux, Windows (Docker Desktop) y CI/CD.

### Equivalencia frente a la guía de referencia (Stack ligero vs pesado)

| Pilar / Capa | Propuesta genérica de la guía | Stack elegido en TransAduanas | Por qué es suficiente (sin bloat) |
| :--- | :--- | :--- | :--- |
| **1. Logs estructurados** | Filebeat/Fluentd + Elasticsearch + Kibana (**ELK/EFK**) | **Grafana Alloy + Loki + Grafana** (sobre logs JSON de Logback + stdout Nginx) | ELK consume >2 GB RAM solo para Elasticsearch+Kibana; Loki+Alloy usa ~150 MB y se consulta dentro del mismo Grafana. |
| **2. Métricas y Alertas** | **Prometheus** + Alertmanager + **Grafana** | **Prometheus + Grafana** *(+ `alertmanager` opcional en `--profile alertas`)* | Prometheus recolecta Micrometer cada 5 s y evalúa las 9 reglas en [`reglas.yml`](../../utilities/monitoreo/config/prometheus/reglas.yml); Alertmanager se activa solo cuando se conecte Slack/SMTP. |
| **3. Trazas / Correlación** | OpenTelemetry / Jaeger / Elastic APM | **Correlación nativa por MDC (`requestId` + `jdbc_span_id`)** en JSON | TransAduanas es un monolito modular (`sga-backend` → `mysql`). [`HttpRequestLoggingFilter`](../../backend-sga/src/main/java/pe/sga/config/HttpRequestLoggingFilter.java) y [`JdbcRequestTracing`](../../backend-sga/src/main/java/pe/sga/config/JdbcRequestTracing.java) trazan petición → SQL sin desplegar un servidor APM adicional. |
| **4. Salud del Sistema (OS Health)** | `node_exporter` / `cAdvisor` / Netdata | **Métricas JVM/Host/Hikari** en `sga-backend` + **Blackbox Exporter** *(+ `cAdvisor` opcional en `--profile infra`)* | Cubre CPU del host/proceso, memoria JVM, hilos, GC, pool MySQL y disponibilidad HTTP de las 3 SPAs y API. |
| **5. Pruebas de Carga** | Apache **JMeter** / Gatling | **JMeter** ([`transaduanas_seguridad_dos.jmx`](../../utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx)) + [`mon05_carga_umbrales_y_resiliencia.py`](../../utilities/monitoreo/mon05_carga_umbrales_y_resiliencia.py) | Valida RPS, p95 y tasa de errores 5xx sin herramientas redundantes. |

---

## 2. Plan de Monitoreo en 6 Pasos

### Paso 1 — Inventario de Servicios Críticos, SLAs y KPIs

| Servicio | Puerto / Acceso | Criticidad | KPI / SLA Objetivo |
| :--- | :---: | :---: | :--- |
| **API Backend (`sga-backend`)** | `:8085` (negocio), `:9086` (interno métricas) | Crítico | Disponibilidad `>= 99.5%`, tasa 5xx `< 1%`, latencia `p95 <= 500 ms` |
| **Base de Datos (`mysql`)** | `:3306` | Crítico | Pool HikariCP sin saturación (`pending == 0`), queries sin errores JDBC |
| **SGA Interno (`app-sga`)** | `:5180` | Alto | HTTP `200` y contenido HTML válido en sondeo cada 5 s |
| **Portal B2B (`app-b2b`)** | `:5174` | Alto | HTTP `200` y disponibilidad continua de tracking/cotizaciones |
| **Landing Pública (`app-landing`)** | `:5173` | Medio | HTTP `200` |

### Paso 2 — Instrumentación y Privacidad (Cero PII)

1. **Logs JSON estructurados ([`logback-spring.xml`](../../backend-sga/src/main/resources/logback-spring.xml)):**
   - Usa `StructuredLogEncoder` nativo de Spring Boot (`logstash`) en `sga-backend.log` y `sga-backend-error.log`.
   - Campos clave: `@timestamp`, `level`, `service=sga-backend`, `requestId` (MDC), `logger_name`, `thread_name`, `message`.
2. **Correlación petición → base de datos:**
   - [`HttpRequestLoggingFilter.java`](../../backend-sga/src/main/java/pe/sga/config/HttpRequestLoggingFilter.java) valida/genera `X-Request-ID` (32 hex) y registra `request_completed method=... endpoint=... status=... duration_ms=...`.
   - [`JdbcRequestTracing.java`](../../backend-sga/src/main/java/pe/sga/config/JdbcRequestTracing.java) emite `jdbc_query_completed db_system=... jdbc_span_id=... operation=... outcome=... duration_ms=...`.
3. **Privacidad / No-PII:** Quedan explícitamente excluidos query strings, cuerpos JSON, cabeceras `Authorization`, contraseñas, sentencias SQL, parámetros y mensajes de excepción del driver SQL.
4. **Endpoint `/actuator/prometheus` ([`application-monitoreo.properties`](../../backend-sga/src/main/resources/application-monitoreo.properties) + [`MonitoringSecurityConfig.java`](../../backend-sga/src/main/java/pe/sga/config/MonitoringSecurityConfig.java)):**
   - Puerto dedicado `:9086` (aislado de `:8085`), exponiendo únicamente `health` y `prometheus` con histogramas (`p50`, `p95`, `p99`). `/actuator/env`, `/actuator/heapdump` y `/actuator/beans` permanecen denegados.

### Paso 3 — Despliegue y Políticas de Retención

| Almacén | Retención configurada | Origen / Archivo |
| :--- | :---: | :--- |
| **Logs de aplicación (`sga-backend.log`)** | **30 días** (`maxFileSize: 50MB`, cap `2GB`) | [`logback-spring.xml`](../../backend-sga/src/main/resources/logback-spring.xml) |
| **Logs de error y auditoría (`sga-backend-error.log`)** | **90 días** (`WARN`/`ERROR`, cap `1GB`) | [`logback-spring.xml`](../../backend-sga/src/main/resources/logback-spring.xml) |
| **Logs centralizados en Loki** | **30 días** (`720h`) | [`loki.yml`](../../utilities/monitoreo/config/loki/loki.yml) |
| **Métricas Prometheus** | **30 días** / **512 MB** (`PROMETHEUS_RETENTION_*`) | [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml) |

### Paso 4 — Dashboards y Alertas Accionables

- **Dashboard Grafana (`transaduanas-monitoreo`):** 18 paneles en [`transaduanas.json`](../../utilities/monitoreo/config/grafana/dashboards/transaduanas.json) cubriendo recolección, RPS, errores 5xx, latencias `p50/p95/p99`, tasa por endpoint, memoria JVM, CPU host/proceso, GC, conexiones HikariCP, hilos Java, disponibilidad Blackbox e ingesta/búsqueda de logs Loki.
- **Reglas de alerta ([`reglas.yml`](../../utilities/monitoreo/config/prometheus/reglas.yml)):**

| Alerta | Condición | Ventana (`for`) | Severidad |
| :--- | :--- | :---: | :---: |
| `BackendSinMetricas` | `up{job="transaduanas-backend"} == 0` | `30s` | `critical` |
| `TasaErroresHTTPAlta` | Errores `5xx` de negocio `> 1%` | `5m` | `critical` |
| `LatenciaP95Alta` | `p95 > 500 ms` (excluyendo `/actuator.*`) | `5m` | `warning` |
| `CPUHostAlta` | `system_cpu_usage > 0.85` (85%) | `5m` | `warning` |
| `DisponibilidadHTTPFallida` | `probe_success == 0` (SPAs o `/catalogos/puertos`) | `15s` | `critical` |
| `SondeoHTTPNoDisponible` | `up{job="transaduanas-http"} == 0` | `30s` | `critical` |
| `IngestaLogsInterrumpida` | 2 min sin líneas en Loki con backend y Loki `UP` | `5s` | `critical` |
| `RecolectorLogsNoDisponible` | `up{job="transaduanas-alloy"} == 0` | `30s` | `warning` |
| `ReceptorLogsNoDisponible` | `up{job="transaduanas-loki"} == 0` | `30s` | `critical` |

### Paso 5 — Playbooks de Respuesta a Incidentes

| Alerta | 1. Diagnóstico Rápido | 2. Mitigación Temporal | 3. Solución Definitiva y Postmortem |
| :--- | :--- | :--- | :--- |
| **`BackendSinMetricas`** | `docker compose ps` y `docker compose logs --tail=100 sga-backend`; revisar OOM (`137`) o fallo MySQL. | `docker compose restart sga-backend`; si falló un despliegue, revertir al tag Docker previo. | Corregir causa raíz (memoria `-Xmx`, arranque BD, perfil `monitoreo`) y registrar *postmortem*. |
| **`TasaErroresHTTPAlta`** | En Grafana *Explore* (Loki): `{job="transaduanas-logs", service_name="sga-backend"} \| json \| level="ERROR"`; seguir `requestId` y `jdbc_span_id`. | Si es fallo tras cambio reciente, rollback de imagen `sga-backend`; si es saturación BD, verificar `mysql`. | Parchear endpoint/excepción, agregar prueba de regresión en `backend-sga/src/test/` y documentar. |
| **`LatenciaP95Alta`** | Revisar en dashboard: endpoint lento (*Solicitudes por endpoint*), `hikaricp_connections_active`, `jvm_gc_pause_seconds_sum`. | Escalar pool de conexiones o reiniciar contenedor si hay fuga de memoria/hilos; activar caché si aplica. | Optimizar consulta SQL/JPA (índices, N+1), ajustar heap JVM y recalibrar con `MON-05`. |
| **`CPUHostAlta`** | Identificar proceso/contenedor con `docker stats`; correlacionar con picos RPS o generación masiva de PDFs (`openhtmltopdf`). | Limitar ráfagas/concurrencia temporalmente o reiniciar contenedor bloqueado. | Optimizar tareas intensivas (PDF/consultas) o asignar límites/recursos adecuados al host. |
| **`DisponibilidadHTTPFallida`** | Verificar qué target falló en `http://localhost:9090/targets` (`app-sga`, `app-b2b`, `app-landing` o API). | `docker compose restart <servicio_nginx>` o `sga-backend`. | Revisar `nginx.conf`, build Vite o salud del upstream y validar con `MON-04`. |
| **`IngestaLogsInterrumpida`** | Confirmar tráfico real (sistema inactivo no genera logs); revisar `docker compose logs alloy loki`. | Generar tráfico (`curl /api/v1/catalogos/puertos`) o `docker compose restart alloy`. | Verificar montaje de volumen `sga-logs` y permisos de `/var/run/docker.sock`. |

### Paso 6 — Validación Continua y Pruebas

La suite automatizada [`utilities/monitoreo/`](../../utilities/monitoreo/README.md) (`MON-01` a `MON-06`) valida la configuración estática en CI y el comportamiento real en ejecución.
