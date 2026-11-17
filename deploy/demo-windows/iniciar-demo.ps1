<#
.SYNOPSIS
  Arranca IncideSec en modo DEMOSTRACION (perfil staging) en este PC, solo en 127.0.0.1, sobre la base nueva incidesec_staging.
.DESCRIPTION
  Uso (raiz del repositorio):  .\deploy\demo-windows\iniciar-demo.ps1 [-Dominio demo.incidesec.mayecy.com] [-Puerto 8080] [-Smtp] [-BootstrapSuperadmin]
  - Requiere .\deploy\demo-windows\preparar-bd.ps1 ejecutado antes y el JAR del build aislado (o -Jar).
  - Secretos: DPAPI en %LOCALAPPDATA%\IncideSec\demo (este usuario y equipo). INCIDESEC_MFA_SECRET e INCIDESEC_MFA_TOTP_KEY se generan
    al azar UNA vez y NUNCA se regeneran (perder totp.key invalida los TOTP inscritos). No se usan las claves del laboratorio.
  - TOTP autorizado en staging (GuardiaTotpLaboratorio) y plano de plataforma (SUPERADMIN) encendido; URL publica = https://<Dominio>.
  - -Smtp: reutiliza el SMTP real del laboratorio (backend\config\local.psd1 + smtp-real.pwd); sin el, las invitaciones quedan FALLIDO.
  - -BootstrapSuperadmin: pide correo y contrasena TEMPORAL (oculta) del primer SUPERADMIN solo para este proceso; si ya existe uno, no hace nada.
  - El backend escucha SOLO en 127.0.0.1: lo publican Caddy (127.0.0.1:8088) y Cloudflare Tunnel + Access (ver README.md).
#>
param([string]$Dominio = 'demo.incidesec.mayecy.com', [int]$Puerto = 8080, [switch]$Smtp, [switch]$BootstrapSuperadmin, [string]$Jar)
$ErrorActionPreference = 'Stop'
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$backend = Join-Path $repo 'backend'
. (Join-Path $backend 'scripts\jar.ps1')
$dirDemo = Join-Path $env:LOCALAPPDATA 'IncideSec\demo'
$dirLab = Join-Path $env:LOCALAPPDATA 'IncideSec'
if ($Dominio -notmatch '^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$') { throw "Dominio invalido: $Dominio" }

function Leer([string]$archivo) {
    try { $p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR(((Get-Content $archivo -Raw).Trim() | ConvertTo-SecureString)) }
    catch { throw "No se pudo descifrar $archivo (otro usuario o equipo)." }
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
}
function Clave32([string]$archivo) {
    if (-not (Test-Path $archivo)) {
        $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
        ConvertTo-SecureString ([Convert]::ToBase64String($b)) -AsPlainText -Force | ConvertFrom-SecureString | Set-Content $archivo
        Write-Host "   clave nueva generada y cifrada (DPAPI): $archivo  -> respaldela (mfa-lab.ps1 Exportar no la cubre)" -ForegroundColor Yellow
    }
    Leer $archivo
}
function Oculto([string]$etiqueta) {
    $s = Read-Host $etiqueta -AsSecureString
    $p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
}

