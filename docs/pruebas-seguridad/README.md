# Plan Maestro de Pruebas de Seguridad — TransAduanas

Documentación técnica del programa de **aseguramiento y pruebas de seguridad ofensiva/defensiva** de la plataforma **TransAduanas** (`sga-backend` + SPAs `app-sga`, `app-b2b` y `app-landing`), estructurada en **6 fases (S1 a S6)** y **12 casos automatizables (`SEG-01` a `SEG-12`)**.

> Para comandos paso a paso por entorno (local, Docker, servidor SSH y laboratorio), consulta el [Manual de Ejecución de Pruebas de Seguridad](MANUAL-EJECUCION.md).  
> Para instalar las herramientas en **Windows, Debian/Ubuntu o Arch Linux**, consulta la [Guía de Instalación de Herramientas](INSTALACION-HERRAMIENTAS.md).  
> Para las fichas técnicas detalladas de cada escenario, payloads y criterios de aceptación, consulta el [Catálogo de Casos de Prueba de Seguridad](CASOS-PRUEBA-SEGURIDAD.md).  
> Documentación relacionada: [Pruebas de Sistema E2E](../pruebas-software/pruebas-sistemas/README.md) · [Guía de Monitoreo](../monitoreo.md) · [Guía de Instalación](../instalacion.md).

---

## 1. Metodología de Seguridad en 6 Fases (`S1` a `S6`)

El ciclo de evaluación combina análisis estático (SAST/SCA/Secretos), reconocimiento de infraestructura Docker/Nginx, escaneo automatizado (DAST), explotación guiada sobre reglas de negocio aduanero, fuzzing/resiliencia y automatización como puerta de calidad en CI/CD.

| Fase | Nombre | Actividades Principales en TransAduanas | Entregables / Evidencias |
| :--- | :--- | :--- | :--- |
| **S1** | **Planificación y Alcance Ético/Legal** | Delimitación estricta al entorno aislado Docker/local (`localhost` / `127.0.0.1`), autorización sobre cuentas semilla (`Password123!`), definición de línea base con `./mvnw dependency:tree` y `npm audit`. | Acta de alcance, inventario de activos y línea base SCA inicial. |
| **S2** | **Reconocimiento, Secretos y SCA** | Auditoría de exposición de puertos en [`docker-compose.yml`](../../docker-compose.yml) (`3306`, `5173`, `5174`, `5180`, `8085`) y [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml) (`9090`, `3000`, `9086`), búsqueda de secretos con `gitleaks`/`trufflehog`, análisis de dependencias e imágenes con `trivy`/`snyk` y reconocimiento con `nmap`/`nikto`. | Reportes `SEG-01`, `SEG-02`, `SEG-03` y `SEG-04` en [`utilities/seguridad/reportes/`](../../utilities/seguridad/reportes/). |
| **S3** | **Escaneo Automático OWASP Top 10** | Ejecución de **OWASP ZAP** (Baseline / Full / API scan) sobre `app-sga`, `app-b2b` y la API `/api/v1/**` usando contexto autenticado con Bearer JWT (`Authorization: Bearer <token>`), seguida de triaje manual de falsos positivos (SPA fallback, endpoints públicos de `/api/v1/catalogos/**`). | Reportes HTML/JSON/MD de ZAP (`SEG-11`) y matriz de validación de cabeceras/CORS (`SEG-04`). |
| **S4** | **Pruebas Manuales y Explotación Guiada** | Interceptación con **Burp Suite** (Repeater/Intruder), pruebas de inyección SQL con `sqlmap`, validación de aislamiento horizontal **IDOR/BOLA B2B** entre `20370146994` (Camposol S.A.) y `20440058771` (Danper Trujillo S.A.C.), matriz **RBAC de los 7 roles** en [`SecurityRoles.java`](../../backend-sga/src/main/java/pe/sga/config/SecurityRoles.java), subida/preview de documentos en `/api/v1/documentos/**` y renderizado HTML→PDF con `openhtmltopdf`. | Evidencias `SEG-05`, `SEG-06`, `SEG-07`, `SEG-08` y PoCs reproducibles en Burp/`curl`. |
| **S5** | **Fuzzing y Pruebas de Carga bajo Ataque** | Descubrimiento de rutas y parámetros anómalos con `ffuf`/`wfuzz` y fuzzer Python (`SEG-09`), más simulación de ráfagas de autenticación/descarga/PDF con Apache JMeter ([`transaduanas_seguridad_dos.jmx`](../../utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx)) y `SEG-10`, monitoreando CPU, memoria JVM, hilos Tomcat y errores `5xx` en Prometheus/Grafana. | Reportes `SEG-09`, `SEG-10`, dashboard JMeter y capturas de Grafana/Prometheus. |
| **S6** | **Reporte, Remediación y Automatización en CI** | Consolidación ejecutiva por severidad CVSS/OWASP, verificación de parches en Nginx/Spring/Vue, almacenamiento estructurado de evidencias y habilitación de puerta de seguridad (`SEG-12`) integrable en [`.github/workflows/docker-publish.yml`](../../.github/workflows/docker-publish.yml). | Informe ejecutivo final, reporte `SEG-12` y checklist de hardening CI/CD. |

