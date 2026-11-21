# 01_SEGURIDAD — Glosario profesional

Cada término tiene cuatro partes:
1. qué significa;
2. cómo funciona;
3. su papel en IncideSec;
4. dónde verlo en el código o la configuración real.

Las rutas son relativas a `backend/src/main/java/com/incidesec/backend/`, salvo que se indique otra raíz.

---

### **Autenticación**
1. Comprobar **quién** es el que hace la petición.
2. Se presenta una prueba (contraseña, código o cookie de sesión) y el sistema la verifica contra lo que tiene guardado.
3. En IncideSec hay dos momentos:
   - el login, con contraseña BCrypt y segundo factor opcional;
   - cada petición posterior, con la cookie de sesión verificada en la base.
4. `seguridad/servicio/AuthService.login` y `seguridad/seguridad/SesionAutenticador.autenticar`.

### **Autorización**
1. Decidir **qué puede hacer** una identidad ya autenticada.
2. Se comparan los permisos de la identidad con los que exige la operación.
3. Hay dos barreras: las reglas por ruta y `@PreAuthorize` por método. Una tercera es el filtrado de los datos por organización.
4. `seguridad/config/SecurityConfig.java:61–77` y, por ejemplo, `seguridad/web/AdminController.java:54`.

### **Bean**
1. Un objeto creado y gestionado por el contenedor de Spring.
2. Spring lo instancia al arrancar, resuelve sus dependencias y lo entrega a quien lo pida. Por defecto existe una única instancia (*singleton*).
3. Casi todas las clases del módulo son beans (`@Component`, `@Service`, `@Repository`). `SesionCookieFilter` **no lo es** a propósito.
4. Los métodos `@Bean` de `SecurityConfig.java` (`filtros`, `passwordEncoder`, `cors`).

### **Inyección de dependencias**
1. Una técnica en la que un objeto recibe sus colaboradores desde fuera en lugar de crearlos.
2. Spring lee los parámetros del constructor y pasa los beans del tipo pedido.
3. Todo el módulo usa la inyección por constructor con campos `final`, lo que da objetos inmutables y facilita las pruebas con mocks.
4. Por ejemplo, el constructor de `seguridad/seguridad/SesionAutenticador.java:42`.

### **Middleware / filtro HTTP**
1. Código que se ejecuta **entre** la llegada de la petición y el controlador, y que puede modificarla, rechazarla o dejarla pasar.
2. En Java servlet son objetos `Filter` encadenados; cada uno decide si llama a `chain.doFilter`.
3. `SesionCookieFilter` verifica el CSRF y autentica antes de que Spring autorice.
4. `seguridad/seguridad/SesionCookieFilter.java` (`extends OncePerRequestFilter`).

### **SecurityFilterChain**
1. Una cadena ordenada de filtros de Spring Security que se aplica a un conjunto de rutas.
2. El `FilterChainProxy` elige la primera cadena cuyo patrón coincide con la petición.
3. En IncideSec hay dos:
   - la del colector (`@Order(1)`, `/api/ingesta/**`, con claves API);
   - la general de `SecurityConfig`, que atiende el resto.
4. `SecurityConfig.filtros` e `integraciones/config/ColectorSecurityConfig.java:69–71`.

### **SecurityContextHolder**
1. El almacén donde Spring Security guarda la `Authentication` de la petición en curso.
2. Por defecto usa un `ThreadLocal`: cada hilo de petición ve la suya.
3. `SesionCookieFilter` instala allí la `SesionAuthentication`, y la leen `AuthorizationFilter`, `@PreAuthorize` y `@AuthenticationPrincipal`.
4. `SesionCookieFilter.java:69–71`.

### **Principal**
1. La representación de «quién» está autenticado.
2. Es el objeto que devuelve `Authentication.getPrincipal()`.
3. Es `UsuarioAutenticado`, con usuario, organización, sesión, correo y nombre.
4. `seguridad/seguridad/UsuarioAutenticado.java`.

### **Endpoint**
1. Una combinación de método HTTP y ruta que el servidor atiende, por ejemplo `POST /api/auth/login`.
2. Un método de controlador anotado con `@GetMapping`, `@PostMapping` y similares.
3. Seguridad expone 28: 4 en `AuthController`, 9 en `MfaController`, 13 en `AdminController` y 2 en `SeguridadController`.
4. `seguridad/web/*Controller.java`.

### **DTO (Data Transfer Object)**
1. Un objeto que solo transporta datos entre capas o hacia el cliente.
2. En IncideSec son *records* con anotaciones de validación.
3. Separa la API de las entidades JPA, que nunca salen por la API. Además, sus `toString` ocultan las contraseñas y los tokens.
4. `seguridad/web/dto/Dtos.java` (28 records; `LoginRequest` en las líneas 23–39).

### **Repository (repositorio)**
1. Un componente que encapsula el acceso a los datos.
2. Con Spring Data JPA basta declarar una interfaz: Spring genera la implementación y las consultas por el nombre del método, o usa `@Query`.
3. Hay 8 interfaces JPA y 2 clases JDBC (`FactorMfaRepositorio`, `JdbcDesafioRepositorio`).
4. Por ejemplo, `seguridad/repositorio/SesionRepository.java`.

### **JPA / Hibernate**
1. JPA es la especificación Java para mapear objetos a tablas; Hibernate, su implementación.
2. Una clase `@Entity` corresponde a una tabla y sus campos a columnas.
3. `ddl-auto=validate`: Hibernate **no** crea tablas, solo comprueba al arrancar que las entidades coinciden con el esquema.
4. `seguridad/entidad/Sesion.java` (`@Table(name = "sesiones")`).

### **JDBC**
1. La API básica de Java para ejecutar SQL.
2. `JdbcTemplate` de Spring ejecuta sentencias con parámetros y convierte las filas.
3. Se usa en el MFA y en la consulta de auditoría, para tener sentencias condicionales atómicas y tablas sin entidad JPA.
4. `seguridad/mfa/JdbcDesafioRepositorio.java` y `seguridad/servicio/AuditoriaConsultaService.java`.

### **Transacción**
1. Un grupo de operaciones en la base que se confirman todas o ninguna.
2. `@Transactional` (o `TransactionTemplate`) abre la transacción, y una excepción no controlada provoca el *rollback*. `REQUIRES_NEW` abre una transacción independiente.
3. `EmisorSesion.emitir` usa una transacción corta que bloquea la fila del usuario. `AuditoriaService.registrar` usa `REQUIRES_NEW` para que el evento de autenticación no se pierda si el llamador revierte.
4. `seguridad/servicio/EmisorSesion.java:41` y `seguridad/servicio/AuditoriaService.java:22–26`.

### **Bloqueo pesimista (`SELECT … FOR UPDATE`)**
1. Bloquear una fila para que otras transacciones esperen antes de modificarla.
2. `@Lock(LockModeType.PESSIMISTIC_WRITE)` en una consulta JPA genera `FOR UPDATE`.
3. Serializa el login y el cambio de contraseña de un mismo usuario (D101), y los cambios de administradores de una organización.
4. `seguridad/repositorio/UsuarioRepository.java:62–64` (`bloquear`).

### **Hash**
1. Una función que convierte datos en un resumen de longitud fija; no se puede invertir en la práctica.
2. SHA-256 produce 256 bits. El mismo dato da siempre el mismo hash.
3. En la base se guarda el SHA-256 del token de sesión, nunca el token. Las contraseñas usan BCrypt, otro tipo de hash, lento y salado.
4. `seguridad/servicio/TokenService.hash`.

### **BCrypt**
1. Un algoritmo de hash de contraseñas, lento a propósito, con sal aleatoria y costo configurable.
2. Cada punto de costo duplica el tiempo de cálculo. La sal hace que dos contraseñas iguales den hashes distintos.
3. Usa costo 12, o 4 solo en el perfil `test`, protegido por guardas. Solo procesa 72 bytes, por eso `PoliticaPassword` rechaza contraseñas más largas.
4. `SecurityConfig.passwordEncoder` (líneas 90–97).

### **HMAC**
1. Un código de autenticación de mensajes: un hash calculado con una clave secreta.
2. Sin la clave no se puede calcular ni verificar.
3. Los códigos de correo y de recuperación del MFA se guardan como HMAC-SHA256. Un volcado de la tabla no permite probarlos sin la clave.
4. `seguridad/mfa/MfaCripto.java` (`hashCodigoCorreo`, `hashRecuperacion`).

### **Sesión opaca**
1. Una sesión representada por un identificador aleatorio sin significado propio. Todo el estado está en el servidor.
2. El cliente presenta el identificador y el servidor busca el estado.
3. Es la base de la autenticación de IncideSec (D99), con 32 bytes aleatorios y el SHA-256 en `sesiones.token_hash`.
4. `TokenService` y `EmisorSesion`.

### **JWT (JSON Web Token)**
1. Un token firmado que **contiene** datos (*claims*) legibles por cualquiera y verificables con la firma.
2. Se valida sin consultar la base.
3. IncideSec lo **usó** y lo **eliminó** (D5, superada por D99, commit `71b3363`). Hoy un valor con puntos se rechaza por su forma.
4. `TokenService.formaValida` y `SesionAutenticador.java:53–54`.

### **Cookie HttpOnly**
1. Una cookie con el atributo `HttpOnly`: el navegador la envía, pero JavaScript no puede leerla.
2. Mitiga el robo del identificador por XSS, pero no impide que el navegador la **envíe** en peticiones provocadas por otro sitio.
3. Así es la cookie de sesión `__Host-incidesec_sid`.
4. `seguridad/seguridad/SesionCookies.java:100` y `:120–123`.

### **Prefijo `__Host-`**
1. Un prefijo especial de nombre de cookie que el navegador solo acepta si la cookie es `Secure`, tiene `Path=/` y no tiene `Domain`.
2. Impide que un subdominio la fije o la sobrescriba.
3. Es el nombre por defecto con `secure=true`, y `SesionCookies.validar` lo exige.
4. `SesionCookies.NOMBRE_SEGURO`.

### **SameSite**
1. Un atributo de cookie que limita su envío en peticiones iniciadas desde otro sitio: `Strict`, `Lax` o `None`.
2. Con `Strict`, el navegador no envía la cookie si la navegación o la petición la origina otro sitio.
3. Las dos cookies de IncideSec son `Strict`, lo que exige que el frontend y la API estén en el mismo sitio.
4. `SesionCookies.construir` (`.sameSite("Strict")`).

### **CSRF (Cross-Site Request Forgery)**
1. Un ataque en el que una página ajena hace que el navegador de la víctima envíe una petición con las cookies de la víctima.
2. Funciona porque el navegador adjunta las cookies automáticamente.
3. IncideSec lo mitiga con `SameSite=Strict`, la verificación de `Origin` o `Referer` y el token `X-XSRF-TOKEN` ligado a la sesión (D100).
4. `seguridad/seguridad/ProteccionCsrf.java` y `SesionCookieFilter.java:56–64`.

### **Origin / Referer**
1. Cabeceras que el navegador añade indicando desde qué origen o página sale la petición.
2. El JavaScript de una página no puede falsificarlas.
3. Para los métodos no seguros con cookie, o en el login y el MFA, se exige que `Origin` (o, si falta, el origen del `Referer`) esté en la lista blanca.
4. `ProteccionCsrf.origenPermitido`.

### **CORS (Cross-Origin Resource Sharing)**
1. Un mecanismo del navegador que decide si una página de un origen puede **leer** las respuestas de otro origen.
2. El servidor responde con cabeceras `Access-Control-Allow-*`. Para algunas peticiones, el navegador envía antes un *preflight* `OPTIONS`.
3. Hay una lista blanca exacta, con credenciales solo para esos orígenes. Una configuración peligrosa impide arrancar. Ojo: CORS **no** sustituye al CSRF, porque protege la lectura y no el envío.
4. `SecurityConfig.cors` y `validarOrigenes`.

### **RBAC (Role-Based Access Control)**
1. Un control de acceso basado en roles: los permisos se asignan a roles y los roles a usuarios.
2. Los permisos efectivos de un usuario son la unión de los permisos de sus roles vigentes.
3. Hay 37 permisos globales, roles por organización, el rol ADMIN inmutable y un techo de privilegios al delegar.
4. `seguridad/Permisos.java`, `UsuarioRepository.permisosDe` y `seguridad/servicio/RolAdminService.java`.

