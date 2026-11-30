# Manual de Ejecución y Validación Manual — Pruebas de Sistema (`backend-sga`)

Guía para lanzar la suite automatizada de **12 pruebas de sistema E2E** (`@Tag("sistema")`), ejecutar la pirámide completa del backend (`518` pruebas) y reproducir manualmente los flujos de sistema de extremo a extremo.

---

## 1. Requisitos Previos (Qué Necesitas)

### Para la suite automatizada (`@Tag("sistema")`)
| Requisito | Detalle | Verificación |
| :--- | :--- | :--- |
| **Java JDK** | **JDK 21** o superior (compila `--release 21`; validado en OpenJDK 27.0.1.1) | `java -version` |
| **Maven Wrapper** | Incluido en `backend-sga/mvnw` (`mvnw.cmd` en Windows) | `cd backend-sga && ./mvnw -version` |
| **RAM libre** | ~512 MB para levantar contexto Spring Boot + Tomcat + H2 | — |

> [!NOTE]
> Las pruebas `@Tag("sistema")` reutilizan el perfil en memoria `integration` y almacenamiento temporal autolimpiable, por lo que **no requieren MySQL, Docker ni frontends levantados** para ejecutarse automáticamente.

---

## 2. Cómo Lanzar las Pruebas Automatizadas

Sitúate en `backend-sga/`:

```bash
cd backend-sga
```

### 2.1 Ejecutar únicamente la suite de Sistema (`PS-01` a `PS-12`)

**Linux / macOS:**
```bash
./mvnw test -Dgroups=sistema
```

**Windows (PowerShell / CMD):**
```powershell
.\mvnw.cmd test -Dgroups=sistema
```

### 2.2 Ejecutar toda la pirámide completa (Unitarias + Integración + Sistema + JaCoCo)

**Linux / macOS:**
```bash
./mvnw clean verify
```

**Windows (PowerShell / CMD):**
```powershell
.\mvnw.cmd clean verify
```

Resultado esperado: **518 pruebas** (`488` unitarias + `18` integración + `12` sistema), `0` fallos, `0` errores y `jacoco-check` (`>= 70%`) aprobado.

### 2.3 Resumen automático por `@Tag` al finalizar cada ejecución
Cada vez que ejecutas `./mvnw test` o `./mvnw clean verify` (con o sin `-Dgroups=...`), el listener [`ResumenPorTagTestListener`](../../../backend-sga/src/test/java/pe/sga/support/ResumenPorTagTestListener.java) imprime al final de la consola —y guarda en `backend-sga/target/surefire-reports/resumen-por-tag.txt`— una tabla con totales por etiqueta (`unitaria`, `integracion`, `sistema`) y el listado detallado de cada prueba ejecutada (`[OK]`, `[FAIL]`, `[SKIP]`) con su duración.

### 2.4 Ejecutar una clase o escenario puntual (`PS-*`)

```bash
# Flujos macro E2E (PS-01 a PS-03)
./mvnw test -Dtest=EndToEndOperacionesSystemTest

# Matriz RBAC 7 actores, usuarios, auditoría y TI (PS-04 a PS-07)
./mvnw test -Dtest=SecurityAndAdminTiSystemTest

# Contratos públicos, reglas negativas, aislamiento B2B y concurrencia (PS-08 a PS-12)
./mvnw test -Dtest=SystemContractsAndResilienceTest

# Un único escenario (ejemplo PS-01)
./mvnw test -Dtest=EndToEndOperacionesSystemTest#cicloCompletoImportacionCanalRojo_funcionaDePrincipioAFin
```

---

## 3. Cómo Realizar Manualmente las Pruebas de Sistema

Para validar el sistema **manualmente de punta a punta** con los aplicativos reales levantados (API + MySQL + Frontends Vue o `curl`/Postman):

### Requisitos para la prueba manual completa
1. **MySQL 8.4** con [`db/schema.sql`](../../../db/schema.sql) y [`db/seed.sql`](../../../db/seed.sql) ejecutados.
2. **Backend** ejecutándose en `http://localhost:8085` (con `application-local.properties` configurado):
   ```bash
   cd backend-sga && ./mvnw spring-boot:run -Dspring-boot.run.profiles=monitoreo
   ```
3. *(Opcional si se prueba con interfaz gráfica)* **Frontends** levantados (`app-sga` en `:5180` y `app-b2b` en `:5174`), según [`docs/instalacion.md`](../../instalacion.md).
4. **Cuentas de prueba** para los roles (`admin`, usuarios internos por rol y cuentas portal `20370146994` / `20511894520`).

### Guion Manual de Validación de Sistema (`PS-01` a `PS-12`)

