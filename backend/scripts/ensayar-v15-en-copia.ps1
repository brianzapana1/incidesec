<#
.SYNOPSIS
  Ensaya V15 (retencion preventiva del piloto IA 1) sobre una COPIA RESTAURADA de la base principal (incidesec_recon_43r5oi3t). NO escribe en la base principal: solo la LEE (pg_dump).

.DESCRIPTION
  1. Respalda la principal con pg_dump (solo lectura) a %LOCALAPPDATA%\IncideSec\respaldos (fuera del repositorio) y calcula SHA-256.
  2. Crea una base DESECHABLE incidesec_recon_ensayo15 (nombre con el patron aceptado para bases desechables; se aborta si ya existe) y RESTAURA el respaldo: prueba que el respaldo es restaurable.
  3. Compara el numero de filas de TODAS las tablas entre la principal y la copia.
  4. Aplica V13_V14__agrupada_PROPUESTA.sql en UNA transaccion sobre la copia (COMMIT en la copia), compara catalogo (tablas, columnas, FK, indices, triggers, funciones),
     verifica que NINGUNA fila existente cambio (conteos) y que la restriccion evaluaciones_correo_check3 admite la combinacion nueva y sigue rechazando las invalidas.
  5. Ensaya el ROLLBACK (V14 y V13 de reversa) sobre la copia y comprueba que el catalogo vuelve al original.
  6. Elimina la copia (solo esa base desechable, nunca otra).
  No toca Incidesec_test, incidesec_dev ni la principal. Las contrasenas salen de INCIDESEC_TEST_DB_PASSWORD (la misma instancia/usuario); nunca se imprimen.

  Uso (desde la raiz del repositorio):  . .\backend\scripts\entorno-pruebas.ps1 ; .\backend\scripts\ensayar-v13-v14-en-copia.ps1 [-Conservar]
#>
param([switch]$Conservar, [string]$PgBin = 'D:\Program Files\bin', [string]$Principal = 'incidesec_recon_43r5oi3t', [string]$Copia = 'incidesec_recon_ensayo15')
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
    $dump = Join-Path $dir "$Principal-ensayoV15-$ts.dump"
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

    Paso '3. V15 sobre la copia (una transaccion, COMMIT en la copia)'
    $def0 = Q $Copia "select pg_get_constraintdef(oid) from pg_constraint where conname='evaluaciones_correo_check3'"
    if ($def0 -match 'IA1_PHISHING_PILOTO') { throw 'La copia ya tiene V15.' }
    & $psql -h localhost -p 5432 -U $u -d $Copia -X -v ON_ERROR_STOP=1 -f (Join-Path $sql 'V15__retencion_preventiva_piloto_PROPUESTA.sql') | Out-Null; if ($LASTEXITCODE -ne 0) { throw 'V15 fallo en la copia.' }
    if ((Q $Copia $catalogo) -ne $antes) { throw 'V15 cambio el catalogo (no deberia).' }
    if ((Q $Copia $conteos) -ne $filasPrincipal) { throw 'Alguna fila existente cambio.' }
    Write-Host '   Catalogo y filas por tabla sin cambios; check3 ampliada.' -ForegroundColor Green

    Paso '4. Comportamiento de check3 sobre datos reales de la copia (todo dentro de transacciones que se revierten)'
    $prueba = @'
