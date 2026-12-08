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

---

## Explicación línea por línea (S98, para estudiar)

> Estado: la modalidad **directa** es la predeterminada de `Conectar.bat` (la corrección de R18080 y la sesión que no se cerraba a los 120 s se explican en `tuneles.ps1`). Esta documentación describe el código; **no** sustituye la prueba física de una sesión nueva de más de 5 minutos, que sigue pendiente.

### Qué es cada reenvío (el comando completo)
```
ssh -v -E <log> -N -T -o ExitOnForwardFailure=yes -o StrictHostKeyChecking=yes -o ServerAliveInterval=30 -o ServerAliveCountMax=3
    -L 127.0.0.1:9200:127.0.0.1:9200  -L 127.0.0.1:55000:127.0.0.1:55000  -L 127.0.0.1:2530:127.0.0.1:2530  -L 127.0.0.1:1143:127.0.0.1:1143
    -R 127.0.0.1:18080:127.0.0.1:18090   usuario@host
```
| Opción | Efecto | Por qué importa |
|---|---|---|
| `-v -E <log>` | modo detallado, a un archivo (sin contraseñas) | diagnóstico si el túnel cae |
| `-N` | no ejecuta comando remoto | es solo un túnel |
| `-T` | sin terminal | no es una sesión interactiva |
| `ExitOnForwardFailure=yes` | si un puerto no se puede enlazar, ssh termina y lo dice | evita un túnel «a medias» silencioso |
| `StrictHostKeyChecking=yes` | rechaza un host desconocido | evita conectarse a un impostor |
| `ServerAliveInterval=30` / `CountMax=3` | cada 30 s pregunta si el servidor vive; 3 sin respuesta = muerta (~90 s) | detecta caídas de red |
| `-L A:127.0.0.1:A` | **Windows abre el puerto A y lo lleva a Ubuntu** | backend → Wazuh (9200, 55000); Thunderbird → SMTP (2530) e IMAP (1143) |
| `-R 127.0.0.1:18080:127.0.0.1:18090` | **Ubuntu abre 18080 y lo lleva al backend de Windows (18090)** | el SMTP Java entrega al backend |
Todos enlazan a `127.0.0.1`: ningún puerto queda expuesto a la red.

### `Conectar.bat` (25 líneas)
- **3–8**: contrato: modalidad directa por defecto; `administrada` usa `tuneles.ps1 Iniciar`; `nopause` no espera tecla. Si ya hay un túnel con esos puertos **no abre otro**. Códigos: 0 sano o esperando contraseña · 1 falta algo/puertos ocupados · 2 falta `ubuntu.cmd`.
- **10–14**: `MODO=directa`, `PAUSA=1` por defecto; el bucle `for %%A in (%*)` lee los argumentos (`administrada`, `nopause`).
- **15**: entra a la raíz (error 1 si no existe).
- **16**: `INCIDESEC_TUNEL_CORREO=1` si no está definida: activa los reenvíos de correo (2530 y 1143).
- **17–21**: elige `tuneles.ps1 Iniciar` o `Conectar-Directo.ps1 -Ventana`.
- **22–25**: guarda el código, `popd`, `pause` si corresponde, y sale con el código del PS1.

### `Conectar-Directo.bat` (7 líneas)
Pasa todos sus argumentos (`%*`) a `Conectar-Directo.ps1` y devuelve su código. **Sin** `-Ventana`: el túnel corre **en esta misma ventana** (queda ocupada; `Ctrl+C` o cerrarla lo termina).

