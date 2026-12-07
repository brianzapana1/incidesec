<#
.SYNOPSIS
  Tuneles SSH del ESCENARIO 1 (local integral Windows-Ubuntu), de forma idempotente: Estado | Iniciar | Detener | Probar.
.DESCRIPTION
  Un solo ssh.exe (una sola autenticacion) provee las tres redirecciones que necesita el escenario, SOLO por loopback:
    -R 127.0.0.1:18080:127.0.0.1:18090   Ubuntu -> backend de Windows (SMTP Java de Ubuntu entrega al backend)
    -L 127.0.0.1:9200:127.0.0.1:9200     Windows -> Wazuh Indexer de Ubuntu
    -L 127.0.0.1:55000:127.0.0.1:55000   Windows -> Wazuh API de Ubuntu
  Reglas (no hay archivo .pid del que fiarse):
   - Se detectan TODOS los ssh.exe por proceso, argumentos (reenvios y destino) y puertos; un tunel sano se REUTILIZA aunque lo haya abierto otra persona o script.
   - Un tunel es PROPIO solo si coinciden el PID y la hora de creacion guardados en %LOCALAPPDATA%\IncideSec\tunel-local.json. Un registro cuyo proceso ya no existe (o cuyo PID fue reutilizado
     por otro programa) se descarta: es el PID obsoleto.
   - Solo se detienen tuneles PROPIOS defectuosos (puerto sin respuesta TLS) o duplicados. Un ssh ajeno nunca se cierra: si esta defectuoso o duplicado se informa que lo cierre su dueno.
   - Salud EFECTIVA: los puertos de Wazuh se comprueban con un saludo TLS real a traves del tunel (se lee el certificado; no se envian credenciales). El reenvio inverso no se puede verificar desde
     Windows sin otra autenticacion: se comprueba que el proceso vive con ese reenvio y, si los -L responden, la sesion funciona; la prueba efectiva se hace en Ubuntu (estado.sh).
   - Ejecutar Iniciar dos veces no abre un segundo ssh. Solo se abre uno con los reenvios que FALTAN. La contrasena de ssh se escribe en la ventana de ssh (nunca se guarda ni pasa por argumentos).
   - Keepalive: ServerAliveInterval=30, ServerAliveCountMax=3, TCPKeepAlive; ExitOnForwardFailure=yes (si no puede enlazar, ssh termina y se informa).
  Destino: INCIDESEC_UBUNTU_HOST / INCIDESEC_UBUNTU_USUARIO, o las lineas `set` de %LOCALAPPDATA%\IncideSec\ubuntu.cmd (no van a Git). No toca SSH, firewall, claves ni la base/credenciales/truststore/cola/Maildir.
  Codigos de salida: 0 todo sano, 1 falta algo / error, 2 configuracion ausente.
#>
[CmdletBinding()]
param([Parameter(Position = 0)][ValidateSet('Estado', 'Iniciar', 'Detener', 'Probar')][string]$Accion = 'Estado', [string]$UbuntuHost, [string]$UbuntuUsuario, [int]$EsperaS = 120, [switch]$Consolidar, [int[]]$ConfirmoPid, [switch]$Correo)
$ErrorActionPreference = 'Stop'

$Dir = Join-Path $env:LOCALAPPDATA 'IncideSec'
$RegistroArchivo = Join-Path $Dir 'tunel-local.json'
$LogSsh = Join-Path $Dir 'tunel-ssh.log'   # `ssh -v -E`: confirma la autenticacion y cada reenvio (sin secretos: el nivel debug1 no imprime contrasenas)
$PidsAntiguos = @((Join-Path $Dir 'wazuh-local\tunel.pid'), (Join-Path $Dir 'tunel-smtp.pid'))   # archivos de versiones anteriores: solo se recuperan, ya no se usan

# Requisitos del escenario. rx reconoce el reenvio en la linea de comandos de cualquier ssh (con o sin direccion de enlace).
$REQ = @(
    @{ id = 'L9200';  tipo = 'L'; puerto = 9200;  arg = '127.0.0.1:9200:127.0.0.1:9200';   rx = '-L\s+(127\.0\.0\.1:|localhost:)?9200:(127\.0\.0\.1|localhost):9200(\s|$)';    nombre = 'Wazuh Indexer 9200 (Windows -> Ubuntu)' },
    @{ id = 'L55000'; tipo = 'L'; puerto = 55000; arg = '127.0.0.1:55000:127.0.0.1:55000'; rx = '-L\s+(127\.0\.0\.1:|localhost:)?55000:(127\.0\.0\.1|localhost):55000(\s|$)'; nombre = 'Wazuh API 55000 (Windows -> Ubuntu)' },
    @{ id = 'R18080'; tipo = 'R'; puerto = 18080; arg = '127.0.0.1:18080:127.0.0.1:18090'; rx = '-R\s+(127\.0\.0\.1:|localhost:)?18080:(127\.0\.0\.1|localhost):18090(\s|$)'; nombre = 'SMTP Ubuntu -> backend 18090 (Ubuntu -> Windows)' }
)

# Demostracion grafica de correo (opcional): Thunderbird de Windows -> SMTP Java (2530) e IMAP auxiliar (1143) de Ubuntu, ambos en loopback de Ubuntu. Se activa con -Correo o INCIDESEC_TUNEL_CORREO=1
# (p. ej. `set INCIDESEC_TUNEL_CORREO=1` en %LOCALAPPDATA%\IncideSec\ubuntu.cmd). Es la MISMA sesion ssh: solo se anaden los reenvios que falten. Salud: el servicio de Ubuntu debe responder su saludo (220 / * OK).
if ($Correo -or $env:INCIDESEC_TUNEL_CORREO -eq '1') {
    $REQ += @(
        @{ id = 'L2530'; tipo = 'L'; puerto = 2530; sonda = '220'; arg = '127.0.0.1:2530:127.0.0.1:2530'; rx = '-L\s+(127\.0\.0\.1:|localhost:)?2530:(127\.0\.0\.1|localhost):2530(\s|$)'; nombre = 'SMTP Java 2530 (Thunderbird -> Ubuntu)' },
        @{ id = 'L1143'; tipo = 'L'; puerto = 1143; sonda = '* OK'; arg = '127.0.0.1:1143:127.0.0.1:1143'; rx = '-L\s+(127\.0\.0\.1:|localhost:)?1143:(127\.0\.0\.1|localhost):1143(\s|$)'; nombre = 'IMAP auxiliar 1143 (Thunderbird -> Ubuntu)' }
    )
}

