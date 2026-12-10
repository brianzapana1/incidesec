<#
.SYNOPSIS
  Diagnostico de SOLO LECTURA del camino Defender -> agente Wazuh -> Manager -> IncideSec para una deteccion EICAR. No cambia configuracion, no reinicia nada, no borra registros.
.DESCRIPTION
  .\escenarios\01-local\windows\diagnostico-eicar.ps1 [-Horas 6] [-RecordIds 10357,10359]
  Etapa 1 (sin privilegios): eventos 1116/1117 de Defender (RecordId, hora, amenaza, Detection ID) y estado de los servicios EventLog y WazuhSvc.
  Etapa 2 (solo en terminal de ADMINISTRADOR): el bloque completo de <localfile> de Defender en ossec.conf (con su <query>) y las lineas de ossec.log sobre el canal Defender, EvtSubscribe y el servicio de eventos.
  Etapa 3: IncideSec (solo lectura): cuantas senales de Defender hay y si alguna coincide con el Detection ID. Imprime siempre un resultado, tambien cuando es cero.
  Al final imprime los comandos de solo lectura para Ubuntu (Manager/Filebeat) con los RecordId reales.
  EICAR es un archivo de PRUEBA inofensivo. Este script NO lo crea ni desactiva Defender.
#>
param([int]$Horas = 6, [int[]]$RecordIds = @(10357, 10359))
$ErrorActionPreference = 'Continue'
$canal = 'Microsoft-Windows-Windows Defender/Operational'
Write-Host "`n== 1. Eventos de Defender (ultimas $Horas h): 1116 deteccion, 1117 accion ==" -ForegroundColor Cyan
$ev = Get-WinEvent -FilterHashtable @{ LogName = $canal; Id = 1116, 1117; StartTime = (Get-Date).AddHours(-$Horas) } -ErrorAction SilentlyContinue
$ids = @()
if (-not $ev) { Write-Host 'Sin eventos 1116/1117 en el periodo.' }
foreach ($e in $ev | Sort-Object TimeCreated) {
  $x = [xml]$e.ToXml(); $d = @{}; foreach ($n in $x.Event.EventData.Data) { $d[$n.Name] = $n.'#text' }
  $ids += $d['Detection ID']
  '{0:HH:mm:ss} id={1} RecordId={2} amenaza={3} gravedad={4} accion={5} DetectionID={6}' -f $e.TimeCreated, $e.Id, $e.RecordId, $d['Threat Name'], $d['Severity Name'], $d['Action Name'], $d['Detection ID']
}
Write-Host "`n== 2. Servicios y agente Wazuh ==" -ForegroundColor Cyan
Get-Service EventLog, WazuhSvc -ErrorAction SilentlyContinue | Format-Table Name, Status, StartType -AutoSize
$dir = 'C:\Program Files (x86)\ossec-agent'
$admin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $admin) {
  Write-Host 'Terminal SIN privilegios: ossec.conf y ossec.log no se pueden leer. Repita en PowerShell como Administrador para la etapa 2.' -ForegroundColor Yellow
} else {
  Write-Host '-- Bloque(s) de ossec.conf que mencionan Defender (con 3 lineas antes y 8 despues, para ver <log_format> y <query> completos):'
  $c = Select-String -Path "$dir\ossec.conf" -Pattern 'Windows Defender' -Context 3, 8
  if (-not $c) { Write-Host 'NINGUN bloque menciona Windows Defender en ossec.conf.' -ForegroundColor Red }
  $c | ForEach-Object { $_.Context.PreContext; $_.Line; $_.Context.PostContext; '---' }
  Write-Host '-- ossec.log: ultimas 20 lineas sobre Defender, EvtSubscribe, eventlog o desconexion del Manager:'
  $l = Select-String -Path "$dir\ossec.log" -Pattern 'Defender|EvtSubscribe|eventlog service|Unable to collect|Lost connection|Connected to the server' | Select-Object -Last 20
  if (-not $l) { Write-Host '(ninguna linea coincide)' } else { $l | ForEach-Object { $_.Line } }
  Write-Host '-- Estado actual del canal en Windows (debe decir enabled: true):'
  wevtutil gl $canal | Select-String 'enabled|name:'
}
Write-Host "`n== 3. IncideSec (solo lectura) ==" -ForegroundColor Cyan
$sal = & (Join-Path $PSScriptRoot '..\..\..\backend\scripts\probar-wazuh-resultado.ps1') -Minutos ($Horas * 60) 2>&1 | Out-String
$m = $sal -split "`n" | Where-Object { $_ -match 'Defender|EICAR|\| 1116|\| 1117|62\d{3}' }
if ($m) { $m } else { Write-Host "Senales de Defender importadas en las ultimas $Horas h: 0 (ninguna con amenaza, 1116, 1117 ni regla 62xxx)." -ForegroundColor Yellow }
$rec = $RecordIds -join ' '
Write-Host @"

== 4. En Ubuntu Victus (solo lectura; pida la clave sudo UNA vez con 'sudo -v') ==
sudo -v
# a) alerta en el Manager (campos exactos; si falta jq: sudo apt list --installed 2>/dev/null | grep -c '^jq/')
sudo jq -c 'select(.agent.id=="001" and (.data.win.system.eventID=="1116" or .data.win.system.eventID=="1117")) | {t:.timestamp,id:.id,rule:.rule.id,level:.rule.level,desc:.rule.description,rec:.data.win.system.eventRecordID,det:.data.win.eventdata.detectionID,amenaza:.data.win.eventdata.threatName}' /var/ossec/logs/alerts/alerts.json | tail -n 10
# b) sin jq (texto): ultima coincidencia de EICAR y de los RecordId reales $rec
sudo grep -F 'EICAR_Test_File' /var/ossec/logs/alerts/alerts.json | tail -n 2 | cut -c1-1800
sudo grep -E '"eventRecordID":"(10357|10359)"' /var/ossec/logs/alerts/alerts.json | tail -n 2 | cut -c1-600
# c) reglas reales de Defender instaladas (id, nivel y condicion de 1116/1117)
sudo grep -n -B2 -A8 -E 'eventID.*(1116|1117)|1116|1117' /var/ossec/ruleset/rules/0600-win-wdefender_rules.xml | head -70
# d) archivado: SOLO si ya esta habilitado (no lo habilite ahora)
sudo grep -c '<logall_json>yes</logall_json>' /var/ossec/etc/ossec.conf
# e) agente 001 conectado y Filebeat
sudo /var/ossec/bin/agent_control -i 001 | head -12
systemctl is-active filebeat; sudo journalctl -u filebeat --since '2026-12-09 21:40' --no-pager | tail -n 12
# f) errores recientes del Manager
sudo tail -n 80 /var/ossec/logs/ossec.log | grep -iE 'error|critical|defender'
Si la alerta esta en alerts.json pero no en IncideSec: Filebeat/Indexer o PULL. Si NO esta: el agente no la envio (etapa 2) o el Manager no la genero (c).
"@
