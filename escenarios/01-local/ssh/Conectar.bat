@echo off
setlocal
rem SSH: abre el tunel con los cinco reenvios (solo loopback). No inicia aplicaciones.
rem   Conectar.bat               modalidad DIRECTA (por defecto): abre una ventana dedicada con ssh.exe en primer plano (Conectar-Directo.ps1) y espera a que escuchen los cuatro -L.
rem   Conectar.bat administrada  modalidad ADMINISTRADA: tuneles.ps1 Iniciar (supervisa y registra el PID). Pendiente de aceptacion fisica tras la correccion de R18080 (353c056).
rem   Conectar.bat nopause       (combinable) no espera una tecla al final
rem Si ya hay un tunel con esos puertos (manual, directo o administrado) NO se abre otro. La contrasena de Ubuntu se escribe UNA vez en la ventana de ssh (no se guarda).
rem Codigos de salida: 0 todo sano o en espera de contrasena, 1 falta algo / puertos ocupados, 2 falta ubuntu.cmd.
set "RAIZ=%~dp0..\..\.."
set "MODO=directa" & set "PAUSA=1"
for %%A in (%*) do (
  if /i "%%~A"=="administrada" set "MODO=administrada"
  if /i "%%~A"=="nopause" set "PAUSA="
)
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
if not defined INCIDESEC_TUNEL_CORREO set "INCIDESEC_TUNEL_CORREO=1"
if /i "%MODO%"=="administrada" (
  powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\tuneles.ps1 Iniciar
) else (
  powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0Conectar-Directo.ps1" -Ventana
)
set "R=%ERRORLEVEL%"
popd
if defined PAUSA pause
exit /b %R%
