# Manual de Ejecución — Pruebas de Seguridad (`SEG-01` a `SEG-12`)

Guía operativa paso a paso para ejecutar **una por una** las 12 pruebas de seguridad de **TransAduanas** (`SEG-01` a `SEG-12`), detallando en cada caso **qué hace**, **qué necesitas tener instalado y levantado**, **cómo lanzarla de forma individual**, **qué parámetros admite** y **dónde guarda su reporte**. También incluye la preparación del entorno, el uso opcional del orquestador y la guía para herramientas manuales (**Burp Suite**, **OWASP ZAP**, **sqlmap**, **ffuf** y **Apache JMeter**).

> Consulta el [Plan Maestro de Pruebas de Seguridad](README.md) para la metodología S1–S6, la [Guía de Instalación de Herramientas](INSTALACION-HERRAMIENTAS.md) (Windows, Debian/Ubuntu y Arch Linux) y el [Catálogo de Casos de Prueba (`SEG-01` a `SEG-12`)](CASOS-PRUEBA-SEGURIDAD.md) para los criterios de aceptación de cada escenario.

---

## 1. Requisitos Previos Generales

### 1.1 Requisitos Base (Obligatorios según el tipo de prueba)
| Requisito | Uso en la Suite | Verificación |
| :--- | :--- | :--- |
| **Python 3** (`>= 3.10`) | Scripts `SEG-02`, `SEG-04`–`SEG-10`, `SEG-12` (y parseo auxiliar en `SEG-01` y `SEG-03`). Solo usa librería estándar, **no requiere `pip install`**. | `python3 --version` |
| **Bash** | Scripts `SEG-01`, `SEG-03` y `SEG-11` (nativo en Linux; en Windows usar **Git Bash** o **WSL**). | `bash --version` |
| **Java JDK 21+ y Maven Wrapper** | Árbol de dependencias (`./mvnw dependency:tree`) en `SEG-01` o ejecución local de `sga-backend`. | `java -version && ./backend-sga/mvnw -version` |
| **Node.js y npm** | Auditoría `npm audit` de `app-sga` y `app-b2b` en `SEG-01`. | `node -v && npm -v` |
| **curl** | Verificación rápida de salud de servicios y pruebas puntuales HTTP. | `curl --version` |

### 1.2 Herramientas Opcionales de Pentesting y DevSecOps
Los scripts detectan automáticamente (`shutil.which` / `command -v`) qué herramientas externas están instaladas; si faltan, ejecutan su verificación nativa en Python/Bash o marcan `[SKIP]` en el módulo opcional. Consulta [INSTALACION-HERRAMIENTAS.md](INSTALACION-HERRAMIENTAS.md) para instalarlas en **Windows, Debian/Ubuntu o Arch Linux**:

| Herramienta | Fase | Pruebas Asociadas | Verificación |
| :--- | :---: | :--- | :--- |
| **Docker & Docker Compose** | S1–S6 | Stack completo + `SEG-11` (ZAP) | `docker compose version` |
| **Trivy** | S2 / S6 | `SEG-01` | `trivy --version` |
| **Snyk CLI** | S2 | `SEG-01` *(requiere `snyk auth`)* | `snyk --version` |
| **Gitleaks** / **TruffleHog** | S2 | `SEG-02` | `gitleaks version` / `trufflehog --version` |
| **Nmap** / **Nikto** | S2 | `SEG-03` | `nmap --version` · `nikto -Version` |
| **OWASP ZAP** (o imagen `ghcr.io/zaproxy/zaproxy:stable`) | S3 | `SEG-11` | `docker pull ghcr.io/zaproxy/zaproxy:stable` |
| **Burp Suite** (Community/Pro) | S4 | `SEG-05`, `SEG-06`, `SEG-07`, `SEG-08` | Proxy local `127.0.0.1:8080` |
| **sqlmap** | S4 | `SEG-08` (con `--run-sqlmap`) | `sqlmap --version` |
| **ffuf** / **wfuzz** | S5 | `SEG-09` (con `--run-ffuf`) | `ffuf -V` |
| **Apache JMeter** | S5 | `SEG-10` ([`transaduanas_seguridad_dos.jmx`](../../utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx)) | `jmeter -v` |

### 1.3 Permisos Iniciales y Variables Compartidas (Opcional)
Antes de lanzar scripts `.sh` por primera vez, sitúate en la **raíz del repositorio** y da permisos de ejecución:
```bash
chmod +x utilities/seguridad/*.sh
```

Los scripts Python leen [`config.py`](../../utilities/seguridad/config.py), por lo que puedes sobrescribir URLs o credenciales semilla mediante variables de entorno si no usas los valores por defecto:
```bash
export SGA_BACKEND_URL="http://localhost:8085"
export SGA_FRONTEND_URL="http://localhost:5180"
export B2B_FRONTEND_URL="http://localhost:5174"
export MONITORING_URL="http://127.0.0.1:9090"
export SGA_SEED_PASSWORD="Password123!"
```

---

## 2. Preparación del Entorno (Cuándo levantar servicios)

