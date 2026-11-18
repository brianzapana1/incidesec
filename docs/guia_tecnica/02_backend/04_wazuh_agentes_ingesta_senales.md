# 04. Wazuh, agentes, ingesta y señales

Verificado contra el código el 2026-11-16 (el código manda). Antecedentes: [`GUIA_COMPLETA_MODULO_INTEGRACIONES.md`](../../arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md), [`GUIA_COMPLETA_MODULO_AGENTES.md`](../../arquitectura/GUIA_COMPLETA_MODULO_AGENTES.md), [`GUIA_COMPLETA_MODULO_SENALES.md`](../../arquitectura/GUIA_COMPLETA_MODULO_SENALES.md). Anterior: [03_integraciones_fuentes_credenciales.md](03_integraciones_fuentes_credenciales.md). Relacionados: [../06_WAZUH.md](../06_WAZUH.md), [../07_GATEWAY_SMTP.md](../07_GATEWAY_SMTP.md), [../10_RIESGOS_INCIDENTES_NOTIFICACIONES.md](../10_RIESGOS_INCIDENTES_NOTIFICACIONES.md), [../05_BASE_DE_DATOS.md](../05_BASE_DE_DATOS.md).

Rutas base: `backend/src/main/java/com/incidesec/backend/` (`integraciones/`, `agentes/`, `senales/`) y `backend/src/test/java/com/incidesec/backend/`.

## 1. Propósito

Describe cómo un hecho técnico externo (una alerta de Wazuh, un evento del gateway de correo o un evento de una API) se convierte en una **señal** pendiente, de forma idempotente y atribuida a la organización correcta, y cómo una persona la revisa y la **asocia a un incidente**. Principio central: **una señal no es un incidente**; nunca se convierte en uno automáticamente, y el nivel Wazuh no es el riesgo P×I de IncideSec (ese lo calcula el módulo `riesgos`).

## 2. Arquitectura

Tres vías de entrada comparten un mismo núcleo (`IngestaService.procesarLote`):

| Vía | Dirección | Clase de entrada | Autenticación |
|---|---|---|---|
| API genérica | Push | `POST /api/ingesta/eventos` | Clave de API de fuente tipo `API` |
| Correo | Push | `POST /api/ingesta/correo` | Clave de API de fuente tipo `CORREO` |
| Wazuh | Pull | `WazuhPullService.sondear` | Sesión de ADMIN (manual) o sistema (programado) |

```mermaid
flowchart TD
    subgraph Entrada
      A1[IngestaController.eventos] --> IS[IngestaService.ingerir]
      A2[IngestaController.correo] --> CIS[CorreoIngestaService.ingerir]
      A3[FuenteController.sondear] --> WPS[WazuhPullService.sondear]
      A4[SondeoWazuhProgramado.revisar] --> WPS2[WazuhPullService.sondearProgramadas]
      WPS2 --> WPS
    end
    IS --> PL[IngestaService.procesarLote]
    CIS --> PL
    WPS --> PL
    IS --> NS[NormalizadorSenal.normalizar]
    CIS --> CN[CorreoNormalizador.normalizar]
    WPS --> WN[WazuhNormalizador.normalizar]
    PL --> IR[IngestaRepositorio.insertarSiNueva]
    IR --> TS[(senales)]
    CIS --> CR[CorreoRepositorio]
    CR --> TC[(senales_correo, adjuntos_correo)]
    WPS --> IR2[IngestaRepositorio.insertarWazuh]
    IR2 --> TW[(senales_wazuh)]
    PL --> EI[(ejecuciones_ingesta)]
    TS --> SC[SenalController]
    SC --> SS[SenalService.asociar]
    SS --> SR[SenalRepositorio]
    SR --> TI[(incidente_senal)]
```

## 3. Estructura de carpetas

```
integraciones/servicio/  WazuhPullService  SondeoWazuhProgramado  WazuhNormalizador  NormalizadorSenal
                         IngestaService  CorreoIngestaService  CorreoNormalizador
                         VinculacionWazuh  AsignacionesWazuh  OperacionesWazuh
integraciones/repositorio/ IngestaRepositorio  CorreoRepositorio  FuenteRepositorio
integraciones/web/       IngestaController      web/dto/ IngestaDtos  CorreoDtos  FuentesDtos
agentes/                 web/AgenteController  web/dto/AgenteDtos  servicio/AgenteService  repositorio/AgenteRepositorio
senales/                 web/SenalController   web/dto/SenalDtos    servicio/SenalService  repositorio/SenalRepositorio
```
Ni `agentes` ni `senales` tienen carpeta `entidad`: usan `JdbcTemplate` y `record` de proyección (a diferencia del resumen de `CLAUDE.md`, que describe la estructura general).

## 4. Archivos relevantes (clase por clase)

### 4.1 `IngestaController`
- **Archivo**: `integraciones/web/IngestaController.java`, `@RequestMapping("/api/ingesta", consumes = application/json)`.
- **Endpoints**: `POST /api/ingesta/eventos` (`LoteRequest`) y `POST /api/ingesta/correo` (`LoteCorreoRequest`). Salida `IngestaResponse`.
- **Seguridad**: protegido por la cadena del colector (`ColectorSecurityConfig`, ver doc. 03), no por `@PreAuthorize` de usuario: el principal es `ContextoColector`. Ningún DTO lleva organización ni fuente.
- **Dependencias**: `IngestaService`, `CorreoIngestaService`.
- **Pruebas**: `IngestaIT` (13), `ColectorIngestaIT` (12), `CorreoIngestaIT` (10). **Estado**: implementado y probado.
- No existe endpoint de entrada para Wazuh: es PULL.

### 4.2 DTO de ingesta (`IngestaDtos`, `CorreoDtos`)
- `LoteRequest(idempotenciaClave ≤180, eventos 1..100)` con `EventoEntrada(identificadorExterno, titulo, descripcion, fechaEvento, severidadTecnica, metadatos JsonNode)`. `MAX_EVENTOS = 100`.
- `LoteCorreoRequest` con `EventoCorreo` (cola y sesión SMTP, `messageId`, remitente, destinatario, asunto, `fase` FILTRADO|ENTREGA, resultados SPF/DKIM/DMARC, `puntuacionRspamd`, símbolos, `accionRspamd`, `accionSmtp`, `codigoRespuestaSmtp`, `estadoRelay`, adjuntos solo con metadatos). Rspamd propone, el SMTP ejecuta y el relay informa: son campos distintos y nunca se infieren entre sí. No se transporta cuerpo ni contenido de adjuntos.
- Respuesta `IngestaResponse(ejecucionId, correlacionId, estado, repetida, recibidos, registrados, duplicados, fallidos, resultados[])`, con `ResultadoEvento(indice, REGISTRADA|DUPLICADA|RECHAZADA, motivo)`; `motivo` es un **código fijo**, nunca el dato recibido.
- Los eventos no se validan con Bean Validation: cada uno se acepta o rechaza por separado (ingesta parcial).

### 4.3 `IngestaService` (núcleo y deduplicación)
- **Archivo**: `integraciones/servicio/IngestaService.java`.
- **Métodos**: `ingerir(ContextoFuente, LoteRequest)` (solo fuentes `API`); `procesarLote(ctx, tipoEsperado, idempotenciaClave, eventos, Procesador<T>)` (núcleo reutilizado por correo y Wazuh).
- **Flujo de `procesarLote`** (una transacción por lote):
  1. Comprobar en BD (`FuenteRepositorio.compartir`, `FOR SHARE`) que la fuente existe en la organización, está **activa** y es del tipo esperado; si no, 403 `FUENTE_NO_AUTORIZADA` con mensaje único (no revela cuál caso).
  2. Validar tamaño (1..100) y formato de `idempotenciaClave` (`[A-Za-z0-9_.:-]{1,180}`).
  3. `IngestaRepositorio.iniciar`: `INSERT … ON CONFLICT DO NOTHING` sobre el índice único de idempotencia. Si ya existía, se devuelve el resultado guardado con `repetida=true` sin reprocesar.
  4. Procesar cada evento; un `Rechazo` cuenta como fallido y los demás siguen.
  5. Estado: `COMPLETADA` (0 fallidos), `PARCIAL` (hay válidos y fallidos), `FALLIDA`; `finalizar` y auditoría `INGESTA_REGISTRADA` (conteos, sin contenido).
- **Deduplicación**: identidad de la señal = `(organizacion_id, fuente_tipo, fuente_clave, identificador_externo)`, índice único parcial `ux_senales_externas`; `insertarSiNueva` usa `ON CONFLICT … DO NOTHING`, atómico también con lotes concurrentes. Un error inesperado revierte todo el lote para que el emisor reintente sin riesgo.
- **Pruebas**: `IngestaIT`, `ColectorIngestaIT`. **Estado**: implementado y probado.

### 4.4 `NormalizadorSenal`
- **Archivo**: `integraciones/servicio/NormalizadorSenal.java` (estática, sin BD).
- **`normalizar(EventoEntrada, Clock)`** → `Normalizada(identificadorExterno, titulo, descripcion, fechaEvento, severidadTecnica, payloadJson, hashOrigen)`.
- **Códigos de rechazo**: `EVENTO_VACIO`, `SIN_IDENTIFICADOR`, `IDENTIFICADOR_INVALIDO` (≤255, sin control), `TITULO_INVALIDO` (≤250), `DESCRIPCION_INVALIDA` (≤8000), `FECHA_INVALIDA` (≥2000-01-01 y no más de 24 h en el futuro), `SEVERIDAD_INVALIDA` (0..100), `METADATOS_INVALIDOS`, `METADATOS_DEMASIADO_GRANDES` (16 KiB), `METADATOS_DEMASIADO_ANIDADOS` (>5 niveles).
- **Redacción**: valores bajo nombres con apariencia de secreto (`ClavesSecretas.parece`) se sustituyen por `[REDACTADO]`; el evento se conserva.
- **Hash**: SHA-256 de `id, título, fecha, payload`; es una huella de integridad, **no** la clave de deduplicación.
- **Pruebas**: `NormalizadorSenalTest` (5). **Estado**: implementado y probado.

### 4.5 `CorreoIngestaService` y `CorreoNormalizador`
- **Archivos**: `integraciones/servicio/CorreoIngestaService.java`, `CorreoNormalizador.java`; repositorio `CorreoRepositorio`.
- **Responsabilidad**: registrar señales de correo del colector Postfix/Rspamd. IncideSec **documenta** lo que el gateway hizo; no decide el tratamiento SMTP. Solo fuentes `CORREO`.
- **`CorreoIngestaService.ingerir`**: reutiliza `procesarLote("CORREO", …)`; por evento: `CorreoNormalizador.normalizar` → `verificarCorrelacion` → `IngestaRepositorio.insertarSiNueva` → `CorreoRepositorio.insertarExtension` (tabla `senales_correo`) → `insertarAdjunto` por adjunto (`adjuntos_correo`, solo metadatos), todo en la misma transacción.
- **Reglas de honestidad** (`CorreoNormalizador`): la acción SMTP no se deduce de Rspamd (ausente = `DESCONOCIDA`); un mensaje rechazado, descartado o retenido no puede tener relay; `ENTREGADO` exige `ENTREGAR` o `ADVERTIR`; el código SMTP debe ser coherente (RECHAZAR 5xx, DIFERIR 4xx, resto 2xx). Identidad = clave de fuente + cola o sesión SMTP + huella del destinatario + fase + hora del log (Postfix reutiliza colas y una cola tiene varios destinatarios). Códigos de rechazo incluyen `FASE_INVALIDA`, `ACCION_SMTP_INVALIDA`, `ACCION_RSPAMD_INVALIDA`, `ESTADO_RELAY_INVALIDO`, `RELAY_INCONSISTENTE`, `CODIGO_INCONSISTENTE`, `DEMASIADOS_SIMBOLOS`, `DEMASIADOS_ADJUNTOS`, `ADJUNTO_INVALIDO`, `MESSAGE_ID_INVALIDO`, `REFERENCIA_LOG_INVALIDA`.
- **Correlación** (`verificarCorrelacion`): un evento de `ENTREGA` solo es creíble si ya se registró el `FILTRADO` de esa cola y destinatario (`SIN_FILTRADO_PREVIO`) y no contradice un `RECHAZAR`/`DESCARTAR` previo (`CONTRADICE_FILTRADO`).
- **Duplicado con contenido distinto**: si el identificador existe pero el hash difiere, se rechaza con `CONFLICTO_IDENTIDAD`; nunca se sobrescribe la señal original.
- **Pruebas**: `CorreoNormalizadorTest` (12), `CorreoIngestaIT` (10). **Estado**: implementado y probado (contrato vigente; integración real con gateway: doc. 07).

- **Contenido bajo demanda de un retenido (2026-11-17, sin commit; D-GW-14)**: `servicio/ContenidoCorreoService` (memoria del backend, 90 s la solicitud y 5 min el resultado; sin PostgreSQL), `web/ContenidoCorreoController`, `web/dto/ContenidoCorreoDtos`. Pruebas: `ContenidoCorreoIT` 3/3 contra `Incidesec_test`. **Estado**: implementado y probado; NO VALIDADO con Postfix real. Flujo y adaptador: doc. 07 §18.

### 4.5.1 Flujo de correo
```mermaid
sequenceDiagram
    participant G as Colector Postfix/Rspamd
    participant F as ColectorFilter
    participant C as IngestaController
    participant S as CorreoIngestaService
    participant I as IngestaService
    participant N as CorreoNormalizador
    participant R as IngestaRepositorio
    participant X as CorreoRepositorio
    G->>F: POST /api/ingesta/correo + X-Incidesec-Api-Key
    F->>C: ContextoColector
    C->>S: ingerir(contexto, LoteCorreoRequest)
    S->>I: procesarLote("CORREO", ...)
    I->>N: normalizar(EventoCorreo)
    I->>R: insertarSiNueva (senales)
    I->>X: insertarExtension y insertarAdjunto
    I-->>C: IngestaResponse
```
Lista: `IngestaController` → `LoteCorreoRequest`/`IngestaResponse` → `CorreoIngestaService` → `IngestaService.procesarLote` → `IngestaRepositorio` + `CorreoRepositorio` → `senales`, `senales_correo`, `adjuntos_correo`, `ejecuciones_ingesta`, `eventos_auditoria`.

### 4.6 `WazuhPullService` (cliente PULL)
- **Archivo**: `integraciones/servicio/WazuhPullService.java` (≈620 líneas; bean en `WazuhPullConfig`).
- **Métodos públicos**: `sondear(actor, fuenteId[, recuperarHoras])` (manual, endpoint `POST /api/integraciones/fuentes/{id}/sondear`, `FUENTES_GESTIONAR`); `sondearProgramadas()`; `inspeccionar(actor, fuenteId)` (usado por la verificación, doc. 03); `habilitado()`.
- **Interruptor**: `incidesec.integraciones.wazuh.pull-habilitado` (por defecto `false` → 503 `WAZUH_PULL_DESHABILITADO`).
- **Flujo de `sondearUnico`**:
  1. Exigir fuente `WAZUH`, modo `PULL`, activa y con endpoint (409 `FUENTE_NO_SONDEABLE`); índice según `OperacionesWazuh.INDICE`.
  2. Validar destino (`DestinoSaliente`) y resolver credencial: primero la registrada en la interfaz (V7); si existe una registrada y está revocada o ilegible, **no** se cae a la referencia del operador; si nunca hubo, se usa la referencia `env:INCIDESEC_WAZUH_CRED_*` (JSON con organización y destino que deben coincidir).
  3. Agentes: se toman los **APROBADOS** de la fuente (`AgenteRepositorio.listar`) y se filtran con `VinculacionWazuh.autorizados`. Sin agentes autorizados no se descarga ninguna alerta.
  4. Barrido de **solape/recuperación** `[cursor − max(10 min, recuperarHoras), cursor]` (excluye ids ya vistos; no mueve el cursor), luego barrido de **avance** con `search_after` sobre `(timestamp, id)` desde el cursor guardado en `ejecuciones_ingesta.cursor_final` (ventana inicial 24 h; el cursor solo avanza).
  5. Cada página (100) pasa por `IngestaService.procesarLote("WAZUH", …)`; `guardar` normaliza con `WazuhNormalizador`, **rechaza `AGENTE_NO_APROBADO`** aunque el filtro del Indexer ya filtre (el filtro remoto no es frontera de confianza), inserta en `senales` y `senales_wazuh`, y detecta `CONFLICTO_IDENTIDAD`.
  6. Tras cada página de avance se fija el cursor (`IngestaRepositorio.fijarCursor`); si algo falla entre ambos pasos, la página se relee y la deduplicación la absorbe.
  7. Opcional: Manager API (`managerUrl`) actualiza el estado de conexión de agentes ya aprobados (`AgenteRepositorio.registrarConexion`: `CONECTADO`, `DESCONECTADO`, `NUNCA_CONECTADO`, `DESCONOCIDO`).
  8. Auditoría `WAZUH_SONDEO` (conteos) o `WAZUH_SONDEO_FALLIDO` (código); error remoto → 502 `WAZUH_NO_DISPONIBLE` genérico.
- **Límites**: 10 páginas por sondeo (50 en recuperación, máx. 72 h), presupuesto de 120 s (`hayMas=true` si queda trabajo), exclusión en memoria por fuente (409 `SONDEO_EN_CURSO`).
- **Sondeo programado**: `sondearProgramadas` recorre `FuenteRepositorio.wazuhProgramables`; `vencida` calcula la espera como el intervalo de la fuente duplicado por cada fallo seguido (tope 24 h o el intervalo si es mayor); actúa como el sistema (`actor_id` NULL, `SONDEO_PROGRAMADO`); una fuente que falla no detiene las demás.
- **Pruebas**: `WazuhPullIT` (9), `MultiempresaWazuhIT` (5), `VerificacionWazuhIT` (7), con `SimuladorWazuh` (simulador, no Wazuh real). **Estado**: implementado y probado contra simulador; validación con Wazuh real del laboratorio: ver [../06_WAZUH.md](../06_WAZUH.md).

### 4.6.1 `SondeoWazuhProgramado`
- **Archivo**: `integraciones/servicio/SondeoWazuhProgramado.java` (clase de paquete, `@Component`).
- `@ConditionalOnProperty("incidesec.integraciones.wazuh.sondeo-automatico", matchIfMissing = true)` y `@Scheduled(fixedDelay)` con `…sondeo-automatico-revision-ms` (120 000 ms por defecto). `fixedDelay` evita solapamiento consigo mismo. Delega en `WazuhPullService.sondearProgramadas()`, que a su vez devuelve 0 si el cliente PULL no está habilitado. El comentario del código declara que asume **una sola instancia** (con réplicas haría falta `pg_try_advisory_lock`).
- **Pruebas**: cobertura indirecta en `WazuhPullIT`; no se encontró una prueba dedicada de la clase planificadora (no verificado más allá de la búsqueda de nombres).

### 4.7 `WazuhNormalizador`
- **Archivo**: `integraciones/servicio/WazuhNormalizador.java`.
- **`normalizar(JsonNode alerta, String indexerDocumentoId, Clock)`** → `Alerta` (alertaId, reglaId, nivel, agenteId, agenteNombre, eventoWindowsId, canalWindows, amenazaDefender, ipOrigen, fecha, título, descripción, severidadTecnica, detalleJson, hash).
- **Reglas**: exige `id`, `rule.id` y `agent.id` (códigos `SIN_IDENTIFICADOR`, `REGLA_INVALIDA`, `AGENTE_INVALIDO`); nivel 0..15 entero exacto (`NIVEL_INVALIDO`); `severidadTecnica = round(nivel*100/15)`, que **no es el riesgo de IncideSec**; solo extrae de Windows Defender la amenaza y la severidad; IP solo como literal válida (IPv4 sin ceros a la izquierda); **nunca** conserva `full_log` ni el documento completo, solo un detalle acotado (≤20 grupos, decoder, location, manager). La organización no sale de la alerta.
- **Pruebas**: `WazuhNormalizadorTest` (15). **Estado**: implementado y probado.

### 4.8 `VinculacionWazuh` y `AsignacionesWazuh`
- **Archivos**: `integraciones/servicio/VinculacionWazuh.java`, `AsignacionesWazuh.java` (beans en `WazuhPullConfig`).
- **`AsignacionesWazuh`**: asignación **administrativa** de agentes a organizaciones, definida por el operador en `incidesec.integraciones.wazuh.asignaciones` (variable `INCIDESEC_WAZUH_ASIGNACIONES`), formato `uuid-org@host:puerto=001|002`; `=*` confirma una instancia como **dedicada** a esa organización. Un mismo agente de una instancia solo puede ir a una organización; contradicciones abortan el arranque. Identidad de agente = (instancia `host:puerto`, id de agente). Método `instancia(url)` normaliza host:puerto (443 por defecto).
- **`VinculacionWazuh.estado(org, fuente)`**: `SIN_ENDPOINT`, `COMPARTIDA`, `DEDICADA_SIN_VERIFICAR`, `CONFLICTO`, `DEDICADA_SIN_CONFIRMAR`, `DEDICADA_VERIFICADA`. Una instancia DEDICADA exige: modalidad declarada, verificación de solo lectura (`cluster_uuid`) registrada por el servidor, y **confirmación del operador** (SUPERADMIN o `=*`), sin que otra organización haya demostrado acceso a la misma instancia. Poseer una credencial válida no prueba propiedad. `autorizado` y `autorizados` deciden qué agentes pueden importarse.
- **Pruebas**: `AsignacionesWazuhTest` (2), `MultiempresaWazuhIT` (5). **Estado**: implementado y probado. La confirmación desde la interfaz del SUPERADMIN (V6) pertenece al módulo plataforma (ver [../04_SEGURIDAD.md](../04_SEGURIDAD.md)).

### 4.9 `AgenteController`, `AgenteService`, `AgenteRepositorio` (paquete `agentes`)
- **Endpoints** (`/api/integraciones/agentes-wazuh`): `GET /` (filtros `estado`, `fuenteId`, `pagina`, `tamano`), `GET /{id}` → `PERM_AGENTES_LEER`; `POST /` (201) y `PUT /{id}/activo` → `PERM_AGENTES_SOLICITAR`; `POST /{id}/aprobar`, `/rechazar`, `/revocar` → `PERM_AGENTES_APROBAR`.
- **DTO** (`AgenteDtos`): `SolicitarRequest(fuenteId, nombreEquipo, wazuhAgentId opcional, activoId)`, `AprobarRequest(passwordActual, wazuhAgentId)`, `RechazarRequest(motivo)`, `RevocarRequest(passwordActual, motivo)`, `ActivoRequest(activoId)`, `AgenteResponse`. Ninguno lleva organización ni claves de inscripción.
- **Ciclo**: `SOLICITADO → APROBADO | RECHAZADO`; `APROBADO → REVOCADO`. Aprobar y revocar **reautentican** y se auditan con responsable (`AGENTE_SOLICITADO/APROBADO/RECHAZADO/REVOCADO/ACTIVO_ASOCIADO`). Un solo administrador puede aprobar.
- **Regla A1** (`exigirAsignado`): solo se solicita o aprueba un agente que el operador asignó a la organización en esa instancia (o instancia dedicada verificada), y la misma identidad (instancia+agente) no puede estar vigente en dos fuentes; bloquea la identidad y la instancia para evitar condiciones de carrera; error genérico 409 `AGENTE_NO_ASIGNADO` (no revela dueño).
- **Disponibilidad**: si la tabla `agentes_wazuh` no existe, todo responde 503 `AGENTES_NO_DISPONIBLE` (`AgenteRepositorio.disponible`).
- **Persistencia**: `agentes_wazuh` (V5, `backend/sql/propuestas/V5__agentes_wazuh.sql`); lecturas de `activos` y `fuentes_integracion`. Optimista con columna `version`.
- **Pruebas**: `AgenteServiceTest` (9), `AgentesIT` (6), `AgentesWazuhMigracionIT`. **Estado**: implementado y probado. Guía: [`GUIA_COMPLETA_MODULO_AGENTES.md`](../../arquitectura/GUIA_COMPLETA_MODULO_AGENTES.md).

```mermaid
sequenceDiagram
    participant U as Usuario
    participant C as AgenteController
    participant S as AgenteService
    participant V as VinculacionWazuh
    participant R as AgenteRepositorio
    U->>C: POST /api/integraciones/agentes-wazuh (SolicitarRequest)
    C->>S: solicitar(actor, req)
    S->>V: autorizado(org, fuente, agenteId)
    S->>R: insertar (SOLICITADO)
    U->>C: POST /{id}/aprobar (AprobarRequest)
    C->>S: aprobar(actor, id, password, agenteId)
    S->>R: bloquear, aprobar (APROBADO)
```
Lista: `AgenteController` → `AgenteDtos` → `AgenteService` (+`VinculacionWazuh`, `PoliticaAutenticacionService`) → `AgenteRepositorio` → `agentes_wazuh`.

### 4.10 `SenalController`, `SenalService`, `SenalRepositorio` (paquete `senales`)
- **Endpoints** (`/api`): `GET /senales`, `GET /senales/{id}`, `GET /senales/{id}/asociaciones` (`SENALES_LEER`); `POST /senales/{id}/revisar|descartar|falso-positivo|reabrir` (`SENALES_REVISAR`); `POST /senales/{id}/asociaciones` (201) y `POST /senales/{id}/asociaciones/{incidenteId}/desasociar` (`SENALES_ASOCIAR` **y** `INCIDENTES_LEER` **y** `INCIDENTES_SEGUIMIENTO`); `GET /incidentes/{incidenteId}/senales` (`SENALES_LEER` y `INCIDENTES_LEER`).
- **Contenido sensible**: sin `SENALES_LEER_CONTENIDO` se omiten `identificadorExterno`, `descripcion`, `payload` y datos de extensión; sin `INCIDENTES_LEER` la asociación solo muestra el id del incidente.
- **DTO** (`SenalDtos`): `MotivoRequest`, `RevisarRequest`, `AsociarRequest(incidenteId, motivo)`, `SenalResumen`, `SenalDetalle`, `Asociacion`, `SenalDeIncidente`, `AdjuntoMeta`, `EventoHistorial`. Motivos ≤1000 con patrón sin caracteres de control.
- **Máquina de estados** (`SenalService`): `PENDIENTE → REVISADA | DESCARTADA | FALSO_POSITIVO`; `REVISADA → DESCARTADA | FALSO_POSITIVO`; `DESCARTADA | FALSO_POSITIVO → PENDIENTE` (reabrir, con motivo); `ASOCIADA` lo fija la asociación y no cambia por revisar/descartar (409 `SENAL_ASOCIADA`).
- **`asociar`**: bloquea la señal (`FOR UPDATE`) y el incidente (`FOR SHARE`); la señal no puede estar `DESCARTADA`/`FALSO_POSITIVO` (409 `ESTADO_INVALIDO`); el incidente no puede estar en estado final (409 `INCIDENTE_FINAL`, usa `EstadoIncidente` del módulo incidentes); inserta en `incidente_senal`; repetir → 409 `SENAL_YA_ASOCIADA`; la señal pasa a `ASOCIADA`; audita `SENAL_ASOCIADA` en señal e incidente. Una señal puede asociarse a varios incidentes. **`desasociar`**: elimina la fila de `incidente_senal`, conserva el historial en `eventos_auditoria` (append-only) y si no quedan asociaciones vuelve a `PENDIENTE`.
- **Filtros de listado**: `fuenteTipo` (CORREO|WAZUH|MANUAL|API), `fuenteClave`, `estado`, `desde`/`hasta`, `severidadMin/Max` (0..100), `q` (≤100, comodines `LIKE` escapados), paginación (tamaño ≤100, página ≤1000), 400 `FILTRO_INVALIDO`.
- **Persistencia**: `senales`, `senales_correo`, `senales_wazuh`, `adjuntos_correo`, `incidente_senal`, `incidentes` (lectura), `eventos_auditoria` (historial). Todas las consultas filtran por `organizacion_id` de la sesión; recurso ajeno = 404.
- **Pruebas**: `SenalesIT` (14). No hay `*Test` unitario de `SenalService` (verificado por listado de archivos). **Estado**: implementado y probado (integración).

```mermaid
sequenceDiagram
    participant U as Analista
    participant C as SenalController
    participant S as SenalService
    participant R as SenalRepositorio
    participant A as AuditoriaService
    U->>C: POST /api/senales/{id}/asociaciones (AsociarRequest)
    C->>S: asociar(actor, senalId, incidenteId, motivo)
    S->>R: bloquear(senal) y incidente (FOR SHARE)
    S->>R: asociar (incidente_senal)
    S->>R: cambiarEstado ASOCIADA
    S->>A: registrarDetalle SENAL_ASOCIADA (senal e incidente)
    S-->>C: SenalResumen
```
Lista: `SenalController` → `AsociarRequest`/`SenalResumen` → `SenalService` → `SenalRepositorio` → `senales`, `incidente_senal`, `incidentes`, `eventos_auditoria`.

## 5. Responsabilidades

| Clase | Responsabilidad única |
|---|---|
| `IngestaController` | Recibir lotes autenticados por colector |
| `IngestaService` | Autorizar fuente, idempotencia de lote, dedup, estado de ejecución |
| `*Normalizador` | Convertir y validar, sin BD ni red |
| `WazuhPullService` | Consultar Wazuh y entregar páginas al núcleo |
| `VinculacionWazuh`/`AsignacionesWazuh` | Decidir qué agentes pertenecen a qué organización |
| `AgenteService` | Ciclo de vida de la aprobación del agente |
| `SenalService` | Revisión humana y asociación a incidentes |

## 6. Flujo entre clases: alerta Wazuh → señal → incidente

```mermaid
flowchart TD
    W[Wazuh Indexer] -->|POST _search| WPS[WazuhPullService.barrer]
    WPS --> WN[WazuhNormalizador.normalizar]
    WPS --> PL[IngestaService.procesarLote]
    PL --> CH{agente APROBADO y autorizado}
    CH -->|no| RZ[Rechazo AGENTE_NO_APROBADO]
    CH -->|si| DD{insertarSiNueva}
    DD -->|conflicto de indice| HS{mismo hash}
    HS -->|si| DUP[DUPLICADA]
    HS -->|no| CF[Rechazo CONFLICTO_IDENTIDAD]
    DD -->|nueva| SG[(senales PENDIENTE)]
    SG --> SW[(senales_wazuh)]
    PL --> EJ[(ejecuciones_ingesta + cursor)]
    SG --> UI[SenalController.listar]
    UI --> REV[SenalService.revisar]
    REV --> AS[SenalService.asociar]
    AS --> IS[(incidente_senal)]
```
Descripción: el sondeo lee páginas del Indexer filtradas por agentes aprobados; cada alerta se normaliza (nivel Wazuh escalado a 0..100) y solo se acepta si su agente está aprobado y autorizado para esta fuente. La unicidad `(organización, WAZUH, clave de fuente, id de alerta)` evita duplicados; un mismo id con contenido distinto se informa como conflicto. La señal nace `PENDIENTE`. Un humano la revisa y, con motivo, la asocia a un incidente; ese vínculo es el único puente entre señal e incidente.

Lista exacta: `FuenteController.sondear` (o `SondeoWazuhProgramado`) → `SondeoResponse` → `WazuhPullService` → `WazuhNormalizador` → `IngestaService.procesarLote` → `IngestaRepositorio` → `senales`, `senales_wazuh`, `ejecuciones_ingesta`; luego `SenalController` → `AsociarRequest` → `SenalService` → `SenalRepositorio` → `incidente_senal`.

## 7. Flujo de datos

Alerta JSON (Indexer) → `WazuhNormalizador.Alerta` (subconjunto técnico, sin `full_log`) → fila `senales` (título, descripción, severidad técnica 0..100, `hash_origen`, `payload_original` acotado) + `senales_wazuh` (regla, nivel, agente, evento Windows, amenaza Defender, IP). Correo: `EventoCorreo` → `senales` + `senales_correo` + `adjuntos_correo`. API: `EventoEntrada` → `senales` con metadatos redactados.

## 8. Dependencias

`seguridad` (auditoría, reautenticación, `ApiException`, `UsuarioAutenticado`, `Dtos.PaginaResponse`), `incidentes` (`EstadoIncidente`), `integraciones` ↔ `agentes` (el sondeo lee agentes aprobados; el servicio de agentes consulta `FuenteRepositorio` y `VinculacionWazuh`), `riesgos` (no depende de señales para el cálculo; ver doc. 10).

## 9. Validaciones

Ver 4.4, 4.5, 4.7 (normalizadores), 4.3 (lote e idempotencia), 4.9 (DTO de agentes: `wazuhAgentId` `[A-Za-z0-9._-]*` ≤100; motivos ≤1000), 4.10 (filtros y motivos).

## 10. Seguridad

- Permisos: `SENALES_LEER`, `SENALES_LEER_CONTENIDO`, `SENALES_REVISAR`, `SENALES_ASOCIAR`, `AGENTES_LEER`, `AGENTES_SOLICITAR`, `AGENTES_APROBAR`, `FUENTES_GESTIONAR` (sondeo manual), más `INCIDENTES_LEER` e `INCIDENTES_SEGUIMIENTO` para asociar.
- Aislamiento: la organización sale de la sesión o de la credencial del colector, nunca del cuerpo ni de la alerta.
- Mensajes de rechazo con códigos fijos; sin eco del dato recibido; errores de destino y de Wazuh genéricos.
- Atribución por agente aprobado + asignación del operador (A1), con falla cerrada en conflicto.

## 11. Persistencia

| Tabla | Escribe | Observación |
|---|---|---|
| `senales` | `IngestaRepositorio`, `SenalRepositorio` (estado) | Índice único `ux_senales_externas` |
| `senales_wazuh` / `senales_correo` / `adjuntos_correo` | `IngestaRepositorio` / `CorreoRepositorio` | Extensiones 1:1 y adjuntos (metadatos) |
| `ejecuciones_ingesta` | `IngestaRepositorio` | Idempotencia, cursor, conteos; índice `ux_ingestas_idempotencia` |
| `incidente_senal` | `SenalRepositorio` | N:M, PK `(organizacion_id, incidente_id, senal_id)` |
| `agentes_wazuh` | `AgenteRepositorio` | V5 (propuesta, aplicada en `Incidesec_test`) |
| `eventos_auditoria` | `AuditoriaService` | Historial y auditoría |

## 12. Pruebas

Unitarias: `NormalizadorSenalTest`, `WazuhNormalizadorTest`, `CorreoNormalizadorTest`, `AsignacionesWazuhTest`, `AgenteServiceTest`.
Integración: `IngestaIT`, `ColectorIngestaIT`, `CorreoIngestaIT`, `WazuhPullIT`, `MultiempresaWazuhIT`, `VerificacionWazuhIT`, `AgentesIT`, `AgentesWazuhMigracionIT`, `SenalesIT`.
Los números de pruebas por clase son los de anotaciones `@Test`/`@ParameterizedTest` contadas en el código, no resultados de ejecución. No se re-ejecutó nada para este documento.

## 13. Estado real

| Elemento | Implementado | Probado | Validado con sistema real |
|---|---|---|---|
| Ingesta API y dedup | Sí | Sí | Laboratorio |
| Ingesta de correo | Sí | Sí | Ver doc. 07 |
| Sondeo Wazuh manual y programado | Sí | Contra simulador | Ver doc. 06 |
| Agentes y asignación | Sí | Sí | Laboratorio |
| Bandeja y asociación de señales | Sí | Sí (IT) | Laboratorio |

## 14. Limitaciones

- Exclusión de sondeos y limitador en memoria: una sola instancia del backend.
- Recuperación: más de 5000 alertas en la ventana de recuperación no se completan repitiendo; más de 10 000 ids vistos degradan la exclusión (comentarios `shortcut` en el código).
- La asignación de agentes depende de configuración del operador (variable de entorno) y de la confirmación del SUPERADMIN.
- Sin prueba unitaria dedicada de `SenalService` ni de `SondeoWazuhProgramado`.

## 15. Próximos pasos

Cursor propio de recuperación; bloqueo `pg_try_advisory_lock` si se despliegan réplicas; pruebas unitarias de `SenalService` y del planificador; automatizar la creación de incidentes **asistida** (sugerida, no automática) sigue fuera de alcance.
