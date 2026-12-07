@echo off
setlocal
rem CONTROL-UBUNTU: arranca por ssh (una contrasena) SOLO el SMTP Java y el Dovecot auxiliar si estan parados. No toca Wazuh, no hace git pull, no compila. Ejecuta los .sh del repositorio de Ubuntu.
call "%~dp0_config.cmd" || exit /b 2
%SSHU% "cd %INCIDESEC_UBUNTU_REPO% && (pgrep -f 'incidesec-smtp.*[.]jar' >/dev/null && echo 'SMTP Java: ya activo' || bash escenarios/01-local/ubuntu/iniciar.sh smtp) && bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh iniciar"
if /i not "%~1"=="nopause" pause
