# Guía de Instalación de Herramientas de Seguridad — TransAduanas

Guía multiplataforma (**Windows 10/11**, **Linux Debian/Ubuntu** y **Linux Arch/Manjaro**) para instalar las herramientas usadas en la suite de pruebas de seguridad (`SEG-01` a `SEG-12`), indicando **qué es obligatorio**, **qué es opcional** y **dónde debe instalarse** (en tu equipo local/tester o en el servidor).

> Regresar al [Plan Maestro de Pruebas de Seguridad](README.md) · Ir al [Manual de Ejecución](MANUAL-EJECUCION.md) · Ver [Casos de Prueba (`SEG-01`–`SEG-12`)](CASOS-PRUEBA-SEGURIDAD.md).

---

## 1. ¿Dónde se instala cada herramienta?

| Nivel | Herramientas | ¿Es obligatorio? | ¿Dónde se instala? |
| :--- | :--- | :---: | :--- |
| **Base de la suite** | `Python 3.10+`, `Git`, `curl` | **Sí** | En la máquina desde la que ejecutas los scripts (tu PC local o el servidor si entras por SSH). |
| **Build / SCA de código** | `JDK 21+`, `Node.js / npm` | **Sí** *(para `SEG-01` o correr la app sin Docker)* | En tu PC local (o máquina de CI). **No** hace falta instalarlos en un servidor donde solo corres contenedores Docker. |
| **Contenedores** | `Docker` + `Docker Compose` | **Opcional** *(solo para entorno Docker o `SEG-11` vía imagen)* | En el servidor (si despliegas contenedores) o en tu PC si usas Docker local. |
| **Pentesting y Carga** | `Nmap`, `Nikto`, `OWASP ZAP`, `Burp Suite`, `sqlmap`, `ffuf`, `Apache JMeter` | **Opcional** *(los scripts Python tienen modo nativo sin estas herramientas)* | **En tu PC / máquina de laboratorio** (nunca necesitas instalar Burp, ZAP o JMeter en el servidor de producción). |
| **DevSecOps (SCA/Secretos)** | `Trivy`, `Snyk`, `Gitleaks`, `TruffleHog` | **Opcional** *(recomendado para laboratorio y CI)* | En tu PC local o runner de CI/CD. |

---

## 2. Requisitos Base (Obligatorios)

### 2.1 Python 3 (`>= 3.10`), Git y `curl`
Los scripts en [`utilities/seguridad/`](../../utilities/seguridad/) usan únicamente la librería estándar de Python (`urllib`, `json`, `concurrent.futures`, `socket`), por lo que **no requieren `pip install`**.

- **Windows (PowerShell con `winget`):**
  ```powershell
  winget install Python.Python.3.12
  winget install Git.Git
  # curl viene incluido en Windows 10/11 (curl.exe). Para scripts .sh usa Git Bash o WSL.
  ```
- **Linux Debian / Ubuntu:**
  ```bash
  sudo apt update && sudo apt install -y python3 git curl jq
  ```
- **Linux Arch:**
  ```bash
  sudo pacman -Syu --needed python git curl jq
  ```
- **Verificación:** `python3 --version && git --version && curl --version`

### 2.2 Java JDK 21+ y Node.js / npm (para `SEG-01` y ejecución local sin Docker)
- **Windows (`winget`):**
  ```powershell
  winget install EclipseAdoptium.Temurin.21.JDK
  winget install OpenJS.NodeJS.LTS
  ```
- **Linux Debian / Ubuntu:**
  ```bash
  sudo apt update && sudo apt install -y openjdk-21-jdk nodejs npm
  ```
- **Linux Arch:**
  ```bash
  sudo pacman -Syu --needed jdk21-openjdk nodejs npm
  ```
- **Verificación:** `java -version && ./backend-sga/mvnw -version && node -v && npm -v`

---

## 3. Docker y Docker Compose (Entorno Contenedorizado y `SEG-11`)

- **Windows:**
  ```powershell
  winget install Docker.DockerDesktop
  ```
  *(Requiere WSL 2 habilitado).*
