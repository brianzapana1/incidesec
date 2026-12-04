<#
.SYNOPSIS
  Laboratorio local Windows-Ubuntu: tunel SSH hacia Wazuh (Indexer 9200 y API 55000 de Ubuntu) y verificacion de certificados. NO escribe nada en Ubuntu ni en bases.
.DESCRIPTION
  Por que NO se enlaza a 127.0.0.1: DestinoSaliente (SSRF) rechaza SIEMPRE loopback, incluso como recurso confiable. El destino administrado admite una IP PRIVADA
  fijada (D-WZ-01), asi que el tunel escucha en la IP LAN de ESTE Windows (192.168.x.x) y el reenvio llega al loopback de Ubuntu (el Indexer y la API no se publican
  en la LAN: 9200 y 55000 siguen cerrados desde fuera). Se usan los puertos locales 9200 y 55000 porque ya estan en incidesec.integraciones.salientes.puertos.
  Acciones:
    Sondear                 TCP a Ubuntu (22, 1514, 9200, 55000) y a los puertos locales del tunel. Solo lectura.
    Tunel                   abre `ssh -N -L <IP-LAN>:9200:127.0.0.1:9200 -L <IP-LAN>:55000:127.0.0.1:55000` en una ventana (puede pedir contrasena/clave). Guarda el pid.
    Certificados            lee el certificado que presenta cada puerto del tunel (sujeto, emisor, SAN, vigencia, SHA-256) SIN confiar en el: es evidencia para decidir el nombre
                            TLS y construir el truststore; no cambia ninguna configuracion.
    Entorno -NombreTls <n>  imprime las variables de entorno (sin secretos) para arrancar el backend con ese tunel.
    Parar                   cierra el tunel guardado.
  Requisitos: Windows 10/11 con OpenSSH cliente (ssh.exe). Sin instalar nada.
#>
[CmdletBinding()]
param(
  [Parameter(Mandatory = $true, Position = 0)][ValidateSet('Sondear', 'Tunel', 'Certificados', 'Entorno', 'Parar')][string]$Accion,
  [string]$Manager = $env:INCIDESEC_WAZUH_MANAGER,   # IP/nombre del Ubuntu con Wazuh (no hay valor por defecto: depende de cada red)
  [string]$Usuario = $env:INCIDESEC_WAZUH_SSH_USUARIO,
  [string]$IpLocal,
  [string]$NombreTls
)
$ErrorActionPreference = 'Stop'
if (-not $Manager -or ($Accion -in 'Tunel' -and -not $Usuario)) { throw 'Defina -Manager y -Usuario (o INCIDESEC_WAZUH_MANAGER / INCIDESEC_WAZUH_SSH_USUARIO).' }
$estado = Join-Path $env:LOCALAPPDATA 'IncideSec\wazuh-local'
New-Item -ItemType Directory -Force $estado | Out-Null
$pidArchivo = Join-Path $estado 'tunel.pid'

function Get-IpLan {
  if ($IpLocal) { return $IpLocal }
  $ips = Get-NetIPAddress -AddressFamily IPv4 | Where-Object { $_.IPAddress -match '^(192\.168|10\.|172\.(1[6-9]|2\d|3[01]))\.' -and $_.PrefixOrigin -ne 'WellKnown' }
  $mismo = $ips | Where-Object { $_.IPAddress -like (($Manager -split '\.')[0..2] -join '.') + '.*' } | Select-Object -First 1
  if ($mismo) { return $mismo.IPAddress }
  throw 'No se encontro una IP privada en la misma red que Ubuntu; indique -IpLocal.'
}
function Test-Puerto($h, $p) {
  $c = New-Object Net.Sockets.TcpClient
  try { $r = $c.BeginConnect($h, $p, $null, $null); return ($r.AsyncWaitHandle.WaitOne(1500) -and $c.Connected) } finally { $c.Close() }
}
function Get-Certificado($h, $p) {
  $c = New-Object Net.Sockets.TcpClient($h, $p); $c.ReceiveTimeout = 5000
  try {
    # El validador devuelve $true SOLO para poder LEER el certificado; no se usa para enviar credenciales ni datos.
    $s = New-Object Net.Security.SslStream($c.GetStream(), $false, { $true })
    $s.AuthenticateAsClient('lectura-certificado')
    $x = New-Object Security.Cryptography.X509Certificates.X509Certificate2($s.RemoteCertificate)
    $san = ($x.Extensions | Where-Object { $_.Oid.Value -eq '2.5.29.17' } | ForEach-Object { $_.Format($false) }) -join ''
    [pscustomobject]@{ Puerto = $p; Sujeto = $x.Subject; Emisor = $x.Issuer; Desde = $x.NotBefore.ToString('yyyy-MM-dd'); Hasta = $x.NotAfter.ToString('yyyy-MM-dd'); SAN = $san; Sha256 = $x.GetCertHashString('SHA256'); Tls = "$($s.SslProtocol)" }
  } finally { $c.Close() }
}

