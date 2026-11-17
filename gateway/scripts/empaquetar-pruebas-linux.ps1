<#
  Empaqueta, desde Windows, lo necesario para ejecutar las pruebas del adaptador en Ubuntu en un directorio PLANO (p. ej. ~/incidesec-stage):
  adaptador, pruebas, los dos .lua que revisa LuaSintaxisTest y los dos scripts de instalacion/comprobacion. No incluye secretos.
  Uso (raiz del repositorio):  .\gateway\scripts\empaquetar-pruebas-linux.ps1
  Despues:  scp $env:TEMP\incidesec-pruebas-gateway.tgz azureuser@<IP>:~/   y en la VM ver docs/pruebas/2026-11-17/PROCEDIMIENTO_SINCRONIZACION_AUTOMATICA_POLITICAS.md (§2).
#>
$ErrorActionPreference = 'Stop'
$tar = Join-Path $env:SystemRoot 'System32\tar.exe'   # bsdtar de Windows (el tar de Git Bash toma "C:" por un equipo remoto)
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$salida = Join-Path $env:TEMP 'incidesec-pruebas-gateway.tgz'
$g = Join-Path $repo 'gateway'
& $tar -czf $salida -C (Join-Path $g 'adaptador') incidesec_adaptador.py test_adaptador.py -C (Join-Path $g 'rspamd') incidesec_politicas.lua test_incidesec_politicas.lua -C (Join-Path $g 'rspamd\local.d') metadata_exporter.conf -C (Join-Path $g 'scripts') instalar-politicas.sh instalar-ingesta.sh comprobar-permisos-servicio.sh
if ($LASTEXITCODE -ne 0) { throw "tar fallo ($LASTEXITCODE)" }
Write-Host "Paquete: $salida"
& $tar -tzf $salida
Get-FileHash $salida -Algorithm SHA256 | ForEach-Object { "SHA-256: $($_.Hash.ToLower())" }
