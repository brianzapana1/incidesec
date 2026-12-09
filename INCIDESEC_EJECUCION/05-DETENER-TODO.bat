@echo off
setlocal
rem Cierra SOLO lo que arrancaron estos scripts / el escenario de Windows: backend, FastAPI, frontend (y su SMTP de Windows si existiera), las sesiones ssh PROPIAS y el Caddy propio.
rem NO detiene: PostgreSQL, Ollama, el servicio Cloudflared, ni Victus/Azure (SMTP, Dovecot, Wazuh). La cola SMTP, el Maildir, la base y las auditorias se conservan; los mensajes pendientes
rem siguen en la cola del SMTP remoto y se reintentan al volver el backend. Nunca mata ssh/java/node/python en general.
pushd "%~dp0.." || (echo [ERROR] No se encuentra la raiz del repositorio & exit /b 1)
choice /m "Detener el entorno de Windows (los servidores remotos siguen funcionando)" /c SN
if errorlevel 2 (popd & exit /b 1)
call escenarios\01-local\windows\Detener.bat nopause
call escenarios\01-local\ssh\Desconectar.bat nopause
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Azure-Tunel.ps1" Detener
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Perimetro.ps1" Detener
popd
pause
exit /b 0
