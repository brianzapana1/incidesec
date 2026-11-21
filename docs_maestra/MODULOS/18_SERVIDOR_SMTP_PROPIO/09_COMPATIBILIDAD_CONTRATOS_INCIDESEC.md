# 18 — Compatibilidad con los contratos actuales del gateway

> **ESTADO: ANÁLISIS (lectura del código, 2026-11-19, HEAD `2fd509b`). NO SE MODIFICÓ CÓDIGO.** Rutas relativas a `backend/src/main/java/com/incidesec/backend/integraciones/`, salvo indicación. Objetivo: que el servidor propio pueda hablar con IncideSec **sin alterar** el comportamiento del gateway de Azure.

## 1. Inventario de contratos y dependencia de Postfix o Rspamd

Valoración:
- **Neutral:** sirve tal cual a cualquier gateway.
- **Semántica Rspamd:** el campo funciona, pero su nombre o su escala son de Rspamd.
- **Forma Postfix:** impone un formato pensado para Postfix.

### 1.1 Ingesta: `POST /api/ingesta/correo` (`web/IngestaController.java:43`, DTO `web/dto/CorreoDtos.java`)

| Campo de `EventoCorreo` | Validación (`servicio/CorreoNormalizador.java`) | Valoración | Uso por el servidor propio |
|---|---|---|---|
| `smtpQueueId` | `ID_SMTP = [A-Za-z0-9._-]{1,160}` (línea 45) | Neutral **en la ingesta**, pero ver §1.3 | Identificador propio de **20 alfanuméricos** |
| `smtpSesionId` | Igual | Neutral | Identificador de la sesión, opcional |
| `messageId`, `remitente`, `destinatario`, `asunto` | Topes y caracteres de control | Neutral | Igual |
| `fase` (`FILTRADO` o `ENTREGA`) | Obligatoria; `ENTREGA` exige cola | Neutral | Igual |
| `fechaEvento` | Rango; forma parte de la identidad (en segundos) | Neutral | Hora del servidor (NTP obligatorio) |
| `resultadoSpf`, `resultadoDkim`, `resultadoDmarc` | `PASS`…`PERMERROR` | Neutral | Resultados propios |
| `puntuacionRspamd` | Numérico, \|p\| ≤ 1000 | **Semántica Rspamd** (escala) | Puntuación del motor propio, **otra escala** |
| `simbolosRspamd` (`SimboloRspamd(nombre, puntuacion)`) | Nombre `[A-Za-z0-9_.:-]{1,100}`, máximo 100 | **Semántica Rspamd** | Nombres propios (por ejemplo, `ISC_SPF_FAIL`) |
| `accionRspamd` | `[a-z0-9 _-]{1,80}` | **Semántica Rspamd** («propuesta del filtro») | Acción propuesta por el motor propio, en minúsculas |
| `accionSmtp` | `ENTREGAR`…`DESCONOCIDA` | Neutral (acción **efectiva**) | Acción efectiva |
| `codigoRespuestaSmtp` | 200–599, coherente con la acción | Neutral. El adaptador actual **no** lo envía (no aparece en `mail.log`). | El servidor propio **sí** lo conoce: puede enviarlo |
| `estadoRelay` | `NO_APLICA`, `PENDIENTE`, `ENTREGADO` o `FALLIDO` | Neutral | Igual |
| `motivoTecnico`, `referenciaLog` | Topes; las direcciones se sustituyen por `[direccion]` | Neutral | Por ejemplo, `POLITICA codigo:version RETENER` |
| `adjuntos` (nombre, mime, tamaño, sha256) | Máximo 20 | Neutral | Igual |
| `severidadTecnica` | — | Neutral | Opcional |

**Identidad** (`CorreoNormalizador.java:120–124`): `q:cola|sha256(dest)|fase|segundo`, más `|P` cuando es un FILTRADO con `accionSmtp` `DESCONOCIDA`. El `|P` existe porque **dos procesos** (Rspamd y Postfix) informan el mismo mensaje. El servidor propio puede enviar **un solo FILTRADO** con la acción efectiva y la propuesta a la vez. Así evita el problema H-12 por diseño, y el backend lo acepta, porque el `|P` solo se añade si falta la acción efectiva.

**Correlación:** una ENTREGA exige un FILTRADO previo de la misma cola y destinatario (`SIN_FILTRADO_PREVIO`), y contradice un RECHAZAR o un DESCARTAR. Es neutral: el servidor debe informar el FILTRADO **antes** que la ENTREGA, y el *outbox* conserva ese orden.

### 1.2 Políticas: `GET /api/ingesta/correo/politicas` y `POST …/{id}/resultado` (`web/GatewayPoliticasController.java`)

