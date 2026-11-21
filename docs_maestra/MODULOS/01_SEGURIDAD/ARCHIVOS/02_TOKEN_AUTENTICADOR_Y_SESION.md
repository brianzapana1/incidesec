# Lote 1 (parte B): TokenService, SesionAutenticador, SesionAuthentication, UsuarioAutenticado y SesionService

Esta parte explica **qué es** el token de sesión, cómo se convierte en identidad en cada petición y cómo se controla su vida (inactividad, techo, rotación y revocación). Va precedida de `01_SECURITYCONFIG_FILTRO_Y_CSRF.md`.

Código leído completo el 2026-11-19 (HEAD `2fd509b`). No se ejecutaron pruebas.

| # | Archivo | Líneas |
|---|---|---|
| 5 | `backend/src/main/java/com/incidesec/backend/seguridad/servicio/TokenService.java` | 41 |
| 6 | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionAutenticador.java` | 78 |
| 7 | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionAuthentication.java` | 27 |
| 8 | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/UsuarioAutenticado.java` | 7 |
| 9 | `backend/src/main/java/com/incidesec/backend/seguridad/servicio/SesionService.java` | 101 |

---

# 5. `TokenService.java`

## A. Identificación

| Campo | Valor |
|---|---|
| Ruta | `backend/src/main/java/com/incidesec/backend/seguridad/servicio/TokenService.java` |
| Clase | `public final class TokenService`. Constructor privado y métodos `static`. **No es un bean** de Spring, aunque se llame «Service» y esté en `servicio/`. |
| Responsabilidad | Generar el token **opaco**, comprobar su forma y calcular el hash que se guarda en la base. |
| Por qué en `servicio/` | Es una utilidad que usan los servicios de sesión. Su ubicación y su nombre son históricos: el JWT anterior era un servicio (D5, superada por D99). No se puede afirmar más sin una fuente. |
| Capa | Utilidad criptográfica. |
| Relaciones | `EmisorSesion` (genera y hashea), `SesionService.rotar` (genera y hashea), `SesionAutenticador` (forma y hash), `SesionCookieFilter` (forma) y `AuthService` (hash de las claves del limitador). |

## B. Flujo previo

| Pregunta | Respuesta |
|---|---|
| ¿Quién lo llama? | Al crear una sesión (`EmisorSesion.emitir`), al rotarla (`SesionService.rotar`) y en cada petición (`SesionCookieFilter`, `SesionAutenticador`). |
| ¿Qué recibe? | Nada (`generar`) o una cadena. |
| ¿Qué devuelve? | El token (43 caracteres), un booleano o el hash hexadecimal (64 caracteres). |
| ¿Qué pasaría si no existiera? | No habría fuente de aleatoriedad segura ni hash común. Si cada clase calculara el hash a su manera, los valores no coincidirían y ninguna sesión se encontraría. |

## C. Código

- **Líneas 11–14, Javadoc.** Define el token **opaco**: 32 bytes de `SecureRandom` en base64url sin relleno (43 caracteres, nunca con `.`). No contiene datos y solo vale si su SHA-256 existe en `sesiones.token_hash`. Un JWT antiguo (con puntos) no cumple la forma.
- **Línea 17.** `SecureRandom ALEATORIO` es un generador criptográficamente seguro, único y estático. `SecureRandom` es seguro entre hilos.
- **Línea 18.** `FORMA = [A-Za-z0-9_-]{43}`. El alfabeto base64url y la longitud exacta: 32 bytes son 256 bits, que en base64 dan ⌈256/6⌉ = 43 caracteres sin relleno.
- **Líneas 23–27, `generar()`.** Crea `byte[32]`, lo rellena con `nextBytes` y lo codifica con `Base64.getUrlEncoder().withoutPadding()`. Con 256 bits de entropía, adivinar un token es inviable.
- **Líneas 29–31, `formaValida(token)`.** Devuelve `token != null && FORMA.matcher(token).matches()`. `matches` exige que coincida **la cadena completa**.
- **Líneas 33–40, `hash(token)`.** SHA-256 sobre UTF-8, en hexadecimal con `HexFormat.of().formatHex`, que da 64 caracteres en minúsculas. Si el JDK no tuviera el algoritmo, lanza `IllegalStateException`.

**¿Por qué SHA-256 y no BCrypt?** El token ya tiene 256 bits aleatorios: no hace falta un hash lento contra diccionarios, que solo sirve para secretos humanos débiles como las contraseñas. Además, el hash debe ser **determinista** para poder buscarlo con `findByTokenHash`; BCrypt es salado y no lo permite. Es una explicación técnica general, coherente con D99.

## D. Justificación

| Opción | Ventaja | Limitación |
|---|---|---|
| Token opaco y hash en la base (D99) | Revocación inmediata; un volcado de la base no da tokens utilizables; no expone datos | Una consulta a la base por petición |
| JWT firmado (la D5 anterior) | Validación sin la base | Revocación difícil (por eso D6 ya revalidaba en la base); contenido legible |

## E. Ejemplo (ilustrativo)

```text
generar()                               -> "q3V9...Zk"   (43 caracteres; ilustrativo)
formaValida("q3V9...Zk")               -> true
formaValida("aaa.bbb.ccc")             -> false   (JWT antiguo: sin consulta a la BD)
hash("q3V9...Zk")                      -> "5e1f...a0" (64 hex; esto se guarda en sesiones.token_hash)
```

## F. Evidencia

`backend/src/test/java/com/incidesec/backend/seguridad/servicio/TokenServiceTest.java` (52 l.): `rechazaCualquierValorQueNoSeaUnTokenOpaco`. Indirectamente lo cubren `SesionAutenticadorTest.rechazaUnJwtAntiguoYFormasInvalidasSinConsultarLaBd` y `SesionCookieIT.unJwtAntiguoOUnValorMalformadoComoCookieNoAutentica`.

## G. Defensa

**En un minuto.** El token de sesión es un número aleatorio de 256 bits, escrito como texto base64url de 43 caracteres. No contiene datos: es solo una referencia. En la base solo se guarda su SHA-256, así que ni siquiera quien lea la tabla `sesiones` puede usar las sesiones. Antes de consultar la base se comprueba la forma del token, para descartar basura o JWT antiguos.

**Preguntas:**

1. *«¿Por qué no JWT?»*
   D99. Un token opaco con el estado en la base permite revocar al instante y no expone datos. El precio es una consulta por petición.
2. *«¿El hash SHA-256 sin sal es débil?»*
   Para contraseñas, sí. Para 256 bits aleatorios, no: no hay diccionario posible.
3. *«¿Qué pasa si roban la base?»*
   Obtienen hashes. Para usar una sesión necesitarían el token original, lo que exige invertir SHA-256.

**Errores que debe evitar:** decir que el token «contiene el usuario»; decir que se guarda cifrado (se guarda **hasheado**, y no es reversible).

---

# 6. `SesionAutenticador.java`

## A. Identificación

| Campo | Valor |
|---|---|
| Ruta | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionAutenticador.java` |
| Clase | `@Component public class SesionAutenticador` |
| Responsabilidad | Convertir un token opaco en una `SesionAuthentication`, comprobando en PostgreSQL el estado **real** en cada petición. |
| Por qué en `seguridad/seguridad/` | Es la pieza que usa el filtro; pertenece al borde de autenticación. |
| Capa | Autenticación. Orquesta repositorios y servicios, sin ser un controlador ni un servicio transaccional. |
| Relaciones | La usan `SesionCookieFilter`, `SecurityConfig` (como parámetro) e `ia.web.ChatController`. Depende de `SesionRepository`, `UsuarioRepository`, `OrganizacionRepository`, `SesionService`, `PoliticaAutenticacionService`, `MfaService` y `TokenService`. |

