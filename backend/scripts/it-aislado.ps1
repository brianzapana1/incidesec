<#
.SYNOPSIS
  Ejecuta pruebas de integracion (*IT) de Maven contra una base DESECHABLE incidesec_recon_xxxxxxxx (esquema congelado, BD FINAL), no contra Incidesec_test.

.DESCRIPTION
  Uso (desde backend\, tras cargar .\scripts\entorno-pruebas.ps1 en la misma ventana; el usuario necesita CREATEDB):
      .\scripts\it-aislado.ps1 -Pruebas ChatIT,ChatCalidadRealIT [-Conservar]
  Crea la base, carga 01_ESQUEMA_COMPLETO.sql y 02_DATOS_INICIALES.sql (49 tablas / 37 permisos / 33 triggers), apunta INCIDESEC_TEST_DB_URL a ella solo en
  este proceso, ejecuta `mvn verify -Pintegracion -Dit.test=<pruebas>` y la elimina al final (salvo -Conservar). GuardiaBdPruebas admite esta base.
  NO toca Incidesec_test, incidesec_dev ni el servidor de laboratorio. Las pruebas con Ollama real se omiten solas si el modelo no esta disponible.
  La salida de Maven queda en %LOCALAPPDATA%\IncideSec\it-run\<base>\mvn.log.
#>
param([Parameter(Mandatory)][string[]]$Pruebas, [switch]$Conservar, [string[]]$SqlAdicional = @())
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$psql = if (Test-Path 'D:\Program Files\bin\psql.exe') { 'D:\Program Files\bin\psql.exe' } else { (Get-Command psql -ErrorAction Stop).Source }
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta $n (cargue .\scripts\entorno-pruebas.ps1)." } }
function Sql([string]$db, [string]$q) { & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -A -t -v ON_ERROR_STOP=1 -c $q }

$base = 'incidesec_recon_' + (-join (1..8 | ForEach-Object { 'abcdefghijklmnopqrstuvwxyz0123456789'[(Get-Random -Maximum 36)] }))
if ($base -cnotmatch '^incidesec_recon_[a-z0-9]{8}$') { throw "nombre inesperado $base" }
$salida = Join-Path $env:LOCALAPPDATA "IncideSec\it-run\$base"
New-Item -ItemType Directory -Force $salida | Out-Null
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD; $env:PGOPTIONS = '-c client_min_messages=warning'
$urlAntes = $env:INCIDESEC_TEST_DB_URL; $creada = $false; $codigo = 1
try {
    Write-Host "== Base desechable $base"
    if ((Sql 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$base'") -ne '0') { throw 'la base ya existe' }
    Sql 'postgres' "CREATE DATABASE $base" | Out-Null; $creada = $true
    $oficial = Join-Path $backend 'sql\propuestas\BD FINAL'
    $ErrorActionPreference = 'Continue'   # los NOTICE salen por stderr; el exito se decide por el codigo de salida
    foreach ($f in '01_ESQUEMA_COMPLETO.sql', '02_DATOS_INICIALES.sql') { & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $base -X -q -v ON_ERROR_STOP=1 -f (Join-Path $oficial $f) *> $null; if ($LASTEXITCODE -ne 0) { throw "fallo $f" } }
    $ErrorActionPreference = 'Stop'
    $cat = Sql $base "SELECT (SELECT count(*) FROM pg_tables WHERE schemaname='public')||'/'||(SELECT count(*) FROM permisos)||'/'||(SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal)"
    if ($cat -ne '49/37/33') { throw "catalogo inesperado $cat" }
    Write-Host "   tablas/permisos/triggers = $cat"
    # -SqlAdicional: SQL aprobado solo para ensayo (p. ej. sql\propuestas\V12__perfiles_riesgo.sql); se aplica UNICAMENTE en esta base desechable, una transaccion cada uno
    foreach ($extra in $SqlAdicional) {
        $ruta = if ([IO.Path]::IsPathRooted($extra)) { $extra } else { Join-Path $backend $extra }
        $ErrorActionPreference = 'Continue'; & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $base -X -q -v ON_ERROR_STOP=1 -1 -f $ruta *> $null; $ok = $LASTEXITCODE; $ErrorActionPreference = 'Stop'
        if ($ok -ne 0) { throw "fallo al aplicar $ruta en la base desechable" }
        Write-Host "   SQL adicional aplicado (solo en $base): $(Split-Path $ruta -Leaf)"
    }
    $env:INCIDESEC_TEST_DB_URL = "jdbc:postgresql://localhost:5432/$base"
    $env:INCIDESEC_PLATAFORMA_TMP_URL = $env:INCIDESEC_TEST_DB_URL   # PlataformaBdTemporalIT acepta bases incidesec_recon_*; sin esta variable se omite sola (0 pruebas)
    Write-Host "== mvn verify -Pintegracion -Dit.test=$($Pruebas -join ',')"
    Push-Location $backend
    try {
        $ErrorActionPreference = 'Continue'
        & mvn -B -ntp verify -Pintegracion "-Dit.test=$($Pruebas -join ',')" "-DfailIfNoSpecifiedTests=false" "-Dsurefire.failIfNoSpecifiedTests=false" *> (Join-Path $salida 'mvn.log')
        $codigo = $LASTEXITCODE; $ErrorActionPreference = 'Stop'
    } finally { Pop-Location }
    Get-Content (Join-Path $salida 'mvn.log') | Select-String 'Tests run:|BUILD|ERROR\]' | Select-Object -Last 12 | ForEach-Object { $_.Line }
    Write-Host "   mvn termino con codigo $codigo; registro en $(Join-Path $salida 'mvn.log')"
} finally {
    $env:INCIDESEC_TEST_DB_URL = $urlAntes
    Remove-Item Env:INCIDESEC_PLATAFORMA_TMP_URL -ErrorAction SilentlyContinue
    if ($creada -and -not $Conservar) { Start-Sleep 3; Sql 'postgres' "DROP DATABASE `"$base`"" | Out-Null; Write-Host "   base $base eliminada" }
}
exit $codigo