switch ($Accion) {
  'Sondear' {
    $ip = Get-IpLan
    "Manager Ubuntu: $Manager | IP LAN de este Windows: $ip"
    foreach ($p in 22, 1514, 9200, 55000) { '{0,-6} Ubuntu : {1}' -f $p, $(if (Test-Puerto $Manager $p) { 'ABIERTO' } else { 'cerrado/filtrado' }) }
    foreach ($p in 9200, 55000) { '{0,-6} tunel  : {1}' -f $p, $(if (Test-Puerto $ip $p) { 'ESCUCHA' } else { 'sin tunel' }) }
    'Esperado: 22 y 1514 ABIERTOS; 9200/55000 de Ubuntu cerrados (no se publican); tunel ESCUCHA tras la accion Tunel.'
  }
  'Tunel' {
    $ip = Get-IpLan
    if (Test-Path $pidArchivo) { throw "Ya hay un tunel registrado ($pidArchivo). Use Parar primero." }
    $args = @('-N', '-o', 'ExitOnForwardFailure=yes', '-o', 'ServerAliveInterval=30', '-L', "${ip}:9200:127.0.0.1:9200", '-L', "${ip}:55000:127.0.0.1:55000", "$Usuario@$Manager")
    $p = Start-Process -FilePath ssh.exe -ArgumentList $args -PassThru
    $p.Id | Set-Content $pidArchivo
    "Tunel abierto (pid $($p.Id)) en la ventana de ssh. Escucha en ${ip}:9200 y ${ip}:55000. Si pide clave, escribala en esa ventana. Compruebe con: .\wazuh-local.ps1 Sondear"
    'AVISO: el tunel escucha en la IP LAN. Mantenga el firewall de Windows sin reglas de entrada para ssh.exe (Get-NetFirewallRule | ? DisplayName -match ssh).'
  }
  'Certificados' {
    $ip = Get-IpLan
    foreach ($p in 9200, 55000) {
      try { Get-Certificado $ip $p | Format-List } catch { "Puerto ${p}: no se pudo leer ($($_.Exception.Message)). Abra el tunel primero." }
    }
    'Siguiente: el NOMBRE para -NombreTls debe estar en el SAN de ese certificado (DNS). Si solo trae localhost/127.0.0.1/IP, use "localhost" como nombre TLS: la direccion fijada sigue siendo la IP LAN.'
    'La CA que firma debe exportarse desde Ubuntu (/etc/wazuh-indexer/certs/root-ca.pem) y comprobar su SHA-256 por un canal distinto antes de crear el truststore.'
  }
  'Entorno' {
    if (-not $NombreTls) { throw 'Indique -NombreTls (un nombre presente en el SAN del certificado).' }
    $ip = Get-IpLan
    "# Sesion de PowerShell, sin secretos. La contrasena del truststore y las credenciales de Wazuh NO van aqui."
    "`$env:INCIDESEC_SALIENTES_CONFIABLES = '${NombreTls}:9200=${ip},${NombreTls}:55000=${ip}'"
    "`$env:INCIDESEC_WAZUH_PULL_HABILITADO = 'true'   # solo en laboratorio"
    "`$env:INCIDESEC_WAZUH_TRUSTSTORE = '<ruta al PKCS12 con la CA de Wazuh, fuera del repositorio>'"
    "`$env:INCIDESEC_WAZUH_TRUSTSTORE_PASSWORD = '<desde DPAPI, no escribir en claro>'"
    '# En la interfaz: fuente WAZUH con host = ' + $NombreTls + ', indexer 9200, manager 55000; credenciales de MINIMO privilegio (solo lectura de alertas del indice y estado de agentes).'
  }
  'Parar' {
    if (Test-Path $pidArchivo) {
      $id = [int](Get-Content $pidArchivo)
      $p = Get-Process -Id $id -ErrorAction SilentlyContinue
      if ($p -and $p.ProcessName -eq 'ssh') { Stop-Process -Id $id; "Tunel cerrado (pid $id)." } else { 'El proceso registrado ya no existe.' }
      Remove-Item $pidArchivo
    } else { 'No hay tunel registrado.' }
  }
}
