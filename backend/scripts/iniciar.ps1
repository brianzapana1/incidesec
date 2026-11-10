<#
.SYNOPSIS
  Arranque cotidiano del backend de IncideSec (siempre contra Incidesec_test, sin bootstrap por defecto).

.DESCRIPTION
  .\scripts\iniciar.ps1 dev      mvn spring-boot:run contra incidesec_dev (perfil por defecto).
  .\scripts\iniciar.ps1 lab      jar + perfil 'test' (laboratorio para Postman); reutiliza iniciar-laboratorio.ps1.

  Valores no sensibles: backend\config\local.psd1 (ignorado por Git; plantilla: local.example.psd1).
  Secretos: NUNCA en el repositorio. Orden de busqueda: variable de entorno ya definida -> archivo cifrado con
  DPAPI de Windows en %LOCALAPPDATA%\IncideSec (solo lo descifra TU usuario en ESTE equipo) -> pregunta oculta
  (y se guarda cifrada). -OlvidarSecretos borra esos archivos.

  -Totp (solo lab) habilita MFA TOTP en esa ejecucion: genera UNA vez INCIDESEC_MFA_SECRET e INCIDESEC_MFA_TOTP_KEY, las guarda con DPAPI
  (ver scripts\mfa-lab.ps1) y las carga solo en el proceso del backend. No activa mfaObligatorio ni el OTP por correo.

  Este script jamas ejecuta bootstrap salvo que se pase -Bootstrap (solo modo lab) y cada modo apunta a una sola base: dev -> incidesec_dev, lab -> Incidesec_test.
#>
param(
    [Parameter(Mandatory, Position = 0)][ValidateSet('dev', 'lab')][string]$Modo,
    [switch]$Bootstrap,
    [switch]$Reconstruir,
    [switch]$SoloVerificar,
    [switch]$Totp,
    [switch]$OlvidarSecretos,
    [int]$Puerto = 0
)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$dirSecretos = Join-Path $env:LOCALAPPDATA 'IncideSec'
$archivoBd = Join-Path $dirSecretos 'bd-test.pwd'
$archivoJwt = Join-Path $dirSecretos 'jwt.key'

function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }
. (Join-Path $PSScriptRoot 'jar.ps1')

if ($Bootstrap -and $Modo -ne 'lab') { throw '-Bootstrap solo existe en modo lab.' }
if ($Totp -and $Modo -ne 'lab') { throw '-Totp solo existe en modo lab (MFA TOTP de laboratorio).' }
if ($OlvidarSecretos) {
    Remove-Item $archivoBd, (Join-Path $dirSecretos 'bd-dev.pwd'), $archivoJwt -ErrorAction SilentlyContinue
    Write-Host 'Secretos locales borrados. Se volveran a pedir en el proximo arranque.'
    return
}

Exigir-Entorno-Spring-Limpio   # SPRING_DATASOURCE_* / SPRING_PROFILES_ACTIVE prevalecerian sobre INCIDESEC_*

# ---------- 1. Configuracion no sensible ----------
Paso '1. Configuracion'
$cfg = @{ DbHost = 'localhost'; DbPort = 5432; DbName = 'Incidesec_test'; DbNameDev = 'incidesec_dev'; DbUser = 'postgres'
          Puerto = 8080; DominioA = 'lab-brian-a.example'; DominioB = 'lab-brian-b.example' }
$archivoCfg = Join-Path $backend 'config\local.psd1'
if (Test-Path $archivoCfg) {
    (Import-PowerShellDataFile $archivoCfg).GetEnumerator() | ForEach-Object { $cfg[$_.Key] = $_.Value }
    Write-Host "   leida: config\local.psd1"
} else {
    Write-Host '   config\local.psd1 no existe: se usan valores por defecto (copie config\local.example.psd1 para cambiarlos).'
}
if ($Puerto -eq 0) { $Puerto = [int]$cfg.Puerto }
# Seleccion de entorno: dev -> incidesec_dev ; lab -> Incidesec_test (nombres exactos, sensibles a mayusculas).
if ($Modo -eq 'dev') {
    $esperada = 'incidesec_dev'; $nombre = [string]$cfg.DbNameDev; $pref = 'INCIDESEC_DB_'; $otro = 'INCIDESEC_TEST_DB_'; $verif = 'dev'
    $archivoBd = Join-Path $dirSecretos 'bd-dev.pwd'
} else {
    $esperada = 'Incidesec_test'; $nombre = [string]$cfg.DbName; $pref = 'INCIDESEC_TEST_DB_'; $otro = 'INCIDESEC_DB_'; $verif = 'test'
}
if ($nombre -cne $esperada) {
    throw "Base '$nombre' no permitida en modo ${Modo}: debe ser exactamente '$esperada' (respete las mayusculas)."
}
$url = "jdbc:postgresql://$($cfg.DbHost):$($cfg.DbPort)/$esperada"
Write-Host "   base: $url   usuario: $($cfg.DbUser)   puerto: $Puerto   modo: $Modo"
if ($Modo -eq 'dev') {
    Write-Host '   AVISO: dev usa incidesec_dev. El arranque solo lee, pero login y POST de la API SI escriben (sesiones, auditoria, incidentes). Para probar con escrituras use lab.' -ForegroundColor Yellow
}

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
# Se descartan las variables heredadas del OTRO entorno para que nada se mezcle.
foreach ($n in 'URL', 'USER', 'PASSWORD') { Remove-Item "Env:$otro$n" -ErrorAction SilentlyContinue }
Set-Item "Env:${pref}URL" $url
Set-Item "Env:${pref}USER" ([string]$cfg.DbUser)
if (-not (Get-Item "Env:${pref}PASSWORD" -ErrorAction SilentlyContinue)) {
    Set-Item "Env:${pref}PASSWORD" (Cargar-Secreto $archivoBd { A-Texto (Leer-Oculto "Contrasena de PostgreSQL para '$($cfg.DbUser)' en $esperada (se guardara cifrada)") })
} else { Write-Host "   contrasena de BD: tomada de la variable ${pref}PASSWORD ya definida" }
# Sin secreto de firma: la sesion es un token opaco en una cookie HttpOnly (ya no hay JWT; INCIDESEC_JWT_SECRET esta obsoleta).
# Navegador en http://localhost: la cookie va sin Secure SOLO con modo-local (el arranque falla si los origenes CORS no son locales).
Remove-Item Env:INCIDESEC_JWT_SECRET -ErrorAction SilentlyContinue
if (-not $env:INCIDESEC_SESION_COOKIE_SECURE) { $env:INCIDESEC_SESION_COOKIE_SECURE = 'false'; $env:INCIDESEC_SESION_MODO_LOCAL = 'true' }
Write-Host "   cookie de sesion: secure=$($env:INCIDESEC_SESION_COOKIE_SECURE) modo-local=$($env:INCIDESEC_SESION_MODO_LOCAL) (sin clave JWT)"
$env:INCIDESEC_BOOTSTRAP_ENABLED = 'false'
Write-Host '   valores cargados SOLO en este proceso; nada se imprime'

