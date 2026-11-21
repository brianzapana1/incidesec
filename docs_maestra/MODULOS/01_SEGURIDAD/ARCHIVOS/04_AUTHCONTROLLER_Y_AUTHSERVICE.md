# Lote 2 (parte B): `AuthController.java` y `AuthService.java`

Explicación **método por método**, con la plantilla A–J (`../06_INDICE_METODOS_Y_COBERTURA.md` §0). Código leído completo el 2026-11-19 (HEAD `2fd509b`). No se ejecutó ninguna prueba en esta fase.

| Archivo | Líneas | Elementos |
|---|---|---|
| `backend/src/main/java/com/incidesec/backend/seguridad/web/AuthController.java` | 74 | La clase, 3 atributos, el constructor y 4 métodos |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuthService.java` | 156 | La clase, 11 atributos y el logger, el constructor y 4 métodos (uno privado) |

Los DTO están en `03_DTOS_AUTENTICACION.md`. Las cookies, en `01_SECURITYCONFIG_FILTRO_Y_CSRF.md` §4. `LimitadorLogin` y `EmisorSesion` quedan para el lote 3, aunque aquí se explica qué se les pide.

---

# 1. `AuthController.java`

## 1.0 La clase

| Campo | Valor |
|---|---|
| Declaración | `public class AuthController` (línea 30) |
| Anotaciones | `@RestController` (línea 28): bean de Spring MVC cuyos métodos devuelven el cuerpo de la respuesta serializado a JSON. `@RequestMapping("/api/auth")` (línea 29): prefijo común de las rutas. |
| Capa | Web. Recibe HTTP, valida con `@Valid` y delega; no contiene lógica de negocio, como pide `CLAUDE.md`. |
| Atributos | `private final AuthService auth` (32), `private final CambioPasswordService cambioPassword` (34) y `private final SesionCookies cookies` (35). Son `final`, asignados una sola vez en el constructor. |
| Seguridad por ruta | Las cuatro rutas se protegen en `SecurityConfig`, no aquí: `/login` es pública (línea 62); `/me`, `/logout` y `/password` exigen solo estar autenticado (línea 71). **No hay `@PreAuthorize`** en esta clase, a propósito: una sesión restringida por contraseña vencida debe poder usar `/me`, `/logout` y `/password`. |

**Imports relevantes (líneas 3–26):**
- `HttpStatus` y `@ResponseStatus`;
- `Authentication`, `GrantedAuthority` y `@AuthenticationPrincipal` (Spring Security);
- las anotaciones de mapeo de Spring MVC;
- `HttpServletRequest` y `HttpServletResponse`;
- `@Valid`;
- `SesionCookies`, `UsuarioAutenticado`, `AuthService`, `CambioPasswordService` y los DTO (`CambioPasswordRequest`, `LoginRequest`, `LoginResponse`, `PerfilResponse`).

## 1.1 Constructor `AuthController(AuthService, CambioPasswordService, SesionCookies)` (líneas 37–41)

- **A. Identificación.** `public AuthController(AuthService auth, CambioPasswordService cambioPassword, SesionCookies cookies)`. No tiene anotaciones.
- **B. Propósito.** Recibir las dependencias por **inyección por constructor**. Spring lo llama una vez al arrancar, porque es el único constructor; no necesita `@Autowired`.
- **C. Entradas.** Tres beans singleton. Ninguno puede ser `null`: si falta uno, el arranque falla con `UnsatisfiedDependencyException`, que es el comportamiento estándar de Spring.
- **D. Ejecución.** Tres asignaciones a los campos `final`.
- **E. Dependencias.** `AuthService` y `CambioPasswordService` son `@Service`. `SesionCookies` es `@Component` y valida su configuración en su propio constructor, que se ejecuta antes.
- **F. Salida.** El bean `AuthController` registrado.
- **G. Ejemplo.** No aplica.
- **H. Justificación.** Con campos `final` el objeto es inmutable y se puede probar con mocks.
- **I. Pruebas.** Indirectas: todo `AuthIT` levanta el contexto completo.

## 1.2 `cambiarPassword(UsuarioAutenticado p, CambioPasswordRequest req)` (líneas 43–48)

**A. Identificación**

| Campo | Valor |
|---|---|
| Firma | `public void cambiarPassword(@AuthenticationPrincipal UsuarioAutenticado p, @Valid @RequestBody CambioPasswordRequest req)` |
| Anotaciones | `@PostMapping("/password")`, `@ResponseStatus(HttpStatus.NO_CONTENT)` |
| Ruta | `POST /api/auth/password` |
| Javadoc | «Sin permiso específico: cualquier usuario autenticado, incluida una sesión con la contraseña vencida. Rota la cookie.» |

**B. Propósito.** Es la puerta HTTP para que una persona cambie **su propia** contraseña. Debe existir aparte de la administración, porque el usuario con la contraseña vencida solo puede hacer esto.

**C. Entradas**

| Parámetro | Procedencia | Restricciones |
|---|---|---|
| `p` | `@AuthenticationPrincipal`: el principal del `SecurityContextHolder`, que puso `SesionCookieFilter` | La ruta exige `authenticated()`, así que en la práctica no es `null`. Si un anónimo llegara, el `AuthenticationEntryPoint` respondería 401 antes. |
| `req` | El cuerpo JSON (Jackson) | Validado con `@Valid`: `@NotBlank`, `@Size(max = 128)` y `@Pattern(SIN_NUL)` en las dos contraseñas. Si es inválido, 400 `VALIDACION_FALLIDA` sin entrar al método. |

**D. Ejecución.** Una sola llamada: `cambioPassword.cambiar(p, req)`. No captura excepciones: las `ApiException` las convierte `GlobalExceptionHandler`.

**E. Dependencias.** `CambioPasswordService.cambiar` (`servicio/CambioPasswordService.java:60`) hace todo el trabajo: limitador, bloqueo de la fila, verificación, política, historial, revocación de las otras sesiones, auditoría y rotación (`03_FLUJOS_COMPLETOS.md` §8).

**F. Salida y efectos**

| Resultado | Cuándo |
|---|---|
| **204** sin cuerpo, por `@ResponseStatus` | Éxito. La rotación (`RotadorSesion`) añade dos `Set-Cookie` a esta misma respuesta, a través de `RequestContextHolder`. |
| 400 `PASSWORD_ACTUAL_INCORRECTA` o `PASSWORD_DEBIL` (con `motivos`) | Errores del servicio |
| 409 `PASSWORD_REUTILIZADA` | Reutilización |
| 429 `DEMASIADOS_INTENTOS` | Límite |
| 403 `CSRF_INVALIDO` | Antes de llegar, en el filtro |

**G. Ejemplo (ilustrativo).** `POST /api/auth/password {"passwordActual":"…","passwordNueva":"…"}` responde 204 y deja cerradas las demás sesiones del usuario.

**H. Justificación.** La respuesta es vacía: el resultado se comunica con el estado HTTP y las cookies nuevas.

**I. Pruebas.** `CambioPasswordIT`; `SesionCookieIT.elCambioDeContrasenaRotaElIdentificadorYElValorAnteriorDejaDeServir`.

## 1.3 `login(LoginRequest req, HttpServletRequest http, HttpServletResponse res, String modo)` (líneas 50–58)

**A. Identificación**

| Campo | Valor |
|---|---|
| Firma | `public LoginResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http, HttpServletResponse res, @RequestHeader(value = SesionCookies.CABECERA_MODO, required = false) String modo)` |
| Anotación | `@PostMapping("/login")` |
| Ruta | `POST /api/auth/login`, pública |
| Javadoc | «La IP es solo `getRemoteAddr()`: `X-Forwarded-For` se ignora hasta que exista un proxy de confianza configurado. La sesión sale en `Set-Cookie`; el cuerpo solo lleva `accessToken` en modo laboratorio.» |

**B. Propósito.** Es el punto de entrada del inicio de sesión. Une tres cosas:
1. la validación de la entrada;
2. la autenticación (`AuthService`);
3. la entrega de la sesión al navegador (`SesionCookies`).

**C. Entradas**

| Parámetro | Procedencia | Notas |
|---|---|---|
| `req` | El JSON del cuerpo | Ver `03_DTOS_AUTENTICACION.md` §4 |
| `http` | Lo inyecta Spring MVC | Solo se usa para `getRemoteAddr()` |
| `res` | Lo inyecta Spring MVC | Donde `SesionCookies` añade `Set-Cookie` |
| `modo` | Cabecera `X-Incidesec-Token-Mode`, opcional | `null` si falta; solo `"body"` tiene efecto, y solo en el perfil `test` |

**Sobre la IP.** `getRemoteAddr()` es la dirección del socket TCP, **salvo** que Tomcat la reescriba:
- en el perfil `staging` (`application-staging.properties:7–10`), `forward-headers-strategy=native` y `remoteip.internal-proxies` hacen que, si la conexión viene de 127.0.0.1 o de una red interna, Tomcat use `X-Forwarded-For`;
- el comentario de la Javadoc es exacto para los perfiles por defecto y `test`, pero no describe ese caso de staging.

La prueba `AuthIT.cabeceraXForwardedForFalsaNoEvitaElLimite` (líneas 269 y siguientes) usa MockMvc con el perfil `test`, así que **no** ejercita la configuración de staging. Ver `../../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md` H-09.

**D. Ejecución.** `return cookies.responder(res, auth.login(req, http.getRemoteAddr()), modo);`. En orden:
1. `auth.login(req, ip)`: autentica y devuelve `ResultadoLogin` (§2.2);
2. `cookies.responder(res, resultado, modo)`: si hay token, emite las cookies y devuelve el `LoginResponse` sin el token (salvo en laboratorio).

**E. Dependencias.** `AuthService.login` (`servicio/AuthService.java:62`) y `SesionCookies.responder` (`seguridad/seguridad/SesionCookies.java:114`).

**F. Salida y efectos**

| Respuesta | Cuándo | Cuerpo |
|---|---|---|
| 200 y dos `Set-Cookie` | Login sin MFA | `mfaRequerido:false`, `accessToken:null` |
| 200 sin cookies | Hay factor usable | `mfaRequerido:true`, `desafioId`, `metodoMfa` |
| 400 `VALIDACION_FALLIDA` | Falla `@Valid` | Solo nombres de campo |
| 400 `SOLICITUD_INVALIDA` | JSON ilegible o UUID mal formado | — |
| 401 `CREDENCIALES_INVALIDAS` | Cualquier causa de fallo | Igual para todas |
| 429 `DEMASIADOS_INTENTOS` y `Retry-After` | Cupo agotado | — |
| 503 `MFA_FACTOR_NO_DISPONIBLE` o `MFA_ENVIO_FALLIDO` | Ver `MfaService.iniciarLogin` | — |
| 403 `ORIGEN_NO_PERMITIDO` | En el filtro, antes de llegar | — |

**G. Ejemplo.** Ver `03_FLUJOS_COMPLETOS.md` §1, nivel 3.

**H. Justificación.** El controlador no hace nada más que encadenar: la lógica queda en el servicio, que se prueba sin HTTP (`AuthServiceTest`). Es una decisión de capas de `CLAUDE.md`.

**I. Pruebas.** `AuthIT`:
- `loginPorDominioDevuelveTokenYGuardaSoloElHash`
- `loginPorOrganizacionIdTambienFunciona`
- `loginExigeExactamenteUnIdentificadorDeOrganizacion`
- `elCaracterNulEnLasEntradasDa400EnLugarDeError500`
- `metodoInexistenteYJsonIlegibleNoFiltranDetalles`

`SesionCookieIT.loginNoLlevaTokenEnElCuerpoYEmiteLaCookieHttpOnlyYLaXsrf`; `SesionHttpRealIT`, sobre HTTP real y sin navegador.

## 1.4 `me(UsuarioAutenticado p, Authentication autenticacion)` (líneas 60–66)

**A. Identificación.** `public PerfilResponse me(@AuthenticationPrincipal UsuarioAutenticado p, Authentication autenticacion)`, con `@GetMapping("/me")`. Ruta `GET /api/auth/me`.

**B. Propósito.** Que el frontend sepa quién está conectado y qué puede mostrar. Es la **única** fuente de los permisos para la interfaz.

**C. Entradas**

| Parámetro | Qué es | Cómo llega |
|---|---|---|
| `p` | El principal | `@AuthenticationPrincipal` |
| `autenticacion` | La `Authentication` completa (`SesionAuthentication`) con sus autoridades | Spring MVC resuelve un parámetro de tipo `Authentication` a partir de la petición autenticada. El mecanismo exacto en Spring Boot 4 queda POR_VERIFICAR. |

**D. Ejecución**

```java
var permisos = autenticacion.getAuthorities().stream().map(GrantedAuthority::getAuthority)
        .filter(a -> a.startsWith("PERM_")).map(a -> a.substring("PERM_".length())).sorted().toList();
