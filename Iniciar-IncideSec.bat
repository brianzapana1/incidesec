@echo off
setlocal
rem INCIDESEC, arranque unificado del escenario 01-local (Windows). NO duplica logica: reutiliza escenarios\01-local\windows\Iniciar.bat (PostgreSQL/Ollama se comprueban; FastAPI, backend y React
rem se reutilizan o inician SIN SMTP de Windows; UNA sola sesion ssh con -R 18080, -L 9200, -L 55000, -L 1143 y -L 2530). NO hace git pull, compilaciones, instalaciones ni migraciones: para actualizar use
rem escenarios\01-local\windows\... (escenario-actualizar.ps1) por separado.
rem   Iniciar-IncideSec.bat              arranca/reanuda y muestra el resumen
rem   Iniciar-IncideSec.bat abrir        ademas abre http://localhost:5173 y Thunderbird (si estan instalados)
rem   Iniciar-IncideSec.bat ubuntu       ademas pide por ssh (una contrasena) iniciar SMTP Java y Dovecot auxiliar en Ubuntu SI estan parados; Wazuh no se toca
rem Es idempotente: repetirlo no crea procesos duplicados. La contrasena de Ubuntu se escribe en la ventana de ssh; no se guarda.
set "RAIZ=%~dp0"
if not defined INCIDESEC_TUNEL_CORREO set "INCIDESEC_TUNEL_CORREO=1"
set "ABRIR=" & set "UBUNTU="
for %%A in (%*) do (
  if /i "%%~A"=="abrir" set "ABRIR=1"
  if /i "%%~A"=="ubuntu" set "UBUNTU=1"
)
echo ===== INCIDESEC: arranque unificado =====
call "%RAIZ%escenarios\01-local\windows\Iniciar.bat"
set "RES=%ERRORLEVEL%"
if defined UBUNTU call :ubuntu
echo.
echo ===== Resumen =====
call "%RAIZ%escenarios\01-local\windows\Estado.bat" nopause
echo.
if "%RES%"=="0" (echo RESULTADO: escenario operativo segun Iniciar.bat ^(revise el resumen: un servicio de Ubuntu en CAIDO no lo arranca este lanzador sin la opcion ubuntu^).) else (echo RESULTADO: Iniciar.bat termino con codigo %RES%: vea el detalle arriba y los logs con Logs-IncideSec.bat.)
if defined ABRIR call :abrir
exit /b %RES%

:ubuntu
if exist "%LOCALAPPDATA%\IncideSec\ubuntu.cmd" call "%LOCALAPPDATA%\IncideSec\ubuntu.cmd"
if not defined INCIDESEC_UBUNTU_HOST (echo [AVISO] Falta %LOCALAPPDATA%\IncideSec\ubuntu.cmd: no se coordina Ubuntu. & goto :eof)
echo.
echo ===== Ubuntu: iniciar SOLO lo que este parado (SMTP Java y Dovecot auxiliar; sin Wazuh, sin git pull) =====
echo Se pedira la contrasena de %INCIDESEC_UBUNTU_USUARIO%@%INCIDESEC_UBUNTU_HOST% UNA vez.
ssh -o StrictHostKeyChecking=yes %INCIDESEC_UBUNTU_USUARIO%@%INCIDESEC_UBUNTU_HOST% "cd %INCIDESEC_UBUNTU_REPO% && (pgrep -f 'incidesec-smtp.*[.]jar' >/dev/null && echo 'SMTP Java: ya activo' || bash escenarios/01-local/ubuntu/iniciar.sh smtp) && bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh iniciar"
goto :eof

:abrir
start "" "http://localhost:5173"
if exist "%LOCALAPPDATA%\Mozilla Thunderbird\thunderbird.exe" start "" "%LOCALAPPDATA%\Mozilla Thunderbird\thunderbird.exe"
goto :eof
