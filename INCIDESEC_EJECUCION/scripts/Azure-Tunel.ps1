<#
.SYNOPSIS
  Sesion SSH UNICA hacia la VM de Mayecy en Azure (dos reenvios, solo loopback). Estado | Iniciar | Detener | Diagnostico.
.DESCRIPTION
  ssh.exe -i <PEM del propietario> -N -T ... -L 127.0.0.1:2531:10.42.0.4:2525 -L 127.0.0.1:1144:127.0.0.1:1143 azureuser@57.156.57.102
   2531 = SMTP de Mayecy (OTP e invitaciones, ruta privada); 1144 = IMAP de Mayecy (Thunderbird).
  Idempotente: si 2531 y 1144 ya escuchan por UN mismo ssh.exe no se abre otro. Una sesion parcial o duplicada se informa; NUNCA se cierra un ssh ajeno.
  StrictHostKeyChecking=yes: la huella de la VM debe estar ya en known_hosts (conexion manual previa). El PEM no se copia ni se imprime. Si pide frase de paso, se escribe en la ventana de ssh.
  El reenvio inverso 18081 fue solo diagnostico y NO forma parte de la arquitectura: Diagnostico muestra si la VM aun lo tiene abierto.
#>
param([Parameter(Position = 0)][ValidateSet('Estado', 'Iniciar', 'Detener', 'Diagnostico')][string]$Accion = 'Estado')
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Comun.ps1')
$Pem = Join-Path $env:USERPROFILE '.ssh\vm-incidesec-smtp_key.pem'
$Destino = 'azureuser@57.156.57.102'
$Registro = Join-Path $Datos 'tunel-azure.json'

function Mostrar-Estado {
    $s = Get-Dueno 2531; $i = Get-Dueno 1144
    $sano = $true
    foreach ($x in @(@{ p = 2531; d = $s; n = 'SMTP Mayecy'; esp = '^220' }, @{ p = 1144; d = $i; n = 'IMAP Mayecy'; esp = '^\* OK' })) {
        if (-not $x.d) { Write-Host ("[FALTA] {0} (127.0.0.1:{1}): sin tunel" -f $x.n, $x.p) -ForegroundColor Red; $sano = $false; continue }
        $g = Get-Saludo $x.p
        if ($g -match $x.esp) { Write-Host ("[OK]    {0} (127.0.0.1:{1}) por {2} PID {3}: {4}" -f $x.n, $x.p, $x.d.Nombre, $x.d.Pid, $g.Substring(0, [Math]::Min(60, $g.Length))) -ForegroundColor Green }
        else { Write-Host ("[FALTA] {0} (127.0.0.1:{1}) por {2} PID {3} no respondio su saludo" -f $x.n, $x.p, $x.d.Nombre, $x.d.Pid) -ForegroundColor Red; $sano = $false }
    }
    if ($s -and $i -and $s.Pid -ne $i.Pid) { Write-Host ("[AVISO] 2531 y 1144 los tienen sesiones ssh distintas (PID {0} y {1}): debe ser UNA. Cierre la sobrante y ejecute 02-INICIAR-TUNELES.bat" -f $s.Pid, $i.Pid) -ForegroundColor Yellow }
    return $sano
}

