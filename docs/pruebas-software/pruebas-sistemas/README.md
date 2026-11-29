# Documentación de Pruebas de Sistema — Backend Java (`backend-sga`)

Documentación técnica de la tercera y última capa de la pirámide de pruebas del backend Java de **TransAduanas** (`pe.sga:sga-backend`, rama `1.6`): la suite de **pruebas de sistema E2E** (`@Tag("sistema")`).

> Para comandos de ejecución y guía paso a paso de validación manual, consulta el [Manual de Ejecución de Pruebas de Sistema](MANUAL-EJECUCION.md).  
> Capas complementarias: [Pruebas Unitarias](../unitarias/README.md) (`488` tests) · [Pruebas de Integración](../integracion/README.md) (`18` tests).

---

## 1. Resumen Ejecutivo y Pirámide Completa Verificada

| Nivel de la Pirámide | Etiqueta JUnit | Clases | `@Test` | Tiempo Verificado |
| :--- | :--- | :---: | :---: | :---: |
| **1. Base — Unitarias** | `@Tag("unitaria")` | 37 | 488 | ~8.84 s |
| **2. Medio — Integración** | `@Tag("integracion")` | 5 *(Base + 4 suites)* | 18 (`PI-01`–`PI-18`) | ~15.48 s |
| **3. Cima — Sistema E2E** | `@Tag("sistema")` | 4 *(Base + 3 suites)* | 12 (`PS-01`–`PS-12`) | ~16.37 s |
| **TOTAL PIRÁMIDE (`./mvnw clean verify`)** | Todas | **46 clases** | **518 tests (`0` fallos / `0` errores)** | **23.99 s** |

### Cobertura JaCoCo Final Combinada (60 clases analizadas)
- **Líneas:** **95.23%** (`6169 / 6478`) — `jacoco-check` (`>= 70%`) aprobado.
- **Instrucciones:** **91.32%** (`28861 / 31605`)
- **Métodos:** **86.24%** (`752 / 872`)
- **Ramas:** **70.54%** (`2469 / 3500`)

| Paquete | Líneas | Ramas |
| :--- | :---: | :---: |
| `pe.sga.controller` | **100.00%** (`721/721`) | **93.81%** (`182/194`) |
| `pe.sga.exception` | **100.00%** (`29/29`) | **100.00%** (`0/0`) |
| `pe.sga.config` | **98.80%** (`410/415`) | **89.13%** (`82/92`) |
| `pe.sga.service.impl` | **94.35%** (`5009/5309`) | **68.69%** (`2205/3210`) |

---

## 2. Arquitectura de las Pruebas de Sistema

1. **Caja Negra Real vía HTTP (`java.net.http.HttpClient`)**:
   - [`SystemTestBase`](../../../backend-sga/src/test/java/pe/sga/system/SystemTestBase.java) levanta `@SpringBootTest(webEnvironment = RANDOM_PORT)` sobre el perfil `integration`, autenticando cada actor mediante `POST /api/v1/auth/login` y `POST /api/v1/portal/auth/login` para obtener tokens JWT reales.
2. **Reutilización de Contexto (*Spring Context Caching*)**:
   - Comparte `application-integration.properties` y `IntegrationTestBase.SHARED_STORAGE_DIR` (directorio temporal autolimpiado al salir), permitiendo ejecutar los 3 niveles (`518` tests) en una sola corrida de ~24 segundos.
3. **Cobertura Multi-Actor (7 Actores) y Concurrencia**:
   - Verifica interacción real entre `ADMINISTRADOR_TI`, `GERENTE_GENERAL`, `AGENTE_COMERCIAL`, `SUPERVISOR_ADUANERO`, `AGENTE_ADUANERO`, `CONTADOR` y `CLIENTE_PORTAL`.
   - Incluye ráfagas concurrentes coordinadas con `ExecutorService` + `CountDownLatch` sobre lecturas públicas y asignación atómica de cotizaciones.

---

## 3. Catálogo de Casos de Prueba de Sistema (`PS-01` a `PS-12`)

### 3.1 Flujos Macro E2E — [`EndToEndOperacionesSystemTest.java`](../../../backend-sga/src/test/java/pe/sga/system/EndToEndOperacionesSystemTest.java) (3 tests)

