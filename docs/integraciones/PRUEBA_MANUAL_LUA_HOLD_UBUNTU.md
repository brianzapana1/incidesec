# Prueba manual SMTP-06: módulo Lua de Rspamd y retención real (HOLD) en Ubuntu

Estado: PROCEDIMIENTO PREPARADO el 2026-11-16. **NO EJECUTADO.** Ningún resultado de este documento es evidencia hasta que la persona responsable lo ejecute y registre las salidas. Complementa (no reemplaza) `GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md`, que contiene la instalación general del adaptador.

## 1. Qué se quiere demostrar

Cadena mínima y aislada, sin IncideSec en medio:

`swaks (localhost) → Postfix → Milter (127.0.0.1:11332) → Rspamd → módulo Lua (política RETENER) → set_pre_result("quarantine", nil) → Postfix coloca el mensaje en la cola hold → el mensaje no llega al buzón`

La prueba responde cuatro preguntas abiertas del código (`gateway/rspamd/incidesec_politicas.lua`, cabecera):

1. ¿Rspamd 4.3.0 carga `/etc/rspamd/lua.local.d/incidesec_politicas.lua` automáticamente?
2. ¿`set_pre_result` fija la acción cuando se llama desde un símbolo `postfilter`? (La documentación lo describe «en prefiltros» y no lo prohíbe; el plugin oficial `force_actions.lua` lo llama desde símbolos `postfilter` con la forma de tabla, que es la que usa el módulo. El cuerpo en C no se pudo leer: se decide aquí.)
3. ¿La acción `quarantine` llega a Postfix por el Milter y produce HOLD? (`postqueue -j` con `"queue_name": "hold"`.)
4. ¿`get_from('smtp')` y `get_recipients('smtp')` dan las formas que el módulo espera?

## 2. Reglas de seguridad de esta prueba

- No se modifica `milter_default_action = tempfail`, ni `inet_interfaces = loopback-only`. No se abre el puerto TCP 25, no se toca Cloudflare, no se activa Tailscale.
- No se usa `postsuper -d ALL` ni ninguna orden sobre toda la cola: solo sobre el identificador del mensaje de prueba.
- La política de prueba solo coincide con un remitente exclusivo (`hold-test@lab.invalid`). El resto del correo sigue su curso normal.
- Todo lo que se instala es reversible (sección 8). Se hacen copias antes de tocar nada.
- Se ejecuta a mano y sin la clave de IncideSec: el archivo de políticas de prueba se escribe a mano (modo A). El modo B (política publicada desde IncideSec) queda para cuando el backend tenga HTTPS accesible.

## 3. Archivos que se llevan a Ubuntu

Del repositorio (rama `feat/gateway-smtp-control`):

| Archivo | Destino en la VM | Para qué |
|---|---|---|
| `gateway/rspamd/incidesec_politicas.lua` | `/etc/rspamd/lua.local.d/incidesec_politicas.lua` | Módulo Lua (esta prueba) |
| `gateway/adaptador/incidesec_adaptador.py` | `/opt/incidesec/incidesec_adaptador.py` | Adaptador (no se ejecuta en esta prueba; se instala para las siguientes) |
| `gateway/scripts/incidesec-postsuper` | `/usr/local/sbin/incidesec-postsuper` (root, 0755) | Envoltorio privilegiado (no se ejecuta en esta prueba) |

`gateway/simulacion/ciclo_simulado.py` y `gateway/adaptador/test_adaptador.py` **no** se instalan: son de laboratorio local.

Copia sugerida desde el equipo de desarrollo (la ejecuta la persona; usar su propio usuario y clave SSH):

```powershell
# desde la raíz del repositorio, en el equipo de desarrollo
scp gateway/rspamd/incidesec_politicas.lua gateway/adaptador/incidesec_adaptador.py gateway/scripts/incidesec-postsuper <usuario>@57.156.57.102:/tmp/
Get-FileHash gateway/rspamd/incidesec_politicas.lua -Algorithm SHA256
```

