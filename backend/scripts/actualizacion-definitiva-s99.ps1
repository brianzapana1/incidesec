<#
.SYNOPSIS
  Actualizacion DEFINITIVA agrupada del escenario local (S99): V13+V14 en la base principal -> UN reinicio del backend con retencion-por-politica-decide=true -> verificacion.
  La frase de confirmacion la escribe EL PROPIETARIO (se reenvia sin cambios a aplicar-v13-v14-principal.ps1; este script no la contiene ni la omite).

.DESCRIPTION
  Uso (PowerShell, raiz del repositorio, tras `git pull --ff-only`):
      . .\backend\scripts\entorno-pruebas.ps1
      .\backend\scripts\actualizacion-definitiva-s99.ps1 -Confirmo 'APLICAR V13+V14 A incidesec_recon_43r5oi3t'
  Pasos (se detiene en el primero que falla; nada posterior se ejecuta):
   0. verificar-escenario-s99.ps1 (solo lectura): el backend usa SOLO la principal y el catalogo es el base 50/613/131/162/33/13 (o 53/669/149/176/34/14 si ya se aplico: entonces se omite el paso 1).
   1. aplicar-v13-v14-principal.ps1 -Aplicar -Confirmo <frase>: respaldo nuevo + SHA-256 + pg_restore --list, UNA transaccion, verificacion de catalogo y de filas. Aborta sin cambios si algo falla.
   2. escenario-actualizar.ps1 -ConRetencionPorPolitica: respaldo, compila, reinicia SOLO el backend 18090 (sin tocar React, FastAPI, SMTP ni el tunel ssh) con la propiedad activa (exige V14).
   3. verificar-escenario-s99.ps1: PID, JAR, SHA-256, commit, base usada, catalogo, servicios.
  No toca Incidesec_test, incidesec_dev, el tunel SSH, la cola SMTP ni procesos ajenos. No usa -ConV12.
  Si el paso 1 ya se aplico antes y solo falta reiniciar, ejecute directamente:  .\backend\scripts\escenario-actualizar.ps1 -ConRetencionPorPolitica
#>
param([Parameter(Mandatory)][string]$Confirmo)
$ErrorActionPreference = 'Stop'
$s = $PSScriptRoot
function Paso($t) { Write-Host "`n########## $t" -ForegroundColor Cyan }
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta ${n}: ejecute antes . .\backend\scripts\entorno-pruebas.ps1" } }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$psql = 'D:\Program Files\bin\psql.exe'
$cat = (& $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d incidesec_recon_43r5oi3t -X -A -t -c "select (select count(*) from information_schema.tables where table_schema='public' and table_type='BASE TABLE') || '/' || (select count(*) from information_schema.columns where table_schema='public')").Trim()

Paso '0. Verificacion previa (solo lectura)'
& (Join-Path $s 'verificar-escenario-s99.ps1') | Out-Host
if ($cat -eq '50/613') {
    Paso '1. V13 + V14 sobre la base principal'
    & (Join-Path $s 'aplicar-v13-v14-principal.ps1') -Aplicar -Confirmo $Confirmo
    if ($LASTEXITCODE -ne 0 -and $null -ne $LASTEXITCODE) { throw 'La migracion no se aplico: se detiene la actualizacion (la base no fue modificada).' }
} elseif ($cat -eq '53/669') { Write-Host 'V13+V14 ya estan aplicadas: se omite el paso 1.' }
else { throw "Catalogo inesperado ($cat tablas/columnas): no se continua." }

Paso '2. Un unico reinicio del backend con retencion-por-politica-decide=true'
& (Join-Path $s 'escenario-actualizar.ps1') -ConRetencionPorPolitica

Paso '3. Verificacion final'
& (Join-Path $s 'verificar-escenario-s99.ps1')
exit $LASTEXITCODE
