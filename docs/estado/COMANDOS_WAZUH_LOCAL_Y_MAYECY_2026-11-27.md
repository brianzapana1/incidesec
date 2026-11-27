# Comandos: Wazuh local en Ubuntu y recepción real en mayecy.com (2026-11-27)

Ejecuta el propietario con ChatGPT. **Nada de esto se ejecutó ni se verificó contra la documentación oficial vigente hoy**: antes de correr cada bloque, contrastar versión y opciones con `documentation.wazuh.com`. No modifica DNS, Cloudflare ni servicios activos por sí mismo; los pasos marcados **[AUTORIZACIÓN]** cambian algo externo y necesitan orden expresa.

## A. Wazuh Manager + Indexer + Dashboard en Ubuntu Victus (LAN `192.168.18.6`)
Hardware conocido: 16 CPU lógicas, 15 GiB RAM (13 libres), 429 GiB de disco; sin Wazuh/Filebeat; puertos consultados libres. El agente Windows es 4.14.10: **el Manager debe ser ≥ 4.14.10** (comprobar la versión que instala el asistente).
1. **Antes de instalar** (solo lectura): `ss -ltn | grep -E ':(443|1514|1515|9200|55000)\b' || echo libres` y `free -h; df -h /`.
2. **Instalación todo-en-uno [AUTORIZACIÓN]** (asistente oficial; en Ubuntu sin `curl` usar Python para descargar):
```bash
python3 - <<'PY'
import urllib.request
urllib.request.urlretrieve("https://packages.wazuh.com/4.14/wazuh-install.sh", "wazuh-install.sh")
PY
sha256sum wazuh-install.sh          # compararlo con el publicado por Wazuh si lo ofrece
sudo bash ./wazuh-install.sh -a     # Manager + Indexer + Dashboard; al final imprime las credenciales de admin: guardarlas en un gestor, NUNCA en el chat ni en Git
```
3. **Certificados:** IncideSec verifica TLS siempre. Comprobar que el certificado del Indexer (`9200`) y de la API (`55000`) lleve como SAN la IP `192.168.18.6` o el nombre que usará IncideSec: `openssl s_client -connect 192.168.18.6:9200 </dev/null 2>/dev/null | openssl x509 -noout -ext subjectAltName`. Si falta, generar los certificados con el nombre/IP correctos (opción de configuración del asistente) en vez de saltar la verificación.
4. **Firewall LAN [AUTORIZACIÓN]:** `sudo ufw allow from 192.168.18.0/24 to any port 1514 proto tcp`, `1515/tcp`, `55000/tcp`, `9200/tcp`, `443/tcp`. Nada hacia Internet.
5. **Agente Windows (PowerShell elevado) [AUTORIZACIÓN: cambia a qué manager reporta]:**
```powershell
$o='C:\Program Files (x86)\ossec-agent'; $b="$env:USERPROFILE\Documents\respaldo-wazuh-agente-$(Get-Date -Format yyyyMMdd-HHmmss)"
New-Item -ItemType Directory $b | Out-Null; Copy-Item "$o\ossec.conf","$o\client.keys" $b      # respaldo (reversión = copiarlos de vuelta y Restart-Service WazuhSvc)
(Get-Content "$o\ossec.conf") -replace '<address>.*?</address>','<address>192.168.18.6</address>' | Set-Content "$o\ossec.conf"
& "$o\agent-auth.exe" -m 192.168.18.6          # enrola en el nuevo manager (puerto 1515)
Restart-Service WazuhSvc; Get-Content "$o\ossec.log" -Tail 20
```
6. **IncideSec** (React, usuario con `FUENTES_GESTIONAR` y `AGENTES_*`): conservar `wazuh_azure_lab` (histórica, no se elimina) y crear **otra fuente WAZUH PULL** con `managerUrl` = `https://192.168.18.6:55000`, índice `wazuh-alerts-4.x-*`; credencial de servicio de **mínimo privilegio** (usuario de solo lectura del Indexer y de la API) cargada por la pantalla de credenciales (V7), no por texto; permitir el destino con `INCIDESEC_SALIENTES_CONFIABLES=<nombre>:<puerto>=192.168.18.6` y `INCIDESEC_WAZUH_PULL_HABILITADO=true` en el arranque del backend (**requiere reiniciar el backend: hacerlo después de F8**). Probar con «Consultar ahora», luego aprobar el vínculo del agente y comprobar señal → sospecha → notificación → confirmación humana → incidente.
7. **Verificación del panel:** Fuentes → asistente de verificación de la fuente Wazuh (solo lectura).

