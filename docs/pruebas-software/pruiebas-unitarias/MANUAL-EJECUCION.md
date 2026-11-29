# Manual de Ejecución y Validación Manual — Pruebas Unitarias Backend (`backend-sga`)

Guía práctica para preparar el entorno, lanzar la suite automatizada de **488 pruebas unitarias** en Java, consultar el reporte de cobertura **JaCoCo** y realizar validaciones manuales equivalentes por módulo.

---

## 1. Requisitos Previos (Qué Necesitas)

### Para ejecutar las pruebas unitarias automatizadas
| Requisito | Detalle | Cómo Verificarlo |
| :--- | :--- | :--- |
| **Java JDK** | **JDK 21** o superior (compila con `--release 21`; validado en OpenJDK 27.0.1.1) | `java -version` |
| **Maven Wrapper** | Incluido en el repositorio (`backend-sga/mvnw` / `backend-sga/mvnw.cmd`), no requiere instalar Maven global | `cd backend-sga && ./mvnw -version` |
| **Red (solo primera vez)** | Para descargar dependencias a la caché local `~/.m2` si aún no se han resuelto | `./mvnw dependency:resolve -q` |

### Qué **NO** necesitas para las pruebas unitarias
- **No** necesitas MySQL ni Docker levantados.
- **No** necesitas configurar `application-local.properties` ni variables `.env` (`DB_URL`, `DB_PASSWORD`, `JWT_SECRET`).
- **No** necesitas levantar los frontends (`app-sga`, `app-b2b`, `app-landing`).

> [!NOTE]
> El repositorio incluye [`backend-sga/src/test/resources/mockito-extensions/org.mockito.plugins.MockMaker`](../../../backend-sga/src/test/resources/mockito-extensions/org.mockito.plugins.MockMaker) con `mock-maker-subclass` y [`backend-sga/pom.xml`](../../../backend-sga/pom.xml) configurado con `maven-surefire-plugin` y `jacoco-maven-plugin` `0.8.14`. No necesitas instalar extensiones adicionales.

---

## 2. Cómo Lanzar las Pruebas Automatizadas

Sitúate siempre en la carpeta del backend antes de ejecutar Maven:

```bash
cd backend-sga
```

En **Linux / macOS**, si es la primera vez que usas el wrapper, asegura permisos de ejecución:

```bash
chmod +x mvnw
```

### 2.1 Ejecutar toda la suite unitaria (comando principal)

**Linux / macOS:**
```bash
./mvnw test -Dgroups=unitaria
```

**Windows (PowerShell / CMD):**
```powershell
.\mvnw.cmd test -Dgroups=unitaria
```

### 2.2 Ejecutar suite completa + reporte JaCoCo + verificación de umbral (>= 70%)

**Linux / macOS:**
```bash
./mvnw clean verify -Dgroups=unitaria
```

**Windows (PowerShell / CMD):**
```powershell
.\mvnw.cmd clean verify -Dgroups=unitaria
```

Este comando:
1. Limpia `target/` (`clean`).
2. Compila las 220 clases principales y las 37 clases de test (`release 21`).
3. Ejecuta las **488 pruebas** `@Tag("unitaria")`.
4. Genera el reporte HTML/XML/CSV de cobertura en `target/site/jacoco/`.
5. Valida la regla `jacoco-check` (exige al menos **70%** de cobertura de líneas).

### 2.3 Ejecutar una sola clase o un solo método de prueba

- **Una clase completa** (ejemplo, `CotizacionServiceImplTest`):
  ```bash
  ./mvnw test -Dtest=CotizacionServiceImplTest
  ```
- **Un método específico dentro de una clase**:
  ```bash
  ./mvnw test -Dtest=ExpedienteServiceImplTest#crear_sinPagoAprobado_lanzaBadRequest
  ```
- **Todo un paquete**:
  ```bash
  ./mvnw test -Dtest="pe.sga.config.*Test"
  ./mvnw test -Dtest="pe.sga.controller.*Test"
  ./mvnw test -Dtest="pe.sga.service.*Test"
  ```
- **En modo offline** (cuando ya descargaste dependencias antes):
  ```bash
  ./mvnw -o test -Dgroups=unitaria
  ```

### 2.4 Cómo ver los reportes generados

| Reporte | Ruta | Qué Muestra |
| :--- | :--- | :--- |
| **Resumen por clase (texto)** | `backend-sga/target/surefire-reports/*.txt` | Cantidad de pruebas ejecutadas, fallos, errores y tiempo por clase. |
| **Reporte XML (CI)** | `backend-sga/target/surefire-reports/TEST-*.xml` | Detalle estándar JUnit XML para integración continua. |
| **Cobertura visual JaCoCo** | `backend-sga/target/site/jacoco/index.html` | Porcentaje de líneas, ramas, métodos e instrucciones cubiertas por paquete, clase y línea de código coloreada. |
| **Cobertura tabular CSV** | `backend-sga/target/site/jacoco/jacoco.csv` | Métricas crudas exportables para hojas de cálculo o scripts. |

