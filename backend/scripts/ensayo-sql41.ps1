<#
  Ensayo de instalacion limpia del SQL de 41 tablas (backend/sql/historico/IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql) en una base NUEVA
  incidesec_restore_tmp: crea, instala, prueba la reinstalacion bloqueada, compara el catalogo con Incidesec_test (SOLO LECTURA),
  ejecuta pruebas funcionales de triggers (ROLLBACK) y elimina UNICAMENTE la base creada (mismo OID). Aborta si la base ya existe.
  Requiere autorizacion del estudiante (concedida el 2026-11-11 para este ensayo). No escribe en Incidesec_test ni en incidesec_dev.
  Uso (desde backend/):  .\scripts\ensayo-sql41.ps1 [-PgBin 'D:\Program Files\bin']
  Salidas en %TEMP%\incidesec-sql41 (catalogos y stderr de psql; sin contrasenas).
#>
param([string]$PgBin = 'D:\Program Files\bin')
# Continue: en PS 5.1 los NOTICE de psql por stderr serian excepciones con Stop. Cada paso comprueba $LASTEXITCODE y lanza throw.
$ErrorActionPreference = 'Continue'
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$ver = Join-Path $repo 'backend\sql\historico\verificacion'
$dir = Join-Path $env:TEMP 'incidesec-sql41'; New-Item -ItemType Directory -Force $dir | Out-Null
$psql = Join-Path $PgBin 'psql.exe'
$sql = Join-Path $repo 'backend\sql\historico\IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql'
$TMP = 'incidesec_restore_tmp'
. (Join-Path $repo 'backend\scripts\entorno-pruebas.ps1') *> $null
$ErrorActionPreference = 'Continue'   # entorno-pruebas.ps1 (dot-source) la deja en Stop
if ($env:INCIDESEC_TEST_DB_URL -notmatch '^jdbc:postgresql://(localhost|127\.0\.0\.1):5432/Incidesec_test$') { throw "ABORTADO: la URL de laboratorio no es localhost:5432/Incidesec_test" }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$u = $env:INCIDESEC_TEST_DB_USER
function RunF([string]$db, [string]$file, [string]$tag) {
    $e = Join-Path $dir "$tag.stderr.txt"; $o = Join-Path $dir "$tag.stdout.txt"
    $args1 = @('-h','localhost','-p','5432','-U',$u,'-d',$db,'-X','-q','-v','ON_ERROR_STOP=1','-f',"`"$file`"")
    $pr = Start-Process -FilePath $psql -ArgumentList $args1 -NoNewWindow -Wait -PassThru -RedirectStandardError $e -RedirectStandardOutput $o
    "codigo=$($pr.ExitCode)"; Get-Content $e, $o | Where-Object { $_ -match 'NOTICE|ERROR|filas' } | ForEach-Object { ($_ -replace '^.*?(NOTICE|ERROR):\s*','$1: ').Trim() }
}
function Q([string]$db, [string]$q) { $r = & $psql -h localhost -p 5432 -U $u -d $db -X -A -t -v ON_ERROR_STOP=1 -c $q; if ($LASTEXITCODE -ne 0) { throw "psql fallo en $db" }; ($r | Out-String).Trim() }

"== 1. Identidad y precondiciones"
$id = Q 'postgres' "SELECT current_user || '|' || inet_server_port() || '|' || current_setting('server_version') || '|' || (SELECT count(*) FROM pg_database WHERE datname = '$TMP')"
$p = $id.Split('|'); "usuario=$($p[0]) puerto=$($p[1]) servidor=PostgreSQL $($p[2]) existe_tmp=$($p[3])"
if ($p[1] -ne '5432') { throw 'ABORTADO: puerto inesperado' }
if ($p[3] -ne '0') { throw "ABORTADO: $TMP ya existe; no se toca" }
$antes = Q 'postgres' "SELECT string_agg(datname || ':' || oid, ',' ORDER BY datname) FROM pg_database WHERE datname IN ('Incidesec_test','incidesec_dev')"
"bases permanentes (nombre:oid) antes = $antes"

"== 2. Crear base nueva"
Q 'postgres' "CREATE DATABASE $TMP" | Out-Null
$oid = Q 'postgres' "SELECT oid FROM pg_database WHERE datname = '$TMP'"
"creada $TMP oid=$oid"
try {
    $v = Q $TMP "SELECT current_database() || '|' || (SELECT count(*) FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p'))"
    if ($v -ne "$TMP|0") { throw "ABORTADO: la base nueva no esta vacia o no es $TMP ($v)" }

    "== 3. Instalacion limpia"
    $t0 = Get-Date
    $r1 = RunF $TMP $sql 'instalacion'; $r1; "duracion_s=$([math]::Round(((Get-Date)-$t0).TotalSeconds,2))"
    if ($r1[0] -ne 'codigo=0') { throw 'La instalacion fallo' }

    "== 4. Segunda ejecucion sobre la misma base (debe abortar)"
    RunF $TMP $sql 'reinstalacion' | Where-Object { $_ -match 'codigo|ERROR' } | Select-Object -First 2

    "== 5. Catalogo: base temporal vs Incidesec_test (esta ultima en solo lectura)"
    $env:PGOPTIONS = '-c default_transaction_read_only=on'
    & $psql -h localhost -p 5432 -U $u -d $TMP -X -q -f (Join-Path $ver 'catalogo_canonico_SOLO_LECTURA.sql') -o (Join-Path $dir 'cat_tmp.txt')
    & $psql -h localhost -p 5432 -U $u -d 'Incidesec_test' -X -q -f (Join-Path $ver 'catalogo_canonico_SOLO_LECTURA.sql') -o (Join-Path $dir 'cat_test.txt')
    $env:PGOPTIONS = $null
    $a = Get-Content (Join-Path $dir 'cat_tmp.txt'); $b = Get-Content (Join-Path $dir 'cat_test.txt')
    "lineas: temporal=$($a.Count) Incidesec_test=$($b.Count)"
    $d = Compare-Object $a $b
    "diferencias=$($d.Count)"; $d | ForEach-Object { "  [$(if ($_.SideIndicator -eq '<=') {'solo temporal'} else {'solo Incidesec_test'})] $($_.InputObject)" }
    foreach ($k in 'COL','CON','IDX','TRG','FUN','CMT') { "  $k temporal=$(($a | Where-Object { $_ -like "$k|*" }).Count) test=$(($b | Where-Object { $_ -like "$k|*" }).Count)" }
    "conteo temporal (tablas/cols/FK/idx/trg) = " + (Q $TMP "SELECT (SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind IN ('r','p'))||'/'||(SELECT count(*) FROM pg_attribute a JOIN pg_class k ON k.oid=a.attrelid WHERE k.relnamespace='public'::regnamespace AND k.relkind IN ('r','p') AND a.attnum>0 AND NOT a.attisdropped)||'/'||(SELECT count(*) FROM pg_constraint WHERE connamespace='public'::regnamespace AND contype='f')||'/'||(SELECT count(*) FROM pg_index x JOIN pg_class k ON k.oid=x.indrelid WHERE k.relnamespace='public'::regnamespace)||'/'||(SELECT count(*) FROM pg_trigger x JOIN pg_class k ON k.oid=x.tgrelid WHERE k.relnamespace='public'::regnamespace AND NOT x.tgisinternal)")

    "== 6. Pruebas funcionales de triggers (en $TMP, con ROLLBACK)"
    RunF $TMP (Join-Path $ver 'pruebas_triggers_SOLO_BASE_TEMPORAL.sql') 'triggers'
    Get-Content (Join-Path $dir 'triggers.stdout.txt') | Where-Object { $_ -match 'filas' }
}
finally {
    "== 7. Limpieza (solo la base creada en este ensayo)"
    $env:PGOPTIONS = $null
    $oid2 = Q 'postgres' "SELECT coalesce((SELECT oid::text FROM pg_database WHERE datname = '$TMP'), 'ninguna')"
    if ($oid2 -eq $oid) {
        Q 'postgres' "SELECT count(pg_terminate_backend(pid)) FROM pg_stat_activity WHERE datname = '$TMP' AND pid <> pg_backend_pid()" | Out-Null
        Q 'postgres' "DROP DATABASE $TMP" | Out-Null
        "eliminada $TMP (oid $oid); queda=" + (Q 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$TMP'")
    } else { "NO se elimino nada: oid actual '$oid2' distinto del creado '$oid'" }
    "bases permanentes (nombre:oid) despues = " + (Q 'postgres' "SELECT string_agg(datname || ':' || oid, ',' ORDER BY datname) FROM pg_database WHERE datname IN ('Incidesec_test','incidesec_dev')")
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
}