DO $t$
DECLARE r record; ok1 boolean := false; mal1 boolean := false; mal2 boolean := false; mal3 boolean := false;
BEGIN
  SELECT id INTO r FROM evaluaciones_correo WHERE estado = 'INCIERTA' AND veredicto IS NULL LIMIT 1;
  IF r.id IS NULL THEN RAISE NOTICE 'SIN_FILA_INCIERTA'; RETURN; END IF;
  BEGIN  -- (INCIERTO, RETENER_LIBERABLE) con motivo IA1_PHISHING_PILOTO: ADMITIDO
    UPDATE evaluaciones_correo SET estado='DECIDIDA', veredicto='RETENER_LIBERABLE', categoria='INCIERTO', motivos='["IA1_PHISHING_PILOTO"]'::jsonb, version_motor=coalesce(version_motor,'motor-correo-v2'), decidida_at=coalesce(decidida_at,now()), gateway_estado='PENDIENTE' WHERE id=r.id;
    ok1 := true; RAISE EXCEPTION 'revertir' USING ERRCODE='P0001';
  EXCEPTION WHEN SQLSTATE 'P0001' THEN NULL; WHEN check_violation THEN ok1 := false; END;
  BEGIN  -- motivo cualquiera: RECHAZADO
    UPDATE evaluaciones_correo SET estado='DECIDIDA', veredicto='RETENER_LIBERABLE', categoria='INCIERTO', motivos='["OTRO_MOTIVO"]'::jsonb, version_motor=coalesce(version_motor,'motor-correo-v2'), decidida_at=coalesce(decidida_at,now()), gateway_estado='PENDIENTE' WHERE id=r.id;
    RAISE EXCEPTION 'revertir' USING ERRCODE='P0001';
  EXCEPTION WHEN check_violation THEN mal1 := true; WHEN SQLSTATE 'P0001' THEN NULL; END;
  BEGIN  -- ENTREGAR con INCIERTO: RECHAZADO (la incertidumbre nunca entrega)
    UPDATE evaluaciones_correo SET estado='DECIDIDA', veredicto='ENTREGAR', categoria='INCIERTO', motivos='["IA1_PHISHING_PILOTO"]'::jsonb, version_motor=coalesce(version_motor,'motor-correo-v2'), decidida_at=coalesce(decidida_at,now()), gateway_estado='PENDIENTE' WHERE id=r.id;
    RAISE EXCEPTION 'revertir' USING ERRCODE='P0001';
  EXCEPTION WHEN check_violation THEN mal2 := true; WHEN SQLSTATE 'P0001' THEN NULL; END;
  BEGIN  -- BLOQUEAR con INCIERTO: RECHAZADO
    UPDATE evaluaciones_correo SET estado='DECIDIDA', veredicto='BLOQUEAR', categoria='INCIERTO', motivos='["IA1_PHISHING_PILOTO"]'::jsonb, version_motor=coalesce(version_motor,'motor-correo-v2'), decidida_at=coalesce(decidida_at,now()), gateway_estado='PENDIENTE' WHERE id=r.id;
    RAISE EXCEPTION 'revertir' USING ERRCODE='P0001';
  EXCEPTION WHEN check_violation THEN mal3 := true; WHEN SQLSTATE 'P0001' THEN NULL; END;
  RAISE NOTICE 'RESULTADO admite_pilot=% rechaza_otro_motivo=% rechaza_entregar=% rechaza_bloquear=%', ok1, mal1, mal2, mal3;
END
$t$;
'@
    $eap = $ErrorActionPreference; $ErrorActionPreference = 'Continue'   # psql escribe los NOTICE en stderr
    $sal = $prueba | & $psql -h localhost -p 5432 -U $u -d $Copia -X -v ON_ERROR_STOP=1 2>&1 | Out-String; $ErrorActionPreference = $eap
    Write-Host ($sal.Trim())
    if ($sal -match 'SIN_FILA_INCIERTA') { Write-Warning 'La copia no tiene filas INCIERTA: no se pudo ejercitar la restriccion con datos reales.' }
    elseif ($sal -notmatch 'admite_pilot=t rechaza_otro_motivo=t rechaza_entregar=t rechaza_bloquear=t') { throw 'check3 no se comporta como se espera.' }
    else { Write-Host '   check3 admite SOLO la combinacion nueva y rechaza las demas.' -ForegroundColor Green }

    Paso '5. Reversa SIN filas que dependan de V15 (debe funcionar) y reaplicacion'
    & $psql -h localhost -p 5432 -U $u -d $Copia -X -v ON_ERROR_STOP=1 -f (Join-Path $sql 'V15__retencion_preventiva_piloto_ROLLBACK.sql') | Out-Null; if ($LASTEXITCODE -ne 0) { throw 'Reversa V15 fallo.' }
    if ((Q $Copia "select pg_get_constraintdef(oid) from pg_constraint where conname='evaluaciones_correo_check3'") -match 'IA1_PHISHING_PILOTO') { throw 'La reversa no restauro check3.' }
    Write-Host '   REVERSA VERIFICADA (sin datos V15).' -ForegroundColor Green
    & $psql -h localhost -p 5432 -U $u -d $Copia -X -v ON_ERROR_STOP=1 -f (Join-Path $sql 'V15__retencion_preventiva_piloto_PROPUESTA.sql') | Out-Null; if ($LASTEXITCODE -ne 0) { throw 'Reaplicacion de V15 fallo.' }

    Paso '6. Reversa CON filas V15 reales (PHISHING y SPAM del piloto): debe ABORTAR sin cambios y sin borrar historico (solo en la copia)'
    $persistir = @'
