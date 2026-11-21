# Instalación del adaptador en Ubuntu como servicio restringido (laboratorio, 2026-11-17)

Estado: PREPARADO, NO EJECUTADO. Lo hace un operador técnico una sola vez, con `sudo`. Parte del archivo ya transferido a `~/incidesec-stage/incidesec_adaptador.py`. Sin instalar paquetes. Ninguna clave se imprime ni se versiona.

Orden obligatorio: A (consulta) → B (sincronización de políticas) → C (envío de señales) → D (órdenes sobre Postfix). No pase a la fase siguiente si la anterior no da el resultado esperado.

## 0. Usuario, directorios y archivo
```bash
sudo ls /etc/incidesec-adaptador.env /opt/incidesec-adaptador 2>&1 | head   # si ya existen, no los pise
getent passwd incidesec-adaptador || sudo useradd --system --home /var/lib/incidesec-adaptador --shell /usr/sbin/nologin incidesec-adaptador
sudo install -d -o incidesec-adaptador -g incidesec-adaptador -m 0750 /var/lib/incidesec-adaptador /var/spool/incidesec-adaptador
sudo install -d -o root -g root -m 0755 /opt/incidesec-adaptador
sudo cp -a /opt/incidesec-adaptador/incidesec_adaptador.py /opt/incidesec-adaptador/incidesec_adaptador.py.$(date +%F-%H%M).previo 2>/dev/null || true
sha256sum ~/incidesec-stage/incidesec_adaptador.py          # debe coincidir con el del repositorio
sudo install -o root -g root -m 0644 ~/incidesec-stage/incidesec_adaptador.py /opt/incidesec-adaptador/incidesec_adaptador.py
```

## 1. Archivo de entorno (secretos sin imprimirlos)
```bash
sudo install -o root -g incidesec-adaptador -m 0640 /dev/null /etc/incidesec-adaptador.env   # solo si no existe
read -rp  "Client ID de Cloudflare: " V; printf 'INCIDESEC_CF_ACCESS_CLIENT_ID=%s\n' "$V" | sudo tee -a /etc/incidesec-adaptador.env >/dev/null
read -rsp "Client Secret de Cloudflare: " V; echo; printf 'INCIDESEC_CF_ACCESS_CLIENT_SECRET=%s\n' "$V" | sudo tee -a /etc/incidesec-adaptador.env >/dev/null
echo 'INCIDESEC_URL=https://gateway-api.mayecy.com/api/ingesta/correo' | sudo tee -a /etc/incidesec-adaptador.env >/dev/null
unset V
```
Las tres claves técnicas se generan en React (Integraciones → Fuentes → «Claves del gateway») y se pegan del mismo modo, una a una:
```bash
read -rsp "INCIDESEC_CLAVE_POLITICAS: " V; echo; printf 'INCIDESEC_CLAVE_POLITICAS=%s\n' "$V" | sudo tee -a /etc/incidesec-adaptador.env >/dev/null; unset V
# repetir con INCIDESEC_CLAVE_COLECTOR (fase C) e INCIDESEC_CLAVE_ORDENES (fase D, solo cuando llegue)
sudo ls -l /etc/incidesec-adaptador.env        # -rw-r----- root incidesec-adaptador
```
Si el archivo ya tenía alguna de esas variables, elimine primero la línea antigua con `sudo sed -i '/^NOMBRE=/d' /etc/incidesec-adaptador.env`.

## 2. Recarga de Rspamd sin root
El adaptador ejecuta `sudo -n systemctl reload rspamd`. Una sola regla, nada más:
```bash
echo 'incidesec-adaptador ALL=(root) NOPASSWD: /usr/bin/systemctl reload rspamd' | sudo tee /etc/sudoers.d/incidesec-adaptador >/dev/null
sudo chmod 0440 /etc/sudoers.d/incidesec-adaptador && sudo visudo -cf /etc/sudoers.d/incidesec-adaptador
```
Para leer el registro de Rspamd (comprobación de carga del Lua): `ls -l /var/log/rspamd/rspamd.log`; si el grupo es `adm`, añada `SupplementaryGroups=adm` a la unidad de abajo. Si no se puede leer, la sincronización falla con un código y no confirma nada.

