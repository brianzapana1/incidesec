<#
.SYNOPSIS
  Aplica V13 + V14 AGRUPADAS a la base principal incidesec_recon_43r5oi3t. NO SE EJECUTA SIN AUTORIZACION EXPRESA DEL PROPIETARIO.

.DESCRIPTION
  Por defecto es un ENSAYO: ejecuta todas las comprobaciones y la migracion dentro de una transaccion que se REVIERTE (ROLLBACK) y no deja cambios.
  Solo con -Aplicar -Confirmo 'APLICAR V13+V14 A incidesec_recon_43r5oi3t' se hace COMMIT.
  Salvaguardas (si una falla, NO se escribe nada):
   1. Base efectiva == incidesec_recon_43r5oi3t (comparacion exacta) y catalogo previo == 50/613/131/162/33/13 (es decir: V12 presente, V13/V14 ausentes).
   2. Respaldo NUEVO tomado por este script (pg_dump -Fc) FUERA del repositorio, legible con pg_restore --list, con SHA-256.
   3. SQL = backend\sql\propuestas\V13_V14__agrupada_PROPUESTA.sql: exactamente un BEGIN; y un COMMIT; (una transaccion), sin DELETE/UPDATE/TRUNCATE de datos.
   4. psql con ON_ERROR_STOP: un error aborta la transaccion completa.
   5. Verificacion posterior: catalogo 53/669/149/176/34/14, filas existentes sin cambio (conteo por tabla), check3 ampliada.
  Reversa: ver docs/estado/SOLICITUD_V13_V14_PRINCIPAL_2026-12-07.md (V14 ROLLBACK y V13 ROLLBACK; la de V13 destruye el registro de riesgos que se haya guardado: exportarlo antes).
  Antes de ejecutarlo con -Aplicar: detener el backend (un solo reinicio agrupado con escenario-actualizar.ps1) o aceptar un breve bloqueo (lock_timeout 10 s).
  Las contrasenas salen de INCIDESEC_TEST_DB_PASSWORD (misma instancia y usuario); nunca se imprimen.
