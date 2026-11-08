@echo off
rem Uso: scripts\iniciar.cmd dev|lab [-Bootstrap] [-Reconstruir] [-SoloVerificar] [-OlvidarSecretos]
rem La politica de ejecucion se relaja SOLO para este proceso (RemoteSigned); no cambia la configuracion de Windows.
powershell -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0iniciar.ps1" %*
