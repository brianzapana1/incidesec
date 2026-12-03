@echo off
setlocal
rem Acceso directo: no instala nada, no migra bases, no toca procesos ajenos. Logica en backend\scripts (PowerShell).
cd /d "%~dp0backend"
echo ==== Mayecy + Laboratorio A (puertos, Caddy, Cloudflare, Tailscale, Wazuh Azure)
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\demo-dual.ps1 Estado
echo.
echo ==== SMTP Java
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\smtp-java.ps1 Estado
pause
