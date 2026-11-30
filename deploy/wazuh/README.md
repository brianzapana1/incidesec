# Wazuh local para IncideSec (Ubuntu 24.04, red local)

Procedimiento único: `wazuh-ubuntu.sh` (verificar → instalar → certificados → firewall → estado). Wazuh Manager + Indexer + Dashboard en el mismo equipo; no se publica nada a Internet.

| Paso | Comando | Cambia el sistema |
|---|---|---|
| 1 | `bash wazuh-ubuntu.sh verificar` | No (solo lectura) |
| 2 | `INCIDESEC_CONFIRMO_INSTALAR=si bash wazuh-ubuntu.sh instalar` | Sí: instala servicios (sudo) |
| 3 | `bash wazuh-ubuntu.sh certificados <IP_UBUNTU>` | No |
| 4 | `bash wazuh-ubuntu.sh firewall <CIDR_LAN>` (con `INCIDESEC_CONFIRMO_FIREWALL=si` para aplicar) | Sí: ufw, solo LAN |
| 5 | `bash wazuh-ubuntu.sh estado` | No |

Requisito de versión: el Manager debe ser **igual o posterior** a la versión del agente que reporte a él (agente 4.14.x → asistente 4.14).

## Agente Windows (cambia a qué manager reporta; haga respaldo y reversión)
Desde PowerShell elevado en el equipo con el agente; la reversión es copiar de vuelta `ossec.conf` y `client.keys` y `Restart-Service WazuhSvc`:
```powershell
$o='C:\Program Files (x86)\ossec-agent'; $b="$env:USERPROFILE\Documents\respaldo-wazuh-agente-$(Get-Date -Format yyyyMMdd-HHmmss)"
New-Item -ItemType Directory $b | Out-Null; Copy-Item "$o\ossec.conf","$o\client.keys" $b
(Get-Content "$o\ossec.conf") -replace '<address>.*?</address>','<address><IP_UBUNTU></address>' | Set-Content "$o\ossec.conf"
& "$o\agent-auth.exe" -m <IP_UBUNTU>
Restart-Service WazuhSvc; Get-Content "$o\ossec.log" -Tail 20
```
Microsoft Defender: el agente de Windows lee el canal `Microsoft-Windows-Windows Defender/Operational` si el bloque `<localfile>` correspondiente está en `ossec.conf` (Wazuh lo trae en el módulo de eventos de Windows); verifique en el Dashboard que lleguen eventos del grupo de Defender antes de importar.

## Conexión con IncideSec (importación PULL)
1. En IncideSec (React, usuario con `FUENTES_GESTIONAR` y `AGENTES_*`) cree una fuente **WAZUH PULL**: `managerUrl = https://<IP_UBUNTU>:55000`, índice `wazuh-alerts-4.x-*`.
2. Credencial de servicio de **mínimo privilegio** (solo lectura en API e Indexer), cargada desde la pantalla de credenciales; nunca por texto plano ni en Git.
3. Backend: `INCIDESEC_WAZUH_PULL_HABILITADO=true` y el destino permitido en `INCIDESEC_SALIENTES_CONFIABLES=<nombre>:55000=<IP_UBUNTU>` (reinicio del backend). El sondeo es programado con paginación por cursor y deduplicación; IncideSec verifica TLS siempre.
4. Pruebe con «Consultar ahora» y con el asistente de verificación de fuentes (solo lectura). Las alertas importadas son **señales**: una persona las revisa, las asocia o las descarta. No hay contención automática de equipos.

## Evidencia de que funciona
No se ha ejecutado en este repositorio una instalación real de Wazuh Manager en el equipo Ubuntu del autor; los comandos siguen la documentación del asistente oficial. Registre aquí la salida de `estado` y `certificados` cuando se ejecuten.
