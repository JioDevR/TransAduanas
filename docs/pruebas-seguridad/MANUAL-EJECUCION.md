# Manual de Ejecución — Pruebas de Seguridad (`SEG-01` a `SEG-12`)

Guía operativa paso a paso para ejecutar la suite de seguridad de **TransAduanas** en **modo estático/offline** (sin levantar servicios) o en **modo completo** contra el stack Docker/local, así como las instrucciones para pruebas manuales con **Burp Suite**, **OWASP ZAP**, **sqlmap**, **ffuf** y **Apache JMeter**.

> Consulta el [Plan Maestro de Pruebas de Seguridad](README.md) para la metodología S1–S6, la [Guía de Instalación de Herramientas](INSTALACION-HERRAMIENTAS.md) (Windows, Debian/Ubuntu y Arch Linux) y el [Catálogo de Casos de Prueba (`SEG-01` a `SEG-12`)](CASOS-PRUEBA-SEGURIDAD.md) para los criterios de aceptación de cada escenario.

---

## 1. Requisitos Previos

### 1.1 Requisitos Base (Obligatorios para el orquestador y scripts Python/Bash)
| Requisito | Uso en la Suite | Verificación |
| :--- | :--- | :--- |
| **Python 3** (`>= 3.10`) | Ejecución del orquestador [`ejecutar_todas_seguridad.py`](../../utilities/seguridad/ejecutar_todas_seguridad.py) y scripts `SEG-02`, `SEG-04`–`SEG-10`, `SEG-12` (solo librería estándar, sin `pip install` obligatorio). | `python3 --version` |
| **Java JDK 21+ y Maven Wrapper** | SCA de backend (`./mvnw dependency:tree`) en `SEG-01` o ejecución local de `sga-backend`. | `java -version && ./backend-sga/mvnw -version` |
| **Node.js y npm** | Auditoría `npm audit` de `app-sga`, `app-b2b` y `app-landing` en `SEG-01`. | `node -v && npm -v` |
| **curl** | Comprobaciones HTTP rápidas y fallback de reconocimiento/cabeceras. | `curl --version` |

### 1.2 Herramientas Opcionales de Pentesting y DevSecOps
Los scripts detectan automáticamente con `shutil.which` / `command -v` qué herramientas están instaladas y ejecutan degradación controlada si alguna falta. Para instalarlas en **Windows, Debian/Ubuntu o Arch Linux** (y saber cuáles van en tu PC vs en el servidor), consulta [INSTALACION-HERRAMIENTAS.md](INSTALACION-HERRAMIENTAS.md):

| Herramienta | Fase | Pruebas Asociadas | Verificación / Instalación Sugerida (Linux) |
| :--- | :---: | :--- | :--- |
| **Docker & Docker Compose** | S1–S6 | Stack completo + OWASP ZAP | `docker compose version` |
| **Trivy** | S2 / S6 | `SEG-01`, `SEG-12` | `trivy --version` *(scanner de FS e imágenes Docker)* |
| **Gitleaks** / **TruffleHog** | S2 | `SEG-02` | `gitleaks version` / `trufflehog --version` |
| **Nmap** / **Nikto** | S2 | `SEG-03` | `nmap --version` · `nikto -Version` |
| **OWASP ZAP** (o imagen `ghcr.io/zaproxy/zaproxy:stable`) | S3 | `SEG-11` | `docker pull ghcr.io/zaproxy/zaproxy:stable` |
| **Burp Suite** (Community/Pro) | S4 | `SEG-05`, `SEG-06`, `SEG-07`, `SEG-08` | Proxy local `127.0.0.1:8080` |
| **sqlmap** | S4 | `SEG-08` | `sqlmap --version` |
| **ffuf** / **wfuzz** | S5 | `SEG-09` | `ffuf -V` / `wfuzz --version` |
| **Apache JMeter** | S5 | `SEG-10` ([`transaduanas_seguridad_dos.jmx`](../../utilities/seguridad/jmeter/transaduanas_seguridad_dos.jmx)) | `jmeter -v` |

