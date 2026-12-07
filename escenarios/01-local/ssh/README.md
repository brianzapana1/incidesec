# ssh — sesión permanente de túneles (Windows ⇄ Ubuntu)

Una sola sesión `ssh.exe` administrada con cinco reenvíos, **solo loopback**. No inicia aplicaciones. La lógica vive en `backend/scripts/tuneles.ps1`; los `.bat` son envoltorios de 3 líneas.

| Reenvío | Sentido | Para qué |
|---|---|---|
| `-R 127.0.0.1:18080:127.0.0.1:18090` | Ubuntu → Windows | el SMTP Java de Ubuntu entrega al backend |
| `-L 127.0.0.1:9200:127.0.0.1:9200` | Windows → Ubuntu | backend lee Wazuh Indexer |
| `-L 127.0.0.1:55000:127.0.0.1:55000` | Windows → Ubuntu | backend lee Wazuh Manager API |
| `-L 127.0.0.1:2530:127.0.0.1:2530` | Windows → Ubuntu | Thunderbird envía al SMTP Java |
| `-L 127.0.0.1:1143:127.0.0.1:1143` | Windows → Ubuntu | Thunderbird lee Dovecot auxiliar |

`-L` = el puerto se abre en Windows y lleva a Ubuntu. `-R` = el puerto se abre en Ubuntu y lleva a Windows. `-N` = no ejecutar comando remoto. `-T` = sin terminal. Opciones de seguridad que usa `tuneles.ps1`: `ServerAliveInterval=30`, `ServerAliveCountMax=3` (detecta sesión muerta), `ExitOnForwardFailure=yes` (si un puerto no se puede enlazar, ssh termina y se informa), `StrictHostKeyChecking` (no acepta un host desconocido).

## Archivos
| Archivo | Qué hace | Código de salida |
|---|---|---|
| `Conectar.bat` | `tuneles.ps1 Iniciar`: abre la sesión o solo añade los reenvíos que faltan. Dos veces seguidas = no duplica. Pide la contraseña una vez en la ventana de ssh. | 0 sano · 1 falta algo · 2 falta `ubuntu.cmd` |
| `Estado.bat` | `tuneles.ps1 Estado`, solo lectura. Salud real: TLS en 9200/55000, saludo `220` en 2530, `* OK` en 1143. Un socket abierto no basta. | 0 sano · 1 falla |
| `Desconectar.bat` | `tuneles.ps1 Detener`: cierra solo la sesión **propia** (PID + hora de creación en `%LOCALAPPDATA%\IncideSec\tunel-local.json`). Nunca un ssh ajeno ni la consola de `control-ubuntu`. | 0 |
| `Reconectar.bat` | Desconectar + Conectar. Recuperación tras reinicio de red o de Ubuntu. | el de Conectar |
| `Consolidar.bat PID…` | Excepcional: sustituye sesiones ssh manuales por la administrada. Solo cierra los PID que usted confirma y que son inequívocamente de IncideSec. Sin PID solo muestra el estado. | 0 · 1 |

## Configuración
`%LOCALAPPDATA%\IncideSec\ubuntu.cmd` (no va a Git): `INCIDESEC_UBUNTU_HOST`, `INCIDESEC_UBUNTU_USUARIO`, `INCIDESEC_UBUNTU_REPO`. Los `.bat` fijan `INCIDESEC_TUNEL_CORREO=1` (activa 2530 y 1143) si no está definida. Sin contraseñas en archivos.

## Reglas que no se rompen
- Reiniciar el backend, el SMTP o Dovecot **no** cierra esta sesión: un reenvío sin servicio remoto se informa como CAÍDO, pero la sesión propia no se mata (defecto corregido en S87).
- Nunca `taskkill /im ssh.exe`. Antes de cerrar un PID: propietario, fecha de creación, línea de comandos y reenvíos (`Estado.bat` los muestra).
- Autoprueba de la lógica sin red: `powershell -File backend\scripts\tuneles.ps1 Probar`.

## Ejemplo (estado real, 2026-12-07, sin sesión abierta)
`Estado.bat` → los cinco reenvíos `CAIDO … [sin ssh identificado]`, código 1. Es lo esperado antes de `Conectar.bat`.
