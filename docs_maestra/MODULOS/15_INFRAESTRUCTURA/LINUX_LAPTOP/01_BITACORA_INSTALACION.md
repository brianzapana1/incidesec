# 15 / LINUX_LAPTOP — Bitácora de instalación y operaciones

> **Entradas reales desde el 2026-11-20.** OP-001 (instalación) está declarada sin evidencia; OP-002 (verificación F0) tiene resultados resumidos por el estudiante. Cada entrada sigue la plantilla íntegra. Un campo sin dato se escribe «NO REGISTRADO».

## Plantilla de entrada

```markdown
### OP-NNN. <título breve>

| Campo | Valor |
|---|---|
| Fecha y hora (zona) | |
| Objetivo | |
| Equipo | HP Victus 15-fa0xxx (laptop del entorno B) |
| Estado anterior | |
| Configuración anterior relevante | (copiar el contenido o las líneas previas al cambio; sin secretos) |
| Comandos propuestos | (lo que se planeó) |
| Comandos realmente ejecutados | (en orden, exactos) |
| Salidas reales | (texto literal, con [REDACTADO] donde haga falta) |
| Archivos modificados | (ruta + qué cambió) |
| Servicios afectados | |
| Resultado obtenido | |
| Problemas | |
| Correcciones | |
| Comprobaciones | (comando + salida) |
| Evidencias | (capturas o archivos en docs/pruebas/<fecha>/) |
| Riesgos | |
| Conclusión | (qué queda demostrado y qué no) |
| Comandos explicados | (enlace a 02_COMANDOS_EXPLICADOS.md#...) |
```

## Entradas

### OP-000. Estado inicial (registro sin ejecución)

| Campo | Valor |
|---|---|
| Fecha y hora | 2026-11-19 |
| Objetivo | Dejar constancia del punto de partida |
| Equipo | HP Victus 15-fa0xxx |
| Estado anterior | Ubuntu **no** instalado. SO actual de la laptop: NO REGISTRADO. |
| Comandos realmente ejecutados | Ninguno |
| Resultado obtenido | — |
| Conclusión | Laboratorio pendiente. No se afirma nada sobre el hardware hasta verificarlo (`00_MAPA_LABORATORIO.md` §1). |

### OP-001. Instalación de Ubuntu (declarada, sin evidencia registrada)

| Campo | Valor |
|---|---|
| Fecha y hora (zona) | NO REGISTRADO (antes del 2026-11-20) |
| Objetivo | Instalar Ubuntu Desktop en la laptop |
| Equipo | HP Victus 15-fa0xxx (laptop del entorno B) |
| Estado anterior | OP-000 |
| Comandos realmente ejecutados | NO REGISTRADO |
| Salidas reales | NO REGISTRADO: no se aportó la salida del instalador ni la de `lsb_release -a` |
| Decisiones | Arranque dual o instalación limpia, Secure Boot, verificación SHA-256 de la imagen: NO REGISTRADO |
| Resultado obtenido | El estudiante declara que Ubuntu está instalado (mensaje del 2026-11-20) |
| Comprobaciones | Indirecta: los candidatos de `apt-cache policy` (OP-002) llevan el sufijo `~24.04`, propio de los repositorios de Ubuntu 24.04 (*noble*) |
| Conclusión | **Se puede afirmar** que hay un Ubuntu con los repositorios de 24.04 en funcionamiento. **No se puede afirmar**: la edición, la versión puntual (24.04.x), cómo se particionó ni si se verificó la imagen. Para completarlo: `lsb_release -a`, `uname -r` y `lsblk -f`, pegando su salida literal |

### OP-002. Verificación F0 posterior a la instalación: hardware, hora, red, puertos y paquetes candidatos

