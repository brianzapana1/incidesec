# Procedimiento: conectar IncideSec con el Wazuh real de Azure (laboratorio)

Fecha: 2026-11-13. Estado: **PREPARADO, NO EJECUTADO.** Este documento describe pasos; ninguno de los cambios de la parte B se aplicó. El código que los usa está IMPLEMENTADO y PROBADO con simulador (informe `docs/pruebas/2026-11-13/INFORME_HITO_WAZUH_REAL.md`).

Reglas que rigen todo el procedimiento:
- Ningún secreto se escribe en archivos versionados, capturas, mensajes ni en el historial de la consola. Las contraseñas se teclean en avisos ocultos (`Read-Host -AsSecureString`, `curl -u usuario` sin contraseña).
- Nunca `curl -k`, `verify=false` ni trust-all. Los comandos usan `--cacert`.
- Los puertos 9200 (Indexer) y 55000 (Manager API) **no** se abren a Internet. Solo se alcanzan por la red privada del laboratorio (Tailscale).
- Tailscale es la conectividad de **este laboratorio**, no un requisito de IncideSec (ver §E).

## Entorno observado (2026-11-13, desde BRIANPC)

| Elemento | Observado | Cómo se obtuvo |
|---|---|---|
| Servidor | `vm-incidesec-wazuh`, Ubuntu 24.04, Wazuh 4.14.10 (dato del estudiante) | — |
| IP Tailscale del servidor | `100.90.235.64` (rango CGNAT 100.64.0.0/10) | dato del estudiante |
| `:55000` (Manager API) | TCP abierto. Certificado **autofirmado** `CN=wazuh.com, O=Wazuh`, SAN `DNS:localhost`, vigente 2026-11-13 a 2027-11-13 | handshake TLS sin confiar en el certificado (se abortó tras leerlo) |
| `:443` (Dashboard) | TCP abierto. Certificado `CN=wazuh-dashboard` emitido por la CA de Wazuh (`L=California, O=Wazuh, OU=Wazuh`), SAN `IP:127.0.0.1` | ídem |
| `:9200` (Indexer) | **Conexión rechazada** (el host responde; el puerto no escucha en esa interfaz o lo bloquea un cortafuegos) | `TcpClient` |
| MagicDNS | Activo en la tailnet; el nombre corto `vm-incidesec-wazuh` **no** resuelve desde BRIANPC | `Resolve-DnsName`, `tailscale dns status` |

Consecuencias:
1. Ninguno de los dos certificados vale para `100.90.235.64` ni para un nombre de laboratorio: la verificación TLS de IncideSec fallará (`TLS_NOMBRE_NO_COINCIDE` o `TLS_CA_NO_CONFIABLE` en la auditoría) hasta corregir la identidad (B1).
2. El Indexer no es alcanzable desde el backend: hay que exponerlo **solo** a la red privada (B2).

## A. Diagnóstico de solo lectura (no cambia nada)

### A.1 Desde BRIANPC (PowerShell)

```powershell
# Puertos (solo conexión TCP, sin datos)
Test-NetConnection 100.90.235.64 -Port 9200
Test-NetConnection 100.90.235.64 -Port 55000

# Certificado presentado por un puerto (no lo acepta: el handshake se aborta después de leerlo)
$p = 55000
$c = [Net.Sockets.TcpClient]::new('100.90.235.64', $p)
$cb = [Net.Security.RemoteCertificateValidationCallback]{ param($s,$ce,$ch,$e) $script:cert = [Security.Cryptography.X509Certificates.X509Certificate2]::new($ce); $script:err = $e; $false }
$ssl = [Net.Security.SslStream]::new($c.GetStream(), $false, $cb)
try { $ssl.AuthenticateAsClient('wazuh.incidesec.internal') } catch {}
$script:cert | Format-List Subject, Issuer, NotBefore, NotAfter
($script:cert.Extensions | Where-Object { $_.Oid.Value -eq '2.5.29.17' }).Format($false)
"Errores: $script:err"
$c.Close()
```

### A.2 En el servidor (SSH, comandos de lectura)

```bash
# Qué escucha y en qué interfaz
sudo ss -tlnp | grep -E ':(9200|55000|443)\b'

# Configuración de red y TLS del Indexer
sudo grep -nE '^(network\.host|http\.port|plugins\.security\.ssl\.http\.)' /etc/wazuh-indexer/opensearch.yml

# Identidad de los certificados actuales
sudo openssl x509 -in /etc/wazuh-indexer/certs/indexer.pem -noout -subject -issuer -dates -ext subjectAltName
sudo openssl x509 -in /etc/wazuh-indexer/certs/root-ca.pem -noout -subject -dates
sudo openssl x509 -in /var/ossec/api/configuration/ssl/server.crt -noout -subject -issuer -dates -ext subjectAltName

# Cortafuegos del sistema
sudo ufw status verbose

# Agentes y grupo centralizado
sudo /var/ossec/bin/agent_control -l
sudo /var/ossec/bin/agent_groups -l -g incidesec-lab-windows
sudo /var/ossec/bin/agent_groups -S -i 001
sudo /var/ossec/bin/agent_groups -S -i 002

# Alertas NUEVAS tras limpiar ossec.conf en los equipos (últimos 30 min, por agente y regla)
sudo jq -r 'select(.agent.id=="001" or .agent.id=="002") | [.timestamp[0:16], .agent.id, .rule.id] | @tsv' \
  /var/ossec/logs/alerts/alerts.json | tail -n 2000 | awk -v d="$(date -u -d '30 min ago' +%Y-%m-%dT%H:%M)" '$1 >= d' \
  | cut -f2,3 | sort | uniq -c | sort -rn | head -20
```

Nota sobre la última consulta: `timestamp` de la alerta está en la zona del servidor (`+0000` si la VM usa UTC). Compruébelo con `timedatectl`.

### A.3 Contrato del Indexer (en el servidor, con un usuario que ya tenga acceso; `curl` pide la contraseña)

```bash
CA=/etc/wazuh-indexer/certs/root-ca.pem
# Tipos de los campos que usa IncideSec (esperado: timestamp=date, id=keyword, agent.id=keyword)
curl --cacert "$CA" -u admin "https://127.0.0.1:9200/wazuh-alerts-4.x-*/_mapping/field/timestamp,id,agent.id,rule.id?pretty"

# La misma forma de consulta que envía IncideSec (2 alertas de 001/002, orden timestamp+id, sort en epoch_millis)
curl --cacert "$CA" -u admin -H 'Content-Type: application/json' "https://127.0.0.1:9200/wazuh-alerts-4.x-*/_search?pretty" -d '{
  "size": 2, "track_total_hits": false, "_source": {"includes": ["id","timestamp","agent.id","rule.id","rule.level","data.win.system.eventID","data.win.system.channel"]},
  "sort": [{"timestamp": {"order": "asc"}}, {"id": {"order": "asc"}}],
  "query": {"bool": {"filter": [{"terms": {"agent.id": ["001","002"]}},
                                {"range": {"timestamp": {"gte": "now-1h", "format": "strict_date_optional_time||epoch_millis"}}}]}}}'
```

Resultado esperado para que el contrato coincida con el código: cada `hits.hits[].sort` es `[<número entero de ms>, "<id texto>"]`. Si el segundo valor no es texto o el primero no es entero, IncideSec responde `RESPUESTA_INVALIDA` (auditado) y **no** registra nada.

### A.4 Azure (solo lectura)

```powershell
az network nsg list --query "[].{nsg:name, rg:resourceGroup}" -o table
az network nsg rule list -g <grupo> --nsg-name <nsg> --query "[?direction=='Inbound'].{n:name,p:destinationPortRange,src:sourceAddressPrefix,acc:access}" -o table
```

Debe confirmarse que **ninguna** regla de entrada permite 9200 ni 55000 desde `Internet` o `*`.

## B. Cambios que requieren autorización (no ejecutados)

Orden recomendado y alcance de cada uno. Cada paso se puede revertir restaurando el archivo respaldado.

### B1. Identidad TLS verificable (servidor; requiere autorización para tocar certificados)

Nombre de laboratorio propuesto: `wazuh.incidesec.internal` (`.internal` está reservado para uso privado; no depende de MagicDNS ni del nombre de la cuenta de Tailscale). IncideSec no necesita que ese nombre resuelva: conecta a la IP fijada y verifica el certificado contra el nombre (§C).

Se emite un certificado **nuevo** firmado por la **CA existente** de Wazuh, sin regenerar la CA ni los certificados de transporte del clúster:

```bash
sudo -i
mkdir -p /root/incidesec-tls && cd /root/incidesec-tls
# La CA del despliegue: wazuh-install-files.tar (instalación asistida) contiene wazuh-certificates/root-ca.pem y root-ca.key
tar -xf /root/wazuh-install-files.tar wazuh-install-files/root-ca.pem wazuh-install-files/root-ca.key   # ajuste la ruta real
cp /etc/wazuh-indexer/opensearch.yml opensearch.yml.respaldo
cp /var/ossec/api/configuration/api.yaml api.yaml.respaldo
openssl req -new -nodes -newkey rsa:2048 -keyout incidesec-http.key -out incidesec-http.csr -subj "/O=IncideSec Lab/CN=wazuh.incidesec.internal"
printf 'subjectAltName=DNS:wazuh.incidesec.internal,DNS:localhost,IP:127.0.0.1\nextendedKeyUsage=serverAuth\nkeyUsage=digitalSignature,keyEncipherment\n' > san.ext
openssl x509 -req -in incidesec-http.csr -CA wazuh-install-files/root-ca.pem -CAkey wazuh-install-files/root-ca.key -CAcreateserial \
  -out incidesec-http.pem -days 365 -sha256 -extfile san.ext
openssl verify -CAfile wazuh-install-files/root-ca.pem incidesec-http.pem
shred -u wazuh-install-files/root-ca.key   # la clave de la CA no se deja suelta
```

Se incluyen `localhost` y `127.0.0.1` para que Dashboard y Filebeat, que hablan con `127.0.0.1`, sigan validando.

- **Indexer (capa HTTP solamente):** copiar `incidesec-http.pem` y `.key` a `/etc/wazuh-indexer/certs/` (propietario `wazuh-indexer`, modo 400) y cambiar en `opensearch.yml` solo `plugins.security.ssl.http.pemcert_filepath` y `plugins.security.ssl.http.pemkey_filepath`. La capa de transporte no cambia. `systemctl restart wazuh-indexer`.
- **Manager API:** copiar el mismo par a `/var/ossec/api/configuration/ssl/` (propietario `wazuh:wazuh`, modo 400) y en `api.yaml`: `https: {enabled: yes, key: "incidesec-http.key", cert: "incidesec-http.pem", use_ca: False}`. `systemctl restart wazuh-manager`.
- Reversión: restaurar `opensearch.yml.respaldo` / `api.yaml.respaldo` y reiniciar.

### B2. Indexer alcanzable solo por la red privada (servidor y cortafuegos)

> **Corregido el 2026-11-13 (revisión previa al piloto):** la versión anterior de este paso indicaba `network.host: "0.0.0.0"`. Eso **no** se hace: cambia también la capa de transporte y deja el Indexer escuchando en todas las interfaces, incluida la de Azure. Para el Indexer se usa la alternativa 1a (proxy Nginx, el Indexer sigue en loopback) o la 2 (`http.host` con la IP de Tailscale y `transport.host: 127.0.0.1`) de `docs/arquitectura/MULTIEMPRESA_WAZUH.md` §3 (paso 5 de §F). Las reglas UFW de abajo siguen siendo válidas para limitar los puertos a `tailscale0`.

Limitar los puertos con el cortafuegos del sistema a la interfaz de Tailscale:

```bash
sudo ufw allow in on tailscale0 to any port 9200 proto tcp
sudo ufw allow in on tailscale0 to any port 55000 proto tcp
sudo ufw deny 9200/tcp
sudo ufw deny 55000/tcp
```

Antes de `ufw enable`, comprobar que existe la regla del SSH en uso para no perder el acceso. En la consola de Tailscale, una ACL puede restringir 9200 y 55000 al equipo que ejecuta IncideSec (BRIANPC). El NSG de Azure no debe tener reglas de entrada para esos puertos (A.4).

### B3. Usuarios de servicio con permisos mínimos

**Indexer** (rol que solo lee alertas):

```bash
CA=/etc/wazuh-indexer/certs/root-ca.pem
curl --cacert "$CA" -u admin -X PUT "https://127.0.0.1:9200/_plugins/_security/api/roles/incidesec_lector_alertas" -H 'Content-Type: application/json' \
  -d '{"cluster_permissions": ["cluster:monitor/main"], "index_permissions": [{"index_patterns": ["wazuh-alerts-4.x-*"], "allowed_actions": ["read"]}]}'
read -rs -p 'Contrasena para incidesec_lector: ' P; echo
curl --cacert "$CA" -u admin -X PUT "https://127.0.0.1:9200/_plugins/_security/api/internalusers/incidesec_lector" -H 'Content-Type: application/json' \
  --data-binary @- <<< "{\"password\": \"$P\", \"backend_roles\": []}"; unset P
curl --cacert "$CA" -u admin -X PUT "https://127.0.0.1:9200/_plugins/_security/api/rolesmapping/incidesec_lector_alertas" -H 'Content-Type: application/json' \
  -d '{"users": ["incidesec_lector"]}'
```

`cluster:monitor/main` (solo lectura de `GET /`) es necesario porque la verificación de conexión lee ahí `cluster_uuid` y versión (`WazuhPullService`, `OperacionesWazuh`); con `cluster_permissions: []` ese paso respondería 403 y la instalación dedicada no podría confirmarse. **POR VERIFICAR** en la sesión real con `GET /` del usuario de servicio (200 esperado).

Comprobación: con `incidesec_lector`, `GET /` responde 200 y `_search` sobre `wazuh-alerts-4.x-*` responde 200; sobre `wazuh-archives-*` o `.opendistro_security` responde 403. Nota: volver a ejecutar `securityadmin.sh` con los YAML del instalador puede sobrescribir usuarios creados por la API; documente el usuario en esos YAML si se usa ese flujo.

**Manager API** (solo `agent:read` de los agentes del laboratorio). Mientras el certificado siga siendo el autofirmado de SAN `localhost`, en el propio servidor se verifica contra él mismo (`--cacert server.crt`, sin `-k`):

```bash
CA=/var/ossec/api/configuration/ssl/server.crt     # tras B1: la root-ca.pem de Wazuh
API=https://localhost:55000
TOKEN=$(curl -s --cacert "$CA" -u wazuh-wui -X POST "$API/security/user/authenticate?raw=true")
read -rs -p 'Contrasena para incidesec_api_ro: ' P; echo
curl -s --cacert "$CA" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -X POST "$API/security/users" \
  --data-binary @- <<< "{\"username\": \"incidesec_api_ro\", \"password\": \"$P\"}"; unset P
curl -s --cacert "$CA" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -X POST "$API/security/policies" \
  -d '{"name": "incidesec_agentes_lab", "policy": {"actions": ["agent:read"], "resources": ["agent:id:001", "agent:id:002"], "effect": "allow"}}'
curl -s --cacert "$CA" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -X POST "$API/security/roles" -d '{"name": "incidesec_agentes_ro"}'
# Con los ids devueltos (no adivinarlos):
curl -s --cacert "$CA" -H "Authorization: Bearer $TOKEN" -X POST "$API/security/roles/<rol_id>/policies?policy_ids=<politica_id>"
curl -s --cacert "$CA" -H "Authorization: Bearer $TOKEN" -X POST "$API/security/users/<usuario_id>/roles?role_ids=<rol_id>"
```

La política por `agent:group:incidesec-lab-windows` es una alternativa más escalable; **no** se verificó en la documentación leída, por eso se proponen los ids.

### B4. Confianza y credenciales en BRIANPC (solo variables de la sesión)

Truststore PKCS12 con **solo** la CA pública de Wazuh (`root-ca.pem` copiado del servidor; nunca la `.key`), fuera de OneDrive:

```powershell
$dir = Join-Path $env:LOCALAPPDATA 'IncideSec'
$env:INCIDESEC_WAZUH_TRUSTSTORE_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR((Read-Host 'Clave del truststore' -AsSecureString)))
keytool -importcert -noprompt -alias wazuh-root-ca -file "$dir\wazuh-root-ca.pem" -keystore "$dir\wazuh-truststore.p12" -storetype PKCS12 -storepass:env INCIDESEC_WAZUH_TRUSTSTORE_PASSWORD
$env:INCIDESEC_WAZUH_TRUSTSTORE = "$dir\wazuh-truststore.p12"
```

Destinos administrados con IP fijada (D-WZ-01) y bandera:

```powershell
$env:INCIDESEC_SALIENTES_CONFIABLES = 'wazuh.incidesec.internal:9200=100.90.235.64,wazuh.incidesec.internal:55000=100.90.235.64'
$env:INCIDESEC_WAZUH_PULL_HABILITADO = 'true'
```

