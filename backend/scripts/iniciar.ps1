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

  lab habilita SIEMPRE MFA TOTP de laboratorio: genera UNA sola vez INCIDESEC_MFA_SECRET e INCIDESEC_MFA_TOTP_KEY (nunca las regenera),
  las guarda con DPAPI (ver scripts\mfa-lab.ps1) y las carga solo en el proceso del backend. Si los factores TOTP de las organizaciones de
  laboratorio (DominioA/DominioB) fueron cifrados con otra clave, el backend aborta con diagnostico sin tocar nada. No activa mfaObligatorio
  (politica de cada organizacion) ni el OTP por correo. -Totp se acepta por compatibilidad (ya no hace falta); -SinTotp lo desactiva.

  lab habilita el asistente LLM SOLO si Ollama responde en 127.0.0.1:11434 y tiene el modelo (LlmModelo en config\local.psd1; por defecto
  qwen2.5:7b-instruct). Si no, el chat queda apagado y lo indica. -SinLlm lo desactiva. Nunca se usa un proveedor remoto.

  -SmtpReal (solo lab) usa un SMTP real aportado por el estudiante (config\local.psd1 + contrasena oculta cifrada); excluyente con -Correo.
  -Correo (solo lab) habilita el OTP por correo contra Mailpit LOCAL (scripts\mailpit-lab.ps1: loopback, sin relay, panel http://127.0.0.1:8025).
  No es entrega externa real: para un buzon privado se usa un SMTP autentico (docs\arquitectura\GUIA_SMTP_Y_OTP_CORREO.md).

  Este script jamas ejecuta bootstrap salvo que se pase -Bootstrap (solo modo lab) y cada modo apunta a una sola base: dev -> incidesec_dev, lab -> Incidesec_test.
#>
param(
    [Parameter(Mandatory, Position = 0)][ValidateSet('dev', 'lab')][string]$Modo,
    [switch]$Bootstrap,
    [switch]$Reconstruir,
    [switch]$SoloVerificar,
    [switch]$Totp,
    [switch]$SinTotp,
    [switch]$SinLlm,
    [switch]$Correo,
    [switch]$SmtpReal,
    [switch]$OlvidarSecretos,
    [int]$Puerto = 0
)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$dirSecretos = Join-Path $env:LOCALAPPDATA 'IncideSec'
$archivoBd = Join-Path $dirSecretos 'bd-test.pwd'
$archivoJwt = Join-Path $dirSecretos 'jwt.key'

function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }
# Claves MFA, SMTP y LLM solo viven mientras corre el servidor: se retiran de la consola al terminar, al fallar o con -SoloVerificar.
function Limpiar-Entorno { Remove-Item Env:INCIDESEC_LLM_HABILITADO, Env:INCIDESEC_LLM_MODELO, Env:INCIDESEC_LLM_URL, Env:INCIDESEC_LLM_PROTOCOLO, Env:INCIDESEC_LLM_PERMITIR_REMOTO, Env:INCIDESEC_LLM_API_KEY, Env:INCIDESEC_MFA_SECRET, Env:INCIDESEC_MFA_TOTP_KEY, Env:INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE, Env:INCIDESEC_SEGURIDAD_MFA_DOMINIOS_CONTINUIDAD, Env:INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE, Env:SPRING_MAIL_HOST, Env:SPRING_MAIL_PORT, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_TRUST, Env:SPRING_MAIL_USERNAME, Env:SPRING_MAIL_PASSWORD, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_ENABLE, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED, Env:INCIDESEC_MFA_REMITENTE -ErrorAction SilentlyContinue }
trap { Limpiar-Entorno; break }
. (Join-Path $PSScriptRoot 'jar.ps1')

