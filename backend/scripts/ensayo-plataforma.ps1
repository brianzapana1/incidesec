<#
  Base TEMPORAL para probar el plano de plataforma (SUPERADMIN, invitaciones) SIN tocar Incidesec_test ni incidesec_dev:
    .\scripts\ensayo-plataforma.ps1 Crear      crea incidesec_plataforma_tmp (aborta si existe), instala las 41 tablas y aplica la V6 PROPUESTA (46)
    .\scripts\ensayo-plataforma.ps1 Eliminar   elimina SOLO esa base y solo si su OID es el registrado al crearla
  La URL para PlataformaBdTemporalIT queda en INCIDESEC_PLATAFORMA_TMP_URL (esta sesion). Credenciales: las de entorno-pruebas.ps1.
#>
param([Parameter(Mandatory, Position = 0)][ValidateSet('Crear', 'Eliminar')][string]$Accion, [string]$PgBin = 'D:\Program Files\bin')
$ErrorActionPreference = 'Stop'
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
. (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') *> $null
$ErrorActionPreference = 'Continue'   # los NOTICE de psql llegan por stderr; cada paso comprueba $LASTEXITCODE
if ($env:INCIDESEC_TEST_DB_URL -notmatch '^jdbc:postgresql://(localhost|127\.0\.0\.1):5432/Incidesec_test$') { throw 'ABORTADO: servidor de laboratorio inesperado' }
$TMP = 'incidesec_plataforma_tmp'
$oidArchivo = Join-Path $env:TEMP 'incidesec-plataforma-tmp.oid'
$psql = Join-Path $PgBin 'psql.exe'
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$u = $env:INCIDESEC_TEST_DB_USER
function Q([string]$db, [string]$q) { $r = & $psql -h localhost -p 5432 -U $u -d $db -X -A -t -v ON_ERROR_STOP=1 -c $q; if ($LASTEXITCODE -ne 0) { throw "psql fallo en $db" }; ($r | Out-String).Trim() }
function F([string]$db, [string]$archivo) {
    $o = & $psql -h localhost -p 5432 -U $u -d $db -X -q -v ON_ERROR_STOP=1 -f $archivo 2>&1 | ForEach-Object { "$_" }
    if ($LASTEXITCODE -ne 0) { throw "fallo al aplicar $archivo" }
    $o | Where-Object { $_ -match 'NOTICE' } | ForEach-Object { ($_ -replace '^.*NOTICE:\s*', '   ') }
}
try {
    if ($Accion -eq 'Crear') {
        if ((Q 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$TMP'") -ne '0') { throw "ABORTADO: $TMP ya existe; no se toca" }
        Q 'postgres' "CREATE DATABASE $TMP" | Out-Null
        $oid = Q 'postgres' "SELECT oid FROM pg_database WHERE datname = '$TMP'"; Set-Content $oidArchivo $oid
        "creada $TMP (oid $oid)"
        F $TMP (Join-Path $repo 'backend\sql\historico\IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql')
        F $TMP (Join-Path $repo 'backend\sql\propuestas\V6__plataforma_superadmin_PROPUESTA.sql')
        "tablas en ${TMP}: " + (Q $TMP "SELECT count(*) FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p')")
        $env:INCIDESEC_PLATAFORMA_TMP_URL = "jdbc:postgresql://localhost:5432/$TMP"
        "INCIDESEC_PLATAFORMA_TMP_URL definida en esta sesion"
    } else {
        $esperado = if (Test-Path $oidArchivo) { (Get-Content $oidArchivo).Trim() } else { '' }
        $actual = Q 'postgres' "SELECT coalesce((SELECT oid::text FROM pg_database WHERE datname = '$TMP'), 'ninguna')"
        if ($actual -eq 'ninguna') { "no existe $TMP" }
        elseif ($actual -ne $esperado) { "NO se elimino: oid actual $actual distinto del registrado '$esperado'" }
        else {
            Q 'postgres' "SELECT count(pg_terminate_backend(pid)) FROM pg_stat_activity WHERE datname = '$TMP' AND pid <> pg_backend_pid()" | Out-Null
            Q 'postgres' "DROP DATABASE $TMP" | Out-Null; Remove-Item $oidArchivo
            "eliminada $TMP (oid $actual); queda=" + (Q 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$TMP'")
        }
        Remove-Item Env:INCIDESEC_PLATAFORMA_TMP_URL -ErrorAction SilentlyContinue
    }
} finally { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue }
