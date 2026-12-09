# INCIDESEC_EJECUCION — operación diaria desde una sola carpeta

Accesos BAT que **reutilizan** los scripts existentes (`escenarios\01-local\...`, `backend\scripts\...`). No guardan secretos, no cambian la política de ejecución de Windows, no instalan nada y nunca cierran procesos ajenos.

| BAT | Para qué | ¿Cuándo? |
|---|---|---|
| `01-INICIAR-TODO.bat` | Arranca lo que esté parado: backend 18090, FastAPI 18091, frontend 5173, sesión ssh de Victus, sesión ssh de Azure, Caddy 8088 y Cloudflare; termina con la verificación. No hace `git pull`, compilar ni descargar. | Cada día |
| `02-INICIAR-TUNELES.bat` | Solo las dos sesiones ssh (si se cayeron). | Si el estado dice que falta un túnel |
| `03-VERIFICAR-ESTADO.bat` | Solo lectura: qué funciona, qué falta y qué ejecutar. | Cuando quieras |
| `04-ACTUALIZAR-SISTEMA.bat` | **Aparte del arranque.** Compila el commit `HEAD` en una copia limpia y reemplaza solo el backend. | Tras `git pull --ff-only origin main` |
| `05-DETENER-TODO.bat` | Cierra el entorno de Windows (lo propio). Los servidores remotos siguen. | Al terminar |
| `06-ABRIR-APLICACION.bat` | Abre http://localhost:5173 y Thunderbird (si existe). | Cuando quieras |

## Rutina diaria
1. `01-INICIAR-TODO.bat`. Si ssh pide contraseña o frase de paso, se escribe **en la ventana de esa sesión** (no se guarda en ningún archivo).
2. Debe terminar con `ENTORNO OPERATIVO`. Si dice `FALTAN`, bajo cada `[FALTA]` está la acción exacta.
3. `06-ABRIR-APLICACION.bat`.

## Qué debe permanecer abierto
- **Dos ventanas de ssh** (Victus y Azure). Son las sesiones definitivas: no abra otras para lo mismo.
- Nada más: backend, FastAPI y frontend corren en segundo plano; Caddy corre oculto; Cloudflare es un servicio de Windows.

## Sesiones SSH definitivas
- **Victus** (`brianzapana@192.168.18.6`, una sola sesión): `-L 9200` y `-L 55000` (Wazuh), `-L 2530` (SMTP Java), `-L 1143` (Dovecot), `-R 18080→18090` (Victus entrega al backend).
- **Azure** (`azureuser@57.156.57.102`, PEM `%USERPROFILE%\.ssh\vm-incidesec-smtp_key.pem`): `-L 2531→10.42.0.4:2525` (SMTP de Mayecy) y `-L 1144→127.0.0.1:1143` (Dovecot de Mayecy).
- `StrictHostKeyChecking=yes`: la huella de cada servidor debe estar ya en `known_hosts` (conexión manual previa).
- El reenvío inverso **18081** de Azure fue solo diagnóstico y no forma parte de la arquitectura. `scripts\Azure-Tunel.ps1 Diagnostico` dice si la VM aún lo tiene. Para retirarlo, desde una consola de **administrador** (los argumentos de ssh no se leen desde una consola normal): `Get-CimInstance Win32_Process -Filter "Name='ssh.exe'" | ? CommandLine -match '18081' | select ProcessId,CommandLine` y `taskkill /PID <pid> /F` **solo** de ese PID.

## Rutas privadas de OTP e invitaciones
`escenario-real\ruta-mayecy.json` = `{"dominio":"mayecy.com","puerto":2531}` (sin secretos). `escenario-entorno.ps1` lo convierte en `INCIDESEC_MFA_ENTREGA_PRIVADA_RUTAS=mayecy.com=127.0.0.1:2531` y mantiene los dominios de Victus por `127.0.0.1:2530`. Un backend ya en marcha las toma al reiniciarse con `04-ACTUALIZAR-SISTEMA.bat`.

## Cerrar el entorno sin perder nada
`05-DETENER-TODO.bat` detiene backend/FastAPI/frontend, **sus** sesiones ssh y el Caddy que arrancaron estos scripts. **No** detiene PostgreSQL, Ollama, el servicio Cloudflared ni Victus/Azure. La cola SMTP, los buzones (Maildir), la base y las auditorías se conservan; los mensajes pendientes siguen en la cola del SMTP remoto y se reintentan al volver el backend.

## Actualizar
1. `git status` (no descarte cambios locales; p. ej. `deploy\demo-windows\Caddyfile` tiene su ajuste manual y **no** lo toca el actualizador).
2. `git pull --ff-only origin main`.
3. `04-ACTUALIZAR-SISTEMA.bat`. El actualizador no modifica Caddyfile, `ruta-mayecy.json`, `ia-piloto.json`, credenciales ni la configuración de Azure/Victus.
4. Si el backend actual lo lanzó una consola de administrador y no se puede cerrar: en esa consola, `taskkill /PID <pid del 18090> /T /F` (el PID lo muestra `03-VERIFICAR-ESTADO.bat`) y vuelva a ejecutar el BAT 04.

## Si algo falla
`03-VERIFICAR-ESTADO.bat`. Registros: `%LOCALAPPDATA%\IncideSec\escenario-real\*.log`.