if ($Bootstrap -and $Modo -ne 'lab') { throw '-Bootstrap solo existe en modo lab.' }
if ($Totp -and $Modo -ne 'lab') { throw '-Totp solo existe en modo lab (MFA TOTP de laboratorio).' }
if ($Correo -and $Modo -ne 'lab') { throw '-Correo solo existe en modo lab (OTP por correo con Mailpit local).' }
if ($SmtpReal -and $Modo -ne 'lab') { throw '-SmtpReal solo existe en modo lab.' }
if ($SmtpReal -and $Correo) { throw '-SmtpReal y -Correo (Mailpit) son excluyentes.' }
if ($Totp -and $SinTotp) { throw '-Totp y -SinTotp son excluyentes.' }
# Desde 2026-11-12 el laboratorio habilita TOTP por defecto (-Totp queda como alias sin efecto adicional).
$conTotp = $Modo -eq 'lab' -and -not $SinTotp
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
if ($conTotp -or $Correo -or $SmtpReal) {
    Paso '2a. MFA de laboratorio'
    & (Join-Path $PSScriptRoot 'mfa-lab.ps1') Cargar
}
if ($conTotp) {
    $env:INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE = 'true'
    # Continuidad estricta solo para las organizaciones del estudiante: un factor suyo cifrado con otra clave aborta el arranque.
    $env:INCIDESEC_SEGURIDAD_MFA_DOMINIOS_CONTINUIDAD = "$($cfg.DominioA),$($cfg.DominioB)"
    Write-Host '   TOTP habilitado para ESTA ejecucion del servidor (las variables se retiran de la consola al detenerlo; application.properties conserva totp-disponible=false y correo-disponible=false; mfaObligatorio no se toca)'
} else { Remove-Item Env:INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE, Env:INCIDESEC_SEGURIDAD_MFA_DOMINIOS_CONTINUIDAD -ErrorAction SilentlyContinue }
if ($Correo) {
    # OTP por correo contra Mailpit LOCAL (loopback, STARTTLS con certificado autofirmado de laboratorio, sin autenticacion).
    # GuardiaSmtpRelajado hace fallar el arranque si estas relajaciones se usan con un servidor que no sea localhost.
    & (Join-Path $PSScriptRoot 'mailpit-lab.ps1') Iniciar
    $env:INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE = 'true'
    $env:SPRING_MAIL_HOST = 'localhost'; $env:SPRING_MAIL_PORT = '1025'
    $env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH = 'false'; $env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_TRUST = 'localhost'
    Write-Host '   OTP por correo habilitado contra Mailpit local: panel http://127.0.0.1:8025 (las variables se retiran de la consola al detenerlo)'
} elseif ($SmtpReal) {
    # OTP por correo con un SMTP REAL aportado por el estudiante: host/puerto/modo/usuario en config\local.psd1 (no sensibles) y la
    # contrasena de aplicacion pedida oculta y guardada cifrada (DPAPI). Se conservan los valores seguros por defecto: STARTTLS obligatorio
    # (587) o TLS implicito (465), autenticacion y verificacion de identidad del servidor. Nada de esto relaja la seguridad.
    foreach ($k in 'SmtpHost', 'SmtpPuerto', 'SmtpUsuario') { if (-not $cfg[$k]) { throw "Falta $k en config\local.psd1 (ver local.example.psd1)." } }
    $modoSmtp = if ($cfg.SmtpModo) { [string]$cfg.SmtpModo } else { 'STARTTLS' }
    if ($modoSmtp -cnotin 'STARTTLS', 'SSL') { throw "SmtpModo debe ser 'STARTTLS' o 'SSL'." }
    $archivoSmtp = Join-Path $dirSecretos 'smtp-real.pwd'
    $env:SPRING_MAIL_PASSWORD = Cargar-Secreto $archivoSmtp { A-Texto (Leer-Oculto "Contrasena de aplicacion SMTP de '$($cfg.SmtpUsuario)' (se guardara cifrada; no la pegue en el chat)") }
    $env:INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE = 'true'
    $env:SPRING_MAIL_HOST = [string]$cfg.SmtpHost; $env:SPRING_MAIL_PORT = [string]$cfg.SmtpPuerto; $env:SPRING_MAIL_USERNAME = [string]$cfg.SmtpUsuario
    $env:INCIDESEC_MFA_REMITENTE = if ($cfg.SmtpRemitente) { [string]$cfg.SmtpRemitente } else { [string]$cfg.SmtpUsuario }
    if ($modoSmtp -eq 'SSL') {
        $env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_ENABLE = 'true'
        $env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE = 'false'; $env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED = 'false'
    }
    Write-Host "   OTP por correo con SMTP real ($($cfg.SmtpHost):$($cfg.SmtpPuerto), modo $modoSmtp). La entrega externa NO esta validada hasta recibir el mensaje en un buzon privado controlado."
} else {
    # Sin -Correo nada hereda un valor anterior de la consola: el OTP por correo queda apagado por defecto.
    Remove-Item Env:INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE, Env:SPRING_MAIL_HOST, Env:SPRING_MAIL_PORT, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_TRUST, Env:SPRING_MAIL_USERNAME, Env:SPRING_MAIL_PASSWORD, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_ENABLE, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED, Env:INCIDESEC_MFA_REMITENTE -ErrorAction SilentlyContinue
}
if (-not ($conTotp -or $Correo -or $SmtpReal)) { Remove-Item Env:INCIDESEC_MFA_SECRET, Env:INCIDESEC_MFA_TOTP_KEY -ErrorAction SilentlyContinue }

