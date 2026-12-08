# Mayecy público — `admin@`, `ventas@`, `soporte@` `mayecy.com` en una VM Ubuntu (Azure)

Decisión del propietario (2026-12-08): dominio público raíz **mayecy.com**, servidor técnico **mx1.mayecy.com**, receptor = **nuestro SMTP Java** (no Postfix/Rspamd/Exchange/Cloudflare Email Routing). Un solo backend (Windows). El propietario hace Azure y Cloudflare; Claude no toca DNS ni recursos de pago.

> **ADVERTENCIA ANTES DE CAMBIAR EL MX DE LA RAÍZ.** Si `mayecy.com` ya recibe correo real (otros buzones), apuntar su MX a este servidor hace que **todo destinatario que no sea admin/ventas/soporte reciba 550**. Compruebe antes `dig +short MX mayecy.com` y `dig +short TXT mayecy.com`. No pise un SPF existente: combínelo.

**Infraestructura real:** VM `vm-incidesec-smtp` (Ubuntu 24.04.5, usuario `azureuser`), IP pública **57.156.57.102**, IP privada **10.42.0.4** (= `<IP_PRIVADA_VM>`), Java 21 y Maven instalados. Cloudflare ya tiene `A mx1.mayecy.com → 57.156.57.102` (DNS only) y `MX mayecy.com → mx1.mayecy.com` prioridad 10. Gateway HTTPS: `gateway-api.mayecy.com`. **No se usa `mail.mayecy.com`.** Postfix y Rspamd anteriores se retiran a mano conservando sus datos; **Dovecot se conserva** como servicio auxiliar (IMAP solo en 127.0.0.1:1143).

## 0. Comprobaciones previas (solo lectura, en la VM)
```bash
lsb_release -ds; uname -m; ip -br a                       # anote la IP PRIVADA de la NIC (p. ej. 10.0.0.4) = <IP_PRIVADA_VM>
curl -s https://ifconfig.me; echo                         # IP publica vista desde fuera = 57.156.57.102
java -version 2>&1 | head -1; mvn -v 2>&1 | head -1; git --version; dig -v 2>&1 | head -1; nft --version; dovecot --version 2>/dev/null || echo "dovecot: no instalado"
ss -ltnp | grep -E ':(22|25|143|993|2525|1143)\b' || echo "puertos libres"
systemctl is-active postfix rspamd exim4 2>/dev/null       # Postfix/Rspamd los retira el propietario (se conservan datos y configuracion); este servidor usa SOLO el SMTP Java
sudo ss -ltnp | grep -E ':25\b' || echo 'nada escucha en el 25'   # si Postfix aun escucha el 25 local, la redireccion 25->2525 solo afecta al trafico ENTRANTE por la interfaz publica
```

## 1. Dependencias (instale solo lo que falte)
```bash
sudo apt update
sudo apt install -y openjdk-21-jdk-headless maven git dnsutils nftables openssl dovecot-core dovecot-imapd certbot python3-certbot-dns-cloudflare
sudo systemctl disable --now dovecot dovecot.socket 2>/dev/null; systemctl is-active dovecot   # debe decir inactive (se usa una instancia propia)
```

## 2. Azure (portal o `az`; lo hace el propietario)
- IP pública **estática** (SKU Standard) asociada a la NIC. VM Linux con usuario `azureuser` y clave SSH.
- NSG de entrada: **TCP 25 desde Internet** → la VM; **TCP 22 solo desde la IP del propietario**; todo lo demás denegado. NO abra 143/993/1143/2525/18090/5432/8000.
- (Opcional) PTR: `az network public-ip update -g <RG> -n <IP> --reverse-fqdn mx1.mayecy.com.` (requiere antes el A de mx1.mayecy.com).
- El bloqueo de Azure es del puerto 25 **saliente**; para **recibir** basta el NSG de entrada (esta VM no envía correo a Internet).

## 3. Código y compilación del SMTP
```bash
sudo install -d -o "$USER" /opt/incidesec/repo && git clone <URL_DEL_REPO_PRIVADO> /opt/incidesec/repo   # con deploy key de SOLO LECTURA o token (no lo pegue en el chat)
cd /opt/incidesec/repo && git log -1 --oneline
mvn -B -ntp -f smtp/pom.xml clean verify                  # esperado: Pruebas ejecutadas: 199 (o mas), fallos: 0 y BUILD SUCCESS
sudo install -d /opt/incidesec/smtp
sudo install -m 644 "$(ls -t smtp/target/incidesec-smtp-*.jar | grep -v 'sources\|javadoc\|original' | head -1)" /opt/incidesec/smtp/incidesec-smtp.jar
sudo install -m 755 smtp/scripts/lab/smtp-servicio-lanzador.sh /opt/incidesec/smtp/
```
(Alternativa sin clonar en la VM: compile en el Ubuntu local y `scp` el JAR y el lanzador.)

## 4. Usuario, directorios y credenciales propios de Mayecy (nada de Laboratorio A)
```bash
sudo useradd --system --home /var/lib/incidesec-smtp --shell /usr/sbin/nologin incidesec-smtp
sudo install -d -m 700 -o incidesec-smtp -g incidesec-smtp /var/lib/incidesec-smtp /var/lib/incidesec-smtp/cola /var/lib/incidesec-smtp/buzones /var/lib/incidesec-smtp/dovecot
sudo install -d -m 750 -g incidesec-smtp /etc/incidesec /etc/incidesec/tls
sudo install -d -m 700 /etc/incidesec/credenciales-mayecy
```
Cree la organización **Mayecy** en IncideSec (SUPERADMIN), su fuente de tipo CORREO/gateway y las tres claves API (INGESTA, POLITICAS, ORDENES) **de esa organización**. Guárdelas sin imprimirlas:
```bash
for a in ingesta politicas ordenes; do read -rs -p "clave $a: " K; echo; printf '%s' "$K" | sudo tee /etc/incidesec/credenciales-mayecy/$a.key >/dev/null; unset K; done
sudo chmod 600 /etc/incidesec/credenciales-mayecy/*.key; sudo ls -l /etc/incidesec/credenciales-mayecy
```

## 5. Certificado TLS de `mx1.mayecy.com` (Let's Encrypt, DNS-01 con Cloudflare; no necesita el puerto 80)
1. En Cloudflare cree un **API token con permiso solo `Zone → DNS → Edit` en la zona mayecy.com**. 2. Guárdelo:
```bash
sudo install -m 600 /dev/null /etc/letsencrypt/cloudflare.ini
read -rs -p "token Cloudflare (solo DNS edit): " T; echo; printf 'dns_cloudflare_api_token = %s\n' "$T" | sudo tee /etc/letsencrypt/cloudflare.ini >/dev/null; unset T
sudo certbot certonly --dns-cloudflare --dns-cloudflare-credentials /etc/letsencrypt/cloudflare.ini -d mx1.mayecy.com
```
3. PKCS12 para Java y renovación automática (el hook regenera el .p12 y reinicia el servicio):
```bash
sudo tee /etc/letsencrypt/renewal-hooks/deploy/incidesec-p12.sh >/dev/null <<'EOF'
#!/usr/bin/env bash
set -eu
L=/etc/letsencrypt/live/mx1.mayecy.com; ENV=/etc/incidesec/smtp-mayecy.env
CLAVE=$(grep '^INCIDESEC_SMTP_TLS_CLAVE=' "$ENV" | cut -d= -f2-)
openssl pkcs12 -export -in "$L/fullchain.pem" -inkey "$L/privkey.pem" -name mx1 -out /etc/incidesec/tls/mx1-mayecy.p12 -passout "pass:$CLAVE"
chown incidesec-smtp:incidesec-smtp /etc/incidesec/tls/mx1-mayecy.p12; chmod 600 /etc/incidesec/tls/mx1-mayecy.p12
systemctl restart incidesec-smtp-mayecy.service || true
EOF
sudo chmod 755 /etc/letsencrypt/renewal-hooks/deploy/incidesec-p12.sh
```
(La primera vez se ejecuta tras crear el env en el paso 6.)

