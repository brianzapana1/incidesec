@echo off
setlocal
rem Acceso directo: no instala nada, no migra bases, no toca procesos ajenos. Logica en backend\scripts (PowerShell).
cd /d "%~dp0backend"
rem Detiene SOLO Mayecy 8080, Laboratorio A 8081, React 5174 y FastAPI 8090. No toca Caddy, Cloudflare ni el escenario 5173/18090/2530 (para ese: backend\scripts\escenario-real.cmd Detener).
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\demo-dual.ps1 Detener
pause
