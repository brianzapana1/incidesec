@echo off
setlocal
rem ESCENARIO 1, WINDOWS: detiene React, backend y FastAPI (y el SMTP de Windows si corriera). NO cierra el tunel ssh (..\ssh\Desconectar.bat), NO toca Ubuntu, PostgreSQL ni Ollama; conserva base, cola y Maildir.
rem Reanudar: Iniciar.bat
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\escenario-real.ps1 Detener
popd
if /i not "%~1"=="nopause" pause
