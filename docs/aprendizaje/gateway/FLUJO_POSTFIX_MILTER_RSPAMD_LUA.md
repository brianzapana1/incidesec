# Flujo de un correo entre Postfix, el milter, Rspamd, el módulo Lua y la cola HOLD

**Estado de esta guía (2026-11-16, preparación de SMTP-06A).** Documento didáctico. Lo que se afirma sobre el código está citado con archivo y línea. Lo que se afirma sobre Postfix o Rspamd viene de la documentación oficial consultada el 2026-11-16 o de la configuración del propio repositorio, y se indica. **Nada de esta cadena se ha ejecutado en Ubuntu ni en la VM de Azure.** Lo que no está confirmado aparece marcado **NO CONFIRMADO**.

**Documentos relacionados.** `docs/aprendizaje/gateway/ADAPTADOR_Y_MODULO_LUA.md` (funciones del adaptador y del módulo Lua), `docs/aprendizaje/gateway/ORDENES_DE_CORREO.md` (órdenes de retención y liberación), `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` (procedimiento manual de SMTP-06A; NO EJECUTADO), `docs/estado/HANDOFF_OPUS.md` (tarea 2 y riesgos).

---

## 1. Visión general

Un correo llega al gateway y pasa por cinco participantes:

```
Remitente ──SMTP──> Postfix ──milter (inet:127.0.0.1:11332)──> rspamd_proxy ──> Rspamd (análisis)
                                                                   |
                                                                   v
                                              INCIDESEC_POLITICA (postfiltro) ──> módulo Lua ──> set_pre_result
                                                                   |
                                                                   v
Postfix ──recibe la decisión del milter──> cola HOLD (si la acción fue quarantine y el MTA la convierte en HOLD)
   |
   v
postqueue -j (queue_name "hold") ──> adaptador (orden ordenes) ──> postsuper -H | -h <cola> ──> Postfix
```

Cada flecha se explica en la sección 3. El punto más importante para la prueba es el último tramo: **la acción `quarantine` de Rspamd llega a Postfix como HOLD**. Eso es lo que SMTP-06A debe demostrar y **no está demostrado**.

---

## 2. Los participantes

### 2.1 Postfix (MTA)

- Recibe el correo por SMTP. En este gateway se configura con `smtpd_milters = inet:127.0.0.1:11332` y `non_smtpd_milters = $smtpd_milters`. Fuente: `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md` líneas 72 y 73 (configuración del propio repositorio).
- Si el milter no responde, aplica `milter_default_action = tempfail`: responde 4xx y el remitente reintenta. Fuente: la misma guía, línea 75, y `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md` línea 108.
- Registra sus decisiones en `/var/log/mail.log` o en el journal (lo confirma la guía de validación manual, sección 1; [VERIFICAR] en la VM).
- Postfix **no decide** el contenido del correo: decide lo que el milter le dice.

### 2.2 El milter (rspamd_proxy en modo milter)

- Es el proceso que Postfix llama por el socket `inet:127.0.0.1:11332`. Según la documentación de Rspamd consultada el 2026-11-16, el worker `rspamd_proxy` ya puede correr en modo milter en `localhost:11332` y Postfix lo usa con `smtpd_milters`. **Fuente: documentación oficial.** La configuración exacta de la VM no se ha verificado.
- Traduce la decisión de Rspamd en una respuesta de milter. Cómo se traduce `quarantine` **NO CONFIRMADO**: la documentación dice «push a message to quarantine (must be supported by MTA)» y, según el MTA, puede hacerse vía HOLD.

### 2.3 Rspamd (análisis)

Orden de etapas, según la tabla «Rules check order» de la documentación oficial (2026-11-16):

1. Pre-filters.
2. Normal filters (SPF, DKIM, DMARC, …: generan símbolos y puntuación).
3. Statistics.
4. Composites (primera pasada).
5. **Post-filters**: «después de los filtros normales y los composites». Aquí se ejecuta `INCIDESEC_POLITICA`.
6. Composites (segunda pasada).
7. Idempotent.

El registro por defecto de Rspamd es `/var/log/rspamd/rspamd.log` (documentación oficial, first-setup y FAQ «Common Paths»). El adaptador usa esa ruta (`--registro-rspamd`).

### 2.4 El módulo Lua (`gateway/rspamd/incidesec_politicas.lua`)

Se describe en la sección 4. Su trabajo: leer las políticas publicadas desde IncideSec, decidir cuál aplica a este mensaje y fijar una acción.

### 2.5 La cola de Postfix con HOLD

Un mensaje en HOLD queda retenido en la cola sin intentar entregarse. `postqueue -j` lista cada mensaje en JSON con `queue_name` (`active`, `deferred`, `hold`, …). El adaptador usa `queue_name == "hold"` para decidir si una orden LIBERAR es posible (`_resolver_orden`, `gateway/adaptador/incidesec_adaptador.py` línea 638 y siguientes).

