<#
.SYNOPSIS
  Resultado (SOLO LECTURA) de las evaluaciones de correo recientes en la base principal: cola, clasificacion IA 1, hash, margen, sombra, politica/motivos, veredicto,
  acciones del gateway, incidente y notificacion. Para las pruebas de probar-correo-ia1.py. No escribe nada.
.DESCRIPTION
  .\backend\scripts\probar-correo-resultado.ps1 [-Minutos 30]
#>
param([int]$Minutos = 30)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') 6>$null | Out-Null   # silencia el banner de Incidesec_test: aqui solo se usan las credenciales
$ErrorActionPreference = 'Continue'
# Variables de entorno de ESTE proceso: se restauran al terminar (si no, PGOPTIONS de solo lectura quedaria en la ventana y haria fallar DDL de otros scripts, p. ej. aplicar-v15).
$pgoptPrevio = $env:PGOPTIONS; $pgpassPrevio = $env:PGPASSWORD
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD; $env:PGOPTIONS = '-c default_transaction_read_only=on'
try {
$bin = if (Test-Path 'D:\Program Files\bin\psql.exe') { 'D:\Program Files\bin' } else { Split-Path (Get-Command psql).Source }
$db = 'incidesec_recon_43r5oi3t'
$real = (& "$bin\psql.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -A -t -c 'select current_database()').Trim()
if ($real -cne $db) { throw "Base inesperada: $real" }
Write-Host "=== BASE CONSULTADA (solo lectura): $real (la base PRINCIPAL; no es Incidesec_test) ===" -ForegroundColor Green
$q = @"
SELECT left(e.smtp_queue_id,10) AS cola, to_char(e.creada_at AT TIME ZONE 'America/La_Paz','HH24:MI:SS') AS hora, e.estado,
       coalesce(e.resultado_clasificador->>'categoria','ABSTIENE') AS ia1, round((e.resultado_clasificador->'margenes'->>'top1_top2')::numeric,2) AS margen,
       left(e.resultado_clasificador->'modelos'->0->>'sha256Modelo',10) AS hash,
       coalesce(e.resultado_clasificador->'sombra'->>'categoria','ABSTIENE')||'/'||coalesce(e.resultado_clasificador->'sombra'->>'desacuerdo','-') AS sombra_desac,
       e.categoria, e.veredicto, e.motivos::text AS motivos, e.gateway_estado AS gateway,
       (e.incidente_id IS NOT NULL) AS incidente,
       (SELECT count(*) FROM notificaciones n WHERE n.organizacion_id=e.organizacion_id AND n.contenido->>'enlace' LIKE '%' || e.senal_id::text || '%') AS notifs, (SELECT count(DISTINCT n.usuario_destino_id) FROM notificaciones n WHERE n.organizacion_id=e.organizacion_id AND n.contenido->>'enlace' LIKE '%' || e.senal_id::text || '%') AS dest
  FROM evaluaciones_correo e
 WHERE e.creada_at > now() - interval '$Minutos minutes'
 ORDER BY e.creada_at DESC LIMIT 20
"@
& "$bin\psql.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -P pager=off -c $q
} finally { $env:PGOPTIONS = $pgoptPrevio; $env:PGPASSWORD = $pgpassPrevio }
