# 07_INTEGRACIONES — Conexiones salientes seguras y credenciales salientes cifradas (V7)

> Código (67 métodos y constructores explícitos):
> - `servicio/DestinoSaliente.java` (235 líneas, 4 tipos, 17);
> - `servicio/ClienteHttpsFijado.java` (241 líneas, 3 tipos, 14);
> - `servicio/CifradoCredenciales.java` (131 líneas, 3 tipos, 10);
> - `repositorio/CredencialSalienteRepositorio.java` (114 líneas, 4 tipos, 14);
> - `servicio/CredencialSalienteService.java` (194 líneas, 1 tipo, 12).
>
> Tabla `credenciales_salientes_fuente` (V7, aplicada en `Incidesec_test` el 2026-11-13). Verificado el 2026-11-24 en `198693f`. Plantilla A–J: ver `01_CONFIGURACION_Y_CADENA_DEL_COLECTOR.md`.

**Por qué existe este lote.** Cuando IncideSec **llama** a un servidor que eligió un usuario (el Wazuh de una empresa), aparecen dos riesgos:
- **SSRF:** usar el backend para alcanzar la red interna o los metadatos de la nube;
- **robo de credenciales:** guardar o enviar la contraseña de servicio a donde no corresponde.

Este lote los cierra con tres capas: el destino validado, la conexión a la IP fijada con TLS verificado y el cifrado ligado al destino.

## 1. `DestinoSaliente` (`final`, líneas 24–235)

### 1.0 La clase y sus tipos

- **A.** Tipos internos:
  - record `Confiable(host, puerto, fijada)` (32–57): un recurso confiable **administrado por el operador**;
  - record `Validado(uri, direccion, puerto, confiableAdministrado)` (72–73);
  - clase `Rechazado` (75–86), sin pila, con un código.

  Campos: puertos permitidos, mapa de confiables por `host:puerto` y un resolutor inyectable. `TIMEOUT_DNS_SEGUNDOS = 3`.
- **B.** Validar destinos de peticiones salientes contra SSRF.
- **H. Reglas:**
  - solo `https`, sin credenciales, consulta ni fragmento, y con un puerto de la lista;
  - el nombre se resuelve y **todas** las direcciones deben ser públicas (basta **una** interna para rechazar: DNS con respuestas mixtas);
  - los destinos internos del laboratorio solo con el par exacto `host:puerto` en la lista del operador. Esa excepción **solo** relaja «dirección privada» (RFC 1918 y ULA): *loopback*, `any`, *link-local* (incluido `169.254.169.254`), *multicast*, reservadas y formas engañosas se siguen rechazando;
  - los códigos de rechazo son para la **auditoría**: hacia el usuario hay **un** error genérico (si no, serían un oráculo de DNS y de puertos internos).

  Su Javadoc dice «todavía no hay cliente HTTP»: está desactualizado, porque `ClienteHttpsFijado` existe (H-INT-07).

### 1.1 Elementos de `Confiable` y `Rechazado`

| Elemento (líneas) | Resumen |
|---|---|
| Constructor **compacto** `Confiable { … }` (33–36) | Host en minúsculas y sin punto final (forma canónica de la clave) |
| `Confiable(String host, int puerto)` (38–40) | Sin IP fijada |
| `static Confiable de(String texto)` (43–52) | `host:puerto` o `host:puerto=ip`. La IP debe ser un **literal**: aquí nunca se resuelve un nombre. Una forma mala → `IllegalStateException` (el arranque falla) |
| `String clave()` (54–56) | `host:puerto` |
| `Rechazado(String codigo)` (78–81) | Excepción ligera |
| `Rechazado.codigo()` (83–85) | El código |

### 1.2 Elementos de la clase

