# 07_INTEGRACIONES — Credenciales de entrada (claves de API) y autenticación del colector

> Código (52 métodos y constructores explícitos):
> - `servicio/ClaveApi.java` (81 líneas, 3 tipos, 8);
> - `servicio/LimitadorColector.java` (86 líneas, 2 tipos, 7);
> - `servicio/AutenticadorColector.java` (94 líneas, 2 tipos, 5);
> - `repositorio/CredencialFuenteRepositorio.java` (126 líneas, 3 tipos, 13);
> - `servicio/CredencialFuenteService.java` (183 líneas, 1 tipo, 14);
> - `web/CredencialFuenteController.java` (73 líneas, 1 tipo, 5).
>
> Tabla `credenciales_fuente` (V4; columna `ambito` en V8). Verificado el 2026-11-24 en `198693f`. Plantilla A–J: ver `01_CONFIGURACION_Y_CADENA_DEL_COLECTOR.md`.

**Ámbitos (H-14, V8).** Cada clave sirve para **una** función:

| Ámbito | Rutas que abre | Quién puede emitirla | Fuentes |
|---|---|---|---|
| `INGESTA` (por defecto) | `POST /api/ingesta/eventos` y `POST /api/ingesta/correo` | `FUENTES_GESTIONAR` | Cualquier fuente PUSH (`API` o `CORREO`) |
| `POLITICAS` | `GET/POST /api/ingesta/correo/politicas/**` | `FUENTES_GESTIONAR` **y** `CORREO_POLITICAS_PUBLICAR` | Solo `CORREO` |
| `ORDENES` | `GET/POST /api/ingesta/correo/ordenes/**` (órdenes y contenido) | `FUENTES_GESTIONAR` **y** `CORREO_LIBERAR_APROBAR` | Solo `CORREO` |

## 1. `ClaveApi` (`final`, líneas 20–81)

### 1.0 La clase

- **A.** Utilidad estática. Constantes: `PREFIJO = "isc_"`, `CABECERA = "X-Incidesec-Api-Key"`, identificador de 24 caracteres alfanuméricos, `FORMA = ^isc_([A-Za-z0-9]{16,32})\.([A-Za-z0-9_-]{43})$` y un `SecureRandom`.
- **B.** Generar, analizar y comparar claves de colector con formato `isc_<identificador>.<secreto>` (D-C2-01).
- **H.**
  - El **identificador** localiza la fila y no es secreto.
  - El **secreto** tiene 256 bits (32 bytes en Base64 URL sin relleno, 43 caracteres).
  - En la base solo va **SHA-256(secreto)** en hexadecimal. Con 256 bits de entropía no hace falta una función lenta: BCrypt añadiría coste en **cada** petición del colector sin ganancia, porque no existe un diccionario contra un secreto aleatorio. El propio código reconoce que esta decisión debe defenderse y no la revisó un experto externo.
  - **Alternativa:** HMAC con una clave del servidor. Protegería frente a una copia de la base, pero añade gestión de claves; con 256 bits de entropía la copia de la huella no permite recuperar el secreto.
- **J.** «¿Por qué no BCrypt como las contraseñas?» Una contraseña humana tiene poca entropía y se ataca con diccionarios; aquí no.

### 1.1 Elementos

| Elemento (líneas) | Resumen A–J |
|---|---|
| `Generada.toString()` (32–34) | Imprime solo el identificador público y `secreto=***`. **H:** el `toString` implícito de un record imprimiría el secreto en cualquier registro |
| `Generada.completa()` (36–38) | Devuelve `isc_` + identificador + `.` + secreto. Solo lo usa `CredencialFuenteService.emitir` para la **única** respuesta que muestra la clave |
| `Presentada.toString()` (44–46) | Igual que `Generada.toString`: oculta el secreto |
| `private ClaveApi()` (50–51) | Impide instanciar (utilidad) |
| `static Generada generar()` (53–60) | **D:** 24 caracteres del alfabeto con `SecureRandom.nextInt`, 32 bytes aleatorios y su `huella`. **I:** `ClaveApiTest.generaClavesUnicasConFormatoYHuellaSha256` |
| `static Optional<Presentada> analizar(String)` (63–67) | **D:** vacío si es `null`, si mide más de 128 caracteres o si no encaja **exactamente** con `FORMA`. **H:** no distingue el motivo ante el cliente. **I:** `ClaveApiTest.analizaSoloLaFormaExacta…` |
| `static String huella(String)` (69–75) | SHA-256 en UTF-8, en hexadecimal. `NoSuchAlgorithmException` → `IllegalStateException` (no ocurre en una JVM estándar) |
| `static boolean coincide(String esperada, String presentado)` (78–80) | Calcula la huella del secreto presentado y compara con `MessageDigest.isEqual`, **en tiempo constante** |