No todas las pruebas requieren tener la aplicación encendida:
- **Pruebas Estáticas / Offline (`SEG-01`, `SEG-02`, `SEG-12`):** Analizan el repositorio en disco. **No necesitas** levantar Docker, MySQL, backend ni frontends.
- **Pruebas Dinámicas (`SEG-03` a `SEG-11`):** Requieren el backend (`:8085`) y/o los frontends (`:5180`, `:5174`) activos. Las pruebas `SEG-05`, `SEG-06`, `SEG-07`, `SEG-08` y `SEG-09` además requieren que MySQL tenga cargados los usuarios y datos semilla de [`db/schema.sql`](../../db/schema.sql) y [`db/seed.sql`](../../db/seed.sql).

> [!IMPORTANT]
> **Regla general de seguridad:** Las pruebas agresivas o con escritura (`SEG-05` ráfaga login, `SEG-07` subida de archivos, `SEG-08` con `--run-sqlmap`, `SEG-09` fuzzing, `SEG-10` carga/DoS y `SEG-11` ZAP) deben ejecutarse **únicamente en entorno local, desarrollo o laboratorio de testing**, nunca contra producción real.

### 2.1 Levantar Entorno Local con Docker Compose (Recomendado)
```bash
# 1. Asegúrate de tener .env configurado según docs/instalacion.md
# 2. Levanta servicios base + observabilidad (Prometheus/Grafana/Loki)
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml up -d --build

# 3. Verifica que backend y frontends respondan
curl -s http://localhost:8085/api/v1/health
curl -I -s http://localhost:5180 | head -n 5
curl -I -s http://localhost:5174 | head -n 5
```
Puertos esperados:
- **Portal B2B (`app-b2b`):** `http://localhost:5174`
- **SGA Interno (`app-sga`):** `http://localhost:5180`
- **API Backend (`sga-backend`):** `http://localhost:8085`
- **Prometheus:** `http://127.0.0.1:9090` · **Grafana:** `http://127.0.0.1:3000`

### 2.2 Levantar Entorno Local sin Docker (Java + Node + MySQL)
1. Carga [`db/schema.sql`](../../db/schema.sql) y [`db/seed.sql`](../../db/seed.sql) en tu MySQL local (`SGAdb`).
2. Configura `backend-sga/application-local.properties` (basado en [`application-local.properties.example`](../../backend-sga/application-local.properties.example)) y levanta el backend (`:8085`):
   ```bash
   cd backend-sga && ./mvnw spring-boot:run
   ```
3. En terminales separadas, levanta ambos frontends con Vite:
   ```bash
   cd app-sga && npm install && npm run dev      # http://localhost:5180
   cd app-b2b && npm install && npm run dev      # http://localhost:5174
   ```
   *(Nota: con Vite no corre Nginx, por lo que las cabeceras de producción de `SEG-04` se validan realmente con Docker).*

### 2.3 Entorno Remoto / Servidor Linux (vía SSH o IP pública)
- **Dentro del servidor (por SSH):** ejecuta solo controles no destructivos (`SEG-01`, `SEG-02`, `SEG-03`, `SEG-04`, `SEG-12`).
- **Por túnel SSH desde tu PC:**
  ```bash
  ssh -N -L 8085:localhost:8085 -L 5180:localhost:5180 -L 5174:localhost:5174 usuario@ip-servidor
  ```
- **Desde tu PC hacia IP/dominio remoto:** exporta `TARGET_HOST`, `SGA_BACKEND_URL`, `SGA_FRONTEND_URL` y `B2B_FRONTEND_URL` antes de correr `SEG-03` o `SEG-04`.

---

## 3. Ejecución Individual Paso a Paso (`SEG-01` a `SEG-12`)

### Vista Rápida
| ID | Tipo | Requiere Stack Activo | Comando Directo |
| :--- | :--- | :---: | :--- |
| **SEG-01** | Estática (SCA) | No | `bash utilities/seguridad/seg01_dependencias_sca.sh` |
| **SEG-02** | Estática (Secretos) | No | `python3 utilities/seguridad/seg02_secretos_y_config.py` |
| **SEG-03** | Dinámica (Red/Puertos) | Sí | `bash utilities/seguridad/seg03_reconocimiento_puertos.sh` |
| **SEG-04** | Dinámica (HTTP/CORS) | Sí | `python3 utilities/seguridad/seg04_cabeceras_y_cors.py` |
| **SEG-05** | Dinámica (Auth/JWT) | Sí (Backend + BD) | `python3 utilities/seguridad/seg05_jwt_y_autenticacion.py` |
| **SEG-06** | Dinámica (RBAC/IDOR) | Sí (Backend + Seed) | `python3 utilities/seguridad/seg06_rbac_y_idor.py` |
| **SEG-07** | Dinámica (Upload/XSS) | Sí (Backend + Seed) | `python3 utilities/seguridad/seg07_upload_y_preview.py` |
| **SEG-08** | Dinámica (SQLi/XSS/PDF) | Sí (Backend + Seed) | `python3 utilities/seguridad/seg08_inyecciones_sqli_xss_pdf.py` |
| **SEG-09** | Dinámica (Fuzzing) | Sí (Backend + Frontends) | `python3 utilities/seguridad/seg09_fuzzing_endpoints.py` |
| **SEG-10** | Dinámica (Carga/DoS) | Sí (Backend + Monitoreo rec.) | `python3 utilities/seguridad/seg10_carga_resiliencia.py` |
| **SEG-11** | Dinámica (DAST ZAP) | Sí (Backend + Frontends) | `bash utilities/seguridad/seg11_owasp_zap_scan.sh` |
| **SEG-12** | Estática (Hardening CI) | No | `python3 utilities/seguridad/seg12_auditoria_ci_estatica.py` |

