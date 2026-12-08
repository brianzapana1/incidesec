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
  -ConRetencionPorPolitica (S99): activa incidesec.correo.evaluacion.retencion-por-politica-decide=true (variable INCIDESEC_CORREO_EVALUACION_RETENCION_POR_POLITICA_DECIDE) SOLO si la base ya
     tiene V14 (evaluaciones_correo_check3 menciona POLITICA_RETENER); si no, ABORTA antes de tocar nada. Sin el interruptor la propiedad queda en su valor por defecto (false).
  -JarExistente <ruta> (S100, RECUPERACION): no compila; relanza el backend con ese JAR ya existente en ejecucion\ (p. ej. el anterior). Los esquemas V13/V14 son ADITIVOS: el JAR anterior
     sigue funcionando con la base ya migrada. Ejemplo: .\backend\scripts\escenario-actualizar.ps1 -SinRespaldo -JarExistente $env:LOCALAPPDATA\IncideSec\ejecucion\backend-2226f40aec086f0e.jar
  No toca Incidesec_test ni incidesec_dev, no mata procesos ajenos, no ejecuta migraciones salvo -ConV12. Retroceso: relanzar el JAR anterior (carpeta ejecucion\).
#>
param([switch]$ConV12, [switch]$SinRespaldo, [switch]$BootstrapSuperadmin, [switch]$ConRetencionPorPolitica, [switch]$ConEntregaPrivadaMfa, [string]$JarExistente)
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

if ($ConRetencionPorPolitica -and (Q "SELECT pg_get_constraintdef(oid) LIKE '%POLITICA_RETENER%' FROM pg_constraint WHERE conname = 'evaluaciones_correo_check3'") -ne 't') {
    throw "-ConRetencionPorPolitica exige V14 en la base $db (evaluaciones_correo_check3 no admite POLITICA_RETENER). No se hizo ningun cambio."
}
$dueno = (Get-NetTCPConnection -State Listen -LocalPort 18090 -ErrorAction SilentlyContinue).OwningProcess   # sin dueño: el backend ya se detuvo (p. ej. matado desde una consola elevada) y solo se relanza
$proc = if ($dueno) { Get-CimInstance Win32_Process -Filter "ProcessId=$dueno" }
# S100: si la linea de comandos es ILEGIBLE (proceso de otra sesion/elevado) se acepta solo si es hijo del PID registrado en estado.json (el del escenario); un 18090 de otro dueño sigue rechazado
$esDelEscenario = if ($proc.CommandLine) { $proc.CommandLine -match 'server\.port=18090' -and $proc.CommandLine -match 'ejecucion' } else { $proc.ParentProcessId -eq $st.pids.backend -or $dueno -eq $st.pids.backend }
if ($dueno -and -not $esDelEscenario) { throw "El 18090 no es el backend del escenario (linea de comandos: '$($proc.CommandLine)', PID $dueno, padre $($proc.ParentProcessId), registrado $($st.pids.backend))." }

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

if ($JarExistente) {
    $jar = (Resolve-Path -LiteralPath $JarExistente).Path
    if ($jar -notmatch 'IncideSec\\ejecucion\\backend-[0-9a-f]{16}\.jar$') { throw '-JarExistente debe ser un JAR de %LOCALAPPDATA%\IncideSec\ejecucion\backend-<huella>.jar' }
    $motivo = Test-JarEjecutable $jar; if ($motivo) { throw "JAR no ejecutable: $motivo" }
    Write-Host "RECUPERACION: se usa el JAR existente $(Split-Path $jar -Leaf) (sin compilar)"
} else {
$build = Join-Path $env:LOCALAPPDATA 'IncideSec\build-aislado'; New-Item -ItemType Directory -Force $build | Out-Null
Push-Location $backend; try { & mvn -B -ntp -q -DskipTests package "-Dincidesec.build.dir=$build"; if ($LASTEXITCODE -ne 0) { throw 'mvn package fallo' } } finally { Pop-Location }
$jarBuild = Join-Path $build 'backend-0.0.1-SNAPSHOT.jar'
$motivo = Test-JarEjecutable $jarBuild; if ($motivo) { throw "JAR no ejecutable: $motivo" }
$jar = Copiar-JarDeEjecucion $jarBuild
}
# S99: trazabilidad JAR -> commit (la huella SHA-256 ya esta en el nombre del JAR)
if (-not $JarExistente) { "commit=$((& git -C $backend rev-parse HEAD).Trim())`nsha256=$((Get-FileHash $jar -Algorithm SHA256).Hash)`ncompilado=$(Get-Date -Format s)" | Set-Content (Join-Path (Split-Path $jar -Parent) ((Split-Path $jar -Leaf) + '.commit.txt')) -Encoding ASCII }

$kf = Join-Path $dir 'clave-cifrado.txt'
if (-not (Test-Path $kf)) {
    $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
    [Convert]::ToBase64String($b) | Set-Content -Encoding ASCII $kf; & icacls.exe $kf /inheritance:r /grant:r "$($env:USERNAME):(R,W)" *> $null
}
Copy-Item (Join-Path $dir 'backend.out.log') (Join-Path $dir "anteriores\backend.out.$(Get-Date -Format yyyyMMdd-HHmmss).log") -ErrorAction SilentlyContinue
$arbol = if (-not $dueno) { $null } elseif ($proc.ParentProcessId -eq $st.pids.backend) { $proc.ParentProcessId } else { $dueno }
$eap = $ErrorActionPreference; $ErrorActionPreference = 'Continue'; if ($arbol) { & taskkill.exe /PID $arbol /T /F *> $null }; $ErrorActionPreference = $eap; Start-Sleep 3   # un hijo ya muerto hace que taskkill escriba en stderr: no debe abortar con 'Stop'
if (Get-NetTCPConnection -State Listen -LocalPort 18090 -ErrorAction SilentlyContinue) { throw 'el 18090 sigue ocupado' }

. (Join-Path $PSScriptRoot 'escenario-entorno.ps1')
$e = Obtener-EntornoBackendEscenario -Dir $dir -Base $db   # unico entorno del backend (incluye Wazuh, TOTP y correo saliente cuando estan configurados)
# -BootstrapSuperadmin: crea el PRIMER SUPERADMIN (solo si aun no hay ninguno; la cuenta nace PENDIENTE_MFA y no puede entrar hasta inscribir TOTP y cambiar la contrasena).
# El correo y la contrasena TEMPORAL los escribe el propietario aqui (sin eco, solo en memoria del proceso del backend; no se guardan ni se imprimen).
if ($BootstrapSuperadmin) {
    if (-not $e.ContainsKey('INCIDESEC_PLATAFORMA_HABILITADA')) { throw 'La plataforma no esta habilitada (falta TOTP: mfa-lab.ps1 Cargar).' }
    if ((Q 'SELECT count(*) FROM administradores_plataforma') -ne '0') { Write-Host 'Ya existe un administrador de plataforma: el bootstrap no crea otro (si no recuerda su cuenta, use la recuperacion autorizada).' -ForegroundColor Yellow }
    else {
        $correo = (Read-Host 'Correo del SUPERADMIN (el suyo)').Trim()
        if ($correo -notmatch '^[^@\s]+@[^@\s]+\.[^@\s]+$') { throw 'Correo no valido.' }
        $a = Read-Host 'Contrasena TEMPORAL (minimo 15 caracteres; la cambiara al primer ingreso)' -AsSecureString; $b = Read-Host 'Repita la contrasena' -AsSecureString
        $pa = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($a)); $pb = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($b))
        if ($pa -cne $pb -or $pa.Length -lt 15) { throw 'Las contrasenas no coinciden o tienen menos de 15 caracteres.' }
        $e.INCIDESEC_PLATAFORMA_BOOTSTRAP = 'true'; $e.INCIDESEC_PLATAFORMA_BOOTSTRAP_CORREO = $correo; $e.INCIDESEC_PLATAFORMA_BOOTSTRAP_PASSWORD = $pa
        $pa = $null; $pb = $null
    }
}
if ($ConRetencionPorPolitica) { $e.INCIDESEC_CORREO_EVALUACION_RETENCION_POR_POLITICA_DECIDE = 'true'; Write-Host 'retencion-por-politica-decide = true (V14 verificada en la base)' }
# S101: el OTP de cuentas @laboratorio-*.test (que Gmail no entrega) viaja por el SMTP propio (tunel 127.0.0.1:2530) hasta su buzon Dovecot. Requiere el reenvio 2530 activo.
if ($ConEntregaPrivadaMfa) {
    $doms = (Q "SELECT string_agg(DISTINCT lower(split_part(correo,'@',2)), ',') FROM usuarios WHERE deleted_at IS NULL AND split_part(correo,'@',2) ~ '\.test$'")
    if ($doms) { $e.INCIDESEC_MFA_ENTREGA_PRIVADA_DOMINIOS = $doms; $e.INCIDESEC_MFA_ENTREGA_PRIVADA_HOST = '127.0.0.1'; $e.INCIDESEC_MFA_ENTREGA_PRIVADA_PUERTO = '2530'; Write-Host "entrega privada del OTP por el SMTP propio para: $doms" }
    else { Write-Host 'Sin usuarios con dominio .test: entrega privada del OTP no necesaria.' }
}
foreach ($k in $e.Keys) { Set-Item "Env:$k" $e[$k] }
try {
    $p = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$jar`"", '--spring.profiles.active=test', '--server.port=18090') -RedirectStandardOutput (Join-Path $dir 'backend.out.log') -RedirectStandardError (Join-Path $dir 'backend.err.log') -WindowStyle Hidden -PassThru
    $st.pids.backend = $p.Id; $st | ConvertTo-Json -Depth 5 | Set-Content (Join-Path $dir 'estado.json')
    Esperar-Servidor $p 18090 (Join-Path $dir 'backend.out.log') (Join-Path $dir 'backend.err.log') 120
} finally { foreach ($k in $e.Keys) { Remove-Item "Env:$k" -ErrorAction SilentlyContinue } }
Write-Host "backend actualizado: pid $($p.Id), $(Split-Path $jar -Leaf), HTTP $((Http-Estado 'http://127.0.0.1:18090/api/auth/me').Codigo)"
