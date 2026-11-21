# Lote 1 (parte A): SecurityConfig, SesionCookieFilter, ProteccionCsrf y SesionCookies

**Lote 1:** cadena de filtros y sesión opaca. Esta parte explica los cuatro archivos que deciden si una petición HTTP **puede** entrar y con qué cookie viaja la sesión. La parte B (`02_TOKEN_AUTENTICADOR_Y_SESION.md`) explica cómo se valida esa sesión.

Código leído completo el 2026-11-19 (HEAD `2fd509b`). Las líneas citadas son las del archivo real. Ninguna prueba se ejecutó en esta fase.

| # | Archivo | Líneas |
|---|---|---|
| 1 | `backend/src/main/java/com/incidesec/backend/seguridad/config/SecurityConfig.java` | 133 |
| 2 | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionCookieFilter.java` | 77 |
| 3 | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/ProteccionCsrf.java` | 62 |
| 4 | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionCookies.java` | 124 |

---

# 1. `SecurityConfig.java`

## A. Identificación

| Campo | Valor |
|---|---|
| Ruta | `backend/src/main/java/com/incidesec/backend/seguridad/config/SecurityConfig.java` |
| Clase | `public class SecurityConfig` |
| Paquete | `com.incidesec.backend.seguridad.config` |
| Responsabilidad | Declarar la **SecurityFilterChain** general (reglas de acceso por ruta, CORS, cabeceras, política sin `HttpSession`, manejadores 401/403, filtro propio), el `PasswordEncoder` BCrypt y la configuración CORS. Ofrece un escritor JSON de errores reutilizable. |
| Por qué está en `config/` | `CLAUDE.md` reserva `config` para «propiedades, Spring Security, CORS». Es una clase de **configuración**: no atiende peticiones, crea **beans**. |
| Capa | Configuración transversal; no pertenece a web, servicio ni repositorio. |
| Relaciones | Crea `SesionCookieFilter`. Recibe `SesionAutenticador`, `SesionCookies`, `SeguridadProperties` y, opcionalmente, `plataforma.web.PlataformaSesionFilter`. Su método estático `escribir` lo usan `SesionCookieFilter`, `integraciones.config.ColectorSecurityConfig`, `ia.config.LimiteCuerpoIaConfig` y `plataforma.web.PlataformaSesionFilter`. |

## B. Explicación previa del flujo

| Pregunta | Respuesta |
|---|---|
| ¿Quién lo llama? | Spring, **una vez al arrancar**. Detecta `@Configuration` y ejecuta los métodos `@Bean` para crear los objetos. En cada petición no se ejecuta `SecurityConfig`, sino los objetos que creó. Excepción: `escribir()`, que se llama en tiempo de petición. |
| ¿Qué sucede inmediatamente antes? | Spring ya creó `SeguridadProperties` (gracias a `@EnableConfigurationProperties`), `SesionAutenticador`, `SesionCookies` (que valida sus propiedades en el constructor) y, si la plataforma está habilitada, el bean `PlataformaSesionFilter`. |
| ¿Qué recibe? | `HttpSecurity`, un constructor que ofrece Spring Security, más los beans citados. |
| ¿Qué transforma o comprueba? | Traduce reglas declarativas a una cadena de filtros. Comprueba que el costo de BCrypt sea al menos 10 fuera del perfil `test` y que los orígenes CORS sean exactos y seguros. |
| ¿A qué clases llama? | `new SesionCookieFilter(...)`, `BCryptPasswordEncoder`, `CorsConfiguration`, `UrlBasedCorsConfigurationSource`, `AuthorizationDecision`. |
| ¿Qué devuelve? | Tres beans: `SecurityFilterChain`, `PasswordEncoder` y `CorsConfigurationSource`. |
| ¿Qué ocurre después? | Tomcat entrega cada petición al `FilterChainProxy` de Spring Security. Este elige la primera cadena cuyo patrón coincide: la del colector (`@Order(1)`, `/api/ingesta/**`) o esta, que no tiene `securityMatcher` y por tanto atiende el resto. |
| ¿Qué resultado produce? | Una API donde solo cuatro grupos de rutas son públicos y todo lo demás exige una sesión válida. |
| ¿Qué pasaría si fallara o no existiera? | Sin esta clase, Spring Boot aplicaría su configuración por defecto: `formLogin` y Basic, una contraseña generada en el log, CSRF de sesión y una `HttpSession`. Ninguna regla de IncideSec existiría y el frontend no podría autenticarse. Si `passwordEncoder` o `cors` lanzan `IllegalStateException`, **la aplicación no arranca**, que es lo que se busca ante una configuración peligrosa. |

## C. Explicación del código

### C.1 Imports (líneas 3–37)

| Grupo | Imports | Para qué |
|---|---|---|
| JDK | `IOException`, `Instant`, `List`, `UUID` | La firma de `escribir`, la marca de tiempo, las listas y el id de correlación. |
| Spring Boot y Core | `EnableConfigurationProperties`, `Bean`, `Configuration`, `Environment`, `Profiles` | Declarar beans y consultar el perfil activo. |
| Spring HTTP | `HttpMethod`, `MediaType` | Reglas por método y `Content-Type: application/json`. |
| Spring Security | `Customizer`, `EnableMethodSecurity`, `HttpSecurity`, `AbstractHttpConfigurer`, `SessionCreationPolicy`, `BCryptPasswordEncoder`, `PasswordEncoder`, `AuthenticationEntryPoint`, `SecurityFilterChain`, `AccessDeniedHandler`, `AuthorizationFilter`, `AuthorizationDecision` | La API de configuración. `AuthorizationFilter` es el filtro de Spring que decide el acceso por ruta; se usa como **punto de referencia** para insertar el filtro propio antes. |
| Spring Web CORS | `CorsConfiguration`, `CorsConfigurationSource`, `UrlBasedCorsConfigurationSource` | Lista blanca de orígenes. |
| Propias | `SesionAuthentication`, `SesionAutenticador`, `SesionCookieFilter`, `SesionCookies` | Componentes del filtro. |
| Jakarta Servlet | `HttpServletResponse` | Escribir la respuesta en `escribir`. |

`PlataformaSesionFilter` y `ReferrerPolicyHeaderWriter` no se importan: se usan con el nombre completo (líneas 50, 59 y 69). El tipo del parámetro `ObjectProvider` también se escribe completo (`org.springframework.beans.factory.ObjectProvider`).

### C.2 Anotaciones de clase (líneas 39–42)

- `@Configuration`: la clase es una fuente de **beans**. Spring la procesa al arrancar y registra lo que devuelvan los métodos `@Bean`.
- `@EnableMethodSecurity`: activa la evaluación de `@PreAuthorize` en los métodos de **todos** los beans. Sin esta línea, las 106 anotaciones `@PreAuthorize` del monolito (cifra de la fase 1) no tendrían efecto: los controladores quedarían protegidos solo por las reglas de ruta.
- `@EnableConfigurationProperties(SeguridadProperties.class)`: registra `SeguridadProperties` como bean enlazado a `incidesec.*`.

### C.3 Comentario de clase (líneas 44–47)

Declara la decisión de diseño: el CSRF de Spring se deshabilita **a propósito** y lo sustituye `SesionCookieFilter` (Origin y token ligado a la sesión, según la decisión D100).

### C.4 Método `filtros(...)` (líneas 48–82)

**Firma (49–50).** Es un `@Bean` que devuelve `SecurityFilterChain`. Sus parámetros los resuelve Spring por tipo:

| Parámetro | Para qué |
|---|---|
| `HttpSecurity http` | El constructor de la cadena. |
| `SesionAutenticador autenticador` | Se pasa al filtro propio. |
| `SesionCookies cookies` | Se pasa al filtro. |
| `SeguridadProperties props` | Se pasa al filtro. |
| `ObjectProvider<PlataformaSesionFilter> plataforma` | Una dependencia **opcional**: si el bean no existe, `getIfAvailable()` devuelve `null` y el arranque no falla. |

Declara `throws Exception` porque `http.build()` lo exige.

**Bloques del cuerpo:**

1. **Línea 51, punto de entrada 401.** `AuthenticationEntryPoint noAutenticado = (req, res, ex) -> escribir(res, 401, "NO_AUTENTICADO", "Autenticacion requerida.");`.
   - Spring lo invoca cuando una petición **anónima** llega a una ruta protegida. Lo hace `ExceptionTranslationFilter` al capturar la denegación con un usuario anónimo.
   - Así el cliente recibe JSON con un código estable, en lugar de una página HTML o un desafío Basic.
2. **Línea 52, manejador 403.** `AccessDeniedHandler denegado`. Se invoca cuando el usuario **sí** está autenticado pero la regla de ruta lo rechaza. Escribe `403 ACCESO_DENEGADO`.
3. **Línea 54, ¿existe la plataforma?** `boolean conPlataforma = plataforma.getIfAvailable() != null;`. El comentario de la línea 53 explica el caso sin plataforma: sin controlador ni filtro, la ruta llega al dispatcher y responde 404, y la interfaz muestra «no habilitada».
4. **Línea 55, CSRF de Spring desactivado.** `http.csrf(AbstractHttpConfigurer::disable)`.
   - El CSRF de Spring guarda el token en `HttpSession` o en un repositorio de cookies con un formato propio.
   - IncideSec no usa `HttpSession` y prefiere un token **derivado** del token de sesión (ver `ProteccionCsrf`).
   - Desactivarlo **no** deja la API sin protección CSRF, porque la sustituye `SesionCookieFilter`. Es el error conceptual más importante que hay que evitar al defender este archivo.
5. **Línea 56, CORS activado.** `.cors(Customizer.withDefaults())`. Con la configuración por defecto, Spring Security busca un bean llamado exactamente `corsConfigurationSource` (por eso la línea 100 lo nombra así; el comentario de esa línea dice que con otro nombre la configuración no se aplicaba).
6. **Líneas 58–59, cabecera `Referrer-Policy: no-referrer`.** El comentario de la línea 57 explica el motivo: que ningún `Referer` salga desde la API, por ejemplo en los enlaces de invitación con tokens en la URL. Las demás cabeceras de seguridad por defecto de Spring Security siguen activas: `X-Content-Type-Options`, `X-Frame-Options`, `Cache-Control` y otras. PENDIENTE DE VERIFICAR la lista exacta en Spring Security 7 / Boot 4.1.2.
7. **Línea 60, `SessionCreationPolicy.STATELESS`.** Spring Security no crea ni usa `HttpSession`, y cada petición se autentica desde cero. Ojo: «stateless» se refiere al **servidor web**. El estado de la sesión de IncideSec vive en PostgreSQL (tabla `sesiones`), no en la memoria de Tomcat.
8. **Líneas 61–77, reglas de autorización por ruta.** Se evalúan **en orden** y gana la primera que coincide.

   | Líneas | Regla | Consecuencia |
   |---|---|---|
   | 62 | `POST` `/api/auth/login`, `/api/auth/mfa/verificar`, `/api/auth/mfa/reenviar`: `permitAll()` | Sin sesión, porque son los pasos para obtenerla. Solo POST: un GET a esas rutas cae en las reglas siguientes. |
   | 63 | `OPTIONS /**`: `permitAll()` | El navegador envía un *preflight* OPTIONS sin cookies antes de algunas peticiones CORS; si se exigiera sesión, fallaría siempre. |
   | 66–67 | `POST` de plataforma (`/auth/login`, `/auth/inscribir`, `/auth/confirmar`) e invitaciones (`/validar`, `/aceptar`): `permitAll()` | El plano de plataforma tiene su propio login. |
   | 68–69 | `/api/plataforma/**`: `access((auth, ctx) -> new AuthorizationDecision(!conPlataforma \|\| <tiene autoridad PLATAFORMA_SUPERADMIN>))` | Con la plataforma habilitada, exige la autoridad que pone `PlataformaSesionFilter`. Sin plataforma, concede el paso y la ruta responde 404 porque no hay controlador. `auth.get()` obtiene la `Authentication` actual, que puede ser anónima. |
   | 71 | `/api/auth/me`, `/logout`, `/password`: `authenticated()` | Cualquier autenticación no anónima, **incluida** la restringida por contraseña pendiente: quien tiene la contraseña vencida debe poder cambiarla, ver su perfil y salir (comentario de la línea 70). |
   | 74–75 | `/api/auth/mfa/totp/**`, `/api/auth/mfa/correo/**`, `/api/auth/mfa/factores`: `decision(auth.get(), CAMBIO_PASSWORD_PENDIENTE)` | Admite la sesión normal **y** la restringida por MFA obligatorio, que necesita inscribir el factor. Rechaza la de contraseña pendiente. Los comentarios de las líneas 72–73 aclaran que regenerar códigos y revocar factores **no** coinciden aquí y caen en `anyRequest`. |
   | 76–77 | `anyRequest()`: `decision(auth.get(), CAMBIO_PASSWORD_PENDIENTE, MFA_INSCRIPCION_PENDIENTE)` | El resto exige una sesión **normal**. |

9. **Línea 78, manejadores.** `.exceptionHandling(e -> e.authenticationEntryPoint(noAutenticado).accessDeniedHandler(denegado))` registra los objetos de los pasos 1 y 2.
10. **Línea 79, filtro propio.** `.addFilterBefore(new SesionCookieFilter(autenticador, cookies, props), AuthorizationFilter.class)`. Coloca el filtro **antes** de la decisión de acceso: cuando `AuthorizationFilter` evalúe las reglas del paso 8, el `SecurityContextHolder` ya tendrá la identidad (o seguirá anónimo). Se crea con `new` y no como bean para evitar que Spring Boot lo registre además como filtro de servlet y lo ejecute dos veces (Javadoc de `SesionCookieFilter.java:22`).
11. **Línea 80, filtro de plataforma.** `plataforma.ifAvailable(f -> http.addFilterBefore(f, AuthorizationFilter.class))`. Solo se añade si existe.
12. **Línea 81, construcción.** `return http.build();`.

### C.5 Método `decision(...)` (líneas 84–88)

```java
return new AuthorizationDecision(auth instanceof SesionAuthentication s && s.isAuthenticated()
        && s.getAuthorities().stream().noneMatch(x -> List.of(restringidas).contains(x.getAuthority())));
```

Tres condiciones, unidas con AND:

1. `auth instanceof SesionAuthentication s` (*pattern matching* de Java 16 o posterior). Exige el tipo **propio**:
   - una `AnonymousAuthenticationToken` (petición sin sesión) da `false`;
   - la `UsernamePasswordAuthenticationToken` del superadministrador de plataforma también da `false`.

   Esto separa las identidades: un superadministrador no puede usar las rutas de organización.
2. `s.isAuthenticated()`: `SesionAuthentication` llama a `setAuthenticated(true)` en su constructor, así que la condición es verdadera para todo objeto creado por `SesionAutenticador`.
3. Ninguna autoridad del usuario está en la lista `restringidas`.

Si la petición es anónima, la decisión `false` hace que `ExceptionTranslationFilter` llame al punto de entrada (401), no al manejador 403. Es el comportamiento estándar de Spring Security con usuarios anónimos.

`List.of(restringidas)` se crea una vez por cada autoridad evaluada. Es un costo menor: como mucho hay 37 autoridades.

### C.6 Bean `passwordEncoder` (líneas 90–97)

```java
if (props.bcryptStrength() < 10 && !env.acceptsProfiles(Profiles.of("test"))) {
    throw new IllegalStateException("incidesec.bcrypt-strength < 10 solo se permite con el perfil test.");
}
return new BCryptPasswordEncoder(props.bcryptStrength());
```

- `bcryptStrength` viene de `SeguridadProperties`: 12 por defecto (`@DefaultValue("12")`) y 4 en `application-test.properties`.
- El **costo** de BCrypt es logarítmico: cada punto duplica el tiempo de cálculo, y 12 equivale a 2¹² rondas de expansión de clave.
- La guarda impide que un despliegue real arranque con el costo barato de las pruebas (decisión D9). La complementa `PerfilTestGuard`, que exige que el perfil `test` use `Incidesec_test`.

### C.7 Bean `cors` (líneas 99–112)

1. **Línea 100:** `@Bean("corsConfigurationSource")`. El nombre es obligatorio (C.4, paso 5).
2. **Línea 102:** `validarOrigenes(props.cors().origins())` falla antes de construir nada si hay un origen peligroso.
3. **Líneas 103–108:**

   | Ajuste | Valor | Efecto |
   |---|---|---|
   | `setAllowedOrigins` | La lista exacta | Sin comodines. |
   | `setAllowedMethods` | `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS` | Métodos que el navegador puede usar entre orígenes. |
   | `setAllowedHeaders` | `Content-Type`, `X-XSRF-TOKEN`, `Authorization` | Cabeceras que el navegador puede enviar. El comentario aclara que `Authorization` solo sirve en el modo laboratorio. |
   | `setAllowCredentials(true)` | — | El navegador envía y acepta cookies en peticiones entre orígenes **solo** para la lista blanca. Combinado con `*` sería peligroso, por eso la validación prohíbe `*`. |
   | `setMaxAge(3600L)` | 1 hora | El navegador puede cachear el resultado del *preflight*. |

4. **Líneas 109–111:** se registra solo para `/api/**`.

### C.8 Método `validarOrigenes` (líneas 114–124)

Para cada origen:
1. `s` = el origen sin espacios; un `null` se convierte en `""`.
2. `forma` = coincide con `^https?://[A-Za-z0-9.-]+(:\d{1,5})?$`. Solo esquema, host y puerto opcional: sin ruta, sin barra final, sin `*` y sin usuario.
3. `local` = coincide con `^http://(localhost|127\.0\.0\.1)(:\d{1,5})?$`.
4. Si no tiene la forma válida, o es `http://` sin ser local, lanza `IllegalStateException` y el arranque se rechaza.

Consecuencia: en un despliegue real solo se admite **HTTPS**. Es `static` (visibilidad de paquete) para que `SecurityConfigTest` lo pruebe directamente.

### C.9 Método `escribir` (líneas 126–132)

Escribe la respuesta de error sin pasar por Spring MVC. Es necesario porque los filtros y los manejadores se ejecutan **fuera** del `DispatcherServlet` y no los alcanza `GlobalExceptionHandler`.

```java
res.setStatus(estado);
res.setContentType(MediaType.APPLICATION_JSON_VALUE);
res.setCharacterEncoding("UTF-8");
res.getWriter().write("{\"codigo\":\"" + codigo + "\",\"mensaje\":\"" + mensaje + "\",\"timestamp\":\"" + Instant.now() + "\",\"correlacion\":\"" + UUID.randomUUID() + "\"}");
```

- Produce el mismo formato que `ApiError`, menos `motivos`.
- Arma el JSON **concatenando texto, sin escapar**. Es seguro mientras `codigo` y `mensaje` sean literales internos sin comillas, como en todos los usos de este módulo.
- `integraciones/config/ColectorSecurityConfig.java:125` le pasa `e.getMessage()` de una `ApiException`. Si algún mensaje contuviera `"`, el JSON quedaría mal formado. Es una observación de robustez, no un fallo comprobado; no se corrigió.

## D. Justificación técnica

| Mecanismo | Por qué (según el proyecto) | Ventajas | Limitaciones | Alternativas razonables |
|---|---|---|---|---|
| `SecurityFilterChain` declarativa | Es la forma de configuración de Spring Security 6 y 7 (no hay `WebSecurityConfigurerAdapter`). | Las reglas son visibles en un solo lugar y probables. | El orden de las reglas importa y un error de orden abre rutas. | Anotaciones solas (`@PreAuthorize`) sin reglas de ruta: menos defensa en profundidad. |
| CSRF propio en lugar del de Spring | D100: un token ligado a la sesión opaca sin `HttpSession`. | No requiere estado extra; se rota con la sesión. | Es código propio que mantener; Spring tiene `CookieCsrfTokenRepository`. | `CookieCsrfTokenRepository` con `SameSite=Strict`. Explicación técnica general, no una decisión documentada. |
| `STATELESS` | D99: sesión opaca en la base de datos, no en Tomcat. | Reinicios y escalado sin afinidad de sesión. | Consultas a la base en cada petición. | `HttpSession` con Spring Session JDBC. |
| BCrypt con costo 12 y guarda | D9. | Es lento a propósito ante la fuerza bruta. | Limitado a 72 bytes (lo controla `PoliticaPassword`). | Argon2id (`Argon2PasswordEncoder`) o PBKDF2. Explicación general. |
| CORS de lista exacta | D14, D100. | Impide leer la API desde orígenes ajenos con credenciales. | Cada dominio nuevo requiere cambiar la configuración. | Servir el frontend y la API en el mismo origen sin CORS, que es lo que hace la demo con Caddy; CORS queda como segunda capa. |

## E. Ejemplo práctico (ilustrativo, sin datos reales)

Configuración: `incidesec.cors.origins=https://app.ejemplo.bo` y plataforma deshabilitada.

| Petición | Regla que coincide | Resultado |
|---|---|---|
| `POST /api/auth/login`, `Origin: https://app.ejemplo.bo` | Línea 62 (`permitAll`) | Llega a `AuthController.login`. |
| `GET /api/incidentes` sin cookie | `anyRequest` → `decision(Anonymous…)` = false; anónimo | **401** `{"codigo":"NO_AUTENTICADO",…}` (línea 51) |
| `GET /api/incidentes` con una sesión cuya contraseña venció | `anyRequest` → tiene `CAMBIO_PASSWORD_PENDIENTE` | **403** `ACCESO_DENEGADO` (línea 52) |
| `GET /api/auth/me` con esa misma sesión | Línea 71 (`authenticated`) | 200 con `permisos=[]` y `cambioPasswordRequerido=true` |
| `GET /api/plataforma/organizaciones` | Línea 68: `!conPlataforma` = true | Pasa la autorización y llega al dispatcher → **404** (no hay controlador) |
| Arranque con `incidesec.cors.origins=*` | `validarOrigenes` | `IllegalStateException`: la aplicación no arranca. |

## F. Evidencia

| Prueba | Casos | Tipo |
|---|---|---|
| `backend/src/test/java/com/incidesec/backend/seguridad/config/SecurityConfigTest.java` (49 l.) | `aceptaOrigenesExactosHttpsYLocalhost`, `rechazaComodinesRutasYHttpNoLocal`, `unSoloOrigenMaloInvalidaTodaLaLista`, `bcryptBaratoSoloSePermiteConElPerfilTest`, `sinPerfilTestElCostoBajoDeBcryptImpideArrancar` | Unitaria, sin la base |
| `SesionCookieIT.corsRechazaOrigenesAjenosYPermiteCredencialesSoloAlPropio` | CORS en contexto Spring completo | Integración (`Incidesec_test`) |
| `SesionHttpRealIT.corsConCredencialesSoloParaOrigenesPermitidos` | CORS sobre Tomcat real (`java.net.http`) | Integración HTTP real, **sin navegador** |
| `RbacModulosNuevosIT`, `AdminIT` | 401 y 403 por ruta y por permiso | Integración |

Validación real en navegador o staging: no se encontró evidencia en esta fase.

## G. Defensa

**En un minuto.** `SecurityConfig` es el único lugar donde IncideSec declara qué rutas son públicas y cuáles exigen sesión. Crea una cadena de Spring Security sin `HttpSession` (`STATELESS`), porque la sesión vive en PostgreSQL. Desactiva el CSRF de Spring porque lo reemplaza un filtro propio que verifica el `Origin` y un token ligado a la sesión, y ese filtro se inserta **antes** de la decisión de autorización. Las reglas dejan públicas solo las rutas de login, el segundo factor y el *preflight* CORS. Las sesiones restringidas, por contraseña vencida o por MFA pendiente, solo alcanzan las rutas mínimas. Además, la clase impide arrancar con BCrypt barato o con orígenes CORS peligrosos.

**Preguntas difíciles:**

1. *«Si deshabilitan el CSRF, ¿no son vulnerables?»*
   No. `SecurityConfig.java:55` deshabilita solo la implementación de Spring. `SesionCookieFilter.java:56–64` aplica la protección propia:
   - un `Origin` en la lista blanca para todo método no seguro con cookie;
   - un `X-XSRF-TOKEN` igual al SHA-256 ligado a la sesión (`ProteccionCsrf.valido`).

   Lo prueba `SesionCookieFilterTest.postConOriginValidoSinCsrfEsCsrfInvalido`.
2. *«¿Qué significa STATELESS si guardan sesiones?»*
   Que Tomcat y Spring no guardan estado de sesión en memoria (`HttpSession`). La sesión es una fila de `sesiones` que se consulta en cada petición (`SesionAutenticador.autenticar`). Así un reinicio no pierde las sesiones, y la revocación es inmediata.
3. *«¿Por qué una petición sin cookie recibe 401 y no 403?»*
   Porque la `Authentication` es anónima. Cuando `decision()` niega el acceso a un anónimo, Spring invoca el `AuthenticationEntryPoint` (línea 51), no el `AccessDeniedHandler` (línea 52).
4. *«¿Cómo impiden que el superadministrador use rutas de organización?»*
   `decision()` exige `instanceof SesionAuthentication` (línea 86), y la sesión de plataforma es una `UsernamePasswordAuthenticationToken` (`PlataformaSesionFilter.java:80`).
5. *«¿Qué pasa si alguien configura `cors.origins=*`?»*
   `validarOrigenes` (líneas 115–123) lanza `IllegalStateException` y la aplicación no arranca. Lo prueba `rechazaComodinesRutasYHttpNoLocal`.

**Errores conceptuales que debe evitar:**
- Decir que «no hay protección CSRF».
- Decir que «STATELESS significa JWT»: IncideSec eliminó JWT (D99).
- Decir que las reglas de ruta bastan. Las `@PreAuthorize` son la segunda barrera, y el filtrado por organización en los servicios es la tercera.
- Decir que `SecurityConfig` se ejecuta en cada petición: crea objetos al arrancar.

---

# 2. `SesionCookieFilter.java`

## A. Identificación

| Campo | Valor |
|---|---|
| Ruta | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionCookieFilter.java` |
| Clase | `public class SesionCookieFilter extends OncePerRequestFilter` |
| Paquete | `com.incidesec.backend.seguridad.seguridad` |
| Responsabilidad | En dos fases: (1) defensa CSRF (Origin y token) para peticiones que podrían falsificarse; (2) autenticación por cookie, que rellena el `SecurityContextHolder`. |
| Por qué está en `seguridad/seguridad/` | Agrupa los componentes que operan en el borde HTTP: filtro, cookies, CSRF y principal. El nombre repetido es una convención del proyecto que conviene aclarar en la defensa. |
| Capa | **Middleware** de seguridad: antes del controlador y fuera de Spring MVC. |
| Relaciones | La crea `SecurityConfig`. Usa `SesionAutenticador`, `SesionCookies`, `SeguridadProperties`, `ProteccionCsrf`, `TokenService` y `SecurityConfig.escribir`. |

## B. Explicación previa del flujo

| Pregunta | Respuesta |
|---|---|
| ¿Quién lo llama? | El `FilterChainProxy` de Spring Security, en cada petición que atiende la cadena general, justo antes de `AuthorizationFilter`. |
| ¿Qué sucede antes? | Tomcat recibió la petición y los filtros anteriores de la cadena ya se ejecutaron: CORS (que responde los *preflight*), cabeceras y contexto. |
| ¿Qué recibe? | `HttpServletRequest`, con método, URI, cookies y cabeceras (`Authorization`, `X-Incidesec-Token-Mode`, `Origin`, `Referer`, `X-XSRF-TOKEN`), además de `HttpServletResponse` y `FilterChain`. |
| ¿Qué transforma o comprueba? | Si la petición es de laboratorio (Bearer), si es pública, si el origen es aceptable, si el CSRF es válido y si el token tiene la forma correcta. Lo convierte en una `Authentication`. |
| ¿A qué clases llama? | `SesionCookies.leer`, `ProteccionCsrf.metodoSeguro`, `origenPermitido` y `valido`, `SecurityConfig.escribir`, `TokenService.formaValida`, `SesionAutenticador.autenticar` y `SecurityContextHolder`. |
| ¿Qué devuelve? | Nada (`void`). Continúa con `chain.doFilter`, o corta la cadena y escribe un 403. |
| ¿Qué ocurre después? | `AuthorizationFilter` evalúa las reglas de `SecurityConfig` con la identidad (o su ausencia) que dejó este filtro. |
| ¿Qué resultado produce? | Una petición autenticada con `UsuarioAutenticado` y permisos, una petición anónima o una respuesta 403. |
| ¿Qué pasaría si fallara o no existiera? | Sin él, ninguna cookie se convertiría en identidad: toda ruta protegida respondería 401 y el sistema no sería usable. Si se quitara solo la fase CSRF, un sitio malicioso podría lanzar POST con la cookie de la víctima. `SameSite=Strict` lo mitigaría en navegadores modernos, pero se perdería la segunda capa. |

## C. Explicación del código

### C.1 Imports (líneas 3–16)

`IOException` y `List` del JDK; `SecurityContextHolder`, el almacén de la identidad por hilo; `OncePerRequestFilter`, que garantiza una sola ejecución por petición aunque haya reenvíos internos (*forward*, *error dispatch*); las clases propias; y las clases servlet de Jakarta.

### C.2 Javadoc (líneas 18–23)

Documenta las dos fases, los códigos 403, la exención del modo laboratorio y por qué no es un bean.

### C.3 Atributos y constructor (líneas 26–36)

| Atributo | Origen | Uso |
|---|---|---|
| `autenticador` | Parámetro | Fase 2. |
| `cookies` | Parámetro | Leer la cookie. |
| `bearerHabilitado` | `props.sesion().bearerHabilitado()` | Modo laboratorio. Es falso por defecto y solo se admite con el perfil `test` (`SesionCookies.validar:79–81`). |
| `origenes` | `props.cors().origins()` con `trim` | La **misma** lista que CORS: un único lugar de configuración. |

Todos son `final`: el filtro es inmutable y seguro entre hilos.

### C.4 `shouldNotFilter` (líneas 38–43)

Devuelve `true` (no filtrar) para las URI que empiezan por `/api/plataforma/` o `/api/invitaciones/`. Esas rutas tienen su propio filtro (`PlataformaSesionFilter`) y su propia sesión. Así una cookie de organización nunca participa en ellas. Compara con `startsWith` sobre `getRequestURI()`, que incluye el *context path*: en IncideSec es vacío; PENDIENTE DE VERIFICAR si algún despliegue usa un *context path*.

### C.5 `doFilterInternal`, bloque por bloque (líneas 45–76)

**Línea 48.** `String auth = req.getHeader("Authorization");`. Lee la cabecera, que normalmente no existe.

**Línea 49.** `boolean bearer = bearerHabilitado && auth != null && auth.regionMatches(true, 0, "Bearer ", 0, 7);`. Es `true` solo si el modo laboratorio está habilitado **y** la cabecera empieza por `Bearer ` (sin distinguir mayúsculas). Con el modo apagado, una cabecera `Authorization` se **ignora** por completo (prueba `conBearerApagadoLaCabeceraAuthorizationSeIgnora`).

**Línea 50.** `boolean laboratorio = bearer || (bearerHabilitado && "body".equalsIgnoreCase(req.getHeader(SesionCookies.CABECERA_MODO)));`. La petición es «de laboratorio» si usa Bearer, o si el modo está habilitado y trae `X-Incidesec-Token-Mode: body` (los scripts de prueba piden así el token en el cuerpo del login).

> **Observación.** Con `bearerHabilitado=true`, una petición con **cookie** y la cabecera `X-Incidesec-Token-Mode: body` queda exenta de la verificación de Origin y CSRF (línea 56: `!laboratorio`), y además se autentica por la cookie (línea 51, porque `bearer` es falso). Es una debilidad **limitada al perfil `test`** por las guardas de arranque (D106). En producción y staging `bearerHabilitado=false` y la condición es siempre falsa. Registrado, no corregido.

**Línea 51.** `String token = bearer ? auth.substring(7).trim() : cookies.leer(req).orElse(null);`. Con Bearer, el token es lo que sigue a `Bearer `. Si no, el valor de la cookie de sesión, o `null`.

**Líneas 52–54.** Calcula `ruta = getRequestURI()` y `publica = POST && ruta ∈ {/api/auth/login, /api/auth/mfa/verificar, /api/auth/mfa/reenviar}`. Es la misma lista que la línea 62 de `SecurityConfig`. Están **duplicadas** en dos archivos y un cambio en una exige el cambio en la otra (observación de mantenimiento).

**Línea 56, condición de la fase CSRF.** Se exige protección si se cumplen las cuatro condiciones:

1. `!laboratorio`;
2. `!ProteccionCsrf.metodoSeguro(método)`, es decir, POST, PUT, PATCH, DELETE o cualquier otro que no sea GET, HEAD, OPTIONS o TRACE;
3. `ruta.startsWith("/api/")`;
4. `publica || token != null`: es pública (login o MFA) o trae una cookie de sesión.

Si no hay cookie y la ruta no es pública, no se exige nada, porque la petición seguirá anónima y recibirá 401. Un atacante no gana nada sin la cookie de la víctima.

**Líneas 57–60, verificación de Origin.** Si `!ProteccionCsrf.origenPermitido(Origin, Referer, origenes)`:
- escribe 403 `ORIGEN_NO_PERMITIDO`;
- hace `return`, que **corta** la cadena: no hay `chain.doFilter` y el controlador nunca se ejecuta.

**Líneas 61–64, verificación del token CSRF.** Solo si `!publica`: en el login no existe aún una sesión a la que ligarlo. Si `!ProteccionCsrf.valido(X-XSRF-TOKEN, token)`, escribe 403 `CSRF_INVALIDO` y hace `return`.

**Líneas 66–74, fase de autenticación.**
- El comentario de la línea 66 explica el motivo: en las rutas públicas se ignora la sesión, porque una cookie caducada no debe impedir volver a iniciar sesión.
- `if (!publica && TokenService.formaValida(token))`: solo se consulta la base si el token tiene exactamente 43 caracteres base64url. Un JWT antiguo (con puntos) o basura no llega a la base.
- `autenticador.autenticar(token).ifPresent(a -> { … })`. Si hay autenticación:
  1. crea un contexto **nuevo** (`createEmptyContext`), en lugar de modificar el existente, que es la práctica recomendada;
  2. le asigna `a`;
  3. lo instala en `SecurityContextHolder`, que lo guarda en un `ThreadLocal` del hilo de la petición;
  4. pone el atributo `incidesec.sesion.via-cookie = !bearer`. Lo leen `RotadorSesion` (para decidir si rota) y `ia.web.ChatController` (para revalidar en el streaming).
- Si `autenticar` devuelve vacío, no se hace nada: la petición sigue anónima.

**Línea 75.** `chain.doFilter(req, res);` continúa la cadena en los casos que no se cortaron.

¿Quién limpia el `SecurityContextHolder` al final? Los filtros estándar de Spring Security (`SecurityContextHolderFilter`) lo limpian al terminar la petición. Es el comportamiento conocido de Spring Security; no se verificó línea a línea en esta fase.

### C.6 Excepciones

El filtro no captura excepciones. Si `autenticar` lanzara una (por ejemplo, la base caída), la excepción subiría por la cadena de filtros sin pasar por `GlobalExceptionHandler`. Qué recibe el cliente en ese caso queda PENDIENTE DE VERIFICAR. Lo esperable es el error por defecto del contenedor: en staging, `server.error.include-stacktrace=never` y `include-message=never`.

## D. Justificación técnica

| Decisión | Motivo (proyecto) | Ventaja | Limitación | Alternativa |
|---|---|---|---|---|
| Verificar el `Origin` (y el `Referer` como respaldo) | D100 | Los navegadores no dejan falsificar `Origin` desde JavaScript | Clientes que no envían ni `Origin` ni `Referer` se rechazan en los métodos no seguros | Solo el token CSRF. |
| Token ligado a la sesión | D100 | No requiere almacenamiento extra | Si un atacante tuviera la cookie de sesión, podría calcularlo, pero entonces el CSRF ya no importa | El patrón *synchronizer token* con almacenamiento. |
| Comprobar la forma del token antes de ir a la base | D99 | Ahorra consultas y rechaza los JWT antiguos | — | — |
| `OncePerRequestFilter` | Estándar | Evita la doble ejecución en reenvíos internos | — | `GenericFilterBean`. |

## E. Ejemplo práctico (ilustrativo)

Configuración `origenes = [https://app.ejemplo.bo]`; el token de la cookie es `T` (43 caracteres) y su CSRF derivado es `C`.

| Entrada | Recorrido | Salida |
|---|---|---|
| `POST /api/incidentes`, cookie `T`, sin `Origin` ni `Referer` | Línea 56: hay token → `origenPermitido(null, null)` = false | 403 `ORIGEN_NO_PERMITIDO` |
| La misma, con `Origin: https://malo.com` | Origen fuera de la lista | 403 `ORIGEN_NO_PERMITIDO` |
| `Origin` correcto, sin `X-XSRF-TOKEN` | `valido(null, T)` = false | 403 `CSRF_INVALIDO` |
| `Origin` correcto y `X-XSRF-TOKEN: C` | Pasa → `formaValida(T)` → `autenticar(T)` | Petición autenticada; sigue al controlador |
| `GET /api/incidentes`, cookie `T`, sin `Origin` | GET es seguro: no hay fase CSRF | Autentica y continúa |
| `POST /api/auth/login` con una cookie vieja y `Origin` correcto | `publica` → verifica el Origin, pero no el CSRF ni la autenticación | Llega al login; la cookie vieja se ignora |

## F. Evidencia

`backend/src/test/java/com/incidesec/backend/seguridad/seguridad/SesionCookieFilterTest.java` (185 l., unitaria) tiene 12 casos: `postConCookieSinOriginEsOrigenNoPermitido`, `postConOriginAjenoEsOrigenNoPermitido`, `postConOriginValidoSinCsrfEsCsrfInvalido`, `csrfDeOtraSesionEsInvalido`, `postConOriginYCsrfValidosAutenticaPorCookie`, `refererValidoSustituyeAOrigin`, `getNoExigeOriginNiCsrfPeroSiAutentica`, `loginPublicoExigeOriginPeroNoCsrfNiAutentica`, `conBearerApagadoLaCabeceraAuthorizationSeIgnora`, `conBearerHabilitadoQuedaExentoYSeAutenticaSinMarcarCookie`, `elLoginDeLaboratorioConCabeceraDeModoQuedaExentoSoloSiEstaHabilitado` y `unJwtAntiguoEnLaCookieNoAutentica`, más el método de preparación `limpiar`.

Integración: `SesionCookieIT.loginYVerificacionMfaExigenOrigenPropio`, `unJwtAntiguoOUnValorMalformadoComoCookieNoAutentica`; `SesionHttpRealIT.loginEmiteCookiesConAtributosRealesYLaSesionFuncionaSoloConCsrfYOrigen`, sobre HTTP real y sin navegador.

No hay una prueba del caso «cookie de sesión + `X-Incidesec-Token-Mode: body` con bearer habilitado en una ruta **no** pública». El caso más cercano, `elLoginDeLaboratorioConCabeceraDeModoQuedaExentoSoloSiEstaHabilitado` (líneas 168–175), prueba solo `POST /api/auth/login` sin `Origin`: con el modo habilitado responde 200 (exento) y con el modo apagado, 403.

## G. Defensa

**En un minuto.** `SesionCookieFilter` es el portero de cada petición. Primero, si la petición modifica algo y trae la cookie de sesión, comprueba que venga de un origen autorizado y que incluya el token CSRF correcto. Ese token se deriva del token de sesión y solo puede conocerlo una página de nuestro propio sitio. Si algo falla, corta la petición con 403 y el controlador no se ejecuta. Después convierte la cookie en una identidad: pregunta a `SesionAutenticador`, que consulta la base, e instala el resultado en el contexto de seguridad. Si la sesión no es válida, la petición sigue anónima y Spring responde 401 más adelante.

**Preguntas difíciles:**

1. *«¿Por qué verifican el Origin en el login, si allí no hay sesión?»*
   Para impedir el *login CSRF*: un sitio ajeno podría iniciar sesión a la víctima en una cuenta del atacante. El login no tiene token que ligar, así que lo protegen el `Origin` (líneas 56–60) y `SameSite=Strict`. Lo explica la Javadoc de `ProteccionCsrf.java:20–21`.
2. *«¿Qué pasa con un GET?»*
   Los métodos seguros no pasan la fase CSRF (línea 56). Los GET no deben modificar el estado; esa es una regla de diseño de la API que cada controlador debe respetar.
3. *«¿Por qué no es un `@Component`?»*
   Spring Boot registraría automáticamente todo bean `Filter` como filtro de servlet, además de la cadena de seguridad, y se ejecutaría dos veces (Javadoc de la línea 22).
4. *«¿Se consulta la base con cualquier cookie?»*
   No. Solo con 43 caracteres base64url (`TokenService.formaValida`, línea 67).
5. *«¿Hay alguna forma de saltarse el CSRF?»*
   Solo en el modo laboratorio (`bearer-habilitado`, perfil `test`). Las guardas impiden activarlo en otros perfiles.

**Errores que debe evitar:**
- Decir que el filtro «valida JWT».
- Decir que un 403 `CSRF_INVALIDO` cierra la sesión: no la revoca.
- Confundir `ORIGEN_NO_PERMITIDO`, que es la fase CSRF del filtro, con un rechazo de CORS, que lo hace el navegador al leer la respuesta.

---

# 3. `ProteccionCsrf.java`

## A. Identificación

| Campo | Valor |
|---|---|
| Ruta | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/ProteccionCsrf.java` |
| Clase | `public final class ProteccionCsrf` (constructor privado; solo métodos `static`) |
| Paquete | `com.incidesec.backend.seguridad.seguridad` |
| Responsabilidad | La lógica **pura**, sin estado ni dependencias de Spring, de la protección CSRF: qué métodos son seguros, cómo se calcula y se compara el token y cuándo un origen es aceptable. |
| Capa | Utilidad de seguridad del borde HTTP. |
| Relaciones | La usan `SesionCookieFilter`, `SesionCookies` (para emitir la cookie `XSRF-TOKEN`) y `plataforma.web.PlataformaSesionFilter`. |

## B. Flujo previo

| Pregunta | Respuesta |
|---|---|
| ¿Quién lo llama? | `SesionCookieFilter`, en cada petición no segura, y `SesionCookies.emitir`, en cada emisión o rotación de sesión. |
| ¿Qué recibe? | Cadenas: el método HTTP, el token de sesión, la cabecera CSRF, el `Origin`, el `Referer` y la colección de orígenes permitidos. |
| ¿Qué devuelve? | Booleanos o el token CSRF en base64url. |
| ¿Qué pasaría si no existiera? | No habría token que comparar y la segunda capa de CSRF desaparecería. |

## C. Código

- **Líneas 12–22, Javadoc.** Define el mecanismo completo. Conviene citarla en la defensa:
  - token = base64url(SHA-256(`"incidesec-csrf|"` + token de sesión));
  - está ligado a la sesión, así que quien no conoce la cookie HttpOnly no puede calcularlo, ni siquiera inyectando cookies desde un subdominio;
  - conocerlo no revela la sesión, porque es un hash de 256 bits aleatorios;
  - rota junto con la sesión;
  - en el login y en el MFA lo sustituyen la verificación de `Origin` y `SameSite=Strict`.
- **Línea 25.** `METODOS_SEGUROS = Set.of("GET", "HEAD", "OPTIONS", "TRACE")`: los métodos que, por la definición de HTTP, no deben cambiar el estado.
- **Líneas 27–28.** El constructor privado impide crear instancias.
- **Líneas 30–32, `metodoSeguro`.** Devuelve `true` si el método es `null` o está en el conjunto, comparado en mayúsculas con `Locale.ROOT`, que evita sorpresas de mayúsculas en idiomas como el turco. Un método `null` cuenta como seguro, pero en la práctica Tomcat siempre informa el método.
- **Líneas 34–41, `token(tokenSesion)`.**
  1. Concatena el prefijo de dominio de uso, `incidesec-csrf|`. Ese prefijo hace que el hash CSRF sea distinto del que se guarda en la base, que es SHA-256 hexadecimal del token **sin** prefijo (`TokenService.hash`): conocer uno no da el otro.
  2. Calcula SHA-256 sobre UTF-8.
  3. Lo codifica en base64url **sin relleno** (43 caracteres), que es seguro en cookies y cabeceras.
  4. Si el JDK no tuviera SHA-256 (`NoSuchAlgorithmException`), lanza `IllegalStateException`. Es imposible en la práctica, porque todo JDK debe incluir SHA-256.
- **Líneas 43–46, `valido(cabecera, tokenSesion)`.**
  1. Falso si la cabecera es `null` o está en blanco, o si no hay token de sesión.
  2. Compara con `MessageDigest.isEqual(bytes(cabecera), bytes(token(tokenSesion)))`, en **tiempo constante**, para que el tiempo de respuesta no revele cuántos caracteres coinciden.
- **Líneas 48–61, `origenPermitido(origin, referer, permitidos)`.**
  1. Si hay `Origin` no vacío, devuelve `permitidos.contains(origin.trim())`, una comparación **exacta**. En este caso el `Referer` ni se mira.
  2. Si no hay `Origin`, pero tampoco `Referer`, devuelve `false`.
  3. Si solo hay `Referer`:
     - lo convierte con `URI.create`;
     - exige que tenga esquema y host;
     - reconstruye `esquema://host[:puerto]` en minúsculas;
     - comprueba que esté en la lista.
  4. Una URI inválida (`IllegalArgumentException`) devuelve `false`.

  El puerto se incluye solo si la URI lo trae explícito (`getPort() >= 0`). `https://app.ejemplo.bo:443/x` daría `https://app.ejemplo.bo:443`, que **no** coincide con `https://app.ejemplo.bo`. Es un caso borde sin prueba localizada (PENDIENTE DE VERIFICAR); los navegadores normalmente omiten el puerto por defecto.

## D. Justificación

El patrón se conoce como *double-submit cookie* ligado a la sesión: el servidor no guarda el token CSRF, lo recalcula. Comparado con el *double-submit* simple, que usa un valor aleatorio independiente en una cookie, ligarlo a la sesión impide que un atacante capaz de **escribir** cookies desde un subdominio fije un par cookie/cabecera que conozca. Es una explicación técnica general, coherente con la Javadoc. La limitación es que depende de que el token de sesión sea secreto, lo que está garantizado por `HttpOnly`.

## E. Ejemplo (ilustrativo)

- Token de sesión: `AAAA…` (43 caracteres).
- `token(...)` = base64url(SHA-256(`"incidesec-csrf|AAAA…"`)) = `Xy9…` (43 caracteres; el valor es ilustrativo).
- El navegador lee la cookie `XSRF-TOKEN=Xy9…` y envía `X-XSRF-TOKEN: Xy9…`.
- `valido("Xy9…", "AAAA…")` = `true`.
- Si se cambia un carácter, `false`.
- `origenPermitido(null, "https://app.ejemplo.bo/incidentes/1", [https://app.ejemplo.bo])` = `true`.

## F. Evidencia

`backend/src/test/java/com/incidesec/backend/seguridad/seguridad/ProteccionCsrfTest.java` (62 l.): `metodosSegurosNoExigenProteccion`, `originDebeEstarEnLaListaExacta`, `sinOriginSeUsaElOrigenDelReferer`, `sinOriginNiRefererSeRechaza` y `elTokenCsrfEstaLigadoALaSesionYEsDeterminista`. Es una prueba unitaria y no necesita la base.

## G. Defensa

**En un minuto.** `ProteccionCsrf` calcula el token CSRF como un hash del token de sesión con un prefijo propio. Como la cookie de sesión es HttpOnly, solo el servidor conoce ese token. El servidor entrega el hash en una cookie legible, el frontend lo copia en una cabecera y el servidor lo recalcula y compara en tiempo constante. Un sitio ajeno no puede leer nuestras cookies ni calcular el valor, así que no puede falsificar la cabecera.

**Preguntas:**

1. *«¿Por qué una cookie HttpOnly no elimina por sí sola el CSRF?»*
   Porque el navegador **adjunta** la cookie automáticamente a las peticiones hacia el sitio, también a las provocadas por otra página. HttpOnly impide **leerla** desde JavaScript, pero no impide **enviarla**. Por eso hace falta algo que el atacante no pueda poner: el `Origin` correcto y el token en la cabecera.
2. *«¿Por qué no guardan el token CSRF en la base?»*
   Porque es determinista a partir del token de sesión (`token()`), y basta recalcularlo.
3. *«¿Qué pasa al rotar la sesión?»*
   `SesionCookies.emitir` publica la `XSRF-TOKEN` derivada del token nuevo, y el frontend la relee en cada petición (`http.ts:62`).

**Errores que debe evitar:** decir que el token CSRF «es aleatorio» (es derivado); decir que `SameSite` hace innecesario el resto (es una capa adicional).

---

# 4. `SesionCookies.java`

## A. Identificación

| Campo | Valor |
|---|---|
| Ruta | `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionCookies.java` |
| Clase | `@Component public class SesionCookies` |
| Paquete | `com.incidesec.backend.seguridad.seguridad` |
| Responsabilidad | Todo lo relativo a las cookies: validar su configuración al arrancar, leer la cookie de sesión, emitir y borrar las dos cookies y decidir qué sale en el cuerpo del login. |
| Capa | Borde HTTP (componente de soporte del filtro y de los controladores). |
| Relaciones | La usan `AuthController`, `MfaController`, `RotadorSesion`, `SecurityConfig`, `SesionCookieFilter` e `ia.web.ChatController`. Depende de `SeguridadProperties`, `Environment`, `ProteccionCsrf`, `ResultadoLogin` y `Dtos.LoginResponse`. |

## B. Flujo previo

| Pregunta | Respuesta |
|---|---|
| ¿Quién la llama? | Spring la construye al arrancar, y su constructor **valida** la configuración. En tiempo de petición la usan el filtro (`leer`) y los controladores y `RotadorSesion` (`responder`, `emitir`, `borrar`). |
| ¿Qué recibe? | Las propiedades, la petición o la respuesta, el token y el `ResultadoLogin`. |
| ¿Qué devuelve? | El nombre de la cookie, `Optional<String>` o un `LoginResponse`. |
| ¿Qué efecto produce? | Las cabeceras `Set-Cookie` en la respuesta. |
| ¿Qué pasaría si no existiera? | El token no llegaría al navegador, o llegaría con atributos inseguros. Además, una combinación peligrosa de propiedades, como una cookie sin `Secure` fuera de local, no se detectaría al arrancar. |

## C. Código

**Constantes (líneas 29–38):**

| Constante | Valor | Significado |
|---|---|---|
| `NOMBRE_SEGURO` | `__Host-incidesec_sid` | El prefijo **`__Host-`** obliga al navegador a aceptar la cookie solo si es `Secure`, tiene `Path=/` y **no** tiene `Domain`. Así un subdominio no puede sobrescribirla. |
| `NOMBRE_LOCAL` | `incidesec_sid` | Para desarrollo en `http://localhost`, donde no puede haber `Secure`. |
| `COOKIE_CSRF` | `XSRF-TOKEN` | La cookie legible con el token CSRF. |
| `CABECERA_CSRF` | `X-XSRF-TOKEN` | La cabecera donde el frontend la devuelve. |
| `CABECERA_MODO` | `X-Incidesec-Token-Mode` | Solo para el laboratorio. |
| `ATTR_VIA_COOKIE` | `incidesec.sesion.via-cookie` | El atributo de petición que pone el filtro. |
| `ORIGEN_LOCAL` | Regex de `http://localhost` / `127.0.0.1` | Valida que el modo local solo conviva con orígenes locales. |

**Constructor (44–48).** `nombre = validar(props, perfil test activo)`, más `secure` y `bearerHabilitado`. Como valida en el constructor y Spring construye el bean al arrancar, **una configuración inválida impide arrancar**.

**`validar` (50–83), reglas en orden.** Cada una lanza `IllegalStateException` con un mensaje que nombra la propiedad, nunca un valor secreto.

1. Nombre efectivo: si está vacío, `__Host-incidesec_sid` con `secure` o `incidesec_sid` sin él. Si no, el valor recortado.
2. El nombre debe cumplir `[A-Za-z0-9_-]{1,64}`, que evita caracteres que romperían la cabecera.
3. `ttlMinutos > 0`.
4. `inactividadSegundos > 0`.
5. Con `secure`, el nombre debe empezar por `__Host-`, para garantizar la protección del prefijo.
6. Sin `secure`, solo se admite con `modoLocal=true`: nunca se emite una cookie sin `Secure` en un despliegue real.
7. Sin `secure`, el nombre no puede llevar `__Host-`, porque el navegador la rechazaría.
8. Con `modoLocal`, todos los orígenes CORS deben ser locales.
9. `bearerHabilitado` solo con el perfil `test` (D106).

**`leer` (89–96).** Recorre `req.getCookies()`; si es `null`, devuelve vacío. Devuelve la primera cookie cuyo nombre sea **exactamente** el efectivo y cuyo valor no sea vacío.

**`emitir` (98–102).** Añade dos cabeceras `Set-Cookie`:
1. la de sesión, `construir(nombre, token, httpOnly=true, maxAge)`;
2. la CSRF, `construir("XSRF-TOKEN", ProteccionCsrf.token(token), httpOnly=false, maxAge)`, **legible** por JavaScript a propósito, para poder copiarla en la cabecera.

Las dos tienen el mismo `Max-Age`, así que caducan juntas.

**`borrar` (104–108).** Las mismas dos cookies con un valor vacío y `Max-Age=0`. Deben llevar los **mismos atributos** (nombre, `Path`, `Secure`), porque si no, el navegador no reemplazaría la cookie original.

**`responder` (110–118).**
1. Si `r.token() == null`, es un desafío MFA o un login no completado: devuelve la respuesta sin emitir cookies.
2. Si no, `emitir(res, token, maxAge)`.
3. El token entra al cuerpo **solo** si `bearerHabilitado` y la cabecera de modo es `body`. En cualquier otro caso, el cuerpo no contiene el token (`accessToken: null`).

**`construir` (120–123).**

```java
ResponseCookie.from(n, valor).httpOnly(httpOnly).secure(secure).path("/").sameSite("Strict").maxAge(Duration.ofSeconds(maxAge)).build().toString()
```

| Atributo | Valor | Efecto |
|---|---|---|
| `HttpOnly` | Solo la cookie de sesión | JavaScript no puede leerla, lo que mitiga el robo por XSS. |
| `Secure` | Según la propiedad (`true` por defecto) | Solo viaja por HTTPS. |
| `Path=/` | — | Vale para todo el sitio. Lo exige `__Host-`. |
| `Domain` | Ausente | Solo el host exacto. Lo exige `__Host-`. |
| `SameSite=Strict` | — | El navegador no la envía en navegaciones ni peticiones iniciadas desde **otro sitio**: es una mitigación fuerte del CSRF. El precio es que el frontend debe estar en el mismo sitio que la API (Javadoc de las líneas 21–24). |
| `Max-Age` | El TTL (28 800 s por defecto) o 0 | La vida en el navegador. |

## D. Justificación

D99: sesión opaca en una cookie HttpOnly en lugar de JWT en memoria o en `localStorage`. Ventajas:
- el frontend nunca manipula el token, lo que reduce la superficie ante XSS;
- la revocación es real, porque vive en la base;
- `__Host-` y `SameSite=Strict` añaden protección del navegador.

Limitaciones:
- exige el mismo sitio;
- con el modo local (HTTP) las garantías de `Secure` y `__Host-` no aplican; solo se admite en `localhost`.

Alternativa: `SameSite=Lax`, que permite enlaces entrantes con sesión, a costa de menos protección. Es una explicación general.

## E. Ejemplo (ilustrativo)

Propiedades por defecto (`secure=true`, `ttl=480`). Tras el login, `responder` produce:

```http
Set-Cookie: __Host-incidesec_sid=<token43>; Path=/; Max-Age=28800; Expires=<fecha>; Secure; HttpOnly; SameSite=Strict
Set-Cookie: XSRF-TOKEN=<csrf43>; Path=/; Max-Age=28800; Expires=<fecha>; Secure; SameSite=Strict
```

Con `cookie.secure=false` y `modo-local=false`, el arranque falla con el mensaje de la línea 70.

## F. Evidencia

`backend/src/test/java/com/incidesec/backend/seguridad/seguridad/SesionCookiesTest.java` (169 l.) tiene 14 casos:
- `valoresPorDefectoSonSeguros`
- `modoLocalUsaNombreSinPrefijoHost`
- `secureFalseSinModoLocalImpideElArranque`
- `modoLocalConOrigenesNoLocalesImpideElArranque`
- `sinSecureNoPuedeLlevarElPrefijoHost`
- `nombreInvalidoOTtlInvalidoImpidenElArranque`
- `conSecureElNombreDebeLlevarElPrefijoHost`
- `inactividadOTtlNoPositivosImpidenElArranque`
- `bearerSoloConElPerfilTest`
- `emiteCookieDeSesionHttpOnlyYXsrfLegibleConLosMismosAtributos`
- `modoLocalEmiteSinSecureYBorrarUsaMaxAgeCero`
- `leeLaCookieDeSesionPorNombreExacto`
- `elTokenSoloEntraAlCuerpoEnModoLaboratorio`
- `sinSesionEmitidaNoSePoneNingunaCookie`

Integración: `SesionCookieIT.loginNoLlevaTokenEnElCuerpoYEmiteLaCookieHttpOnlyYLaXsrf`, y `SesionHttpRealIT`, que examina las cabeceras reales en el cable.

Lo que **no** está probado: cómo trata un navegador real `SameSite` y `__Host-`.

## G. Defensa

**En un minuto.** `SesionCookies` entrega la sesión al navegador en una cookie que JavaScript no puede leer (`HttpOnly`), que solo viaja por HTTPS (`Secure`), que solo vale para nuestro host exacto (`__Host-`, sin `Domain`) y que el navegador no envía desde otros sitios (`SameSite=Strict`). Junto a ella envía una segunda cookie, legible, con el token CSRF derivado. Al arrancar comprueba que la configuración sea coherente, y si no lo es, la aplicación no arranca.

**Preguntas:**

1. *«¿Cómo se almacena el identificador de sesión?»*
   En el navegador, como el valor de la cookie `__Host-incidesec_sid`. En el servidor, **solo su SHA-256** en `sesiones.token_hash` (`EmisorSesion.java:51`). Nunca en claro.
2. *«¿Por qué dos cookies?»*
   La de sesión no es legible a propósito. La CSRF sí, porque el frontend debe copiarla en `X-XSRF-TOKEN`. Conocer la CSRF no permite deducir la de sesión (es un hash).
3. *«¿Qué pasa si alguien olvida `Secure` en producción?»*
   `validar` (líneas 68–71) impide arrancar si `secure=false` sin `modo-local=true`.
4. *«¿Por qué el frontend no recibe el token en el JSON?»*
   `responder` (línea 117) solo lo incluye en el modo laboratorio, que exige el perfil `test`.

**Errores que debe evitar:**
- Decir que `XSRF-TOKEN` es HttpOnly: no lo es.
- Decir que el `Max-Age` de la cookie define cuándo expira la sesión. La validez real la deciden `expira_at` y el techo en la base.

---

# Adenda de cobertura por método (revisión del 2026-11-19, segunda pasada)

Se contrastó cada sección anterior con un inventario automático de métodos (ver `../06_INDICE_METODOS_Y_COBERTURA.md`). Las secciones anteriores siguen siendo correctas. Aquí se añade solo lo que faltaba.

## SesionCookies: método `public String nombre()` (líneas 85–87)

| Apartado | Contenido |
|---|---|
| A. Firma | `public String nombre()`, de instancia, sin anotaciones |
| B. Propósito | Exponer el nombre **efectivo** de la cookie de sesión que calculó `validar` en el constructor: `__Host-incidesec_sid`, `incidesec_sid` o el configurado |
| C. Entradas | Ninguna |
| D. Ejecución | `return nombre;` |
| E. Dependencias | **Ningún uso localizado.** No lo llama ninguna clase de `backend/src/main` ni de `backend/src/test` (búsqueda de `cookies.nombre()` y de `.nombre()` sobre `SesionCookies`, 2026-11-19). `leer`, `emitir` y `borrar` usan el campo directamente. |
| F. Salida | El nombre; sin efectos |
| H. Observación | Es un accesor público sin uso: código muerto de bajo impacto. No se elimina (fase documental). |
| I. Pruebas | Ninguna lo invoca directamente. Las pruebas comprueban el nombre a través de las cabeceras `Set-Cookie`. |

## SecurityConfig: lambdas con lógica (incluidas en `filtros`)

Para que el índice las localice:
- **`noAutenticado` (línea 51) y `denegado` (línea 52).** Implementan las interfaces funcionales `AuthenticationEntryPoint.commence(req, res, ex)` y `AccessDeniedHandler.handle(req, res, ex)`. Ignoran `req` y `ex`, y escriben un JSON fijo. La excepción no se refleja en la respuesta, a propósito: no hay fuga de detalles. Explicadas en C.4, pasos 1 y 2.
- **Lambda de `/api/plataforma/**` (líneas 68–69).** Implementa `AuthorizationManager<RequestAuthorizationContext>`, con `auth` (`Supplier<Authentication>`) y `ctx`. Explicada en C.4, paso 8.
- **Lambdas de las líneas 75 y 76–77.** Delegan en `decision` (C.5).

## ProteccionCsrf y SesionCookieFilter

Todos sus métodos y constructores ya estaban explicados:
- `ProteccionCsrf()`, privado, en las líneas 27–28;
- `metodoSeguro`, `token`, `valido` y `origenPermitido`;
- el constructor de `SesionCookieFilter` (C.3), `shouldNotFilter` (C.4) y `doFilterInternal` (C.5).

Estado: EXPLICADO_COMPLETO.