> [!IMPORTANT]
> **Regla ética y operativa (S1):** Todas las pruebas activas agresivas (`SEG-07` subida de archivos, `SEG-09` fuzzing, `SEG-10` carga/DoS, `SEG-11` escaneo activo ZAP y `sqlmap`) deben ejecutarse **exclusivamente** contra instancias locales, de desarrollo o de laboratorio bajo control del equipo de TransAduanas. Nunca apuntar escáneres agresivos ni ráfagas a producción real con usuarios activos ni a servicios SUNAT reales.

---

## 2. Escenarios de Ejecución (Local, Desarrollo, Producción/Servidor y Laboratorio)

La suite no está atada únicamente a Docker ni únicamente a ejecución local; se adapta a **4 escenarios** según el entorno disponible:

| Escenario / Entorno | Cómo corre la aplicación | Pruebas aplicables | Qué instalar en local vs servidor |
| :--- | :--- | :--- | :--- |
| **1. Pruebas Locales (sin Docker)** | MySQL local + `./mvnw spring-boot:run` (`:8085`) + `npm run dev` con Vite (`:5180`, `:5174`, `:5173`). | **Estáticas** (`SEG-01`, `SEG-02`, `SEG-12`) y **dinámicas** (`SEG-03`–`SEG-10`). *(Nota: `SEG-04` valida Vite en lugar de Nginx).* | **Todo en tu PC local:** Python 3, JDK 21, Node.js/npm y MySQL. No requiere Docker. Ver [Instalación de Herramientas](INSTALACION-HERRAMIENTAS.md). |
| **2. Entorno de Desarrollo (Docker local)** | Contenedores locales vía `docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml up -d --build`. | **Todas (`SEG-01` a `SEG-12`)**, incluyendo cabeceras reales de Nginx (`SEG-04`) y OWASP ZAP en Docker (`SEG-11`). | **En tu PC local:** Docker + Docker Compose, Python 3, JDK 21 y Node.js (para `SEG-01`). |
| **3. Producción / Red / Servidor Linux (vía SSH)** | Contenedores Docker corriendo en un servidor Linux remoto. Se audita: **(a)** entrando por SSH al servidor, **(b)** por túnel SSH (`ssh -L`), o **(c)** desde fuera contra la IP/dominio (`TARGET_HOST`, `SGA_*_URL`). | **Solo controles no destructivos:** `SEG-01`, `SEG-02`, `SEG-12` (en repo), `SEG-03` (puertos expuestos), `SEG-04` (cabeceras/CORS) y verificación puntual de `SEG-05` sin fuerza bruta masiva. **Prohibido en producción real:** `SEG-07`, `SEG-09`, `SEG-10`, `SEG-11` activo o `sqlmap`. | **En el servidor:** solo Docker y (si corres scripts dentro) Python 3 + `curl`. **En tu PC:** Python 3 + herramientas de red (`nmap`/`nikto`) si auditas desde fuera. |
| **4. Laboratorio de Testing (Staging aislado)** | Copia aislada (VM o servidor staging con Docker + monitoreo) cargada con [`db/seed.sql`](../../db/seed.sql). | **Suite completa + explotación guiada (`SEG-01` a `SEG-12`)**, incluyendo Fuzzing (`ffuf`), Carga/DoS (`JMeter`), ZAP, Burp Suite y `sqlmap` sin riesgo para usuarios reales. | **En la máquina del tester:** suite completa de pentesting (Burp Suite, OWASP ZAP, JMeter, `nmap`, `nikto`, `sqlmap`, `ffuf`, `trivy`, `gitleaks`). Ver [Instalación de Herramientas](INSTALACION-HERRAMIENTAS.md). |

---

## 3. Superficie de Ataque Específica de TransAduanas

El análisis arquitectónico del repositorio identifica los siguientes componentes críticos y vectores prioritarios:

| Componente / Capa | Tecnología y Configuración Verificada | Superficie y Riesgos Prioritarios |
| :--- | :--- | :--- |
| **API Backend (`sga-backend`)** | Spring Boot `4.1.2`, Java `21`, Spring Security stateless JWT (`jjwt 0.13.0`), puerto `8085`. Ver [`pom.xml`](../../backend-sga/pom.xml) y [`SecurityConfig.java`](../../backend-sga/src/main/java/pe/sga/config/SecurityConfig.java). | Bypass de RBAC por rol en 22 controladores REST, IDOR/BOLA en consultas por ID, fuerza bruta sin *rate limiting* en `/api/v1/auth/login` y `/api/v1/portal/auth/login`, fuga de trazas ante entradas malformadas. |
| **Gestión de Secretos y JWT** | [`JwtTokenProvider.java`](../../backend-sga/src/main/java/pe/sga/config/JwtTokenProvider.java) y [`application.properties`](../../backend-sga/src/main/resources/application.properties). | Valor por defecto embebido `jwt.secret` en `application.properties`, ausencia de revocación/blacklist de tokens tras logout o cambio de clave, riesgo de claves débiles (`< 256` bits rellenados con ceros). |
| **Base de Datos (`mysql`)** | MySQL `8.4`, puerto `3306:3306` publicado en [`docker-compose.yml`](../../docker-compose.yml), `allowPublicKeyRetrieval=true` y `useSSL=false` en `DB_URL`. | Exposición directa del puerto `3306` en el host, tráfico JDBC sin TLS en red de contenedores, consultas JPA/nativas susceptibles a SQLi si se concatenan filtros dinámicos. |
| **3 SPAs Vue 3 + Nginx** | `app-sga` (`:5180`), `app-b2b` (`:5174`), `app-landing` (`:5173`), con proxy `/api/` hacia `sga-backend:8085`. Ver [`app-sga/nginx.conf`](../../app-sga/nginx.conf), [`app-b2b/nginx.conf`](../../app-b2b/nginx.conf) y [`app-landing/nginx.conf`](../../app-landing/nginx.conf). | Almacenamiento de JWT en `localStorage` (`sga_token` en [`authStore.js`](../../app-sga/src/features/auth/stores/authStore.js) y `sga_portal_token` en [`apiClient.js`](../../app-b2b/src/core/api/apiClient.js)), ausencia actual de cabeceras `CSP`, `X-Frame-Options`, `X-Content-Type-Options` y `server_tokens off` en `nginx.conf`. |
| **Almacenamiento y Preview de Documentos** | [`DocumentoController.java`](../../backend-sga/src/main/java/pe/sga/controller/DocumentoController.java), [`DocumentoServiceImpl.java`](../../backend-sga/src/main/java/pe/sga/service/impl/DocumentoServiceImpl.java), [`LocalStorageServiceImpl.java`](../../backend-sga/src/main/java/pe/sga/service/impl/LocalStorageServiceImpl.java). Límite multipart: `25MB` por archivo / `100MB` por request. | Subida sin lista blanca estricta de MIME/magic bytes, servicio `inline` en `GET /api/v1/documentos/{id}/preview` usando `Content-Type` suministrado por el cliente (riesgo de **Stored XSS** vía `.svg`/`.html`), intento de *Path Traversal* y agotamiento de disco por archivos grandes. |
| **Generación HTML → PDF** | Thymeleaf + `com.openhtmltopdf:openhtmltopdf-pdfbox:1.0.10` en [`ReporteJasperServiceImpl.java`](../../backend-sga/src/main/java/pe/sga/service/impl/ReporteJasperServiceImpl.java). | Inyección HTML/XML en campos de negocio (razón social, observaciones, descripción de mercancía) que alimentan plantillas Thymeleaf y `PdfRendererBuilder`, potencial **SSRF** vía `<img src="http://...">` / CSS `url(...)` o LFI al renderizar PDF. |
| **Observabilidad y Contenedores** | Actuator en puerto `9086` ([`MonitoringSecurityConfig.java`](../../backend-sga/src/main/java/pe/sga/config/MonitoringSecurityConfig.java)), Prometheus (`:9090`), Grafana (`:3000`), Loki, Alloy (`user: "0:0"`, `/var/run/docker.sock:ro`). | Acceso anónimo habilitado en Grafana (`GF_AUTH_ANONYMOUS_ENABLED: "true"`), montaje de `docker.sock` con privilegios `root` en Alloy y riesgo de exposición accidental de `/actuator/prometheus` si se publica el puerto `9086`. |

