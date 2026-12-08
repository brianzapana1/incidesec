<#
.SYNOPSIS
  Recorrido de NAVEGADOR (Playwright real) del registro de riesgos contra Incidesec_test, con un backend y un Vite TEMPORALES. No sustituye ni modifica el escenario real.

.DESCRIPTION
  1. Exige INCIDESEC_TEST_DB_URL exactamente sobre Incidesec_test (nunca la principal ni incidesec_dev) y V13 presente.
  2. Reconstruye el JAR si esta obsoleto; siembra cuentas efimeras con RiesgosE2ESemillaIT (JSON FUERA del repositorio).
  3. Arranca UN backend (perfil test, puerto 18070, cookie no segura solo para localhost, Ollama local si responde) y UN Vite (puerto 5180) propios.
  4. Ejecuta frontend\e2e\riesgos-registro-real.spec.ts y guarda capturas en %LOCALAPPDATA%\IncideSec\e2e-riesgos\<fecha>\.
  5. Detiene SOLO los procesos que inicio (arbol completo) y borra el JSON de cuentas. No toca los puertos 8080, 18090, 5173 ni 9200, ni el tunel SSH, ni procesos ajenos.
  Las cuentas y datos sembrados quedan en Incidesec_test (base de pruebas; organizaciones «Org IT ...»). No hay despliegue permanente.

  Uso:  . .\backend\scripts\entorno-pruebas.ps1 ; .\backend\scripts\e2e-riesgos-aislado.ps1
