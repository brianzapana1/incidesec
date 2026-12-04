@echo off
setlocal
rem Acceso directo: no instala nada, no migra bases, no toca procesos ajenos. Logica en backend\scripts (PowerShell).
cd /d "%~dp0backend"
echo ==== PERFIL LOCAL (escenario 5173/18090/18091/2530)
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\escenario-real.ps1 Estado
echo.
echo ==== Mayecy + Laboratorio A (puertos, Caddy, Cloudflare, Tailscale, Wazuh Azure)
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\demo-dual.ps1 Estado
echo.
echo ==== SMTP Java (claves DPAPI)
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\smtp-java.ps1 Estado
pause