- **Linux Debian / Ubuntu:**
  Sigue el repositorio oficial de Docker (`docker-ce` y `docker-compose-plugin`):
  ```bash
  sudo apt update && sudo apt install -y ca-certificates curl
  # Instala Docker Engine + Compose v2 según docs.docker.com/engine/install/ubuntu/
  sudo apt install -y docker.io docker-compose-v2
  sudo usermod -aG docker "$USER"
  ```
- **Linux Arch:**
  ```bash
  sudo pacman -Syu --needed docker docker-compose
  sudo systemctl enable --now docker
  sudo usermod -aG docker "$USER"
  ```
- **Verificación:** `docker --version && docker compose version`

---

## 4. Herramientas de SCA y Detección de Secretos (`SEG-01`, `SEG-02`, `SEG-12`)

### 4.1 Trivy (Escáner de CVEs en código, dependencias e imágenes Docker)
- **Windows:** `winget install AquaSecurity.Trivy` (o `choco install trivy`)
- **Linux Debian / Ubuntu:**
  ```bash
  sudo apt install -y wget apt-transport-https gnupg
  wget -qO - https://aquasecurity.github.io/trivy-repo/deb/public.key | gpg --dearmor | sudo tee /usr/share/keyrings/trivy.gpg > /dev/null
  echo "deb [signed-by=/usr/share/keyrings/trivy.gpg] https://aquasecurity.github.io/trivy-repo/deb generic main" | sudo tee /etc/apt/sources.list.d/trivy.list
  sudo apt update && sudo apt install -y trivy
  ```
- **Linux Arch:** `sudo pacman -S --needed trivy`
- **Verificación:** `trivy --version`

### 4.2 Gitleaks / TruffleHog (Búsqueda de secretos en historial Git)
- **Windows:**
  ```powershell
  winget install Gitleaks.Gitleaks
  # TruffleHog: descargar binario desde GitHub Releases (trufflesecurity/trufflehog) o usar Docker
  ```
- **Linux Debian / Ubuntu:**
  - `gitleaks`: descargar binario `.tar.gz` desde GitHub Releases (`gitleaks/gitleaks`) y moverlo a `/usr/local/bin/gitleaks`, o con Homebrew/Go (`go install github.com/gitleaks/gitleaks/v8@latest`).
  - `trufflehog`: script oficial `curl -sSfL https://raw.githubusercontent.com/trufflesecurity/trufflehog/main/scripts/install.sh | sh -s -- -b /usr/local/bin` (o vía Docker `ghcr.io/trufflesecurity/trufflehog`).
- **Linux Arch:**
  ```bash
  sudo pacman -S --needed gitleaks
  # TruffleHog desde AUR:
  yay -S trufflehog-bin
  ```
- **Verificación:** `gitleaks version` / `trufflehog --version`

### 4.3 Snyk CLI (Opcional — requiere cuenta gratuita)
- **Windows / Debian / Arch (multiplataforma vía npm):**
  ```bash
  npm install -g snyk
  snyk auth
  ```
- **Verificación:** `snyk --version`

---

## 5. Herramientas de Reconocimiento y Escaneo Web (`SEG-03`, `SEG-11`)

### 5.1 Nmap (Escaneo de puertos y servicios)
- **Windows:** `winget install Insecure.Nmap`
- **Linux Debian / Ubuntu:** `sudo apt update && sudo apt install -y nmap`
- **Linux Arch:** `sudo pacman -S --needed nmap`
- **Verificación:** `nmap --version`

### 5.2 Nikto (Escáner rápido de servidores web/Nginx)
- **Windows:** requiere Perl (Strawberry Perl) + clonar `github.com/sullo/nikto` (o ejecutarlo desde WSL/Docker).
- **Linux Debian / Ubuntu:** `sudo apt update && sudo apt install -y nikto`
- **Linux Arch:** `yay -S nikto` *(AUR)* o `sudo pacman -S --needed perl` + clonar repositorio oficial.
- **Verificación:** `nikto -Version`

