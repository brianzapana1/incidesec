@echo off
setlocal
rem INTEGRAL, solo lectura: servicios de Windows + sesion ssh y reenvios + (opcion ubuntu) estado de Ubuntu por ssh.
set "E=%~dp0.."
call "%E%\windows\Estado.bat" nopause
call "%E%\ssh\Estado.bat" nopause
if /i "%~1"=="ubuntu" call "%E%\control-ubuntu\Estado-Ubuntu.bat" nopause
if /i not "%~1"=="nopause" pause
