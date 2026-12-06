@echo off
setlocal
rem ESCENARIO 1 (local integral Windows-Ubuntu), Windows. Sin logica propia: delega en iniciar-local.bat y backend\scripts\*.ps1. No instala, no migra, no toca procesos ajenos.
rem   Iniciar.bat                 modalidad DISTRIBUIDA: React, backend, FastAPI, Ollama SIN SMTP de Windows + tunel inverso hacia Ubuntu (el SMTP corre en Ubuntu).
rem   Iniciar.bat solo-windows    todo en Windows (SMTP incluido); no abre tunel.
rem Datos de su Ubuntu (NO van a Git): %LOCALAPPDATA%\IncideSec\ubuntu.cmd  (se crea una plantilla la primera vez).
rem Codigos de salida: 0 ok, 1 no se encuentra el repositorio, 2 falta configurar ubuntu.cmd, 3 fallo al arrancar.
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
  > "%CFG%" echo rem Datos de SU Ubuntu. No van a Git. Edite las tres lineas.
  >> "%CFG%" echo set INCIDESEC_UBUNTU_HOST=192.168.18.6
  >> "%CFG%" echo set INCIDESEC_UBUNTU_USUARIO=su_usuario_de_ubuntu
  >> "%CFG%" echo set INCIDESEC_UBUNTU_REPO=~/proyectos/incidesec
  echo [ERROR 2] Falta configurar %CFG% : se creo una plantilla. Editela y vuelva a ejecutar.
  popd & exit /b 2
)
call "%CFG%"
echo === Modalidad DISTRIBUIDA: Windows %COMPUTERNAME% + Ubuntu %INCIDESEC_UBUNTU_HOST% ===
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\smtp-java.ps1 Estado
echo (Si arriba dice ESCUCHA, detenga el SMTP de Windows con:  powershell -File backend\scripts\smtp-java.ps1 Detener  -- no deben correr dos consumidores.)
call iniciar-local.bat distribuido
if errorlevel 1 (echo [ERROR 3] El arranque fallo. Diagnostico: backend\scripts\escenario-real.ps1 Estado y %LOCALAPPDATA%\IncideSec\escenario-real\*.log & popd & exit /b 3)
rem Un solo ssh idempotente con -R 18080 (SMTP Ubuntu -> backend) y -L 9200/55000 (Wazuh). Reutiliza lo sano, recupera PID obsoletos, no cierra ssh ajenos. La clave de Ubuntu se escribe en la ventana de ssh.
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Iniciar
if errorlevel 1 (echo [AVISO] Los tuneles no quedaron sanos: vea el detalle arriba. Reintente Iniciar.bat ^(es idempotente^) o Estado.bat.)
echo.
echo Siguiente paso en Ubuntu:  bash %INCIDESEC_UBUNTU_REPO%/escenarios/01-local/ubuntu/iniciar.sh
popd
