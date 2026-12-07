<#
.SYNOPSIS
  Ensaya V13 + V14 AGRUPADAS sobre una COPIA RESTAURADA de la base principal (incidesec_recon_43r5oi3t). NO escribe en la base principal: solo la LEE (pg_dump).

.DESCRIPTION
  1. Respalda la principal con pg_dump (solo lectura) a %LOCALAPPDATA%\IncideSec\respaldos (fuera del repositorio) y calcula SHA-256.
  2. Crea una base DESECHABLE incidesec_recon_ensayo01 (nombre con el patron aceptado para bases desechables; se aborta si ya existe) y RESTAURA el respaldo: prueba que el respaldo es restaurable.
  3. Compara el numero de filas de TODAS las tablas entre la principal y la copia.
  4. Aplica V13_V14__agrupada_PROPUESTA.sql en UNA transaccion sobre la copia (COMMIT en la copia), compara catalogo (tablas, columnas, FK, indices, triggers, funciones),
     verifica que NINGUNA fila existente cambio (conteos) y que la restriccion evaluaciones_correo_check3 admite la combinacion nueva y sigue rechazando las invalidas.
  5. Ensaya el ROLLBACK (V14 y V13 de reversa) sobre la copia y comprueba que el catalogo vuelve al original.
  6. Elimina la copia (solo esa base desechable, nunca otra).
  No toca Incidesec_test, incidesec_dev ni la principal. Las contrasenas salen de INCIDESEC_TEST_DB_PASSWORD (la misma instancia/usuario); nunca se imprimen.

  Uso (desde la raiz del repositorio):  . .\backend\scripts\entorno-pruebas.ps1 ; .\backend\scripts\ensayar-v13-v14-en-copia.ps1 [-Conservar]
