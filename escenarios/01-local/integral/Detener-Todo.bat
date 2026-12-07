@echo off
setlocal
rem INTEGRAL: detiene servicios de Windows y la sesion ssh propia. NO detiene Ubuntu salvo la opcion ubuntu (SMTP Java y Dovecot; nunca Wazuh). Conserva base, cola y Maildir. Pide confirmacion.
rem   Detener-Todo.bat          Windows + ssh        Detener-Todo.bat ubuntu   ademas SMTP Java y Dovecot por ssh
set "E=%~dp0.."
choice /m "Detener el escenario de Windows y la sesion ssh administrada" /c SN
if errorlevel 2 exit /b 1
call "%E%\windows\Detener.bat" nopause
call "%E%\ssh\Desconectar.bat" nopause
if /i "%~1"=="ubuntu" call "%E%\control-ubuntu\Detener-Ubuntu.bat" nopause
pause
