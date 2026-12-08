# integral — todo el escenario 01-local con un acceso

Orquesta `windows/`, `ssh/` y `control-ubuntu/`. Cada bloque sigue siendo utilizable solo. Raíz: `Iniciar-IncideSec.bat`, `Estado-IncideSec.bat`, `Detener-IncideSec.bat` delegan aquí; `Logs-IncideSec.bat` sigue en la raíz.

| Archivo | Orden |
|---|---|
| `Iniciar-Todo.bat [ubuntu] [abrir]` | 1) `windows\Iniciar` (si falla, se detiene) · 2) `ssh\Conectar` (si falla, avisa) · opción `ubuntu`: SMTP Java + Dovecot · 3) resumen de estados · opción `abrir`: navegador y Thunderbird. |
| `Estado-Todo.bat [ubuntu]` | `windows\Estado` + `ssh\Estado` (+ `Estado-Ubuntu`). Solo lectura. |
| `Detener-Todo.bat [ubuntu]` | Confirma; `windows\Detener` + `ssh\Desconectar` (+ SMTP/Dovecot con `ubuntu`). Nunca Wazuh, PostgreSQL ni Ollama. |
| `Logs-Todo.bat [líneas] [ubuntu]` | Últimas líneas de los logs de Windows (+ log del SMTP por ssh). |

No hace `git pull`, compilación, instalación ni migración. Actualizar = `backend\scripts\escenario-actualizar.ps1`, aparte. Idempotente: repetir no crea procesos duplicados.

Estado de prueba (2026-12-07): `ssh\Estado.bat` y `windows\Estado.bat` ejecutados en solo lectura; `Conectar`, `Reconectar`, `Consolidar`, `Detener-*` e `Iniciar-Todo` **no ejecutados** (piden contraseña o cambian procesos; los prueba el propietario).

---

## Explicación línea por línea (S98, para estudiar)

### `Iniciar-Todo.bat` (36 líneas)
- **3–7**: contrato. No hace `git pull`, compilaciones, instalaciones ni migraciones (actualizar es `backend\scripts\escenario-actualizar.ps1`, aparte). Opciones: `ubuntu` (SMTP y Dovecot) y `abrir` (navegador y Thunderbird).
- **8**: `E` = carpeta `escenarios\01-local` (un nivel arriba de `integral`).
- **9–13**: recorre los argumentos con `for %%A in (%*)` y activa `ABRIR` o `UBUNTU` (`/i` ignora mayúsculas). Los argumentos pueden ir en cualquier orden.
- **14–17**: bloque 1/3: `call windows\Iniciar.bat`; guarda `RES=%ERRORLEVEL%`; si no es 0 **detiene la orquestación** y sale con ese código (sin Windows no tiene sentido abrir túneles).
- **19–22**: bloque 2/3: `call ssh\Conectar.bat nopause`. Si falla solo **avisa** (`[AVISO]`) y continúa: el resto del escenario sigue siendo útil y se puede repetir con `ssh\Conectar.bat` o `ssh\Reconectar.bat`.
- **23–27**: con `ubuntu`, `control-ubuntu\Iniciar-Ubuntu.bat nopause` (pide una contraseña más).
- **29–31**: bloque 3/3: resumen con `Estado` de Windows y de ssh.
- **32–35**: con `abrir`, `start "" "http://localhost:5173"` abre el navegador; si existe Thunderbird, lo abre (`start "" …`: el primer par de comillas es el título de ventana, obligatorio cuando la ruta lleva comillas).
- **36**: `exit /b %RES%`: el código del último bloque ejecutado (0 = todo operativo).

### `Estado-Todo.bat` (8 líneas, solo lectura)
Llama a `windows\Estado`, `ssh\Estado` y, con `ubuntu`, `control-ubuntu\Estado-Ubuntu`, siempre con `nopause` para que no se detenga entre bloques; el `pause` final solo si no se encadenó.

### `Detener-Todo.bat` (11 líneas)
- **6–7**: `choice` S/N; N → `exit /b 1`.
- **8–9**: `windows\Detener` y `ssh\Desconectar` (la sesión ssh **administrada**; no mata un túnel manual ajeno).
- **10**: con `ubuntu`, también SMTP y Dovecot. **Nunca** Wazuh, PostgreSQL ni Ollama.

### `Logs-Todo.bat` (15 líneas, solo lectura)
- **5–9**: `N` = número de líneas (40 por defecto); el argumento `ubuntu` activa `UB`; cualquier otro valor se toma como `N`.
- **10**: delega en `Logs-IncideSec.bat` de la raíz (backend, FastAPI, React, túnel).
- **11–15**: con `ubuntu`, carga `_config.cmd` y ejecuta `smtp.sh logs` por ssh.

### Códigos y recuperación
| Código | Significado |
|---|---|
| 0 | todo operativo |
| 1 / 3 | Windows: sin repositorio / fallo de arranque (la orquestación se detiene) |
| 1 / 2 | ssh: sin repositorio / error de configuración (se avisa y continúa) |

Idempotente: repetir `Iniciar-Todo` no crea procesos duplicados (cada bloque comprueba antes). Estado de prueba y pendientes de prueba física: ver tabla de arriba.
