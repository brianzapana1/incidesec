# 07_INTEGRACIONES — Ingesta del gateway de correo y verificación del gateway

> Código (27 métodos y constructores explícitos):
> - `servicio/CorreoNormalizador.java` (242 líneas, 3 tipos, 13);
> - `repositorio/CorreoRepositorio.java` (56 líneas, 1 tipo, 4);
> - `servicio/CorreoIngestaService.java` (81 líneas, 1 tipo, 4);
> - `servicio/VerificacionGatewayService.java` (159 líneas, 2 tipos, 6).
>
> Tablas `senales`, `senales_correo` y `adjuntos_correo` (V1). Verificado el 2026-11-24 en `198693f`. Plantilla A–J: ver `01_CONFIGURACION_Y_CADENA_DEL_COLECTOR.md`.

> **Entorno real.** Hoy el único emisor es el **gateway Postfix/Rspamd existente en Azure** (bloque `14_GATEWAY_SMTP_LINUX`), a través del adaptador `gateway/adaptador/incidesec_adaptador.py`. El **servidor SMTP propio en Java 21** (bloque `18_SERVIDOR_SMTP_PROPIO`, fase F1) **no está integrado** con el backend: no envía eventos, no tiene clave de colector y no aparece en este código. Su compatibilidad futura con este contrato se analiza en `../../18_SERVIDOR_SMTP_PROPIO/09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md`.

## 1. `CorreoNormalizador` (`final`, sin BD, líneas 35–242)

### 1.0 La clase

- **A.** Conjuntos cerrados:
  - `FASES = {FILTRADO, ENTREGA}`;
  - `RESULTADOS = {PASS, FAIL, SOFTFAIL, NEUTRAL, NONE, TEMPERROR, PERMERROR}`;
  - `ACCIONES = {ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR, DESCARTAR, DESCONOCIDA}`;
  - `RELAY = {NO_APLICA, PENDIENTE, ENTREGADO, FALLIDO}`.
  - Máximos: 100 símbolos, 20 adjuntos, |puntuación| ≤ 1000.
  - Patrones: `ID_SMTP = [A-Za-z0-9._-]{1,160}`, `DIRECCION`, `CONTROL`, `DIRECCION_EN_TEXTO`, `SIMBOLO`, `ACCION_RSPAMD`, `MIME` y `SHA256`.
  - Records `Adjunto(nombreOriginal, nombreNormalizado, mime, tamanoBytes, sha256)` (55–56) y `Normalizado` (59–64): los campos de `senales` más los de `senales_correo` y los adjuntos.
- **B.** Convertir un `EventoCorreo` en los datos de `senales` + `senales_correo` + `adjuntos_correo`.
- **H. Reglas de honestidad** (la señal documenta lo que **hizo** el gateway, no lo que IncideSec supone):
  - la acción SMTP efectiva **nunca** se deduce de la propuesta de Rspamd: si no llega, queda `DESCONOCIDA`;
  - un mensaje rechazado, descartado o retenido **no** tiene relay, y `ENTREGADO` exige `ENTREGAR` o `ADVERTIR` en fase `ENTREGA`;
  - el código SMTP debe ser coherente con la acción.
- **J.** «¿Por qué separar la propuesta de Rspamd de la acción de Postfix?» Rspamd **propone** (por ejemplo, `add header`), pero quien **ejecuta** es Postfix con el milter. Confundirlos llevaría a afirmar que un correo se bloqueó cuando solo se marcó.

| Elemento (líneas) | Resumen |
|---|---|
| `private CorreoNormalizador()` (66–67) | Impide instanciar |
| `private static Rechazo no(String)` (69–71) | Atajo para `new Rechazo(codigo)` |

### 1.1 `static Normalizado normalizar(EventoCorreo e, Clock reloj)` (líneas 73–133)

- **C.** Un evento del colector: cola, sesión, `Message-ID`, remitente, destinatario, asunto, fase, fecha, SPF/DKIM/DMARC, puntuación y símbolos de Rspamd, acción de Rspamd, acción SMTP, código SMTP, estado del relay, motivo técnico, referencia del registro, severidad y adjuntos.
- **D.**
  1. Fase obligatoria (`FASE_INVALIDA`).
  2. Cola y sesión con `ID_SMTP` (`IDENTIFICADOR_INVALIDO`). Sin ninguna de las dos → `SIN_IDENTIFICADOR`; `ENTREGA` exige cola.
  3. Fecha en rango (`FECHA_INVALIDA`).
  4. `Message-ID` y asunto ≤ 998 caracteres (límite de línea de RFC 5322) y sin control.
  5. Direcciones con `direccion`; resultados con `resultado`; puntuación con `puntuacion`; símbolos con `simbolos`.
  6. Acción de Rspamd en minúsculas (`ACCION_RSPAMD_INVALIDA`); acción SMTP ausente → `DESCONOCIDA` (`ACCION_SMTP_INVALIDA` si no está en el conjunto).
  7. Código de 200 a 599 (`CODIGO_SMTP_INVALIDO`) y coherente (`CODIGO_INCONSISTENTE`).
  8. Relay ausente → `NO_APLICA`; `RELAY_INCONSISTENTE` en los tres casos de honestidad.
  9. Motivo ≤ 2000 y referencia ≤ 500, de **una sola línea** (un motivo con saltos podría imitar los campos estructurados de la descripción). Las direcciones dentro de esos textos se sustituyen por `[direccion]` (son datos personales).
  10. Severidad de 0 a 100; adjuntos con `adjuntos`.
  11. **Identidad** = `q:<cola>` o `s:<sesión>` + `|` + los 32 primeros hex del SHA-256 del destinatario en minúsculas (o `*`) + `|` + fase + `|` + segundos de época + `|P` si es solo la propuesta de Rspamd (`FILTRADO` con acción `DESCONOCIDA`, H-12).
  12. Título `Correo <ACCION> (<FASE>)`, **sin el asunto** (contenido y dato personal).
  13. Huella sobre la identidad, el título, la fecha **truncada a segundos**, el *payload* y la descripción.
- **F.** `Normalizado` o `Rechazo`.
- **G.**
  - Rspamd dice `reject` y Postfix no informa acción → `DESCONOCIDA`; nunca se escribe `RECHAZAR`.
  - Una cola con tres destinatarios → tres señales con identidades distintas.
- **H.** Postfix **reutiliza** identificadores de cola y una cola tiene varios destinatarios: por eso ningún identificador solo basta. El destinatario va en forma de huella para que la identidad no exponga la dirección.
- **I.** `CorreoNormalizadorTest` (12 pruebas), `CorreoIngestaIT.deduplicaPorColaDestinatarioFaseYHoraPeroNoFusionaDestinatariosDistintos`, `laPropuestaDeRspamdYLaAccionEfectivaDelMismoSegundoSonDosEventosEnCualquierOrden`.
- **J.** «¿Por qué la hora forma parte de la identidad?» Porque la misma cola puede reaparecer otro día con otro mensaje.

### 1.2 Auxiliares

| Método (líneas) | Regla |
|---|---|
| `private static boolean coherente(String accion, int codigo)` (135–142) | `RECHAZAR` → 5xx; `DIFERIR` → 4xx; `DESCONOCIDA` → cualquiera; el resto (`ENTREGAR`, `ADVERTIR`, `RETENER`, `DESCARTAR`) → 2xx |
| `private static String limpio(String)` (144–146) | Vacío → `null`; si no, `strip()` |
| `private static String direccion(String, String codigo)` (148–153) | Vacío o `<>` (rebote) → `null`; si no, `[^\s<>\p{Cntrl}]{1,320}` |
| `private static String resultado(String, String codigo)` (155–161) | En mayúsculas y dentro de `RESULTADOS` |
| `private static BigDecimal puntuacion(BigDecimal, String codigo)` (163–167) | \|p\| ≤ 1000, con 3 decimales `HALF_UP` |
| `private static String simbolos(List<SimboloRspamd>)` (169–180) | Arreglo JSON `[{nombre, puntuacion?}]`, como máximo 100, con nombres `[A-Za-z0-9_.:-]{1,100}` |
| `private static List<Adjunto> adjuntos(List<AdjuntoCorreo>)` (182–201) | Como máximo 20. Nombre ≤ 255 sin control; MIME con su patrón; tamaño ≥ 0; SHA-256 de 64 hex (en minúsculas). `nombreNormalizado` = último segmento de la ruta, con los caracteres fuera de `[A-Za-z0-9._-]` sustituidos por `_` |
| `private static String descripcion(…)` (203–215) | Texto de varias líneas: fase, acción ejecutada (con el código), propuesta de Rspamd, puntuación, SPF/DKIM/DMARC, relay y motivo |
| `private static String payload(…)` (218–233) | JSON técnico **sin direcciones ni asunto**: `origen=GATEWAY_CORREO`, fase, código, resultados, cola, sesión, acciones, relay, puntuación y **conteos** de símbolos y adjuntos |
| `private static String sha256(String)` (235–241) | SHA-256 en hexadecimal |

**A–J común:** **H** cada regla tiene un código fijo y nunca devuelve el dato. El *payload* sin datos personales permite mostrar la señal a quien solo tiene `SENALES_LEER`; las direcciones y el asunto viven en `senales_correo` y se muestran con `SENALES_LEER_CONTENIDO`. **I** `CorreoNormalizadorTest.simbolosYAdjuntosSoloMetadatosYAcotados`, `elPayloadTecnicoNoLlevaDireccionesNiAsunto`, `codigoSmtpDebeSerCoherenteConLaAccion`.

## 2. `CorreoRepositorio` (`@Repository`, líneas 12–56)

| # | Método (líneas) | SQL | Comentario |
|---|---|---|---|
| 1 | `CorreoRepositorio(JdbcTemplate)` (17–19) | — | Trivial |
| 2 | `void insertarExtension(org, senalId, fuenteId, queueId, sesionId, messageId, remitente, destinatario, asunto, spf, dkim, dmarc, puntuacion, simbolosJson, accionRspamd, accionSmtp, codigo, estadoRelay, motivo, referenciaLog, procesadaAt)` (21–31) | `INSERT INTO senales_correo (…) VALUES (…, ?::jsonb, …)` | Extensión 1:1 de la señal; todas las filas llevan `organizacion_id` |
| 3 | `List<String> accionesFiltrado(org, fuenteClave, prefijoIdentidad, entrega)` (37–47) | CTE `f` con las señales `CORREO` de esa fuente cuyo `identificador_externo` **empieza** por el prefijo (`starts_with`, porque `_` sería comodín en `LIKE`) y con fecha hasta 5 min después de la entrega. Devuelve las acciones de los filtrados dentro de los 5 min previos al último | Postfix reutiliza colas: solo cuenta el último filtrado anterior a la entrega, no el de un mensaje antiguo con la misma cola |
| 4 | `void insertarAdjunto(org, senalId, nombreOriginal, mime, tamano, sha256, nombreNormalizado)` (50–55) | `INSERT INTO adjuntos_correo …` | Solo metadatos: `ruta_privada` queda `NULL` (no se conserva el contenido) |

**A–J común:** **E** lo usa `CorreoIngestaService`. **H** SQL fijo y parametrizado. **I** `CorreoIngestaIT.guardaAdjuntosSoloComoMetadatos`, `unaColaReutilizadaNoHeredaElRechazoDeUnMensajeAntiguo`. **J** «¿IncideSec guarda los adjuntos?» No: solo nombre, tipo, tamaño y huella.

## 3. `CorreoIngestaService` (`@Service`, líneas 23–81)

| Elemento (líneas) | Resumen |
|---|---|
| `CorreoIngestaService(IngestaService, IngestaRepositorio, CorreoRepositorio)` (31–34) | `@Autowired`; reloj del sistema |
| `CorreoIngestaService(…, Clock)` (36–41) | Para pruebas |

### 3.1 `IngestaResponse ingerir(ContextoFuente ctx, LoteCorreoRequest lote)` (líneas 43–66)

- **A.** `@Transactional`.
- **B.** Registrar las señales del gateway de correo. IncideSec **documenta** lo que hizo el gateway; no decide ni aplica el tratamiento SMTP.
- **D.**
  1. Lote `null` → 400 `LOTE_INVALIDO`.
  2. `ingesta.procesarLote(ctx, "CORREO", clave, eventos, procesador)`. Solo fuentes `CORREO` activas de la organización.
  3. El procesador, por cada evento:
     1. `CorreoNormalizador.normalizar`;
     2. `verificarCorrelacion`;
     3. `insertarSiNueva` con el tipo `CORREO` y la clave de la fuente;
     4. si ya existía: compara la huella guardada. Si **difiere** → `Rechazo("CONFLICTO_IDENTIDAD")`: la señal original **nunca** se sobrescribe; si coincide, es un duplicado;
     5. si es nueva: `insertarExtension` y un `insertarAdjunto` por adjunto.
- **F.** `IngestaResponse` con el detalle por evento.
- **H.** La señal, su extensión y sus adjuntos quedan en la **misma** transacción del lote.
- **I.** `CorreoIngestaIT` (12 pruebas).
- **J.** «¿Qué pasa si el gateway manda dos versiones distintas del mismo hecho?» La segunda se rechaza con `CONFLICTO_IDENTIDAD` y queda constancia en la respuesta; no se oculta ni se pisa.

### 3.2 `private void verificarCorrelacion(UUID org, String fuenteClave, Normalizado n)` (líneas 73–80)

- **B.** Un evento de `ENTREGA` solo es creíble si el gateway ya registró el `FILTRADO` de esa cola y ese destinatario.
- **D.** Sin `|ENTREGA|` en la identidad, no hace nada. Si no, busca las acciones de los filtrados con el mismo prefijo (`accionesFiltrado`):
  - ninguna → `SIN_FILTRADO_PREVIO`;
  - alguna `RECHAZAR` o `DESCARTAR` → `CONTRADICE_FILTRADO`.
  - `RETENER` sí puede terminar entregándose (liberación de la cuarentena).
- **I.** `CorreoIngestaIT.laEntregaExigeUnFiltradoPrevioYNoContradiceRechazosNiDescartes`.

## 4. `VerificacionGatewayService` (`@Service`, líneas 42–159)

### 4.0 La clase

- **A.** Record `Resultado(dominio, gatewayHost, registrosMx, pasos, ultimoEvento, eventosRecientes, horasVentana, estado)` (45–47). `VENTANA_HORAS = 24`, `MAX_MX = 20`. Recibe un `Function<String, List<String>> mx` (inyectable en las pruebas).
- **B.** Asistente «Integraciones > Gateway de correo» (D-GW-01): comprobación de **solo lectura** de la fuente `CORREO`.
- **H.** El gateway se instala y se administra **fuera** de IncideSec. El estado se **deriva** en cada consulta, no se guarda. Atajo anotado en el código: sin un latido del colector, «operativo» = eventos en las últimas 24 h, así que un dominio con poco correo se verá `DEGRADADO`.

| Elemento (líneas) | Resumen |
|---|---|
| `VerificacionGatewayService(fuentes, credenciales, ingestas, auditoria)` (60–64) | `@Autowired`; `mx = mxSistema`, reloj del sistema |
| `VerificacionGatewayService(…, Function, Clock)` (66–74) | Para pruebas |
| `private static String valido(String)` (120–122) | El valor si es un nombre DNS válido de hasta 253 caracteres; si no, `null` |

### 4.1 `Resultado verificar(UsuarioAutenticado actor, UUID fuenteId)` (líneas 76–118)

- **A.** Sin `@Transactional` (la consulta DNS no debe ocupar una conexión).
- **D.**
  1. Fuente de la organización (404) y de tipo `CORREO` (409 `FUENTE_NO_VERIFICABLE`).
  2. Paso `CONFIGURACION`: `dominio` y `gatewayHost` válidos.
  3. Paso `DNS_MX`: `OMITIDO` sin configuración; `FALLO DNS_NO_DISPONIBLE` si el DNS no responde; si no, `OK` cuando la lista contiene `gatewayHost` (`SIN_MX` o `MX_NO_APUNTA_AL_GATEWAY` en otro caso).
  4. Paso `CREDENCIAL_COLECTOR`: `contarVigentes(org, fuenteId)` > 0, **de cualquier ámbito** (H-INT-13).
  5. Paso `FUENTE_ACTIVA`.
  6. Paso `EVENTOS`: actividad de las últimas 24 h (`SIN_EVENTOS` o `SIN_EVENTOS_RECIENTES`).
  7. Estado: `PENDIENTE_CONFIGURACION` (sin configuración, sin credencial o inactiva) → `DNS_NO_VALIDO` → `ESPERANDO_EVENTOS` (nunca hubo eventos) → `OPERATIVO` o `DEGRADADO`.
  8. Auditoría `GATEWAY_VERIFICACION` con `ESTADO:…` (`registrar`, transacción propia).
- **F.** `Resultado`. **No** modifica DNS, MX ni el gateway.
- **G.** Dominio configurado con MX hacia el gateway, clave vigente y fuente activa, pero sin eventos → `ESPERANDO_EVENTOS`.
- **I.** `VerificacionGatewayServiceTest.estadosDelGateway`, `soloFuentesDeCorreoYDeLaOrganizacion`; `VerificacionGatewayIT`.
- **J.** «¿IncideSec cambia el MX?» No. Solo lo consulta; cambiar el MX es una decisión del dueño del dominio.

### 4.2 Consulta DNS

| Método (líneas) | Resumen |
|---|---|
| `static List<String> mxSistema(String dominio)` (125–150) | JNDI DNS (`com.sun.jndi.dns.DnsContextFactory`) con 2 s de espera y 1 reintento; consulta `MX` de `dominio.`. Dominio inexistente → lista vacía; otro `NamingException` → `null` (DNS no disponible). Como máximo 20 registros; cierra el contexto |
| `static String destinoMx(String registro)` (153–158) | `"10 mx.ejemplo.com."` → `"mx.ejemplo.com"`; `null` si no tiene forma de registro MX |

**I:** `VerificacionGatewayServiceTest.registrosMx`.

## 5. Preguntas de defensa del archivo

1. **«¿IncideSec bloquea correos?»** No. El gateway decide y ejecuta; IncideSec registra lo que el gateway informó y, con las órdenes, **pide** retener o liberar un mensaje concreto (`06_ORDENES_Y_CONTENIDO_DE_CORREO.md`).
2. **«¿Se guarda el asunto?»** Sí, en `senales_correo.asunto`, visible solo con `SENALES_LEER_CONTENIDO`. No va en el título, la descripción ni el *payload*.
3. **«¿Funciona esto con el servidor SMTP propio?»** El contrato es en gran parte neutral, pero **hoy no hay integración**: F1 no envía nada al backend. Ver `../03_FLUJOS_COMPLETOS.md` §9.