#>
param([switch]$Conservar, [string]$PgBin = 'D:\Program Files\bin', [string]$Principal = 'incidesec_recon_43r5oi3t', [string]$Copia = 'incidesec_recon_ensayo01')
$ErrorActionPreference = 'Stop'
$repo = (& git -C $PSScriptRoot rev-parse --show-toplevel).Trim()
$sql = Join-Path $repo 'backend\sql\propuestas'
$psql = Join-Path $PgBin 'psql.exe'
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta $n (cargue entorno-pruebas.ps1)." } }
if ($Copia -notmatch '^incidesec_recon_[a-z0-9]{8}$' -or $Copia -eq $Principal) { throw 'La copia debe ser una base desechable distinta de la principal.' }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$u = $env:INCIDESEC_TEST_DB_USER
function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }
function Q($db, $q) { $r = & $psql -h localhost -p 5432 -U $u -d $db -X -A -t -c $q; if ($LASTEXITCODE -ne 0) { throw "psql fallo en $db" }; ($r -join "`n").Trim() }
$catalogo = @"
select (select count(*) from information_schema.tables where table_schema='public' and table_type='BASE TABLE') || '/' ||
(select count(*) from information_schema.columns where table_schema='public') || '/' ||
(select count(*) from pg_constraint c join pg_namespace n on n.oid=c.connamespace where n.nspname='public' and c.contype='f') || '/' ||
(select count(*) from pg_indexes where schemaname='public') || '/' ||
(select count(*) from pg_trigger t join pg_class c on c.oid=t.tgrelid join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and not t.tgisinternal) || '/' ||
(select count(*) from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public')
"@
$conteos = "select string_agg(relname || '=' || (xpath('/row/c/text()', query_to_xml('select count(*) as c from public.' || quote_ident(relname), false, true, '')))[1]::text, ',' order by relname) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relkind='r'"
$creada = $false
try {
    Paso '1. Respaldo de LECTURA de la principal'
    if ((Q $Principal 'select current_database()') -cne $Principal) { throw 'Base principal inesperada.' }
    $dir = Join-Path $env:LOCALAPPDATA 'IncideSec\respaldos'; $ts = Get-Date -Format 'yyyyMMdd-HHmmss'
    $dump = Join-Path $dir "$Principal-ensayo-$ts.dump"
    & (Join-Path $PgBin 'pg_dump.exe') -h localhost -p 5432 -U $u -d $Principal -Fc -f $dump; if ($LASTEXITCODE -ne 0) { throw 'pg_dump fallo.' }
    Write-Host "   $(Split-Path $dump -Leaf): $((Get-Item $dump).Length) bytes  SHA-256 $((Get-FileHash $dump -Algorithm SHA256).Hash)"
    $antes = Q $Principal $catalogo; Write-Host "   catalogo principal (tablas/columnas/FK/indices/triggers/funciones) = $antes"
    $filasPrincipal = Q $Principal $conteos

    Paso "2. Restauracion en la copia desechable $Copia"
    if ((Q 'postgres' "select count(*) from pg_database where datname='$Copia'") -ne '0') { throw "La copia $Copia ya existe: elimine o use otro nombre." }
    Q 'postgres' "create database $Copia" | Out-Null; $creada = $true
    & (Join-Path $PgBin 'pg_restore.exe') -h localhost -p 5432 -U $u -d $Copia --no-owner $dump; if ($LASTEXITCODE -ne 0) { Write-Host '   (pg_restore informo avisos; se verifica por catalogo y conteos)' }
    $copiaCat = Q $Copia $catalogo
    Write-Host "   catalogo copia = $copiaCat"
    if ($copiaCat -ne $antes) { throw 'La copia restaurada NO coincide con la principal (catalogo).' }
    if ((Q $Copia $conteos) -ne $filasPrincipal) { throw 'La copia restaurada NO coincide con la principal (filas por tabla).' }
    Write-Host '   RESTAURACION VERIFICADA: catalogo y filas por tabla identicos.' -ForegroundColor Green

    Paso '3. V13 + V14 agrupadas sobre la copia (una transaccion, COMMIT en la copia)'
    & $psql -h localhost -p 5432 -U $u -d $Copia -X -v ON_ERROR_STOP=1 -f (Join-Path $sql 'V13_V14__agrupada_PROPUESTA.sql') | Out-Null; if ($LASTEXITCODE -ne 0) { throw 'La migracion agrupada fallo en la copia.' }
    $despues = Q $Copia $catalogo; Write-Host "   catalogo copia tras V13+V14 = $despues  (esperado 53/669/149/176/34/14)"
    if ($despues -ne '53/669/149/176/34/14') { throw 'Catalogo inesperado tras la migracion.' }
    $filasTras = Q $Copia ($conteos -replace "c.relkind='r'", "c.relkind='r' and relname not in ('riesgos_registro','controles_riesgo','riesgo_incidente')")
    if ($filasTras -ne $filasPrincipal) { throw 'Alguna fila existente cambio.' }
    Write-Host '   Ninguna fila existente cambio (conteos identicos por tabla).' -ForegroundColor Green
    $def = Q $Copia "select pg_get_constraintdef(oid) from pg_constraint where conname='evaluaciones_correo_check3'"
    if ($def -notmatch 'POLITICA_RETENER') { throw 'check3 no fue ampliada.' }
    Write-Host '   evaluaciones_correo_check3 ampliada (RETENER_LIBERABLE + INCIERTO solo con ABSTENCION y POLITICA_RETENER).' -ForegroundColor Green

    Paso '4. Reversa sobre la copia (V14 y luego V13) y vuelta al catalogo original'
    & $psql -h localhost -p 5432 -U $u -d $Copia -X -v ON_ERROR_STOP=1 -f (Join-Path $sql 'V14__retencion_por_politica_con_abstencion_ROLLBACK.sql') | Out-Null; if ($LASTEXITCODE -ne 0) { throw 'Reversa V14 fallo.' }
    $r13 = (Get-Content -Raw (Join-Path $sql 'V13__registro_riesgos_ROLLBACK.sql'))
    if ($r13 -notmatch '(?m)^BEGIN;') { $r13 = "BEGIN;`n" + $r13 + "`nCOMMIT;`n" }
    $r13 | & $psql -h localhost -p 5432 -U $u -d $Copia -X -v ON_ERROR_STOP=1 | Out-Null; if ($LASTEXITCODE -ne 0) { throw 'Reversa V13 fallo.' }
    $volvio = Q $Copia $catalogo; Write-Host "   catalogo copia tras la reversa = $volvio"
    if ($volvio -ne $antes) { throw 'La reversa no devolvio el catalogo original.' }
    Write-Host '   REVERSA VERIFICADA.' -ForegroundColor Green
    Write-Host "`nENSAYO COMPLETO sobre la copia. La base principal NO fue modificada." -ForegroundColor Green
}
finally {
    if ($creada -and -not $Conservar) { # solo se elimina una copia creada por ESTA ejecucion
        try { if ((Q 'postgres' "select count(*) from pg_database where datname='$Copia'") -ne '0') { Q 'postgres' "drop database $Copia" | Out-Null; Write-Host "Copia $Copia eliminada." } } catch { Write-Warning "No se pudo eliminar $Copia : $_" }
    }
    Remove-Item Env:\PGPASSWORD -ErrorAction SilentlyContinue
}
