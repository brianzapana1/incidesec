# Prueba manual SMTP-06A: módulo Lua de Rspamd y retención real (HOLD) en Ubuntu

Estado: PROCEDIMIENTO REVISADO el 2026-11-16 (segunda versión). **NO EJECUTADO.** Ninguna salida de este documento es evidencia hasta que la persona responsable la ejecute y la registre. **No declara aprobada la prueba SMTP-06.**

Entorno objetivo (laboratorio Azure `vm-incidesec-smtp`): Ubuntu 24.04.5 LTS, Postfix 3.8.6, Rspamd 4.3.0, Redis. Usuario de la VM: `azureuser`, acceso por SSH con clave privada. Buzón local en formato mbox: `/var/mail/azureuser`. Registro de Rspamd: `/var/log/rspamd/rspamd.log`. Postfix escucha solo en loopback; `milter_default_action = tempfail`; Milter en `127.0.0.1:11332`.

Complementa a `GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md` (instalación general del adaptador), que **no se usa todavía** en esta prueba.

## 1. Alcance y qué responde

Esta prueba instala **solo el módulo Lua** y una política escrita a mano. **No** se instala el adaptador Python, **no** se instala `incidesec-postsuper`, **no** se crea ninguna regla de sudoers, **no** se usa ninguna clave de IncideSec. Cadena que se prueba:

`swaks (localhost) → Postfix → Milter (127.0.0.1:11332) → Rspamd → INCIDESEC_POLITICA (postfiltro Lua) → set_pre_result{action="quarantine"} → Postfix pone el mensaje en la cola hold → no llega a /var/mail/azureuser`

Preguntas abiertas que contesta (la documentación de Rspamd no las confirma; consultada el 2026-11-16 en docs.rspamd.com):

1. ¿Rspamd 4.3.0 carga `/etc/rspamd/lua.local.d/incidesec_politicas.lua` sin más? La documentación solo lo muestra como ruta de ejemplo (`/etc/rspamd/lua.local.d/custom_rules.lua`) y no afirma la carga automática. Alternativa documentada para el archivo: `rspamd.local.lua`.
2. ¿`task:set_pre_result` fija la acción desde un símbolo `postfilter`? La documentación lo describe «en prefiltros» y no lo prohíbe; el plugin oficial `force_actions.lua` lo llama desde símbolos `postfilter`.
3. ¿`quarantine` llega a Postfix por el Milter como HOLD? La documentación dice «depending on the MTA, it can be done via HOLD» y que `message` debe ser `nil`.
4. ¿Una **recarga** (`reload`) vuelve a ejecutar el Lua o hace falta **reiniciar**? La documentación no lo confirma. La respuesta decide cómo debe aplicar políticas el adaptador (ver §13).

> **Actualización 2026-11-16 (resultado real en Azure).** El primer ensayo falló (`EE6694054B`, entregado, `unknown action quarantine`) porque la acción `quarantine` no estaba registrada en Rspamd; el segundo, con `gateway/rspamd/local.d/actions.conf` desplegado, consiguió HOLD real (`8CB93406F8`). **Antes de §6 hay que comprobar `sudo rspamadm configdump actions`: debe listar `quarantine`** (despliegue sin sobrescribir: `docs/pruebas/2026-11-16/INFORME_SMTP06A_HOLD_REAL.md` §4). Caso negativo, restauración y cierre: §7 de ese informe. Esta guía sigue siendo el procedimiento de instalación; el resultado y los pendientes viven en el informe.

## 2. Reglas de seguridad (no negociables)

- No se modifica `milter_default_action`, `inet_interfaces`, ni ningún `smtpd_*`. No se abre el puerto TCP 25 hacia fuera, no se toca Cloudflare ni Tailscale.
- Nunca se usa `postsuper -d ALL`, ni `-H ALL`, ni `-d` sin un identificador verificado (§10).
- La política de prueba solo coincide con el remitente exclusivo `hold-test@lab.invalid`.
- Antes de modificar cualquier archivo existente se hace copia. Un archivo de políticas existente **no se sobrescribe sin respaldo**.
- Tras **cada** reinicio o recarga se comprueba en el registro que el módulo y las políticas se cargaron (§6.4 y §7.3). «El servicio sigue activo» no prueba nada.
- Se detiene la prueba ante cualquier resultado distinto del esperado y se ejecuta el rollback (§11) antes de decidir nada.
- No se copia ninguna clave privada ni se pega en este documento, en el chat o en capturas. Se usa solo la ruta de la clave en tu equipo.

