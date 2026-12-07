@echo off
setlocal
rem SSH DIRECTO: ssh.exe en primer plano en ESTA ventana (una contrasena, cinco reenvios, sin supervisor ni plazo). Ver Conectar-Directo.ps1. No requiere administrador.
rem   Conectar-Directo.bat            esta ventana queda ocupada por el tunel; Ctrl+C o cerrarla lo termina
rem Codigos: 0 ok o ya habia tunel, 1 puertos ocupados / ssh con error, 2 falta ubuntu.cmd.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0Conectar-Directo.ps1" %*
exit /b %ERRORLEVEL%
