@echo off
setlocal
rem INCIDESEC, estado unificado (SOLO LECTURA): reutiliza escenarios\01-local\windows\Estado.bat. Incluye los reenvios de correo (SMTP 2530 e IMAP 1143) comprobados por su saludo real (220 / * OK), no por un socket abierto.
rem   Estado-IncideSec.bat          resumen; con la opcion nopause no espera una tecla al final
if not defined INCIDESEC_TUNEL_CORREO set "INCIDESEC_TUNEL_CORREO=1"
call "%~dp0escenarios\01-local\windows\Estado.bat" %*