---

## 2. Preparación y Ejecución por Entorno

> [!IMPORTANT]
> **Regla general:** Las pruebas agresivas (`SEG-07` subida de archivos, `SEG-09` fuzzing, `SEG-10` carga/DoS, `SEG-11` escaneo activo ZAP y `sqlmap`) solo deben ejecutarse en **entorno local, desarrollo o laboratorio de testing** con datos semilla ([`db/schema.sql`](../../db/schema.sql) + [`db/seed.sql`](../../db/seed.sql)), nunca sobre producción real.

### 2.1 Pruebas Locales (sin Docker — desarrollo en tu PC)
**Herramientas necesarias en local:** Python 3, JDK 21+, Node.js/npm y MySQL 8.x (no requiere Docker; ver [INSTALACION-HERRAMIENTAS.md](INSTALACION-HERRAMIENTAS.md)).

1. **Pruebas estáticas sin levantar nada (`SEG-01`, `SEG-02`, `SEG-12`):**
   ```bash
   python3 utilities/seguridad/ejecutar_todas_seguridad.py --modo estatico --con-sca
   ```
2. **Para pruebas dinámicas (`SEG-03`–`SEG-10`) sin Docker:**
   - Carga [`db/schema.sql`](../../db/schema.sql) y [`db/seed.sql`](../../db/seed.sql) en tu MySQL local (`SGAdb`).
   - Configura `backend-sga/application-local.properties` (basado en [`application-local.properties.example`](../../backend-sga/application-local.properties.example)) y levanta el backend en `:8085`:
     ```bash
     cd backend-sga && ./mvnw spring-boot:run
     ```
   - En terminales separadas, levanta los 3 frontends con Vite (sus `vite.config.js` ya proxean `/api` a `:8085`):
     ```bash
     cd app-sga && npm install && npm run dev      # http://localhost:5180
     cd app-b2b && npm install && npm run dev      # http://localhost:5174
     cd app-landing && npm install && npm run dev  # http://localhost:5173
     ```
   - Desde la raíz del repo, ejecuta `python3 utilities/seguridad/ejecutar_todas_seguridad.py --modo completo`. *(Nota: con Vite no corre Nginx, por lo que las cabeceras Nginx de `SEG-04` se validan realmente en Docker).*

### 2.2 Entorno de Desarrollo con Docker Compose (local)
**Herramientas necesarias en local:** Docker + Docker Compose, Python 3, JDK 21+ y Node.js/npm (para `SEG-01`).

```bash
# 1. Asegúrate de tener .env configurado según docs/instalacion.md
# 2. Levanta servicios base + stack de observabilidad (Prometheus/Grafana/Loki)
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml up -d --build

# 3. Verifica que el backend y frontends respondan
curl -s http://localhost:8085/api/v1/health
curl -I -s http://localhost:5180 | head -n 5
curl -I -s http://localhost:5174 | head -n 5
```

Puertos activos esperados:
- **Landing:** `http://localhost:5173`
- **Portal B2B (`app-b2b`):** `http://localhost:5174`
- **SGA Interno (`app-sga`):** `http://localhost:5180`
- **API Backend (`sga-backend`):** `http://localhost:8085`
- **Prometheus:** `http://127.0.0.1:9090` · **Grafana:** `http://127.0.0.1:3000`

### 2.3 Producción / Red / Servidor Linux con Docker (remoto vía SSH)
Cuando la aplicación corre en contenedores Docker en un servidor Linux remoto, puedes auditarla de **3 maneras**:

1. **Dentro del servidor por SSH:** te conectas (`ssh usuario@ip-servidor`) y ejecutas en la carpeta del proyecto (requiere `python3` y `curl` en el servidor):
   ```bash
   bash utilities/seguridad/seg03_reconocimiento_puertos.sh
   python3 utilities/seguridad/seg04_cabeceras_y_cors.py
   ```
