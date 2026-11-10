<#
.SYNOPSIS
  Carga INCIDESEC_TEST_DB_URL / _USER / _PASSWORD en ESTA sesion de PowerShell para ejecutar Maven (pruebas de integracion).

.DESCRIPTION
  Uso (desde backend\, en la MISMA ventana donde luego corre Maven):
      .\scripts\entorno-pruebas.ps1            # carga, verifica la base (solo lectura) y deja las variables en esta sesion
      .\scripts\entorno-pruebas.ps1 -Regresion # ademas ejecuta: mvn -B -ntp verify -Pintegracion
  Las variables solo existen en el proceso de esta ventana (se pierden al cerrarla). Cada ventana nueva necesita volver a ejecutarlo.

  La base es SIEMPRE Incidesec_test (nombre exacto, con mayuscula inicial); cualquier otro valor en config\local.psd1 se rechaza.
  La contrasena de PostgreSQL se toma, en este orden: variable INCIDESEC_TEST_DB_PASSWORD ya definida -> archivo cifrado con DPAPI
  %LOCALAPPDATA%\IncideSec\bd-test.pwd (el mismo que usa iniciar.ps1 lab; solo lo descifra TU usuario en ESTE equipo) -> pregunta oculta
  (y se guarda cifrada). Nunca se imprime ni se escribe en el repositorio. La verificacion solo hace SELECT (tools\VerificarEsquema.java).
  La suite ESCRIBE en la base de pruebas: jamas apunte esto a incidesec_dev. GuardiaBdPruebas aborta si la base efectiva no es Incidesec_test.
#>
param([switch]$Regresion)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$dirSecretos = Join-Path $env:LOCALAPPDATA 'IncideSec'
$archivoBd = Join-Path $dirSecretos 'bd-test.pwd'

$cfg = @{ DbHost = 'localhost'; DbPort = 5432; DbName = 'Incidesec_test'; DbUser = 'postgres' }
$archivoCfg = Join-Path $backend 'config\local.psd1'
if (Test-Path $archivoCfg) { (Import-PowerShellDataFile $archivoCfg).GetEnumerator() | ForEach-Object { $cfg[$_.Key] = $_.Value } }
if ([string]$cfg.DbName -cne 'Incidesec_test') {
    throw "DbName '$($cfg.DbName)' no permitido para pruebas: debe ser exactamente 'Incidesec_test' (respete las mayusculas)."
}
$url = "jdbc:postgresql://$($cfg.DbHost):$($cfg.DbPort)/Incidesec_test"

function A-Texto([securestring]$s) {
    $p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
}

if (-not $env:INCIDESEC_TEST_DB_PASSWORD) {
    if (Test-Path $archivoBd) {
        try { $clave = A-Texto ((Get-Content $archivoBd -Raw).Trim() | ConvertTo-SecureString) }
        catch { throw "No se pudo descifrar $archivoBd (otro usuario o equipo de Windows). Borrelo y vuelva a ejecutar para ingresar la contrasena otra vez." }
    } else {
        $s = Read-Host "Contrasena de PostgreSQL para '$($cfg.DbUser)' en Incidesec_test (se guardara cifrada con DPAPI)" -AsSecureString
        if ($s.Length -eq 0) { throw 'Contrasena vacia.' }
        New-Item -ItemType Directory -Force $dirSecretos | Out-Null
        $s | ConvertFrom-SecureString | Set-Content $archivoBd
        $clave = A-Texto $s
    }
    $env:INCIDESEC_TEST_DB_PASSWORD = $clave
    Remove-Variable clave -ErrorAction SilentlyContinue
} else { Write-Host 'contrasena: tomada de la variable INCIDESEC_TEST_DB_PASSWORD ya definida' }
$env:INCIDESEC_TEST_DB_URL = $url
$env:INCIDESEC_TEST_DB_USER = [string]$cfg.DbUser
# Las variables de la base de DESARROLLO no deben mezclarse con una sesion de pruebas.
foreach ($n in 'URL', 'USER', 'PASSWORD') { Remove-Item "Env:INCIDESEC_DB_$n" -ErrorAction SilentlyContinue }
Write-Host "variables cargadas en esta sesion: INCIDESEC_TEST_DB_URL (-> Incidesec_test), INCIDESEC_TEST_DB_USER, INCIDESEC_TEST_DB_PASSWORD (no se imprime)"

# Verificacion de solo lectura: current_database() debe ser Incidesec_test.
$pg = Get-ChildItem (Join-Path $env:USERPROFILE '.m2\repository\org\postgresql\postgresql') -Recurse -Filter 'postgresql-*.jar' -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -notmatch 'sources|javadoc' } | Sort-Object FullName | Select-Object -Last 1
if (-not $pg) { throw 'No se encontro el driver postgresql en ~/.m2. Ejecute una vez: mvn -B -ntp -DskipTests package' }
$salida = & java -cp $pg.FullName (Join-Path $backend 'tools\VerificarEsquema.java') test
if ($LASTEXITCODE -ne 0 -or ($salida | Select-Object -First 1) -cnotmatch 'base=Incidesec_test ') {
    throw "La base efectiva no es Incidesec_test o no hay conexion (codigo $LASTEXITCODE). Revise PostgreSQL y la contrasena (borre $archivoBd para ingresarla de nuevo). Abortado."
}
Write-Host ("verificado: " + ($salida | Select-Object -First 1))

if ($Regresion) {
    Push-Location $backend
    try { & mvn -B -ntp verify -Pintegracion; exit $LASTEXITCODE } finally { Pop-Location }
}
Write-Host 'Listo. En ESTA ventana: mvn -B -ntp verify -Pintegracion'