---

### SEG-01 — Auditoría SCA de Dependencias Maven, npm e Imágenes (`seg01_dependencias_sca.sh`)
- **Fase:** `S1 / S2` · **Tipo:** Estática / Offline (`OWASP A06:2021`).
- **¿Qué hace?**
  1. Ejecuta `./mvnw -B dependency:tree` en `backend-sga/` para generar el árbol completo de dependencias Java (Spring Boot, `jjwt`, `openhtmltopdf`, `mysql-connector-j`, etc.).
  2. Ejecuta `npm audit --json` en `app-sga/` y `app-b2b/`, parseando con Python los conteos por severidad (`critical`, `high`, `moderate`, `low`, `info`).
  3. Si `trivy` está instalado, ejecuta `trivy fs --scanners vuln` sobre el proyecto (omitiendo `node_modules`, `target` y `dist`).
  4. Si `snyk` está instalado y autenticado, ejecuta `snyk test --json` en `backend-sga/`.
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** Ninguno (100% offline, aunque `./mvnw` y `npm audit` requieren acceso a internet la primera vez si no está en caché).
  - **Obligatorio:** `bash`, `python3`, **Java JDK 21+**, **Node.js y `npm`**.
  - **Opcional:** `trivy` (recomendado para buscar CVEs en `pom.xml` e imágenes Docker) y `snyk`.
- **Comando de ejecución:**
  ```bash
  bash utilities/seguridad/seg01_dependencias_sca.sh
  ```
- **Reportes generados en `utilities/seguridad/reportes/`:**
  - `seg01_maven_tree.txt` y `seg01_maven_cmd.log`
  - `seg01_npm_audit_app-sga.json`, `seg01_npm_audit_app-b2b.json`
  - `seg01_trivy_fs.json` (si Trivy está instalado) y `seg01_snyk.json` (si Snyk está instalado)

---

### SEG-02 — Detección de Secretos en Código/Git y Configuraciones Inseguras (`seg02_secretos_y_config.py`)
- **Fase:** `S2` · **Tipo:** Estática / Offline (`OWASP A02:2021`, `A05:2021`).
- **¿Qué hace?**
  1. Audita archivos de configuración (`application*.properties`, `docker-compose*.yml`, `.env*`, etc.) buscando fallbacks peligrosos como `jwt.secret=${JWT_SECRET:...}`, `allowPublicKeyRetrieval=true`, `useSSL=false`, `ddl-auto=update`, `show-sql=true`, `GF_AUTH_ANONYMOUS_ENABLED` o contenedores con `user: "0:0"` y `docker.sock`.
  2. Escanea archivos rastreados en el repo buscando patrones de claves privadas PEM, AWS Keys, tokens GitHub (`ghp_...`), contraseñas y secretos hardcodeados.
  3. Inspecciona el historial de commits de Git en busca de secretos comprometidos en el pasado.
  4. Si `gitleaks` o `trufflehog` están instalados, los ejecuta automáticamente sobre el repositorio.
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** Ninguno (100% offline).
  - **Obligatorio:** `python3` (`>= 3.10`), `git`.
  - **Opcional:** `gitleaks` y/o `trufflehog`.
- **Comando de ejecución:**
  ```bash
  python3 utilities/seguridad/seg02_secretos_y_config.py
  ```
- **Reportes generados en `utilities/seguridad/reportes/`:**
  - `seg02_secretos_y_config.json` (más `seg02_gitleaks.json` / `seg02_trufflehog.json` si están instalados).

---

### SEG-03 — Reconocimiento de Puertos y Servicios Docker/Nginx (`seg03_reconocimiento_puertos.sh`)
- **Fase:** `S2` · **Tipo:** Dinámica de red (`OWASP A05:2021`, `API9:2023`).
- **¿Qué hace?**
  1. Realiza un sondeo TCP nativo con Python sobre los puertos del stack (`3306` MySQL, `5174` Portal B2B, `5180` SGA Frontend, `8085` Backend API, `9090` Prometheus y `9086` Actuator), midiendo latencia y capturando cabeceras `HTTP` / `Server` o banners.
  2. Si `nmap` está instalado, ejecuta `nmap -sV -Pn` para identificar versiones exactas de servicios.
  3. Si `nikto` está instalado y detecta un puerto HTTP abierto (`8085`, `5180` o `5174`), ejecuta un escaneo web básico (máx. 60 s).
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** El stack Docker (`docker compose up -d`) o servicios locales corriendo en los puertos a auditar.
  - **Obligatorio:** `bash`, `python3`.
  - **Opcional:** `nmap` y `nikto`.
- **Variables de entorno opcionales:**
  - `TARGET_HOST` (por defecto `localhost`). Útil para auditar un servidor remoto.
