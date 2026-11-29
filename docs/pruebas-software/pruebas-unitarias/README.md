# Documentación de Pruebas Unitarias — Backend Java (`backend-sga`)

Documentación técnica de la suite refactorizada de **pruebas unitarias** del backend Java de **TransAduanas** (`pe.sga:sga-backend`, rama `1.6`).

> Para aprender a lanzar las pruebas por consola/IDE o ejecutar las validaciones manualmente paso a paso, consulta el [Manual de Ejecución y Pruebas Manuales](MANUAL-EJECUCION.md).

---

## 1. Resumen Ejecutivo y Métricas Verificadas

Todas las pruebas unitarias anteriores (legado con acoplamiento a `@SpringBootTest`, H2 y clases monolíticas) fueron eliminadas de `backend-sga/src/test/java/` y reemplazadas por una suite modular, aislada y determinista etiquetada con JUnit `@Tag("unitaria")`.

| Indicador | Resultado Verificado |
| :--- | :--- |
| **Archivos de prueba (`*Test.java`)** | **37 clases** |
| **Total de casos (`@Test`)** | **488 pruebas** |
| **Fallos / Errores / Omitidos** | **0 / 0 / 0** |
| **Tiempo total (`clean verify -Dgroups=unitaria`)** | **8.84 s** (compilación + 488 tests + JAR + JaCoCo) |
| **Cobertura JaCoCo — Líneas** | **93.84%** (`6079 / 6478` líneas, 60 clases analizadas) |
| **Cobertura JaCoCo — Instrucciones** | **89.40%** (`28254 / 31605`) |
| **Cobertura JaCoCo — Métodos** | **84.29%** (`735 / 872`) |
| **Cobertura JaCoCo — Ramas** | **65.91%** (`2307 / 3500`) |
| **Umbral obligatorio (`jacoco-check`)** | **>= 70%** de líneas en fase `verify` (`COVEREDRATIO >= 0.70`) |

---

## 2. Arquitectura y Principios de Aislamiento

1. **Cero dependencias de infraestructura**: Ninguna clase de prueba unitaria utiliza `@SpringBootTest`, `@WebMvcTest`, base de datos H2/MySQL ni puertos HTTP reales.
2. **Mocking estricto con Mockito 5**: Todas las dependencias externas (repositorios JPA, `PasswordEncoder`, `AuthenticationManager`, `IStorageService`, servicios colaboradores) se simulan con `@Mock` e `@InjectMocks` bajo `@ExtendWith(MockitoExtension.class)`.
3. **Compatibilidad JDK 21–27**: [`backend-sga/src/test/resources/mockito-extensions/org.mockito.plugins.MockMaker`](../../../backend-sga/src/test/resources/mockito-extensions/org.mockito.plugins.MockMaker) define `mock-maker-subclass` para garantizar estabilidad al simular interfaces y clases en runtimes modernos.
4. **Aislamiento de sistema de archivos y web**:
   - Filtros HTTP (`JwtAuthenticationFilter`, `HttpRequestLoggingFilter`) se prueban con `MockHttpServletRequest`, `MockHttpServletResponse`, `FilterChain` mockeado y limpieza explícita de `SecurityContextHolder` y `MDC`.
   - Trazado JDBC (`JdbcRequestTracing`) se prueba simulando `DataSource`, `Connection`, `DatabaseMetaData`, `PreparedStatement`, `Statement`, `CallableStatement` y `ResultSet` con Mockito y `ListAppender` de Logback.
   - Almacenamiento local (`LocalStorageServiceImpl`) y diagnóstico de almacenamiento (`AdminSistemaServiceImpl`) se prueban sobre directorios efímeros con `@TempDir`.
   - Generación de PDFs (`ReporteJasperServiceImpl`) se prueba en memoria con `SpringTemplateEngine` + `ClassLoaderTemplateResolver` sobre `templates/reports/*.html` y validación real de cabecera `%PDF-` generada por OpenHTMLtoPDF.
5. **Convención de nombres y etiquetas**:
   - Toda clase lleva `@Tag("unitaria")` y `@DisplayName(...)`.
   - Cada método sigue el formato `metodo_condicion_resultadoEsperado`, cubriendo flujo normal, límites, nulos/vacíos, seguridad/RBAC y excepciones (`BadRequestException`, `ResourceNotFoundException`, `AccessDeniedException`, `BadCredentialsException`).

---

## 3. Cobertura JaCoCo por Paquete