| Campo | Valor |
|---|---|
| Fecha y hora (zona) | 2026-11-20; la hora, NO REGISTRADA. Zona del equipo: America/La_Paz (UTC−04), según `timedatectl` |
| Objetivo | Fase F0 de `../../18_SERVIDOR_SMTP_PROPIO/08_FASE_F0_Y_PRIMER_HITO.md`: conocer el equipo **sin modificarlo** antes de instalar nada |
| Equipo | HP Victus 15-fa0xxx |
| Estado anterior | OP-001 (Ubuntu instalado, según el estudiante) |
| Configuración anterior relevante | Ninguna modificada |
| Comandos propuestos | Los de `08_FASE_F0_Y_PRIMER_HITO.md` (verificación de solo lectura) |
| Comandos realmente ejecutados | 1. `lscpu`<br>2. `lspci -nnk \| grep -A 3 -Ei 'VGA\|3D\|Display'`<br>3. `nvidia-smi`<br>4. `timedatectl`<br>5. `ip -br addr`<br>6. `ss -ltn`<br>7. `apt-cache policy openjdk-21-jdk maven` |
| Salidas reales | **Resumidas por el estudiante; no se aportó el texto literal.** Ver la tabla «Resultados» que sigue. Se omiten a propósito las direcciones IPv6 completas, las direcciones MAC, el Machine ID y el Boot ID |
| Archivos modificados | Ninguno: los siete comandos son de solo lectura |
| Servicios afectados | Ninguno |
| Resultado obtenido | Ver «Resultados» |
| Problemas | La lectura de potencia de `nvidia-smi` («749W/60W») es incoherente: un consumo mayor que el tope no es físico. **No** se presenta como un consumo real (ver `02_COMANDOS_EXPLICADOS.md` CMD-03) |
| Correcciones | Ninguna |
| Comprobaciones | Las propias de los comandos; sin una segunda verificación |
| Evidencias | Solo el mensaje del estudiante del 2026-11-20. **No** hay capturas ni archivos en `docs/pruebas/2026-11-20/`. Recomendado: guardar allí la salida literal (`comando > archivo.txt`), revisada para quitar los identificadores |
| Riesgos | Ninguno de ejecución. Riesgo documental: sin la salida literal, un dato resumido no se puede reexaminar |
| Conclusión | Ver abajo |
| Comandos explicados | `02_COMANDOS_EXPLICADOS.md`, CMD-01 a CMD-07 |

**Resultados (declarados por el estudiante):**

| # | Comando | Resultado | Interpretación correcta | Lo que **no** demuestra |
|---|---|---|---|---|
| 1 | `lscpu` | Intel Core i7-12650H, x86_64, 10 núcleos, 16 CPU lógicas, «2 hilos por núcleo», VT-x y un máximo de 4,7 GHz | Procesador híbrido de 64 bits con extensiones de virtualización | Que KVM esté disponible (requiere VT-x activado en la BIOS **y** el módulo `kvm_intel` cargado) |
| 2 | `lspci -nnk \| grep ...` | Intel UHD Graphics con el controlador `i915`; NVIDIA RTX 3050 Ti Mobile con un controlador NVIDIA del núcleo cargado | Dos GPU (híbrido Optimus) y el controlador en uso para cada una | El rendimiento, o qué GPU usa el escritorio |
| 3 | `nvidia-smi` | Controlador 595.99.02, «CUDA Version: 13.2», 4096 MiB de VRAM, 37 °C, comunicación correcta | El controlador propietario responde y conoce la GPU | Que el **CUDA Toolkit** esté instalado (13.2 es la versión máxima que **admite** el controlador); el consumo real (lectura incoherente) |
| 4 | `timedatectl` | Zona America/La_Paz, UTC−04, reloj sincronizado y servicio NTP activo | Hora local correcta y sincronizada | La precisión del NTP (`timedatectl timesync-status`) |
| 5 | `ip -br addr` | `lo` activo; `eno1` DOWN; `wlp4s0` UP con 192.168.18.6/24 y direcciones IPv6 | Conectado por Wi-Fi a una red privada; Ethernet sin cable | Que haya Internet (`ping`, DNS); que la IP sea fija (normalmente es de DHCP) |
| 6 | `ss -ltn` | TCP en escucha: puerto 53 en *loopback* y 631 en *loopback*; **ni el 25 ni el 2525** | Solo servicios locales del sistema (probablemente el resolvedor de `systemd-resolved` y CUPS); nada expuesto a la red en TCP | Qué proceso escucha (falta `-p`); UDP (falta `-u`); el estado del cortafuegos (`ufw`) |
| 7 | `apt-cache policy openjdk-21-jdk maven` | `openjdk-21-jdk`: no instalado, candidato `21.0.13.1+2-1~24.04.1`. `maven`: no instalado, candidato `3.8.7-2` | Los dos se pueden instalar desde los repositorios oficiales, con esas versiones | Que funcionen con el proyecto (Maven 3.8.7 frente a 3.9.14 en Windows: ver CMD-07) |

