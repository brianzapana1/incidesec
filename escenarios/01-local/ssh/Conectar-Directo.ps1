<#
.SYNOPSIS
  Tunel SSH DIRECTO del escenario 01-local: ssh.exe en PRIMER PLANO, una ventana, una contrasena, cinco reenvios, sin supervisor.
.DESCRIPTION
  Ejecuta exactamente el comando que el propietario probo a mano (17 min 54 s sanos el 2026-12-07):
    ssh -v -E <log> -N -T -o ExitOnForwardFailure=yes -o StrictHostKeyChecking=yes -o ServerAliveInterval=30 -o ServerAliveCountMax=3
        -L 127.0.0.1:9200:127.0.0.1:9200 -L 127.0.0.1:55000:127.0.0.1:55000 -L 127.0.0.1:2530:127.0.0.1:2530 -L 127.0.0.1:1143:127.0.0.1:1143
        -R 127.0.0.1:18080:127.0.0.1:18090  usuario@host
  A diferencia de tuneles.ps1 (modalidad administrada) NO lee el log, NO comprueba salud y NO cierra nada por un plazo: la sesion dura mientras ssh viva (o hasta Ctrl+C / cerrar la ventana).
  Seguridad: ExitOnForwardFailure (si un reenvio no se puede enlazar, ssh termina y lo dice), StrictHostKeyChecking=yes (host desconocido = rechazo), solo loopback, sin guardar contrasenas
  (se escribe en esta ventana), sin privilegios elevados (administrador NO es requisito y NO soluciona nada: el defecto historico era un patron de log, no un permiso).
  Destino: usuario y host de %LOCALAPPDATA%\IncideSec\ubuntu.cmd (lineas `set INCIDESEC_UBUNTU_HOST=` y `set INCIDESEC_UBUNTU_USUARIO=`); no se duplican aqui.
  -Ventana  abre ESTA misma secuencia en una ventana dedicada y espera (solo lectura de listeners) a que los cuatro -L escuchen; es lo que usa Conectar.bat. No cierra nada.
  Codigos: 0 ok / ya habia tunel, 1 puertos ocupados por otro programa o ssh termino con error, 2 falta configuracion.
#>
[CmdletBinding()]
param([switch]$Ventana, [int]$EsperaS = 180)
$ErrorActionPreference = 'Stop'

$Dir = Join-Path $env:LOCALAPPDATA 'IncideSec'
$Cfg = Join-Path $Dir 'ubuntu.cmd'
$Locales = 9200, 55000, 2530, 1143   # -L (Windows -> Ubuntu)
$Reverso = 18080                      # -R (Ubuntu -> backend Windows 18090)

# --- destino (sin duplicar: se lee del mismo archivo que usa tuneles.ps1)
$h = $env:INCIDESEC_UBUNTU_HOST; $u = $env:INCIDESEC_UBUNTU_USUARIO
if ((-not $h -or -not $u) -and (Test-Path $Cfg)) {
    foreach ($l in Get-Content $Cfg) {
        if (-not $h -and $l -match '^\s*set\s+INCIDESEC_UBUNTU_HOST=(\S+)') { $h = $Matches[1] }
        if (-not $u -and $l -match '^\s*set\s+INCIDESEC_UBUNTU_USUARIO=(\S+)') { $u = $Matches[1] }
    }
}
if (-not $h -or -not $u -or $u -eq 'su_usuario_de_ubuntu') { Write-Host "[ERROR 2] Falta configurar $Cfg (INCIDESEC_UBUNTU_HOST / INCIDESEC_UBUNTU_USUARIO)."; exit 2 }
if ($h -notmatch '^[A-Za-z0-9._-]+$' -or $u -notmatch '^[A-Za-z0-9._-]+$') { Write-Host '[ERROR 2] Host o usuario con caracteres no admitidos.'; exit 2 }

function Get-Escuchando { @($Locales | Where-Object { Get-NetTCPConnection -State Listen -LocalPort $_ -ErrorAction SilentlyContinue }) }