# ---------------------------------------------------------------------------------------------- funciones puras (cubiertas por 'Probar')
function Get-Proveedores($procesos, $req) { @($procesos | Where-Object { $_.CommandLine -and $_.CommandLine -match $req.rx }) }

function Test-RegistroObsoleto($reg, $procesos) {
    if (-not $reg) { return $false }
    $p = $procesos | Where-Object { $_.ProcessId -eq [int]$reg.pid } | Select-Object -First 1
    if (-not $p) { return $true }                                       # el proceso ya no existe
    if ($p.Name -ne 'ssh.exe') { return $true }                         # PID reutilizado por otro programa
    return ([string]$p.CreationDate -ne [string]$reg.inicio)           # misma PID pero otra instancia
}

function Get-Destino($cmd) { if ($cmd -match '(?:^|\s)(?:\S+@)?([A-Za-z0-9._-]+)\s*$') { $Matches[1] } else { $null } }

# ---------------------------------------------------------------------------------------------- acceso al sistema
function Get-Ssh { @(Get-CimInstance Win32_Process -Filter "Name='ssh.exe'" -ErrorAction SilentlyContinue | ForEach-Object { [pscustomobject]@{ ProcessId = [int]$_.ProcessId; Name = $_.Name; CommandLine = $_.CommandLine; CreationDate = ([string]$_.CreationDate) } }) }

function Get-Registro { if (Test-Path $RegistroArchivo) { try { Get-Content $RegistroArchivo -Raw | ConvertFrom-Json } catch { $null } } }

function Read-Config {
    $h = if ($UbuntuHost) { $UbuntuHost } else { $env:INCIDESEC_UBUNTU_HOST }
    $u = if ($UbuntuUsuario) { $UbuntuUsuario } else { $env:INCIDESEC_UBUNTU_USUARIO }
    $cmd = Join-Path $Dir 'ubuntu.cmd'
    if ((-not $h -or -not $u) -and (Test-Path $cmd)) {
        foreach ($l in Get-Content $cmd) {
            if (-not $h -and $l -match '^\s*set\s+INCIDESEC_UBUNTU_HOST=(\S+)') { $h = $Matches[1] }
            if (-not $u -and $l -match '^\s*set\s+INCIDESEC_UBUNTU_USUARIO=(\S+)') { $u = $Matches[1] }
        }
    }
    if (-not $h -or -not $u -or $u -eq 'su_usuario_de_ubuntu') { return $null }
    if ($h -notmatch '^[A-Za-z0-9._-]+$' -or $u -notmatch '^[A-Za-z0-9._-]+$') { throw 'Host o usuario de Ubuntu con caracteres no admitidos.' }
    return @{ host = $h; usuario = $u }
}

function Get-ConfianzaFijada {
    # Huellas SHA-256 verificadas por otro canal (wazuh-local.ps1 Configurar) y las CA del truststore PKCS12 YA creado (solo para construir la cadena local; no se modifica nada).
    if ($script:confianza) { return $script:confianza }
    $r = @{ fijas = @(); extra = (New-Object Security.Cryptography.X509Certificates.X509Certificate2Collection) }
    $cfg = Join-Path $Dir 'wazuh-local\config.json'
    if (Test-Path $cfg) {
        try {
            $c = Get-Content $cfg -Raw | ConvertFrom-Json
            $r.fijas = @($c.caSha256 | ForEach-Object { ([string]$_).ToLowerInvariant() })
            $dp = Join-Path (Split-Path $cfg) 'truststore.dpapi'
            if ((Test-Path $c.truststore) -and (Test-Path $dp)) {
                $ss = (Get-Content $dp -Raw).Trim() | ConvertTo-SecureString
                $bs = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($ss)
                try { $r.extra.Import([string]$c.truststore, [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bs), [Security.Cryptography.X509Certificates.X509KeyStorageFlags]::DefaultKeySet) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bs) }
            }
        } catch { }
    }
    $script:confianza = $r
    return $r
}

function Test-PuertoTls([int]$puerto) {
    # Distingue, SIN credenciales y SIN comprobar revocacion (las CA privadas de Wazuh no publican CRL/OCSP: la identidad se fija por huella, no por revocacion):
    #   escucha -> conexion TCP; tls -> saludo TLS 1.2 con un certificado; http -> codigo HTTP de GET / (401 = el servicio pide autenticacion = FUNCIONA);
    #   identidad -> el certificado (hoja o raiz de su cadena) coincide con una huella fijada ('OK'), no coincide ('NO_COINCIDE') o no hay referencia ('SIN_REFERENCIA'); motivo -> causa del fallo.
    $res = @{ escucha = $false; tls = $false; http = $null; identidad = 'SIN_REFERENCIA'; motivo = $null }
    for ($intento = 1; $intento -le 2; $intento++) {
        $c = New-Object Net.Sockets.TcpClient
        try {
            $r = $c.BeginConnect('127.0.0.1', $puerto, $null, $null)
            if (-not ($r.AsyncWaitHandle.WaitOne(2000) -and $c.Connected)) { $res.motivo = 'TCP: sin conexion'; return $res }
            $res.escucha = $true
            $c.ReceiveTimeout = 8000; $c.SendTimeout = 8000
            # El validador devuelve $true SOLO para poder LEER el certificado y compararlo con la huella fijada; no es confianza ciega: la identidad se decide mas abajo.
            $s = New-Object Net.Security.SslStream($c.GetStream(), $false, { $true })
            $s.AuthenticateAsClient('lectura-certificado', $null, [Security.Authentication.SslProtocols]::Tls12, $false)
            $res.tls = ($null -ne $s.RemoteCertificate)
            if ($res.tls) {
                $leaf = New-Object Security.Cryptography.X509Certificates.X509Certificate2($s.RemoteCertificate)
                $conf = Get-ConfianzaFijada; $fijas = $conf.fijas
                if ($fijas.Count -gt 0) {
                    $ch = New-Object Security.Cryptography.X509Certificates.X509Chain
                    $ch.ChainPolicy.RevocationMode = [Security.Cryptography.X509Certificates.X509RevocationMode]::NoCheck
                    [void]$ch.ChainPolicy.ExtraStore.AddRange($conf.extra)
                    $ch.ChainPolicy.VerificationFlags = [Security.Cryptography.X509Certificates.X509VerificationFlags]::AllowUnknownCertificateAuthority
                    [void]$ch.Build($leaf)
                    $cadena = @($leaf.GetCertHashString('SHA256').ToLowerInvariant()) + @($ch.ChainElements | ForEach-Object { $_.Certificate.GetCertHashString('SHA256').ToLowerInvariant() })
                    $res.identidad = if (@($cadena | Where-Object { $fijas -contains $_ }).Count -gt 0) { 'OK' } else { 'NO_COINCIDE' }
                }
                $w = New-Object IO.StreamWriter($s, [Text.Encoding]::ASCII); $w.NewLine = "`r`n"
                $w.Write("GET / HTTP/1.1`r`nHost: localhost`r`nConnection: close`r`nUser-Agent: incidesec-estado`r`n`r`n"); $w.Flush()
                $rd = New-Object IO.StreamReader($s, [Text.Encoding]::ASCII)
                $l = $rd.ReadLine()
                if ($l -match '^HTTP/\S+\s+(\d{3})') { $res.http = [int]$Matches[1] }
            }
            if ($res.tls) { $res.motivo = $null; return $res }
        } catch { $res.motivo = "$($_.Exception.GetType().Name): $($_.Exception.Message)".Substring(0, [Math]::Min(120, "$($_.Exception.GetType().Name): $($_.Exception.Message)".Length)) }
        finally { $c.Close() }
        Start-Sleep -Milliseconds 400
    }
    return $res
}

# Un recorrido es SANO si hay TLS y el servicio contesta HTTP (200/401/403: 401 significa «pide credenciales», es decir, funciona) y la identidad no contradice la huella fijada.
function Test-PuertoSaludo([int]$puerto, [string]$prefijo) {
    # Servicios de texto (SMTP/IMAP) detras de un -L: escucha local Y saludo del servicio de Ubuntu. Se reutiliza el contrato de Test-PuertoTls (tls/http solo marcan 'respondio').
    $res = @{ escucha = $false; tls = $false; http = $null; identidad = 'SIN_REFERENCIA'; motivo = $null }
    $c = New-Object Net.Sockets.TcpClient
    try {
        $r = $c.BeginConnect('127.0.0.1', $puerto, $null, $null)
        if (-not ($r.AsyncWaitHandle.WaitOne(2000) -and $c.Connected)) { $res.motivo = 'TCP: sin conexion'; return $res }
        $res.escucha = $true; $c.ReceiveTimeout = 4000
        $linea = (New-Object IO.StreamReader($c.GetStream(), [Text.Encoding]::ASCII)).ReadLine()
        if ($linea -and $linea.StartsWith($prefijo)) { $res.tls = $true; $res.http = 0 } else { $res.motivo = 'sin saludo del servicio de Ubuntu' }
    } catch { $res.motivo = 'sin saludo del servicio de Ubuntu' } finally { $c.Close() }
    return $res
}

# Reenvio ESTABLECIDO != servicio sano. Un -L esta establecido si ssh lo enlazo (el puerto local acepta TCP); un -R, si ssh confirmo 'remote forward success'. Que el servicio de Ubuntu detras
# responda TLS/HTTP/saludo es SALUD y solo se informa (Show-Estado): nunca decide si se cierra el ssh. (Defecto S91: se exigia TLS tambien a 2530/1143, que hablan texto plano -> a los 120 s se cerraba el ssh.)
function Test-Escucha([int]$puerto) {
    $c = New-Object Net.Sockets.TcpClient
    try { $r = $c.BeginConnect('127.0.0.1', $puerto, $null, $null); return [bool]($r.AsyncWaitHandle.WaitOne(2000) -and $c.Connected) } catch { return $false } finally { $c.Close() }
}
function Get-ReenviosPendientes($faltan, [scriptblock]$escucha, [scriptblock]$confirmado) {
    @($faltan | Where-Object { if ($_.tipo -eq 'L') { -not (& $escucha $_.puerto) } else { -not (& $confirmado $_) } })
}

function Get-VeredictoPuerto($sa) {
    if (-not $sa.escucha) { return 'CAIDO' }
    if (-not $sa.tls) { return 'SIN_TLS' }
    if ($sa.identidad -eq 'NO_COINCIDE') { return 'IDENTIDAD_DISTINTA' }
    if ($null -eq $sa.http) { return 'TLS_SIN_HTTP' }
    return 'SANO'
}

# Evidencia del extremo Ubuntu para el reverso SMTP SIN autenticar nada nuevo: el SMTP de Ubuntu consulta POLITICAS/ORDENES con su API key a traves del reverso; el backend anota ultimo_uso_at.
function Get-UsoReverso {
    try {
        $psql = if (Test-Path 'D:\Program Files\bin\psql.exe') { 'D:\Program Files\bin\psql.exe' } else { (Get-Command psql -ErrorAction Stop).Source }
        $estado = Get-Content (Join-Path $Dir 'escenario-real\estado.json') -Raw | ConvertFrom-Json
        if ($estado.base -cnotmatch '^incidesec_recon_[a-z0-9]{8}$') { return $null }
        $ent = Join-Path $PSScriptRoot 'entorno-pruebas.ps1'
        $antes = $ErrorActionPreference
        & { . $ent *> $null; $env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD; $env:PGOPTIONS = '-c default_transaction_read_only=on'
            $q = "SELECT coalesce(extract(epoch FROM now() - max(ultimo_uso_at))::int, -1) FROM credenciales_fuente WHERE estado = 'ACTIVA' AND ambito IN ('POLITICAS','ORDENES','VEREDICTOS','CONTENIDO','INGESTA')"
            $v = & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $estado.base -X -A -t -c $q 2>$null
            Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
            if ($v -match '^-?\d+$') { [int]$v } else { $null } }
    } catch { $null }
}