**Vía preferida desde V7 (2026-11-13):** con la clave maestra cargada (`ESQUEMA_ACADEMICO_1_0.md` §6), las dos identidades de servicio se registran desde la interfaz (Integraciones › Fuentes › credenciales salientes, con reautenticación) y quedan cifradas en `credenciales_salientes_fuente`, ligadas a organización, fuente, propósito y destino. Así no hace falta ninguna variable `INCIDESEC_WAZUH_CRED_*`. Sin clave maestra, el registro responde 503 y queda la vía siguiente, solo para el laboratorio.

Alternativa sin V7 — credenciales ligadas a la organización y al destino (el UUID es el de «Laboratorio A», visible en la sesión del ADMIN o con la consulta de solo lectura del informe). La contraseña se pide oculta y nunca se imprime:

```powershell
function Set-CredWazuh([string]$var, [string]$org, [string]$destino, [string]$usuario) {
  $s = Read-Host "Contrasena de $usuario" -AsSecureString
  $p = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($s))
  Set-Item "Env:$var" (@{ organizacion = $org; destino = $destino; usuario = $usuario; password = $p } | ConvertTo-Json -Compress)
  Remove-Variable p
}
Set-CredWazuh INCIDESEC_WAZUH_CRED_IDX '<uuid-org-laboratorio-a>' 'wazuh.incidesec.internal:9200' 'incidesec_lector'
Set-CredWazuh INCIDESEC_WAZUH_CRED_MGR '<uuid-org-laboratorio-a>' 'wazuh.incidesec.internal:55000' 'incidesec_api_ro'
```

Luego, en la misma ventana: `.\scripts\iniciar.cmd lab`.

### B5. Datos en `Incidesec_test` (requiere autorización: escriben registros)

Con la sesión del ADMIN de **Laboratorio A** (`lab-brian-a.example`) en la interfaz:
1. Integraciones › Fuentes › Nueva fuente: tipo WAZUH, modo PULL, clave `wazuh-azure-lab`, endpoint `https://wazuh.incidesec.internal:9200`, índice `wazuh-alerts-4.x-*`, URL del Manager `https://wazuh.incidesec.internal:55000`, referencia del Manager `env:INCIDESEC_WAZUH_CRED_MGR`, referencia de secreto `env:INCIDESEC_WAZUH_CRED_IDX`, intervalo 300. Activar.
2. Integraciones › Agentes: solicitar `001` (BRIANPC) y `002` (BRIAN) para esa fuente y aprobarlos (reautenticación). Los dos equipos quedan en **una** organización de laboratorio; la identidad la da el registro aprobado, no el nombre del equipo, la IP ni el grupo de Wazuh.
3. Fuentes › «Consultar ahora» (primer sondeo: ventana de 24 h). Repetir para comprobar deduplicación (0 nuevas). Señales: revisar las alertas como PENDIENTES.
4. Aislamiento: con el ADMIN de **Laboratorio B**, comprobar que no ve la fuente ni las señales de A (404) y que una fuente de B que apunte al mismo Wazuh responde `CREDENCIAL_NO_DISPONIBLE` (la credencial está ligada a A).

Permisos: el 2026-11-13 la consulta de solo lectura mostró que los ADMIN de A y B **ya tienen** `FUENTES_*`, `AGENTES_*` y `SENALES_*` (discrepancia con `ESTADO_ACTUAL.md`, que da `conceder_permisos_integraciones_lab.sql` por no ejecutado). No hace falta conceder nada.

## C. Por qué la IP fijada no abre un SSRF (D-WZ-01)

- La lista `INCIDESEC_SALIENTES_CONFIABLES` es del **operador** (variable de entorno), nunca de un usuario. Un ADMIN solo puede escribir en su fuente la URL exacta `host:puerto` que el operador declaró; cualquier otra IP de Tailscale (o del rango 100.64/10) sigue rechazada (`DESTINO_INTERNO`).
- Con `=ip` no se consulta DNS: el nombre no puede «re-apuntarse» a otro destino (sin DNS rebinding). El cliente conecta a esa IP y verifica el certificado contra el nombre.
- Ni fijada se admite loopback, `any`, link-local o metadatos de nube (169.254.169.254), multicast ni rangos reservados.
- HTTPS obligatorio, puertos de la lista (443, 9200, 55000), sin redirecciones, TLS 1.2/1.3 con verificación de identidad.
- La credencial va ligada a organización **y** destino: un ADMIN de otra organización que apunte su fuente al mismo Wazuh no obtiene la credencial (409 `CREDENCIAL_NO_DISPONIBLE`).