Ya en la VM, comprobar que el archivo llegó íntegro: `sha256sum /tmp/incidesec_politicas.lua` debe coincidir con el valor de `Get-FileHash` (en minúsculas).

## 4. Estado inicial (antes de cambiar nada)

Guardar la salida de estos comandos como evidencia «antes»:

```bash
date -Is; hostname
systemctl is-active postfix rspamd redis-server
postconf -n | grep -E '^(inet_interfaces|milter_default_action|smtpd_milters|non_smtpd_milters|milter_protocol|mydestination|myhostname) ='
sudo ss -ltnp | grep -E ':(25|11332|11333|11334)\b'
sudo postqueue -j | wc -l                 # líneas en cola ahora (anotar el número)
sudo rspamadm configtest
rspamd --version
```

Condiciones que deben cumplirse: Postfix escucha solo en `127.0.0.1` (y `::1`) en el puerto 25; `milter_default_action = tempfail`; el Milter apunta a `inet:127.0.0.1:11332`. Si algo difiere, **detenerse** y registrar la diferencia.

## 5. Copias de seguridad

```bash
R=/root/incidesec-respaldo-$(date +%F-%H%M); sudo mkdir -p "$R"
sudo cp -a /etc/rspamd/local.d "$R/rspamd-local.d"
sudo cp -a /etc/rspamd/override.d "$R/rspamd-override.d" 2>/dev/null
sudo cp -a /etc/rspamd/lua.local.d "$R/rspamd-lua.local.d" 2>/dev/null
sudo cp -a /etc/rspamd/rspamd.local.lua "$R/" 2>/dev/null
sudo cp -a /var/lib/incidesec-adaptador "$R/var-lib-incidesec-adaptador" 2>/dev/null
sudo postconf -n | sudo tee "$R/postconf-n.txt" >/dev/null
sudo ls -la "$R"; echo "$R"   # anotar la ruta
```

Con este respaldo, la reversión de la sección 8 no depende de recordar nada.

## 6. Instalación del módulo y confirmación de carga

6.1. Archivo de políticas **vacío** primero (el módulo lo lee al cargar; sin archivo devuelve una lista vacía, pero así se comprueba también la lectura y los permisos):

```bash
sudo install -d -m 0755 /var/lib/incidesec-adaptador
echo '{"politicas": {}}' | sudo tee /var/lib/incidesec-adaptador/politicas.json >/dev/null
sudo chmod 0644 /var/lib/incidesec-adaptador/politicas.json
sudo -u _rspamd cat /var/lib/incidesec-adaptador/politicas.json     # _rspamd debe poder leerlo
```

Si el directorio ya existe con modo 0750 y propietario `incidesec-adaptador` (guía general, paso 1), dar lectura a Rspamd con ACL en lugar de abrirlo: `sudo setfacl -m u:_rspamd:x /var/lib/incidesec-adaptador` y `sudo setfacl -m u:_rspamd:r /var/lib/incidesec-adaptador/politicas.json`, y repetir el `sudo -u _rspamd cat`.

6.2. Instalar el módulo, validar y recargar:

```bash
sudo install -d -m 0755 /etc/rspamd/lua.local.d
sudo install -o root -g root -m 0644 /tmp/incidesec_politicas.lua /etc/rspamd/lua.local.d/incidesec_politicas.lua
sudo rspamadm configtest            # debe terminar con "syntax OK"
sudo systemctl reload rspamd
sleep 3
sudo journalctl -u rspamd --since "2 minutes ago" --no-pager | grep -i incidesec
```

**Resultado esperado:** una línea `incidesec: 0 politicas cargadas`. Interpretación:

- Aparece → pregunta 1 respondida (carga automática de `lua.local.d`). Anotar la línea completa.
- No aparece → Rspamd 4.3.0 no carga ese directorio. Alternativa documentada: añadir a `/etc/rspamd/rspamd.local.lua` la línea `dofile("/etc/rspamd/lua.local.d/incidesec_politicas.lua")`, `sudo rspamadm configtest`, `sudo systemctl reload rspamd` y repetir el `grep`. Registrar cuál de las dos formas hizo falta.
- Aparece un error de Lua (`attempt to ...`, `ilegible`) → no continuar; guardar el mensaje y la salida de `sudo journalctl -u rspamd -n 80 --no-pager` y revertir (sección 8).