## B. Recepción real en mayecy.com con nuestro SMTP Java (F9: **NO-GO hasta cumplir lo siguiente**)
Hechos del código: el servidor solo admite puertos ≥ 1024 (el 25 exige una redirección externa); el perfil público (`--escucha=<IP literal>`) exige `--directorio-cola`, `--tls-almacen`, `--evaluacion-obligatoria=true`, `--dns-sistema=true` y `--dominios-piloto`; hay `--destinatarios`, `--buzones`, límites (`--max-conexiones`, `--max-conexiones-por-ip`, `--max-destinatarios`, `--max-mensajes-cola`…) y antirelay por dominio exacto. Cloudflare Tunnel/Access y su proxy son HTTP: **no entregan SMTP (TCP 25)**.
1. **Diagnóstico (solo lectura, desde cualquier PC):**
```powershell
Resolve-DnsName mayecy.com -Type MX; Resolve-DnsName mayecy.com -Type TXT; Resolve-DnsName _dmarc.mayecy.com -Type TXT
Resolve-DnsName incidesec.mayecy.com -Type A -ErrorAction SilentlyContinue
```
2. **¿Es alcanzable el puerto 25 desde fuera?** Desde una red externa (datos móviles): `Test-NetConnection <IP-pública-candidata> -Port 25`. En la laptop: `curl ifconfig.me` no existe → `python3 -c "import urllib.request;print(urllib.request.urlopen('https://ifconfig.me',timeout=10).read().decode())"`; si esa IP difiere de la WAN del router (`192.168.18.1` → página de estado), hay **CGNAT** y la laptop no sirve como MX. Muchos ISP bloquean el 25 entrante/saliente: confirmarlo con el proveedor.
3. **Dónde correrlo:** (a) laptop Victus si hay IP pública directa y 25 abierto (poco probable en un ISP residencial); (b) la VM de Azure existente **[AUTORIZACIÓN, costo y posible bloqueo del 25 por Azure]**; (c) otra opción sin costo a evaluar. No se expone el PC personal por defecto.
4. **DNS propuesto [AUTORIZACIÓN; no tocar el MX raíz `mx1.mayecy.com` ni `app`, `admin`, `gateway-api`]:** subdominio `incidesec.mayecy.com`: `A mx-incidesec` → IP pública, `MX incidesec.mayecy.com → mx-incidesec.mayecy.com` (DNS-only, sin proxy), SPF `v=spf1 -all` para el subdominio (solo recibe), DMARC `v=DMARC1; p=none` para observar. Direcciones: tres buzones `@incidesec.mayecy.com` (p. ej. `a@`, `b@`, `c@`). Usar `@mayecy.com` directamente exige cambiar el MX raíz: **no** sin decisión expresa.
5. **Certificado público (STARTTLS oportunista):** emitir un certificado Let's Encrypt para `mx-incidesec.mayecy.com` (validación DNS o HTTP) y convertirlo a PKCS12 para `--tls-almacen`; la contraseña por variable de entorno (`keytool -storepass:env`), nunca en la línea de órdenes.
6. **Arranque (ejemplo; ajustar rutas):**
```bash
java -jar incidesec-smtp-0.8.0-F8.jar --puerto=2525 --escucha=<IP-literal> --dominios-piloto=incidesec.mayecy.com \
  --destinatarios=a@incidesec.mayecy.com,b@incidesec.mayecy.com,c@incidesec.mayecy.com --directorio-cola=/var/lib/incidesec/cola --buzones=/var/lib/incidesec/buzones \
  --tls-almacen=/etc/incidesec/smtp.p12 --dns-sistema=true --evaluacion-obligatoria=true --incidesec-url=https://<backend-privado>/api/ingesta/correo
# redirección 25 -> 2525 [AUTORIZACIÓN]: sudo nft add rule ip nat prerouting tcp dport 25 redirect to :2525   (tabla y cadena previas)
```
El backend debe llegar por **canal privado** (túnel SSH o HTTPS con TLS verificado), nunca publicado; las tres claves de la fuente CORREO como en F8.
7. **GO / NO-GO:** GO solo si: F8 real validada y registrada; IP pública directa (sin CGNAT) con 25 abierto de entrada; certificado válido; los tres destinatarios y el antirelay probados desde fuera; límites configurados; DNS preparado con TTL bajo; reversión lista. **Reversión:** quitar el MX del subdominio (TTL bajo) y detener el servicio; los mensajes quedan en la cola/Maildir.
8. **Evidencia final:** correo desde una cuenta externa real → MX de `incidesec.mayecy.com` → SMTP Java → evaluación de las dos IA → IncideSec → entrega, retención o bloqueo → copia en el Maildir y trazabilidad en PostgreSQL/React. Probar las tres direcciones. No declarar F9 validada con correos sintéticos locales.
**Costos y riesgos:** posible costo de VM/IP en Azure; el puerto 25 suele estar restringido en proveedores cloud y residenciales; sin reputación de IP el correo puede ser rechazado; abrir un MX público expone el servidor a abuso (límites y antirelay son obligatorios).
