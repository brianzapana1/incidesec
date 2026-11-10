<#
.SYNOPSIS
  Mailpit como SMTP LOCAL de laboratorio para probar el OTP por correo (solo loopback; no es un relay ni un proveedor real).

.DESCRIPTION
  .\scripts\mailpit-lab.ps1 Instalar   descarga mailpit v1.33.1 (release oficial de github.com/axllent/mailpit), verifica su SHA-256 contra el
                                       digest publicado en la release y genera un certificado AUTOFIRMADO para localhost (STARTTLS).
  .\scripts\mailpit-lab.ps1 Iniciar    arranca Mailpit en 127.0.0.1: SMTP 1025 (STARTTLS obligatorio) y panel web http://127.0.0.1:8025.
  .\scripts\mailpit-lab.ps1 Detener    detiene el proceso iniciado por este script.
  .\scripts\mailpit-lab.ps1 Estado     informa si esta activo y si los puertos solo escuchan en loopback.
  .\scripts\mailpit-lab.ps1 Vaciar     borra los mensajes capturados (API local de Mailpit).

  Todo vive en %LOCALAPPDATA%\IncideSec\mailpit (fuera del repositorio y de OneDrive). Los mensajes se guardan solo en memoria/archivo temporal
  de ese directorio; contienen codigos de un solo uso de laboratorio: no se versionan ni se capturan en pantallas de evidencia.
  Mailpit NO reenvia nada (no se configura smtp-relay): lo que recibe queda en esta maquina. Para entregar a un buzon real se usa otro SMTP (ver docs).
  Este SMTP saliente de MFA no es el gateway entrante Postfix/Rspamd del proyecto.
#>
param([Parameter(Mandatory, Position = 0)][ValidateSet('Instalar', 'Iniciar', 'Detener', 'Estado', 'Vaciar')][string]$Accion)
$ErrorActionPreference = 'Stop'
$version = 'v1.33.1'
$sha256 = '0bcf8f1e7c21005b30c206064ff2f37dac602ef66774e558379d326f5673d652'   # digest de mailpit-windows-amd64.zip publicado por la release
$url = "https://github.com/axllent/mailpit/releases/download/$version/mailpit-windows-amd64.zip"
$dir = Join-Path $env:LOCALAPPDATA 'IncideSec\mailpit'
$exe = Join-Path $dir 'bin\mailpit.exe'
$cert = Join-Path $dir 'cert\localhost.crt'
$clave = Join-Path $dir 'cert\localhost.key'
$pidArchivo = Join-Path $dir 'mailpit.pid'
$smtpPuerto = 1025
$webPuerto = 8025

function Buscar-OpenSsl {
    $c = Get-Command openssl -ErrorAction SilentlyContinue
    if ($c) { return $c.Source }
    foreach ($p in 'C:\Program Files\Git\mingw64\bin\openssl.exe', 'C:\Program Files\Git\usr\bin\openssl.exe') { if (Test-Path $p) { return $p } }
    throw 'No se encontro openssl (viene con Git for Windows). Instalelo o agregue openssl al PATH.'
}

switch ($Accion) {
    'Instalar' {
        New-Item -ItemType Directory -Force (Join-Path $dir 'bin'), (Join-Path $dir 'cert') | Out-Null
        if (-not (Test-Path $exe)) {
            $zip = Join-Path $dir 'mailpit.zip'
            Invoke-WebRequest $url -OutFile $zip -UseBasicParsing
            $hash = (Get-FileHash $zip -Algorithm SHA256).Hash.ToLowerInvariant()
            if ($hash -ne $sha256) { Remove-Item $zip; throw "SHA-256 inesperado para mailpit.zip ($hash): descarga descartada." }
            Expand-Archive $zip -DestinationPath (Join-Path $dir 'bin') -Force
            Write-Host "mailpit $version instalado; SHA-256 verificado contra la release oficial."
        } else { Write-Host 'mailpit ya instalado.' }
        if (-not (Test-Path $cert)) {
            $ErrorActionPreference = 'Continue'   # openssl escribe su progreso en stderr
            & (Buscar-OpenSsl) req -x509 -newkey rsa:2048 -nodes -keyout $clave -out $cert -days 365 -subj '/CN=localhost' -addext 'subjectAltName=DNS:localhost,IP:127.0.0.1' 2>&1 | Out-Null
            $ErrorActionPreference = 'Stop'
            if (-not (Test-Path $cert) -or -not (Test-Path $clave)) { throw 'No se pudo generar el certificado autofirmado.' }
            Write-Host 'certificado autofirmado de localhost generado (solo laboratorio; la clave no sale de este directorio).'
        }
        & $exe version
    }
    'Iniciar' {
        if (-not (Test-Path $exe) -or -not (Test-Path $cert)) { throw 'Falta instalar: .\scripts\mailpit-lab.ps1 Instalar' }
        if (Test-Path $pidArchivo) {
            $p = Get-Process -Id ([int](Get-Content $pidArchivo)) -ErrorAction SilentlyContinue
            if ($p -and $p.ProcessName -eq 'mailpit') { Write-Host "Mailpit ya esta activo (PID $($p.Id))."; return }
        }
        $args2 = @('--smtp', "127.0.0.1:$smtpPuerto", '--listen', "127.0.0.1:$webPuerto", '--smtp-tls-cert', $cert, '--smtp-tls-key', $clave,
                   '--smtp-require-starttls', '--database', (Join-Path $dir 'mailpit.db'), '--max', '200')
        $proc = Start-Process -FilePath $exe -ArgumentList $args2 -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $dir 'mailpit.log') -RedirectStandardError (Join-Path $dir 'mailpit.err')
        $proc.Id | Set-Content $pidArchivo
        Start-Sleep -Seconds 2
        Write-Host "Mailpit iniciado (PID $($proc.Id)): SMTP 127.0.0.1:$smtpPuerto (STARTTLS), panel http://127.0.0.1:$webPuerto"
    }
    'Detener' {
        if (Test-Path $pidArchivo) {
            $p = Get-Process -Id ([int](Get-Content $pidArchivo)) -ErrorAction SilentlyContinue
            if ($p -and $p.ProcessName -eq 'mailpit') { Stop-Process -Id $p.Id; Write-Host 'Mailpit detenido.' } else { Write-Host 'Mailpit no estaba activo.' }
            Remove-Item $pidArchivo
        } else { Write-Host 'Mailpit no estaba activo.' }
    }
    'Estado' {
        $activo = $false
        if (Test-Path $pidArchivo) { $p = Get-Process -Id ([int](Get-Content $pidArchivo)) -ErrorAction SilentlyContinue; $activo = [bool]($p -and $p.ProcessName -eq 'mailpit') }
        Write-Host "activo: $activo"
        foreach ($pt in $smtpPuerto, $webPuerto) {
            $esc = Get-NetTCPConnection -State Listen -LocalPort $pt -ErrorAction SilentlyContinue
            if ($esc) { Write-Host "puerto ${pt}: escucha en $((($esc | Select-Object -ExpandProperty LocalAddress) | Sort-Object -Unique) -join ', ')" } else { Write-Host "puerto ${pt}: cerrado" }
        }
    }
    'Vaciar' {
        Invoke-RestMethod -Method Delete -Uri "http://127.0.0.1:$webPuerto/api/v1/messages" | Out-Null
        Write-Host 'Mensajes capturados borrados.'
    }
}
