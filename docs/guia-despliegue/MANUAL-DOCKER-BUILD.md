# Manual de Construcción de Imágenes Docker y Despliegue — TransAduanas

Manual operativo para construir las imágenes Docker de **TransAduanas** (uno a uno o con Compose), configurar variables de entorno, levantar el stack completo (aplicación + base de datos + monitoreo opcional) y publicar o exportar imágenes hacia un servidor Debian 13.

> [!NOTE]
> **La compilación ocurre dentro de Docker (multi-stage build):** no necesitas tener Java, Maven ni Node.js instalados en la máquina o servidor donde construyas las imágenes. Además, el repositorio **ya incluye** todos los `Dockerfile`, `.dockerignore`, `nginx.conf`, `.env.example`, `docker-compose.yml` y `docker-compose.monitoreo.yml`.

> **Documentos relacionados:**  
> [Guía Maestra de Despliegue](README.md) · [Manual de Compilación Nativa](MANUAL-COMPILACION.md) · [Guía de Monitoreo](../monitoreo.md) · [Pruebas de Seguridad](../pruebas-seguridad/README.md)

---

## 1. Arquitectura de Imágenes y Archivos del Repositorio

| Servicio / Imagen | Dockerfile | Contexto de Build | Base Final | Puerto Host → Contenedor |
| :--- | :--- | :---: | :--- | :---: |
| `transaduanas/sga-backend:latest` | [`backend-sga/Dockerfile`](../../backend-sga/Dockerfile) | `./backend-sga` | `eclipse-temurin:21-jre-alpine` *(usuario `sga`)* | `8085` → `8085` |
| `transaduanas/app-sga:latest` | [`app-sga/Dockerfile`](../../app-sga/Dockerfile) | `.` *(raíz del repo)* | `nginx:1.27-alpine` + [`app-sga/nginx.conf`](../../app-sga/nginx.conf) | `5180` → `80` |
| `transaduanas/app-b2b:latest` | [`app-b2b/Dockerfile`](../../app-b2b/Dockerfile) | `.` *(raíz del repo)* | `nginx:1.27-alpine` + [`app-b2b/nginx.conf`](../../app-b2b/nginx.conf) | `5174` → `80` |
| `mysql:8.4` (`sga-mysql`) | Imagen oficial | — | `docker.io/library/mysql:8.4` | `3306` → `3306` |

> [!IMPORTANT]
> **¿Por qué `app-sga` y `app-b2b` usan contexto `.` (raíz del repositorio)?**  
> Porque ambos frontends importan estilos y composables compartidos desde [`sgaUI/`](../../sgaUI). Si ejecutas `docker build` dentro de `./app-sga` o `./app-b2b` sin usar la raíz como contexto, fallará `COPY sgaUI /workspace/sgaUI`.

### Archivos clave ya presentes en el repositorio
- Orquestación base: [`docker-compose.yml`](../../docker-compose.yml) (levanta MySQL 8.4 con `db/schema.sql` y `db/seed.sql`, `sga-backend`, `app-sga` y `app-b2b`).
- Orquestación de observabilidad: [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml) (agrega Prometheus, Grafana, Loki, Alloy, Blackbox y perfiles opcionales `alertas` e `infra`).
- Variables plantilla: [`.env.example`](../../.env.example).
- Exclusiones de build: [`.dockerignore`](../../.dockerignore) en raíz, más `.dockerignore` dentro de `backend-sga/`, `app-sga/` y `app-b2b/`.
- Workflow CI/CD de publicación en GHCR: [`.github/workflows/docker-publish.yml`](../../.github/workflows/docker-publish.yml).

---

## 2. Requisitos Previos

Sitúate en la **raíz del repositorio** y verifica Docker + Compose v2 (o Podman):
```bash
docker --version && docker compose version
# Alternativa con Podman:
# podman --version && podman compose version
```
- **Puertos libres necesarios en el host:** `3306`, `8085`, `5174`, `5180` *(y `9090`, `3000` en `127.0.0.1` si levantas monitoreo)*.
- **Conexión a internet** en el primer build para descargar imágenes base (`temurin:21`, `node:22-alpine`, `nginx:1.27-alpine`, `mysql:8.4`) y dependencias Maven/npm.

---

## 3. Paso 1: Configurar el Archivo `.env`

Crea tu `.env` en la raíz a partir de [`.env.example`](../../.env.example):
```bash
cp .env.example .env
```

Genera un secreto JWT seguro (mínimo 32 caracteres):
```bash
openssl rand -base64 48
```