Para abrir el reporte visual de cobertura desde Linux:
```bash
xdg-open backend-sga/target/site/jacoco/index.html
```
O en Windows:
```powershell
Start-Process .\backend-sga\target\site\jacoco\index.html
```

---

## 3. Cómo Realizar Manualmente Estas Pruebas

Existen **dos formas** de realizar manualmente las pruebas según lo que necesites verificar:

### Modalidad A: Ejecución manual dirigida en IDE (Nivel Unitario — Sin BD)

Útil para depurar paso a paso una regla de negocio o un método específico con datos controlados en memoria:

1. Abre la carpeta `backend-sga` en **IntelliJ IDEA** o **VS Code** (con *Extension Pack for Java*).
2. Espera a que importe el proyecto Maven (`backend-sga/pom.xml`).
3. Abre cualquiera de los 37 archivos en `backend-sga/src/test/java/pe/sga/...`.
4. Haz clic en el ícono verde **Run** (o **Debug** tras colocar un *breakpoint*) junto a la clase o junto al método `@Test` que quieras inspeccionar manualmente.
5. Para ejecutar manualmente toda la batería filtrada desde IntelliJ:
   - Crea una configuración *Run Configuration → JUnit*.
   - En *Test kind* selecciona **Tags** y escribe `unitaria`.
   - En *Use classpath of module* elige `sga-backend`.
   - Ejecuta con **Run** o **Run with Coverage**.

### Modalidad B: Validación Manual Funcional Equivalente (Sobre API en Ejecución)

Si deseas comprobar **manualmente** con un cliente HTTP (`curl`, Postman, Insomnia o navegador) que las mismas reglas críticas cubiertas por las pruebas unitarias funcionan en la aplicación real:

#### Qué necesitas para la Modalidad B
1. **MySQL 8.4** corriendo con los scripts [`db/schema.sql`](../../../db/schema.sql) y [`db/seed.sql`](../../../db/seed.sql) cargados.
2. Archivo `backend-sga/application-local.properties` configurado (a partir de [`application-local.properties.example`](../../../backend-sga/application-local.properties.example)) con credenciales de MySQL y `JWT_SECRET`.
3. Backend levantado en el puerto `8085`:
   ```bash
   cd backend-sga
   ./mvnw spring-boot:run
   ```
