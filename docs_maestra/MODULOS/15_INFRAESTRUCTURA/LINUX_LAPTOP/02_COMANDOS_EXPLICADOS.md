# 15 / LINUX_LAPTOP — Comandos explicados

Cada comando **usado realmente** en la laptop se documenta aquí con los 17 puntos. Los ejemplos de esta página son **explicativos**: no constan como ejecutados en la bitácora. Si un comando se ejecuta, la entrada de `01_BITACORA_INSTALACION.md` enlaza su ficha y la ficha añade «Efectos observados».

## Plantilla

| # | Punto | Contenido |
|---|---|---|
| 1 | Programa | |
| 2 | Subcomando | |
| 3 | Opciones | |
| 4 | Banderas | |
| 5 | Argumentos | |
| 6 | Permisos necesarios | |
| 7 | Entradas | |
| 8 | Salidas | |
| 9 | Archivos afectados | |
| 10 | Procesos afectados | |
| 11 | Motivo de uso | |
| 12 | Efectos esperados | |
| 13 | Efectos observados | (solo con evidencia; si no, «NO EJECUTADO») |
| 14 | Riesgos | |
| 15 | Cómo verificar | |
| 16 | Cómo revertir | |
| 17 | Cómo explicarlo al panel | |

---

## CMD-EJ-01. `sudo systemctl status nombre-servicio` (ejemplo explicativo)

| # | Punto | Contenido |
|---|---|---|
| 1 | Programa | `sudo`: ejecuta el comando siguiente con los privilegios de otro usuario (por defecto root), tras comprobar `/etc/sudoers`. `systemctl`: la interfaz de control de **systemd**, el gestor de servicios y del arranque de Ubuntu. |
| 2 | Subcomando | `status`: muestra el estado de una unidad. |
| 3 | Opciones | Ninguna en este ejemplo. Útiles: `--no-pager` (no abre el paginador) y `-l` o `--full` (no recorta las líneas). |
| 4 | Banderas | — |
| 5 | Argumentos | `nombre-servicio`: el identificador de la unidad. Sin sufijo, systemd supone `.service`. Por ejemplo, el futuro `incidesec-smtp` sería `incidesec-smtp.service`, que **no existe**. |
| 6 | Permisos | `status` funciona **sin** `sudo` para la mayoría de las unidades. Con `sudo` se ven además las líneas del journal que un usuario normal no puede leer. **Es una operación de solo lectura.** |
| 7 | Entradas | Ninguna |
| 8 | Salidas | Una cabecera con: <br>• `Loaded:` (la ruta del archivo de unidad; `enabled` o `disabled` para el arranque); <br>• `Active:` (`active (running)`, `active (exited)`, `inactive (dead)` o `failed`, y desde cuándo); <br>• `Main PID`; <br>• `Tasks`, `Memory` y `CPU`; <br>• `CGroup` (los procesos). <br>Después, las últimas líneas del journal de la unidad. Código de salida: 0 si está activa y 3 si está inactiva; los demás valores indican error. **POR VERIFICAR** en `man systemctl`. |
| 9 | Archivos afectados | Ninguno (lectura) |
| 10 | Procesos afectados | Ninguno |
| 11 | Motivo | Comprobar si un servicio está en marcha y ver sus últimos mensajes |
| 12 | Efectos esperados | Que muestre el estado |
| 13 | Efectos observados | NO EJECUTADO |
| 14 | Riesgos | Mínimos. La salida del journal puede contener datos sensibles: **revisarla antes de pegarla**. |
| 15 | Cómo verificar | `systemctl is-active nombre` (imprime una sola palabra); `journalctl -u nombre -n 50 --no-pager` |
| 16 | Cómo revertir | No aplica |
| 17 | Explicación al panel | «`status` me dice si systemd considera el servicio activo, si arrancará con el equipo y qué escribió últimamente. **Demuestra** que el proceso existe y está en marcha. **No demuestra** que funcione bien: para eso hay que probarlo, por ejemplo conectando al puerto y comprobando su respuesta.» |

