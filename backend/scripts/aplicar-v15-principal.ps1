<#
.SYNOPSIS
  Aplica V15 (retencion preventiva del piloto IA 1) a la base principal incidesec_recon_43r5oi3t. NO SE EJECUTA SIN AUTORIZACION EXPRESA DEL PROPIETARIO.

.DESCRIPTION
  Por defecto es un ENSAYO: ejecuta todas las comprobaciones y la migracion dentro de una transaccion que se REVIERTE (ROLLBACK) y no deja cambios.
  Solo con -Aplicar -Confirmo 'APLICAR V15 A <base>' se hace COMMIT.
  Salvaguardas (si una falla, NO se escribe nada):
   1. Base efectiva == incidesec_recon_43r5oi3t (comparacion exacta) y catalogo previo == 53/669/149/176/34/14 (es decir: V13 y V14 presentes; V15 no cambia el catalogo).
   2. Respaldo NUEVO tomado por este script (pg_dump -Fc) FUERA del repositorio, legible con pg_restore --list, con SHA-256.
   3. SQL = backend\sql\propuestas\V15__retencion_preventiva_piloto_PROPUESTA.sql: exactamente un BEGIN; y un COMMIT; (una transaccion), sin DELETE/UPDATE/TRUNCATE de datos.
   4. psql con ON_ERROR_STOP: un error aborta la transaccion completa.
   5. Verificacion posterior: catalogo 53/669/149/176/34/14, filas existentes sin cambio (conteo por tabla), check3 ampliada.
  Reversa: ver el encabezado de V15__retencion_preventiva_piloto_PROPUESTA.sql.
  Antes de ejecutarlo con -Aplicar: detener el backend (un solo reinicio agrupado con escenario-actualizar.ps1) o aceptar un breve bloqueo (lock_timeout 10 s).
  Las contrasenas salen de INCIDESEC_TEST_DB_PASSWORD (misma instancia y usuario); nunca se imprimen.