## D. Diagnóstico de fallos del sondeo

El usuario ve un único error genérico (`WAZUH_NO_DISPONIBLE`). El detalle queda en la auditoría (`WAZUH_SONDEO_FALLIDO`, campo `despues`), con códigos fijos y sin URL, IP ni credenciales:

| Código | Causa probable | Acción |
|---|---|---|
| `INDEXER:CONEXION_RECHAZADA` | El Indexer no escucha en esa interfaz o un cortafuegos lo rechaza | B2 |
| `INDEXER:SIN_RUTA` / `TIEMPO_AGOTADO` | Tailscale caído, ACL o NSG | Revisar conectividad |
| `INDEXER:TLS_CA_NO_CONFIABLE` | La CA del certificado no está en el truststore | B4 |
| `INDEXER:TLS_NOMBRE_NO_COINCIDE` | El certificado no contiene `wazuh.incidesec.internal` | B1 |
| `INDEXER:TLS_CERTIFICADO_VENCIDO` | Certificado vencido o aún no vigente | Reemitir (B1) |
| `INDEXER:HTTP_401` / `HTTP_403` | Usuario o permisos del Indexer | B3 |
| `INDEXER:RESPUESTA_INVALIDA` | El contrato no coincide (p. ej. `sort` distinto) | A.3 |
| `MANAGER:...` | Igual para el Manager API; el sondeo de alertas sigue | B1–B3 |
| `CREDENCIAL_NO_DISPONIBLE` (409) | Variable ausente, organización o destino distintos | B4 |
| `DESTINO_NO_PERMITIDO` (409) | La URL de la fuente no coincide con `INCIDESEC_SALIENTES_CONFIABLES` | B4/B5 |

## E. Despliegue en una MYPE/PYME con varios equipos (alternativa empresarial, no implementada aquí)

| Aspecto | Laboratorio (este hito) | Empresa |
|---|---|---|
| Instalación del agente | Manual en 2 equipos | Distribución con la herramienta que ya tenga la empresa: GPO de Active Directory, Microsoft Intune, un MDM/RMM o un script PowerShell firmado. Ninguna es obligatoria. **IncideSec no instala agentes ni lo hará.** |
| Configuración de recolección | Grupo `incidesec-lab-windows` con `agent.conf` (canal `Microsoft-Windows-Windows Defender/Operational`) | Igual: grupos de Wazuh por perfil de equipo; el `agent.conf` centralizado se sincroniza solo. Instalar el agente y configurarlo son pasos distintos: el primero llega por la herramienta de despliegue; el segundo, por el Manager |
| Conectividad | Tailscale (VPN de malla del laboratorio) | LAN, VPN corporativa o sitio a sitio, subnet router, Wazuh local o administrado por el proveedor. No se exige Tailscale ni se comparten cuentas personales |
| Seguridad | CA propia de Wazuh, usuarios de solo lectura, IP fijada | Certificados con nombre corporativo, rotación de credenciales del servicio, actualización de agentes, revocación de agentes dados de baja (`manage_agents -r`) y de su aprobación en IncideSec |
| Integración con IncideSec | Solo agentes APROBADOS de la fuente de la organización | Igual. Un grupo de Wazuh **no** es una frontera entre organizaciones: el aislamiento lo garantiza IncideSec en el servidor (organización de la sesión, fuente, credencial ligada y registro de agentes) |

## F. Piloto real del asistente «Conectar servidor» (consolidación, 2026-11-13; PREPARADO, NO EJECUTADO)

Sustituye el orden de B5. B5 es anterior a A1: hoy aprobar `001` y `002` en una sola organización exige la asignación del operador o una fuente DEDICADA verificada. Diseño en `docs/arquitectura/CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md` §4.

Cada paso marcado **[AUT]** requiere la autorización expresa del estudiante en ese momento. La autorización de un paso no cubre el siguiente.