## B. Flujo previo

| Pregunta | Respuesta |
|---|---|
| ¿Quién lo llama? | `SesionCookieFilter.doFilterInternal` (línea 68), en cada petición no pública con un token de forma válida. También `ChatController` durante el streaming de IA, para revalidar en mitad de la respuesta. |
| ¿Qué sucede antes? | El filtro ya superó la fase CSRF y comprobó la forma del token. |
| ¿Qué recibe? | El token en claro (`String`), leído de la cookie o, en el laboratorio, de la cabecera Bearer. |
| ¿Qué comprueba? | Forma, existencia, revocación, inactividad, techo, usuario vigente, organización vigente, estado de la contraseña, MFA obligatorio y permisos. |
| ¿Qué devuelve? | `Optional<SesionAuthentication>`. |
| ¿Qué ocurre después? | El filtro instala la identidad y Spring evalúa las reglas. |
| ¿Qué pasaría si fallara o no existiera? | Sin él no hay autenticación (todo respondería 401). Si se omitiera una de sus comprobaciones, por ejemplo la de usuario vigente, una cuenta desactivada seguiría entrando con su cookie hasta que esta caducara. |

## C. Código

**Constantes (líneas 29–33):**
- `CAMBIO_PASSWORD_PENDIENTE`: la autoridad **única** de una sesión cuya contraseña venció o debe cambiarse.
- `MFA_INSCRIPCION_PENDIENTE`: la autoridad única cuando la política exige MFA y el usuario no tiene un factor usable.

Son `public static` porque `SecurityConfig` las usa en sus reglas.

**Atributos y constructor (35–50).** Seis dependencias `final` inyectadas por constructor. El orden de las asignaciones dentro del constructor no tiene efecto.

**`autenticar(String token)`, bloque por bloque (52–77):**

