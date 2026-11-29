# Plan de Mantenimiento — TransAduanas (SGA)

Plan operativo de **mantenimiento preventivo, correctivo y evolutivo** para **TransAduanas**, construido sobre el stack **Docker Compose** (`sga-backend`, `mysql`, `app-sga`, `app-b2b`, `app-landing` + stack de observabilidad en [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml)) y alineado con la guía de monitoreo y observabilidad (`S16_s31`).

> **Documentación relacionada:**  
> [Plan Maestro de Monitoreo](../pruebas-monitoreo/README.md) · [Manual de Ejecución de Monitoreo](../pruebas-monitoreo/MANUAL-EJECUCION.md) · [Plan de Seguridad](../pruebas-seguridad/README.md) · [Guía de Instalación](../instalacion.md).

---

## 1. Objetivos y Alcance Operativo

- **Continuidad operativa:** Garantizar la disponibilidad del SGA interno (`:5180`), Portal B2B (`:5174`) y API REST (`:8085`) conforme a los KPIs de monitoreo (`error rate 5xx < 1%`, `p95 <= 500 ms`, `CPU <= 85%`).
- **Trazabilidad y cumplimiento:** Preservar registros estructurados JSON sin datos sensibles (PII/credenciales) durante **30 días** para operación y **90 días** para auditoría de errores.
- **Recuperación verificada (objetivos propuestos para formalizar con gerencia):**
  - **RPO (Punto Objetivo de Recuperación):** `<= 24 horas` (respaldo diario automatizado de MySQL y documentos `uploads`).
  - **RTO (Tiempo Objetivo de Recuperación):** `<= 60 minutos` para levantar contenedores y restaurar `SGAdb` desde el último respaldo verificado.

---

## 2. Programa de Mantenimiento Preventivo

### 2.1 Calendario de Tareas Recurrentes

| Frecuencia | Área | Tarea Preventiva | Cómo Ejecutar / Verificar |
| :--- | :--- | :--- | :--- |
| **Diario** *(automatizado / revisión 5 min)* | **Salud y Alertas** | Revisar panel Grafana (`transaduanas-monitoreo`) y estado `UP` de los 4 targets en Prometheus. Confirmar cero alertas activas (`BackendSinMetricas`, `DisponibilidadHTTPFallida`, `IngestaLogsInterrumpida`). | <http://127.0.0.1:9090/alerts> y <http://127.0.0.1:3000> |
| **Diario** *(cron / tarea programada)* | **Respaldo BD (`mysql`)** | Generar dump consistente de `SGAdb` (`--single-transaction`) comprimido con rotación mínima de 14–30 días fuera del host o en almacenamiento seguro. | `docker compose exec -T mysql mysqldump --single-transaction -u"$DB_USERNAME" -p"$DB_PASSWORD" SGAdb \| gzip > backup_SGAdb_$(date +%F).sql.gz` |
| **Semanal** | **Capacidad y Logs** | Verificar espacio en disco del host y tamaño de volúmenes Docker (`sga-mysql-data`, `sga-uploads`, `sga-logs`, `sga-prometheus-data`, `sga-loki-data`). Confirmar que Logback comprime `.log.gz` correctamente. | `docker system df -v` y revisión de `logs/archived/` |
| **Semanal** | **Pruebas de Monitoreo** | Ejecutar la suite automática `MON-01` a `MON-06` para confirmar correlación `X-Request-ID`, ingesta Loki, métricas y ausencia de PII en logs. | `python3 utilities/monitoreo/ejecutar_todas_monitoreo.py --modo completo` |
| **Mensual** | **Calibración de Umbrales y Carga** | Ejecutar prueba de carga (`MON-05` o JMeter), revisar falsos positivos en [`reglas.yml`](../../utilities/monitoreo/config/prometheus/reglas.yml) y recalibrar umbrales (`p95`, `CPU`, `5xx`) según crecimiento de tráfico. | `python3 utilities/monitoreo/mon05_carga_umbrales_y_resiliencia.py --workers 20 --requests 200` |
| **Mensual** | **Seguridad y Dependencias (SCA/CI)** | Ejecutar auditoría estática de seguridad y dependencias (`mvnw dependency:tree`, `npm audit`, `trivy` si aplica). | `python3 utilities/seguridad/ejecutar_todas_seguridad.py --modo estatico --con-sca` |
| **Mensual** | **Simulacro de Restauración** | Restaurar el último respaldo `SGAdb` en una base temporal aislada y validar integridad de tablas e inicio de `sga-backend` (un respaldo sin prueba de restauración no garantiza RPO). | Levantar instancia temporal o esquema de prueba y ejecutar `gunzip -c backup.sql.gz \| mysql ...` |
| **Trimestral** | **Rotación de Secretos y Actualizaciones** | Rotar `JWT_SECRET`, `DB_PASSWORD` y `GRAFANA_ADMIN_PASSWORD` en `.env`; actualizar imágenes base Docker (`mysql:8.4`, `temurin:21`, `nginx`, `prometheus`, `grafana`) y validar suite completa (`mvn test` + `seguridad` + `monitoreo`). | Actualizar `.env`, reconstruir con `docker compose up -d --build` y correr pruebas |