## 7. Política aislada de prueba y envío con Swaks

7.1. Escribir a mano el archivo de políticas con **una** política RETENER. Formato idéntico al que produce el adaptador (`politicas.<id>.config`; el campo `hash` no lo usa el módulo Lua):

```bash
sudo tee /var/lib/incidesec-adaptador/politicas.json >/dev/null <<'EOF'
{"politicas": {"00000000-0000-0000-0000-00000000lua6": {"hash": "prueba-manual-smtp-06", "config": {
  "accion": "RETENER", "activa": true, "codigo": "SMTP-06-HOLD", "politicaId": "00000000-0000-0000-0000-00000000lua6",
  "prioridad": 1, "version": 1, "condiciones": {"remitentes": ["hold-test@lab.invalid"]}}}}}
EOF
sudo systemctl reload rspamd; sleep 3
sudo journalctl -u rspamd --since "1 minute ago" --no-pager | grep -i incidesec     # esperado: "incidesec: 1 politicas cargadas"
```

7.2. Preparar la comprobación del buzón. Sustituir `<DESTINO_LOCAL>` por el destinatario local que ya funcionó en SMTP-01 (usuario del sistema o alias local). Anotar cuántos mensajes tiene antes:

```bash
D=<DESTINO_LOCAL>
sudo ls -la /var/mail/ 2>/dev/null; sudo ls ~$(echo "$D" | cut -d@ -f1)/Maildir/new 2>/dev/null | wc -l
```

7.3. Enviar el mensaje de prueba **desde localhost** (Postfix solo escucha en loopback):

```bash
swaks --server 127.0.0.1:25 --from hold-test@lab.invalid --to "$D" \
      --header "Subject: SMTP-06 prueba de retencion $(date +%s)" --body "Mensaje sintetico de prueba SMTP-06" 2>&1 | tail -20
```

Swaks debe terminar con `250 2.0.0 Ok: queued as <ID>`. **Anotar `<ID>`** (el identificador de cola): se usa en todo lo que sigue. El mensaje se acepta (HOLD no rechaza); lo que cambia es dónde queda.

7.4. Control negativo: un remitente que **no** coincide con la política debe entregarse con normalidad.

```bash
swaks --server 127.0.0.1:25 --from normal-test@lab.invalid --to "$D" --header "Subject: SMTP-06 control $(date +%s)" --body "Control" 2>&1 | tail -5
```

## 8. Comprobaciones (cada una se guarda como evidencia)

Sustituir `<ID>` por el identificador del paso 7.3.

| # | Comando | Resultado esperado si el diseño funciona |
|---|---|---|
| C1 | `sudo journalctl -u rspamd --since "5 minutes ago" --no-pager \| grep -iE 'incidesec\|quarantine\|<ID>'` | El mensaje procesado; símbolo `INCIDESEC_POLITICA` con `SMTP-06-HOLD:1`; acción `quarantine` |
| C2 | `sudo postqueue -j \| grep '"queue_id":"<ID>"'` | Una línea JSON con `"queue_name":"hold"` |
| C3 | `sudo journalctl -u postfix --since "5 minutes ago" --no-pager \| grep '<ID>'` (o `grep <ID> /var/log/mail.log`) | Línea de retención (`hold`/`milter-hold`) para `<ID>` y **ninguna** `status=sent` para `<ID>` |
| C4 | Buzón del destinatario (paso 7.2) | **No** contiene el mensaje «SMTP-06 prueba de retencion» |
| C5 | `sudo postqueue -j \| grep -c '"queue_name":"hold"'` | Al menos 1 (el de la prueba) |
| C6 | Buzón del destinatario | **Sí** contiene «SMTP-06 control» (el control negativo se entregó) |
| C7 | `sudo journalctl -u rspamd --since "5 minutes ago" --no-pager \| grep -iE 'lua\|error' \| grep -i incidesec` | Sin errores del módulo |