# OpenSSH 10.x escribe 'remote forward success for: listen 127.0.0.1:18080, connect ...' (con la direccion de enlace); versiones sin direccion escriben 'listen 18080,'. Se aceptan ambas.
# Defecto S93: se buscaba solo 'listen 18080,', no coincidia con el formato real y el reenvio ESTABLECIDO se daba por fallido (cierre del ssh a los 120 s: fallo de OBSERVACION, no de establecimiento).
function Test-LogConfirma($lineas, $req) {
    if ($req.tipo -eq 'R') { return [bool]($lineas | Select-String -Pattern ('remote forward success for: listen (\S+:)?' + $req.puerto + ',') -Quiet) }
    return [bool]($lineas | Select-String -SimpleMatch "Local connections to" -Quiet)
}
function Test-ReenvioConfirmado($req) {
    # Lee el registro de ssh del tunel PROPIO (-v -E): el servidor confirma el reenvio inverso con 'remote forward success'.
    if (-not (Test-Path $LogSsh)) { return $false }
    Test-LogConfirma (Get-Content $LogSsh -ErrorAction SilentlyContinue) $req
}

function Get-Dueno([int]$puerto) {
    $x = Get-NetTCPConnection -State Listen -LocalPort $puerto -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($x) { $p = Get-Process -Id $x.OwningProcess -ErrorAction SilentlyContinue; return "$($p.ProcessName) (pid $($x.OwningProcess))" }
    return $null
}

# ---------------------------------------------------------------------------------------------- diagnostico
function Get-Diagnostico {
    $ssh = Get-Ssh
    $reg = Get-Registro
    $obsoleto = Test-RegistroObsoleto $reg $ssh
    $propios = @()
    if ($reg -and -not $obsoleto) { $propios = @($reg.pid) }
    $uso = Get-UsoReverso   # segundos desde el ultimo uso autenticado de una API key SMTP (null = no verificable; -1 = nunca)
    $filas = foreach ($r in $REQ) {
        $prov = Get-Proveedores $ssh $r
        $salud = if ($r.tipo -eq 'L' -and $r.sonda) { Test-PuertoSaludo $r.puerto $r.sonda } elseif ($r.tipo -eq 'L') { Test-PuertoTls $r.puerto } else { @{ escucha = $null; tls = $null } }
        # Hay ssh cuyos argumentos Windows no deja leer (p. ej. se abrio en una terminal de administrador): si el socket que escucha ES de un ssh.exe y responde, es un proveedor de ese reenvio.
        if ($prov.Count -eq 0 -and $r.tipo -eq 'L' -and $salud.escucha) {
            $x = Get-NetTCPConnection -State Listen -LocalPort $r.puerto -ErrorAction SilentlyContinue | Select-Object -First 1
            $q = if ($x) { $ssh | Where-Object { $_.ProcessId -eq [int]$x.OwningProcess } | Select-Object -First 1 }
            if ($q) { $prov = @($q) }
        }
        [pscustomobject]@{ req = $r; proveedores = $prov; propios = @($prov | Where-Object { $propios -contains $_.ProcessId }); salud = $salud
            veredicto = if ($r.tipo -eq 'L') { Get-VeredictoPuerto $salud } else { $null }
            sano = if ($r.tipo -eq 'L') { [bool]($prov.Count -ge 1 -and (Get-VeredictoPuerto $salud) -eq 'SANO') } else { [bool](($uso -ne $null -and $uso -ge 0 -and $uso -le 300) -or ($propios.Count -gt 0 -and ($prov | Where-Object { $propios -contains $_.ProcessId }) -and (Test-ReenvioConfirmado $r)) -or ($prov.Count -ge 1 -and $propios.Count -eq 0)) } }
    }
    [pscustomobject]@{ ssh = $ssh; reg = $reg; obsoleto = $obsoleto; filas = @($filas); uso = $uso }
}

function Show-Estado($d, $cfg) {
    if ($cfg) { "Destino Ubuntu: $($cfg.usuario)@$($cfg.host)" } else { 'Destino Ubuntu: SIN CONFIGURAR (INCIDESEC_UBUNTU_HOST/USUARIO o %LOCALAPPDATA%\IncideSec\ubuntu.cmd)' }
    if ($d.obsoleto) { 'Registro de tunel obsoleto (proceso inexistente o PID reutilizado): se recuperara al iniciar.' }
    foreach ($f in $d.filas) {
        $quien = if ($f.proveedores.Count -eq 0) { 'sin ssh identificado' } else { ($f.proveedores | ForEach-Object { "ssh pid $($_.ProcessId) $(if ($f.propios.ProcessId -contains $_.ProcessId) { '(propio)' } elseif (-not $_.CommandLine) { '(otro origen, argumentos no legibles)' } else { '(otro origen)' })" }) -join ', ' }
        if ($f.req.tipo -eq 'L') {
            $sa = $f.salud
            $est = if ($f.req.sonda) {
                # servicio de texto detras del reenvio: se juzga por su SALUDO real, no por TLS/HTTP
                if ($f.veredicto -eq 'SANO') { "SANO: el servicio de Ubuntu respondio su saludo '$($f.req.sonda)'" } elseif (-not $sa.escucha) { 'CAIDO: nada escucha en el puerto local (falta el reenvio)' } else { "REENVIO ABIERTO, pero el servicio de Ubuntu NO saluda ('$($f.req.sonda)' esperado): inicie SMTP/Dovecot en Ubuntu; el ssh NO se cierra" }
            } else { switch ($f.veredicto) {
                'SANO' { "SANO: TCP, TLS 1.2 y HTTP $($sa.http) ($(if ($sa.http -eq 401) { 'pide credenciales: el servicio funciona' } else { 'responde' })); identidad $(switch ($sa.identidad) { 'OK' { 'verificada contra la huella fijada' } 'SIN_REFERENCIA' { 'sin huella fijada con que comparar' } default { $sa.identidad } })" }
                'CAIDO' { 'CAIDO: nada escucha en el puerto' }
                'SIN_TLS' { "ESCUCHA pero NO se completo el saludo TLS ($($sa.motivo))" }
                'IDENTIDAD_DISTINTA' { 'TLS OK pero el certificado NO coincide con la huella fijada: no se confia' }
                default { "TLS OK pero el servicio no contesto HTTP ($($sa.motivo))" } } }
        } else {
            $est = if ($f.sano) {
                if ($d.uso -ne $null -and $d.uso -ge 0 -and $d.uso -le 300) { "CONFIRMADO POR USO AUTENTICADO: el SMTP de Ubuntu uso su API key por este recorrido hace $($d.uso) s" }
                elseif ($f.propios.Count -gt 0) { 'CONFIRMADO por ssh (remote forward success)' } else { 'ssh con el reenvio detectado (argumentos legibles); sin uso reciente que lo confirme' }
            } elseif ($d.uso -eq $null) { 'NO VERIFICABLE desde Windows (sin lectura de la base); compruebelo en Ubuntu: estado.sh' }
            elseif ($d.uso -lt 0) { 'NO CONFIRMADO: ninguna API key SMTP se ha usado nunca; puede estar ausente' }
            else { "SIN USO RECIENTE: ultimo uso autenticado hace $([int]($d.uso / 60)) min; el reverso puede estar caido o el SMTP de Ubuntu parado (compruebe estado.sh)" }
        }
        '{0,-52} {1}  [{2}]' -f $f.req.nombre, $est, $quien
        if (-not $f.sano -and $f.req.tipo -eq 'L' -and $f.proveedores.Count -eq 0) { $o = Get-Dueno $f.req.puerto; if ($o) { "    el puerto 127.0.0.1:$($f.req.puerto) lo ocupa $o (no es un ssh con este reenvio; no se toca)" } }
    }
    $il = @($d.ssh | Where-Object { -not $_.CommandLine })
    if ($il.Count -gt 0) { "Sesiones ssh con argumentos no legibles (pid $($il.ProcessId -join ', ')): no se pueden identificar desde una consola normal (suele ser una terminal de administrador). Ejecute Estado.bat como administrador para identificarlas." }
    if (@($d.filas | Where-Object { $_.propios.Count -gt 0 }).Count -eq 0 -and @($d.filas | Where-Object { $_.proveedores.Count -gt 0 }).Count -gt 0) { 'Conexion SSH ADMINISTRADA: ninguna. Los recorridos sanos los provee una conexion manual anterior: Iniciar.bat consolidar <PID> la sustituye por una sola sesion administrada.' }
}