- **Comando de ejecución:**
  ```bash
  bash utilities/seguridad/seg03_reconocimiento_puertos.sh
  # Contra servidor remoto:
  # TARGET_HOST=192.168.1.50 bash utilities/seguridad/seg03_reconocimiento_puertos.sh
  ```
- **Reporte generado en `utilities/seguridad/reportes/`:**
  - `seg03_reconocimiento.txt`

---

### SEG-04 — Cabeceras HTTP de Seguridad y Validación CORS (`seg04_cabeceras_y_cors.py`)
- **Fase:** `S2 / S3` · **Tipo:** Dinámica HTTP (`OWASP A05:2021`, `API8:2023`).
- **¿Qué hace?**
  1. Inspecciona las cabeceras HTTP de respuesta en `app-sga` (`:5180`), `app-b2b` (`:5174`) y `sga-backend` (`:8085/api/v1/health`) validando `X-Frame-Options`, `X-Content-Type-Options: nosniff`, `Content-Security-Policy`, `Referrer-Policy`, `Permissions-Policy` y verificando si `Server` filtra versión exacta (ej. `nginx/1.25.x`).
  2. Envía peticiones `OPTIONS` y `GET` hacia `/api/v1/health` y `/api/v1/catalogos/bancos` con orígenes no autorizados (`Origin: https://evil.attacker.pe`, `null`, etc.) para comprobar que no refleje orígenes arbitrarios ni combine `*` con `Access-Control-Allow-Credentials: true`.
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** `sga-backend` (`:8085`) y ambos frontends (`:5180`, `:5174`). *(Para probar la configuración real de `nginx.conf`, levántalos con Docker).*
  - **Obligatorio:** `python3`.
- **Variables de entorno opcionales:** `SGA_BACKEND_URL`, `SGA_FRONTEND_URL`, `B2B_FRONTEND_URL`.
- **Comando de ejecución:**
  ```bash
  python3 utilities/seguridad/seg04_cabeceras_y_cors.py
  ```
- **Reporte generado en `utilities/seguridad/reportes/`:**
  - `seg04_cabeceras_y_cors.json`

---

### SEG-05 — Validación JWT, Fuerza Bruta en Login y Exposición de Actuator (`seg05_jwt_y_autenticacion.py`)
- **Fase:** `S3 / S4` · **Tipo:** Dinámica de autenticación (`OWASP A07:2021`, `API2:2023`).
- **¿Qué hace?**
  1. Verifica que `/api/v1/usuarios` rechace peticiones sin token, con JWT manipulado con `"alg": "none"`, con firma alterada o expirado/inválido.
  2. Envía 8 intentos rápidos de login fallido contra `/api/v1/auth/login` y `/api/v1/portal/auth/login` para comprobar si existe *rate limiting* (`HTTP 429` / `423`).
  3. Consulta rutas de Spring Boot Actuator (`/actuator`, `/actuator/env`, `/actuator/heapdump`, `/actuator/mappings`, `/actuator/prometheus`) en el puerto público `:8085` para verificar que no estén expuestas.
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** `sga-backend` (`:8085`) conectado a MySQL con datos semilla (`db/seed.sql`).
  - **Obligatorio:** `python3`.
- **Variables de entorno opcionales:** `SGA_BACKEND_URL`, `SGA_SEED_PASSWORD`, `SEG_PROBE_INTERNAL_USER`, `SEG_PROBE_PORTAL_USER`.
- **Comando de ejecución:**
  ```bash
  python3 utilities/seguridad/seg05_jwt_y_autenticacion.py
  ```
- **Reporte generado en `utilities/seguridad/reportes/`:**
  - `seg05_jwt_y_autenticacion.json`

---

### SEG-06 — Matriz RBAC (Roles Internos/Portal) y Aislamiento Horizontal IDOR/BOLA (`seg06_rbac_y_idor.py`)
- **Fase:** `S4` · **Tipo:** Dinámica de autorización (`OWASP A01:2021`, `API1:2023`, `API5:2023`).
- **¿Qué hace?**
  1. **RBAC Vertical:** Autentica los usuarios definidos en [`config.py`](../../utilities/seguridad/config.py) (`jramirez`/`ADMINISTRADOR_TI`, `gerente`/`GERENTE_GENERAL`, `comercial`/`AGENTE_COMERCIAL`, `contador`/`CONTADOR` y clientes B2B `20370146994` / `20440058771`) y valida accesos cruzados prohibidos (ej. que `AGENTE_COMERCIAL` o `CONTADOR` no puedan acceder a auditoría TI ni crear puertos, y que tokens de portal B2B no accedan a endpoints internos ni viceversa).
  2. **IDOR / BOLA Horizontal B2B:** Consulta cotizaciones, PDFs, expedientes y descarga de documentos de un cliente B2B usando el token del otro RUC para confirmar que el backend devuelva `403`/`404` y no filtre datos de otro tenant.
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** `sga-backend` (`:8085`) + MySQL inicializado con [`db/schema.sql`](../../db/schema.sql) y [`db/seed.sql`](../../db/seed.sql) (incluyendo usuarios semilla y registros de Camposol `20370146994` / Danper `20440058771`).
  - **Obligatorio:** `python3`.