| Elemento (líneas) | Resumen |
|---|---|
| `static InetAddress literal(String)` (60–69) | IPv4 canónica (sin `numericoNoCanonico`) o IPv6 (con o sin corchetes) sin consulta DNS; `null` si no es un literal |
| `DestinoSaliente(Set<Integer>, Set<Confiable>, Function<String, List<InetAddress>>)` (92–98) | Un confiable duplicado → `IllegalStateException` |
| `static List<InetAddress> resolutorSistema(String host)` (103–120) | `InetAddress.getAllByName` en un `CompletableFuture` con **3 s** de plazo. Un fallo, una demora o una interrupción equivalen a «no resuelve» |
| `Validado validarRedireccion(String)` (151–153) | Valida una redirección como un destino nuevo. **Sin llamadores en producción**: el cliente **no** sigue redirecciones (H-INT-08) |
| `static boolean admitidaParaConfiable(InetAddress)` (159–171) | Nunca *any*, *loopback*, *link-local* ni *multicast*. IPv4: RFC 1918 o pública (nunca CGNAT ni reservadas). IPv6: no `::/96`; ULA `fc00::/7` o pública |
| `static boolean cgnat(InetAddress)` (174–177) | `100.64.0.0/10` (Tailscale asigna ahí sus IPv4) |
| `static boolean numericoNoCanonico(String host)` (180–188) | `true` si parece IPv4 pero no es un cuadrante canónico: `0177.0.0.1`, `0x7f.1`, `2130706433` o `127.1` (cada pila los lee distinto) |
| `private static boolean primeros12Ceros(byte[])` (190–193) | `::/96` |
| `static boolean publica(InetAddress)` (195–217) | Rechaza *any*, *loopback*, *link-local*, privadas y *multicast*. IPv4 → `publicaIpv4`. IPv6: no `::/96`; las mapeadas `::ffff:a.b.c.d` se evalúan como IPv4; NAT64 `64:ff9b::/96` igual, y `64:ff9b:1::/48` (uso local) se rechaza; solo unicast global `2000::/3`, sin Teredo (`2001::/32`), documentación (`2001:db8::/32`) ni 6to4 (`2002::/16`) |
| `private static boolean publicaIpv4(byte[])` (219–234) | Rechaza `0/8`, `10/8`, `127/8`, ≥ `224`, CGNAT, `169.254/16`, `172.16/12`, `192.168/16`, `192.0.0/24`, TEST-NET-1/2/3, el relé 6to4 `192.88.99/24` y *benchmarking* `198.18/15` |

### 1.3 `Validado validar(String url)` (líneas 122–148)

- **D.**
  1. `URI.create`; si falla → `DESTINO_INVALIDO`.
  2. Exige `https`, host, sin `userinfo`, consulta ni fragmento, y sin un `host:` con el puerto vacío → si no, `DESTINO_INVALIDO`.
  3. Puerto (443 por defecto) en la lista → si no, `PUERTO_NO_PERMITIDO`.
  4. Host en minúsculas y sin punto final; una forma numérica no canónica → `DESTINO_INVALIDO`.
  5. Si es un confiable: usa su IP fijada (o el host, si es un literal) **sin DNS**. Si no, el resolutor.
  6. Sin direcciones → `DESTINO_NO_RESUELVE`.
  7. Cada dirección: confiable → `admitidaParaConfiable`, o `cgnat` **solo** con una IP fijada; si no, `publica`. Una sola que no pase → `DESTINO_INTERNO`.
  8. Devuelve la **primera** dirección: el cliente debe conectar a ella y **no** volver a resolver.
- **G.**
  - `https://169.254.169.254/` → `DESTINO_INTERNO`.
  - `https://wazuh.lab:9200` con `wazuh.lab:9200=100.64.0.10` configurado (valores de ejemplo) → válido, sin DNS.
- **I.** `DestinoSalienteTest` (12 pruebas).
- **J.** «¿Y el DNS *rebinding*?» Se valida y se conecta a la **misma** IP: el cliente no vuelve a resolver el nombre.

## 2. `ClienteHttpsFijado` (`final`, líneas 30–241)

### 2.0 La clase y sus tipos

- **A.**
  - record `Respuesta(estado, cuerpo)` (32–36), con `texto()` (33–35): el cuerpo en UTF-8;
  - clase `Fallo` (38–49), sin pila, con un código para la auditoría.

  `MAX_CABECERAS = 16 KiB`; un `ScheduledExecutorService` **vigía** (hilo *daemon* `incidesec-vigia-saliente`).
- **B.** Un cliente HTTPS **mínimo** para peticiones a un destino ya validado.
- **H.**
  - Conecta a la **dirección fijada** (sin DNS *rebinding*).
  - Verifica el certificado contra el **nombre original** (SNI e identificación de *endpoint* `HTTPS` del JDK; nunca *trust-all*).
  - No sigue redirecciones; limita las cabeceras, el cuerpo y el tiempo total; solo TLS 1.2 y 1.3.
  - HTTP/1.1 con `Connection: close`.
  - **Alternativa** (análisis de esta documentación; el código no la menciona): `java.net.http.HttpClient`. Resuelve el nombre por su cuenta, así que no permite fijar la IP y a la vez verificar el nombre, y no ofrece un plazo total que cubra el *handshake*.

| Elemento (líneas) | Resumen |
|---|---|
| `Respuesta.texto()` (33–35) | Cuerpo en UTF-8 |
| `Fallo(String codigo)` (41–44) | Excepción sin pila |
| `Fallo.codigo()` (46–48) | El código |
| `ClienteHttpsFijado(tls, maxCuerpo, msConexion, msLectura, msTotal)` (61–63) | Producción: `direccionReal = identity` |
| `ClienteHttpsFijado(…, UnaryOperator<InetSocketAddress>)` (65–72) | Paquete: las pruebas llevan la dirección fijada a un simulador en *loopback* |
| `static String codigo(IOException)` (109–129) | Código fijo de diagnóstico (B12): `CONEXION_RECHAZADA`, `SIN_RUTA`, `SIN_CONEXION`, `TLS_CERTIFICADO_VENCIDO` (se mira primero: el JDK lo envuelve), `TLS_CA_NO_CONFIABLE`, `TLS_NOMBRE_NO_COINCIDE` o `TLS_NO_VERIFICADO`. Nunca la URL, la IP ni el texto de la excepción |
| `private static void cerrar(Socket)` (137–143) | Cierra sin propagar |
| `private static boolean prohibido(String)` (145–147) | Caracteres < `0x20` o `0x7F` (inyección de cabeceras o de la línea de petición) |
| `private static void escribir(OutputStream, metodo, ruta, host, puerto, cabeceras, cuerpo)` (149–163) | Línea de petición, `Host` (IPv6 entre corchetes, con el puerto si no es 443), `Connection: close`, `Accept: application/json`, `User-Agent: IncideSec-colector`; cada cabecera con un nombre `[A-Za-z0-9-]{1,64}` y un valor sin controles (si no → `SOLICITUD_INVALIDA`); `Content-Type` JSON si hay cuerpo; `Content-Length` |
| `private Respuesta leer(InputStream, long limite)` (165–203) | Línea de estado `HTTP/1.x NNN` (si no → `RESPUESTA_INVALIDA`); cabeceras ≤ 16 KiB; `content-length` y `chunked`; **3xx → `REDIRECCION_NO_PERMITIDA`**; un `Content-Length` mayor que el máximo → `RESPUESTA_DEMASIADO_GRANDE`; el cuerpo, por *chunked*, por longitud o hasta el cierre |
| `private static long trozo(String)` (205–214) | Tamaño hexadecimal de un *chunk*, sin extensiones; un número inválido o negativo → `RESPUESTA_INVALIDA` |
| `private void copiar(InputStream, ByteArrayOutputStream, long n, long limite)` (216–229) | Lee en bloques de 8 KiB: plazo total (servidor que gotea bytes), un cierre prematuro → `RESPUESTA_INVALIDA` (salvo «hasta el fin») y el tope del cuerpo |
| `private static String linea(InputStream, long limite)` (231–240) | Lee hasta `\n` (descarta `\r`); EOF → `RESPUESTA_INVALIDA`; > 16 KiB → `RESPUESTA_DEMASIADO_GRANDE`; plazo total |