### 2.2 Política de Retención de Datos y Almacenamiento

| Tipo de Dato | Retención | Límite / Mecanismo | Ubicación de Configuración |
| :--- | :---: | :--- | :--- |
| **Logs operativos (`sga-backend.log`)** | 30 días | `50 MB`/archivo, tope `2 GB`, compresión `.gz` | [`logback-spring.xml`](../../backend-sga/src/main/resources/logback-spring.xml) |
| **Logs de errores y auditoría (`sga-backend-error.log`)** | 90 días | Niveles `WARN`/`ERROR`, `50 MB`/archivo, tope `1 GB` | [`logback-spring.xml`](../../backend-sga/src/main/resources/logback-spring.xml) |
| **Logs centralizados (Loki)** | 30 días (`720h`) | Compactador filesystem activo | [`loki.yml`](../../utilities/monitoreo/config/loki/loki.yml) |
| **Series temporales (Prometheus)** | 30 días | Tope `512 MB` (`PROMETHEUS_RETENTION_*`) | [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml) |
| **Respaldos de Base de Datos (`SGAdb`)** | 30 días | Copias diarias comprimidas (idealmente cifradas y fuera del mismo disco) | Script cron del servidor / almacenamiento externo |

---

## 3. Mantenimiento Correctivo y Gestión de Incidentes

### 3.1 Flujo Estándar ante Alertas (Paso 5 de la Guía)

1. **Detección:** Alerta activa en Prometheus/Grafana (`critical` o `warning`) o reporte de usuario.
2. **Diagnóstico rápido (< 5 min):**
   - Consultar estado de contenedores: `docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml ps`.
   - En Grafana → *Explore* → **Loki TransAduanas**, filtrar errores recientes:
     `{job="transaduanas-logs", service_name="sga-backend"} | json | level="ERROR"`
   - Tomar el `requestId` del incidente y buscar toda la traza HTTP + `jdbc_query_completed` (`jdbc_span_id`) asociada.
3. **Mitigación temporal (< 15 min):**
   - Si es bloqueo puntual: reinicio controlado (`docker compose restart sga-backend`).
   - Si proviene de un despliegue reciente: rollback a la imagen Docker anterior estable y verificar salud con `MON-01`.
4. **Solución definitiva:** Corregir código/configuración/consulta SQL, añadir prueba unitaria o de integración en `backend-sga/src/test/` y validar con `MON-06` + `SEG-12`.
5. **Postmortem (obligatorio para incidentes `critical`):** Documentar causa raíz, línea de tiempo, impacto, acciones preventivas y si requiere ajustar un umbral en [`reglas.yml`](../../utilities/monitoreo/config/prometheus/reglas.yml).

*(Consulta los playbooks detallados por cada alerta en el [Plan Maestro de Monitoreo](../pruebas-monitoreo/README.md#paso-5--playbooks-de-respuesta-a-incidentes).)*

### 3.2 Plantilla Corta de Postmortem

```markdown
- **Fecha / Duración:** YYYY-MM-DD HH:MM – HH:MM (UTC-5)
- **Alerta disparada / Severidad:** ej. TasaErroresHTTPAlta (critical)
- **Servicios afectados:** sga-backend / app-b2b / mysql
- **RequestId de muestra:** <uuid-32-hex>
- **Causa raíz:** Descripción técnica objetiva (sin culpables)
- **Mitigación aplicada:** Acción inmediata que restauró el servicio
- **Acciones preventivas:** [ ] Parche + test  [ ] Ajuste de umbral  [ ] Backup/capacidad
```

---

## 4. Mantenimiento Evolutivo (Brechas Identificadas vs Guía `S16_s31`)

El proyecto ya cubre los pilares esenciales sin sobrecarga. Las siguientes evoluciones se activan **solo cuando el crecimiento operativo lo justifique**:

| Mejora Evolutiva | Cuándo Activarla | Estado Actual en TransAduanas |
| :--- | :--- | :--- |
| **Notificaciones externas (Alertmanager → Slack / Correo)** | Al pasar a producción con guardia operativa 24/7 | Perfil listo `--profile alertas` en [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml); falta solo webhook/SMTP en [`alertmanager.yml`](../../utilities/monitoreo/config/alertmanager/alertmanager.yml). |
| **Métricas de I/O y RAM por contenedor (`cAdvisor`)** | Si `mysql` o `sga-backend` muestran contención de disco o memoria | Perfil listo `--profile infra` en [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml). |
| **Hardening Nginx y Rate Limiting** | Antes de exponer el stack a Internet | Hallazgos documentados en [`docs/pruebas-seguridad/`](../pruebas-seguridad/README.md) (`SEG-04`, `SEG-05`). |
| **OpenTelemetry / Jaeger** | Únicamente si el sistema se divide en múltiples microservicios | No necesario hoy: el monolito modular ya correlaciona HTTP → JDBC vía `requestId` y `jdbc_span_id`. |