- **Opciones CLI:** `--url URL_BACKEND`, `--password PASSWORD_SEED`.
- **Comando de ejecución:**
  ```bash
  python3 utilities/seguridad/seg06_rbac_y_idor.py
  # Con URL o contraseña personalizada:
  # python3 utilities/seguridad/seg06_rbac_y_idor.py --url http://localhost:8085 --password Password123!
  ```
- **Reporte generado en `utilities/seguridad/reportes/`:**
  - `seg06_rbac_y_idor.json`

---

### SEG-07 — Subida Maliciosa de Archivos, XSS vía SVG/Preview y Path Traversal (`seg07_upload_y_preview.py`)
- **Fase:** `S4` · **Tipo:** Dinámica con escritura/limpieza (`OWASP A03:2021`, `A04:2021`, `A01:2021`).
- **¿Qué hace?**
  1. Intenta subir un `xss_probe.svg` con `<script>alert('XSS')</script>` a `POST /api/v1/documentos/upload`; si es aceptado, consulta `/api/v1/documentos/{id}/preview` y valida si responde `inline` sin `X-Content-Type-Options: nosniff` (riesgo *Stored XSS*).
  2. Intenta subir `payload.html` tanto con MIME `text/html` como disfrazado de `application/pdf`.
  3. Envía un PDF mínimo con nombre malicioso `../../traversal_test.pdf` para verificar rechazo (`400`) o sanitización segura de ruta/nombre.
  4. Envía un ejecutable PE (`MZ...`) renombrado como `fake_executable.pdf` (`application/pdf`) para comprobar validación real de *magic bytes*.
  5. Limpia automáticamente (`DELETE /api/v1/documentos/{id}`) cualquier archivo temporal que haya logrado subirse.
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** `sga-backend` (`:8085`) + MySQL con datos semilla (requiere entorno local o laboratorio; **no usar en producción**).
  - **Obligatorio:** `python3`.
- **Opciones CLI:** `--url URL_BACKEND`, `--password PASSWORD_SEED`.
- **Comando de ejecución:**
  ```bash
  python3 utilities/seguridad/seg07_upload_y_preview.py
  ```
- **Reporte generado en `utilities/seguridad/reportes/`:**
  - `seg07_upload_y_preview.json`

---

### SEG-08 — Inyecciones SQLi, XSS y HTML/SSRF en OpenHTMLtoPDF (`seg08_inyecciones_sqli_xss_pdf.py`)
- **Fase:** `S4` · **Tipo:** Dinámica de inyección (`OWASP A03:2021`, `A10:2021`).
- **¿Qué hace?**
  1. **SQL Injection:** Envía payloads clásicos y *time-based* (`' OR '1'='1`, `1' UNION SELECT NULL-- -`, `1' AND SLEEP(3)-- -`) sobre filtros de `/api/v1/clientes`, `/api/v1/cotizaciones`, `/api/v1/expedientes` y `/api/v1/admin/auditoria`, comprobando ausencia de errores SQL/JDBC (`500`) o retardos por `SLEEP`.
  2. **XSS y Vector HTML/SSRF en PDF:** Envía payloads `<img src=x onerror=alert(1)>`, `<script>...` y vectores SSRF (`<iframe src="file:///etc/passwd">`, `http://169.254.169.254/...`) e inspecciona estáticamente la configuración de `OpenHTMLtoPDF` en `backend-sga` (`useUriResolver` / sanitización).
  3. **Opcional (`--run-sqlmap`):** Si pasas el flag `--run-sqlmap` y tienes `sqlmap` instalado, ejecuta `sqlmap` de forma controlada y autenticada con JWT contra `/api/v1/clientes?buscar=Camposol`.
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** `sga-backend` (`:8085`) + MySQL con datos semilla (`jramirez` u otro usuario interno).
  - **Obligatorio:** `python3`.
  - **Opcional:** `sqlmap` (solo si usas `--run-sqlmap`; **nunca usar en producción**).
- **Opciones CLI:** `--url URL_BACKEND`, `--password PASSWORD_SEED`, `--run-sqlmap`.
- **Comando de ejecución:**
  ```bash
  # Ejecución nativa con Python (segura para staging/local)
  python3 utilities/seguridad/seg08_inyecciones_sqli_xss_pdf.py

  # Con confirmación automatizada usando sqlmap (solo laboratorio/local)
  python3 utilities/seguridad/seg08_inyecciones_sqli_xss_pdf.py --run-sqlmap
  ```
- **Reporte generado en `utilities/seguridad/reportes/`:**
  - `seg08_inyecciones_sqli_xss_pdf.json`

---