### 2.1 `Respuesta enviar(Validado destino, String metodo, String ruta, Map<String, String> cabeceras, byte[] cuerpo)` (líneas 74–103)

- **D.**
  1. Host sin corchetes. La ruta debe empezar por `/` y no tener controles; solo `GET` o `POST` → si no, `SOLICITUD_INVALIDA`.
  2. Límite total = ahora + `msTotal`; programa el **vigía**, que cierra el socket al vencer, aunque el servidor gotee bytes durante el *handshake*.
  3. `connect(dirección fijada, msConexion)` y `soTimeout = msLectura`.
  4. `createSocket(base, host, puerto, true)` con `EndpointIdentificationAlgorithm = "HTTPS"` (el certificado se compara con el **host**, no con la IP), SNI si el host no es una IP, y protocolos TLS 1.3 y 1.2.
  5. *Handshake*, `escribir` y `leer`.
  6. Un `Fallo` se propaga. Una `IOException` → `TIEMPO_AGOTADO` (si fue por tiempo) o `codigo(e)`. En `finally` cancela el vigía.
- **E.** `DestinoSaliente.Validado`; JSSE del JDK.
- **F.** `Respuesta` o `Fallo` con un código cerrado.
- **I.** `ClienteHttpsFijadoTest` (6 pruebas): `conectaALaIpFijadaVerificaElNombreYLeeChunked`, `certificadoDeOtroNombreOAutofirmadoNoConfiableSeRechaza`, `noSigueRedireccionesNiAceptaRespuestasGrandesNiLentas`, `elPlazoTotalCortaUnHandshakeQueNuncaTermina`, `cabecerasYRutasConSaltosDeLineaSeRechazan` y `certificadoVencidoYPuertoCerradoDanCodigosDeDiagnosticoSinDatos`.
- **J.** «¿Qué pasa con un Wazuh con certificado autofirmado?» Falla con `TLS_CA_NO_CONFIABLE`, salvo que el operador cargue su CA en `incidesec.integraciones.wazuh.truststore`.

## 3. `CifradoCredenciales` (`final`, líneas 31–131; *bean* en `WazuhPullConfig`)

### 3.0 La clase y sus tipos

- **A.**
  - record `Cifrado(datos, version)` (33–38) con `toString()` (35–37), que devuelve `Cifrado[<versión>]` sin los datos;
  - clase `Ilegible` (41–45) con el constructor `Ilegible()` (42–44) y el mensaje fijo `CREDENCIAL_ILEGIBLE`: **nunca** revela si la causa fue una alteración, otra clave, otro destino u otra fila.

  `NONCE = 12` bytes, etiqueta de 128 bits, `SecureRandom`, `versionActual` y un mapa versión → clave.
- **B.** Cifrar las credenciales **salientes** con AES-256-GCM de la JCA, sin criptografía propia (V7, D-SEC-V7).
- **H.**
  - **Nonce** aleatorio de 96 bits por cifrado. Formato almacenado: `nonce(12) ‖ cifrado ‖ etiqueta(16)`. Atajo anotado en el código: seguro hasta unos 2³² cifrados con una misma clave (NIST SP 800-38D); con ese volumen habría que rotar.
  - **Datos asociados (AAD)** = `organización|fuente|propósito|instancia de destino|versión`. Copiar el cifrado a otra fila, otra organización u otro propósito, o cambiar el destino de la fuente, lo vuelve **indescifrable**: la credencial nunca se envía a otro servidor.
  - **Clave maestra fuera** de la base y del repositorio: `INCIDESEC_CREDENCIALES_CLAVE` o `INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO` (en Linux, systemd *credentials* o Docker *secrets*; en el laboratorio Windows, el lanzador la guarda con DPAPI). Son 32 bytes en Base64.
  - **Versión** = `v1:` + 12 hex del SHA-256 de la clave (no reversible).
  - Claves anteriores (solo para descifrar) en `INCIDESEC_CREDENCIALES_CLAVES_ANTERIORES`.