---

## 4. Entorno de Pruebas y Cuentas Semilla Autorizadas (S1)

Para las pruebas dinámicas sobre el stack levantado con [`db/seed.sql`](../../db/seed.sql) y [`DataInitializer.java`](../../backend-sga/src/main/java/pe/sga/config/DataInitializer.java), se utilizan exclusivamente los **7 actores semilla** (contraseña común de laboratorio: `Password123!`):

| Actor / Rol (`SecurityRoles`) | Usuario Semilla | Endpoint de Login | Alcance Esperado |
| :--- | :--- | :--- | :--- |
| `ADMINISTRADOR_TI` | `admin` / `jramirez` | `POST /api/v1/auth/login` | Gestión de usuarios, auditoría TI (`/api/v1/admin/auditoria`), sistema (`/api/v1/admin/sistema`), catálogos. |
| `GERENTE_GENERAL` | `gerente` | `POST /api/v1/auth/login` | Supervisión gerencial, reportes ejecutivos, lectura amplia sin escritura exclusiva TI (`ACCESS_LOGS_READ`). |
| `AGENTE_COMERCIAL` | `comercial` | `POST /api/v1/auth/login` | Clientes y cotizaciones asignadas; denegado en almacén, liquidaciones y auditoría TI. |
| `SUPERVISOR_ADUANERO` | `supervisor` | `POST /api/v1/auth/login` | Aprobación de cotizaciones, supervisión de expedientes, almacén y liquidaciones; sin logs TI. |
| `AGENTE_ADUANERO` | `agente` | `POST /api/v1/auth/login` | Gestión operativa de expedientes, canales SUNAT y control de almacén; sin liquidaciones ni auditoría TI. |
| `CONTADOR` | `contador` | `POST /api/v1/auth/login` | Validación de anticipos, liquidaciones financieras y facturación; sin escritura operativa de almacén ni logs TI. |
| `CLIENTE_PORTAL` (Tenant A) | `20370146994` *(Camposol S.A.)* | `POST /api/v1/portal/auth/login` | Acceso estricto a `/api/v1/portal/**` y `/api/v1/documentos/**` propios; prohibido acceso interno o a Tenant B. |
| `CLIENTE_PORTAL` (Tenant B) | `20440058771` *(Danper Trujillo S.A.C.)* | `POST /api/v1/portal/auth/login` | Par de contraste horizontal (IDOR/BOLA) frente a `20370146994` y `20511894520` *(LG Electronics Peru S.A.)*. |

---

## 5. Ecosistema Completo de Herramientas Recomendadas

> Para comandos de instalación en **Windows, Debian/Ubuntu y Arch Linux**, consulta [INSTALACION-HERRAMIENTAS.md](INSTALACION-HERRAMIENTAS.md).

La suite combina herramientas estándar de industria para pentesting web/API con analizadores específicos para el stack **Java 21 / Spring Boot + Vue 3 / Node.js + Docker / Nginx**:

