# Manual de Ejecución — Monitoreo y Pruebas (`MON-01` a `MON-06`)

Guía operativa paso a paso para levantar el stack esencial de monitoreo de **TransAduanas** en Docker (o en modo desarrollo local) y ejecutar las pruebas automatizadas de [`utilities/monitoreo/`](../../utilities/monitoreo/).

> Ver también: [Plan Maestro de Monitoreo](README.md) · [Catálogo `MON-01` a `MON-06`](CASOS-PRUEBA-MONITOREO.md) · [Plan de Mantenimiento](../mantenimiento/README.md).

---

## 1. Requisitos Previos

| Modo de Ejecución | Requisitos | Verificación |
| :--- | :--- | :--- |
| **Auditoría estática (`--modo estatico`)** | Python 3.10+ (solo biblioteca estándar) | `python3 --version` |
| **Stack completo en Docker (Recomendado)** | Docker Engine + Docker Compose v2, ~1.5 GiB RAM libres | `docker compose version` |
| **Backend local sin Docker** | Java 21, MySQL 8.4 en `:3306`, Python 3.10+ | `java -version` |
| **Pruebas de carga extendidas (Opcional)** | Apache JMeter 5.6+ | `jmeter -v` |

---

## 2. Paso 1: Configurar Variables de Entorno

Si aún no existe `.env` en la raíz del proyecto, créalo desde `.env.example`:

```bash
cp .env.example .env
```

Asegúrate de definir contraseñas reales (no valores de ejemplo) para:

```env
MYSQL_ROOT_PASSWORD=...
DB_USERNAME=sga_user
DB_PASSWORD=...
JWT_SECRET=... # mínimo 32 caracteres aleatorios

# Monitoreo
GRAFANA_ADMIN_PASSWORD=clave_larga_para_grafana
GF_AUTH_ANONYMOUS_ENABLED=false
PROMETHEUS_RETENTION_TIME=30d
PROMETHEUS_RETENTION_SIZE=512MB
```

> [!NOTE]
> Si trabajas en un entorno local aislado y deseas visualizar Grafana sin iniciar sesión, puedes cambiar temporalmente `GF_AUTH_ANONYMOUS_ENABLED=true` en tu `.env` local (nunca en servidores compartidos o producción).

---

## 3. Paso 2: Levantar Aplicación y Stack de Monitoreo en Docker

### Stack esencial (5 contenedores: Prometheus, Grafana, Loki, Alloy, Blackbox)

```bash
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml up -d --build
```

### Perfiles opcionales (según necesidad)

- **Con Alertmanager** (para enrutamiento de notificaciones):
  ```bash
  docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml --profile alertas up -d --build
  ```
- **Con cAdvisor** (métricas de CPU/RAM/I/O por contenedor en host Linux):
  ```bash
  docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml --profile infra up -d --build
  ```

### Verificación rápida de servicios

```bash
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml ps
curl -s http://127.0.0.1:9090/-/ready
```

Accesos locales (`127.0.0.1`):
- **Grafana:** <http://127.0.0.1:3000> (usuario `admin`, clave `GRAFANA_ADMIN_PASSWORD`)
- **Prometheus:** <http://127.0.0.1:9090> (Targets y 9 alertas)
- **SGA Interno:** <http://localhost:5180> · **Portal B2B:** <http://localhost:5174> · **Landing:** <http://localhost:5173> · **API:** <http://localhost:8085>

*(Alternativa sin Docker para desarrollo Java local)*:
```bash
cd backend-sga
SPRING_PROFILES_ACTIVE=monitoreo ./mvnw spring-boot:run
```

---

## 4. Paso 3: Ejecutar Pruebas de Monitoreo (`MON-01` a `MON-06`)

### 4.1 Modo Estático / Offline (ideal para CI/CD sin Docker)

```bash
python3 utilities/monitoreo/ejecutar_todas_monitoreo.py --modo estatico
```

### 4.2 Modo Completo (contra stack Docker o local activo)

Si Grafana tiene el acceso anónimo deshabilitado (`false`), pasa `GRAFANA_ADMIN_PASSWORD` en el entorno para que `MON-03` y `MON-04` validen el dashboard y el proxy Loki:

```bash
export GRAFANA_ADMIN_PASSWORD="tu_clave_de_grafana"
python3 utilities/monitoreo/ejecutar_todas_monitoreo.py --modo completo
```

Los reportes consolidados se generan en:
- `utilities/monitoreo/reportes/RESUMEN-EJECUCION.md`
- `utilities/monitoreo/reportes/RESUMEN-EJECUCION.json`
- Reportes individuales `mon01_*.json` a `mon06_*.json`

### 4.3 Ejecución individual de pruebas específicas

```bash
python3 utilities/monitoreo/mon01_salud_y_seguridad_actuator.py
python3 utilities/monitoreo/mon02_logs_json_y_correlacion.py
python3 utilities/monitoreo/mon03_metricas_prometheus_grafana.py
python3 utilities/monitoreo/mon04_disponibilidad_blackbox_e_ingesta_loki.py
python3 utilities/monitoreo/mon05_carga_umbrales_y_resiliencia.py --workers 20 --requests 200
python3 utilities/monitoreo/mon06_auditoria_config_monitoreo.py
```

### 4.4 Prueba de Carga con Apache JMeter (Opcional / Calibración avanzada)

La guía recomienda Apache JMeter para calibrar umbrales de latencia y tasa de errores bajo tráfico concurrente. Puedes reutilizar el plan JMeter del repositorio:

```bash
jmeter -n -t utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx \
  -Jhost=127.0.0.1 -Jport=8085 \
  -l utilities/monitoreo/reportes/carga_jmeter.jtl
```

Mientras corre JMeter, observa en Grafana (<http://127.0.0.1:3000/d/transaduanas-monitoreo>) la evolución de `p50/p95/p99`, `CPU`, `HikariCP` y `Errores HTTP 5xx`.

---

## 5. Operación Diaria y Limpieza

```bash
# Ver logs de las herramientas de monitoreo
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml logs -f prometheus alloy loki

# Recargar reglas o configuración de Prometheus sin reconstruir
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml restart prometheus

# Detener todo conservando datos históricos y base MySQL
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml down
```

> [!WARNING]
> Nunca ejecutes `docker compose down -v` en un entorno con datos que quieras conservar: elimina también `sga-mysql-data`, `sga-uploads`, `sga-prometheus-data`, `sga-loki-data` y `sga-grafana-data`.
