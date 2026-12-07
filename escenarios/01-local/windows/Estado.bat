@echo off
setlocal
rem ESCENARIO 1, WINDOWS, solo lectura: servicios (React 5173, backend 18090, FastAPI 18091), SMTP de Windows (en modalidad distribuida debe estar PARADO) y sondeo Wazuh. El tunel ssh se ve en ..\ssh\Estado.bat
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
if exist "%LOCALAPPDATA%\IncideSec\ubuntu.cmd" call "%LOCALAPPDATA%\IncideSec\ubuntu.cmd"
echo ==== Servicios de Windows
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\escenario-real.ps1 Estado
echo.
echo ==== SMTP de Windows (en modalidad distribuida debe estar PARADO) y claves
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\smtp-java.ps1 Estado
if defined INCIDESEC_UBUNTU_HOST (
  echo.
  echo ==== Wazuh de Ubuntu ^(necesita el tunel ssh^)
  powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\wazuh-local.ps1 Sondear -Manager %INCIDESEC_UBUNTU_HOST%
)
popd
if /i not "%~1"=="nopause" pause