| Elemento | Detalle real | Valoración |
|---|---|---|
| `DespliegueGateway(id, tipo, politicaId, config, hash)` | `config` es JSON canónico con `accion`, `activa`, `codigo`, `condiciones`, `politicaId`, `prioridad` y `version` (`PoliticaCorreoValidador.configuracion`, línea 155); `hash` = SHA-256 | Neutral |
| `condiciones.dominiosDestino`, `remitentes`, `spf`, `dkim`, `dmarc` y `adjuntosSha256` | Listas validadas (`PoliticaCorreoValidador`, líneas 40–45) | Neutral |
| `condiciones.simbolos` | `[A-Z0-9_]{1,100}`: nombres de **símbolos de Rspamd** | **Semántica Rspamd** |
| `condiciones.puntuacionMinima` | Umbral numérico | **Semántica Rspamd** (escala) |
| Acciones `ENTREGAR`, `ADVERTIR`, `RETENER`, `RECHAZAR` y `DIFERIR` | `PoliticaCorreoValidador.ACCIONES` | Neutral. La correspondencia con `no action`, `quarantine`… vive **solo** en el Lua. |
| `ResultadoGatewayRequest(estado, hashAplicado, referencia, error)` | `CONFIRMADO` o `FALLIDO`; códigos fijos | Neutral. Los códigos del adaptador (`CARGA_DISTINTA`…) son de Rspamd, pero el campo es libre dentro del patrón. |

### 1.3 Órdenes: `GET /api/ingesta/correo/ordenes` y `POST …/{id}/resultado` (`web/GatewayOrdenesController.java`)

| Elemento | Detalle real | Valoración |
|---|---|---|
| `OrdenGateway(id, tipo, smtpQueueId, destinatario)` | `tipo`: `LIBERAR` o `RETENER` | Neutral |
| Identificador de cola de la orden | `OrdenCorreoService.java:44`: `COLA = [0-9A-Za-z]{6,20}`. Sin él, 409 `MENSAJE_SIN_COLA` (línea 74). V8: `ordenes_correo.smtp_queue_id VARCHAR(20) CHECK (~ '^[0-9A-Za-z]{6,20}$')`. | **Forma Postfix**: es el formato de los identificadores de cola de Postfix |
| `ResultadoOrdenRequest(estado, codigo)` | `EJECUTADA` o `FALLIDA`; código `[A-Za-z0-9_.:/ -]{1,60}` (por ejemplo, `LIBERADA`, `NO_EN_HOLD`, `FALLO_POSTSUPER`) | Neutral. Los códigos actuales nombran a Postfix; el servidor propio usaría los suyos (`NO_RETENIDO`, `LIBERADA`…). |
| Plazos (24 h, 60 min, 30 min), barrido y reconciliación | Del backend | Neutral |
| Retenidos (`OrdenCorreoRepositorio.java:255–278`) | `accion_smtp = 'RETENER'` y unión con el evento hermano que trae la propuesta de Rspamd (`COALESCE`) | Neutral. Funciona igual con un solo evento. |
| Liberación directa V9 (`OrdenCorreoRepositorio.puntuacion`, línea 142; `configuracion_organizacion.liberacion_directa_max_puntuacion`) | Compara `puntuacion_rspamd` con un tope **por organización** | **Semántica Rspamd**, y además **no distingue la fuente** |

### 1.4 Contenido: `GET /api/ingesta/correo/ordenes/contenido` y `POST …/contenido/{id}` (`web/ContenidoCorreoController.java:51–56`)

| Elemento | Detalle real | Valoración |
|---|---|---|
| `PendienteContenido(id, smtpQueueId, destinatario)` | — | Neutral |
| Identificador de cola | `ContenidoCorreoService.java:44`: `[0-9A-Za-z]{6,20}` (409 `MENSAJE_SIN_COLA`) | **Forma Postfix** |
| `ResultadoContenidoRequest(estado, codigo, contenido)` con `ContenidoMensaje` (cabeceras ≤ 40…) | `LISTO` o `ERROR` | Neutral. El servidor lee su propio `.eml`: no necesita `postcat`. |

### 1.5 Autenticación (`config/ColectorSecurityConfig.java`)

`X-Incidesec-Api-Key` y autoridad `"COLECTOR_" + ambito` (línea 52): `COLECTOR_INGESTA`, `COLECTOR_POLITICAS` y `COLECTOR_ORDENES`. Una clave vigente por función y por fuente CORREO (409 `GATEWAY_YA_REGISTRADO`). Es **neutral**. El `User-Agent` propio y Cloudflare Access son opcionales y del cliente.

## 2. Qué se reutiliza sin cambios

1. Los cuatro canales HTTP, la autenticación por clave y función, la idempotencia de lote y de evento, y el modo *pull*.
2. Todos los campos neutrales de §1.1, incluido `codigoRespuestaSmtp`, que el servidor propio sí puede rellenar.
3. Las acciones de política, el formato `config` con su huella y la confirmación de despliegues.
4. La máquina de estados de las órdenes: doble aprobación, plazos, barrido y reconciliación.
5. El contenido bajo demanda y el visor seguro.

**Condición imprescindible:** el identificador de cola del servidor propio debe cumplir `[0-9A-Za-z]{6,20}`. Sin ella, las órdenes y el contenido responden 409. Por eso la propuesta es un identificador de 20 caracteres (`07` §5).

## 3. Qué depende de Postfix o Rspamd y cómo tratarlo sin tocar el backend (fase E0)

| Dependencia | Tratamiento en E0 (sin cambiar código) | Riesgo |
|---|---|---|
| `puntuacionRspamd`, `simbolosRspamd` y `accionRspamd` | Se rellenan con los valores del motor propio y se documenta que, para esa fuente, significan «motor IncideSec-SMTP» | Una persona puede interpretar la puntuación con la escala de Rspamd. Mitigación: nombre de fuente explícito («SMTP propio (laboratorio)») |
| `condiciones.simbolos` | Las políticas de la fuente nueva usan los nombres de símbolo propios. Las de Azure no cambian, porque son de su fuente. | Un símbolo de Rspamd en una política de la fuente nueva no coincide nunca. Mitigación: catálogo de símbolos propio documentado. |
| `condiciones.puntuacionMinima` | Escala propia en las políticas de la fuente nueva | Igual que la puntuación |
| Tope de liberación directa V9 (por **organización**) | En el laboratorio: **organización de prueba distinta** para el servidor propio, o modo `DOBLE` (el que viene por defecto), en el que el tope no interviene | Si una organización tuviera los dos gateways en modo DIRECTA, el tope compararía escalas distintas |
| Identificador de cola de 6 a 20 caracteres | Identificador propio de 20 caracteres | Ninguno, si se respeta |
| Códigos de resultado (`FALLO_POSTSUPER`…) | Códigos propios, dentro del patrón | Ninguno |
| Campos JSON nuevos | **No enviar** ningún campo que no exista en `EventoCorreo`. El comportamiento de Jackson ante propiedades desconocidas está **POR VERIFICAR** (pendiente desde el lote 2 de Seguridad). | Un 400 inesperado |

## 4. Evolución compatible propuesta (requiere aprobación; no se aplica)

| Fase | Cambio | Efecto en el gateway de Azure | Tipo |
|---|---|---|---|
| **E0** | Ninguno en el backend. Fuente CORREO nueva, identificador de 20 caracteres y semántica documentada (§3). | Ninguno | Configuración de datos (crear la fuente y las claves en `Incidesec_test`) |
| **E1** | Campo **opcional** `motorAnalisis` en `EventoCorreo` (`RSPAMD` o `INCIDESEC`; ausente = `RSPAMD`) y columna `senales_correo.motor_analisis` con valor por defecto `'RSPAMD'` | Ninguno: el adaptador no lo envía y obtiene el valor por defecto | Código, migración V10 propuesta y Postman |
| **E2** | Tope de liberación directa **por fuente**, o condicionado a `motor_analisis` | Ninguno si su valor por defecto copia el tope actual | Código y migración |
| **E3** | En el frontend, etiquetas según el motor («Propuesta de Rspamd» frente a «Propuesta del motor IncideSec») | Ninguno: con `RSPAMD` el texto actual no cambia | Frontend e i18n |

**Garantía para Azure:** en E1 a E3 todos los campos nuevos son opcionales, con un valor por defecto igual al comportamiento actual. Las pruebas de regresión que debe pasar cada cambio:
- `CorreoIngestaIT`, `CorreoNormalizadorTest`, `OrdenesCorreoIT`, `LiberacionDirectaIT`, `ContenidoCorreoIT`, `PoliticasCorreoIT` y `GatewayAdaptadorSimulacionIT`;
- `test_adaptador.py`.

Cada fase sería un hito con el flujo completo de `CLAUDE.md`: pruebas, auditoría, documentación y Postman.

## 5. Hallazgo y corrección documental

`../../ARQUITECTURA/02_SERVIDOR_CORREO_PROPIO_UBUNTU.md` §5 (2026-11-19, versión inicial) afirmaba que «un identificador propio cabe» por `ID_SMTP` (1 a 160 caracteres). Era **incompleto**: eso vale para la ingesta, pero las órdenes y el contenido exigen de 6 a 20 alfanuméricos. Se corrigió en ese documento, en `03` (C-09) y en `04` §3.3, citando este análisis.