- **J (archivo).** «¿Cómo se evita un ataque de tiempo sobre la huella?» `MessageDigest.isEqual` compara todos los bytes. Además el autenticador compara también contra una huella ficticia cuando el identificador no existe.

## 2. `LimitadorColector` (`@Component`, líneas 21–86)

### 2.0 La clase

- **A.** Record privado `Ventana(int usados, Instant inicio)`. Ventana fija de 1 minuto. Mapa `ConcurrentHashMap` de hasta `MAX_CLAVES = 20 000` entradas.
- **B.** Dos cupos independientes:
  1. **por credencial válida:** `incidesec.colector.max-peticiones-minuto` (120);
  2. **por IP** para intentos **fallidos**: `incidesec.colector.max-fallos-ip-minuto` (20).
- **H.**
  - **Límites declarados en el código:** el estado vive en la memoria de **una** instancia (se pierde al reiniciar; con N instancias el límite real es N veces mayor) y la IP es la del socket.
  - Relación con H-15 (limitador en memoria) de `ARQUITECTURA/01`.
  - **Alternativa:** una tabla o Redis. Innecesaria para un monolito de una instancia.

### 2.1 Elementos

| Elemento (líneas) | Resumen A–J |
|---|---|
| `LimitadorColector(int, int)` (34–38) | `@Autowired`; lee las dos propiedades y usa `Clock.systemUTC()` |
| `LimitadorColector(int, int, Clock)` (40–44) | Para pruebas con reloj fijo |
| `long reservarCredencial(String credencialId)` (47–49) | `reservar("c:" + id, maxPorCredencial, true)`. 0 = concedido; si no, los segundos de espera |
| `long registrarFalloIp(String ip)` (52–54) | `reservar("i:" + ip, maxFallosPorIp, false)` |
| `long esperaPorIp(String ip)` (57–62) | Segundos que quedan si la IP agotó sus fallos, **sin** consumir cupo. **Sin llamadores en producción** (solo `ClaveApiTest`; H-INT-08). Su Javadoc dice «True si…» aunque devuelve `long` (H-INT-07) |
| `boolean permiteAuditarFallo(String credencialId)` (65–67) | `reservar("a:" + id, 1, true) == 0`: **un** evento de auditoría por credencial y minuto |

#### `private long reservar(String clave, int maximo, boolean cerrarSiLleno)` (líneas 69–85)

- **B.** Reserva atómica de un uso en la ventana actual.
- **D.**
  1. Si el mapa tiene ≥ 20 000 claves y esta no está, elimina las ventanas vencidas.
  2. Si sigue lleno: devuelve **60** cuando `cerrarSiLleno` (credenciales y auditoría **fallan cerradas**: 429), o **0** para el cupo por IP (nunca bloquea a nadie por estar lleno).
  3. `ventanas.compute(clave, …)`, atómico por clave:
     - ventana ausente o vencida → `Ventana(1, ahora)`;
     - llena → calcula la espera (mínimo 1 s) y conserva la ventana;
     - si no → `usados + 1`.
