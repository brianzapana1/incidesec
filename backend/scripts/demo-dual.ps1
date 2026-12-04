<#
.SYNOPSIS
  Demostracion simultanea de DOS entornos con el MISMO backend (dos instancias con configuracion distinta), reutilizando los scripts y secretos DPAPI existentes.

.DESCRIPTION
  Desde backend\ (PowerShell de Windows):   .\scripts\demo-dual.ps1 Estado | Iniciar | Detener
    MAYECY (publico):    backend 8080 (perfil staging, base incidesec_staging, iniciar-demo.ps1) -> Caddy 8088 -> Cloudflare (app.mayecy.com y gateway-api.mayecy.com)
    LABORATORIO A:       backend 8081 (perfil test, base Incidesec_test, iniciar.ps1 lab -Puerto 8081) + React http://127.0.0.1:5174 (pnpm exec vite)
    COMPARTIDOS:         FastAPI 8090 (token en DPAPI demo\ia-token.key; ambos backends lo usan) y Ollama 11434.
    NO TOCA:             escenario desechable 5173/18090/18091/2530 (V12), Caddy ni cloudflared (solo informa), ni ninguna base.
  - Caddy y cloudflared solo apuntan al 8080 (Mayecy); el 8081 no esta expuesto: app.mayecy.com no puede llegar a Incidesec_test.
  - Sesiones: la cookie no distingue puertos; por eso Laboratorio A se abre en http://127.0.0.1:5174 (nombre distinto de localhost:5173 del escenario) y Mayecy en https://app.mayecy.com.
  - Cada instancia admite SOLO su origen exacto (CORS), cookie Secure, CSRF y MFA activos. No hay comodines.
  - Iniciar es idempotente: no arranca lo que ya escucha. Detener solo para 8080, 8081, 5174 y 8090 (por puerto), nunca el resto.
#>
param([Parameter(Position = 0)][ValidateSet('Estado', 'Iniciar', 'Detener')][string]$Accion = 'Estado')
$ErrorActionPreference = 'Continue'
$backend = Split-Path $PSScriptRoot -Parent
$repo = Split-Path $backend -Parent
$app = Join-Path $env:LOCALAPPDATA 'IncideSec'; $log = Join-Path $app 'ejecucion'; $demo = Join-Path $app 'demo'
function Escucha([int]$p) { [bool](Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue) }
function Parar([int]$p) { $o = (Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue).OwningProcess | Select-Object -Unique; foreach ($x in $o) { & taskkill.exe /PID $x /T /F *> $null } }
function Http([string]$u) { try { [int](Invoke-WebRequest $u -UseBasicParsing -TimeoutSec 6).StatusCode } catch { try { [int]$_.Exception.Response.StatusCode } catch { 0 } } }
function Esperar([int]$p, [int]$seg = 120) { $t = 0; while (-not (Escucha $p) -and $t -lt $seg) { Start-Sleep 3; $t += 3 }; Escucha $p }
function Token { $s = (Get-Content (Join-Path $demo 'ia-token.key') -Raw).Trim() | ConvertTo-SecureString; [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)) }
function Segundo-Plano($args_, $out, $dir) { Start-Process powershell -WindowStyle Hidden -PassThru -ArgumentList (@('-NoProfile', '-ExecutionPolicy', 'Bypass') + @($args_ | ForEach-Object { if ($_ -match '\s') { '"' + $_ + '"' } else { $_ } })) -WorkingDirectory $dir -RedirectStandardOutput (Join-Path $log "$out.out.log") -RedirectStandardError (Join-Path $log "$out.err.log") }

if ($Accion -eq 'Estado') {
    $f = @(
        @('Ollama (Nexo)', 11434, 'http://127.0.0.1:11434/api/tags'), @('FastAPI IA', 8090, ''),
        @('MAYECY backend (staging)', 8080, 'http://127.0.0.1:8080/api/auth/me'), @('Caddy (origen del tunel)', 8088, 'http://127.0.0.1:8088/api/auth/me'),
        @('LAB A backend (Incidesec_test)', 8081, 'http://127.0.0.1:8081/api/auth/me'), @('LAB A React (127.0.0.1:5174)', 5174, 'http://127.0.0.1:5174/'),
        @('Escenario desechable React', 5173, ''), @('Escenario desechable backend', 18090, 'http://127.0.0.1:18090/api/auth/me'))
    foreach ($x in $f) { $c = if ($x[2]) { Http $x[2] } else { '-' }; '{0,-34} puerto {1,-6} {2,-10} HTTP {3}' -f $x[0], $x[1], $(if (Escucha $x[1]) { 'ESCUCHA' } else { 'PARADO' }), $c }
    'cloudflared (servicio): ' + $(try { (Get-Service Cloudflared -ErrorAction Stop).Status } catch { 'no instalado' })
    'tailscale: ' + ((& 'C:\Program Files\Tailscale\tailscale.exe' status 2>&1 | Select-Object -First 1) -join ' ')
    foreach ($p in 9443, 9444) { "wazuh azure 100.90.235.64:$p " + $(if (Test-NetConnection 100.90.235.64 -Port $p -InformationLevel Quiet -WarningAction SilentlyContinue) { 'responde' } else { 'NO responde' }) }
    return
}
if ($Accion -eq 'Detener') { foreach ($p in 5174, 8081, 8080, 8090) { Parar $p; "detenido puerto $p" }; return }

