<#
.SYNOPSIS
  Ejecuta la coleccion Postman con Newman (version FIJADA) contra un entorno AISLADO y desechable: base nueva incidesec_recon_xxxxxxxx (esquema congelado, BD FINAL),
  JAR propio en un puerto distinto y dos organizaciones de prueba con contrasenas aleatorias que solo viven en memoria y en un archivo temporal que se borra.

.DESCRIPTION
  NO toca Incidesec_test, incidesec_dev ni el servidor de laboratorio (8080). Requiere INCIDESEC_TEST_DB_USER/PASSWORD (cargue .\scripts\entorno-pruebas.ps1; el usuario necesita CREATEDB),
  Java 21, Node/npm y psql (D:\Program Files\bin o PATH). Newman 6.2.3 se instala una sola vez en %LOCALAPPDATA%\IncideSec\tools\newman (npm install --save-exact).
  Perfil `test` (token en el cuerpo del login y Bearer, solo laboratorio): PerfilTestGuard lo admite en una base incidesec_recon_xxxxxxxx.
  Las carpetas de la coleccion que exigen variables a mano, otro servicio (Wazuh, gateway, IA, Ollama, SUPERADMIN) o permisos concedidos por script quedan fuera con -Carpetas; el informe
  Con -Totp el servidor aislado habilita MFA TOTP con claves aleatorias solo en memoria; con -Playwright 'e2e/mfa-totp.spec.ts' (lista de specs) ejecuta Playwright contra ese servidor (implica -Totp
  y exige que el puerto 5173 este libre, para que Vite no reutilice un servidor que apunte a 8080); -SinNewman omite Newman.
  JSON y el resumen salen en %LOCALAPPDATA%\IncideSec\newman-run\<base>\ (sin secretos: Newman exporta con las variables de entorno ocultas).
.EXAMPLE
  . .\scripts\entorno-pruebas.ps1 | Out-Null; .\scripts\newman-aislado.ps1 -Carpetas '1. Autenticacion','2. Roles y permisos'
#>
param([int]$Puerto = 18083, [string[]]$Carpetas, [switch]$Conservar, [switch]$Reconstruir, [switch]$Totp, [string[]]$Playwright, [switch]$SinNewman, [switch]$SembrarE2E, [switch]$Plataforma, [switch]$IA)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$repo = Split-Path $backend -Parent
. (Join-Path $PSScriptRoot 'jar.ps1')
$NEWMAN_VERSION = '6.2.3'
$psql = if (Test-Path 'D:\Program Files\bin\psql.exe') { 'D:\Program Files\bin\psql.exe' } else { (Get-Command psql -ErrorAction Stop).Source }
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta $n (cargue .\scripts\entorno-pruebas.ps1)." } }
Exigir-Entorno-Spring-Limpio
if (Get-NetTCPConnection -LocalPort $Puerto -State Listen -ErrorAction SilentlyContinue) { throw "el puerto $Puerto esta en uso" }

