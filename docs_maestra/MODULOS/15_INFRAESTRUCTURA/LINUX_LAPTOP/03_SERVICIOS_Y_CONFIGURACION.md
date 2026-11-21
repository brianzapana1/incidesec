# 15 / LINUX_LAPTOP — Servicios y configuración

> **Ubuntu instalado según el estudiante (2026-11-20); ningún servicio instalado por el proyecto.** Los servicios del sistema observados en OP-002 se listan en §1. En esta laptop **no** se instalarán Postfix ni Rspamd. Tampoco se presupone ningún servicio del entorno A, como `incidesec-ingesta-*`, `rspamd` o `postfix`.

## 1. Servicios en ejecución

| Servicio | Unidad | Estado | Evidencia |
|---|---|---|---|
| Resolvedor DNS local (probable) | `systemd-resolved.service` (probable) | Escucha TCP 53 en *loopback* | OP-002, CMD-06. El proceso **no** se confirmó (falta `sudo ss -ltnp`) |
| Impresión CUPS (probable) | `cups.service` (probable) | Escucha TCP 631 en *loopback* | OP-002, CMD-06. Ídem |
| Sincronización de hora | `systemd-timesyncd.service` (POR VERIFICAR) | NTP activo, reloj sincronizado | OP-002, CMD-04 |
| Controlador NVIDIA | Módulo `nvidia` del núcleo (no es un servicio) | Cargado, controlador 595.99.02 | OP-002, CMD-02 y CMD-03. Instalación: NO REGISTRADA |
| Servicios del proyecto (SMTP propio, backend, IA) | — | **Ninguno** | Ni el 25 ni el 2525 en escucha (CMD-06) |

Cuando exista uno, cada fila enlaza:
- su unidad (contenido completo, sin secretos);
- su `systemctl status`;
- la entrada de la bitácora que lo instaló.

## 2. Configuración relevante

| Archivo | Propósito | Contenido (sin secretos) | Entrada de bitácora |
|---|---|---|---|
| — | — | — | — |

## 3. Propuestas de software (pendientes de aprobación)

**No se instala nada automáticamente.** Cada propuesta se presenta con esta ficha y solo tras la aprobación del estudiante se prepara el procedimiento de instalación (en `01`).

### Plantilla de propuesta

| Campo | Contenido |
|---|---|
| Software y versión | |
| Función | |
| Necesidad (qué requisito de 18/01 cubre) | |
| Alternativas | |
| Ventajas | |
| Desventajas | |
| Costos | |
| Riesgos (seguridad, mantenimiento, conflictos) | |
| Compatibilidad con Ubuntu 24.04 e IncideSec | |
| **Decisión requerida** | APROBADA / RECHAZADA / PENDIENTE, con fecha |

### Propuestas identificadas (todas PENDIENTES)

| Software | Para qué | Comentario |
|---|---|---|
| JDK 21 (OpenJDK) | Si DP-SMTP-01 = Java; o para ejecutar el backend en Linux | El backend ya usa Java 21 en Windows. **Candidato verificado (OP-002):** `openjdk-21-jdk 21.0.13.1+2-1~24.04.1`, no instalado |
| Python 3.12 (incluido en Ubuntu 24.04, **POR VERIFICAR** la versión exacta) | Si DP-SMTP-01 = Python | Sin instalación adicional si ya viene |
| Dovecot | Buzones (DP-SMTP-04 opción A) | **Sin decidir** |
| Bibliotecas SPF, DKIM y DNS | Análisis (18/02 §2) | Por lenguaje; verificar la licencia y el mantenimiento |
| Cliente de pruebas SMTP externo | Pruebas | Preferir la biblioteca estándar (18/05 §2) |
| Controlador NVIDIA | Solo si se usa la GPU (IA local) | No es necesario para SMTP. **Ya presente** (595.99.02, OP-002), con un origen NO REGISTRADO |
| Maven | Construir el proyecto `smtp/` (y el backend en Linux) | **Candidato verificado (OP-002):** `maven 3.8.7-2`, no instalado. Alternativa: el *wrapper* (el backend fija Maven 3.10.0 en `.mvn/wrapper/maven-wrapper.properties`). POR VERIFICAR la versión mínima que exige Spring Boot 4.1.2 |
| PostgreSQL | Solo si el backend se ejecuta en la laptop | **No** como cola del servidor SMTP (18/02 §3) |
