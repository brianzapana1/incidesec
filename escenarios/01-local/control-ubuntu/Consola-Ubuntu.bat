@echo off
setlocal
rem CONTROL-UBUNTU: terminal interactiva normal de Ubuntu (queda en el repositorio). Es independiente de la sesion de tuneles: cerrarla (exit) NO cierra los cinco reenvios. Pide la contrasena de Ubuntu.
call "%~dp0_config.cmd" || exit /b 2
%SSHU% -t "cd %INCIDESEC_UBUNTU_REPO% && exec bash -l"
