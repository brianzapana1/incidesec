# Sincronización y pruebas reales de políticas: React → Backend → adaptador → Lua/Rspamd → Postfix → señal (2026-11-17)

Estado: **PREPARADO, NO EJECUTADO**. Lo ejecuta el estudiante. Nada aquí cambia DNS, MX, puertos públicos ni Azure; cada bloque dice dónde corre y cómo se revierte. Correo sintético (`.invalid`), solo a buzones locales de la VM.

Punto de partida confirmado por el estudiante: `rspamadm configtest` = `syntax OK` con la línea 16 corregida a mano en `/etc/rspamd/lua.local.d/incidesec_politicas.lua`. El repositorio ya trae la misma corrección (commit `8c754a9`; línea 16 = `]]`, sin `]]]`), así que el próximo despliegue no la reintroduce. Regresión automática: `LuaSintaxisTest`.

## 0. Condiciones previas (solo lectura; si una falla, no seguir)

**0.1 Rspamd y el Lua.** Terminal SSH de `azureuser`:

```bash
systemctl is-active rspamd postfix redis-server                       # tres "active"
sudo rspamadm configtest 2>&1 | tail -3                               # syntax OK
sudo rspamadm configdump actions | grep -A2 quarantine                # quarantine con no_threshold
sudo sed -n 16p /etc/rspamd/lua.local.d/incidesec_politicas.lua       # exactamente: ]]
sudo sha256sum /etc/rspamd/lua.local.d/incidesec_politicas.lua        # anotar; el del repo (sin CR) es f5a6a4a6…92fe
```

Si el hash difiere del del repositorio, la VM tiene otra versión: copie la del repositorio con el procedimiento de `PROCEDIMIENTO_CORRECCION_LUA_UBUNTU.md` (respaldo, `configtest`, y solo entonces reiniciar).

**0.2 El gateway alcanza IncideSec por HTTPS y sin pasar por Cloudflare Access.** El adaptador solo envía la clave `X-Incidesec-Api-Key`; no sabe presentar credenciales de Cloudflare Access. Si el backend está publicado en `app.mayecy.com` detrás de Access, el gateway recibirá una redirección o 403 de Cloudflare y no el JSON de IncideSec. Compruebe desde la VM (sin clave):

```bash
curl -sS -o /dev/null -w '%{http_code} %{content_type}\n' https://app.mayecy.com/api/ingesta/correo/politicas
```

- Esperado: `401 application/json` (la respuesta de IncideSec a una petición sin clave).
- Si devuelve `302`, `403` o `text/html`: Access intercepta. **Hace falta una decisión suya en Cloudflare** (una política Access de tipo Bypass solo para la ruta `/api/ingesta/*`, o una URL alterna del backend sin Access para el gateway). No lo toco; sin esto no hay sincronización posible.

**0.3 Archivos del adaptador en la VM.** Copie `gateway/adaptador/incidesec_adaptador.py` actual a `/opt/incidesec-adaptador/` (respaldo previo con `sudo cp -a`): trae `politica_aplicada()`. Si `adaptador` ya tiene sudoers para `systemctl reload rspamd` y el usuario `incidesec-adaptador` está en el grupo `adm` (lectura de `/var/log/rspamd/rspamd.log`), no cambie nada más. Compruebe:

```bash
sudo -u incidesec-adaptador test -r /var/log/rspamd/rspamd.log && echo "puede leer el registro de Rspamd"
sudo -l -U incidesec-adaptador | grep -c 'systemctl reload rspamd'                 # >= 1
sudo ls -ld /var/lib/incidesec-adaptador && sudo -u _rspamd test -r /var/lib/incidesec-adaptador/politicas.json 2>&1 && echo "_rspamd lee politicas.json" || echo "politicas.json aun no existe (normal antes de la primera publicacion)"
```

## 1. IncideSec (en el navegador, sesión con permisos)

Permisos necesarios: `FUENTES_LEER`, `CORREO_POLITICAS_GESTIONAR` (crear, simular) y `CORREO_POLITICAS_PUBLICAR` (publicar, claves de ámbito `POLITICAS`).

