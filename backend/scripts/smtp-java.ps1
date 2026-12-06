<#
.SYNOPSIS
  Servidor SMTP Java de IncideSec (definitivo) en Windows: Estado | Iniciar | Detener | Emitir | Tunel | PararTunel | VerificarClaves | EnviarClaves. Las claves INGESTA/POLITICAS/ORDENES viven cifradas con DPAPI (smtp-claves.ps1),
  asi el proceso se puede reanudar sin reemitirlas ni revocarlas.

.DESCRIPTION
  Desde backend\:
    .\scripts\smtp-java.ps1 Estado
    .\scripts\smtp-java.ps1 Iniciar              # usa las claves DPAPI; no arranca un segundo proceso si el puerto ya escucha
    .\scripts\smtp-java.ps1 Detener              # solo el proceso Java del SMTP IncideSec en ese puerto
    .\scripts\smtp-java.ps1 Emitir -Confirmo     # UNA vez: ROTA las claves de la fuente CORREO del escenario (solapamiento 0), las guarda con DPAPI y reinicia el SMTP
  MODALIDAD DISTRIBUIDA (SMTP en Ubuntu, backend en Windows). NO arranque el SMTP de Windows a la vez: competiria por las mismas ordenes y claves.
    .\scripts\smtp-java.ps1 Tunel              # tunel SSH INVERSO: Ubuntu 127.0.0.1:18080 -> este Windows 127.0.0.1:18090 (backend del escenario). Ventana visible: ahi se teclea la clave de ssh
    .\scripts\smtp-java.ps1 PararTunel
    .\scripts\smtp-java.ps1 VerificarClaves    # comprueba que las claves DPAPI son las ACTIVAS del backend (HTTP 200 en POLITICAS y ORDENES; muestra solo los 6 primeros caracteres del identificador PUBLICO)
    .\scripts\smtp-java.ps1 EnviarClaves -Confirmo   # SOLO si Ubuntu no tiene las claves de esta fuente: respalda las de Ubuntu y pasa las 3 claves DPAPI al Ubuntu POR STDIN de ssh hacia credenciales-smtp.sh (no se imprimen ni quedan en argumentos ni en disco de Windows)
  Destino: -UbuntuHost y -UbuntuUsuario (o INCIDESEC_UBUNTU_HOST / INCIDESEC_UBUNTU_USUARIO); -RepoUbuntu (o INCIDESEC_UBUNTU_REPO) = ruta del clon en Ubuntu. Sin valores por defecto: dependen de cada red.
  Por defecto apunta al escenario real (backend 18090, cola y buzones en %LOCALAPPDATA%\IncideSec\escenario-real). Otro destino: -BackendUrl, -Dir, -Puerto.
  - Emitir REVOCA de inmediato las claves anteriores de esa fuente (el SMTP en marcha las usa): por eso exige -Confirmo y reinicia el SMTP en el mismo paso. La cola es durable.
  - Nunca imprime claves. No ejecuta migraciones ni instala nada. No toca la cola ni los buzones.