Configurada en [`backend-sga/pom.xml`](../../../backend-sga/pom.xml) con `jacoco-maven-plugin` `0.8.14` (excluyendo `pe/sga/SgaApplication.class`, `pe/sga/dto/**` y `pe/sga/entity/**`):

| Paquete | Cobertura de Líneas | Cobertura de Ramas |
| :--- | :---: | :---: |
| `pe.sga.controller` | **100.00%** (`721/721`) | **92.78%** (`180/194`) |
| `pe.sga.exception` | **100.00%** (`29/29`) | **100.00%** (`0/0`) |
| `pe.sga.service.impl` | **93.45%** (`4961/5309`) | **64.02%** (`2055/3210`) |
| `pe.sga.config` | **88.67%** (`368/415`) | **78.26%** (`72/92`) |

---

## 4. Catálogo Completo de Pruebas Unitarias (37 Clases / 488 Tests)

### 4.1 Configuración, Seguridad y Filtros (`pe.sga.config` — 6 clases, 35 tests)

| Clase de Prueba | `@Test` | Qué Valida |
| :--- | :---: | :--- |
| [`JwtTokenProviderTest.java`](../../../backend-sga/src/test/java/pe/sga/config/JwtTokenProviderTest.java) | 6 | Generación/validación de JWT para `PERSONAL_INTERNO` y `CLIENTE_PORTAL`, padding de secretos cortos (<32 bytes), tokens expirados, nulos/vacíos y firmas inválidas. |
| [`JwtAuthenticationFilterTest.java`](../../../backend-sga/src/test/java/pe/sga/config/JwtAuthenticationFilterTest.java) | 8 | Ausencia de cabecera `Authorization`, esquemas no `Bearer`, token inválido, usuario interno activo/inactivo/inexistente, cliente portal activo/inactivo y limpieza de `SecurityContextHolder`. |
| [`HttpRequestLoggingFilterTest.java`](../../../backend-sga/src/test/java/pe/sga/config/HttpRequestLoggingFilterTest.java) | 6 | Propagación/reemplazo de `X-Request-ID`, niveles `INFO`/`WARN`/`ERROR` según código HTTP, registro `status=500` ante excepciones, sanitización de `\r`/`\n` y restauración de `MDC`. |
| [`JdbcRequestTracingTest.java`](../../../backend-sga/src/test/java/pe/sga/config/JdbcRequestTracingTest.java) | 6 | Proxy JDBC sin Hikari real, trazado `executeQuery`/`executeUpdate`/`execute` con `requestId`, omisión sin contexto HTTP, `outcome=ERROR` sin filtrar SQL/parámetros y detección de `db_system`. |
| [`DataInitializerTest.java`](../../../backend-sga/src/test/java/pe/sga/config/DataInitializerTest.java) | 4 | Seed completo en base vacía (sede, puertos, tipos de carga, usuarios internos/portal, 4 cotizaciones, 4 pagos con TC `3.7500` y 4 expedientes), idempotencia y omisión por datos existentes. |
| [`SecurityConfigComponentsTest.java`](../../../backend-sga/src/test/java/pe/sga/config/SecurityConfigComponentsTest.java) | 5 | Constantes/SpEL de `SecurityRoles`, `CorsConfig` (`CorsConfigurationSource`), `BCryptPasswordEncoder`, `AuthenticationManager` y metadatos de `MonitoringSecurityConfig`. |

### 4.2 Manejo Global de Excepciones (`pe.sga.exception` — 1 clase, 6 tests)

| Clase de Prueba | `@Test` | Qué Valida |
| :--- | :---: | :--- |
| [`GlobalExceptionHandlerTest.java`](../../../backend-sga/src/test/java/pe/sga/exception/GlobalExceptionHandlerTest.java) | 6 | Mapeo a `ApiResponseDTO` de `ResourceNotFoundException` (`404`), `BadRequestException` (`400`), `BadCredentialsException` (`401`), `AccessDeniedException` (`403`), `MethodArgumentNotValidException` (`400` con mapa de campos) y `Exception` genérica (`500`). |

### 4.3 Capa de Servicios (`pe.sga.service` — 21 clases, 321 tests)

