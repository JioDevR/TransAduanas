# Manual de Ejecución y Validación Manual — Pruebas de Integración (`backend-sga`)

Guía práctica para ejecutar las **18 pruebas de integración automatizadas** (`@Tag("integracion")`), combinar toda la batería del backend (`unitaria` + `integracion`), interpretar los reportes de JaCoCo y reproducir manualmente los escenarios de integración sobre un entorno real.

---

## 1. Qué Necesitas para Ejecutar las Pruebas de Integración

### Suite automatizada (`@Tag("integracion")`)
| Requisito | Detalle | Verificación |
| :--- | :--- | :--- |
| **Java JDK** | **JDK 21** o superior (compilado con `--release 21`; validado en OpenJDK 27.0.1.1) | `java -version` |
| **Maven Wrapper** | Incluido en `backend-sga/mvnw` y `backend-sga/mvnw.cmd` | `cd backend-sga && ./mvnw -version` |
| **Memoria RAM libre** | ~512 MB adicionales para levantar el contexto Spring Boot + Tomcat + H2 en memoria | — |

> [!NOTE]
> La suite automatizada `@Tag("integracion")` usa [`application-integration.properties`](../../../backend-sga/src/test/resources/application-integration.properties) con **H2 en modo MySQL** y directorio temporal automático en disco (`SHARED_STORAGE_DIR`), por lo que **no requiere MySQL activo, Docker/Podman ni `application-local.properties`**.

---

## 2. Cómo Lanzar las Pruebas Automatizadas

Sitúate en la carpeta `backend-sga`:

```bash
cd backend-sga
```

### 2.1 Ejecutar solo las pruebas de integración (`PI-01` a `PI-18`)

**Linux / macOS:**
```bash
./mvnw test -Dgroups=integracion
```

**Windows (PowerShell / CMD):**
```powershell
.\mvnw.cmd test -Dgroups=integracion
```

### 2.2 Ejecutar toda la batería del backend (Unitarias + Integración + JaCoCo >= 70%)

**Linux / macOS:**
```bash
./mvnw clean verify
```

**Windows (PowerShell / CMD):**
```powershell
.\mvnw.cmd clean verify
```

Este comando ejecuta las **488 pruebas unitarias** + las **18 pruebas de integración** (**506 pruebas en total**), genera el reporte combinado de **JaCoCo** en `target/site/jacoco/index.html` y valida la regla `jacoco-check` (`>= 70%` de líneas).

### 2.3 Ejecutar una clase o escenario de integración específico

- **Por clase completa:**
  ```bash
  ./mvnw test -Dtest=RepositoryIntegrationTest
  ./mvnw test -Dtest=SecurityAndWebIntegrationTest
  ./mvnw test -Dtest=BusinessFlowIntegrationTest
  ./mvnw test -Dtest=StorageAndPdfIntegrationTest
  ```
- **Por método específico (ejemplo, `PI-14`):**
  ```bash
  ./mvnw test -Dtest=BusinessFlowIntegrationTest#flujoCompletoPortalPagoFacturaYCompuertaExpediente_funcionaIntegrado
  ```

### 2.4 Consultar reportes generados
- Resultados por clase: `backend-sga/target/surefire-reports/TEST-pe.sga.integration.*.xml`
- Cobertura combinada visual: `backend-sga/target/site/jacoco/index.html`

---

## 3. Cómo Realizar Manualmente las Pruebas de Integración

### Modalidad A: Depuración manual en IDE (Contexto H2 aislado)
1. Importa `backend-sga/pom.xml` en **IntelliJ IDEA** o **VS Code** (Java Extension Pack).
2. Abre cualquiera de las clases en `backend-sga/src/test/java/pe/sga/integration/`.
3. Coloca *breakpoints* en el controlador, servicio o repositorio que desees inspeccionar.
4. Ejecuta el método `@Test` en modo **Debug** desde el IDE; Spring Boot levantará H2 con `DataInitializer` y podrás inspeccionar en vivo el estado de la transacción y las respuestas HTTP.

### Modalidad B: Pruebas Manuales de Integración contra MySQL 8.4 y API Real

Para comprobar manualmente la integración real (`API REST + Spring Security + MySQL 8.4 + Disco + Actuator`) sin mocks ni H2:

#### Requisitos previos (Modalidad B)
1. **MySQL 8.4** activo con [`db/schema.sql`](../../../db/schema.sql) y [`db/seed.sql`](../../../db/seed.sql) cargados.
2. Archivo `backend-sga/application-local.properties` configurado (copiado de [`application-local.properties.example`](../../../backend-sga/application-local.properties.example)) con:
   - Credenciales reales de MySQL (`spring.datasource.url`, `username`, `password`)
   - `app.storage.upload-dir=./uploads/documentos`
   - Si probarás métricas Actuator (`PI-10`), arranca con perfil de monitoreo:
     ```bash
     cd backend-sga
     ./mvnw spring-boot:run -Dspring-boot.run.profiles=monitoreo
     ```
     *(De lo contrario, `./mvnw spring-boot:run` levanta la API en `http://localhost:8085`).*

#### Guion Manual Paso a Paso (`curl`)

