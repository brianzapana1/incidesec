<#
.SYNOPSIS
  Actualizacion DEFINITIVA agrupada del escenario local (S99/S100): V13+V14 en la base principal -> UN reinicio del backend con retencion-por-politica-decide=true -> verificacion.
  La frase de confirmacion la escribe EL PROPIETARIO (se reenvia sin cambios a aplicar-v13-v14-principal.ps1; este script no la contiene ni la omite).

.DESCRIPTION
  Uso (PowerShell, raiz del repositorio, tras `git pull --ff-only`; durante ~3 min evite enviar correos de prueba):
      . .\backend\scripts\entorno-pruebas.ps1
      .\backend\scripts\actualizacion-definitiva-s99.ps1 -Confirmo 'APLICAR V13+V14 A incidesec_recon_43r5oi3t'
  Pasos (se detiene en el primero que falla; nada posterior se ejecuta):
   0. verificar-escenario-s99.ps1 (solo lectura): el backend usa SOLO la principal; el catalogo es el base 50/613 (o 53/669 si ya se aplico: se omiten 0b y 1: PROTECCION CONTRA APLICACION REPETIDA;
      cualquier otro catalogo = aborta). aplicar-v13-v14-principal.ps1 repite esa comprobacion (50/613/131/162/33/13 exacto) antes de escribir.
   0b. ensayar-v13-v14-en-copia.ps1: respaldo de LECTURA de la principal, RESTAURACION en una base desechable, V13+V14 y reversa sobre la COPIA (la principal no se escribe; la copia se elimina).
       Prueba restaurabilidad con un dump de ESTE momento.
   1. aplicar-v13-v14-principal.ps1 -Aplicar -Confirmo <frase>: otro respaldo nuevo + SHA-256 + pg_restore --list, UNA transaccion (BEGIN..COMMIT unicos; lock_timeout 10 s; ON_ERROR_STOP),
      verificacion de catalogo 53/669/149/176/34/14 y de filas existentes. ESCRITORES CONCURRENTES: el backend sigue escribiendo; pg_dump usa una instantanea consistente y la migracion toma
      bloqueos breves; si algun bloqueo no se obtiene en 10 s la transaccion se REVIERTE SIN CAMBIOS y este script reintenta hasta 3 veces (20 s entre intentos). Nunca queda a medias.
      La cola durable SMTP vive en Ubuntu: este script no la toca; si el backend tarda en responder, el SMTP reintenta.
   2. escenario-actualizar.ps1 -ConRetencionPorPolitica: respaldo, compila, reinicia SOLO el backend 18090 (sin tocar React, FastAPI, SMTP ni el tunel ssh) con la propiedad activa (exige V14).
   3. verificar-escenario-s99.ps1: PID, JAR, SHA-256, commit, base usada, catalogo, servicios.
  SI LA MIGRACION SE CONFIRMA PERO EL REINICIO FALLA: los datos NO se pierden (V13/V14 son aditivas y ya estan confirmadas). El backend puede quedar parado; este script lo dice y muestra
  los comandos exactos de recuperacion (reintentar el reinicio o relanzar el JAR anterior sin compilar con -JarExistente). NO revierta V13/V14 por un fallo de reinicio.
  No toca Incidesec_test, incidesec_dev, el tunel SSH, la cola SMTP ni procesos ajenos. No usa -ConV12.
  Si el paso 1 ya se aplico antes y solo falta reiniciar, ejecute directamente:  .\backend\scripts\escenario-actualizar.ps1 -ConRetencionPorPolitica
