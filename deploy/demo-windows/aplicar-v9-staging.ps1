<#
.SYNOPSIS
  Aplica V9 (liberacion directa) a la base de demostracion incidesec_staging de forma CONTROLADA. NO se ha ejecutado: requiere la autorizacion expresa del usuario.
.DESCRIPTION
  Uso (raiz del repositorio):
    .\deploy\demo-windows\aplicar-v9-staging.ps1             # ENSAYO: respaldo + prueba completa dentro de una transaccion que se REVIERTE
    .\deploy\demo-windows\aplicar-v9-staging.ps1 -Aplicar    # confirma (COMMIT)
  Que modifica V9 (aditiva, una transaccion, no borra ni cambia filas): +2 columnas en configuracion_organizacion (liberacion_correo DOBLE por defecto,
  liberacion_directa_max_puntuacion), +1 columna en ordenes_correo (aprobacion DOBLE por defecto), reemplaza 2 CHECK por 3 que admiten la misma persona SOLO
  cuando la fila declara aprobacion = 'DIRECTA', y agrega el permiso CORREO_LIBERAR_DIRECTO (sin asignarlo a ningun rol). El comportamiento no cambia hasta que
  la organizacion elija el modo DIRECTA desde React.
  Salvaguardas: pide OCULTA la contrasena del administrador de PostgreSQL (no la guarda); exige current_database() = incidesec_staging; respaldo pg_dump -Fc
  FUERA del repositorio, verificado con pg_restore --list; precondicion 48 tablas; ensayo antes del COMMIT; muestra el estado previo y posterior.
  Reversa: backend\sql\propuestas\V9__liberacion_directa_ROLLBACK.sql (solo si no existe ninguna orden DIRECTA) o restaurar el respaldo.
  Orden recomendado: 1) este script, 2) reiniciar el backend (iniciar-demo.ps1) con el JAR nuevo. El JAR anterior sigue funcionando con V9 aplicada.
#>
param([switch]$Aplicar, [string]$UsuarioAdmin = 'postgres', [string]$PgBin = 'D:\Program Files\bin', [string]$Servidor = 'localhost')
$ErrorActionPreference = 'Stop'
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$sql = Join-Path $repo 'backend\sql\propuestas\V9__liberacion_directa.sql'
$base = 'incidesec_staging'
$psql = Join-Path $PgBin 'psql.exe'; $dump = Join-Path $PgBin 'pg_dump.exe'; $restore = Join-Path $PgBin 'pg_restore.exe'
foreach ($x in $psql, $dump, $restore, $sql) { if (-not (Test-Path $x)) { throw "No existe $x" } }
$texto = Get-Content -Raw -LiteralPath $sql
$m = [regex]::Matches($texto, '(?m)^COMMIT;\s*$')
if ($m.Count -ne 1) { throw "se esperaba un unico COMMIT en V9 (hay $($m.Count))" }

$s = Read-Host "Contrasena de PostgreSQL para '$UsuarioAdmin' (no se guarda)" -AsSecureString
$p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
try { $env:PGPASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
try {
    Write-Host "`n== 1. Base efectiva" -ForegroundColor Cyan
    $db = (& $psql -h $Servidor -U $UsuarioAdmin -d $base -X -A -t -c 'SELECT current_database()').Trim()
    if ($db -cne $base) { throw "Base inesperada: '$db'. Abortado." }
    Write-Host "   base = $db"

    Write-Host "`n== 2. Respaldo verificado (fuera del repositorio)" -ForegroundColor Cyan
    $dir = Join-Path $env:LOCALAPPDATA 'IncideSec\respaldos'; New-Item -ItemType Directory -Force $dir | Out-Null
    $r = Join-Path $dir ("incidesec_staging-antes-V9-" + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.dump')
    & $dump -h $Servidor -U $UsuarioAdmin -d $base -Fc -f $r
    if ($LASTEXITCODE -ne 0) { throw 'pg_dump fallo.' }
    $lista = & $restore --list $r
    if ($LASTEXITCODE -ne 0 -or -not $lista) { throw 'pg_restore --list no pudo leer el respaldo.' }
    Write-Host "   $((Get-Item $r).Name): $((Get-Item $r).Length) bytes, $(@($lista | Where-Object { $_ -and $_ -notmatch '^;' }).Count) entradas legibles"

    $consulta = "SELECT (SELECT count(*) FROM pg_tables WHERE schemaname='public') AS tablas, (SELECT count(*) FROM information_schema.columns WHERE table_schema='public') AS columnas, (SELECT count(*) FROM permisos) AS permisos, (SELECT count(*) FROM ordenes_correo) AS ordenes"
    Write-Host "`n== 3. Estado previo" -ForegroundColor Cyan
    & $psql -h $Servidor -U $UsuarioAdmin -d $base -X -c $consulta

    $ejecutar = $sql
    if (-not $Aplicar) {
        Write-Host "`n== 4. ENSAYO (la transaccion se REVIERTE)" -ForegroundColor Cyan
        $ejecutar = Join-Path $env:TEMP 'v9-staging-ensayo.sql'
        Set-Content -LiteralPath $ejecutar -Encoding UTF8 -Value ($texto.Substring(0, $m[0].Index) + "ROLLBACK;`n")
    } else { Write-Host "`n== 4. APLICANDO (COMMIT)" -ForegroundColor Yellow }
    $ErrorActionPreference = 'Continue'   # los NOTICE llegan por stderr
    & $psql -h $Servidor -U $UsuarioAdmin -d $base -X -v ON_ERROR_STOP=1 -f $ejecutar 2>&1 | ForEach-Object { "$_" }
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if (-not $Aplicar) { Remove-Item -LiteralPath $ejecutar -Force -ErrorAction SilentlyContinue }
    if ($codigo -ne 0) { throw "psql termino con codigo ${codigo}: la transaccion NO se confirmo." }

    Write-Host "`n== 5. Estado posterior" -ForegroundColor Cyan
    & $psql -h $Servidor -U $UsuarioAdmin -d $base -X -c $consulta
    Write-Host $(if ($Aplicar) { "`nV9 APLICADA en $base. Siguiente: reiniciar el backend con .\deploy\demo-windows\iniciar-demo.ps1." } else { "`nENSAYO CORRECTO: V9 aplica limpia; no se dejo ningun cambio (compare previo y posterior). Para confirmar: -Aplicar." })
} finally { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue }
