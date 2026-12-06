@echo off
setlocal
rem ESCENARIO 1, Windows: detiene tunel(es) y el escenario (React, backend, FastAPI y SMTP de Windows si corre). CONSERVA la base, la cola y el Maildir; no toca Mayecy, Laboratorio A, PostgreSQL ni Ollama.
rem Reanudar: Iniciar.bat. La cola y el Maildir de UBUNTU se detienen con escenarios\01-local\ubuntu\detener.sh.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Detener
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\escenario-real.ps1 Detener
popd
if /i not "%~1"=="nopause" pause