| Líneas | Código | Qué hace y por qué |
|---|---|---|
| 53–54 | `if (!TokenService.formaValida(token)) return Optional.empty();` | Una **segunda** comprobación de forma, aunque el filtro ya la hizo: `ChatController` llama directamente. Es una defensa local. |
| 55 | `Instant ahora = Instant.now();` | Un único instante para todas las comparaciones, para que sean coherentes entre sí. |
| 56–57 | `sesiones.findByTokenHash(TokenService.hash(token)).orElse(null); if (sesion == null) return empty` | Busca por hash (consulta derivada de Spring Data; `token_hash` es UNIQUE en la base). Si el token no existe, la petición es anónima. |
| 58 | `Instant techo = sesionService.techoAbsoluto(sesion.getCreadaAt());` | `creada_at + ttl` (480 min). |
| 59 | `if (!sesion.estaActiva(ahora) \|\| !techo.isAfter(ahora)) return empty;` | `estaActiva` = `revocada_at == null && expira_at > ahora`. Además, el techo debe ser futuro: aunque `expira_at` se hubiera extendido por error, el techo manda. |
| 60–61 | `orgId`, `usuarioId` de la **sesión** | La organización efectiva sale de la base, nunca del cliente. |
| 62–63 | `usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(usuarioId, orgId).filter(Usuario::estaVigente)` | El usuario debe existir **en esa organización**, no estar borrado y estar activo. Desactivar una cuenta la expulsa en la petición siguiente. |
| 64 | `organizaciones.findByIdAndDeletedAtIsNull(orgId).filter(Organizacion::estaVigente).isEmpty()` → empty | Si la organización está desactivada, nadie de ella entra. |
| 65–66 | `sesionService.renovarSiHaceFalta(sesion, orgId, techo, ahora);` | Desliza la inactividad (ver `SesionService`). Se hace **antes** de calcular las autoridades: toda sesión válida y usada se renueva, también la restringida. Como `SesionService` es otro bean, la llamada pasa por su proxy y aplica su `@Transactional`. |
| 67–74 | Operador ternario encadenado | Ver la tabla siguiente. |
| 75–76 | `return Optional.of(new SesionAuthentication(new UsuarioAutenticado(usuarioId, orgId, sesion.getId(), usuario.getCorreo(), usuario.getNombre()), autoridades));` | Construye el principal y la autenticación. |

El ternario de las líneas 67–74 calcula las autoridades **en este orden**:

1. `politicas.estadoPassword(usuario, ahora).cambioRequerido()` → solo `CAMBIO_PASSWORD_PENDIENTE`.
2. Si no, `mfa.inscripcionRequerida(usuario)` → solo `MFA_INSCRIPCION_PENDIENTE`.
3. Si no, `usuarios.permisosDe(orgId, usuarioId)` → cada código con el prefijo `PERM_`.

Los comentarios de las líneas 67–69 lo justifican: «se calcula en CADA petición: una cookie válida no elude el vencimiento ni el cambio obligatorio». Con la contraseña pendiente no existe ningún `PERM_*`, así que **todo** `@PreAuthorize` responde 403.

**Transacciones.** El método **no** es `@Transactional`, así que las lecturas no comparten una transacción común. Cada llamada a un repositorio se ejecuta con la configuración transaccional por defecto de Spring Data; el detalle para los métodos de consulta declarados queda PENDIENTE DE VERIFICAR en la documentación de Spring Data JPA. La renovación usa la transacción de `SesionService`. Consecuencia: las lecturas no comparten instantánea. Un cambio de permisos confirmado entre dos lecturas podría verse a medias en una sola petición; el efecto se limita a esa petición y en la siguiente el estado es coherente. Es una observación técnica, sin prueba asociada.

**Rendimiento.** El número de consultas por petición:

| Consultas | Cuándo |
|---|---|
| Sesión, usuario, organización | Siempre |
| `politicas_autenticacion` | Siempre (`efectiva`) |
| `configuracion_organizacion` | Solo si la rotación está habilitada |
| Política y factores | Si hay MFA disponible |
| `permisosDe` | Siempre |
| `UPDATE` de `expira_at` | Ocasional |

No hay caché ni medición documentada.

## D. Justificación

| Decisión | Fuente | Ventaja | Limitación | Alternativa |
|---|---|---|---|---|
| Revalidar en la base en cada petición | D6 (mecanismo superado por D99, pero la revalidación se mantiene) | Revocación, desactivación y cambio de permisos inmediatos | Costo de consultas | Caché de pocos segundos con invalidación. Es una explicación general; no está implementada. |
| Autoridades restringidas en lugar de rechazar | D104, D108 | El usuario puede corregir su situación (cambiar la contraseña, inscribir el MFA) sin quedar bloqueado | Reglas de ruta más complejas | Redirigir siempre a una pantalla y rechazar en la API. |

## E. Ejemplo (ilustrativo)

Una sesión creada a las 08:00 con `expira_at` a las 08:30. El usuario está activo y tiene el rol «Analista», con `INCIDENTES_LEER` e `INCIDENTES_CREAR`.

