<#
.SYNOPSIS
  Resultado (SOLO LECTURA, base principal) de las pruebas Wazuh: senales recientes (regla, evento Windows, severidad, cuenta/origen por hash), resultado del ciclo
  automatico (WAZUH_AUTOMATIZACION_EVALUADA: CREADO/AGRUPADO/OMITIDA + motivo), incidentes automaticos creados y notificaciones.
.DESCRIPTION
  .\backend\scripts\probar-wazuh-resultado.ps1 [-Minutos 20]
  No escribe nada. Util para comprobar: evento informativo (OMITIDA), >=5 fallos 4625 (CREADO, UN incidente; el resto AGRUPADO) y EICAR/Defender (CREADO).
#>
param([int]$Minutos = 20)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') 6>$null | Out-Null   # silencia el banner de Incidesec_test: aqui solo se usan las credenciales
$ErrorActionPreference = 'Continue'
# Variables de entorno de ESTE proceso: se restauran al terminar (si no, PGOPTIONS de solo lectura quedaria en la ventana y haria fallar DDL de otros scripts, p. ej. aplicar-v15).
$pgoptPrevio = $env:PGOPTIONS; $pgpassPrevio = $env:PGPASSWORD
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD; $env:PGOPTIONS = '-c default_transaction_read_only=on'
try {
$bin = if (Test-Path 'D:\Program Files\bin\psql.exe') { 'D:\Program Files\bin' } else { Split-Path (Get-Command psql).Source }
$db = 'incidesec_recon_43r5oi3t'
function Q([string]$t, [string]$sql) { Write-Host "`n== $t" -ForegroundColor Cyan; & "$bin\psql.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d $db -X -P pager=off -c $sql }
Write-Host "Base consultada: $db (solo lectura)"
Q "Senales Wazuh de los ultimos $Minutos min" @"
SELECT to_char(s.recibida_at AT TIME ZONE 'America/La_Paz','HH24:MI:SS') AS recibida, w.wazuh_rule_id AS regla, w.windows_event_id AS evt_win, s.severidad_tecnica AS sev,
       left(s.titulo,48) AS titulo, left(w.detalle_tecnico->>'cuentaHash',8) AS cuenta_h, coalesce(w.defender_amenaza,'-') AS amenaza,
       (SELECT despues->>'resultado' || coalesce(':'||(despues->>'motivo'),'') FROM eventos_auditoria a WHERE a.entidad='senal' AND a.entidad_id=s.id AND a.accion='WAZUH_AUTOMATIZACION_EVALUADA' ORDER BY a.creado_at DESC LIMIT 1) AS ciclo_auto,
       (SELECT i.codigo FROM incidente_senal x JOIN incidentes i ON i.id=x.incidente_id WHERE x.senal_id=s.id LIMIT 1) AS incidente
  FROM senales s JOIN senales_wazuh w ON w.organizacion_id=s.organizacion_id AND w.senal_id=s.id
 WHERE s.recibida_at > now() - interval '$Minutos minutes' AND (w.windows_event_id IN ('4625','4624','4634','4800','4801','1116','1117') OR w.wazuh_rule_id IN ('60122','60204','60106','67022','67023','60608') OR w.defender_amenaza IS NOT NULL OR s.severidad_tecnica >= 40)
 ORDER BY s.recibida_at DESC LIMIT 30
"@
Q "Incidentes creados automaticamente por Wazuh (hoy)" @"
SELECT i.codigo, i.estado, left(i.titulo,60) AS titulo, to_char(i.abierto_at AT TIME ZONE 'America/La_Paz','HH24:MI:SS') AS creado, (i.responsable_id IS NULL) AS sin_responsable,
       (SELECT count(*) FROM incidente_senal x WHERE x.incidente_id=i.id) AS senales
  FROM incidentes i WHERE i.abierto_at::date = current_date AND i.descripcion ILIKE '%automaticamente%' ORDER BY i.abierto_at DESC LIMIT 10
"@
Q "Notificaciones de incidente automatico (hoy)" @"
SELECT contenido->>'subtipo' AS subtipo, count(*) FROM notificaciones WHERE created_at::date = current_date AND contenido->>'subtipo' ILIKE 'INCIDENTE%' GROUP BY 1
"@
Q "Incidentes automaticos creados por CORREO hoy (debe ser 0)" @"
SELECT count(*) AS incidentes_correo_automaticos FROM eventos_auditoria WHERE accion='CORREO_INCIDENTE_AUTOMATICO' AND creado_at::date = current_date
"@
} finally { $env:PGOPTIONS = $pgoptPrevio; $env:PGPASSWORD = $pgpassPrevio }