---

## 3. Recorrido de un mensaje, paso a paso

### Paso 1. El remitente entrega el correo a Postfix

Postfix abre la sesión SMTP y acepta el mensaje (o lo rechaza según sus reglas de relay). En este punto el mensaje aún no está en la cola de entrega.

- Efecto en el código del adaptador: el registro de Postfix contiene líneas `postfix/smtpd[PID]: QUEUEID: …` que el adaptador lee con `_LINEA` (`gateway/adaptador/incidesec_adaptador.py` línea 218). El identificador de cola (`QUEUEID`) es el que luego se usa en `postqueue -j`.

### Paso 2. Postfix llama al milter

Postfix envía el mensaje (cabeceras y cuerpo) al milter por `inet:127.0.0.1:11332` y **espera la respuesta** antes de aceptarlo. Ésta es la decisión crítica del diseño: por eso `milter_default_action = tempfail` (sección 2.1).

- Si el milter contesta «accept», Postfix sigue con la entrega normal.
- Si contesta un rechazo, Postfix rechaza en la sesión SMTP.
- Si contesta «quarantine» (o equivalente), la respuesta exacta de Postfix **NO CONFIRMADO** en este repositorio. La documentación de Rspamd dice que puede hacerse vía HOLD «depending on the MTA».

### Paso 3. El milter reenvía el mensaje a Rspamd

`rspamd_proxy` pasa el mensaje a Rspamd, que lo analiza en las etapas de la sección 2.3.

- Rspamd produce **símbolos** (`R_SPF_ALLOW`, `R_DKIM_REJECT`, `DMARC_POLICY_QUARANTINE`, …) y una **puntuación**. El módulo Lua consulta esos símbolos con `task:has_symbol`.
- Cada símbolo tiene una identidad en el registro. En el adaptador, `traducir_rspamd` (línea 321) convierte el JSON de `metadata_exporter` en eventos FILTRADO; el identificador de cola que Rspamd registra **POR VERIFICAR** en la VM (la guía de validación lo menciona como campo de correlación).

### Paso 4. Se ejecuta el postfiltro `INCIDESEC_POLITICA`

`gateway/rspamd/incidesec_politicas.lua` registra un símbolo con `register_symbol` y `type = "postfilter"` (línea 148). Se ejecuta en la etapa 5 de Rspamd, con puntuación y símbolos ya calculados.

Dentro del callback (líneas 152 a 169):

1. Recorre `POLITICAS` en orden de prioridad (ya ordenadas en `cargar()`).
2. Para cada política llama a `cumple(task, condiciones)` dentro de `pcall`. Si la evaluación lanza un error, se registra `errx` con el código y la versión, y se sigue con la siguiente política (fallo abierto para esa política).
3. La primera política que coincide hace tres cosas:
   - `task:insert_result("INCIDESEC_POLITICA", 0.0, "codigo:version")` deja el símbolo con su código y versión (el metadata_exporter lo envía a IncideSec).
   - Calcula el mensaje: `"IncideSec: politica " .. codigo`, salvo para RETENER, que usa `nil` (la documentación exige `message` nil con `quarantine`).
   - `task:set_pre_result({ action = ACCION[accion], message = mensaje, module = "incidesec" })`.
4. Retorna. Las políticas de menor prioridad no se evalúan.

### Paso 5. El set_pre_result llega a Rspamd

`set_pre_result` fija la acción final del mensaje. La acción se traduce con la tabla `ACCION` (línea 31):

| Acción de IncideSec | Acción de Rspamd | Qué significa |
|---|---|---|
| ENTREGAR | `no action` | Sin acción. Puede anular decisiones restrictivas de Rspamd (riesgo a en `HANDOFF_OPUS.md`). |
| ADVERTIR | `add header` | Añade cabecera. |
| RETENER | `quarantine` | Cuarentena: el MTA la convierte en HOLD **según la documentación** (NO CONFIRMADO en este gateway). |
| RECHAZAR | `reject` | Rechazo SMTP. |
| DIFERIR | `soft reject` | Rechazo temporal (4xx). |

**Pregunta abierta, no confirmada:** la documentación oficial restringe `set_pre_result` a «pre-filters». Que funcione desde un postfiltro está respaldado solo por el plugin oficial `force_actions.lua`, que lo llama desde símbolos `postfilter`. El cuerpo en C de `lua_task_set_pre_result` no se pudo leer en esta sesión. **Ésta es la validación que SMTP-06A debe hacer en la VM.**

### Paso 6. La decisión vuelve a Postfix