- **F.** 0 o los segundos de espera.
- **H.** `compute` evita la carrera «leer, comprobar, escribir» entre hilos.
- **Riesgo PLAUSIBLE (H-INT-09):** quien consiga muchos fallos desde **IP distintas** (por ejemplo, con IPv6 directo, sin proxy) puede llenar el mapa con claves `i:`; entonces las credenciales cuya ventana venció reciben 429 hasta que las ventanas caducan.
- **I.** `ClaveApiTest.limitadorConcedeHastaElMaximoPorVentanaYSeReiniciaAlVencer`.
- **J.** «¿Por qué el cupo por IP no bloquea cuando el mapa está lleno?» Porque bloquear por IP con el mapa lleno castigaría a todos los clientes legítimos; se prefiere seguir atendiendo y que la autenticación siga exigiendo la clave.

## 3. `AutenticadorColector` (`@Service`, líneas 27–94)

### 3.0 La clase y el record `ContextoColector` (líneas 31–32)

- **A.** `ContextoColector(ContextoFuente contexto, UUID credencialId, String ambito)` es el **principal** de una petición de colector. `HUELLA_FICTICIA = ClaveApi.huella("ficticia-sin-credencial")`.
- **B.** Ser el **único** productor de `IngestaService.ContextoFuente`: la organización y la fuente salen de la fila de la credencial, **nunca** del cuerpo ni de una cabecera.
- **H.** Frontera de confianza del aislamiento multiorganización en el canal máquina a máquina.

| Elemento (líneas) | Resumen |
|---|---|
| `AutenticadorColector(CredencialFuenteRepositorio, LimitadorColector, AuditoriaService)` (42–46) | Inyección por constructor (trivial) |

### 3.1 `ContextoColector autenticar(String cabecera, String ip)` (líneas 48–71)

- **A.** `public`. Lanza `ApiException` 401 o 429.
- **B.** Validar la clave presentada y producir el principal.
- **C.** El valor de `X-Incidesec-Api-Key` y la IP del socket.
- **D.**
  1. `ClaveApi.analizar(cabecera)`. Si no tiene la forma: compara contra la huella ficticia (para igualar el tiempo) y lanza `fallo(ip)`.
  2. `credenciales.buscarVigente(identificador)`: la consulta ya exige credencial `ACTIVA`, no vencida, fuente activa y no borrada, y organización activa.
  3. `ok = coincide(vigente == null ? HUELLA_FICTICIA : vigente.secretoHash(), secreto) && vigente != null`. Siempre se hace **una** comparación, exista o no la fila.
  4. Si falla: `auditarFallo(identificador)` y `fallo(ip)`.
  5. `limitador.reservarCredencial(id)` > 0 → 429 `DEMASIADAS_PETICIONES` con `Retry-After`.
  6. `marcarUso(id)` (fallo tolerado: se registra un aviso sin datos).
  7. Devuelve `ContextoColector(ContextoFuente(org, fuente), id, ambito)`.
- **E.** `ClaveApi`, `CredencialFuenteRepositorio.buscarVigente`, `organizacionYId` y `marcarUso`, `LimitadorColector`, `AuditoriaService.registrar`.
- **F.** El principal, o 401 `CLAVE_API_INVALIDA` / 429 `DEMASIADOS_INTENTOS` / 429 `DEMASIADAS_PETICIONES`. Una `DataAccessException` sube hasta `ColectorFilter`, que responde 503.
- **G.**
  - Clave revocada, vencida, de una fuente inactiva o de una organización suspendida → el **mismo** 401 que una clave inventada.
  - Más de 20 fallos por minuto desde una IP → 429.
- **H.**
  - Un único código de error: el atacante no aprende si el identificador existe ni por qué falló.
  - **Límite:** el cupo por IP se consume **después** de consultar la base, así que no ahorra consultas a un atacante; solo cambia la respuesta a 429 (H-INT-09). Con 256 bits de secreto la fuerza bruta es inviable igualmente.
- **I.** `ColectorIngestaIT.credencialesInvalidasRevocadasVencidasOConFuenteInactivaRecibenElMismo401`, `unaOrganizacionInactivaDejaDeAceptarIngesta`, `ingestaConClaveValidaUsaLaOrganizacionDeLaCredencialNuncaLaDelCuerpo`.
- **J.** «¿Qué impide que un gateway de la empresa A envíe señales a la empresa B?» La organización sale de la credencial validada; ningún DTO de ingesta tiene campo de organización.