function Stop-Propio([int]$id, $motivo) {
    $p = Get-Process -Id $id -ErrorAction SilentlyContinue
    if ($p -and $p.ProcessName -eq 'ssh') { Stop-Process -Id $id -Force; "Tunel propio cerrado (pid $id): $motivo." }
}

# Una conexion ssh MANUAL anterior solo se sustituye si el propietario confirma su PID Y es inequivocamente un ssh que solo lleva reenvios de IncideSec.
# Devuelve $null si es sustituible o el motivo por el que NO se toca.
function Test-Sustituible($p, $cfg) {
    if (-not $p) { return 'no es un ssh.exe en ejecucion' }
    $permitidos = @(9200, 55000)
    if ($p.CommandLine) {
        $reenvios = [regex]::Matches($p.CommandLine, '(?:^|\s)-[LR]\s+\S+')
        foreach ($m in $reenvios) { $t = $m.Value.Trim() + ' '; if (-not ($REQ | Where-Object { ($t + ' ') -match $_.rx })) { return "lleva un reenvio que no es de IncideSec ($($m.Value.Trim()))" } }
        $dest = Get-Destino $p.CommandLine
        if ($dest -and $cfg -and $dest -ne $cfg.host) { return "su destino ($dest) no es el Ubuntu del escenario" }
        if ($p.CommandLine -match '(?:^|\s)-[DW]\s') { return 'lleva un proxy SOCKS/-W de otro uso' }
    }
    $otros = @(Get-NetTCPConnection -State Listen -OwningProcess $p.ProcessId -ErrorAction SilentlyContinue | Where-Object { $permitidos -notcontains $_.LocalPort } | ForEach-Object { $_.LocalPort })
    if ($otros.Count -gt 0) { return "escucha ademas en otros puertos ($($otros -join ', ')): lleva reenvios de otro proyecto" }
    return $null
}

function Clear-PidsAntiguos($ssh) {
    foreach ($f in $PidsAntiguos) {
        if (-not (Test-Path $f)) { continue }
        $id = 0; [void][int]::TryParse(((Get-Content $f -ErrorAction SilentlyContinue) -join '').Trim(), [ref]$id)
        $p = $ssh | Where-Object { $_.ProcessId -eq $id }
        $nuestro = $p -and (($REQ | Where-Object { $p.CommandLine -match $_.rx }).Count -gt 0)
        if (-not $nuestro) { Remove-Item $f -Force -ErrorAction SilentlyContinue; "PID obsoleto recuperado: $f (pid $id ya no es un tunel de IncideSec)." }
    }
}