Edita `.env` con tus valores reales:
```properties
# Base de datos
MYSQL_ROOT_PASSWORD=cambia_esta_clave_root
DB_USERNAME=sga_user
DB_PASSWORD=cambia_esta_clave_app

# Seguridad (pega aquí el valor generado con openssl)
JWT_SECRET=tu_secreto_largo_y_aleatorio

# URLs públicas (CORS del backend y enlaces entre SGA y Portal B2B)
SGA_PUBLIC_URL=http://localhost:5180
PORTAL_PUBLIC_URL=http://localhost:5174

# Monitoreo (usadas si levantas docker-compose.monitoreo.yml)
GRAFANA_ADMIN_PASSWORD=cambia_esta_clave_grafana
GF_AUTH_ANONYMOUS_ENABLED=false
PROMETHEUS_RETENTION_TIME=30d
PROMETHEUS_RETENTION_SIZE=512MB
```

> [!CAUTION]
> - Nunca subas `.env` a Git (está incluido en `.gitignore`).
> - En servidor/staging, reemplaza `localhost` en `SGA_PUBLIC_URL` y `PORTAL_PUBLIC_URL` por tu IP o dominio real (`https://...`), ya que `app-sga` incrusta `PORTAL_PUBLIC_URL` al construir la imagen y el backend usa ambas para `CORS_ALLOWED_ORIGINS`.

Valida la sintaxis de Compose + `.env`:
```bash
docker compose config --quiet && echo "Configuración válida"
```

---

## 4. Paso 2: Construir las Imágenes Docker

Puedes construir **una por una manualmente** (útil para validar cada Dockerfile o etiquetar versiones) o usar **Docker Compose**.

### Opción A — Construcción manual imagen por imagen (`docker build`)
Ejecuta siempre desde la **raíz del repositorio**:

1. **Backend (`sga-backend`):**
   ```bash
   docker build -f backend-sga/Dockerfile -t transaduanas/sga-backend:latest ./backend-sga
   ```
   *(Compila el JAR con `eclipse-temurin:21-jdk-alpine` y genera la imagen final sobre `eclipse-temurin:21-jre-alpine` ejecutando como usuario no-root `sga`).*

2. **SGA Interno (`app-sga`) — requiere contexto `.`:**
   ```bash
   docker build -f app-sga/Dockerfile \
     --build-arg VITE_API_URL=/api/v1 \
     --build-arg VITE_PORTAL_URL=http://localhost:5174 \
     -t transaduanas/app-sga:latest .
   ```

3. **Portal B2B (`app-b2b`) — requiere contexto `.`:**
   ```bash
   docker build -f app-b2b/Dockerfile \
     --build-arg VITE_API_URL=/api/v1 \
     -t transaduanas/app-b2b:latest .
   ```

> [!WARNING]
> Las variables `--build-arg VITE_*` se incrustan en tiempo de compilación dentro del JS estático. Si cambias `PORTAL_PUBLIC_URL` en `.env`, **debes reconstruir la imagen** de `app-sga` (`--build`).

### Opción B — Construcción mediante Docker Compose
- **Construir una imagen específica leyendo `.env` automáticamente:**
  ```bash
  docker compose build sga-backend
  docker compose build app-sga
  docker compose build app-b2b
  ```
- **Construir todas las imágenes sin caché (útil tras cambios profundos):**
  ```bash
  docker compose build --no-cache
  ```

---

## 5. Paso 3: Levantar los Contenedores (Despliegue con Compose)

### 5.1 Despliegue Estándar (Aplicación + MySQL)
```bash
docker compose up -d --build
```
Qué ocurre al arrancar por primera vez:
1. Inicia `sga-mysql` (`mysql:8.4`) con zona horaria `-05:00` y, al estar vacío el volumen `sga-mysql-data`, ejecuta automáticamente [`db/schema.sql`](../../db/schema.sql) y [`db/seed.sql`](../../db/seed.sql).
2. Espera a que `sga-mysql` pase el `healthcheck` y arranca `sga-backend` (`:8085`).
3. Levanta `app-sga` (`:5180`) y `app-b2b` (`:5174`), donde Nginx proxea `/api/` internamente hacia `http://sga-backend:8085/api/`.

### 5.2 Despliegue Completo con Monitoreo (Recomendado en Staging / Producción)
Combina [`docker-compose.yml`](../../docker-compose.yml) y [`docker-compose.monitoreo.yml`](../../docker-compose.monitoreo.yml) para activar el perfil `monitoreo` del backend (`:9086` interno) junto con Prometheus, Grafana, Loki, Alloy y Blackbox:
```bash
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml up -d --build
```
Perfiles opcionales adicionales:
```bash
# Con Alertmanager + cAdvisor:
docker compose -f docker-compose.yml -f docker-compose.monitoreo.yml --profile alertas --profile infra up -d --build
```

---

## 6. Verificación del Despliegue

1. Comprueba el estado de todos los contenedores (`sga-mysql` debe figurar `healthy` y los demás `Up` / `running`):
   ```bash
   docker compose ps
   ```
