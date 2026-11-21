# 14 — Flujos completos (gateway existente: Postfix + Rspamd + Lua + adaptador)

> **Implementación existente.** Estos flujos describen el **código del repositorio** y la configuración documentada del gateway de Azure. El estado de validación de cada paso está en `04_VALIDACION_GATEWAY_EXISTENTE.md`: un flujo descrito aquí **no** está automáticamente validado. **No se mezcla** con el servidor propio propuesto (`../18_SERVIDOR_SMTP_PROPIO/03_FLUJOS_COMPLETOS.md`).

**Marcas de comunicación:**
- **[SMTP]** protocolo;
- **[MILTER]** Postfix ↔ Rspamd;
- **[LOCAL]** archivo, socket local o proceso en la VM;
- **[SUDO]** ejecución privilegiada mediante un envoltorio;
- **[HTTP]** adaptador ↔ IncideSec;
- **[SQL]** el backend ↔ PostgreSQL.

Ampliación didáctica paso a paso del primer tramo: `docs/aprendizaje/gateway/FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md`.

## 1. Flujo general

```mermaid
sequenceDiagram
  autonumber
  participant R as Remitente
  participant PF as Postfix
  participant RS as Rspamd (milter)
  participant L as Lua INCIDESEC_POLITICA
  participant AD as Adaptador
  participant B as Backend IncideSec
  participant DB as PostgreSQL
  participant U as Persona (React)
  R->>PF: [SMTP] EHLO, MAIL, RCPT, DATA
  PF->>RS: [MILTER] cabeceras y cuerpo (127.0.0.1:11332)
  RS->>RS: SPF, DKIM, DMARC, puntuación
  RS->>L: postfiltro
  L->>L: primera política que coincide
  L-->>RS: set_pre_result{action=quarantine|reject|…}
  RS-->>PF: [MILTER] decisión
  PF-->>R: 250 (aceptado/retenido) o 5xx/4xx
  RS->>AD: [LOCAL] metadata_exporter JSON → 127.0.0.1:8765
  PF->>AD: [LOCAL] mail.log (milter-hold, status=sent…)
  AD->>B: [HTTP] POST /api/ingesta/correo (lote ≤ 100)
  B->>DB: [SQL] señal + senales_correo (ON CONFLICT DO NOTHING)
  U->>B: [HTTP] POST /api/correo/senales/{id}/liberar
  U->>B: [HTTP] POST /api/correo/ordenes/{id}/aprobar (otra persona)
  AD->>B: [HTTP] GET /api/ingesta/correo/ordenes
  AD->>PF: [LOCAL] postqueue -j (¿sigue en hold?)
  AD->>PF: [SUDO] incidesec-postsuper liberar cola → postsuper -H
  AD->>B: [HTTP] POST …/ordenes/{id}/resultado EJECUTADA
  PF->>R: (entrega al destino) status=sent en mail.log
  AD->>B: [HTTP] evento ENTREGA → OrdenResponse.entrega = ENTREGADO
```

## 2. Conexiones

Cada conexión sigue el formato:
1. origen;
2. destino;
3. datos;
4. motivo;
5. respuesta;
6. después;
7. errores;
8. resultado.

### G-01. Recepción [SMTP]

1. MTA remitente.
2. Postfix, puerto 25.
3. Sesión SMTP completa.
4. Entregar el mensaje.
5. `250` en cada paso; la respuesta tras `DATA` depende de G-02.
6. Postfix asigna un identificador de cola (`QUEUEID`) y escribe `postfix/smtpd[PID]: QUEUEID: …` en `mail.log`.
7. Un relay no autorizado se rechaza en `RCPT` según `smtpd_relay_restrictions`. **Esa configuración no está versionada.** Un rechazo antes de la cola (`NOQUEUE`) **no** se informa a IncideSec (`gateway/README.md`, «Qué no hace»).
8. Mensaje en recepción con un identificador de cola.

### G-02. Decisión por milter [MILTER] + Lua

1. Postfix (`smtpd_milters = inet:127.0.0.1:11332`).
2. `rspamd_proxy` en modo milter.
3. El mensaje.
4. Decidir antes de aceptar.
5. Pasos:
   1. Rspamd ejecuta filtros (SPF, DKIM, DMARC…) y después el postfiltro `INCIDESEC_POLITICA` (`gateway/rspamd/incidesec_politicas.lua`, registro en la línea 144);
   2. el Lua recorre las políticas por prioridad con `cumple`, dentro de `pcall`;
   3. la primera que coincide inserta el símbolo `INCIDESEC_POLITICA` con `codigo:version` y llama a `set_pre_result`.
   La traducción de acciones es: ENTREGAR `no action`, ADVERTIR `add header`, RETENER `quarantine`, RECHAZAR `reject` y DIFERIR `soft reject`.
6. Postfix aplica la decisión:
   - `quarantine` produce `milter-hold` y el mensaje pasa a la cola `hold`; **validado en Azure** con `8CB93406F8`;
   - `reject` produce un 5xx en la sesión.
7. Errores:
   - si el milter no responde, `milter_default_action = tempfail` da 4xx y el remitente reintenta;
   - si `quarantine` no está registrada en `actions.conf`, Rspamd registra `unknown action quarantine` y **el correo se entrega** (`EE6694054B`, fallo permisivo; `INFORME_SMTP06A_HOLD_REAL.md` §2);
   - si el archivo de políticas es ilegible, el Lua lanza un error a propósito.
8. Mensaje aceptado (en hold o para entrega), rechazado o diferido.

### G-03. Eventos de Rspamd hacia el adaptador [LOCAL]

1. Rspamd (`metadata_exporter`, `rspamd/local.d/metadata_exporter.conf`).
2. Adaptador `escuchar` (`crear_receptor`, línea 538), en `127.0.0.1:8765`.
3. JSON con qid, remitente, destinatarios, puntuación, acción propuesta y símbolos. **Sin cuerpo.**
4. Informar la propuesta del filtro.
5. Respuestas `204`, `400` o `503`.
6. `traducir_rspamd` (línea 502) crea un evento FILTRADO por destinatario, con `accionRspamd` y **sin** `accionSmtp` (DESCONOCIDA). `encolar` lo escribe en `pendientes/` de forma atómica.
7. Sin `qid`, el evento no se informa. El receptor **no autentica**: cualquier proceso local podría encolar (límite conocido; gateway dedicado).
8. Evento en el spool.

### G-04. Registro de Postfix hacia el adaptador [LOCAL]

1. `mail.log`.
2. Adaptador `postfix --archivo` (`seguir_registro`, línea 395).
3. Líneas del registro.
4. Conocer la **acción efectiva** y la entrega.
5. —
6. `TraductorPostfix.linea` (línea 332) produce:
   - `milter-hold` o `hold`: FILTRADO con `RETENER`;
   - `milter-reject`: `RECHAZAR` (5.x.x) o `DIFERIR` (4.x.x);
   - `status=sent`: ENTREGA `ENTREGADO`;
   - `deferred`: `PENDIENTE`;
   - `bounced` o `expired`: `FALLIDO`.
   La posición persistente (inodo y desplazamiento) queda en `postfix.pos`.
7. Un reinicio pierde el Message-ID y el remitente recordados de los mensajes en curso. Una rotación o un truncado hacen leer desde el principio.
8. Eventos en el spool.

### G-05. Envío a IncideSec [HTTP] + [SQL]

1. Adaptador `enviar` (línea 211), con un temporizador de 30 s.
2. `POST /api/ingesta/correo`.
3. Lote ≤ 100 con `idempotenciaClave = "gw-" + sha256(nombres)[:40]` y la cabecera `X-Incidesec-Api-Key` (clave INGESTA).
4. Trazabilidad.
5. En el backend:
   1. `AutenticadorColector` obtiene la organización y la fuente de la credencial;
   2. `IngestaService.procesarLote` comprueba la idempotencia del lote;
   3. `CorreoNormalizador` normaliza e identifica: `q:cola|sha256(dest)|fase|segundo`, más `|P` en el FILTRADO sin acción efectiva (D-GW-04);
   4. [SQL] `INSERT … ON CONFLICT DO NOTHING` en `senales`, `senales_correo` y `adjuntos_correo`, con auditoría `INGESTA_REGISTRADA`.
   Respuesta por evento: `REGISTRADA`, `DUPLICADA` o `RECHAZADA`.
6. El archivo sale de la cola con 2xx o con un rechazo definitivo.
7. Errores:
   - 3xx, 401, 403, 429, 5xx o red: espera de `min(60·2^(n−1), 3600)` s sin pérdida;
   - `SIN_FILTRADO_PREVIO`: reintento durante 1 h y después se aparta;
   - 400 o 413 en lote: se reenvía uno a uno.
8. Señal PENDIENTE en IncideSec, visible en `/correo/retenidos` si es una retención.

### G-06. Publicación y sincronización de políticas [HTTP] + [LOCAL] + [SUDO]

1. Una persona con `CORREO_POLITICAS_PUBLICAR` publica en `/correo/politicas` (React) y se crea un despliegue `SOLICITADO`.
2. Adaptador `politicas` (`sincronizar_exclusivo`), con un temporizador de 30 s y la clave POLITICAS.
3. `GET /api/ingesta/correo/politicas` devuelve los despliegues con la huella.
4. Instalar las políticas en Rspamd.
5. Pasos:
   1. `validar_despliegue` (línea 573) comprueba la huella y el esquema;
   2. se escribe `politicas.json` de forma atómica, 0640 y grupo `_rspamd`;
   3. `lectura_rspamd` comprueba que Rspamd puede leerlo;
   4. `rspamadm configtest` y `sudo -n systemctl reload rspamd`;
   5. `comprobar_carga` busca la línea de carga en `rspamd.log`.
6. Se responde `POST …/politicas/{id}/resultado` con `CONFIRMADO` o `FALLIDO`.
7. Si algo falla, **se restaura el archivo anterior** y se confirma `FALLIDO` con un motivo fijo (`CARGA_DISTINTA`, `CARGA_NO_VERIFICABLE`, `HASH_NO_COINCIDE`, `PERMISOS_RSPAMD`…).
8. La política `APLICADA` en IncideSec, o `ERROR` con su motivo.

### G-07. Orden de liberación o retención [HTTP] + [LOCAL] + [SUDO]

1. React. Para liberar, `POST /api/correo/senales/{senalId}/liberar` (`CORREO_LIBERAR_SOLICITAR`), que crea una orden SOLICITADA, y su aprobación por **otra** persona (`POST /api/correo/ordenes/{id}/aprobar`, `CORREO_LIBERAR_APROBAR`). Con modo DIRECTA y `CORREO_LIBERAR_DIRECTO` (V9) nace APROBADA si el puntaje está dentro del tope. Para retener, `POST …/retener` (`CORREO_RETENER`), que nace APROBADA.
2. Adaptador `ordenes`, con un temporizador de 10 s (o el que fije `activar-ordenes.sh`), la clave ORDENES y el cerrojo `ordenes.lock`.
3. `GET /api/ingesta/correo/ordenes`: las órdenes APROBADAS pasan a EN_PROCESO al ser tomadas.
4. Ejecutar en Postfix.
5. Pasos:
   1. `estado_cola` ejecuta `postqueue -j`: LIBERAR exige `queue_name == "hold"`, RETENER exige que no lo esté, y el destinatario debe figurar;
   2. se ejecuta `sudo -n /usr/local/sbin/incidesec-postsuper liberar|retener <cola>`, que llama a `postsuper -H` o `-h`;
   3. el resultado se guarda en `ordenes-resueltas.json` **antes** de confirmar.
6. Se confirma `POST …/ordenes/{id}/resultado` con `EJECUTADA` o `FALLIDA`.
7. Errores:
   - si se pierde la confirmación, la vuelta siguiente solo reconfirma;
   - una orden atascada en EN_PROCESO se alerta a los 30 min y se reconcilia a mano (`…/reconciliar`);
   - una orden SOLICITADA vence a las 24 h, y una APROBADA sin tomar, a los 60 min.
8. `EJECUTADA` significa que Postfix aceptó la orden. **No es entrega.** La entrega la confirma el evento ENTREGA posterior (`status=sent`), que calcula `OrdenCorreoRepositorio.entregaDespues` en `OrdenResponse.entrega`.

### G-08. Contenido de un retenido [HTTP] + [SUDO]

1. React (`POST /api/correo/senales/{senalId}/contenido`, `SENALES_LEER_CONTENIDO`), que responde 202.
2. Adaptador `ordenes`: `ejecutar_contenido` (línea 1052).
3. `GET /api/ingesta/correo/ordenes/contenido`.
4. Ver un retenido sin liberarlo.
5. `sudo -n incidesec-postcat <cola>` ejecuta `postcat -q` (salida ≤ 2 MiB); después vienen `cuerpo_de_postcat` y `analizar_mensaje` (texto y metadatos de los adjuntos).
6. `POST …/ordenes/contenido/{id}`. El backend lo guarda **solo en memoria**: 90 s la solicitud y 5 min el resultado (D-GW-14).
7. Si la cola no existe o el destinatario no coincide, se devuelve un error de código fijo.
8. `VisorCorreoDialog` con HTML solo a petición, en un `iframe sandbox=""`.

### G-09. Entrega [SMTP/LOCAL]

1. Postfix.
2. El buzón local (`/var/mail/azureuser`, observado) o el siguiente salto configurado.
3. El mensaje.
4. La entrega final.
5. `status=sent`, `deferred` o `bounced` en `mail.log`.
6. Se produce un evento ENTREGA (G-04 y G-05).
7. Reintentos de Postfix según su configuración (no versionada).
8. El correo en el buzón. **Para un correo liberado, esto no tiene evidencia en el repositorio** (`04` §2).

## 3. Relación con otros módulos de IncideSec

| Módulo | Relación |
|---|---|
| `integraciones` | Todos los endpoints `/api/ingesta/correo/**` y `/api/correo/**` |
| `senales` | Las señales de correo y su bandeja |
| `seguridad` | `ColectorSecurityConfig` (cadena aparte), permisos `CORREO_*` y `SENALES_*`, y auditoría |
| `organizaciones` | `configuracion_organizacion.liberacion_correo` (V9) |
| `incidentes` | Asociación manual de señales a incidentes |

## 4. Explicación oral (para la defensa)

> «El gateway existente está en una VM de Azure. Postfix recibe el correo y, antes de aceptarlo, se lo pasa a Rspamd por el protocolo milter. Rspamd calcula SPF, DKIM, DMARC y una puntuación. Al final ejecuta nuestro módulo Lua, que aplica las políticas que la organización publicó desde IncideSec. Si la política es RETENER, el mensaje queda en la cola hold de Postfix: eso lo demostramos en Azure con el mensaje `8CB93406F8`. Nuestro adaptador lee el registro de Postfix y los metadatos de Rspamd, los convierte en señales y los envía a IncideSec por HTTPS, con reintentos e idempotencia. Para liberar un retenido, una persona lo pide y otra lo aprueba. El adaptador tira esa orden, comprueba en la cola que el mensaje sigue retenido y ejecuta `postsuper -H` mediante un envoltorio que solo admite un identificador. EJECUTADA no significa entregado: la entrega la demuestra la línea `status=sent` posterior.»
