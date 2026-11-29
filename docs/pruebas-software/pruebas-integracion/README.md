# Documentación de Pruebas de Integración — Backend Java (`backend-sga`)

Documentación técnica de la segunda parte de la estrategia de calidad del backend Java de **TransAduanas** (`pe.sga:sga-backend`, rama `1.6`): la suite de **pruebas de integración** (`@Tag("integracion")`).

> Para comandos de ejecución, requisitos y pasos de validación manual, consulta el [Manual de Ejecución de Pruebas de Integración](MANUAL-EJECUCION.md).  
> Para la primera parte (488 pruebas unitarias), consulta [`docs/pruebas/unitarias/README.md`](../unitarias/README.md).

---

## 1. Resumen Ejecutivo y Métricas Verificadas

| Indicador | Resultado Verificado |
| :--- | :--- |
| **Archivos creados en `pe.sga.integration`** | **5 clases** (`IntegrationTestBase` + 4 suites de prueba) |
| **Perfil de configuración** | [`application-integration.properties`](../../../backend-sga/src/test/resources/application-integration.properties) |
| **Casos de integración (`PI-01` a `PI-18`)** | **18 pruebas** (`@Tag("integracion")`) |
| **Ejecución aislada (`./mvnw test -Dgroups=integracion`)** | **18 / 18 OK** (`0` fallos, `0` errores, `0` omitidos) en **15.48 s** |
| **Suite combinada (`./mvnw clean verify`)** | **506 / 506 OK** (`488` unitarias + `18` integración) en **18.49 s** |
| **Cobertura JaCoCo combinada (60 clases)** | **94.75%** líneas (`6138/6478`) · **90.49%** instrucciones · **85.89%** métodos · **67.71%** ramas |
| **Cobertura alcanzada en `pe.sga.config`** | Subió de `88.67%` (solo unitarias) a **98.80%** (`410/415` líneas) |

---

## 2. Arquitectura de Integración y Aislamiento

1. **Contexto Spring Boot único compartido (*Context Caching*)**:
   - [`IntegrationTestBase`](../../../backend-sga/src/test/java/pe/sga/integration/IntegrationTestBase.java) levanta `@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)` con `@ActiveProfiles("integration")`.
   - Todas las clases heredan la misma configuración, por lo que Spring Boot y H2 arrancan **una sola vez por ejecución**.
2. **Base de datos H2 en modo MySQL**:
   - Configurada con `jdbc:h2:mem:sga_integration;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1` y `spring.jpa.hibernate.ddl-auto=create-drop`, con `spring.jpa.open-in-view=false` para detectar cualquier problema de carga perezosa (`LazyInitializationException`) en tiempo de integración.
3. **Puerto de monitoreo Actuator aislado**:
   - `management.server.port=0` levanta un puerto secundario real para validar [`MonitoringSecurityConfig`](../../../backend-sga/src/main/java/pe/sga/config/MonitoringSecurityConfig.java) sin colisionar con el puerto de la API.
4. **Almacenamiento temporal compartido con autolimpieza**:
   - `IntegrationTestBase.SHARED_STORAGE_DIR` crea un directorio temporal por ejecución vía `Files.createTempDirectory(...)`, lo inyecta mediante `@DynamicPropertySource` en `app.storage.upload-dir` y registra un *shutdown hook* para eliminarlo al terminar la JVM.
5. **Aislamiento de datos entre pruebas**:
   - Cada test HTTP genera RUCs, códigos y usuarios únicos (`uniqueRuc()`, `nextSeq()`) para no interferir con los datos semilla de [`DataInitializer`](../../../backend-sga/src/main/java/pe/sga/config/DataInitializer.java) ni con otras pruebas.

---

## 3. Hallazgo Real Detectado y Corregido Durante la Integración

Al ejecutar **PI-17** con `spring.jpa.open-in-view=false`, la descarga de un documento adjunto por otro cliente B2B (`GET /api/v1/documentos/{id}/descargar`) devolvió **HTTP 500** (`LazyInitializationException` en `DocumentoServiceImpl.validarPropiedadDocumentoCliente` al acceder a `doc.getCotizacion().getCliente()` fuera de la sesión donde `obtenerEntidad(id)` cargó el documento) en lugar de **HTTP 403**.

- **Corrección aplicada en [`IDocumentoAdjuntoRepository.java`](../../../backend-sga/src/main/java/pe/sga/repository/IDocumentoAdjuntoRepository.java):** Se añadió `@EntityGraph(attributePaths = {"cliente", "cotizacion", "cotizacion.cliente", "cotizacion.usuarioComercial", "expediente", "expediente.cliente"})` sobre `findByIdDocumentoAndActivoTrue(Integer idDocumento)`.
- Tras la corrección, `GET /api/v1/documentos/{id}/descargar` por otro cliente devuelve **HTTP 403 Forbidden** correctamente y la suite completa pasa en verde.

---

## 4. Catálogo de Casos de Prueba (`PI-01` a `PI-18`)

### 4.1 Persistencia JPA y Repositorios — [`RepositoryIntegrationTest.java`](../../../backend-sga/src/test/java/pe/sga/integration/RepositoryIntegrationTest.java) (5 tests)

