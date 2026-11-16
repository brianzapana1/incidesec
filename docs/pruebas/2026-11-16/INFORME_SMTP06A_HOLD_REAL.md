# SMTP-06A: HOLD real en Azure, fallo permisivo y cierre del ensayo (2026-11-16)

Estado: caso positivo **VALIDADO EN AZURE** (evidencia entregada por el estudiante, no reproducida por el agente). Caso negativo, restauración y cierre: **PENDIENTES** (procedimiento en §7). Esto **no** es SMTP-06 aprobada ni integración E2E con Spring Boot: no intervino el adaptador real, ni el backend, ni órdenes.

Entorno: `vm-incidesec-smtp`, Ubuntu 24.04.5, Postfix 3.8.6 (solo loopback, `milter_default_action=tempfail`, Milter `inet:127.0.0.1:11332`), Rspamd 4.3.0, Redis activo, `header_checks` vacío.

## 1. Evidencia (resumen)

| Ensayo | Cola ID | Qué ocurrió | Resultado |
|---|---|---|---|
| 1, fallido | `EE6694054B` | La política `SMTP-06-HOLD` coincidió (`INCIDESEC_POLITICA(0.00){SMTP-06-HOLD:1;}`) pero `task:set_pre_result` lanzó `incidesec_politicas.lua:129: unknown action quarantine`. Postfix recibió una decisión efectiva `no action` | `status=sent (delivered to mailbox)`: **el correo se entregó** |
| 2, exitoso | `8CB93406F8` | Tras registrar `quarantine` en Rspamd: `set pre-result to 'quarantine' (no score) from incidesec(1)`; `T (quarantine): [3.40/15.00]`; Postfix: `milter-hold: END-OF-MESSAGE … milter triggers HOLD action` | Cola `hold`; no apareció en `/var/mail/azureuser` durante la comprobación |

Asunto del ensayo 2: `INCIDESEC-SMTP-06A-RETEST-20261116T223829Z`. El mensaje `8CB93406F8` puede seguir retenido: **no liberar ni borrar sin verificar su estado actual** (§7.5).

## 2. Causa inmediata

`sudo rspamadm configdump actions` solo mostraba `reject = 15; add_header = 6; greylist = 4;`: la acción `quarantine` **no estaba registrada**. Rspamd rechaza `set_pre_result` con una acción que no conoce (excepción Lua). El callback no capturaba la excepción: Rspamd la registró y siguió, y el mensaje terminó en la decisión por puntuación (`no action`).

`milter_default_action=tempfail` **no** cubre esto: solo actúa cuando el Milter no responde (caído, cortado, tiempo agotado). Aquí el Milter respondió, con `no action`.

Corrección en la VM (manual, 2026-11-16): `/etc/rspamd/local.d/actions.conf` con el bloque `quarantine { flags = ["no_threshold"]; }`, `configtest` y reinicio de Rspamd.

Observación operativa aparte (no causó el fallo): advertencia de `task_timeout 8.00` frente al tiempo máximo de caché de símbolos `9.00`.

## 3. Qué cambió en el repositorio

| Archivo | Cambio |
|---|---|
| `gateway/rspamd/local.d/actions.conf` (nuevo) | El bloque `quarantine` versionado. Se despliega en `/etc/rspamd/local.d/actions.conf` **sin sobrescribir** (§4) |
| `gateway/rspamd/incidesec_politicas.lua` | `set_pre_result` va dentro de `pcall`. Un fallo ya no escapa del callback: queda en el registro (`incidesec: no se pudo aplicar quarantine en <codigo>:<v>: …`) y el símbolo `INCIDESEC_POLITICA` lleva una tercera opción `ACCION_SOLICITADA`, `FALLO_APLICAR` o `FALLO_APLICAR_DIFERIDO`. La primera opción (`codigo:version`) no cambia. Interruptor `INCIDESEC_FALLO_RETENER_DIFIERE` (apagado) para la alternativa de cierre seguro (§5, opción B). Cabecera: estado validado/pendiente |
| `gateway/adaptador/incidesec_adaptador.py` | Antes de confirmar una política con `RETENER` activa ejecuta `rspamadm configdump actions` y exige que `quarantine` figure; si no, restaura el archivo y confirma `FALLIDO` con `ACCION_QUARANTINE_NO_REGISTRADA`. Funciones `accion_quarantine_registrada`, parámetro `comando_acciones` (el `main` pasa `COMANDO_ACCIONES`) |
| `gateway/adaptador/test_adaptador.py` | `test_retener_exige_quarantine_registrada_en_rspamd` |
| `gateway/rspamd/test_incidesec_politicas.lua` | Casos 11 a 13 (fallo de `set_pre_result`, cierre seguro, varios destinatarios). **NO EJECUTADA** |

**Versión instalada en Azure frente al repositorio.** El error `incidesec_politicas.lua:129` y la línea `incidesec: 1 politicas cargadas` (sin lista `codigo:version`) coinciden con la versión del commit `3138f62` (SHA-256 `de15e6eb44a007044faf8e4da7037175840cc62af3a68eadb128451bd0dfc191`, `set_pre_result` en la línea 129, una línea de carga sin detalle). El `HEAD` anterior a este trabajo (`eee6d4b`) tiene `set_pre_result` en la 165 y SHA-256 `bd76565c…9531`. **Esto es una inferencia por línea y mensaje, no una comparación de hashes**: se confirma ejecutando en la VM `sudo sha256sum /etc/rspamd/lua.local.d/incidesec_politicas.lua`. Es decir, la validación del HOLD se hizo con un Lua **anterior** al actual. El Lua nuevo (SHA-256 `c50209b262c1048223af4b7a6cdbb045c2c4e1200c1e759a1c3e96ee2cf15d41` al redactar este informe; recalcular con `sha256sum` antes de copiar) **no se ha probado en Azure**: repetir el caso positivo con él es un paso previo a declarar nada (§7.0).

## 4. Registrar `quarantine` en Ubuntu sin pisar `actions.conf`

Terminal: SSH de `azureuser`. Riesgo: un `actions.conf` existente puede tener otros ajustes (no sobrescribir). Hecho: ya existe en la VM (creado a mano el 2026-11-16).

```bash
sudo cat /etc/rspamd/local.d/actions.conf 2>&1                 # ver lo que hay
sudo rspamadm configdump actions | grep -n -A3 quarantine       # acciones EFECTIVAS (esto es lo que importa, no el archivo)
```

Para una instalación nueva, solo si el archivo **no existe**:

```bash
sudo test -e /etc/rspamd/local.d/actions.conf && echo "EXISTE: no copiar; anadir solo el bloque que falte" || \
  sudo install -o root -g root -m 0644 /tmp/actions.conf /etc/rspamd/local.d/actions.conf
```

Si existe y no tiene `quarantine`, respaldar y **añadir** el bloque al final (no reemplazar):

```bash
sudo cp -a /etc/rspamd/local.d/actions.conf /root/actions.conf.$(date +%F-%H%M)
printf 'quarantine {\n    flags = ["no_threshold"];\n}\n' | sudo tee -a /etc/rspamd/local.d/actions.conf >/dev/null
sudo rspamadm configtest 2>&1 | tee /tmp/configtest-actions.txt | tail -20     # leer TODO; esperado: syntax OK
sudo rspamadm configdump actions                                               # esperado: quarantine con no_threshold
```

- **Para qué sirve / por qué declararla:** Rspamd solo acepta en `set_pre_result` acciones que conoce. En la VM, antes de la corrección, `configdump actions` solo listaba `reject`, `add_header` y `greylist`: `quarantine` hay que declararla.
- **`no_threshold`:** la acción no tiene umbral de puntuación; solo se dispara cuando un módulo la fija (aquí, el Lua). Sin ese indicador, Rspamd querría un número y podría retener por puntuación: **no** se añade ningún umbral.
- **Si falta:** `unknown action quarantine`; con el Lua nuevo queda `FALLO_APLICAR` en el registro y el símbolo, y el adaptador no confirma la política (con el Lua antiguo el correo se entrega en silencio).
- **Reiniciar o recargar:** tras editar `actions.conf`, la VM se reinició (`systemctl restart rspamd`). Si `reload` basta es una pregunta aún abierta de SMTP-06A: use `restart`.
- **Revertir:** restaurar la copia (`sudo cp -a /root/actions.conf.<fecha> /etc/rspamd/local.d/actions.conf`), `configtest`, `restart`. Efecto de revertir: RETENER vuelve a fallar.
- **Preservar lo existente:** `rspamadm configdump actions` antes y después; `reject`, `add_header` y `greylist` deben seguir igual.

## 4.1 Fallo permisivo: modos de fallo y su tratamiento

| Situación | Qué pasa hoy | Detección | Tratamiento |
|---|---|---|---|
| Milter inaccesible | Postfix aplica `milter_default_action=tempfail`: 4xx, el remitente reintenta | Registro de Postfix | Ya cubierto (no cambia) |
| Acción `quarantine` no registrada | `set_pre_result` lanza error | Antes: ninguna. Ahora: registro Lua, símbolo `FALLO_APLICAR`; el adaptador no confirma (`ACCION_QUARANTINE_NO_REGISTRADA`) | Prevención: bloque versionado + control del adaptador. El mensaje aún sigue su curso si ocurre en caliente (ver §5) |
| Error Lua al evaluar condiciones | Esa política no aplica; las demás sí (fallo abierto por política) | Registro `error evaluando` | Sin cambio; decisión pendiente (§5) |
| JSON de políticas inválido (sintaxis) | `error()` al cargar: la carga del módulo falla de forma ruidosa | Registro; el adaptador no ve su línea de carga y no confirma | Cubierto por D-GW-10 |
| Política inválida (campos) | Se omite con `warnx` | `N politicas cargadas` menor que lo esperado: `CARGA_DISTINTA` | Cubierto por D-GW-10 |
| Política ausente / archivo ausente | 0 políticas; el análisis normal sigue | Línea `0 politicas cargadas` | Esperado |
| Archivo ilegible por permisos | Error en registro, 0 políticas | `errx` + `CARGA_DISTINTA` | Cubierto |
| Política vencida o divergente | La versión cargada difiere de la deseada | `CARGA_DISTINTA` | Cubierto en la confirmación; la deriva posterior solo se ve volviendo a leer el registro |
| Backend IncideSec inaccesible | Rspamd sigue con las políticas instaladas | El adaptador informa el error | Sin cambio |
| Fallo de ACK | El despliegue sigue `EN_PROCESO`; se reconfirma tras recargar y verificar | Resultado del adaptador | Sin cambio |

## 5. Opciones para el fallo permisivo (decisión pendiente del proyecto)

Cuando **una política RETENER coincidió** y Rspamd no pudo fijar la acción:

- **A. Detectar y no ocultar (implementada, por defecto).** El mensaje sigue su curso, pero queda marcado `FALLO_APLICAR` en el registro y en el símbolo, y no se presenta como retenido. Consecuencia: el correo que debía retenerse puede entregarse. Se compensa con la prevención (acción registrada, confirmación condicionada) y con la verificación posterior.
- **B. Cierre seguro puntual (implementada, APAGADA).** Si falla RETENER, fijar `soft reject`: el remitente reintenta y el mensaje no se entrega ni se pierde. Se activa poniendo `INCIDESEC_FALLO_RETENER_DIFIERE = true` antes de cargar el módulo (por ejemplo, desde `rspamd.local.lua`; **no** se ha probado). Consecuencia: durante una avería de configuración, el correo que coincide con RETENER queda diferido, no el resto. No es una retención global.
- **C. Rechazo duro (`reject`).** No se recomienda: pierde el correo.
- **D. Retención global por defecto.** Descartada: sin aprobación.

Recomendación: mantener A hasta validar B con Postfix real en el laboratorio; luego decidir. Hasta entonces SMTP-06A no demuestra cierre seguro.