| Momento | Situación | Resultado de `autenticar` |
|---|---|---|
| 08:20 | Faltan 10 min, menos de la mitad de 30 | Renueva `expira_at` a 08:50. Autoridades: `[PERM_INCIDENTES_CREAR, PERM_INCIDENTES_LEER]` (el orden depende de la consulta). |
| 08:21 | El administrador quita `INCIDENTES_CREAR` del rol | La petición siguiente: `[PERM_INCIDENTES_LEER]`. Un POST de incidente da 403. |
| 08:25 | El administrador desactiva la cuenta | `usuario` filtrado = null → vacío → 401. |
| 16:00 (otra sesión, con uso continuo) | `techo = 08:00 + 8 h = 16:00`, `!techo.isAfter(16:00)` | Vacío → 401, aunque `expira_at` fuera futuro. |
| Con una política de rotación de 90 días ya vencida | `cambioRequerido = true` | Autoridades `[CAMBIO_PASSWORD_PENDIENTE]`: `/me` da 200 con `permisos=[]`; `/api/incidentes` da 403. |

## F. Evidencia

`backend/src/test/java/com/incidesec/backend/seguridad/seguridad/SesionAutenticadorTest.java` (129 l., unitaria con mocks):
- `sesionValidaProduceAutenticacionConPermisosDeBd`
- `rechazaUnJwtAntiguoYFormasInvalidasSinConsultarLaBd`
- `rechazaTokenDesconocido`
- `rechazaSesionRevocadaExpiradaOSobreElTechoAbsoluto`
- `rechazaUsuarioInactivoEliminadoOOrganizacionInactiva`
- `conLaClavePendienteSoloQuedaLaAutoridadRestringidaAunqueLaCookieSeaValida`
- `conMfaObligatorioSinFactorSoloQuedaLaAutoridadDeInscripcion`

Integración: `SesionCookieIT.sesionRevocadaOExpiradaOUsuarioDesactivadoSeRechazan`, `unaCookieValidaNoOmiteElVencimientoDeLaContrasena` y `laCookieDeUnaOrganizacionNoVeDatosDeOtra`.

## G. Defensa

**En un minuto.** `SesionAutenticador` responde en cada petición a la pregunta «¿esta cookie sigue siendo válida y qué puede hacer su dueño **ahora**?». Busca la sesión por el hash del token y comprueba que no esté revocada, vencida ni pasada de su límite de 8 horas. Comprueba que el usuario y la organización sigan activos, renueva la ventana de inactividad y calcula los permisos desde los roles de la base. Si la contraseña venció o falta inscribir el MFA, en lugar de permisos asigna una única autoridad restringida.

**Preguntas:**

1. *«¿Cómo sabe el backend a qué organización pertenece una solicitud?»*
   Por la fila de `sesiones` (`organizacion_id`), en `SesionAutenticador.java:60`. El cliente nunca la envía, y si la enviara se ignoraría. Ese valor viaja en `UsuarioAutenticado.organizacionId`.
2. *«¿Qué pasa cuando un administrador retira un permiso?»*
   La petición siguiente recalcula `permisosDe` (línea 74) y la autoridad ya no está. No hace falta cerrar la sesión.
3. *«¿Qué sucede cuando expira una sesión?»*
   `estaActiva` o el techo fallan (línea 59), el método devuelve vacío, la petición queda anónima y Spring responde 401 `NO_AUTENTICADO`. El frontend interpreta ese 401 como sesión vencida (`http.ts:172`).
4. *«¿Por qué no basta con validar una vez al hacer login?»*
   Porque el estado cambia después: revocación, desactivación, permisos, vencimiento. Una cookie válida no puede eludir esos cambios (comentario de la línea 67).

**Errores que debe evitar:**
- Decir que los permisos «van dentro de la cookie».
- Decir que retirar un permiso «requiere volver a iniciar sesión».
- Decir que la organización «la elige el usuario en cada petición».

---

# 7. `SesionAuthentication.java`

## A. Identificación

