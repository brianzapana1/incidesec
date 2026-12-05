@echo off
setlocal
rem ESCENARIO 2 (Azure), solo lectura: puertos, Caddy, Cloudflare, Tailscale y Wazuh de Azure segun backend\scripts\demo-dual.ps1 Estado. No modifica nada.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\demo-dual.ps1 Estado
popd
pause
