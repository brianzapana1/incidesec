<#
  ENSAYO AISLADO de V6 + V7 (precongelacion del modelo de datos). NUNCA toca Incidesec_test, incidesec_dev, staging ni produccion:
  crea una base TEMPORAL con nombre unico incidesec_ensayo_v67_<8 caracteres>, registrada por OID, en el PostgreSQL local de laboratorio.
    .\scripts\ensayo-v6-v7.ps1 Crear       crea la base, instala las 41 tablas, mide el catalogo, aplica V6 (46) y V7 (47) y vuelve a medir
    .\scripts\ensayo-v6-v7.ps1 Revertir    ROLLBACK de V7 y luego de V6 (vuelve a 41) y compara el catalogo con la linea base de 41
    .\scripts\ensayo-v6-v7.ps1 Reaplicar   aplica otra vez V6 y V7 (47) y compara con la medicion de Crear
    .\scripts\ensayo-v6-v7.ps1 Eliminar    elimina SOLO la base registrada y solo si su OID coincide
  Los ROLLBACK son DESTRUCTIVOS (DROP TABLE): aqui se usan en una base desechable; en una base con datos reales solo tras respaldo verificable.
  Deja INCIDESEC_ENSAYO_TMP_URL (y INCIDESEC_PLATAFORMA_TMP_URL) en esta sesion para PrecongelacionBdTemporalIT y PlataformaBdTemporalIT.
  Evidencia: %TEMP%\incidesec-ensayo-v67\catalogo-*.txt. Credenciales: las de entorno-pruebas.ps1 (DPAPI), nunca impresas.
