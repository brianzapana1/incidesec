@echo off
setlocal
rem Abre SOLO las dos sesiones ssh definitivas (una por servidor); no inicia aplicaciones. Idempotente: si ya existen no abre otra y nunca cierra un ssh ajeno.
rem   Victus: 9200, 55000, 2530, 1143 (-L) y 18080->18090 (-R)     Azure: 2531 -> 10.42.0.4:2525 y 1144 -> 127.0.0.1:1143 (-L)
pushd "%~dp0.." || (echo [ERROR] No se encuentra la raiz del repositorio & exit /b 1)
call escenarios\01-local\ssh\Conectar.bat nopause
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Azure-Tunel.ps1" Iniciar
set "RES=%ERRORLEVEL%"
popd
if /i not "%~1"=="nopause" pause
exit /b %RES%
