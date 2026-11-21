# 01_SEGURIDAD — Flujos completos

Los flujos se reconstruyeron leyendo el código (HEAD `2fd509b`, 2026-11-19; flujos 9 a 13 profundizados y 19 a 23 añadidos el 2026-11-20, lote 5). Este es el **único** mapa integral de flujos del módulo. Cada flujo tiene tres niveles:
- **Nivel 1 (funcional):** qué hace y qué ve la persona.
- **Nivel 2 (técnico):** clases, métodos, DTO, validaciones, excepciones y retornos.
- **Nivel 3 (infraestructura):** HTTP, cookies, cabeceras, SQL y transacciones.

Las rutas de clase son relativas a `backend/src/main/java/com/incidesec/backend/`.

> **Estado de verificación.** Que un flujo esté «probado» significa que existen pruebas automatizadas que lo cubren. Ninguna se ejecutó en esta fase; el último registro de resultados es `docs/estado/ESTADO_ACTUAL.md` §0.S20. **Ningún flujo se declara validado en navegador o infraestructura real**, salvo que se cite esa evidencia.

| # | Flujo | Profundidad de la documentación | Pruebas existentes |
|---|---|---|---|
| 1 | Inicio de sesión sin MFA | Profunda | `AuthServiceTest`, `AuthIT`, `SesionCookieIT`, `SesionHttpRealIT`, `FuerzaBrutaIT` |
| 2 | Inicio de sesión con MFA (TOTP u OTP por correo) | Profunda (también por método en `ARCHIVOS/15`) | `MfaFuncionalIT`, `MailpitRealIT` |
| 3 | Validación de sesión en cada petición | Profunda (y en `ARCHIVOS/02`) | `SesionAutenticadorTest`, `SesionCookieFilterTest`, `SesionCookieIT` |
| 4 | Comprobación de permisos | Profunda | `RbacModulosNuevosIT`, `AdminIT` |
| 5 | Perfil `/me` | Profunda | `SesionCookieIT.meFuncionaConSoloLaCookie` |
| 6 | Cierre de sesión | Profunda | `SesionCookieIT.logoutRevocaEnBdBorraLasCookiesYLaCookieAnteriorYaNoSirve` |
| 7 | Expiración y revocación | Profunda | `SesionServiceTest`, `InactividadRealIT`, `SesionesIT` |
| 8 | Cambio de contraseña (no hay recuperación por autoservicio) | Profunda | `CambioPasswordIT`, `SesionCookieIT.elCambioDeContrasenaRotaElIdentificadorYElValorAnteriorDejaDeServir`, `SesionConcurrenciaIT` |
| 9 | Inscripción TOTP | Profunda | `MfaFuncionalIT` |
| 10 | Inscripción por correo y reenvío | Profunda | `MfaFuncionalIT`, `MailpitRealIT`, `MfaSmtpCaidoIT` |
| 11 | Administración: usuarios, roles, permisos, exigir cambio y restablecer MFA | Profunda | `AdminIT`, `RolesAuditoriaIT`, `PoliticaPrivilegiosIT`, `ExigirCambioPasswordIT` |
| 12 | Limpieza programada de sesiones | Profunda | `SesionServiceTest`, `SesionesIT.laLimpiezaEliminaSoloSesionesMuertasHaceMasDeLaRetencion` |
| 13 | Bootstrap del primer administrador | Profunda | `BootstrapRunnerTest`, `AuditoriaBootstrapIT` |
| 15 | Consulta y actualización de la política de autenticación (lote 4) | Profunda | `SeguridadPoliticaIT` |
| 16 | Reautenticación para operaciones sensibles (transversal, 14 llamadores) | Profunda | `SeguridadPoliticaIT` y las IT de cada módulo llamador (**POR VERIFICAR** cuál cubre el 403 y el 429) |
| 17 | Vencimiento de la contraseña evaluado en cada petición | Profunda | `PoliticaVencimientoTest` |
| 18 | Conexiones de Seguridad con otros módulos | Tabla de conexiones | — |
| 19 | Auditoría: registro y consulta | Profunda | `AuditoriaServiceTest`, `AuditoriaBootstrapIT`, `RolesAuditoriaIT` |
| 20 | Manejo de errores (transversal) | Profunda | `FugasDeSecretosTest`, `AdminIT.identificadorNoUuidEnLaRutaDa400` |
| 21 | Inicialización y guardias de arranque | Profunda | `BootstrapRunnerTest`, `PerfilTestGuardTest` y las pruebas de las guardias MFA |
| 22 | Dependencias con Organizaciones y Plataforma | Tabla de conexiones | — |
| 23 | Frontend y PostgreSQL (mapa de cierre) | Tabla | — |

---

## 1. Inicio de sesión sin segundo factor

### Nivel 1 — Funcional

1. La persona abre la página de login de React (`frontend/src/features/auth/pages/LoginPage.tsx`).
2. Escribe el **dominio** de su organización, el correo y la contraseña. Los tres son obligatorios en `loginSchema.ts`, aunque el backend también admite `organizacionId`.
3. Pulsa «entrar».
4. Si todo es correcto, la aplicación la lleva a la ruta de destino (`navigate(destino)`).
5. Si falla, ve un mensaje genérico de credenciales inválidas, o «demasiados intentos» con un tiempo de espera.

### Nivel 2 — Técnico

1. **Llamada del frontend.** `authApi.login(datos)` → `peticion('/api/auth/login', { metodo:'POST', cuerpo, publica:true })` (`frontend/src/features/auth/api/authApi.ts:6`).
2. **Filtro.** `SesionCookieFilter.doFilterInternal` (`seguridad/seguridad/SesionCookieFilter.java:46`):
   - `publica = true`, porque es POST a `/api/auth/login`;
   - el método no es seguro y la ruta empieza por `/api/`, así que se exige `ProteccionCsrf.origenPermitido(...)`;
   - si el origen no es válido: 403 `ORIGEN_NO_PERMITIDO`;
   - **no** se exige el token CSRF (no hay sesión previa a la que ligarlo);
   - no se intenta autenticar, porque `!publica` es falso: una cookie vieja no estorba.
3. **Autorización por ruta.** `SecurityConfig.java:62`: `permitAll()`.
4. **Controlador.** `AuthController.login(@Valid LoginRequest, HttpServletRequest, HttpServletResponse, @RequestHeader X-Incidesec-Token-Mode)` (`seguridad/web/AuthController.java:54`).
   - **Validación** (`web/dto/Dtos.java:23–39`):
     - `@NotBlank` y `@Size` sobre `correo` (320) y `password` (128);
     - `@Pattern(SIN_NUL)`, que rechaza U+0000;
     - `@AssertTrue isIdentificadorUnico`, que exige dominio **xor** `organizacionId`.
   - Si falla, `GlobalExceptionHandler.handleMethodArgumentNotValid` responde 400 `VALIDACION_FALLIDA`, solo con los nombres de campo.
5. **Servicio.** `AuthService.login(req, ip)` (`servicio/AuthService.java:62`). No tiene `@Transactional`, a propósito (línea 61).
   1. Normaliza el correo con `trim().toLowerCase(Locale.ROOT)`.
   2. Resuelve la organización:
      - por dominio, con `OrganizacionRepository.buscarPorDominio(dominio en minúsculas)`;
      - o por id, con `findByIdAndDeletedAtIsNull`.
   3. Construye tres claves hash (líneas 71–75):
      - `i:` = SHA-256(ip | orgClave);
      - `ci:` = SHA-256(orgClave | correo | ip);
      - `c:` = SHA-256(orgClave | correo).

      `orgClave` es `org:<uuid>` si la organización existe. Si no, es `x:<valor recibido>`.
   4. `LimitadorLogin.reservarTodos([i:100, ci:5, c:30])`. Si la espera es mayor que 0, lanza `ApiException(429, "DEMASIADOS_INTENTOS", …, espera)`.
   5. Busca el usuario: `UsuarioRepository.buscarPorCorreo(orgId, correo)`. Si no hay organización, queda en `null`.
   6. `encoder.matches(password, usuario?.hash ?: hashFicticio)`. Si el hash está mal formado (`IllegalArgumentException`), `claveOk = false`.
   7. Asigna un motivo, en este orden: `ORG_NO_DISPONIBLE` → `USUARIO_INEXISTENTE` → `CLAVE_INCORRECTA` → `USUARIO_INACTIVO`.

      Si hay motivo:
      - `auditarFallo(org, usuario, motivo)`;
      - lanza `ApiException.credencialesInvalidas()` → 401 `CREDENCIALES_INVALIDAS`.
   8. Si todo es correcto:
      - `reiniciar(ci:)` y `reiniciar(c:)`;
      - `liberar(i:)`, que devuelve un cupo de la IP.
   9. `mfa.iniciarLogin(org, usuario)`:
      - si devuelve un desafío, se pasa al flujo 2;
      - si no, `EmisorSesion.emitir(org, usuario)`.
6. **Emisión.** `EmisorSesion.emitir` (`servicio/EmisorSesion.java:41`, `@Transactional`):
   1. `UsuarioRepository.bloquear(id, org)` (`@Lock PESSIMISTIC_WRITE`), filtrado con `estaVigente`. Si no se cumple, lanza `credencialesInvalidas()`.
   2. Si el `passwordHash` actual difiere del validado, lanza `credencialesInvalidas()`: alguien cambió la contraseña entre la verificación y la emisión.
   3. `sesionId = UUID.randomUUID()` y `token = TokenService.generar()`.
   4. `sesiones.save(new Sesion(id, org, usuario, TokenService.hash(token), ahora, sesionService.expiracionInicial(ahora, techoAbsoluto(ahora))))`.
   5. `auditoria.registrar(org, usuario, "LOGIN_EXITOSO", "sesion", sesionId, null)`, en una transacción `REQUIRES_NEW`.
   6. Devuelve `ResultadoLogin(LoginResponse.completo(null, ttl), token, ttl)`. `ttl` = 28 800 s (480 min).