| Campo | Valor |
|---|---|
| Ruta | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionAuthentication.java` |
| Clase | `public class SesionAuthentication extends AbstractAuthenticationToken` |
| Responsabilidad | Ser el objeto **`Authentication`** de Spring Security para una sesión de organización. |
| Relaciones | La crea `SesionAutenticador`. `SecurityConfig.decision` la reconoce por su tipo. |

## B. Flujo previo

La crea `SesionAutenticador` y la instala `SesionCookieFilter` en el `SecurityContextHolder`. Desde ahí la leen:
- `AuthorizationFilter`, para las reglas de ruta;
- la seguridad de métodos, para las `@PreAuthorize`;
- `@AuthenticationPrincipal`, para obtener el principal;
- los controladores que reciben `Authentication`, como `AuthController.me`.

Sin esta clase, el sistema tendría que usar un tipo genérico de Spring, y `decision()` no podría distinguir una sesión de organización de una de plataforma.

## C. Código

- **Línea 8.** Extiende `AbstractAuthenticationToken`, la base de Spring que guarda la lista de autoridades y el indicador de autenticado.
- **Línea 10.** `private final UsuarioAutenticado principal`.
- **Líneas 12–16, constructor.**
  - `super(authorities)` guarda las autoridades: `PERM_*` o la restringida;
  - asigna el principal;
  - `setAuthenticated(true)`: nace autenticada, porque solo la crea `SesionAutenticador` tras validar en la base.
- **Líneas 18–21.** `getPrincipal()` devuelve el `UsuarioAutenticado`. Es lo que inyecta `@AuthenticationPrincipal UsuarioAutenticado p`.
- **Líneas 23–26.** `getCredentials()` devuelve `""`: no guarda ninguna credencial (ni token ni contraseña) en memoria de la autenticación. Así ningún log ni error puede filtrarla desde este objeto.

## D–E. Justificación y ejemplo

Es el patrón estándar para autenticaciones propias en Spring Security. Por ejemplo: `new SesionAuthentication(new UsuarioAutenticado(u, o, s, "ana@x.bo", "Ana"), List.of(new SimpleGrantedAuthority("PERM_INCIDENTES_LEER")))`. Con ella, `hasAuthority('PERM_INCIDENTES_LEER')` es verdadero.

## F. Evidencia

Se prueba indirectamente en `SesionAutenticadorTest` y `SesionCookieFilterTest`. No tiene una prueba propia, por su tamaño.

## G. Defensa

**En un minuto.** Es el «carné» que el filtro pone en el contexto de seguridad: quién es la persona (el principal) y qué autoridades tiene. No guarda credenciales, y su tipo propio permite distinguirla de la sesión de plataforma.

**Preguntas:**

1. *«¿Dónde se guardan las credenciales tras autenticar?»*
   En ningún sitio de este objeto: `getCredentials()` devuelve `""`.
2. *«¿Por qué una clase propia?»*
   `SecurityConfig.decision` usa `instanceof SesionAuthentication` para aislar el plano de plataforma.

**Error que debe evitar:** decir que `isAuthenticated()` consulta la base. Es un indicador fijado en el constructor.

---

# 8. `UsuarioAutenticado.java`

## A. Identificación

| Campo | Valor |
|---|---|
| Ruta | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/UsuarioAutenticado.java` |
| Tipo | `public record UsuarioAutenticado(UUID usuarioId, UUID organizacionId, UUID sesionId, String correo, String nombre)` |
| Responsabilidad | El **principal**: los datos mínimos de quién actúa. |
| Relaciones | Lo usan 46 archivos de 10 módulos, la clase más usada del módulo. |

## B. Flujo previo

Lo construye `SesionAutenticador` (línea 76) con datos de la base. Los controladores lo reciben con `@AuthenticationPrincipal` y lo pasan a los servicios, que filtran por `organizacionId` y auditan con `usuarioId`. `RotadorSesion` y `AuthService.logout` usan `sesionId`.

## C. Código

- **Línea 5, Javadoc.** «La organización efectiva sale de la BD (sesión verificada), nunca de datos del cliente». Es la regla de aislamiento del sistema.
- **Línea 6.** Un **record** de Java: una clase inmutable con constructor, accesores, `equals`, `hashCode` y `toString` generados. Al ser inmutable, ningún código puede cambiar la organización del principal a mitad de la petición.

| Componente | Uso |
|---|---|
| `usuarioId` | El actor en la auditoría y la propiedad de los recursos. |
| `organizacionId` | El filtro de **todas** las consultas de negocio. |
| `sesionId` | Logout, rotación y «revocar las otras». |
| `correo` | Datos de presentación y de perfil. |
| `nombre` | Datos de presentación y de perfil. |

**Observación.** El `toString` generado incluye el correo. No es un secreto, pero sí un dato personal. Si se registrara el principal en un log, el correo quedaría escrito. No se buscaron en esta fase usos del principal en logs (PENDIENTE DE VERIFICAR).

## D. Justificación

Un *record* como principal es inmutable y simple, y no expone la entidad JPA `Usuario` a los controladores, cumpliendo la regla «las entidades nunca salen por la API».

## E. Ejemplo (ilustrativo)

`IncidenteService.listar(actor)` consulta con `WHERE organizacion_id = actor.organizacionId()`. Si el cliente pide el incidente `X` de otra organización, la consulta no lo encuentra y responde 404 (`ApiException.noEncontrado`). El cliente no tiene forma de cambiar `actor.organizacionId()`.

## F. Evidencia

`SesionCookieIT.laCookieDeUnaOrganizacionNoVeDatosDeOtra` (integración). Las pruebas de aislamiento de los demás módulos quedan fuera de este bloque.

## G. Defensa

