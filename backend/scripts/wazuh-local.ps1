<#
.SYNOPSIS
  Laboratorio local Windows-Ubuntu: tunel SSH hacia Wazuh (Indexer 9200 y API 55000 de Ubuntu), identidad TLS verificada y configuracion para el backend. NO escribe nada en Ubuntu ni en bases.
.DESCRIPTION
  Topologia PREFERIDA (D-WZ-15): el tunel escucha SOLO en 127.0.0.1 de este Windows (ningun puerto en la LAN) y el backend lo admite por un destino de LOOPBACK ADMINISTRADO:
  pares exactos "host:puerto" que declara el operador (INCIDESEC_SALIENTES_LOOPBACK). El host es la identidad TLS y debe estar en el SAN REAL del certificado: el Indexer de este
  laboratorio trae SAN IP 127.0.0.1 (par 127.0.0.1:9200) y la API trae SAN DNS localhost (par localhost:55000). La CA debe estar en un truststore creado con una CA cuya HUELLA se verifico por otro canal. SSRF sigue intacto para cualquier otra URL (127.0.0.1, localhost, otros nombres...). Sin trust-all.
  Alternativa -Lan (no recomendada): el tunel escucha en la IP LAN de Windows y se declara con INCIDESEC_SALIENTES_CONFIABLES (nombre:puerto=ip). Expone 9200/55000 a la LAN mientras dure.
  Acciones (desde backend\scripts):
    Sondear                  TCP a Ubuntu (22, 1514, 9200, 55000) y a los puertos locales del tunel. Solo lectura.
    Tunel                    abre `ssh -N -L ...` en una ventana (pide clave alli). Guarda el pid. Se niega si el puerto local ya esta ocupado.
    Certificados             lee el certificado que presenta cada puerto del tunel (sujeto, emisor, SAN, vigencia, SHA-256) SIN confiar en el: evidencia para elegir el nombre TLS.
    Configurar -CaPem <ruta>[,<ruta>] -CaSha256 <huella>[,<huella>] [-NombreIndexer 127.0.0.1] [-NombreApi localhost]   comprueba que el PEM de la CA tiene ESA huella (la dio Ubuntu por otro canal: inspeccionar-wazuh-ubuntu.sh), crea el
                             truststore PKCS12 con keytool (del JDK), guarda la clave del truststore con DPAPI y escribe config.json. escenario-real.ps1 Reanudar la usa al arrancar el backend.
    Entorno                  muestra la configuracion vigente (sin secretos).
    Parar                    cierra el tunel guardado.
  Requisitos: OpenSSH cliente (ssh.exe) y keytool del JDK ya instalados. No instala nada.
#>
[CmdletBinding()]
param(
  [Parameter(Mandatory = $true, Position = 0)][ValidateSet('Sondear', 'Tunel', 'Certificados', 'Configurar', 'Entorno', 'Parar')][string]$Accion,
  [string]$Manager = $env:INCIDESEC_WAZUH_MANAGER,   # IP/nombre del Ubuntu con Wazuh (sin valor por defecto: depende de cada red)
  [string]$Usuario = $env:INCIDESEC_WAZUH_SSH_USUARIO,
  [switch]$Lan,
  [string]$NombreIndexer = '127.0.0.1', [string]$NombreApi = 'localhost', [string[]]$CaPem, [string[]]$CaSha256   # una CA por huella (el Indexer y la API de Wazuh suelen usar CA distintas)
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'jar.ps1')
if ((($Accion -in 'Sondear', 'Tunel') -and -not $Manager) -or ($Accion -eq 'Tunel' -and -not $Usuario)) { throw 'Defina -Manager y -Usuario (o INCIDESEC_WAZUH_MANAGER / INCIDESEC_WAZUH_SSH_USUARIO).' }
$estado = Join-Path $env:LOCALAPPDATA 'IncideSec\wazuh-local'
New-Item -ItemType Directory -Force $estado | Out-Null
$pidArchivo = Join-Path $estado 'tunel.pid'; $cfgArchivo = Join-Path $estado 'config.json'

function Get-IpLocal {
  if (-not $Lan) { return '127.0.0.1' }
  $ips = Get-NetIPAddress -AddressFamily IPv4 | Where-Object { $_.IPAddress -match '^(192\.168|10\.|172\.(1[6-9]|2\d|3[01]))\.' -and $_.PrefixOrigin -ne 'WellKnown' }
  $mismo = $ips | Where-Object { $_.IPAddress -like (($Manager -split '\.')[0..2] -join '.') + '.*' } | Select-Object -First 1
  if ($mismo) { return $mismo.IPAddress }
  throw 'No se encontro una IP privada en la misma red que Ubuntu para -Lan.'
}
function Test-Puerto($h, $p) { $c = New-Object Net.Sockets.TcpClient; try { $r = $c.BeginConnect($h, $p, $null, $null); return ($r.AsyncWaitHandle.WaitOne(1500) -and $c.Connected) } finally { $c.Close() } }
function Get-Certificado($h, $p) {
  $c = New-Object Net.Sockets.TcpClient($h, $p); $c.ReceiveTimeout = 5000
  try {
    # El validador devuelve $true SOLO para poder LEER el certificado; no se envia ninguna credencial ni dato por esta conexion.
    $s = New-Object Net.Security.SslStream($c.GetStream(), $false, { $true }); $s.AuthenticateAsClient('lectura-certificado')
    $x = New-Object Security.Cryptography.X509Certificates.X509Certificate2($s.RemoteCertificate)
    $san = ($x.Extensions | Where-Object { $_.Oid.Value -eq '2.5.29.17' } | ForEach-Object { $_.Format($false) }) -join ''
    [pscustomobject]@{ Puerto = $p; Sujeto = $x.Subject; Emisor = $x.Issuer; Desde = $x.NotBefore.ToString('yyyy-MM-dd'); Hasta = $x.NotAfter.ToString('yyyy-MM-dd'); SAN = $san; Sha256 = $x.GetCertHashString('SHA256'); Tls = "$($s.SslProtocol)" }
  } finally { $c.Close() }
}