7. **Cookies.** `SesionCookies.responder(res, resultado, modo)` (`seguridad/seguridad/SesionCookies.java:114`):
   - con `token != null`, `emitir(res, token, maxAge)` añade dos `Set-Cookie`;
   - devuelve el `LoginResponse` **sin** token, salvo en modo laboratorio.
8. **Frontend.** Llama a `GET /api/auth/me` para obtener el perfil (flujo 5). La llamada concreta en `AuthProvider.tsx` queda PENDIENTE DE VERIFICAR línea a línea.

### Nivel 3 — Infraestructura

- **Petición:**

  ```http
  POST /api/auth/login HTTP/1.1
  Origin: https://app.mayecy.com
  Content-Type: application/json

  {"dominio":"…","correo":"…","password":"…"}
  ```

  En desarrollo, Vite reenvía `/api` a `localhost:8080`. En la demo, Caddy publica la API en `127.0.0.1:8088`, detrás de Cloudflare.
- **Respuesta 200:**

  ```http
  Set-Cookie: __Host-incidesec_sid=<43 caracteres>; Path=/; Max-Age=28800; Expires=…; Secure; HttpOnly; SameSite=Strict
  Set-Cookie: XSRF-TOKEN=<43 caracteres>; Path=/; Max-Age=28800; Expires=…; Secure; SameSite=Strict
  ```

  El orden exacto de los atributos lo decide `ResponseCookie.toString()`; PENDIENTE DE VERIFICAR contra una captura real. El cuerpo es:

  ```json
  {"accessToken":null,"tokenType":null,"expiresIn":28800,"mfaRequerido":false,"desafioId":null,"metodoMfa":null,"correoLocal":false}
  ```

- **SQL:**
  1. `SELECT` de la organización;
  2. `SELECT` del usuario por correo (`lower(u.correo) = :correo`);
  3. con MFA disponible, las lecturas de `MfaService.iniciarLogin` (política y factores);
  4. en `EmisorSesion`: `SELECT … FOR UPDATE` sobre `usuarios`, `INSERT INTO sesiones` y `COMMIT`;
  5. en otra conexión o transacción: `INSERT INTO eventos_auditoria` (`LOGIN_EXITOSO`).
- **Memoria:** tres entradas del `ConcurrentHashMap` del limitador.

```mermaid
sequenceDiagram
    autonumber
    actor U as Persona
    participant R as React (authApi.login)
    participant F as SesionCookieFilter
    participant C as AuthController
    participant S as AuthService
    participant L as LimitadorLogin
    participant M as MfaService
    participant E as EmisorSesion
    participant K as SesionCookies
    participant DB as PostgreSQL
    U->>R: dominio, correo, contrasena
    R->>F: POST /api/auth/login (Origin)
    F->>F: publica: solo Origin, sin CSRF, sin autenticar
    F->>C: chain.doFilter
    C->>C: @Valid LoginRequest
    C->>S: login(req, remoteAddr)
    S->>DB: SELECT organizacion (dominio o id)
    S->>L: reservarTodos(i:, ci:, c:)
    alt cupo agotado
        S-->>R: 429 DEMASIADOS_INTENTOS + Retry-After
    end
    S->>DB: SELECT usuario por correo
    S->>S: BCrypt matches (real o hashFicticio)
    alt motivo de fallo
        S->>DB: INSERT eventos_auditoria LOGIN_FALLIDO (acotado)
        S-->>R: 401 CREDENCIALES_INVALIDAS
    end
    S->>L: reiniciar(ci:, c:) y liberar(i:)
    S->>M: iniciarLogin(org, usuario)
    M-->>S: Optional.empty (sin factor usable)
    S->>E: emitir(org, usuario)
    E->>DB: SELECT usuario FOR UPDATE, INSERT sesiones
    E->>DB: INSERT eventos_auditoria LOGIN_EXITOSO (REQUIRES_NEW)
    E-->>S: ResultadoLogin(token)
    S-->>C: ResultadoLogin
    C->>K: responder(res, r, modo)
    K-->>R: 200 + Set-Cookie sesion (HttpOnly) + Set-Cookie XSRF-TOKEN
```

**Auditoría acotada** (`AuthService.auditarFallo`, líneas 125–137):
- sin organización resoluble, solo un `log.warn` con una correlación aleatoria, porque `organizacion_id` es `NOT NULL`;
- con organización, se escriben hasta 100 filas `LOGIN_FALLIDO` por ventana;
- después, una sola fila `LOGIN_FALLIDO_LIMITADO`.

---

## 2. Inicio de sesión con segundo factor

### Nivel 1

1. Tras la contraseña, la interfaz muestra `MfaStep.tsx`. Pide un código de 6 dígitos (TOTP o correo) o uno de recuperación con formato `XXXXX-XXXXX`, este último solo con TOTP.
2. Con el método por correo existe el botón «reenviar». Si el SMTP es la captura local de laboratorio (Mailpit), muestra el aviso `auth.mfaLocalCapture`: el correo no sale de la máquina.
3. Si el código es correcto, entra igual que en el flujo 1.

### Nivel 2

1. En `AuthService.login`, `MfaService.iniciarLogin(org, u)` (`mfa/MfaService.java:145`):
   1. lee la política efectiva;
   2. si algún método está disponible, busca un factor **ACTIVO** usable, con TOTP primero;
   3. si no hay factor usable, pero existe uno ACTIVO de un método que el despliegue o la política no permiten: audita `MFA_FACTOR_NO_DISPONIBLE` y lanza 503 `MFA_FACTOR_NO_DISPONIBLE` (falla cerrado; la cuenta **no** entra solo con la contraseña);
   4. limita a 5 desafíos por ventana y usuario (`mfaini:`);
   5. invalida los desafíos previos y crea el desafío `MFA_LOGIN`:
      - con correo, el código es de 6 dígitos de `SecureRandom` y se guarda `HMAC(desafioId, código)`;
      - con TOTP se guarda un relleno aleatorio, porque la columna es `NOT NULL`;
   6. con correo, `enviarOInvalidar`: si el SMTP falla, invalida el desafío y responde 503 `MFA_ENVIO_FALLIDO`;
   7. audita `MFA_DESAFIO_CREADO` y devuelve `LoginResponse.requiereMfa(id, tipo, correoLocal)`.

   El `ResultadoLogin.sinSesion(...)` **no** lleva token: `SesionCookies.responder` no emite ninguna cookie (línea 115).
2. `POST /api/auth/mfa/verificar` → `MfaController.verificar` (`web/MfaController.java:64`) → `MfaService.verificar(desafioId, código, ip)` (`:178`):
   1. 409 si ningún método está disponible;
   2. limitador por IP (`mfa:<ip>`, 100) → 429;
   3. busca el desafío y calcula **siempre** el HMAC, para no distinguir por tiempo «no existe» de «incorrecto»;
   4. si no existe o no es `MFA_LOGIN`, 401 `MFA_INVALIDO`;
   5. limitador por usuario (`mfa:u:`, 10);
   6. `registrarIntento` es atómico; un valor menor que 0 significa desafío no activo → 401;
   7. el factor debe seguir ACTIVO y usable; la organización y el usuario, vigentes;
   8. si la contraseña cambió **después** de crear el desafío, se invalida → 401;
   9. comprobación del código:
      - correo: `MessageDigest.isEqual(HMAC calculado, guardado)`;
      - TOTP: `Totp.verificar` con ventana ±1 y un paso estrictamente mayor que el último usado, o un código de recuperación de un solo uso;
   10. si falla y se alcanzó `maxIntentos` (5), invalida el desafío → 401;
   11. `consumir` es atómico; si otra petición ya lo consumió → 401;
   12. libera el limitador, audita `MFA_VERIFICADO` (y `MFA_RECUPERACION_USADA` si corresponde) y llama a `EmisorSesion.emitir(org, u)`.

   Todos los fallos de verificación devuelven el mismo **401 `MFA_INVALIDO`** («Código inválido o vencido»), mediante `falloDesafio`, que además audita de forma acotada.
3. `SesionCookies.responder` emite las cookies.

### Nivel 3

- **Rutas públicas.** `/api/auth/mfa/verificar` y `/reenviar` son públicas (`SecurityConfig.java:62`). Exigen `Origin` y no CSRF (`SesionCookieFilter.java:53–54`).
- **Tablas:**
  - `desafios_verificacion` (JDBC; `UPDATE` condicionales para intento, consumo e invalidación);
  - `factores_mfa` (lectura y `registrarUsoTotp`);
  - `codigos_recuperacion_mfa` (consumo);
  - `eventos_auditoria`.
- **Correo.** `SmtpMfaMailer.enviar` → `JavaMailSender` → servidor SMTP (`spring.mail.*`). Con la configuración versionada, STARTTLS es obligatorio fuera de loopback (`GuardiaSmtpRelajado`). Que `send()` termine sin error solo significa que el servidor SMTP aceptó el mensaje (Javadoc de `SmtpMfaMailer.java:21`).

