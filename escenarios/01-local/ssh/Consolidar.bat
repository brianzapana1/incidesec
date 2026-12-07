@echo off
setlocal enabledelayedexpansion
rem SSH, EXCEPCIONAL: sustituye sesiones ssh MANUALES anteriores por la sesion administrada. Uso:  Consolidar.bat PID [PID...]   (los PID salen de Estado.bat).
rem Solo se cierran los PID que usted indica Y que son inequivocamente de IncideSec (reenvios y destino conocidos); cualquier otro ssh se rechaza. Sin PID solo muestra el estado.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
if not defined INCIDESEC_TUNEL_CORREO set "INCIDESEC_TUNEL_CORREO=1"
if "%~1"=="" (
  echo Uso: Consolidar.bat PID [PID...]   ^(PID de ssh.exe manuales que figuran en Estado.bat^)
  powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Estado
  popd & pause & exit /b 1
)
set "PIDS="
:pids
if "%~1"=="" goto fin
if defined PIDS (set "PIDS=!PIDS!,%~1") else (set "PIDS=%~1")
shift
goto pids
:fin
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Iniciar -Consolidar -ConfirmoPid !PIDS!
set "R=!ERRORLEVEL!"
popd
pause
exit /b !R!
