@echo off
setlocal
rem Acceso directo: no instala nada, no migra bases, no toca procesos ajenos. Logica en backend\scripts (PowerShell).
cd /d "%~dp0backend"
rem DOS MODALIDADES (no se mezclan):
rem   iniciar-local.bat               TODO en Windows: PostgreSQL, Ollama, FastAPI 18091, Spring 18090, SMTP Java 2530 (claves DPAPI), React http://localhost:5173.
rem   iniciar-local.bat distribuido   SMTP en UBUNTU: igual que arriba pero SIN SMTP de Windows (no compite con el de Ubuntu). Requiere el tunel inverso:
rem                                   backend\scripts\smtp-java.ps1 Tunel -UbuntuHost <ip> -UbuntuUsuario <usuario>   (o las variables INCIDESEC_UBUNTU_HOST/USUARIO).
rem REANUDA el escenario existente sin recrear la base ni emitir/revocar claves. Primera vez en un equipo: backend\scripts\escenario-real.cmd Iniciar (crea una base desechable nueva).
rem No confundir con iniciar-azure.bat (demostracion historica Mayecy + Laboratorio A).
if /i "%~1"=="distribuido" (
  powershell -NoProfile -ExecutionPolicy Bypass -File scripts\escenario-real.ps1 Reanudar -SinSmtp
) else (
  powershell -NoProfile -ExecutionPolicy Bypass -File scripts\escenario-real.ps1 Reanudar
)
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\escenario-real.ps1 Estado
pause
