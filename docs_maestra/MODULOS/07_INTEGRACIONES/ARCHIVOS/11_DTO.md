# 07_INTEGRACIONES — Contratos de la API (DTO)

> Código: 7 archivos de `web/dto/` (403 líneas, 56 tipos: 7 clases contenedoras y 49 records). **10** métodos y constructores explícitos: los 7 constructores privados de las clases contenedoras y 3 `toString` sobrescritos. Verificado el 2026-11-24 en `198693f`. Plantilla A–J: ver `01_CONFIGURACION_Y_CADENA_DEL_COLECTOR.md`.

**Regla común de los contratos.**
- **Ningún** DTO lleva `organizacionId`, dominio ni fuente de la organización. La organización sale de la sesión (`UsuarioAutenticado`) o de la clave del colector (`ContextoColector`).
- La validación de forma va en el DTO (Bean Validation, `@Valid`); la de negocio, en los validadores y los servicios.
- Los miembros implícitos de los records (constructor canónico, accesores, `equals`, `hashCode` y `toString` no sobrescrito) **no** cuentan en el inventario.

## 1. Métodos explícitos (10)

| # | Elemento (archivo: líneas) | A–J resumido |
|---|---|---|
| 1 | `private ContenidoCorreoDtos()` (`ContenidoCorreoDtos.java`: 23–24) | Contenedor no instanciable |
| 2 | `private CorreoDtos()` (`CorreoDtos.java`: 19–20) | Ídem |
| 3 | `private CredencialesDtos()` (`CredencialesDtos.java`: 14–15) | Ídem |
| 4 | `CredencialCreada.toString()` (`CredencialesDtos.java`: 33–36) | Devuelve `CredencialCreada[id=…, claveApi=***]`. **H:** la respuesta de crear y rotar lleva la clave completa; el `toString` implícito la imprimiría en cualquier registro. **J:** «¿Dónde aparece la clave?» Solo en el cuerpo HTTP de esa respuesta |
| 5 | `private FuentesDtos()` (`FuentesDtos.java`: 14–15) | Contenedor |
| 6 | `CredencialSalienteRequest.toString()` (`FuentesDtos.java`: 52–55) | Oculta `secreto` y `passwordActual` (`***`) |
| 7 | `ReautenticacionRequest.toString()` (`FuentesDtos.java`: 59–62) | `ReautenticacionRequest[***]` |
| 8 | `private IngestaDtos()` (`IngestaDtos.java`: 19–20) | Contenedor |
| 9 | `private OrdenesCorreoDtos()` (`OrdenesCorreoDtos.java`: 17–18) | Contenedor |
| 10 | `private PoliticasCorreoDtos()` (`PoliticasCorreoDtos.java`: 20–21) | Contenedor |

**I:** indirectas, en todas las `*IT` HTTP del bloque. **H:** los tres `toString` siguen la misma regla que `Admin.toString` (Plataforma) y `TokenRotado.toString` (H-13 de Seguridad): ningún record con un secreto conserva el `toString` implícito.

## 2. Records por archivo

### 2.1 `IngestaDtos` (36 líneas, 5 tipos)

| Record | Campos y validación | Uso |
|---|---|---|
| `EventoEntrada` | `identificadorExterno`, `titulo`, `descripcion`, `fechaEvento`, `severidadTecnica` y `metadatos` (`JsonNode`). **Sin** Bean Validation: cada evento lo valida `NormalizadorSenal` y se acepta o se rechaza por separado | `POST /api/ingesta/eventos` |
| `LoteRequest` | `idempotenciaClave` (`@Size ≤ 180`) y `eventos` (`@NotEmpty`, `@Size ≤ MAX_EVENTOS = 100`) | Ídem |
| `ResultadoEvento` | `indice`, `resultado` (`REGISTRADA`, `DUPLICADA` o `RECHAZADA`) y `motivo` (solo en `RECHAZADA`; un código fijo, nunca el dato recibido) | Respuesta |
| `IngestaResponse` | `ejecucionId`, `correlacionId`, `estado`, `repetida`, `recibidos`, `registrados`, `duplicados`, `fallidos` y `resultados` | Respuesta de `/eventos` y `/correo` |

### 2.2 `CorreoDtos` (46 líneas, 5 tipos)

| Record | Campos | Nota |
|---|---|---|
| `SimboloRspamd` | `nombre` y `puntuacion` | — |
| `AdjuntoCorreo` | `nombreOriginal`, `mime`, `tamanoBytes` y `sha256` | Solo metadatos; sin ruta ni contenido |
| `EventoCorreo` | 21 campos: `smtpQueueId`, `smtpSesionId`, `messageId`, `remitente`, `destinatario`, `asunto`, `fase`, `fechaEvento`, `resultadoSpf`, `resultadoDkim`, `resultadoDmarc`, `puntuacionRspamd`, `simbolosRspamd`, `accionRspamd`, `accionSmtp`, `codigoRespuestaSmtp`, `estadoRelay`, `motivoTecnico`, `referenciaLog`, `severidadTecnica` y `adjuntos` | Lo validado por `CorreoNormalizador`. La propuesta de Rspamd, la acción SMTP **ejecutada** y el relay son campos distintos y nunca se infieren uno del otro. No transporta el cuerpo del mensaje |
| `LoteCorreoRequest` | `idempotenciaClave` (≤ 180) y `eventos` (1 a 100) | `POST /api/ingesta/correo` |

### 2.3 `CredencialesDtos` (42 líneas, 6 tipos)

| Record | Validación | Nota |
|---|---|---|
| `CrearCredencialRequest` | `passwordActual` (`@NotBlank`, ≤ **128**), `expiraEnDias` (1 a 365, opcional) y `ambito` (`INGESTA`, `POLITICAS` u `ORDENES`) | La contraseña no se guarda ni se registra |
| `RotarCredencialRequest` | `passwordActual` (≤ 128), `solapamientoHoras` (0 a 168) y `expiraEnDias` | 0 = revocación inmediata |
| `RevocarCredencialRequest` | `passwordActual` (≤ 128) | — |
| `CredencialCreada` | `id`, `fuenteId`, `identificadorPublico`, `claveApi`, `expiraAt`, `aviso` y `ambito` | `toString` explícito |
| `CredencialResponse` | `id`, `fuenteId`, `identificadorPublico`, `estado`, `vigente`, `creadaAt`, `creadaPor`, `expiraAt`, `revocadaAt`, `revocadaPor`, `ultimoUsoAt` y `ambito` | Sin secreto ni huella |

### 2.4 `FuentesDtos` (68 líneas, 8 tipos)

| Record | Validación | Nota |
|---|---|---|
| `CrearFuenteRequest` | `tipo` (≤ 15), `clave` (≤ 100), `nombre` (≤ 160) y `modo` (≤ 10), obligatorios; `endpointPublico` (≤ 500), `configuracion` (`JsonNode`), `referenciaSecreto` (≤ 250) e `intervaloSegundos` | El tipo y la clave no cambian después |
| `ActualizarFuenteRequest` | `nombre`, `modo`, `endpointPublico`, `configuracion` (`@NotNull`), `referenciaSecreto` e `intervaloSegundos` | Omitir la referencia conserva la actual |
| `FuenteResponse` | `id`, `tipo`, `clave`, `nombre`, `modo`, `endpointPublico`, `configuracion`, **`tieneReferenciaSecreto`** (nunca la referencia), `activa`, `intervaloSegundos`, `creadaAt`, `updatedAt`, `ultimoSondeoAt` y `ultimoSondeoOk` | `configuracion` puede contener lo que el cliente escribió en las claves permitidas (H-INT-01) |
| `SondeoResponse` | Conteos, `hayMas`, `agentes`, `agentesActualizados` y `recuperadas` | Sin cursores ni datos |
| `CredencialSalienteRequest` | `proposito` (≤ 10), `usuario` (≤ 128), `secreto` (≤ 1024) y `passwordActual` (≤ **200**) | `toString` explícito |
| `ReautenticacionRequest` | `passwordActual` (`@NotBlank`, ≤ **200**, **sin** `@Pattern(SIN_NUL)`) | Duplica `seguridad.web.dto.Dtos.ReautenticacionRequest` con otro límite (H-27 de `ARQUITECTURA/01`, reverificado: H-INT-17). En este bloque conviven 128 y 200 |
| `CapacidadesResponse` | `wazuhPullHabilitado` | — |

### 2.5 `OrdenesCorreoDtos` (73 líneas, 11 tipos)

| Record | Validación o contenido |
|---|---|
| `MotivoOrdenRequest` | `motivo` obligatorio, ≤ 1000, con `@Pattern(SenalDtos.TEXTO)` (módulo `senales`) |
| `ReconciliarRequest` | `resultado` (`EJECUTADA` o `FALLIDA`) y `motivo` obligatorio |
| `DecisionRequest` | `motivo` opcional (≤ 1000, con el mismo patrón) |
| `OrdenResponse` | 20 campos: los de la orden más `entregaConfirmada`, `atascada`, `entrega` (`ENTREGADO`, `DIFERIDO`, `FALLIDO` o `null`), `aprobacion` (`DOBLE` o `DIRECTA`) y `gatewayRetrasado` |
| `RetenidoResponse` | 17 campos; `remitente`, `destinatario` y `asunto` solo con `SENALES_LEER_CONTENIDO`; `liberacionDirecta` se calcula para **esa** persona |
| `PoliticaLiberacionResponse` | `modo` y `maxPuntuacion` |
| `PoliticaLiberacionRequest` | `modo` (`DOBLE` o `DIRECTA`), `maxPuntuacion` (`@DecimalMin("0")`, `@Digits(4, 2)`) y `sinTope` |
| `OrdenGateway` | `id`, `tipo`, `smtpQueueId` y `destinatario`: lo único que recibe el gateway |
| `PendientesOrdenes` | Lista de `OrdenGateway` |
| `ResultadoOrdenRequest` | `estado` (`EJECUTADA` o `FALLIDA`) y `codigo` (`[A-Za-z0-9_.:/ -]+`, ≤ 60) |

### 2.6 `PoliticasCorreoDtos` (87 líneas, 14 tipos)

| Record | Validación o contenido |
|---|---|
| `CrearPoliticaRequest` | `codigo` (≤ 80), `nombre` (≤ 160), `descripcion` (≤ 2000), `prioridad` (`@NotNull`), `condiciones` (`@NotNull JsonNode`) y `accion` (`@NotBlank`) |
| `ActualizarPoliticaRequest` | Igual, sin `codigo` |
| `PoliticaResponse` | 16 campos, incluidos `versionVigente` y `sincronizacion` |
| `MensajeEjemplo` | Hasta 20 destinatarios, el remitente, hasta 50 símbolos, la puntuación de −1000 a 1000, SPF/DKIM/DMARC (≤ 12) y hasta 20 huellas de adjuntos |
| `CandidataSimulacion` | `codigo`, `prioridad`, `condiciones` y `accion` |
| `SimularRequest` | `mensaje` (`@NotNull @Valid`) y `candidata` (`@Valid`, opcional) |
| `ReglaCoincidente` | `codigo`, `prioridad`, `accion` y `candidata` |
| `ConflictoPolitica` | `tipo`, `codigo` y `conOtra` |
| `SimulacionResponse` | `tipo` (siempre `SIMULACION`), `aplicadaEnGateway` (siempre `false`), `accionResultante`, `codigoGanadora`, `coincidentes`, `evaluadas` y `advertencias` |
| `DespliegueResponse` | `id`, `tipo`, `estado`, `version`, `hashNueva`, `hashAnterior`, `solicitadoPor`, `solicitadaAt`, `finalizadaAt` y `error` |
| `DespliegueGateway` | `id`, `tipo`, `politicaId`, `config` (el texto exacto con el que se calculó la huella) y `hash` |
| `PendientesGateway` | Lista de `DespliegueGateway` |
| `ResultadoGatewayRequest` | `estado` (`CONFIRMADO` o `FALLIDO`), `hashAplicado` (64 hex), `referencia` (≤ 255) y `error` (≤ 500), estos dos con `[A-Za-z0-9_.:/ -]*`: solo códigos de motivo, porque los lee cualquiera con `FUENTES_LEER` |

### 2.7 `ContenidoCorreoDtos` (51 líneas, 7 tipos)

| Record | Validación o contenido |
|---|---|
| `Adjunto` | `nombre` (`@NotBlank`, ≤ 255), `tipo` (≤ 120) y `tamano` |
| `ContenidoMensaje` | Hasta 40 cabeceras (nombre ≤ 60, valor ≤ 2000), `texto` ≤ 200 000, `html` ≤ 400 000, hasta 200 URL (≤ 2000), hasta 50 adjuntos y `truncado`. **Frontera de confianza:** el contenido del gateway es no confiable |
| `SolicitudContenidoResponse` | `id`, `senalId`, `estado`, `codigo`, `expiraAt` y `contenido` (solo `LISTO`) |
| `PendienteContenido` | `id`, `smtpQueueId` y `destinatario` |
| `PendientesContenido` | Lista |
| `ResultadoContenidoRequest` | `estado` (`LISTO` o `ERROR`), `codigo` (`[A-Za-z0-9_.:/ -]+`, ≤ 60) y `contenido` (`@Valid`) |

## 3. Preguntas de defensa

1. **«¿Un cliente puede elegir la organización de una señal?»** No: ningún contrato de ingesta tiene ese campo.
2. **«¿Por qué los eventos no se validan con Bean Validation?»** Porque un `@Valid` fallido rechazaría **el lote entero**. La ingesta es parcial: cada evento se acepta o se rechaza con su código.
3. **«¿El HTML de un correo puede ejecutar código en IncideSec?»** El backend no lo interpreta; lo acota y lo entrega como texto. Cómo lo muestra el frontend (`VisorCorreoDialog`) corresponde a la documentación del frontend, todavía pendiente (POR_VERIFICAR en este bloque).