#>
param([switch]$Aplicar, [string]$Confirmo = '', [string]$PgBin = 'D:\Program Files\bin', [string]$Base = 'incidesec_recon_43r5oi3t')
$ErrorActionPreference = 'Stop'
$repo = (& git -C $PSScriptRoot rev-parse --show-toplevel).Trim()
$archivo = Join-Path $repo 'backend\sql\propuestas\V13_V14__agrupada_PROPUESTA.sql'
$psql = Join-Path $PgBin 'psql.exe'
if ($Base -cne 'incidesec_recon_43r5oi3t') { throw 'Este script solo opera sobre incidesec_recon_43r5oi3t.' }
if ($Aplicar -and $Confirmo -cne 'APLICAR V13+V14 A incidesec_recon_43r5oi3t') { throw "Para -Aplicar escriba exactamente: -Confirmo 'APLICAR V13+V14 A incidesec_recon_43r5oi3t'" }
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta $n (cargue entorno-pruebas.ps1)." } }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$u = $env:INCIDESEC_TEST_DB_USER
function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }
function Q($q) { $r = & $psql -h localhost -p 5432 -U $u -d $Base -X -A -t -c $q; if ($LASTEXITCODE -ne 0) { throw 'psql fallo.' }; ($r -join "`n").Trim() }
$catalogo = @"
select (select count(*) from information_schema.tables where table_schema='public' and table_type='BASE TABLE') || '/' ||
(select count(*) from information_schema.columns where table_schema='public') || '/' ||
(select count(*) from pg_constraint c join pg_namespace n on n.oid=c.connamespace where n.nspname='public' and c.contype='f') || '/' ||
(select count(*) from pg_indexes where schemaname='public') || '/' ||
(select count(*) from pg_trigger t join pg_class c on c.oid=t.tgrelid join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and not t.tgisinternal) || '/' ||
(select count(*) from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public')
"@
$conteos = "select string_agg(relname || '=' || (xpath('/row/c/text()', query_to_xml('select count(*) as c from public.' || quote_ident(relname), false, true, '')))[1]::text, ',' order by relname) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relkind='r'"
try {
    Paso '1. Identidad y estado previo'
    if ((Q 'select current_database()') -cne $Base) { throw 'Base inesperada.' }
    $previo = Q $catalogo; Write-Host "   catalogo = $previo"
    if ($previo -ne '50/613/131/162/33/13') { throw 'El catalogo previo no es el esperado (50/613/131/162/33/13): V13 podria estar ya aplicada u otro cambio. Abortado.' }
    $filas = Q $conteos

    Paso '2. Respaldo nuevo y verificado'
    $dir = Join-Path $env:LOCALAPPDATA 'IncideSec\respaldos'; $dump = Join-Path $dir "$Base-antes-V13V14-$(Get-Date -Format 'yyyyMMdd-HHmmss').dump"
    if ($dump.StartsWith($repo, [StringComparison]::OrdinalIgnoreCase)) { throw 'El respaldo no puede estar en el repositorio.' }
    & (Join-Path $PgBin 'pg_dump.exe') -h localhost -p 5432 -U $u -d $Base -Fc -f $dump; if ($LASTEXITCODE -ne 0) { throw 'pg_dump fallo.' }
    $lista = & (Join-Path $PgBin 'pg_restore.exe') --list $dump; if ($LASTEXITCODE -ne 0 -or -not $lista) { throw 'El respaldo no es legible.' }
    Write-Host "   $(Split-Path $dump -Leaf): $((Get-Item $dump).Length) bytes, SHA-256 $((Get-FileHash $dump -Algorithm SHA256).Hash)"

    Paso '3. SQL'
    $t = Get-Content -Raw -LiteralPath $archivo
    if ([regex]::Matches($t, '(?m)^BEGIN;\s*$').Count -ne 1 -or [regex]::Matches($t, '(?m)^COMMIT;\s*$').Count -ne 1) { throw 'El SQL debe tener un unico BEGIN; y un unico COMMIT;.' }
    if ($t -match '(?im)^\s*(DELETE\s+FROM|TRUNCATE|UPDATE)\b') { throw 'El SQL no debe borrar ni modificar datos existentes.' }
    $sqlEjecutar = if ($Aplicar) { $archivo } else { $tmp = Join-Path $env:TEMP 'v13v14-ensayo.sql'; ($t -replace '(?m)^COMMIT;\s*$', 'ROLLBACK;') | Set-Content -LiteralPath $tmp -Encoding utf8; $tmp }
    Write-Host ("   {0}  ({1})" -f $archivo, $(if ($Aplicar) { 'COMMIT' } else { 'ENSAYO: ROLLBACK' }))

    Paso '4. Ejecucion en UNA transaccion'
    & $psql -h localhost -p 5432 -U $u -d $Base -X -v ON_ERROR_STOP=1 -f $sqlEjecutar | Out-Null; if ($LASTEXITCODE -ne 0) { throw 'La migracion fallo: la transaccion se revirtio, no hay cambios.' }

    Paso '5. Verificacion posterior'
    $despues = Q $catalogo; Write-Host "   catalogo = $despues"
    if ($Aplicar) {
        if ($despues -ne '53/669/149/176/34/14') { throw 'CATALOGO INESPERADO tras aplicar: revise y, si procede, use la reversa documentada.' }
        $nuevas = "'riesgos_registro','controles_riesgo','riesgo_incidente'"
        if ((Q ($conteos -replace "c.relkind='r'", "c.relkind='r' and relname not in ($nuevas)")) -ne $filas) { throw 'ALGUNA FILA EXISTENTE CAMBIO.' }
        if ((Q "select pg_get_constraintdef(oid) from pg_constraint where conname='evaluaciones_correo_check3'") -notmatch 'POLITICA_RETENER') { throw 'check3 no fue ampliada.' }
        Write-Host "`nV13 + V14 APLICADAS. Respaldo: $dump" -ForegroundColor Green
        Write-Host 'Siguiente: un solo reinicio agrupado (escenario-actualizar.ps1) y, solo despues, activar incidesec.correo.evaluacion.retencion-por-politica-decide=true.'
    } else {
        if ($despues -ne $previo) { throw 'El ensayo dejo cambios: no deberia ocurrir.' }
        Write-Host "`nENSAYO CORRECTO: aplica limpia y se revirtio; la base quedo igual ($previo)." -ForegroundColor Green
    }
}
finally { Remove-Item Env:\PGPASSWORD -ErrorAction SilentlyContinue }
