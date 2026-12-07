<#
.SYNOPSIS
  Procedimiento CONTROLADO para aplicar una migracion SQL de backend/sql a Incidesec_test (la aplicacion nunca ejecuta migraciones).

.DESCRIPTION
  Salvaguardas (todas obligatorias; si falta una NO se escribe nada):
   1. Herramientas PostgreSQL localizadas (psql, pg_restore).
   2. current_database() == 'Incidesec_test' (comparacion exacta, sensible a mayusculas).
   3. Respaldo -Respaldo: existe, no esta vacio, es reciente (<= 60 min), esta FUERA del repositorio y `pg_restore --list` lo lee.
   4. Archivo SQL dentro de backend/sql, sin DROP/TRUNCATE/DELETE (la reversion destructiva no se aplica con este script).
   5. -Ensayo (por defecto): ejecuta la migracion COMPLETA dentro de una transaccion y la REVIERTE (ROLLBACK): valida que aplica limpia sin dejar cambios.
      Solo con -Aplicar se confirma (COMMIT).
  Las contrasenas solo se leen de INCIDESEC_TEST_DB_PASSWORD (PGPASSWORD en este proceso); nunca se imprimen.

  Uso:  .\scripts\aplicar-sql.ps1 -Archivo V36__autenticacion_politicas_mfa.sql -Respaldo <ruta.dump>            # ensayo (ROLLBACK)
        .\scripts\aplicar-sql.ps1 -Archivo V36__autenticacion_politicas_mfa.sql -Respaldo <ruta.dump> -Aplicar    # COMMIT
#>
param(
    [Parameter(Mandatory)][string]$Archivo,
    [Parameter(Mandatory)][string]$Respaldo,
    [switch]$Aplicar,
    [string]$PgBin = 'D:\Program Files\bin'
)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$repo = (& git -C $PSScriptRoot rev-parse --show-toplevel).Trim()
function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }

Paso '1. Herramientas'
foreach ($t in 'psql.exe', 'pg_restore.exe') { if (-not (Test-Path (Join-Path $PgBin $t))) { throw "No se encontro $t en $PgBin (use -PgBin)." } }
Write-Host "   $((& (Join-Path $PgBin 'psql.exe') --version))"
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta la variable $n." } }
$usuario = $env:INCIDESEC_TEST_DB_USER
$sqlRuta = if ([IO.Path]::IsPathRooted($Archivo)) { $Archivo } else { Join-Path (Join-Path $backend 'sql') $Archivo }
if (-not (Test-Path -LiteralPath $sqlRuta)) { throw "No existe el archivo SQL: $sqlRuta" }
$sqlRuta = (Resolve-Path -LiteralPath $sqlRuta).Path
if (-not $sqlRuta.StartsWith((Join-Path $backend 'sql'), [StringComparison]::OrdinalIgnoreCase)) { throw 'Solo se aplican archivos de backend/sql.' }
$texto = Get-Content -Raw -LiteralPath $sqlRuta
if ($texto -match '(?im)^\s*(DROP|TRUNCATE|DELETE\s+FROM)\b') { throw 'El archivo contiene DROP/TRUNCATE/DELETE: este procedimiento no aplica operaciones destructivas.' }
Write-Host "   SQL: $sqlRuta"