#>
param([int]$PuertoBackend = 18070, [int]$PuertoFront = 5180)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$repo = Split-Path $backend -Parent
$front = Join-Path $repo 'frontend'
. (Join-Path $PSScriptRoot 'jar.ps1')
. (Join-Path $PSScriptRoot 'almacen.ps1')
function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }
if (($env:INCIDESEC_TEST_DB_URL -replace '\?.*$', '') -cnotmatch '/Incidesec_test$') { throw 'INCIDESEC_TEST_DB_URL no apunta exactamente a Incidesec_test. Abortado.' }
foreach ($p in $PuertoBackend, $PuertoFront) { if (Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue) { throw "El puerto $p ya esta en uso; elija otro." } }
$sal = Join-Path $env:LOCALAPPDATA ('IncideSec\e2e-riesgos\' + (Get-Date -Format 'yyyyMMdd-HHmmss')); New-Item -ItemType Directory -Force $sal | Out-Null
$cuentas = Join-Path $sal 'cuentas-efimeras.json'
$procBack = $null; $procFront = $null; $codigo = 1
try {
    Paso '1. JAR y semilla'
    $jar = Join-Path $backend 'target\backend-0.0.1-SNAPSHOT.jar'
    Exigir-Entorno-Spring-Limpio
    Asegurar-Jar $backend $jar -Reconstruir
    $env:INCIDESEC_E2E_SEMILLA_SALIDA = $cuentas
    $eap = $ErrorActionPreference; $ErrorActionPreference = 'Continue'   # Maven escribe avisos (Mockito) por stderr: no son errores
    & mvn -B -ntp -q -f (Join-Path $backend 'pom.xml') verify -Pintegracion '-Dit.test=RiesgosE2ESemillaIT' 2>&1 | Out-Null
    $ErrorActionPreference = $eap
    Remove-Item Env:INCIDESEC_E2E_SEMILLA_SALIDA -ErrorAction SilentlyContinue
    if (-not (Test-Path $cuentas)) { throw 'La semilla no genero las cuentas (¿V13 ausente en Incidesec_test?).' }
    Write-Host "   cuentas efimeras en $cuentas"

    Paso "2. Backend temporal (perfil test, puerto $PuertoBackend)"
    Remove-Item Env:INCIDESEC_JWT_SECRET -ErrorAction SilentlyContinue
    Preparar-Almacen $PSScriptRoot | Out-Null
    $env:INCIDESEC_BOOTSTRAP_ENABLED = 'false'; $env:INCIDESEC_SESION_COOKIE_SECURE = 'false'; $env:INCIDESEC_SESION_MODO_LOCAL = 'true'; $env:INCIDESEC_CORS_ORIGINS = "http://localhost:$PuertoFront"
    $modelo = 'qwen2.5:7b-instruct'
    try {
        $tags = (Invoke-RestMethod 'http://127.0.0.1:11434/api/tags' -TimeoutSec 3).models.name
        if ($tags -contains $modelo) { $env:INCIDESEC_LLM_HABILITADO = 'true'; $env:INCIDESEC_LLM_MODELO = $modelo; $env:INCIDESEC_LLM_URL = 'http://127.0.0.1:11434'; $env:INCIDESEC_LLM_PROTOCOLO = 'ollama'; $env:INCIDESEC_LLM_PERMITIR_REMOTO = 'false'; $env:INCIDESEC_LLM_TIMEOUT_MS = '240000' }
    } catch { }
    Write-Host "   asistente LLM: $(if ($env:INCIDESEC_LLM_HABILITADO -eq 'true') { $modelo } else { 'APAGADO (Ollama no disponible)' })"
    $out = Join-Path $sal 'backend.out.log'; $err = Join-Path $sal 'backend.err.log'
    $ejec = Copiar-JarDeEjecucion $jar
    $procBack = Start-Process (Obtener-Java) -ArgumentList @('-jar', "`"$ejec`"", '--spring.profiles.active=test', "--server.port=$PuertoBackend") -RedirectStandardOutput $out -RedirectStandardError $err -WindowStyle Hidden -PassThru
    Esperar-Servidor $procBack $PuertoBackend $out $err 150
    Write-Host "   backend temporal PID $($procBack.Id) (JAR $(Split-Path $ejec -Leaf))"

    Paso "3. Vite temporal (puerto $PuertoFront) y Playwright"
    $env:VITE_API_PROXY = "http://localhost:$PuertoBackend"
    $procFront = Start-Process 'cmd.exe' -ArgumentList '/c', "cd /d `"$front`" && pnpm exec vite --port $PuertoFront --strictPort" -RedirectStandardOutput (Join-Path $sal 'vite.out.log') -RedirectStandardError (Join-Path $sal 'vite.err.log') -WindowStyle Hidden -PassThru
    $ok = $false; 1..60 | ForEach-Object { if (-not $ok) { try { $ok = (Invoke-WebRequest "http://localhost:$PuertoFront/" -UseBasicParsing -TimeoutSec 2).StatusCode -eq 200 } catch { Start-Sleep 1 } } }
    if (-not $ok) { throw 'Vite no respondio.' }
    $env:INCIDESEC_E2E_URL_FRONT = "http://localhost:$PuertoFront"; $env:INCIDESEC_E2E_CUENTAS = $cuentas; $env:INCIDESEC_E2E_CAPTURAS = $sal
    Push-Location $front
    $eap2 = $ErrorActionPreference; $ErrorActionPreference = 'Continue'   # pnpm avisa por stderr (NO_COLOR/FORCE_COLOR): no es un error
    try { & pnpm exec playwright test e2e/riesgos-registro-real.spec.ts 2>&1 | ForEach-Object { "$_" }; $codigo = $LASTEXITCODE } finally { Pop-Location; $ErrorActionPreference = $eap2 }
    Write-Host "`nCapturas y registros: $sal"
}
finally {
    foreach ($p in $procFront, $procBack) { if ($p -and -not $p.HasExited) { Detener-Proceso $p } }
    # el arbol de Vite (node) puede sobrevivir al cmd: se detiene solo lo que escucha en NUESTRO puerto
    Get-NetTCPConnection -LocalPort $PuertoFront -State Listen -ErrorAction SilentlyContinue | ForEach-Object { & taskkill.exe /PID $_.OwningProcess /T /F *> $null }
    Remove-Item $cuentas -ErrorAction SilentlyContinue
    Remove-Item Env:INCIDESEC_E2E_URL_FRONT, Env:INCIDESEC_E2E_CUENTAS, Env:INCIDESEC_E2E_CAPTURAS, Env:VITE_API_PROXY, Env:INCIDESEC_LLM_HABILITADO, Env:INCIDESEC_LLM_MODELO, Env:INCIDESEC_LLM_URL, Env:INCIDESEC_LLM_PROTOCOLO, Env:INCIDESEC_LLM_PERMITIR_REMOTO, Env:INCIDESEC_LLM_TIMEOUT_MS -ErrorAction SilentlyContinue
}
exit $codigo
