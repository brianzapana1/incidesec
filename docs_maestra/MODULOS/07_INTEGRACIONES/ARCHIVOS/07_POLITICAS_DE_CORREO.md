# 07_INTEGRACIONES — Políticas de correo y su despliegue al gateway

> Código (74 métodos y constructores explícitos):
> - `servicio/PoliticaCorreoValidador.java` (188 líneas, 1 tipo, 15);
> - `servicio/PoliticaCorreoSimulador.java` (140 líneas, 4 tipos, 11);
> - `repositorio/PoliticaCorreoRepositorio.java` (153 líneas, 3 tipos, 15);
> - `servicio/PoliticaCorreoService.java` (292 líneas, 1 tipo, 21);
> - `web/PoliticaCorreoController.java` (91 líneas, 1 tipo, 9);
> - `web/GatewayPoliticasController.java` (47 líneas, 1 tipo, 3).
>
> Tablas `politicas_correo` y `despliegues_politica_correo` (V1, sin cambios de esquema). Verificado el 2026-11-24 en `198693f`. Plantilla A–J: ver `01_CONFIGURACION_Y_CADENA_DEL_COLECTOR.md`.

**Modelo (D-GW-05).**
- IncideSec es la **fuente de verdad** de las reglas de la organización.
- El gateway las **tira** con su clave `POLITICAS`, comprueba la huella SHA-256, las instala en Rspamd (`gateway/rspamd/incidesec_politicas.lua`, fuera de este bloque) y **confirma el resultado real**.
- **Sin confirmación, nada figura como aplicado.**
- Las políticas actúan sobre correo **ya recibido** (Rspamd, al final de `DATA`); no tocan las restricciones de relay de Postfix.

```mermaid
stateDiagram-v2
  [*] --> BORRADOR: crear
  BORRADOR --> BORRADOR: actualizar (versión + 1)
  BORRADOR --> PENDIENTE: publicar (despliegue PUBLICAR)
  PENDIENTE --> APLICADA: gateway CONFIRMADO con la misma huella
  PENDIENTE --> ERROR: gateway FALLIDO o HASH_DISTINTO
  APLICADA --> BORRADOR: actualizar (sigue vigente la versión confirmada)
  APLICADA --> PENDIENTE: desactivar (despliegue DESACTIVAR)
  BORRADOR --> INACTIVA: desactivar sin versión vigente
  PENDIENTE --> INACTIVA: gateway confirma DESACTIVAR
```

Un despliegue en curso (`SOLICITADO` o `EN_PROCESO`) **bloquea** nuevas ediciones de esa política.

## 1. `PoliticaCorreoValidador` (`final`, sin BD, líneas 26–188)

### 1.0 La clase

- **A.** `ACCIONES = {ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR}`; `MAX_LISTA = 50`; patrones `CODIGO`, `CONTROL`, `REMITENTE` (dirección completa o `@dominio`), `SIMBOLO = [A-Z0-9_]{1,100}` y `SHA256`. `LISTAS` define el validador de cada condición: `dominiosDestino`, `remitentes`, `simbolos`, `spf`, `dkim`, `dmarc` y `adjuntosSha256`. Mapeadores `JSON` y `EXACTO` (`USE_BIG_DECIMAL_FOR_FLOATS`).
- **B.** Reglas de una política con un **esquema cerrado**: lo que el gateway no sabe evaluar no se acepta.
- **H.** Semántica: todas las claves presentes deben cumplirse (Y); dentro de una lista basta un valor (O). Las condiciones se guardan en **forma canónica** (claves y listas ordenadas, sin duplicados) para que la huella publicada sea estable.

| Elemento (líneas) | Resumen |
|---|---|
| `private PoliticaCorreoValidador()` (47–48) | Impide instanciar |
| `static ApiException invalida(String)` (50–52) | 400 `POLITICA_CORREO_INVALIDA` |
| `private static String valida(String, Pattern, int tope)` (54–57) | Longitud y patrón |
| `private static String resultado(String)` (59–63) | SPF/DKIM/DMARC en mayúsculas, dentro de `CorreoNormalizador.RESULTADOS` |
| `static String codigo(String)` (65–69) | `[A-Za-z0-9][A-Za-z0-9_.-]{0,79}`. **No cambia** después de crear: identifica la regla en el gateway y en la auditoría |
| `static String nombre(String)` (71–75) | 1 a 160 caracteres, sin control |
| `static String descripcion(String)` (78–83) | Opcional, ≤ 2000, sin control salvo `\n` |
| `static int prioridad(Integer)` (85–88) | De 1 a 100 000 |
| `static String accion(String)` (90–94) | En mayúsculas, dentro de `ACCIONES` |
| `static JsonNode leer(String)` (147–149) | Lee condiciones guardadas conservando los decimales exactos |
| `static String canonica(String)` (168–170) | JSON con claves ordenadas en todos los niveles, sin espacios y con decimales exactos |
| `private static JsonNode ordenar(JsonNode)` (174–187) | Recursivo: objetos con claves ordenadas (`TreeMap`); los arreglos conservan su orden |

### 1.1 `static ObjectNode condiciones(JsonNode n)` (líneas 97–133)

- **D.**
  1. Debe ser objeto.
  2. `puntuacionMinima`: numérica, \|p\| ≤ 1000, con 3 decimales.
  3. Cualquier otra clave debe estar en `LISTAS` (si no, 400 con el nombre, o `?` si es largo o tiene control). Su valor debe ser un arreglo de 1 a 50 textos; cada uno se valida y se normaliza, y el conjunto se ordena y se deduplica (`TreeSet`).
  4. Al menos **una** condición: una política sin condiciones afectaría a **todo** el correo.
  5. `puntuacionMinima ≤ 0` **sola** → 400: abarcaría todo el correo. Lo detectó una auditoría con `{"puntuacionMinima":-1000}` + `RECHAZAR`.
- **I.** `PoliticaCorreoValidadorTest.lasCondicionesQuedanEnFormaCanonicaYEstable`, `elEsquemaEsCerrado`, `niTodoElCorreoNiUnaListaBlancaPorRemitenteSinDmarc`.

### 1.2 `static void coherente(String accion, JsonNode condiciones)` (líneas 139–144)

- **B.** `ENTREGAR` fuerza «sin acción» y **salta el filtro**. El remitente del sobre SMTP lo elige quien envía, así que una lista blanca por remitente exige además `dmarc = [PASS]` (auditoría del 2026-11-16, ALTO-4).
- **J.** «¿Por qué?» Sin DMARC, cualquiera que falsificara el remitente de un proveedor de la lista blanca saltaría todos los filtros.

### 1.3 `static String configuracion(UUID politicaId, String codigo, int version, int prioridad, String accion, boolean activa, JsonNode condiciones)` (líneas 155–162)

- **B.** Construir el texto exacto que viaja al gateway: `{accion, activa, codigo, condiciones, politicaId, prioridad, version}` en forma canónica.
- **H.** La huella SHA-256 se calcula sobre **este texto** y el adaptador la comprueba antes de instalar. PostgreSQL **reordena** las claves de un JSONB, así que `PoliticaCorreoService.pendientes` vuelve a canonicalizar antes de enviar, para que coincida con la huella.
- **I.** `PoliticaCorreoValidadorTest.laConfiguracionPublicadaTieneOrdenFijo`.

## 2. `PoliticaCorreoSimulador` (`final`, sin BD, líneas 19–140)

### 2.0 La clase y sus records

- **A.**
  - `Mensaje(destinatarios, remitente, simbolos, puntuacion, spf, dkim, dmarc, adjuntosSha256)` (25–27);
  - `Regla(codigo, prioridad, accion, condiciones)` (29–30);
  - `Conflicto(tipo, codigo, conOtra)` (33–34), donde `tipo` es `SOMBREADA`, `REDUNDANTE` o `PRIORIDAD_IGUAL`.
- **B.** Evaluar las reglas como el Lua del gateway (función `cumple`) y detectar conflictos.
- **H.**
  - La **misma** semántica que el Lua: gana la primera por prioridad ascendente y, en empate, por código.
  - Una simulación **nunca** prueba que algo esté aplicado en Postfix/Rspamd.
  - La paridad se vigila con `src/test/resources/politicas/casos-paridad.json`. Hoy solo la ejecuta la prueba Java; contra el Lua se ejecuta a mano en Ubuntu.

### 2.1 Elementos

| Elemento (líneas) | Resumen |
|---|---|
| `private PoliticaCorreoSimulador()` (21–22) | Impide instanciar |
| `private static List<String> lista(JsonNode, String)` (36–40) | Los valores de una condición como textos |
| `private static boolean igual(String, List<String>)` (42–44) | Resultado no nulo dentro de la lista (en mayúsculas) |
| `private static String dominio(String)` (46–49) | Lo que sigue a la última `@`, en minúsculas |
| `static boolean cumple(JsonNode c, Mensaje m)` (52–79) | **Y** de todas las condiciones: puntuación ≥ mínimo (sin puntuación cuenta como 0); SPF/DKIM/DMARC en la lista; **algún** símbolo pedido; **algún** destinatario con un dominio pedido; el remitente exacto o su `@dominio`; **algún** adjunto con una huella pedida |
| `private static List<Regla> ordenadas(List<Regla>)` (81–83) | Por prioridad y después por código |
| `static List<Regla> coincidentes(List<Regla>, Mensaje)` (86–88) | Las que cumplen, en orden de evaluación; la primera es la que se aplica |
| `static Optional<Regla> primera(List<Regla>, Mensaje)` (90–92) | La ganadora. **Sin llamadores en producción** (solo `PoliticaCorreoSimuladorTest`; el servicio usa `coincidentes`; H-INT-08) |
| `static boolean implica(JsonNode b, JsonNode a)` (95–110) | `true` si **todo** mensaje que cumple `b` cumple `a`. Conservador: ante la duda, `false` (no inventa conflictos). Un remitente de `b` queda cubierto por el `@dominio` de `a` |
| `static boolean puedenCoincidir(JsonNode a, JsonNode b)` (113–123) | `false` solo si alguna clave común tiene listas sin ningún valor en común; ante la duda, `true` |
| `static List<Conflicto> conflictos(List<Regla>)` (125–139) | Para cada regla `b` y cada anterior `a`: si `a` la cubre → `REDUNDANTE` (misma acción) o `SOMBREADA` (otra acción), y basta la primera. Con la misma prioridad, otra acción y posible coincidencia → `PRIORIDAD_IGUAL` |

**A–J común:** **C/F** reglas y mensajes en memoria; listas o booleanos, sin efectos. **I** `PoliticaCorreoSimuladorTest` (9 pruebas, incluida `casosDeParidadConElLua`). **J** «¿El simulador garantiza lo que hará Rspamd?» No: garantiza lo que **la definición actual** decidiría. Además, `PoliticaCorreoService.simular` avisa si alguna política no está sincronizada con el gateway.

## 3. `PoliticaCorreoRepositorio` (`@Repository`, líneas 17–153)

### 3.0 Records

- `Politica` (20–23): `id`, `fuenteId`, `codigo`, `nombre`, `descripcion`, `prioridad`, `condiciones` (texto JSON), `accion`, `activaDeseada`, `estado`, `version`, `hash`, `aplicadaConfirmadaAt`, `versionVigente` y `updatedAt`.
  - `versionVigente` sale de una subconsulta: la versión del **último despliegue `CONFIRMADO`** si fue una publicación. Es lo que de verdad aplica el gateway.
- `Despliegue` (25–27): `id`, `politicaId`, `tipo`, `estado`, `config`, `hashNueva`, `hashAnterior`, `solicitadoPor`, `solicitadaAt`, `finalizadaAt` y `error`.

### 3.1 Métodos

| # | Método (líneas) | SQL | Uso |
|---|---|---|---|
| 1 | `PoliticaCorreoRepositorio(JdbcTemplate)` (57–59) | — | Trivial |
| 2 | `private static Instant instante(ResultSet, String)` (61–64) | `OffsetDateTime` → `Instant` | *Mappers* |
| 3 | `List<Politica> listar(org, fuenteId)` (66–69) | No borradas, `ORDER BY prioridad, lower(codigo)` | Listar, simular y conflictos |
| 4 | `Optional<Politica> porId(org, fuenteId, id)` (71–74) | De **esa** fuente y organización | — |
| 5 | `void bloquear(org, id)` (77–79) | `SELECT 1 … FOR UPDATE` | Serializa ediciones, publicaciones y confirmaciones |
| 6 | `UUID insertar(org, fuenteId, codigo, nombre, descripcion, prioridad, condiciones, accion, creadaPor)` (81–87) | `INSERT … ?::jsonb … RETURNING id` | `crear` (código duplicado → `DuplicateKeyException`) |
| 7 | `void actualizar(org, id, nombre, descripcion, prioridad, condiciones, accion)` (90–96) | `… version_politica = version_politica + 1, estado_aplicacion = 'BORRADOR'` | Lo publicado sigue vigente en el gateway hasta la próxima publicación confirmada |
| 8 | `void fijarEstado(org, id, estado, activaDeseada, hash, confirmada)` (98–104) | `hash_configuracion = coalesce(?, hash_configuracion)`; `aplicada_confirmada_at = now()` si `confirmada` | Transiciones |
| 9 | `int contarActivas(org, fuenteId)` (106–109) | `count(*) … activa_deseada AND deleted_at IS NULL` | Tope de 100 activas |
| 10 | `boolean hayEnCurso(org, politicaId)` (111–115) | `EXISTS` de un despliegue `SOLICITADO` o `EN_PROCESO` | Bloquea ediciones |
| 11 | `UUID solicitar(org, politicaId, usuario, tipo, config, hashAnterior, hashNueva)` (117–122) | `INSERT INTO despliegues_politica_correo …` | Publicar y desactivar |
| 12 | `List<Despliegue> despliegues(org, politicaId)` (124–126) | Hasta 100, el más reciente primero | Historial |
| 13 | `List<Despliegue> pendientesDeFuente(org, fuenteId)` (129–138) | `SOLICITADO`/`EN_PROCESO` de políticas de **esa** fuente, en orden, como máximo 100, `FOR UPDATE`; los `SOLICITADO` pasan a `EN_PROCESO` | Canal del gateway (un `GET` con efecto: H-INT-15) |
| 14 | `Optional<Despliegue> despliegueDeFuente(org, fuenteId, id)` (141–145) | Un despliegue de una política de **esa** fuente, `FOR UPDATE` | `resultado` |
| 15 | `void finalizar(org, id, estado, respuestaJson, referencia, error)` (147–152) | `… respuesta_gateway = ?::jsonb, referencia_gateway, error_redactado, finalizada_at` | Cierre |

**A–J común:** **H** toda consulta lleva la organización **y** la fuente: una política de otra organización u otra fuente no existe para el llamador. **I** `PoliticasCorreoIT.aislamientoEntreOrganizacionesFuentesYPermisos`. **J** «¿Qué significa `versionVigente`?» La versión que el gateway confirmó y sigue aplicando, que puede diferir de la versión en edición.

## 4. `PoliticaCorreoService` (`@Service`, líneas 46–292)

### 4.0 La clase

- **A.** `ENTIDAD = "politica_correo"`; `MAX_ACTIVAS = 100` (el gateway evalúa todas las activas en cada mensaje); `DIRECCION` (para redactar direcciones en los errores del gateway).

| Elemento (líneas) | Resumen |
|---|---|
| `PoliticaCorreoService(repo, fuentes, auditoria)` (58–62) | Inyección |
| `private void fuenteCorreo(org, fuenteId)` (65–67) | Fuente `CORREO` de la organización; si no → 404 |
| `private Politica politica(org, fuenteId, id)` (69–71) | 404 `Politica` |
| `private Politica bloqueadaSinDespliegue(org, fuenteId, id)` (73–81) | Exige la fuente y la política, la bloquea, exige que no haya despliegue en curso (409 `DESPLIEGUE_EN_CURSO`) y la **vuelve a leer** ya bloqueada |
| `List<PoliticaResponse> listar(actor, fuenteId)` (83–87) | `readOnly` |
| `List<DespliegueResponse> despliegues(actor, fuenteId, id)` (153–161) | `readOnly`; la versión se lee del JSON `config` |
| `private static Regla regla(Politica)` (165–167) | Política → `Regla` del simulador |
| `private static String resultadoAuth(String)` (169–174) | SPF/DKIM/DMARC del mensaje de ejemplo (400 si no es válido) |
| `static String sincronizacion(Politica)` (224–228) | `PENDIENTE` o `ERROR` → tal cual; sin versión vigente o `INACTIVA` → `NO_APLICADA`; `APLICADA` con la versión vigente igual a la actual → `SINCRONIZADA`; si no → `DESINCRONIZADA` (por ejemplo, tras editar sin publicar) |
| `private void fuenteGateway(ContextoFuente)` (232–235) | `compartir`: fuente activa `CORREO` (403) |
| `private static DespliegueResponse respuesta(Despliegue)` (275–278) | Proyección |
| `private static PoliticaResponse respuesta(Politica)` (280–283) | Proyección con `sincronizacion` |
| `static String sha256(String)` (285–291) | SHA-256 en hexadecimal |

### 4.1 Gestión desde la sesión web

| Método (líneas) | Pasos principales | Auditoría |
|---|---|---|
| `crear(actor, fuenteId, CrearPoliticaRequest)` (89–106) | Valida el código, la acción, las condiciones, la coherencia, el nombre, la descripción y la prioridad; inserta en `BORRADOR`. Código repetido → 409 `POLITICA_DUPLICADA` | `CORREO_POLITICA_CREADA` |
| `actualizar(actor, fuenteId, id, ActualizarPoliticaRequest)` (108–119) | `bloqueadaSinDespliegue`; valida; versión + 1; vuelve a `BORRADOR` | `CORREO_POLITICA_ACTUALIZADA` (código y versión) |
| `publicar(actor, fuenteId, id)` (121–135) | `bloqueadaSinDespliegue`; si no estaba activa y ya hay 100 → 409 `DEMASIADAS_POLITICAS`; arma la `configuracion(…, activa=true, …)` y su huella; despliegue `PUBLICAR`; estado `PENDIENTE` con la huella nueva | `CORREO_POLITICA_PUBLICACION_SOLICITADA` |
| `desactivar(actor, fuenteId, id)` (137–151) | Sin versión vigente → `INACTIVA` directamente (no hay nada que retirar en el gateway). Si no → despliegue `DESACTIVAR` con `activa=false` y estado `PENDIENTE` | `CORREO_POLITICA_DESACTIVADA` o `…_DESACTIVACION_SOLICITADA` |

**A–J común:** **A** `@Transactional`. **E** `PoliticaCorreoValidador`, `PoliticaCorreoRepositorio`, `FuenteRepositorio` y `AuditoriaService.registrarAtomico`. **I** `PoliticasCorreoIT.cicloCompletoPublicarTirarConfirmarYDesactivar`. **J** «¿Editar una política aplicada la quita del gateway?» No: el gateway sigue con la versión confirmada hasta que se publique la nueva.

### 4.2 `SimulacionResponse simular(actor, fuenteId, SimularRequest)` (líneas 180–210)

- **D.**
  1. Arma el `Mensaje` de ejemplo.
  2. Si hay una candidata: la valida y la añade (código vacío → `CANDIDATA`).
  3. Añade las políticas con `activaDeseada`, salvo la que tiene el mismo código que la candidata (la candidata la **sustituye**). Por cada una no `SINCRONIZADA` añade el aviso `NO_SINCRONIZADA:<código>`.
  4. `coincidentes` y la ganadora.
- **F.** `SimulacionResponse("SIMULACION", aplicadaEnGateway=false, accionResultante o SIN_POLITICA, codigoGanadora, coincidentes, evaluadas, advertencias)`.
- **H.** `tipo` siempre es `SIMULACION` y `aplicadaEnGateway` siempre es `false`: la respuesta no puede confundirse con un efecto real.
- **I.** `PoliticasCorreoIT.simularConflictosYSincronizacionSonSoloDeIncidesecYAisladosPorOrganizacion`.

### 4.3 `List<ConflictoPolitica> conflictos(actor, fuenteId)` (líneas 213–218)

- **D.** Todas las políticas salvo `INACTIVA` → `PoliticaCorreoSimulador.conflictos`.

### 4.4 Canal del gateway (clave `POLITICAS`)

#### `PendientesGateway pendientes(ContextoFuente ctx)` (líneas 237–242)

- **D.** `fuenteGateway`; `pendientesDeFuente` (marca `EN_PROCESO`); devuelve `DespliegueGateway(id, tipo, politicaId, canonica(config), hashNueva)`.

#### `DespliegueResponse resultado(ContextoFuente ctx, UUID despliegueId, ResultadoGatewayRequest req)` (líneas 248–273)

- **D.**
  1. `fuenteGateway` y `despliegueDeFuente` (404).
  2. El error del gateway se redacta (direcciones → `[direccion]`).
  3. `CONFIRMADO` con una huella **distinta** de la publicada → se registra como `FALLIDO` con `HASH_DISTINTO` (el gateway instaló otra cosa).
  4. Despliegue ya cerrado: el mismo estado → devuelve sin cambios (**idempotente**); otro → 409 `DESPLIEGUE_CERRADO`.
  5. Bloquea la política; `finalizar` con la respuesta y la referencia.
  6. `CONFIRMADO`: `APLICADA` (publicar, con `aplicada_confirmada_at`) o `INACTIVA` (desactivar). Fallido: `ERROR`.
  7. Audita `CORREO_POLITICA_CONFIRMADA` o `CORREO_POLITICA_FALLIDA`.
- **H.** No comprueba **qué credencial** tomó el despliegue (a diferencia de las órdenes). Durante el solapamiento de una rotación, dos claves `POLITICAS` válidas de la misma fuente podrían confirmar (H-INT-14).
- **I.** `PoliticasCorreoIT.unaHuellaDistintaOUnFalloDejanLaPoliticaEnErrorSinFigurarComoAplicada`.
- **J.** «¿Cómo sabe IncideSec que el gateway instaló exactamente lo publicado?» Por la huella: el adaptador devuelve el SHA-256 de lo que instaló y debe coincidir.

## 5. `PoliticaCorreoController` (`@RestController`, `/api/integraciones/fuentes/{fuenteId}/politicas-correo`, líneas 31–91)

| Método (líneas) | HTTP | Permiso | Servicio |
|---|---|---|---|
| `PoliticaCorreoController(PoliticaCorreoService)` (37–39) | — | — | Inyección |
| `listar(actor, fuenteId)` (41–45) | `GET` | `FUENTES_LEER` | `listar` |
| `crear(actor, fuenteId, req)` (47–52) | `POST`, 201 | `CORREO_POLITICAS_GESTIONAR` | `crear` |
| `actualizar(actor, fuenteId, id, req)` (54–59) | `PUT /{id}` | `CORREO_POLITICAS_GESTIONAR` | `actualizar` |
| `publicar(actor, fuenteId, id)` (61–65) | `POST /{id}/publicar` | `CORREO_POLITICAS_PUBLICAR` | `publicar` |
| `desactivar(actor, fuenteId, id)` (67–71) | `POST /{id}/desactivar` | `CORREO_POLITICAS_PUBLICAR` | `desactivar` |
| `simular(actor, fuenteId, req)` (74–78) | `POST /simular` | `CORREO_POLITICAS_GESTIONAR` | `simular` |
| `conflictos(actor, fuenteId)` (80–84) | `GET /conflictos` | `FUENTES_LEER` | `conflictos` |
| `despliegues(actor, fuenteId, id)` (86–90) | `GET /{id}/despliegues` | `FUENTES_LEER` | `despliegues` |

**H:** redactar borradores y publicarlos son permisos **distintos**. Frontend: `fuentesApi.politicas`, `crearPolitica`, `actualizarPolitica`, `publicarPolitica`, `desactivarPolitica`, `simularPolitica`, `conflictosPoliticas` y `desplieguesPolitica` (`PoliticasCorreoPage`, `AsistentePolitica` y `SimuladorPoliticas`).

## 6. `GatewayPoliticasController` (`@RestController`, `/api/ingesta/correo/politicas`, líneas 27–47)

| Método (líneas) | HTTP | Servicio |
|---|---|---|
| `GatewayPoliticasController(PoliticaCorreoService)` (33–35) | — | Inyección |
| `pendientes(ContextoColector)` (37–40) | `GET` | `pendientes(colector.contexto())` |
| `resultado(ContextoColector, id, ResultadoGatewayRequest)` (42–46) | `POST /{id}/resultado` | `resultado(colector.contexto(), id, req)` |

**H:** ningún endpoint recibe órdenes de *shell* ni parámetros libres que el gateway vaya a ejecutar. `ResultadoGatewayRequest` solo acepta `CONFIRMADO` o `FALLIDO`, una huella de 64 hex y códigos `[A-Za-z0-9_.:/ -]` (los lee cualquiera con `FUENTES_LEER`).

## 7. Preguntas de defensa del archivo

1. **«¿Puede un ADMIN crear una regla que rechace todo el correo?»** No: hace falta al menos una condición, y `puntuacionMinima ≤ 0` sola se rechaza.
2. **«¿Qué pasa si el gateway está desconectado al publicar?»** La política queda `PENDIENTE` y nada figura como aplicado hasta la confirmación.
3. **«¿Por qué la huella?»** Para demostrar que lo instalado es byte a byte lo publicado; una diferencia deja la política en `ERROR` (`HASH_DISTINTO`).
