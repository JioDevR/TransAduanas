# Guía de monitoreo — TransAduanas (SGA)

> [!NOTE]
> La documentación completa y actualizada de observabilidad y pruebas se encuentra en la carpeta [**`docs/pruebas-monitoreo/`**](pruebas-monitoreo/README.md):
> - [**Plan Maestro de Monitoreo y Observabilidad**](pruebas-monitoreo/README.md) *(estrategia Docker, stack mínimo, plan de 6 pasos y playbooks)*
> - [**Catálogo de Casos de Prueba (`MON-01` a `MON-06`)**](pruebas-monitoreo/CASOS-PRUEBA-MONITOREO.md)
> - [**Manual de Ejecución**](pruebas-monitoreo/MANUAL-EJECUCION.md)
> - [**Plan de Mantenimiento**](mantenimiento/README.md)

## Inicio Rápido con Docker Compose

1. Configura `.env` desde `.env.example` (incluyendo `GRAFANA_ADMIN_PASSWORD`).
2. Levanta aplicación + stack esencial de monitoreo (**Prometheus**, **Grafana**, **Loki**, **Alloy** y **Blackbox Exporter**):

```bash
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml up -d --build
```

3. Verifica y ejecuta la suite de monitoreo ([`utilities/monitoreo/`](../utilities/monitoreo/README.md)):

```bash
# Auditoría estática offline (CI/CD)
python3 utilities/monitoreo/ejecutar_todas_monitoreo.py --modo estatico

# Suite completa contra el stack activo
python3 utilities/monitoreo/ejecutar_todas_monitoreo.py --modo completo
```

4. Accesos locales:
   - **Grafana:** <http://127.0.0.1:3000> (`admin` / `GRAFANA_ADMIN_PASSWORD`)
   - **Prometheus:** <http://127.0.0.1:9090>
   - **Métricas Backend (`:9086`):** aisladas en la red interna de Docker (no expuestas al host).