## 6. Configuración del servicio
```bash
cd /opt/incidesec/repo/escenarios/02-azure/servidor
sudo install -m 640 -g incidesec-smtp smtp-mayecy-publico.env.ejemplo /etc/incidesec/smtp-mayecy.env
sudo sed -i "s|<IP_PRIVADA_VM>|10.42.0.4|; s|<HOST_DEL_BACKEND_CENTRAL>|<HOST_HTTPS_DEL_TUNEL_CLOUDFLARE>|" /etc/incidesec/smtp-mayecy.env
CLAVE=$(openssl rand -base64 24 | tr -d '/+=\n'); sudo sed -i "s|<clave-del-p12>|$CLAVE|" /etc/incidesec/smtp-mayecy.env; unset CLAVE
# Service Token de Cloudflare Access (NO es la API key de IncideSec): edite con sudoedit las dos lineas INCIDESEC_CF_ACCESS_*
sudoedit /etc/incidesec/smtp-mayecy.env
sudo /etc/letsencrypt/renewal-hooks/deploy/incidesec-p12.sh      # genera el .p12 (falla el 'restart' la primera vez: no pasa nada)
sudo cp incidesec-smtp-mayecy.service.ejemplo /etc/systemd/system/incidesec-smtp-mayecy.service
sudo systemctl daemon-reload
```
El backend central se alcanza por **HTTPS con certificado validado** (`--incidesec-url=https://…`); el cliente del SMTP envía `CF-Access-Client-Id/Secret` desde el entorno y la clave de IncideSec por cabecera; **no se usa `-k`** ni se publica el 18090. Los tres `LoadCredential` del unit son las claves del paso 4.

## 7. Buzones y Dovecot propios (tres cuentas independientes; IMAP solo en 127.0.0.1)
```bash
R=/opt/incidesec/repo/escenarios/01-local/ubuntu/demo-correo/demo-correo.sh
E="INCIDESEC_LAB_DIR=/var/lib/incidesec-smtp INCIDESEC_BUZONES=/var/lib/incidesec-smtp/buzones INCIDESEC_DEMO_DIR=/var/lib/incidesec-smtp/dovecot INCIDESEC_DEMO_DOMINIO=mayecy.com"
sudo -u incidesec-smtp -H env $E INCIDESEC_DEMO_CUENTAS="admin@mayecy.com ventas@mayecy.com soporte@mayecy.com" bash $R usuarios     # contrasenas aleatorias en /var/lib/incidesec-smtp/dovecot/contrasenas.txt (0600), no se imprimen
sudo -u incidesec-smtp -H env $E INCIDESEC_DEMO_CUENTAS="admin@mayecy.com ventas@mayecy.com soporte@mayecy.com" bash $R configurar
sudo tee /etc/systemd/system/incidesec-dovecot-mayecy.service >/dev/null <<EOF
[Unit]
Description=Dovecot propio de Mayecy (IMAP 127.0.0.1:1143)
[Service]
User=incidesec-smtp
ExecStart=$(command -v dovecot) -F -c /var/lib/incidesec-smtp/dovecot/dovecot.conf
Restart=on-failure
[Install]
WantedBy=multi-user.target
EOF
sudo systemctl daemon-reload && sudo systemctl enable --now incidesec-dovecot-mayecy.service
sudo cat /var/lib/incidesec-smtp/dovecot/contrasenas.txt         # veala UNA vez en su consola y guardela en un gestor; no la copie al chat
```

## 8. Arranque del SMTP y redirección del puerto 25 → 2525
```bash
sudo systemctl enable --now incidesec-smtp-mayecy.service
systemctl show incidesec-smtp-mayecy -p ActiveState -p Type -p MainPID -p Restart; sudo journalctl -u incidesec-smtp-mayecy -n 40 --no-pager   # debe decir «evaluacion obligatoria» y escuchar en <IP_PRIVADA>:2525; si falta TLS/DNS/dominio piloto NO arranca (perfil publico)
IF=$(ip -br link | awk '$1!="lo"{print $1; exit}'); sed "s/IFACE/$IF/" reglas-nft-puerto25-mayecy.nft.ejemplo | sudo tee /etc/incidesec/nft-mayecy.nft >/dev/null
sudo nft -f /etc/incidesec/nft-mayecy.nft && sudo nft list table ip incidesec_mayecy
# Persistencia SIN tocar /etc/nftables.conf (el de Ubuntu empieza con `flush ruleset`: activarlo borraria reglas ajenas de ufw/otras herramientas). Unidad propia que carga SOLO nuestra tabla:
sudo tee /etc/systemd/system/incidesec-nft-mayecy.service >/dev/null <<'EOF'
[Unit]
Description=Redireccion 25->2525 del SMTP de Mayecy (tabla nft propia)
After=network-online.target

[Service]
Type=oneshot
RemainAfterExit=yes
ExecStart=/usr/sbin/nft -f /etc/incidesec/nft-mayecy.nft
ExecStop=/usr/sbin/nft delete table ip incidesec_mayecy

[Install]
WantedBy=multi-user.target
EOF
sudo systemctl daemon-reload && sudo systemctl enable --now incidesec-nft-mayecy.service
sudo nft list ruleset | grep -c 'table' ; ss -ltn | grep ':22' >/dev/null && echo 'SSH sigue escuchando'   # la regla solo redirige dport 25; no toca el 22
```
Rollback del puerto: `sudo systemctl disable --now incidesec-nft-mayecy.service` (borra solo nuestra tabla). Parar el servicio: `sudo systemctl stop incidesec-smtp-mayecy` (la cola durable se conserva).

