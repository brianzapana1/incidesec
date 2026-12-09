<#
.SYNOPSIS
  Verificacion de SOLO LECTURA de todo el entorno: que funciona, que falta y que ejecutar si falla. No inicia, detiene ni modifica nada. Codigo de salida 0 = todo operativo.
#>
$ErrorActionPreference = 'Continue'
. (Join-Path $PSScriptRoot 'Comun.ps1')
$script:Faltas = 0; $script:Avisos = 0
function Linea([string]$Nivel, [string]$Texto, [string]$Remedio = '') {
    switch ($Nivel) {
        'OK' { Write-Host ("[OK]     {0}" -f $Texto) -ForegroundColor Green }
        'AVISO' { $script:Avisos++; Write-Host ("[AVISO]  {0}" -f $Texto) -ForegroundColor Yellow; if ($Remedio) { Write-Host ("         -> {0}" -f $Remedio) -ForegroundColor Yellow } }
        default { $script:Faltas++; Write-Host ("[FALTA]  {0}" -f $Texto) -ForegroundColor Red; if ($Remedio) { Write-Host ("         -> {0}" -f $Remedio) -ForegroundColor Red } }
    }
}
$estado = Leer-Registro (Join-Path $Escenario 'estado.json')

Write-Host '=== WINDOWS: servicios ===' -ForegroundColor Cyan
$pg = Get-Dueno 5432
if ($pg -and $pg.Nombre -eq 'postgres') { Linea 'OK' "PostgreSQL 5432 (PID $($pg.Pid)); base principal: $(if ($estado) { $estado.base } else { 'sin estado.json' })" } else { Linea 'FALTA' 'PostgreSQL 5432 no escucha' 'Servicio postgresql-x64-18 (services.msc o Start-Service como administrador)' }
$d = Get-Dueno 18090
$cod = if ($d) { Get-CodigoHttp 'http://127.0.0.1:18090/api/auth/me' } else { 0 }
if ($cod -eq 401) { Linea 'OK' "Backend 18090 (PID $($d.Pid)) responde 401 de IncideSec" } else { Linea 'FALTA' "Backend 18090 (HTTP $cod)" '01-INICIAR-TODO.bat (si no arranca: %LOCALAPPDATA%\IncideSec\escenario-real\backend.err.log)' }
if ($estado -and $estado.jarBackend) {
    $cf = "$($estado.jarBackend).commit.txt"
    $desp = if (Test-Path $cf) { ((Get-Content $cf | Select-Object -First 1) -replace '^commit=', '').Substring(0, 7) } else { '?' }
    $head = (& git -C $Raiz rev-parse --short=7 HEAD 2>$null)
    if ($desp -eq $head) { Linea 'OK' "Revision del backend: $desp = HEAD" } else { Linea 'AVISO' "Revision del backend desplegado: $desp; HEAD del repositorio: $head" '04-ACTUALIZAR-SISTEMA.bat (es aparte del arranque diario)' }
    if ($d -and $estado.pids.backend -and $d.Pid -ne $estado.pids.backend) {
        $pp = (Get-CimInstance Win32_Process -Filter "ProcessId=$($d.Pid)" -ErrorAction SilentlyContinue).ParentProcessId
        if ($pp -ne $estado.pids.backend) { Linea 'AVISO' "El 18090 (PID $($d.Pid)) no coincide con el PID registrado ($($estado.pids.backend)); puede ser una instancia lanzada desde otra consola" 'Cierre la instancia ajena o ejecute 04-ACTUALIZAR-SISTEMA.bat' }
    }
}
$r5 = Get-CodigoHttp 'http://localhost:5173/'
if ($r5 -eq 200) { Linea 'OK' 'Frontend 5173 (HTTP 200)' } else { Linea 'FALTA' "Frontend 5173 (HTTP $r5)" '01-INICIAR-TODO.bat' }
$ia = $null
try {
    $h = @{ 'X-Incidesec-Ia-Token' = (Get-Content (Join-Path $Escenario 'ia-token.txt') -Raw).Trim() }
    $e = Invoke-RestMethod 'http://127.0.0.1:18091/v1/estado' -Headers $h -TimeoutSec 8
    $m = $e.clasificador_correo.modelos | Select-Object -First 1
    $sh = if ($m.sha256_modelo) { $m.sha256_modelo.Substring(0, 12) } else { '?' }
    $som = if ($e.clasificador_correo.sombra -and $e.clasificador_correo.sombra.disponible) { 'sombra activa' } else { 'SIN sombra' }
    Linea 'OK' "FastAPI 18091: modelo $($m.version_modelo) sha256 $sh estado $($m.estado) ($som)"
    $pil = Leer-Registro (Join-Path $Escenario 'ia-piloto.json'); $esp = $null
    if ($pil -and $pil.activo) { $mf = Leer-Registro (Join-Path $pil.activo 'manifiesto_modelo.json'); if ($mf) { $esp = $mf.version_modelo } }
    if ($esp -and $m.version_modelo -ne $esp) { Linea 'AVISO' "El modelo cargado ($($m.version_modelo)) no coincide con el de ia-piloto.json ($esp)" 'Reanude el escenario: 01-INICIAR-TODO.bat (FastAPI lee el modelo al arrancar)' }
} catch { Linea 'FALTA' 'FastAPI 18091 no responde' '01-INICIAR-TODO.bat' }
try {
    $tags = Invoke-RestMethod 'http://127.0.0.1:11434/api/tags' -TimeoutSec 6
    if (@($tags.models | Where-Object { $_.name -like 'qwen2.5:7b-instruct*' }).Count -gt 0) { Linea 'OK' 'Ollama 11434 con qwen2.5:7b-instruct instalado' } else { Linea 'FALTA' 'Ollama responde pero falta el modelo qwen2.5:7b-instruct' 'No se descarga nada automaticamente: ollama list' }
} catch { Linea 'FALTA' 'Ollama 11434 no responde' 'Inicie Ollama (aplicacion de bandeja) y repita' }