#>
param([Parameter(Position = 0)][ValidateSet('Estado', 'Iniciar', 'Detener', 'Emitir', 'Tunel', 'EstadoTunel', 'PararTunel', 'VerificarClaves', 'EnviarClaves')][string]$Accion = 'Estado', [switch]$Confirmo,
      [string]$UbuntuHost = $env:INCIDESEC_UBUNTU_HOST, [string]$UbuntuUsuario = $env:INCIDESEC_UBUNTU_USUARIO, [string]$RepoUbuntu = $(if ($env:INCIDESEC_UBUNTU_REPO) { $env:INCIDESEC_UBUNTU_REPO } else { '~/proyectos/incidesec' }),
      [int]$Puerto = 2530, [string]$BackendUrl = 'http://127.0.0.1:18090', [string]$Dir = (Join-Path $env:LOCALAPPDATA 'IncideSec\escenario-real'))
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent; $repo = Split-Path $backend -Parent
. (Join-Path $PSScriptRoot 'smtp-claves.ps1'); . (Join-Path $PSScriptRoot 'jar.ps1')
function Tunel-Existente { # cualquier ssh (aunque no lo haya abierto este script) con el reenvio inverso 18080->18090
    Get-CimInstance Win32_Process -Filter "Name='ssh.exe'" -ErrorAction SilentlyContinue | Where-Object { $_.CommandLine -match '-R\s+\S*18080:\S*:18090' } | Select-Object -First 1 }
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
# Fecha de vencimiento REAL de una clave (UTC, AAAA-MM-DD) segun la base del escenario; '' si no se puede saber (Ubuntu entonces la marca "vigencia no registrada", nunca una fecha vieja).
function Vencimiento-Clave([string]$clave) {
    try {
        $e = Get-Content (Join-Path $Dir 'estado.json') -Raw | ConvertFrom-Json
        if ($e.base -cnotmatch '^incidesec_recon_[a-z0-9]{8}$') { return '' }
        $id = ($clave -split '\.')[0] -replace '^isc_', ''
        if ($id -notmatch '^[A-Za-z0-9]{16,32}$') { return '' }
        $bin = if (Test-Path 'D:\Program Files\bin\psql.exe') { 'D:\Program Files\bin' } else { Split-Path (Get-Command psql).Source }
        $env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
        $v = (& "$bin\psql.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $e.base -X -A -t -c "SELECT to_char(expira_at AT TIME ZONE 'UTC', 'YYYY-MM-DD') FROM credenciales_fuente WHERE identificador_publico = '$id' LIMIT 1" | Select-Object -First 1)
        if ($v -match '^\d{4}-\d{2}-\d{2}$') { return $v } else { return '' }
    } catch { return '' }
}
switch ($Accion) {
    'Estado' {
        $p = Proceso-Smtp
        Write-Host ("SMTP IncideSec puerto {0}: {1}{2}" -f $Puerto, $(if ($p) { 'ESCUCHA' } elseif (Escucha) { 'ocupado por otro proceso' } else { 'PARADO' }), $(if ($p) { " (pid $($p.ProcessId))" } else { '' }))
        Write-Host ("claves DPAPI: {0}" -f $(if (Existen-ClavesSmtp) { 'guardadas (' + (Ruta-ClavesSmtp) + ')' } else { 'NO guardadas: .\scripts\smtp-java.ps1 Emitir -Confirmo' }))
        Write-Host ("jar: {0}" -f $(if (Jar-Smtp) { (Jar-Smtp).Name } else { 'no construido' }))
    }
    'EstadoTunel' { $t = Tunel-Existente; if ($t) { "tunel inverso 18080->18090 ABIERTO (ssh pid $($t.ProcessId))" } else { 'tunel inverso 18080->18090: NO abierto (smtp-java.ps1 Tunel)' } }
    'Tunel' {
        $ya = Tunel-Existente; if ($ya) { Write-Host "Ya hay un tunel inverso 18080->18090 abierto (ssh pid $($ya.ProcessId)): no se abre otro."; return }
        if (-not $UbuntuHost -or -not $UbuntuUsuario) { throw 'Indique -UbuntuHost y -UbuntuUsuario (o INCIDESEC_UBUNTU_HOST / INCIDESEC_UBUNTU_USUARIO).' }
        $pf = Join-Path $Dir 'tunel-smtp.pid'
        if ((Test-Path $pf) -and (Get-Process -Id ([int](Get-Content $pf)) -ErrorAction SilentlyContinue)) { Write-Host 'El tunel ya esta abierto.'; return }
        if (-not (Get-NetTCPConnection -State Listen -LocalPort 18090 -ErrorAction SilentlyContinue)) { Write-Host 'AVISO: el backend del escenario (18090) no escucha todavia; el tunel se abre igual.' }
        # -R 127.0.0.1:18080:127.0.0.1:18090 -> en Ubuntu solo el propio Ubuntu (loopback) alcanza el backend. ExitOnForwardFailure: si 18080 ya esta ocupado en Ubuntu, falla en vez de callar.
        $p = Start-Process ssh.exe -ArgumentList @('-N', '-o', 'ExitOnForwardFailure=yes', '-o', 'ServerAliveInterval=30', '-R', '127.0.0.1:18080:127.0.0.1:18090', "$UbuntuUsuario@$UbuntuHost") -PassThru
        New-Item -ItemType Directory -Force $Dir | Out-Null; $p.Id | Set-Content $pf
        Write-Host "Tunel inverso abierto (pid $($p.Id)) en la ventana de ssh; si pide contrasena, escribala alli. En Ubuntu compruebe:  curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:18080/api/auth/me   (esperado 401)"
    }
    'PararTunel' {
        $pf = Join-Path $Dir 'tunel-smtp.pid'
        if (Test-Path $pf) { $i = [int](Get-Content $pf); $q = Get-Process -Id $i -ErrorAction SilentlyContinue; if ($q -and $q.ProcessName -eq 'ssh') { Stop-Process -Id $i; Write-Host "Tunel cerrado (pid $i)" } else { Write-Host 'El proceso del tunel ya no existe.' }; Remove-Item $pf } else { Write-Host 'No hay tunel registrado.' }
    }
    'VerificarClaves' {
        $k = Leer-ClavesSmtp
        foreach ($a in 'INGESTA', 'POLITICAS', 'ORDENES') { "{0,-10} identificador publico {1}...  forma {2}" -f $a, $k[$a].Substring(4, 6), $(if ($k[$a] -cmatch '^isc_[A-Za-z0-9]{16,32}\.[A-Za-z0-9_-]{43}$') { 'correcta' } else { 'INESPERADA' }) }
        foreach ($par in @(@('POLITICAS', '/politicas'), @('ORDENES', '/ordenes'))) {
            $codigo = try { (Invoke-WebRequest "$BackendUrl/api/ingesta/correo$($par[1])" -Headers @{ 'X-Incidesec-Api-Key' = $k[$par[0]] } -UseBasicParsing -TimeoutSec 15).StatusCode } catch { if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 'sin conexion' } }
            "{0,-10} GET {1} en {2} -> HTTP {3}{4}" -f $par[0], $par[1], $BackendUrl, $codigo, $(if ($codigo -eq 200) { '  (vigente: es la clave ACTIVA de la fuente CORREO de este backend)' } else { '  (401 = revocada/otra fuente; sin conexion = backend apagado)' })
        }
        'INGESTA no tiene GET seguro: su identificador publico debe coincidir con la credencial ACTIVA de la fuente (consulta de solo lectura a credenciales_fuente) y se prueba con el primer correo.'
        $k = $null
    }
    'EnviarClaves' {
        if (-not $Confirmo) { throw 'EnviarClaves copia las 3 claves de la fuente CORREO al Ubuntu (~/.config/incidesec/smtp, 600) y SUSTITUYE las que haya alli (la anterior queda como .prev). Repita con -Confirmo.' }
        if (-not $UbuntuHost -or -not $UbuntuUsuario) { throw 'Indique -UbuntuHost y -UbuntuUsuario.' }
        $k = Leer-ClavesSmtp
        # credenciales-smtp.sh configurar pregunta, por cada ambito, la clave (sin eco) y la fecha de vencimiento (vacia = no registrar). Todo viaja cifrado por el stdin de ssh.
        . (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') | Out-Null   # credenciales de la base (solo para leer el vencimiento real)
        $entrada = ($k.INGESTA, (Vencimiento-Clave $k.INGESTA), $k.POLITICAS, (Vencimiento-Clave $k.POLITICAS), $k.ORDENES, (Vencimiento-Clave $k.ORDENES)) -join "`n"
        # Un solo ssh: (1) respaldo con fecha del directorio de claves de Ubuntu (cp -a conserva 700/600; no sobrescribe respaldos anteriores) y SOLO si sale bien (2) configurar.
        # Cada clave se sustituye de forma atomica (mv) conservando la anterior como .prev; si falla a medias, el respaldo completo permite volver: cp -a ~/.config/incidesec/smtp-respaldo-<fecha>/. ~/.config/incidesec/smtp/
        $remoto = 'd="$HOME/.config/incidesec"; if [ -d "$d/smtp" ]; then r="$d/smtp-respaldo-$(date +%Y%m%d-%H%M%S)"; cp -a "$d/smtp" "$r" && echo "respaldo de las claves anteriores de Ubuntu: $r" || { echo "NO se pudo respaldar: no se sustituye nada" >&2; exit 1; }; fi; bash REPO/smtp/scripts/lab/credenciales-smtp.sh configurar'.Replace('REPO', $RepoUbuntu)
        $entrada | & ssh.exe "$UbuntuUsuario@$UbuntuHost" $remoto
        $k = $null; $entrada = $null
        Write-Host 'Compruebe en Ubuntu:  bash smtp/scripts/lab/credenciales-smtp.sh estado   y, con el tunel abierto,   bash smtp/scripts/lab/credenciales-smtp.sh probar   (200 en POLITICAS y ORDENES = claves de ESTA fuente)'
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