## 6. Trazabilidad del adaptador (propuesta, sin tablas nuevas)

Un correo no debe figurar como retenido por haber visto el símbolo. Cadena y fuente de cada eslabón:

| # | Eslabón | Fuente | Estado hoy |
|---|---|---|---|
| 1 | Política descargada | Adaptador (`GET …/politicas`) | Implementado |
| 2 | Versión/hash validado | `validar_despliegue` (SHA-256) | Implementado |
| 3 | Aplicada localmente | Archivo + línea `N politicas cargadas: codigo:version` | Implementado (D-GW-10) |
| 3b | Acción registrada en Rspamd | `rspamadm configdump actions` | Nuevo, en esta sesión |
| 4 | Coincidencia | Símbolo `INCIDESEC_POLITICA` (opción 1) | Existe |
| 5 | Acción solicitada | Opción 3 `ACCION_SOLICITADA` / `FALLO_APLICAR` | Nuevo; el adaptador/backend **aún no lo leen** |
| 6 | Acción efectiva reconocida por Rspamd | Registro `set pre-result to 'quarantine'` | Solo manual |
| 7 | HOLD confirmado por Postfix | `milter-hold` en el registro de Postfix (el adaptador lo traduce a `RETENIDO` con la acción SMTP real del registro) | Implementado en el adaptador (`PostfixTest`), validado a mano en Azure |
| 8 | Presente en cola `hold` | `postqueue -j` `queue_name=hold` | Lo usa la orden `RETENER`/`LIBERAR` |
| 9 | Orden de liberación autorizada | Backend (cuatro ojos) | Implementado y probado en local |
| 10 | Transferido a cola activa | Resultado de `postsuper -H` | Implementado; no `ENTREGADO` |
| 11 | Entrega final | Registro de Postfix `status=sent` | Implementado en el adaptador |

Ajustes mínimos propuestos (no hechos; requieren decisión): (a) que el adaptador lea la opción 3 del símbolo y la incluya como dato de la señal (`politica_aplicada` ya existe; falta el estado de aplicación; sin esquema nuevo si se guarda en `senales_correo.metadatos`/campo existente: **verificar**); (b) no marcar `RETENIDO` hasta ver `milter-hold` o la cola `hold`; (c) `ENTREGADO` solo con `status=sent`.

## 7. SMTP-06A: cierre en la VM (lo ejecuta el estudiante)

Todos los comandos: terminal SSH de `azureuser` en la VM (el agente no se conecta). Grabar con `script -q ~/smtp06a-cierre.log`. No tocar el mensaje `8CB93406F8` salvo en §7.5.

### 7.0 Antes: estado y versión instalada

Objetivo: saber qué Lua corre y dejar el estado base. Esperado: `rspamd`, `postfix`, `redis-server` activos.

```bash
ROOT_LOG=/var/log/rspamd/rspamd.log; POL=/var/lib/incidesec-adaptador/politicas.json; BUZON=/var/mail/azureuser
LUA=/etc/rspamd/lua.local.d/incidesec_politicas.lua
systemctl is-active postfix rspamd redis-server
sudo sha256sum "$LUA"                       # comparar con de15e6eb… (3138f62) o c50209b2… (repo actual)
sudo rspamadm configdump actions | grep -A2 -E 'quarantine|reject'
sudo postqueue -j | grep -c '"queue_name": *"hold"'     # anotar (>= 1: 8CB93406F8)
sudo postqueue -j | grep -F '8CB93406F8'                # debe verse en hold
sudo grep -c 'RETEST-20261116T223829Z' "$BUZON"          # esperado 0
sudo cat "$POL"; sudo sha256sum "$POL"
```

Interpretación: si el hash es `c50209b2…`, ya se probó el Lua nuevo (repetir el caso positivo no hace falta). Si es otro, la validación fue con otra versión: anótelo.

### 7.1 Probar el Lua actual (opcional, recomendado antes de dar por cerrado)

