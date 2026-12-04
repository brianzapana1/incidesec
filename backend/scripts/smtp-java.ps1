<#
.SYNOPSIS
  Servidor SMTP Java de IncideSec (definitivo) en Windows: Estado | Iniciar | Detener | Emitir. Las claves INGESTA/POLITICAS/ORDENES viven cifradas con DPAPI (smtp-claves.ps1),
  asi el proceso se puede reanudar sin reemitirlas ni revocarlas.

.DESCRIPTION
  Desde backend\:
    .\scripts\smtp-java.ps1 Estado
    .\scripts\smtp-java.ps1 Iniciar              # usa las claves DPAPI; no arranca un segundo proceso si el puerto ya escucha
    .\scripts\smtp-java.ps1 Detener              # solo el proceso Java del SMTP IncideSec en ese puerto
    .\scripts\smtp-java.ps1 Emitir -Confirmo     # UNA vez: ROTA las claves de la fuente CORREO del escenario (solapamiento 0), las guarda con DPAPI y reinicia el SMTP
  Por defecto apunta al escenario real (backend 18090, cola y buzones en %LOCALAPPDATA%\IncideSec\escenario-real). Otro destino: -BackendUrl, -Dir, -Puerto.
  - Emitir REVOCA de inmediato las claves anteriores de esa fuente (el SMTP en marcha las usa): por eso exige -Confirmo y reinicia el SMTP en el mismo paso. La cola es durable.
  - Nunca imprime claves. No ejecuta migraciones ni instala nada. No toca la cola ni los buzones.
#>
param([Parameter(Position = 0)][ValidateSet('Estado', 'Iniciar', 'Detener', 'Emitir')][string]$Accion = 'Estado', [switch]$Confirmo,
      [int]$Puerto = 2530, [string]$BackendUrl = 'http://127.0.0.1:18090', [string]$Dir = (Join-Path $env:LOCALAPPDATA 'IncideSec\escenario-real'))
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent; $repo = Split-Path $backend -Parent
. (Join-Path $PSScriptRoot 'smtp-claves.ps1'); . (Join-Path $PSScriptRoot 'jar.ps1')
function Escucha { [bool](Get-NetTCPConnection -State Listen -LocalPort $Puerto -ErrorAction SilentlyContinue) }
function Proceso-Smtp { $o = (Get-NetTCPConnection -State Listen -LocalPort $Puerto -ErrorAction SilentlyContinue).OwningProcess | Select-Object -First 1
    if ($o) { $c = Get-CimInstance Win32_Process -Filter "ProcessId=$o"; if ($c.CommandLine -match 'incidesec-smtp') { $c } } }