Cómo leer los resultados:

- **C2 con `hold` y C4 sin entrega:** la prueba **aprueba** las preguntas 2 y 3. Registrar `<ID>`, las líneas de C1 a C3 y la versión de Rspamd.
- **C1 muestra `quarantine` pero C2 muestra `queue_name` distinto de `hold` y el mensaje llega al buzón:** la acción llegó a Rspamd pero Postfix no la tradujo a HOLD. No se «arregla» tocando `milter_default_action`. Guardar C1–C3 y el `postconf -n` y registrarlo en `docs/estado/HANDOFF_OPUS.md` (tarea 2) para decidir la alternativa.
- **C1 no muestra `INCIDESEC_POLITICA`:** la política no coincidió o el símbolo no corrió. Comprobar que el remitente es exactamente `hold-test@lab.invalid` y repetir el `grep` del paso 7.1. Reenviar el mensaje y revisar `sudo journalctl -u rspamd -n 200 --no-pager`.
- **C1 muestra la acción pero el mensaje se rechaza o se difiere (4xx/5xx en Swaks):** `set_pre_result` desde el postfiltro fijó una acción distinta de la esperada (p. ej. `reject`). Guardar la respuesta de Swaks y los registros.
- **El mensaje de prueba llegó al buzón:** no hay retención real. La prueba **falla**; no declarar nada aprobado.

## 9. Reversión (siempre, apruebe o falle la prueba)

```bash
# 9.1 desactivar la política de prueba
echo '{"politicas": {}}' | sudo tee /var/lib/incidesec-adaptador/politicas.json >/dev/null
sudo systemctl reload rspamd; sleep 3
sudo journalctl -u rspamd --since "1 minute ago" --no-pager | grep -i incidesec    # "0 politicas cargadas"

# 9.2 el mensaje retenido: ELEGIR UNA, solo sobre <ID>
sudo postsuper -H <ID>     # liberarlo (se entrega al buzón local; sirve además para repetir SMTP-05)
# o:
sudo postsuper -d <ID>     # eliminarlo sin entregar

# 9.3 opcional: quitar el módulo por completo
sudo rm /etc/rspamd/lua.local.d/incidesec_politicas.lua
sudo sed -i '\#incidesec_politicas.lua#d' /etc/rspamd/rspamd.local.lua 2>/dev/null   # solo si se usó dofile
sudo rspamadm configtest && sudo systemctl reload rspamd
```

Con las copias de la sección 5 se puede restaurar cualquier archivo: `sudo cp -a "$R/rspamd-local.d/." /etc/rspamd/local.d/`.

## 10. Verificación final

```bash
systemctl is-active postfix rspamd redis-server
postconf -n | grep -E '^(inet_interfaces|milter_default_action) ='     # sin cambios respecto de la sección 4
sudo ss -ltnp | grep -E ':25\b'                                          # solo 127.0.0.1 / ::1
sudo postqueue -j | wc -l                                                # igual al valor inicial (o +0 tras 9.2)
sudo rspamadm configtest
```

## 11. Qué registrar (para actualizar la documentación)

Con las salidas de C1 a C7, la versión de Rspamd y la forma de carga (automática o `dofile`), actualizar:

- `gateway/rspamd/incidesec_politicas.lua` (cabecera: pasar los `[VERIFICAR]` confirmados a «VALIDADO en rspamd 4.3.0»).
- `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md` (resultado de SMTP-06).
- `docs/estado/ESTADO_ACTUAL.md` y `docs/academico/MATRIZ_TRAZABILIDAD.md`.
- `docs/estado/HANDOFF_OPUS.md` (tarea 2) si C2 no mostró `hold`.

## 12. Lo que esta prueba NO demuestra

- No prueba la descarga de políticas desde IncideSec ni la confirmación de huella (modo B, requiere backend con HTTPS).
- No prueba las órdenes de liberación del adaptador sobre Postfix real (se ejecutará después con `incidesec-ordenes.service`).
- No prueba entrega a Internet: Postfix sigue restringido a localhost.