### 3.1 Elementos

| Elemento (líneas) | Resumen |
|---|---|
| `CifradoCredenciales(String actual, String anteriores)` (55–70) | Sin clave → `versionActual = null` (no disponible). Con clave: la registra y añade las anteriores (`putIfAbsent`) |
| `private static SecretKey clave(String base64)` (72–81) | Base64 inválido o ≠ 32 bytes → `IllegalStateException` **sin** el valor |
| `static String version(SecretKey)` (83–90) | `v1:` + 6 bytes de SHA-256 en hexadecimal |
| `boolean disponible()` (92–94) | Hay clave actual |
| `String versionActual()` (96–98) | — |
| `static byte[] aad(org, fuente, proposito, instancia, version)` (100–102) | Concatenación con `|` en UTF-8 |
| `Cifrado cifrar(org, fuente, proposito, instancia, byte[] secreto)` (104–117) | No disponible → `IllegalStateException`. *Nonce* aleatorio, `AES/GCM/NoPadding` con la clave actual y el AAD, `doFinal`. Devuelve `nonce ‖ ct` y la versión. Un error → «No se pudo cifrar» (sin datos) |
| `byte[] descifrar(org, fuente, proposito, instancia, byte[] datos, String version)` (119–130) | Una versión desconocida o datos demasiado cortos → `Ilegible`. Descifra con el AAD **actual**: cualquier diferencia → `Ilegible` |

- **I.** `CifradoCredencialesTest` (5 pruebas): `idaYVueltaYNonceDistintoEnCadaCifrado`, `alteracionClaveIncorrectaYSustitucionEntreFilasFallan`, `reinicioYRotacionDeLaClaveMaestra`, `sinClaveNoHayCifradoYUnaClaveInvalidaAbortaElArranque` y `unaCredencialV7RevocadaNoCaeALaReferenciaDelOperador`.
- **J.** «Si roban la base, ¿obtienen la contraseña de Wazuh?» No sin la clave maestra, que no está ni en la base ni en el repositorio.

## 4. `CredencialSalienteRepositorio` (`@Repository`, líneas 17–114)

### 4.0 Records

| Record (líneas) | Componentes | `toString` |
|---|---|---|
| `Metadatos` (20–21) | `id`, `proposito`, `usuario`, `estado`, `creadaAt`, `ultimoUsoAt` y `revocadaAt` | Implícito: **no** contiene secretos (sale por la API) |
| `Activa` (24–29) | `id`, `usuario`, `cifrado` y `version` | **Explícito** (26–28): `Activa[<id>]` |
| `PorRecifrar` (32–38) | `id`, `organizacionId`, `fuenteId`, `proposito`, `endpoint`, `configuracion`, `cifrado` y `version` | **Explícito** (35–37): `PorRecifrar[<id>]` |

### 4.1 Métodos

| # | Método (líneas) | SQL o efecto |
|---|---|---|
| 1 | `CredencialSalienteRepositorio(JdbcTemplate)` (42–44) | Trivial |
| 2 | `boolean disponible()` (46–48) | `to_regclass('public.credenciales_salientes_fuente') IS NOT NULL`. Sin la V7, el servicio responde 503 |
| 3 | `private static Instant i(OffsetDateTime)` (50–52) | Conversión |
| 4 | `List<Metadatos> listar(org, fuenteId)` (54–60) | Sin el cifrado; hasta 50 |
| 5 | `Optional<Activa> activa(org, fuenteId, proposito)` (62–68) | La `ACTIVA` con su cifrado (uso interno) |
| 6 | `boolean existe(org, fuenteId, proposito)` (70–74) | Hay o hubo filas de ese propósito |
| 7 | `UUID insertar(org, fuenteId, proposito, usuario, cifrado, version, creadaPor)` (76–81) | `INSERT … RETURNING id` |
| 8 | `int revocarActiva(org, fuenteId, proposito, usuario)` (84–89) | Revoca la `ACTIVA` (0 o 1). Rotar = revocar + insertar en la **misma** transacción |
| 9 | `int revocarTodas(org, fuenteId, usuario)` (91–96) | Revoca todas las activas de la fuente. **Sin llamadores** (H-INT-08) |
| 10 | `void marcarUso(UUID)` (98–100) | `ultimo_uso_at = now()` de una `ACTIVA` |
| 11 | `List<PorRecifrar> porRecifrar(versionActual, limite)` (102–109) | **Global:** activas con otra versión de clave, de fuentes no borradas, con el endpoint y la configuración actuales, `FOR UPDATE OF c` |
| 12 | `void recifrar(id, cifrado, version)` (111–113) | Reescribe el cifrado y la versión de una `ACTIVA` |

**A–J común:** **H** las lecturas de metadatos **nunca** devuelven el cifrado. **I** `CredencialesSalientesIT`, `PrecongelacionBdTemporalIT.v7CifraRotaAislaRevocaYRecifraConLaClaveNueva`.

## 5. `CredencialSalienteService` (líneas 33–194; *bean* en `WazuhPullConfig`)

### 5.0 La clase

- **A.** Implementa `WazuhPullService.AlmacenCredenciales`. `PROPOSITOS = {INDEXER, MANAGER}`, `ENTIDAD = "fuente_integracion"`, `MAX_SECRETO = 1024`.
- **B.** Credenciales de servicio de una fuente `WAZUH` registradas **desde la interfaz**.
- **H.**
  - La organización sale de la sesión; una fuente ajena es 404.
  - Registrar y revocar exigen `FUENTES_GESTIONAR` (en el controlador) y reautenticación.
  - Una sola `ACTIVA` por propósito: registrar otra la **rota**.
  - El secreto **nunca** se devuelve, se registra ni se audita.
  - Los JWT del Manager nunca se guardan.

| Elemento (líneas) | Resumen |
|---|---|
| `CredencialSalienteService(repo, fuentes, cifrado, auditoria, politicas)` (46–53) | Inyección |
| `boolean disponible()` (56–58) | Hay clave maestra **y** tabla V7 |
| `private void exigirDisponible()` (60–65) | Si no → 503 `CREDENCIALES_SALIENTES_NO_DISPONIBLE` |
| `static String instancia(Fila, String proposito)` (68–71) | `INDEXER` → el endpoint de la fuente; `MANAGER` → `configuracion.managerUrl`; normalizado a `host:puerto` |
| `private Fila fuenteWazuh(org, fuenteId, boolean bloquear)` (73–77) | Con o sin `FOR UPDATE`; 404, o 409 `FUENTE_NO_VERIFICABLE` si no es `WAZUH` |
| `List<Metadatos> listar(actor, fuenteId)` (79–84) | `readOnly`; exige que esté disponible y la fuente |
| `private static ApiException invalida(String)` (191–193) | 400 `CREDENCIAL_INVALIDA` |

### 5.1 `List<Metadatos> registrar(actor, fuenteId, proposito, usuario, char[] secreto, passwordActual)` (líneas 86–120)

- **A.** `@Transactional`.
- **D.**
  1. Exige que esté disponible y reautentica (`REGISTRAR_CREDENCIAL_SALIENTE`).
  2. Propósito `INDEXER` o `MANAGER`; usuario `[A-Za-z0-9._@-]{1,128}`; secreto de 1 a 1024 caracteres sin controles.
  3. Bloquea la fuente (serializa rotaciones concurrentes) y calcula la instancia del propósito; sin URL → 409 `FUENTE_SIN_DESTINO`.
  4. Codifica en UTF-8 (≤ 1024 bytes), cifra con el AAD y **pone a cero** el arreglo de bytes en claro.
  5. `revocarActiva` (si revocó, es una rotación) e `insertar`.
  6. Audita `CREDENCIAL_SALIENTE_REGISTRADA` o `_ROTADA` con `PROPOSITO:…`.
  7. En `finally`, pone a cero el `char[]` recibido.