```mermaid
sequenceDiagram
    autonumber
    participant R as React (MfaStep)
    participant MC as MfaController
    participant MS as MfaService
    participant DR as JdbcDesafioRepositorio
    participant FR as FactorMfaRepositorio
    participant E as EmisorSesion
    participant K as SesionCookies
    Note over R: login devolvio mfaRequerido=true, desafioId
    R->>MC: POST /api/auth/mfa/verificar {desafioId, codigo} (Origin)
    MC->>MS: verificar(desafioId, codigo, ip)
    MS->>MS: limitador mfa:ip, HMAC siempre
    MS->>DR: buscar(desafioId)
    MS->>DR: registrarIntento (UPDATE condicional)
    MS->>FR: buscar factor ACTIVO
    alt TOTP
        MS->>FR: registrarUsoTotp(paso) atomico
    else correo
        MS->>MS: isEqual(HMAC, codigoHash)
    end
    MS->>DR: consumir (una sola vez)
    MS->>E: emitir(org, u)
    E-->>MS: ResultadoLogin(token)
    MS-->>MC: ResultadoLogin
    MC->>K: responder
    K-->>R: 200 + cookies
```

**Verificación pendiente.** El MFA con una app autenticadora en un teléfono real y el OTP entregado a un buzón externo no constan como validados (`../../03_ESTADO_Y_DECISIONES_VIGENTES.md`). La configuración versionada tiene los dos métodos apagados (`application.properties:51–52`), y la decisión D108 registra que el MFA obligatorio no está activado.

---

## 3. Validación de la sesión en cada petición

### Nivel 1

La persona usa la aplicación sin volver a escribir la contraseña. Si deja de usarla unos 30 minutos, o pasan 8 horas desde el login, la siguiente acción le devuelve a la pantalla de login.

### Nivel 2

1. `SesionCookieFilter` lee la cookie (`SesionCookies.leer`).
2. En métodos no seguros, valida `Origin` y `X-XSRF-TOKEN`.
3. Comprueba la forma del token (`TokenService.formaValida`).
4. Llama a `SesionAutenticador.autenticar(token)` (`seguridad/seguridad/SesionAutenticador.java:52–77`), que:
   1. calcula el hash y busca la fila;
   2. comprueba que esté activa y bajo el techo absoluto;
   3. comprueba que el usuario y la organización sigan vigentes;
   4. renueva la expiración si hace falta;
   5. calcula las autoridades;
   6. devuelve `SesionAuthentication(UsuarioAutenticado(…), autoridades)`.
5. El filtro instala el `SecurityContext` y continúa.

Detalle línea a línea en `ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md` y `ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md`.

### Nivel 3

- Cabeceras de entrada:
  - `Cookie: __Host-incidesec_sid=…; XSRF-TOKEN=…`;
  - en las peticiones no seguras, además `Origin` y `X-XSRF-TOKEN`.
- Entre 4 y 8 `SELECT` por petición:
  - sesión, usuario y organización;
  - política y configuración, si hay rotación;
  - factores, si hay MFA disponible;
  - permisos.
- Si queda menos de la mitad de la ventana, además un `UPDATE` de `expira_at`.
- `SesionAutenticador` no es transaccional, así que las lecturas no comparten una transacción común (ver `ARCHIVOS/02`).

```mermaid
sequenceDiagram
    autonumber
    participant N as Navegador
    participant F as SesionCookieFilter
    participant A as SesionAutenticador
    participant DB as PostgreSQL
    N->>F: GET /api/incidentes (Cookie)
    F->>A: autenticar(token)
    A->>DB: SELECT sesiones WHERE token_hash = sha256
    alt no existe / revocada / vencida / sobre techo
        A-->>F: vacio
        F-->>N: (sigue anonima) 401 NO_AUTENTICADO
    end
    A->>DB: SELECT usuarios, organizaciones
    A->>DB: UPDATE sesiones SET expira_at (si  50% ventana)
    A->>DB: SELECT permisos efectivos
    A-->>F: SesionAuthentication
    F->>N: continua hacia el controlador
```

---

## 4. Comprobación de permisos (RBAC)

### Nivel 1

Una persona sin el permiso adecuado no ve la opción en el menú; React oculta según `PerfilResponse.permisos`. Si aun así llama a la API, por ejemplo con una herramienta, recibe 403.

### Nivel 2

**Primera barrera, por ruta** (`SecurityConfig.java:61–77`). Las reglas se evalúan en orden y gana la primera coincidencia:

| Regla | Rutas | Requisito |
|---|---|---|
| 1 | `POST /api/auth/login`, `/mfa/verificar`, `/mfa/reenviar` | `permitAll` |
| 2 | `OPTIONS /**` | `permitAll` (preflight de CORS) |
| 3 | `POST` de plataforma e invitaciones públicas | `permitAll` |
| 4 | `/api/plataforma/**` | Autoridad `PLATAFORMA_SUPERADMIN`, o acceso libre si la plataforma no existe; entonces la ruta responde 404 |
| 5 | `/api/auth/me`, `/logout`, `/password` | `authenticated()` |
| 6 | `/api/auth/mfa/totp/**`, `/correo/**`, `/factores` | `decision(auth, CAMBIO_PASSWORD_PENDIENTE)`: autenticado con `SesionAuthentication` y **sin** esa autoridad |
| 7 | `anyRequest` | `decision(auth, CAMBIO_PASSWORD_PENDIENTE, MFA_INSCRIPCION_PENDIENTE)` |

Si la regla 5 falla con una petición anónima, el punto de entrada responde 401 `NO_AUTENTICADO`. Si la 6 o la 7 fallan, el `AccessDeniedHandler` responde 403 `ACCESO_DENEGADO`.

**Segunda barrera, por método.** `@PreAuthorize("hasAuthority('PERM_X')")` en cada controlador. Por ejemplo, `AdminController.java:54` exige `PERM_USUARIOS_LEER`. Esto funciona porque `@EnableMethodSecurity` está en `SecurityConfig.java:40`. Si falla, se lanza `AccessDeniedException`, que `GlobalExceptionHandler.denegado` convierte en 403 `ACCESO_DENEGADO`.

**Tercera barrera, en los datos.** Los servicios consultan con `actor.organizacionId()`. Un recurso de otra organización no se encuentra → 404 (`ApiException.noEncontrado`).

### Nivel 3

- Los permisos se recalculan con SQL nativo en cada petición (C9 de `02_MAPA_DE_DEPENDENCIAS.md`). No hay caché.
- Hay 37 códigos de permiso en `Permisos.java`. La tabla `permisos` se siembra desde `01_DATOS_MAESTROS.sql`, que según la fase 1 tiene **36** porque no incluye `CORREO_LIBERAR_DIRECTO` de V9, y desde `BootstrapService`.

```mermaid
flowchart TD
    A[Peticion con SesionAuthentication] --> B{Regla de ruta}
    B -- publica --> OK1[controlador]
    B -- authenticated --> C{auth no anonima}
    C -- no --> E401[401 NO_AUTENTICADO]
    B -- anyRequest --> D{SesionAuthentication sin autoridad restringida}
    D -- no --> E403[403 ACCESO_DENEGADO]
    D -- si --> P{@PreAuthorize PERM_X}
    C -- si --> P
    P -- no --> E403b[403 ACCESO_DENEGADO via GlobalExceptionHandler]
    P -- si --> S[Servicio filtra por organizacionId]
    S -- ajeno --> E404[404 NO_ENCONTRADO]
    S -- propio --> OK2[200]
```

---

## 5. Perfil `GET /api/auth/me`

### Nivel 1

Tras entrar, la interfaz muestra el nombre, la organización y el menú según los permisos. También muestra los avisos de «debe cambiar su contraseña» o «debe inscribir MFA».

### Nivel 2

1. `AuthController.me(@AuthenticationPrincipal UsuarioAutenticado p, Authentication autenticacion)` (`AuthController.java:60–66`):
   - recorre las autoridades;
   - se queda con las que empiezan por `PERM_` y les quita el prefijo;
   - ordena la lista.
2. `AuthService.perfil(p, permisos)` (`@Transactional(readOnly=true)`, líneas 145–155):
   - nombre de la organización;
   - `estadoPassword`;
   - `mfaPendiente`, solo si no hay cambio de contraseña pendiente;
   - `rolesDe`;
   - `primerAcceso = contarInicios(...) <= 1`. Cuenta los `LOGIN_EXITOSO` en `eventos_auditoria`.
3. Devuelve `PerfilResponse(usuarioId, organizacionId, organizacion, correo, nombre, roles, permisos, cambioPasswordRequerido, passwordVenceEn, mfaInscripcionRequerida, primerAcceso)`.

### Nivel 3

- `GET` es un método seguro: no exige CSRF.
- Con `CAMBIO_PASSWORD_PENDIENTE`, `permisos = []`.

---

## 6. Cierre de sesión

### Nivel 1

La persona pulsa «salir» y vuelve al login. Si alguien reutiliza la cookie anterior, el servidor la rechaza.

### Nivel 2

`AuthController.logout` (`:68–73`):
1. `AuthService.logout(p)` (`:140–143`):
   - `SesionService.revocar(sesionId, org, ahora)`, con `@Transactional` propio;
   - después, `auditoria.registrar(…, "LOGOUT", …)`. Si la auditoría falla, la revocación no se revierte.
2. `SesionCookies.borrar(res)`.
3. Responde 204.

### Nivel 3

- La petición es `POST /api/auth/logout`, con `Origin`, `X-XSRF-TOKEN` y la cookie.
- SQL: `UPDATE sesiones SET revocada_at=:ahora WHERE id=:id AND organizacion_id=:org AND revocada_at IS NULL`.
- Respuesta: dos `Set-Cookie` con `Max-Age=0`.
- Prueba: `SesionCookieIT.logoutRevocaEnBdBorraLasCookiesYLaCookieAnteriorYaNoSirve`.

