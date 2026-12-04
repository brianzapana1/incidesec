@echo off
setlocal
rem Acceso directo: no instala nada, no migra bases, no toca procesos ajenos. Logica en backend\scripts (PowerShell).
cd /d "%~dp0backend"
rem PERFIL LOCAL DEFINITIVO (Windows): PostgreSQL ya instalado, Ollama, FastAPI 18091, Spring 18090, SMTP Java 2530 (claves DPAPI), React http://localhost:5173.
rem REANUDA el escenario existente sin recrear la base ni emitir/revocar claves. Primera vez en un equipo: backend\scripts\escenario-real.cmd Iniciar (crea una base desechable nueva).
rem No confundir con iniciar-azure.bat (demostracion historica Mayecy + Laboratorio A).
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\escenario-real.ps1 Reanudar
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\escenario-real.ps1 Estado
pause