**Interpretación de `Active:`:**
- **`active (running)`:** el proceso principal vive.
- **`active (exited)`:** una unidad `oneshot` terminó bien.
- **`inactive (dead)`:** detenida.
- **`failed`:** terminó con error o la mató systemd. La causa está en las líneas del journal y en `Result:` (**POR VERIFICAR** el formato exacto en 24.04).

---

---

## Comandos ejecutados en OP-002 (2026-11-20)

Los siete son **de solo lectura**: no modifican archivos, paquetes ni servicios. El punto 13 recoge el resultado **resumido por el estudiante**; la salida literal no se aportó.

### CMD-01. `lscpu`

| # | Punto | Contenido |
|---|---|---|
| 1 | Programa | `lscpu`, del paquete `util-linux` (incluido en Ubuntu). Reúne la información de `/proc/cpuinfo` y de `/sys/devices/system/cpu/` y la presenta como una tabla |
| 2 | Subcomando | — |
| 3 | Opciones | Ninguna. Útiles: `-e` (una fila por CPU lógica, con su núcleo y su zócalo) y `-J` (JSON) |
| 4 | Banderas | — |
| 5 | Argumentos | — |
| 6 | Permisos | Usuario normal |
| 7 | Entradas | Los archivos del núcleo citados |
| 8 | Salidas | Pares «campo: valor»: `Architecture`, `CPU op-mode(s)`, `CPU(s)`, `Thread(s) per core`, `Core(s) per socket`, `Socket(s)`, `Model name`, `CPU max MHz`, `Virtualization`, `Flags` (las extensiones de la CPU) y los tamaños de caché |
| 9 | Archivos afectados | Ninguno |
| 10 | Procesos afectados | Ninguno |
| 11 | Motivo | Saber si el equipo es de 64 bits, cuántos hilos ofrece y si admite la virtualización por hardware |
| 12 | Efectos esperados | La tabla |
| 13 | Efectos observados | Intel Core i7-12650H; `x86_64`; 10 núcleos; 16 CPU lógicas; «2 hilos por núcleo»; `Virtualization: VT-x`; máximo de 4,7 GHz |
| 14 | Riesgos | Ninguno |
| 15 | Cómo verificar | `nproc` (debe dar 16); `lscpu -e` (muestra qué CPU lógicas comparten un núcleo); `grep -c vmx /proc/cpuinfo` |
| 16 | Cómo revertir | No aplica |
| 17 | Explicación al panel | Ver abajo |

**Interpretación pedagógica:**
- **`x86_64`** es la arquitectura de 64 bits de Intel y AMD. El JDK, Maven y los paquetes de Ubuntu que se usarán se publican para ella (`amd64` en la nomenclatura de Debian).
- **Núcleos frente a CPU lógicas.** El i7-12650H es un procesador **híbrido**: 6 núcleos de rendimiento (P-cores) **con** Hyper-Threading (2 hilos cada uno) y 4 núcleos de eficiencia (E-cores) **sin** él (1 hilo cada uno). 6 × 2 + 4 × 1 = **16** CPU lógicas sobre **10** núcleos.
  - El «2 hilos por núcleo» que muestra `lscpu` es el **máximo**, no el valor de cada núcleo: con 10 núcleos y 2 hilos en todos habría 20.
  - `lscpu -e` lo confirma: en las filas de los E-cores, cada `CORE` aparece una sola vez.
  - La distribución P/E procede de la ficha técnica de Intel para ese modelo, **no** de la salida de `lscpu`.
- **VT-x** (bandera `vmx`) es la extensión de virtualización de Intel. Que `lscpu` la muestre significa que la CPU la tiene y que el *firmware* no la oculta. **No** demuestra que **KVM** funcione: hace falta el módulo `kvm_intel` cargado y el dispositivo `/dev/kvm`. Comprobación de solo lectura: `ls -l /dev/kvm` y `lsmod | grep kvm`. El programa `kvm-ok` es del paquete `cpu-checker`, que **no** se instala sin aprobación.
- **4,7 GHz** es la frecuencia **máxima** con Turbo Boost en un núcleo de rendimiento, no la frecuencia sostenida. La actual cambia con la carga (`CPU MHz` o `scaling_cur_freq`).

**Explicación al panel:** «`lscpu` me confirmó una CPU de 64 bits con 16 hilos y virtualización por hardware. Basta de sobra para un servidor SMTP de laboratorio, que es intensivo en E/S y no en cálculo. No afirmo que KVM esté disponible, porque no lo comprobé.»

### CMD-02. `lspci -nnk | grep -A 3 -Ei 'VGA|3D|Display'`

| # | Punto | Contenido |
|---|---|---|
| 1 | Programa | `lspci` (paquete `pciutils`): lista los dispositivos del bus PCI. `grep`: filtra líneas por un patrón. `\|` es una **tubería**: la salida de `lspci` es la entrada de `grep` |
| 2 | Subcomando | — |
| 3 | Opciones de `lspci` | `-nn`: añade, junto a cada nombre, los identificadores numéricos `[clase]` y `[fabricante:dispositivo]` (por ejemplo `[10de:....]` = NVIDIA). `-k`: muestra `Kernel driver in use` (el controlador que maneja el dispositivo) y `Kernel modules` (los que podrían manejarlo) |
| 4 | Opciones de `grep` | `-E`: expresión regular extendida (permite `\|` como «o»). `-i`: no distingue mayúsculas. `-A 3`: imprime además las 3 líneas **siguientes** a cada coincidencia, que es donde `-k` pone los controladores |
| 5 | Argumentos | `'VGA\|3D\|Display'`: las tres clases PCI de una GPU (*VGA compatible controller*, *3D controller* y *Display controller*). Las comillas simples impiden que el *shell* interprete `\|` |
| 6 | Permisos | Usuario normal (algunos detalles extra requieren `sudo`, no aquí) |
| 7 | Entradas | `/sys/bus/pci` y la base de identificadores `pci.ids` |
| 8 | Salidas | Por GPU: la línea del dispositivo y hasta 3 líneas: `Subsystem`, `Kernel driver in use` y `Kernel modules` |
| 9–10 | Archivos y procesos | Ninguno |
| 11 | Motivo | Saber qué GPU hay y qué controlador del núcleo la gestiona |
| 12 | Efectos esperados | Las dos GPU de un portátil híbrido |
| 13 | Efectos observados | Intel UHD Graphics con `i915`; NVIDIA GeForce RTX 3050 Ti Mobile con un controlador NVIDIA cargado |
| 14 | Riesgos | Ninguno |
| 15 | Cómo verificar | `lsmod \| grep -E 'nvidia\|i915'` |
| 16 | Cómo revertir | No aplica |
| 17 | Explicación al panel | «La laptop es híbrida: la GPU integrada (`i915`, el controlador libre de Intel) y la dedicada NVIDIA con su controlador propietario. Para el SMTP la GPU es irrelevante; solo importaría para una IA local.» |

**Concepto: controlador del núcleo.** Es el módulo del núcleo Linux que habla con el *hardware*. `Kernel driver in use: nvidia` significa que el módulo propietario de NVIDIA está cargado y asociado a la GPU, en lugar del libre `nouveau`.

### CMD-03. `nvidia-smi`

| # | Punto | Contenido |
|---|---|---|
| 1 | Programa | *NVIDIA System Management Interface*: se instala con los utilitarios del controlador propietario y consulta la GPU por la biblioteca NVML |
| 2–5 | Subcomando, opciones y argumentos | Ninguno (vista resumida) |
| 6 | Permisos | Usuario normal |
| 7 | Entradas | El controlador cargado |
| 8 | Salidas | Una cabecera con `NVIDIA-SMI`, `Driver Version` y `CUDA Version`. Una tabla por GPU: nombre, `Fan`, `Temp`, `Perf` (estado P0–P12), `Pwr:Usage/Cap`, `Memory-Usage`, `GPU-Util`. Después, los procesos que la usan |
| 9–10 | Archivos y procesos | Ninguno |
| 11 | Motivo | Confirmar que el controlador propietario funciona |
| 12 | Efectos esperados | La tabla sin errores (si el controlador fallara: «NVIDIA-SMI has failed because it couldn't communicate with the NVIDIA driver») |
| 13 | Efectos observados | Controlador 595.99.02; «CUDA Version: 13.2»; 4096 MiB de VRAM; 37 °C; comunicación correcta; potencia «749W/60W» (incoherente) |
| 14 | Riesgos | Ninguno |
| 15 | Cómo verificar | `nvidia-smi --query-gpu=name,driver_version,memory.total,temperature.gpu,power.draw,power.limit --format=csv`. Para CUDA Toolkit: `nvcc --version` (si no existe, no está instalado) |
| 16 | Cómo revertir | No aplica |
| 17 | Explicación al panel | Ver abajo |

**Precisiones que no deben confundirse:**
- **«CUDA Version: 13.2»** es la versión **máxima** de CUDA que admite este controlador, **no** un CUDA Toolkit instalado. El *toolkit* (compilador `nvcc` y bibliotecas) se instala aparte y no consta.
- **VRAM de 4096 MiB** (4 GiB): memoria propia de la GPU, separada de los 16 GB de RAM.
- **Potencia.** Un consumo de 749 W con un tope de 60 W es físicamente imposible: es una lectura errónea del sensor, del formato o de la transcripción. **No** se presenta como un consumo real. Para aclararlo, se puede repetir la consulta CSV de la fila 15 y pegar la salida literal.
- **Cómo se instaló el controlador:** NO REGISTRADO. La bitácora (OP-000) lo daba como una decisión pendiente.

**Explicación al panel:** «`nvidia-smi` prueba que el controlador propietario se comunica con la GPU. No prueba que tenga CUDA para desarrollar, y no uso la lectura de potencia porque es incoherente.»

### CMD-04. `timedatectl`

| # | Punto | Contenido |
|---|---|---|
| 1 | Programa | `timedatectl` (systemd): consulta y configura la hora, la zona y la sincronización |
| 2 | Subcomando | Ninguno, que equivale a `status`, de solo lectura. **No** se usaron `set-timezone` ni `set-ntp`, que sí modifican |
| 3–5 | Opciones y argumentos | Ninguno |
| 6 | Permisos | Usuario normal para consultar |
| 7 | Entradas | `systemd-timedated` (por D-Bus) |
| 8 | Salidas | `Local time`, `Universal time`, `RTC time`, `Time zone`, `System clock synchronized`, `NTP service` y `RTC in local TZ` |
| 9–10 | Archivos y procesos | Ninguno |
| 11 | Motivo | La hora correcta es un **requisito de seguridad** (ver abajo) |
| 12 | Efectos esperados | La zona de Bolivia y el reloj sincronizado |
| 13 | Efectos observados | `America/La_Paz`, UTC−04, sincronización activa, servicio NTP activo |
| 14 | Riesgos | Ninguno |
| 15 | Cómo verificar | `timedatectl timesync-status` (servidor y desfase, si el servicio es `systemd-timesyncd`); `date -u` |
| 16 | Cómo revertir | No aplica |
| 17 | Explicación al panel | Ver abajo |

**Conceptos:**
- **NTP** (*Network Time Protocol*) ajusta el reloj del sistema contra servidores de hora.
  - `System clock synchronized: yes` indica que la última sincronización fue correcta.
  - `NTP service: active` indica que el servicio que la mantiene está en marcha.
  - En Ubuntu 24.04 ese servicio suele ser `systemd-timesyncd`; POR VERIFICAR con `systemctl status systemd-timesyncd`.
- **UTC−04 sin horario de verano:** Bolivia no lo aplica, así que la diferencia con UTC es constante.
- **Por qué importa en IncideSec:**
  1. **TOTP** usa pasos de 30 s y una tolerancia de ±1 paso (`Totp.VENTANA`, `MODULOS/01_SEGURIDAD/ARCHIVOS/13_...` §2): un reloj desviado más de unos 30 s haría fallar los códigos.
  2. **TLS** rechaza los certificados «aún no válidos» o «vencidos» según la hora.
  3. Las cabeceras `Received` y `Date` del SMTP y las marcas de los registros deben ser coherentes para la trazabilidad.

**Explicación al panel:** «El reloj está sincronizado por NTP y en la zona de Bolivia. Es imprescindible para TOTP, TLS y la trazabilidad temporal de los registros.»

### CMD-05. `ip -br addr`

| # | Punto | Contenido |
|---|---|---|
| 1 | Programa | `ip` (paquete `iproute2`): la herramienta estándar de red en Linux, que sustituye a `ifconfig` |
| 2 | Subcomando | `addr` (abreviatura de `address`): las direcciones de cada interfaz. Sin más palabras equivale a `addr show`, de solo lectura |
| 3 | Opciones | `-br` (`-brief`): una línea por interfaz, con el nombre, el estado y las direcciones |
| 4–5 | Banderas y argumentos | — |
| 6 | Permisos | Usuario normal |
| 7 | Entradas | El núcleo (*netlink*) |
| 8 | Salidas | Tres columnas: interfaz, estado operativo (`UP`, `DOWN` o `UNKNOWN`) y las direcciones con su prefijo |
| 9–10 | Archivos y procesos | Ninguno |
| 11 | Motivo | Saber por dónde está conectado el equipo y con qué dirección |
| 12 | Efectos esperados | `lo` más al menos una interfaz `UP` |
| 13 | Efectos observados | `lo` activo; `eno1` `DOWN`; `wlp4s0` `UP` con `192.168.18.6/24` y direcciones IPv6 (no se reproducen) |
| 14 | Riesgos | La salida contiene identificadores de red: **no** publicar las IPv6 globales ni las MAC |
| 15 | Cómo verificar | `ip route` (puerta de enlace); `ping -c 3 1.1.1.1` y `resolvectl query ubuntu.com` (Internet y DNS) |
| 16 | Cómo revertir | No aplica |
| 17 | Explicación al panel | Ver abajo |

**Conceptos:**
- **Loopback (`lo`, `127.0.0.1/8` y `::1/128`):** la interfaz interna; el tráfico no sale del equipo. Es donde escuchará el servidor SMTP de laboratorio (`127.0.0.1:2525`, DP-SMTP-06).
  - En `ip -br`, `lo` suele mostrarse como `UNKNOWN`, aunque funcione: el núcleo no detecta «portadora» en una interfaz virtual.
- **Nombres predecibles:** `eno1` = Ethernet (`en`), integrada en la placa (`o`), índice 1. `wlp4s0` = inalámbrica (`wl`) en el bus PCI 4 (`p4`), ranura 0 (`s0`).
- **`DOWN` en `eno1`:** no hay cable conectado, o la interfaz está desactivada. No es un error.
- **IPv4 `192.168.18.6/24`:**
  - una dirección **privada** (rango RFC 1918 `192.168.0.0/16`), no accesible desde Internet sin NAT;
  - `/24` = máscara `255.255.255.0`: la red es `192.168.18.0` y caben 254 equipos;
  - probablemente la asigna el router por DHCP, así que puede cambiar (POR VERIFICAR con `ip -br addr` en otro momento o con `nmcli`).
- **IPv6:** normalmente una dirección de enlace local `fe80::/10` y quizá global o temporal. No se reproducen por privacidad.
- **`UP` no es Internet:** solo dice que la interfaz está activa y asociada; la conectividad se prueba aparte (fila 15).

**Explicación al panel:** «La laptop está en una red privada doméstica por Wi-Fi. Por eso el servidor de correo de laboratorio no recibirá correo de Internet. El nivel N2, una demostración reproducible en *loopback* o en la LAN, es el objetivo realista.»

### CMD-06. `ss -ltn`

| # | Punto | Contenido |
|---|---|---|
| 1 | Programa | `ss` (*socket statistics*, paquete `iproute2`): sustituye a `netstat` |
| 2 | Subcomando | — |
| 3 | Opciones | `-l`: solo los *sockets* en **escucha**. `-t`: solo TCP. `-n`: números, sin traducir los puertos a nombres (`25` en lugar de `smtp`) ni las IP a nombres |
| 4–5 | Banderas y argumentos | — |
| 6 | Permisos | Usuario normal. Para ver **qué proceso** escucha, `-p`, y `sudo` para los procesos de otros usuarios |
| 7 | Entradas | El núcleo |
| 8 | Salidas | `State` (`LISTEN`), `Recv-Q` y `Send-Q` (en escucha: conexiones pendientes de aceptar y cola máxima), `Local Address:Port` y `Peer Address:Port` |
| 9–10 | Archivos y procesos | Ninguno |
| 11 | Motivo | Comprobar que no hay nada en el 25 ni el 2525 (para no chocar con el futuro servidor) y que nada está expuesto a la red |
| 12 | Efectos esperados | Solo servicios locales del escritorio |
| 13 | Efectos observados | El 53 en *loopback*, el 631 en *loopback*, sin el 25 ni el 2525 |
| 14 | Riesgos | Ninguno |
| 15 | Cómo verificar | `sudo ss -ltnp` (el proceso); `ss -lun` (UDP); `sudo ufw status verbose` |
| 16 | Cómo revertir | No aplica |
| 17 | Explicación al panel | Ver abajo |

**Interpretación:**
- **El 53 en *loopback*:** en Ubuntu, típicamente `127.0.0.53:53` (y a veces `127.0.0.54:53`), el resolvedor local de `systemd-resolved`. Las aplicaciones le preguntan y él consulta a los DNS de la red.
- **El 631 en *loopback*:** IPP, el protocolo de impresión de **CUPS** (`cupsd`), habitual en Ubuntu Desktop.
- **«Probablemente»:** sin `-p`, el proceso es una **deducción** por el puerto y la dirección habituales; se confirma con `sudo ss -ltnp`.
- **Ni el 25 ni el 2525:** ningún MTA instalado (coherente con «sin Postfix» en el entorno B) y el puerto del laboratorio está libre.
- **Esto no es una auditoría de seguridad:** no cubre UDP, ni las reglas del cortafuegos, ni los servicios que se activan por *socket* bajo demanda (`systemctl list-sockets`).

**Explicación al panel:** «Antes de instalar nada comprobé que solo hay servicios del sistema escuchando en *loopback* y ninguno de correo. Partir de un estado conocido permite atribuir cualquier puerto nuevo a lo que yo instale.»

### CMD-07. `apt-cache policy openjdk-21-jdk maven`

| # | Punto | Contenido |
|---|---|---|
| 1 | Programa | `apt-cache` (APT): consulta la **caché** local de los índices de paquetes. No descarga ni instala |
| 2 | Subcomando | `policy`: para cada paquete, la versión instalada, la **candidata** y la tabla de versiones con su origen y su prioridad |
| 3–4 | Opciones y banderas | — |
| 5 | Argumentos | `openjdk-21-jdk` (el JDK completo: compilador `javac` y `jar`, no solo el JRE) y `maven` (la herramienta de construcción) |
| 6 | Permisos | Usuario normal |
| 7 | Entradas | `/var/lib/apt/lists/`, los índices que dejó el último `apt update` |
| 8 | Salidas | `Installed:`, `Candidate:` y `Version table:`, con las líneas `500 http://... noble-updates/main amd64 Packages` |
| 9–10 | Archivos y procesos | Ninguno |
| 11 | Motivo | Saber **qué** versión se instalaría, antes de decidir (DP-SMTP-01 y la elección de Maven) |
| 12 | Efectos esperados | Que ambos estén disponibles |
| 13 | Efectos observados | `openjdk-21-jdk`: `Installed: (none)`, `Candidate: 21.0.13.1+2-1~24.04.1`. `maven`: `Installed: (none)`, `Candidate: 3.8.7-2` |
| 14 | Riesgos | Ninguno. Si los índices son viejos, la candidata puede estar desactualizada (`sudo apt update` refresca los índices y **sí** escribe en `/var/lib/apt/lists`) |
| 15 | Cómo verificar | `apt-cache madison openjdk-21-jdk maven` (todas las versiones y su origen); `apt-cache show maven \| grep -E '^(Version\|Section)'` |
| 16 | Cómo revertir | No aplica |
| 17 | Explicación al panel | Ver abajo |

**Conceptos:**
- **Repositorios APT:** servidores con los paquetes firmados por Ubuntu. En 24.04 (*noble*) están `noble` (lanzamiento), `noble-updates` y `noble-security`, y los componentes `main` (los mantiene Canonical) y `universe` (la comunidad).
  - El componente de cada paquete sale en la tabla de versiones; **no** se aportó, así que queda POR VERIFICAR (`maven` suele estar en `universe`).
- **Versión candidata:** la que instalaría `apt install` según las prioridades (500 por defecto).
- **Anatomía de `21.0.13.1+2-1~24.04.1`:**
  - `21.0.13.1+2`: la versión del proyecto OpenJDK y su compilación;
  - `-1`: la revisión del empaquetado de Debian;
  - `~24.04.1`: la adaptación a Ubuntu 24.04. La `~` ordena **antes** que la versión sin sufijo.
- **El sufijo `~24.04`** es el indicio de que el sistema usa los repositorios de Ubuntu 24.04 (OP-001).
- **Maven 3.8.7 frente al proyecto:**
  - el backend usa en Windows Maven 3.9.14 (ruta del `PATH`) y declara un *wrapper* `backend/mvnw` que descarga Maven **3.10.0** (`.mvn/wrapper/maven-wrapper.properties`);
  - si Maven 3.8.7 basta para Spring Boot 4.1.2 queda POR VERIFICAR (la versión mínima de Maven que exige el `spring-boot-maven-plugin` de esa versión);
  - para el futuro proyecto `smtp/`, la elección entre el Maven del sistema y el *wrapper* sigue siendo una **decisión pendiente** (`18_SERVIDOR_SMTP_PROPIO/07_...`).

**Explicación al panel:** «Antes de instalar, consulté qué versión exacta entregaría el repositorio oficial. Así la decisión se toma sobre datos y queda registrada. No instalé nada: la instalación la hago yo, con aprobación, y la registro con su salida.»

---

## Comandos previstos que se documentarán cuando se usen

| Comando | Para qué | Riesgo principal |
|---|---|---|
| `sha256sum ubuntu-24.04*.iso` | Verificar la imagen descargada | Ninguno |
| `sudo apt update` / `sudo apt upgrade` | Actualizar los índices y los paquetes | Cambios de versión; leer la lista antes de confirmar |
| `lsblk`, `free -h` | Verificar el disco y la RAM (`lscpu` y `lspci`: CMD-01 y CMD-02) | Ninguno |
| `sudo ss -ltnp`, `ip route` | El proceso de cada puerto y la puerta de enlace (`ip -br addr` y `ss -ltn`: CMD-05 y CMD-06) | Ninguno (`-p` requiere `sudo` para ver procesos ajenos) |
| `sudo ufw status verbose` / `sudo ufw enable` | Cortafuegos | `enable` puede cortar una sesión remota |
| `journalctl -u <unidad>` | Registros de un servicio | Datos sensibles en la salida |
| `systemctl daemon-reload` / `enable --now` | Instalar y arrancar una unidad | Arranque automático de algo no probado |