function Jar-Smtp { Get-ChildItem (Join-Path $repo 'smtp\target') -Filter 'incidesec-smtp-*.jar' -ErrorAction SilentlyContinue | Where-Object { $_.Name -notmatch 'sources|original' } | Select-Object -First 1 }
function Detener { $p = Proceso-Smtp; if ($p) { & taskkill.exe /PID $p.ProcessId /T /F *> $null; Start-Sleep 2; Write-Host "SMTP detenido (pid $($p.ProcessId))" } elseif (Escucha) { throw "El puerto $Puerto lo usa un proceso que NO es el SMTP IncideSec: no se toca." } else { Write-Host 'SMTP ya estaba parado' } }
function Iniciar {
    if (Escucha) { Write-Host "El SMTP ya escucha en ${Puerto}: no se arranca otro."; return }
    $j = Jar-Smtp; if (-not $j) { throw 'Falta smtp\target\incidesec-smtp-*.jar (cd smtp; mvn -B -ntp -DskipTests package).' }
    $k = Leer-ClavesSmtp
    $cola = Join-Path $Dir 'cola'; $buz = Join-Path $Dir 'buzones'; New-Item -ItemType Directory -Force $cola, $buz | Out-Null
    $env:INCIDESEC_SMTP_CLAVE_INGESTA = $k.INGESTA; $env:INCIDESEC_SMTP_CLAVE_POLITICAS = $k.POLITICAS; $env:INCIDESEC_SMTP_CLAVE_ORDENES = $k.ORDENES
    try {
        $p = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$($j.FullName)`"", "--puerto=$Puerto", "--directorio-cola=`"$cola`"", "--buzones=`"$buz`"", "--dns-zona=`"$(Join-Path $repo 'smtp\scripts\zona-laboratorio.txt')`"",
            "--incidesec-url=$BackendUrl/api/ingesta/correo", '--evaluacion-obligatoria=true', '--integracion-intervalo-ms=2000') -RedirectStandardOutput (Join-Path $Dir 'smtp.out.log') -RedirectStandardError (Join-Path $Dir 'smtp.err.log') -WindowStyle Hidden -PassThru
    } finally { foreach ($n in 'INGESTA', 'POLITICAS', 'ORDENES') { Remove-Item "Env:INCIDESEC_SMTP_CLAVE_$n" -ErrorAction SilentlyContinue } }
    foreach ($i in 1..30) { if (Escucha) { break }; Start-Sleep 1; if ($p.HasExited) { throw "El SMTP termino (codigo $($p.ExitCode)); vea $(Join-Path $Dir 'smtp.err.log')" } }
    if (-not (Escucha)) { throw "El SMTP no escucha en ${Puerto}" }
    Write-Host "SMTP vivo en 127.0.0.1:${Puerto} (pid $($p.Id)), $($j.Name), claves DPAPI"
}
switch ($Accion) {
    'Estado' {
        $p = Proceso-Smtp
        Write-Host ("SMTP IncideSec puerto {0}: {1}{2}" -f $Puerto, $(if ($p) { 'ESCUCHA' } elseif (Escucha) { 'ocupado por otro proceso' } else { 'PARADO' }), $(if ($p) { " (pid $($p.ProcessId))" } else { '' }))
        Write-Host ("claves DPAPI: {0}" -f $(if (Existen-ClavesSmtp) { 'guardadas (' + (Ruta-ClavesSmtp) + ')' } else { 'NO guardadas: .\scripts\smtp-java.ps1 Emitir -Confirmo' }))
        Write-Host ("jar: {0}" -f $(if (Jar-Smtp) { (Jar-Smtp).Name } else { 'no construido' }))
    }
    'Detener' { Detener }
    'Iniciar' { Iniciar }
    'Emitir' {
        if (-not $Confirmo) { throw 'Emitir REVOCA las claves actuales de la fuente CORREO y reinicia el SMTP. Repita con -Confirmo si es lo que quiere.' }
        $l = Get-Content (Join-Path $Dir 'credenciales-lab.txt') | Where-Object { $_ -match '^admin-a\s' } | Select-Object -First 1
        $m = [regex]::Match($l, '^(\S+)\s+(\S+)@(\S+)\s+contrasena: (\S+)'); if (-not $m.Success) { throw 'No se encontro admin-a en credenciales-lab.txt.' }
        $correo = "$($m.Groups[2].Value)@$($m.Groups[3].Value)"; $pw = $m.Groups[4].Value
        $h = @{ 'X-Incidesec-Token-Mode' = 'body' }
        $t = (Invoke-RestMethod "$BackendUrl/api/auth/login" -Method Post -Headers $h -ContentType 'application/json' -Body (@{ dominio = $m.Groups[3].Value; correo = $correo; password = $pw } | ConvertTo-Json)).accessToken
        if (-not $t) { throw 'Sin sesion (¿MFA activo en admin-a?).' }
        $a = @{ Authorization = "Bearer $t" }
        $lista = Invoke-RestMethod "$BackendUrl/api/integraciones/fuentes" -Headers $a; $items = if ($lista.contenido) { $lista.contenido } else { $lista }
        $f = @($items) | Where-Object { $_.tipo -eq 'CORREO' -and $_.activa } | Select-Object -First 1; if (-not $f) { throw 'No hay fuente CORREO activa.' }
        $vigentes = Invoke-RestMethod "$BackendUrl/api/integraciones/fuentes/$($f.id)/credenciales" -Headers $a
        $claves = @{}
        foreach ($amb in 'INGESTA', 'POLITICAS', 'ORDENES') {
            $previa = @($vigentes) | Where-Object { $_.ambito -eq $amb -and $_.vigente } | Select-Object -First 1
            # Con una vigente se ROTA (solapamiento 0 = la anterior se revoca de inmediato); sin ninguna se crea.
            if ($previa) { $claves[$amb] = (Invoke-RestMethod "$BackendUrl/api/integraciones/fuentes/$($f.id)/credenciales/$($previa.id)/rotar" -Method Post -Headers $a -ContentType 'application/json' -Body (@{ passwordActual = $pw; solapamientoHoras = 0; expiraEnDias = 30 } | ConvertTo-Json)).claveApi }
            else { $claves[$amb] = (Invoke-RestMethod "$BackendUrl/api/integraciones/fuentes/$($f.id)/credenciales" -Method Post -Headers $a -ContentType 'application/json' -Body (@{ passwordActual = $pw; expiraEnDias = 30; ambito = $amb } | ConvertTo-Json)).claveApi }
        }
        Guardar-ClavesSmtp $claves; $claves = $null; $pw = $null
        try { Invoke-RestMethod "$BackendUrl/api/auth/logout" -Method Post -Headers $a | Out-Null } catch { }
        Write-Host "claves rotadas para la fuente '$($f.nombre)' y guardadas con DPAPI (no se muestran)"
        Detener; Iniciar
    }
}