### SEG-09 — Fuzzing de Endpoints `/api/v1/**`, Rutas Sensibles y Errores `500` (`seg09_fuzzing_endpoints.py`)
- **Fase:** `S5` · **Tipo:** Dinámica de fuzzing (`OWASP A05:2021`, `API9:2023`).
- **¿Qué hace?**
  1. **Fuzzing de parámetros y cuerpos malformados:** Envía IDs negativos (`-1`), desbordamientos (`2147483648`), null-bytes, JSON roto (`{`), tipos inválidos y `Content-Type: text/xml` contra el backend para verificar que `GlobalExceptionHandler` responda `400`/`404` controlado y nunca `500` ni *stack traces* (`java.lang.`, `org.springframework.`, `SQLException`).
  2. **Descubrimiento de rutas sensibles:** Sondea rutas administrativas/debug (`/swagger-ui.html`, `/v3/api-docs`, `/h2-console`, `/.git/HEAD`, `/actuator/env`, etc.) en backend y frontends, distinguiendo exposiciones reales del fallback HTML (`index.html`) de las SPAs Vue.
  3. **Opcional (`--run-ffuf`):** Si pasas `--run-ffuf` y tienes `ffuf` instalado, lanza fuzzing rápido con diccionario contra `/api/v1/FUZZ`.
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** `sga-backend` (`:8085`) y, opcionalmente, frontends (`:5180`, `:5174`). *(No ejecutar en producción real).*
  - **Obligatorio:** `python3`.
  - **Opcional:** `ffuf` (solo si usas `--run-ffuf`).
- **Opciones CLI:** `--url URL_BACKEND`, `--password PASSWORD_SEED`, `--run-ffuf`.
- **Comando de ejecución:**
  ```bash
  # Ejecución nativa con Python
  python3 utilities/seguridad/seg09_fuzzing_endpoints.py

  # Incluyendo fuzzing con ffuf (solo laboratorio/local)
  python3 utilities/seguridad/seg09_fuzzing_endpoints.py --run-ffuf
  ```
- **Reporte generado en `utilities/seguridad/reportes/`:**
  - `seg09_fuzzing_endpoints.json`

---

### SEG-10 — Pruebas de Carga bajo Ataque, DoS Moderado y Rate Limiting (`seg10_carga_resiliencia.py`)
- **Fase:** `S5` · **Tipo:** Dinámica de carga / estrés (`OWASP A04:2021`, `API4:2023`).
- **¿Qué hace?**
  1. Lanza ráfagas concurrentes de peticiones (`workers` configurables) contra `GET /api/v1/health` y `GET /api/v1/catalogos/bancos`, midiendo latencias (`avg`, `p95`, `p99`) y tasa de errores `5xx` o de red.
  2. Lanza una ráfaga concurrente de hasta 50 intentos fallidos contra `POST /api/v1/auth/login` (costoso en CPU por `BCrypt`) para comprobar si el servicio soporta la carga sin errores `5xx` y si activa *rate limiting* (`HTTP 429`).
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** `sga-backend` (`:8085`) + MySQL. Se recomienda tener levantado `docker-compose.monitoreo.yml` para observar CPU, Heap JVM y conexiones en **Grafana** (`http://127.0.0.1:3000`) y **Prometheus** (`http://127.0.0.1:9090`). **Prohibido en producción real.**
  - **Obligatorio:** `python3`.
  - **Opcional (para pruebas extendidas):** **Apache JMeter** usando el plan [`transaduanas_seguridad_dos.jmx`](../../utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx) (ver Sección 5.5).
- **Opciones CLI:** `--url URL_BACKEND`, `--workers N` (default `20`), `--requests N` (default `100`).
- **Comando de ejecución:**
  ```bash
  python3 utilities/seguridad/seg10_carga_resiliencia.py
  # Ajustando concurrencia y volumen:
  # python3 utilities/seguridad/seg10_carga_resiliencia.py --workers 30 --requests 150
  ```
- **Reporte generado en `utilities/seguridad/reportes/`:**
  - `seg10_carga_resiliencia.json`

---

### SEG-11 — Escaneo DAST Automatizado con OWASP ZAP (`seg11_owasp_zap_scan.sh`)
- **Fase:** `S3` · **Tipo:** Dinámica DAST (`OWASP Top 10 2021`, `API Security 2023`).
- **¿Qué hace?**
  1. Detecta si tienes `zap-baseline.py` instalado localmente o **Docker** en ejecución (usando la imagen `ghcr.io/zaproxy/zaproxy:stable`).
  2. Si defines `JWT_TOKEN`, inyecta automáticamente la cabecera `Authorization: Bearer <JWT_TOKEN>` en todas las peticiones de ZAP mediante `-config replacer.full_list(0)...`.
  3. Ejecuta `zap-baseline.py` de forma sucesiva sobre `app-sga` (`:5180`), `app-b2b` (`:5174`) y `sga-backend` (`:8085/api/v1/health`).
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** `sga-backend` (`:8085`), `app-sga` (`:5180`) y `app-b2b` (`:5174`). *(No ejecutar en producción real).*
  - **Obligatorio:** `bash`, `python3`, y **Docker** (con acceso al daemon) **o** `zap-baseline.py` instalado localmente.
- **Variables de entorno opcionales:** `SGA_FRONTEND_URL`, `B2B_FRONTEND_URL`, `SGA_BACKEND_URL`, `JWT_TOKEN`, `ZAP_IMAGE`, `ZAP_DOCKER_NETWORK` (default `host`).
- **Comando de ejecución:**
  ```bash
  # Escaneo anónimo
  bash utilities/seguridad/seg11_owasp_zap_scan.sh

  # Escaneo autenticado obteniendo un JWT previo del usuario semilla jramirez
  export JWT_TOKEN="$(python3 -c 'import sys; sys.path.insert(0, "utilities/seguridad"); import config; print(config.login_internal("jramirez") or "")')"
  bash utilities/seguridad/seg11_owasp_zap_scan.sh
  ```
