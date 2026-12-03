<#
.SYNOPSIS
  Demostracion sobre Incidesec_test, SOLO Laboratorio A (lab-brian-a.example): (1) -Gateway conecta el gateway historico Postfix/Rspamd de Azure con IncideSec y (2) -Sembrar
  agrega incidentes DEMO relacionados con senales REALES de Wazuh. Todo por la API existente, con tu sesion; nada de SQL de escritura.

.DESCRIPTION
  Desde backend\ (PowerShell de Windows):
      .\scripts\demo-lab-a.ps1 -Gateway          # fuente CORREO propia del gateway + 3 claves nuevas instaladas en la VM (sin tocar las claves del SMTP Java)
      .\scripts\demo-lab-a.ps1 -Sembrar          # incidentes DEMO, responsable, estados, seguimiento, riesgo y senales Wazuh asociadas
      .\scripts\demo-lab-a.ps1 -Gateway -Sembrar
  - Pide en consola (ocultos) la contrasena y el codigo TOTP de admin@lab-brian-a.example. No se guardan, no se imprimen y no van en la linea de comandos.
  - Antes de escribir hace un pg_dump -Fc verificado de Incidesec_test (%LOCALAPPDATA%\IncideSec\respaldos). No modifica el esquema ni otras organizaciones.
  - Los incidentes llevan el prefijo Â«DEMO -Â». Los que NO tienen senales reales se declaran ficticios en su descripcion; no se atribuyen a Wazuh ni se crea auditoria a mano.
  - -Gateway: las claves nuevas se escriben en /etc/incidesec-adaptador.env de la VM leyendolas por stdin (copia previa .bak-<fecha>); no se muestran. La fuente es nueva:
    las claves ACTIVAS del SMTP Java (F8) no se revocan.
  - -Sembrar se niega a repetirse (archivo demo-lab-a.done) salvo -Forzar.
#>
param([switch]$Gateway, [switch]$Sembrar, [switch]$Forzar,
      [string]$Url = 'http://localhost:8081', [string]$Dominio = 'lab-brian-a.example', [string]$Correo = 'admin@lab-brian-a.example',
      [string]$VmSsh = 'azureuser@57.156.57.102', [string]$ClaveSsh = (Join-Path $env:USERPROFILE '.ssh\vm-incidesec-smtp_key.pem'))
$ErrorActionPreference = 'Stop'
if (-not ($Gateway -or $Sembrar)) { throw 'Indique -Gateway y/o -Sembrar.' }
$backend = Split-Path $PSScriptRoot -Parent
$dirApp = Join-Path $env:LOCALAPPDATA 'IncideSec'
$marca = Join-Path $dirApp 'demo-lab-a.done'
if ($Sembrar -and (Test-Path $marca) -and -not $Forzar) { throw "Ya se sembro (existe $marca). Use -Forzar solo si de verdad quiere repetirlo." }

function Oculto([string]$etiqueta) {
    $s = Read-Host $etiqueta -AsSecureString
    $p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
}
function Api([string]$metodo, [string]$ruta, $cuerpo = $null, [switch]$Anonimo) {
    $h = @{ 'X-Incidesec-Token-Mode' = 'body' }
    if (-not $Anonimo) { $h.Authorization = "Bearer $script:token" }
    try {
        if ($null -ne $cuerpo) { Invoke-RestMethod "$Url$ruta" -Method $metodo -Headers $h -ContentType 'application/json' -Body ($cuerpo | ConvertTo-Json -Depth 6) }
        else { Invoke-RestMethod "$Url$ruta" -Method $metodo -Headers $h }
    } catch {
        $cod = ''; try { $cod = ($_.ErrorDetails.Message | ConvertFrom-Json).codigo } catch { }
        throw "$metodo $ruta -> HTTP $([int]$_.Exception.Response.StatusCode) $cod"
    }
}