El milter devuelve a Postfix la decisión final. Lo que Postfix hace con `quarantine` depende de su configuración y de la versión (NO CONFIRMADO en este repositorio):

- Si se convierte en HOLD, el mensaje queda en la cola con `queue_name` `hold`, y el registro de Postfix debería contener una línea `milter-hold: …` (el adaptador la reconoce con `_MILTER`, línea 224).
- Si no, el mensaje puede entregarse o rechazarse. Éste es el riesgo que SMTP-06A debe excluir.

### Paso 7. La cola HOLD y la orden de liberación o retención

Cuando IncideSec emite una orden (sección de órdenes):

1. El adaptador consulta `postqueue -j` (`estado_cola`, línea 567) y comprueba que el mensaje existe, que el destinatario coincide y que está en `hold` (LIBERAR) o no lo está (RETENER).
2. Ejecuta el envoltorio: `sudo -n /usr/local/sbin/incidesec-postsuper liberar <cola>` (que llama a `postsuper -H <cola>`) o `… retener <cola>` (que llama a `postsuper -h <cola>`). Son las únicas acciones que el envoltorio permite (`gateway/scripts/incidesec-postsuper`, líneas 14 a 16).
3. `postsuper -d` (eliminar) **no** lo usa el adaptador ni el envoltorio. Solo aparece en el procedimiento manual, con un identificador verificado.

Significado de `-H` y `-h` según el envoltorio y el procedimiento de este repositorio: `-H` libera un mensaje en hold; `-h` lo pone en hold. [VERIFICAR contra la página de `postsuper` de Postfix 3.8.6 en la VM; no consultada en esta sesión.]

---

## 4. El módulo Lua en detalle

Rutas reales:

| Ruta | Quién la usa | Notas |
|---|---|---|
| `/var/lib/incidesec-adaptador/politicas.json` | El adaptador la escribe (`sincronizar`); el módulo la lee (`RUTA`, línea 30) | El usuario de Rspamd debe poder leerla (`docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md` sección 2). |
| `/etc/rspamd/lua.local.d/incidesec_politicas.lua` | Donde la prueba manual instala el módulo | La carga automática de este directorio **NO CONFIRMADA**. Alternativa en `PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` §6.4: `dofile(...)` en `rspamd.local.lua`. |
| `/var/log/rspamd/rspamd.log` | El adaptador lee la línea de carga (`--registro-rspamd`); la persona la busca | Documentación oficial (2026-11-16). |

### 4.1 Funciones y lo que devuelven

| Función | Línea | Entrada | Devuelve | Errores |
|---|---|---|---|---|
| `ver(p)` | 41 | Una política | Cadena `codigo`/`version` como entero | — |
| `valida(c)` | 44 | La configuración de una política | Booleano | Una inválida no se carga |
| `cargar()` | 50 | Ninguna (lee `RUTA`) | Lista ordenada de políticas válidas | `errx` si no se puede leer por motivo distinto de «no existe»; error a propósito si el JSON no se analiza; `warnx` por política activa inválida |
| `contiene(lista, valor)` | 96 | Lista y valor | Booleano | — |
| `resultado(task, tabla)` | 102 | Tabla SPF, DKIM o DMARC | Valor (`PASS`, `FAIL`, …) o `nil` | — |
| `cumple(task, c)` | 107 | Tarea y condiciones | Booleano | Puede lanzar error si una condición está mal formada; el callback lo captura con `pcall` |
| Callback del símbolo | 152 | Tarea | Nada | `errx` por error de evaluación, y se sigue con la siguiente política |

### 4.2 Mensajes del registro que el módulo escribe (código real)

| Mensaje | Cuándo | Nivel |
|---|---|---|
| `incidesec: N politicas cargadas` o `incidesec: N politicas cargadas: codigo:version,…` | Al cargar. Es la **línea de carga** que el adaptador busca | `infox` |
| `incidesec: no se puede leer <ruta>: <motivo>` | El archivo existe pero no se puede leer (por ejemplo, permisos) | `errx` |
| `incidesec: archivo de politicas ilegible: <motivo>` | El JSON no se analiza | `errx`, y después error a propósito |
| `incidesec: politica activa omitida por invalida: <codigo>` | Una política activa no cumple `valida` | `warnx` |
| `incidesec: error evaluando <codigo>:<version>: <motivo>` | `cumple` lanzó error para esa política | `errx` |

### 4.3 Qué viene del código y qué de la documentación