return auth.perfil(p, permisos);
```

1. `getAuthorities()` devuelve las autoridades que calculó `SesionAutenticador` **en esta misma petición**.
2. `map(getAuthority)` convierte cada una en su texto.
3. `filter(startsWith("PERM_"))` descarta las restringidas. Con `CAMBIO_PASSWORD_PENDIENTE` el resultado es `[]`, como explica el comentario de la línea 62.
4. `map(substring(5))` quita el prefijo: `PERM_INCIDENTES_LEER` pasa a `INCIDENTES_LEER`.
5. `sorted()` da un orden alfabético estable.
6. `toList()` da una lista inmutable (Java 16 o posterior).
7. Delega en `AuthService.perfil`.

**E. Dependencias.** `AuthService.perfil` (§2.5).

**F. Salida.** 200 con `PerfilResponse`. Lo lee `GET`, un método seguro, así que no exige CSRF. Sin sesión, 401 en el punto de entrada.

**G. Escenarios**

| Autoridades | `permisos` |
|---|---|
| `PERM_ROLES_LEER`, `PERM_AUDITORIA_LEER` | `["AUDITORIA_LEER", "ROLES_LEER"]` |
| `CAMBIO_PASSWORD_PENDIENTE` | `[]` y `cambioPasswordRequerido: true` |
| `MFA_INSCRIPCION_PENDIENTE` | `[]` y `mfaInscripcionRequerida: true` |

**H. Justificación.** Los permisos salen de la autenticación ya calculada; no se repite la consulta. React solo los usa para mostrar u ocultar: la autorización real está en el backend.

**I. Pruebas.**
- `AuthIT.perfilDevuelveRolesPermisosYNuncaHashNiToken`
- `AuthIT.perfilIndicaPrimerAccesoSoloEnElPrimerLoginCompletado`
- `SesionCookieIT.meFuncionaConSoloLaCookie`
- `SesionCookieIT.unaCookieValidaNoOmiteElVencimientoDeLaContrasena`

## 1.5 `logout(UsuarioAutenticado p, HttpServletResponse res)` (líneas 68–73)

- **A.** `public void logout(@AuthenticationPrincipal UsuarioAutenticado p, HttpServletResponse res)`, con `@PostMapping("/logout")` y `@ResponseStatus(HttpStatus.NO_CONTENT)`.
- **B.** Cierra la sesión **en el servidor** y en el navegador.
- **C.** `p`, autenticado, porque la ruta es `authenticated()`; `res`, para borrar las cookies.
- **D.** Dos pasos, en este orden:
  1. `auth.logout(p)` revoca y audita;
  2. `cookies.borrar(res)` añade dos `Set-Cookie` con `Max-Age=0`.

  El orden importa: si la revocación lanzara una excepción, las cookies no se borrarían, y el cliente vería un error en lugar de un falso «sesión cerrada».
- **E.** `AuthService.logout` (§2.4) y `SesionCookies.borrar`.
- **F.** 204 y las cookies borradas. Como es POST, exige `Origin` y `X-XSRF-TOKEN` (filtro).
- **G.** Después del logout, reutilizar la cookie anterior da 401.
- **H.** POST y no GET, para que el logout no pueda dispararse con un simple enlace o imagen, y para que quede protegido por el CSRF.
- **I.** `SesionCookieIT.logoutRevocaEnBdBorraLasCookiesYLaCookieAnteriorYaNoSirve` y `AuthIT.logoutRevocaLaSesionDeVerdad`.

## 1.6 Defensa de `AuthController`

**En un minuto.** `AuthController` es la puerta de `/api/auth`. No contiene lógica: valida la entrada con `@Valid`, obtiene la identidad de Spring Security con `@AuthenticationPrincipal` y delega en los servicios. `login` encadena la autenticación con la entrega de cookies; `me` traduce las autoridades a una lista de permisos para la interfaz; `logout` revoca en la base y borra las cookies; `password` cambia la propia contraseña. Su protección está en `SecurityConfig`, no en anotaciones propias, para que la sesión con la contraseña vencida pueda usar `me`, `logout` y `password`.

**Preguntas:**

1. *«¿Por qué no hay `@PreAuthorize` aquí?»*
   Porque estas rutas no requieren un permiso de negocio, sino solo estar autenticado. Una sesión con `CAMBIO_PASSWORD_PENDIENTE` no tiene ningún `PERM_*` y no podría cambiar su contraseña (`SecurityConfig.java:70–71`).
2. *«¿De dónde sale la IP del limitador?»*
   De `getRemoteAddr()`. En staging, Tomcat puede derivarla de `X-Forwarded-For` si la conexión viene de un proxy interno.
3. *«¿Qué devuelve `me` con la contraseña vencida?»*
   `permisos: []` y `cambioPasswordRequerido: true`.
4. *«¿Por qué `logout` es POST?»*
   Para quedar protegido por el CSRF y no poder dispararse con un enlace.

**Errores que debe evitar:** decir que el controlador comprueba la contraseña (lo hace `AuthService`); decir que el `LoginResponse` lleva el token.

---

# 2. `AuthService.java`

## 2.0 La clase, atributos y logger

| Elemento | Línea | Explicación |
|---|---|---|
| `@Service public class AuthService` | 27–28 | Bean de servicio. **No** tiene `@Transactional` de clase: cada método decide. |
| `private static final Logger log` | 30 | SLF4J. Se usa solo en `auditarFallo`, sin datos personales. |
| `organizaciones`, `usuarios` | 32–33 | Repositorios JPA |
| `sesiones` | 34 | `SesionService` (revocar en el logout) |
| `encoder` | 35 | `PasswordEncoder` (BCrypt, `SecurityConfig.passwordEncoder`) |
| `emisor` | 36 | `EmisorSesion` |
| `auditoria` | 37 | `AuditoriaService` |
| `limitador` | 38 | `LimitadorLogin` |
| `mfa` | 39 | `MfaService` |
| `limites` | 40 | `SeguridadProperties.Login`: solo el bloque `login`, con sus máximos |
| `politicas` | 41 | `PoliticaAutenticacionService` (estado de la contraseña en `perfil`) |
| `hashFicticio` | 43 | Un hash BCrypt **válido** de una clave aleatoria. Javadoc de la línea 42: «iguala el tiempo de respuesta cuando el usuario no existe» |

## 2.1 Constructor (líneas 45–59)

- **A.** `public AuthService(OrganizacionRepository, UsuarioRepository, SesionService, PasswordEncoder, EmisorSesion, AuditoriaService, LimitadorLogin, MfaService, SeguridadProperties, PoliticaAutenticacionService)`.
- **B.** Inyecta 10 dependencias y prepara dos valores derivados.
- **C.** Beans. `props` se usa solo para extraer `props.login()`.
- **D.** Asigna los campos. Después:
  1. `this.limites = props.login()`;
  2. `this.hashFicticio = encoder.encode(UUID.randomUUID().toString())`: calcula **una vez**, al arrancar, un BCrypt con el costo configurado (12 por defecto). Eso añade el tiempo de un BCrypt al arranque, del orden de cientos de milisegundos según el hardware (estimación general, no medida).
- **E.** El `PasswordEncoder` lo crea `SecurityConfig`. Si su costo fuera menor que 10 fuera del perfil `test`, el arranque habría fallado allí.
- **F.** El bean está listo.
- **H.** Se calcula en el constructor y no en cada login, para no pagar dos BCrypt por intento.
- **I.** `AuthServiceTest.usuarioInexistenteHaceIgualLaComparacionBcryptConHashFicticio`.

## 2.2 `ResultadoLogin login(LoginRequest req, String ip)` (líneas 61–118)

**A. Identificación**

| Campo | Valor |
|---|---|
| Firma | `public ResultadoLogin login(LoginRequest req, String ip)` |
| Anotaciones | **Ninguna.** La Javadoc de la línea 61 dice: «Sin `@Transactional` a propósito: el camino de fallo no debe depender de una transacción que pueda revertirse.» |
| Llamado por | `AuthController.login` |
| Responsabilidad | Verificar las credenciales con protección contra fuerza bruta y enumeración, y decidir entre emitir la sesión o pedir el segundo factor |

**B. Propósito.** Es el núcleo de la autenticación por contraseña. Va sin transacción para que:
- la auditoría del fallo (en una transacción propia, `REQUIRES_NEW`) quede escrita aunque algo falle después;
- el lanzamiento de `ApiException` no revierta nada.

**C. Entradas**

| Parámetro | Procedencia | Garantías |
|---|---|---|
| `req` | `LoginRequest` validado | `correo` y `password` no están en blanco; hay exactamente un identificador de organización. Si se llamara sin validar (solo desde pruebas), `req.correo()` podría ser `null` y daría `NullPointerException`. |
| `ip` | `getRemoteAddr()` | Una cadena de IP; no se valida formato |

**D. Ejecución por bloques**

| Líneas | Bloque | Qué y por qué |
|---|---|---|
| 63 | `boolean porDominio = req.dominio() != null && !req.dominio().isBlank();` | La misma regla que `isIdentificadorUnico`: así se elige la vía de resolución. |
| 64 | `String correo = req.correo().trim().toLowerCase(Locale.ROOT);` | Normaliza: `Ana@X.bo ` pasa a `ana@x.bo`. `Locale.ROOT` evita conversiones dependientes del idioma (la «I» turca). La consulta `buscarPorCorreo` compara con `lower(u.correo)`. |
| 66–68 | `Organizacion org = (porDominio ? organizaciones.buscarPorDominio(dominio normalizado) : organizaciones.findByIdAndDeletedAtIsNull(req.organizacionId())).orElse(null);` | Resuelve la organización. `buscarPorDominio` también filtra `deletedAt is null`. Si no existe, `org = null`; **no** se lanza el error todavía, para no responder distinto ni más rápido. |
| 70–72 | `String orgClave = org != null ? "org:" + org.getId() : "x:" + (porDominio ? dominio : req.organizacionId());` | La clave de organización de los contadores. El comentario de la línea 70 lo explica: «entrar por dominio o por UUID comparte el mismo contador» cuando la organización existe. Si no existe, la clave usa el valor recibido. |
| 73 | `claveIpOrg = "i:" + TokenService.hash(ip + "\|" + orgClave)` | Un contador por IP y organización. Se hashea para no guardar IP ni correos en claro en la memoria del limitador. |
| 74 | `claveCuentaIp = "ci:" + hash(orgClave + "\|" + correo + "\|" + ip)` | Por cuenta y origen |
| 75 | `claveCuenta = "c:" + hash(orgClave + "\|" + correo)` | Por cuenta, desde cualquier IP |
| 77–85 | `long espera = limitador.reservarTodos(List.of(new Cupo(claveIpOrg, maxIntentosIp), new Cupo(claveCuentaIp, maxIntentosCuenta), new Cupo(claveCuenta, maxIntentosCuentaGlobal)));` | Reserva los tres cupos **antes** del BCrypt, todos o ninguno. Los comentarios de las líneas 77–81 justifican cada cupo: una IP no bloquea a otras organizaciones; 5 fallos desde un origen no impiden entrar desde otro; hay un tope contra ataques distribuidos. Valores por defecto: 100, 5 y 30, con una ventana de 15 min. |
| 86–89 | `if (espera > 0) throw new ApiException(429, "DEMASIADOS_INTENTOS", …, espera);` | El cuarto argumento llega a la cabecera `Retry-After` (`GlobalExceptionHandler.negocio`). Un intento bloqueado no consume cupo (Javadoc de `reservarTodos`) y **no** llega a BCrypt. |
| 91 | `Usuario usuario = org == null ? null : usuarios.buscarPorCorreo(org.getId(), correo).orElse(null);` | Busca **dentro** de la organización: el mismo correo en dos organizaciones son dos cuentas distintas (`AuthIT.mismoCorreoEnDosOrganizacionesResuelveLaCorrecta`). |
| 93–99 | `try { claveOk = encoder.matches(req.password(), usuario != null ? usuario.getPasswordHash() : hashFicticio); } catch (IllegalArgumentException e) { claveOk = false; }` | **Siempre** hay una comparación BCrypt, para que el tiempo no revele si el usuario existe. El `catch` cubre un hash almacenado mal formado: se trata como clave incorrecta, no como 500. |
| 101–105 | Cadena de `if / else if` que asigna `motivo` | Orden de evaluación: (1) `org == null \|\| !org.estaVigente()` → `ORG_NO_DISPONIBLE`; (2) `usuario == null` → `USUARIO_INEXISTENTE`; (3) `!claveOk` → `CLAVE_INCORRECTA`; (4) `!usuario.estaVigente()` → `USUARIO_INACTIVO`. «Inactivo» solo se evalúa **después** de una clave correcta: un usuario inactivo con la clave mal se registra como `CLAVE_INCORRECTA`, así que la auditoría solo dice «inactivo» a quien ya demostró conocer la contraseña. |
| 107–110 | `if (motivo != null) { auditarFallo(org, usuario, motivo); throw ApiException.credencialesInvalidas(); }` | Audita el motivo **real** en la base (para el administrador) y responde **siempre** 401 `CREDENCIALES_INVALIDAS`, igual para el cliente. Es la protección contra la enumeración. |
| 112–114 | `limitador.reiniciar(claveCuentaIp); limitador.reiniciar(claveCuenta); limitador.liberar(claveIpOrg);` | Con éxito, se ponen a cero los contadores de la **cuenta**, y el de la IP se **decrementa** en 1 (devuelve el cupo de este intento). No se pone a cero para no anular la protección contra el rociado desde esa IP. |
| 115–117 | `return mfa.iniciarLogin(org, usuario).map(ResultadoLogin::sinSesion).orElseGet(() -> emisor.emitir(org, usuario));` | Si `iniciarLogin` devuelve un desafío, `ResultadoLogin` va **sin token** y no hay sesión. Si devuelve vacío, `emitir` crea la sesión. `orElseGet` (no `orElse`) evita llamar a `emitir` cuando hay desafío. |

**Observaciones de ejecución:**
- La consulta de la organización (líneas 66–68) ocurre **antes** del limitador, así que un intento bloqueado sigue haciendo esa lectura. La de usuario y el BCrypt no se hacen.
- Con organizaciones inexistentes, cada valor distinto de dominio crea claves nuevas (`x:…`). Un atacante que rote dominios falsos no se bloquea por IP (claves distintas), pero cada intento cuesta un BCrypt. El tamaño del mapa lo acota `maxClaves` (10 000), con desalojo de la clave de menos intentos (`LimitadorLogin.hacerHueco`). No hay una prueba que mida este escenario.
- Los contadores de la cuenta se reinician con la contraseña correcta **aunque** falte el MFA. Los fallos del segundo factor tienen límites propios en `MfaService`.

**E. Dependencias**

| Destino | Método | Datos | Resultado |
|---|---|---|---|
| `OrganizacionRepository` | `buscarPorDominio` / `findByIdAndDeletedAtIsNull` | Dominio o UUID | `Optional<Organizacion>` |
| `TokenService` | `hash` (estático) | Texto de la clave | Hexadecimal de 64 caracteres |
| `LimitadorLogin` | `reservarTodos`, `reiniciar`, `liberar` | Claves y máximos | Segundos de espera |
| `UsuarioRepository` | `buscarPorCorreo` | Organización y correo | `Optional<Usuario>` |
| `PasswordEncoder` | `matches` | Contraseña en claro y hash | `boolean` |
| `MfaService` | `iniciarLogin` | Organización y usuario | `Optional<LoginResponse>` |
| `EmisorSesion` | `emitir` | Organización y usuario | `ResultadoLogin` con token |

**F. Salida y efectos**

| Salida | Efectos |
|---|---|
| `ResultadoLogin` con token | Fila en `sesiones` y auditoría `LOGIN_EXITOSO` (ambas en `EmisorSesion`) |
| `ResultadoLogin` sin token, con desafío | Fila en `desafios_verificacion`, auditoría `MFA_DESAFIO_CREADO` y quizá un correo |
| `ApiException` 429 | Ninguno en la base; cupos sin consumir |
| `ApiException` 401 | Auditoría acotada (`auditarFallo`) y un cupo consumido en cada clave |
| `ApiException` 503 (MFA) | Auditoría `MFA_FACTOR_NO_DISPONIBLE` o `MFA_ENVIO_FALLIDO` |

En todos los casos se modifican los contadores en memoria.

**G. Escenarios (ilustrativos)**

| Caso | Motivo auditado | Respuesta |
|---|---|---|
| El dominio no existe | (solo `log.warn`, sin auditoría en la base) | 401 |
| Organización desactivada | `ORG_NO_DISPONIBLE` | 401 |
| El correo no existe | `USUARIO_INEXISTENTE` | 401 |
| Clave mal | `CLAVE_INCORRECTA` | 401 |
| Usuario inactivo con la clave bien | `USUARIO_INACTIVO` | 401 |
| Sexto intento con la clave mal desde la misma IP | — | 429 y `Retry-After` |
| Todo correcto, sin MFA | `LOGIN_EXITOSO` | 200 y cookies |
| Todo correcto, con TOTP activo | `MFA_DESAFIO_CREADO` | 200 `mfaRequerido:true` |

**H. Justificación (decisión D15).** Error uniforme, BCrypt siempre y tres cupos atómicos.

| | |
|---|---|
| Ventajas | No se pueden enumerar cuentas; un tercero no bloquea a la víctima desde otra IP; hay un tope ante ataques distribuidos |
| Inconvenientes | El limitador vive en memoria (se pierde al reiniciar y no se comparte entre instancias); la consulta de la organización ocurre aunque el intento esté bloqueado |
| Alternativas | Limitador en la base o en Redis; bloqueo temporal de la cuenta (que permite bloquear a terceros adrede); CAPTCHA tras N fallos |

**I. Pruebas.** `AuthServiceTest` (unitaria, con mocks):
- `loginCorrectoEmiteLaSesionYReiniciaLosContadores`
- `reservaTresCuposAntesDeComprobarLaClave`
- `dominioYUuidDeLaMismaOrganizacionComparteContadores`
- `unaIpCompartidaConVeinteFallosDeOtrasCuentasNoImpideEntrarAOtraCuentaConClaveCorrecta`
- `claveIncorrectaDa401GenericoYAudita`
- `usuarioInexistenteHaceIgualLaComparacionBcryptConHashFicticio`
- `organizacionInexistenteNoTocaAuditoriaEnBdPeroResponde401Igual`
- `usuarioInactivoOEliminadoOrganizacionInactivaDan401`
- `cupoAgotadoDa429ConRetryAfterSinComprobarLaClave`
- `passwordDemasiadoLargaParaBcryptSeTrataComoCredencialInvalida`
- `conSegundoFactorRequeridoNoSeEmiteTokenYSeDevuelveElDesafio`
- `conClaveIncorrectaNuncaSeIniciaElSegundoFactor`

Integración:
- `AuthIT.erroresDeCredencialesSonIndistinguibles`
- `AuthIT.quintoFallo_pasaYSextoIntentoDa429ConRetryAfter`
- `AuthIT.loginsConcurrentesNoSuperanElMaximoDeIntentosPorCuenta`
- `AuthIT.loginExitosoReiniciaElContadorDeLaCuenta`
- `FuerzaBrutaIT` (6 casos: otra IP, dominio y UUID, otra organización, ataque distribuido, auditoría masiva y respuestas que no revelan nada)

**No cubierto:** la rotación masiva de dominios inexistentes y el escenario de IP detrás de un proxy en staging.

## 2.3 `private void auditarFallo(Organizacion org, Usuario usuario, String motivo)` (líneas 120–137)

**A.** Es privado. Solo lo llama `login`.

**B.** Javadoc de las líneas 120–124: evitar que un ataque masivo llene `eventos_auditoria`, que es de solo inserción y no se puede purgar, sin perder la trazabilidad.

**C. Entradas.** `org` puede ser `null`. `usuario` también (`null` si no existe). `motivo` es uno de los cuatro literales.

**D. Ejecución**
1. **Líneas 126–130.** `if (org == null)`: `organizacion_id` es `NOT NULL` en `eventos_auditoria`, así que no se puede escribir la fila. Se emite `log.warn("LOGIN_FALLIDO sin organizacion resoluble correlacion={}", UUID.randomUUID())`. Solo una correlación aleatoria: **sin** correo, dominio ni IP. Después, `return`.
2. **Línea 131.** `actor = usuario == null ? null : usuario.getId()`.
3. **Líneas 132–133.** `if (limitador.reservar("aud:" + orgId, maxAuditoriaFallos) == 0)`: hay cupo de auditoría en esta ventana (100 por defecto). Se escribe `auditoria.registrar(org, actor, "LOGIN_FALLIDO", "usuario", actor, motivo)`.
4. **Líneas 134–135.** `else if (limitador.reservar("audres:" + orgId, 1) == 0)`: el cupo está agotado, pero aún no hay un resumen en esta ventana. Se escribe **un** `LOGIN_FALLIDO_LIMITADO` con `LIMITE_AUDITORIA_ALCANZADO`.
5. Si no, no se escribe nada. El fallo solo cuenta en el limitador.

**E.** `AuditoriaService.registrar` usa una transacción propia `REQUIRES_NEW` y traga los errores, dejando un log. `LimitadorLogin.reservar` se usa aquí como **contador de cuota**, no para bloquear el login.

**F.** Una fila de auditoría o ninguna. Nunca lanza excepciones hacia `login`, porque `registrar` captura las suyas.

**G.**

| Fallo n.º en la ventana | Acción |
|---|---|
| 1 a 100 | `LOGIN_FALLIDO` con el motivo |
| 101 | `LOGIN_FALLIDO_LIMITADO` |
| 102 en adelante | Nada |

**H.** Es un compromiso entre trazabilidad y protección de almacenamiento. El límite es que, durante un ataque, los motivos individuales después del 100 se pierden de la base.

**I.** `AuthServiceTest.auditoriaDeFallosTieneTopePorOrganizacionYEscribeUnResumen`, `AuthServiceTest.organizacionInexistenteNoTocaAuditoriaEnBdPeroResponde401Igual` y `FuerzaBrutaIT.laAuditoriaDeFallosMasivosEstaAcotadaYDejaUnResumen`.

## 2.4 `public void logout(UsuarioAutenticado p)` (líneas 139–143)

- **A.** Sin anotaciones. Javadoc: «Primero se REVOCA (transacción propia y definitiva); la auditoría va después y su fallo no revierte el logout.»
- **B.** Invalida la sesión actual en la base.
- **C.** `p`, el principal autenticado; usa `sesionId`, `organizacionId` y `usuarioId`.
- **D.**
  1. `sesiones.revocar(p.sesionId(), p.organizacionId(), Instant.now())`, que es `@Transactional` en `SesionService`. Ejecuta `UPDATE sesiones SET revocada_at … WHERE id AND org AND revocada_at IS NULL` y se confirma al salir.
  2. `auditoria.registrar(org, usuario, "LOGOUT", "sesion", sesionId, null)`.
- **E.** `SesionService.revocar` y `AuditoriaService.registrar`.
- **F.** `void`. Efectos: la fila revocada y un evento `LOGOUT`. El número de filas (`int`) se **ignora**: si la sesión ya estaba revocada por una carrera, se audita igualmente `LOGOUT`.
- **G.** Con dos pestañas que hacen logout a la vez, la primera revoca (1 fila) y la segunda llega ya revocada. En la práctica la segunda daría 401 en el filtro, porque la sesión ya no es activa, así que no llegaría aquí.
- **H.** Separar las transacciones garantiza que el logout no dependa de la auditoría.
- **I.** `AuthServiceTest.logoutRevocaPrimeroYAuditaDespuesSinDependerDeLaAuditoria` y `AuthIT.logoutRevocaLaSesionDeVerdad`.

## 2.5 `public PerfilResponse perfil(UsuarioAutenticado p, List<String> permisos)` (líneas 145–155)

**A.** `@Transactional(readOnly = true)`: las lecturas comparten transacción y el proveedor puede optimizar el modo de solo lectura.

**B.** Construye el `PerfilResponse` de `/me`.

**C.** `p`, el principal. `permisos`, la lista ya filtrada por `AuthController.me`.

**D.**

| Línea | Expresión | Por qué |
|---|---|---|
| 147 | `nombreOrg = organizaciones.findByIdAndDeletedAtIsNull(org).map(Organizacion::getNombre).orElse("")` | Si la organización desapareciera entre el filtro y aquí (una carrera), devuelve `""` en lugar de fallar |
| 148 | `usuario = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(...)` | `Optional`, sin `orElseThrow` |
| 149–150 | `estado = usuario.map(u -> politicas.estadoPassword(u, now)).orElse(new EstadoPassword(false, null))` | Estado de la contraseña según la política **vigente** |
| 151 | `mfaPendiente = !estado.cambioRequerido() && usuario.map(mfa::inscripcionRequerida).orElse(false)` | El MFA pendiente solo se informa si no hay un cambio de contraseña pendiente. Es la misma prioridad que en `SesionAutenticador` (contraseña primero). |
| 152–154 | `new PerfilResponse(..., usuarios.rolesDe(org, usuario), permisos, estado.cambioRequerido(), estado.venceEn(), mfaPendiente, usuarios.contarInicios(org, usuario) <= 1)` | `primerAcceso`: el comentario de la línea 154 explica que la sesión actual es el único `LOGIN_EXITOSO`. Cuenta en `eventos_auditoria`, que no se purga. |

**E.** `OrganizacionRepository`, `UsuarioRepository` (`rolesDe`, `contarInicios`: SQL nativo), `PoliticaAutenticacionService.estadoPassword` y `MfaService.inscripcionRequerida`.

**F.** `PerfilResponse`. No modifica nada.

**G. Matiz de `primerAcceso`.** Si la auditoría de `LOGIN_EXITOSO` hubiera fallado (se traga el error), el recuento sería menor y `primerAcceso` podría ser `true` más veces. Es un efecto menor, sin prueba.

**H.** Leer `eventos_auditoria` desde `UsuarioRepository` cruza responsabilidades dentro del módulo: auditoría y usuarios. Evita una columna nueva («último acceso») en un esquema congelado. No hay decisión documentada sobre esto.

**I.** `AuthIT.perfilDevuelveRolesPermisosYNuncaHashNiToken` y `AuthIT.perfilIndicaPrimerAccesoSoloEnElPrimerLoginCompletado`.

## 2.6 Defensa de `AuthService`

**En un minuto.** `AuthService` verifica las credenciales sin dar pistas. Normaliza el correo, resuelve la organización y, antes de calcular el BCrypt, reserva tres cupos de intentos (por IP y organización, por cuenta y origen, y por cuenta global). Siempre compara con BCrypt, incluso con un hash ficticio si el usuario no existe, y responde el mismo 401 ante cualquier fallo, aunque audita el motivo real con un tope para no llenar la tabla. Si todo es correcto, reinicia los contadores y decide: si el usuario tiene un segundo factor, crea un desafío; si no, `EmisorSesion` crea la sesión. Además gestiona el logout (revocar primero, auditar después) y arma el perfil.

**Preguntas:**

1. *«¿Por qué `login` no es transaccional?»*
   Para que la auditoría de un fallo, en su propia transacción, no se pierda, y para que el lanzamiento del 401 no dependa de un rollback (Javadoc de la línea 61). La única transacción de escritura del login está en `EmisorSesion.emitir`.
2. *«¿Cómo evitan la enumeración de usuarios?»*
   Con el mismo `CREDENCIALES_INVALIDAS`, el BCrypt sobre `hashFicticio` y el motivo real guardado solo en la auditoría. `AuthIT.erroresDeCredencialesSonIndistinguibles` lo prueba.
3. *«¿Qué pasa si un atacante bloquea la cuenta de la víctima desde su IP?»*
   El cupo de cuenta + IP es por origen: la víctima entra desde otra IP (`FuerzaBrutaIT.cincoFallosDesdeUnaIpNoImpidenEntrarALaPersonaDesdeOtraIp`). El tope global (30) solo se alcanza con muchos intentos.
4. *«¿Por qué se comprueba la cuenta inactiva después de la contraseña?»*
   Para no revelar el estado de la cuenta a quien no conoce la contraseña, ni siquiera en la auditoría.
5. *«¿El limitador sobrevive a un reinicio?»*
   No. Vive en memoria (`LimitadorLogin.java:20–25`).

**Errores que debe evitar:**
- Decir que la cuenta «se bloquea» tras 5 intentos: se limita por origen durante 15 minutos.
- Decir que el login es atómico en una sola transacción.
- Decir que el motivo del fallo llega al cliente.
