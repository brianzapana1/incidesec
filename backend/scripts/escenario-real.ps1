<#
.SYNOPSIS
  Escenario funcional REAL y AISLADO de IncideSec en Windows, para usarlo en el navegador: React (Vite) + Spring Boot + PostgreSQL desechable + FastAPI (TF-IDF + LinearSVC)
  + Ollama (qwen2.5:7b-instruct) + servidor SMTP Java propio. No toca Incidesec_test, incidesec_dev, el servidor de laboratorio (8080) ni la FastAPI (8090).

.DESCRIPTION
  Acciones (desde backend\):
    .\scripts\escenario-real.ps1 Iniciar     crea la base desechable, las dos organizaciones, los usuarios, la fuente CORREO con sus tres claves de gateway y arranca los 5 procesos propios.
    .\scripts\escenario-real.ps1 Reanudar [-SinSmtp]   vuelve a levantar el escenario; -SinSmtp = modalidad DISTRIBUIDA (no arranca el SMTP de Windows).
    .\scripts\escenario-real.ps1 Estado      muestra si cada proceso vive y responde.
    .\scripts\escenario-real.ps1 Detener     detiene SOLO los procesos que arranco este script (por PID comprobado). Con -EliminarBase borra tambien la base desechable.
  Puertos propios: backend 18090, FastAPI 18091, SMTP 2530 (solo loopback), React 5173. Se niega a arrancar si alguno esta ocupado (no mata procesos ajenos).
  Las contrasenas de las cuentas de laboratorio son aleatorias y se guardan en %LOCALAPPDATA%\IncideSec\escenario-real\credenciales-lab.txt (solo su usuario de Windows); este script NO las imprime.
  Las tres claves del gateway SMTP solo viven en el entorno del proceso SMTP; no se escriben en ningun archivo.
  Modelos de IA en BORRADOR: permitir-modelo-no-validado=true SOLO en este laboratorio. Mensajes de prueba: inocuos (dominios .test/.invalid); no se abre ningun enlace.