### **Autoridad (`GrantedAuthority`)**
1. La unidad de permiso que entiende Spring Security.
2. `hasAuthority('X')` comprueba si la `Authentication` contiene `X`.
3. Las autoridades son `PERM_<código>` o una autoridad restringida (`CAMBIO_PASSWORD_PENDIENTE`, `MFA_INSCRIPCION_PENDIENTE`). En el plano de plataforma, `PLATAFORMA_SUPERADMIN`.
4. `SesionAutenticador.java:70–74`.

### **`@PreAuthorize`**
1. Una anotación de Spring Security que evalúa una expresión **antes** de ejecutar el método.
2. Requiere `@EnableMethodSecurity`. Si la expresión es falsa, lanza `AccessDeniedException`.
3. Cada endpoint protegido declara su permiso.
4. `seguridad/web/AdminController.java` y `SecurityConfig.java:40`.

### **MFA (autenticación multifactor)**
1. Exigir dos pruebas de tipo distinto, por ejemplo algo que se sabe (la contraseña) y algo que se tiene (el teléfono).
2. Tras la contraseña correcta, se pide un segundo código antes de emitir la sesión.
3. Es opcional y está apagado por defecto. Hay dos métodos: TOTP y OTP por correo. Si la política lo exige, la sesión queda restringida hasta inscribir un factor.
4. `seguridad/mfa/MfaService.java` y `application.properties:51–52`.

### **TOTP (Time-based One-Time Password, RFC 6238)**
1. Un código de un solo uso que se deriva de un secreto compartido y de la hora.
2. Código = HMAC-SHA1(secreto, ⌊tiempo / 30 s⌋), truncado a 6 dígitos. El servidor acepta el paso actual y ±1.
3. El secreto de 20 bytes se guarda cifrado con AES-256-GCM. Hay anti-reuso: solo se acepta un paso mayor que el último usado.
4. `seguridad/mfa/Totp.java`.

### **OTP por correo**
1. Un código de un solo uso enviado por correo electrónico.
2. Se genera, se envía por SMTP y se guarda solo como HMAC, con caducidad, intentos y reenvíos limitados.
3. D103 lo considera el factor más débil: depende de la seguridad del buzón.
4. `seguridad/mfa/SmtpMfaMailer.java` y `MfaService.iniciarLogin`.

### **Rate limiting (limitación de intentos)**
1. Restringir cuántas operaciones puede hacer un actor en un intervalo.
2. Se usa una ventana fija con un contador por clave. Al superar el máximo se responde 429 con `Retry-After`.
3. Tres cupos por login, más otros límites en MFA y contraseña. Solo en memoria de una instancia.
4. `seguridad/servicio/LimitadorLogin.java`.

### **Auditoría append-only**
1. Un registro de eventos que solo admite inserciones.
2. Un trigger de PostgreSQL rechaza `UPDATE` y `DELETE`. La entidad marca todo como `updatable=false`.
3. Garantiza la trazabilidad: quién hizo qué y cuándo.
4. `seguridad/entidad/EventoAuditoria.java:16` y `seguridad/servicio/AuditoriaService.java`.

### **FK compuesta (organización, id)**
1. Una clave foránea formada por dos columnas.
2. Obliga a que el registro referenciado pertenezca a la **misma** organización.
3. Es la defensa en la base contra el cruce de datos entre organizaciones.
4. `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql:3777` (`sesiones_organizacion_id_usuario_id_fkey`).

### **Compare-and-set**
1. Actualizar un valor solo si sigue siendo el esperado.
2. `UPDATE … WHERE token_hash = :anterior`. Si otra transacción ya lo cambió, se actualizan 0 filas.
3. Hace que la rotación de sesión sea segura ante peticiones concurrentes.
4. `seguridad/repositorio/SesionRepository.java:21–24`.

### **Perfil de Spring (`test`, `staging`)**
1. Un conjunto nombrado de configuración que se activa al arrancar.
2. Carga `application-<perfil>.properties` y activa los beans `@Profile`.
3. `test` relaja BCrypt y los límites y habilita el modo Bearer, protegido por guardas. `staging` es la demo privada detrás de Caddy.
4. `backend/src/main/resources/application-test.properties` y `application-staging.properties`.