# ---------- 0. respaldo consistente de Incidesec_test (antes de escribir) ----------
. (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') | Out-Null
$bin = if (Test-Path 'D:\Program Files\bin\pg_dump.exe') { 'D:\Program Files\bin' } else { Split-Path (Get-Command pg_dump).Source }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$carpeta = Join-Path $dirApp 'respaldos'; New-Item -ItemType Directory -Force $carpeta | Out-Null
$f = Join-Path $carpeta "Incidesec_test-antes-demo-$(Get-Date -Format yyyyMMdd-HHmmss).dump"
& "$bin\pg_dump.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d Incidesec_test -Fc -f $f
if ($LASTEXITCODE -ne 0 -or (Get-Item $f).Length -eq 0) { throw 'pg_dump fallo: no se escribe nada.' }
if ((& "$bin\pg_restore.exe" --list $f | Measure-Object -Line).Lines -lt 50) { throw 'el respaldo no se puede leer: no se escribe nada.' }
Write-Host "respaldo verificado: $f ($((Get-Item $f).Length) bytes)"

# ---------- 1. sesion (contrasena + TOTP, ocultos) ----------
$pw = Oculto "Contrasena de $Correo"
$r = Api POST '/api/auth/login' @{ dominio = $Dominio; correo = $Correo; password = $pw } -Anonimo
$pw = $null
if ($r.mfaRequerido) {
    $cod = Oculto 'Codigo TOTP (6 digitos)'
    $r = Api POST '/api/auth/mfa/verificar' @{ desafioId = $r.desafioId; codigo = $cod } -Anonimo
    $cod = $null
}
if (-not $r.accessToken) { throw 'No se obtuvo sesion (revise contrasena/TOTP).' }
$script:token = $r.accessToken
$yo = Api GET '/api/auth/me'
Write-Host "sesion: $($yo.correo) (organizacion verificada por el servidor)"

# ---------- 2. gateway historico ----------
if ($Gateway) {
    Write-Host "`n== Gateway Postfix/Rspamd de Azure"
    $lista = Api GET '/api/integraciones/fuentes'
    $items = if ($lista.contenido) { $lista.contenido } else { $lista }
    $fu = @($items) | Where-Object { $_.clave -eq 'correo-gateway-azure' } | Select-Object -First 1
    if (-not $fu) {
        $fu = Api POST '/api/integraciones/fuentes' @{ tipo = 'CORREO'; clave = 'correo-gateway-azure'; nombre = 'Gateway Postfix/Rspamd en Azure (historico)'; modo = 'PUSH'
            referenciaSecreto = 'lab/correo/gateway-azure'; configuracion = @{ dominio = 'mayecy.com'; evaluacionObligatoria = $false } }
        Api POST "/api/integraciones/fuentes/$($fu.id)/activar" @{} | Out-Null
        Write-Host '   fuente creada y activada: correo-gateway-azure'
    } else { Write-Host '   la fuente correo-gateway-azure ya existia: se reutiliza' }
    $pw2 = Oculto 'Vuelva a escribir su contrasena (la API la exige para emitir claves)'
    $claves = @{}
    foreach ($amb in 'INGESTA', 'POLITICAS', 'ORDENES') {
        $c = (Api POST "/api/integraciones/fuentes/$($fu.id)/credenciales" @{ passwordActual = $pw2; expiraEnDias = 30; ambito = $amb }).claveApi
        if ($c -cnotmatch '^[A-Za-z0-9._~+-]+$') { throw "formato de clave inesperado en ${amb}: no se instala (revoque desde Fuentes)." }
        $claves[$amb] = $c
    }
    $pw2 = $null
    $remoto = 'IFS= read -r a; IFS= read -r b; IFS= read -r c; a=$(printf %s "$a" | tr -d "\r"); b=$(printf %s "$b" | tr -d "\r"); c=$(printf %s "$c" | tr -d "\r"); ' +
              'f=/etc/incidesec-adaptador.env; sudo cp -p $f $f.bak-$(date +%Y%m%d%H%M%S) && ' +
              'sudo sed -i -e "s|^INCIDESEC_CLAVE_COLECTOR=.*|INCIDESEC_CLAVE_COLECTOR=$a|" -e "s|^INCIDESEC_CLAVE_POLITICAS=.*|INCIDESEC_CLAVE_POLITICAS=$b|" -e "s|^INCIDESEC_CLAVE_ORDENES=.*|INCIDESEC_CLAVE_ORDENES=$c|" $f && ' +
              'sudo systemctl start incidesec-ingesta-enviar.service; sleep 3; sudo journalctl -u incidesec-ingesta-enviar.service -n 2 --no-pager | grep -o "registrados.*" | cut -c1-120'
    @($claves.INGESTA, $claves.POLITICAS, $claves.ORDENES) -join "`n" | ssh -i $ClaveSsh -o BatchMode=yes $VmSsh $remoto
    $claves = $null
    Write-Host '   claves instaladas en la VM (no se mostraron). Resultado del primer envio arriba (error:null = IncideSec acepto la clave).'
}

# ---------- 3. datos DEMO ----------
if ($Sembrar) {
    Write-Host "`n== Datos DEMO (Laboratorio A)"
    $miId = $yo.id
    $esc = @(
        @{ t = 'DEMO - Intentos fallidos de autenticacion en estacion Windows'; q = 'logon|autenticaci|failed|fallid'; estado = 'EN_TRATAMIENTO'; p = 4; i = 4
           d = 'Varios intentos fallidos de inicio de sesion registrados por Wazuh en un equipo Windows. No se afirma acceso exitoso: se investiga el origen.' },
        @{ t = 'DEMO - Alerta de proteccion de endpoints (Microsoft Defender)'; q = 'defender'; estado = 'EN_REVISION'; p = 3; i = 5
           d = 'Alerta de Microsoft Defender recibida mediante Wazuh. Pendiente de confirmar si el archivo fue contenido por el antivirus.' },
        @{ t = 'DEMO - Evento de seguridad de Windows sospechoso'; q = 'windows'; estado = 'EN_REVISION'; p = 3; i = 3
           d = 'Evento de seguridad de Windows enviado por Wazuh que requiere revision de un analista.' },
        @{ t = 'DEMO - Modificacion de archivos monitoreados'; q = 'integrity|syscheck|modified|archivo'; estado = 'NUEVO'; p = 2; i = 3
           d = 'Cambio detectado por el monitoreo de integridad de archivos de Wazuh. Falta confirmar si fue una actualizacion legitima.' },
        @{ t = 'DEMO - Correo de phishing reportado por un usuario'; q = ''; estado = 'EN_TRATAMIENTO'; p = 4; i = 3
           d = 'ESCENARIO FICTICIO DE DEMOSTRACION (sin senal real asociada). Un usuario reporta un correo que suplanta al banco.' },
        @{ t = 'DEMO - Equipo sin proteccion de endpoint activa'; q = ''; estado = 'NUEVO'; p = 2; i = 4
           d = 'ESCENARIO FICTICIO DE DEMOSTRACION (sin senal real asociada). Se detecta un equipo de oficina sin antivirus activo.' }
    )
    $hecho = @()
    foreach ($e in $esc) {
        $senales = @()
        if ($e.q) {
            foreach ($patron in ($e.q -split '\|')) {
                if ($senales.Count -ge 2) { break }
                try {
                    $s = Api GET ("/api/senales?fuenteTipo=WAZUH&tamano=2&q=" + [uri]::EscapeDataString($patron))
                    foreach ($x in @($s.contenido)) { if ($senales.Count -lt 2 -and ($senales | Where-Object { $_.id -eq $x.id }).Count -eq 0) { $senales += $x } }
                } catch { Write-Host "   (busqueda '$patron' omitida: $($_.Exception.Message))" }
            }
        }
        $desc = if ($senales.Count -gt 0) { "$($e.d)`n`nDEMO: incidente de demostracion; las senales asociadas son REALES de Wazuh (Laboratorio A)." } else { $e.d }
        try {
            $inc = Api POST '/api/incidentes' @{ titulo = $e.t; descripcion = $desc }
            Api PUT "/api/incidentes/$($inc.id)/responsable" @{ responsableId = $miId } | Out-Null
            foreach ($s in $senales) { try { Api POST "/api/senales/$($s.id)/asociaciones" @{ incidenteId = $inc.id; motivo = 'DEMO: senal real de Wazuh relacionada con este incidente' } | Out-Null } catch { Write-Host "   asociar senal: $($_.Exception.Message)" } }
            $secuencia = switch ($e.estado) { 'EN_TRATAMIENTO' { @('EN_REVISION', 'EN_TRATAMIENTO') } 'EN_REVISION' { @('EN_REVISION') } default { @() } }
            foreach ($st in $secuencia) { try { Api PATCH "/api/incidentes/$($inc.id)/estado" @{ estado = $st; detalle = 'DEMO: avance del caso de demostracion' } | Out-Null } catch { Write-Host "   estado $($st): $($_.Exception.Message)" } }
            try { Api POST "/api/incidentes/$($inc.id)/acciones" @{ tipo = 'SEGUIMIENTO'; detalle = 'DEMO: el responsable revisa la evidencia disponible y define los siguientes pasos.' } | Out-Null } catch { Write-Host "   seguimiento: $($_.Exception.Message)" }
            try { Api POST "/api/riesgos/incidentes/$($inc.id)/evaluaciones" @{ probabilidad = $e.p; impacto = $e.i; justificacion = 'DEMO: valoracion de ejemplo del analista para la demostracion.' } | Out-Null } catch { Write-Host "   riesgo: $($_.Exception.Message)" }
            $hecho += "$($inc.codigo) $($e.t) (senales Wazuh reales asociadas: $($senales.Count))"
        } catch { Write-Host "   FALLO en '$($e.t)': $($_.Exception.Message)" }
    }
    $hecho | ForEach-Object { Write-Host "   creado: $_" }
    if ($hecho.Count -gt 0) { Set-Content $marca "sembrado $(Get-Date -Format s) incidentes=$($hecho.Count)" }
    Write-Host '   Evidencias de prueba: suba un archivo desde la pantalla del incidente (Evidencias); el script no sube binarios.'
}
try { Api POST '/api/auth/logout' @{} | Out-Null } catch { }
Write-Host "`nListo. Sesion cerrada."