- **Reportes generados en `utilities/seguridad/reportes/`:**
  - `seg11_zap_app_sga.html` y `seg11_zap_app_sga.json`
  - `seg11_zap_app_b2b.html` y `seg11_zap_app_b2b.json`
  - `seg11_zap_sga_backend.html` y `seg11_zap_sga_backend.json`

---

### SEG-12 — Auditoría Estática de Hardening y Puerta CI/CD (`seg12_auditoria_ci_estatica.py`)
- **Fase:** `S6` · **Tipo:** Estática / Offline — Quality Gate CI/CD (`OWASP A05:2021`, `A08:2021`).
- **¿Qué hace?**
  1. **Nginx (`app-sga`, `app-b2b`):** Verifica en ambos `nginx.conf` la presencia de `X-Content-Type-Options`, `X-Frame-Options`, `Content-Security-Policy` y `server_tokens off`.
  2. **Configuración Backend:** Revisa `application*.properties`, `SecurityConfig.java`, `SecurityRoles.java` y controladores REST (por ejemplo `@PreAuthorize`, fallback de `jwt.secret`, CORS, Actuator).
  3. **Dockerfiles y GitHub Actions:** Valida usuarios no-root (`USER`) en Dockerfiles, ausencia de privilegios injustificados en Compose y buenas prácticas en `.github/workflows/docker-publish.yml`.
  4. **Frontends:** Revisa uso inseguro en SPAs (como `v-html` o almacenamiento de tokens).
- **¿Qué necesitas instalado y levantado?**
  - **Servicios activos:** Ninguno (100% offline).
  - **Obligatorio:** `python3` (`>= 3.10`).
- **Opciones CLI:** `--root RUTA_REPO`, `--fail-on-alta` (devuelve código de salida `1` si hay hallazgos de severidad `ALTA`, útil para pipelines CI/CD).
- **Comando de ejecución:**
  ```bash
  python3 utilities/seguridad/seg12_auditoria_ci_estatica.py
  # Para usarlo como gate bloqueante en CI/CD:
  # python3 utilities/seguridad/seg12_auditoria_ci_estatica.py --fail-on-alta
  ```
- **Reporte generado en `utilities/seguridad/reportes/`:**
  - `seg12_auditoria_ci_estatica.json`

---

## 4. Ejecución Agrupada con el Orquestador (Opcional)

Si después de validar los scripts individualmente deseas lanzar un bloque completo de una sola vez, puedes usar [`ejecutar_todas_seguridad.py`](../../utilities/seguridad/ejecutar_todas_seguridad.py) desde la raíz del proyecto:

- **Solo pruebas offline (`SEG-01`, `SEG-02`, `SEG-12`):**
  ```bash
  python3 utilities/seguridad/ejecutar_todas_seguridad.py --modo estatico
  ```
- **Suite completa (`SEG-01` a `SEG-12` contra el stack activo):**
  ```bash
  python3 utilities/seguridad/ejecutar_todas_seguridad.py --modo completo
  ```
- **Ver opciones disponibles:**
  ```bash
  python3 utilities/seguridad/ejecutar_todas_seguridad.py --help
  ```

---

## 5. Guía de Herramientas Manuales Complementarias (S3–S5)

### 5.1 Configurar Burp Suite como Proxy para `app-sga` y `app-b2b` (S4)
1. Inicia **Burp Suite** → pestaña **Proxy** → **Proxy settings** y confirma el listener en `127.0.0.1:8080`.
2. Abre el navegador integrado de Burp (*Open Browser*) o configura FoxyProxy en Firefox/Chrome hacia `127.0.0.1:8080`.
3. Navega a `http://localhost:5180` (`app-sga`) e inicia sesión con los usuarios semilla (`jramirez`, `gerente`, `comercial`, `contador`, `agente`, `supervisor` / `Password123!`), o a `http://localhost:5174` (`app-b2b`) con `20370146994` y `20440058771`.
4. En **Proxy → HTTP history**:
   - Localiza peticiones a `/api/v1/portal/cotizaciones/{id}`, `/api/v1/documentos/{id}/preview` y `/api/v1/documentos/upload`.
   - Envía la petición a **Repeater** (`Ctrl+R`): intercambia el `Authorization: Bearer <token>` de `20370146994` sobre un ID de `20440058771` para validar **IDOR/BOLA** (`SEG-06`), o modifica el payload multipart de subida a `image/svg+xml` para validar **Stored XSS** (`SEG-07`).

