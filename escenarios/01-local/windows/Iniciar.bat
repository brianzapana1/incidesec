@echo off
setlocal enabledelayedexpansion
rem ESCENARIO 1 (local integral Windows-Ubuntu), Windows. Idempotente: puede ejecutarse varias veces; reutiliza lo que ya esta sano y no duplica servicios.
rem   Iniciar.bat                    modalidad DISTRIBUIDA: PostgreSQL/Ollama (se comprueban), backend 18090, FastAPI 18091, React 5173 SIN SMTP de Windows + UNA sesion ssh administrada
rem                                  (-R 18080 SMTP Ubuntu->backend, -L 9200 y -L 55000 Wazuh). La contrasena de Ubuntu se escribe UNA vez, en la ventana de ssh.
rem   Iniciar.bat consolidar PID...  sustituye sus conexiones ssh MANUALES anteriores (los PID salen de Estado.bat) por la sesion administrada. Solo cierra los PID que usted indica y
rem                                  que son inequivocamente de IncideSec; nunca cierra otras sesiones ssh.
rem   Iniciar.bat solo-windows       todo en Windows (SMTP incluido); no abre tunel.
rem Datos de su Ubuntu (NO van a Git): %LOCALAPPDATA%\IncideSec\ubuntu.cmd  (se crea una plantilla la primera vez).
rem Codigos de salida: 0 todo operativo, 1 no se encuentra el repositorio, 2 falta configurar ubuntu.cmd, 3 fallo el arranque de servicios, 4 los tuneles no quedaron operativos.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio desde %~dp0 & exit /b 1)
if /i "%~1"=="solo-windows" (
  echo === Modalidad TODO EN WINDOWS ===
  call iniciar-local.bat
  popd & exit /b %ERRORLEVEL%
)
set "CFG=%LOCALAPPDATA%\IncideSec\ubuntu.cmd"
if not exist "%CFG%" (
  if not exist "%LOCALAPPDATA%\IncideSec" mkdir "%LOCALAPPDATA%\IncideSec"
  > "%CFG%" echo rem Datos de SU Ubuntu. No van a Git. Edite las lineas.
  >> "%CFG%" echo set INCIDESEC_UBUNTU_HOST=192.168.18.6
  >> "%CFG%" echo set INCIDESEC_UBUNTU_USUARIO=su_usuario_de_ubuntu
  >> "%CFG%" echo set INCIDESEC_UBUNTU_REPO=~/proyectos/incidesec
  echo [ERROR 2] Falta configurar %CFG% : se creo una plantilla. Editela y vuelva a ejecutar.
  popd & exit /b 2
)
call "%CFG%"
echo === Modalidad DISTRIBUIDA: Windows %COMPUTERNAME% + Ubuntu %INCIDESEC_UBUNTU_HOST% ===
rem 1) el SMTP de Windows debe estar PARADO (no deben correr dos consumidores de la misma fuente)
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\smtp-java.ps1 Estado
rem 2) servicios del escenario (PostgreSQL y Ollama se comprueban; backend, FastAPI y React se reutilizan o se inician). Sin 'pause': no pide teclas.
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\escenario-real.ps1 Reanudar -SinSmtp
if errorlevel 1 (echo [ERROR 3] El arranque fallo. Diagnostico: backend\scripts\escenario-real.ps1 Estado y %LOCALAPPDATA%\IncideSec\escenario-real\*.log & popd & exit /b 3)
rem 3) UNA sola sesion ssh administrada (idempotente)
set "ARGS_TUNEL="
if /i not "%~1"=="consolidar" goto tunel
set "PIDS="
shift
:pids
if "%~1"=="" goto fin_pids
if defined PIDS (set "PIDS=!PIDS!,%~1") else (set "PIDS=%~1")
shift
goto pids
:fin_pids
set "ARGS_TUNEL=-Consolidar -ConfirmoPid !PIDS!"
:tunel
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Iniciar !ARGS_TUNEL!
set "RES_TUNEL=!ERRORLEVEL!"
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\escenario-real.ps1 Estado
if not "!RES_TUNEL!"=="0" (echo [ERROR 4] Los tuneles NO quedaron operativos ^(codigo !RES_TUNEL!^). Detalle arriba; repita Iniciar.bat ^(es idempotente^).& popd & exit /b 4)
echo.
echo OK: escenario operativo. Siguiente paso en Ubuntu:  bash %INCIDESEC_UBUNTU_REPO%/escenarios/01-local/ubuntu/iniciar.sh smtp   ^(si el SMTP no esta activo^)
popd
exit /b 0
