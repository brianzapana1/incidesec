@echo off
rem Atajo de la raiz: delega en escenarios\01-local\integral\Detener-Todo.bat (Windows + sesion ssh propia; opcion ubuntu: SMTP Java y Dovecot). Nunca detiene Wazuh.
call "%~dp0escenarios\01-local\integral\Detener-Todo.bat" %*
