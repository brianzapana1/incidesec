# 15 / LINUX_LAPTOP — Mapa del laboratorio (entorno B)

> **ESTADO (2026-11-20): UBUNTU INSTALADO, SEGÚN EL ESTUDIANTE; VERIFICACIÓN F0 PARCIAL REGISTRADA.**
> - La instalación (OP-001) **no** tiene evidencia registrada: no se aportaron ni la salida de `lsb_release -a` ni la del instalador.
> - La versión 24.04 se **infiere** de forma indirecta: los candidatos de `apt-cache policy` llevan el sufijo `~24.04` (OP-002).
> - OP-002 registra la verificación F0 de hardware, hora, red, puertos y paquetes candidatos, con los resultados **resumidos** por el estudiante (no la salida literal).
> - OP-003 (2026-11-20, **declarada**): el estudiante indica Ubuntu 24.04.5 LTS, 16 GB de RAM, NVMe con LUKS2 y LVM, y OpenJDK 21 y Maven instalados. Las versiones están **pendientes** de `java -version`, `javac -version` y `mvn -version`.
> - **No** se instaló Java, Maven ni ningún servicio desde Claude Code.
> - El receptor F1 (`smtp/`) está probado **solo en Windows**. Su validación aquí será OP-004.

## 1. Equipo

| Elemento | Valor | Verificado |
|---|---|---|
| Modelo | HP Victus 15-fa0xxx | No (`sudo dmidecode -s system-product-name`) |
| CPU | Intel Core i7-12650H (12.ª generación), x86_64, 10 núcleos y 16 CPU lógicas, VT-x, máximo 4,7 GHz | **Sí**, con `lscpu` (OP-002) |
| RAM | 16 GB | Declarado (OP-003); sin salida de `free -h` |
| GPU | Intel UHD Graphics (controlador `i915`) y NVIDIA GeForce RTX 3050 Ti Mobile con 4096 MiB y el controlador 595.99.02 | **Sí**, con `lspci -nnk` y `nvidia-smi` (OP-002) |
| Disco | SSD KIOXIA 512 GB; NVMe cifrado con LUKS2 sobre LVM | Cifrado declarado (OP-003); sin salida de `lsblk -f` |
| SO | Ubuntu Desktop 24.04 LTS (24.04.5, declarado en OP-003) | **Instalado según el estudiante.** La versión exacta, sin verificar (`lsb_release -a`); indicio indirecto: el sufijo `~24.04` en `apt-cache policy` |
| Virtualización KVM | — | **No verificada** (`ls -l /dev/kvm` y `lsmod \| grep kvm`, de solo lectura) |

## 2. Propósito

- Laboratorio del **servidor de correo propio** (`../../18_SERVIDOR_SMTP_PROPIO/`), sin Postfix ni Rspamd.
- Posible ejecución local del backend y de la IA. **Por decidir**: hoy corren en Windows (`docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`).

**No es** el gateway de Azure (entorno A), que sigue operativo y documentado en `../../14_GATEWAY_SMTP_LINUX/`.

## 3. Documentos

| Documento | Uso |
|---|---|
| `01_BITACORA_INSTALACION.md` | Registro cronológico de cada operación real, con la plantilla completa |
| `02_COMANDOS_EXPLICADOS.md` | Descomposición de cada comando usado (17 puntos) |
| `03_SERVICIOS_Y_CONFIGURACION.md` | Estado de servicios y configuración; propuestas de software pendientes de aprobación |
| `04_PRUEBAS_Y_EVIDENCIAS.md` | Pruebas ejecutadas en la laptop con su evidencia |
| `05_DEFENSA_TECNICA.md` | Qué se puede explicar y defender del laboratorio |

## 4. Información que Claude necesita para registrar una operación

Por cada operación realizada (con ayuda de ChatGPT u otra), el estudiante debe pegar:
1. la fecha y la hora, y el objetivo;
2. los comandos **exactos** ejecutados, en orden;
3. la **salida real** de cada uno (texto, no resumen), recortada si es larga, pero sin editar lo que queda;
4. los archivos que modificó, con su ruta;
5. los servicios afectados;
6. los problemas y cómo se corrigieron;
7. las comprobaciones finales (por ejemplo, `systemctl status`, `ss -ltnp`).

**No pegar** contraseñas, tokens, claves privadas, el contenido de `.env` ni las claves de IncideSec. Si una salida las contiene, hay que sustituirlas por `[REDACTADO]` **antes** de pegarla.

Claude registra **solo** lo aportado. Lo no aportado queda como «NO REGISTRADO», nunca como supuesto.