#>
param([switch]$Aplicar, [string]$Confirmo = '', [string]$PgBin = 'D:\Program Files\bin', [string]$Base = 'incidesec_recon_43r5oi3t')
$ErrorActionPreference = 'Stop'
$repo = (& git -C $PSScriptRoot rev-parse --show-toplevel).Trim()
$archivo = Join-Path $repo 'backend\sql\propuestas\V15__retencion_preventiva_piloto_PROPUESTA.sql'
$psql = Join-Path $PgBin 'psql.exe'
# La unica excepcion es la copia desechable del ensayo (incidesec_recon_ensayo15), para probar este MISMO script sin tocar la principal.
if ($Base -cne 'incidesec_recon_43r5oi3t' -and $Base -cne 'incidesec_recon_ensayo15') { throw 'Este script solo opera sobre incidesec_recon_43r5oi3t.' }
if ($Aplicar -and $Confirmo -cne "APLICAR V15 A $Base") { throw "Para -Aplicar escriba exactamente: -Confirmo 'APLICAR V15 A $Base'" }
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta $n (cargue entorno-pruebas.ps1)." } }
# S107.7: PGOPTIONS HEREDADO de la ventana (p. ej. '-c default_transaction_read_only=on' que dejaban scripts de consulta) volvia de solo lectura TODAS las conexiones de psql y el DDL fallaba.
# Se guarda el valor anterior, se usa un valor LOCAL a este proceso sin default_transaction_read_only y se RESTAURA en finally. No se altera ninguna configuracion de PostgreSQL (nada de ALTER SYSTEM/ROLE/DATABASE).
$pgoptPrevio = $env:PGOPTIONS; $pgpassPrevio = $env:PGPASSWORD
$env:PGOPTIONS = '-c client_min_messages=warning'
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
    # Aptitud para ESCRIBIR (todo se comprueba antes de tocar nada): servidor primario, sin solo lectura por defecto ni en la transaccion, y propietario/rol del objeto.
    if ((Q 'select pg_is_in_recovery()') -ne 'f') { throw 'El servidor esta en recuperacion (solo lectura): no se puede aplicar.' }
    if ((Q 'show default_transaction_read_only') -ne 'off') { throw "La conexion sigue en solo lectura por defecto (default_transaction_read_only=$(Q 'show default_transaction_read_only')). Revise PGOPTIONS del proceso: '$env:PGOPTIONS'." }
    if ((& $psql -h localhost -p 5432 -U $u -d $Base -X -A -t -c 'begin; show transaction_read_only; rollback;' | Select-Object -First 2 | Out-String) -notmatch 'off') { throw 'La transaccion de escritura no es de lectura-escritura.' }
    if ((Q "select pg_has_role(current_user, c.relowner, 'USAGE') from pg_class c where c.oid = 'public.evaluaciones_correo'::regclass") -ne 't') { throw 'El usuario no es propietario (ni miembro del rol propietario) de evaluaciones_correo: no puede alterar su restriccion.' }
    Write-Host '   Escritura posible: servidor primario, lectura-escritura y permisos sobre evaluaciones_correo.'
    $previo = Q $catalogo; Write-Host "   catalogo = $previo"
    if ($previo -ne '53/669/149/176/34/14') { throw 'El catalogo previo no es el esperado (53/669/149/176/34/14): falta V13/V14 u otro cambio. Abortado.' }
    $filas = Q $conteos
    if ((Q "select to_regclass('public.perfiles_riesgo') is not null and to_regclass('public.riesgos_registro') is not null") -ne 't') { throw 'Faltan V12/V13 (perfiles_riesgo / riesgos_registro). Abortado.' }
    $defPrevia = Q "select pg_get_constraintdef(oid) from pg_constraint where conname='evaluaciones_correo_check3'"
    if ($defPrevia -notmatch 'POLITICA_RETENER') { throw 'Falta V14 (check3 sin POLITICA_RETENER). Abortado.' }
    if ($defPrevia -match 'IA1_PHISHING_PILOTO') { throw 'V15 YA esta aplicada (check3 ya admite IA1_PHISHING_PILOTO). No se repite.' }
    Write-Host '   V12, V13 y V14 presentes; V15 ausente.'

    Paso '2. Respaldo nuevo y verificado'
    $dir = Join-Path $env:LOCALAPPDATA 'IncideSec\respaldos'; $dump = Join-Path $dir "$Base-antes-V15-$(Get-Date -Format 'yyyyMMdd-HHmmss').dump"
    if ($dump.StartsWith($repo, [StringComparison]::OrdinalIgnoreCase)) { throw 'El respaldo no puede estar en el repositorio.' }
    & (Join-Path $PgBin 'pg_dump.exe') -h localhost -p 5432 -U $u -d $Base -Fc -f $dump; if ($LASTEXITCODE -ne 0) { throw 'pg_dump fallo.' }
    $lista = & (Join-Path $PgBin 'pg_restore.exe') --list $dump; if ($LASTEXITCODE -ne 0 -or -not $lista) { throw 'El respaldo no es legible.' }
    Write-Host "   $(Split-Path $dump -Leaf): $((Get-Item $dump).Length) bytes, SHA-256 $((Get-FileHash $dump -Algorithm SHA256).Hash)"

    Paso '3. SQL'
    $t = Get-Content -Raw -LiteralPath $archivo
    if ([regex]::Matches($t, '(?m)^BEGIN;\s*$').Count -ne 1 -or [regex]::Matches($t, '(?m)^COMMIT;\s*$').Count -ne 1) { throw 'El SQL debe tener un unico BEGIN; y un unico COMMIT;.' }
    if ($t -match '(?im)^\s*(DELETE\s+FROM|TRUNCATE|UPDATE)\b') { throw 'El SQL no debe borrar ni modificar datos existentes.' }
    $sqlEjecutar = if ($Aplicar) { $archivo } else { $tmp = Join-Path $env:TEMP 'v15-ensayo.sql'; ($t -replace '(?m)^COMMIT;\s*$', 'ROLLBACK;') | Set-Content -LiteralPath $tmp -Encoding utf8; $tmp }
    Write-Host ("   {0}  ({1})" -f $archivo, $(if ($Aplicar) { 'COMMIT' } else { 'ENSAYO: ROLLBACK' }))

    Paso '4. Ejecucion en UNA transaccion'
    & $psql -h localhost -p 5432 -U $u -d $Base -X -v ON_ERROR_STOP=1 -f $sqlEjecutar | Out-Null; if ($LASTEXITCODE -ne 0) { throw 'La migracion fallo: la transaccion se revirtio, no hay cambios.' }

    Paso '5. Verificacion posterior'
    $despues = Q $catalogo; Write-Host "   catalogo = $despues"
    if ($Aplicar) {
        if ($despues -ne '53/669/149/176/34/14') { throw 'CATALOGO INESPERADO tras aplicar: revise y, si procede, use la reversa documentada.' }
        if ((Q $conteos) -ne $filas) { throw 'ALGUNA FILA EXISTENTE CAMBIO.' }
        if ((Q "select pg_get_constraintdef(oid) from pg_constraint where conname='evaluaciones_correo_check3'") -notmatch 'IA1_PHISHING_PILOTO') { throw 'check3 no fue ampliada.' }
        Write-Host "`nV15 APLICADA. Respaldo: $dump" -ForegroundColor Green
        Write-Host 'Siguiente: escenario-actualizar.ps1 (escenario-entorno.ps1 activa la retencion preventiva decidida si check3 la admite).'
    } else {
        if ($despues -ne $previo) { throw 'El ensayo dejo cambios: no deberia ocurrir.' }
        Write-Host "`nENSAYO CORRECTO: aplica limpia y se revirtio; la base quedo igual ($previo)." -ForegroundColor Green
    }
}
finally { $env:PGOPTIONS = $pgoptPrevio; $env:PGPASSWORD = $pgpassPrevio }
