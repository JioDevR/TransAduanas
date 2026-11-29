# Suite de Monitoreo y Observabilidad — TransAduanas

Conjunto esencial de configuraciones Docker y pruebas automatizadas de observabilidad para **TransAduanas** (`sga-backend`, `app-sga`, `app-b2b`, `app-landing` y `mysql`).

> Documentación completa: [Plan Maestro de Monitoreo](../../docs/pruebas-monitoreo/README.md) · [Catálogo `MON-01` a `MON-06`](../../docs/pruebas-monitoreo/CASOS-PRUEBA-MONITOREO.md) · [Manual de Ejecución](../../docs/pruebas-monitoreo/MANUAL-EJECUCION.md) · [Plan de Mantenimiento](../../docs/mantenimiento/README.md).

## Estructura

- `config/` — Configuraciones activas montadas por [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml) (`prometheus`, `reglas.yml`, `blackbox`, `loki`, `alloy`, `grafana`, `alertmanager`).
- `config.py` — Cliente HTTP stdlib, helpers PromQL/Loki/Grafana y reportes JSON.
- `mon01_salud_y_seguridad_actuator.py` — Salud API (`:8085`) y aislamiento de Actuator (`:9086`).
- `mon02_logs_json_y_correlacion.py` — Logs JSON estructurados, correlación `X-Request-ID`/`jdbc_span_id` y privacidad (no PII/SQL).
- `mon03_metricas_prometheus_grafana.py` — Métricas Micrometer (RPS, p50/p95/p99, JVM, CPU, HikariCP), 9 reglas Prometheus y dashboard Grafana.
- `mon04_disponibilidad_blackbox_e_ingesta_loki.py` — Sondeos HTTP Blackbox e ingesta real de logs en Loki/Alloy.
- `mon05_carga_umbrales_y_resiliencia.py` — Carga controlada para calibrar umbrales (`error rate <= 1%`, `p95 <= 500ms`, `CPU <= 85%`).
- `mon06_auditoria_config_monitoreo.py` — Auditoría estática offline para CI/CD (no requiere Docker levantado).
- `ejecutar_todas_monitoreo.py` — Orquestador (`--modo estatico` / `--modo completo`).

## Uso rápido

```bash
# 1. Auditoría estática offline (CI/CD o sin Docker)
python3 utilities/monitoreo/ejecutar_todas_monitoreo.py --modo estatico

# 2. Levantar aplicación + monitoreo esencial en Docker
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml up -d --build

# 3. Suite completa contra el stack activo
python3 utilities/monitoreo/ejecutar_todas_monitoreo.py --modo completo
```