switch ($Accion) {
    'Estado' { if (Mostrar-Estado) { exit 0 } else { exit 1 } }
    'Iniciar' {
        $s = Get-Dueno 2531; $i = Get-Dueno 1144
        if ($s -and $i -and $s.Nombre -eq 'ssh' -and $s.Pid -eq $i.Pid) { Write-Host "Azure: la sesion ssh ya esta activa (PID $($s.Pid)); no se abre otra." -ForegroundColor Green; if (Mostrar-Estado) { exit 0 } else { exit 1 } }
        if ($s -or $i) { Write-Host 'Azure: hay una sesion ssh parcial, duplicada o ajena en 2531/1144. No se cierra ningun proceso ajeno: cierrela su dueno y repita.' -ForegroundColor Yellow; [void](Mostrar-Estado); exit 1 }
        if (-not (Test-Path $Pem)) { Write-Host "Azure: falta el PEM $Pem (no se crea ni se copia)." -ForegroundColor Red; exit 2 }
        $ssh = (Get-Command ssh.exe -ErrorAction Stop).Source
        $argSsh = "-i `"$Pem`" -N -T -o ExitOnForwardFailure=yes -o StrictHostKeyChecking=yes -o ServerAliveInterval=30 -o ServerAliveCountMax=3 -L 127.0.0.1:2531:10.42.0.4:2525 -L 127.0.0.1:1144:127.0.0.1:1143 $Destino"
        Write-Host 'Azure: abriendo la sesion ssh en su propia ventana (si pide frase de paso, escribala alli; no cierre esa ventana)...'
        $p = Start-Process -FilePath $ssh -ArgumentList $argSsh -PassThru -WindowStyle Normal
        Guardar-Registro $Registro $p.Id
        $t = [Diagnostics.Stopwatch]::StartNew()
        while ($t.Elapsed.TotalSeconds -lt 90) {
            if ($p.HasExited) { Write-Host "Azure: ssh termino con codigo $($p.ExitCode) (huella no registrada, PEM, red o NSG). Pruebe a mano: ssh -i `"$Pem`" $Destino" -ForegroundColor Red; exit 1 }
            if ((Test-Puerto 2531) -and (Test-Puerto 1144)) { break }
            Start-Sleep -Milliseconds 700
        }
        if (Mostrar-Estado) { exit 0 } else { exit 1 }
    }
    'Detener' {
        $r = Leer-Registro $Registro
        if (Es-Propio $r) { Stop-Process -Id ([int]$r.pid) -Force; Remove-Item $Registro -ErrorAction SilentlyContinue; Write-Host "Azure: sesion ssh propia (PID $($r.pid)) cerrada. La VM y sus servicios siguen funcionando." -ForegroundColor Green }
        else { Write-Host 'Azure: la sesion activa (si existe) no fue abierta por estos scripts: cierrela quien la abrio. No se toco nada.' -ForegroundColor Yellow }
        exit 0
    }
    'Diagnostico' {
        # Lectura en la VM por una conexion aparte (BatchMode: no pide nada). Informa si el reenvio inverso 18081 de diagnostico sigue abierto.
        if (-not (Test-Path $Pem)) { Write-Host "Falta el PEM $Pem" -ForegroundColor Red; exit 2 }
        $ErrorActionPreference = 'Continue'
        $o = & ssh.exe -i $Pem -o BatchMode=yes -o StrictHostKeyChecking=yes -o ConnectTimeout=15 $Destino "ss -ltn 2>/dev/null | awk '`$4 ~ /:18081`$/' | wc -l" 2>&1
        $n = ($o | Select-Object -Last 1).ToString().Trim()
        if ($n -eq '0') { Write-Host '[OK] La VM NO tiene el reenvio inverso 18081 (diagnostico) abierto.' -ForegroundColor Green }
        elseif ($n -match '^\d+$') {
            Write-Host "[AVISO] La VM tiene $n escucha(s) en 18081: es el reenvio de DIAGNOSTICO, no forma parte de la arquitectura." -ForegroundColor Yellow
            Write-Host '  Retirada segura: en una consola de ADMINISTRADOR (los argumentos de ssh no se leen desde una consola normal) ejecute:'
            Write-Host '    Get-CimInstance Win32_Process -Filter "Name=''ssh.exe''" | Where-Object { $_.CommandLine -match ''18081'' } | Select ProcessId,CommandLine'
            Write-Host '  y cierre SOLO ese PID (taskkill /PID <pid> /F). Las sesiones de Victus (9200/55000/2530/1143) y de Azure (2531/1144) no llevan 18081.'
        } else { Write-Host "No se pudo consultar la VM: $o" -ForegroundColor Red; exit 1 }
    }
}