| Categoría | Herramienta | Uso en TransAduanas | Integración en Scripts / Flujo |
| :--- | :--- | :--- | :--- |
| **SCA Backend (Maven)** | `mvnw dependency:tree` / OWASP Dependency-Check / Snyk | Detección de CVEs en `spring-boot 4.1.2`, `jjwt 0.13.0`, `openhtmltopdf 1.0.10`, `mysql-connector-j`. | [`seg01_dependencias_sca.sh`](../../utilities/seguridad/seg01_dependencias_sca.sh) |
| **SCA Frontend (Vue/Node)** | `npm audit` | Auditoría de `package-lock.json` en `app-sga`, `app-b2b` y `app-landing` (`vue`, `axios`, `primevue`, `vite`). | [`seg01_dependencias_sca.sh`](../../utilities/seguridad/seg01_dependencias_sca.sh) |
| **Contenedores e IaC** | **Trivy** | Escaneo de CVEs en imágenes Docker (`mysql:8.4`, `sga-backend`, `nginx`) y misconfiguraciones de Dockerfiles. | [`seg01_dependencias_sca.sh`](../../utilities/seguridad/seg01_dependencias_sca.sh) · [`seg12_auditoria_ci_estatica.py`](../../utilities/seguridad/seg12_auditoria_ci_estatica.py) |
| **Detección de Secretos** | **Gitleaks** / **TruffleHog** | Búsqueda de credenciales, llaves JWT o passwords en el árbol actual e historial Git. | [`seg02_secretos_y_config.py`](../../utilities/seguridad/seg02_secretos_y_config.py) |
| **Reconocimiento Red/Web** | **Nmap** · **Nikto** | Descubrimiento de puertos TCP (`3306`, `5173`, `5174`, `5180`, `8085`, `9090`, `3000`) y huella HTTP de Nginx/Tomcat. | [`seg03_reconocimiento_puertos.sh`](../../utilities/seguridad/seg03_reconocimiento_puertos.sh) |
| **DAST Automatizado** | **OWASP ZAP** (`zap-baseline.py` / `zap-api-scan.py`) | Escaneo pasivo y activo autenticado (JWT) contra `app-sga`, `app-b2b` y endpoints `/api/v1/**`. | [`seg11_owasp_zap_scan.sh`](../../utilities/seguridad/seg11_owasp_zap_scan.sh) |
| **Pentesting Manual** | **Burp Suite** (Proxy/Repeater/Intruder) · **sqlmap** | Manipulación de JWT, pruebas de IDOR B2B, bypass RBAC, inyección en parámetros y carga de archivos multipart. | Complemento manual para `SEG-05` a `SEG-08` |
| **Fuzzing y Carga/DoS** | **ffuf** / **wfuzz** · **Apache JMeter** | Fuzzing de endpoints ocultos/verbos HTTP y pruebas de carga/DoS moderado con observabilidad en Prometheus/Grafana. | [`seg09_fuzzing_endpoints.py`](../../utilities/seguridad/seg09_fuzzing_endpoints.py) · [`seg10_carga_resiliencia.py`](../../utilities/seguridad/seg10_carga_resiliencia.py) · [`transaduanas_seguridad_dos.jmx`](../../utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx) |
| **Orquestación Python/Bash** | Python 3 stdlib + Bash | Ejecución reproducible sin dependencias externas obligatorias (`--modo estatico` / `--modo completo`). | [`ejecutar_todas_seguridad.py`](../../utilities/seguridad/ejecutar_todas_seguridad.py) |

---

## 6. Catálogo Maestro de Pruebas de Seguridad (`SEG-01` a `SEG-12`)

