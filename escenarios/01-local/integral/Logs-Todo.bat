@echo off
setlocal
rem INTEGRAL, solo lectura: ultimas lineas de los logs de Windows (backend, FastAPI, React, tunel ssh). Con la opcion ubuntu, tambien el log del SMTP de Ubuntu por ssh.
rem   Logs-Todo.bat [lineas] [ubuntu]   (40 por defecto)
set "N=40"
set "UB="
for %%A in (%*) do (
  if /i "%%~A"=="ubuntu" (set "UB=1") else (set "N=%%~A")
)
call "%~dp0..\..\..\Logs-IncideSec.bat" %N%
if defined UB (
  call "%~dp0..\control-ubuntu\_config.cmd" || exit /b 2
  %SSHU% "cd %INCIDESEC_UBUNTU_REPO% && bash escenarios/01-local/ubuntu/smtp.sh logs"
  pause
)