# ---------- 2a2. Asistente LLM local (solo lab; solo si Ollama responde en loopback y tiene el modelo) ----------
# Siempre loopback: se descarta cualquier URL, clave o permiso de proveedor remoto heredado de la consola.
Remove-Item Env:INCIDESEC_LLM_HABILITADO, Env:INCIDESEC_LLM_MODELO, Env:INCIDESEC_LLM_API_KEY -ErrorAction SilentlyContinue
# Protocolo nativo de Ollama: fija num_ctx (el endpoint /v1 truncaba el prompt a ~2048 tokens y perdia las instrucciones).
$env:INCIDESEC_LLM_URL = 'http://127.0.0.1:11434'; $env:INCIDESEC_LLM_PROTOCOLO = 'ollama'; $env:INCIDESEC_LLM_PERMITIR_REMOTO = 'false'
if ($Modo -eq 'lab' -and -not $SinLlm) {
    $modeloLlm = if ($cfg.LlmModelo) { [string]$cfg.LlmModelo } else { 'qwen2.5:7b-instruct' }
    try {
        $tags = Invoke-RestMethod -Uri 'http://127.0.0.1:11434/api/tags' -TimeoutSec 3
        if (@($tags.models | Where-Object { $_.name -eq $modeloLlm -or $_.model -eq $modeloLlm }).Count -gt 0) {
            $env:INCIDESEC_LLM_HABILITADO = 'true'; $env:INCIDESEC_LLM_MODELO = $modeloLlm
            Write-Host "   asistente LLM habilitado: modelo $modeloLlm en Ollama local (127.0.0.1:11434)"
        } else { Write-Host "   asistente LLM apagado: Ollama responde pero no tiene el modelo $modeloLlm (ollama pull $modeloLlm)" }
    } catch { Write-Host '   asistente LLM apagado: Ollama no responde en 127.0.0.1:11434 (el chat lo indicara)' }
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
if ($SoloVerificar) { Limpiar-Entorno; Write-Host "`nVerificacion correcta. No se arranco nada (-SoloVerificar)."; return }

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
        Limpiar-Entorno
    }
    exit $codigo   # propaga el codigo de salida del lanzador (0 = detenido con normalidad; otro = fallo de arranque)
} else {
    if ($Bootstrap) { throw '-Bootstrap solo existe en modo lab.' }
    Paso '4. Desarrollo (mvn spring-boot:run, Ctrl+C para detener)'
    Push-Location $backend
    try { & mvn -B -ntp spring-boot:run "-Dspring-boot.run.arguments=--server.port=$Puerto" } finally { Pop-Location }
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }   # propaga el fallo de arranque a herramientas automatizadas
}