| ID | Método de Prueba | Qué Valida contra BD Real |
| :--- | :--- | :--- |
| **PI-01** | `clienteNumeroDocumentoDuplicado_lanzaDataIntegrityViolationException` | Restricción `UNIQUE` en `cliente.numero_documento` (`DataIntegrityViolationException`). |
| **PI-02** | `asignarSiSinAsignar_ejecutaUpdateAtomicoCorrectamente` | Query `@Modifying` atómica `CotizacionRepository.asignarSiSinAsignar`: solo asigna si no tiene asesor y no está `ANULADA`. |
| **PI-03** | `auditoriaBuscarConFiltros_filtraYOrdenaCorrectamente` | Query JPQL dinámica `AuditoriaEventoRepository.buscarConFiltros` (`LOWER`, `COALESCE`, rangos de fecha y `PageRequest`). |
| **PI-04** | `pagosFacturasYNotificacionesQueriesPersonalizadas_funcionanContraBdReal` | `NotificacionClienteRepository.marcarTodasLeidasPorCliente`, `ComprobanteFacturaRepository.findMaxCorrelativoBySerie`, `CotizacionPagoRepository.findUltimoPagoPorPrefijo` (`LIMIT 1`) y filtro por lote `IN`. |
| **PI-05** | `entityGraphYJoinFetch_carganRelacionesFueraDeSesion` | Carga anticipada `@EntityGraph` (`ExpedienteRepository`) y `JOIN FETCH` (`UsuarioClienteRepository`) con `open-in-view=false`. |

### 4.2 Seguridad HTTP, Filtros, Actuator y Seed — [`SecurityAndWebIntegrationTest.java`](../../../backend-sga/src/test/java/pe/sga/integration/SecurityAndWebIntegrationTest.java) (7 tests)

| ID | Método de Prueba | Qué Valida en Vivo |
| :--- | :--- | :--- |
| **PI-06** | `dataInitializer_segundaEjecucion_noDuplicaRegistros` | Arranque semilla de `DataInitializer` e idempotencia al invocar `run()` por segunda vez. |
| **PI-07** | `jdbcRequestTracing_conDataSourceReal_trazaSinFiltrarDatos` | Proxy `JdbcRequestTracing` sobre `HikariDataSource` real (`db_system=h2`, `outcome=SUCCESS`, `MDC("requestId")` y ocultamiento de SQL/parámetros). |
| **PI-08** | `rutasPublicasYProtegidas_aplicanSecurityFilterChainCorrectamente` | `200` en `/health` y `GET /catalogos/puertos`; `401` JSON `ApiResponseDTO` sin token o con JWT inválido en `/clientes`. |
| **PI-09** | `aislamientoRolesYPortal_retorna403Json` | `403` JSON cuando `CLIENTE_PORTAL` invoca `/auth/me` y cuando `AGENTE_COMERCIAL` invoca `/admin/auditoria`; `200` para `admin`. |
| **PI-10** | `monitoringActuator_exponeMetricasYProtegeConfiguracion` | `MonitoringSecurityConfig`: `200` en `/actuator/prometheus` (métricas JVM/HTTP y tag `service="sga-backend"`), bloqueo de `/actuator/env` y `401` en puerto principal. |
| **PI-11** | `dtoInvalido_retorna400ConCamposYNoInsertaEnBd` | Jakarta `@Valid` + `GlobalExceptionHandler`: HTTP `400` con mapa de errores por campo sin persistir registros. |
| **PI-12** | `httpRequestLoggingFilter_propagaYNormalizaXRequestId` | Conservación de `X-Request-ID` válido (32 hex) y regeneración segura ante valores inválidos. |

### 4.3 Flujos Transaccionales Multicapa — [`BusinessFlowIntegrationTest.java`](../../../backend-sga/src/test/java/pe/sga/integration/BusinessFlowIntegrationTest.java) (4 tests)

| ID | Método de Prueba | Qué Valida en Cadena Completa (`HTTP → Service → BD`) |
| :--- | :--- | :--- |
| **PI-13** | `formalizacionYCreacionCotizacion_persistenCorrectamenteEnBd` | Alta de prospecto → formalización (`/convertir-cliente`) → creación de usuario Portal B2B → creación y aprobación de cotización. |
| **PI-14** | `flujoCompletoPortalPagoFacturaYCompuertaExpediente_funcionaIntegrado` | Bloqueo por compuerta financiera (`400`) antes del pago → aceptación y voucher B2B → aprobación por `CONTADOR` con emisión automática de `ComprobanteFactura` `F001` → apertura exitosa de expediente (`201`) + notificaciones B2B. |
| **PI-15** | `flujoOperativo6FnAlmacenYLiquidacion_persisteEnSubtablas` | Salida origen → arribo destino → asignación de canal `ROJO` (subtablas 6FN) → ingreso a almacén con 55 bultos → cálculo estimado con recargo `> 50` bultos y emisión de liquidación. |
| **PI-16** | `rollbackTransaccional_revierteInsercionParcialAnteExcepcion` | Reversión completa en BD ante excepción lanzada dentro de `TransactionTemplate`. |

### 4.4 Almacenamiento Multipart y Endpoints PDF — [`StorageAndPdfIntegrationTest.java`](../../../backend-sga/src/test/java/pe/sga/integration/StorageAndPdfIntegrationTest.java) (2 tests)

| ID | Método de Prueba | Qué Valida vía HTTP Real + Disco + PDF |
| :--- | :--- | :--- |
| **PI-17** | `multipartUploadYDescarga_persisteEnDiscoYProtegeEntreClientes` | `POST /api/v1/documentos/upload` (`multipart/form-data`), verificación física en `SHARED_STORAGE_DIR`, descarga idéntica por cliente dueño (`200`) y bloqueo a otro cliente B2B (`403`). |
| **PI-18** | `endpointsPdfPortalYFacturas_generanPdfValidoConCabeceras` | Descarga real de proforma B2B (`/api/v1/portal/cotizaciones/{id}/pdf?download=true`) y factura (`/api/v1/finanzas/facturas/{id}/pdf`) validando `Content-Type: application/pdf`, `Cache-Control: no-store` y bytes `%PDF-`. |
