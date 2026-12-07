@echo off
rem Auxiliar (no se ejecuta solo): carga %LOCALAPPDATA%\IncideSec\ubuntu.cmd (host, usuario y repo de Ubuntu; no va a Git) y define SSHU. Sale con 2 si falta o es la plantilla sin editar.
rem Lo llaman los .bat de esta carpeta con:  call "%~dp0_config.cmd" || exit /b 2   (las variables se heredan porque el .bat usa setlocal ANTES de llamarlo)
if exist "%LOCALAPPDATA%\IncideSec\ubuntu.cmd" call "%LOCALAPPDATA%\IncideSec\ubuntu.cmd"
if not defined INCIDESEC_UBUNTU_HOST (echo [ERROR 2] Falta %LOCALAPPDATA%\IncideSec\ubuntu.cmd & exit /b 2)
if /i "%INCIDESEC_UBUNTU_USUARIO%"=="su_usuario_de_ubuntu" (echo [ERROR 2] Edite %LOCALAPPDATA%\IncideSec\ubuntu.cmd & exit /b 2)
rem StrictHostKeyChecking=yes: rechaza un host cuya huella no este ya en known_hosts (no acepta a ciegas). Sin -N ni -T: son sesiones breves o interactivas, NO tuneles.
set "SSHU=ssh -o StrictHostKeyChecking=yes %INCIDESEC_UBUNTU_USUARIO%@%INCIDESEC_UBUNTU_HOST%"
exit /b 0