function Sql([string]$db, [string]$q) { & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -A -t -v ON_ERROR_STOP=1 -c $q }
function Clave { $s = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'; 'Nw-' + (-join (1..22 | ForEach-Object { $s[(Get-Random -Maximum $s.Length)] })) + '-9aZ!' }

# --- Newman fijado ---
$herr = Join-Path $env:LOCALAPPDATA 'IncideSec\tools\newman'
New-Item -ItemType Directory -Force $herr | Out-Null
$newmanJs = Join-Path $herr 'node_modules\newman\bin\newman.js'
$instalada = if (Test-Path (Join-Path $herr 'node_modules\newman\package.json')) { (Get-Content (Join-Path $herr 'node_modules\newman\package.json') -Raw | ConvertFrom-Json).version } else { $null }
if ($instalada -ne $NEWMAN_VERSION) {
    Write-Host "Instalando newman@$NEWMAN_VERSION en $herr"
    & npm install --prefix $herr "newman@$NEWMAN_VERSION" --save-exact --no-fund --no-audit
    if ($LASTEXITCODE -ne 0) { throw 'npm install newman fallo' }
}

$base = 'incidesec_recon_' + (-join (1..8 | ForEach-Object { 'abcdefghijklmnopqrstuvwxyz0123456789'[(Get-Random -Maximum 36)] }))
if ($base -cnotmatch '^incidesec_recon_[a-z0-9]{8}$') { throw "nombre inesperado $base" }
$salida = Join-Path $env:LOCALAPPDATA "IncideSec\newman-run\$base"
New-Item -ItemType Directory -Force $salida | Out-Null
$envNewman = Join-Path $salida 'entorno.tmp.json'
$proceso = $null; $creada = $false
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD; $env:PGOPTIONS = '-c client_min_messages=warning'   # sin avisos NOTICE en stderr (con Stop abortarian)
$guardadas = @{}; foreach ($n in 'INCIDESEC_TEST_DB_URL') { $guardadas[$n] = [Environment]::GetEnvironmentVariable($n) }
try {
    Write-Host "== 1. Base desechable $base (esquema congelado)"
    if ((Sql 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$base'") -ne '0') { throw 'la base ya existe' }
    Sql 'postgres' "CREATE DATABASE $base" | Out-Null; $creada = $true
    $oficial = Join-Path $backend 'sql\propuestas\BD FINAL'
    $ErrorActionPreference = 'Continue'   # los NOTICE de los scripts salen por stderr; el exito se decide por el codigo de salida
    foreach ($f in '01_ESQUEMA_COMPLETO.sql', '02_DATOS_INICIALES.sql') { & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $base -X -q -v ON_ERROR_STOP=1 -f (Join-Path $oficial $f) *> $null; if ($LASTEXITCODE -ne 0) { throw "fallo $f" } }
    $ErrorActionPreference = 'Stop'
    $cat = Sql $base "SELECT (SELECT count(*) FROM pg_tables WHERE schemaname='public')||'/'||(SELECT count(*) FROM permisos)||'/'||(SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal)"
    if ($cat -ne '49/37/33') { throw "catalogo inesperado $cat" }
    Write-Host "   tablas/permisos/triggers = $cat"

    Write-Host '== 2. JAR'
    $build = Join-Path $env:LOCALAPPDATA 'IncideSec\build-aislado'
    $jar = Join-Path $build 'backend-0.0.1-SNAPSHOT.jar'
    if ($Reconstruir -or (Test-JarEjecutable $jar) -or (Test-JarVigente $backend $jar)) {
        Push-Location $backend; try { & mvn -B -ntp -q -DskipTests package "-Dincidesec.build.dir=$build"; if ($LASTEXITCODE -ne 0) { throw 'mvn package fallo' } } finally { Pop-Location }
    }
    $ejecucion = Copiar-JarDeEjecucion $jar

    $claveA = Clave; $claveB = Clave; $claveSP = Clave
    $dA = 'newman-a.example'; $dB = 'newman-b.example'; $cA = "admin@$dA"; $cB = "admin@$dB"; $cSP = "sinpermisos@$dA"
    $env:INCIDESEC_TEST_DB_URL = "jdbc:postgresql://localhost:5432/$base"
    $env:INCIDESEC_SESION_COOKIE_SECURE = 'false'; $env:INCIDESEC_SESION_MODO_LOCAL = 'true'; $origenFront = if ($env:INCIDESEC_E2E_URL_FRONT) { $env:INCIDESEC_E2E_URL_FRONT } else { 'http://localhost:5173' }   # S100: con INCIDESEC_E2E_URL_FRONT (p. ej. http://localhost:5181) el Vite es PROPIO y no se toca el 5173 del propietario
    $env:INCIDESEC_CORS_ORIGINS = $origenFront
    $env:INCIDESEC_LOGO_DIR = Join-Path $salida 'logos'; $env:INCIDESEC_EVIDENCIAS_DIR = Join-Path $salida 'evidencias'
    $out = Join-Path $salida 'servidor.out.log'; $err = Join-Path $salida 'servidor.err.log'
    function Arrancar { $script:proceso = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$ejecucion`"", '--spring.profiles.active=test', "--server.port=$Puerto") -RedirectStandardOutput $out -RedirectStandardError $err -WindowStyle Hidden -PassThru; Esperar-Servidor $script:proceso $Puerto $out $err 120 }
    function Bootstrap($dom, $nom, $cor, $cla) {
        $env:INCIDESEC_BOOTSTRAP_ENABLED = 'true'; $env:INCIDESEC_BOOTSTRAP_ORG_DOMINIO = $dom; $env:INCIDESEC_BOOTSTRAP_ORG_NOMBRE = $nom; $env:INCIDESEC_BOOTSTRAP_ADMIN_CORREO = $cor; $env:INCIDESEC_BOOTSTRAP_ADMIN_PASSWORD = $cla
        try {
            Arrancar
            for ($i = 0; $i -lt 60 -and -not (Select-String -Path $out -Pattern 'Bootstrap completado' -Quiet); $i++) { Start-Sleep 1 }
            if (-not (Select-String -Path $out -Pattern 'Bootstrap completado' -Quiet)) { throw "bootstrap $dom no termino (log $out)" }
        } finally { foreach ($n in 'ENABLED', 'ORG_DOMINIO', 'ORG_NOMBRE', 'ADMIN_CORREO', 'ADMIN_PASSWORD') { Remove-Item "Env:INCIDESEC_BOOTSTRAP_$n" -ErrorAction SilentlyContinue } }
    }
    Write-Host '== 3. Organizaciones de prueba y usuario sin permisos'
    Bootstrap $dB 'Newman B' $cB $claveB; Detener-Proceso $script:proceso; Start-Sleep 2; Remove-Item $out, $err -ErrorAction SilentlyContinue
    Bootstrap $dA 'Newman A' $cA $claveA
    $t = Invoke-RestMethod "http://localhost:$Puerto/api/auth/login" -Method Post -ContentType 'application/json' -Headers @{ 'X-Incidesec-Token-Mode' = 'body' } -Body (@{ dominio = $dA; correo = $cA; password = $claveA } | ConvertTo-Json)
    Invoke-RestMethod "http://localhost:$Puerto/api/admin/usuarios" -Method Post -ContentType 'application/json' -Headers @{ Authorization = "Bearer $($t.accessToken)" } -Body (@{ correo = $cSP; nombre = 'Sin permisos'; password = $claveSP } | ConvertTo-Json) | Out-Null
    Detener-Proceso $script:proceso; Start-Sleep 2; Remove-Item $out, $err -ErrorAction SilentlyContinue
    # Modelo de riesgo de DEMOSTRACION (propuesta no aprobada) en las dos organizaciones: la carpeta 8d lo exige vigente. Prueba ademas el script de la nube.
    $ErrorActionPreference = 'Continue'
    foreach ($d in $dA, $dB) { & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $base -X -q -v ON_ERROR_STOP=1 -v dominio=$d -f (Join-Path $repo 'deploy\cloud\neon\cargar_modelo_riesgo_demo.sql') *> $null; if ($LASTEXITCODE -ne 0) { throw "modelo de riesgo no cargado en $d" } }
    $ErrorActionPreference = 'Stop'
    $env:INCIDESEC_BOOTSTRAP_ENABLED = 'false'
    # Clave maestra AES-256 ALEATORIA solo en memoria de esta prueba (carpeta 8p cifra credenciales de servicio sinteticas en la base desechable; no es la clave del laboratorio)
    $bk = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bk); $env:INCIDESEC_CREDENCIALES_CLAVE = [Convert]::ToBase64String($bk)
    # Carpeta 8q: una notificacion IN_APP del administrador A como FIXTURE SQL en ESTA base desechable. La regla SENAL_RELEVANTE necesita senales Wazuh de un agente aprobado (PULL real) y
    # esta cubierta por NotificacionesIT; aqui solo se comprueban la lectura, el aislamiento y el marcado como leida de una notificacion existente.
    Sql $base "INSERT INTO notificaciones (organizacion_id, usuario_destino_id, tipo, canal, idempotencia_clave, contenido) SELECT u.organizacion_id, u.id, 'OTRA', 'IN_APP', 'NEWMAN:fixture:' || u.id, jsonb_build_object('subtipo', 'SENAL_RELEVANTE', 'prioridad', 'MEDIA', 'titulo', 'Notificacion de prueba sembrada para Newman (fixture SQL)', 'permiso', 'SENALES_LEER', 'regla', 'fixture-newman') FROM usuarios u WHERE u.correo = '$cA'" | Out-Null
    # -IA: FastAPI real del proyecto (venv ya existente, sin modelo: resumen y similares funcionan; clasificacion responde 503 MODELO_NO_DISPONIBLE) en 127.0.0.1:18095 con token aleatorio
    $procesoIA = $null
    if ($IA) {
        $py = Join-Path $env:LOCALAPPDATA 'IncideSec\venv-ia\Scripts\python.exe'
        if (-not (Test-Path $py)) { throw "no existe el venv de IA del proyecto: $py (no se crea otro)" }
        if (Get-NetTCPConnection -LocalPort 18095 -State Listen -ErrorAction SilentlyContinue) { throw 'el puerto 18095 esta en uso' }
        $tokenIA = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
        $env:INCIDESEC_IA_TOKEN = $tokenIA; $env:INCIDESEC_IA_HABILITADA = 'true'; $env:INCIDESEC_IA_URL = 'http://127.0.0.1:18095'
        # Evaluacion preentrega REAL (carpeta 8s): IA1 con el modelo operativo ya existente (propio-asistido-multiclase-1, BORRADOR) en ESTE FastAPI aislado; el planificador del servidor aislado procesa
        # las evaluaciones (permitir-modelo-no-validado solo vale con el perfil test). No toca el escenario manual ni activa ningun modelo operativo.
        $modeloCorreo = Join-Path $env:LOCALAPPDATA 'IncideSec\datos-ia\experimentos\propio_humano_v1\dataset_asistido_v1\corrida_1\modelo'
        if (Test-Path (Join-Path $modeloCorreo 'modelo.joblib')) {
            $env:INCIDESEC_IA_CORREO_MODO = 'multiclase'; $env:INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR = $modeloCorreo
            $env:INCIDESEC_CORREO_EVALUACION_HABILITADA = 'true'; $env:INCIDESEC_CORREO_EVALUACION_PERMITIR_MODELO_NO_VALIDADO = 'true'; $env:INCIDESEC_PLANIFICADOR_HABILITADO = 'true'
        } else { Write-Host '   (sin modelo de correo local: la evaluacion preentrega no se habilita)' }
        $procesoIA = Start-Process $py -ArgumentList @('-m', 'uvicorn', 'servicio.app:app', '--host', '127.0.0.1', '--port', '18095') -WorkingDirectory (Join-Path $repo 'ia') -RedirectStandardOutput (Join-Path $salida 'ia.out.log') -RedirectStandardError (Join-Path $salida 'ia.err.log') -WindowStyle Hidden -PassThru
        for ($i = 0; $i -lt 40 -and -not (Get-NetTCPConnection -LocalPort 18095 -State Listen -ErrorAction SilentlyContinue); $i++) { Start-Sleep 1 }
        if (-not (Get-NetTCPConnection -LocalPort 18095 -State Listen -ErrorAction SilentlyContinue)) { throw "FastAPI no arranco (ver $(Join-Path $salida 'ia.err.log'))" }
        Write-Host '   FastAPI aislado en 127.0.0.1:18095'
    }
    # asistente.spec.ts con INCIDESEC_E2E_LLM=real: el servidor aislado usa el Ollama LOCAL (127.0.0.1:11434, qwen2.5:7b-instruct) y la IA habilitada con un token aleatorio (sin FastAPI: solo el chat).
    if ($env:INCIDESEC_E2E_LLM -eq 'real') {
        $env:INCIDESEC_IA_HABILITADA = 'true'; $env:INCIDESEC_IA_TOKEN = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
        $env:INCIDESEC_LLM_HABILITADO = 'true'; $env:INCIDESEC_LLM_MODELO = 'qwen2.5:7b-instruct'
    }
    if ($Plataforma) {   # e2e/plataforma.spec.ts: plano SUPERADMIN habilitado, SUPERADMIN de arranque en ESTA base desechable (se elimina con ella) y Mailpit LOCAL para las invitaciones
        & (Join-Path $PSScriptRoot 'mailpit-lab.ps1') Iniciar | Out-Null
        $platClave = Clave
        $env:INCIDESEC_PLATAFORMA_HABILITADA = 'true'; $env:INCIDESEC_PLATAFORMA_URL_PUBLICA = $origenFront
        $env:INCIDESEC_PLATAFORMA_BOOTSTRAP = 'true'; $env:INCIDESEC_PLATAFORMA_BOOTSTRAP_CORREO = 'superadmin-e2e@plataforma.example'; $env:INCIDESEC_PLATAFORMA_BOOTSTRAP_PASSWORD = $platClave
        $env:INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE = 'true'; $env:SPRING_MAIL_HOST = 'localhost'; $env:SPRING_MAIL_PORT = '1025'
        $env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH = 'false'; $env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_TRUST = 'localhost'; $env:INCIDESEC_MFA_CAPTURA_LOCAL = 'true'
    }
    if ($Totp -or $Playwright) {
        function Clave32 { $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b) }
        $env:INCIDESEC_MFA_SECRET = Clave32; $env:INCIDESEC_MFA_TOTP_KEY = Clave32; $env:INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE = 'true'   # solo en este proceso y su servidor
    }
    Arrancar
    Write-Host "   servidor aislado en http://localhost:$Puerto"
    if ($Totp -or $Playwright) {   # la politica de la organizacion A debe PERMITIR TOTP (por defecto no lo permite): se cambia por la API con la contrasena del administrador
        $tk = Invoke-RestMethod "http://localhost:$Puerto/api/auth/login" -Method Post -ContentType 'application/json' -Headers @{ 'X-Incidesec-Token-Mode' = 'body' } -Body (@{ dominio = $dA; correo = $cA; password = $claveA } | ConvertTo-Json)
        $h = @{ Authorization = "Bearer $($tk.accessToken)" }
        $pol = Invoke-RestMethod "http://localhost:$Puerto/api/seguridad/politica" -Headers $h
        $cuerpo = @{}; foreach ($k in 'rotacionHabilitada', 'rotacionIntervaloValor', 'rotacionIntervaloUnidad', 'longitudMinima', 'exigirMayusculas', 'exigirMinusculas', 'exigirNumeros', 'exigirSimbolos', 'bloquearReutilizacion', 'historialCantidad', 'mfaObligatorio', 'correoOtpPermitido') { $cuerpo[$k] = $pol.$k }
        $cuerpo.totpPermitido = $true; $cuerpo.passwordActual = $claveA
        Invoke-RestMethod "http://localhost:$Puerto/api/seguridad/politica" -Method Put -ContentType 'application/json' -Headers $h -Body ($cuerpo | ConvertTo-Json) | Out-Null
        Invoke-RestMethod "http://localhost:$Puerto/api/auth/logout" -Method Post -Headers $h -ErrorAction SilentlyContinue | Out-Null
        Write-Host '   politica de la organizacion A: TOTP permitido'
    }

    if (-not $SinNewman) {
    Write-Host "== 4. Newman $NEWMAN_VERSION"
    $vals = @(@{ key = 'baseUrl'; value = "http://localhost:$Puerto" }, @{ key = 'dominio'; value = $dA }, @{ key = 'correo'; value = $cA }, @{ key = 'password'; value = $claveA },
        @{ key = 'dominioB'; value = $dB }, @{ key = 'correoB'; value = $cB }, @{ key = 'passwordB'; value = $claveB }, @{ key = 'correoSinPermisos'; value = $cSP }, @{ key = 'passwordSinPermisos'; value = $claveSP },
        @{ key = 'passwordActual'; value = $claveA }, @{ key = 'passwordNueva'; value = (Clave) })
    @{ name = 'newman-aislado'; values = $vals } | ConvertTo-Json -Depth 5 | Set-Content -Encoding UTF8 $envNewman
    # Copia temporal de la coleccion (cookies desactivadas por peticion y archivos sinteticos para las subidas): ver newman-preparar-coleccion.js
    $col = Join-Path $salida 'coleccion.tmp.json'
    & node (Join-Path $PSScriptRoot 'newman-preparar-coleccion.js') (Join-Path $backend 'postman\IncideSec.postman_collection.json') $col $salida
    if ($Totp -or $Playwright) {   # S100: «totpDisponible» es una VARIABLE DE COLECCION (pm.collectionVariables): se fija en la COPIA temporal (la coleccion del repositorio no se toca)
        $j = Get-Content -Raw -Encoding UTF8 $col | ConvertFrom-Json
        foreach ($v in $j.variable) { if ($v.key -eq 'totpDisponible') { $v.value = 'true' } }
        $j | ConvertTo-Json -Depth 100 | Set-Content -Encoding UTF8 $col
    }
    if ($LASTEXITCODE -ne 0) { throw 'no se pudo preparar la coleccion' }
    $args = @($newmanJs, 'run', $col, '-e', $envNewman, '--reporters', 'cli,json', '--reporter-json-export', (Join-Path $salida 'newman.json'), '--delay-request', '10', '--timeout-request', '20000', '--color', 'off', '--working-dir', $salida)
    foreach ($c in $Carpetas) { $args += @('--folder', $c) }
    $ErrorActionPreference = 'Continue'
    & node @args *> (Join-Path $salida 'newman.cli.txt')
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    Write-Host "   newman termino con codigo $codigo; informe en $salida"
    }
    if ($Playwright) {
        Write-Host "== 5. Playwright contra el servidor aislado ($($Playwright -join ', '))"
        $puertoFront = ([uri]$origenFront).Port
        if (Get-NetTCPConnection -LocalPort $puertoFront -State Listen -ErrorAction SilentlyContinue) { throw "el puerto $puertoFront esta en uso: Vite lo reutilizaria apuntando a otro backend. Use otro con INCIDESEC_E2E_URL_FRONT (no se toca un servidor ajeno)." }
        $procVite = $null
        if ($env:INCIDESEC_E2E_URL_FRONT) {   # Vite propio, en su puerto, con el proxy al backend aislado
            $env:VITE_API_PROXY = "http://localhost:$Puerto"
            $procVite = Start-Process 'cmd.exe' -ArgumentList '/c', "cd /d `"$(Join-Path $repo 'frontend')`" && pnpm exec vite --port $puertoFront --strictPort" -RedirectStandardOutput (Join-Path $salida 'vite.out.log') -RedirectStandardError (Join-Path $salida 'vite.err.log') -WindowStyle Hidden -PassThru
            $listo = $false; 1..60 | ForEach-Object { if (-not $listo) { try { $listo = (Invoke-WebRequest "$origenFront/" -UseBasicParsing -TimeoutSec 2).StatusCode -eq 200 } catch { Start-Sleep 1 } } }
            if (-not $listo) { throw 'el Vite propio no respondio' }
        }
        if ($SembrarE2E) {   # cuentas de real/asistente/plataforma en ESTA base desechable (la misma del servidor); el archivo con contrasenas se borra al final
            $env:INCIDESEC_E2E_CUENTAS = Join-Path $salida 'cuentas-e2e.json'
            Write-Host '   sembrando cuentas E2E (SemillaE2E) en la base desechable'
            Push-Location $backend
            try { $ErrorActionPreference = 'Continue'; & mvn -B -ntp verify -Pintegracion '-Dit.test=SemillaE2E' '-DfailIfNoSpecifiedTests=false' '-Dsurefire.failIfNoSpecifiedTests=false' *> (Join-Path $salida 'semilla-e2e.log'); $cs = $LASTEXITCODE; $ErrorActionPreference = 'Stop' } finally { Pop-Location }
            if ($cs -ne 0 -or -not (Test-Path $env:INCIDESEC_E2E_CUENTAS)) { throw "SemillaE2E fallo (codigo $cs); ver $(Join-Path $salida 'semilla-e2e.log')" }
        }
        if ($Plataforma) { $env:INCIDESEC_E2E_PLATAFORMA = '1'; $env:INCIDESEC_E2E_PLAT_CORREO = 'superadmin-e2e@plataforma.example'; $env:INCIDESEC_E2E_PLAT_PASSWORD = $platClave }
        $env:INCIDESEC_E2E_DOMINIO = $dA; $env:INCIDESEC_E2E_CORREO = $cA; $env:INCIDESEC_E2E_PASSWORD = $claveA; $env:INCIDESEC_E2E_URL_BACKEND = "http://localhost:$Puerto"
        Push-Location (Join-Path $repo 'frontend')
        try { $ErrorActionPreference = 'Continue'; & pnpm exec playwright test @Playwright *> (Join-Path $salida 'playwright.txt'); $codigoPw = $LASTEXITCODE; $ErrorActionPreference = 'Stop' } finally { Pop-Location
            if ($procVite) { Detener-Proceso $procVite; Get-NetTCPConnection -LocalPort $puertoFront -State Listen -ErrorAction SilentlyContinue | ForEach-Object { & taskkill.exe /PID $_.OwningProcess /T /F *> $null } }   # solo NUESTRO puerto
            Remove-Item Env:VITE_API_PROXY -ErrorAction SilentlyContinue }
        Write-Host "   playwright termino con codigo $codigoPw; salida en $(Join-Path $salida 'playwright.txt')"
    }
} finally {
    Detener-Proceso $proceso
    if ($procesoIA) { Stop-Process -Id $procesoIA.Id -Force -ErrorAction SilentlyContinue }
    Remove-Item Env:INCIDESEC_IA_URL -ErrorAction SilentlyContinue
    Remove-Item Env:INCIDESEC_CREDENCIALES_CLAVE -ErrorAction SilentlyContinue
    Remove-Item Env:INCIDESEC_IA_CORREO_MODO, Env:INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR, Env:INCIDESEC_CORREO_EVALUACION_HABILITADA, Env:INCIDESEC_CORREO_EVALUACION_PERMITIR_MODELO_NO_VALIDADO, Env:INCIDESEC_PLANIFICADOR_HABILITADO -ErrorAction SilentlyContinue
    if ($Plataforma) { & (Join-Path $PSScriptRoot 'mailpit-lab.ps1') Detener | Out-Null; Remove-Item Env:INCIDESEC_PLATAFORMA_HABILITADA, Env:INCIDESEC_PLATAFORMA_URL_PUBLICA, Env:INCIDESEC_PLATAFORMA_BOOTSTRAP, Env:INCIDESEC_PLATAFORMA_BOOTSTRAP_CORREO, Env:INCIDESEC_PLATAFORMA_BOOTSTRAP_PASSWORD, Env:INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE, Env:SPRING_MAIL_HOST, Env:SPRING_MAIL_PORT, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH, Env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_TRUST, Env:INCIDESEC_MFA_CAPTURA_LOCAL, Env:INCIDESEC_E2E_PLATAFORMA, Env:INCIDESEC_E2E_PLAT_CORREO, Env:INCIDESEC_E2E_PLAT_PASSWORD -ErrorAction SilentlyContinue }
    Remove-Item (Join-Path $salida 'cuentas-e2e.json') -ErrorAction SilentlyContinue; Remove-Item Env:INCIDESEC_E2E_CUENTAS, Env:INCIDESEC_IA_HABILITADA, Env:INCIDESEC_IA_TOKEN, Env:INCIDESEC_LLM_HABILITADO, Env:INCIDESEC_LLM_MODELO -ErrorAction SilentlyContinue
    Remove-Item $envNewman, (Join-Path $salida 'coleccion.tmp.json'), (Join-Path $salida 'logo-sintetico.png'), (Join-Path $salida 'evidencia-sintetica.txt') -ErrorAction SilentlyContinue   # contiene las contrasenas aleatorias de esta ejecucion
    foreach ($n in $guardadas.Keys) { if ($guardadas[$n]) { [Environment]::SetEnvironmentVariable($n, $guardadas[$n]) } }
    foreach ($n in 'INCIDESEC_E2E_DOMINIO', 'INCIDESEC_E2E_CORREO', 'INCIDESEC_E2E_PASSWORD', 'INCIDESEC_E2E_URL_BACKEND', 'INCIDESEC_MFA_SECRET', 'INCIDESEC_MFA_TOTP_KEY', 'INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE', 'INCIDESEC_SESION_COOKIE_SECURE', 'INCIDESEC_SESION_MODO_LOCAL', 'INCIDESEC_CORS_ORIGINS', 'INCIDESEC_LOGO_DIR', 'INCIDESEC_EVIDENCIAS_DIR', 'INCIDESEC_BOOTSTRAP_ENABLED') { Remove-Item "Env:$n" -ErrorAction SilentlyContinue }
    if ($creada -and -not $Conservar) { Start-Sleep 3; Sql 'postgres' "DROP DATABASE `"$base`"" | Out-Null; Write-Host "   base $base eliminada" }
    Remove-Item Env:PGPASSWORD, Env:PGOPTIONS -ErrorAction SilentlyContinue
}