## 3. Conexión y archivos

Todo se ejecuta personalmente desde tu equipo con tu clave SSH. Sustituye `<RUTA_CLAVE>` por la ruta de tu clave privada local (no la compartas):

```powershell
# En tu equipo de desarrollo, desde la raíz del repositorio. SOLO el módulo Lua.
scp -i <RUTA_CLAVE> gateway/rspamd/incidesec_politicas.lua azureuser@57.156.57.102:/tmp/incidesec_politicas.lua
Get-FileHash gateway/rspamd/incidesec_politicas.lua -Algorithm SHA256
ssh -i <RUTA_CLAVE> azureuser@57.156.57.102
```

Archivos que se copian en esta prueba: **uno solo**, `gateway/rspamd/incidesec_politicas.lua`. No copies `incidesec_adaptador.py`, `incidesec-postsuper`, `ciclo_simulado.py` ni las pruebas.

Dentro de la VM, para dejar evidencia completa de la sesión (se guarda en tu directorio, sin secretos):

```bash
script -q ~/smtp06a-$(date +%F-%H%M).log     # al terminar: exit
```

Comprueba que el archivo llegó íntegro: `sha256sum /tmp/incidesec_politicas.lua` debe coincidir (minúsculas) con el `Get-FileHash` de tu equipo.

## 4. Variables y funciones de ayuda

Pega este bloque una vez; define todo lo que usan los pasos siguientes. Cada paso de este documento asume estas variables en la misma sesión SSH.

```bash
ROOT_LOG=/var/log/rspamd/rspamd.log
POL=/var/lib/incidesec-adaptador/politicas.json
LUA=/etc/rspamd/lua.local.d/incidesec_politicas.lua
BUZON=/var/mail/azureuser
POLID=6f4e1c0a-7b3d-4e2f-9a58-0c1d2e3f4a5b      # UUID válido de la política de laboratorio
R=/root/incidesec-respaldo-$(date +%F-%H%M)      # directorio de respaldo de ESTA ejecución
# Registro de Rspamd: solo lo que se escribió DESDE el punto de referencia (evita confundir líneas viejas con nuevas)
marca()  { OFFSET=$(sudo stat -c %s "$ROOT_LOG"); echo "marca del registro de Rspamd: $OFFSET bytes"; }
nuevo()  { sudo tail -c +$((OFFSET+1)) "$ROOT_LOG"; }
echo "respaldo: $R"
```

Comprobar que el registro existe donde se espera: `sudo test -f "$ROOT_LOG" && echo existe || echo "NO EXISTE: Rspamd no escribe aquí; revisar 'sudo rspamadm configdump logging' antes de seguir"`. Si Rspamd registra por syslog/journal, ajustar `nuevo()` a `sudo journalctl -u rspamd --since "<hora>" --no-pager` y anotarlo.

## 5. Estado inicial (evidencia «antes»)

```bash
date -Is; hostname; id
systemctl is-active postfix rspamd redis-server
postconf -n | grep -E '^(inet_interfaces|milter_default_action|smtpd_milters|non_smtpd_milters|milter_protocol|mydestination|myhostname) ='
sudo ss -ltnp | grep -E ':(25|11332)\b'
rspamd --version
sudo rspamadm configtest 2>&1 | tee /tmp/configtest-antes.txt | tail -20      # leer TODO el resultado, no solo la última línea
sudo postqueue -j | wc -l                                                      # cola actual (anotar)
sudo postqueue -j | grep -cE '"queue_name": ?"hold"'                           # mensajes ya en hold (anotar)
sudo ls -l "$BUZON"; sudo grep -c '^Subject:' "$BUZON"                         # tamaño y mensajes del buzón (anotar)
sudo ls -l /etc/rspamd/lua.local.d/ /etc/rspamd/rspamd.local.lua /var/lib/incidesec-adaptador/ 2>&1
```

Condiciones: Postfix escucha solo en `127.0.0.1`/`::1`; `milter_default_action = tempfail`; el Milter apunta a `inet:127.0.0.1:11332`. **Si algo difiere, o `configtest` muestra errores previos, detenerse y registrarlo.** `configtest` puede imprimir errores y terminar igualmente con `syntax OK`: hay que leer todo el texto.

## 6. Instalación del módulo con comprobación de carga

### 6.1 Respaldo

