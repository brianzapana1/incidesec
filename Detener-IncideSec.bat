@echo off
setlocal
rem INCIDESEC, detencion unificada: reutiliza escenarios\01-local\windows\Detener.bat (tunel ssh PROPIO y React/backend/FastAPI; conserva base, cola y Maildir; no toca PostgreSQL ni Ollama).
rem NO detiene Ubuntu (Wazuh, SMTP Java, Dovecot): son servicios que no pertenecen al ciclo de vida de este lanzador; para el SMTP use en Ubuntu escenarios/01-local/ubuntu/detener.sh.
echo Esto detendra el escenario de Windows y el tunel ssh administrado (Thunderbird perdera 1143/2530 hasta el proximo Iniciar-IncideSec.bat).
choice /m "Continuar" /c SN
if errorlevel 2 exit /b 1
if not defined INCIDESEC_TUNEL_CORREO set "INCIDESEC_TUNEL_CORREO=1"
call "%~dp0escenarios\01-local\windows\Detener.bat" %*
