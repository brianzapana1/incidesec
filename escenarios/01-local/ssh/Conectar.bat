@echo off
setlocal
rem SSH: abre UNA sesion ssh administrada con los cinco reenvios (solo loopback). No inicia aplicaciones. Idempotente: si ya hay reenvios sanos no abre otra; solo anade los que faltan.
rem   -R 127.0.0.1:18080:127.0.0.1:18090  Ubuntu -> backend Windows      -L 9200  Wazuh Indexer      -L 55000  Wazuh API      -L 2530  SMTP Java      -L 1143  IMAP Dovecot
rem La contrasena de Ubuntu se escribe UNA vez en la ventana de ssh (no se guarda). Destino: %LOCALAPPDATA%\IncideSec\ubuntu.cmd (no va a Git).
rem Codigos de salida: 0 todo sano, 1 falta algo, 2 falta ubuntu.cmd.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
if not defined INCIDESEC_TUNEL_CORREO set "INCIDESEC_TUNEL_CORREO=1"
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Iniciar
set "R=%ERRORLEVEL%"
popd
if /i not "%~1"=="nopause" pause
exit /b %R%