2. Comprueba los endpoints y frontends:
   ```bash
   curl -s http://localhost:8085/api/v1/health
   curl -I -s http://localhost:5180 | head -n 5
   curl -I -s http://localhost:5174 | head -n 5
   ```
3. **Accesos disponibles:**

| Servicio | URL Local |
| :--- | :--- |
| **SGA Interno (`app-sga`)** | `http://localhost:5180` |
| **Portal B2B (`app-b2b`)** | `http://localhost:5174` |
| **API Backend (`sga-backend`)** | `http://localhost:8085/api/v1` |
| **MySQL 8.4** | `localhost:3306` |
| **Prometheus** *(si usas monitoreo)* | `http://127.0.0.1:9090` |
| **Grafana** *(si usas monitoreo)* | `http://127.0.0.1:3000` |

4. Prueba de extremo a extremo: abre `http://localhost:5180` e inicia sesión con un usuario semilla de [`db/seed.sql`](../../db/seed.sql) (ej. `jramirez` / `Password123!`).

---

## 7. Publicación en GHCR y Transferencia Offline

### 7.1 Publicación Automática en GitHub Container Registry (`ghcr.io`)
El workflow [`.github/workflows/docker-publish.yml`](../../.github/workflows/docker-publish.yml) construye y publica automáticamente las 3 imágenes (`sga-backend`, `app-sga`, `app-b2b`) en `ghcr.io/<owner>/<repo>/<imagen>` al hacer push a `main` o etiquetas `v*` (también ejecutable manualmente con `workflow_dispatch`).
- Si usas una URL pública personalizada para el Portal B2B en el build de GitHub Actions, configura la variable de repositorio `PORTAL_PUBLIC_URL` en GitHub (**Settings → Secrets and variables → Actions → Variables**).

### 7.2 Exportar e Importar Imágenes en un Servidor Sin Compilación
Si compilas las imágenes en tu PC y quieres llevarlas directamente al servidor Debian 13 sin construir allí:
```bash
# En tu PC (exportar imágenes)
docker save -o transaduanas-imagenes.tar \
  transaduanas/sga-backend:latest \
  transaduanas/app-sga:latest \
  transaduanas/app-b2b:latest

# Copiar al servidor
scp transaduanas-imagenes.tar admin@IP_SERVIDOR:~/

# En el servidor (cargar imágenes y levantar sin --build)
docker load -i transaduanas-imagenes.tar
docker compose up -d
```

---

## 8. Operación y Mantenimiento Rápido

```bash
# Ver logs en tiempo real
docker compose logs -f sga-backend

# Reconstruir y reiniciar un único servicio tras cambios
docker compose up -d --build sga-backend
docker compose up -d --build app-sga

# Detener contenedores conservando BD, uploads y logs
docker compose down

# Reiniciar desde cero (ELIMINA volúmenes: BD, archivos y logs)
docker compose down -v
```

> [!CAUTION]
> `docker compose down -v` borra los volúmenes `sga-mysql-data`, `sga-uploads` y `sga-logs`. Úsalo únicamente cuando desees reiniciar la base desde cero con `schema.sql` y `seed.sql`. Los scripts de `/docker-entrypoint-initdb.d/` solo corren cuando `sga-mysql-data` está vacío.

---

## 9. Solución de Problemas

| Problema | Causa Probable | Solución |
| :--- | :--- | :--- |
| `COPY sgaUI ... not found` al hacer `docker build` | Se ejecutó `docker build` usando `./app-sga` o `./app-b2b` como contexto | Ejecuta desde la raíz del repo con `-f app-sga/Dockerfile .` |
| `required variable ... is missing` | Falta `.env` o alguna variable obligatoria (`JWT_SECRET`, etc.) | Copia `.env.example` a `.env` y completa todas las claves |
| `sga-backend` se reinicia en bucle | MySQL aún inicializando o credenciales distintas al volumen ya creado | Revisa `docker compose logs sga-backend`; si cambiaste claves tras el primer arranque, ejecuta `docker compose down -v` |
| La base está vacía | El volumen `sga-mysql-data` ya existía antes de cargar los SQL | Ejecuta `docker compose down -v` y vuelve a levantar |
| `502 Bad Gateway` en `/api/` | `sga-backend` caído o aún arrancando | Revisa `docker compose ps` y `docker compose logs sga-backend` |
| Error de CORS en el navegador | `SGA_PUBLIC_URL`/`PORTAL_PUBLIC_URL` en `.env` no coinciden con el origen | Actualiza `.env` y reinicia `sga-backend` (`docker compose up -d sga-backend`) |
| Puerto ocupado (`3306`, `8085`, `5174`, `5180`) | Otro servicio local usa ese puerto | Detén el servicio conflictivo o ajusta el mapeo en `docker-compose.yml` |
