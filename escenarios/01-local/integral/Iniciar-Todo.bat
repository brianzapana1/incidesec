@echo off
setlocal
rem INTEGRAL: orquesta los bloques en orden. No hace git pull, compilaciones, instalaciones ni migraciones (actualizar = backend\scripts\escenario-actualizar.ps1, aparte). Idempotente.
rem   Iniciar-Todo.bat            1) windows\Iniciar  2) ssh\Conectar  3) resumen
rem   Iniciar-Todo.bat ubuntu     ademas, 3) control-ubuntu\Iniciar-Ubuntu (SMTP Java y Dovecot si estan parados; una contrasena mas)
rem   Iniciar-Todo.bat abrir      ademas abre http://localhost:5173 y Thunderbird
rem Codigo de salida: el del primer bloque que falla (windows 1/3, ssh 1/2); 0 = todo operativo.
set "E=%~dp0.."
set "ABRIR=" & set "UBUNTU="
for %%A in (%*) do (
  if /i "%%~A"=="abrir" set "ABRIR=1"
  if /i "%%~A"=="ubuntu" set "UBUNTU=1"
)
echo ===== 1/3 Servicios de Windows =====
call "%E%\windows\Iniciar.bat"
set "RES=%ERRORLEVEL%"
if not "%RES%"=="0" (echo [FALLO] Windows termino con codigo %RES%. Se detiene la orquestacion. & exit /b %RES%)
echo.
echo ===== 2/3 Tuneles ssh =====
call "%E%\ssh\Conectar.bat" nopause
set "RES=%ERRORLEVEL%"
if not "%RES%"=="0" echo [AVISO] ssh termino con codigo %RES%: repita ssh\Conectar.bat o use ssh\Reconectar.bat.
if defined UBUNTU (
  echo.
  echo ===== Ubuntu: SMTP Java y Dovecot =====
  call "%E%\control-ubuntu\Iniciar-Ubuntu.bat" nopause
)
echo.
echo ===== 3/3 Resumen =====
call "%E%\windows\Estado.bat" nopause
call "%E%\ssh\Estado.bat" nopause
if defined ABRIR (
  start "" "http://localhost:5173"
  if exist "%LOCALAPPDATA%\Mozilla Thunderbird\thunderbird.exe" start "" "%LOCALAPPDATA%\Mozilla Thunderbird\thunderbird.exe"
)
exit /b %RES%