**En un minuto.** `UsuarioAutenticado` es la identidad que reciben todos los controladores. Es inmutable y su organización viene de la sesión guardada en la base. Por eso un usuario no puede pedir datos de otra organización: todas las consultas usan esta organización y un recurso ajeno simplemente «no existe» (404).

**Preguntas:**

1. *«¿Cómo se evita que un usuario consulte recursos de otra organización?»*
   La organización sale de la sesión (`SesionAutenticador.java:60`) y viaja en este record. Los servicios filtran por ella y responden 404. Además, la base impone FK compuestas `(organizacion_id, id)`.
2. *«¿Por qué 404 y no 403?»*
   Para no confirmar que el recurso existe en otra organización (regla de `CLAUDE.md`: «Recurso de otra organización: 404»).

**Error que debe evitar:** decir que el aislamiento depende de que React envíe la organización correcta.

---

# 9. `SesionService.java`

## A. Identificación

| Campo | Valor |
|---|---|
| Ruta | `backend/src/main/java/com/incidesec/backend/seguridad/servicio/SesionService.java` |
| Clase | `@Service public class SesionService`, con `public record TokenRotado(String token, long maxAgeSegundos)` |
| Responsabilidad | La política temporal de las sesiones (techo, expiración inicial y renovación deslizante) y sus operaciones de escritura (rotar, revocar y limpiar). |
| Capa | Servicio transaccional. |
| Relaciones | Lo usan `SesionAutenticador`, `EmisorSesion`, `AuthService`, `CambioPasswordService`, `RotadorSesion` y `LimpiezaSesionesJob`. Depende de `SesionRepository` y `SeguridadProperties`. |

## B. Flujo previo

| Pregunta | Respuesta |
|---|---|
| ¿Quién lo llama? | En cada petición, `SesionAutenticador` (`techoAbsoluto`, `renovarSiHaceFalta`). En el login, `EmisorSesion` (`expiracionInicial`, `techoAbsoluto`, `ttlSegundos`). También el logout (`revocar`), el cambio de contraseña (`revocarOtras`), `RotadorSesion` (`rotar`) y la tarea de limpieza (`limpiarVencidas`). |
| ¿Qué devuelve? | Instantes, segundos, contadores de filas o `Optional<TokenRotado>`. |
| ¿Qué pasaría si no existiera? | No habría inactividad deslizante ni techo: una sesión duraría lo que dijera su `expira_at` inicial. Tampoco habría rotación ni revocación centralizadas. |

## C. Código

**Javadoc (14–19).** Explica el diseño:
- la inactividad es una **ventana deslizante sobre `expira_at`**, sin una columna nueva;
- la renovación ocurre cuando queda menos de la mitad de la ventana, con como mucho unas 2 escrituras por ventana;
- en consecuencia, una sesión sin uso deja de valer entre el 50 % y el 100 % de la ventana configurada.

**Atributos y constructor (23–33).**

| Atributo | Valor | Origen |
|---|---|---|
| `inactividad` | 1800 s | `props.sesion().inactividadSegundos()` |
| `retencion` | 30 días | `props.sesion().retencionDias()` |
| `ttl` | 480 min | `props.sesion().ttlMinutos()` |

Se convierten a `Duration` una sola vez.

**Métodos:**

| Líneas | Método | Explicación |
|---|---|---|
| 35–38 | `techoAbsoluto(creada)` | `creada + ttl`. Es una función pura. |
| 40–42 | `ttlSegundos()` | El `Max-Age` de la cookie al crear la sesión (28 800 s). |
| 44–46 | `record TokenRotado` | El token nuevo y los segundos que faltan hasta el techo, para que la cookie rotada no viva más que la sesión. |
| 48–60 | `@Transactional rotar(sesionId, organizacionId, ahora)` | Ver el desglose siguiente. |
| 62–66 | `expiracionInicial(ahora, techo)` | El mínimo entre `ahora + inactividad` y el techo. |
| 68–76 | `@Transactional renovarSiHaceFalta(s, org, techo, ahora)` | Ver el desglose siguiente. |
| 78–81 | `@Transactional revocar(sesionId, org, ahora)` | Delega en `SesionRepository.revocar`: `UPDATE … SET revocada_at=:ahora WHERE id AND org AND revocada_at IS NULL`. Devuelve las filas (0 si ya estaba revocada). |
| 83–86 | `@Transactional revocarTodas(usuarioId, org, ahora)` | `revocarTodasDe`: todas las sesiones vivas del usuario. |
| 88–91 | `@Transactional revocarOtras(usuarioId, org, sesionActual, ahora)` | `revocarOtrasDe`: todas menos la actual (cambio de contraseña). |
| 93–100 | `@Transactional limpiarVencidas(ahora)` | `eliminarVencidasAntesDe(ahora − retención)`: `DELETE` de las sesiones con `expira_at < corte` o revocadas antes del corte. La Javadoc subraya que la auditoría no se toca. |