4. Usuarios semilla para probar roles (ver detalles en [`docs/instalacion.md`](../../instalacion.md#110-credenciales-de-prueba)).

#### Lista de Verificación Manual por Módulo (Equivalente a las Suites Unitarias)

| # | Módulo / Suite Unitaria | Pasos Manuales sobre la API (`http://localhost:8085/api/v1`) | Resultado Esperado |
| :-: | :--- | :--- | :--- |
| **1** | **Salud y Trazabilidad** (`HealthController`, `HttpRequestLoggingFilterTest`) | Enviar `GET /api/v1/health` incluyendo header `X-Request-ID: abcdef0123456789abcdef0123456789` (y luego uno inválido como `test-123`). | HTTP `200`, `success: true`. Si el ID es válido de 32 hex se conserva en la respuesta; si es inválido el backend genera uno nuevo de 32 hex. |
| **2** | **Seguridad JWT y Excepciones** (`JwtTokenProviderTest`, `JwtAuthenticationFilterTest`, `GlobalExceptionHandlerTest`) | 1. Enviar `GET /api/v1/clientes` sin token.<br>2. Enviar `POST /api/v1/auth/login` con clave errónea.<br>3. Enviar `GET /api/v1/clientes/999999` con token válido. | 1. HTTP `401`.<br>2. HTTP `401` con `ApiResponseDTO` (`success: false`).<br>3. HTTP `404` sin exponer *stacktrace*. |
| **3** | **Clientes y Prospectos** (`ClienteServiceImplTest`, `ClienteControllerTest`) | 1. `POST /api/v1/clientes` (como `AGENTE_COMERCIAL`) con RUC nuevo.<br>2. Repetir `POST` con el mismo RUC.<br>3. `PATCH /api/v1/clientes/{id}/formalizar` y `DELETE /api/v1/clientes/{id}`. | 1. HTTP `201` con estado `PROSPECTO`.<br>2. HTTP `400` por documento duplicado.<br>3. Formaliza a `ACTIVO`; la baja lógica conserva la fila con `estadoActivo: false`. |
| **4** | **Cotizaciones y Pagos** (`CotizacionServiceImplTest`, `CotizacionPagoServiceImplTest`) | 1. `POST /api/v1/cotizaciones` con cliente y catálogos activos.<br>2. Aprobar cotización y registrar pago USD con `tipoCambio: 0`.<br>3. Como `CONTADOR`, validar pago (`APROBAR`) por un monto mayor al total. | 1. HTTP `201` con código correlativo.<br>2. Aplica tipo de cambio fallback `3.7500`.<br>3. El saldo pendiente queda en `0.00` y la cotización pasa a `PAGADO_TOTAL`. |
| **5** | **Portal B2B y Proforma PDF** (`PortalServiceImplTest`, `PortalControllerTest`, `ReporteJasperServiceImplTest`) | 1. Login en `/api/v1/portal/auth/login` con RUC cliente.<br>2. Descargar `GET /api/v1/portal/cotizaciones/{id}/pdf?download=true`.<br>3. Intentar subir voucher `<= 30%` del total. | 1. Retorna token `CLIENTE_PORTAL`.<br>2. HTTP `200`, `Content-Type: application/pdf` y header `Content-Disposition: attachment` con nombre sanitizado.<br>3. HTTP `400` rechazando anticipo menor o igual al 30%. |
| **6** | **Expedientes y Compuerta Financiera** (`ExpedienteServiceImplTest`, `ExpedienteControllerTest`) | 1. Intentar `POST /api/v1/expedientes` sobre una cotización aprobada **sin** pago aprobado.<br>2. Repetir tras aprobar el pago.<br>3. Probar asignación de canal SUNAT (`VERDE` / `NARANJA` / `ROJO`) tras arribo. | 1. HTTP `400` (compuerta financiera bloquea apertura).<br>2. HTTP `201` y genera notificaciones B2B.<br>3. Registra canal, DAM e hitos de trazabilidad. |
| **7** | **Almacén, Liquidación y Facturación** (`ControlAlmacenServiceImplTest`, `LiquidacionFinancieraServiceImplTest`, `ComprobanteFacturaServiceImplTest`) | 1. Calcular estimado de liquidación con `50` vs `51` bultos.<br>2. Emitir liquidación con monto `< 700 PEN`.<br>3. Registrar pago sobre abono de cliente con RUC y volver a disparar emisión. | 1. Con `51` bultos aplica recargo de almacén (`+250`); con `50` no.<br>2. Detracción SPOT queda en `0.00`.<br>3. Emite `FACTURA F001` con IGV 18% sin duplicar en reintentos. |
| **8** | **Documentos y Aislamiento B2B** (`DocumentoServiceImplTest`, `LocalStorageServiceImplTest`) | 1. Subir PDF vía `POST /api/v1/documentos` (`multipart/form-data`).<br>2. Con token de **otro** cliente portal, intentar `GET /api/v1/portal/documentos/{id}/descargar`. | 1. HTTP `201` y almacena el archivo en `STORAGE_DIR`.<br>2. HTTP `403 Forbidden` bloqueando descarga de documentos ajenos. |
| **9** | **Administración TI y Auditoría** (`UsuarioServiceImplTest`, `UsuarioClienteServiceImplTest`, `AdminSistemaServiceImplTest`, `AuditoriaServiceImplTest`) | 1. Como `ADMINISTRADOR_TI`, crear usuario con `username` existente.<br>2. Consultar `GET /api/v1/admin/auditoria` y `GET /api/v1/admin/sistema/diagnostico`. | 1. HTTP `400` sin guardar duplicado.<br>2. HTTP `200` listando eventos de auditoría y métricas reales de almacenamiento/JVM. |

---

## 4. Solución de Problemas Comunes

| Problema | Causa | Solución |
| :--- | :--- | :--- |
| `Permission denied` al ejecutar `./mvnw` en Linux | El script no tiene permiso de ejecución tras clonar | Ejecutar `chmod +x backend-sga/mvnw`. |
| `mvn: command not found` | Maven no está instalado globalmente en el sistema | Usar siempre el wrapper `./mvnw` (Linux/macOS) o `.\mvnw.cmd` (Windows) dentro de `backend-sga/`. |
| Advertencia `IllegalClassFormatException: Error while instrumenting java/sql/SQLException with JaCoCo` en JDK 27 | El agente JaCoCo intenta instrumentar la clase estándar `java.sql.SQLException` del runtime JDK 27 al ser mockeada | Es inofensivo: el reporte y `jacoco-check` analizan correctamente todas las clases del proyecto (`pe.sga.*`) y finalizan en `BUILD SUCCESS`. Si prefieres evitar el aviso, ejecuta con JDK 21 (`JAVA_HOME`). |
| Falla `jacoco-check` (`Rule violated for bundle sga-backend`) | La cobertura de líneas cayó por debajo del `70%` | Abre `target/site/jacoco/index.html`, identifica las clases nuevas con líneas en rojo y añade casos `@Tag("unitaria")` hasta superar el 70%. |
| Error en PowerShell al ejecutar `.\mvnw.cmd` | Política de ejecución restrictiva o falta de `JAVA_HOME` | Verifica `java -version` (JDK 21+) y ejecuta `cmd /c mvnw.cmd clean verify -Dgroups=unitaria`. |
