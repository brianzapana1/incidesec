@echo off
setlocal
rem Arranque DIARIO e idempotente: solo inicia lo que esta parado. NO hace git pull, compilaciones, descargas ni migraciones (eso es 04-ACTUALIZAR-SISTEMA.bat).
rem   1) Windows (PostgreSQL y Ollama se comprueban; backend 18090, FastAPI 18091 y frontend 5173 se reutilizan o inician)  2) sesion ssh de Victus  3) sesion ssh de Azure  4) Caddy + Cloudflare  5) estado
rem Deje abiertas las ventanas de ssh (dos). Si ssh pide contrasena o frase de paso, se escribe en SU ventana (no se guarda).
set "R=%~dp0.."
pushd "%R%" || (echo [ERROR] No se encuentra la raiz del repositorio & exit /b 1)
set "FALLO=0"
echo ===== 1/5 Servicios de Windows (backend, FastAPI, frontend) =====
call escenarios\01-local\windows\Iniciar.bat nopause
if errorlevel 1 set "FALLO=1"
echo.
echo ===== 2/5 Sesion ssh de Victus (Wazuh 9200/55000, SMTP 2530, IMAP 1143, inverso 18080) =====
call escenarios\01-local\ssh\Conectar.bat nopause
if errorlevel 1 set "FALLO=1"
echo.
echo ===== 3/5 Sesion ssh de Azure (SMTP 2531, IMAP 1144) =====
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Azure-Tunel.ps1" Iniciar
if errorlevel 1 set "FALLO=1"
echo.
echo ===== 4/5 Perimetro (Caddy 8088 y Cloudflare Tunnel) =====
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Perimetro.ps1" Iniciar
if errorlevel 1 set "FALLO=1"
echo.
echo ===== 5/5 Verificacion final =====
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Estado-Integral.ps1"
set "RES=%ERRORLEVEL%"
popd
if /i not "%~1"=="nopause" pause
exit /b %RES%