### 3.2 Auxiliares

| Elemento (líneas) | Resumen |
|---|---|
| `private ApiException fallo(String ip)` (73–76) | Consume un fallo de la IP: si ya no hay cupo → 429 `DEMASIADOS_INTENTOS`; si no → 401 `CLAVE_API_INVALIDA` |
| `private static ApiException excesoDeFallos(long)` (78–80) | Construye el 429 con los segundos de espera |
| `private void auditarFallo(String identificador)` (83–93) | Si el identificador corresponde a una credencial real (`organizacionYId`), y como máximo una vez por minuto (`permiteAuditarFallo`), registra `COLECTOR_AUTENTICACION_FALLIDA` (entidad `credencial_fuente`, motivo `RECHAZADA`) **sin** el secreto. Un fallo de auditoría solo deja un aviso: no cambia la respuesta |

## 4. `CredencialFuenteRepositorio` (`@Repository`, líneas 17–126)

### 4.0 La clase y sus records

- **A.** `JdbcTemplate`. Records:
  - `Fila` (21–23): `id`, `fuenteId`, `identificadorPublico`, `estado`, `creadaAt`, `creadaPor`, `expiraAt`, `revocadaAt`, `revocadaPor`, `ultimoUsoAt` y `ambito`. **Nunca** incluye la huella;
  - `Vigente` (26–27): `id`, `organizacionId`, `fuenteId`, `secretoHash` y `ambito`. Solo para el autenticador.
- **B.** Acceso a `credenciales_fuente`. Solo guarda la huella; la única lectura que la devuelve es `buscarVigente`.
- **H.** SQL fijo y parametrizado; todas las consultas de administración filtran por `organizacion_id`.

### 4.1 Métodos

| # | Método (líneas) | SQL o efecto | Llamadores |
|---|---|---|---|
| 1 | `private static Instant instante(OffsetDateTime)` (40–42) | `null` o `toInstant()` | `MAPA` |
| 2 | `CredencialFuenteRepositorio(JdbcTemplate)` (46–48) | Trivial | Spring |
| 3 | `UUID insertar(org, fuenteId, identificador, huella, creadaPor, expiraAt)` (50–52) | Delega con `ambito = "INGESTA"` | **Solo** `VerificacionGatewayIT` (H-INT-08) |
| 4 | `UUID insertar(…, String ambito)` (54–60) | `INSERT INTO credenciales_fuente (organizacion_id, fuente_id, identificador_publico, secreto_hash, creada_por, expira_at, ambito) … RETURNING id`; `expira_at` en UTC | `CredencialFuenteService.emitir` |
| 5 | `int contarVigentes(org, fuenteId, ambito)` (63–68) | `count(*) … AND ambito = ? AND estado = 'ACTIVA' AND (expira_at IS NULL OR expira_at > now())` | `crear` y `rotar` |
| 6 | `List<Fila> listar(org, fuenteId)` (70–72) | `SELECT … ORDER BY creada_at DESC` | `CredencialFuenteService.listar` |
| 7 | `Optional<Fila> bloquear(org, fuenteId, id)` (75–77) | `… FOR UPDATE`: serializa rotaciones y revocaciones concurrentes | `rotar` y `revocar` |
| 8 | `int contarVigentes(org, fuenteId)` (80–85) | Igual que el 5 **sin** filtrar el ámbito | `VerificacionGatewayService.verificar` (ver H-INT-13) |
| 9 | `void revocar(org, id, usuario)` (87–90) | `UPDATE … SET estado='REVOCADA', revocada_at=now(), revocada_por=? WHERE … AND estado='ACTIVA'` | `rotar` (solapamiento 0) y `revocar` |
| 10 | `void acotarExpiracion(org, id, expiraAt)` (93–98) | `UPDATE … SET expira_at=? WHERE … AND estado='ACTIVA' AND (expira_at IS NULL OR expira_at > ?)`: **nunca alarga** una expiración menor | `rotar` |
| 11 | `Optional<Vigente> buscarVigente(String identificador)` (104–114) | `JOIN fuentes_integracion` (activa, no borrada) y `JOIN organizaciones` (activa, no borrada); credencial `ACTIVA` y no vencida, con el reloj de la base | `AutenticadorColector.autenticar` |
| 12 | `Optional<UUID[]> organizacionYId(String identificador)` (117–120) | `SELECT organizacion_id, id … WHERE identificador_publico = ?`, aunque no esté vigente | `AutenticadorColector.auditarFallo` |
| 13 | `void marcarUso(UUID id)` (123–125) | `UPDATE … SET ultimo_uso_at = now() … AND (ultimo_uso_at IS NULL OR ultimo_uso_at < now() - interval '1 minute')`: como máximo una escritura por minuto | `autenticar` |

**A–J común de la tabla:**
- **C/F.** Parámetros tipados; filas, conteos o efectos de actualización. Las reglas de estado están en el `WHERE`: un `UPDATE` sobre una fila que ya cambió no hace nada.
- **H.** `buscarVigente` es la «puerta» del canal: concentra en **una** consulta todas las condiciones de vigencia, así que no hay forma de olvidarse de una.
- **I.** `ColectorIngestaIT` (rotación, revocación, organización inactiva).
- **J.** «¿Qué pasa si suspenden la organización mientras su gateway sigue enviando?» El siguiente `buscarVigente` no encuentra la fila (JOIN con `o.activa`) y responde 401.

## 5. `CredencialFuenteService` (`@Service`, líneas 32–183)

### 5.0 La clase

- **A.** `MAX_VIGENTES = 2`, `AMBITOS = {INGESTA, POLITICAS, ORDENES}` (línea 103), `AVISO` (texto para el usuario).
- **B.** Administrar las claves de API de los colectores: listar, crear, rotar y revocar (D-C2-01).
- **H.**
  - **La organización sale del principal:** una fuente o credencial ajena es 404.
  - **Reautenticación** en crear, rotar y revocar (`PoliticaAutenticacionService.reautenticar`, módulo `seguridad`).
  - **La clave completa se muestra una sola vez.**
  - Como máximo 2 vigentes: la segunda existe para **rotar con solapamiento** sin cortar el servicio.
  - **Solo fuentes PUSH** tienen clave de entrada: en una fuente PULL (Wazuh) es IncideSec quien llama.

| Elemento (líneas) | Resumen |
|---|---|
| `CredencialFuenteService(repo, fuentes, auditoria, politicas)` (45–49) | `@Autowired`; reloj del sistema |
| `CredencialFuenteService(…, Clock)` (51–58) | Para pruebas |
| `List<CredencialResponse> listar(actor, fuenteId)` (60–66) | `@Transactional(readOnly)`. Exige la fuente de la organización (404) y mapea con `aRespuesta` |
| `CredencialCreada crear(actor, fuenteId, password, expiraEnDias)` (69–72) | «Compatibilidad»: crea una clave `INGESTA` sin autoridades. **Sin llamadores** en producción ni en pruebas (H-INT-08) |
| `CredencialCreada rotar(actor, fuenteId, id, password, solapamiento, expira)` (114–118) | «Compatibilidad»: sin autoridades, solo sirve para claves `INGESTA`. **Sin llamadores** (H-INT-08) |

### 5.1 `CredencialCreada crear(actor, fuenteId, passwordActual, expiraEnDias, ambito, autoridades)` (líneas 79–101)

- **A.** `@Transactional`.
- **B.** Emitir una clave nueva de una función concreta.
- **C.** El actor, la fuente, la contraseña actual (no se guarda ni se registra), la expiración opcional (1 a 365 días, validada en el DTO), el ámbito y las autoridades del usuario (las pasa el controlador desde `Authentication`).
- **D.**
  1. Ámbito vacío → `INGESTA`; desconocido → 400 `AMBITO_INVALIDO`.
  2. `exigirPermisoDeAmbito` → 403 si falta el permiso que esa clave podrá ejercer.
  3. `politicas.reautenticar(actor, password, "CREAR_CREDENCIAL_FUENTE")`.
  4. `exigirFuentePush` bloquea la fuente (`FOR UPDATE`) y exige `PUSH` → 409 `FUENTE_NO_PUSH`.
  5. `POLITICAS` u `ORDENES` en una fuente que no es `CORREO` → 409 `AMBITO_INVALIDO`.
  6. Fuente `CORREO` con una clave vigente de ese ámbito → 409 `GATEWAY_YA_REGISTRADO` (**un solo gateway** por fuente y función; para cambiarla se rota).
  7. Dos vigentes → 409 `LIMITE_CREDENCIALES`.
  8. `emitir` y auditoría `CREDENCIAL_FUENTE_CREADA` con `fuenteId`, `identificadorPublico`, `expiraAt` y `ambito` (nunca el secreto).
- **E.** `PoliticaAutenticacionService`, `FuenteRepositorio.bloquear`, `CredencialFuenteRepositorio`, `ClaveApi`, `AuditoriaService.registrarDetalle`.
- **F.** `CredencialCreada` con `claveApi` completa **una vez** (201).
- **G.** Una analista con `FUENTES_GESTIONAR` pero sin `CORREO_LIBERAR_APROBAR` no puede emitir una clave `ORDENES`: esa clave podría confirmar liberaciones, un poder que ella no tiene.
- **H.** **Separación de funciones:** quien crea la clave obtiene su poder, así que necesita el permiso correspondiente.
- **I.** `ColectorIngestaIT.laClaveSeMuestraUnaVez…`, `soloLasFuentesPushTienenClave…`, `PoliticasCorreoIT.cadaClaveSirveSoloParaSuFuncion…`.
- **J.** «¿Por qué una sola clave por función en el gateway de correo?» Las órdenes se atribuyen a la credencial que las toma; con dos gateways activos no se sabría cuál ejecutó una liberación.

### 5.2 `CredencialCreada rotar(actor, fuenteId, credencialId, password, solapamientoHoras, expiraEnDias, autoridades)` (líneas 121–141)

- **D.**
  1. Bloquea la credencial (404 si no es de esa organización y fuente) y exige el permiso de **su** ámbito.
  2. Reautentica (`ROTAR_CREDENCIAL_FUENTE`) y exige la fuente PUSH.
  3. **Vuelve a bloquear** la misma fila (lectura redundante, H-INT-07) y exige que esté vigente → 409 `ESTADO_INVALIDO`.
  4. Dos vigentes de ese ámbito → 409 `LIMITE_CREDENCIALES`.
  5. Solapamiento: `null` → 24 h; 0 → revoca la anterior en el acto; si no, `acotarExpiracion(ahora + horas)`.
  6. Emite la nueva **con el mismo ámbito** y audita `CREDENCIAL_FUENTE_ROTADA`.
- **G.** Rotación con 24 h de solapamiento: el gateway puede seguir con la clave anterior mientras el operador instala la nueva.
- **H.** La rotación conserva la función: no sirve para convertir una clave `INGESTA` en `ORDENES`.
- **I.** `ColectorIngestaIT.rotacionConSolapamientoLimiteDeVigentesYRevocacionDeLaAnterior`.
- **J.** «¿Qué pasa si rotan dos veces seguidas?» La segunda encuentra dos vigentes y responde `LIMITE_CREDENCIALES` hasta que caduque o se revoque una.

### 5.3 `CredencialResponse revocar(actor, fuenteId, credencialId, passwordActual)` (líneas 143–154)

- **D.** Reautentica (`REVOCAR_CREDENCIAL_FUENTE`), exige la fuente (404), bloquea la credencial (404), exige `ACTIVA` (409 `ESTADO_INVALIDO`), revoca, audita `CREDENCIAL_FUENTE_REVOCADA` y devuelve la fila actualizada.
- **H.** **No** aplica `exigirPermisoDeAmbito`: quien tiene `FUENTES_GESTIONAR` puede revocar una clave `POLITICAS` u `ORDENES` (H-INT-04). Revocar reduce poder, pero interrumpe el canal del gateway.
- **I.** `ColectorIngestaIT.rotacionConSolapamiento…`.

### 5.4 Auxiliares

| Elemento (líneas) | Resumen |
|---|---|
| `private static void exigirPermisoDeAmbito(String, Set<String>)` (106–111) | `POLITICAS` exige `PERM_CORREO_POLITICAS_PUBLICAR`; `ORDENES` exige `PERM_CORREO_LIBERAR_APROBAR`; si falta → 403 `ACCESO_DENEGADO` |
| `private CredencialCreada emitir(org, fuenteId, usuario, expiraEnDias, ambito)` (156–161) | `ClaveApi.generar()`, inserta **solo la huella** y devuelve la clave completa con el `AVISO` |
| `private Fila exigirFuentePush(org, fuenteId)` (163–169) | `fuentes.bloquear` (404) y exige `PUSH` (409 `FUENTE_NO_PUSH`) |
| `private static ApiException limite()` (171–173) | 409 `LIMITE_CREDENCIALES` |
| `private static boolean vigente(Fila, Instant)` (175–177) | `ACTIVA` y sin vencer según el reloj de la aplicación |
| `private static CredencialResponse aRespuesta(Fila, Instant)` (179–182) | Proyección sin huella ni secreto |

## 6. `CredencialFuenteController` (`@RestController`, `/api/integraciones/fuentes/{fuenteId}/credenciales`, líneas 31–73)

| Método (líneas) | HTTP | Permiso | Servicio |
|---|---|---|---|
| `CredencialFuenteController(CredencialFuenteService)` (37–39) | — | — | Inyección |
| `listar(actor, fuenteId)` (41–45) | `GET` | `PERM_FUENTES_LEER` | `listar` |
| `crear(actor, fuenteId, CrearCredencialRequest, Authentication)` (47–55) | `POST`, 201 | `PERM_FUENTES_GESTIONAR` | `crear` con las autoridades de `auth` |
| `rotar(actor, fuenteId, id, RotarCredencialRequest, Authentication)` (57–65) | `POST /{id}/rotar`, 201 | `PERM_FUENTES_GESTIONAR` | `rotar` con autoridades |
| `revocar(actor, fuenteId, id, RevocarCredencialRequest)` (67–72) | `POST /{id}/revocar` | `PERM_FUENTES_GESTIONAR` | `revocar` |

**A–J común:**
- **B.** Traducir HTTP a llamadas del servicio, sin lógica.
- **C.** Ningún endpoint recibe `organizacionId`: sale de `@AuthenticationPrincipal UsuarioAutenticado`.
- **F.** Lo que devuelve el servicio. Errores: `GlobalExceptionHandler` (módulo `seguridad`).
- **H.** Las autoridades se copian de `Authentication` a un `Set` para que el servicio decida el permiso del ámbito sin depender de Spring.
- **I.** `ColectorIngestaIT`, `PoliticasCorreoIT`. Frontend: `fuentesApi.credencialesGateway`, `crearCredencialGateway`, `rotarCredencialGateway` y `revocarCredencialGateway` (`CredencialesGatewayDialog.tsx`).
- **J.** «¿Dónde se ve la clave después?» En ninguna parte: `CredencialResponse` no lleva ni el secreto ni la huella.

## 7. Preguntas de defensa del archivo

1. **«Si roban la base, ¿pueden usar las claves de los gateways?»** No. Solo hay SHA-256 de secretos de 256 bits; no se puede invertir.
2. **«¿Cómo se detecta un uso indebido?»** `COLECTOR_AUTENTICACION_FALLIDA` en la auditoría de la organización dueña (como máximo una vez por minuto) y `ultimo_uso_at` en la credencial.
3. **«¿Qué pasa si se reinicia el backend?»** Los contadores del limitador vuelven a cero (límite documentado). Las credenciales están en PostgreSQL y siguen valiendo.
