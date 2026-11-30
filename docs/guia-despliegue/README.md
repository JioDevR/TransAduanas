# Guía de Despliegue e Infraestructura — TransAduanas

Esta guía cubre el ciclo completo para llevar **TransAduanas** a un entorno de servidor (**VPS**, **Proxmox** o **VirtualBox** con **Debian 13 Trixie**):

1. **Preparar y asegurar el servidor** (este documento: creación de VM, hardening SSH/UFW/Fail2ban e instalación de Docker).
2. **Compilar y validar artefactos** (si haces compilación nativa previa) → [Manual de Compilación Nativa](MANUAL-COMPILACION.md).
3. **Construir las imágenes Docker y levantar el stack** (incluyendo `.env`, `docker-compose.yml`, monitoreo y GHCR) → [Manual de Imágenes Docker y Despliegue](MANUAL-DOCKER-BUILD.md).
4. **Verificar observabilidad y seguridad post-despliegue** → [Guía de Monitoreo](../monitoreo.md) · [Plan de Pruebas de Seguridad](../pruebas-seguridad/README.md).

## Requisitos mínimos

| Recurso       | Mínimo |
|---------------|--------|
| SO            | Debian 13 (imagen Cloud) |
| RAM           | 2 GB |
| vCPU          | 2 |
| Almacenamiento| 8 GB |

## 1. Hosting (VPS) – resumen

Si usas un VPS de un proveedor de hosting:

1. Crea el servidor eligiendo la imagen **Debian 13** (la mayoría de proveedores ya usan una imagen cloud).
2. Selecciona un plan que cumpla los requisitos mínimos.
3. Agrega tu llave SSH pública durante la creación.
4. Conéctate con `ssh usuario@IP_DEL_SERVIDOR` y continúa con la sección [3. Configuración inicial](#3-configuración-inicial-de-la-vm).

## 2. Despliegue en VM o servidor Proxmox

Elige uno de los dos métodos según tu entorno.

### 2.1 Proxmox con Helper Script

Es la forma más rápida: el script descarga la imagen oficial y crea la VM automáticamente.

1. Abre la **shell del nodo** de Proxmox (Datacenter → Nodo → *Shell*) o entra por SSH como `root`.
2. Ejecuta el script de la comunidad ([community-scripts/ProxmoxVE](https://github.com/community-scripts/ProxmoxVE)):

   ```bash
   bash -c "$(curl -fsSL https://raw.githubusercontent.com/community-scripts/ProxmoxVE/main/vm/debian-13-vm.sh)"
   ```

3. Elige **Default Settings** o **Advanced Settings** si quieres personalizar:
   - RAM: `2048` MB
   - CPU: `2` núcleos
   - Disco: `8G` (o más)
   - Bridge de red: `vmbr0`
   - Activar **Cloud-Init** si se ofrece la opción.
4. Al terminar, selecciona la VM en Proxmox y revisa la pestaña **Cloud-Init**:
   - Define **User** y **Password** (o pega tu **SSH public key**).
   - Configura la IP (DHCP o estática).
   - Pulsa **Regenerate Image**.
5. Inicia la VM (**Start**) y obtén su IP desde *Summary* o con tu router/DHCP.

> [!TIP]
> Revisa siempre el contenido del script antes de ejecutarlo en tu nodo.

### 2.2 VirtualBox (equipos personales)

VirtualBox funciona en Windows, Linux y macOS (Intel). La imagen Cloud de Debian no trae usuario ni contraseña: necesita un pequeño disco **cloud-init (`seed.iso`)** que le indique el usuario y la llave SSH al primer arranque.

#### 2.2.1 Requisitos previos

- [VirtualBox](https://www.virtualbox.org/wiki/Downloads) instalado.
- Una llave SSH (si no tienes, créala con `ssh-keygen -t ed25519`).
- Herramientas para crear el `seed.iso`: en Linux/WSL `cloud-image-utils` (`sudo apt install cloud-image-utils`).

#### 2.2.2 Descargar la imagen oficial

Descarga el formato **raw** (VirtualBox lo convierte directamente):

```bash
wget https://cloud.debian.org/images/cloud/trixie/latest/debian-13-genericcloud-amd64.raw
```

#### 2.2.3 Convertir la imagen a disco de VirtualBox y ampliarlo

```bash
VBoxManage convertfromraw debian-13-genericcloud-amd64.raw debian13.vdi --format VDI
VBoxManage modifymedium disk debian13.vdi --resize 8192
```

> En Windows usa `"C:\Program Files\Oracle\VirtualBox\VBoxManage.exe"` en lugar de `VBoxManage`.
> `--resize 8192` deja el disco en 8 GB; Debian expande la partición automáticamente al arrancar.

#### 2.2.4 Crear el disco cloud-init (`seed.iso`)

Crea el archivo `user-data`:

```yaml
#cloud-config
hostname: transaduanas
users:
  - name: admin
    sudo: ALL=(ALL) NOPASSWD:ALL
    shell: /bin/bash
    ssh_authorized_keys:
      - ssh-ed25519 AAAA... tu_llave_publica
ssh_pwauth: false
```

Crea el archivo `meta-data`:

```yaml
instance-id: transaduanas-01
local-hostname: transaduanas
```

Genera la ISO:

```bash
cloud-localds seed.iso user-data meta-data
```

> [!TIP]
> Sin Linux, genera una ISO con la etiqueta de volumen `cidata` que contenga ambos archivos (por ejemplo con `genisoimage -output seed.iso -volid cidata -joliet -rock user-data meta-data`).

#### 2.2.5 Crear la VM en VirtualBox

1. **Nueva** → nombre `debian13-transaduanas`, tipo **Linux**, versión **Debian (64-bit)**. Marca *Skip Unattended Installation*.
2. **Hardware:** 2048 MB de RAM y 2 CPU.
3. **Disco duro:** *Usar un archivo de disco existente* → selecciona `debian13.vdi`.
4. Abre **Configuración** de la VM:
   - **Almacenamiento:** en el controlador IDE/SATA agrega una unidad óptica y selecciona `seed.iso`.
   - **Sistema:** activa **EFI** (la imagen es compatible con UEFI) y deja el orden de arranque con el disco primero.
   - **Red:** ver la sección 2.2.6.

#### 2.2.6 Configurar la red

| Modo | Cuándo usarlo |
|------|---------------|
| **Adaptador puente (Bridged)** | Recomendado. La VM obtiene una IP de tu red local y es accesible desde otros equipos. |
| **NAT + reenvío de puertos** | Si el puente no funciona (p. ej. Wi‑Fi restringido). |

Para NAT, agrega estas reglas en *Red → Avanzadas → Reenvío de puertos*:

| Nombre | Puerto anfitrión | Puerto invitado |
|--------|------------------|-----------------|
| SSH    | 2222             | 22 |
| HTTP   | 8080             | 80 |
| HTTPS  | 8443             | 443 |

#### 2.2.7 Iniciar y conectarse

Inicia la VM y espera 1–2 minutos al primer arranque (cloud-init configura el usuario). Luego:

```bash
# Con red puente (IP visible en la consola de la VM o en tu router)
ssh admin@IP_DE_LA_VM

# Con NAT
ssh -p 2222 admin@127.0.0.1
```

Una vez que puedas entrar, puedes **quitar `seed.iso`** de la VM.

#### 2.2.8 Problemas comunes

- **No pide login / no entra por SSH:** revisa que el `seed.iso` esté insertado y que la llave pública esté completa en `user-data`.
- **Pantalla negra al iniciar:** activa EFI o cambia el controlador gráfico a *VMSVGA*.
- **Sin IP con puente:** selecciona la interfaz de red correcta en el adaptador o usa NAT.

## 3. Configuración inicial de la VM

Conéctate por SSH:

```bash
ssh admin@IP_DE_LA_VM
```

Actualiza el sistema:

```bash
sudo apt update && sudo apt upgrade -y
```

Solo en Proxmox, instala además el agente de QEMU:

```bash
sudo apt install -y qemu-guest-agent
sudo systemctl enable --now qemu-guest-agent
```

Verifica los recursos:

```bash
cat /etc/os-release   # Debian GNU/Linux 13 (trixie)
free -h               # ~2 GB de RAM
nproc                 # 2 vCPU
df -h /               # ~8 GB de disco
```

## 4. Seguridad primaria (servidor expuesto a internet)

Antes de instalar servicios, aplica estas medidas básicas de endurecimiento, especialmente si el servidor es un **VPS con IP pública** o una VM expuesta mediante reenvío de puertos.

> [!IMPORTANT]
> Verifica primero que puedes iniciar sesión con tu **llave SSH** en una nueva terminal antes de deshabilitar el acceso por contraseña o de `root`.

### 4.1 Usuario con privilegios `sudo` (solo si entraste como `root`)

Si tu proveedor VPS solo te dio acceso como `root`, crea un usuario administrativo y cópiale tu llave SSH:

```bash
adduser admin
usermod -aG sudo admin
mkdir -p /home/admin/.ssh
cp ~/.ssh/authorized_keys /home/admin/.ssh/
chown -R admin:admin /home/admin/.ssh
chmod 700 /home/admin/.ssh
chmod 600 /home/admin/.ssh/authorized_keys
```

Prueba entrar en otra terminal con `ssh admin@IP_DEL_SERVIDOR` antes de continuar.

### 4.2 Endurecer el acceso SSH

Crea un archivo de configuración adicional para SSH:

```bash
sudo tee /etc/ssh/sshd_config.d/99-hardening.conf > /dev/null <<'EOF'
PermitRootLogin no
PasswordAuthentication no
PubkeyAuthentication yes
EOF
```

Valida la sintaxis y recarga el servicio:

```bash
sudo sshd -t && sudo systemctl reload ssh
```

### 4.3 Configurar el firewall (UFW)

Instala `ufw` y habilita únicamente los puertos necesarios (SSH, HTTP y HTTPS):

```bash
sudo apt install -y ufw
sudo ufw default deny incoming
sudo ufw default allow outgoing
sudo ufw allow 22/tcp
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable
sudo ufw status verbose
```

> [!NOTE]
> Si tu proveedor de hosting (AWS, GCP, Hetzner, DigitalOcean, etc.) tiene un **Cloud Firewall** en su panel web, aplica las mismas reglas allí. Además, recuerda que los contenedores de Docker con puertos publicados (`-p 8080:8080`) pueden saltarse UFW si escuchan en `0.0.0.0`; para servicios internos detrás de un proxy inverso, publícalos en `127.0.0.1:PUERTO:PUERTO`.

### 4.4 Protección contra fuerza bruta (Fail2ban)

Instala Fail2ban para bloquear IPs que realicen múltiples intentos fallidos de SSH:

```bash
sudo apt install -y fail2ban
```

En Debian 13 los logs se gestionan con `systemd-journald`, por lo que conviene configurar el backend explícitamente en `/etc/fail2ban/jail.local`:

```bash
sudo tee /etc/fail2ban/jail.local > /dev/null <<'EOF'
[sshd]
enabled = true
backend = systemd
maxretry = 5
bantime = 1h
findtime = 10m
EOF

sudo systemctl enable --now fail2ban
sudo fail2ban-client status sshd
```

### 4.5 Actualizaciones automáticas de seguridad

Habilita las actualizaciones de seguridad desatendidas:

```bash
sudo apt install -y unattended-upgrades
sudo dpkg-reconfigure -plow unattended-upgrades
```

Selecciona **Sí** cuando se te solicite confirmar.

## 5. Instalación de Docker y Docker Compose

Los siguientes pasos se ejecutan **dentro del servidor Debian 13**, y son idénticos tanto en un **Hosting VPS** como en una **VM de Proxmox** o **VirtualBox**.

> [!WARNING]
> En entornos **Proxmox**, instala Docker **dentro de la VM Debian 13** que creaste en el paso 2, nunca directamente en el nodo/host de Proxmox.

### 5.1 Desinstalar versiones conflictivas (si existen)

```bash
for pkg in docker.io docker-doc docker-compose podman-docker containerd runc; do
  sudo apt remove -y $pkg 2>/dev/null || true
done
```

### 5.2 Agregar el repositorio oficial de Docker

Instala las dependencias necesarias y añade la clave GPG de Docker:

```bash
sudo apt update
sudo apt install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
```

Añade el repositorio estable para Debian:

```bash
echo \
  "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/debian \
  $(. /etc/os-release && echo "$VERSION_CODENAME") stable" | \
  sudo tee /etc/apt/sources.list.d/docker.list > /dev/null

sudo apt update
```

### 5.3 Instalar Docker Engine y Docker Compose

```bash
sudo apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
```

### 5.4 Usar Docker sin `sudo`

Agrega tu usuario al grupo `docker` y recarga la sesión de grupo:

```bash
sudo usermod -aG docker $USER
newgrp docker
```

### 5.5 Verificar la instalación

```bash
docker --version
docker compose version
sudo systemctl status docker --no-pager
docker run --rm hello-world
```

## 6. Siguientes pasos (Compilación, Imágenes Docker y Puesta en Marcha)

Con el servidor Debian 13 asegurado y Docker instalado:

1. **Clonar el repositorio en el servidor (o en tu máquina de build):**
   ```bash
   git clone <URL-del-repositorio> TransAduanas
   cd TransAduanas
   ```
2. **Compilación nativa previa (opcional — si quieres validar pruebas o generar el JAR y `dist/` fuera de Docker):**  
   Sigue el [Manual de Compilación Nativa](MANUAL-COMPILACION.md).
3. **Construir las imágenes Docker, configurar `.env` y levantar el stack:**  
   Sigue el [Manual de Construcción de Imágenes Docker y Despliegue](MANUAL-DOCKER-BUILD.md) (cubre `docker build` individual, `docker compose up -d --build`, monitoreo y GHCR).
4. **Verificar observabilidad y seguridad post-despliegue:**  
   Consulta la [Guía de Monitoreo](../monitoreo.md) y el [Manual de Ejecución de Seguridad](../pruebas-seguridad/MANUAL-EJECUCION.md).