Terminal: desde Windows `scp -i <RUTA_CLAVE> gateway/rspamd/incidesec_politicas.lua azureuser@57.156.57.102:/tmp/`; en la VM:

```bash
sudo sha256sum /tmp/incidesec_politicas.lua            # debe ser c50209b2…
sudo cp -a "$LUA" /root/incidesec_politicas.lua.$(date +%F-%H%M).previo
sudo install -o root -g root -m 0644 /tmp/incidesec_politicas.lua "$LUA"
OFFSET=$(sudo stat -c %s "$ROOT_LOG")
sudo rspamadm configtest 2>&1 | tail -20 && sudo systemctl restart rspamd && sleep 5
sudo tail -c +$((OFFSET+1)) "$ROOT_LOG" | grep -i incidesec       # esperado: "incidesec: 1 politicas cargadas: SMTP-06-HOLD:1"
```

Riesgo: el reinicio interrumpe el análisis unos segundos (Postfix difiere por `tempfail`). Rollback: copiar `.previo` de vuelta, `configtest`, `restart`.

Enviar un correo coincidente con un asunto único y comprobar que el símbolo lleva `ACCION_SOLICITADA`:

```bash
SUBJ="INCIDESEC-SMTP-06A-NUEVOLUA-$(date -u +%Y%m%dT%H%M%SZ)"; echo "$SUBJ"
OFFSET=$(sudo stat -c %s "$ROOT_LOG")
swaks --server 127.0.0.1:25 --from hold-test@lab.invalid --to azureuser@localhost --header "Subject: $SUBJ" --body "prueba" 2>&1 | tee /tmp/swaks-nuevolua.txt | tail -5
ID=$(grep -oE 'queued as [0-9A-Za-z]+' /tmp/swaks-nuevolua.txt | awk '{print $3}' | head -1); echo "ID=$ID"
sleep 5
sudo tail -c +$((OFFSET+1)) "$ROOT_LOG" | grep -E 'INCIDESEC|quarantine'     # esperado: INCIDESEC_POLITICA…{SMTP-06-HOLD:1;ACCION_SOLICITADA;} y set pre-result to 'quarantine'
sudo postqueue -j | grep -F "\"$ID\""                                         # esperado: queue_name hold
sudo grep -c "$SUBJ" "$BUZON"                                                  # esperado 0
```

Si el símbolo muestra `FALLO_APLICAR`: guardar el error del registro y detenerse (la acción no está registrada o falló otro motivo). Este mensaje nuevo queda también en `hold` (§7.5).

### 7.2 Prueba negativa: remitente que NO coincide

Objetivo: demostrar que la política no retiene a otros remitentes. Esperado: el correo se entrega al buzón, no hay cola `hold` nueva, y el símbolo no aparece.

```bash
HOLD_ANTES=$(sudo postqueue -j | grep -c '"queue_name": *"hold"'); echo "hold antes: $HOLD_ANTES"
SUBJ="INCIDESEC-SMTP-06A-NEG-$(date -u +%Y%m%dT%H%M%SZ)"; echo "$SUBJ"
OFFSET=$(sudo stat -c %s "$ROOT_LOG")
swaks --server 127.0.0.1:25 --from normal-test@lab.invalid --to azureuser@localhost --header "Subject: $SUBJ" --body "control negativo" 2>&1 | tee /tmp/swaks-neg.txt | tail -5
sleep 8
sudo tail -c +$((OFFSET+1)) "$ROOT_LOG" | grep -E 'INCIDESEC|quarantine' || echo "sin INCIDESEC ni quarantine (esperado)"
sudo grep -c "$SUBJ" "$BUZON"                                                # esperado 1 (entregado)
echo "hold despues: $(sudo postqueue -j | grep -c '"queue_name": *"hold"')"  # igual a "hold antes"
```

Interpretación: buzón 1 y hold sin cambios = la política es selectiva. Si el mensaje no llega, no declarar aprobado: esperar unos segundos y repetir; si hay otro filtro que lo impide (spam por puntuación, `greylist`), anotarlo, no es culpa de la política. Riesgo bajo (solo un correo sintético a `azureuser`). Rollback: no hace falta.