UPDATE evaluaciones_correo SET estado='DECIDIDA', veredicto='RETENER_LIBERABLE', categoria='INCIERTO', motivos='["IA1_PHISHING_PILOTO"]'::jsonb, version_motor=coalesce(version_motor,'motor-correo-v2'), decidida_at=coalesce(decidida_at,now()), gateway_estado='PENDIENTE'
 WHERE id = (SELECT id FROM evaluaciones_correo WHERE estado='INCIERTA' AND veredicto IS NULL ORDER BY creada_at LIMIT 1);
UPDATE evaluaciones_correo SET estado='DECIDIDA', veredicto='RETENER_LIBERABLE', categoria='INCIERTO', motivos='["IA1_SPAM_PILOTO"]'::jsonb, version_motor=coalesce(version_motor,'motor-correo-v2'), decidida_at=coalesce(decidida_at,now()), gateway_estado='PENDIENTE'
 WHERE id = (SELECT id FROM evaluaciones_correo WHERE estado='INCIERTA' AND veredicto IS NULL ORDER BY creada_at LIMIT 1);
'@
    $eap = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    $persistir | & $psql -h localhost -p 5432 -U $u -d $Copia -X -v ON_ERROR_STOP=1 2>&1 | Out-Null
    $conDatos = Q $Copia "select count(*) from evaluaciones_correo where veredicto='RETENER_LIBERABLE' and categoria='INCIERTO' and (motivos ? 'IA1_PHISHING_PILOTO' or motivos ? 'IA1_SPAM_PILOTO')"
    Write-Host "   filas V15 insertadas en la copia: $conDatos"
    if ($conDatos -ne '2') { throw 'No se pudieron crear las 2 filas V15 en la copia (se esperaba 2).' }
    $total0 = Q $Copia 'select count(*) from evaluaciones_correo'
    $salida = & $psql -h localhost -p 5432 -U $u -d $Copia -X -v ON_ERROR_STOP=1 -f (Join-Path $sql 'V15__retencion_preventiva_piloto_ROLLBACK.sql') 2>&1 | Out-String
    $codigoRollback = $LASTEXITCODE
    $ErrorActionPreference = $eap
    if ($codigoRollback -eq 0) { throw 'La reversa NO deberia ejecutarse con filas V15 existentes.' }
    if ($salida -notmatch 'V15 ROLLBACK abortada') { throw "La reversa fallo por otra causa: $salida" }
    if ((Q $Copia "select pg_get_constraintdef(oid) from pg_constraint where conname='evaluaciones_correo_check3'") -notmatch 'IA1_PHISHING_PILOTO') { throw 'check3 cambio pese a la reversa abortada.' }
    if ((Q $Copia 'select count(*) from evaluaciones_correo') -ne $total0) { throw 'cambio el numero de evaluaciones.' }
    Write-Host '   La reversa se NEGO por diseno (hay filas V15), check3 sigue con V15 y no se perdio ninguna fila.' -ForegroundColor Green
    Write-Host '   Recuperacion segura si se quiere dejar de usar V15: apagar incidesec.correo.evaluacion.retencion-preventiva-decide (los correos nuevos vuelven a INCIERTA); la restriccion ampliada es compatible hacia atras y se queda.' -ForegroundColor Yellow
    Write-Host "`nENSAYO COMPLETO sobre la copia. La base principal NO fue modificada." -ForegroundColor Green
}
finally {
    if ($creada -and -not $Conservar) { # solo se elimina una copia creada por ESTA ejecucion
        try { if ((Q 'postgres' "select count(*) from pg_database where datname='$Copia'") -ne '0') { Q 'postgres' "drop database $Copia" | Out-Null; Write-Host "Copia $Copia eliminada." } } catch { Write-Warning "No se pudo eliminar $Copia : $_" }
    }
    Remove-Item Env:\PGPASSWORD -ErrorAction SilentlyContinue
}