#>
param([Parameter(Mandatory)][string]$Confirmo, [switch]$ReiniciarBackend)
$ErrorActionPreference = 'Stop'
$s = $PSScriptRoot
function Paso($t) { Write-Host "`n########## $t" -ForegroundColor Cyan }
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta ${n}: ejecute antes . .\backend\scripts\entorno-pruebas.ps1" } }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$psql = 'D:\Program Files\bin\psql.exe'
function Catalogo { (& $psql -h localhost -U $env:INCIDESEC_TEST_DB_USER -d incidesec_recon_43r5oi3t -X -A -t -c "select (select count(*) from information_schema.tables where table_schema='public' and table_type='BASE TABLE') || '/' || (select count(*) from information_schema.columns where table_schema='public')").Trim() }
$jarAnterior = (Get-ChildItem (Join-Path $env:LOCALAPPDATA 'IncideSec\ejecucion\backend-*.jar') | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName   # el mas reciente ANTES de compilar: sirve de retroceso
$cat = Catalogo

Paso '0. Verificacion previa (solo lectura)'
& (Join-Path $s 'verificar-escenario-s99.ps1') | Out-Host
if ($cat -eq '50/613') {
    Paso '0b. Restaurabilidad: respaldo + restauracion en base desechable + ensayo y reversa en la copia'
    & (Join-Path $s 'ensayar-v13-v14-en-copia.ps1')

    Paso '1. V13 + V14 sobre la base principal (una transaccion; reintenta solo si no obtuvo bloqueos)'
    $hecho = $false
    foreach ($intento in 1..3) {
        try {
            & (Join-Path $s 'aplicar-v13-v14-principal.ps1') -Aplicar -Confirmo $Confirmo
            $hecho = $true; break
        } catch {
            Write-Host "Intento $intento fallo: $($_.Exception.Message)" -ForegroundColor Yellow
            if ($_.Exception.Message -match 'escriba exactamente') { throw }   # frase mal escrita: no se reintenta
            if ((Catalogo) -ne '50/613') { throw 'La base ya NO esta en el catalogo base: no se reintenta. Ejecute verificar-escenario-s99.ps1 y revise.' }
            if ($intento -lt 3) { Write-Host 'La transaccion se revirtio sin cambios. Reintento en 20 s...'; Start-Sleep 20 }
        }
    }
    if (-not $hecho) { throw 'La migracion no se aplico tras 3 intentos (la base NO fue modificada). Revise el mensaje y repita cuando no haya actividad.' }
} elseif ($cat -eq '53/669') { Write-Host 'V13+V14 ya estan aplicadas: se omiten 0b y 1 (proteccion contra aplicacion repetida).' }
else { throw "Catalogo inesperado ($cat tablas/columnas): no se continua." }

Paso '2. Un unico reinicio del backend con retencion-por-politica-decide=true'
$yaMigradaAntes = ($cat -eq '53/669')
if ($yaMigradaAntes -and -not $ReiniciarBackend) {
    Write-Host 'V13+V14 ya estaban aplicadas al empezar: NO se reinicia el backend (un solo reinicio por actualizacion). Si de verdad necesita reiniciarlo: agregue -ReiniciarBackend.' -ForegroundColor Yellow
} else { try {
    & (Join-Path $s 'escenario-actualizar.ps1') -ConRetencionPorPolitica
} catch {
    Write-Host "`n!!! V13+V14 ESTAN APLICADAS Y CONFIRMADAS, pero el reinicio del backend FALLO: $($_.Exception.Message)" -ForegroundColor Red
    Write-Host 'No se perdio ningun dato; NO revierta las migraciones. El backend puede estar PARADO. Recuperacion (elija una):' -ForegroundColor Red
    Write-Host '  a) Reintentar:                      .\backend\scripts\escenario-actualizar.ps1 -ConRetencionPorPolitica -SinRespaldo'
    Write-Host "  b) JAR anterior (sin compilar):      .\backend\scripts\escenario-actualizar.ps1 -SinRespaldo -JarExistente '$jarAnterior'"
    Write-Host '  Diagnostico:                        .\backend\scripts\verificar-escenario-s99.ps1   y   Get-Content $env:LOCALAPPDATA\IncideSec\escenario-real\backend.err.log -Tail 60'
    throw
} }

Paso '3. Verificacion final'
& (Join-Path $s 'verificar-escenario-s99.ps1')
exit $LASTEXITCODE
