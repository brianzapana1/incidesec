# windows — servicios de Windows

Solo React 5173, backend 18090 y FastAPI 18091 (PostgreSQL y Ollama se comprueban, no se administran). Lógica en `backend/scripts/escenario-real.ps1`.

| Archivo | Qué hace |
|---|---|
| `Iniciar.bat [solo-windows]` | `escenario-real.ps1 Reanudar -SinSmtp`; reutiliza lo sano. `solo-windows` = todo en Windows con SMTP (`iniciar-local.bat`). Códigos: 0 · 1 sin repo · 3 fallo de arranque. |
| `Estado.bat` | Solo lectura: servicios, SMTP de Windows (debe estar PARADO), sondeo Wazuh. |
| `Detener.bat` | `escenario-real.ps1 Detener`. No cierra el túnel (`../ssh/`) ni toca Ubuntu, PostgreSQL ni Ollama. |

Todos aceptan `nopause` para encadenarse. Cambio S89: antes `Iniciar.bat` también abría el túnel; ahora eso es `../ssh/Conectar.bat`.
