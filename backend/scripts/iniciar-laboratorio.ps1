<#
.SYNOPSIS
  Arranca el backend de IncideSec contra Incidesec_test (NUNCA incidesec_dev) para probarlo con Postman.

.DESCRIPTION
  1. Comprueba las variables INCIDESEC_TEST_DB_* y que la URL apunte exactamente a Incidesec_test.
  2. Configura la cookie de sesion en modo local (http://localhost, sin Secure; ya no hay JWT ni secreto de firma).
  3. Verifica por JDBC (solo lectura) que current_database() sea exactamente Incidesec_test.
  4. Con -Bootstrap: crea (de forma idempotente) dos organizaciones de laboratorio con su administrador y un
     usuario sin permisos. El bootstrap se ejecuta en un arranque aparte y se apaga antes del arranque final.
  5. Arranca Spring Boot con el bootstrap APAGADO.

  Las contrasenas se piden de forma oculta (o se toman de LAB_ADMIN_A_PASSWORD, LAB_ADMIN_B_PASSWORD y
  LAB_SINPERMISOS_PASSWORD si ya estan definidas). Nunca se imprimen ni se guardan en disco.
#>
param(
    [switch]$Bootstrap,
    [switch]$Reconstruir,
    [int]$Puerto = 8080,
    [string]$DominioA = 'lab-brian-a.example',
    [string]$DominioB = 'lab-brian-b.example'
)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$jar = Join-Path $backend 'target\backend-0.0.1-SNAPSHOT.jar'
$logDir = $env:TEMP
. (Join-Path $PSScriptRoot 'jar.ps1')   # Test-JarEjecutable, Asegurar-Jar, Esperar-Servidor

function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }

function Leer-Clave($variableEntorno, $etiqueta) {
    $valor = [Environment]::GetEnvironmentVariable($variableEntorno)
    if ($valor) { return $valor }
    $seguro = Read-Host "Contrasena para $etiqueta (minimo 12 caracteres)" -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($seguro)
    try { $v = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
    if ($v.Length -lt 12) { throw "La contrasena de $etiqueta debe tener al menos 12 caracteres." }
    return $v
}

function Parar-Servidor {
    # Solo el arbol del proceso que ESTE script inicio (nunca "lo que escuche en el puerto").
    Detener-Proceso $script:proceso
    Start-Sleep -Seconds 2
}

function Arrancar-Y-Esperar($etiqueta) {
    $out = Join-Path $logDir "incidesec-lab-$etiqueta.out.log"
    $err = Join-Path $logDir "incidesec-lab-$etiqueta.err.log"
    $script:proceso = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$script:jarEjecucion`"", '--spring.profiles.active=test', "--server.port=$Puerto") `
        -RedirectStandardOutput $out -RedirectStandardError $err -WindowStyle Hidden -PassThru
    # Solo vuelve cuando el proceso sigue vivo Y responde HTTP con el formato de IncideSec; falla si Java termina o si responde otro servicio.
    Esperar-Servidor $script:proceso $Puerto $out $err 120
    return $out
}

function Ejecutar-Bootstrap($dominio, $nombre, $correo, $clave) {
    $env:INCIDESEC_BOOTSTRAP_ENABLED = 'true'
    $env:INCIDESEC_BOOTSTRAP_ORG_DOMINIO = $dominio
    $env:INCIDESEC_BOOTSTRAP_ORG_NOMBRE = $nombre
    $env:INCIDESEC_BOOTSTRAP_ADMIN_CORREO = $correo
    $env:INCIDESEC_BOOTSTRAP_ADMIN_PASSWORD = $clave
    try {
        $log = Arrancar-Y-Esperar 'bootstrap'
        # El servidor HTTP responde ANTES de que termine el ApplicationRunner del bootstrap: se espera su resultado.
        $resultado = $null
        for ($i = 0; $i -lt 60 -and -not $resultado; $i++) {
            if (Select-String -Path $log -Pattern 'Bootstrap completado' -Quiet) { $resultado = 'ok' }
            elseif (Select-String -Path $log -Pattern 'Bootstrap abortado|APPLICATION FAILED|Application run failed' -Quiet) { $resultado = 'error' }
            else { Start-Sleep -Seconds 1 }
        }
        if ($resultado -ne 'ok') { throw "El bootstrap no se completo ($resultado). Revise $log" }
        Write-Host "   bootstrap completado para $dominio"
    } finally {
        foreach ($n in 'ENABLED', 'ORG_DOMINIO', 'ORG_NOMBRE', 'ADMIN_CORREO', 'ADMIN_PASSWORD') {
            Remove-Item "Env:INCIDESEC_BOOTSTRAP_$n" -ErrorAction SilentlyContinue
        }
    }
}

# ---------- 1. Variables ----------
Paso '1. Variables de entorno'
foreach ($n in 'INCIDESEC_TEST_DB_URL', 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') {
    if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta la variable $n." }
}
if (($env:INCIDESEC_TEST_DB_URL -replace '\?.*$', '') -cnotmatch '/Incidesec_test$') {
    throw 'INCIDESEC_TEST_DB_URL no apunta exactamente a Incidesec_test (respete las mayusculas). Abortado.'
}
Write-Host '   INCIDESEC_TEST_DB_* definidas; la URL apunta a Incidesec_test'

# ---------- 2. Sesion (cookie local) ----------
Paso '2. Sesion opaca por cookie (modo local, sin JWT)'
# Navegador en http://localhost: cookie sin Secure SOLO con modo-local (el arranque falla si no coincide con origenes CORS locales).
# El token en el cuerpo y Bearer (Postman) los habilita el perfil test de este servidor de laboratorio; nunca existen en produccion.
if (-not $env:INCIDESEC_SESION_COOKIE_SECURE) { $env:INCIDESEC_SESION_COOKIE_SECURE = 'false'; $env:INCIDESEC_SESION_MODO_LOCAL = 'true' }
Write-Host "   cookie secure=$($env:INCIDESEC_SESION_COOKIE_SECURE) modo-local=$($env:INCIDESEC_SESION_MODO_LOCAL) (INCIDESEC_JWT_SECRET ya no se usa)"

# ---------- 2b. Almacen privado ----------
Paso '2b. Almacen privado (INCIDESEC_LOGO_DIR / INCIDESEC_EVIDENCIAS_DIR)'
. (Join-Path $PSScriptRoot 'almacen.ps1')
Preparar-Almacen $PSScriptRoot

# ---------- 3. Verificacion JDBC ----------
Paso '3. Verificacion JDBC de solo lectura (current_database)'
$pg = Get-ChildItem (Join-Path $env:USERPROFILE '.m2\repository\org\postgresql\postgresql') -Recurse -Filter 'postgresql-*.jar' -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -notmatch 'sources|javadoc' } | Sort-Object FullName | Select-Object -Last 1
if (-not $pg) { throw 'No se encontro el driver postgresql en ~/.m2. Ejecute antes: mvn -DskipTests package' }
$salida = & java -cp $pg.FullName (Join-Path $backend 'tools\VerificarEsquema.java') test
if ($LASTEXITCODE -ne 0 -or ($salida | Select-Object -First 1) -cnotmatch 'base=Incidesec_test ') {
    throw "La verificacion JDBC fallo (codigo $LASTEXITCODE): la base efectiva no es Incidesec_test. Abortado."
}
$salida | Select-Object -First 5 | ForEach-Object { Write-Host "   $_" }

# ---------- 4. Jar ----------
Paso '4. Aplicacion'
if (Get-NetTCPConnection -LocalPort $Puerto -State Listen -ErrorAction SilentlyContinue) {
    throw "El puerto $Puerto ya esta en uso (¿otro IncideSec en ejecucion? Detengalo o use -Puerto)."
}
# Valida manifiesto y estructura del JAR; si falta, es un JAR ordinario, esta danado u obsoleto (o con -Reconstruir) lo reconstruye con Maven.
Asegurar-Jar $backend $jar -Reconstruir:$Reconstruir
# El servidor corre desde una copia fuera de target\: un `mvn package` posterior ya no reescribe el JAR en uso.
$script:jarEjecucion = Copiar-JarDeEjecucion $jar
Write-Host "   copia de ejecucion: $script:jarEjecucion"

