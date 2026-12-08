# windows — servicios de Windows

Solo React 5173, backend 18090 y FastAPI 18091 (PostgreSQL y Ollama se comprueban, no se administran). Lógica en `backend/scripts/escenario-real.ps1`.

| Archivo | Qué hace |
|---|---|
| `Iniciar.bat [solo-windows]` | `escenario-real.ps1 Reanudar -SinSmtp`; reutiliza lo sano. `solo-windows` = todo en Windows con SMTP (`iniciar-local.bat`). Códigos: 0 · 1 sin repo · 3 fallo de arranque. |
| `Estado.bat` | Solo lectura: servicios, SMTP de Windows (debe estar PARADO), sondeo Wazuh. |
| `Detener.bat` | `escenario-real.ps1 Detener`. No cierra el túnel (`../ssh/`) ni toca Ubuntu, PostgreSQL ni Ollama. |

Todos aceptan `nopause` para encadenarse. Cambio S89: antes `Iniciar.bat` también abría el túnel; ahora eso es `../ssh/Conectar.bat`.

---

## Explicación línea por línea (S98, para estudiar)

### Conceptos de `.bat` que se repiten
| Elemento | Qué significa |
|---|---|
| `@echo off` | No imprime cada comando antes de ejecutarlo (solo su salida). |
| `setlocal` | Las variables que se definen (`RAIZ`, `ABRIR`…) viven solo en este script y mueren al terminar: no ensucian la consola del usuario. |
| `rem …` | Comentario. Aquí cada archivo declara su alcance (qué hace y qué **no** toca). |
| `%~dp0` | Carpeta donde está el `.bat` (con `\` final), no donde se abrió la consola. Permite ejecutarlo con doble clic desde cualquier lado. |
| `set "RAIZ=%~dp0..\..\.."` | Raíz del repositorio: sube tres niveles desde `escenarios\01-local\windows`. Las comillas protegen espacios (`Taller de grado II`). |
| `pushd "%RAIZ%" 2>nul \|\| (echo [ERROR 1] … & exit /b 1)` | Entra a la raíz (`pushd` recuerda la carpeta anterior). `2>nul` oculta el error del sistema; `\|\|` ejecuta lo que sigue solo si falló. `exit /b 1` termina el script con código 1 (convención: 1 = no se encontró el repositorio). |
| `popd` | Vuelve a la carpeta anterior. |
| `powershell -NoProfile -ExecutionPolicy Bypass -File x.ps1` | Ejecuta el PS1 sin cargar el perfil del usuario (más rápido y reproducible) y sin que la política de scripts lo bloquee **solo para esa invocación** (no cambia la política del equipo). |
| `if /i not "%~1"=="nopause" pause` | `%~1` es el primer argumento. Si no es `nopause` espera una tecla (para que la ventana no se cierre sola). Con `nopause` el script se encadena desde otro (`integral\`). `/i` ignora mayúsculas. |
| `exit /b N` | Termina el script (no la consola) con código `N`; `%ERRORLEVEL%` lo recibe quien lo llamó. |

### `Iniciar.bat` (22 líneas)
- **1–2**: silencio y variables locales.
- **3–7**: comentarios de contrato: inicia solo servicios de Windows; PostgreSQL y Ollama se **comprueban**, no se administran; backend 18090, FastAPI 18091 y React 5173 se reutilizan si ya viven (idempotente). No abre túneles ni toca Ubuntu. Códigos: 0 ok, 1 sin repositorio, 3 fallo de arranque.
- **8–9**: calcula la raíz y entra (error 1 si no existe).
- **10–14**: si el primer argumento es `solo-windows`, llama a `iniciar-local.bat` (modalidad con SMTP en Windows, sin túnel) y sale con su código (`popd & exit /b %ERRORLEVEL%`; el `%ERRORLEVEL%` se expande antes de `popd`, por eso conserva el código real).
- **15–16**: modalidad distribuida (la normal). El comentario recuerda la regla: **el SMTP de Windows debe estar parado**; dos consumidores de la misma fuente duplicarían la ingesta.
- **17**: `smtp-java.ps1 Estado` solo informa.
- **18**: `escenario-real.ps1 Reanudar -SinSmtp` arranca lo que falte (backend, FastAPI, Vite) sin tocar lo sano.
- **19**: `if errorlevel 1` (es decir, código ≥ 1) imprime el diagnóstico (`escenario-real.ps1 Estado` y los logs en `%LOCALAPPDATA%\IncideSec\escenario-real\`) y sale con 3.
- **20–22**: muestra el estado final y sale con 0.

### `Estado.bat` (18 líneas, solo lectura)
- **6**: si existe `%LOCALAPPDATA%\IncideSec\ubuntu.cmd` lo ejecuta con `call`: define `INCIDESEC_UBUNTU_HOST/USUARIO/REPO` (archivo local que **no va a Git**).
- **7–8**: estado de React, backend y FastAPI.
- **10–11**: estado del SMTP de Windows y de las claves (sin imprimir secretos).
- **12–16**: solo si la variable del host está definida (`if defined`), sondea Wazuh en Ubuntu a través del túnel con `wazuh-local.ps1 Sondear`. El `^(` y `^)` escapan paréntesis dentro de un bloque `if ( … )`; sin el `^` el paréntesis cerraría el bloque.

### `Detener.bat` (9 líneas)
- **7**: `escenario-real.ps1 Detener` detiene solo los procesos propios del escenario (por PID guardado). **No** cierra el túnel (eso es `ssh\Desconectar.bat`), **no** toca Ubuntu, PostgreSQL ni Ollama, y conserva base, cola y Maildir. Reanudar: `Iniciar.bat`.

### Seguridad y errores
- Ningún `.bat` guarda contraseñas ni claves; los PS1 leen secretos cifrados con DPAPI de `%LOCALAPPDATA%\IncideSec`.
- Un puerto ocupado por un proceso ajeno **no** se mata: el PS1 lo informa.
- Recuperación: `Estado.bat` → `Iniciar.bat` (idempotente) → logs en `%LOCALAPPDATA%\IncideSec\escenario-real\*.log`.