# ---- Iniciar ----
if (-not (Escucha 11434)) { Write-Host 'Ollama: iniciando'; Start-Process ollama -ArgumentList 'serve' -WindowStyle Hidden; [void](Esperar 11434 30) }
if (-not (Escucha 8090)) {
    Write-Host 'FastAPI: iniciando (modelo de correo multiclase BORRADOR)'
    if (-not (Test-Path (Join-Path $demo 'ia-token.key'))) { $t = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N'); ConvertTo-SecureString $t -AsPlainText -Force | ConvertFrom-SecureString | Set-Content (Join-Path $demo 'ia-token.key') }
    $e = Join-Path $app 'datos-ia\experimentos'
    $env:INCIDESEC_IA_TOKEN = Token; $env:INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR = "$e\propio_humano_v1\dataset_asistido_v1\corrida_1\modelo"; $env:INCIDESEC_IA_CORREO_MODO = 'multiclase'
    # Clasificador de incidentes (laboratorio): candidato VCDB v3 en BORRADOR (ingles, 5 categorias; NO validado y NO entrenado con alertas Wazuh). Sin el artefacto, la API sigue diciendo SIN_MODELO.
    $modInc = Join-Path $env:LOCALAPPDATA 'IncideSec\datos-ia\experimentos\vcdb-v3-candidato\corrida_1\modelo'
    if (Test-Path $modInc) { $env:INCIDESEC_IA_MODELO_DIR = $modInc }
    [void](Start-Process (Join-Path $app 'venv-ia\Scripts\python.exe') -ArgumentList '-m', 'uvicorn', 'servicio.app:app', '--host', '127.0.0.1', '--port', '8090' -WorkingDirectory (Join-Path $repo 'ia') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $log 'fastapi-demo.out.log') -RedirectStandardError (Join-Path $log 'fastapi-demo.err.log'))
    Remove-Item Env:INCIDESEC_IA_TOKEN, Env:INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR, Env:INCIDESEC_IA_CORREO_MODO, Env:INCIDESEC_IA_MODELO_DIR -ErrorAction SilentlyContinue; [void](Esperar 8090 40)
}
if (-not (Escucha 8080)) { Write-Host 'MAYECY: iniciando backend staging en 8080'; [void](Segundo-Plano @('-File', (Join-Path $repo 'deploy\demo-windows\iniciar-demo.ps1'), '-Dominio', 'app.mayecy.com') 'demo-lanzador' $repo) }
if (-not (Escucha 8081)) {
    Write-Host 'LAB A: iniciando backend Incidesec_test en 8081'
    $v = @{ INCIDESEC_IA_TOKEN = (Token); INCIDESEC_IA_HABILITADA = 'true'; INCIDESEC_IA_URL = 'http://127.0.0.1:8090'; INCIDESEC_CORREO_EVALUACION_HABILITADA = 'true'; INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO = 'true'
            INCIDESEC_IA_PERMITIR_NO_VALIDADO = 'true'; INCIDESEC_PLANIFICADOR_HABILITADO = 'true'; INCIDESEC_CORS_ORIGINS = 'http://127.0.0.1:5174'; INCIDESEC_SESION_COOKIE_SECURE = 'true'; INCIDESEC_SESION_MODO_LOCAL = 'false' }
    foreach ($k in $v.Keys) { Set-Item "Env:$k" $v[$k] }
    [void](Segundo-Plano @('-File', (Join-Path $PSScriptRoot 'iniciar.ps1'), 'lab', '-Puerto', '8081') 'test-lanzador' $backend)
    foreach ($k in $v.Keys) { Remove-Item "Env:$k" -ErrorAction SilentlyContinue }
}
if (-not (Escucha 5174)) {
    Write-Host 'LAB A: iniciando React (pnpm exec vite) en http://127.0.0.1:5174 -> backend 8081'
    $env:VITE_API_PROXY = 'http://localhost:8081'
    $pnpm = (Get-Command pnpm.cmd -ErrorAction SilentlyContinue).Source; if (-not $pnpm) { $pnpm = (Get-Command pnpm).Source }
    [void](Start-Process $pnpm -ArgumentList 'exec', 'vite', '--host', '127.0.0.1', '--port', '5174' -WorkingDirectory (Join-Path $repo 'frontend') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $log 'react-test.out.log') -RedirectStandardError (Join-Path $log 'react-test.err.log'))
    Remove-Item Env:VITE_API_PROXY
}
foreach ($p in 8080, 8081, 5174) { "puerto ${p}: " + $(if (Esperar $p 150) { 'ESCUCHA' } else { 'NO arranco (revise %LOCALAPPDATA%\IncideSec\ejecucion\*.log)' }) }
if (-not (Escucha 8088)) { Write-Host 'Caddy (8088) PARADO: .\deploy\demo-windows\iniciar-demo.ps1 lo arranca; o: $env:INCIDESEC_FRONTEND_DIST="$PWD\frontend\dist"; caddy run --config deploy\demo-windows\Caddyfile' -ForegroundColor Yellow }
Write-Host 'Listo. Estado:  .\scripts\demo-dual.ps1 Estado'