1. **Fuente CORREO activa** de la organización (Integraciones › Fuentes). Si no existe, créela y actívela.
2. **Claves técnicas** (una por función; una robada no sirve para otra): `INGESTA` y `POLITICAS` (y `ORDENES` para el caso D). Se muestran una sola vez: cópielas directamente a la VM, no a chats ni archivos del repositorio.
3. En la VM, en `/etc/incidesec-adaptador.env` (modo 0640, grupo `incidesec-adaptador`; nunca en Git), con `INCIDESEC_URL=https://<host>/api/ingesta/correo`, `INCIDESEC_CLAVE_COLECTOR`, `INCIDESEC_CLAVE_POLITICAS` e `INCIDESEC_CLAVE_ORDENES`.

## 2. Publicar una política desde React

Menú Administración › **Políticas de correo** (`/correo/politicas`). Para las pruebas se usan remitentes sintéticos, de modo que el correo legítimo y el sospechoso viajan por el mismo camino y solo la política decide:

| Código | Prioridad | Acción | Condición |
|---|---|---|---|
| `LAB-HOLD` | 10 | Retener | Remitentes: `hold-test@lab.invalid` |
| `LAB-AVISO` | 20 | Advertir y entregar | Remitentes: `aviso-test@lab.invalid` |

1. Cree `LAB-HOLD` (guarda como **borrador**; estado «No aplicada en el gateway»).
2. En el **Simulador**, destinatario `azureuser@localhost`, remitente `hold-test@lab.invalid`, marque «Incluir la política del formulario». Esperado: rótulo **SIMULACIÓN**, acción resultante «Retener», decide `LAB-HOLD`. Con remitente `normal-test@lab.invalid`: «Ninguna política coincide». *La simulación no prueba que algo esté instalado.*
3. Cree `LAB-AVISO`. «Revisar conflictos» debe decir «Sin conflictos».
4. **Publicar** `LAB-HOLD` (y `LAB-AVISO`). Estado esperado: *Pendiente de confirmar por el gateway*. **Publicada en PostgreSQL no es aplicada.**

## 3. Sincronización (VM)

Una sola vuelta del adaptador (la misma que haría un temporizador; aquí a mano para observar):

```bash
ROOT_LOG=/var/log/rspamd/rspamd.log
OFFSET=$(sudo stat -c %s "$ROOT_LOG")
sudo -u incidesec-adaptador bash -c 'set -a; . /etc/incidesec-adaptador.env; set +a; /usr/bin/python3 /opt/incidesec-adaptador/incidesec_adaptador.py politicas' 2>&1 | tee /tmp/politicas-sync.txt
sudo tail -c +$((OFFSET+1)) "$ROOT_LOG" | grep -i incidesec     # esperado: "incidesec: 2 politicas cargadas: LAB-AVISO:1,LAB-HOLD:1"
sudo cat /var/lib/incidesec-adaptador/politicas.json | head -c 600; echo
```

Esperado en la salida del adaptador: `CONFIRMADO` por cada despliegue. Si dice `FALLIDO`, anote el código (`CARGA_DISTINTA`, `CARGA_NO_VERIFICABLE`, `ACCION_QUARANTINE_NO_REGISTRADA`, `HASH_DISTINTO`, `DESPLIEGUE_CERRADO`): el archivo anterior se restaura solo.

**Si el log no muestra la línea tras un `reload`**: es la pregunta abierta de si `reload` vuelve a cargar el módulo Lua. Si `CARGA_NO_VERIFICABLE`, ejecute `sudo systemctl restart rspamd` una vez y repita la vuelta; anote el resultado (cierra esa pregunta).

**Comprobación en React** (recargue Políticas de correo): `LAB-HOLD` en «Aplicada (confirmada)» y **«Sincronizada con el gateway»**, con «en el gateway: versión 1» y fecha. Si edita la política sin publicar, debe pasar a **«Desincronizada: el gateway aplica otra versión»**.

## 4. Pruebas de mensajes (VM; correo local sintético)

```bash
BUZON=/var/mail/azureuser; ROOT_LOG=/var/log/rspamd/rspamd.log
HOLD_ANTES=$(sudo postqueue -j | grep -c '"queue_name": *"hold"')
enviar() { # $1=remitente $2=etiqueta
  S="INCIDESEC-$2-$(date -u +%Y%m%dT%H%M%SZ)"; echo "$S"
  swaks --server 127.0.0.1:25 --from "$1" --to azureuser@localhost --header "Subject: $S" --body "prueba sintetica" 2>&1 | tee /tmp/swaks-$2.txt | tail -3
  sleep 6; ID=$(grep -oE 'queued as [0-9A-Za-z]+' /tmp/swaks-$2.txt | awk '{print $3}' | head -1); echo "ID=$ID SUBJ=$S"; }
```

