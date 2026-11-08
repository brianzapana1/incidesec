<#
.SYNOPSIS
  Arranque cotidiano del backend de IncideSec (siempre contra Incidesec_test, sin bootstrap por defecto).

.DESCRIPTION
  .\scripts\iniciar.ps1 dev      mvn spring-boot:run en primer plano (desarrollo, perfil por defecto).
  .\scripts\iniciar.ps1 lab      jar + perfil 'test' (laboratorio para Postman); reutiliza iniciar-laboratorio.ps1.

  Valores no sensibles: backend\config\local.psd1 (ignorado por Git; plantilla: local.example.psd1).
  Secretos: NUNCA en el repositorio. Orden de busqueda: variable de entorno ya definida -> archivo cifrado con
  DPAPI de Windows en %LOCALAPPDATA%\IncideSec (solo lo descifra TU usuario en ESTE equipo) -> pregunta oculta
  (y se guarda cifrada). -OlvidarSecretos borra esos archivos.

  Este script jamas ejecuta bootstrap salvo que se pase -Bootstrap (solo modo lab) y nunca apunta a incidesec_dev.
#>
param(
    [Parameter(Mandatory, Position = 0)][ValidateSet('dev', 'lab')][string]$Modo,
    [switch]$Bootstrap,
    [switch]$Reconstruir,
    [switch]$SoloVerificar,
    [switch]$OlvidarSecretos,
    [int]$Puerto = 0
)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$dirSecretos = Join-Path $env:LOCALAPPDATA 'IncideSec'
$archivoBd = Join-Path $dirSecretos 'bd-test.pwd'
$archivoJwt = Join-Path $dirSecretos 'jwt.key'

function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }

if ($Bootstrap -and $Modo -ne 'lab') { throw '-Bootstrap solo existe en modo lab.' }
if ($OlvidarSecretos) {
    Remove-Item $archivoBd, $archivoJwt -ErrorAction SilentlyContinue
    Write-Host 'Secretos locales borrados. Se volveran a pedir en el proximo arranque.'
    return
}

# ---------- 1. Configuracion no sensible ----------
Paso '1. Configuracion'
$cfg = @{ DbHost = 'localhost'; DbPort = 5432; DbName = 'Incidesec_test'; DbUser = 'postgres'
          Puerto = 8080; DominioA = 'lab-a.example'; DominioB = 'lab-b.example' }
$archivoCfg = Join-Path $backend 'config\local.psd1'
if (Test-Path $archivoCfg) {
    (Import-PowerShellDataFile $archivoCfg).GetEnumerator() | ForEach-Object { $cfg[$_.Key] = $_.Value }
    Write-Host "   leida: config\local.psd1"
} else {
    Write-Host '   config\local.psd1 no existe: se usan valores por defecto (copie config\local.example.psd1 para cambiarlos).'
}
if ($Puerto -eq 0) { $Puerto = [int]$cfg.Puerto }
if ($cfg.DbName -cne 'Incidesec_test') {
    throw "DbName='$($cfg.DbName)' no permitido. Este script solo arranca contra 'Incidesec_test' (respete las mayusculas). incidesec_dev esta reservada: no se escribe en ella."
}
$url = "jdbc:postgresql://$($cfg.DbHost):$($cfg.DbPort)/Incidesec_test"
Write-Host "   base: $url   usuario: $($cfg.DbUser)   puerto: $Puerto   modo: $Modo"

# ---------- 2. Secretos ----------
function Leer-Oculto($etiqueta) {
    $s = Read-Host $etiqueta -AsSecureString
    if ($s.Length -eq 0) { throw "Valor vacio para: $etiqueta" }
    return $s
}
function A-Texto([securestring]$s) {
    $p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
}
function Cargar-Secreto([string]$archivo, [scriptblock]$crear) {
    if (Test-Path $archivo) {
        try { return A-Texto ((Get-Content $archivo -Raw).Trim() | ConvertTo-SecureString) }
        catch { throw "No se pudo descifrar $archivo (otro usuario o equipo). Ejecute: .\scripts\iniciar.ps1 $Modo -OlvidarSecretos" }
    }
    $valor = & $crear
    New-Item -ItemType Directory -Force $dirSecretos | Out-Null
    ConvertTo-SecureString $valor -AsPlainText -Force | ConvertFrom-SecureString | Set-Content $archivo
    Write-Host "   guardado cifrado (DPAPI) en $archivo"
    return $valor
}

