<#
.SYNOPSIS
  Entorno UNICO del backend del escenario local integral (lo usan escenario-real.ps1 Reanudar y escenario-actualizar.ps1: una sola definicion, sin copias que se desalineen).

.DESCRIPTION
  Se carga con dot-sourcing:   . (Join-Path $PSScriptRoot 'escenario-entorno.ps1')
  Obtener-EntornoBackendEscenario -Dir <escenario-real> -Base <incidesec_recon_xxxxxxxx>   devuelve una tabla hash de variables de entorno para el proceso del backend.
  Los secretos solo viajan en memoria hacia el proceso hijo (el llamador los retira de la consola al terminar); nada se imprime ni se escribe.

  Capacidades que habilita (cada una solo si su precondicion privada existe; si falta, lo dice y sigue sin ella):
   - IA 1, evaluacion de correo, Nexo (Ollama local), evidencias, credenciales salientes cifradas.
   - Wazuh local: %LOCALAPPDATA%\IncideSec\wazuh-local\config.json (wazuh-local.ps1 Configurar): destino loopback administrado y truststore verificado.
   - TOTP: claves de %LOCALAPPDATA%\IncideSec\mfa-secret.key y mfa-totp.key (mfa-lab.ps1 Cargar las crea una vez). NO activa MFA obligatorio.
   - OTP y avisos por correo con el SMTP SALIENTE ya configurado por el propietario (backend\config\local.psd1 + smtp-real.pwd, DPAPI). No es el SMTP Java receptor.
   - Senales relevantes -> notificaciones internas, y aviso por correo de las prioridades CRITICA y ALTA.
#>
function A-TextoDpapi([string]$archivo) {
    $s = (Get-Content $archivo -Raw).Trim() | ConvertTo-SecureString
    $p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
}

