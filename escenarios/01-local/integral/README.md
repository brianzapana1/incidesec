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
