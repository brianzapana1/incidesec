<#
.SYNOPSIS
  Arranque F8 REAL en Windows (laboratorio): FastAPI con los modelos de correo + backend Spring Boot (perfil lab) contra Incidesec_test,
  con la evaluacion de correo habilitada y Ollama local. Una sola consola; Ctrl+C detiene el backend y este script detiene SU FastAPI.

.DESCRIPTION
  - Token de FastAPI: aleatorio, solo en memoria de esta consola; no se imprime ni se guarda.
  - permitir-modelo-no-validado=true: solo laboratorio (los modelos estan en BORRADOR). Nunca produccion.
  - No toca incidesec_dev/staging, no ejecuta bootstrap, no genera claves (las de DPAPI/MFA las gestiona iniciar.ps1).
  - Se niega a arrancar si 8080 o 8090 ya estan ocupados (no mata procesos ajenos).
  - -ModeloCorreo cascada (por defecto: correo-cascada-v1, SpaPhish + MeAJOR) | multiclase (candidato BORRADOR TF-IDF+LinearSVC de 3 clases, solo laboratorio) | multiclase-3b (ampliado-multiclase-3b, BORRADOR, corpus ampliado_v3; comparacion controlada, solo laboratorio).
    Rollback: volver a arrancar SIN -ModeloCorreo (no se borra ni modifica ningun artefacto).
  - -ModeloIncidentes ninguno|vcdb-v2|vcdb-v3 (por defecto ninguno: /v1/estado.clasificador = SIN_MODELO). vcdb-v2 carga en INCIDESEC_IA_MODELO_DIR el artefacto BORRADOR entrenado con
    VCDB y correspondencia CANDIDATA VERIS->taxonomia v2 (ingles, 4 categorias; no aprobada); solo laboratorio. Rollback: arrancar sin el parametro.
  Uso (desde backend\):  .\scripts\f8-arrancar-real.ps1 [-SoloVerificar] [-ModeloCorreo cascada|multiclase|multiclase-3b] [-ModeloIncidentes ninguno|vcdb-v2|vcdb-v3]
#>
param([switch]$SoloVerificar, [ValidateSet('cascada', 'multiclase', 'multiclase-3b')][string]$ModeloCorreo = 'cascada',
      [ValidateSet('ninguno', 'vcdb-v2', 'vcdb-v3')][string]$ModeloIncidentes = 'ninguno')
$ErrorActionPreference = 'Stop'
$repo = (& git -C $PSScriptRoot rev-parse --show-toplevel).Trim()
$py = Join-Path $env:LOCALAPPDATA 'IncideSec\venv-ia\Scripts\python.exe'
$e = Join-Path $env:LOCALAPPDATA 'IncideSec\datos-ia\experimentos'
$rutas = @{ INCIDESEC_IA_MODELO_PHISHING_DIR = "$e\spaphish\corrida_1\modelo"; INCIDESEC_IA_MODELO_SPAM_DIR = "$e\meajor\corrida_1\modelo"; INCIDESEC_IA_UMBRALES_CORREO = "$e\correo_cascada_v1\umbrales_correo.json" }
if ($ModeloCorreo -eq 'multiclase') { $rutas = @{ INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR = "$e\propio_humano_v1\dataset_asistido_v1\corrida_1\modelo" } }
# candidato 3b (ampliado-multiclase-3b, BORRADOR, corpus ampliado_v3): alternativa de laboratorio para una comparacion controlada; NO sustituye al modelo activo salvo que se pida este parametro
if ($ModeloCorreo -eq 'multiclase-3b') { $rutas = @{ INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR = "$e\ampliado_v3\corrida_3b\modelo" } }
$tareaInc = @{ 'vcdb-v2' = 'vcdb-v2-candidato'; 'vcdb-v3' = 'vcdb-v3-candidato' }   # solo modelos con etiquetas de la taxonomia v2: FastAPI rechaza los demas (TAXONOMIA_NO_COMPATIBLE)
if ($ModeloIncidentes -ne 'ninguno') { $rutas['INCIDESEC_IA_MODELO_DIR'] = "$e\$($tareaInc[$ModeloIncidentes])\corrida_1\modelo" }
function Paso($t) { Write-Host "`n== $t" -ForegroundColor Cyan }
function Ocupado($p) { [bool](Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue) }