$appPwd = Join-Path $dirDemo 'app-db.pwd'
if (-not (Test-Path $appPwd)) { throw "Falta ${appPwd}: ejecute antes .\deploy\demo-windows\preparar-bd.ps1" }
Exigir-Entorno-Spring-Limpio
$origen = "https://$Dominio"
$vars = [ordered]@{
    INCIDESEC_DB_URL = 'jdbc:postgresql://localhost:5432/incidesec_staging'; INCIDESEC_DB_USER = 'incidesec_app'; INCIDESEC_DB_PASSWORD = (Leer $appPwd)
    INCIDESEC_CORS_ORIGINS = $origen; INCIDESEC_PLATAFORMA_HABILITADA = 'true'; INCIDESEC_PLATAFORMA_URL_PUBLICA = $origen
    INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE = 'true'; INCIDESEC_MFA_TOTP_AUTORIZADO_STAGING = 'true'
    INCIDESEC_MFA_SECRET = (Clave32 (Join-Path $dirDemo 'mfa-secret.key')); INCIDESEC_MFA_TOTP_KEY = (Clave32 (Join-Path $dirDemo 'totp.key'))
    INCIDESEC_EVIDENCIAS_DIR = (Join-Path $dirDemo 'almacen\evidencias'); INCIDESEC_LOGO_DIR = (Join-Path $dirDemo 'almacen\logos')
    INCIDESEC_BOOTSTRAP_ENABLED = 'false'; INCIDESEC_IA_HABILITADA = 'false'; INCIDESEC_LLM_HABILITADO = 'false'
    INCIDESEC_WAZUH_PULL_HABILITADO = 'false'; INCIDESEC_NOTIFICACIONES_SENALES = 'false'; INCIDESEC_NOTIFICACIONES_CORREO = 'false'
    # Caddy y cloudflared corren en este PC: solo loopback es proxy de confianza (la IP del visitante sale de X-Forwarded-For de cloudflared).
    SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES = '127\.0\.0\.1|0:0:0:0:0:0:0:1|::1'; INCIDESEC_MFA_CAPTURA_LOCAL = 'false'
}
foreach ($d in $vars.INCIDESEC_EVIDENCIAS_DIR, $vars.INCIDESEC_LOGO_DIR) { [void][IO.Directory]::CreateDirectory($d) }
if ($Smtp) {
    $cfg = Import-PowerShellDataFile (Join-Path $backend 'config\local.psd1')
    foreach ($k in 'SmtpHost', 'SmtpPuerto', 'SmtpUsuario') { if (-not $cfg[$k]) { throw "Falta $k en backend\config\local.psd1." } }
    $vars.SPRING_MAIL_HOST = [string]$cfg.SmtpHost; $vars.SPRING_MAIL_PORT = [string]$cfg.SmtpPuerto; $vars.SPRING_MAIL_USERNAME = [string]$cfg.SmtpUsuario
    $vars.SPRING_MAIL_PASSWORD = Leer (Join-Path $dirLab 'smtp-real.pwd')
    $vars.INCIDESEC_MFA_REMITENTE = if ($cfg.SmtpRemitente) { [string]$cfg.SmtpRemitente } else { [string]$cfg.SmtpUsuario }
    $vars.INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE = 'true'
    if ($cfg.SmtpModo -eq 'SSL') { $vars.SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_ENABLE = 'true'; $vars.SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE = 'false'; $vars.SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED = 'false' }
}
if ($BootstrapSuperadmin) {
    $correo = (Read-Host 'Correo del primer SUPERADMIN (su buzon real)').Trim()
    $vars.INCIDESEC_PLATAFORMA_BOOTSTRAP = 'true'; $vars.INCIDESEC_PLATAFORMA_BOOTSTRAP_CORREO = $correo
    $vars.INCIDESEC_PLATAFORMA_BOOTSTRAP_PASSWORD = Oculto 'Contrasena TEMPORAL (>= 15 caracteres; se cambia en el primer acceso; no se guarda)'
    if ($vars.INCIDESEC_PLATAFORMA_BOOTSTRAP_PASSWORD.Length -lt 15) { throw 'La contrasena temporal debe tener al menos 15 caracteres.' }
}
if (-not $Jar) { $Jar = Join-Path $env:LOCALAPPDATA 'IncideSec\build-aislado\backend-0.0.1-SNAPSHOT.jar' }
$motivo = Test-JarEjecutable $Jar
if ($motivo) { throw "JAR no ejecutable ($motivo): $Jar (mvn -B -ntp -f backend\pom.xml -Dincidesec.build.dir=%LOCALAPPDATA%\IncideSec\build-aislado -DskipTests package)" }
$jarEjecucion = Copiar-JarDeEjecucion $Jar

# Variables SOLO en este proceso de PowerShell y en el hijo Java; se retiran al terminar.
try {
    foreach ($k in $vars.Keys) { Set-Item "Env:$k" $vars[$k] }
    Write-Host "IncideSec DEMO: perfil staging, base incidesec_staging, http://127.0.0.1:$Puerto (origen publico $origen). Ctrl+C para detener."
    & (Obtener-Java) -jar $jarEjecucion '--spring.profiles.active=staging' "--server.port=$Puerto" '--server.address=127.0.0.1'
    if ($LASTEXITCODE -ne 0) { Write-Host "Java termino con codigo $LASTEXITCODE (revise las lineas anteriores)." -ForegroundColor Red }
} finally {
    foreach ($k in $vars.Keys) { Remove-Item "Env:$k" -ErrorAction SilentlyContinue }
}
