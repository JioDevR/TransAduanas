# Manual de Compilación Nativa — TransAduanas (SGA)

Manual paso a paso para compilar localmente cada componente de **TransAduanas** antes de empaquetar o desplegar en servidor. El orden recomendado es **backend** → **frontends** (`app-sga`, `app-b2b`).

> **Documentos relacionados:**  
> [Guía Maestra de Despliegue](README.md) · [Manual de Imágenes Docker y Despliegue](MANUAL-DOCKER-BUILD.md) · [Guía de Instalación](../instalacion.md) · [Pruebas Unitarias](../pruebas-software/pruebas-unitarias/README.md)

---

## Resumen de Componentes y Artefactos

| # | Componente | Directorio | Stack Principal | Artefacto Generado |
| :-: | :--- | :--- | :--- | :--- |
| 1 | **Backend API** | [`backend-sga/`](../../backend-sga) | Java 21 · Spring Boot `4.1.2` · Maven Wrapper | `backend-sga/target/sga-backend-0.5.5.jar` *(según `<version>` en `pom.xml`)* |
| 2 | **SGA Interno** | [`app-sga/`](../../app-sga) | Vue `3.5` · Vite `8.3` · PrimeVue `4.5` *(usa `../sgaUI`)* | `app-sga/dist/` |
| 3 | **Portal B2B** | [`app-b2b/`](../../app-b2b) | Vue `3.5` · Vite `6.2` · PrimeVue `4.3` *(usa `../sgaUI`)* | `app-b2b/dist/` |

> [!NOTE]
> Tanto `app-sga` como `app-b2b` importan tokens y estilos compartidos desde [`sgaUI/`](../../sgaUI) (`sga-theme.css`, `sga-shell.css`, `sga-auth.css`, `useResponsive.js`). Conserva la carpeta `sgaUI/` al mismo nivel que `app-sga/` y `app-b2b/` al compilar.

---

## 1. Requisitos Previos

| Herramienta | Versión Requerida | Uso | Verificación |
| :--- | :---: | :--- | :--- |
| **Java JDK** | `21` | Compilación y ejecución de `backend-sga` | `java -version` |
| **Node.js** | `20.19+` o `22 LTS` *(Vite 8 en `app-sga`)* | Build de ambos frontends | `node -v` |
| **npm** | `9+` | Instalación determinista (`npm ci`) y scripts | `npm -v` |

> [!NOTE]
> - **No necesitas Maven instalado:** `backend-sga` incluye `mvnw` (Linux/macOS) y `mvnw.cmd` (Windows).
> - La primera compilación descarga dependencias de Maven Central y npm, por lo que requiere conexión a internet.
> - Si `java -version` muestra otra versión, apunta `JAVA_HOME` al JDK 21 antes de continuar.

---

## 2. Compilación del Backend (`sga-backend` JAR)

Genera un JAR ejecutable (*fat JAR* de Spring Boot con Tomcat embebido). La versión actual definida en [`backend-sga/pom.xml`](../../backend-sga/pom.xml) es `0.5.5`.

### Paso 1: Entrar al directorio y habilitar permisos (primera vez en Linux/macOS)
```bash
cd backend-sga
chmod +x mvnw
```

### Paso 2: Verificar Java y Maven Wrapper
```bash
./mvnw -version          # Linux / macOS
.\mvnw.cmd -version      # Windows PowerShell
```

### Paso 3: Compilar y empaquetar
Las pruebas unitarias e integración del backend usan **H2 en memoria**, por lo que **no requieren MySQL activo**.

- **Opción A — Compilar ejecutando pruebas (recomendada):**
  ```bash
  ./mvnw clean package          # Linux / macOS
  .\mvnw.cmd clean package      # Windows
  ```
- **Opción B — Compilar omitiendo pruebas** *(solo cuando ya validaste las pruebas previamente)*:
  ```bash
  ./mvnw clean package -DskipTests          # Linux / macOS
  .\mvnw.cmd clean package -DskipTests      # Windows
  ```
- **Opción C — Solo validar la selección de 15 pruebas funcionales antes de empaquetar** *(mismo criterio que [`.github/workflows/preparar-artefactos.yml`](../../.github/workflows/preparar-artefactos.yml))*:
  ```bash
  ./mvnw -B -ntp clean verify -Dtest=BusinessFunctionalCasesTest
  ```

### Paso 4: Verificar el artefacto generado
Al finalizar debe mostrar `BUILD SUCCESS`. Comprueba el archivo en `target/`:
```bash
ls -lh target/*.jar
```

| Archivo | Propósito |
| :--- | :--- |
| `target/sga-backend-<versión>.jar` | **JAR ejecutable** con todas las dependencias embebidas. Es el artefacto desplegable. |
| `target/sga-backend-<versión>.jar.original` | JAR sin dependencias embebidas. No se utiliza para desplegar. |

### Paso 5 (Opcional): Probar el JAR compilado localmente
```bash
java -jar target/sga-backend-0.5.5.jar
```
El backend lee `application-local.properties` (basado en [`application-local.properties.example`](../../backend-sga/application-local.properties.example)) o variables de entorno:

| Variable | Descripción | Valor por defecto |
| :--- | :--- | :--- |
| `SERVER_PORT` | Puerto HTTP del backend | `8085` |
| `DB_URL` | Cadena JDBC hacia MySQL (`SGAdb`) | `jdbc:mysql://localhost:3306/SGAdb?...` |
| `DB_USERNAME` / `DB_PASSWORD` | Credenciales de base de datos | — |
| `JWT_SECRET` | Clave secreta para firmar tokens JWT (**obligatoria en producción**) | Fallback solo de desarrollo |
| `CORS_ALLOWED_ORIGINS` | Orígenes permitidos separados por coma | `http://localhost:5180,http://localhost:5174` |
| `STORAGE_DIR` | Ruta local de archivos adjuntos | `./uploads/documentos` |

Verificación rápida: `curl -s http://localhost:8085/api/v1/health`.

---

## 3. Compilación de los Frontends (`app-sga`, `app-b2b`)

Ambas aplicaciones son proyectos Vue 3 + Vite independientes; no hay workspace en la raíz, así que cada una se instala y compila dentro de su propio directorio.

### 3.1 Variables de Entorno en Tiempo de Compilación (`VITE_*`)
En Vite, las variables `VITE_*` se **incrustan estáticamente dentro del bundle JS** al ejecutar `npm run build`. Si el destino no es `localhost`, defínelas antes de compilar mediante un archivo `.env.production` dentro de cada carpeta (o exportándolas en la shell):

| Aplicación | Variable | Valor por Defecto | Uso |
| :--- | :--- | :--- | :--- |
| `app-sga` | `VITE_API_URL` | `http://localhost:8085/api/v1` | URL base de la API REST *(usa `/api/v1` si despliegas detrás de proxy Nginx)* |
| `app-sga` | `VITE_PORTAL_URL` | `http://localhost:5174` | URL pública del Portal B2B (enlaces de WhatsApp/notificaciones) |
| `app-b2b` | `VITE_API_URL` | `/api/v1` | URL base de la API REST *(ruta relativa, requiere proxy `/api/`)* |

Ejemplo para `app-sga/.env.production`:
```properties
VITE_API_URL=/api/v1
VITE_PORTAL_URL=https://portal.midominio.pe
```

### 3.2 Compilar SGA Interno (`app-sga`)
```bash
cd app-sga
npm ci                # instala versiones exactas de package-lock.json
npm test              # opcional: pruebas unitarias con Vitest
npm run build         # genera app-sga/dist/
```

### 3.3 Compilar Portal B2B (`app-b2b`)
```bash
cd app-b2b
npm ci
npm test              # opcional: pruebas unitarias con Vitest
npm run build         # genera app-b2b/dist/
```

### 3.4 Previsualizar el Compilado Localmente
Para comprobar cualquiera de las carpetas `dist/` antes de desplegar:
```bash
npm run preview
```

---

## 4. Compilación Completa en Bloque

Ejecuta desde la **raíz del repositorio** (backend primero, luego ambos frontends):

### Linux / macOS (Bash)
```bash
set -e
(cd backend-sga && ./mvnw clean package)
(cd app-sga     && npm ci && npm run build)
(cd app-b2b     && npm ci && npm run build)
```
*(Usa `-DskipTests` en Maven solo si ya validaste las pruebas unitarias).*

### Windows (PowerShell)
```powershell
$ErrorActionPreference = 'Stop'
Push-Location backend-sga; .\mvnw.cmd clean package; if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }; Pop-Location
foreach ($app in 'app-sga','app-b2b') {
  Push-Location $app; npm ci; if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }; npm run build; if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }; Pop-Location
}
```

---

## 5. Checklist de Verificación Pre-Despliegue

- [ ] `backend-sga/target/sga-backend-<versión>.jar` generado sin errores (`BUILD SUCCESS`).
- [ ] `app-sga/dist/index.html` y `app-b2b/dist/index.html` existen.
- [ ] Las variables `VITE_*` en `.env.production` o argumentos de build apuntan al dominio/proxy de destino y no a `localhost` (en despliegues remotos).
- [ ] Si vas a desplegar mediante contenedores, continúa con el [Manual de Construcción de Imágenes Docker y Despliegue](MANUAL-DOCKER-BUILD.md).

---

## 6. Solución de Problemas

| Problema | Causa Probable | Solución |
| :--- | :--- | :--- |
| `Permission denied: ./mvnw` | Falta permiso de ejecución en Linux/macOS | `chmod +x backend-sga/mvnw` |
| `release version 21 not supported` | `JAVA_HOME` apunta a un JDK anterior a 21 | Instala JDK 21 y configura `JAVA_HOME` |
| Errores de getters/setters o `@Builder` | Falló el annotation processor de Lombok | Ejecuta `./mvnw clean compile` para regenerar clases |
| Error con Vite 8 al compilar `app-sga` | Versión de Node.js inferior a `20.19` | Actualiza a **Node.js 22 LTS** |
| Error al resolver `../../sgaUI/...` | Carpeta `sgaUI/` movida o fuera de la raíz | Mantén `sgaUI/` al mismo nivel que `app-sga/` y `app-b2b/` |
| `npm ci` falla por lockfile | `package.json` y `package-lock.json` desincronizados | Ejecuta `npm install` dentro de la app afectada y versiona el lockfile |
| Pantalla en blanco al recargar ruta SPA | El servidor web no redirige rutas al `index.html` | En Nginx usa `try_files $uri $uri/ /index.html;` |