Paso '1. Precondiciones'
if (-not (Test-Path $py)) { throw "Falta el venv de IA: $py" }
foreach ($k in $rutas.Keys) { if (-not (Test-Path -LiteralPath $rutas[$k])) { throw "Falta el artefacto de IA ($k): $($rutas[$k])" } }
foreach ($p in 8080, 8090) { if (Ocupado $p) { throw "El puerto $p ya esta ocupado; no se arranca (no se termina ningun proceso ajeno)." } }
try { $t = Invoke-RestMethod http://127.0.0.1:11434/api/tags -TimeoutSec 3; if (-not ($t.models | Where-Object { $_.name -eq 'qwen2.5:7b-instruct' })) { throw 'sin modelo' } }
catch { throw 'Ollama no responde en 127.0.0.1:11434 o no tiene qwen2.5:7b-instruct.' }
Write-Host '   artefactos de IA presentes, puertos 8080/8090 libres, Ollama con qwen2.5:7b-instruct'
if ($SoloVerificar) { Write-Host 'Verificacion correcta. No se arranco nada.'; return }

Paso '2. FastAPI (127.0.0.1:8090)'
$env:INCIDESEC_IA_TOKEN = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
foreach ($k in $rutas.Keys) { Set-Item "Env:$k" $rutas[$k] }
if ($ModeloCorreo -like 'multiclase*') { $env:INCIDESEC_IA_CORREO_MODO = 'multiclase' } else { Remove-Item Env:INCIDESEC_IA_CORREO_MODO -ErrorAction SilentlyContinue }
Write-Host "   clasificador de correo: $ModeloCorreo; clasificador de incidentes: $ModeloIncidentes"
$log = Join-Path $env:LOCALAPPDATA 'IncideSec\ejecucion'; New-Item -ItemType Directory -Force $log | Out-Null
$fa = Start-Process $py -ArgumentList '-m', 'uvicorn', 'servicio.app:app', '--host', '127.0.0.1', '--port', '8090' -WorkingDirectory (Join-Path $repo 'ia') `
    -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $log 'fastapi-f8.out.log') -RedirectStandardError (Join-Path $log 'fastapi-f8.err.log')
try {
    $ok = $false
    foreach ($i in 1..30) {
        Start-Sleep 1
        try { $est = Invoke-RestMethod http://127.0.0.1:8090/v1/estado -Headers @{ 'X-Incidesec-Ia-Token' = $env:INCIDESEC_IA_TOKEN } -TimeoutSec 3; $ok = $true; break } catch { }
    }
    if (-not $ok) { throw "FastAPI no respondio /v1/estado en 30 s (ver $log\fastapi-f8.err.log)" }
    Write-Host "   FastAPI vivo (pid $($fa.Id)); /v1/estado: $(($est | ConvertTo-Json -Compress -Depth 4))"
    # Prueba minima del clasificador de correo (texto sintetico, sin datos reales).
    try {
        $c = Invoke-RestMethod http://127.0.0.1:8090/v1/clasificar-correo -Method Post -ContentType 'application/json; charset=utf-8' -Headers @{ 'X-Incidesec-Ia-Token' = $env:INCIDESEC_IA_TOKEN } `
            -Body (@{ asunto = 'Prueba sintetica'; texto = 'Hola, adjunto el acta de la reunion de ayer. Saludos.'; urls = @() } | ConvertTo-Json) -TimeoutSec 20
        Write-Host "   /v1/clasificar-correo: categoria=$($c.categoria) abstencion=$($c.abstencion) idioma=$($c.idioma) cascada=$($c.version_cascada) modelos=$(@($c.modelos | ForEach-Object { $_.estado }) -join ',')"
    } catch { throw "El clasificador de correo no respondio (503 = modelos no cargaron): $($_.Exception.Message)" }

    Paso '3. Backend (perfil lab, Incidesec_test) con evaluacion de correo habilitada'
    $env:INCIDESEC_IA_HABILITADA = 'true'
    $env:INCIDESEC_CORREO_EVALUACION_HABILITADA = 'true'
    $env:INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO = 'true'   # solo laboratorio
    # El perfil 'test' (laboratorio) apaga el planificador y sin el las evaluaciones de correo NUNCA se procesan (hallazgo F8 2026-11-27). Una variable de
    # entorno prevalece sobre application-test.properties. Cada tarea @Scheduled conserva su propia bandera (Wazuh PULL, notificaciones y avisos siguen apagados).
    $env:INCIDESEC_PLANIFICADOR_HABILITADO = 'true'
    & (Join-Path $PSScriptRoot 'iniciar.ps1') lab
} finally {
    if ($fa -and -not $fa.HasExited) { Stop-Process -Id $fa.Id -Force }
    Remove-Item Env:INCIDESEC_IA_MODELO_DIR, Env:INCIDESEC_IA_TOKEN, Env:INCIDESEC_IA_HABILITADA, Env:INCIDESEC_CORREO_EVALUACION_HABILITADA, Env:INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO, Env:INCIDESEC_PLANIFICADOR_HABILITADO, Env:INCIDESEC_IA_CORREO_MODO, Env:INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR -ErrorAction SilentlyContinue
}