| Caso | Orden | Esperado en la VM | Esperado en IncideSec (Señales, tipo CORREO) |
|---|---|---|---|
| **A** legítimo | `enviar normal-test@lab.invalid A` | `sudo grep -c "$S" $BUZON` = 1; cola `hold` sin cambio; sin `INCIDESEC` en el log de Rspamd | Señal de FILTRADO sin política; luego ENTREGA (`status=sent`) |
| **B** sospechoso/aviso | `enviar aviso-test@lab.invalid B` | Buzón = 1; símbolo `INCIDESEC_POLITICA(0.00){LAB-AVISO:1;ACCION_SOLICITADA;}`; cabecera de advertencia | La señal con motivo técnico `POLITICA LAB-AVISO:1 ACCION_SOLICITADA` |
| **C** HOLD | `enviar hold-test@lab.invalid C` | `sudo postqueue -j \| grep -F "\"$ID\""` muestra `queue_name: hold`; **buzón = 0**; Postfix `milter-hold`; Rspamd `set pre-result to 'quarantine'` | Señal con `POLITICA LAB-HOLD:1 ACCION_SOLICITADA` y la acción efectiva de Postfix (retenido); aparece en **Correo retenido** |
| **D** liberación | En React: Correo retenido › Solicitar liberación (usuario con `SENALES_*` y el permiso de liberar); **otra persona** con `CORREO_LIBERAR_APROBAR` aprueba; en la VM, una vuelta de `ordenes` (misma forma que en §3, con `ordenes`) | La orden queda `EJECUTADA`; `postqueue -j` ya no muestra `hold`; después `status=sent` y buzón = 1 | Orden EJECUTADA y, al informar `postfix`, «Entrega confirmada». **Ejecutada ≠ entregada** |
| **E** fallo | Con LAB-HOLD aplicada, apague el acceso a IncideSec (por ejemplo, desconecte la red del backend en el PC) y repita C; luego restablézcalo y deje correr `enviar` | El HOLD sigue ocurriendo (el filtrado no depende de IncideSec); la cola de eventos crece en `/var/spool/incidesec-adaptador` | Al volver, los eventos llegan sin duplicados (idempotencia) |
| **F** otra organización | Una política de otra organización solo se sincroniza con SU clave de gateway: compruebe que `gw` de otra fuente recibe `despliegues: []` y que la política de Mayecy no figura en su `politicas.json` | — | La política de Mayecy no aparece en la otra organización (404 al pedirla) |

Si el correo del caso C llega al buzón: no declarar aprobado; anotar la línea `incidesec:` del log (`FALLO_APLICAR` indica que la acción `quarantine` no está registrada).

## 5. Evidencia y cierre

Guarde con `script -q ~/politicas-e2e.log` la salida de §0, §3 y §4, y capturas de pantalla de React (estado «Sincronizada», señal con motivo técnico, Correo retenido). Registre en `ESTADO_ACTUAL.md` solo lo que se ejecutó, distinguiendo: PROBADO AUTOMÁTICAMENTE / VALIDADO EN LABORATORIO REAL / NO VALIDADO.

## 6. Rollback

- **Retirar las políticas de la VM sin tocar IncideSec:** en React, **Desactivar** cada política (despliegue `DESACTIVAR`; el gateway confirma al ejecutar una vuelta de `politicas`). Respaldo manual si hace falta: `echo '{"politicas": {}}' | sudo tee /var/lib/incidesec-adaptador/politicas.json` y `sudo systemctl restart rspamd` (ver §7.3 del informe SMTP-06A).
- **Mensajes retenidos de prueba:** no borrar sin verificar el ID exacto (`postqueue -j | grep -F "\"$ID\""` y `postcat -q "$ID" | grep -m3 -E '^(Subject|From|To):'`).
- **Lua:** restaurar `/root/incidesec_politicas.lua.<fecha>.previo`, `configtest`, `restart`.

## 7. Qué NO prueba esto

Recepción por MX desde Gmail (no hay MX ni A de `mx1`; Postfix sigue en `loopback-only`), entrega a un buzón real de `@mayecy.com` (Nivel 2: Dovecot, no instalado), ni la clasificación por IA de la señal (se revisa en IncideSec con la sesión; no bloquea SMTP).