1. **Ciclo E2E Importación (`PS-01`)**:
   - Como `AGENTE_COMERCIAL`, crea un prospecto, formalízalo (`PATCH /api/v1/clientes/{id}/convertir-cliente`) y crea una cotización `IMPORTACION_DEFINITIVA`.
   - Envíala a aduanas (`PATCH .../enviar-aduanas`) y apruébala como `SUPERVISOR_ADUANERO` (`PATCH .../revision`).
   - Como `ADMINISTRADOR_TI`, crea cuenta Portal B2B con `debeCambiarPassword: true`; inicia sesión en el portal y cambia la contraseña (`POST /api/v1/portal/auth/cambiar-password`).
   - En el portal, acepta la cotización y registra un voucher >30%. Como `CONTADOR`, apruébalo (`PATCH /api/v1/finanzas/anticipos/{idPago}/validar`).
   - Como `AGENTE_ADUANERO`, abre el expediente, confirma zarpe, confirma arribo, asigna canal `ROJO`, registra cuadrilla/cita, finaliza revisión, registra levante, registra ingreso y autoriza salida en almacén (`PATCH /api/v1/almacen/{id}/autorizar-salida`).
   - Como `CONTADOR`, emite y paga la liquidación. Finalmente, como `AGENTE_ADUANERO`, emite el informe de conformidad, descarga su PDF y cierra el expediente (`PATCH /api/v1/expedientes/{id}/cerrar`). Verifica en el Portal B2B que el expediente figure `CERRADO`.

2. **Ciclo E2E Exportación desde Portal (`PS-02`)**:
   - Como `CLIENTE_PORTAL`, solicita cotización `EXPORTACION_DEFINITIVA` con `servicioTransporte: true` (`POST /api/v1/portal/cotizaciones/solicitar`).
   - Completa asignación/cotización, aprobación, pago y apertura de expediente; ejecuta recojo exportación (`POST .../solicitar-recojo-exportacion`), ingreso origen, canal `VERDE`, embarque, recepción exterior y cierre.

3. **Subsanación de Voucher y Canal Naranja (`PS-03`)**:
   - Marca un voucher como `OBSERVADO` desde Contabilidad, corrígelo desde Portal B2B (`PUT /api/v1/portal/pagos/anticipos/{idPago}/corregir`), apruébalo y prueba la transmisión en expediente `NARANJA` (`POST .../canal-naranja/enviar-sunat`).

4. **Matriz RBAC de los 7 Actores (`PS-04`)**:
   - Intenta acceder con tokens de `AGENTE_COMERCIAL`, `CONTADOR`, `AGENTE_ADUANERO` y `CLIENTE_PORTAL` a `GET /api/v1/admin/auditoria` (todos deben recibir `403` excepto `ADMINISTRADOR_TI`).
   - Verifica que `CLIENTE_PORTAL` recibe `403` en `/api/v1/auth/me` y que los roles internos reciben `403` en `/api/v1/portal/perfil`.

5. **Ciclo de Usuarios, Auditoría y Limpieza TI (`PS-05`, `PS-06`, `PS-07`)**:
   - Como `ADMINISTRADOR_TI`, crea un usuario en `POST /api/v1/usuarios`, desactívalo (`DELETE`), verifica que el login falle, reactívalo, resetea su contraseña (`PATCH .../reset-password`) y verifica que solo funcione la clave nueva.
   - Consulta `GET /api/v1/admin/auditoria` y descarga `/api/v1/admin/auditoria/exportar-pdf`.
   - Coloca un archivo temporal de prueba en tu carpeta `STORAGE_DIR` (sin registrarlo en BD), consulta `/api/v1/admin/sistema/almacenamiento` y ejecuta `POST /api/v1/admin/sistema/almacenamiento/depurar-huerfanos` comprobando que elimine el archivo huérfano sin tocar documentos válidos.

6. **Inmutabilidad, Aislamiento B2B y Salud (`PS-08`–`PS-12`)**:
   - Intenta editar (`PUT`) un expediente ya `CERRADO` (debe responder `400`).
   - Intenta consultar una cotización/expediente de `Camposol` con el token de `LG` (debe responder `403` o `404`).
   - Comprueba `GET /api/v1/health` y `GET http://127.0.0.1:9086/actuator/prometheus`.

---

## 4. Solución de Problemas Comunes

| Problema | Causa | Solución |
| :--- | :--- | :--- |
| `400` en `solicitar-recojo-exportacion` | La cotización asociada no tiene `servicioTransporte: true` | Activar `servicioTransporte: true` al solicitar/crear o editar la cotización antes de abrir el expediente. |
| `400` al intentar cerrar un expediente (`PATCH .../cerrar`) | El expediente aún no alcanza el estado `LEVANTE_AUTORIZADO` | Completar el flujo de canal SUNAT (`levante` / `finalizar-revision`) antes de cerrar. |
| `404` / `No static resource` al autorizar salida de almacén | El endpoint es `PATCH /api/v1/almacen/{idControlAlmacen}/autorizar-salida` y el ID en el JSON se llama `idControlAlmacen` | Usar exactamente `idControlAlmacen` y la ruta `/autorizar-salida`. |
