<#
.SYNOPSIS
  Diagnostico de SOLO LECTURA del camino Defender -> agente Wazuh -> Manager -> IncideSec para una deteccion EICAR. No cambia configuracion, no reinicia nada, no borra registros.
.DESCRIPTION
  .\escenarios\01-local\windows\diagnostico-eicar.ps1 [-Horas 6]
  Etapa 1 (sin privilegios): eventos 1116/1117 de Defender (RecordId, hora, amenaza, Detection ID) y estado del servicio WazuhSvc.
  Etapa 2 (solo si la terminal es de ADMINISTRADOR): ossec.conf del agente (bloques de Defender / eventchannel) y ultimas lineas de ossec.log con Defender o errores.
  Etapa 3: IncideSec (senales Defender importadas, via backend\scripts\probar-wazuh-resultado.ps1). Los comandos de Ubuntu (Manager/Indexer) se imprimen al final; los ejecuta el propietario.
  EICAR es un archivo de PRUEBA inofensivo. Este script NO crea el archivo ni desactiva Defender.
#>
param([int]$Horas = 6)
$ErrorActionPreference = 'Continue'
$canal = 'Microsoft-Windows-Windows Defender/Operational'
Write-Host "`n== 1. Eventos de Defender (ultimas $Horas h): 1116 deteccion, 1117 accion ==" -ForegroundColor Cyan
$ev = Get-WinEvent -FilterHashtable @{ LogName = $canal; Id = 1116, 1117; StartTime = (Get-Date).AddHours(-$Horas) } -ErrorAction SilentlyContinue
if (-not $ev) { Write-Host 'Sin eventos 1116/1117 en el periodo.' }
foreach ($e in $ev | Sort-Object TimeCreated) {
  $x = [xml]$e.ToXml(); $d = @{}; foreach ($n in $x.Event.EventData.Data) { $d[$n.Name] = $n.'#text' }
  '{0:HH:mm:ss} id={1} RecordId={2} amenaza={3} gravedad={4} accion={5} DetectionID={6}' -f $e.TimeCreated, $e.Id, $e.RecordId, $d['Threat Name'], $d['Severity Name'], $d['Action Name'], $d['Detection ID']
}
Write-Host "`n== 2. Agente Wazuh ==" -ForegroundColor Cyan
Get-Service WazuhSvc -ErrorAction SilentlyContinue | Format-Table Name, Status -AutoSize
$dir = 'C:\Program Files (x86)\ossec-agent'
$admin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $admin) {
  Write-Host 'Terminal SIN privilegios: ossec.conf y ossec.log no se pueden leer. Repita en PowerShell como Administrador para la etapa 2.' -ForegroundColor Yellow
} else {
  Write-Host '-- Bloques <localfile> con eventchannel / Defender en ossec.conf:'
  Select-String -Path "$dir\ossec.conf" -Pattern 'Defender|eventchannel|<query>' -Context 1, 1 | ForEach-Object { $_.Line.Trim() } | Select-Object -Unique
  Write-Host '-- Ultimas lineas de ossec.log con Defender o errores del canal:'
  Select-String -Path "$dir\ossec.log" -Pattern 'Defender|eventchannel|ERROR|WARNING' | Select-Object -Last 15 | ForEach-Object { $_.Line }
}
Write-Host "`n== 3. IncideSec (solo lectura) ==" -ForegroundColor Cyan
& (Join-Path $PSScriptRoot '..\..\..\backend\scripts\probar-wazuh-resultado.ps1') -Minutos ($Horas * 60) 2>&1 | Select-String -Pattern 'Defender|62|1116|1117|EICAR|Incidentes creados|rows' | ForEach-Object { $_.Line }
Write-Host @'

== 4. En Ubuntu Victus (terminal del propietario; solo lectura; pide la clave sudo) ==
  RID=<RecordId del evento 1116 de arriba>
  sudo grep -F "$RID" /var/ossec/logs/alerts/alerts.json | head -c 2500; echo
  sudo grep -c 'EICAR' /var/ossec/logs/alerts/alerts.json
  sudo grep -n -B1 -A6 '1116' /var/ossec/ruleset/rules/0600-win-wdefender_rules.xml | head -60
  sudo tail -n 60 /var/ossec/logs/ossec.log | grep -iE 'error|warn|defender'
Si la alerta esta en alerts.json pero no en IncideSec: Filebeat/Indexer o PULL. Si NO esta: el agente no la envio o el Manager no la decodifico (ver etapa 2).
'@