```mermaid
sequenceDiagram
    participant R as React
    participant F as SesionCookieFilter
    participant C as AuthController
    participant S as AuthService
    participant SS as SesionService
    participant DB as PostgreSQL
    R->>F: POST /api/auth/logout (Cookie, Origin, X-XSRF-TOKEN)
    F->>F: Origin + CSRF + autenticar
    F->>C: logout(p, res)
    C->>S: logout(p)
    S->>SS: revocar(sesionId, org, ahora)
    SS->>DB: UPDATE sesiones SET revocada_at
    S->>DB: INSERT eventos_auditoria LOGOUT (REQUIRES_NEW)
    C-->>R: 204 + Set-Cookie Max-Age=0 (x2)
```

---

## 7. Expiración y revocación

### Nivel 1

- **Inactividad:** sin uso durante un tiempo de entre 15 y 30 minutos, la sesión deja de valer (ver nivel 2).
- **Techo:** a las 8 horas del login la sesión termina, aunque se use sin parar.
- **Revocación:** cerrar sesión, que un administrador desactive la cuenta, que exija un cambio de contraseña o que restablezca el MFA, o que el propio usuario cambie su contraseña (cierra las **otras** sesiones).

### Nivel 2

| Causa | Mecanismo | Dónde |
|---|---|---|
| Inactividad | `expira_at` se mueve a ahora + 1800 s solo cuando quedan menos de 900 s, así que una sesión sin uso muere entre 900 y 1800 s después del último uso que renovó. | `SesionService.renovarSiHaceFalta` (`:69–76`); la Javadoc de `:14–19` lo explica |
| Techo absoluto | `creada_at + ttl` (480 min); `renovar` y `expiracionInicial` nunca lo superan, y `autenticar` lo comprueba aparte. | `SesionService.techoAbsoluto`, `SesionAutenticador.java:58–59` |
| Logout | `revocar` | Flujo 6 |
| Cambio de la propia contraseña | `revocarOtrasDe` (conserva la actual) y rotación de la actual | `CambioPasswordService.aplicar` y `cambiar` |
| Administración | `revocarTodasDe` desde `UsuarioAdminService`: al desactivar (`:122`), al exigir el cambio (`:148`) y al restablecer el MFA (`:175`) | `UsuarioAdminService` |
| Usuario u organización inactivos | No se revoca la fila, pero `autenticar` deja de aceptarla (C7) | `SesionAutenticador.java:62–64` |
| Retiro de un permiso | No se revoca la sesión: la petición siguiente ya no tiene el `PERM_*` | `UsuarioRepository.permisosDe` en cada petición |

### Nivel 3

- La cookie tiene `Max-Age = ttl` (28 800 s), así que el navegador la descarta a las 8 h. Sin embargo, la validez real la decide la base.
- La limpieza física es `DELETE FROM sesiones WHERE expira_at < corte OR (revocada_at IS NOT NULL AND revocada_at < corte)`, con corte = ahora − 30 días. Solo se ejecuta si `limpieza-activa=true`.
- En el frontend, un 401 en una petición no pública, con la sesión que se creía activa, provoca el cierre local (`frontend/src/shared/api/http.ts:172`).
- Prueba con reloj real: `InactividadRealIT.sinUsoLaSesionVenceYConUsoSeMantieneViva`. Usa una configuración de prueba que no se leyó en esta fase.

---

## 8. Cambio de contraseña (y ausencia de recuperación por autoservicio)

### Nivel 1

- La persona, autenticada, abre la pantalla de cuenta, escribe la contraseña actual y la nueva, y confirma.
- Sus otras sesiones (otro navegador, otro dispositivo) se cierran. La actual sigue abierta con un identificador nuevo.
- Si su contraseña venció, solo puede hacer esto, consultar `/me` y salir.
- **No existe «olvidé mi contraseña».** El administrador puede «exigir el cambio» (D104; `UsuarioAdminService.exigirCambioPassword`, líneas 133–150). Esa operación:
  - pone `cambio_password_obligatorio = true`;
  - revoca todas las sesiones de la cuenta;
  - **no** fija ni revela ninguna contraseña.

  La persona vuelve a entrar con su contraseña **actual** y la sesión queda restringida a cambiarla. Por eso, quien **olvidó** su contraseña no tiene un camino dentro de la API: el código no ofrece una contraseña temporal ni un enlace de restablecimiento.

  Para los administradores, la Javadoc lo remite a «un procedimiento de mayor garantía», fuera de esta operación.

### Nivel 2

1. `AuthController.cambiarPassword` → `CambioPasswordService.cambiar(actor, req)` (`servicio/CambioPasswordService.java:60–78`).
2. `limitador.reservar("pw:<usuario>", maxIntentos)`. Si la espera es mayor que 0, lanza 429.
3. `tx.executeWithoutResult(aplicar)`, una transacción programática con `aplicar` (`:80–107`):
   1. `UsuarioRepository.bloquear`, que hace `SELECT … FOR UPDATE`;
   2. `coincide(actual, hash)`; si no coincide, 400 `PASSWORD_ACTUAL_INCORRECTA`;
   3. `PoliticaPassword.motivos(nueva, correo, política)`; si hay motivos, 400 `PASSWORD_DEBIL` con `motivos`;
   4. reutilización: no se admite repetir la contraseña vigente ni, con el bloqueo activo, las últimas N del historial → 409 `PASSWORD_REUTILIZADA`;
   5. `historial.save(hash anterior)`; nuevo hash BCrypt; `passwordCambiadaAt = now`; `cambioPasswordObligatorio = false`; `saveAndFlush`;
   6. `sesiones.revocarOtras(...)`;
   7. `auditoria.registrarAtomico(... "CAMBIO_PASSWORD" ..., "SESIONES_REVOCADAS:n")`, dentro de la misma transacción.
4. Si falla con `PASSWORD_ACTUAL_INCORRECTA`, se audita `CAMBIO_PASSWORD_FALLIDO` **fuera** de la transacción, en una transacción propia.
5. `rotador.rotar(actor)`: cookie nueva en la respuesta.
6. `limitador.reiniciar`.

### Nivel 3

- La ruta `POST /api/auth/password` es `authenticated()` en `SecurityConfig.java:71`. La permite incluso la sesión con `CAMBIO_PASSWORD_PENDIENTE`.
- SQL:
  1. `SELECT … FOR UPDATE usuarios`;
  2. `SELECT historial_contrasenas … LIMIT N`;
  3. `INSERT historial_contrasenas`;
  4. `UPDATE usuarios`;
  5. `UPDATE sesiones SET revocada_at … AND id <> :actual`;
  6. `INSERT eventos_auditoria`;
  7. `COMMIT`;
  8. después, `UPDATE sesiones SET token_hash` (rotación).
- La respuesta es 204, con dos `Set-Cookie` nuevos.
- Serialización con el login: `EmisorSesion` bloquea la misma fila. `SesionConcurrenciaIT.laEmisionEsperaElBloqueoDelCambioYDespuesSeRechaza` lo prueba.

```mermaid
sequenceDiagram
    participant R as React
    participant C as AuthController
    participant P as CambioPasswordService
    participant DB as PostgreSQL
    participant RO as RotadorSesion
    R->>C: POST /api/auth/password {passwordActual, passwordNueva}
    C->>P: cambiar(actor, req)
    P->>P: limitador pw:usuario
    P->>DB: BEGIN, SELECT usuario FOR UPDATE
    P->>P: matches actual, politica, reutilizacion
    P->>DB: INSERT historial, UPDATE usuario, UPDATE sesiones (otras) revocadas, INSERT auditoria, COMMIT
    P->>RO: rotar(actor)
    RO->>DB: UPDATE sesiones SET token_hash (compare-and-set)
    RO-->>R: Set-Cookie nuevas
    C-->>R: 204
```

---

## 9. Inscripción y confirmación TOTP

Detalle por método: `ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md` §1.10–1.11; primitivas en `ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md`.

### Nivel 1 — Funcional

1. La persona confirma su contraseña.
2. Recibe un QR (y el secreto en texto) que escanea con su aplicación autenticadora.
3. Teclea el primer código de 6 dígitos.
4. Recibe 10 códigos de recuperación, que solo se muestran esta vez.

Desde ese momento, su login pide el código.

### Nivel 2 — Técnico

```mermaid
sequenceDiagram
  participant F as Frontend mfaApi
  participant C as MfaController
  participant S as MfaService
  participant P as PoliticaAutenticacionService
  participant K as MfaCripto
  participant R as FactorMfaRepositorio
  participant A as AuditoriaService
  F->>C: POST totp/inscribir (passwordActual)
  C->>S: inscribirTotp(actor, passwordActual)
  S->>P: efectiva(org) dentro de exigirMetodo
  S->>P: reautenticar(actor, password, MFA_INSCRIPCION)
  S->>K: cifrar(secreto, factorId, usuarioId)
  S->>R: revocarPendientes, vigentePorTipo y crearPendiente (una transaccion)
  S->>A: registrar MFA_FACTOR_INSCRITO
  S-->>F: factorId, secreto Base32 y otpauthUri
  F->>C: POST totp/confirmar (factorId, codigo)
  C->>S: confirmarTotp(actor, factorId, codigo)
  S->>R: buscar(org, usuario, factorId) PENDIENTE
  S->>K: descifrar(secretoCifrado, factorId, usuarioId)
  S->>R: activar, registrarUsoTotp y reemplazarCodigos (una transaccion)
  S->>A: registrar MFA_FACTOR_CONFIRMADO
  S-->>F: 10 codigos de recuperacion
```

| Paso | Origen y destino | Datos | Validación | Resultado o excepción |
|---|---|---|---|---|
| 1 | `MfaController.inscribirTotp` → `MfaService.inscribirTotp` | `UsuarioAutenticado` (de la sesión) y `passwordActual` (`ReautenticacionRequest`) | `@Valid`: no vacía, hasta 128, sin NUL | 400 `VALIDACION_FALLIDA` |
| 2 | `exigirMetodo(org, TOTP)` | — | `disp.totp()` y `p.isTotpPermitido()` | 409 `MFA_NO_DISPONIBLE` o `METODO_MFA_NO_PERMITIDO` |
| 3 | `reautenticar` | Contraseña | BCrypt `matches` y el límite `reauth:` | 403 o 429 |
| 4 | `limitarInscripciones` | `mfains:<usuario>` | Hasta 10 por ventana | 429 |
| 5 | `Totp.nuevoSecreto` y `MfaCripto.cifrar` | 20 bytes y AAD `factorId:usuarioId` | — | 48 bytes cifrados |
| 6 | `crearPendiente` | Transacción `tx` | Si ya hay un `ACTIVO`: 409 `FACTOR_YA_ACTIVO`; el índice único es la última barrera | Fila `PENDIENTE` |
| 7 | Respuesta | `InscripcionTotpResponse` (`toString` oculto) | — | 200 |
| 8 | `confirmarTotp` | `ConfirmarTotpRequest` (6 dígitos) | Límites `mfaconf:` y `mfaconfu:` | 429 |
| 9 | `descifrar` | — | Etiqueta GCM | 409 `MFA_FACTOR_ILEGIBLE` |
| 10 | `Totp.verificar(..., -1)` | El código | Ventana ±1 | 400 `MFA_CODIGO_INCORRECTO` (auditado y acotado) |
| 11 | Transacción | — | `activar` exige `PENDIENTE` | 404 si otra petición ganó |
| 12 | `rotador.rotar(actor)` | — | — | La sesión cambia de token |

### Nivel 3 — Infraestructura

- **HTTP:** `POST /api/auth/mfa/totp/inscribir` y `/totp/confirmar`, con la *cookie* de sesión y `X-XSRF-TOKEN`. Las admite `SecurityConfig.java:74–75` también con la sesión restringida `MFA_INSCRIPCION_PENDIENTE`.
- **SQL** (todo JDBC):
  ```sql
  UPDATE factores_mfa SET estado='REVOCADO' ... WHERE ... estado='PENDIENTE';
  INSERT INTO factores_mfa (..., estado, ...) VALUES (..., 'PENDIENTE', ...);
  -- confirmar
  UPDATE factores_mfa SET estado='ACTIVO', confirmado_at=? ... WHERE ... estado='PENDIENTE';
  UPDATE factores_mfa SET ultimo_uso_at=? WHERE ... AND (ultimo_uso_at IS NULL OR ultimo_uso_at < ?);
  SELECT id FROM factores_mfa WHERE ... FOR UPDATE;
  UPDATE codigos_recuperacion_mfa SET revocado_at=? WHERE ...;
  INSERT INTO codigos_recuperacion_mfa (...) VALUES (...);  -- x10
  ```
- **Cookie:** `rotar` emite un `Set-Cookie` nuevo (`SesionCookies`).
- **Siguiente paso:** el siguiente login pasa por el flujo 2.

## 10. Inscripción por correo, confirmación y reenvío

Detalle: `ARCHIVOS/15_...` §1.9, §1.12–1.13 y §1.22; envío en `ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md` §7.

### Nivel 1

La persona confirma su contraseña, recibe un correo con un código de 6 dígitos y lo teclea. Durante el login, puede pedir un reenvío (30 s de intervalo, como mucho 3).

### Nivel 2

```mermaid
sequenceDiagram
  participant C as MfaController
  participant S as MfaService
  participant D as JdbcDesafioRepositorio
  participant R as FactorMfaRepositorio
  participant M as SmtpMfaMailer
  participant A as AuditoriaService
  C->>S: inscribirCorreo(actor, passwordActual)
  S->>R: crearPendiente CORREO (transaccion)
  S->>D: invalidarPendientes MFA_ALTA y crear desafio (misma transaccion)
  S->>M: enviar(correo, codigo, vigencia)
  alt fallo SMTP
    S->>D: invalidar(desafio)
    S->>R: revocar(factor)
    S->>A: registrar MFA_ENVIO_FALLIDO
    S-->>C: 503 MFA_ENVIO_FALLIDO
  else aceptado por SMTP
    S->>A: registrar MFA_FACTOR_INSCRITO
    S-->>C: factorId, desafioId y correoLocal
  end
  C->>S: confirmarCorreo(actor, desafioId, codigo)
  S->>D: buscar, registrarIntento y consumir
  S->>R: activar (misma transaccion que consumir)
```

| Conexión | Datos | Validación | Resultado |
|---|---|---|---|
| `inscribirCorreo` → `exigirMetodo(CORREO)` | — | `disp.correoInscribible()`: correo habilitado **y** SMTP no rechazado al arrancar | 409 |
| `crearPendiente` con `extra` | El factor y el desafío `MFA_ALTA` con `hashCodigoCorreo(desafioId, codigo)` | Índice único | 409 `FACTOR_YA_ACTIVO` |
| `SmtpMfaMailer.enviar` | Destino, código y vigencia | Dominio reservado; `send` | `MfaEnvioException` con un código estable |
| `confirmarCorreo` → `desafios.buscar` | `desafioId` | Finalidad `MFA_ALTA`, la misma organización y el mismo usuario | 404 `Desafio` |
| `registrarIntento` | — | Vivo, no vencido y con intentos | 400 `MFA_CODIGO_INCORRECTO` |
| `consumir` y `activar` | — | Atómicos | 400 si cualquiera falla |
| `reenviar(desafioId, ip)` (pública) | — | IP, factor de correo usable e intervalo y número (`reemplazarCodigo`) | 429 `REENVIO_NO_PERMITIDO`, igual exista o no |

### Nivel 3

- **HTTP:**
  - `POST /api/auth/mfa/correo/inscribir` y `/correo/confirmar` (con sesión);
  - `POST /api/auth/mfa/reenviar` (pública, 202).
- **SMTP saliente:** `spring.mail.*`, con STARTTLS obligatorio para un servidor real (`GuardiaSmtpRelajado`).
- **SQL:** `INSERT INTO desafios_verificacion` (con `intentos = 0`); `UPDATE ... SET intentos = intentos + 1 ... RETURNING intentos`; `UPDATE ... SET consumido_at`; `UPDATE ... SET codigo_hash, expira_at, reenvios = reenvios + 1 ... AND expira_at <= ?`.
- **«Enviado» significa «aceptado por el servidor SMTP»**, no entregado al buzón.

## 11. Administración que afecta a la seguridad

Detalle: `ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md`; repositorios en `ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md`.

### Nivel 1

Un administrador, o un gestor con permisos parciales:
- crea usuarios (que deben cambiar la contraseña al entrar);
- los activa y desactiva;
- les asigna roles;
- crea roles y edita sus permisos;
- exige un cambio de contraseña;
- restablece el segundo factor.

Nadie puede darse más poder del que tiene, ni dejar la organización sin administrador.

### Nivel 2 (desactivar a un usuario, el caso con más reglas)

```mermaid
sequenceDiagram
  participant F as Frontend adminApi
  participant C as AdminController
  participant U as UsuarioAdminService
  participant O as OrganizacionRepository
  participant UR as UsuarioRepository
  participant SR as SesionRepository
  participant A as AuditoriaService
  F->>C: PATCH usuarios id estado (activo false)
  C->>U: cambiarEstado(actor, id, false)
  U->>O: bloquear(org) PESSIMISTIC_WRITE
  U->>UR: findByIdAndOrganizacionIdAndDeletedAtIsNull
  U->>UR: rolesDe objetivo y actor (esAdmin)
  U->>UR: contarAdminsActivos(org, objetivo)
  U->>UR: permisosDe actor y objetivo (techo)
  U->>UR: saveAndFlush (version optimista)
  U->>SR: revocarTodasDe(objetivo, org, ahora)
  U->>A: registrarAtomico USUARIO_DESACTIVADO
  U-->>F: 200 UsuarioResponse
```

| Operación (ruta bajo `/api/admin`) | Autoridad | Reglas en orden | Persistencia | Auditoría |
|---|---|---|---|---|
| `POST /usuarios` | `PERM_USUARIOS_CREAR` | Contraseña (mínimos y política), correo único, roles de la organización, techo | `usuarios` (con `cambio_password_obligatorio = true`) y `usuario_roles` | `USUARIO_CREADO` (`registrarCambio`) |
| `PATCH /usuarios/{id}/estado` | `PERM_USUARIOS_EDITAR` | Bloqueo de la organización, no a sí mismo, administrador solo por administrador, último administrador, techo | `usuarios.activo` y la revocación de `sesiones` | `USUARIO_ACTIVADO` o `USUARIO_DESACTIVADO` (`registrarAtomico`) |
| `POST /usuarios/{id}/exigir-cambio-password` | `PERM_USUARIOS_EDITAR` y `PERM_SEGURIDAD_CONFIGURAR` | Reautenticación, bloqueos de la organización y del usuario, no a sí mismo, nunca a un administrador, techo | `cambio_password_obligatorio = true` y la revocación de `sesiones` | `CAMBIO_PASSWORD_EXIGIDO` |
| `POST /usuarios/{id}/restablecer-mfa` | Los mismos | Las mismas | `factores_mfa`, `codigos_recuperacion_mfa` y `desafios_verificacion` revocados, y `sesiones` | `MFA_RESTABLECIDO_POR_ADMIN` |
| `PUT /usuarios/{id}/roles` | `PERM_ROLES_ASIGNAR` | Bloqueo, roles de la organización, techo, último administrador | `usuario_roles` (borrado e inserción) | `ROLES_ASIGNADOS` con agregados y retirados |
| `POST /roles` | `PERM_ROLES_GESTIONAR` | `ADMIN` reservado, código único, permisos existentes, techo | `roles` y `rol_permisos` | `ROL_CREADO` |
| `PUT /roles/{id}` | `PERM_ROLES_GESTIONAR` | Organización y `ADMIN` inmutable | `roles.nombre` | `ROL_RENOMBRADO` |
| `PUT /roles/{id}/permisos` | `PERM_ROLES_GESTIONAR` | Organización, `ADMIN` inmutable, techo sobre nuevos ∪ actuales | `rol_permisos` (borrado e inserción) | `ROL_PERMISOS_ACTUALIZADOS` |

