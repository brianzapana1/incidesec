@echo off
rem Uso: scripts\iniciar.cmd dev|lab [-Bootstrap] [-Reconstruir] [-SoloVerificar] [-OlvidarSecretos]
rem La politica de ejecucion se relaja SOLO para este proceso (RemoteSigned); no cambia la configuracion de Windows.
powershell -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0iniciar.ps1" %*
rem El codigo de salida de PowerShell se propaga: 0 = servidor detenido con normalidad; distinto de 0 = fallo de arranque.
exit /b %ERRORLEVEL%