```bash
sudo mkdir -p "$R"
sudo cp -a /etc/rspamd/local.d "$R/rspamd-local.d"
sudo cp -a /etc/rspamd/override.d "$R/rspamd-override.d" 2>/dev/null
sudo cp -a /etc/rspamd/lua.local.d "$R/rspamd-lua.local.d" 2>/dev/null
sudo cp -a /etc/rspamd/rspamd.local.lua "$R/" 2>/dev/null
sudo cp -a /var/lib/incidesec-adaptador "$R/var-lib-incidesec-adaptador" 2>/dev/null
sudo postconf -n | sudo tee "$R/postconf-n.txt" >/dev/null
sudo ls -la "$R"
```

### 6.2 Archivo de políticas VACÍO (sin sobrescribir nada existente)

```bash
sudo install -d -m 0755 /var/lib/incidesec-adaptador
if sudo test -e "$POL"; then
  echo "YA EXISTE: se respalda antes de tocar"; sudo cp -a "$POL" "$R/politicas.json.previo"; sudo sha256sum "$POL"; sudo cat "$POL"
  echo ">>> Si NO es un archivo de esta prueba, DETENERSE y decidir antes de seguir (no se sobrescribe)."
else
  echo '{"politicas": {}}' | sudo tee "$POL" >/dev/null && sudo chmod 0644 "$POL"
fi
sudo -u _rspamd test -r "$POL" && echo "_rspamd puede leer $POL" || echo "_rspamd NO puede leerlo: dar permiso (ACL) antes de seguir"
```

Si el directorio ya existe con modo 0750 y propietario `incidesec-adaptador`, dar lectura a Rspamd con ACL en lugar de abrirlo: `sudo setfacl -m u:_rspamd:x /var/lib/incidesec-adaptador` y `sudo setfacl -m u:_rspamd:r "$POL"`, y repetir la comprobación de `_rspamd`.

### 6.3 Instalar el módulo

```bash
sudo install -d -m 0755 /etc/rspamd/lua.local.d
if sudo test -e "$LUA"; then sudo cp -a "$LUA" "$R/incidesec_politicas.lua.previo"; fi
sudo install -o root -g root -m 0644 /tmp/incidesec_politicas.lua "$LUA"
sudo sha256sum "$LUA"                                      # debe coincidir con el hash de tu equipo
sudo rspamadm configtest 2>&1 | tee /tmp/configtest-lua.txt
grep -iE 'error|cannot|failed|incidesec' /tmp/configtest-lua.txt || echo "sin errores en configtest"
tail -1 /tmp/configtest-lua.txt                            # debe terminar en 'syntax OK'
```

Si `configtest` informa un error de Lua del módulo, **no continuar**: ejecutar el rollback (§11).

### 6.4 Reiniciar (no solo recargar) y confirmar la carga REAL

La primera instalación se hace con **reinicio**, porque la documentación no confirma que una recarga vuelva a ejecutar el Lua. Postfix queda con `milter_default_action = tempfail`: durante el reinicio el correo entrante se difiere (4xx) unos segundos, aceptable en este laboratorio.

```bash
marca
sudo systemctl restart rspamd
sleep 5
systemctl is-active rspamd                                 # debe decir active, pero NO basta
nuevo | grep -i incidesec
```

**Resultado esperado:** una línea con `incidesec: 0 politicas cargadas` (el módulo se cargó y vio el archivo vacío). Interpretación:

- Aparece → pregunta 1 respondida: Rspamd 4.3.0 carga `lua.local.d` solo. Anotar la línea completa.
- **No aparece** → el módulo no se cargó. Alternativa con `rspamd.local.lua` (marcada para poder revertirla):

  ```bash
  sudo cp -a /etc/rspamd/rspamd.local.lua "$R/rspamd.local.lua.previo" 2>/dev/null
  echo 'dofile("/etc/rspamd/lua.local.d/incidesec_politicas.lua") -- incidesec-smtp06a' | sudo tee -a /etc/rspamd/rspamd.local.lua >/dev/null
  sudo rspamadm configtest 2>&1 | tail -5; marca; sudo systemctl restart rspamd; sleep 5; nuevo | grep -i incidesec
  ```

  Registrar cuál de las dos formas hizo falta.
- Aparece `err:` / `incidesec: archivo de politicas ilegible` / `no se puede leer` → no continuar; guardar `nuevo | tail -40` y revertir (§11).
- Si en ambos casos sigue sin aparecer, **detenerse**: el módulo no está activo y cualquier resultado posterior no significaría nada.

