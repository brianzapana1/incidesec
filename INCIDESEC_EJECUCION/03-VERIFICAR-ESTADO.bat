@echo off
setlocal
rem Solo lectura: muestra que funciona, que falta y que ejecutar. No inicia ni detiene nada.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Estado-Integral.ps1"
set "RES=%ERRORLEVEL%"
if /i not "%~1"=="nopause" pause
exit /b %RES%
