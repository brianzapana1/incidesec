# Wazuh local para IncideSec (Ubuntu 24.04, red local)

Procedimiento único: `wazuh-ubuntu.sh` (verificar → antes → instalar → despues → certificados → firewall). Wazuh Manager + Indexer + Dashboard en el mismo equipo; no se publica nada a Internet. Regresión: `bash deploy/wazuh/test-wazuh-ubuntu.sh` (sudo, curl y systemctl falsos; no instala ni toca el firewall).

| Paso | Comando | Cambia el sistema |
|---|---|---|
| 1 | `bash wazuh-ubuntu.sh verificar` | No (solo lectura): recursos, puertos y SHA-256 del asistente frente al **aprobado** |
| 2 | `bash wazuh-ubuntu.sh antes` | No: lista PASS/FALLA/MANUAL previa a instalar (instalación previa, SSH, ufw, usuario) |
| 3 | `INCIDESEC_CONFIRMO_INSTALAR=si bash wazuh-ubuntu.sh instalar` | Sí: instala servicios (sudo). **Se niega** si el SHA-256 descargado no es el de `instalador-aprobado.txt` |
| 4 | `bash wazuh-ubuntu.sh despues` | No: clasifica NO_INSTALADO / PARCIAL / COMPLETO |
| 5 | `bash wazuh-ubuntu.sh certificados <IP_UBUNTU> --ca <root-ca.pem>` | No: cadena, identidad (IP/nombre) y expiración por puerto |
| 6 | `bash wazuh-ubuntu.sh firewall --agentes <CIDR> --backend <IP> [--dashboard <CIDR>] [--ssh <CIDR>]` (con `INCIDESEC_CONFIRMO_FIREWALL=si` para aplicar) | Sí: ufw, mínimo privilegio; **nunca activa ufw** |

## Integridad del asistente (limitación declarada)
El asistente se descarga solo de `https://packages.wazuh.com/<versión>/wazuh-install.sh`. `instalador-aprobado.txt` guarda la versión y el SHA-256 del archivo que usted **inspeccionó**; `instalar` ejecuta únicamente un archivo con ese hash y no lo vuelve a descargar. Ese hash se calculó localmente: **no es una prueba independiente de autenticidad** (no se encontró una referencia oficial independiente). Para cambiar de versión, inspeccione el archivo nuevo y actualice ese archivo por Git.

## Secretos
`umask 077`; el directorio de instalación (`~/wazuh-instalacion`) es 700; `instalacion.log` y `wazuh-install-files.tar` son 600. La salida del instalador va **solo** al log (nunca a la pantalla); el script no imprime credenciales. Guárdelas en un gestor y borre el log.

## Firewall de mínimo privilegio (propuesta; no se aplica sin confirmación)
| Puerto | Origen permitido | Para qué |
|---|---|---|
| 1514/tcp, 1515/tcp | `--agentes` (CIDR de los equipos con agente) | eventos y registro de agentes |
| 9200/tcp (Indexer), 55000/tcp (API) | solo `--backend` (IP del servidor IncideSec) | importación PULL |
| 443/tcp (Dashboard) | `--dashboard` (CIDR de administración) | administración |
| 22/tcp | `--ssh` | evitar cortar su propia sesión |
Indexer↔Dashboard/Manager y el puerto 9300 son locales (127.0.0.1): sin regla. ufw **inactivo** = agregar reglas no filtra nada; activarlo sin permitir SSH corta la conexión. El script no ejecuta `ufw enable`, no usa `eval` y rechaza CIDR inválidos o `0.0.0.0/0`.

## Certificados
`certificados` exige `--ca` (el `root-ca.pem` está en `wazuh-install-files.tar` tras instalar) y comprueba con `openssl s_client -verify_return_error -verify_ip/-verify_hostname`: cadena de confianza hasta esa CA, identidad y vencimiento (`--min-dias`, 30 por defecto). Sin CA no hay PASS. IncideSec debe confiar en esa CA para verificar TLS; no se desactiva la verificación.

## Recuperación (instalación parcial o fallida)
1. **Antes de instalar:** `antes` debe terminar sin FALLA y guarde copia de `client.keys`/`ossec.conf` de los agentes que ya existan.
2. **Detectar una instalación parcial:** `despues` imprime `ESTADO: PARCIAL` si hay rastros (`/var/ossec`, `/var/lib/wazuh-indexer`, `/usr/share/wazuh-dashboard`, paquetes `wazuh-*`) y no están activos los tres servicios; `instalar` también termina con el código del instalador y muestra las últimas líneas del log sin credenciales.
3. **Qué NO hacer:** no repetir `instalar` encima, no borrar directorios a mano, no tocar agentes.
4. **Recuperación controlada (requiere su autorización y es destructiva para Wazuh):** el propio asistente trae una opción de desinstalación documentada por Wazuh; ejecútela solo tras guardar `instalacion.log` y los respaldos, revise `antes` hasta que quede sin FALLA y reinstale. Este script no la ejecuta.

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