## 7. Política aislada de prueba

### 7.1 Escribir la política de laboratorio (ya con respaldo hecho en 6.1 y 6.2)

Formato idéntico al que produce el adaptador (`politicas.<id>.config`; el campo `hash` no lo usa Lua):

```bash
sudo tee "$POL" >/dev/null <<EOF
{"politicas": {"$POLID": {"hash": "prueba-manual-smtp-06a", "config": {
  "accion": "RETENER", "activa": true, "codigo": "SMTP-06A-HOLD", "politicaId": "$POLID",
  "prioridad": 1, "version": 1, "condiciones": {"remitentes": ["hold-test@lab.invalid"]}}}}}
EOF
sudo sha256sum "$POL"; sudo python3 -c "import json,sys; json.load(open('$POL')); print('JSON valido')"
sudo -u _rspamd test -r "$POL" && echo "_rspamd puede leerlo"
```

### 7.2 Aplicar: primero RECARGA (para responder la pregunta 4)

```bash
marca
sudo systemctl reload rspamd
sleep 5
nuevo | grep -i incidesec
```

- Aparece `incidesec: 1 politicas cargadas: SMTP-06A-HOLD:1` → **la recarga sí vuelve a cargar el Lua** (pregunta 4: sí). Anotarlo.
- No aparece → la recarga **no** vuelve a ejecutar el Lua. Reiniciar y anotar «una recarga no basta»:

  ```bash
  marca; sudo systemctl restart rspamd; sleep 5; nuevo | grep -i incidesec     # debe aparecer la línea con 1 politica
  ```

  Esto es un hallazgo importante: el adaptador hoy ejecuta `systemctl reload rspamd`; ver §13.

### 7.3 Confirmación de la política cargada (no seguir sin esto)

La línea `incidesec: 1 politicas cargadas: SMTP-06A-HOLD:1` debe aparecer. Si no aparece tras reiniciar, o muestra `0 politicas`: detenerse, revisar que `_rspamd` lee el archivo, que el JSON es válido y que `nuevo | grep -i incidesec` no trae `err:`; si no se resuelve, rollback (§11).

## 8. Envío de la prueba con Swaks (desde localhost)

```bash
command -v swaks >/dev/null || sudo apt install -y swaks
postconf -h myhostname mydestination                       # el destinatario debe pertenecer a mydestination (si no, usar azureuser@localhost)
D="azureuser@$(postconf -h myhostname)"; echo "destinatario: $D"
sudo grep -c 'SMTP-06A-RETENCION' "$BUZON"                 # antes: anotar (normalmente 0)
sudo grep -c 'SMTP-06A-CONTROL' "$BUZON"                   # antes: anotar (normalmente 0)

marca
swaks --server 127.0.0.1:25 --from hold-test@lab.invalid --to "$D" \
      --header "Subject: SMTP-06A-RETENCION $(date +%s)" --body "Mensaje sintetico SMTP-06A" 2>&1 | tee /tmp/swaks-hold.txt | tail -15
ID=$(grep -oE 'queued as [0-9A-Za-z]+' /tmp/swaks-hold.txt | awk '{print $3}' | head -1); echo "ID=$ID"
```

Swaks debe terminar con `250 2.0.0 Ok: queued as <ID>`. **Comprueba visualmente que `ID` imprime un identificador de 6 a 20 caracteres alfanuméricos y anótalo.** El mensaje se acepta (HOLD no rechaza); lo que cambia es dónde queda. Control negativo (un remitente distinto debe entregarse con normalidad):

```bash
swaks --server 127.0.0.1:25 --from normal-test@lab.invalid --to "$D" \
      --header "Subject: SMTP-06A-CONTROL $(date +%s)" --body "Control SMTP-06A" 2>&1 | tail -4
```

## 9. Comprobaciones C1 a C7 (cada una se guarda como evidencia)

Espera unos 5 segundos tras el envío. `ID` es el identificador del §8.

**C1 — Rspamd evaluó el mensaje con la política y propuso quarantine.** Esperado: una línea de la tarea de ese mensaje con el símbolo `INCIDESEC_POLITICA` (opción `SMTP-06A-HOLD:1`) y la acción `quarantine`. El formato exacto del registro de Rspamd puede variar: lo importante es el `ID`, el símbolo y la acción.