- **H.** El borrado en memoria es **parcial**: el controlador recibe el secreto como `String` en el DTO y `new String(secreto)` crea otra copia inmutable (H-INT-06).
- **I.** `CredencialesSalientesIT.registraRotaYRevocaSinExponerElSecretoYSobreviveAlReinicio`, `permisosYEntradasManipuladas`, `registrosConcurrentesDejanUnaSolaActiva`.

### 5.2 `List<Metadatos> revocar(actor, fuenteId, proposito, passwordActual)` (líneas 122–133)

- **D.** Exige que esté disponible, reautentica (`REVOCAR_CREDENCIAL_SALIENTE`), valida el propósito, bloquea la fuente, revoca la activa (ninguna → 404 `Credencial`) y audita `CREDENCIAL_SALIENTE_REVOCADA`.
- **H.** Tras revocar, el cliente PULL **no** vuelve a la referencia del operador (`gestiona` sigue siendo `true`).

### 5.3 `Optional<Credencial> buscar(UUID org, Fila f, String proposito)` (líneas 139–157) y `boolean gestiona(…)` (líneas 159–163)

- **`buscar`:**
  - **D.** No disponible → vacío. Lee la `ACTIVA` y descifra con la instancia **actual** de la fuente; si lo logra, `marcarUso` y devuelve `Credencial(usuario, contraseña)`. `Ilegible` → un aviso en el registro (organización, fuente y propósito, sin datos) y vacío.
  - **H.** Si el destino de la fuente cambió desde el registro, la credencial **no se descifra**, y el cliente falla con `CREDENCIAL_NO_DISPONIBLE`.
- **`gestiona`:** `repo.disponible() && repo.existe(…)`. Mira **solo la tabla**, no la clave: con filas V7 y **sin** clave maestra no se cae a la referencia del operador (auditoría del 2026-11-13, M1).
- **I.** `CredencialesSalientesIT.otraOrganizacionNoVeNiUsaLaCredencial`, `sinClaveMaestraFallaDeFormaSegura`.

### 5.4 `int recifrarPendientes()` (líneas 165–189)

- **B.** Rotación de la clave maestra: volver a cifrar con la clave actual las `ACTIVA` cifradas con una anterior.
- **D.** No disponible → 0. Hasta 500 filas de `porRecifrar`: reconstruye una `Fila` mínima para calcular la instancia, descifra, cifra con la versión actual, `recifrar` y pone a cero los bytes. Una `Ilegible` → aviso (clave anterior ausente o destino cambiado).
- **H.** Según su Javadoc es un «procedimiento del OPERADOR, sin endpoint». **No tiene ningún llamador en producción**: ni endpoint, ni tarea programada, ni *runner* (solo `PrecongelacionBdTemporalIT`). Hoy no hay forma de ejecutar la rotación sin modificar código (H-INT-08). Su Javadoc repite la misma frase dos veces (H-INT-07).
- **I.** `PrecongelacionBdTemporalIT.v7CifraRotaAislaRevocaYRecifraConLaClaveNueva`.

## 6. Preguntas de defensa del archivo

1. **«¿Pueden usar IncideSec para escanear la red interna?»** No: solo `https`, puertos permitidos, todas las IP públicas (salvo los recursos que fija el operador) y un error genérico hacia el usuario.
2. **«¿Por qué un cliente HTTP propio?»** Para conectar a la IP validada sin volver a resolver, verificando a la vez el certificado contra el nombre, con un plazo total y sin redirecciones.
3. **«¿Qué pasa si alguien cambia el endpoint de la fuente a su propio servidor?»** La credencial V7 deja de descifrarse (el AAD incluye el destino) y la del operador no coincide con el destino: no se envía a ninguna parte.