2. **Desde tu PC mediante Túnel SSH (sin abrir puertos en firewall):**
   ```bash
   ssh -N -L 8085:localhost:8085 -L 5180:localhost:5180 -L 5174:localhost:5174 -L 5173:localhost:5173 usuario@ip-servidor
   ```
   Luego ejecutas desde tu PC apuntando a `localhost` (requiere las herramientas solo en tu PC).
3. **Desde tu PC hacia la IP/dominio público (prueba real de red y firewall):**
   ```bash
   export TARGET_HOST=ip-o-dominio-servidor
   export SGA_BACKEND_URL=http://ip-o-dominio-servidor:8085
   export SGA_FRONTEND_URL=http://ip-o-dominio-servidor:5180
   export B2B_FRONTEND_URL=http://ip-o-dominio-servidor:5174
   export LANDING_URL=http://ip-o-dominio-servidor:5173
   bash utilities/seguridad/seg03_reconocimiento_puertos.sh
   python3 utilities/seguridad/seg04_cabeceras_y_cors.py
   ```

> [!WARNING]
> **Qué SÍ y qué NO correr si el servidor es Producción real:**
> - **Permitido (no destructivo):** `SEG-01`, `SEG-02`, `SEG-12` (en repo), `SEG-03` (verificar que `3306` y `9090` no queden expuestos), `SEG-04` (cabeceras HTTP/CORS).
> - **Prohibido en producción real:** `SEG-05` (ráfaga de fuerza bruta), `SEG-07` (subida de archivos de prueba), `SEG-08` (`sqlmap`), `SEG-09` (`ffuf`/fuzzing), `SEG-10` (carga/DoS) y `SEG-11` (ZAP activo).

### 2.4 Laboratorio de Testing (entorno aislado dedicado)
Para ejecutar la **suite completa sin restricciones** (`SEG-01` a `SEG-12` + herramientas ofensivas):
- Despliega el stack completo (Opción 2.2) en una VM o servidor *staging* aislado inicializado con [`db/seed.sql`](../../db/seed.sql).
- Instala en tu máquina de testing las herramientas opcionales indicadas en [INSTALACION-HERRAMIENTAS.md](INSTALACION-HERRAMIENTAS.md) (**Burp Suite**, **OWASP ZAP**, **Nmap**, **Nikto**, **sqlmap**, **ffuf**, **Apache JMeter**, **Trivy**, **Gitleaks**).
- Monitorea el impacto en tiempo real desde **Grafana** (`:3000`) y **Prometheus** (`:9090`) mientras ejecutas las fases **S3–S5**.

---

## 3. Ejecución con el Orquestador Unificado (`ejecutar_todas_seguridad.py`)

Sitúate siempre en la raíz del repositorio (`/home/jiodev/Projects/Integrador 1/TransAduanas` o la ruta de tu clon):

### 3.1 Modo Estático / Offline (Sin Docker ni servicios levantados)
Ejecuta únicamente los controles estáticos y de composición (`SEG-01`, `SEG-02`, `SEG-12`):

```bash
python3 utilities/seguridad/ejecutar_todas_seguridad.py --modo estatico
```

Ideal para validar rápidamente secretos, dependencias Maven/npm y reglas de hardening antes de un *commit* o dentro de un pipeline CI/CD.

### 3.2 Modo Completo (Estático + Dinámico contra el stack activo)
Ejecuta las **12 pruebas (`SEG-01` a `SEG-12`)** contra `sga-backend` y las SPAs en ejecución:

```bash
python3 utilities/seguridad/ejecutar_todas_seguridad.py --modo completo
```

Si tus servicios corren en puertos o URLs distintas, puedes parametrizar mediante variables de entorno o argumentos del orquestador (consulta `--help`):

```bash
python3 utilities/seguridad/ejecutar_todas_seguridad.py --help
```

---

## 4. Ejecución Individual de Cada Script (`SEG-01` a `SEG-12`)

Puedes ejecutar cada prueba de forma independiente para validar un hallazgo concreto o verificar una corrección:

```bash
# Permisos de ejecución (una sola vez para scripts .sh)
chmod +x utilities/seguridad/*.sh

# S1/S2 — SCA (Maven, npm, Trivy)
bash utilities/seguridad/seg01_dependencias_sca.sh

# S2 — Secretos en repo/Git y configuraciones inseguras
python3 utilities/seguridad/seg02_secretos_y_config.py

# S2 — Reconocimiento de puertos Docker/Nginx (nmap/nikto)
bash utilities/seguridad/seg03_reconocimiento_puertos.sh

# S2/S3 — Cabeceras HTTP de seguridad y validación CORS
python3 utilities/seguridad/seg04_cabeceras_y_cors.py

# S3/S4 — Validación JWT, fuerza bruta en login y Actuator
python3 utilities/seguridad/seg05_jwt_y_autenticacion.py

# S4 — Matriz RBAC (7 roles) e IDOR/BOLA B2B (20370146994 vs 20440058771)
python3 utilities/seguridad/seg06_rbac_y_idor.py

# S4 — Upload malicioso, XSS vía SVG/inline preview y Path Traversal
python3 utilities/seguridad/seg07_upload_y_preview.py

# S4 — Inyecciones SQLi, XSS y HTML/SSRF en OpenHTMLtoPDF
python3 utilities/seguridad/seg08_inyecciones_sqli_xss_pdf.py

# S5 — Fuzzing de endpoints /api/v1/** y detección de errores 500
python3 utilities/seguridad/seg09_fuzzing_endpoints.py

# S5 — Carga/DoS moderado y verificación de rate limiting
python3 utilities/seguridad/seg10_carga_resiliencia.py

# S3 — Escaneo automatizado OWASP ZAP con contexto JWT
bash utilities/seguridad/seg11_owasp_zap_scan.sh

# S6 — Auditoría estática de hardening y puerta CI/CD
python3 utilities/seguridad/seg12_auditoria_ci_estatica.py
```

---

## 5. Guía de Herramientas Manuales Complementarias (S3–S5)

### 5.1 Configurar Burp Suite como Proxy para `app-sga` y `app-b2b` (S4)
1. Inicia **Burp Suite** → pestaña **Proxy** → **Proxy settings** y confirma el listener en `127.0.0.1:8080`.
2. Abre el navegador integrado de Burp (*Open Browser*) o configura FoxyProxy en Firefox/Chrome hacia `127.0.0.1:8080`.
3. Navega a `http://localhost:5180` (`app-sga`) e inicia sesión con los usuarios semilla (`admin`, `comercial`, `contador`, `agente`, `supervisor`, `gerente` / `Password123!`), o a `http://localhost:5174` (`app-b2b`) con `20370146994` y `20440058771`.
4. En **Proxy → HTTP history**:
   - Localiza peticiones a `/api/v1/portal/cotizaciones/{id}`, `/api/v1/documentos/{id}/preview` y `/api/v1/documentos/upload`.
   - Envía la petición a **Repeater** (`Ctrl+R`): intercambia el `Authorization: Bearer <token>` de `20370146994` sobre un ID de `20440058771` para validar **IDOR/BOLA** (`SEG-06`), o modifica el payload multipart de subida a `image/svg+xml` para validar **Stored XSS** (`SEG-07`).

### 5.2 Ejecutar Escaneo Autenticado con OWASP ZAP (S3)
El script [`seg11_owasp_zap_scan.sh`](../../utilities/seguridad/seg11_owasp_zap_scan.sh) automatiza la obtención del JWT y lanza ZAP vía Docker. Para ejecutarlo manualmente contra `app-sga` (`:5180`):

```bash
# 1. Obtener JWT de prueba
TOKEN=$(curl -s -X POST http://localhost:8085/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"Password123!"}' | python3 -c "import sys,json; print(json.load(sys.stdin)['data']['token'])")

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
- Resúmenes consolidados del orquestador (JSON / Markdown).
- Salidas por escenario (`seg01_*` a `seg12_*`).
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