```bash
nuevo | grep -F "$ID"
nuevo | grep -E 'INCIDESEC_POLITICA|quarantine'
```

**C2 — Postfix puso el mensaje en HOLD.** Esperado: una línea JSON con `"queue_name": "hold"`. Contraprueba legible: en `postqueue -p` la cola de hold se marca con `!` junto al identificador.

```bash
sudo postqueue -j | grep -F "\"$ID\"" | grep -E '"queue_name": ?"hold"'
sudo postqueue -p | grep -A1 -F "$ID"
```

**C3 — Registro de Postfix.** Esperado: líneas para `$ID` con una de retención (`hold` / `milter-hold` / «milter triggers HOLD action») y **ninguna** con `status=sent` para ese `$ID`.

```bash
sudo journalctl --since "10 minutes ago" --no-pager | grep -F "$ID"
sudo grep -F "$ID" /var/log/mail.log 2>/dev/null      # solo si existe /var/log/mail.log
```

**C4 — El mensaje retenido no llegó al buzón.** Esperado: el mismo número que «antes» (§8).

```bash
sudo grep -c 'SMTP-06A-RETENCION' "$BUZON"
```

**C5 — La cola de hold creció en uno.** Esperado: una más que el estado inicial (§5).

```bash
sudo postqueue -j | grep -cE '"queue_name": ?"hold"'
```

**C6 — El control negativo sí se entregó.** Esperado: una más que «antes» (puede tardar unos segundos; repetir).

```bash
sudo grep -c 'SMTP-06A-CONTROL' "$BUZON"
```

**C7 — El módulo no registró errores al evaluar.** Esperado: sin líneas.

```bash
nuevo | grep -i incidesec | grep -iE 'err|warn|error'
```

Cómo leer los resultados:

- **C2 con `hold` y C4 sin entrega:** la prueba **parece aprobar** las preguntas 2 y 3. Registrar `$ID`, C1 a C7, la versión de Rspamd y cómo se cargó el módulo. **Esto no declara SMTP-06 aprobada**: la aprobación formal la registra el proyecto después de revisar la evidencia.
- **C1 muestra `quarantine` pero C2 no muestra `hold` y el mensaje llega al buzón:** Rspamd decidió, pero Postfix no lo tradujo a HOLD. **No** se arregla tocando `milter_default_action`. Guardar C1–C3 y `postconf -n` y registrarlo en `docs/estado/HANDOFF_OPUS.md` (tarea 2).
- **C1 no muestra `INCIDESEC_POLITICA`:** no coincidió o el símbolo no corrió. Comprobar que el remitente fue exactamente `hold-test@lab.invalid`, que `nuevo | grep -i incidesec` mostró `1 politicas cargadas` y reenviar. Si el símbolo no aparece tampoco así, el postfiltro no se está ejecutando: guardar `sudo tail -200 "$ROOT_LOG"`.
- **Swaks devolvió 4xx/5xx:** la acción fijada no fue la esperada (p. ej. `reject`/`soft reject`). Guardar la respuesta y el registro.
- **El mensaje de prueba llegó al buzón:** no hay retención real. La prueba **falla**.

## 10. Qué hacer con el mensaje retenido (verificar identificador antes de actuar)

No se borra ni se libera nada sin comprobar que `$ID` es **exactamente** el mensaje de la prueba:

```bash
echo "$ID" | grep -qE '^[0-9A-Za-z]{6,20}$' && echo "formato de ID correcto" || echo "ID NO VALIDO: detenerse"
sudo postqueue -j | grep -F "\"$ID\""                                   # debe salir UNA línea: en hold, remitente hold-test@lab.invalid
sudo postcat -q "$ID" | grep -m3 -E '^(Subject|From|To):'                # debe mostrar el Subject SMTP-06A-RETENCION y el remitente hold-test@lab.invalid
```

Solo si el `Subject` y el remitente corresponden, elegir **una** opción, siempre con el identificador explícito:

```bash
sudo postsuper -H "$ID"      # liberarlo: se entrega a /var/mail/azureuser (sirve además para repetir SMTP-05)
# o bien:
sudo postsuper -d "$ID"      # eliminarlo sin entregar
```

Si `postqueue -j | grep -F` devuelve más de una línea o `postcat` no coincide, **no actuar**: registrar y consultar.

## 11. Rollback (se ejecuta siempre al terminar, apruebe o falle la prueba; y ante cualquier error)

