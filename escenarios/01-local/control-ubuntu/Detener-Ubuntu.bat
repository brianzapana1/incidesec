@echo off
setlocal
rem CONTROL-UBUNTU: detiene por ssh el SMTP Java y el Dovecot auxiliar. Cola y Maildir se conservan. NO detiene Wazuh (detener.sh sin --wazuh). Pide confirmacion.
call "%~dp0_config.cmd" || exit /b 2
choice /m "Detener SMTP Java y Dovecot auxiliar en Ubuntu" /c SN
if errorlevel 2 exit /b 1
%SSHU% "cd %INCIDESEC_UBUNTU_REPO% && bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh detener; bash escenarios/01-local/ubuntu/detener.sh"
if /i not "%~1"=="nopause" pause