| # | Paso | Dónde | Detalle |
|---|---|---|---|
| 0 | Prerrequisitos locales (VM apagada) | BRIANPC | Clave maestra V7 creada por el estudiante (`ESQUEMA_ACADEMICO_1_0.md` §6) y `iniciar.cmd lab -SoloVerificar` muestra «cargada (DPAPI)»; registro de una credencial de prueba desde la interfaz sin 503. El truststore (B4) requiere `root-ca.pem` del servidor, por eso se prepara después del paso 1 |
| 1 | **[AUT]** Encender la VM | Portal de Azure (manual, el estudiante) | Anotar la hora: el costo corre desde aquí |
| 2 | **[AUT]** Leer el NSG | A.4 | Solo lectura. Esperado: ninguna regla de entrada a 9200 ni a 55000 desde Internet |
| 3 | **[AUT]** Respaldo de configuraciones | Servidor | `opensearch.yml`, `ossec.conf`, `internal_users.yml`, `roles*.yml` y certificados, en un directorio con fecha (B1) |
| 4 | Verificar certificados | A.2 | SAN del nombre de conexión (`wazuh.incidesec.internal`) |
| 5 | **[AUT]** Proxy privado o alternativa | B2 / `MULTIEMPRESA_WAZUH.md` §3 | Nginx con verificación hacia el Indexer, o `http.host` + `transport.host`. Nunca `network.host: 0.0.0.0` ni puertos públicos |
| 6 | **[AUT]** Identidades de servicio de solo lectura | B3 | Una para el Indexer y otra para el Manager. Piloto 2: una por organización, con DLS (`agent.id` 001 para A y 002 para B) |
| 7 | TLS verificable | B4 | Almacén con solo la CA de Wazuh; `INCIDESEC_WAZUH_TRUSTSTORE` |
| 8 | **[AUT]** Registrar la fuente desde la interfaz | Integraciones › Fuentes | **Piloto 1:** organización de prueba con modalidad DEDICADA; tras el paso 11, el operador confirma la instancia con `INCIDESEC_WAZUH_ASIGNACIONES=<uuid-org>@wazuh.incidesec.internal:9200=*` y reinicia el backend. **Piloto 2:** Laboratorio A y B con modalidad COMPARTIDA y `INCIDESEC_WAZUH_ASIGNACIONES` (A=`001`, B=`002`). Escribe en `Incidesec_test` |
| 9 | Prueba real de conexión | Fuentes › **Verificar conexión** | Todos los pasos OK. Si falla, usar el código (§D y la guía de Nexo) |
| 10 | Consulta del Manager | Ídem | `MANAGER_AUTENTICACION` e `MANAGER_INFO` OK; versión 4.14.x |
| 11 | Consulta del Indexer | Ídem | `INDEXER_LECTURA` OK; anotar el `cluster_uuid` real |
| 12 | Identificar agentes | Ídem | Piloto 1, antes de la confirmación: `DEDICADA_SIN_CONFIRMAR` y ningún equipo listado; después, `001` BRIANPC y `002` BRIAN incorporables. Piloto 2: cada organización ve solo su agente asignado. Un mismo valor de `INCIDESEC_WAZUH_ASIGNACIONES` no puede confirmar la instancia para el Piloto 1 y asignar agentes al 2 (el arranque falla): ejecutar los pilotos por separado |
| 13 | **[AUT]** Sondeo autorizado | Fuentes › Consultar ahora | Importa alertas reales como señales PENDIENTES |
| 14 | Registro de señales en `Incidesec_test` | Señales | Revisar 3 alertas reales contra el Dashboard (id, regla, agente y fecha) |
| 15 | Deduplicación | Consultar ahora otra vez | 0 nuevas |
| 16 | Permisos y aislamiento | Sesión de B (y viceversa) | 404 en la fuente y las señales de A. En el Piloto 2, con DLS, `_count` del usuario de A = 0 documentos de `002`. Si se ejecutan los dos pilotos sobre la misma VM, la fuente dedicada del Piloto 1 debe pasar a `CONFLICTO` (comportamiento esperado) |
| 17 | **[AUT]** Apagar y desasignar la VM | Portal de Azure (el estudiante) | Comprobar el estado «Desasignada» |

Orden sugerido: Piloto 1 completo, y luego Piloto 2. Si se desea conservar el Piloto 1 limpio, desactivar su fuente antes de iniciar el 2.

No se declara el aislamiento completo en el origen sin el paso 16 con DLS.