Usa el mismo `R` (directorio de respaldo) de esta sesión; si perdiste la sesión: `ls -d /root/incidesec-respaldo-*`.

```bash
# 11.1 Desactivar la política de prueba SIN perder el archivo previo
if sudo test -e "$R/politicas.json.previo"; then sudo cp -a "$R/politicas.json.previo" "$POL"; else echo '{"politicas": {}}' | sudo tee "$POL" >/dev/null; fi

# 11.2 Quitar el módulo (si la prueba no debe quedar instalada)
sudo rm -f "$LUA"
[ -e "$R/incidesec_politicas.lua.previo" ] && sudo cp -a "$R/incidesec_politicas.lua.previo" "$LUA"
sudo sed -i '/incidesec-smtp06a/d' /etc/rspamd/rspamd.local.lua 2>/dev/null     # solo borra la línea marcada por esta guía
[ -e "$R/rspamd.local.lua.previo" ] && sudo diff -u "$R/rspamd.local.lua.previo" /etc/rspamd/rspamd.local.lua && echo "rspamd.local.lua igual al respaldo"

# 11.3 Validar y reiniciar; comprobar que el módulo ya no figura (o figura con 0 políticas)
sudo rspamadm configtest 2>&1 | tail -5
marca; sudo systemctl restart rspamd; sleep 5; nuevo | grep -i incidesec || echo "módulo no cargado (esperado tras 11.2)"

# 11.4 El mensaje retenido: §10 (verificando el ID)
```

Para restaurar todo desde el respaldo, archivo por archivo: `sudo cp -a "$R/rspamd-local.d/." /etc/rspamd/local.d/` y análogos. El rollback **no** modifica Postfix.

## 12. Verificación final

```bash
systemctl is-active postfix rspamd redis-server
postconf -n | grep -E '^(inet_interfaces|milter_default_action) ='         # sin cambios respecto de §5
sudo ss -ltnp | grep -E ':25\b'                                            # solo 127.0.0.1 / ::1
sudo postqueue -j | grep -cE '"queue_name": ?"hold"'                        # igual al estado inicial si se resolvió §10
sudo rspamadm configtest 2>&1 | tail -3
sudo ls -l "$BUZON"
exit                                                                        # termina 'script'
```

## 13. Qué registrar y qué decide cada resultado

Con las salidas de §5, §6.4, §7.2, §9 y §12 registrar en: `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md` (resultado), `docs/estado/ESTADO_ACTUAL.md`, `docs/academico/MATRIZ_TRAZABILIDAD.md`, `gateway/rspamd/incidesec_politicas.lua` (cabecera: pasar los `[VERIFICAR]` confirmados a «VALIDADO en rspamd 4.3.0»; el estado lo cambia el proyecto, no esta guía) y `docs/estado/HANDOFF_OPUS.md` (tarea 2) si C2 no mostró `hold`.

Decisiones que se desprenden:

- **La recarga no vuelve a cargar el Lua (§7.2):** el adaptador (`ORDENES_APLICAR` en `incidesec_adaptador.py`) debe usar `systemctl restart rspamd` en lugar de `reload`, con su regla de sudoers y la verificación de carga que ya implementa (`comprobar_carga`). Es un cambio del adaptador, no de esta prueba.
- **Lua no se carga desde `lua.local.d` (§6.4):** instalar el módulo con `dofile` desde `rspamd.local.lua` y actualizar la guía de instalación del adaptador.
- **HOLD no llega a Postfix (§9, C2):** tarea 2 de Opus.

## 14. Lo que esta prueba NO demuestra

- No prueba la descarga de políticas desde IncideSec ni la confirmación de huella (requiere backend con HTTPS y el adaptador).
- No prueba las órdenes de liberación del adaptador sobre Postfix real (`incidesec-ordenes.service`, después).
- No prueba entrega a Internet: Postfix sigue restringido a localhost.
- No prueba el comportamiento con varios destinatarios en un mismo mensaje: la acción de Rspamd es **por mensaje** (si cualquier destinatario coincide con una política, se aplica a todo el mensaje). Está documentado como límite en `docs/aprendizaje/gateway/ADAPTADOR_Y_MODULO_LUA.md`.

## 15. Pruebas Linux separadas (adaptador)

La prueba de `flock` y de dos procesos adaptadores a la vez **no** forma parte de SMTP-06A: ver `docs/pruebas/2026-11-16/PROCEDIMIENTO_PRUEBAS_LINUX_ADAPTADOR.md`.
