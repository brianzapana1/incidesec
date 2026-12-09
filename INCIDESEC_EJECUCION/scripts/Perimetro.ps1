<#
.SYNOPSIS
  Perimetro de Windows: Caddy (127.0.0.1:8088) y Cloudflare Tunnel (servicio de Windows "Cloudflared"). Estado | Iniciar | Detener.
.DESCRIPTION
  No configura Cloudflare ni toca el Caddyfile (deploy\demo-windows\Caddyfile, con sus DOS rutas /api/ingesta/correo y /api/ingesta/correo/*).
  Iniciar es idempotente: si 8088 ya escucha se conserva ese Caddy; si no, se arranca uno oculto y se registra (PID + hora). El servicio Cloudflared solo se arranca si esta parado
  (puede exigir consola de administrador: se informa). Detener solo cierra el Caddy que arranco este script; nunca el servicio Cloudflared ni un Caddy ajeno.
#>
param([Parameter(Position = 0)][ValidateSet('Estado', 'Iniciar', 'Detener')][string]$Accion = 'Estado')
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Comun.ps1')
$Registro = Join-Path $Datos 'caddy-propio.json'
$Config = Join-Path $Raiz 'deploy\demo-windows\Caddyfile'

function Mostrar-Estado {
    $ok = $true
    $d = Get-Dueno 8088
    if ($d -and $d.Nombre -eq 'caddy') { Write-Host ("[OK]    Caddy 127.0.0.1:8088 (PID {0})" -f $d.Pid) -ForegroundColor Green }
    elseif ($d) { Write-Host ("[AVISO] 8088 lo ocupa '{0}' (PID {1}), no Caddy" -f $d.Nombre, $d.Pid) -ForegroundColor Yellow; $ok = $false }
    else { Write-Host '[FALTA] Caddy (8088) no escucha' -ForegroundColor Red; $ok = $false }
    $n = @(Get-Process -Name caddy -ErrorAction SilentlyContinue).Count
    if ($n -gt 1) { Write-Host "[AVISO] hay $n procesos caddy: debe haber uno" -ForegroundColor Yellow }
    $sv = Get-Service -Name Cloudflared -ErrorAction SilentlyContinue
    if ($sv -and $sv.Status -eq 'Running') { Write-Host '[OK]    Cloudflare Tunnel (servicio Cloudflared) en ejecucion' -ForegroundColor Green }
    elseif ($sv) { Write-Host "[FALTA] servicio Cloudflared: $($sv.Status)" -ForegroundColor Red; $ok = $false }
    else {
        $p = Get-Process -Name cloudflared -ErrorAction SilentlyContinue
        if ($p) { Write-Host '[OK]    Cloudflare Tunnel (proceso cloudflared; no es servicio)' -ForegroundColor Green } else { Write-Host '[FALTA] Cloudflare Tunnel: ni servicio ni proceso' -ForegroundColor Red; $ok = $false }
    }
    return $ok
}

switch ($Accion) {
    'Estado' { if (Mostrar-Estado) { exit 0 } else { exit 1 } }
    'Iniciar' {
        if (Test-Puerto 8088) { Write-Host 'Caddy: 8088 ya esta en uso: se conserva.' }
        else {
            $exe = (Get-Command caddy -ErrorAction SilentlyContinue).Source
            if (-not $exe) { $exe = Join-Path $env:LOCALAPPDATA 'Microsoft\WinGet\Links\caddy.exe' }
            if (-not (Test-Path $exe)) { Write-Host 'Caddy: no se encuentra caddy.exe (no se instala nada).' -ForegroundColor Red; exit 1 }
            if (-not (Test-Path $Config)) { Write-Host "Caddy: falta $Config" -ForegroundColor Red; exit 1 }
            $p = Start-Process -FilePath $exe -ArgumentList 'run', '--config', "`"$Config`"" -WindowStyle Hidden -PassThru
            Guardar-Registro $Registro $p.Id
            $t = [Diagnostics.Stopwatch]::StartNew()
            while ($t.Elapsed.TotalSeconds -lt 20 -and -not (Test-Puerto 8088)) { if ($p.HasExited) { break }; Start-Sleep -Milliseconds 300 }
            if (-not (Test-Puerto 8088)) { Write-Host 'Caddy: no quedo escuchando en 8088 (revise el Caddyfile: caddy validate --config deploy\demo-windows\Caddyfile).' -ForegroundColor Red; exit 1 }
            Write-Host "Caddy: arrancado (PID $($p.Id))."
        }
        $sv = Get-Service -Name Cloudflared -ErrorAction SilentlyContinue
        if ($sv -and $sv.Status -ne 'Running') {
            try { Start-Service Cloudflared; Write-Host 'Cloudflared: servicio arrancado.' } catch { Write-Host 'Cloudflared: no se pudo arrancar el servicio (requiere consola de administrador: Start-Service Cloudflared).' -ForegroundColor Yellow }
        }
        if (Mostrar-Estado) { exit 0 } else { exit 1 }
    }
    'Detener' {
        $r = Leer-Registro $Registro
        if (Es-Propio $r) { Stop-Process -Id ([int]$r.pid) -Force; Remove-Item $Registro -ErrorAction SilentlyContinue; Write-Host "Caddy propio (PID $($r.pid)) cerrado." }
        else { Write-Host 'Caddy: no lo arranco este script (o ya no existe): no se toca. El servicio Cloudflared tampoco se detiene.' }
        exit 0
    }
}