# ---------- 5. Bootstrap de laboratorio (opcional) ----------
$correoA = "admin@$DominioA"; $correoB = "admin@$DominioB"; $correoSP = "sinpermisos@$DominioA"
if ($Bootstrap) {
    Paso '5. Datos de laboratorio en Incidesec_test (bootstrap idempotente)'
    $claveA = Leer-Clave 'LAB_ADMIN_A_PASSWORD' "administrador de $DominioA"
    $claveB = Leer-Clave 'LAB_ADMIN_B_PASSWORD' "administrador de $DominioB"
    $claveSP = Leer-Clave 'LAB_SINPERMISOS_PASSWORD' 'el usuario sin permisos'
    try {
        Ejecutar-Bootstrap $DominioB 'Laboratorio B' $correoB $claveB; Parar-Servidor
        Ejecutar-Bootstrap $DominioA 'Laboratorio A' $correoA $claveA
        $t = Invoke-RestMethod "http://localhost:$Puerto/api/auth/login" -Method Post -ContentType 'application/json' -Headers @{ 'X-Incidesec-Token-Mode' = 'body' } `
            -Body (@{ dominio = $DominioA; correo = $correoA; password = $claveA } | ConvertTo-Json)
        try {
            Invoke-RestMethod "http://localhost:$Puerto/api/admin/usuarios" -Method Post -ContentType 'application/json' `
                -Headers @{ Authorization = "Bearer $($t.accessToken)" } `
                -Body (@{ correo = $correoSP; nombre = 'Sin permisos'; password = $claveSP } | ConvertTo-Json) | Out-Null
            Write-Host "   usuario sin permisos creado: $correoSP"
        } catch {
            if ($_.Exception.Response -and [int]$_.Exception.Response.StatusCode -eq 409) { Write-Host "   usuario sin permisos ya existia: $correoSP" } else { throw }
        }
    } finally { Parar-Servidor }
    $claveA = $claveB = $claveSP = $null
}

# ---------- 6. Arranque final (bootstrap APAGADO) ----------
Paso '6. Arranque de Spring Boot (bootstrap apagado)'
$env:INCIDESEC_BOOTSTRAP_ENABLED = 'false'
$salidaFinal = 0
try {
    $out = Arrancar-Y-Esperar 'servidor'   # no se anuncia nada hasta confirmar proceso vivo + respuesta HTTP de IncideSec
    # Con OTP por correo se espera el resultado de VerificacionSmtp (conexion+TLS+autenticacion, sin enviar nada; timeouts 5 s + 8 s)
    # ANTES de anunciar el servidor. Solo host, puerto y codigo; nunca credenciales.
    if ($env:INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE -eq 'true') {
        $lineaSmtp = $null
        for ($i = 0; $i -lt 40 -and -not $lineaSmtp -and -not $script:proceso.HasExited; $i++) {
            $lineaSmtp = Select-String -Path $out -Pattern 'SMTP (VERIFICADO|NO VERIFICADO|de LABORATORIO)' -ErrorAction SilentlyContinue | Select-Object -Last 1
            if (-not $lineaSmtp) { Start-Sleep -Milliseconds 500 }
        }
        if (-not $lineaSmtp) { Write-Host '   SMTP: SIN RESULTADO de verificacion en 20 s (revise los logs); el correo puede fallar.' -ForegroundColor Yellow }
        elseif ($lineaSmtp.Line -match 'NO VERIFICADO') {
            Write-Host ('   ' + ($lineaSmtp.Line -replace '^.*?(SMTP )', '$1')) -ForegroundColor Red
            Write-Host '   Si la contrasena de aplicacion fue revocada o cambio: detenga el servidor y ejecute .\scripts\iniciar.cmd lab -ConfigurarSmtp' -ForegroundColor Yellow
        }
        else { Write-Host ('   ' + ($lineaSmtp.Line -replace '^.*?(SMTP )', '$1')) }
    }
    Write-Host "   Servidor DISPONIBLE en http://localhost:$Puerto (PID $($script:proceso.Id); Ctrl+C para detenerlo). Logs: $out"
    Write-Host '   Variables para el entorno de Postman (las contrasenas son las que usted eligio):'
    Write-Host "     baseUrl=http://localhost:$Puerto  dominio=$DominioA  correo=$correoA"
    Write-Host "     dominioB=$DominioB  correoB=$correoB  correoSinPermisos=$correoSP"
    while (-not $script:proceso.HasExited) { Start-Sleep -Seconds 1 }
    $salidaFinal = $script:proceso.ExitCode
    if ($salidaFinal -ne 0) {
        Write-Host "   Java termino con codigo $salidaFinal. Ultimas lineas:"
        Ultimas-Lineas @($out, ($out -replace '\.out\.log$', '.err.log')) 12 | ForEach-Object { Write-Host "     $_" }
    }
} finally {
    Detener-Proceso $script:proceso
}
exit $salidaFinal
