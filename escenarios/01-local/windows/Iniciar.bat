@echo off
setlocal
rem ESCENARIO 1, WINDOWS: inicia SOLO los servicios de Windows (PostgreSQL/Ollama se comprueban; backend 18090, FastAPI 18091 y React 5173 se reutilizan o inician). Idempotente.
rem NO abre tuneles ssh (eso es ..\ssh\Conectar.bat) ni toca Ubuntu (..\control-ubuntu\). NO arranca el SMTP de Windows: en modalidad distribuida el SMTP vive en Ubuntu.
rem   Iniciar.bat              servicios de Windows sin SMTP        Iniciar.bat solo-windows   todo en Windows (SMTP incluido, sin tunel)
rem Todo el escenario de una vez: ..\integral\Iniciar-Todo.bat
rem Codigos de salida: 0 operativo, 1 no se encuentra el repositorio, 3 fallo el arranque de servicios.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio desde %~dp0 & exit /b 1)
if /i "%~1"=="solo-windows" (
  echo === Modalidad TODO EN WINDOWS ===
  call iniciar-local.bat
  popd & exit /b %ERRORLEVEL%
)
echo === Servicios de Windows %COMPUTERNAME% (sin SMTP, sin tunel) ===
rem el SMTP de Windows debe estar PARADO: no deben correr dos consumidores de la misma fuente
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\smtp-java.ps1 Estado
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\escenario-real.ps1 Reanudar -SinSmtp
if errorlevel 1 (echo [ERROR 3] El arranque fallo. Diagnostico: backend\scripts\escenario-real.ps1 Estado y %LOCALAPPDATA%\IncideSec\escenario-real\*.log & popd & exit /b 3)
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\escenario-real.ps1 Estado
popd
exit /b 0
