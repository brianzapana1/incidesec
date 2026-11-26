<#
.SYNOPSIS
  Crea la base NUEVA incidesec_staging en el PostgreSQL local (esquema OFICIAL de 49 tablas + 37 permisos, BD FINAL) y el rol incidesec_app (privilegios minimos).
.DESCRIPTION
  Ejecutar UNA vez, desde la raiz del repositorio:  .\deploy\demo-windows\preparar-bd.ps1 [-UsuarioAdmin postgres] [-PgBin 'D:\Program Files\bin']
  - Aborta si incidesec_staging ya existe (no es una migracion, no toca Incidesec_test ni incidesec_dev).
  - Pide OCULTA la contrasena del usuario administrador de PostgreSQL (necesita CREATEDB y CREATEROLE); no la guarda.
  - Genera la contrasena de incidesec_app al azar y la guarda cifrada con DPAPI en %LOCALAPPDATA%\IncideSec\demo\app-db.pwd (nunca se imprime).
  - Aplica backend\sql\propuestas\BD FINAL\01 y 02, despues backend\sql\mantenimiento\06 (rol) y 05 (solo lectura).
  - Si incidesec_app YA existe (rol global del servidor, quiza usado por otra base) NO cambia su contrasena ni sobrescribe la guardada.
#>
param([string]$UsuarioAdmin = 'postgres', [string]$PgBin = 'D:\Program Files\bin', [string]$Servidor = 'localhost')
$ErrorActionPreference = 'Stop'
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$sql = Join-Path $repo 'backend\sql\propuestas\BD FINAL'
$mant = Join-Path $repo 'backend\sql\mantenimiento'
$psql = Join-Path $PgBin 'psql.exe'
$dirDemo = Join-Path $env:LOCALAPPDATA 'IncideSec\demo'
$archivoApp = Join-Path $dirDemo 'app-db.pwd'
$base = 'incidesec_staging'
if (-not (Test-Path $psql)) { throw "No existe $psql (use -PgBin)." }

$s = Read-Host "Contrasena de PostgreSQL para '$UsuarioAdmin' (no se guarda)" -AsSecureString
$p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
try { $env:PGPASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
function Psql([string]$db, [string[]]$extra) {
    & $psql -h $Servidor -U $UsuarioAdmin -d $db -X -v ON_ERROR_STOP=1 @extra
    if ($LASTEXITCODE -ne 0) { throw "psql fallo ($LASTEXITCODE) en $db $($extra -join ' ')" }
}
try {
    $existe = & $psql -h $Servidor -U $UsuarioAdmin -d postgres -X -A -t -c "SELECT count(*) FROM pg_database WHERE datname = '$base'"
    if ($LASTEXITCODE -ne 0) { throw 'No hay conexion con PostgreSQL (usuario o contrasena).' }
    if ($existe.Trim() -ne '0') { throw "La base $base ya existe: abortado (no se toca)." }

    # Contrasena de incidesec_app: 32 bytes aleatorios en base64url, guardada solo cifrada (DPAPI, este usuario y equipo).
    # Solo si el rol es NUEVO: un rol existente conserva su contrasena (06 no la cambia) y la guardada no se sobrescribe.
    $rolExiste = (& $psql -h $Servidor -U $UsuarioAdmin -d postgres -X -A -t -c "SELECT count(*) FROM pg_roles WHERE rolname = 'incidesec_app'").Trim() -ne '0'
    $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
    $appPwd = [Convert]::ToBase64String($b).TrimEnd('=').Replace('+', '-').Replace('/', '_')
    if ($rolExiste) {
        Write-Host 'AVISO: incidesec_app ya existe; se conserva su contrasena y el archivo guardado (si lo hay).'
    } else {
        New-Item -ItemType Directory -Force $dirDemo | Out-Null
        ConvertTo-SecureString $appPwd -AsPlainText -Force | ConvertFrom-SecureString | Set-Content $archivoApp
    }

    Psql 'postgres' @('-c', "CREATE DATABASE $base")
    Psql $base @('-f', (Join-Path $sql '01_ESQUEMA_COMPLETO.sql'))
    Psql $base @('-f', (Join-Path $sql '02_DATOS_INICIALES.sql'))
    # Contrasena por STDIN (\set), nunca en argumentos: los argumentos se ven en la lista de procesos.
    ("\set app_pwd '$appPwd'", "\i '$((Join-Path $mant '06_ROL_APLICACION.sql').Replace('\', '/'))'") | & $psql -h $Servidor -U $UsuarioAdmin -d $base -X -q -v ON_ERROR_STOP=1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "psql fallo ($LASTEXITCODE) en 06_ROL_APLICACION.sql" }
    $verif = & $psql -h $Servidor -U $UsuarioAdmin -d $base -X -f (Join-Path $mant '05_VERIFICACION_INTEGRIDAD.sql')
    $verif | Write-Host
    if ($LASTEXITCODE -ne 0 -or ($verif -match '\|\s*FALLA\s*$')) { throw '05_VERIFICACION_INTEGRIDAD.sql informa FALLA: revise la salida.' }
    # V9 y V10 ya vienen en el esquema OFICIAL (BD FINAL): no se aplican por separado.
    $cuenta = & $psql -h $Servidor -U $UsuarioAdmin -d $base -X -A -t -c "SELECT (SELECT count(*) FROM pg_tables WHERE schemaname='public') || '/' || (SELECT count(*) FROM permisos)"
    if ($cuenta.Trim() -ne '49/37') { throw "Conteo inesperado tablas/permisos = $cuenta (esperado 49/37)." }
    Write-Host "OK: $base creada (49 tablas, 37 permisos, verificacion sin FALLA) y rol incidesec_app (contrasena cifrada en $archivoApp)."
    Write-Host 'Siguiente: .\deploy\demo-windows\iniciar-demo.ps1 -BootstrapSuperadmin (una sola vez).'
} finally {
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
    $appPwd = $null
}
