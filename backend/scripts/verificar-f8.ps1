<#
.SYNOPSIS
  Verificacion F8 en Incidesec_test, SOLO LECTURA: correlaciona los identificadores de cola que produjo
  smtp/scripts/validar-f8-real.sh (ids.tsv) con la senal, la evaluacion de las dos IA, el veredicto, su entrega al
  gateway y el incidente automatico.

.DESCRIPTION
  - La transaccion es de solo lectura (default_transaction_read_only=on) y la base efectiva debe ser Incidesec_test.
  - Los identificadores se validan (^[0-9A-Z]{20}$) y viajan como UNA variable de psql (:'lista'), no concatenados en el SQL.
  - No imprime texto de correos (evaluaciones_correo.entrada no se consulta) ni secretos.
  Uso desde la RAIZ del repositorio, en la misma ventana:  . .\backend\scripts\entorno-pruebas.ps1; .\backend\scripts\verificar-f8.ps1 -Ids <ruta\ids.tsv>
  (desde backend\ las rutas son .\scripts\...). El punto inicial (dot sourcing) es obligatorio: sin el, las variables no quedan en esta sesion.
#>
param([Parameter(Mandatory)][string]$Ids, [string]$Dominio = 'lab-brian-a.example', [string]$PgBin = 'D:\Program Files\bin')
if ($Dominio -notmatch '^[a-z0-9.-]{3,253}$') { throw 'dominio no valido' }   # todas las consultas se filtran explicitamente por esta organizacion
$ErrorActionPreference = 'Stop'
if (-not $env:INCIDESEC_TEST_DB_URL -or -not $env:INCIDESEC_TEST_DB_PASSWORD) { throw 'cargar antes, con punto y espacio (dot sourcing) y en ESTA ventana: desde la raiz del repositorio ". .\backend\scripts\entorno-pruebas.ps1"; desde backend\ ". .\scripts\entorno-pruebas.ps1"' }
$lista = @(Get-Content -LiteralPath $Ids | ForEach-Object { ($_ -split "`t")[2] } | Where-Object { $_ -match '^[0-9A-Z]{20}$' })
if ($lista.Count -eq 0) { throw 'ids.tsv sin identificadores validos' }
$u = [uri]($env:INCIDESEC_TEST_DB_URL -replace '^jdbc:', '')
$bd = $u.AbsolutePath.Trim('/')
if ($bd -cne 'Incidesec_test') { throw "la base efectiva es '$bd', no Incidesec_test" }
$sql = @'
SELECT current_database() AS base, :'dominio' AS organizacion, (SELECT count(*) FROM organizaciones WHERE dominio = :'dominio' AND deleted_at IS NULL) AS organizacion_encontrada;
SELECT e.smtp_queue_id AS cola, e.estado, e.categoria, e.veredicto, e.motivos::text AS motivos, e.version_motor AS motor,
       e.modelo_validado AS validado, e.gateway_estado AS gateway, e.gateway_codigo AS codigo,
       s.estado AS senal, i.codigo AS incidente, e.incidente_motivo, e.intentos,
       e.resultado_clasificador->>'categoria' AS ia1, e.resultado_llm->>'categoria' AS ia2_v1,
       e.resultado_llm->>'explicacion_estado' AS nexo_explicacion, (e.entrada ? 'texto') AS texto_conservado
FROM evaluaciones_correo e
LEFT JOIN senales s ON s.organizacion_id = e.organizacion_id AND s.id = e.senal_id
LEFT JOIN incidentes i ON i.organizacion_id = e.organizacion_id AND i.id = e.incidente_id
WHERE e.organizacion_id = (SELECT id FROM organizaciones WHERE dominio = :'dominio' AND deleted_at IS NULL)
  AND e.smtp_queue_id = ANY (string_to_array(:'lista', ','))
ORDER BY e.creada_at;
-- existencia de la senal por cola (de ESA organizacion) frente a asociacion de la evaluacion: son hechos distintos (la asociacion la hace el programador)
SELECT count(DISTINCT sc.smtp_queue_id) AS colas_con_senal
FROM senales_correo sc WHERE sc.organizacion_id = (SELECT id FROM organizaciones WHERE dominio = :'dominio' AND deleted_at IS NULL)
  AND sc.smtp_queue_id = ANY (string_to_array(:'lista', ','));
SELECT count(*) AS evaluaciones_sin_senal FROM evaluaciones_correo
WHERE organizacion_id = (SELECT id FROM organizaciones WHERE dominio = :'dominio' AND deleted_at IS NULL)
  AND smtp_queue_id = ANY (string_to_array(:'lista', ',')) AND senal_id IS NULL;
'@
$f = Join-Path $env:TEMP 'verificar-f8.sql'
Set-Content -LiteralPath $f -Value $sql -Encoding ascii
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$env:PGOPTIONS = '-c default_transaction_read_only=on'
& (Join-Path $PgBin 'psql.exe') -h $u.Host -p $u.Port -U $env:INCIDESEC_TEST_DB_USER -d $bd -v ON_ERROR_STOP=1 -v "lista=$($lista -join ',')" -v "dominio=$Dominio" -f $f
$codigo = $LASTEXITCODE
Remove-Item -LiteralPath $f
Write-Host "identificadores consultados: $($lista.Count); codigo psql: $codigo"
exit $codigo
