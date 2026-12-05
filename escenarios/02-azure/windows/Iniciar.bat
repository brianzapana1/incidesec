@echo off
setlocal
rem ESCENARIO 2 (Azure): EN PAUSA por decision del propietario (servicios Azure apagados). Este acceso NO enciende nada en Azure ni modifica el portal.
rem Con el argumento  confirmar  arranca la parte LOCAL historica (Mayecy 8080 + Laboratorio A 8081, iniciar-azure.bat); el gateway Azure se enciende desde el portal, a mano.
set "RAIZ=%~dp0..\..\.."
pushd "%RAIZ%" 2>nul || (echo [ERROR 1] No se encuentra la raiz del repositorio & exit /b 1)
if /i not "%~1"=="confirmar" (
  echo ESCENARIO 2 - AZURE: en pausa. No se hace nada. Para arrancar SOLO la parte local historica:  Iniciar.bat confirmar
  popd & exit /b 0
)
call iniciar-azure.bat
popd
