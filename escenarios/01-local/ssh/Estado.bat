@echo off
setlocal
rem SSH, solo lectura: sesion, reenvios y salud real (saludo TLS en 9200/55000, 220 en SMTP 2530, * OK en IMAP 1143). Un socket abierto NO basta. Codigo 0 = todo sano.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
if not defined INCIDESEC_TUNEL_CORREO set "INCIDESEC_TUNEL_CORREO=1"
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Estado
set "R=%ERRORLEVEL%"
popd
if /i not "%~1"=="nopause" pause
exit /b %R%