### 5.3 OWASP ZAP (Escaneo DAST OWASP Top 10)
Puedes usarlo **sin Docker** (instalado en tu PC con interfaz gráfica o CLI) o **con Docker**:
- **Windows:** `winget install OWASP.ZAP` (o instalador desde [zaproxy.org](https://www.zaproxy.org/download/)).
- **Linux Debian / Ubuntu:** descargar paquete Linux/Flatpak (`flatpak install flathub org.zaproxy.ZAP`) o usar `ghcr.io/zaproxy/zaproxy:stable` con Docker.
- **Linux Arch:** `yay -S zaproxy` *(AUR)* o `sudo pacman -S --needed zaproxy` (según repositorio/AUR disponible).
- **Verificación:** `zaproxy -version` o `docker run --rm ghcr.io/zaproxy/zaproxy:stable zap.sh -version`

---

## 6. Herramientas de Pentesting Manual, Inyección, Fuzzing y Carga (`SEG-05`–`SEG-10`)

### 6.1 Burp Suite Community (Proxy interceptor, Repeater e Intruder)
- **Windows:** `winget install PortSwigger.BurpSuite.Community` (o instalador desde [portswigger.net](https://portswigger.net/burp/communitydownload)).
- **Linux Debian / Ubuntu:** descargar instalador Linux `.sh` desde PortSwigger (`bash burpsuite_community_linux_*.sh`).
- **Linux Arch:** `yay -S burpsuite` *(AUR)*.
- **Verificación:** abrir la aplicación y comprobar el listener proxy en `127.0.0.1:8080`.

### 6.2 sqlmap (Confirmación controlada de SQLi)
- **Windows:** `pip install sqlmap` o clonar `https://github.com/sqlmapproject/sqlmap.git` y ejecutar `python sqlmap.py`.
- **Linux Debian / Ubuntu:** `sudo apt update && sudo apt install -y sqlmap`
- **Linux Arch:** `sudo pacman -S --needed sqlmap`
- **Verificación:** `sqlmap --version`

### 6.3 ffuf (Fuzzing web rápido)
- **Windows:** descargar binario desde GitHub Releases (`ffuf/ffuf`) o `go install github.com/ffuf/ffuf/v2@latest`.
- **Linux Debian / Ubuntu:** `sudo apt update && sudo apt install -y ffuf` *(en versiones recientes)* o descargar release de GitHub.
- **Linux Arch:** `sudo pacman -S --needed ffuf` *(o `yay -S ffuf-bin`)*.
- **Verificación:** `ffuf -V`

### 6.4 Apache JMeter (Pruebas de carga y DoS moderado — `SEG-10`)
Requiere **Java JDK** instalado.
- **Windows:** `choco install jmeter` o descargar `.zip` desde [jmeter.apache.org](https://jmeter.apache.org/download_jmeter.cgi) y ejecutar `bin\jmeter.bat`.
- **Linux Debian / Ubuntu:** `sudo apt update && sudo apt install -y jmeter` *(o descargar binario oficial `.tgz` para tener la versión 5.6.3+)*.
- **Linux Arch:** `yay -S jmeter` *(AUR)* o descargar `.tgz` oficial y ejecutar `./bin/jmeter`.
- **Verificación:** `jmeter -v`

---

## 7. Resumen Rápido por Sistema Operativo

| Necesidad | Windows (PowerShell) | Debian / Ubuntu | Arch Linux |
| :--- | :--- | :--- | :--- |
| **Solo scripts Python + SCA (`SEG-01`–`SEG-10`, `SEG-12`)** | `Python 3` + `JDK 21` + `Node.js` + `Git Bash` (para `.sh`) | `sudo apt install python3 git curl jq openjdk-21-jdk nodejs npm` | `sudo pacman -S python git curl jq jdk21-openjdk nodejs npm` |
| **Suite Pentesting Completa (Laboratorio)** | Sumar `Nmap`, `Burp Suite`, `ZAP`, `sqlmap`, `ffuf`, `JMeter`, `Trivy` | `sudo apt install nmap nikto sqlmap ffuf jmeter` + `Trivy`/`ZAP`/`Burp` | `sudo pacman -S nmap sqlmap trivy gitleaks ffuf` + `yay -S burpsuite zaproxy jmeter nikto` |
