@echo off
setlocal
rem Acceso directo: no instala nada, no migra bases, no toca procesos ajenos. Logica en backend\scripts (PowerShell).
cd /d "%~dp0backend"
rem Perfil AZURE/historico: Mayecy (incidesec_staging, 8080, app.mayecy.com via Caddy+Cloudflare ya activos) y Laboratorio A (Incidesec_test, 8081, http://127.0.0.1:5174), con FastAPI y Ollama compartidos.
rem Es idempotente: solo arranca lo que esta parado. El gateway Azure (Postfix/Rspamd) se enciende desde el portal; ver README de demo-dual.ps1.
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\demo-dual.ps1 Iniciar
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\demo-dual.ps1 Estado
pause
