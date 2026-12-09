@echo off
setlocal
rem ACTUALIZADOR (aparte del arranque diario): compila el commit HEAD en una copia limpia, comprueba el JAR y reemplaza SOLO el backend (18090). No toca Caddyfile, ruta-mayecy.json,
rem ia-piloto.json, credenciales, base ni configuracion de Azure/Victus. Antes: git pull --ff-only origin main (manual, con el arbol limpio).
rem Si el backend en marcha fue lanzado desde una consola de ADMINISTRADOR, cierrelo alli primero:  taskkill /PID <pid del 18090> /T /F  (03-VERIFICAR-ESTADO.bat muestra el PID).
pushd "%~dp0.." || (echo [ERROR] No se encuentra la raiz del repositorio & exit /b 1)
git status --short | findstr /v "^??"
echo.
choice /m "Actualizar el backend a la revision HEAD (reinicia SOLO el backend)" /c SN
if errorlevel 2 (popd & exit /b 1)
powershell -NoProfile -ExecutionPolicy Bypass -Command ". '.\backend\scripts\entorno-pruebas.ps1' | Out-Null; .\backend\scripts\escenario-actualizar.ps1 -SinRespaldo"
set "RES=%ERRORLEVEL%"
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Estado-Integral.ps1"
popd
if /i not "%~1"=="nopause" pause
exit /b %RES%
