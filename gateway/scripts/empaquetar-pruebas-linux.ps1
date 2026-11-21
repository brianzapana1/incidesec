<#
  Empaqueta, desde Windows, lo necesario para ejecutar las pruebas del adaptador en Ubuntu en un directorio PLANO (p. ej. ~/incidesec-stage):
  adaptador, pruebas, los dos .lua que revisa LuaSintaxisTest, metadata_exporter.conf, los scripts de instalacion/comprobacion y SHA256SUMS
  (huella de cada archivo: en la VM `sha256sum -c SHA256SUMS` demuestra que se instala EXACTAMENTE esta version). No incluye secretos.
  Uso (raiz del repositorio):  .\gateway\scripts\empaquetar-pruebas-linux.ps1
  Despues:  scp $env:TEMP\incidesec-pruebas-gateway.tgz azureuser@<IP>:~/   y en la VM ver docs/pruebas/2026-11-17/PROCEDIMIENTO_INGESTA_CORREO_RETENIDO.md (paso 3).
#>
$ErrorActionPreference = 'Stop'
$tar = Join-Path $env:SystemRoot 'System32\tar.exe'   # bsdtar de Windows (el tar de Git Bash toma "C:" por un equipo remoto)
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$salida = Join-Path $env:TEMP 'incidesec-pruebas-gateway.tgz'
$g = Join-Path $repo 'gateway'
$origen = @(
  'adaptador\incidesec_adaptador.py', 'adaptador\test_adaptador.py',
  'rspamd\incidesec_politicas.lua', 'rspamd\test_incidesec_politicas.lua', 'rspamd\local.d\metadata_exporter.conf',
  'scripts\instalar-politicas.sh', 'scripts\instalar-ingesta.sh', 'scripts\comprobar-permisos-servicio.sh',
  'scripts\instalar-ordenes.sh', 'scripts\activar-ordenes.sh', 'scripts\incidesec-postsuper', 'scripts\incidesec-postcat'
)
$stage = Join-Path $env:TEMP ('incidesec-stage-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $stage | Out-Null
try {
  $sumas = @()
  foreach ($r in $origen) {
    $nombre = Split-Path $r -Leaf
    # LF siempre: un .sh con CRLF falla en Ubuntu
    $texto = [IO.File]::ReadAllText((Join-Path $g $r)) -replace "`r`n", "`n"
    [IO.File]::WriteAllText((Join-Path $stage $nombre), $texto, (New-Object Text.UTF8Encoding($false)))
    $sumas += ((Get-FileHash (Join-Path $stage $nombre) -Algorithm SHA256).Hash.ToLower() + '  ' + $nombre)
  }
  [IO.File]::WriteAllText((Join-Path $stage 'SHA256SUMS'), (($sumas -join "`n") + "`n"), (New-Object Text.UTF8Encoding($false)))
  & $tar -czf $salida -C $stage .
  if ($LASTEXITCODE -ne 0) { throw "tar fallo ($LASTEXITCODE)" }
} finally { Remove-Item -Recurse -Force $stage -ErrorAction SilentlyContinue }
Write-Host "Paquete: $salida"
& $tar -tzf $salida
Get-FileHash $salida -Algorithm SHA256 | ForEach-Object { "SHA-256 del paquete: $($_.Hash.ToLower())" }