### `Conectar-Directo.ps1` (68 líneas)
- **1–15**: ayuda del script (`Get-Help`): comando exacto, seguridad y códigos. Nota histórica: el defecto anterior era un patrón de log, **no** un permiso: ser administrador no es requisito y no soluciona nada.
- **16–18**: `-Ventana` (abre otra ventana) y `-EsperaS` (180 s máx. de espera). `$ErrorActionPreference='Stop'`: cualquier error no controlado aborta.
- **20–23**: `$Dir`/`$Cfg` (`%LOCALAPPDATA%\IncideSec\ubuntu.cmd`), lista `-L` (9200, 55000, 2530, 1143) y `-R` (18080).
- **26–34**: host y usuario: de variables de entorno o, si faltan, leídos con regex del `ubuntu.cmd` (`set INCIDESEC_UBUNTU_HOST=…`) — **no se duplican** (misma fuente que `tuneles.ps1`). Si faltan o es la plantilla → error 2. Línea 34: valida con lista blanca de caracteres (`[A-Za-z0-9._-]`) antes de pasarlos a `ssh.exe` (evita inyección de argumentos).
- **36**: `Get-Escuchando` devuelve cuáles de los cuatro puertos ya escuchan (lectura de sockets).
- **39–44**: si ya hay túnel: si **los cuatro** puertos están en manos de procesos `ssh` → «ya hay túnel», sale 0 sin tocar nada; si están ocupados por otro programa o incompletos → error 1, **no mata ningún proceso ajeno** (el PID del túnel manual del propietario nunca se cierra).
- **46–54** (`-Ventana`): `Start-Process powershell -NoExit -File <este script>` abre la ventana dedicada; el padre solo **espera** (lectura de listeners cada 2 s hasta `EsperaS`) a que escuchen los cuatro `-L`. Si escuchan: 0. Si la ventana terminó antes: error 1. Si aún espera la contraseña: aviso y 0 (no cierra la ventana).
- **56–60**: arma los argumentos de `ssh.exe` como arreglo (cada opción separada: sin concatenar cadenas) con el log `ssh-diagnostico-<fecha>.log`.
- **61–64**: avisos y `& ssh.exe @a`: ssh en **primer plano**; aquí se escribe la contraseña (no se guarda). No hay supervisor ni plazo: dura mientras ssh viva.
- **65–68**: muestra el código; causas típicas (contraseña, Ubuntu inaccesible, 18080 aún ocupado en Ubuntu por una sesión anterior que sshd no liberó: esperar ~1 min) y sale 0 si ssh terminó bien, si no 1.

### `Estado.bat` (11 líneas, solo lectura)
`tuneles.ps1 Estado`: sesión, reenvíos y **salud real** (saludo TLS en 9200/55000, `220` en 2530, `* OK` en 1143). Un socket abierto **no basta**. Código 0 = todo sano.

### `Desconectar.bat` (12 líneas)
`tuneles.ps1 Detener`: cierra **solo** la sesión administrada propia (PID y hora de creación en `%LOCALAPPDATA%\IncideSec\tunel-local.json`). Un ssh ajeno (el manual del propietario) o la consola de `control-ubuntu` **nunca** se cierra. Efecto: Thunderbird pierde 1143/2530, Ubuntu pierde el backend (18080), el backend pierde Wazuh. Una sesión **directa** se cierra con `Ctrl+C` en su ventana.

### `Reconectar.bat` (12 líneas)
`Detener` y luego `Iniciar` (administrada): recuperación tras reinicio de red/Ubuntu; una sola contraseña.

### `Consolidar.bat` (24 líneas)
Excepcional. `setlocal enabledelayedexpansion` permite leer variables que cambian dentro de un bucle con `!VAR!` (con `%VAR%` se expandirían una sola vez, antes del bucle). **8–12**: sin argumentos solo muestra el estado y sale 1. **13–19**: acumula los PID recibidos en `PIDS` (etiqueta `:pids`, `shift` descarta el primero y `goto` repite hasta vaciar). **20**: `tuneles.ps1 Iniciar -Consolidar -ConfirmoPid <PIDs>`: solo cierra los PID que usted indica **y** que son inequívocamente de IncideSec (reenvíos y destino conocidos).

### Transición del túnel manual al lanzador directo (sin cerrar nada sin su coordinación)
1. `Estado.bat` (solo lectura): anote el PID del `ssh` manual y su propietario.
2. Cuando decida, **usted** cierra su ssh manual (`Ctrl+C` en su consola). Hay un corte de segundos: Wazuh y el reenvío del correo se interrumpen y se recuperan.
3. `Conectar.bat` (directa): una contraseña en la ventana nueva; `Estado.bat` debe dar 0 y la ventana debe seguir viva **más de 5 minutos**.
4. Rollback: cerrar la ventana directa y volver a abrir el comando manual de antes (el comando exacto está arriba).
