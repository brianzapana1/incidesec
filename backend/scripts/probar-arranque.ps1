<#
.SYNOPSIS
  Prueba REAL de arranque del JAR ejecutable (control de calidad de empaquetado). No usa credenciales de usuarios ni ejecuta bootstrap.

.DESCRIPTION
  1. Exige INCIDESEC_TEST_DB_* con la URL exactamente sobre Incidesec_test (nunca incidesec_dev).
  2. Valida el JAR (manifiesto Main-Class/Start-Class, BOOT-INF/classes y BOOT-INF/lib) y lo reconstruye con Maven si falta, es
     un JAR ordinario u obsoleto.
  3. Arranca el JAR con el perfil 'test' en un puerto propio (por defecto 18080, para no chocar con un servidor de laboratorio en 8080).
  4. Comprueba: proceso vivo, log "Started BackendApplication", HTTP 401 con el JSON de IncideSec en /api/auth/me y en un endpoint
     de cada modulo (sin token), y ausencia de "APPLICATION FAILED" en el log.
  5. Detiene SOLO el proceso que inicio y devuelve codigo 0 (todo correcto) o 1 (fallo, con la causa).

  Uso (desde backend/):  powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\probar-arranque.ps1 [-Puerto 18080] [-Reconstruir]
  Lo usa el agente pruebas-incidesec al cerrar un hito que toque backend, dependencias, configuracion, scripts o empaquetado.
#>
param([int]$Puerto = 18080, [switch]$Reconstruir, [string]$Jar)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
# -Jar: JAR de un build aislado (mvn -Dincidesec.build.dir=<ruta> package); por defecto el de target\
$jar = if ($Jar) { (Resolve-Path -LiteralPath $Jar).Path } else { Join-Path $backend 'target\backend-0.0.1-SNAPSHOT.jar' }
. (Join-Path $PSScriptRoot 'jar.ps1')
. (Join-Path $PSScriptRoot 'almacen.ps1')
$proceso = $null
$fallos = New-Object System.Collections.Generic.List[string]
function Ok($t) { Write-Host "OK    $t" }
function Falla($t) { Write-Host "FALLA $t"; $script:fallos.Add($t) }

try {
    Exigir-Entorno-Spring-Limpio
    foreach ($n in 'INCIDESEC_TEST_DB_URL', 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') {
        if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta la variable $n (se necesita Incidesec_test)." }
    }
    if (($env:INCIDESEC_TEST_DB_URL -replace '\?.*$', '') -cnotmatch '/Incidesec_test$') { throw 'INCIDESEC_TEST_DB_URL no apunta exactamente a Incidesec_test. Abortado.' }
    Ok 'base de pruebas: la URL apunta exactamente a Incidesec_test'
    if (Get-NetTCPConnection -LocalPort $Puerto -State Listen -ErrorAction SilentlyContinue) { throw "El puerto $Puerto ya esta en uso; elija otro con -Puerto." }

    Asegurar-Jar $backend $jar -Reconstruir:$Reconstruir
    Ok 'JAR ejecutable de Spring Boot (manifiesto y estructura verificados)'

    # Sin INCIDESEC_JWT_SECRET: la sesion es un token opaco (ya no hay JWT). Cookie segura por defecto: solo se prueba el arranque HTTP.
    Remove-Item Env:INCIDESEC_JWT_SECRET -ErrorAction SilentlyContinue
    Preparar-Almacen $PSScriptRoot | Out-Null
    $env:INCIDESEC_BOOTSTRAP_ENABLED = 'false'
    $out = Join-Path $env:TEMP "incidesec-prueba-arranque.out.log"; $err = Join-Path $env:TEMP "incidesec-prueba-arranque.err.log"
    Remove-Item $out, $err -ErrorAction SilentlyContinue
    $ejecucion = Copiar-JarDeEjecucion $jar   # fuera de target\: no bloquea un `mvn verify` posterior
    $proceso = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$ejecucion`"", '--spring.profiles.active=test', "--server.port=$Puerto") `
        -RedirectStandardOutput $out -RedirectStandardError $err -WindowStyle Hidden -PassThru
    Esperar-Servidor $proceso $Puerto $out $err 120
    Ok "el servidor responde HTTP en localhost:$Puerto con el formato de IncideSec (PID $($proceso.Id))"

    if ($proceso.HasExited) { Falla "el proceso termino (codigo $($proceso.ExitCode))" } else { Ok 'el proceso Java continua activo' }
    $texto = (Get-Content $out -Raw -ErrorAction SilentlyContinue) + (Get-Content $err -Raw -ErrorAction SilentlyContinue)
    if ($texto -match 'Started BackendApplication') { Ok 'log: "Started BackendApplication"' } else { Falla 'el log no contiene "Started BackendApplication"' }
    if ($texto -match 'APPLICATION FAILED|Application run failed') { Falla 'el log contiene un fallo de arranque (APPLICATION FAILED)' } else { Ok 'sin "APPLICATION FAILED" en el log' }
    foreach ($ruta in '/api/auth/me', '/api/organizacion/configuracion', '/api/riesgos/modelo', '/api/admin/usuarios') {
        $r = Http-Estado "http://localhost:$Puerto$ruta"
        if ($r.Codigo -eq 401) { Ok "$ruta -> 401 (autenticacion requerida; no es un fallo de conexion)" }
        else { Falla "$ruta -> $(if ($r.Codigo -eq 0) { 'sin respuesta' } else { $r.Codigo })" }
    }
} catch {
    Falla $_.Exception.Message
} finally {
    if ($proceso -and -not $proceso.HasExited) {
        Detener-Proceso $proceso   # solo el arbol de procesos que inicio esta prueba (lanzador java + servidor)
        Write-Host "      proceso de prueba detenido (PID $($proceso.Id))"
    }
}
if ($fallos.Count -gt 0) { Write-Host "`nARRANQUE NO VERIFICADO: $($fallos.Count) fallo(s)"; exit 1 }
Write-Host "`nARRANQUE VERIFICADO"
exit 0