## 9. DNS en Cloudflare (todo en «DNS only», nube gris)
| Tipo | Nombre | Valor | Estado |
|---|---|---|---|
| A | `mx1` | `57.156.57.102` | ya creado (DNS only) |
| MX | `@` (mayecy.com) | `10 mx1.mayecy.com` | ya creado; **no se modifica ningún otro MX existente** |
| TXT | `@` | SPF actual, sin cambios | **No añada `ip4:57.156.57.102` solo porque esa IP recibe correo**: SPF debe listar los emisores realmente autorizados a ENVIAR como mayecy.com. Este servidor no envía a Internet. |
| TXT | `_dmarc` | `v=DMARC1; p=none; rua=mailto:<un buzon suyo>` | opcional; suba a `quarantine/reject` solo si nada más envía como mayecy.com |
DKIM no aplica (solo recibe; verifica el DKIM de lo entrante). PTR: `57.156.57.102` → `mx1.mayecy.com` (paso 2, opcional).

## 10. Túneles con el backend central (Windows) y Thunderbird
Desde el **equipo central (Windows)**, un `ssh` con clave por VM (sin contraseña en texto; `StrictHostKeyChecking=yes`):
```powershell
ssh.exe -N -T -o ExitOnForwardFailure=yes -o StrictHostKeyChecking=yes -o ServerAliveInterval=30 -o ServerAliveCountMax=3 `
  -L 127.0.0.1:2531:10.42.0.4:2525 `
  -L 127.0.0.1:1144:127.0.0.1:1143 `
  azureuser@57.156.57.102
```
- `-L 2531` = ruta privada de **OTP e invitaciones** hacia el SMTP de Mayecy (no usa el 2530 ni el 1143 de Laboratorio A). El backend la usa con `INCIDESEC_MFA_ENTREGA_PRIVADA_RUTAS=laboratorio-a.test=127.0.0.1:2530,mayecy.com=127.0.0.1:2531` (lo fija `escenario-entorno.ps1` cuando existe `escenario-real\ruta-mayecy.json`; ver `MAYECY_CONECTIVIDAD_Y_RECEPCION.md`).
- `-L 1144` = IMAP para Thunderbird. **Thunderbird:** cuenta manual IMAP, servidor `127.0.0.1`, puerto `1144`, sin SSL/TLS (solo loopback por túnel), usuario `admin@mayecy.com` (o ventas/soporte), contraseña del paso 7; SMTP de envío no se configura (la VM no envía).
- La ingesta SMTP→backend va por **HTTPS (Cloudflare Tunnel + Access)** (`--incidesec-url`), no por SSH.

## 11. Verificaciones (en este orden)
```bash
bash verificar-mayecy-publico.sh --dominio mayecy.com --mx mx1.mayecy.com --ip 57.156.57.102      # desde FUERA de Azure; esperado: todo OK (3 destinatarios 250; inexistente, relay y subdominio 550)
curl -sS -o /dev/null -w '%{http_code}\n' https://<HOST_BACKEND>/api/ingesta/correo/politicas                                               # sin credenciales: 302/403 (Access bloquea)
```
Gmail (con UNA cuenta controlada; mensajes benignos): (1) correo legítimo a `ventas@mayecy.com` → entregado a Maildir y visible en Thunderbird; (2) texto de phishing sintético **sin enlaces reales** → `RETENIDO` y visible en *Correo retenido*; (3) un spam sintético → `RETENIDO`. Compruebe en la VM: `sudo -u incidesec-smtp bash /opt/incidesec/repo/escenarios/01-local/ubuntu/estado-mensaje.sh <ID_COLA>` con `INCIDESEC_LAB_DIR=/var/lib/incidesec-smtp`. Resultado esperado: SMTP retiene; **0 incidentes automáticos por correo**.

## 12. Rollback completo
Retirar MX de `mayecy.com` (esperar el TTL) → `sudo systemctl disable --now incidesec-smtp-mayecy` → `sudo nft delete table ip incidesec_mayecy` → cerrar el 25 en el NSG. La cola `/var/lib/incidesec-smtp/cola` y los buzones se conservan como evidencia; no se borran.
