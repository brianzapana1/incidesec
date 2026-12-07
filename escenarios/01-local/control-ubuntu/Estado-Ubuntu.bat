@echo off
setlocal
rem CONTROL-UBUNTU, solo lectura: ejecuta por ssh escenarios/01-local/ubuntu/estado.sh (Wazuh, SMTP, Maildir, claves y backend de Windows por el tunel inverso) y el estado del Dovecot auxiliar.
call "%~dp0_config.cmd" || exit /b 2
%SSHU% "cd %INCIDESEC_UBUNTU_REPO% && bash escenarios/01-local/ubuntu/estado.sh; bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh estado"
if /i not "%~1"=="nopause" pause