Write-Host "`n=== WINDOWS: perimetro (Cloudflare) ===" -ForegroundColor Cyan
$cd = Get-Dueno 8088
if ($cd -and $cd.Nombre -eq 'caddy') { Linea 'OK' "Caddy 127.0.0.1:8088 (PID $($cd.Pid))" } else { Linea 'FALTA' 'Caddy 8088 no escucha' '01-INICIAR-TODO.bat (o scripts\Perimetro.ps1 Iniciar)' }
if (@(Get-Process -Name caddy -ErrorAction SilentlyContinue).Count -gt 1) { Linea 'AVISO' 'Hay mas de un proceso caddy' 'Deje solo el que escucha en 8088' }
$sv = Get-Service -Name Cloudflared -ErrorAction SilentlyContinue
if (($sv -and $sv.Status -eq 'Running') -or (Get-Process -Name cloudflared -ErrorAction SilentlyContinue)) { Linea 'OK' 'Cloudflare Tunnel en ejecucion' } else { Linea 'FALTA' 'Cloudflare Tunnel parado' 'Start-Service Cloudflared (consola de administrador)' }

Write-Host "`n=== SSH: dos sesiones definitivas (Victus y Azure) ===" -ForegroundColor Cyan
$victus = @(9200, 55000, 2530, 1143) | ForEach-Object { Get-Dueno $_ }
if (@($victus | Where-Object { $_ }).Count -eq 4 -and (@($victus | Select-Object -ExpandProperty Pid -Unique).Count -eq 1)) { Linea 'OK' "Victus: una sesion ssh (PID $($victus[0].Pid)) con 9200, 55000, 2530 y 1143" }
else { Linea 'FALTA' 'Victus: faltan reenvios o estan repartidos en varias sesiones (9200, 55000, 2530, 1143)' '02-INICIAR-TUNELES.bat' }
foreach ($x in @(@{ p = 2530; n = 'SMTP Java de Victus'; e = '^220' }, @{ p = 1143; n = 'Dovecot de Victus'; e = '^\* OK' }, @{ p = 2531; n = 'SMTP Java de Mayecy (Azure)'; e = '^220' }, @{ p = 1144; n = 'Dovecot de Mayecy (Azure)'; e = '^\* OK' })) {
    $s = if (Get-Dueno $x.p) { Get-Saludo $x.p } else { $null }
    if ($s -match $x.e) { Linea 'OK' ("{0} por 127.0.0.1:{1}: {2}" -f $x.n, $x.p, $s.Substring(0, [Math]::Min(55, $s.Length))) }
    else { Linea 'FALTA' ("{0} (127.0.0.1:{1}) no respondio su saludo" -f $x.n, $x.p) $(if ($x.p -ge 2531 -or $x.p -eq 1144) { '02-INICIAR-TUNELES.bat; si el tunel esta y no responde, el servicio de la VM esta parado (ssh a la VM: systemctl status incidesec-smtp-mayecy incidesec-dovecot-mayecy)' } else { '02-INICIAR-TUNELES.bat; si el tunel esta y no responde: ssh a Victus y scripts de control-ubuntu' }) }
}
$az = Get-Dueno 2531; $ai = Get-Dueno 1144
if ($az -and $ai -and $az.Pid -ne $ai.Pid) { Linea 'AVISO' "Azure: 2531 y 1144 estan en sesiones distintas (PID $($az.Pid) y $($ai.Pid))" 'Debe haber UNA sesion: cierre la sobrante' }
$ssh = @(Get-Process -Name ssh -ErrorAction SilentlyContinue)
Write-Host ("         ssh.exe en ejecucion: {0} (PID {1}). Los que no escuchan 9200/55000/2530/1143/2531/1144 son sesiones de consola u otros reenvios; el inverso Azure 18081 fue diagnostico: scripts\Azure-Tunel.ps1 Diagnostico" -f $ssh.Count, (($ssh | Select-Object -ExpandProperty Id) -join ','))