**`rotar` (48–60), paso a paso:**
1. `findById(sesionId)` filtrado: misma organización **y** `estaActiva(ahora)`. Si no se cumple, vacío.
2. Genera un token nuevo.
3. `sesiones.rotar(id, org, hashAnterior, hashNuevo)` es un **compare-and-set**: `UPDATE … SET token_hash=:nuevo WHERE … AND revocada_at IS NULL AND token_hash=:anterior`. Si devuelve 0, otra petición rotó primero y el resultado es vacío; el perdedor no entrega cookie.
4. `vida = max(0, segundos hasta el techo)`.
5. Devuelve `TokenRotado(nuevo, vida)`.

En cuanto la transacción confirma, el valor anterior deja de servir: su hash ya no existe.

**`renovarSiHaceFalta` (68–76), paso a paso:**
1. Si `expira_at − ahora ≥ inactividad / 2`, es decir, quedan 900 s o más, **no** escribe nada (`return`).
2. Si no, `nueva = expiracionInicial(ahora, techo)`.
3. Solo si `nueva > expira_at` llama a `extender`. Así no retrocede y no reescribe cuando ya está en el techo. El `UPDATE` repite la condición (`expira_at < :nueva`, `revocada_at IS NULL`), que actúa como protección ante carreras.

## D. Justificación

| Decisión | Ventaja | Limitación | Alternativa |
|---|---|---|---|
| Ventana deslizante sobre `expira_at` sin columna nueva | Respeta el esquema congelado (§7 de la línea base) | La inactividad efectiva varía entre 50 % y 100 % de la ventana | Una columna `ultimo_uso_at` con escritura en cada petición. |
| Renovar al 50 % | Limita las escrituras: como mucho unas 2 por ventana y sesión activa | Lo anterior | Renovar en cada petición: más precisión y mucha más carga de escritura. |
| Rotación con compare-and-set | Sin carreras: una sola rotación gana | El perdedor sigue con su cookie anterior, que ya no vale. Su petición siguiente daría 401. PENDIENTE DE VERIFICAR si el frontend puede provocar rotaciones concurrentes. | Bloqueo pesimista de la fila de sesión. |

## E. Ejemplo (ilustrativo; inactividad de 1800 s, TTL de 8 h, login a las 08:00:00)

| Hora | `expira_at` antes | Queda | Acción | `expira_at` después |
|---|---|---|---|---|
| 08:00:00 | — | — | `expiracionInicial` | 08:30:00 |
| 08:10:00 | 08:30:00 | 20 min (≥ 15) | Nada | 08:30:00 |
| 08:16:00 | 08:30:00 | 14 min (< 15) | `extender` | 08:46:00 |
| Sin uso hasta 08:46:01 | 08:46:00 | — | `estaActiva` es falso → 401 | — |
| Uso continuo hasta 15:45:00 | 15:59:00 | — | `nueva = min(16:15, techo 16:00) = 16:00` | 16:00:00 |
| 16:00:00 | 16:00:00 | — | El techo no está en el futuro → 401 | — |

## F. Evidencia

`backend/src/test/java/com/incidesec/backend/seguridad/servicio/SesionServiceTest.java` (110 l., unitaria):
- `laExpiracionInicialEsAhoraMasInactividadSinPasarDelTecho`
- `noRenuevaSiTodaviaQuedaMasDeLaMitadDeLaVentana`
- `renuevaAAhoraMasInactividadCuandoQuedaMenosDeLaMitad`
- `nuncaSuperaElTechoAbsolutoDeLaSesion`
- `siYaEstaEnElTechoNoEscribeDeNuevo`
- `rotarCambiaElHashDeLaMismaSesionYDevuelveElTokenNuevoConLaVidaRestante`
- `rotarPierdeLaCarreraSiOtraPeticionYaRoto_noDevuelveTokenNuevo`
- `rotarNoHaceNadaConSesionRevocadaOdeOtraOrganizacion`
- `limpiarEliminaSoloLoMasViejoQueLaRetencion`

Integración:
- `SesionConcurrenciaIT.rotarEsCompareAndSetSobreElHashAnterior_laSegundaRotacionConElMismoHashNoActualiza`, contra PostgreSQL;
- `InactividadRealIT.sinUsoLaSesionVenceYConUsoSeMantieneViva`, con reloj real;
- `SesionesIT`.

## G. Defensa

**En un minuto.** `SesionService` decide cuánto vive una sesión. Hay dos límites: 30 minutos sin uso, que se renuevan solos mientras la persona trabaja, y 8 horas absolutas, que nunca se superan. Para no escribir en la base en cada clic, solo renueva cuando ya pasó la mitad de la ventana. También centraliza las revocaciones y la rotación del identificador, que se hace con una actualización condicionada para que dos peticiones simultáneas no la rompan.

**Preguntas:**

1. *«¿Cómo se revoca una sesión?»*
   Poniendo `revocada_at` (`SesionService.revocar` → `SesionRepository.revocar`). Desde ese momento, `estaActiva` es falso y la cookie deja de valer, aunque el navegador la conserve.