#>
param([ValidateSet('Iniciar', 'Estado', 'Detener', 'Reanudar')][string]$Accion = 'Iniciar', [switch]$EliminarBase, [switch]$SinReact, [switch]$SinSmtp)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$repo = Split-Path $backend -Parent
. (Join-Path $PSScriptRoot 'jar.ps1')
. (Join-Path $PSScriptRoot 'smtp-claves.ps1')
$PB = 18090; $PI = 18091; $PS_ = 2530; $PR = 5173
$dir = Join-Path $env:LOCALAPPDATA 'IncideSec\escenario-real'
$estadoJson = Join-Path $dir 'estado.json'
$psql = if (Test-Path 'D:\Program Files\bin\psql.exe') { 'D:\Program Files\bin\psql.exe' } else { (Get-Command psql -ErrorAction Stop).Source }
function Ocupado($p) { [bool](Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue) }
function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }
function Clave { $s = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'; 'Lab-' + (-join (1..20 | ForEach-Object { $s[(Get-Random -Maximum $s.Length)] })) + '-7aZ!' }
function Leer-Estado { if (Test-Path $estadoJson) { Get-Content $estadoJson -Raw | ConvertFrom-Json } else { $null } }
function Sql([string]$db, [string]$q) { & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -A -t -v ON_ERROR_STOP=1 -c $q }
function Vivo($pid_) { [bool]($pid_ -and (Get-Process -Id $pid_ -ErrorAction SilentlyContinue)) }
function Matar-Arbol($pid_) { if (Vivo $pid_) { & taskkill.exe /PID $pid_ /T /F *> $null } }

if ($Accion -eq 'Estado') {
    $e = Leer-Estado
    if (-not $e) { Write-Host 'No hay escenario iniciado.'; return }
    foreach ($n in 'backend', 'fastapi', 'smtp', 'react') {
        $p = $e.pids.$n
        if ($n -eq 'react' -and $e.sinReact) { Write-Host ('{0,-8} no iniciado (-SinReact)' -f $n); continue }
        Write-Host ('{0,-8} pid {1,-7} {2}' -f $n, $p, $(if (Vivo $p) { 'VIVO' } else { 'DETENIDO' }))
    }
    $h = Http-Estado "http://localhost:$PB/api/auth/me"; Write-Host ("backend HTTP: {0}" -f $h.Codigo)
    if (-not $e.sinReact) { $r = Http-Estado "http://localhost:$PR/"; Write-Host ("react HTTP: {0}" -f $r.Codigo) }
    $dn = Get-NetTCPConnection -State Listen -LocalPort $PS_ -ErrorAction SilentlyContinue | Select-Object -First 1 | ForEach-Object { (Get-Process -Id $_.OwningProcess -ErrorAction SilentlyContinue).ProcessName }   # sin listener no hay -Id nulo
    $txtSmtp = if (-not (Ocupado $PS_)) { 'no escucha (correcto en modalidad distribuida)' } elseif ($dn -eq 'ssh') { 'el puerto lo ocupa un reenvio ssh de correo hacia Ubuntu (NO es un SMTP de Windows)' } else { 'escucha el proceso ' + $dn }
    Write-Host ('SMTP de Windows en 127.0.0.1:{0} : {1}' -f $PS_, $txtSmtp)
    # S105: modelo IA 1 REALMENTE cargado por FastAPI (version, hash y estado) y backend (PID/JAR), no solo «el puerto escucha»
    try {
        $tk = (Get-Content (Join-Path $e.carpeta 'ia-token.txt') -Raw -ErrorAction Stop).Trim()
        $ia = Invoke-RestMethod "http://127.0.0.1:$($e.puertos.fastapi)/v1/estado" -Headers @{ 'X-Incidesec-Ia-Token' = $tk } -TimeoutSec 5
        $m = $ia.clasificador_correo.modelos | Select-Object -First 1
        if ($ia.clasificador_correo.disponible -and $m) { Write-Host ("modelo IA 1 cargado: {0} sha256 {1}... estado {2} (BORRADOR = modelo no validado)" -f $m.version_modelo, $m.sha256_modelo.Substring(0, 12), $m.estado) }
        else { Write-Host ("modelo IA 1: NO disponible ({0})" -f $ia.clasificador_correo.motivo) -ForegroundColor Yellow }
    } catch { Write-Host 'modelo IA 1: no se pudo consultar /v1/estado de FastAPI' -ForegroundColor Yellow }
    # S101: la base definitiva del escenario no es desechable (las demas incidesec_recon_* de ensayo si)
    if ($e.base -ceq 'incidesec_recon_43r5oi3t') { Write-Host "Base principal definitiva: $($e.base)" } else { Write-Host "Base desechable: $($e.base)" }
    return
}

if ($Accion -eq 'Detener') {
    $e = Leer-Estado
    if (-not $e) { Write-Host 'No hay escenario registrado.'; return }
    foreach ($n in 'react', 'smtp', 'backend', 'fastapi') { $p = $e.pids.$n; if (Vivo $p) { Matar-Arbol $p; Write-Host "detenido $n (pid $p)" } }
    # El SMTP puede haberse reiniciado con smtp-java.ps1 (pid distinto del registrado): se comprueba por puerto y solo si el proceso es el SMTP de IncideSec.
    $po = (Get-NetTCPConnection -State Listen -LocalPort $PS_ -ErrorAction SilentlyContinue).OwningProcess | Select-Object -First 1
    if ($po -and (Get-CimInstance Win32_Process -Filter "ProcessId=$po").CommandLine -match 'incidesec-smtp') { Matar-Arbol $po; Write-Host "detenido smtp (pid $po, por puerto)" }
    if ($EliminarBase) {
        . (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') | Out-Null
        $env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
        if ($e.base -cmatch '^incidesec_recon_[a-z0-9]{8}$') { Sql 'postgres' "DROP DATABASE IF EXISTS $($e.base)" | Out-Null; Write-Host "base $($e.base) eliminada" }
    } else { Write-Host "La base $($e.base) se conserva (use -EliminarBase para borrarla)." }
    # Se conserva el registro (sin pids vivos) para poder Reanudar sin recrear la base; con -EliminarBase la base ya no existe y el registro se descarta.
    $det = Join-Path $dir 'estado-detenido.json'
    if ($EliminarBase) { Remove-Item $estadoJson, $det -ErrorAction SilentlyContinue } else { Move-Item $estadoJson $det -Force -ErrorAction SilentlyContinue }
    return
}

# ------------------------------------------------------------------------------------------------------------------------------ Reanudar
if ($Accion -eq 'Reanudar') {
    # Vuelve a levantar los procesos de un escenario ya creado (tras Detener o un reinicio del equipo) SIN recrear la base, SIN emitir ni revocar claves y sin migraciones.
    $e = Leer-Estado
    $detenido = Join-Path $dir 'estado-detenido.json'
    if (-not $e -and (Test-Path $detenido)) { $e = Get-Content $detenido -Raw | ConvertFrom-Json }
    if (-not $e) { throw 'No hay escenario registrado: ejecute Iniciar (crea una base nueva) o restaure estado.json.' }
    $base = $e.base
    if ($base -cnotmatch '^incidesec_recon_[a-z0-9]{8}$') { throw "La base registrada '$base' no es una base desechable: no se reanuda." }
    . (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') | Out-Null
    . (Join-Path $PSScriptRoot 'escenario-entorno.ps1')
    foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta $n." } }
    $env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
    if ((Sql 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$base'").Trim() -ne '1') { throw "La base $base no existe (no se recrea). Use Iniciar para un escenario nuevo." }
    $pids = [ordered]@{ backend = 0; fastapi = 0; smtp = 0; react = 0 }
    function Guardar { [ordered]@{ base = $base; pids = $pids; puertos = @{ backend = $PB; fastapi = $PI; smtp = $PS_; react = $PR }; sinReact = [bool]$SinReact; carpeta = $dir; iniciado = (Get-Date).ToString('s') } | ConvertTo-Json -Depth 4 | Set-Content -Encoding UTF8 $estadoJson }
    foreach ($n in 'backend', 'fastapi', 'smtp', 'react') { $pids[$n] = [int]$e.pids.$n }
    $sinReact = [bool]$e.sinReact
    $py = Join-Path $env:LOCALAPPDATA 'IncideSec\venv-ia\Scripts\python.exe'
    $modeloDir = Join-Path $env:LOCALAPPDATA 'IncideSec\datos-ia\experimentos\propio_humano_v1\dataset_asistido_v1\corrida_1\modelo'
    # S107 PILOTO CONTROLADO: si existe escenario-real\ia-piloto.json {"activo":"<dir del modelo>"} ese modelo pasa a ser el ACTIVO y el anterior queda en MODO SOMBRA (compara, no decide).
    # Rollback = borrar ese archivo y reanudar (escenario-entorno.ps1 deja de activar el piloto controlado del motor).
    $sombraDir = $null; $archivoPiloto = Join-Path $dir 'ia-piloto.json'
    if (Test-Path $archivoPiloto) { $pj = Get-Content $archivoPiloto -Raw | ConvertFrom-Json; if ($pj.activo -and (Test-Path (Join-Path $pj.activo 'manifiesto_modelo.json'))) { $sombraDir = $modeloDir; $modeloDir = $pj.activo } else { Write-Host '   AVISO: ia-piloto.json apunta a un modelo inexistente: se usa el modelo anterior.' -ForegroundColor Yellow } }
    $tokenIa = (Get-Content (Join-Path $dir 'ia-token.txt') -Raw).Trim()
    Write-Host "Reanudando el escenario sobre $base (sin tocar datos ni claves)"
    if (-not (Ocupado 11434)) { Write-Host '   Ollama: iniciando (ollama serve)'; Start-Process ollama -ArgumentList 'serve' -WindowStyle Hidden; foreach ($i in 1..20) { if (Ocupado 11434) { break }; Start-Sleep 1 } }
    if (-not (Ocupado 11434)) { Write-Host '   AVISO: Ollama no responde; Nexo quedara sin LLM.' -ForegroundColor Yellow }
    if (-not (Ocupado $PI)) {
        $env:INCIDESEC_IA_TOKEN = $tokenIa; $env:INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR = $modeloDir; $env:INCIDESEC_IA_CORREO_MODO = 'multiclase'
        # Clasificador de incidentes (laboratorio): candidato VCDB v3 en BORRADOR (ingles, 5 categorias; NO validado y NO entrenado con alertas Wazuh). Sin el artefacto, la API sigue diciendo SIN_MODELO.
        $modInc = Join-Path $env:LOCALAPPDATA 'IncideSec\datos-ia\experimentos\vcdb-v3-candidato\corrida_1\modelo'
        if (Test-Path $modInc) { $env:INCIDESEC_IA_MODELO_DIR = $modInc }
        if ($sombraDir) { $env:INCIDESEC_IA_MODELO_CORREO_SOMBRA_DIR = $sombraDir }
        $fa = Start-Process $py -ArgumentList '-m', 'uvicorn', 'servicio.app:app', '--host', '127.0.0.1', '--port', $PI -WorkingDirectory (Join-Path $repo 'ia') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $dir 'fastapi.out.log') -RedirectStandardError (Join-Path $dir 'fastapi.err.log')
        Remove-Item Env:INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR, Env:INCIDESEC_IA_CORREO_MODO, Env:INCIDESEC_IA_MODELO_DIR, Env:INCIDESEC_IA_MODELO_CORREO_SOMBRA_DIR -ErrorAction SilentlyContinue
        $pids.fastapi = $fa.Id; Guardar; Write-Host "   FastAPI iniciado (pid $($fa.Id))"
    } else { Write-Host "   FastAPI ya escucha en ${PI}" }
    if (-not (Ocupado $PB)) {
        $jarB = Join-Path $env:LOCALAPPDATA 'IncideSec\build-aislado\backend-0.0.1-SNAPSHOT.jar'
        $motivo = Test-JarEjecutable $jarB; if ($motivo) { throw "JAR del backend no utilizable ($motivo): ejecute .\scripts\escenario-actualizar.ps1 o construya el JAR." }
        $ejecucion = Copiar-JarDeEjecucion $jarB
        $v = Obtener-EntornoBackendEscenario -Dir $dir -Base $base -PuertoIa $PI -PuertoReact $PR   # unico entorno del backend (escenario-entorno.ps1)
        foreach ($k in $v.Keys) { Set-Item "Env:$k" $v[$k] }
        $outB = Join-Path $dir 'backend.out.log'; $errB = Join-Path $dir 'backend.err.log'
        try {
            $pb_ = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$ejecucion`"", '--spring.profiles.active=test', "--server.port=$PB") -RedirectStandardOutput $outB -RedirectStandardError $errB -WindowStyle Hidden -PassThru
            $pids.backend = $pb_.Id; Guardar; Esperar-Servidor $pb_ $PB $outB $errB 120
        } finally { foreach ($k in $v.Keys) { Remove-Item "Env:$k" -ErrorAction SilentlyContinue } }
        Write-Host "   backend iniciado (pid $($pb_.Id))"
    } else { Write-Host "   backend ya escucha en ${PB}" }
    Remove-Item Env:INCIDESEC_IA_TOKEN -ErrorAction SilentlyContinue
    if ($SinSmtp) {
        # MODALIDAD DISTRIBUIDA: el SMTP corre en Ubuntu y consume las mismas ordenes/claves; uno en Windows competiria con el de Ubuntu.
        if (Ocupado $PS_) { Write-Host "   AVISO: el SMTP de Windows (${PS_}) esta corriendo y compite con el de Ubuntu: detengalo con .\scripts\smtp-java.ps1 Detener" -ForegroundColor Yellow } else { Write-Host '   SMTP de Windows NO iniciado (modalidad distribuida: el SMTP corre en Ubuntu)' }
    }
    elseif (-not (Ocupado $PS_)) { & (Join-Path $PSScriptRoot 'smtp-java.ps1') Iniciar; $sp = (Get-NetTCPConnection -State Listen -LocalPort $PS_ -ErrorAction SilentlyContinue).OwningProcess | Select-Object -First 1; if ($sp) { $pids.smtp = $sp; Guardar } }
    else { Write-Host "   SMTP ya escucha en ${PS_}" }
    if (-not $sinReact) {
        if (-not (Ocupado $PR)) {
            $env:VITE_API_PROXY = "http://localhost:$PB"
            $pnpm = (Get-Command pnpm.cmd -ErrorAction SilentlyContinue).Source; if (-not $pnpm) { $pnpm = (Get-Command pnpm).Source }
            $rc = Start-Process $pnpm -ArgumentList 'exec', 'vite' -WorkingDirectory (Join-Path $repo 'frontend') -RedirectStandardOutput (Join-Path $dir 'react.out.log') -RedirectStandardError (Join-Path $dir 'react.err.log') -WindowStyle Hidden -PassThru
            Remove-Item Env:VITE_API_PROXY -ErrorAction SilentlyContinue
            $pids.react = $rc.Id; Guardar; Write-Host "   React iniciado (pid $($rc.Id))"
        } else { Write-Host "   React ya escucha en ${PR}" }
    }
    Write-Host "Escenario reanudado: http://localhost:$PR  (API $PB, base $base). Estado: .\scripts\escenario-real.cmd Estado"
    return
}
# ------------------------------------------------------------------------------------------------------------------------------ Iniciar
Paso '1. Precondiciones'
. (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') | Out-Null
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta $n." } }
Exigir-Entorno-Spring-Limpio
if (Leer-Estado) { throw 'Ya hay un escenario registrado. Ejecute Detener primero.' }
foreach ($p in $PB, $PI, $PS_, $(if (-not $SinReact) { $PR })) { if ($p -and (Ocupado $p)) { throw "El puerto $p esta ocupado; no se arranca (no se termina ningun proceso ajeno)." } }
$py = Join-Path $env:LOCALAPPDATA 'IncideSec\venv-ia\Scripts\python.exe'
$modeloDir = Join-Path $env:LOCALAPPDATA 'IncideSec\datos-ia\experimentos\propio_humano_v1\dataset_asistido_v1\corrida_1\modelo'
if (-not (Test-Path $py)) { throw "Falta el venv de IA: $py" }
if (-not (Test-Path $modeloDir)) { throw "Falta el artefacto del modelo de correo: $modeloDir" }
try { $t = Invoke-RestMethod http://127.0.0.1:11434/api/tags -TimeoutSec 3; if (-not ($t.models | Where-Object { $_.name -eq 'qwen2.5:7b-instruct' })) { throw 'sin modelo' } } catch { throw 'Ollama no responde o no tiene qwen2.5:7b-instruct.' }
$jarSmtp = Get-ChildItem (Join-Path $repo 'smtp\target') -Filter 'incidesec-smtp-*.jar' -ErrorAction SilentlyContinue | Where-Object { $_.Name -notmatch 'sources|original' } | Select-Object -First 1
if (-not $jarSmtp) { Write-Host '   compilando el servidor SMTP (mvn -f smtp\pom.xml -DskipTests package)'; & mvn -B -ntp -q -f (Join-Path $repo 'smtp\pom.xml') -DskipTests package; if ($LASTEXITCODE -ne 0) { throw 'mvn package del SMTP fallo' }
    $jarSmtp = Get-ChildItem (Join-Path $repo 'smtp\target') -Filter 'incidesec-smtp-*.jar' | Where-Object { $_.Name -notmatch 'sources|original' } | Select-Object -First 1 }
if (-not $SinReact -and -not (Test-Path (Join-Path $repo 'frontend\node_modules'))) { throw 'Faltan las dependencias del frontend (cd frontend; pnpm install).' }
Write-Host '   Ollama con qwen2.5:7b-instruct, modelo de correo presente, JAR del SMTP presente, puertos propios libres'

New-Item -ItemType Directory -Force $dir | Out-Null
$base = 'incidesec_recon_' + (-join (1..8 | ForEach-Object { 'abcdefghijklmnopqrstuvwxyz0123456789'[(Get-Random -Maximum 36)] }))
if ($base -cnotmatch '^incidesec_recon_[a-z0-9]{8}$') { throw "nombre inesperado $base" }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD; $env:PGOPTIONS = '-c client_min_messages=warning'
$pids = [ordered]@{ backend = 0; fastapi = 0; smtp = 0; react = 0 }
$guardado = $false
function Guardar { [ordered]@{ base = $base; pids = $pids; puertos = @{ backend = $PB; fastapi = $PI; smtp = $PS_; react = $PR }; sinReact = [bool]$SinReact; carpeta = $dir; iniciado = (Get-Date).ToString('s') } | ConvertTo-Json -Depth 4 | Set-Content -Encoding UTF8 $estadoJson }
try {
    Paso "2. Base desechable $base (esquema congelado D-DB-58)"
    Sql 'postgres' "CREATE DATABASE $base" | Out-Null
    $oficial = Join-Path $backend 'sql\propuestas\BD FINAL'
    $ErrorActionPreference = 'Continue'
    foreach ($f in '01_ESQUEMA_COMPLETO.sql', '02_DATOS_INICIALES.sql') { & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $base -X -q -v ON_ERROR_STOP=1 -f (Join-Path $oficial $f) *> $null; if ($LASTEXITCODE -ne 0) { throw "fallo $f" } }
    $ErrorActionPreference = 'Stop'
    $cat = Sql $base "SELECT (SELECT count(*) FROM pg_tables WHERE schemaname='public')||'/'||(SELECT count(*) FROM permisos)||'/'||(SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal)"
    if ($cat -ne '49/37/33') { throw "catalogo inesperado $cat" }
    Write-Host "   tablas/permisos/triggers = $cat"
    Guardar

    Paso '3. FastAPI (TF-IDF + LinearSVC, modelo propio-asistido-multiclase-1 BORRADOR)'
    $tokenIa = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
    $archivoTokenIa = Join-Path $dir 'ia-token.txt'   # token de laboratorio de una FastAPI en 127.0.0.1; permite reiniciarla en E12 con el mismo token que conoce el backend
    $tokenIa | Set-Content -Encoding ASCII $archivoTokenIa; & icacls.exe $archivoTokenIa /inheritance:r /grant:r "$($env:USERNAME):(R,W)" *> $null
    $env:INCIDESEC_IA_TOKEN = $tokenIa; $env:INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR = $modeloDir; $env:INCIDESEC_IA_CORREO_MODO = 'multiclase'
    $outFa = Join-Path $dir 'fastapi.out.log'; $errFa = Join-Path $dir 'fastapi.err.log'
    $fa = Start-Process $py -ArgumentList '-m', 'uvicorn', 'servicio.app:app', '--host', '127.0.0.1', '--port', $PI -WorkingDirectory (Join-Path $repo 'ia') -WindowStyle Hidden -PassThru -RedirectStandardOutput $outFa -RedirectStandardError $errFa
    $pids.fastapi = $fa.Id; Guardar
    $ok = $false
    foreach ($i in 1..40) { Start-Sleep 1; try { $est = Invoke-RestMethod "http://127.0.0.1:$PI/v1/estado" -Headers @{ 'X-Incidesec-Ia-Token' = $tokenIa } -TimeoutSec 3; $ok = $true; break } catch { } }
    if (-not $ok) { throw "FastAPI no respondio (ver $errFa)" }
    Write-Host "   FastAPI vivo (pid $($fa.Id))"

    Paso '4. JAR y organizaciones de laboratorio'
    $build = Join-Path $env:LOCALAPPDATA 'IncideSec\build-aislado'
    $jar = Join-Path $build 'backend-0.0.1-SNAPSHOT.jar'
    if ((Test-JarEjecutable $jar) -or (Test-JarVigente $backend $jar)) {
        Push-Location $backend; try { & mvn -B -ntp -q -DskipTests package "-Dincidesec.build.dir=$build"; if ($LASTEXITCODE -ne 0) { throw 'mvn package fallo' } } finally { Pop-Location }
    }
    $ejecucion = Copiar-JarDeEjecucion $jar
    $claveA = Clave; $claveB = Clave
    $dA = 'laboratorio-a.test'; $dB = 'laboratorio-b.test'; $cA = "admin@$dA"; $cB = "admin@$dB"
    $env:INCIDESEC_TEST_DB_URL = "jdbc:postgresql://localhost:5432/$base"
    $env:INCIDESEC_SESION_COOKIE_SECURE = 'false'; $env:INCIDESEC_SESION_MODO_LOCAL = 'true'; $env:INCIDESEC_CORS_ORIGINS = "http://localhost:$PR"
    $env:INCIDESEC_LOGO_DIR = Join-Path $dir 'logos'; $env:INCIDESEC_EVIDENCIAS_DIR = Join-Path $dir 'evidencias'
    $outB = Join-Path $dir 'backend.out.log'; $errB = Join-Path $dir 'backend.err.log'
    function Arrancar-Backend { Remove-Item $outB, $errB -ErrorAction SilentlyContinue
        $script:procBackend = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$ejecucion`"", '--spring.profiles.active=test', "--server.port=$PB") -RedirectStandardOutput $outB -RedirectStandardError $errB -WindowStyle Hidden -PassThru
        $pids.backend = $script:procBackend.Id; Guardar; Esperar-Servidor $script:procBackend $PB $outB $errB 120 }
    function Bootstrap($dom, $nom, $cor, $cla) {
        $env:INCIDESEC_BOOTSTRAP_ENABLED = 'true'; $env:INCIDESEC_BOOTSTRAP_ORG_DOMINIO = $dom; $env:INCIDESEC_BOOTSTRAP_ORG_NOMBRE = $nom; $env:INCIDESEC_BOOTSTRAP_ADMIN_CORREO = $cor; $env:INCIDESEC_BOOTSTRAP_ADMIN_PASSWORD = $cla
        try { Arrancar-Backend
            for ($i = 0; $i -lt 60 -and -not (Select-String -Path $outB -Pattern 'Bootstrap completado' -Quiet); $i++) { Start-Sleep 1 }
            if (-not (Select-String -Path $outB -Pattern 'Bootstrap completado' -Quiet)) { throw "bootstrap $dom no termino" }
        } finally { foreach ($n in 'ENABLED', 'ORG_DOMINIO', 'ORG_NOMBRE', 'ADMIN_CORREO', 'ADMIN_PASSWORD') { Remove-Item "Env:INCIDESEC_BOOTSTRAP_$n" -ErrorAction SilentlyContinue }
            Matar-Arbol $pids.backend; Start-Sleep 2 }
    }
    Bootstrap $dB 'Laboratorio B' $cB $claveB
    Bootstrap $dA 'Laboratorio A' $cA $claveA
    $ErrorActionPreference = 'Continue'
    foreach ($d in $dA, $dB) { & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $base -X -q -v ON_ERROR_STOP=1 -v dominio=$d -f (Join-Path $repo 'deploy\cloud\neon\cargar_modelo_riesgo_demo.sql') *> $null; if ($LASTEXITCODE -ne 0) { throw "modelo de riesgo demo fallo en $d" } }
    $ErrorActionPreference = 'Stop'
    Write-Host '   organizaciones Laboratorio A y B creadas; modelo de riesgo de DEMOSTRACION (propuesta no aprobada) cargado en ambas'

    Paso '5. Backend final (IA, evaluacion de correo, Ollama real, planificador)'
    $env:INCIDESEC_BOOTSTRAP_ENABLED = 'false'
    $env:INCIDESEC_IA_HABILITADA = 'true'; $env:INCIDESEC_IA_URL = "http://127.0.0.1:$PI"
    $env:INCIDESEC_CORREO_EVALUACION_HABILITADA = 'true'; $env:INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO = 'true'   # solo laboratorio: modelos en BORRADOR
    $env:INCIDESEC_PLANIFICADOR_HABILITADO = 'true'
    $env:INCIDESEC_LLM_HABILITADO = 'true'; $env:INCIDESEC_LLM_MODELO = 'qwen2.5:7b-instruct'; $env:INCIDESEC_LLM_URL = 'http://127.0.0.1:11434'; $env:INCIDESEC_LLM_PROTOCOLO = 'ollama'; $env:INCIDESEC_LLM_PERMITIR_REMOTO = 'false'
    $env:INCIDESEC_IA_PERMITIR_NO_VALIDADO = 'true'
    Arrancar-Backend
    Write-Host "   backend en http://localhost:$PB (pid $($pids.backend))"

    Paso '6. Cuentas, roles, fuente CORREO y claves del gateway (mediante la API real)'
    $api = "http://localhost:$PB"
    function Login($dom, $cor, $cla) { Invoke-RestMethod "$api/api/auth/login" -Method Post -ContentType 'application/json' -Headers @{ 'X-Incidesec-Token-Mode' = 'body' } -Body (@{ dominio = $dom; correo = $cor; password = $cla } | ConvertTo-Json) }
    function Post($ruta, $cuerpo, $tk) {
        try { Invoke-RestMethod "$api$ruta" -Method Post -ContentType 'application/json' -Headers @{ Authorization = "Bearer $tk" } -Body ($cuerpo | ConvertTo-Json -Depth 6) }
        catch { $d = $_.ErrorDetails.Message; if ($d) { $d = $d -replace '(?i)"?(password|clave)[a-z]*"?\s*:\s*"[^"]*"', '"$1":"***"' }; throw "POST $ruta fallo: $($_.Exception.Message) $d" }
    }
    $ta = (Login $dA $cA $claveA).accessToken
    $base_ = @('INCIDENTES_LEER', 'INCIDENTES_CREAR', 'INCIDENTES_SEGUIMIENTO', 'SENALES_LEER', 'SENALES_LEER_CONTENIDO', 'SENALES_REVISAR', 'SENALES_ASOCIAR', 'EVIDENCIAS_LEER', 'EVIDENCIAS_GESTIONAR', 'RIESGOS_LEER', 'IA_USAR', 'FUENTES_LEER')
    $roles = @{
        analista = $base_ + @('CORREO_LIBERAR_SOLICITAR')
        aprobador = @('SENALES_LEER', 'INCIDENTES_LEER', 'CORREO_LIBERAR_APROBAR')
        directo = @('SENALES_LEER', 'INCIDENTES_LEER', 'CORREO_LIBERAR_SOLICITAR', 'CORREO_LIBERAR_DIRECTO')
        lector = @('SENALES_LEER', 'INCIDENTES_LEER')
    }
    $cuentas = [ordered]@{}
    $cuentas['admin-a'] = @{ correo = $cA; clave = $claveA; org = 'Laboratorio A'; rol = 'ADMIN (todos los permisos)' }
    $cuentas['admin-b'] = @{ correo = $cB; clave = $claveB; org = 'Laboratorio B'; rol = 'ADMIN de otra organizacion (prueba de aislamiento)' }
    foreach ($nombre in 'analista', 'aprobador', 'directo', 'lector', 'sinpermisos') {
        $rolIds = @()
        if ($roles.ContainsKey($nombre)) { $r = Post '/api/admin/roles' @{ codigo = "LAB_$($nombre.ToUpper())"; nombre = "Laboratorio $nombre"; permisos = $roles[$nombre] } $ta; $rolIds = @($r.id) }
        $c = Clave; $cor = "$nombre@$dA"
        Post '/api/admin/usuarios' @{ correo = $cor; nombre = "Laboratorio $nombre"; password = $c; rolIds = $rolIds } $ta | Out-Null
        # Una cuenta creada por un administrador exige cambiar la contrasena en el primer acceso (permisos vacios hasta entonces): se hace aqui para que quede lista para usar.
        $tu = (Login $dA $cor $c).accessToken; $c2 = Clave
        Post '/api/auth/password' @{ passwordActual = $c; passwordNueva = $c2 } $tu | Out-Null
        $c = $c2
        $cuentas[$nombre] = @{ correo = $cor; clave = $c; org = 'Laboratorio A'; rol = $(if ($roles.ContainsKey($nombre)) { ($roles[$nombre] | Where-Object { $_ -like 'CORREO_*' }) -join ', ' } else { 'ninguno' }) }
    }
    $adminId = (Invoke-RestMethod "$api/api/auth/me" -Headers @{ Authorization = "Bearer $ta" }).id
    if (-not $adminId) { $adminId = (Sql $base "SELECT id FROM usuarios WHERE correo = '$cA'").Trim() }
    # Categorias de incidente (no existe endpoint: se insertan en la base DESECHABLE, como hace SemillaE2E)
    $orgA = (Sql $base "SELECT id FROM organizaciones WHERE dominio = '$dA'").Trim()
    Sql $base "INSERT INTO categorias_incidente (organizacion_id, codigo, nombre) VALUES ('$orgA', 'PHISHING', 'Phishing'), ('$orgA', 'MALWARE', 'Malware')" | Out-Null
    $catPh = (Sql $base "SELECT id FROM categorias_incidente WHERE organizacion_id='$orgA' AND codigo='PHISHING'").Trim()
    $catMa = (Sql $base "SELECT id FROM categorias_incidente WHERE organizacion_id='$orgA' AND codigo='MALWARE'").Trim()
    $f = Post '/api/integraciones/fuentes' @{ tipo = 'CORREO'; clave = 'correo-laboratorio'; nombre = 'Correo de laboratorio (SMTP Java)'; modo = 'PUSH'; referenciaSecreto = 'lab/correo/gateway'
        configuracion = @{ dominio = 'lab.invalid'; evaluacionObligatoria = $true; incidentesAutomaticos = $true; incidentesCreadoPor = $adminId; incidentesCategoriaPhishing = $catPh; incidentesCategoriaMalware = $catMa } } $ta
    Post "/api/integraciones/fuentes/$($f.id)/activar" @{} $ta | Out-Null
    $claves = @{}
    foreach ($amb in 'INGESTA', 'POLITICAS', 'ORDENES') { $claves[$amb] = (Post "/api/integraciones/fuentes/$($f.id)/credenciales" @{ passwordActual = $claveA; expiraEnDias = 30; ambito = $amb } $ta).claveApi }
    Guardar-ClavesSmtp $claves   # DPAPI (smtp-claves.ps1): el SMTP se puede reanudar con smtp-java.ps1 Iniciar sin reemitir ni revocar claves
    Write-Host '   usuarios: admin-a, admin-b, analista, aprobador, directo, lector, sinpermisos; fuente CORREO activa con evaluacion obligatoria e incidentes automaticos; 3 claves de gateway creadas'
    Invoke-RestMethod "$api/api/auth/logout" -Method Post -Headers @{ Authorization = "Bearer $ta" } -ErrorAction SilentlyContinue | Out-Null

    Paso "7. Servidor SMTP Java real (127.0.0.1:$PS_)"
    $cola = Join-Path $dir 'cola'; $buzones = Join-Path $dir 'buzones'
    # Una cola o buzones de una instancia anterior pertenecen a OTRA base: se archivan (no se borran) para que no se reenvien mensajes viejos al backend nuevo.
    $archivo = Join-Path $dir ('anteriores\' + (Get-Date -Format 'yyyyMMdd-HHmmss')); 
    foreach ($d_ in $cola, $buzones) { if (Test-Path $d_) { New-Item -ItemType Directory -Force $archivo | Out-Null; Move-Item $d_ $archivo } }
    New-Item -ItemType Directory -Force $cola, $buzones | Out-Null
    $env:INCIDESEC_SMTP_CLAVE_INGESTA = $claves.INGESTA; $env:INCIDESEC_SMTP_CLAVE_POLITICAS = $claves.POLITICAS; $env:INCIDESEC_SMTP_CLAVE_ORDENES = $claves.ORDENES
    $outS = Join-Path $dir 'smtp.out.log'; $errS = Join-Path $dir 'smtp.err.log'
    $sm = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$($jarSmtp.FullName)`"", "--puerto=$PS_", "--directorio-cola=`"$cola`"", "--buzones=`"$buzones`"", "--dns-zona=`"$(Join-Path $repo 'smtp\scripts\zona-laboratorio.txt')`"", "--incidesec-url=http://127.0.0.1:$PB/api/ingesta/correo", '--evaluacion-obligatoria=true', '--integracion-intervalo-ms=2000') -RedirectStandardOutput $outS -RedirectStandardError $errS -WindowStyle Hidden -PassThru
    foreach ($n in 'INGESTA', 'POLITICAS', 'ORDENES') { Remove-Item "Env:INCIDESEC_SMTP_CLAVE_$n" -ErrorAction SilentlyContinue }
    $pids.smtp = $sm.Id; Guardar
    foreach ($i in 1..30) { if (Ocupado $PS_) { break }; Start-Sleep 1; if ($sm.HasExited) { throw "El SMTP termino (codigo $($sm.ExitCode)); vea $errS" } }
    if (-not (Ocupado $PS_)) { throw "El SMTP no escucha en $PS_" }
    Write-Host "   SMTP vivo (pid $($sm.Id))"

    if (-not $SinReact) {
        Paso "8. React (Vite) en http://localhost:$PR"
        $env:VITE_API_PROXY = "http://localhost:$PB"
        $outR = Join-Path $dir 'react.out.log'; $errR = Join-Path $dir 'react.err.log'
        $pnpm = (Get-Command pnpm -ErrorAction Stop).Source
        $rc = Start-Process $pnpm -ArgumentList 'dev' -WorkingDirectory (Join-Path $repo 'frontend') -RedirectStandardOutput $outR -RedirectStandardError $errR -WindowStyle Hidden -PassThru
        $pids.react = $rc.Id; Guardar
        foreach ($i in 1..40) { if ((Http-Estado "http://localhost:$PR/").Codigo -eq 200) { break }; Start-Sleep 1 }
        if ((Http-Estado "http://localhost:$PR/").Codigo -ne 200) { throw "Vite no respondio (ver $errR)" }
        Write-Host '   React listo'
    }

    # Archivo con las cuentas (solo el usuario de Windows): nunca se imprime ni se sube a Git
    $txt = @("ESCENARIO REAL DE LABORATORIO - cuentas (SOLO LABORATORIO; no compartir; se descartan al borrar la base $base)", "URL: http://localhost:$PR   (API: http://localhost:$PB)", '')
    foreach ($k in $cuentas.Keys) { $txt += ('{0,-12} {1}   contrasena: {2}   [{3}; permisos de correo: {4}]' -f $k, $cuentas[$k].correo, $cuentas[$k].clave, $cuentas[$k].org, $cuentas[$k].rol) }
    $archivoCuentas = Join-Path $dir 'credenciales-lab.txt'
    $txt | Set-Content -Encoding UTF8 $archivoCuentas
    & icacls.exe $archivoCuentas /inheritance:r /grant:r "$($env:USERNAME):(R,W)" *> $null
    @{ dominioA = $dA; dominioB = $dB; fuenteId = $f.id; orgA = $orgA; api = $api; smtpPuerto = $PS_; cola = $cola; buzones = $buzones; base = $base } | ConvertTo-Json | Set-Content -Encoding UTF8 (Join-Path $dir 'escenario.json')

    Write-Host "`nESCENARIO LISTO" -ForegroundColor Green
    Write-Host "  Web:            http://localhost:$PR"
    Write-Host "  Cuentas:        $archivoCuentas   (abralo con el Bloc de notas; no se imprime aqui)"
    Write-Host "  Estado:         .\scripts\escenario-real.ps1 Estado"
    Write-Host "  Detener:        .\scripts\escenario-real.ps1 Detener [-EliminarBase]"
    Write-Host "  Base desechable: $base"
} catch {
    Write-Host "`nFALLO: $($_.Exception.Message)" -ForegroundColor Red
    foreach ($n in 'react', 'smtp', 'backend', 'fastapi') { Matar-Arbol $pids.$n }
    if ($base -cmatch '^incidesec_recon_[a-z0-9]{8}$') { try { Sql 'postgres' "DROP DATABASE IF EXISTS $base" | Out-Null } catch { } }
    Remove-Item $estadoJson -ErrorAction SilentlyContinue
    throw
} finally {
    foreach ($n in 'INCIDESEC_IA_TOKEN', 'INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR', 'INCIDESEC_IA_CORREO_MODO', 'INCIDESEC_IA_HABILITADA', 'INCIDESEC_IA_URL', 'INCIDESEC_CORREO_EVALUACION_HABILITADA',
              'INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO', 'INCIDESEC_PLANIFICADOR_HABILITADO', 'INCIDESEC_LLM_HABILITADO', 'INCIDESEC_LLM_MODELO', 'INCIDESEC_LLM_URL', 'INCIDESEC_LLM_PROTOCOLO',
              'INCIDESEC_LLM_PERMITIR_REMOTO', 'INCIDESEC_IA_PERMITIR_NO_VALIDADO', 'VITE_API_PROXY') { Remove-Item "Env:$n" -ErrorAction SilentlyContinue }
}
