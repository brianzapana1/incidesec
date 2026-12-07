@echo off
setlocal
rem INCIDESEC, logs de Windows (SOLO LECTURA): ultimas lineas de backend, FastAPI, React y del tunel ssh. Los logs persisten en %LOCALAPPDATA%\IncideSec\escenario-real y tunel-ssh.log.
rem   Logs-IncideSec.bat [lineas]    (40 por defecto)
set "N=%~1"
if not defined N set "N=40"
set "L=%LOCALAPPDATA%\IncideSec"
for %%F in (backend.out.log backend.err.log fastapi.out.log fastapi.err.log react.out.log react.err.log) do (
  if exist "%L%\escenario-real\%%F" (
    echo ===== %%F =====
    powershell -NoProfile -Command "Get-Content -LiteralPath '%L%\escenario-real\%%F' -Tail %N%"
    echo.
  )
)
if exist "%L%\tunel-ssh.log" (
  echo ===== tunel-ssh.log ^(sin el detalle de cada canal^) =====
  powershell -NoProfile -Command "Get-Content -LiteralPath '%L%\tunel-ssh.log' | Where-Object { $_ -notmatch 'channel \d+: (new|free)|forwarding to|requested' } | Select-Object -Last %N%"
)
echo.
echo Ubuntu: bash estado.sh logs 40   y   bash escenarios/01-local/ubuntu/smtp.sh logs
pause