**Escalada denegada:** en cualquiera de estas operaciones, `prohibido` o `exigirTecho` registran `ESCALADA_DENEGADA` con `AuditoriaService.registrar` (transacción propia) y responden 403 `ELEVACION_NO_PERMITIDA`. El resto de la operación se revierte.

### Nivel 3

- **HTTP:** todas con la *cookie*, CSRF en las no seguras y `@PreAuthorize`.
- **SQL de bloqueo:** `select ... from organizaciones where id = ? for no key update` o `for update`; la cláusula exacta está POR_VERIFICAR (H-31).
- **Transacción:** `@Transactional` del servicio, en `READ COMMITTED`.
- **Efecto inmediato:** las autoridades se recalculan en cada petición (flujo 3), así que un cambio de roles o permisos vale desde la siguiente llamada del afectado, sin volver a entrar. Una desactivación revoca además sus sesiones.

## 12. Limpieza programada de sesiones

Detalle: `ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md` §4.

| Paso | Origen y destino | Dato | Resultado |
|---|---|---|---|
| 1 | `Planificador` (`backend/src/main/java/com/incidesec/backend/Planificador.java`, `@EnableScheduling`, activo por defecto) | — | Enciende el planificador |
| 2 | `LimpiezaSesionesJob`, existe solo con `incidesec.sesion.limpieza-activa=true` | — | *Bean* condicional |
| 3 | `@Scheduled(cron = "${incidesec.sesion.limpieza-cron:0 30 3 * * *}")` llama a `limpiar()` | `Instant.now()` | Cada día a las 03:30 (zona de la JVM) |
| 4 | `limpiar` → `SesionService.limpiarVencidas(ahora)` | La retención `incidesec.sesion.retencion-dias` | `DELETE FROM sesiones` de las muertas más antiguas que la retención |
| 5 | `log.info` | El número de filas | — |

- **No** toca la auditoría.
- Un fallo se registra y la ejecución siguiente se intenta igual.
- Pruebas: `SesionesIT.laLimpiezaEliminaSoloSesionesMuertasHaceMasDeLaRetencion` y `SesionServiceTest`. El *job* en sí no tiene prueba.

## 13. Bootstrap del primer administrador

Detalle: `ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md` §1–2.

```mermaid
sequenceDiagram
  participant SB as Spring Boot
  participant BR as BootstrapRunner
  participant PG as PostgreSQL
  participant BS as BootstrapService
  participant A as AuditoriaService
  SB->>BR: run(args) si incidesec.bootstrap.enabled es true
  BR->>PG: SELECT current_database()
  alt base no permitida
    BR-->>SB: IllegalStateException y el arranque se aborta
  else Incidesec_test, incidesec_staging o incidesec_recon
    BR->>BS: ejecutar(props.bootstrap())
    BS->>PG: organizacion por id, dominio o nueva
    BS->>PG: permisos faltantes del CATALOGO
    BS->>PG: rol ADMIN y todos los permisos (ON CONFLICT DO NOTHING)
    BS->>PG: administrador si no existe (BCrypt)
    BS->>A: registrarAtomico BOOTSTRAP
    BS-->>BR: Resultado
  end
```

| Conexión | Dato | Validación | Persistencia |
|---|---|---|---|
| Variables `INCIDESEC_BOOTSTRAP_*` → `SeguridadProperties.Bootstrap` | La organización, el correo y la contraseña del administrador | `toString` oculta la contraseña | — |
| `BootstrapRunner` → PostgreSQL | `current_database()` | `equals` con la lista fija o el patrón `incidesec_recon_[a-z0-9]{8}` | — |
| `BootstrapService.ejecutar` | — | Un correo con `@`; `PoliticaPassword.validar`; la organización vigente | Una transacción: `organizaciones`, `permisos`, `roles`, `rol_permisos`, `usuarios`, `usuario_roles` y `eventos_auditoria` |
| Un administrador existente | — | No se toca. Solo recupera `ADMIN` si la organización se quedó sin administradores activos | `usuario_roles` |

**Siguiente paso:** el administrador entra por el flujo 1. **No** queda obligado a cambiar la contraseña (H-35).

---

## 14. Flujos no verificados por completo o con evidencia limitada

| Flujo o aspecto | Qué falta |
|---|---|
| Atributos reales de la cookie en un navegador (`SameSite=Strict`, `__Host-`, `Secure`) | `SesionHttpRealIT` valida los encabezados sobre HTTP real, pero su Javadoc aclara que **no** es una prueba de navegador. |
| CSRF ante un ataque real desde otro sitio | Solo hay pruebas automatizadas (`SesionCookieFilterTest`, `SesionCookieIT`). |
| MFA TOTP con teléfono real y OTP en buzón externo | Sin evidencia de validación real (`03_ESTADO_Y_DECISIONES_VIGENTES.md`). |
| IP real del cliente detrás de Caddy y Cloudflare | Depende de `remoteip.internal-proxies` (staging). No se comprobó qué IP llega al limitador: un único proxy podría hacer que todos los usuarios compartan IP si la cabecera no se propaga. |
| Fallo de la base dentro del filtro (C6) | Qué respuesta recibe el cliente si la base falla en `autenticar`: no se encontró una prueba específica. |
| Contraseña olvidada | No hay mecanismo en la API (§8). Es una limitación funcional, no un fallo por verificar. |
| Limitador con varias instancias | No aplica hoy (una instancia), pero no está probado. |
| Política no editable tras desactivar un método MFA en el despliegue (H-26) | Se deduce del orden de las validaciones; no hay prueba (§15). |

---

## 15. Consulta y actualización de la política de autenticación

Añadido el 2026-11-19 (lote 4). El detalle por método está en `ARCHIVOS/08_POLITICA_AUTENTICACION.md`.

### Nivel 1 — Funcional

Una persona con `SEGURIDAD_LEER` ve la política de su organización en la pantalla de seguridad. Con `SEGURIDAD_CONFIGURAR` la cambia; antes de guardar confirma con su contraseña actual. Afecta a la rotación, la longitud mínima, las clases de caracteres, el historial y el MFA.

### Nivel 2 — Técnico (conexiones reales)

| # | Origen | Destino | Datos enviados | Respuesta | Errores |
|---|---|---|---|---|---|
| 1 | `frontend/src/features/seguridad/api/seguridadApi.ts:6` (`politica`) | `GET /api/seguridad/politica`, `SeguridadController.obtener` (`seguridad/web/SeguridadController.java:29–33`) | Cookie de sesión. **No** se envía la organización: el controlador usa `@AuthenticationPrincipal UsuarioAutenticado`. | `PoliticaAutenticacionResponse` | 401 sin sesión; 403 sin `PERM_SEGURIDAD_LEER` |
| 2 | `SeguridadController.obtener` | `PoliticaAutenticacionService.obtener` (`seguridad/servicio/PoliticaAutenticacionService.java:83–88`), con `@Transactional(readOnly = true)` | `UsuarioAutenticado` | La fila de la organización, o la política virtual `PoliticaAutenticacion.porDefecto(org)` **sin insertar**, y la marca de personalizada | — |
| 3 | `seguridadApi.ts:7` (`actualizar`), desde `frontend/src/features/seguridad/components/ConfirmarGuardado.tsx` | `PUT /api/seguridad/politica`, `SeguridadController.actualizar` (`:35–40`), con `@Valid` | `ActualizarPoliticaRequest` (los campos y `passwordActual`) + `X-XSRF-TOKEN` | `PoliticaAutenticacionResponse` | 400 por Bean Validation; 403 sin `PERM_SEGURIDAD_CONFIGURAR` |
| 4 | `PoliticaAutenticacionService.actualizar` (`:94–97`) | `reautenticar(actor, passwordActual, "POLITICA_AUTENTICACION")` (§16) | Contraseña | — | 403 `REAUTENTICACION_REQUERIDA`; 429 `DEMASIADOS_INTENTOS` |
| 5 | `actualizar` | `TransactionTemplate.execute(aplicar)` (`:96`) | — | Respuesta | Toda excepción revierte la transacción |
| 6 | `aplicar` (`:122–183`) | `OrganizacionRepository.bloquear(org)` (`:124`): `SELECT … FOR UPDATE` | `org` | — | Espera al bloqueo (sin tiempo máximo, H-24) |
| 7 | `aplicar` | `validarLimites` (`:189–202`) | La petición | — | 400 `ROTACION_FUERA_DE_LIMITES`; 409 `CONFIRMACION_REQUERIDA` (menos de 30 días sin confirmación) |
| 8 | `aplicar` | `validarMfa` (`:205–`) con `MfaDisponibilidad` | La petición | — | 409 `MFA_NO_DISPONIBLE`; 409 `METODO_MFA_NO_DISPONIBLE` |
| 9 | `aplicar` | `FactorMfaRepositorio.contarActivosPorTipo` (`:131–135`) | `org` y el tipo | Recuento | 409 `METODO_MFA_EN_USO` (H-26: el orden 8 → 9 puede bloquear la edición) |
| 10 | `aplicar` | `diff(...)` × 13 (`:146–158`) | Valores antes y después | Listas de añadidos y retirados | Sin cambios: se devuelve la respuesta **sin escribir ni auditar** (`:159–161`) |
| 11 | `aplicar` | `PoliticaAutenticacionRepository.saveAndFlush` (`:179`) | La entidad | La entidad | Violación de un CHECK de la base: 500 (POR VERIFICAR si el manejador la traduce) |
| 12 | `aplicar` | `AuditoriaService.registrarCambio` (`:180–181`), en **la misma transacción** | `POLITICA_AUTENTICACION_ACTUALIZADA`, con el diff | — | Si falla, se revierte todo |