# ---------------------------------------------------------------------------------------------- acciones
switch ($Accion) {
    'Probar' {
        $f = @(); $ok = $true
        function Afirmar($c, $m) { if ($c) { "  ok   $m" } else { "  FALLA $m"; $script:ok = $false } }
        $ssh = @(
            [pscustomobject]@{ ProcessId = 10; Name = 'ssh.exe'; CommandLine = 'ssh.exe -N -o ServerAliveInterval=30 -L 127.0.0.1:9200:127.0.0.1:9200 -L 127.0.0.1:55000:127.0.0.1:55000 usr@192.168.18.6'; CreationDate = 'A' },
            [pscustomobject]@{ ProcessId = 11; Name = 'ssh.exe'; CommandLine = 'ssh -N -L 9200:localhost:9200 usr@192.168.18.6'; CreationDate = 'B' },
            [pscustomobject]@{ ProcessId = 12; Name = 'ssh.exe'; CommandLine = 'ssh.exe -N -R 127.0.0.1:18080:127.0.0.1:18090 usr@192.168.18.6'; CreationDate = 'C' },
            [pscustomobject]@{ ProcessId = 13; Name = 'ssh.exe'; CommandLine = 'ssh.exe usr@otro-equipo'; CreationDate = 'D' },
            [pscustomobject]@{ ProcessId = 14; Name = 'ssh.exe'; CommandLine = 'ssh.exe -L 19200:127.0.0.1:19200 usr@x'; CreationDate = 'E' })
        'Probar: logica de deteccion (sin red ni procesos reales)'
        Afirmar ((Get-Proveedores $ssh $REQ[0]).ProcessId -join ',' -eq '10,11') 'el reenvio 9200 lo proveen el ssh 10 (completo) y el 11 (forma corta con localhost)'
        Afirmar ((Get-Proveedores $ssh $REQ[1]).ProcessId -join ',' -eq '10') 'el 55000 solo el 10'
        Afirmar ((Get-Proveedores $ssh $REQ[2]).ProcessId -join ',' -eq '12') 'el reverso 18080 solo el 12'
        Afirmar (@(Get-Proveedores $ssh $REQ[0]).ProcessId -notcontains 14) 'un -L 19200 (otro puerto) NO cuenta como 9200'
        Afirmar (-not (Test-RegistroObsoleto $null $ssh)) 'sin registro no hay obsoleto'
        Afirmar (Test-RegistroObsoleto ([pscustomobject]@{ pid = 99; inicio = 'A' }) $ssh) 'registro de un proceso inexistente = obsoleto'
        Afirmar (Test-RegistroObsoleto ([pscustomobject]@{ pid = 10; inicio = 'Z' }) $ssh) 'mismo PID con otra hora de creacion (PID reutilizado) = obsoleto'
        Afirmar (-not (Test-RegistroObsoleto ([pscustomobject]@{ pid = 10; inicio = 'A' }) $ssh)) 'PID y hora coinciden = vigente'
        Afirmar ((Get-Destino $ssh[0].CommandLine) -eq '192.168.18.6') 'destino extraido de la linea de comandos'
        $cfgP = @{ host = '192.168.18.6'; usuario = 'usr' }
        Afirmar ($null -eq (Test-Sustituible $ssh[0] $cfgP)) 'un ssh manual con solo reenvios de IncideSec y el mismo destino SE puede sustituir'
        Afirmar ($null -ne (Test-Sustituible $ssh[4] $cfgP)) 'un ssh con un -L de otro proyecto NO se sustituye'
        Afirmar ($null -ne (Test-Sustituible ([pscustomobject]@{ ProcessId = 15; Name = 'ssh.exe'; CommandLine = 'ssh -N -L 9200:localhost:9200 usr@otro-equipo'; CreationDate = 'F' }) $cfgP)) 'mismo reenvio pero otro destino NO se sustituye'
        Afirmar ($null -ne (Test-Sustituible $null $cfgP)) 'un PID que no es ssh en ejecucion NO se toca'
        Afirmar ($null -eq (Test-Sustituible ([pscustomobject]@{ ProcessId = 999999; Name = 'ssh.exe'; CommandLine = $null; CreationDate = 'G' }) $cfgP)) 'argumentos no legibles y sin otros puertos en escucha: sustituible solo con el PID confirmado por el propietario'
        'Probar: reenvio establecido vs servicio sano (regresion S91)'
        $lst = New-Object Net.Sockets.TcpListener([Net.IPAddress]::Loopback, 0); $lst.Start(); $pt = $lst.LocalEndpoint.Port
        $job = Start-Job { param($l) $c = $l.AcceptTcpClient(); $w = New-Object IO.StreamWriter($c.GetStream()); $w.Write("220 prueba ESMTP`r`n"); $w.Flush(); Start-Sleep 3; $c.Close() } -ArgumentList $lst
        Afirmar (Test-Escucha $pt) 'un puerto de texto plano (SMTP simulado) que acepta TCP cuenta como reenvio ESTABLECIDO'
        $lst.Stop(); Remove-Job $job -Force -ErrorAction SilentlyContinue
        $lst2 = New-Object Net.Sockets.TcpListener([Net.IPAddress]::Loopback, 0); $lst2.Start(); $pt2 = $lst2.LocalEndpoint.Port
        $j2 = Start-Job { param($l) $c = $l.AcceptTcpClient(); $w = New-Object IO.StreamWriter($c.GetStream()); $w.Write("220 prueba ESMTP`r`n"); $w.Flush(); Start-Sleep 3; $c.Close() } -ArgumentList $lst2
        Afirmar (-not (Test-PuertoTls $pt2).tls) 'ese mismo puerto NO completa TLS: era la causa del cierre a los 120 s (se exigia TLS a 2530/1143)'
        $lst2.Stop(); Remove-Job $j2 -Force -ErrorAction SilentlyContinue
        'Probar: confirmacion del reverso en el log de ssh (regresion S93)'
        $r18 = @{ tipo = 'R'; puerto = 18080 }
        Afirmar (Test-LogConfirma @('debug1: remote forward success for: listen 127.0.0.1:18080, connect 127.0.0.1:18090') $r18) 'formato real de OpenSSH 10.2 (con direccion de enlace) = CONFIRMADO'
        Afirmar (Test-LogConfirma @('debug1: remote forward success for: listen 18080, connect localhost:18090') $r18) 'formato sin direccion de enlace = CONFIRMADO'
        Afirmar (Test-LogConfirma @('debug1: remote forward success for: listen localhost:18080, connect 127.0.0.1:18090') $r18) 'enlace localhost = CONFIRMADO'
        Afirmar (-not (Test-LogConfirma @('debug1: remote forward failure for: listen 127.0.0.1:18080, connect 127.0.0.1:18090', 'Warning: remote port forwarding failed for listen port 18080') $r18)) 'reenvio rechazado/ocupado = NO confirmado'
        Afirmar (-not (Test-LogConfirma @('debug1: remote forward success for: listen 127.0.0.1:118080, connect x') $r18)) 'otro puerto que termina igual (118080) NO cuenta'
        Afirmar (-not (Test-LogConfirma @() $r18)) 'log vacio o ausente = NO confirmado (no es un exito)'
        Afirmar (-not (Test-LogConfirma @('debug1: Entering interactive session.') $r18)) 'confirmacion aun no escrita = pendiente'
        $reqs = @(@{ id = 'L9200'; tipo = 'L'; puerto = 9200 }, @{ id = 'L2530'; tipo = 'L'; puerto = 2530 }, @{ id = 'R18080'; tipo = 'R'; puerto = 18080 })
        Afirmar ((Get-ReenviosPendientes $reqs { param($p) $true } { param($r) $true }).Count -eq 0) 'todos enlazados (aunque Wazuh/SMTP/IMAP remotos esten parados) = listo, el ssh no se cierra'
        Afirmar ((Get-ReenviosPendientes $reqs { param($p) $p -ne 2530 } { param($r) $true }).id -eq 'L2530') 'solo el reenvio que NO enlazo queda pendiente'
        Afirmar ((Get-ReenviosPendientes $reqs { param($p) $true } { param($r) $false }).id -eq 'R18080') 'el reverso sin confirmacion de ssh queda pendiente'
        if ($ok) { 'Probar: TODO OK'; exit 0 } else { 'Probar: HAY FALLOS'; exit 1 }
    }
    'Estado' {
        $cfg = Read-Config; $d = Get-Diagnostico; Show-Estado $d $cfg
        if (($d.filas | Where-Object { -not $_.sano }).Count -eq 0 -and -not $d.obsoleto) { exit 0 } else { exit 1 }
    }
    'Detener' {
        $ssh = Get-Ssh; $reg = Get-Registro
        if ($reg -and -not (Test-RegistroObsoleto $reg $ssh)) { Stop-Propio ([int]$reg.pid) 'detenido por el operador' } elseif ($reg) { 'Registro obsoleto descartado (el proceso ya no existe).' } else { 'No hay tunel propio registrado.' }
        Remove-Item $RegistroArchivo -Force -ErrorAction SilentlyContinue
        # versiones anteriores: solo si el PID guardado sigue siendo un ssh con NUESTROS reenvios
        foreach ($f in $PidsAntiguos) { if (Test-Path $f) { $id = 0; [void][int]::TryParse(((Get-Content $f) -join '').Trim(), [ref]$id); $p = $ssh | Where-Object { $_.ProcessId -eq $id }; if ($p -and ($REQ | Where-Object { $p.CommandLine -match $_.rx })) { Stop-Propio $id 'tunel de una version anterior' }; Remove-Item $f -Force } }
        $otros = (Get-Ssh | Where-Object { $c = $_.CommandLine; $REQ | Where-Object { $c -match $_.rx } })
        foreach ($o in $otros) { "AVISO: el ssh pid $($o.ProcessId) provee estos reenvios pero NO es propio: no se cierra (cierrelo quien lo abrio)." }
        'Detenido. La base, las credenciales, el truststore, la cola SMTP y el Maildir no se tocan.'
    }
    'Iniciar' {
        Clear-PidsAntiguos (Get-Ssh)   # primero se recupera cualquier PID obsoleto, aunque aun falte configurar
        $cfg = Read-Config
        if (-not $cfg) { Write-Host 'Falta configurar el destino de Ubuntu: INCIDESEC_UBUNTU_HOST / INCIDESEC_UBUNTU_USUARIO o %LOCALAPPDATA%\IncideSec\ubuntu.cmd (se crea desde Iniciar.bat).'; exit 2 }
        if (-not (Get-Command ssh.exe -ErrorAction SilentlyContinue)) { Write-Host 'No se encuentra ssh.exe (cliente OpenSSH de Windows).'; exit 1 }
        New-Item -ItemType Directory -Force $Dir | Out-Null
        $d = Get-Diagnostico
        if ($d.obsoleto) { 'Registro de tunel obsoleto descartado.'; Remove-Item $RegistroArchivo -Force -ErrorAction SilentlyContinue; $d = Get-Diagnostico }
        # 0) Consolidar: sustituir conexiones manuales anteriores por UNA sesion administrada. Solo los PID que el propietario confirma y que son inequivocamente de IncideSec.
        if ($Consolidar) {
            if (-not $ConfirmoPid -or $ConfirmoPid.Count -eq 0) { Write-Host '[ERROR] Indique los PID de SUS conexiones manuales anteriores: Iniciar.bat consolidar <PID> [<PID>...] (los PID salen de Estado.bat).'; exit 1 }
            $aCerrar = @()
            foreach ($id in ($ConfirmoPid | Select-Object -Unique)) {
                $pr = $d.ssh | Where-Object { $_.ProcessId -eq $id } | Select-Object -First 1
                if ($pr -and $d.reg -and [int]$d.reg.pid -eq $id) { continue }   # la propia sesion administrada no se toca aqui
                $motivo = Test-Sustituible $pr $cfg
                if ($motivo) { Write-Host "[ERROR] El PID $id NO se cierra: $motivo. Otras sesiones ssh nunca se cierran desde aqui."; exit 1 }
                $aCerrar += $id
            }
            if ($aCerrar.Count -gt 0) {
                "Se cerraran SOLO estas conexiones ssh que usted confirmo: $($aCerrar -join ', '). Ubuntu conserva la cola SMTP y el Maildir; el backend reintenta y el PULL de Wazuh usa cursor persistente: el corte es de segundos."
                foreach ($id in $aCerrar) { Stop-Process -Id $id -Force -ErrorAction SilentlyContinue }
                $limite0 = (Get-Date).AddSeconds(20)
                while ((Get-Date) -lt $limite0 -and (@(9200, 55000) | Where-Object { Get-NetTCPConnection -State Listen -LocalPort $_ -ErrorAction SilentlyContinue }).Count -gt 0) { Start-Sleep -Milliseconds 500 }
                $d = Get-Diagnostico
            }
        }
        # 1) PROPIOS defectuosos: un -L suyo cuyo puerto no responde TLS (el reenvio inverso no se puede verificar desde aqui). Solo estos se cierran.
        # un reenvio de correo (sonda de saludo) cuyo servicio de Ubuntu no saluda (SMTP/Dovecot reiniciandose) NO es un tunel muerto: matar el ssh propio perderia tambien Wazuh y el reverso y pediria la contrasena de nuevo
        $propioDefectuoso = @($d.filas | Where-Object { $_.propios.Count -gt 0 -and $_.req.tipo -eq 'L' -and -not $_.sano -and -not $_.salud.escucha } | ForEach-Object { $_.propios.ProcessId } | Select-Object -Unique)
        foreach ($id in $propioDefectuoso) { Stop-Propio $id 'defectuoso (no responde por el tunel)'; Remove-Item $RegistroArchivo -Force -ErrorAction SilentlyContinue }
        if ($propioDefectuoso.Count -gt 0) { Start-Sleep -Seconds 2; $d = Get-Diagnostico }
        # 2) duplicados PROPIOS del mismo reenvio: se conserva uno
        foreach ($f in $d.filas) { if ($f.propios.Count -gt 1) { $f.propios | Select-Object -Skip 1 | ForEach-Object { Stop-Propio $_.ProcessId 'duplicado' } } }
        foreach ($f in $d.filas) { if ($f.proveedores.Count -gt 1 -and $f.propios.Count -le 1) { "AVISO: $($f.req.nombre) lo proveen varios ssh ($($f.proveedores.ProcessId -join ', ')); no son propios, no se cierran." } }
        # 3) que falta: sin ssh que lo provea, o con un ssh AJENO defectuoso (no se toca: se informa)
        $faltan = @(); $bloqueados = @()
        foreach ($f in $d.filas) {
            if ($f.sano) { continue }
            if ($f.proveedores.Count -gt 0 -and $f.req.tipo -eq 'L') { $bloqueados += "$($f.req.nombre): lo provee un ssh que no es propio (pid $($f.proveedores.ProcessId -join ', ')) y no responde. Cierrelo (quien lo abrio) y vuelva a ejecutar." ; continue }
            if ($f.req.tipo -eq 'L') { $o = Get-Dueno $f.req.puerto; if ($o) { $bloqueados += "$($f.req.nombre): el puerto 127.0.0.1:$($f.req.puerto) lo ocupa $o; no se toca ningun proceso ajeno."; continue } }
            $faltan += $f.req
        }
        foreach ($b in $bloqueados) { Write-Host "[ERROR] $b" }
        if ($faltan.Count -eq 0) {
            Show-Estado (Get-Diagnostico) $cfg
            if ($bloqueados.Count -gt 0) { exit 1 }
            'Los tuneles ya estan sanos: se reutilizan (no se abre otro ssh).'; exit 0
        }
        $args = @('-N', '-o', 'ExitOnForwardFailure=yes', '-o', 'ServerAliveInterval=30', '-o', 'ServerAliveCountMax=3', '-o', 'TCPKeepAlive=yes', '-o', 'ConnectTimeout=15', '-v', '-E', ('"' + $LogSsh + '"'))
        foreach ($r in $faltan) { $args += @("-$($r.tipo)", $r.arg) }
        $args += "$($cfg.usuario)@$($cfg.host)"
        "Abriendo UN tunel ssh con: $(($faltan | ForEach-Object { $_.id }) -join ', ') hacia $($cfg.usuario)@$($cfg.host)."
        'Si pide la contrasena de Ubuntu, escribala EN LA VENTANA DE SSH que se abre (no se guarda en ningun archivo). Espera maxima: ' + $EsperaS + ' s.'
        Remove-Item $LogSsh -Force -ErrorAction SilentlyContinue
        $p = Start-Process -FilePath ssh.exe -ArgumentList $args -PassThru
        Start-Sleep -Milliseconds 800
        $creado = (Get-Ssh | Where-Object { $_.ProcessId -eq $p.Id } | Select-Object -First 1).CreationDate
        @{ pid = $p.Id; inicio = $creado; host = $cfg.host; usuario = $cfg.usuario; reenvios = @($faltan | ForEach-Object { $_.id }); abierto = (Get-Date).ToString('o') } | ConvertTo-Json | Set-Content $RegistroArchivo -Encoding UTF8
        $limite = (Get-Date).AddSeconds($EsperaS); $listo = $false
        while ((Get-Date) -lt $limite) {
            if ($p.HasExited) { break }
            $pend = Get-ReenviosPendientes $faltan { param($pt) Test-Escucha $pt } { param($r) Test-ReenvioConfirmado $r }
            if ($pend.Count -eq 0) { Start-Sleep -Seconds 2; if (-not $p.HasExited) { $listo = $true }; break }
            Start-Sleep -Seconds 2
        }
        if (-not $listo -and $p.HasExited) {
            Remove-Item $RegistroArchivo -Force -ErrorAction SilentlyContinue
            $ilegibles = @($d.ssh | Where-Object { -not $_.CommandLine } | ForEach-Object { $_.ProcessId })
            Write-Host "[ERROR] ssh termino (codigo $($p.ExitCode)): puede ser clave incorrecta, Ubuntu inaccesible o un reenvio que no pudo enlazar (p. ej. 18080 todavia ocupado en Ubuntu por una conexion anterior que sshd aun no libero: espere ~1 min y repita Iniciar.bat). El detalle esta en $LogSsh (sin contrasenas). No se abrio ningun tunel nuevo."
            if ($ilegibles.Count -gt 0 -and ($faltan | Where-Object { $_.tipo -eq 'R' })) { Write-Host "Nota: hay ssh con argumentos no legibles (pid $($ilegibles -join ', ')); si uno ya provee el reenvio inverso 18080, no hace falta abrirlo otra vez (compruebe en Ubuntu: estado.sh)." }
            exit 1
        }
        # ExitOnForwardFailure=yes: si ssh RECHAZA un reenvio, el proceso termina solo (rama de arriba). Un ssh vivo con todos los -L enlazados y solo el reverso sin confirmacion observable es un fallo de OBSERVACION: se conserva.
        if (-not $listo -and -not $p.HasExited -and @($pend | Where-Object { $_.tipo -eq 'L' }).Count -eq 0) {
            Write-Host "[AVISO] ssh vivo, los -L enlazados; el reverso ($((($pend | ForEach-Object { $_.id }) -join ', '))) no se pudo confirmar en el log. Se CONSERVA la sesion (ssh habria terminado si lo hubiera rechazado). Compruebe en Ubuntu:  ss -ltn | grep 18080"
            Show-Estado (Get-Diagnostico) $cfg; exit 0
        }
        if (-not $listo) { Stop-Propio $p.Id 'no respondio en el plazo'; Remove-Item $RegistroArchivo -Force -ErrorAction SilentlyContinue; Write-Host ('[ERROR] ssh no establecio los reenvios a tiempo (no se escribio la contrasena, o Ubuntu no acepto la sesion). Pendientes: ' + (($pend | ForEach-Object { $_.id }) -join ', ') + '. Se cerro este ssh propio; reintente. (Un servicio de Ubuntu parado NO causa este error.)'); exit 1 }
        Show-Estado (Get-Diagnostico) $cfg
        'Tuneles abiertos y verificados. En Ubuntu compruebe el reverso:  curl -s -o /dev/null -w "%{http_code}" http://127.0.0.1:18080/api/auth/me   (esperado 401)  o  bash escenarios/01-local/ubuntu/estado.sh'
        exit 0
    }
}
