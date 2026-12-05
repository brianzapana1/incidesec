@echo off
setlocal
rem ESCENARIO 2 (Azure): detiene la parte LOCAL historica (Mayecy 8080, Laboratorio A 8081, React 5174, FastAPI 8090). No toca Caddy, Cloudflare ni los recursos de Azure.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\demo-dual.ps1 Detener
popd
pause