## 3. Fase A: consultar (solo lectura, antes del servicio)
```bash
set -a; . <(sudo cat /etc/incidesec-adaptador.env); set +a
H=(-H "CF-Access-Client-Id: $INCIDESEC_CF_ACCESS_CLIENT_ID" -H "CF-Access-Client-Secret: $INCIDESEC_CF_ACCESS_CLIENT_SECRET")
curl -s -o /dev/null -w 'sin clave tecnica: %{http_code}\n' "${H[@]}" https://gateway-api.mayecy.com/api/ingesta/correo/politicas      # 401
curl -s -w '\ncon clave: %{http_code}\n' "${H[@]}" -H "X-Incidesec-Api-Key: $INCIDESEC_CLAVE_POLITICAS" https://gateway-api.mayecy.com/api/ingesta/correo/politicas   # 200 {"despliegues":[...]}
unset INCIDESEC_CF_ACCESS_CLIENT_ID INCIDESEC_CF_ACCESS_CLIENT_SECRET INCIDESEC_CLAVE_POLITICAS H
```
Esperado: 401 y después 200. Un 403 con la clave indica que la clave no es de ámbito POLITICAS; 302/403 sin llegar al backend, un problema de Access en `gateway-api.mayecy.com`.

## 4. Unidad restringida (política) y fase B
```bash
sudo tee /etc/systemd/system/incidesec-politicas.service >/dev/null <<'EOF'
[Unit]
Description=IncideSec adaptador: sincronizar politicas de correo (una vuelta)
After=network-online.target
Wants=network-online.target
[Service]
Type=oneshot
User=incidesec-adaptador
Group=incidesec-adaptador
EnvironmentFile=/etc/incidesec-adaptador.env
ExecStart=/usr/bin/python3 -I /opt/incidesec-adaptador/incidesec_adaptador.py politicas
# sudo necesita setuid para la recarga de Rspamd: por eso NO se activa NoNewPrivileges
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ReadWritePaths=/var/lib/incidesec-adaptador /var/spool/incidesec-adaptador
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX
EOF
sudo systemctl daemon-reload
sudo systemctl start incidesec-politicas.service; systemctl status incidesec-politicas.service --no-pager | tail -8
sudo journalctl -u incidesec-politicas.service -n 5 --no-pager      # una línea JSON con "error": null
sudo -u rspamd test -r /var/lib/incidesec-adaptador/politicas.json && echo "Rspamd lee el archivo" || echo "AJUSTAR permisos de lectura para Rspamd"
```
Primero desde React publique la política `LAB-HOLD` (retener) y compruebe `PENDIENTE`. Tras la vuelta, `"confirmados":1` y React debe pasar a `APLICADA` + `SINCRONIZADA`. Solo entonces active el temporizador (opcional):
```bash
sudo tee /etc/systemd/system/incidesec-politicas.timer >/dev/null <<'EOF'
[Unit]
Description=IncideSec: sincronizar politicas cada 30 s
[Timer]
OnBootSec=30s
OnUnitActiveSec=30s
[Install]
WantedBy=timers.target
EOF
sudo systemctl daemon-reload && sudo systemctl enable --now incidesec-politicas.timer
```

## 5. Fase C (señales) y fase D (órdenes)
- C: cree `incidesec-enviar.service` copiando la unidad de §4 con `ExecStart=... incidesec_adaptador.py enviar`, necesita `INCIDESEC_CLAVE_COLECTOR`. Cómo llegan las señales (`postfix`, `escuchar`) ya se montó antes en esta VM; no reinstale esas piezas sin revisarlas (`systemctl list-units | grep -i incidesec`).
- D (solo cuando C esté validada y haya una orden aprobada de un mensaje nuevo): requiere `/usr/local/sbin/incidesec-postsuper` (de `gateway/scripts/`, propietario root) y una regla de sudoers para ese archivo y nada más. No active el temporizador de `ordenes` antes de ejecutarlo a mano una vez. El HOLD antiguo `8CB93406F8` no se toca.

## 6. Reversa
```bash
sudo systemctl disable --now incidesec-politicas.timer incidesec-politicas.service 2>/dev/null
sudo cp -a /opt/incidesec-adaptador/incidesec_adaptador.py.<fecha>.previo /opt/incidesec-adaptador/incidesec_adaptador.py   # si había versión previa
```
Rspamd conserva las últimas políticas instaladas; el adaptador restaura el archivo anterior ante un fallo.