### Nivel 3 — Infraestructura

1. `SELECT … FOR UPDATE` sobre `organizaciones`.
2. `SELECT` de `politicas_autenticacion` por id.
3. Escritura: `INSERT` si la fila es nueva (`merge`) o `UPDATE`.
4. `INSERT` en `eventos_auditoria`.
5. `COMMIT`.

El trigger `fn_actualizar_updated_at` reescribe `updated_at`, así que la respuesta lleva la hora de Java (`ARCHIVOS/08`).

```mermaid
sequenceDiagram
  participant F as React (seguridadApi)
  participant C as SeguridadController
  participant S as PoliticaAutenticacionService
  participant L as LimitadorLogin
  participant DB as PostgreSQL
  F->>C: PUT /api/seguridad/politica (+passwordActual)
  C->>S: actualizar(actor, req)
  S->>L: reservar("reauth:"+usuario)
  S->>DB: SELECT usuario, BCrypt.matches
  S->>DB: BEGIN, SELECT organizaciones FOR UPDATE
  S->>S: validarLimites, validarMfa
  S->>DB: contarActivosPorTipo, SELECT politica
  S->>DB: INSERT/UPDATE politica, INSERT auditoría, COMMIT
  S-->>C: PoliticaAutenticacionResponse
  C-->>F: 200 JSON
```

**Explicación oral.** «La organización nunca viaja en la petición: sale de la sesión. Antes de abrir la transacción pedimos la contraseña otra vez, para que un fallo no compita con el bloqueo. Bloqueamos la organización para que dos administradores no se pisen. Validamos los límites y el MFA, calculamos qué cambia y, si nada cambia, no escribimos ni auditamos.»

---

## 16. Reautenticación para operaciones sensibles (transversal)

### Nivel 1

Antes de una operación delicada (crear una clave del gateway, aprobar un agente, cambiar la política, restablecer el MFA…), el sistema pide otra vez la contraseña. Si se equivoca, recibe un aviso **sin cerrar la sesión**.

### Nivel 2

`PoliticaAutenticacionService.reautenticar(UsuarioAutenticado, String, String)` (`seguridad/servicio/PoliticaAutenticacionService.java:100–120`):
1. `LimitadorLogin.reservar("reauth:" + usuarioId, maxIntentosCuenta)`. Si hay espera: 429 `DEMASIADOS_INTENTOS` con `Retry-After`.
2. Relee el usuario de **su** organización (`findByIdAndOrganizacionIdAndDeletedAtIsNull`) y lo filtra con `estaVigente`.
3. `encoder.matches` (BCrypt). Un hash malformado (`IllegalArgumentException`) cuenta como fallo.
4. Si falla:
   - audita `REAUTENTICACION_FALLIDA`, con el contexto, en `registrar` (transacción propia);
   - lanza 403 `REAUTENTICACION_REQUERIDA`. **Nunca 401**, porque haría cerrar la sesión al frontend.
5. Si acierta: `limitador.reiniciar(clave)`.

**Llamadores verificados el 2026-11-19 con `grep "reautenticar("`: 14 en 3 módulos.**

| Módulo | Llamador | Contexto auditado |
|---|---|---|
| seguridad | `PoliticaAutenticacionService.actualizar` (`:95`) | `POLITICA_AUTENTICACION` |
| seguridad | `UsuarioAdminService` (`:135`, `:160`) | `EXIGIR_CAMBIO_PASSWORD`, `RESTABLECER_MFA` |
| seguridad (mfa) | `MfaService` (`:291`, `:348`, `:424`, `:445`) | `MFA_INSCRIPCION` (×2), `MFA_REGENERAR_CODIGOS`, `MFA_REVOCAR` |
| agentes | `AgenteService` (`:122`, `:153`) | `APROBAR_AGENTE_WAZUH`, `REVOCAR_AGENTE_WAZUH` |
| integraciones | `CredencialFuenteService` (`:85`, `:127`, `:145`) | `CREAR_CREDENCIAL_FUENTE`, `ROTAR_CREDENCIAL_FUENTE`, `REVOCAR_CREDENCIAL_FUENTE` |
| integraciones | `CredencialSalienteService` (`:90`, `:125`) | `REGISTRAR_CREDENCIAL_SALIENTE`, `REVOCAR_CREDENCIAL_SALIENTE` |

### Nivel 3

1. Un `SELECT` del usuario.
2. Un BCrypt de unos cientos de milisegundos; el tiempo no se midió.
3. En caso de fallo, un `INSERT` en `eventos_auditoria` en una transacción `REQUIRES_NEW`.

El limitador vive en memoria (`ConcurrentHashMap`): se reinicia con el proceso (H-22).

**Inconsistencia registrada (H-27).** `integraciones` usa su propio `ReautenticacionRequest`, con un máximo de 200 y sin `SIN_NUL`.

---

## 17. Vencimiento de la contraseña evaluado en cada petición

### Nivel 1

Si la organización activa la rotación y la contraseña vence, la persona sigue con sesión, pero solo puede cambiarla: el resto de pantallas responde 403.

### Nivel 2

1. `SesionAutenticador.autenticar` (`seguridad/seguridad/SesionAutenticador.java:70–74`) llama a `PoliticaAutenticacionService.estadoPassword(usuario, ahora)` en **cada** petición.
2. Si `cambioRequerido()`, la única autoridad es `CAMBIO_PASSWORD_PENDIENTE`, sin ningún `PERM_*`. Si no, comprueba `mfa.inscripcionRequerida` (`MFA_INSCRIPCION_PENDIENTE`) y, por último, los permisos efectivos.
3. `estadoPassword` combina la marca de cambio exigido del usuario con `PoliticaVencimiento.vencida`. El calendario es la zona de la organización (`zonaDe`, el **único** uso de `organizaciones` dentro de `seguridad`, H-02).
4. `AuthService.perfil` (`seguridad/servicio/AuthService.java:146–153`, el que responde a `GET /api/auth/me`) expone `cambioRequerido` y `venceEn` al frontend.

### Nivel 3

Cada petición autenticada:
- `SELECT` de la política (dos veces por petición, `ARCHIVOS/08`);
- cuando la rotación está activa, `SELECT` de `configuracion_organizacion` para obtener la zona.

**Explicación oral.** «Una cookie válida no salta el vencimiento: el estado de la contraseña se recalcula en cada petición y, si venció, la sesión queda reducida a poder cambiarla.»

---

## 18. Conexiones de Seguridad con otros módulos (resumen)

| Origen (seguridad) | Destino (otro módulo) | Motivo | Dato |
|---|---|---|---|
| `PoliticaAutenticacionService.zonaDe` | `organizaciones.repositorio.ConfiguracionOrganizacionRepository.findById` | Zona horaria del vencimiento | `organizacionId` → zona |
| `SesionCookieFilter` y `SesionAutenticador` | Todos los controladores de todos los módulos | Autenticación y `PERM_*` en cada petición | `SesionAuthentication` |
| `PoliticaAutenticacionService.reautenticar` | Llamado **desde** `agentes` e `integraciones` (§16) | Confirmar una operación sensible | Contraseña → 403 o 429 |
| `AuditoriaService` | Llamado desde todos los módulos | Rastro de auditoría | Evento |
| `ApiException` y `GlobalExceptionHandler` | Todos los módulos | Errores con código fijo | `ApiError` |
| `integraciones.config.ColectorSecurityConfig` | Cadena de seguridad paralela para `/api/ingesta/**` (máquinas, no personas) | Las claves del gateway y del colector | `COLECTOR_<ámbito>` |

`AuditoriaService`, `ApiException` y `GlobalExceptionHandler` están documentados por método en `ARCHIVOS/10_ERRORES_Y_AUDITORIA.md` (lote 5) y en los flujos 19 y 20. `ColectorSecurityConfig` corresponde al bloque 07. Las dependencias con Organizaciones y Plataforma se amplían en el flujo 22.


---

## 19. Auditoría: registro y consulta

Detalle: `ARCHIVOS/10_ERRORES_Y_AUDITORIA.md` §4–8.

### Nivel 1

Cada operación de seguridad o de administración deja un evento que nadie puede modificar ni borrar. Quien tiene `AUDITORIA_LEER` consulta el historial de **su** organización, con filtros y paginación, y ve quién lo hizo.

### Nivel 2 — Registro

```mermaid
flowchart LR
  S[Servicio de cualquier modulo] -->|evento de seguridad| R[AuditoriaService.registrar]
  S -->|operacion administrativa| RA[registrarAtomico]
  S -->|texto libre acotado| RD[registrarDetalle]
  S -->|roles o permisos| RC[registrarCambio]
  R -->|REQUIRES_NEW| T1[(transaccion propia)]
  RA --> T2[(transaccion del llamador)]
  RD --> T2
  RC --> T2
  T1 --> E[(eventos_auditoria)]
  T2 --> E
```

| Variante | Transacción | `despues` (JSONB) | Validación del contenido | Si falla |
|---|---|---|---|---|
| `registrar` | Propia | `{"motivo":"..."}` | Regex `[A-Za-z0-9_,:. -]{1,300}` | Línea `AUDITORIA_NO_PERSISTIDA` en el log; el flujo sigue |
| `registrarAtomico` | La del llamador | Igual | Igual | Se revierte la operación |
| `registrarDetalle` | La del llamador, con `flush` | Objeto Jackson | Valores de hasta 1000 caracteres | Se revierte (500) |
| `registrarCambio` | La del llamador | `{"ref","agregados","retirados"}` | Regex `[A-Za-z0-9_:. -]{1,120}` por valor | Se revierte |

