<#
.SYNOPSIS
  Actualiza el backend del ESCENARIO REAL en marcha (escenario-real.ps1) con el codigo actual de main, conservando base, cuentas, politicas, mensajes, ordenes, Maildir y
  los demas procesos (React, FastAPI, SMTP). Solo reinicia el Spring Boot del 18090.

.DESCRIPTION
  Desde backend\:   .\scripts\escenario-actualizar.ps1 [-ConV12] [-SinRespaldo]
  1. Comprueba que la base del escenario es desechable (incidesec_recon_xxxxxxxx) y que el backend del 18090 es el del escenario.
  2. Respaldo pg_dump -Fc fuera de OneDrive (%LOCALAPPDATA%\IncideSec\respaldos), verificado con pg_restore --list (salvo -SinRespaldo).
  3. -ConV12: aplica sql\propuestas\V12__perfiles_riesgo.sql en UNA transaccion si la tabla perfiles_riesgo no existe (solo en esa base desechable).
  4. Construye el JAR (build-aislado), lo copia a ejecucion\, para SOLO el backend del 18090 y lo relanza con el mismo entorno del escenario, mas la clave de cifrado por
     ARCHIVO (escenario-real\clave-cifrado.txt, creada una vez, ACL solo de su usuario; nunca se imprime).
  No toca Incidesec_test ni incidesec_dev, no mata procesos ajenos, no ejecuta migraciones salvo -ConV12. Retroceso: relanzar el JAR anterior (carpeta ejecucion\).