| ID | Método de Prueba | Flujo Completo Validado |
| :--- | :--- | :--- |
| **PS-01** | `cicloCompletoImportacionCanalRojo_funcionaDePrincipioAFin` | Prospecto → Formalización → Usuario B2B con `debeCambiarPassword=true` + cambio obligatorio de clave → Cotización → Envío a aduanas + Revisión técnica → Aceptación y voucher B2B → Aprobación `CONTADOR` → Expediente → Zarpe → Arribo → Canal `ROJO` → Cuadrilla/Cita → Fin revisión → Levante → Almacén (ingreso + `autorizar-salida`) → Liquidación + Pago → Informe de conformidad PDF → Cierre (`CERRADO`) → Tracking B2B. |
| **PS-02** | `cicloCompletoExportacionDesdeSolicitudPortal_funcionaDePrincipioAFin` | Solicitud B2B `EXPORTACION_DEFINITIVA` (con `servicioTransporte=true`) → Asignación comercial + cotización → Aprobación supervisor → Pago y validación → Expediente → Recojo exportación → Ingreso origen → Canal `VERDE` automático → Embarque → Recepción exterior → Cierre `CERRADO`. |
| **PS-03** | `voucherObservadoCorregidoYCanalNaranja_funcionaDePrincipioAFin` | Registro de voucher B2B → `OBSERVADO` por `CONTADOR` → Subsanación en Portal (`/pagos/anticipos/{id}/corregir`) → `APROBAR` → Expediente de importación con canal `NARANJA` → Transmisión documental `/canal-naranja/enviar-sunat`. |

### 3.2 Matriz RBAC, Usuarios, Auditoría y Gobierno TI — [`SecurityAndAdminTiSystemTest.java`](../../../backend-sga/src/test/java/pe/sga/system/SecurityAndAdminTiSystemTest.java) (4 tests)

| ID | Método de Prueba | Qué Valida en el Sistema |
| :--- | :--- | :--- |
| **PS-04** | `matrizRbacCompleta_verificaAccesoAutorizadoYDenegadoPorRol` | Matriz cruzada de los **7 actores** sobre auditoría TI (`ADMIN_TI`), métricas financieras, almacén, Portal B2B y `/auth/me`. |
| **PS-05** | `cicloVidaUsuarioInternoYResetPassword_funcionaE2e` | Alta de usuario interno → Login inicial `200` → Baja lógica bloquea login (`401`/`403`) → Reactivación → Reseteo de contraseña (`PATCH /api/v1/usuarios/{id}/reset-password`) → Clave vieja falla (`401`), clave nueva autentica (`200`). |
| **PS-06** | `auditoriaEndToEndYExportacionPdf_registranYGeneranReporte` | Trazabilidad real de eventos en `GET /api/v1/admin/auditoria` filtrada por operación y exportación válida en PDF (`%PDF-`). |
| **PS-07** | `adminSistemaDashboardYDepuracionHuerfanos_funcionaE2e` | Dashboard TI (`/dashboard`, `/estado`, `/roles-matriz`, `/exportar-pdf`), diagnóstico `/almacenamiento` y eliminación física real de un archivo huérfano vía `POST /almacenamiento/depurar-huerfanos`. |

### 3.3 Contratos Públicos, Reglas Negativas, Aislamiento B2B y Concurrencia — [`SystemContractsAndResilienceTest.java`](../../../backend-sga/src/test/java/pe/sga/system/SystemContractsAndResilienceTest.java) (5 tests)

| ID | Método de Prueba | Qué Valida en el Sistema |
| :--- | :--- | :--- |
| **PS-08** | `catalogosPublicosYReporteComercialPdf_respondenCorrectamente` | Lectura pública de 6 endpoints de `/api/v1/catalogos/**`, bloqueo de escritura para `AGENTE_COMERCIAL` (`403`) vs `ADMIN_TI` (`201`) y Reporte Comercial PDF (`%PDF-`). |
| **PS-09** | `inmutabilidadYBloqueosNegativos_rechazanOperacionesInvalidasCon400` | Bloqueo de doble apertura de expediente sobre la misma cotización, bloqueo de pago repetido sobre liquidación ya pagada, rechazo de cierre sin `LEVANTE_AUTORIZADO` e inmutabilidad (`400`) al editar expediente `CERRADO`. |
| **PS-10** | `aislamientoMultiClienteB2b_bloqueaAccesoHorizontal` | Protección horizontal entre `Camposol` (`20370146994`) y `LG` (`20511894520`) en consulta de cotizaciones, PDFs de cotización y expedientes del Portal B2B (`403`/`404`). |
| **PS-11** | `saludYObservabilidadPrometheus_reflejanTraficoReal` | `/api/v1/health` con `X-Request-ID`, `/actuator/health` (`UP`) y métricas JVM/HTTP reales en `/actuator/prometheus`. |
| **PS-12** | `concurrenciaControlada_mantieneCeroErrores5xxYConsistencia` | 10 hilos simultáneos (`CountDownLatch`) ejecutando lecturas paralelas y 4 asignaciones competidoras sobre una cotización libre: cero respuestas `5xx` y asignación final consistente. |
