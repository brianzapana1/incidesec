<#
.SYNOPSIS
  Arranca IncideSec en modo DEMOSTRACION (perfil staging) en este PC, solo en 127.0.0.1, sobre la base nueva incidesec_staging.
.DESCRIPTION
  Uso cotidiano (raiz del repositorio), SIN parametros:  .\deploy\demo-windows\iniciar-demo.ps1
  Parametros opcionales: [-Dominio x.y.z] [-Puerto 8080] [-SinSmtp] [-SinLlm] [-BootstrapSuperadmin] [-Jar ruta]
  - Dominio: -Dominio, o DemoDominio de backend\config\local.psd1 (valor no sensible; ignorado por Git), o demo.incidesec.mayecy.com.
  - SMTP real: automatico si local.psd1 tiene SmtpHost/SmtpPuerto/SmtpUsuario Y existe smtp-real.pwd (mismo criterio que iniciar.ps1 lab); -SinSmtp lo apaga. -Smtp se mantiene (lo exige).
  - Nexo (Ollama/Qwen): automatico si Ollama responde en 127.0.0.1:11434 y tiene el modelo (LlmModelo de local.psd1 o qwen2.5:7b-instruct); siempre loopback; -SinLlm lo apaga.
  - Clasificador IA (TF-IDF + LinearSVC): solo si el servicio ya escucha en 127.0.0.1:8090 Y existe ia-token.key (DPAPI) en la carpeta de secretos de la demo; este script NO lo arranca.
  - El bootstrap del SUPERADMIN ya se hizo: -BootstrapSuperadmin NO se usa en el arranque normal.
  - La base es siempre incidesec_staging: no cambia de base ni relaja las protecciones de staging.
  - Requiere .\deploy\demo-windows\preparar-bd.ps1 ejecutado antes y el JAR del build aislado (o -Jar).
  - Secretos: DPAPI en %LOCALAPPDATA%\IncideSec\demo (este usuario y equipo). INCIDESEC_MFA_SECRET e INCIDESEC_MFA_TOTP_KEY se generan
    al azar UNA vez y NUNCA se regeneran (perder totp.key invalida los TOTP inscritos). No se usan las claves del laboratorio.
  - TOTP autorizado en staging (GuardiaTotpLaboratorio) y plano de plataforma (SUPERADMIN) encendido; URL publica = https://<Dominio>.
  - -Smtp: reutiliza el SMTP real del laboratorio (backend\config\local.psd1 + smtp-real.pwd); sin el, las invitaciones quedan FALLIDO.
  - -BootstrapSuperadmin: pide correo y contrasena TEMPORAL (oculta) del primer SUPERADMIN solo para este proceso; si ya existe uno, no hace nada.
  - El backend escucha SOLO en 127.0.0.1: lo publican Caddy (127.0.0.1:8088) y Cloudflare Tunnel + Access (ver README.md).
