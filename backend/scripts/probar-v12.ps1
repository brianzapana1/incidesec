<#
.SYNOPSIS
  Ensaya V12__perfiles_riesgo.sql (unica excepcion autorizada a D-DB-58) SOLO en una base desechable incidesec_recon_xxxxxxxx: antes/despues/reversa con huellas y conteos.

.DESCRIPTION
  Uso (desde backend\, tras cargar .\scripts\entorno-pruebas.ps1 en la misma ventana; el usuario necesita CREATEDB):
      .\scripts\probar-v12.ps1 [-Conservar]
  1) crea la base y carga BD FINAL (49 tablas); 2) huella exacta y de forma + conteos ANTES; 3) aplica V12 en UNA transaccion; 4) conteos y huellas DESPUES;
  5) aplica la reversa y comprueba que las dos huellas vuelven a ser IDENTICAS a las de antes; 6) reaplica V12. Elimina la base al final salvo -Conservar.
  NO toca Incidesec_test, incidesec_dev ni ningun escenario manual. Salida en %LOCALAPPDATA%\IncideSec\v12-run\<base>\ (resumen.txt).
#>
param([switch]$Conservar)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$psql = if (Test-Path 'D:\Program Files\bin\psql.exe') { 'D:\Program Files\bin\psql.exe' } else { (Get-Command psql -ErrorAction Stop).Source }
$java = 'C:\Program Files\Java\jdk-21\bin\java.exe'
$pg = Get-ChildItem "$env:USERPROFILE\.m2\repository\org\postgresql\postgresql" -Recurse -Filter 'postgresql-*.jar' | Where-Object { $_.Name -notmatch 'sources|javadoc' } | Sort-Object FullName | Select-Object -Last 1
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta $n (cargue .\scripts\entorno-pruebas.ps1)." } }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD; $env:PGOPTIONS = '-c client_min_messages=warning'
function Sql([string]$db, [string]$q) { & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -A -t -v ON_ERROR_STOP=1 -c $q }
function Archivo([string]$db, [string]$f, [switch]$UnaTransaccion) {
    $extra = if ($UnaTransaccion) { @("-1") } else { @() }  # BD FINAL trae su propia transaccion; V12 y su reversa usan SET LOCAL y van en una
    $antesEap = $ErrorActionPreference; $ErrorActionPreference = "Continue"
    & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -q -v ON_ERROR_STOP=1 @extra -f $f *> $null
    $codigo = $LASTEXITCODE; $ErrorActionPreference = $antesEap
    if ($codigo -ne 0) { throw "fallo al aplicar $f" }
}
function Huellas([string]$db, [string]$etiqueta) {
    $env:INCIDESEC_HUELLA_URL = "jdbc:postgresql://localhost:5432/$db"
    $e = (& $java -cp $pg.FullName (Join-Path $backend 'tools\HuellaEsquema.java') (Join-Path $salida "exacta_$etiqueta.txt") 2>&1 | Select-Object -Last 1) -replace 'sha256=', ''
    $f = (& $java -cp $pg.FullName (Join-Path $backend 'tools\HuellaEsquema.java') (Join-Path $salida "forma_$etiqueta.txt") forma 2>&1 | Select-Object -Last 1) -replace 'sha256=', ''
    Remove-Item Env:INCIDESEC_HUELLA_URL
    [pscustomobject]@{ Exacta = $e; Forma = $f }
}
$conteos = @"
SELECT 'tablas=' || (SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND c.relkind='r')
 || ' columnas=' || (SELECT count(*) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND c.relkind='r' AND a.attnum>0 AND NOT a.attisdropped)
 || ' pk=' || (SELECT count(*) FROM pg_constraint WHERE contype='p' AND connamespace='public'::regnamespace)
 || ' fk=' || (SELECT count(*) FROM pg_constraint WHERE contype='f' AND connamespace='public'::regnamespace)
 || ' unique=' || (SELECT count(*) FROM pg_constraint WHERE contype='u' AND connamespace='public'::regnamespace)
 || ' check=' || (SELECT count(*) FROM pg_constraint WHERE contype='c' AND connamespace='public'::regnamespace)
 || ' indices=' || (SELECT count(*) FROM pg_indexes WHERE schemaname='public')
 || ' triggers=' || (SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal)
 || ' funciones=' || (SELECT count(*) FROM pg_proc WHERE pronamespace='public'::regnamespace)
 || ' permisos=' || (SELECT count(*) FROM permisos)
"@

$base = 'incidesec_recon_' + (-join (1..8 | ForEach-Object { 'abcdefghijklmnopqrstuvwxyz0123456789'[(Get-Random -Maximum 36)] }))
if ($base -cnotmatch '^incidesec_recon_[a-z0-9]{8}$') { throw "nombre inesperado $base" }
$salida = Join-Path $env:LOCALAPPDATA "IncideSec\v12-run\$base"
New-Item -ItemType Directory -Force $salida | Out-Null
$v12 = Join-Path $backend 'sql\propuestas\V12__perfiles_riesgo.sql'
$rollback = Join-Path $backend 'sql\propuestas\V12__perfiles_riesgo_ROLLBACK.sql'
$oficial = Join-Path $backend 'sql\propuestas\BD FINAL'
$resumen = [System.Collections.Generic.List[string]]::new()
$creada = $false
try {
    if ((Sql 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$base'") -ne '0') { throw 'la base ya existe' }
    Sql 'postgres' "CREATE DATABASE $base" | Out-Null; $creada = $true
    foreach ($f in '01_ESQUEMA_COMPLETO.sql', '02_DATOS_INICIALES.sql') { Archivo $base (Join-Path $oficial $f) }
    $antes = Huellas $base 'antes'; $cAntes = (Sql $base $conteos).Trim()
    $resumen.Add("BASE $base (desechable)"); $resumen.Add("ANTES   : $cAntes"); $resumen.Add("          exacta=$($antes.Exacta)"); $resumen.Add("          forma =$($antes.Forma)")
    Archivo $base $v12 -UnaTransaccion
    $despues = Huellas $base 'despues'; $cDespues = (Sql $base $conteos).Trim()
    $resumen.Add("DESPUES : $cDespues"); $resumen.Add("          exacta=$($despues.Exacta)"); $resumen.Add("          forma =$($despues.Forma)")
    $resumen.Add("columnas de perfiles_riesgo: " + (Sql $base "SELECT count(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='perfiles_riesgo'").Trim())
    Archivo $base $rollback -UnaTransaccion
    $reversa = Huellas $base 'reversa'
    $resumen.Add("REVERSA : exacta=$($reversa.Exacta)"); $resumen.Add("          forma =$($reversa.Forma)")
    $resumen.Add("REVERSA identica a ANTES: exacta=" + ($reversa.Exacta -eq $antes.Exacta) + " forma=" + ($reversa.Forma -eq $antes.Forma))
    Archivo $base $v12 -UnaTransaccion
    $resumen.Add("REAPLICADA: " + (Sql $base $conteos).Trim())
    $resumen | Set-Content (Join-Path $salida 'resumen.txt') -Encoding utf8
    $resumen
    if ($Conservar) { Write-Host "Base conservada: $base" }
}
finally {
    if ($creada -and -not $Conservar) {
        Sql 'postgres' "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '$base'" | Out-Null
        Sql 'postgres' "DROP DATABASE IF EXISTS $base" | Out-Null
        Write-Host "Base $base eliminada."
    }
}