switch ($Accion) {
  'Sondear' {
    $ip = Get-IpLocal
    "Manager Ubuntu: $Manager | enlace local del tunel: $ip $(if ($Lan) { '(LAN)' } else { '(solo loopback)' })"
    foreach ($p in 22, 1514, 9200, 55000) { '{0,-6} Ubuntu : {1}' -f $p, $(if (Test-Puerto $Manager $p) { 'ABIERTO' } else { 'cerrado/filtrado' }) }
    foreach ($p in 9200, 55000) { '{0,-6} tunel  : {1}' -f $p, $(if (Test-Puerto $ip $p) { 'ESCUCHA' } else { 'sin tunel' }) }
    'Esperado: 22 y 1514 ABIERTOS; 9200/55000 de Ubuntu cerrados (no se publican); tunel ESCUCHA tras la accion Tunel.'
  }
  'Tunel' {
    $ip = Get-IpLocal
    if (Test-Path $pidArchivo) { throw "Ya hay un tunel registrado ($pidArchivo). Use Parar primero." }
    foreach ($p in 9200, 55000) { if (Test-Puerto $ip $p) { throw "El puerto local ${ip}:$p ya esta ocupado: no se abre el tunel (no se toca ningun proceso ajeno)." } }
    # 127.0.0.1:9200 -> Indexer de Ubuntu (que solo escucha en SU loopback); idem 55000 -> API. ExitOnForwardFailure: si no puede enlazar, ssh termina en vez de callar.
    $args = @('-N', '-o', 'ExitOnForwardFailure=yes', '-o', 'ServerAliveInterval=30', '-L', "${ip}:9200:127.0.0.1:9200", '-L', "${ip}:55000:127.0.0.1:55000", "$Usuario@$Manager")
    $p = Start-Process -FilePath ssh.exe -ArgumentList $args -PassThru
    $p.Id | Set-Content $pidArchivo
    "Tunel abierto (pid $($p.Id)); si pide clave, escribala en la ventana de ssh. Compruebe con: .\wazuh-local.ps1 Sondear"
    if ($Lan) { 'AVISO -Lan: el tunel escucha en la IP LAN. Mantenga el firewall de entrada sin reglas para ssh.exe (Get-NetFirewallRule | ? DisplayName -match ssh).' }
  }
  'Certificados' {
    $ip = Get-IpLocal
    foreach ($p in 9200, 55000) { try { Get-Certificado $ip $p | Format-List } catch { "Puerto ${p}: no se pudo leer ($($_.Exception.Message)). Abra el tunel primero." } }
    'Esto es SOLO evidencia sin autenticar. La identidad (127.0.0.1 para el Indexer, localhost para la API) debe estar en el SAN que muestra cada certificado; si no coincide, NO se integra (reemitir el certificado, propuesta D-WZ-05).'
  }
  'Configurar' {
    if (-not $CaPem -or -not $CaSha256) { throw 'Indique -CaPem (archivo PEM de la CA o del certificado) y -CaSha256 (huella SHA-256 obtenida por OTRO canal: inspeccionar-wazuh-ubuntu.sh).' }
    foreach ($n in $NombreIndexer, $NombreApi) { if ($n -notmatch '^(127\.0\.0\.1|localhost|[a-z0-9]([a-z0-9.-]*[a-z0-9])?)$' -or ($n -notin '127.0.0.1', 'localhost' -and ($n -notmatch '[a-z]' -or $n -match 'localhost'))) { throw "Nombre TLS no admitido: $n (use 127.0.0.1, localhost o un nombre DNS que este en el SAN)." } }
    if ($CaPem.Count -ne $CaSha256.Count) { throw 'Indique una -CaSha256 por cada -CaPem (mismo orden).' }
    $p12 = Join-Path $estado 'wazuh-ca.p12'
    if (Test-Path $p12) { throw "Ya existe $p12 (no se sobrescribe). Muevalo o borrelo a mano si quiere reconstruirlo." }
    $huellas = @()
    for ($i = 0; $i -lt $CaPem.Count; $i++) {
      if (-not (Test-Path $CaPem[$i])) { throw "No existe $($CaPem[$i])" }
      $crt = New-Object Security.Cryptography.X509Certificates.X509Certificate2((Resolve-Path $CaPem[$i]).Path)
      $h = $crt.GetCertHashString('SHA256').ToLowerInvariant()
      if ($h -ne (($CaSha256[$i] -replace '[:\s]', '').ToLowerInvariant())) { throw "La huella de $($CaPem[$i]) ($h) NO coincide con la esperada: no se crea el truststore." }
      $huellas += $h
    }
    $clave = -join ((1..32) | ForEach-Object { 'abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789'[(Get-Random -Maximum 57)] })
    # keytool del MISMO JDK que ejecuta el backend (java.exe puede ser un acceso directo en 'Common Files\Oracle\Java\javapath': se pregunta a Java su java.home)
    $jh = (& { $ErrorActionPreference = 'Continue'; & (Obtener-Java) -XshowSettings:properties -version 2>&1 | ForEach-Object { "$_" } | Select-String 'java\.home = (.+)$' | Select-Object -First 1 }).Matches.Groups[1].Value.Trim()
    $keytool = Join-Path $jh 'bin\keytool.exe'
    if (-not (Test-Path $keytool)) { throw "No se encontro keytool junto a java ($keytool)." }
    $env:INCIDESEC_TMP_TS = $clave
    try {
      for ($i = 0; $i -lt $CaPem.Count; $i++) {
        & { $ErrorActionPreference = 'Continue'; & $keytool -importcert -noprompt -alias "wazuh-ca-$i" -file (Resolve-Path $CaPem[$i]).Path -keystore $p12 -storetype PKCS12 "-storepass:env" INCIDESEC_TMP_TS *> $null }
        if ($LASTEXITCODE -ne 0) { Remove-Item $p12 -ErrorAction SilentlyContinue; throw 'keytool fallo.' }
      }
    } finally { Remove-Item Env:INCIDESEC_TMP_TS -ErrorAction SilentlyContinue }
    ConvertTo-SecureString $clave -AsPlainText -Force | ConvertFrom-SecureString | Set-Content (Join-Path $estado 'truststore.dpapi') -Encoding ASCII
    @{ nombreIndexer = $NombreIndexer; nombreApi = $NombreApi; truststore = $p12; caSha256 = $huellas; lan = [bool]$Lan; manager = $Manager } | ConvertTo-Json | Set-Content $cfgArchivo -Encoding UTF8
    "Truststore creado ($p12) con $($huellas.Count) CA verificada(s) por huella; clave guardada con DPAPI. Configuracion: $cfgArchivo"
    "Siguiente: reinicie el backend del escenario para que lo use; luego cree la fuente WAZUH con URL del Indexer https://${NombreIndexer}:9200 y managerUrl https://${NombreApi}:55000 (credenciales de MINIMO privilegio)."
  }
  'Entorno' {
    if (-not (Test-Path $cfgArchivo)) { 'Sin configurar: ejecute Configurar.'; return }
    $c = Get-Content $cfgArchivo -Raw | ConvertFrom-Json
    "indexer   : https://$($c.nombreIndexer):9200"; "api       : https://$($c.nombreApi):55000"; "truststore: $($c.truststore) (clave DPAPI en truststore.dpapi)"; "modo      : $(if ($c.lan) { 'LAN (CONFIABLES con IP fijada)' } else { 'loopback administrado (INCIDESEC_SALIENTES_LOOPBACK)' })"
    "el backend recibira: INCIDESEC_WAZUH_PULL_HABILITADO=true, INCIDESEC_WAZUH_TRUSTSTORE, INCIDESEC_WAZUH_TRUSTSTORE_PASSWORD, y el destino administrado $($c.nombreIndexer):9200,$($c.nombreApi):55000"
  }
  'Parar' {
    if (Test-Path $pidArchivo) {
      $id = [int](Get-Content $pidArchivo); $p = Get-Process -Id $id -ErrorAction SilentlyContinue
      if ($p -and $p.ProcessName -eq 'ssh') { Stop-Process -Id $id; "Tunel cerrado (pid $id)." } else { 'El proceso registrado ya no existe.' }
      Remove-Item $pidArchivo
    } else { 'No hay tunel registrado.' }
  }
}
