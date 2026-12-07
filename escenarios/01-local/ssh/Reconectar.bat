@echo off
setlocal
rem SSH: cierra la sesion administrada propia y abre otra con los cinco reenvios (recuperacion tras reinicio de red/Ubuntu). Se escribe la contrasena una vez. Nunca cierra ssh ajenos.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
if not defined INCIDESEC_TUNEL_CORREO set "INCIDESEC_TUNEL_CORREO=1"
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Detener
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Iniciar
set "R=%ERRORLEVEL%"
popd
if /i not "%~1"=="nopause" pause
exit /b %R%