# ---------- 2a. MFA TOTP de laboratorio (opt-in, solo lab) ----------
if ($Totp) {
    Paso '2a. MFA TOTP de laboratorio'
    & (Join-Path $PSScriptRoot 'mfa-lab.ps1') Cargar
    $env:INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE = 'true'
    Write-Host '   TOTP habilitado para ESTA ejecucion del servidor (las variables se retiran de la consola al detenerlo; application.properties conserva totp-disponible=false y correo-disponible=false; mfaObligatorio no se toca)'
} else {
    # Sin -Totp nada hereda un valor anterior de la consola: MFA queda apagado por defecto.
    Remove-Item Env:INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE, Env:INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE, Env:INCIDESEC_MFA_SECRET, Env:INCIDESEC_MFA_TOTP_KEY -ErrorAction SilentlyContinue
}

# ---------- 2b. Almacen privado (logotipos y evidencias, fuera del repositorio) ----------
Paso '2b. Almacen privado'
. (Join-Path $PSScriptRoot 'almacen.ps1')
Preparar-Almacen $PSScriptRoot -SoloVerificar:$SoloVerificar

# ---------- 3. Herramientas ----------
foreach ($t in 'java', 'mvn') { if (-not (Get-Command $t -ErrorAction SilentlyContinue)) { throw "No se encontro '$t' en el PATH (ver backend\README.md seccion 1)." } }

# ---------- 4. Verificacion de la base efectiva (solo lectura) ----------
Paso '3. Verificacion JDBC (current_database)'
$pg = Get-ChildItem (Join-Path $env:USERPROFILE '.m2\repository\org\postgresql\postgresql') -Recurse -Filter 'postgresql-*.jar' -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -notmatch 'sources|javadoc' } | Sort-Object FullName | Select-Object -Last 1
if (-not $pg) { throw 'No se encontro el driver postgresql en ~/.m2. Ejecute antes: mvn -DskipTests package' }
$salida = & java -cp $pg.FullName (Join-Path $backend 'tools\VerificarEsquema.java') $verif
if ($LASTEXITCODE -ne 0 -or ($salida | Select-Object -First 1) -cnotmatch "base=$esperada ") {
    throw "La base efectiva no es $esperada o no hay conexion (codigo $LASTEXITCODE). Revise usuario/contrasena (.\scripts\iniciar.ps1 $Modo -OlvidarSecretos) y que PostgreSQL este activo. Abortado."
}
Write-Host "   $($salida | Select-Object -First 1)"
if ($SoloVerificar) { Write-Host "`nVerificacion correcta. No se arranco nada (-SoloVerificar)."; return }

# ---------- 5. Arranque ----------
if ($Modo -eq 'lab') {
    Paso '4. Laboratorio'
    $args2 = @{ Puerto = $Puerto; DominioA = $cfg.DominioA; DominioB = $cfg.DominioB }
    if ($Bootstrap) { $args2.Bootstrap = $true }
    if ($Reconstruir) { $args2.Reconstruir = $true }
    try {
        & (Join-Path $PSScriptRoot 'iniciar-laboratorio.ps1') @args2
        $codigo = $LASTEXITCODE
    } finally {
        # Las claves MFA no deben quedar en el entorno de la consola cuando el servidor se detiene.
        Remove-Item Env:INCIDESEC_MFA_SECRET, Env:INCIDESEC_MFA_TOTP_KEY, Env:INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE -ErrorAction SilentlyContinue
    }
    exit $codigo   # propaga el codigo de salida del lanzador (0 = detenido con normalidad; otro = fallo de arranque)
} else {
    if ($Bootstrap) { throw '-Bootstrap solo existe en modo lab.' }
    Paso '4. Desarrollo (mvn spring-boot:run, Ctrl+C para detener)'
    Push-Location $backend
    try { & mvn -B -ntp spring-boot:run "-Dspring-boot.run.arguments=--server.port=$Puerto" } finally { Pop-Location }
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }   # propaga el fallo de arranque a herramientas automatizadas
}