| ID | Prueba de Seguridad | Fase | Categoría OWASP Top 10 / API Top 10 | Herramienta Principal | Script en [`utilities/seguridad/`](../../utilities/seguridad/) |
| :--- | :--- | :---: | :--- | :--- | :--- |
| **SEG-01** | Auditoría SCA de dependencias Maven, npm e imágenes Docker | S1 / S2 | **A06:2021** Vulnerable & Outdated Components | `mvnw dependency:tree`, `npm audit`, `trivy` / `snyk` | [`seg01_dependencias_sca.sh`](../../utilities/seguridad/seg01_dependencias_sca.sh) |
| **SEG-02** | Detección de secretos en Git/código y configuraciones inseguras | S2 | **A02:2021** Cryptographic Failures · **A05:2021** Security Misconfiguration | Escáner Python + `gitleaks` / `trufflehog` | [`seg02_secretos_y_config.py`](../../utilities/seguridad/seg02_secretos_y_config.py) |
| **SEG-03** | Reconocimiento de puertos expuestos y huella de servicios Docker/Nginx | S2 | **A05:2021** Security Misconfiguration · **API9:2023** Improper Inventory | Sockets Python + `nmap` + `nikto` | [`seg03_reconocimiento_puertos.sh`](../../utilities/seguridad/seg03_reconocimiento_puertos.sh) |
| **SEG-04** | Cabeceras HTTP de seguridad en Nginx/API y validación de política CORS | S2 / S3 | **A05:2021** Security Misconfiguration · **API8:2023** | Cliente HTTP Python + `curl` | [`seg04_cabeceras_y_cors.py`](../../utilities/seguridad/seg04_cabeceras_y_cors.py) |
| **SEG-05** | Validación JWT (`alg=none`/firma/expiración), fuerza bruta en login y Actuator | S3 / S4 | **A07:2021** Auth Failures · **API2:2023** Broken Authentication | Cliente Python + Burp Suite | [`seg05_jwt_y_autenticacion.py`](../../utilities/seguridad/seg05_jwt_y_autenticacion.py) |
| **SEG-06** | Matriz RBAC (7 actores en `SecurityRoles`) y aislamiento horizontal IDOR/BOLA B2B | S4 | **A01:2021** Broken Access Control · **API1:2023** BOLA · **API5:2023** BFLA | Cliente Python + Burp Suite Repeater | [`seg06_rbac_y_idor.py`](../../utilities/seguridad/seg06_rbac_y_idor.py) |
| **SEG-07** | Subida maliciosa, XSS vía SVG/`inline` preview, Path Traversal y magic bytes | S4 | **A03:2021** Injection (XSS) · **A04:2021** Insecure Design · **A01:2021** | Cliente multipart Python + Burp Suite | [`seg07_upload_y_preview.py`](../../utilities/seguridad/seg07_upload_y_preview.py) |
| **SEG-08** | Inyecciones SQLi, XSS almacenado y HTML/SSRF Injection en `openhtmltopdf` | S4 | **A03:2021** Injection · **A10:2021** SSRF · **API8:2023** | Payloads Python + `sqlmap` + Burp Suite | [`seg08_inyecciones_sqli_xss_pdf.py`](../../utilities/seguridad/seg08_inyecciones_sqli_xss_pdf.py) |
| **SEG-09** | Fuzzing de API `/api/v1/**`, descubrimiento de rutas ocultas y detección de `500` | S5 | **A05:2021** · **API9:2023** Improper Inventory Management | Fuzzer Python + `ffuf` / `wfuzz` | [`seg09_fuzzing_endpoints.py`](../../utilities/seguridad/seg09_fuzzing_endpoints.py) |
| **SEG-10** | Pruebas de carga bajo ataque, DoS moderado y verificación de *rate limiting* | S5 | **A04:2021** Insecure Design · **API4:2023** Unrestricted Resource Consumption | Python concurrente + **Apache JMeter** + Grafana/Prometheus | [`seg10_carga_resiliencia.py`](../../utilities/seguridad/seg10_carga_resiliencia.py) + [`transaduanas_seguridad_dos.jmx`](../../utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx) |
| **SEG-11** | Escaneo automatizado OWASP ZAP con contexto JWT autenticado | S3 | **OWASP Top 10 (A01–A10)** · **API Security Top 10** | **OWASP ZAP** (Docker / CLI) | [`seg11_owasp_zap_scan.sh`](../../utilities/seguridad/seg11_owasp_zap_scan.sh) |
| **SEG-12** | Auditoría estática de hardening y puerta de seguridad para CI/CD | S6 | **A02 / A05 / A06 / A08** (Software & Data Integrity) | Validador Python + integración GitHub Actions | [`seg12_auditoria_ci_estatica.py`](../../utilities/seguridad/seg12_auditoria_ci_estatica.py) |
