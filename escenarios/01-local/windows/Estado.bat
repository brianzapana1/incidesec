@echo off
setlocal
rem ESCENARIO 1, Windows: solo lectura. Muestra el escenario, el SMTP de Windows (NO debe escuchar en modalidad distribuida), el tunel inverso y Wazuh local.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
if exist "%LOCALAPPDATA%\IncideSec\ubuntu.cmd" call "%LOCALAPPDATA%\IncideSec\ubuntu.cmd"
echo ==== Escenario (React 5173, backend 18090, FastAPI 18091)
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\escenario-real.ps1 Estado
echo.
echo ==== SMTP de Windows (en modalidad distribuida debe estar PARADO) y claves
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\smtp-java.ps1 Estado
echo.
echo ==== Tunel inverso hacia Ubuntu y Wazuh local
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Estado
if defined INCIDESEC_UBUNTU_HOST powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\wazuh-local.ps1 Sondear -Manager %INCIDESEC_UBUNTU_HOST%
popd
if /i not "%~1"=="nopause" pause