- **`creado_at`** = `MarcaTiempo.siguiente()`: estrictamente creciente en la JVM.
- **La base** impide `UPDATE` y `DELETE` (`trg_proteger_auditoria`).

### Nivel 2 — Consulta

`GET /api/admin/auditoria?pagina&tamano&accion&entidad&actorId&entidadId&desde&hasta` → `AdminController.auditoria` (`PERM_AUDITORIA_LEER`) → `AuditoriaConsultaService.consultar(actor, ...)`:
1. valida rangos y listas blancas (400 `FILTRO_INVALIDO`);
2. `:org = actor.organizacionId()`;
3. ejecuta `count(*)` y la consulta con `LEFT JOIN usuarios` por `(organizacion_id, id)`;
4. `fila()` clasifica al actor (`USUARIO`, `SISTEMA` o `INTEGRACION`) y su estado;
5. devuelve `PaginaResponse<AuditoriaResponse>`.

### Nivel 3

- **SQL:** `INSERT INTO eventos_auditoria (...)` (Hibernate) y la consulta parametrizada (`NamedParameterJdbcTemplate`) con `ORDER BY e.creado_at DESC, e.id LIMIT :lim OFFSET :off`.
- **Índices:** `ix_auditoria_entidad` y `ix_auditoria_correlacion`. **No** hay uno `(organizacion_id, creado_at)` (H-32).
- **Frontend:** `adminApi.auditoria(filtro)`.

## 20. Manejo de errores (transversal)

Detalle: `ARCHIVOS/10_ERRORES_Y_AUDITORIA.md` §1–3.

```mermaid
flowchart TB
  P[Peticion HTTP] --> F{Cadena de filtros}
  F -->|sin sesion o CSRF| SC[SecurityConfig.escribir 401 o 403]
  F --> D[DispatcherServlet y controlador]
  D -->|DTO invalido| V[handleMethodArgumentNotValid 400 VALIDACION_FALLIDA]
  D -->|tipo de parametro| T[tipoInvalido 400]
  D -->|PreAuthorize| AD[denegado 403 ACCESO_DENEGADO]
  D --> SV[Servicio]
  SV -->|ApiException| N[negocio estado, codigo y Retry-After]
  SV -->|version o restriccion SQL| CF[conflicto 409 CONFLICTO]
  SV -->|otra excepcion| I[inesperado 500 ERROR_INTERNO y log con correlacion]
  D -->|JSON ilegible, 405, 404 de MVC| HI[handleExceptionInternal]
```

| Origen | Clase y método | Estado | `codigo` | ¿Log? |
|---|---|---|---|---|
| Filtro, sin sesión | `SecurityConfig.escribir` (entrada) | 401 | Ver `ARCHIVOS/01` | No |
| `@Valid` | `GlobalExceptionHandler.handleMethodArgumentNotValid` | 400 | `VALIDACION_FALLIDA` (solo nombres de campo) | No |
| Conversión | `tipoInvalido` | 400 | `SOLICITUD_INVALIDA` | No |
| `@PreAuthorize` | `denegado` | 403 | `ACCESO_DENEGADO` | No |
| Servicio | `negocio` | El de la excepción | El de la excepción, más `motivos` si los hay | No |
| JPA o PostgreSQL | `conflicto` | 409 | `CONFLICTO` | **No** (H-28) |
| Cualquier otro | `inesperado` | 500 | `ERROR_INTERNO` | Sí: tipo, primer marco y `correlacion` |
| Estándar de MVC | `handleExceptionInternal` | El original | `NO_ENCONTRADO` o `SOLICITUD_INVALIDA` | No |
| *Multipart* grande | `handleMaxUploadSizeExceededException` | 413 | `ARCHIVO_DEMASIADO_GRANDE` | No |

**Cuerpo común:** `ApiError(codigo, mensaje, timestamp, correlacion, motivos?)`. El frontend (`shared/api/http.ts`) lee `codigo` para traducir el mensaje.

## 21. Inicialización y guardias de arranque

Detalle: `ARCHIVOS/14_...` §0 y `ARCHIVOS/16_...`.

| Orden | Componente | Comprobación | Fallo |
|---|---|---|---|
| 1 | `MfaDisponibilidad` (constructor) | Claves MFA y SMTP según las banderas | Aborta |
| 2 | `GuardiaSmtpRelajado` y `GuardiaTotpLaboratorio` (constructores) | Una relajación SMTP solo en *loopback*; TOTP solo en `test` o en un `staging` autorizado | Aborta |
| 3 | `DiagnosticoClaveTotp` (constructor) | La continuidad de la clave en los dominios protegidos | Aborta |
| 4 | `VerificacionSmtp.afterSingletonsInstantiated` | `testConnection` contra el SMTP real | Deja de ofrecer el correo |
| 5 | Tomcat escucha | — | — |
| 6 | `PerfilTestGuard.run` (perfil `test`) | `current_database() = Incidesec_test` | Aborta (con el puerto ya abierto; H-35) |
| 7 | `BootstrapRunner.run` (si está encendido) | La lista fija de bases | Aborta |
| 8 | `DiagnosticoClaveTotp.run` | El recuento de factores con otra clave | Aviso |

El orden entre los `ApplicationRunner` (6–8) no está fijado con `@Order`: Spring Boot los ordena por `Ordered` o `@Order` y, si no lo hay, el orden no está garantizado (POR_VERIFICAR si importa: los tres son independientes).

## 22. Dependencias con Organizaciones y Plataforma

| Origen | Destino | Archivo y método | Dato | Motivo |
|---|---|---|---|---|
| `seguridad.entidad.Organizacion` | Tabla `organizaciones` (compartida con el módulo `organizaciones`) | `OrganizacionRepository` | `activa`, `deleted_at` y `dominio` | Login (`estaVigente`), bloqueo de administradores y *bootstrap* |
| `PoliticaAutenticacionService.zonaDe` | `organizaciones.repositorio.ConfiguracionOrganizacionRepository.findById` | — | La zona horaria | El vencimiento de la contraseña (flujo 17) |
| `organizaciones.servicio.ConfiguracionOrganizacionService` | `seguridad` | `OrganizacionRepository` y `AuditoriaService.registrarAtomico` | — | El módulo Organizaciones usa la entidad y la auditoría de Seguridad (H-02) |
| `incidentes.servicio.IncidenteService` | `seguridad` | `OrganizacionRepository` y `UsuarioRepository...` (`estaVigente`) | El responsable vigente | Asignación de incidentes |
| `plataforma.repositorio.PlataformaRepositorio` | Tablas `organizaciones`, `usuarios` y `eventos_auditoria` | SQL propio: `UPDATE organizaciones SET activa`, `INSERT INTO usuarios` | — | Alta y suspensión de organizaciones desde el plano de plataforma (H-06, H-18) |
| `plataforma.servicio.PlataformaService` | `seguridad.mfa` | `Totp`, `Base32` y `MfaCripto.cifrar` y `descifrar` | El secreto TOTP del superadministrador | El TOTP del plano de plataforma (H-33) |
| `plataforma.PlataformaConfig` | `MfaDisponibilidad.totp()` | — | — | La plataforma exige TOTP para arrancar |
| `SecurityConfig.filtros` | `plataforma.web.PlataformaSesionFilter` (opcional) | `ObjectProvider` | — | La sesión de plataforma en la misma cadena (H-01) |
| `notificaciones.servicio.CorreoAvisos` | `MfaMailer.capturaLocal()` y `SeguridadProperties.mfa().remitente()` | — | — | Reutiliza el SMTP saliente de MFA |
| Cinco módulos | `Dtos.PaginaResponse` | — | — | Paginación común (H-19) |

## 23. Relación con el frontend y PostgreSQL (mapa de cierre)

| Funcionalidad | Archivo del frontend | *Endpoint* | Servicio | Tablas |
|---|---|---|---|---|
| Login, `/me` y *logout* | `features/auth/api/authApi.ts` | `/api/auth/login`, `/me`, `/logout` | `AuthService` | `usuarios`, `organizaciones`, `sesiones`, `eventos_auditoria` |
| Verificar y reenviar MFA | `authApi.ts` | `/api/auth/mfa/verificar`, `/reenviar` | `MfaService` | `desafios_verificacion`, `factores_mfa`, `codigos_recuperacion_mfa` y `sesiones` |
| Gestión MFA propia | `features/mfa/api/mfaApi.ts` | `/api/auth/mfa/factores`, `/totp/*`, `/correo/*`, `/codigos-recuperacion/regenerar`, `/factores/{id}/revocar` | `MfaService` | Las mismas |
| Cambio de contraseña | `authApi.ts` | `/api/auth/password` | `CambioPasswordService` | `usuarios`, `historial_contrasenas` y `sesiones` |
| Política de autenticación | `features/seguridad/api/seguridadApi.ts` | `/api/seguridad/politica` | `PoliticaAutenticacionService` | `politicas_autenticacion` |
| Usuarios, roles, permisos y auditoría | `features/admin/api/adminApi.ts` | `/api/admin/**` (12 de 13; sin `GET /roles/{id}`) | `UsuarioAdminService`, `RolAdminService` y `AuditoriaConsultaService` | `usuarios`, `usuario_roles`, `roles`, `rol_permisos`, `permisos`, `sesiones`, `factores_mfa` y `eventos_auditoria` |

El frontend **nunca** ve el token (la *cookie* es `HttpOnly`) y envía `X-XSRF-TOKEN` en las peticiones no seguras (`CLAUDE.md`, «Frontend»).