Write-Host "`n=== Rutas privadas de OTP e invitaciones ===" -ForegroundColor Cyan
$rm = Leer-Registro (Join-Path $Escenario 'ruta-mayecy.json')
$lab = Leer-Registro (Join-Path $Escenario 'escenario.json')
if ($rm -and $rm.dominio -eq 'mayecy.com' -and [int]$rm.puerto -eq 2531) {
    $dl = if ($lab) { @($lab.dominioA, $lab.dominioB) | Where-Object { $_ -and $_ -match '\.test$' } } else { @() }
    Linea 'OK' ("Configuracion persistida: {0}=127.0.0.1:2531 (Laboratorio A: {1} por 2530 desde escenario.json)" -f $rm.dominio, $(if ($dl) { $dl -join ',' } else { 'sin dominio .test' }))
    Write-Host ('         Rutas que escenario-entorno.ps1 entrega al backend al iniciar: dominios de Victus ({0}) por 127.0.0.1:2530 + INCIDESEC_MFA_ENTREGA_PRIVADA_RUTAS=mayecy.com=127.0.0.1:2531. Un backend ya en marcha las toma al reiniciarse con 04-ACTUALIZAR-SISTEMA.bat.' -f $(if ($dl) { $dl -join ',' } else { 'ninguno' }))
} else { Linea 'FALTA' 'No existe escenario-real\ruta-mayecy.json valido (dominio mayecy.com, puerto 2531)' 'Cree {"dominio":"mayecy.com","puerto":2531} en %LOCALAPPDATA%\IncideSec\escenario-real y ejecute 04-ACTUALIZAR-SISTEMA.bat' }

Write-Host "`n=== Wazuh (Manager e Indexer de Victus, a traves del tunel; script existente) ===" -ForegroundColor Cyan
$env:INCIDESEC_TUNEL_CORREO = '1'
$w = & powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $Raiz 'backend\scripts\tuneles.ps1') Estado 2>&1 | Out-String
$w -split "`r?`n" | Where-Object { $_ -match 'Wazuh (Indexer|API)' } | ForEach-Object { Write-Host ('         ' + $_.Trim()) }
if ($w -match 'Wazuh Indexer.*SANO' -and $w -match 'Wazuh API.*SANO') { Linea 'OK' 'Wazuh Indexer y API sanos (TLS verificado contra la huella fijada)' } else { Linea 'FALTA' 'Wazuh Indexer/API no estan sanos por el tunel' '02-INICIAR-TUNELES.bat; en Victus: wazuh-manager y wazuh-indexer activos' }

Write-Host ''
if ($script:Faltas -eq 0) { Write-Host ("ENTORNO OPERATIVO ({0} aviso(s))." -f $script:Avisos) -ForegroundColor Green; exit 0 }
Write-Host ("FALTAN {0} componente(s), {1} aviso(s). Siga la accion indicada bajo cada [FALTA]." -f $script:Faltas, $script:Avisos) -ForegroundColor Red; exit 1