$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$psql = Join-Path $PgBin 'psql.exe'
try {
    Paso '2. Base efectiva'
    $db = (& $psql -h localhost -p 5432 -U $usuario -d Incidesec_test -X -A -t -c 'SELECT current_database()').Trim()
    if ($db -cne 'Incidesec_test') { throw "Base inesperada: '$db'. Abortado." }
    Write-Host "   base = $db"

    Paso '3. Respaldo verificado'
    if (-not (Test-Path -LiteralPath $Respaldo)) { throw "No existe el respaldo: $Respaldo" }
    $r = Get-Item -LiteralPath $Respaldo
    if ($r.Length -le 0) { throw 'El respaldo esta vacio.' }
    if ($r.LastWriteTime -lt (Get-Date).AddMinutes(-60)) { throw "El respaldo es antiguo ($($r.LastWriteTime)); genere uno nuevo (maximo 60 minutos)." }
    if ($r.FullName.StartsWith($repo, [StringComparison]::OrdinalIgnoreCase)) { throw 'El respaldo esta dentro del repositorio.' }
    $lista = & (Join-Path $PgBin 'pg_restore.exe') --list $r.FullName
    if ($LASTEXITCODE -ne 0 -or -not $lista) { throw 'pg_restore --list no pudo leer el respaldo.' }
    Write-Host "   $($r.Name): $($r.Length) bytes, $(@($lista | Where-Object { $_ -and $_ -notmatch '^;' }).Count) entradas legibles"

    # S97: ninguna migracion se ejecuta fuera de UNA transaccion (un ensayo sin BEGIN no se revierte: ver V12+V13, 2026-12-07). Exige exactamente un BEGIN; y un COMMIT; al final.
    if ([regex]::Matches($texto, '(?m)^BEGIN;\s*$').Count -ne 1 -or [regex]::Matches($texto, '(?m)^COMMIT;\s*$').Count -ne 1) { throw 'El SQL debe tener exactamente un BEGIN; y un COMMIT; (todo dentro de una transaccion).' }
    Paso '4. Estado previo'
    $consulta = @"
SELECT (SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE') AS tablas,
       (SELECT count(*) FROM information_schema.columns c JOIN information_schema.tables t ON t.table_schema=c.table_schema AND t.table_name=c.table_name AND t.table_type='BASE TABLE' WHERE c.table_schema='public') AS columnas,
       (SELECT count(*) FROM pg_constraint WHERE contype='f' AND connamespace='public'::regnamespace) AS fks,
       (SELECT count(*) FROM pg_indexes WHERE schemaname='public') AS indices
"@
    & $psql -h localhost -p 5432 -U $usuario -d Incidesec_test -X -c $consulta

    Paso $(if ($Aplicar) { '5. APLICANDO (COMMIT)' } else { '5. ENSAYO (la transaccion se REVIERTE)' })
    $ejecutar = $sqlRuta
    if (-not $Aplicar) {
        $m = [regex]::Matches($texto, '(?m)^COMMIT;\s*$')
        if ($m.Count -ne 1) { throw "se esperaba un unico COMMIT en el SQL (hay $($m.Count))" }
        $ejecutar = Join-Path $env:TEMP 'aplicar-sql-ensayo.sql'
        Set-Content -LiteralPath $ejecutar -Encoding UTF8 -Value ($texto.Substring(0, $m[0].Index) + "ROLLBACK;`n")
    }
    $ErrorActionPreference = 'Continue'   # los NOTICE de PostgreSQL llegan por stderr
    # base_esperada: los scripts de concesion de laboratorio la exigen y abortan si no coincide con current_database()
    & $psql -h localhost -p 5432 -U $usuario -d Incidesec_test -X -v ON_ERROR_STOP=1 -v base_esperada=Incidesec_test -f $ejecutar 2>&1 | ForEach-Object { "$_" }
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($codigo -ne 0) { throw "psql termino con codigo ${codigo}: la transaccion NO se confirmo." }
    # Solo se borra el TEMPORAL del ensayo; con -Aplicar $ejecutar ES el archivo de la migracion y jamas se toca.
    if (-not $Aplicar) { Remove-Item -LiteralPath $ejecutar -ErrorAction SilentlyContinue -Force }

    Paso '6. Estado posterior'
    & $psql -h localhost -p 5432 -U $usuario -d Incidesec_test -X -c $consulta
    Write-Host $(if ($Aplicar) { "`nMIGRACION APLICADA." } else { "`nENSAYO CORRECTO: la migracion aplica limpia; no se dejo ningun cambio (compare 'previo' y 'posterior')." })
} finally { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue }
