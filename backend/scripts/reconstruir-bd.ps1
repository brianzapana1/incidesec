<#
.SYNOPSIS
  Prueba REAL de reconstruccion de IncideSec desde una base PostgreSQL VACIA y DESECHABLE (no toca Incidesec_test ni incidesec_dev).

.DESCRIPTION
  1. Crea una base nueva incidesec_recon_<8 caracteres aleatorios> (falla si existe) y anota su OID.
  2. Aplica, en orden: backend/sql/historico/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql (47 tablas), backend/sql/propuestas/V8__control_gateway_correo.sql
     (48), backend/sql/reconstruccion/01_DATOS_MAESTROS.sql (catalogo de permisos) y V9 (liberacion directa).
  3. Comprueba el catalogo (tablas, columnas, FK, indices, triggers, funciones), los componentes de H-13/H-14 y lo compara con Incidesec_test (solo lectura).
  4. Ejecuta PlataformaBdTemporalIT contra la base nueva: bootstrap del SUPERADMIN, inscripcion TOTP, alta de organizacion, invitacion, activacion
     del administrador y aislamiento (servicios reales; cifrado y limitador dobles).
  5. Arranca el JAR real contra la base nueva con el bootstrap de organizacion (contrasenas aleatorias de un solo uso, nunca impresas) y comprueba
     por HTTP: login con la cookie HttpOnly, /api/auth/me con los 37 permisos, rechazo de contrasena incorrecta, aislamiento entre dos
     organizaciones y que repetir el bootstrap no cambia la contrasena ni duplica el administrador.
  6. Detiene el JAR y BORRA la base solo si su OID es el anotado (salvo -Conservar). Escribe un informe sin secretos.

  Requisitos: INCIDESEC_TEST_DB_USER e INCIDESEC_TEST_DB_PASSWORD (cargar con .\scripts\entorno-pruebas.ps1), un usuario con CREATEDB, JAR del
  build aislado (mvn -Dincidesec.build.dir=%LOCALAPPDATA%\IncideSec\build-aislado -DskipTests package) o -Jar.
  Uso (desde backend\):  .\scripts\reconstruir-bd.ps1 [-Puerto 18082] [-Conservar] [-SinJar]
#>
#  -CarpetaFinal: en el paso 2 aplica backend\sql\historico\BASE DE DATOS FINAL 48 TABLAS\01_ESQUEMA_COMPLETO.sql y 02_DATOS_MAESTROS.sql (en lugar de 47 + V8 + maestros).
#  -BdFinal: aplica la estructura OFICIAL backend\sql\propuestas\BD FINAL\01_ESQUEMA_COMPLETO.sql y 02_DATOS_INICIALES.sql (49 tablas, V1 a V10)
#            y espera el catalogo 49/596/126/157/33/13 con 37 permisos y cero diferencias con Incidesec_test.
param([string]$PgBin = 'D:\Program Files\bin', [int]$Puerto = 18082, [switch]$Conservar, [switch]$SinJar, [string]$Jar, [switch]$CarpetaFinal, [switch]$BdFinal)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$repo = Split-Path $backend -Parent
. (Join-Path $PSScriptRoot 'jar.ps1')
. (Join-Path $PSScriptRoot 'almacen.ps1')
$psql = Join-Path $PgBin 'psql.exe'
$informeDir = Join-Path $env:LOCALAPPDATA 'IncideSec\reconstruccion'
New-Item -ItemType Directory -Force $informeDir | Out-Null
$letras = 'abcdefghijklmnopqrstuvwxyz0123456789'
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
function Aleatorio([int]$n, [string]$alfabeto) {
    $b = New-Object byte[] $n; $rng.GetBytes($b)
    -join ($b | ForEach-Object { $alfabeto[$_ % $alfabeto.Length] })
}
$base = 'incidesec_recon_' + (Aleatorio 8 $letras)
$informe = Join-Path $informeDir "$base.txt"
$fallos = New-Object System.Collections.Generic.List[string]
function Linea($t) { Write-Host $t; Add-Content -LiteralPath $informe -Value $t -Encoding UTF8 }
function Ok($t) { Linea "OK    $t" }
function Falla($t) { Linea "FALLA $t"; $script:fallos.Add($t) }
function Sql([string]$db, [string]$consulta) { (& $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -A -t -v ON_ERROR_STOP=1 -c $consulta) }
function Archivo([string]$db, [string]$ruta) {
    $ErrorActionPreference = 'Continue'
    $salida = & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -v ON_ERROR_STOP=1 -f $ruta 2>&1 | ForEach-Object { "$_" }
    $c = $LASTEXITCODE; $ErrorActionPreference = 'Stop'
    if ($c -ne 0) { throw "psql fallo ($c) en $ruta`n$(($salida | Select-Object -Last 5) -join "`n")" }
    return ($salida | Where-Object { $_ -match 'NOTICE' }) -join ' '
}
$CATALOGO = @"
SELECT (SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind IN ('r','p')) || '/' ||
       (SELECT count(*) FROM pg_attribute a JOIN pg_class k ON k.oid=a.attrelid WHERE k.relnamespace='public'::regnamespace AND k.relkind IN ('r','p') AND a.attnum>0 AND NOT a.attisdropped) || '/' ||
       (SELECT count(*) FROM pg_constraint WHERE connamespace='public'::regnamespace AND contype='f') || '/' ||
       (SELECT count(*) FROM pg_index x JOIN pg_class k ON k.oid=x.indrelid WHERE k.relnamespace='public'::regnamespace) || '/' ||
       (SELECT count(*) FROM pg_trigger x JOIN pg_class k ON k.oid=x.tgrelid WHERE k.relnamespace='public'::regnamespace AND NOT x.tgisinternal) || '/' ||
       (SELECT count(*) FROM pg_proc WHERE pronamespace='public'::regnamespace)
"@
$oid = $null; $proceso = $null; $secretos = @()
Set-Content -LiteralPath $informe -Value "Reconstruccion desde cero de IncideSec - $(Get-Date -Format s) - base $base (sin secretos)" -Encoding UTF8
try {
    foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta $n (cargue .\scripts\entorno-pruebas.ps1)." } }
    Exigir-Entorno-Spring-Limpio
    $env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
    Linea "== 1. Base nueva"
    if ($base -cnotmatch '^incidesec_recon_[a-z0-9]{8}$') { throw "nombre inesperado $base" }
    if ((Sql 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$base'") -ne '0') { throw "la base $base ya existe" }
    Sql 'postgres' "CREATE DATABASE $base" | Out-Null
    $oid = Sql 'postgres' "SELECT oid FROM pg_database WHERE datname = '$base'"
    Ok "creada $base (OID $oid); PostgreSQL $(Sql $base 'SHOW server_version')"

    Linea "== 2. Esquema y datos maestros"
    $esperado = '48/569/121/150/31/12'
    if ($BdFinal) {
        $oficial = Join-Path $backend 'sql\propuestas\BD FINAL'
        $maestros = Join-Path $oficial '02_DATOS_INICIALES.sql'
        $esperado = '49/596/126/157/33/13'
        Ok ("esquema OFICIAL 49 (BD FINAL): " + (Archivo $base (Join-Path $oficial '01_ESQUEMA_COMPLETO.sql')))
    } elseif ($CarpetaFinal) {
        $final = Join-Path $repo 'backend\sql\historico\BASE DE DATOS FINAL 48 TABLAS'
        $maestros = Join-Path $final '02_DATOS_MAESTROS.sql'
        Ok ("esquema completo 48 (carpeta final): " + (Archivo $base (Join-Path $final '01_ESQUEMA_COMPLETO.sql')))
    } else {
        $maestros = Join-Path $backend 'sql\reconstruccion\01_DATOS_MAESTROS.sql'
        Ok ("esquema 47: " + (Archivo $base (Join-Path $repo 'backend\sql\historico\IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql')))
        Ok ("V8: " + (Archivo $base (Join-Path $backend 'sql\propuestas\V8__control_gateway_correo.sql')))
    }
    Ok ("datos maestros: " + (Archivo $base $maestros))
    Ok ("datos maestros repetidos (idempotente): " + (Archivo $base $maestros))
    # V9 (liberacion directa) va DESPUES de los datos maestros y de ambos caminos de esquema: anade 3 columnas y el permiso CORREO_LIBERAR_DIRECTO (el catalogo pasa de 36 a 37)
    if (-not $BdFinal) { Ok ("V9: " + (Archivo $base (Join-Path $backend 'sql\propuestas\V9__liberacion_directa.sql'))) } # BD FINAL ya incluye V9 y V10

    Linea "== 3. Catalogo e integridad"
    $cat = Sql $base $CATALOGO
    if ($cat -eq $esperado) { Ok "catalogo tablas/columnas/FK/indices/triggers/funciones = $cat" } else { Falla "catalogo $cat (esperado $esperado)" }
    $perm = Sql $base 'SELECT count(*) FROM permisos'
    if ($perm -eq '37') { Ok 'permisos: 37' } else { Falla "permisos: $perm" }
    $h = Sql $base "SELECT (to_regclass('public.ordenes_correo') IS NOT NULL) AND EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='credenciales_fuente' AND column_name='ambito') AND EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='trg_proteger_ordenes_correo')"
    if ($h -eq 't') { Ok 'H-13 (ordenes_correo y su trigger) y H-14 (credenciales_fuente.ambito) presentes' } else { Falla 'faltan estructuras de H-13/H-14' }
    $sinDatos = Sql $base "SELECT count(*) FROM usuarios"
    if ($sinDatos -eq '0') { Ok 'sin usuarios ni cuentas por defecto antes del bootstrap' } else { Falla "hay $sinDatos usuarios antes del bootstrap" }
    $extraer = Join-Path $backend 'sql\flyway\extraer_catalogo_SOLO_LECTURA.sql'
    $nuevo = & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $base -X -A -t -f $extraer
    $env:PGOPTIONS = '-c default_transaction_read_only=on'
    $test = & $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d Incidesec_test -X -A -t -f $extraer
    Remove-Item Env:PGOPTIONS
    $dif = @(Compare-Object $nuevo $test)
    Linea "      diferencias de catalogo con Incidesec_test: $($dif.Count) lineas (con -BdFinal se esperan solo diferencias de forma: attnum por columnas borradas en Incidesec_test, CHECK/indices re-deparseados por PostgreSQL al restaurar un volcado y CR de fin de linea en 2 funciones; sin -BdFinal, las de V3)"
    # <= solo en la base nueva; => solo en Incidesec_test. Todas al informe: se analizan, no se ocultan.
    $dif | Sort-Object { $_.InputObject } | ForEach-Object { Linea "        $($_.SideIndicator) $($_.InputObject)" }

    Linea "== 4. SUPERADMIN, organizacion e invitacion (PlataformaBdTemporalIT contra la base nueva)"
    $env:INCIDESEC_PLATAFORMA_TMP_URL = "jdbc:postgresql://localhost:5432/$base"
    $build = Join-Path $env:LOCALAPPDATA 'IncideSec\build-aislado'
    $log = Join-Path $informeDir "$base-plataforma.log"
    $ErrorActionPreference = 'Continue'
    & mvn -B -ntp -f (Join-Path $backend 'pom.xml') verify -Pintegracion "-Dincidesec.build.dir=$build" '-Dit.test=PlataformaBdTemporalIT' *> $log
    $ErrorActionPreference = 'Stop'
    Remove-Item Env:INCIDESEC_PLATAFORMA_TMP_URL
    $r = Select-String -Path $log -Pattern 'Tests run: \d+, Failures: \d+, Errors: \d+, Skipped: \d+, Time' | Select-Object -Last 1
    if ($r -and $r.Line -match 'Tests run: (\d+), Failures: 0, Errors: 0, Skipped: 0' -and [int]$Matches[1] -gt 0) { Ok "PlataformaBdTemporalIT: $($r.Line -replace '^.*(Tests run: [^-]*).*$','$1')" }
    else { Falla "PlataformaBdTemporalIT: $(if ($r) { $r.Line } else { 'sin resultado' }) (log: $log)" }

    if ($SinJar) { Linea '== 5. JAR real: NO EJECUTADO (-SinJar)' }
    else {
        Linea "== 5. JAR real contra la base nueva: bootstrap de organizacion y login HTTP"
        if (-not $Jar) { $Jar = Join-Path $build 'backend-0.0.1-SNAPSHOT.jar' }
        if (Test-JarEjecutable $Jar) { throw "JAR no ejecutable: $Jar (construya el build aislado)" }
        $ejecucion = Copiar-JarDeEjecucion $Jar
        if (Get-NetTCPConnection -LocalPort $Puerto -State Listen -ErrorAction SilentlyContinue) { throw "el puerto $Puerto esta en uso" }
        $simbolos = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
        function Clave { 'Rc-' + (Aleatorio 22 $simbolos) + '-9aZ!' }
        $claveA = Clave; $claveB = Clave; $claveOtra = Clave; $secretos = @($claveA, $claveB, $claveOtra)
        $origen = 'http://localhost:5173'
        $env:INCIDESEC_DB_URL = "jdbc:postgresql://localhost:5432/$base"; $env:INCIDESEC_DB_USER = $env:INCIDESEC_TEST_DB_USER; $env:INCIDESEC_DB_PASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
        $env:INCIDESEC_SESION_COOKIE_SECURE = 'false'; $env:INCIDESEC_SESION_MODO_LOCAL = 'true'; $env:INCIDESEC_CORS_ORIGINS = $origen
        Preparar-Almacen $PSScriptRoot | Out-Null
        function Arrancar($etiqueta, $dominio, $correo, $clave) {
            $env:INCIDESEC_BOOTSTRAP_ENABLED = 'true'; $env:INCIDESEC_BOOTSTRAP_ORG_DOMINIO = $dominio; $env:INCIDESEC_BOOTSTRAP_ORG_NOMBRE = "Reconstruccion $etiqueta"
            $env:INCIDESEC_BOOTSTRAP_ADMIN_CORREO = $correo; $env:INCIDESEC_BOOTSTRAP_ADMIN_PASSWORD = $clave
            $out = Join-Path $informeDir "$base-$etiqueta.out.log"; $err = Join-Path $informeDir "$base-$etiqueta.err.log"
            $p = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$ejecucion`"", "--server.port=$Puerto") -RedirectStandardOutput $out -RedirectStandardError $err -WindowStyle Hidden -PassThru
            try {
                Esperar-Servidor $p $Puerto $out $err 120
                for ($i = 0; $i -lt 60; $i++) { if (Select-String -Path $out -Pattern 'Bootstrap completado' -Quiet) { break }; Start-Sleep -Seconds 1 }
                $linea = Select-String -Path $out -Pattern 'Bootstrap completado.*' | Select-Object -Last 1
                if (-not $linea) { throw "el bootstrap $etiqueta no termino (log: $out)" }
                return @{ Proceso = $p; Bootstrap = ($linea.Matches[0].Value) }
            } catch { Detener-Proceso $p; throw } finally {
                foreach ($n in 'ENABLED', 'ORG_DOMINIO', 'ORG_NOMBRE', 'ADMIN_CORREO', 'ADMIN_PASSWORD') { Remove-Item "Env:INCIDESEC_BOOTSTRAP_$n" -ErrorAction SilentlyContinue }
            }
        }
        function Login($dominio, $correo, $clave, $galleta) {
            $cuerpo = Join-Path $env:TEMP "$base-login.json"
            [IO.File]::WriteAllText($cuerpo, (@{ dominio = $dominio; correo = $correo; password = $clave } | ConvertTo-Json -Compress))
            try { $codigo = & curl.exe -s -o NUL -w '%{http_code}' -c $galleta -H 'Content-Type: application/json' -H "Origin: $origen" --data-binary "@$cuerpo" "http://localhost:$Puerto/api/auth/login" }
            finally { Remove-Item $cuerpo -Force -ErrorAction SilentlyContinue }
            return [int]$codigo
        }
        function Obtener($ruta, $galleta) { $s = & curl.exe -s -b $galleta "http://localhost:$Puerto$ruta"; return ($s | ConvertFrom-Json) }
        $gA = Join-Path $env:TEMP "$base-a.cookies"; $gB = Join-Path $env:TEMP "$base-b.cookies"
        $da = 'recon-a.example'; $db = 'recon-b.example'; $ca = "admin@$da"; $cb = "admin@$db"
        $s = Arrancar 'a' $da $ca $claveA; $proceso = $s.Proceso
        Ok "JAR arrancado contra $base (HTTP 401 de IncideSec, proceso vivo); $($s.Bootstrap)"
        $c = Login $da $ca $claveA $gA
        if ($c -eq 200) { Ok 'login del administrador A con su contrasena: 200 (cookie de sesion HttpOnly)' } else { Falla "login A: HTTP $c" }
        $me = Obtener '/api/auth/me' $gA
        if (@($me.permisos).Count -eq 37) { Ok "/api/auth/me de A: 37 permisos (rol ADMIN con el catalogo completo, incluido CORREO_LIBERAR_DIRECTO de V9)" } else { Falla "/api/auth/me de A: $(@($me.permisos).Count) permisos" }
        $mal = Login $da $ca $claveOtra (Join-Path $env:TEMP "$base-x.cookies")
        if ($mal -eq 401) { Ok 'contrasena incorrecta: 401' } else { Falla "contrasena incorrecta: HTTP $mal" }
        Detener-Proceso $proceso; Start-Sleep -Seconds 2
        $s = Arrancar 'b' $db $cb $claveB; $proceso = $s.Proceso
        Ok "segunda organizacion: $($s.Bootstrap)"
        if ((Login $db $cb $claveB $gB) -eq 200) { Ok 'login del administrador B: 200' } else { Falla 'login B' }
        $ua = @(Obtener '/api/admin/usuarios' $gA | ForEach-Object { $_ } | ForEach-Object correo)
        $ub = @(Obtener '/api/admin/usuarios' $gB | ForEach-Object { $_ } | ForEach-Object correo)
        if ((@($ua) -join ',') -eq $ca -and (@($ub) -join ',') -eq $cb) { Ok 'aislamiento: cada administrador solo ve los usuarios de su organizacion' } else { Falla "aislamiento: A ve [$($ua -join ',')], B ve [$($ub -join ',')]" }
        Detener-Proceso $proceso; Start-Sleep -Seconds 2
        $s = Arrancar 'a2' $da $ca $claveOtra; $proceso = $s.Proceso
        if ($s.Bootstrap -match 'admin creado=false') { Ok "bootstrap repetido con otra contrasena: $($s.Bootstrap)" } else { Falla "bootstrap repetido: $($s.Bootstrap)" }
        if ((Login $da $ca $claveA (Join-Path $env:TEMP "$base-a2.cookies")) -eq 200 -and (Login $da $ca $claveOtra (Join-Path $env:TEMP "$base-a3.cookies")) -eq 401) {
            Ok 'repetir el bootstrap no cambia la contrasena: la original sigue valiendo y la nueva no'
        } else { Falla 'el bootstrap repetido altero la contrasena' }
        $n = Sql $base "SELECT count(*) FROM usuarios WHERE correo IN ('$ca', '$cb')"
        if ($n -eq '2') { Ok 'administradores de las dos organizaciones: 2 (el bootstrap repetido no duplica)' } else { Falla "administradores del bootstrap: $n" }
        Linea '      MFA por HTTP en esta base: NO EJECUTADO (TOTP solo con el perfil test; cubierto por PlataformaBdTemporalIT y MfaFuncionalIT)'
    }
} catch {
    Falla $_.Exception.Message
} finally {
    if ($proceso) { Detener-Proceso $proceso }
    foreach ($n in 'INCIDESEC_DB_URL', 'INCIDESEC_DB_USER', 'INCIDESEC_DB_PASSWORD', 'INCIDESEC_SESION_COOKIE_SECURE', 'INCIDESEC_SESION_MODO_LOCAL', 'INCIDESEC_CORS_ORIGINS') {
        Remove-Item "Env:$n" -ErrorAction SilentlyContinue
    }
    Get-ChildItem $env:TEMP -Filter "$base-*" -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue
    $secretos = $null; $claveA = $claveB = $claveOtra = $null
    if ($oid) {
        Start-Sleep -Seconds 2
        if ($Conservar) { Linea "== 6. Base CONSERVADA (-Conservar): $base (OID $oid)" }
        elseif ((Sql 'postgres' "SELECT oid FROM pg_database WHERE datname = '$base'") -eq $oid) {
            Sql 'postgres' "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '$base' AND pid <> pg_backend_pid()" | Out-Null
            Sql 'postgres' "DROP DATABASE $base" | Out-Null
            Linea "== 6. Base desechable $base eliminada (OID $oid verificado)"
        } else { Linea "== 6. NO se elimino: el OID de $base no coincide" }
    }
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
}
if ($fallos.Count -gt 0) { Linea "`nRECONSTRUCCION NO VERIFICADA: $($fallos.Count) fallo(s). Informe: $informe"; exit 1 }
Linea "`nRECONSTRUCCION VERIFICADA. Informe: $informe"
exit 0