### 7.3 Restaurar el JSON de laboratorio (cero políticas) y verificar

Objetivo: dejar de aplicar `SMTP-06-HOLD`. Esperado: `incidesec: 0 politicas cargadas`.

```bash
sudo cp -a "$POL" /root/politicas.json.$(date +%F-%H%M).hold-test       # respaldo
echo '{"politicas": {}}' | sudo tee "$POL" >/dev/null && sudo chmod 0644 "$POL"
sudo -u _rspamd test -r "$POL" && echo "_rspamd puede leerlo"
OFFSET=$(sudo stat -c %s "$ROOT_LOG")
sudo rspamadm configtest 2>&1 | tail -20 && sudo systemctl restart rspamd && sleep 5
sudo tail -c +$((OFFSET+1)) "$ROOT_LOG" | grep -i incidesec                # esperado: 0 politicas cargadas
```

Rollback: `sudo cp -a /root/politicas.json.<fecha>.hold-test "$POL"` y reiniciar. Con cero políticas, un correo de `hold-test@lab.invalid` debe entregarse: **solo se envía como comprobación opcional** (crea otro mensaje de prueba entregado).

### 7.4 Estado final de servicios y cola

```bash
systemctl is-active postfix rspamd redis-server
postconf -n | grep -E '^(inet_interfaces|milter_default_action|smtpd_milters|non_smtpd_milters) ='
sudo ss -ltnp | grep -E ':(25|11332)\b'
sudo rspamadm configtest 2>&1 | tail -3
sudo rspamadm configdump actions
sudo postqueue -j | grep -c '"queue_name": *"hold"'
sudo postqueue -p | tail -5
```

Esperado: servicios activos, Postfix solo en `127.0.0.1`/`::1`, `milter_default_action = tempfail`, `quarantine` con `no_threshold` presente, mensajes de prueba en `hold`. Si algo cambió respecto de §7.0, no seguir.

### 7.5 Conservar la evidencia y decidir sobre los mensajes retenidos

Conservar: salida de §7.0 a §7.4, `sudo postcat -q 8CB93406F8` (encabezados; puede tener datos sintéticos), el bloque de registro de Rspamd y Postfix de `8CB93406F8` (ya entregado como evidencia). La decisión posterior es del proyecto: liberación (`postsuper -H`) o eliminación (`postsuper -d`), **con el ID exacto verificado** (`postqueue -j | grep -F "\"$ID\""` debe dar una línea y `postcat -q "$ID" | grep -m3 -E '^(Subject|From|To):'` debe coincidir con el asunto de ensayo). No se hace en esta sesión. Para repetir SMTP-05 (liberar y entregar) un retenido de prueba sirve.

## 8. Evidencia académica futura (3.6 Pruebas y 3.8 Desarrollo del prototipo)

NO se edita el documento Word/PDF de la tesis. Material citable, con su categoría:

- **Diseñado e implementado:** política RETENER → Lua → `quarantine` → Postfix HOLD (D-GW-05, D-GW-10, D-GW-11).
- **Probado automáticamente (simulado):** adaptador con Postfix/Rspamd simulados (`GatewayAdaptadorSimulacionIT`), `test_adaptador.py` (42 con 3 omitidas en Windows), `test_incidesec_politicas.lua` (escrita, **no ejecutada**).
- **Validado en Azure (manual, evidencia del estudiante):** caso positivo `8CB93406F8` y fallo `EE6694054B`.
- **Pendiente:** caso negativo (§7.2), Lua actual en Azure (§7.1), adaptador real, órdenes y flujo IncideSec→Postfix real, cierre seguro (opción B), pruebas Linux del adaptador.
- **No verificado:** varios destinatarios en Postfix real, `reload` frente a `restart`, comportamiento con `ENTREGAR` frente a decisiones restrictivas.

Lección documentable: un `reload`/`configtest` correctos y el símbolo en el registro no prueban retención; solo la cola `hold` de Postfix y la ausencia en el buzón lo hacen.