- **Del código (citado):** todo lo de la tabla 4.1 y 4.2; la tabla `ACCION`; el orden de prioridad; el símbolo `INCIDESEC_POLITICA`.
- **De la documentación oficial (consultada 2026-11-16):** `register_symbol` con `type = "postfilter"`; `insert_result`; `has_symbol`; `get_recipients("smtp")`; `get_parts`; `is_attachment`; `rspamd_cryptobox_hash.create_specific("sha256", …):hex()`; las acciones; «quarantine ... the message parameter must be nil»; la forma de tabla de `set_pre_result` desde la versión 2.6; la etapa postfilter.
- **No confirmado (NO CONFIRMADO):** la carga automática de `/etc/rspamd/lua.local.d/*.lua`; `set_pre_result` desde un postfiltro (más allá de `force_actions.lua`); que `reload` vuelva a ejecutar el Lua; un comando para listar símbolos registrados; la correspondencia exacta de `quarantine` con `SMFIR_QUARANTINE` y con HOLD; la cadena exacta del registro de Postfix para un HOLD de milter; el cuerpo en C de `lua_task_set_pre_result`.

---

## 5. Qué NO está confirmado (y qué lo confirmaría)

| Punto | Por qué importa | Cómo se confirmaría |
|---|---|---|
| `lua.local.d` se carga sin más | Si no, el módulo no existe para Rspamd | Prueba manual §6.4: la línea de carga aparece en el registro tras reinicio |
| `set_pre_result` desde postfiltro fija la acción | Sin esto, RETENER no retiene | Prueba manual §9 (C1–C7): mensaje de prueba con política RETENER |
| `quarantine` llega a Postfix como HOLD | Sin esto, la retención no existe | `postqueue -j` con `queue_name` `hold` y línea `milter-hold` en el registro |
| Reinicio frente a recarga | `reload` puede no volver a ejecutar el Lua | Comparar la línea de carga tras recarga y tras reinicio (prueba manual §6.4 y §7.2) |
| Formato del ID de cola en el registro de Rspamd | El adaptador correlaciona por cola | Revisar el registro de Rspamd de la prueba |

---

## 6. Qué se ha probado y qué no

| Parte | Prueba | Estado |
|---|---|---|
| Traducción del registro de Postfix (`TraductorPostfix`) | `test_adaptador.py` (`PostfixTest`) con muestras sintéticas | PROBADO con muestras; NO VALIDADO con Postfix real |
| Traducción de Rspamd (`traducir_rspamd`) | `test_adaptador.py` (`RspamdTest`) | PROBADO con muestras; NO VALIDADO |
| Verificación de carga (`comprobar_carga`, `cargadas_segun_registro`) | `test_adaptador.py` | PROBADO con registros sintéticos en Windows; NO VALIDADO con Rspamd |
| Módulo Lua | `gateway/rspamd/test_incidesec_politicas.lua` (dobles) | **NO EJECUTADA** (sin intérprete Lua) |
| `set_pre_result` desde postfiltro | Ninguna | NO PROBADO |
| `quarantine` como HOLD | Ninguna en el gateway | NO PROBADO (SMTP-06A) |
| Envoltorio `postsuper -H/-h` | Probado con `sh` | PROBADO con `sh`; NO INSTALADO en la VM |

---

## 7. Errores que el adaptador comunica (código real)

Estos códigos son los que el adaptador confirma a IncideSec cuando una política no queda demostrada como aplicada:

| Código | Dónde se produce | Significado |
|---|---|---|
| `CARGA_NO_VERIFICABLE` | `comprobar_carga` | No se puede leer el registro o no hay línea del módulo |
| `CARGA_DISTINTA` | `comprobar_carga` | El módulo cargó otra cantidad o versión que la esperada |
| `HASH_NO_COINCIDE`, `CONFIG_INVALIDA`, `DESPLIEGUE_MALFORMADO` | `validar_despliegue` | La configuración recibida no cumple la huella o el esquema |
| `ARCHIVO_LOCAL_ILEGIBLE` | `sincronizar` | El archivo local de políticas no se puede leer; no se sobrescribe |
| `FALLO:rspamadm configtest`, `FALLO:sudo systemctl` | `_ejecutar_ordenes` | El comando de Rspamd falló |
| `NO_EJECUTABLE:<comando>` | `_ejecutar_ordenes` | El comando no existe o no se puede lanzar |

Se confirma `FALLIDO` con ese motivo; restaurar el archivo anterior ocurre antes (`sincronizar`, línea 544 y siguientes).

---

## 8. Dónde mirar cuando algo falla

1. ¿El archivo de políticas existe y es legible por el usuario de Rspamd? (`politicas.json`, sección 4).
2. ¿Hay una línea `incidesec: N politicas cargadas` en `/var/log/rspamd/rspamd.log` después de la recarga? Si no, el Lua no se cargó.
3. ¿Hay `errx`/`warnx` del módulo en el mismo registro?
4. ¿`postqueue -j` muestra el mensaje con `queue_name` `hold`? Si no, `quarantine` no llegó como HOLD.
5. El identificador de cola: verificar siempre antes de `postsuper` (`PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` §10).