### 5.2 Ejecutar Escaneo Manual Autenticado con OWASP ZAP (S3)
Si prefieres lanzar ZAP manualmente sin usar `seg11_owasp_zap_scan.sh`:
```bash
# 1. Obtener JWT de prueba
TOKEN=$(curl -s -X POST http://localhost:8085/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"jramirez","password":"Password123!"}' | python3 -c "import sys,json; print(json.load(sys.stdin)['data']['token'])")

# 2. Lanzar ZAP Baseline con cabecera Authorization inyectada
mkdir -p utilities/seguridad/reportes/zap
docker run --rm --network host \
  -v "$(pwd)/utilities/seguridad/reportes/zap:/zap/wrk:rw" \
  ghcr.io/zaproxy/zaproxy:stable zap-baseline.py \
  -t http://localhost:5180 \
  -r zap-app-sga.html \
  -J zap-app-sga.json \
  -z "-config replacer.full_list(0).description=auth \
      -config replacer.full_list(0).enabled=true \
      -config replacer.full_list(0).matchtype=REQ_HEADER \
      -config replacer.full_list(0).matchstr=Authorization \
      -config replacer.full_list(0).regex=false \
      -config replacer.full_list(0).replacement=\"Bearer $TOKEN\""
```

> [!NOTE]
> En SPAs Vue con fallback `try_files $uri $uri/ /index.html;`, ZAP suele reportar alertas informativas/bajas por contenido idéntico en rutas inexistentes. Realiza siempre triaje manual distinguiendo el fallback de `nginx.conf` de exposiciones reales en `/api/v1/**`.

### 5.3 Pruebas de Inyección SQL con `sqlmap` (S4)
Ejemplo controlado contra búsqueda de clientes usando un JWT válido (nunca contra producción):
```bash
sqlmap -u "http://localhost:8085/api/v1/clientes?buscar=Camposol" \
  --headers="Authorization: Bearer $TOKEN" \
  --level=2 --risk=1 --batch --technique=BEUST
```

### 5.4 Fuzzing de Rutas y Parámetros con `ffuf` (S5)
```bash
# Descubrimiento rápido de endpoints bajo /api/v1/
ffuf -u http://localhost:8085/api/v1/FUZZ \
  -H "Authorization: Bearer $TOKEN" \
  -w /usr/share/wordlists/dirb/common.txt \
  -mc 200,201,400,401,403,405,500 \
  -o utilities/seguridad/reportes/ffuf_api.json -of json
```

### 5.5 Carga bajo Ataque / DoS Moderado con Apache JMeter (S5)
El proyecto incluye el plan [`transaduanas_seguridad_dos.jmx`](../../utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx).

1. **Modo GUI (solo para diseñar/inspeccionar):**
   ```bash
   jmeter -t utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx
   ```
2. **Modo CLI no-GUI (recomendado para medir latencias y generar dashboard HTML):**
   ```bash
   mkdir -p utilities/seguridad/reportes/jmeter-html
   jmeter -n -t utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx \
     -JHOST=localhost -JPORT=8085 \
     -l utilities/seguridad/reportes/jmeter-resultados.jtl \
     -e -o utilities/seguridad/reportes/jmeter-html
   ```
3. Abre **Grafana** (`http://127.0.0.1:3000`) o **Prometheus** (`http://127.0.0.1:9090`) mientras corre el plan JMeter para observar uso de heap JVM, CPU, conexiones HikariCP y tasa de respuestas HTTP `2xx`/`4xx`/`5xx`.

---

## 6. Ubicación de Reportes, Evidencias y Plantilla de Informe / PoC

### 6.1 Directorio de Evidencias
Todos los scripts escriben sus salidas estructuradas en [`utilities/seguridad/reportes/`](../../utilities/seguridad/reportes/):
- Salidas individuales por escenario (`seg01_*` a `seg12_*`).
- Resúmenes consolidados si usaste el orquestador (JSON / Markdown).
- Subdirectorios de herramientas externas (`zap/`, `jmeter-html/`, capturas o trazas HTTP).

> [!WARNING]
> **Higiene de evidencias:** Antes de versionar reportes en Git, verifica que no contengan tokens JWT activos ni contraseñas reales. Si guardas capturas de Burp Suite o `curl`, reemplaza el token por `<REDACTED_JWT>`.

### 6.2 Plantilla de Informe Ejecutivo / PoC de Vulnerabilidad

Usa la siguiente estructura estándar para documentar cada hallazgo confirmado en la fase **S6**:

````markdown
## [SEG-XX-HALLAZGO-01] Título breve de la vulnerabilidad

- **Severidad:** Crítica / Alta / Media / Baja (CVSS v3.1 estimado)
- **Fase y Caso Relacionado:** S4 · SEG-XX
- **Categoría OWASP:** A01:2021 / API1:2023 (según corresponda)
- **Componente Afectado:** archivo / controlador / endpoint exacto

### Descripción Técnica
Explicación precisa de la causa raíz observada en el código o configuración.

### Prueba de Concepto (PoC)
Pasos exactos y petición HTTP reproducible (`curl` o raw HTTP de Burp Suite):
```http
GET /api/v1/... HTTP/1.1
Host: localhost:8085
Authorization: Bearer <TOKEN_ACTOR_A>
```
**Respuesta observada:** código HTTP y fragmento relevante (sin datos sensibles).

### Impacto en TransAduanas
Consecuencia operativa, financiera, legal (SUNAT/clientes B2B) o de confidencialidad.

### Remediación Propuesta y Verificación
Cambio concreto en Java/Vue/Nginx/Docker y comando o prueba para confirmar que quedó corregido.
````