#>
param([string]$Dominio, [int]$Puerto = 8080, [switch]$Smtp, [switch]$SinSmtp, [switch]$SinLlm, [switch]$BootstrapSuperadmin, [string]$Jar)
$ErrorActionPreference = 'Stop'
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$backend = Join-Path $repo 'backend'
. (Join-Path $backend 'scripts\jar.ps1')
$dirDemo = Join-Path $env:LOCALAPPDATA 'IncideSec\demo'
$dirLab = Join-Path $env:LOCALAPPDATA 'IncideSec'
$archivoCfg = Join-Path $backend 'config\local.psd1'
$cfgLocal = if (Test-Path $archivoCfg) { Import-PowerShellDataFile $archivoCfg } else { @{} }
if (-not $Dominio) { $Dominio = if ($cfgLocal.DemoDominio) { [string]$cfgLocal.DemoDominio } else { 'demo.incidesec.mayecy.com' } }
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
$smtpListo = [bool]($cfgLocal.SmtpHost -and $cfgLocal.SmtpPuerto -and $cfgLocal.SmtpUsuario -and (Test-Path (Join-Path $dirLab 'smtp-real.pwd')))
if ($SinSmtp) { $Smtp = $false } elseif (-not $Smtp -and $smtpListo) { $Smtp = $true }
if (-not $Smtp) { Write-Host '   SMTP real apagado (sin configuracion completa o -SinSmtp): las invitaciones y el OTP por correo quedaran FALLIDO.' -ForegroundColor Yellow }
if ($Smtp) {
    $cfg = Import-PowerShellDataFile $archivoCfg
    foreach ($k in 'SmtpHost', 'SmtpPuerto', 'SmtpUsuario') { if (-not $cfg[$k]) { throw "Falta $k en backend\config\local.psd1." } }
    $vars.SPRING_MAIL_HOST = [string]$cfg.SmtpHost; $vars.SPRING_MAIL_PORT = [string]$cfg.SmtpPuerto; $vars.SPRING_MAIL_USERNAME = [string]$cfg.SmtpUsuario
    $vars.SPRING_MAIL_PASSWORD = Leer (Join-Path $dirLab 'smtp-real.pwd')
    $vars.INCIDESEC_MFA_REMITENTE = if ($cfg.SmtpRemitente) { [string]$cfg.SmtpRemitente } else { [string]$cfg.SmtpUsuario }
    $vars.INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE = 'true'
    if ($cfg.SmtpModo -eq 'SSL') { $vars.SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_ENABLE = 'true'; $vars.SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE = 'false'; $vars.SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED = 'false' }
}
# Nexo: Ollama local con el modelo ya instalado (mismo criterio que iniciar.ps1 lab). Siempre loopback; nada remoto.
if (-not $SinLlm) {
    $modeloLlm = if ($cfgLocal.LlmModelo) { [string]$cfgLocal.LlmModelo } else { 'qwen2.5:7b-instruct' }
    try {
        $tags = Invoke-RestMethod -Uri 'http://127.0.0.1:11434/api/tags' -TimeoutSec 3
        if (@($tags.models | Where-Object { $_.name -eq $modeloLlm -or $_.model -eq $modeloLlm }).Count -gt 0) {
            $vars.INCIDESEC_LLM_HABILITADO = 'true'; $vars.INCIDESEC_LLM_MODELO = $modeloLlm; $vars.INCIDESEC_LLM_URL = 'http://127.0.0.1:11434'
            $vars.INCIDESEC_LLM_PROTOCOLO = 'ollama'; $vars.INCIDESEC_LLM_PERMITIR_REMOTO = 'false'
            Write-Host "   Nexo habilitado: modelo $modeloLlm en Ollama local (127.0.0.1:11434)"
        } else { Write-Host "   Nexo apagado: Ollama responde pero no tiene el modelo $modeloLlm" -ForegroundColor Yellow }
    } catch { Write-Host '   Nexo apagado: Ollama no responde en 127.0.0.1:11434' -ForegroundColor Yellow }
}
# Clasificador IA: no se arranca aqui; se habilita solo si ya escucha y el token fue guardado por el operador.
$archivoTokenIa = Join-Path $dirDemo 'ia-token.key'
if (Test-Path $archivoTokenIa) {
    try {
        [void](Invoke-WebRequest -Uri 'http://127.0.0.1:8090/' -TimeoutSec 2 -UseBasicParsing -ErrorAction Stop)
        $vars.INCIDESEC_IA_HABILITADA = 'true'; $vars.INCIDESEC_IA_URL = 'http://127.0.0.1:8090'; $vars.INCIDESEC_IA_TOKEN = (Leer $archivoTokenIa)
        Write-Host '   Clasificador IA habilitado (servicio en 127.0.0.1:8090).'
    } catch { Write-Host '   Clasificador IA apagado: el servicio no escucha en 127.0.0.1:8090' -ForegroundColor Yellow }
} else { Write-Host '   Clasificador IA apagado: falta ia-token.key (ver docs: ia\README.md).' -ForegroundColor Yellow }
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

# Caddy (127.0.0.1:8088) es el origen del tunel: sin el, Cloudflare responde 502 aunque el backend este vivo. Si 8088 ya esta ocupado
# se respeta (otro Caddy ya sirve); si no, se arranca aqui con el frontend ya compilado y se detiene al salir.
$caddy = $null
$dist = Join-Path $repo 'frontend\dist'
if (-not (Get-NetTCPConnection -LocalPort 8088 -State Listen -ErrorAction SilentlyContinue)) {
    $exeCaddy = (Get-Command caddy -ErrorAction SilentlyContinue).Source
    if (-not $exeCaddy) { $exeCaddy = Join-Path $env:LOCALAPPDATA 'Microsoft\WinGet\Links\caddy.exe' }
    if (-not (Test-Path (Join-Path $dist 'index.html'))) { Write-Host '   Caddy NO arrancado: falta frontend\dist (cd frontend; pnpm build). app.mayecy.com dara 502.' -ForegroundColor Yellow }
    elseif (-not (Test-Path $exeCaddy)) { Write-Host '   Caddy NO arrancado: no se encuentra caddy.exe. app.mayecy.com dara 502.' -ForegroundColor Yellow }
    else {
        $env:INCIDESEC_FRONTEND_DIST = $dist
        $caddy = Start-Process $exeCaddy -ArgumentList 'run', '--config', (Join-Path $PSScriptRoot 'Caddyfile') -WindowStyle Hidden -PassThru
        Write-Host '   Caddy arrancado en 127.0.0.1:8088 (sirve frontend\dist y proxy de /api al backend).'
    }
} else { Write-Host '   Caddy: 8088 ya esta en uso, se conserva.' }

# Variables SOLO en este proceso de PowerShell y en el hijo Java; se retiran al terminar.
try {
    foreach ($k in $vars.Keys) { Set-Item "Env:$k" $vars[$k] }
    Write-Host "IncideSec DEMO: perfil staging, base incidesec_staging, http://127.0.0.1:$Puerto (origen publico $origen). Ctrl+C para detener."
    & (Obtener-Java) -jar $jarEjecucion '--spring.profiles.active=staging' "--server.port=$Puerto" '--server.address=127.0.0.1'
    if ($LASTEXITCODE -ne 0) { Write-Host "Java termino con codigo $LASTEXITCODE (revise las lineas anteriores)." -ForegroundColor Red }
} finally {
    foreach ($k in $vars.Keys) { Remove-Item "Env:$k" -ErrorAction SilentlyContinue }
    Remove-Item Env:INCIDESEC_FRONTEND_DIST -ErrorAction SilentlyContinue
    if ($caddy -and -not $caddy.HasExited) { Stop-Process -Id $caddy.Id -Force -ErrorAction SilentlyContinue }
}
