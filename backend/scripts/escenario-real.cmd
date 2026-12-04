@echo off
rem Uso: scripts\escenario-real.cmd Iniciar^|Estado^|Detener^|Reanudar [-EliminarBase] [-SinReact]
rem La politica de ejecucion se relaja SOLO para este proceso (RemoteSigned); no cambia la configuracion de Windows.
powershell -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0escenario-real.ps1" %*
exit /b %ERRORLEVEL%