1. **Autenticación y Token JWT (`PI-08`, `PI-09`):**
   ```bash
   # Obtener token interno (admin)
   ADMIN_TOKEN=$(curl -s -X POST http://localhost:8085/api/v1/auth/login \
     -H "Content-Type: application/json" \
     -d '{"username":"admin","password":"Password123!"}' | jq -r '.data.token')

   # Obtener token Portal B2B (Camposol)
   PORTAL_TOKEN=$(curl -s -X POST http://localhost:8085/api/v1/portal/auth/login \
     -H "Content-Type: application/json" \
     -d '{"username":"20370146994","password":"Password123!"}' | jq -r '.data.token')

   # Verificar aislamiento: portal en ruta interna debe dar 403
   curl -i http://localhost:8085/api/v1/auth/me -H "Authorization: Bearer $PORTAL_TOKEN"
   ```
   - *Esperado:* HTTP `403` con JSON `{"success":false,"message":"Acceso denegado..."}`.

2. **Trazabilidad `X-Request-ID` y Validación `@Valid` (`PI-11`, `PI-12`):**
   ```bash
   # Request ID propagado
   curl -i http://localhost:8085/api/v1/health -H "X-Request-ID: abcdef0123456789abcdef0123456789"

   # DTO inválido -> HTTP 400 con mapa de campos y sin inserción en MySQL
   curl -i -X POST http://localhost:8085/api/v1/clientes \
     -H "Authorization: Bearer $ADMIN_TOKEN" \
     -H "Content-Type: application/json" \
     -d '{"tipoDocumento":"RUC","numeroDocumento":"","razonSocial":"","correoContacto":"malo"}'
   ```
   - *Esperado:* `/health` devuelve el mismo `X-Request-ID`; `/clientes` devuelve HTTP `400` con `data.numeroDocumento`, `data.razonSocial` y `data.correoContacto`.

3. **Subida Multipart, Persistencia Física y Aislamiento B2B (`PI-17`):**
   ```bash
   # Subir archivo PDF asociado a la cotización ID 1 de Camposol
   curl -s -X POST http://localhost:8085/api/v1/documentos/upload \
     -H "Authorization: Bearer $PORTAL_TOKEN" \
     -F "entidadTipo=COTIZACION" \
     -F "idEntidad=1" \
     -F "categoria=GENERAL" \
     -F "files=@./ruta/archivo.pdf;type=application/pdf"

   # Intentar descargarlo con token de OTRO cliente B2B (ej. LG 20511894520)
   OTRO_PORTAL=$(curl -s -X POST http://localhost:8085/api/v1/portal/auth/login \
     -H "Content-Type: application/json" \
     -d '{"username":"20511894520","password":"Password123!"}' | jq -r '.data.token')

   curl -i http://localhost:8085/api/v1/documentos/1/descargar -H "Authorization: Bearer $OTRO_PORTAL"
   ```
   - *Esperado:* Subida retorna HTTP `201` y crea el archivo en `STORAGE_DIR`; el segundo cliente recibe HTTP `403`.

4. **Descarga Real de PDFs (`PI-18`):**
   ```bash
   curl -I "http://localhost:8085/api/v1/portal/cotizaciones/1/pdf?download=true" \
     -H "Authorization: Bearer $PORTAL_TOKEN"
   ```
   - *Esperado:* HTTP `200`, `Content-Type: application/pdf`, `Cache-Control: no-store` y `Content-Disposition: attachment`.

5. **Métricas Actuator en Puerto de Management (`PI-10`, con perfil `monitoreo` activo):**
   ```bash
   curl -s http://127.0.0.1:9086/actuator/prometheus | grep http_server_requests_seconds_count
   curl -i http://127.0.0.1:9086/actuator/env
   ```
   - *Esperado:* `/actuator/prometheus` responde `200`; `/actuator/env` responde `403` o `404`.

---

## 4. Solución de Problemas Comunes

| Problema | Causa | Solución |
| :--- | :--- | :--- |
| Error `LazyInitializationException` en consultas manuales fuera de transacción | Uso de entidad JPA con asociaciones `LAZY` fuera de sesión sin `@EntityGraph` | Verificar que la consulta del repositorio incluya `@EntityGraph` o `JOIN FETCH` (como se corrigió en `IDocumentoAdjuntoRepository`). |
| `403 Forbidden` al aprobar cotización con token de `AGENTE_COMERCIAL` | `PATCH /api/v1/cotizaciones/{id}/estado` exige `SecurityRoles.ACCESS_COTIZACION_APROBACION` | Usar un usuario con rol `SUPERVISOR_ADUANERO`, `GERENTE_GENERAL` o `ADMINISTRADOR_TI`. |
| Error `400` de validación en `POST /api/v1/almacen` | Falta `pesoBrutoKg` en el cuerpo JSON | Incluir `"pesoBrutoKg"` además de `"idExpediente"`, `"depositoTemporal"` y `"cantidadBultos"`. |
| Puerto `8085` o `9086` ocupado en pruebas manuales | Otra instancia del backend sigue corriendo | Detener el proceso previo antes de iniciar `./mvnw spring-boot:run`. En las pruebas automatizadas no ocurre porque usan `port=0` (`RANDOM_PORT`). |