2. *«¿Por qué la inactividad no es exacta?»*
   Por diseño (Javadoc, líneas 17–18): renovar solo al 50 % reduce las escrituras. Una sesión sin uso muere entre 15 y 30 minutos después de su última renovación.
3. *«¿Qué es el techo absoluto?»*
   `creada_at + 480 min` (`techoAbsoluto`). Ni la actividad continua lo extiende, y `SesionAutenticador` lo verifica aparte.
4. *«¿Qué pasa si dos peticiones intentan rotar a la vez?»*
   `SesionRepository.rotar` exige `token_hash = :anterior`. Solo la primera actualiza; la segunda obtiene 0 filas y no emite cookie (`rotarPierdeLaCarrera…`).
5. *«¿Se borran las sesiones?»*
   Solo si `limpieza-activa=true` (activa en staging), y solo las vencidas o revocadas hace más de 30 días. La auditoría se conserva.

**Errores que debe evitar:**
- Decir que la sesión «dura 8 horas sin más»: también caduca por inactividad.
- Decir que la cookie con `Max-Age` controla la expiración.
- Decir que la limpieza borra la auditoría.

---

# Adenda de cobertura por método (revisión del 2026-11-19, segunda pasada)

Se contrastaron las secciones anteriores con el inventario automático (`../06_INDICE_METODOS_Y_COBERTURA.md`). Lo anterior sigue siendo correcto. Aquí se añade solo lo que faltaba.

## TokenService: constructor `private TokenService()` (líneas 20–21)

Es un constructor privado y vacío. Impide instanciar una clase que solo tiene métodos `static`. Consecuencia práctica: Spring **no** puede crear un bean de `TokenService` (no tiene `@Component` y su constructor es privado). Todos sus usos son llamadas estáticas: `TokenService.generar()`, `formaValida()` y `hash()`.

## SesionAuthentication: métodos heredados relevantes

| Método heredado de `AbstractAuthenticationToken` | Comportamiento aquí |
|---|---|
| `getAuthorities()` | La colección pasada a `super(authorities)`. La leen `AuthorizationFilter`, `@PreAuthorize` y `AuthController.me`. |
| `isAuthenticated()` | `true`, por `setAuthenticated(true)` en el constructor |
| `getName()` | Spring lo deriva del principal. Como `UsuarioAutenticado` no implementa `UserDetails` ni `Principal`, la implementación base usa `principal.toString()`, que en un record incluye el **correo** y los UUID. Es una explicación del comportamiento estándar de Spring Security, no comprobada en el código fuente de la versión 7 (POR_VERIFICAR). No se encontró ningún uso de `getName()` en `seguridad`. |
| `getDetails()` | `null`: nadie llama a `setDetails` |

## UsuarioAutenticado: métodos implícitos del record

Java genera:
- el constructor canónico `UsuarioAutenticado(UUID, UUID, UUID, String, String)`, usado en `SesionAutenticador.java:76`;
- los accesores `usuarioId()`, `organizacionId()`, `sesionId()`, `correo()` y `nombre()`;
- `equals` y `hashCode` por valor;
- `toString()` con **todos** los componentes, incluido el correo (ver la observación de la sección 8 C).

No declara ningún método propio.

## SesionService.TokenRotado: métodos implícitos y observación

`public record TokenRotado(String token, long maxAgeSegundos)` (líneas 45–46) no declara ningún método. Java genera los accesores `token()` y `maxAgeSegundos()`, que usa `RotadorSesion.java:31`, además de `equals`, `hashCode` y **`toString()`**.

> **Observación de seguridad (registrada, no corregida).** A diferencia de `ResultadoLogin`, que sobrescribe `toString` para ocultar el token (`ResultadoLogin.java:12–15`), `TokenRotado` usa el `toString` generado. Por tanto, imprimir un `TokenRotado` (o un `Optional<TokenRotado>`) mostraría el **token de sesión en claro**. No se encontró ningún log que lo imprima: búsqueda de usos de `TokenRotado` y `rotar(` en `RotadorSesion`, el único consumidor. El riesgo actual es nulo, pero bastaría un `log.debug` futuro para filtrar el token. Ver `../../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md` H-13.

## SesionService.revocarTodas: sin llamadores (añadido en el lote 3)

`revocarTodas(usuarioId, organizacionId, ahora)` (líneas 83–86) **no tiene llamadores** en `main` ni en `test`. `UsuarioAdminService` (líneas 122, 148 y 175) llama directamente a `SesionRepository.revocarTodasDe` dentro de su propia transacción. El comportamiento es idéntico, pero existen dos caminos para la misma operación (H-23).

Estado de los cinco archivos de esta parte: EXPLICADO_COMPLETO. La excepción es `SesionAuthentication.getName()`, que queda POR_VERIFICAR contra el código fuente de Spring Security.
