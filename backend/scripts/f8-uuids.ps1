<#
.SYNOPSIS
  Lista, en SOLO LECTURA sobre Incidesec_test, los UUID que pide la fuente CORREO para el incidente automatico: usuarios activos
  (responsable) y categorias vigentes de UNA organizacion. No imprime contrasenas, hashes ni secretos.
  Uso (desde backend\):  . .\scripts\entorno-pruebas.ps1; .\scripts\f8-uuids.ps1 -Dominio lab-brian-a.example
#>
param([Parameter(Mandatory)][string]$Dominio, [string]$PgBin = 'D:\Program Files\bin')
$ErrorActionPreference = 'Stop'
if (-not $env:INCIDESEC_TEST_DB_URL -or -not $env:INCIDESEC_TEST_DB_PASSWORD) { throw 'cargar antes .\scripts\entorno-pruebas.ps1' }
if ($Dominio -notmatch '^[a-z0-9.-]{3,253}$') { throw 'dominio no valido' }
$u = [uri]($env:INCIDESEC_TEST_DB_URL -replace '^jdbc:', '')
if ($u.AbsolutePath.Trim('/') -cne 'Incidesec_test') { throw 'la base efectiva no es Incidesec_test' }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$sql = @'
SET default_transaction_read_only = on;
SELECT 'responsable' AS tipo, u.id::text AS uuid, u.correo AS nombre FROM usuarios u JOIN organizaciones o ON o.id = u.organizacion_id
 WHERE o.dominio = :'dominio' AND u.deleted_at IS NULL AND u.activo ORDER BY 3;
SELECT 'categoria' AS tipo, c.id::text AS uuid, c.nombre FROM categorias_incidente c JOIN organizaciones o ON o.id = c.organizacion_id
 WHERE o.dominio = :'dominio' AND c.deleted_at IS NULL ORDER BY 3;
'@
$sql | & (Join-Path $PgBin 'psql.exe') -h $u.Host -p $u.Port -U $env:INCIDESEC_TEST_DB_USER -d Incidesec_test -X -A -F ' | ' -v "dominio=$Dominio" -f -
