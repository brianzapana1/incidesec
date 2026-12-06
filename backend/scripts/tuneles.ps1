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
param([Parameter(Position = 0)][ValidateSet('Estado', 'Iniciar', 'Detener', 'Probar')][string]$Accion = 'Estado', [string]$UbuntuHost, [string]$UbuntuUsuario, [int]$EsperaS = 120)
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

function Test-PuertoTls([int]$puerto) {
    # Escucha + saludo TLS real a traves del tunel. Solo se LEE el certificado; no se envia ninguna credencial ni dato.
    $c = New-Object Net.Sockets.TcpClient
    try {
        $r = $c.BeginConnect('127.0.0.1', $puerto, $null, $null)
        if (-not ($r.AsyncWaitHandle.WaitOne(1500) -and $c.Connected)) { return @{ escucha = $false; tls = $false } }
        $c.ReceiveTimeout = 5000; $c.SendTimeout = 5000
        try {
            # sincrono (el validador es un scriptblock: en un hilo asincrono de .NET no tiene runspace). El tiempo lo limita ReceiveTimeout.
            $s = New-Object Net.Security.SslStream($c.GetStream(), $false, { $true })
            $s.AuthenticateAsClient('lectura-certificado')
            return @{ escucha = $true; tls = ($null -ne $s.RemoteCertificate) }
        } catch { return @{ escucha = $true; tls = $false } }
    } finally { $c.Close() }
}

function Test-ReenvioConfirmado($req) {
    # Lee el registro de ssh del tunel PROPIO: el servidor confirma el reenvio inverso con 'remote forward success for: listen <puerto>'.
    if (-not (Test-Path $LogSsh)) { return $false }
    $t = Get-Content $LogSsh -ErrorAction SilentlyContinue
    if ($req.tipo -eq 'R') { return [bool]($t | Select-String -SimpleMatch "remote forward success for: listen $($req.puerto)," -Quiet) }
    return [bool]($t | Select-String -SimpleMatch "Local connections to" -Quiet)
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
    $filas = foreach ($r in $REQ) {
        $prov = Get-Proveedores $ssh $r
        $salud = if ($r.tipo -eq 'L') { Test-PuertoTls $r.puerto } else { @{ escucha = $null; tls = $null } }
        # Hay ssh cuyos argumentos Windows no deja leer (otro contexto de seguridad): si el socket que escucha es un ssh y responde TLS, es un proveedor de ese reenvio.
        if ($prov.Count -eq 0 -and $r.tipo -eq 'L' -and $salud.tls) {
            $x = Get-NetTCPConnection -State Listen -LocalPort $r.puerto -ErrorAction SilentlyContinue | Select-Object -First 1
            $q = if ($x) { $ssh | Where-Object { $_.ProcessId -eq [int]$x.OwningProcess } | Select-Object -First 1 }
            if ($q) { $prov = @($q) }
        }
        [pscustomobject]@{ req = $r; proveedores = $prov; propios = @($prov | Where-Object { $propios -contains $_.ProcessId }); salud = $salud
            sano = if ($r.tipo -eq 'L') { [bool]($prov.Count -ge 1 -and $salud.tls) } else { [bool](($propios.Count -gt 0 -and ($prov | Where-Object { $propios -contains $_.ProcessId }) -and (Test-ReenvioConfirmado $r)) -or ($prov.Count -ge 1 -and $propios.Count -eq 0)) } }
    }
    [pscustomobject]@{ ssh = $ssh; reg = $reg; obsoleto = $obsoleto; filas = @($filas) }
}