Paso '2. Secretos'
$env:INCIDESEC_TEST_DB_URL = $url
$env:INCIDESEC_TEST_DB_USER = [string]$cfg.DbUser
if (-not $env:INCIDESEC_TEST_DB_PASSWORD) {
    $env:INCIDESEC_TEST_DB_PASSWORD = Cargar-Secreto $archivoBd { A-Texto (Leer-Oculto "Contrasena de PostgreSQL para '$($cfg.DbUser)' (se guardara cifrada)") }
} else { Write-Host '   contrasena de BD: tomada de la variable de entorno ya definida' }
if (-not $env:INCIDESEC_JWT_SECRET) {
    $env:INCIDESEC_JWT_SECRET = Cargar-Secreto $archivoJwt {
        $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
    }
} else { Write-Host '   clave JWT: tomada de la variable de entorno ya definida' }
# El arranque normal (sin perfil 'test') lee INCIDESEC_DB_*: se apuntan a la MISMA base de pruebas.
$env:INCIDESEC_DB_URL = $env:INCIDESEC_TEST_DB_URL
$env:INCIDESEC_DB_USER = $env:INCIDESEC_TEST_DB_USER
$env:INCIDESEC_DB_PASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$env:INCIDESEC_BOOTSTRAP_ENABLED = 'false'
Write-Host '   valores cargados SOLO en este proceso; nada se imprime'

# ---------- 3. Herramientas ----------
foreach ($t in 'java', 'mvn') { if (-not (Get-Command $t -ErrorAction SilentlyContinue)) { throw "No se encontro '$t' en el PATH (ver backend\README.md seccion 1)." } }

# ---------- 4. Verificacion de la base efectiva (solo lectura) ----------
Paso '3. Verificacion JDBC (current_database)'
$pg = Get-ChildItem (Join-Path $env:USERPROFILE '.m2\repository\org\postgresql\postgresql') -Recurse -Filter 'postgresql-*.jar' -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -notmatch 'sources|javadoc' } | Sort-Object FullName | Select-Object -Last 1
if (-not $pg) { throw 'No se encontro el driver postgresql en ~/.m2. Ejecute antes: mvn -DskipTests package' }
$salida = & java -cp $pg.FullName (Join-Path $backend 'tools\VerificarEsquema.java') test
if ($LASTEXITCODE -ne 0 -or ($salida | Select-Object -First 1) -notmatch 'base=Incidesec_test ') {
    throw "La base efectiva no es Incidesec_test o no hay conexion (codigo $LASTEXITCODE). Revise usuario/contrasena (.\scripts\iniciar.ps1 $Modo -OlvidarSecretos) y que PostgreSQL este activo. Abortado."
}
Write-Host "   $($salida | Select-Object -First 1)"
if ($SoloVerificar) { Write-Host "`nVerificacion correcta. No se arranco nada (-SoloVerificar)."; return }

# ---------- 5. Arranque ----------
if ($Modo -eq 'lab') {
    Paso '4. Laboratorio'
    $args2 = @{ Puerto = $Puerto; DominioA = $cfg.DominioA; DominioB = $cfg.DominioB }
    if ($Bootstrap) { $args2.Bootstrap = $true }
    if ($Reconstruir) { $args2.Reconstruir = $true }
    & (Join-Path $PSScriptRoot 'iniciar-laboratorio.ps1') @args2
} else {
    if ($Bootstrap) { throw '-Bootstrap solo existe en modo lab.' }
    Paso '4. Desarrollo (mvn spring-boot:run, Ctrl+C para detener)'
    Push-Location $backend
    try { & mvn -B -ntp spring-boot:run "-Dspring-boot.run.arguments=--server.port=$Puerto" } finally { Pop-Location }
}
