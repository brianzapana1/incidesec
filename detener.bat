@echo off
setlocal
rem Acceso directo: no instala nada, no migra bases, no toca procesos ajenos. Logica en backend\scripts (PowerShell).
cd /d "%~dp0backend"
rem Uso: detener.bat           -> demostracion historica (Mayecy 8080, Laboratorio A 8081, React 5174, FastAPI 8090); no toca Caddy ni Cloudflare.
rem      detener.bat local     -> perfil local (React 5173, Spring 18090, FastAPI 18091, SMTP 2530); conserva la base, la cola y el Maildir (se reanuda con iniciar-local.bat).
if /i "%~1"=="local" (
  powershell -NoProfile -ExecutionPolicy Bypass -File scripts\escenario-real.ps1 Detener
) else (
  powershell -NoProfile -ExecutionPolicy Bypass -File scripts\demo-dual.ps1 Detener
)
pause
