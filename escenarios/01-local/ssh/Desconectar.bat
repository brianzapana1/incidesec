@echo off
setlocal
rem SSH: cierra SOLO la sesion administrada propia (PID y hora de creacion en %LOCALAPPDATA%\IncideSec\tunel-local.json). Un ssh ajeno o una consola de Consola-Ubuntu.bat NUNCA se cierra.
rem Efecto: Thunderbird pierde 1143/2530, Ubuntu pierde el backend (18080) y el backend pierde Wazuh hasta el proximo Conectar.bat.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
if not defined INCIDESEC_TUNEL_CORREO set "INCIDESEC_TUNEL_CORREO=1"
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Detener
set "R=%ERRORLEVEL%"
popd
if /i not "%~1"=="nopause" pause
exit /b %R%