**Conclusión de OP-002:**
- **Queda demostrado** (con la salvedad de que la salida es un resumen): hardware compatible (x86_64, VT-x), controlador NVIDIA operativo, hora sincronizada en la zona correcta, conexión Wi-Fi a una LAN privada, ningún puerto SMTP en escucha, y JDK 21 y Maven disponibles para instalar.
- **Queda pendiente:**
  - KVM;
  - la versión exacta de Ubuntu;
  - la RAM y el disco (`free -h`, `lsblk`);
  - el cortafuegos (`sudo ufw status verbose`);
  - los procesos de los puertos (`sudo ss -ltnp`);
  - la conectividad a Internet;
  - la presencia de `openssl` y `nc`.
- **Siguiente paso (decisión del estudiante):** aprobar DP-SMTP-01 (Java 21) y, si se aprueba, instalar **personalmente** `openjdk-21-jdk` y `maven` (o decidir el *wrapper* de Maven), registrándolo como OP-003 con su salida literal.

### OP-003. Instalación de OpenJDK 21 y Maven, y datos del equipo (declarados por el estudiante, sin salidas)

| Campo | Valor |
|---|---|
| Fecha y hora (zona) | NO REGISTRADO (antes del 2026-11-20, según el mensaje del estudiante del 2026-11-20) |
| Objetivo | Disponer del JDK 21 y de Maven para compilar `smtp/` (F1) |
| Estado anterior | OP-002 (`openjdk-21-jdk` y `maven` no instalados; candidatos `21.0.13.1+2-1~24.04.1` y `3.8.7-2`) |
| Comandos realmente ejecutados | NO REGISTRADO. Previsiblemente `sudo apt install openjdk-21-jdk maven`, **sin confirmar** |
| Salidas reales | **Pendientes**: `java -version`, `javac -version` y `mvn -version` |
| Datos declarados del equipo | Ubuntu Desktop **24.04.5 LTS**; 16 GB de RAM; SSD NVMe cifrado con **LUKS2 sobre LVM**. Ninguno tiene salida aportada (`lsb_release -a`, `free -h` y `lsblk -f`) |
| Instalado desde Claude Code | **Nada.** Claude Code se ejecuta en el repositorio de Windows y no tiene acceso a la laptop |
| Conclusión | **No se puede afirmar** qué versiones están instaladas. F1 se compiló y probó **solo en Windows** (JDK 21.0.9 de Oracle y Maven 3.9.14). La validación en Ubuntu será OP-004, con el procedimiento de `../../18_SERVIDOR_SMTP_PROPIO/10_IMPLEMENTACION_F1.md` §7 |

### Operaciones previstas (no ejecutadas)

En este orden, y sujetas a la decisión del estudiante:
1. Respaldo de los datos de la laptop antes de particionar. **Riesgo de pérdida de datos:** decidir si es arranque dual o instalación limpia.
2. Instalación de Ubuntu Desktop 24.04 LTS: imagen oficial, verificación de su SHA-256 y del arranque seguro (Secure Boot). **Hecha según el estudiante (OP-001), sin evidencia del procedimiento.**
3. Actualización inicial (`sudo apt update` y `sudo apt upgrade`), revisada en `02`.
4. Controlador de NVIDIA: **solo** si se va a usar la GPU (por ejemplo, para Ollama). No hace falta para SMTP. **Observado instalado y en funcionamiento** (595.99.02, OP-002); cómo se instaló: NO REGISTRADO.
5. Cortafuegos (`ufw`), cerrado por defecto; el puerto de laboratorio SMTP **solo** en loopback.
6. Verificación del hardware (comandos de `00` §1). **Parcial en OP-002**: CPU y GPU; faltan RAM, disco y modelo.