function Obtener-EntornoBackendEscenario([Parameter(Mandatory)][string]$Dir, [Parameter(Mandatory)][string]$Base, [int]$PuertoIa = 18091, [int]$PuertoReact = 5173) {
    if ($Base -cnotmatch '^incidesec_recon_[a-z0-9]{8}$') { throw "La base '$Base' no es una base desechable." }
    $local = Join-Path $env:LOCALAPPDATA 'IncideSec'
    $e = @{ INCIDESEC_TEST_DB_URL = "jdbc:postgresql://localhost:5432/$Base"; INCIDESEC_SESION_COOKIE_SECURE = 'false'; INCIDESEC_SESION_MODO_LOCAL = 'true'; INCIDESEC_CORS_ORIGINS = "http://localhost:$PuertoReact"
            INCIDESEC_LOGO_DIR = (Join-Path $Dir 'logos'); INCIDESEC_EVIDENCIAS_DIR = (Join-Path $Dir 'evidencias'); INCIDESEC_BOOTSTRAP_ENABLED = 'false'
            INCIDESEC_IA_HABILITADA = 'true'; INCIDESEC_IA_URL = "http://127.0.0.1:$PuertoIa"; INCIDESEC_IA_TOKEN = (Get-Content (Join-Path $Dir 'ia-token.txt') -Raw).Trim()
            INCIDESEC_CORREO_EVALUACION_HABILITADA = 'true'; INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO = 'true'; INCIDESEC_PLANIFICADOR_HABILITADO = 'true'
            INCIDESEC_LLM_HABILITADO = 'true'; INCIDESEC_LLM_MODELO = 'qwen2.5:7b-instruct'; INCIDESEC_LLM_URL = 'http://127.0.0.1:11434'; INCIDESEC_LLM_PROTOCOLO = 'ollama'; INCIDESEC_LLM_PERMITIR_REMOTO = 'false'
            INCIDESEC_IA_PERMITIR_NO_VALIDADO = 'true' }
    $kf = Join-Path $Dir 'clave-cifrado.txt'
    if (Test-Path $kf) { $e.INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO = $kf }
    # S105: configuracion PERSISTENTE de la base PRINCIPAL definitiva (V13+V14 aplicadas): el arranque ordinario ya no depende de recordar -ConRetencionPorPolitica ni -ConEntregaPrivadaMfa.
    # Solo para esa base: una base de ensayo con el esquema congelado no tiene V14 y la propiedad de retencion por politica fallaria al guardar la decision.
    if ($Base -ceq 'incidesec_recon_43r5oi3t') {
        $e.INCIDESEC_CORREO_EVALUACION_RETENCION_POR_POLITICA_DECIDE = 'true'   # incidesec.correo.evaluacion.retencion-por-politica-decide
        # S107: piloto controlado del motor (modelo no validado + PHISHING/SPAM sin evidencia tecnica => retencion preventiva liberable) solo mientras exista ia-piloto.json (mismo interruptor que el modelo piloto).
        if (Test-Path (Join-Path $Dir 'ia-piloto.json')) {
            $e.INCIDESEC_CORREO_EVALUACION_PILOTO_CONTROLADO = 'true'
            # V15 (check3 admite IA1_*_PILOTO): la retencion preventiva pasa a ser DECISION ejecutable. Sin V15 NO se activa (el INSERT violaria la restriccion y quedaria INCIERTA sin veredicto).
            $pgBin = if (Test-Path 'D:\Program Files\bin\psql.exe') { 'D:\Program Files\bin' } else { Split-Path (Get-Command psql -ErrorAction SilentlyContinue).Source }
            if ($pgBin -and $env:INCIDESEC_TEST_DB_USER -and $env:INCIDESEC_TEST_DB_PASSWORD) {
                $env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
                $def = & (Join-Path $pgBin 'psql.exe') -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $Base -X -A -t -c "select pg_get_constraintdef(oid) from pg_constraint where conname='evaluaciones_correo_check3'" 2>$null
                if (($def -join ' ') -match 'IA1_PHISHING_PILOTO') { $e.INCIDESEC_CORREO_EVALUACION_RETENCION_PREVENTIVA_DECIDE = 'true' }
            }
        }
        $ej = Join-Path $Dir 'escenario.json'
        if (Test-Path $ej) {
            $j = Get-Content $ej -Raw | ConvertFrom-Json
            $doms = @($j.dominioA, $j.dominioB) | Where-Object { $_ -and $_ -match '\.test$' }
            # S107.12: ruta privada INDEPENDIENTE para otra organizacion (Mayecy), con su propio SMTP por otro tunel SSH. Solo si existe escenario-real\ruta-mayecy.json
            # {"dominio":"mayecy.com","puerto":2531}. Nunca toca la ruta de Laboratorio A (2530); dominio y puerto validados; el backend exige host loopback y rechaza dominios repetidos.
            $rm = Join-Path $Dir 'ruta-mayecy.json'
            if (Test-Path $rm) {
                $m = Get-Content $rm -Raw | ConvertFrom-Json
                if ($m.dominio -cmatch '^[a-z0-9]([a-z0-9.-]*[a-z0-9])?\.[a-z]{2,63}$' -and [int]$m.puerto -ge 1024 -and [int]$m.puerto -le 65535 -and [int]$m.puerto -ne 2530 -and [int]$m.puerto -ne 1143 -and $m.dominio -notin $doms) {
                    $e.INCIDESEC_MFA_ENTREGA_PRIVADA_RUTAS = "$($m.dominio)=127.0.0.1:$([int]$m.puerto)"
                } else { Write-Host 'AVISO: ruta-mayecy.json no es valida (dominio, puerto 1024-65535 distinto de 2530/1143, no repetido): la ruta de Mayecy NO se activa.' -ForegroundColor Yellow }
            }
            if ($doms) {   # incidesec.mfa.entrega-privada.{dominios,host,puerto}: OTP por el SMTP propio (loopback/tunel) solo a estos dominios; Gmail sigue para el resto
                $e.INCIDESEC_MFA_ENTREGA_PRIVADA_DOMINIOS = ($doms -join ','); $e.INCIDESEC_MFA_ENTREGA_PRIVADA_HOST = '127.0.0.1'
                $e.INCIDESEC_MFA_ENTREGA_PRIVADA_PUERTO = $(if ($j.smtpPuerto) { [string]$j.smtpPuerto } else { '2530' })
            }
        }
    }


    # --- Wazuh local (wazuh-local.ps1 Configurar): destino administrado + truststore con CA de huella verificada. Sin config.json no se activa nada.
    $wzc = Join-Path $local 'wazuh-local\config.json'
    if (Test-Path $wzc) {
        $wc = Get-Content $wzc -Raw | ConvertFrom-Json
        $e.INCIDESEC_WAZUH_TRUSTSTORE_PASSWORD = A-TextoDpapi (Join-Path (Split-Path $wzc) 'truststore.dpapi')
        # El ciclo de incidentes automaticos solo actua sobre fuentes con incidentesAutomaticos=true (ajuste explicito en Conexiones); sin esa marca no toca nada.
        $e.INCIDESEC_WAZUH_INCIDENTES_AUTOMATICOS_HABILITADO = 'true'
        $e.INCIDESEC_WAZUH_PULL_HABILITADO = 'true'; $e.INCIDESEC_WAZUH_TRUSTSTORE = [string]$wc.truststore
        $e.INCIDESEC_SALIENTES_LOOPBACK = "$($wc.nombreIndexer):9200,$($wc.nombreApi):55000"
        Write-Host "   Wazuh local: destino administrado $($wc.nombreIndexer):9200 y $($wc.nombreApi):55000 con truststore verificado"
    } else { Write-Host '   Wazuh local: SIN configurar (backend\scripts\wazuh-local.ps1 Configurar); la importacion de alertas queda apagada' -ForegroundColor Yellow }

    # --- TOTP (segundo factor del laboratorio). Nunca MFA obligatorio.
    $kS = Join-Path $local 'mfa-secret.key'; $kT = Join-Path $local 'mfa-totp.key'
    $conMfa = (Test-Path $kS) -and (Test-Path $kT)
    if ($conMfa) {
        $e.INCIDESEC_MFA_SECRET = A-TextoDpapi $kS; $e.INCIDESEC_MFA_TOTP_KEY = A-TextoDpapi $kT; $e.INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE = 'true'
        Write-Host '   TOTP: disponible (claves DPAPI de laboratorio; no se activa MFA obligatorio)'
    } else { Write-Host '   TOTP: SIN claves (backend\scripts\mfa-lab.ps1 Cargar las crea una vez); queda apagado' -ForegroundColor Yellow }

    # --- Plano de plataforma (SUPERADMIN): solo en este laboratorio local (SESION_MODO_LOCAL) y solo con TOTP disponible (el SUPERADMIN siempre lo usa). Las tablas V6 ya existen en la base del escenario.
    #     La cuenta NO se crea aqui: escenario-actualizar.ps1 -BootstrapSuperadmin la crea una vez con datos que escribe el propietario.
    if ($conMfa) {
        $e.INCIDESEC_PLATAFORMA_HABILITADA = 'true'; $e.INCIDESEC_PLATAFORMA_URL_PUBLICA = "http://localhost:$PuertoReact"
        Write-Host "   Plataforma (SUPERADMIN): habilitada en este laboratorio local; el acceso es http://localhost:$PuertoReact/plataforma (sesion y TOTP propios)"
    } else { Write-Host '   Plataforma (SUPERADMIN): SIN habilitar (exige TOTP; cargue las claves con mfa-lab.ps1 Cargar)' -ForegroundColor Yellow }

    # --- Correo SALIENTE ya configurado (OTP y avisos). Host/puerto/usuario no sensibles en config\local.psd1; contrasena de aplicacion en smtp-real.pwd (DPAPI).
    $cfgArchivo = Join-Path (Split-Path $PSScriptRoot -Parent) 'config\local.psd1'
    $pwdSmtp = Join-Path $local 'smtp-real.pwd'
    $cfg = if (Test-Path $cfgArchivo) { Import-PowerShellDataFile $cfgArchivo } else { @{} }
    if ($conMfa -and $cfg.SmtpHost -and $cfg.SmtpPuerto -and $cfg.SmtpUsuario -and (Test-Path $pwdSmtp)) {
        $e.SPRING_MAIL_PASSWORD = A-TextoDpapi $pwdSmtp
        $e.INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE = 'true'
        $e.SPRING_MAIL_HOST = [string]$cfg.SmtpHost; $e.SPRING_MAIL_PORT = [string]$cfg.SmtpPuerto; $e.SPRING_MAIL_USERNAME = [string]$cfg.SmtpUsuario
        $e.INCIDESEC_MFA_REMITENTE = if ($cfg.SmtpRemitente) { [string]$cfg.SmtpRemitente } else { [string]$cfg.SmtpUsuario }
        $modo = if ($cfg.SmtpModo) { [string]$cfg.SmtpModo } else { 'STARTTLS' }
        if ($modo -cnotin 'STARTTLS', 'SSL') { throw "SmtpModo debe ser 'STARTTLS' o 'SSL'." }
        if ($modo -eq 'SSL') { $e.SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_ENABLE = 'true'; $e.SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE = 'false'; $e.SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED = 'false' }
        $e.INCIDESEC_NOTIFICACIONES_CORREO = 'true'; $e.INCIDESEC_NOTIFICACIONES_CORREO_PRIORIDADES = 'CRITICA,ALTA'
        Write-Host "   Correo saliente (OTP y avisos): $($cfg.SmtpHost):$($cfg.SmtpPuerto) $modo. Aceptado por el SMTP no es entregado: se confirma en el buzon real."
    } else { Write-Host '   Correo saliente (OTP y avisos): SIN configurar (config\local.psd1 + smtp-real.pwd; iniciar.cmd lab -ConfigurarSmtp lo guarda); queda apagado' -ForegroundColor Yellow }

    # --- Senales relevantes -> notificaciones internas (campana). Sin esto no se generan avisos de Wazuh ni de correo.
    $e.INCIDESEC_NOTIFICACIONES_SENALES = 'true'
    return $e
}