| Clase de Prueba | `@Test` | Qué Valida |
| :--- | :---: | :--- |
| [`CotizacionServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/CotizacionServiceImplTest.java) | 22 | Listados con filtros/visibilidad comercial, creación/código correlativo, recálculo de costos, aislamiento de asesor comercial, revisión técnica, envío a gestión aduanera, cambios de estado, asignación de asesor, anulación y eliminación lógica. |
| [`CotizacionPagoServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/CotizacionPagoServiceImplTest.java) | 13 | Registro de pagos PEN/USD, fallback de TC (`3.7500`), bloqueos por estado o asesor ajeno, validación `APROBAR` (incluyendo sobrepago con saldo `0` y estado `PAGADO_TOTAL`), `OBSERVAR` con motivo default y notificaciones B2B. |
| [`DocumentoServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/DocumentoServiceImplTest.java) | 15 | Carga múltiple hacia `IStorageService`, validación de propiedad B2B por entidad/consulta/documento (`AccessDeniedException`), control de acceso de asesor comercial, descarga de `Resource` y eliminación lógica/física. |
| [`PortalServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/PortalServiceImplTest.java) | 24 | Perfil B2B, solicitud de cotización desde portal, aceptación/rechazo de cotización, registro de voucher (regla `> 30%` de anticipo), obligaciones pendientes, expedientes simples, tracking detallado y notificaciones. |
| [`ClienteServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/ClienteServiceImplTest.java) | 19 | Creación de prospectos con normalización y defaults, validación de documento duplicado, actualización con mismo/distinto RUC, formalización, búsqueda por término y baja/reactivación lógica. |
| [`ExpedienteServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/ExpedienteServiceImplTest.java) | 29 | Compuerta financiera (bloqueo sin pago aprobado), colisión de código, salida de origen, arribo a destino, asignación de canal SUNAT (`VERDE`/`NARANJA`/`ROJO`), levante, recojo, transporte terrestre, embarque exterior, eventos manuales, informe de conformidad y cierre/anulación. |
| [`LiquidacionFinancieraServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/LiquidacionFinancieraServiceImplTest.java) | 14 | Cálculo estimado (límite `<= 50` vs `> 50` bultos para recargo de almacén), emisión con umbral SPOT (`< 700` vs `>= 700` PEN) y fallback TC `3.7500`, actualización bloqueada en `PAGADO`/`ANULADO`, registro de pago con factura automática, anulación y métricas. |
| [`ComprobanteFacturaServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/ComprobanteFacturaServiceImplTest.java) | 11 | Listado emitido por cliente, aislamiento B2B en `buscarPorIdParaCliente`, emisión por abono y liquidación, idempotencia, emisión automática `FACTURA F001` (RUC, IGV 18%) vs `BOLETA B001` (DNI), salto de correlativo y anulación. |
| [`ControlAlmacenServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/ControlAlmacenServiceImplTest.java) | 9 | Listados por depósito/estado, registro de ingreso con inferencia `DIRECTO_VERDE` vs `POST_INSPECCION`, bloqueo de edición en `DESPACHADO`/`ANULADO`, autorización de salida con fecha automática y anulación. |
| [`LocalStorageServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/LocalStorageServiceImplTest.java) | 10 | `init`, `store` en raíz/subdirectorio, protección contra *path traversal* (`..`), manejo de archivos vacíos/`IOException`, `loadAsResource` con fallback plano y `delete` bajo `@TempDir`. |
| [`ReporteJasperServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/ReporteJasperServiceImplTest.java) | 8 | Generación en memoria y validación `%PDF-` de proforma B2B (con sanitización XML), factura/boleta, reporte comercial, reportes TI (usuarios, portal, auditoría, sistema), informe de conformidad y manejo de error de plantilla. |
| [`UsuarioServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/UsuarioServiceImplTest.java) | 29 | Autenticación JWT, credenciales inválidas/usuario inactivo, creación con duplicados de username/email/DNI, actualización, baja lógica/reactivación y reseteo de contraseña. |
| [`UsuarioClienteServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/UsuarioClienteServiceImplTest.java) | 19 | Listados filtrados de cuentas B2B, creación asociada a cliente existente, validaciones de duplicado, actualización, baja/reactivación y reseteo de contraseña con bandera de cambio obligatorio. |
| [`AdminSistemaServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/AdminSistemaServiceImplTest.java) | 7 | Diagnóstico de almacenamiento sobre `@TempDir`, cálculo de métricas de sistema, verificación de estado de BD y depuración de archivos huérfanos. |
| [`AuditoriaServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/AuditoriaServiceImplTest.java) | 10 | Registro de eventos con actor/detalle/IP, tolerancia ante errores sin interrumpir flujo de negocio y consultas filtradas por usuario/módulo/rango de fechas. |
| [`CatalogoResolucionServiceTest.java`](../../../backend-sga/src/test/java/pe/sga/service/CatalogoResolucionServiceTest.java) | 13 | Resolución de catálogos normalizados (bancos, cuentas recaudadoras, métodos de pago, categorías de documento, motivos de observación, entidades reguladoras) y excepciones ante códigos inválidos. |
| [`CatalogoMercanciaServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/CatalogoMercanciaServiceImplTest.java) | 18 | CRUD de mercancías, códigos arancelarios únicos, validaciones de categoría, búsqueda por filtro y baja/reactivación lógica. |
| [`CatalogoPuertoServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/CatalogoPuertoServiceImplTest.java) | 15 | CRUD de puertos, unicidad de código UN/LOCODE, filtros por país/vía y baja/reactivación lógica. |
| [`CatalogoTipoCargaServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/CatalogoTipoCargaServiceImplTest.java) | 15 | CRUD de tipos de carga, unicidad de código, validaciones de nulidad/formato y baja/reactivación lógica. |
| [`RolServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/RolServiceImplTest.java) | 6 | Listado de roles disponibles y matriz de permisos/descripciones de `RolUsuario`. |
| [`SedeServiceImplTest.java`](../../../backend-sga/src/test/java/pe/sga/service/SedeServiceImplTest.java) | 15 | CRUD de sedes, validación de nombre/código duplicado, sede principal y baja/reactivación lógica. |

### 4.4 Capa de Controladores (`pe.sga.controller` — 9 clases, 126 tests, 21 controladores cubiertos)

| Clase de Prueba | `@Test` | Controladores Cubiertos |
| :--- | :---: | :--- |
| [`AuthControllerTest.java`](../../../backend-sga/src/test/java/pe/sga/controller/AuthControllerTest.java) | 4 | `AuthController` (`/login`, `/me` con y sin principal). |
| [`ClienteControllerTest.java`](../../../backend-sga/src/test/java/pe/sga/controller/ClienteControllerTest.java) | 13 | `ClienteController` (CRUD, filtros, formalización, baja y reactivación). |
| [`CotizacionControllerTest.java`](../../../backend-sga/src/test/java/pe/sga/controller/CotizacionControllerTest.java) | 22 | `CotizacionController`, `CotizacionPagoController` (creación, edición, revisión técnica, asignación, anulación, registro/validación de pagos). |
| [`ExpedienteControllerTest.java`](../../../backend-sga/src/test/java/pe/sga/controller/ExpedienteControllerTest.java) | 20 | `ExpedienteController`, `ControlAlmacenController` (apertura, tracking, canal SUNAT, levante, transporte, eventos, conformidad, almacén). |
| [`FinanzasControllerTest.java`](../../../backend-sga/src/test/java/pe/sga/controller/FinanzasControllerTest.java) | 13 | `LiquidacionFinancieraController`, `ComprobanteFacturaController` (estimado, emisión, pago, métricas, comprobantes PDF/consulta). |
| [`DocumentoControllerTest.java`](../../../backend-sga/src/test/java/pe/sga/controller/DocumentoControllerTest.java) | 13 | `DocumentoController` (subida multipart, listado por rol/cliente, descarga con cabeceras y eliminación). |
| [`PortalControllerTest.java`](../../../backend-sga/src/test/java/pe/sga/controller/PortalControllerTest.java) | 16 | `PortalController` (login B2B, perfil, cambio obligatorio de clave, cotizaciones, descarga PDF `inline`/`attachment` con sanitización, vouchers, expedientes y notificaciones). |
| [`CatalogosControllerTest.java`](../../../backend-sga/src/test/java/pe/sga/controller/CatalogosControllerTest.java) | 14 | `CatalogoGeneralController`, `CatalogoMercanciaController`, `CatalogoPuertoController`, `CatalogoTipoCargaController`, `SedeController`, `RolController`. |
| [`AdminControllerTest.java`](../../../backend-sga/src/test/java/pe/sga/controller/AdminControllerTest.java) | 11 | `UsuarioController`, `UsuarioClienteAdminController`, `AdminAuditoriaController`, `AdminSistemaController`, `HealthController`. |

---

## 5. Buenas Prácticas para Nuevas Pruebas Unitarias

- Agregar siempre `@Tag("unitaria")` a la clase de test para que sea incluida en `-Dgroups=unitaria`.
- Usar `@ExtendWith(MockitoExtension.class)` y evitar cualquier anotación de contexto Spring (`@SpringBootTest`, `@DataJpaTest`, `@WebMvcTest`).
- Preferir `ArgumentCaptor` o aserciones exactas sobre objetos persistidos en vez de verificaciones genéricas `any()`.
- Mantener la suite por debajo del límite de verificación JaCoCo (`>= 70%` de líneas en `backend-sga/pom.xml`).
