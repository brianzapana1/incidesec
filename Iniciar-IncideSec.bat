@echo off
rem Atajo de la raiz: delega en escenarios\01-local\integral\Iniciar-Todo.bat (opciones: abrir, ubuntu). No hace git pull, compilaciones ni migraciones.
call "%~dp0escenarios\01-local\integral\Iniciar-Todo.bat" %*