#>
param([Parameter(Mandatory, Position = 0)][ValidateSet('Crear', 'Revertir', 'Reaplicar', 'Eliminar')][string]$Accion, [string]$PgBin = 'D:\Program Files\bin')
$ErrorActionPreference = 'Stop'
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
. (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') *> $null
$ErrorActionPreference = 'Continue'   # los NOTICE de psql llegan por stderr; cada paso comprueba $LASTEXITCODE
if ($env:INCIDESEC_TEST_DB_URL -notmatch '^jdbc:postgresql://(localhost|127\.0\.0\.1):5432/Incidesec_test$') { throw 'ABORTADO: servidor de laboratorio inesperado' }
$dir = Join-Path $env:TEMP 'incidesec-ensayo-v67'
New-Item -ItemType Directory -Force $dir | Out-Null
$registro = Join-Path $dir 'base.txt'   # "nombre oid"
$psql = Join-Path $PgBin 'psql.exe'
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$u = $env:INCIDESEC_TEST_DB_USER
$PROHIBIDAS = @('incidesec_test', 'incidesec_dev', 'incidesec_staging', 'postgres', 'template0', 'template1')
function Q([string]$db, [string]$q) { $r = & $psql -h localhost -p 5432 -U $u -d $db -X -A -t -v ON_ERROR_STOP=1 -c $q; if ($LASTEXITCODE -ne 0) { throw "psql fallo en $db" }; ($r | Out-String).Trim() }
function F([string]$db, [string]$archivo) {
    $o = & $psql -h localhost -p 5432 -U $u -d $db -X -q -v ON_ERROR_STOP=1 -f $archivo 2>&1 | ForEach-Object { "$_" }
    if ($LASTEXITCODE -ne 0) { $o | Select-Object -Last 5 | ForEach-Object { "   $_" }; throw "fallo al aplicar $(Split-Path $archivo -Leaf)" }
    "aplicado $(Split-Path $archivo -Leaf)"
}
function Guardia([string]$db) {
    if ($db -cnotmatch '^incidesec_ensayo_v67_[a-z0-9]{8}$' -or $PROHIBIDAS -contains $db.ToLowerInvariant()) { throw "ABORTADO: '$db' no es una base de ensayo" }
    if ((Q $db 'SELECT current_database()') -cne $db) { throw 'ABORTADO: current_database() inesperada' }
}
function Catalogo([string]$db, [string]$etiqueta) {
    Guardia $db
    $q = @"
SELECT 'tablas=' || (SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind IN ('r','p'))
 || ' columnas=' || (SELECT count(*) FROM information_schema.columns c JOIN information_schema.tables t USING (table_schema, table_name) WHERE c.table_schema='public' AND t.table_type='BASE TABLE')
 || ' fk=' || (SELECT count(*) FROM pg_constraint k JOIN pg_namespace n ON n.oid=k.connamespace WHERE n.nspname='public' AND contype='f')
 || ' unicas=' || (SELECT count(*) FROM pg_constraint k JOIN pg_namespace n ON n.oid=k.connamespace WHERE n.nspname='public' AND contype='u')
 || ' checks=' || (SELECT count(*) FROM pg_constraint k JOIN pg_namespace n ON n.oid=k.connamespace WHERE n.nspname='public' AND contype='c')
 || ' indices=' || (SELECT count(*) FROM pg_indexes WHERE schemaname='public')
 || ' triggers=' || (SELECT count(*) FROM pg_trigger t JOIN pg_class r ON r.oid=t.tgrelid WHERE r.relnamespace='public'::regnamespace AND NOT t.tgisinternal)
 || ' funciones=' || (SELECT count(*) FROM pg_proc WHERE pronamespace='public'::regnamespace)
"@
    $linea = Q $db $q
    $tablas = Q $db "SELECT string_agg(relname, ',' ORDER BY relname) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind IN ('r','p')"
    Set-Content (Join-Path $dir "catalogo-$etiqueta.txt") "$linea`n$tablas" -Encoding utf8
    "catalogo ${etiqueta}: $linea"
}
function Base() { if (-not (Test-Path $registro)) { throw 'No hay base de ensayo registrada (ejecute Crear)' }; (Get-Content $registro).Split(' ') }
function Registrada() {
    $db, $oid = Base
    Guardia $db
    if ((Q 'postgres' "SELECT coalesce((SELECT oid::text FROM pg_database WHERE datname = '$db'), 'ninguna')") -ne $oid) { throw "ABORTADO: el OID de $db no es el registrado" }
    $db
}
$v6 = Join-Path $repo 'backend\sql\propuestas\V6__plataforma_superadmin_PROPUESTA.sql'
$v6r = Join-Path $repo 'backend\sql\propuestas\V6__plataforma_superadmin_ROLLBACK.sql'
$v7 = Join-Path $repo 'backend\sql\propuestas\V7__credenciales_salientes_fuente_PROPUESTA.sql'
$v7r = Join-Path $repo 'backend\sql\propuestas\V7__credenciales_salientes_fuente_ROLLBACK.sql'
try {
    switch ($Accion) {
        'Crear' {
            if (Test-Path $registro) { throw "ABORTADO: ya hay una base de ensayo registrada ($((Get-Content $registro))); eliminela primero" }
            $sufijo = -join ((1..8) | ForEach-Object { 'abcdefghijklmnopqrstuvwxyz0123456789'[(Get-Random -Maximum 36)] })
            $db = "incidesec_ensayo_v67_$sufijo"
            if ((Q 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$db'") -ne '0') { throw "ABORTADO: $db ya existe" }
            Q 'postgres' "CREATE DATABASE $db" | Out-Null
            $oid = Q 'postgres' "SELECT oid FROM pg_database WHERE datname = '$db'"
            Set-Content $registro "$db $oid"
            "creada $db (oid $oid)"
            F $db (Join-Path $repo 'backend\sql\historico\IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql')
            Catalogo $db 'base41'
            F $db $v6; Catalogo $db 'v6'
            F $db $v7; Catalogo $db 'v6v7'
        }
        'Revertir' {
            $db = Registrada
            # 1) la guarda del ROLLBACK debe negarse si hay datos (las pruebas dejaron filas)
            $rechazo = & $psql -h localhost -p 5432 -U $u -d $db -X -q -v ON_ERROR_STOP=1 -f $v7r 2>&1 | ForEach-Object { "$_" }
            if ($LASTEXITCODE -eq 0) { throw 'La guarda del ROLLBACK de V7 NO rechazo una tabla con datos' }
            'guarda de ROLLBACK V7: rechazado con datos (correcto): ' + (($rechazo | Where-Object { $_ -match 'ROLLBACK rechazado' }) -replace '^.*ERROR:\s*', '')
            # 2) solo en esta base desechable se fuerza el rollback destructivo
            $env:PGOPTIONS = '-c incidesec.rollback_destructivo=si'
            try { F $db $v7r; Catalogo $db 'sinV7'; F $db $v6r; Catalogo $db 'revertida41' } finally { Remove-Item Env:PGOPTIONS -ErrorAction SilentlyContinue }
            $a = (Get-Content (Join-Path $dir 'catalogo-base41.txt')) -join "`n"; $b = (Get-Content (Join-Path $dir 'catalogo-revertida41.txt')) -join "`n"
            if ($a -ceq $b) { 'REVERSION IDENTICA a la linea base de 41 tablas' } else { 'DIFERENCIA con la linea base de 41 tablas'; $a; $b }
        }
        'Reaplicar' {
            $db = Registrada
            F $db $v6; F $db $v7; Catalogo $db 'reaplicada'
            $a = (Get-Content (Join-Path $dir 'catalogo-v6v7.txt')) -join "`n"; $b = (Get-Content (Join-Path $dir 'catalogo-reaplicada.txt')) -join "`n"
            if ($a -ceq $b) { 'REAPLICACION IDENTICA a la primera aplicacion (47 tablas)' } else { 'DIFERENCIA con la primera aplicacion'; $a; $b }
        }
        'Eliminar' {
            $db, $oid = Base
            Guardia $db
            $actual = Q 'postgres' "SELECT coalesce((SELECT oid::text FROM pg_database WHERE datname = '$db'), 'ninguna')"
            if ($actual -ne $oid) { "NO se elimino: oid actual $actual distinto del registrado $oid" }
            else {
                Q 'postgres' "SELECT count(pg_terminate_backend(pid)) FROM pg_stat_activity WHERE datname = '$db' AND pid <> pg_backend_pid()" | Out-Null
                Q 'postgres' "DROP DATABASE $db" | Out-Null; Remove-Item $registro
                "eliminada $db (oid $oid); queda=" + (Q 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$db'")
            }
            Remove-Item Env:INCIDESEC_ENSAYO_TMP_URL, Env:INCIDESEC_PLATAFORMA_TMP_URL -ErrorAction SilentlyContinue
            return
        }
    }
    $env:INCIDESEC_ENSAYO_TMP_URL = "jdbc:postgresql://localhost:5432/$((Base)[0])"
    $env:INCIDESEC_PLATAFORMA_TMP_URL = $env:INCIDESEC_ENSAYO_TMP_URL
    'INCIDESEC_ENSAYO_TMP_URL e INCIDESEC_PLATAFORMA_TMP_URL definidas en esta sesion'
} finally { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue }
