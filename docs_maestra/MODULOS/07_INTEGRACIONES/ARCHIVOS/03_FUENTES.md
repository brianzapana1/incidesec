# 07_INTEGRACIONES — Fuentes de integración

> Código (54 métodos y constructores explícitos):
> - `servicio/FuenteValidador.java` (175 líneas, 2 tipos, 12);
> - `servicio/ClavesSecretas.java` (52 líneas, 1 tipo, 2);
> - `repositorio/FuenteRepositorio.java` (193 líneas, 5 tipos, 16);
> - `servicio/FuenteService.java` (154 líneas, 1 tipo, 10);
> - `web/FuenteController.java` (150 líneas, 1 tipo, 14).
>
> Tabla `fuentes_integracion` (V1). Verificado el 2026-11-24 en `198693f`. Plantilla A–J: ver `01_CONFIGURACION_Y_CADENA_DEL_COLECTOR.md`.

**Qué es una fuente.** Un origen **autorizado** de señales técnicas de una organización:
- `CORREO`: el gateway Postfix/Rspamd; solo `PUSH` (el colector empuja);
- `WAZUH`: Wazuh Indexer y Manager; solo `PULL` (IncideSec consulta);
- `API`: un colector genérico; `PUSH` o `PULL`.

Cada fuente tiene una **clave** estable (identidad para la deduplicación: forma parte de `ux_senales_externas`), un `endpoint_publico` opcional, una `configuracion_no_secreta` (JSONB), una `referencia_secreto` opcional y un intervalo para PULL. **Toda fuente nace inactiva.**

## 1. `FuenteValidador` (`final`, sin BD, líneas 22–175)

### 1.0 La clase

- **A.** Utilidad estática.
  - `MODOS_POR_TIPO = {CORREO:[PUSH], WAZUH:[PULL], API:[PUSH,PULL]}`;
  - `MAX_CONFIG_BYTES = 8192`; `PROFUNDIDAD_MAXIMA = 5` (sin uso en este archivo);
  - patrones `CLAVE`, `REFERENCIA`, `URL_CON_CREDENCIALES`, `CONTROL` y `PAR_SECRETO`;
  - enum privado `Tipo {TEXTO, BOOLEANO}` (línea 102; sus miembros son implícitos);
  - `CONFIG_COMUN = {etiqueta: TEXTO}` y `CONFIG_POR_TIPO`:
    - `WAZUH`: `indice`, `verificarTls` (booleano **sin efecto**: el cliente siempre verifica TLS), `managerUrl`, `managerReferencia` y `modalidad`;
    - `CORREO`: `gateway`, `dominio` y `gatewayHost`;
    - `API`: `version`;
  - `MAX_VALOR_CONFIG = 200`; `DOMINIO` (nombre DNS en minúsculas con al menos dos etiquetas; lo reutilizan `PoliticaCorreoValidador` y `VerificacionGatewayService`).
- **B.** Reglas de configuración de una fuente, probables sin base de datos.
- **H.** La configuración es **no secreta** por diseño: los secretos viven fuera, referenciados por `referenciaSecreto`.

### 1.1 Validadores simples

| Método (líneas) | Regla | Error |
|---|---|---|
| `private FuenteValidador()` (35–36) | Impide instanciar | — |
| `private static ApiException invalido(String)` (38–40) | 400 `FUENTE_INVALIDA` con un mensaje fijo | — |
| `static String tipo(String)` (42–46) | `trim().toUpperCase(ROOT)` y debe ser `CORREO`, `WAZUH` o `API` | 400 |
| `static String clave(String)` (48–52) | `[A-Za-z0-9][A-Za-z0-9_.-]{0,99}` | 400 |
| `static String nombre(String)` (54–58) | 1 a 160 caracteres, sin control, formato invisible ni separadores Unicode | 400 |
| `static String modo(String tipo, String)` (60–64) | Debe estar permitido para ese tipo | 400 |
| `static Integer intervalo(String modo, Integer)` (66–73) | `PUSH` no lleva intervalo; `PULL` exige de 30 a 86 400 s | 400 |
| `static String endpoint(String)` (76–90) | Vacío → `null`. Solo `http`/`https`, con host, **sin** `userinfo`, consulta ni fragmento (pueden transportar secretos) y sin caracteres de control | 400 |
| `static String referenciaSecreto(String)` (93–100) | Vacío → `null`. Solo un identificador `[A-Za-z0-9][A-Za-z0-9_./:-]{0,249}`, nunca el secreto | 400 |
| `static List<String> faltantesParaActivar(modo, endpoint, referencia, intervalo)` (166–174) | Falta `referenciaSecreto`; en `PULL`, además `endpointPublico` e `intervaloSegundos` | — (lista) |

**A–J común:** **C/F** texto del cliente → valor normalizado o 400. **H** la normalización (`trim`, mayúsculas) evita duplicados como `wazuh` y `WAZUH`. **I** `FuenteValidadorTest` (10 pruebas). **J** «¿Por qué el endpoint admite `http`?» Este validador solo describe la fuente; las **conexiones salientes** las valida `DestinoSaliente`, que exige `https`.

### 1.2 `static void configuracion(String tipo, JsonNode n, String serializado)` (líneas 122–147)

- **B.** Aceptar solo una configuración **no secreta** con el esquema cerrado del tipo.
- **C.** El tipo, el árbol JSON y su serialización (para medir bytes).
- **D.**
  1. `null` o `NullNode` → nada que validar.
  2. Debe ser objeto; serialización ≤ 8192 bytes.
  3. Para cada clave:
     - fuera del esquema → 400. Si además `ClavesSecretas.parece(clave)`, el mensaje es «no puede contener secretos; use referenciaSecreto»;
     - tipo incorrecto (booleano o texto) → 400;
     - texto > 200 caracteres o con control → 400;
     - texto con URL con `userinfo`, prefijo `Bearer`/`Basic`, patrón `clave=valor` de secreto (`passw|pwd|secret|token|key|credential|bearer|auth` seguido de `=` o `:`) o un parámetro de URL (`?x=`) → 400 «no puede contener credenciales».
  4. `valores(tipo, n)`.
- **H.** Detección **por forma**. Lo que **no** puede detectar: ver §1.4.
- **I.** `FuenteValidadorTest.configuracionAceptaSoloElEsquemaPermitidoPorTipo`, `configuracionRechazaSecretosEnCualquierForma`, `configuracionRechazaAnidadosTiposIncorrectosYValoresPeligrosos`; `FuentesIT.rechazaConfiguracionInvalida`.

### 1.3 `private static void valores(String tipo, JsonNode n)` (líneas 152–163)

- **D.** `WAZUH`: `modalidad` solo `DEDICADA` o `COMPARTIDA`; `indice` debe cumplir `OperacionesWazuh.INDICE` (`wazuh-alerts-…`). `CORREO`: `dominio` y `gatewayHost` deben ser nombres DNS válidos de hasta 253 caracteres.
- **H.** Un `indice` como `*` o `.security` abriría la consulta a otros índices del Indexer: se cierra aquí y otra vez en `OperacionesWazuh`.

### 1.4 Resolución del POR_VERIFICAR de Plataforma: ¿puede `configuracion_no_secreta` guardar secretos?

**Respuesta verificada por análisis estático: no se puede garantizar en sentido absoluto.** Lo que **sí** se garantiza:

| Origen de la escritura | Qué puede escribir | Conclusión |
|---|---|---|
| Cliente (`FuenteService.crear` y `actualizar`) | Solo las claves del esquema del tipo, con valores escalares cortos, sin anidar, sin URL con credenciales, sin `Bearer`/`Basic`, sin pares `clave=valor` de secreto y sin parámetros de URL. Además, `FuenteService.configuracion` **descarta** `verificacion` y `confirmacion` | Bloquea los secretos con **forma** reconocible |
| Servidor: `VerificacionWazuhService.registrar` | `verificacion = {instancia, clusterUuid, versionIndexer, versionManager, modalidad, verificadaAt, verificadaPor}` | Sin secretos (identificadores y versiones) |
| Servidor: `PlataformaWazuhService.confirmar`, `retirar` y `descartarAcceso` | `confirmacion = {instancia, clusterUuid, confirmadaPor, confirmadaAt}` o su eliminación | Sin secretos |
| Base de datos (V1) | Solo `CHECK (jsonb_typeof(configuracion_no_secreta) = 'object')` | **Ningún** control de contenido en la base |

**Limitación (H-INT-01):** `ClavesSecretas` inspecciona **nombres**, no valores (lo dice su propio Javadoc). Un secreto aleatorio pegado como **valor** de una clave permitida no se detecta. Ejemplos: `etiqueta`, `gateway`, `version`, `managerReferencia` o `indice` dentro de su patrón, siempre que no contenga `=`, `:` tras una raíz de secreto, `?x=`, `Bearer` ni `Basic`.

Ese valor:
- se guarda en `fuentes_integracion.configuracion_no_secreta`;
- vuelve a cualquier usuario con `FUENTES_LEER` de **la misma** organización en `FuenteResponse.configuracion`;
- **no** llega a la auditoría (solo `TIPO` y `CLAVE`) ni al SUPERADMIN: `dedicadasVerificadas` lee solo `modalidad`, `verificacion` y `confirmacion`.

`referencia_secreto` **nunca** se devuelve (solo `tieneReferenciaSecreto`).

Garantizarlo del todo exigiría heurísticas de entropía sobre los valores (con falsos positivos) o un esquema de valores enumerados. No se corrige en esta tarea.

## 2. `ClavesSecretas` (`final`, líneas 20–52)

| Elemento (líneas) | Resumen |
|---|---|
| `private ClavesSecretas()` (31–32) | Impide instanciar |
| `static boolean parece(String nombre)` (34–51) | Ver abajo |

### `parece(String nombre)` (líneas 34–51)

- **B.** Decidir si el **nombre** de un campo parece un secreto, con un criterio **conservador** (prefiere redactar de más).
- **D.**
  1. `null` → `false`; más de 100 caracteres → `true`.
  2. Normaliza NFKC y después NFD sin marcas ni caracteres de formato.
  3. Una letra no ASCII restante (homoglifos cirílicos, por ejemplo) → `true`.
  4. Compacta a minúsculas sin separadores y busca raíces como subcadena: `passw`, `pwd`, `secret`, `token`, `credential`, `credencial`, `contrasen`, `bearer`, `authoriz`, `cookie`, `apikey`, `privatekey`, `accesskey`, `sessionid`, `sesionid`, `llave`, `passphrase`, `passcode`, `clavesecreta`, `claveprivada` y `claveapi`.
  5. Separa por camelCase y busca palabras exactas (`clave`, `key`, `otp`, `jwt`, `pwd`, `llave`) y pares (`api key`, `private key`, `access key`, `secret key`, `session id`, `sesion id`).
- **E.** Lo usan `FuenteValidador.configuracion` (para el mensaje) y `NormalizadorSenal.redactar` (para redactar metadatos).
- **H.** Efecto aceptado: `tokenizer` se trata como secreto. `claveAcceso` se trata como secreto por decisión del estudiante; `sesionesMaximas` no.
- **I.** `ClavesSecretasTest.detectaNombresConApariencia`, `aceptaIdentificadoresLegitimos`.
- **J.** «¿Por qué normalizar Unicode?» Para que `ｐａｓｓｗｏｒｄ` (ancho completo) o `pаssword` con una «а» cirílica no esquiven la regla.

## 3. `FuenteRepositorio` (`@Repository`, líneas 15–193)

### 3.0 La clase y sus records

- **A.** `JdbcTemplate`. `SELECT` base con `configuracion_no_secreta::text AS cfg`. Records:
  - `Fila` (18–21): `id`, `tipo`, `clave`, `nombre`, `modo`, `endpointPublico`, `configuracion` (texto JSON), `referenciaSecreto`, `activa`, `intervaloSegundos`, `creadaAt` y `updatedAt`;
  - `UltimoSondeo(cuando, ok)` (49–50);
  - `Programable(organizacionId, fuenteId, intervaloSegundos, ultimoIntento, fallosSeguidos)` (63–64);
  - `Dedicada(fuenteId, organizacionId, organizacion, fuente, modalidad, activa, instancia, clusterUuid, verificadaAt, confirmada)` (131–133).
- **B.** Acceso a `fuentes_integracion`. Toda consulta **de la organización** lleva `organizacion_id` y excluye `deleted_at`.
- **H.** Tres consultas son **globales** a propósito y solo las usan el plano de plataforma y la vinculación Wazuh: `dedicadasVerificadas`, `bloquearGlobal` y `organizacionesConfirmadas`/`organizacionesVerificadas` (que solo devuelven **ids de organización**).

### 3.1 Métodos

| # | Método (líneas) | SQL clave | Llamadores |
|---|---|---|---|
| 1 | `FuenteRepositorio(JdbcTemplate)` (37–39) | Trivial | Spring |
| 2 | `List<Fila> listar(org, tipo, activa)` (41–47) | `(?::text IS NULL OR tipo = ?) AND (?::boolean IS NULL OR activa = ?) ORDER BY tipo, lower(clave)` | `FuenteService.listar` |
| 3 | `Optional<UltimoSondeo> ultimoSondeo(org, fuenteId)` (53–60) | Último evento de `eventos_auditoria` con acción `WAZUH_SONDEO`, `WAZUH_SONDEO_FALLIDO`, `WAZUH_DESTINO_RECHAZADO` o `WAZUH_CREDENCIAL_RECHAZADA` | `FuenteService.aRespuesta` (H-06: la auditoría como fuente de estado) |
| 4 | `List<Programable> wazuhProgramables()` (70–90) | Fuentes `WAZUH`/`PULL` activas, con endpoint e intervalo, de organizaciones activas, con al menos un agente `APROBADO`. `LATERAL` con el último intento y los fallos desde el último éxito, sacados de `eventos_auditoria` | `WazuhPullService.sondearProgramadas` |
| 5 | `Optional<Fila> porId(org, id)` (92–94) | Lectura simple | Muchos servicios (y `agentes.AgenteService`) |
| 6 | `Optional<Fila> bloquear(org, id)` (97–100) | `… FOR UPDATE` | Activar, desactivar, actualizar, credenciales y verificación |
| 7 | `Optional<Fila> compartir(org, id)` (103–106) | `… FOR SHARE`: una desactivación concurrente (`FOR UPDATE`) espera al commit de la ingesta en curso | `IngestaService.procesarLote` y los canales del gateway |
| 8 | `UUID insertar(org, tipo, clave, nombre, modo, endpoint, cfgJson, referencia, intervalo)` (109–116) | `INSERT … activa = FALSE … RETURNING id`; el índice `ux_fuentes_clave_vigente (organizacion_id, tipo, lower(clave)) WHERE deleted_at IS NULL` impide repetir tipo y clave en la organización | `FuenteService.crear` |
| 9 | `void actualizar(org, id, nombre, modo, endpoint, cfgJson, referencia, intervalo)` (118–125) | `UPDATE … updated_at = now()` | `FuenteService.actualizar` |
| 10 | `List<Dedicada> dedicadasVerificadas(int limite)` (135–148) | **Global.** Fuentes `WAZUH` con `verificacion` o `confirmacion`, con el nombre de la organización | `plataforma.PlataformaWazuhService.dedicadas` |
| 11 | `Optional<Map.Entry<UUID, Fila>> bloquearGlobal(UUID id)` (151–154) | **Global**, `FOR UPDATE`; devuelve `[organización, fila]` | `PlataformaWazuhService` (confirmar, retirar, descartar) |
| 12 | `Set<UUID> organizacionesConfirmadas(instancia, cluster)` (157–163) | Organizaciones con `confirmacion` sobre esa instancia o ese `cluster_uuid` | `PlataformaWazuhService.confirmar` |
| 13 | `void fijarConfiguracion(org, id, cfgJson)` (166–169) | `UPDATE … configuracion_no_secreta = ?::jsonb`: solo el **servidor** escribe la configuración completa | `VerificacionWazuhService.registrar` y `PlataformaWazuhService` |
| 14 | `void bloquearInstancia(String instancia)` (172–174) | `pg_advisory_xact_lock(hashtextextended('instancia-wazuh:' + instancia, 0))`: serializa, hasta el fin de la transacción, todo lo que afecte a una instancia Wazuh de **cualquier** organización | `VerificacionWazuhService.registrar`, `PlataformaWazuhService.confirmar` y `AgenteService` |
| 15 | `Set<UUID> organizacionesVerificadas(instancia, cluster)` (180–187) | Organizaciones con `verificacion` de esa instancia o de ese `cluster_uuid` (si no es nulo) | `VinculacionWazuh.estado` y `PlataformaWazuhService.confirmar` |
| 16 | `void fijarActiva(org, id, boolean)` (189–192) | `UPDATE … activa = ?` | `FuenteService.activar` y `desactivar` |

**A–J común:** **C/F** parámetros tipados, filas o efectos; SQL fijo y parametrizado. **H** los bloqueos `FOR UPDATE`, `FOR SHARE` y *advisory* son la base de la consistencia entre la ingesta, la desactivación y la verificación. **I** `FuentesIT`, `IngestaIT.trasDesactivarLaFuenteLaIngestaSeRechaza…`, `VerificacionWazuhIT`, `MultiempresaWazuhIT`, `PrecongelacionBdTemporalIT`. **J** «¿Por qué un *advisory lock* y no un `FOR UPDATE`?» Porque la instancia Wazuh no es una fila: dos fuentes de organizaciones distintas pueden apuntar a la misma instalación.

## 4. `FuenteService` (`@Service`, líneas 28–154)

### 4.0 La clase

- **A.** `JsonMapper`; `ENTIDAD = "fuente_integracion"`; dependencias: `FuenteRepositorio`, `AuditoriaService` y `CredencialSalienteRepositorio` (V7, `null` en las pruebas unitarias).
- **B.** CRUD de fuentes con aislamiento por organización y auditoría en la **misma** transacción (`registrarAtomico`).

| Elemento (líneas) | Resumen |
|---|---|
| `FuenteService(repo, auditoria)` (38–40) | Para pruebas unitarias: sin V7 |
| `FuenteService(repo, auditoria, credenciales)` (42–48) | `@Autowired` |
| `List<FuenteResponse> listar(actor, tipo, activa)` (50–54) | `readOnly`; valida el filtro de tipo y mapea |
| `FuenteResponse obtener(actor, id)` (56–59) | `readOnly`; 404 `Fuente` si no es de la organización. **Sin uso en el frontend** (solo API) |

### 4.1 `FuenteResponse crear(actor, CrearFuenteRequest)` (líneas 61–81)

- **D.**
  1. Valida tipo, clave, modo (según el tipo), configuración, nombre, endpoint y referencia.
  2. Si es `PULL` sin intervalo, usa **3600 s** (solo al crear).
  3. `repo.insertar(…)`; `DuplicateKeyException` → 409 `FUENTE_DUPLICADA`.
  4. Audita `FUENTE_CREADA` con `TIPO:…,CLAVE:…`.
- **F.** 201 con la fuente **inactiva**.
- **I.** `FuentesIT.creaInactivaNoDevuelveSecretoYAudita`, `claveDuplicadaDa409YOtraOrganizacionPuedeUsarla`, `creacionConcurrenteConLaMismaClaveSoloCreaUna`; `FuenteServiceTest.crearConClaveDuplicadaDa409YNoAudita`.
- **J.** «¿Dos organizaciones pueden tener una fuente con la misma clave?» Sí: la unicidad es por organización.

### 4.2 `FuenteResponse actualizar(actor, id, ActualizarFuenteRequest)` (líneas 83–97)

- **D.** Bloquea; **una fuente activa no se edita** (409 `FUENTE_ACTIVA`). El tipo y la clave no cambian. Omitir `referenciaSecreto` **conserva** la actual (la API no la devuelve). Audita `FUENTE_ACTUALIZADA`.
- **H.** Desactivar antes de editar evita cambiar el origen de una ingesta en curso. Editar la configuración **borra** la prueba `verificacion` (§4.5): hay que volver a verificar.
- **I.** `FuenteServiceTest.actualizarUnaFuenteActivaDa409YUnaAjenaDa404`.

### 4.3 `FuenteResponse activar(actor, id)` (líneas 99–116)

- **D.** Bloquea; si ya está activa, no hace nada (idempotente, sin auditar de nuevo). Calcula `faltantesParaActivar`. En `WAZUH`, una credencial V7 `INDEXER` activa sustituye a `referenciaSecreto`. Si falta algo → 409 `FUENTE_INCOMPLETA` con los motivos (`conMotivos`). Si no, activa y audita `FUENTE_ACTIVADA`.
- **I.** `FuenteServiceTest.activarSinReferenciaDa409IncompletaYNoCambiaNiAudita`, `activarCompletaAuditaUnaVez…`; `FuentesIT.activarExigeConfiguracionCompleta…`.

### 4.4 `FuenteResponse desactivar(actor, id)` (líneas 118–130)

- **D.** Bloquea; si está activa, la desactiva y audita `FUENTE_DESACTIVADA`.
- **H.** **No** borra la prueba de acceso (decisión 6B, auditoría del 2026-11-13). Si la borrara, otra organización confirmada sobre la misma instancia recuperaría en silencio la modalidad dedicada. Solo el SUPERADMIN la descarta (`PlataformaWazuhService.descartarAcceso`).
- **J.** «¿Qué pasa con una ingesta en curso?» La desactivación (`FOR UPDATE`) espera al commit de la ingesta (`FOR SHARE`); el siguiente lote ya ve la fuente inactiva (403 `FUENTE_NO_AUTORIZADA`).

### 4.5 Auxiliares

| Elemento (líneas) | Resumen |
|---|---|
| `private static String configuracion(String tipo, JsonNode)` (132–142) | Copia el objeto, **elimina** `verificacion` y `confirmacion` (solo las escribe el servidor), serializa (`null` → `{}`) y valida con `FuenteValidador.configuracion` |
| `private FuenteResponse aRespuesta(UUID org, Fila)` (144–153) | Lee el JSON, **quita** `confirmacion.confirmadaPor` (la organización no ve qué SUPERADMIN confirmó; auditoría A4) y, en `WAZUH`, añade el último sondeo (una consulta por fuente: N+1 aceptado y anotado en el código) |

## 5. `FuenteController` (`@RestController`, `/api/integraciones/fuentes`, líneas 37–150)

| Método (líneas) | HTTP | Permiso | Destino |
|---|---|---|---|
| `FuenteController(FuenteService, WazuhPullService, VerificacionWazuhService, VerificacionGatewayService, CredencialSalienteService)` (47–54) | — | — | Inyección |
| `listar(actor, tipo, activa)` (56–61) | `GET` | `FUENTES_LEER` | `FuenteService.listar` |
| `capacidades()` (64–68) | `GET /capacidades` | `FUENTES_LEER` | `CapacidadesResponse(wazuh.habilitado())`: la interfaz oculta el sondeo si el cliente PULL está apagado |
| `obtener(actor, id)` (70–74) | `GET /{id}` | `FUENTES_LEER` | `FuenteService.obtener` |
| `crear(actor, CrearFuenteRequest)` (76–81) | `POST`, 201 | `FUENTES_GESTIONAR` | `FuenteService.crear` |
| `actualizar(actor, id, ActualizarFuenteRequest)` (83–88) | `PUT /{id}` | `FUENTES_GESTIONAR` | `FuenteService.actualizar` |
| `activar(actor, id)` (90–94) | `POST /{id}/activar` | `FUENTES_GESTIONAR` | `FuenteService.activar` |
| `desactivar(actor, id)` (96–100) | `POST /{id}/desactivar` | `FUENTES_GESTIONAR` | `FuenteService.desactivar` |
| `sondear(actor, id, recuperarHoras)` (103–110) | `POST /{id}/sondear` | `FUENTES_GESTIONAR` | `WazuhPullService.sondear`; copia el `Resultado` a `SondeoResponse` (sin cursores ni datos) |
| `verificarWazuh(actor, id)` (116–120) | `POST /{id}/wazuh/verificar` | `FUENTES_GESTIONAR` | `VerificacionWazuhService.verificar` |
| `credenciales(actor, id)` (123–127) | `GET /{id}/credenciales-salientes` | `FUENTES_LEER` | `CredencialSalienteService.listar` (solo metadatos) |
| `registrarCredencial(actor, id, CredencialSalienteRequest)` (130–135) | `POST /{id}/credenciales-salientes` | `FUENTES_GESTIONAR` | `CredencialSalienteService.registrar` con `secreto.toCharArray()` |
| `revocarCredencial(actor, id, proposito, ReautenticacionRequest)` (137–142) | `POST /{id}/credenciales-salientes/{proposito}/revocar` | `FUENTES_GESTIONAR` | `CredencialSalienteService.revocar` |
| `verificarGateway(actor, id)` (145–149) | `POST /{id}/correo/verificar` | `FUENTES_GESTIONAR` | `VerificacionGatewayService.verificar` |

**A–J común:**
- **B.** Fachada HTTP de cuatro servicios.
- **C.** Ningún endpoint recibe `organizacionId`.
- **H.**
  - El controlador devuelve directamente `VerificacionWazuhService.Resultado`, `VerificacionGatewayService.Resultado` y `CredencialSalienteRepositorio.Metadatos`: records de `servicio` y de `repositorio`, no DTO de `web.dto` (una desviación menor de la regla de capas, de la familia de H-04).
  - `CredencialSalienteRequest.secreto` llega como `String`: el `char[]` que se limpia es una copia (H-INT-06).
- **I.** `FuentesIT.sinTokenDa401SinPermisoDa403`, `filtraPorTipoYNoVeFuentesDeOtraOrganizacion`. Frontend: `features/fuentes/api/fuentesApi.ts` (`FuentesPage`, `FuenteFormDialog`, `VerificacionPanel` y `CredencialesDialog`).
- **J.** «¿Por qué verificar es `POST` si no modifica Wazuh?» Porque sí modifica IncideSec: registra la prueba de acceso y la auditoría.

## 6. Preguntas de defensa del archivo

1. **«¿Dónde están las contraseñas de Wazuh?»** Nunca en la fuente. O en una variable del **operador** (`referenciaSecreto = env:INCIDESEC_WAZUH_CRED_…`) o cifradas en `credenciales_salientes_fuente` (V7).
2. **«¿Puede un ADMIN escribir a mano la prueba de verificación para apropiarse de agentes?»** No: `FuenteService.configuracion` elimina `verificacion` y `confirmacion` de lo que manda el cliente.
3. **«¿La configuración puede tener secretos?»** Se bloquean los que tienen forma reconocible; un valor aleatorio bajo un nombre inocuo no se puede detectar estáticamente (§1.4, H-INT-01).