#>
param([switch]$ConV12, [switch]$SinRespaldo)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
. (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') | Out-Null
. (Join-Path $PSScriptRoot 'jar.ps1')
$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:LOCALAPPDATA 'IncideSec\escenario-real'
$st = Get-Content (Join-Path $dir 'estado.json') -Raw | ConvertFrom-Json
$db = $st.base
if ($db -cnotmatch '^incidesec_recon_[a-z0-9]{8}$') { throw "La base '$db' no es una base desechable: no se actualiza." }
$bin = if (Test-Path 'D:\Program Files\bin\psql.exe') { 'D:\Program Files\bin' } else { Split-Path (Get-Command psql).Source }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
function Q([string]$q) { & "$bin\psql.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -A -t -c $q }

$dueno = (Get-NetTCPConnection -State Listen -LocalPort 18090 -ErrorAction Stop).OwningProcess
$proc = Get-CimInstance Win32_Process -Filter "ProcessId=$dueno"
if ($proc.CommandLine -notmatch 'server\.port=18090' -or $proc.CommandLine -notmatch 'ejecucion') { throw "El 18090 no es el backend del escenario: $($proc.CommandLine)" }

if (-not $SinRespaldo) {
    $carpeta = Join-Path $env:LOCALAPPDATA 'IncideSec\respaldos'; New-Item -ItemType Directory -Force $carpeta | Out-Null
    $f = Join-Path $carpeta "$db-$(Get-Date -Format yyyyMMdd-HHmmss).dump"
    & "$bin\pg_dump.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -Fc -f $f
    if ($LASTEXITCODE -ne 0 -or (Get-Item $f).Length -eq 0) { throw 'pg_dump fallo' }
    if ((& "$bin\pg_restore.exe" --list $f | Measure-Object -Line).Lines -lt 50) { throw 'el respaldo no se puede leer' }
    Write-Host "respaldo verificado: $f ($((Get-Item $f).Length) bytes)"
}
if ($ConV12 -and (Q "SELECT to_regclass('public.perfiles_riesgo') IS NULL") -eq 't') {
    & "$bin\psql.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -1 -v ON_ERROR_STOP=1 -q -f (Join-Path $backend 'sql\propuestas\V12__perfiles_riesgo.sql') *> $null
    if ($LASTEXITCODE -ne 0) { throw 'V12 fallo (transaccion revertida)' }
    Write-Host 'V12 aplicada en la base desechable del escenario'
}

$build = Join-Path $env:LOCALAPPDATA 'IncideSec\build-aislado'; New-Item -ItemType Directory -Force $build | Out-Null
Push-Location $backend; try { & mvn -B -ntp -q -DskipTests package "-Dincidesec.build.dir=$build"; if ($LASTEXITCODE -ne 0) { throw 'mvn package fallo' } } finally { Pop-Location }
$jarBuild = Join-Path $build 'backend-0.0.1-SNAPSHOT.jar'
$motivo = Test-JarEjecutable $jarBuild; if ($motivo) { throw "JAR no ejecutable: $motivo" }
$jar = Copiar-JarDeEjecucion $jarBuild

$kf = Join-Path $dir 'clave-cifrado.txt'
if (-not (Test-Path $kf)) {
    $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
    [Convert]::ToBase64String($b) | Set-Content -Encoding ASCII $kf; & icacls.exe $kf /inheritance:r /grant:r "$($env:USERNAME):(R,W)" *> $null
}
Copy-Item (Join-Path $dir 'backend.out.log') (Join-Path $dir "anteriores\backend.out.$(Get-Date -Format yyyyMMdd-HHmmss).log") -ErrorAction SilentlyContinue
$arbol = if ($proc.ParentProcessId -eq $st.pids.backend) { $proc.ParentProcessId } else { $dueno }
& taskkill.exe /PID $arbol /T /F *> $null; Start-Sleep 3
if (Get-NetTCPConnection -State Listen -LocalPort 18090 -ErrorAction SilentlyContinue) { throw 'el 18090 sigue ocupado' }

$e = @{ INCIDESEC_TEST_DB_URL = "jdbc:postgresql://localhost:5432/$db"; INCIDESEC_SESION_COOKIE_SECURE = 'false'; INCIDESEC_SESION_MODO_LOCAL = 'true'; INCIDESEC_CORS_ORIGINS = 'http://localhost:5173'
    INCIDESEC_LOGO_DIR = "$dir\logos"; INCIDESEC_EVIDENCIAS_DIR = "$dir\evidencias"; INCIDESEC_BOOTSTRAP_ENABLED = 'false'; INCIDESEC_IA_HABILITADA = 'true'; INCIDESEC_IA_URL = 'http://127.0.0.1:18091'
    INCIDESEC_IA_TOKEN = (Get-Content "$dir\ia-token.txt" -Raw).Trim(); INCIDESEC_CORREO_EVALUACION_HABILITADA = 'true'; INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO = 'true'; INCIDESEC_PLANIFICADOR_HABILITADO = 'true'
    INCIDESEC_LLM_HABILITADO = 'true'; INCIDESEC_LLM_MODELO = 'qwen2.5:7b-instruct'; INCIDESEC_LLM_URL = 'http://127.0.0.1:11434'; INCIDESEC_LLM_PROTOCOLO = 'ollama'; INCIDESEC_LLM_PERMITIR_REMOTO = 'false'
    INCIDESEC_IA_PERMITIR_NO_VALIDADO = 'true'; INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO = $kf }
foreach ($k in $e.Keys) { Set-Item "Env:$k" $e[$k] }
try {
    $p = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$jar`"", '--spring.profiles.active=test', '--server.port=18090') -RedirectStandardOutput (Join-Path $dir 'backend.out.log') -RedirectStandardError (Join-Path $dir 'backend.err.log') -WindowStyle Hidden -PassThru
    $st.pids.backend = $p.Id; $st | ConvertTo-Json -Depth 5 | Set-Content (Join-Path $dir 'estado.json')
    Esperar-Servidor $p 18090 (Join-Path $dir 'backend.out.log') (Join-Path $dir 'backend.err.log') 120
} finally { foreach ($k in $e.Keys) { Remove-Item "Env:$k" -ErrorAction SilentlyContinue } }
Write-Host "backend actualizado: pid $($p.Id), $(Split-Path $jar -Leaf), HTTP $((Http-Estado 'http://127.0.0.1:18090/api/auth/me').Codigo)"