# --- un tunel ya existente (manual, administrado o directo) se respeta: no se abre otro ni se toca
$ya = Get-Escuchando
if ($ya.Count -gt 0) {
    $dueno = foreach ($p in $ya) { $x = Get-NetTCPConnection -State Listen -LocalPort $p | Select-Object -First 1; $n = (Get-Process -Id $x.OwningProcess -ErrorAction SilentlyContinue).ProcessName; "$p=$n(pid $($x.OwningProcess))" }
    if ($ya.Count -eq $Locales.Count -and (($dueno -join ' ') -notmatch '=(?!ssh)')) { Write-Host "Ya hay un tunel ssh con los cuatro reenvios locales ($($dueno -join ', ')). No se abre otro. Compruebe con Estado.bat."; exit 0 }
    Write-Host "[ERROR 1] Puertos locales ya ocupados: $($dueno -join ', '). No se toca ningun proceso ajeno. Si es una sesion ssh incompleta, cierrela quien la abrio (Estado.bat muestra los PID)."; exit 1
}

if ($Ventana) {
    $p = Start-Process -FilePath powershell.exe -ArgumentList @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-NoExit', '-File', ('"' + $PSCommandPath + '"')) -PassThru
    Write-Host "Se abrio la ventana del tunel (pid $($p.Id)). Escriba la contrasena de $u@$h EN ESA VENTANA; no la cierre mientras use IncideSec. Espera maxima: $EsperaS s."
    $limite = (Get-Date).AddSeconds($EsperaS)
    while ((Get-Date) -lt $limite -and -not $p.HasExited -and (Get-Escuchando).Count -lt $Locales.Count) { Start-Sleep -Seconds 2 }
    if ((Get-Escuchando).Count -eq $Locales.Count) { Write-Host 'Los cuatro reenvios locales escuchan (el reverso 18080 y la salud de cada servicio: Estado.bat).'; exit 0 }
    if ($p.HasExited) { Write-Host '[ERROR 1] La ventana del tunel termino antes de enlazar los reenvios; lea su mensaje.'; exit 1 }
    Write-Host '[AVISO] Aun no escuchan los cuatro reenvios (esperando la contrasena). La ventana sigue abierta; esto NO la cierra. Compruebe luego con Estado.bat.'; exit 0
}

$log = Join-Path $Dir ("ssh-diagnostico-{0:yyyyMMdd-HHmmss}.log" -f (Get-Date))
New-Item -ItemType Directory -Force $Dir | Out-Null
$a = @('-v', '-E', $log, '-N', '-T', '-o', 'ExitOnForwardFailure=yes', '-o', 'StrictHostKeyChecking=yes', '-o', 'ServerAliveInterval=30', '-o', 'ServerAliveCountMax=3')
foreach ($p in $Locales) { $a += @('-L', "127.0.0.1:${p}:127.0.0.1:${p}") }
$a += @('-R', "127.0.0.1:${Reverso}:127.0.0.1:18090", "$u@$h")
Write-Host "=== Tunel SSH directo hacia $u@$h (una sola sesion; no cierre esta ventana) ==="
Write-Host "Reenvios: -L $($Locales -join ', ')  |  -R $Reverso -> backend 18090.  Registro (sin contrasenas): $log"
Write-Host 'Escriba la contrasena de Ubuntu cuando la pida. Esta ventana queda ocupada mientras el tunel viva; Ctrl+C lo cierra.'
& ssh.exe @a
$codigo = $LASTEXITCODE
Write-Host ''
Write-Host "ssh termino con codigo $codigo. Si fue un error: contrasena incorrecta, Ubuntu inaccesible, o un reenvio que no pudo enlazarse (p. ej. 18080 aun ocupado en Ubuntu por una sesion anterior que sshd no libero: espere ~1 min y repita). Detalle: $log"
exit $(if ($codigo -eq 0) { 0 } else { 1 })
