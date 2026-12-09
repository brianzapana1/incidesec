# Funciones comunes de INCIDESEC_EJECUCION. Solo lectura de estado: nada de secretos, nada de procesos ajenos.
$script:Raiz = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$script:Datos = Join-Path $env:LOCALAPPDATA 'IncideSec'
$script:Escenario = Join-Path $Datos 'escenario-real'

function Test-Puerto([int]$Puerto, [string]$Destino = '127.0.0.1', [int]$Ms = 1500) {
    $c = New-Object Net.Sockets.TcpClient
    try {
        $a = $c.BeginConnect($Destino, $Puerto, $null, $null)
        if (-not $a.AsyncWaitHandle.WaitOne($Ms)) { return $false }
        $c.EndConnect($a); return $true
    } catch { return $false } finally { $c.Close() }
}

function Get-Saludo([int]$Puerto, [int]$Ms = 5000) {
    # Primera linea que envia el servicio al conectar (SMTP: 220 ..., IMAP: * OK ...). No envia nada ni autentica.
    $c = New-Object Net.Sockets.TcpClient
    try {
        $a = $c.BeginConnect('127.0.0.1', $Puerto, $null, $null)
        if (-not $a.AsyncWaitHandle.WaitOne(1500)) { return $null }
        $c.EndConnect($a)
        $s = $c.GetStream(); $s.ReadTimeout = $Ms
        $sb = New-Object Text.StringBuilder
        $t = [Diagnostics.Stopwatch]::StartNew()
        while ($t.ElapsedMilliseconds -lt $Ms -and $sb.Length -lt 300) {
            if ($s.DataAvailable) { $b = $s.ReadByte(); if ($b -lt 0 -or $b -eq 10) { break }; if ($b -ne 13) { [void]$sb.Append([char]$b) } } else { Start-Sleep -Milliseconds 50 }
        }
        if ($sb.Length -eq 0) { return $null }
        return $sb.ToString()
    } catch { return $null } finally { $c.Close() }
}

function Get-CodigoHttp([string]$Url, [int]$Seg = 6) {
    try { return [int](Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec $Seg).StatusCode }
    catch { if ($_.Exception.Response) { return [int]$_.Exception.Response.StatusCode } else { return 0 } }
}

function Get-Dueno([int]$Puerto) {
    $c = Get-NetTCPConnection -State Listen -LocalPort $Puerto -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $c) { return $null }
    $p = Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue
    return [pscustomobject]@{ Pid = [int]$c.OwningProcess; Nombre = $(if ($p) { $p.ProcessName } else { '?' }) }
}

function Leer-Registro([string]$Archivo) {
    if (-not (Test-Path $Archivo)) { return $null }
    try { return Get-Content $Archivo -Raw | ConvertFrom-Json } catch { return $null }
}

# El registro guarda PID y hora de creacion: un PID reutilizado por otro programa NO se considera propio.
function Es-Propio($Registro) {
    if (-not $Registro -or -not $Registro.pid) { return $false }
    $p = Get-Process -Id ([int]$Registro.pid) -ErrorAction SilentlyContinue
    return [bool]($p -and $p.StartTime.ToString('o') -eq $Registro.inicio)
}

function Guardar-Registro([string]$Archivo, [int]$IdProceso) {
    $p = Get-Process -Id $IdProceso -ErrorAction SilentlyContinue
    if ($p) { (@{ pid = $IdProceso; inicio = $p.StartTime.ToString('o') } | ConvertTo-Json -Compress) | Set-Content -Encoding ASCII $Archivo }
}