function Show-Estado($d, $cfg) {
    if ($cfg) { "Destino Ubuntu: $($cfg.usuario)@$($cfg.host)" } else { 'Destino Ubuntu: SIN CONFIGURAR (INCIDESEC_UBUNTU_HOST/USUARIO o %LOCALAPPDATA%\IncideSec\ubuntu.cmd)' }
    if ($d.obsoleto) { 'Registro de tunel obsoleto (proceso inexistente o PID reutilizado): se recuperara al iniciar.' }
    foreach ($f in $d.filas) {
        $quien = if ($f.proveedores.Count -eq 0) { 'sin ssh que lo provea' } else { ($f.proveedores | ForEach-Object { "ssh pid $($_.ProcessId) $(if ($f.propios.ProcessId -contains $_.ProcessId) { '(propio)' } else { '(de otro origen)' })" }) -join ', ' }
        $est = if ($f.req.tipo -eq 'L') { if ($f.sano) { 'SANO (TLS responde)' } elseif ($f.salud.escucha) { 'DEFECTUOSO (escucha pero no responde TLS)' } else { 'CAIDO (no escucha)' } } else { if ($f.sano) { $(if ($f.propios.Count -gt 0) { 'CONFIRMADO por ssh (remote forward success); prueba efectiva en Ubuntu: estado.sh' } else { 'ssh vivo con el reenvio (no propio: verificar en Ubuntu con estado.sh)' }) } else { 'NO ABIERTO' } }
        '{0,-52} {1}  [{2}]' -f $f.req.nombre, $est, $quien
        if (-not $f.sano -and $f.req.tipo -eq 'R') { $il = @($d.ssh | Where-Object { -not $_.CommandLine }); if ($il.Count -gt 0) { "    hay ssh con argumentos no legibles (pid $($il.ProcessId -join ', ')): alguno podria proveer este reenvio; confirmelo en Ubuntu con estado.sh" } }
        if (-not $f.sano -and $f.req.tipo -eq 'L' -and $f.proveedores.Count -eq 0) { $o = Get-Dueno $f.req.puerto; if ($o) { "    el puerto 127.0.0.1:$($f.req.puerto) lo ocupa $o (no es un ssh con este reenvio; no se toca)" } }
    }
}

function Stop-Propio([int]$id, $motivo) {
    $p = Get-Process -Id $id -ErrorAction SilentlyContinue
    if ($p -and $p.ProcessName -eq 'ssh') { Stop-Process -Id $id -Force; "Tunel propio cerrado (pid $id): $motivo." }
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
        # 1) PROPIOS defectuosos: un -L suyo cuyo puerto no responde TLS (el reenvio inverso no se puede verificar desde aqui). Solo estos se cierran.
        $propioDefectuoso = @($d.filas | Where-Object { $_.propios.Count -gt 0 -and $_.req.tipo -eq 'L' -and -not $_.sano } | ForEach-Object { $_.propios.ProcessId } | Select-Object -Unique)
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
            $pend = @($faltan | Where-Object { $_.tipo -eq 'L' } | Where-Object { -not (Test-PuertoTls $_.puerto).tls })
            $revPend = @($faltan | Where-Object { $_.tipo -eq 'R' } | Where-Object { -not (Test-ReenvioConfirmado $_) })
            if ($pend.Count -eq 0 -and $revPend.Count -eq 0) { Start-Sleep -Seconds 2; if (-not $p.HasExited) { $listo = $true }; break }
            Start-Sleep -Seconds 2
        }
        if (-not $listo -and $p.HasExited) {
            Remove-Item $RegistroArchivo -Force -ErrorAction SilentlyContinue
            $ilegibles = @($d.ssh | Where-Object { -not $_.CommandLine } | ForEach-Object { $_.ProcessId })
            Write-Host "[ERROR] ssh termino (codigo $($p.ExitCode)): clave incorrecta, Ubuntu inaccesible o un reenvio no pudo enlazar (por ejemplo 18080 ya ocupado en Ubuntu). No se abrio ningun tunel."
            if ($ilegibles.Count -gt 0 -and ($faltan | Where-Object { $_.tipo -eq 'R' })) { Write-Host "Nota: hay ssh con argumentos no legibles (pid $($ilegibles -join ', ')); si uno ya provee el reenvio inverso 18080, no hace falta abrirlo otra vez (compruebe en Ubuntu: estado.sh)." }
            exit 1
        }
        if (-not $listo) { Stop-Propio $p.Id 'no respondio en el plazo'; Remove-Item $RegistroArchivo -Force -ErrorAction SilentlyContinue; Write-Host '[ERROR] Los puertos no respondieron a tiempo (Wazuh podria estar parado en Ubuntu, o no se escribio la contrasena). Se cerro este ssh propio; reintente.'; exit 1 }
        Show-Estado (Get-Diagnostico) $cfg
        'Tuneles abiertos y verificados. En Ubuntu compruebe el reverso:  curl -s -o /dev/null -w "%{http_code}" http://127.0.0.1:18080/api/auth/me   (esperado 401)  o  bash escenarios/01-local/ubuntu/estado.sh'
        exit 0
    }
}
