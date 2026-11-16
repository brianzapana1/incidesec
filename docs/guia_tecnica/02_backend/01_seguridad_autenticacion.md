# 02_backend / 01 — Seguridad y autenticación (paquete `seguridad`)

Ruta base del código: `backend/src/main/java/com/incidesec/backend/seguridad/`. Documento verificado contra el código el 2026-11-16. Donde el código y las guías previas difieran, manda el código (ver "Estado real").

Documentos relacionados: [00_INDICE](../00_INDICE.md) · [01_ARQUITECTURA_GENERAL](../01_ARQUITECTURA_GENERAL.md) · [04_SEGURIDAD](../04_SEGURIDAD.md) · [05_BASE_DE_DATOS](../05_BASE_DE_DATOS.md) · [02_organizaciones_plataforma_usuarios](02_organizaciones_plataforma_usuarios.md) · guía previa `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md`.

## 1. Propósito

Autenticar usuarios de una organización (MYPE/PYME), mantener su sesión, decidir qué puede hacer (RBAC por permisos), exigir un segundo factor cuando corresponde, limitar la fuerza bruta y dejar rastro auditable. Es el paquete del que dependen todos los demás módulos: `UsuarioAutenticado` y los permisos `PERM_*` salen de aquí.

## 2. Arquitectura

Monolito modular en capas, API REST sin estado de servidor HTTP (la "sesión" es una fila en BD, no una `HttpSession`: `SessionCreationPolicy.STATELESS`, `config/SecurityConfig.java:433`).

```mermaid
flowchart TD
    N[Navegador / frontend] -->|cookie HttpOnly + X-XSRF-TOKEN| F[SesionCookieFilter]
    F --> A[SesionAutenticador]
    A --> R[(sesiones, usuarios, organizaciones, permisos)]
    F --> AF[AuthorizationFilter + @PreAuthorize]
    AF --> C[Controladores web: AuthController, MfaController, AdminController, SeguridadController]
    C --> S[Servicios: AuthService, MfaService, UsuarioAdminService, ...]
    S --> RP[Repositorios JPA/JDBC]
    RP --> DB[(PostgreSQL)]
```

## 3. Estructura de carpetas

| Subpaquete | Contenido real |
|---|---|
| `config/` | `SecurityConfig`, `SeguridadProperties` |
| `seguridad/` (subpaquete) | `SesionCookieFilter`, `SesionAutenticador`, `SesionAuthentication`, `UsuarioAutenticado`, `SesionCookies`, `ProteccionCsrf`, `RotadorSesion` |
| `servicio/` | `AuthService`, `EmisorSesion`, `SesionService`, `TokenService`, `LimitadorLogin`, `CambioPasswordService`, `PoliticaAutenticacionService`, `PoliticaPassword`, `PoliticaVencimiento`, `AuditoriaService`, `AuditoriaConsultaService`, `UsuarioAdminService`, `RolAdminService`, `BootstrapService`, `BootstrapRunner`, `LimpiezaSesionesJob`, `PerfilTestGuard`, `ResultadoLogin` |
| `mfa/` | `MfaService`, `MfaCripto`, `Totp`, `Base32`, `MfaDisponibilidad`, `FactorMfa(+Repositorio)`, `Desafio`, `DesafioRepositorio`/`JdbcDesafioRepositorio`, `MfaMailer`/`SmtpMfaMailer`, `MfaEnvioException`, `GuardiaTotpLaboratorio`, `GuardiaSmtpRelajado`, `VerificacionSmtp`, `DiagnosticoClaveTotp` |
| `web/` y `web/dto/` | `AuthController`, `MfaController`, `AdminController`, `SeguridadController`, `GlobalExceptionHandler`, `ApiException`, `ApiError`, `Dtos` |
| `entidad/` | `Usuario`, `Organizacion`, `Rol`, `Permiso`, `Sesion`, `EventoAuditoria`, `HistorialContrasena`, `PoliticaAutenticacion`, `MarcaTiempo` |
| `repositorio/` | `UsuarioRepository`, `OrganizacionRepository`, `RolRepository`, `PermisoRepository`, `SesionRepository`, `EventoAuditoriaRepository`, `HistorialContrasenaRepository`, `PoliticaAutenticacionRepository` |
| raíz | `Permisos` (catálogo de permisos) |

Nota: el subpaquete `seguridad.seguridad` tiene ese nombre real (paquete `com.incidesec.backend.seguridad.seguridad`).

## 4. Archivos relevantes (formato por clase)

### 4.1 `SecurityConfig` — `config/SecurityConfig.java`
- **Responsabilidad**: define la cadena de filtros, reglas de autorización por ruta, `PasswordEncoder` (BCrypt) y CORS.
- **Métodos relevantes**: `filtros(...)` (cadena; `:422`), `decision(...)` (permite solo `SesionAuthentication` sin autoridades restringidas; `:458`), `passwordEncoder(...)` (`:465`), `cors(...)` (bean `corsConfigurationSource`, `:474`), `validarOrigenes(...)` (`:488`), `escribir(...)` (JSON de error uniforme; `:499`).
- **Entradas**: `SeguridadProperties`, `SesionAutenticador`, `SesionCookies`, `PlataformaSesionFilter` (opcional, vía `ObjectProvider`).
- **Salidas**: `SecurityFilterChain` con `@EnableMethodSecurity` (habilita `@PreAuthorize`).
- **Validaciones**: BCrypt con `bcryptStrength < 10` solo con perfil `test` (si no, el arranque falla); CORS solo orígenes `https://dominio` o `http://localhost|127.0.0.1`, sin comodines.
- **Seguridad**: `csrf` de Spring deshabilitado a propósito (lo sustituye `SesionCookieFilter`); `Referrer-Policy: no-referrer`; públicos solo `POST /api/auth/login`, `/api/auth/mfa/verificar`, `/api/auth/mfa/reenviar` y las rutas de plataforma/invitaciones; `/api/auth/me|logout|password` solo requieren estar autenticado; `/api/auth/mfa/totp/**`, `/correo/**`, `/factores` admiten la sesión restringida por MFA pero no la de contraseña pendiente; todo lo demás rechaza ambas sesiones restringidas.
- **Persistencia**: ninguna.
- **Dependencias**: Spring Security 6+, `SesionCookieFilter`.
- **Pruebas**: `SecurityConfigTest`, `SesionCookieIT`, `AuthIT`.
- **Estado**: implementado y probado.

### 4.2 `SeguridadProperties` — `config/SeguridadProperties.java`
- **Responsabilidad**: propiedades `incidesec.*` tipadas (record): `sesion` (inactividad 1800 s, TTL absoluto 480 min, retención 30 días, `bearerHabilitado`, `modoLocal`, cookie), `cors.origins`, `login` (5 intentos por cuenta+IP, 30 por cuenta global, 100 por IP+org, ventana 15 min, 10 000 claves, 100 filas de auditoría de fallos), `mfa` (TTL 10 min, 5 intentos, 3 reenvíos, 30 s entre reenvíos), `bootstrap`, `bcryptStrength` (12).
- **Validaciones**: el constructor de `Login` exige ≥ 1 en los máximos. `Mfa.toString` y `Bootstrap.toString` ocultan secretos.
- **Pruebas**: `SeguridadPropertiesTest`, `PropsTest`, `FugasDeSecretosTest`. **Estado**: implementado y probado.

### 4.3 `SesionCookieFilter` — `seguridad/SesionCookieFilter.java`
- **Responsabilidad**: filtro único que (1) comprueba Origin y token CSRF y (2) convierte la cookie de sesión en autenticación. Corre antes de `AuthorizationFilter`. No es `@Component` (lo instancia `SecurityConfig` para que Boot no lo registre dos veces).
- **Métodos**: `shouldNotFilter` (omite `/api/plataforma/` e `/api/invitaciones/`, que usan `PlataformaSesionFilter`), `doFilterInternal`.
- **Entradas**: petición HTTP; cookie `__Host-incidesec_sid` (o `incidesec_sid` en local), cabeceras `Origin`/`Referer`/`X-XSRF-TOKEN`; en laboratorio `Authorization: Bearer` o `X-Incidesec-Token-Mode: body`.
- **Salidas**: `SecurityContext` con `SesionAuthentication`, o 403 `ORIGEN_NO_PERMITIDO` / `CSRF_INVALIDO`.
- **Validaciones**: en métodos no seguros con cookie (y en login/MFA públicos) exige Origin en la lista blanca; con sesión, CSRF válido. En las rutas públicas ignora la sesión previa (una cookie caducada no impide volver a entrar). El modo laboratorio (Bearer) solo existe con `bearerHabilitado` (que exige perfil `test`).
- **Dependencias**: `SesionAutenticador`, `SesionCookies`, `ProteccionCsrf`, `TokenService`.
- **Pruebas**: `SesionCookieFilterTest`, `SesionCookieIT`, `SesionLaboratorioIT`. **Estado**: implementado y probado.

### 4.4 `SesionAutenticador` — `seguridad/SesionAutenticador.java`
- **Responsabilidad**: dado el token opaco, valida en BD en **cada petición** la sesión (hash, revocación, inactividad, techo absoluto), usuario y organización vigentes, y calcula las autoridades.
- **Método**: `autenticar(String token)` (`:285`).
- **Salida**: `Optional<SesionAuthentication>` con `UsuarioAutenticado(usuarioId, organizacionId, sesionId, correo, nombre)`.
- **Autoridades**: `PERM_<codigo>` por permiso vigente; si la contraseña está vencida o debe cambiarse, solo `CAMBIO_PASSWORD_PENDIENTE`; si la política exige MFA y no hay factor usable, solo `MFA_INSCRIPCION_PENDIENTE` (sin `PERM_*`: todo `@PreAuthorize` responde 403).
- **Persistencia**: lee `sesiones`, `usuarios`, `organizaciones`, permisos vía `UsuarioRepository.permisosDe`; renueva la ventana vía `SesionService.renovarSiHaceFalta`.
- **Pruebas**: `SesionAutenticadorTest`, `SesionesIT`, `InactividadRealIT`. **Estado**: implementado y probado.

### 4.5 `SesionCookies` — `seguridad/SesionCookies.java`
- **Responsabilidad**: emitir/leer/borrar la cookie de sesión (`HttpOnly`, `SameSite=Strict`, `Path=/`, sin `Domain`, `Secure` salvo modo local) y la cookie `XSRF-TOKEN` legible por JS; decidir si el token entra al cuerpo (`responder`).
- **Validaciones al arrancar** (`validar`): nombre válido, TTL e inactividad > 0, con `secure=true` el nombre debe empezar con `__Host-`, `secure=false` solo con `modo-local=true` y orígenes CORS locales, `bearer-habilitado` solo con perfil `test`.
- **Pruebas**: `SesionCookiesTest`, `SesionCookieIT`. **Estado**: implementado y probado.

### 4.6 `ProteccionCsrf` — `seguridad/ProteccionCsrf.java`
- Lógica pura. Token CSRF = `base64url(SHA-256("incidesec-csrf|" + tokenDeSesion))`: ligado a la sesión, se recalcula en servidor y se compara en tiempo constante (`MessageDigest.isEqual`). `origenPermitido` acepta `Origin` en la lista o, sin él, un `Referer` cuyo origen esté en la lista.
- Login y verificación MFA no tienen sesión previa: se protegen con Origin + cookie `SameSite=Strict`.
- **Pruebas**: `ProteccionCsrfTest`. **Estado**: implementado y probado.

### 4.7 `RotadorSesion` — `seguridad/RotadorSesion.java`
Rota el token de la sesión actual tras un evento sensible (cambio de contraseña) y publica las cookies nuevas; solo actúa si la petición se autenticó por cookie. Delegado en `SesionService.rotar`. Probado en `CambioPasswordIT`, `SesionesIT`.

### 4.8 `AuthService` — `servicio/AuthService.java`
- **Responsabilidad**: caso de uso de login/logout/perfil. **Sin `@Transactional` a propósito** en `login` (el camino de fallo no depende de una transacción reversible).
- **Métodos**: `login(LoginRequest, ip)` (`:62`), `auditarFallo` (acota filas `LOGIN_FALLIDO`), `logout` (revoca primero, audita después), `perfil` (`@Transactional(readOnly)`).
- **Validaciones**: tres cupos atómicos antes de BCrypt (IP+org, cuenta+IP, cuenta global); BCrypt se ejecuta siempre (hash ficticio si el usuario no existe) para igualar tiempos; un único error público `credencialesInvalidas` para organización inexistente, usuario inexistente, clave incorrecta o usuario inactivo.
- **Persistencia**: `organizaciones`, `usuarios`, `eventos_auditoria`.
- **Pruebas**: `AuthServiceTest`, `AuthIT`, `FuerzaBrutaIT`, `LoginRequestValidationTest`. **Estado**: implementado y probado.

### 4.9 `EmisorSesion` — `servicio/EmisorSesion.java`
Único punto que crea sesiones (login directo o tras superar el segundo factor). `emitir(Organizacion, Usuario)` bloquea la fila del usuario (`usuarios.bloquear`), comprueba que el hash de contraseña siga siendo el vigente (serializa contra `CambioPasswordService`), genera el token (`TokenService.generar`), guarda **solo su SHA-256** en `sesiones` y audita `LOGIN_EXITOSO`. Pruebas: `EmisorSesionTest`, `SesionConcurrenciaIT`.

### 4.10 `SesionService` — `servicio/SesionService.java`
Ciclo de vida: `techoAbsoluto` (creada + TTL), `expiracionInicial`, `renovarSiHaceFalta` (desliza la ventana de inactividad cuando queda menos de la mitad, sin pasar el techo), `rotar`, `revocar`, `revocarTodas`, `revocarOtras`, `limpiarVencidas` (solo sesiones; no toca auditoría). `LimpiezaSesionesJob` lo programa y está **apagado por defecto** (`incidesec.sesion.limpieza-activa=false`). Pruebas: `SesionServiceTest`, `SesionesIT`.

### 4.11 `TokenService` — `servicio/TokenService.java`
Token opaco: 32 bytes de `SecureRandom` en base64url (43 caracteres, nunca contiene `.`), `formaValida` (rechaza JWT antiguos sin tocar BD) y `hash` SHA-256 hex. Prueba: `TokenServiceTest`.

### 4.12 `LimitadorLogin` — `servicio/LimitadorLogin.java`
Limitador en **memoria de una instancia**, ventana fija. `reservar` (atómico con `ConcurrentHashMap.compute`), `reservarTodos` (todos o ninguno), `liberar`, `reiniciar`, tope `maxClaves` con descarte de la ventana de menos intentos. Limitación documentada en el código: el estado se pierde al reiniciar y no se comparte entre instancias. Respuesta: HTTP 429 `DEMASIADOS_INTENTOS` con `Retry-After`. Pruebas: `LimitadorLoginTest`, `FuerzaBrutaIT`.

### 4.13 `CambioPasswordService`, `PoliticaPassword`, `PoliticaVencimiento`, `PoliticaAutenticacionService`
- `CambioPasswordService.cambiar` (`:60`): cupo `pw:<usuario>`, transacción programática, bloqueo de fila, verifica la clave actual, valida política, impide reutilizar (la vigente siempre; los últimos N hashes si `bloquearReutilizacion`), guarda hash anterior en `historial_contrasenas`, revoca las demás sesiones y rota la cookie actual.
- `PoliticaPassword`: mínimo del sistema 15 caracteres (no relajable), máximo 72 **bytes** UTF-8 (BCrypt trunca; se rechaza en vez de truncar), rechazo de claves repetidas/obvias/que contengan el correo, más reglas de la organización (mayúsculas, minúsculas, números, símbolos). La lista de claves comunes es local y acotada (no consulta servicios externos).
- `PoliticaVencimiento`: rotación de contraseña en DIAS/MESES/ANIOS.
- `PoliticaAutenticacionService`: política por organización (`politicas_autenticacion`), `efectiva`, `obtener`, `actualizar`, `reautenticar` (contraseña reciente para operaciones sensibles), `estadoPassword`.
- Pruebas: `CambioPasswordIT`, `PoliticaPasswordTest`, `PoliticaVencimientoTest`, `SeguridadPoliticaIT`, `PoliticaPrivilegiosIT`, `ExigirCambioPasswordIT`.

### 4.14 `Permisos` — `Permisos.java`
Constantes de permiso + `CATALOGO` (código → descripción; `Map.ofEntries`). Las autoridades de Spring llevan el prefijo `PERM_`. Familias: usuarios, roles, auditoría, incidentes, riesgos, organización (`ORGANIZACION_CONFIGURAR`), evidencias, seguridad (`SEGURIDAD_LEER/CONFIGURAR`), fuentes, señales (`SENALES_LEER`, `_REVISAR`, `_ASOCIAR`, `_LEER_CONTENIDO`), agentes Wazuh (`AGENTES_LEER/SOLICITAR/APROBAR`) e IA (`IA_USAR`, `IA_DECIDIR`). Prueba de consistencia: `PermisosCatalogoTest`; efectos por módulo: `RbacModulosNuevosIT`. Los permisos `SEGURIDAD_*` no se conceden a ningún rol preexistente (comentario en `Permisos.java:35`).

### 4.15 Administración: `AdminController`, `UsuarioAdminService`, `RolAdminService`, `SeguridadController`
- Endpoints (`@PreAuthorize("hasAuthority('PERM_…')")`): `GET/POST /api/admin/usuarios`, `PATCH …/{id}/estado`, `POST …/{id}/exigir-cambio-password` y `…/restablecer-mfa` (USUARIOS_EDITAR **y** SEGURIDAD_CONFIGURAR + reautenticación), `PUT …/{id}/roles`, `GET/POST/PUT /api/admin/roles…`, `PUT /roles/{id}/permisos`, `GET /api/admin/permisos`, `GET /api/admin/auditoria` (AUDITORIA_LEER, paginado y filtrable); `GET/PUT /api/seguridad/politica`.
- Reglas en servicio: `organizaciones.bloquear(org)` serializa; no se desactiva a uno mismo (409); un administrador solo lo modifica otro administrador; no se puede dejar la organización sin administrador activo (`exigirOtroAdminActivo`); `exigirPuedeAsignar` impone un techo (no se otorga lo que el operador no tiene); usuario creado nace con `cambioPasswordObligatorio=true`.
- Pruebas: `AdminIT`, `RolesAuditoriaIT`, `UsuarioAdminServiceTest`, `RolAdminServiceTest`.

### 4.16 Auditoría: `AuditoriaService`, `AuditoriaConsultaService`, `EventoAuditoria`
- `registrar`: transacción **REQUIRES_NEW** (un rollback del llamador no borra el evento; si falla, queda un log `AUDITORIA_NO_PERSISTIDA` sin secretos). `registrarAtomico`: participa en la transacción del llamador (si falla, revierte todo; usado en operaciones administrativas). `registrarDetalle` y `registrarCambio` guardan detalle estructurado en `despues` (JSONB) con validación de caracteres para evitar inyección. El `motivo` solo admite `[A-Za-z0-9_,:. -]{1,300}`.
- `AuditoriaConsultaService.consultar` usa `NamedParameterJdbcTemplate` filtrado por la organización del actor.
- Tabla `eventos_auditoria` (append-only según comentarios del código). Pruebas: `AuditoriaServiceTest`, `AuditoriaBootstrapIT`.

### 4.17 Arranque y guardas: `BootstrapService`, `BootstrapRunner`, `PerfilTestGuard`
`BootstrapRunner` solo existe con `incidesec.bootstrap.enabled=true` y comprueba la base efectiva (permitidas `Incidesec_test` e `incidesec_staging`, comparadas con `equals`). `BootstrapService.ejecutar` es idempotente en una transacción y no modifica un administrador existente. `PerfilTestGuard` (perfil `test`) exige base `Incidesec_test`. Pruebas: `BootstrapRunnerTest`, `PerfilTestGuardTest`.

### 4.18 Subpaquete `mfa`
- **`MfaService`** (`mfa/MfaService.java`): `iniciarLogin` (`:145`, crea desafío; falla cerrado con 503 `MFA_FACTOR_NO_DISPONIBLE` si hay factor activo no utilizable), `verificar` (`:178`), `reenviar` (`:262`), `inscribirTotp`/`confirmarTotp`, `inscribirCorreo`/`confirmarCorreo`, `estado`, `regenerarCodigos`, `revocar`, `inscripcionRequerida`. Seguridad: respuestas uniformes para no enumerar desafíos; HMAC siempre calculado para igualar tiempos; límites por IP (`mfa:<ip>`), por usuario (`mfa:u:<id>`) y de creación de desafíos (`mfaini:<id>`); anti-reutilización TOTP (`registrarUsoTotp`, paso estrictamente mayor); código de recuperación de un solo uso; un cambio de contraseña posterior al desafío lo invalida (`PASSWORD_CAMBIADA`). Operaciones sensibles piden contraseña y código; fallan con 403 `SEGUNDO_FACTOR_INVALIDO` (nunca 401, para no cerrar la sesión).
- **`Totp`**: RFC 6238 (HMAC-SHA1, 6 dígitos, paso 30 s, ventana ±1), `nuevoSecreto` (20 bytes). **`Base32`**: formato para apps autenticadoras.
- **`MfaCripto`**: AES-256-GCM del secreto TOTP (nonce de 12 bytes, AAD = `factorId:usuarioId`); HMAC-SHA256 con `INCIDESEC_MFA_SECRET` para códigos de correo y de recuperación; 10 códigos de recuperación; versión de clave `v1:<huella>`.
- **`MfaDisponibilidad`**: única fuente de qué métodos existen por despliegue (`incidesec.seguridad.mfa.totp-disponible` / `correo-disponible`, ambos `false` por defecto en `application.properties`); si una bandera está activa y falta un requisito el arranque falla. Las dos claves deben ser válidas y distintas.
- **`GuardiaTotpLaboratorio`**: TOTP solo autorizado con perfil `test` (si no, falla el arranque). **`GuardiaSmtpRelajado`**: relajaciones TLS/autenticación solo contra loopback. **`VerificacionSmtp`**: comprueba conexión/TLS/autenticación SMTP real al arrancar sin enviar mensajes; si falla, deja de ofrecer el correo. **`DiagnosticoClaveTotp`**: advierte (o aborta para dominios de continuidad de laboratorio) si hay factores cifrados con otra clave.
- **`SmtpMfaMailer`** (`MfaMailer`): envío por `JavaMailSender`; el código no se registra en logs; `capturaLocal()` indica SMTP loopback.
- **`MfaController`** (`/api/auth/mfa`): `POST /verificar` y `/reenviar` públicos; `GET /factores`, `POST /totp/inscribir|confirmar`, `/correo/inscribir|confirmar`, `/codigos-recuperacion/regenerar`, `/factores/{id}/revocar` autenticados. Sin lógica: delega en `MfaService`.
- **Persistencia**: `factores_mfa`, `codigos_recuperacion_mfa`, `desafios_verificacion`.
- **Pruebas**: `TotpTest`, `MfaCriptoTest`, `MfaCriptoVersionTest`, `MfaDisponibilidadTest`, `GuardiaTotpLaboratorioTest`, `GuardiaSmtpRelajadoTest`, `VerificacionSmtpTest`, `DiagnosticoClaveTotpTest`, `SmtpMfaMailerTest`, `ConfiguracionMfaSeguraTest`; integración `MfaFuncionalIT`, `MfaDisponibilidadIT`, `MfaSmtpCaidoIT`, `MailpitRealIT`.
- **Estado**: implementado y probado en laboratorio. Por defecto **apagado**; TOTP solo con perfil `test` (la guardia lo impide fuera de laboratorio). Su habilitación en producción no está decidida (ver Próximos pasos).

### 4.19 Entidades y repositorios
`Usuario` (`usuarios`), `Organizacion` (`organizaciones`), `Rol` (`roles`), `Permiso` (`permisos`), `Sesion` (`sesiones`), `EventoAuditoria` (`eventos_auditoria`), `HistorialContrasena` (`historial_contrasenas`), `PoliticaAutenticacion` (`politicas_autenticacion`). Los repositorios incluyen consultas nativas con `organizacion_id` explícito (p. ej. `usuarios.rolesDe(org, usuario)`, `permisosDe`, `bloquear(id, org)`); las entidades nunca salen por la API (se mapean a records en `web/dto/Dtos`).

### 4.20 Errores: `GlobalExceptionHandler`, `ApiException`, `ApiError`
Respuesta uniforme `{codigo, mensaje, timestamp, correlacion}`; sin trazas ni SQL. `ApiException.noEncontrado(que)` devuelve 404 `NO_ENCONTRADO`. Prueba: `FugasDeSecretosTest`.

## 5. Responsabilidades (resumen)

| Pregunta | Quién responde |
|---|---|
| ¿La petición es de un origen permitido y tiene CSRF? | `SesionCookieFilter` + `ProteccionCsrf` |
| ¿La sesión es válida y qué permisos tiene? | `SesionAutenticador` |
| ¿Puede ejecutar esta operación? | `@PreAuthorize` en el controlador + `SecurityConfig` |
| ¿Credenciales y bloqueo? | `AuthService` + `LimitadorLogin` |
| ¿Segundo factor? | `MfaService` |
| ¿Quién crea sesiones? | solo `EmisorSesion` |

## 6. Flujo entre clases — login completo

```mermaid
sequenceDiagram
    autonumber
    participant B as Navegador
    participant F as SesionCookieFilter
    participant SC as SecurityConfig (authorizeHttpRequests)
    participant AC as AuthController
    participant AS as AuthService
    participant L as LimitadorLogin
    participant OR as OrganizacionRepository
    participant UR as UsuarioRepository
    participant PE as PasswordEncoder (BCrypt)
    participant AU as AuditoriaService
    participant M as MfaService
    participant E as EmisorSesion
    participant SR as SesionRepository
    participant CK as SesionCookies
    B->>F: POST /api/auth/login {dominio, correo, password} + Origin
    F->>F: ruta pública: valida Origin; ignora cookie previa
    F->>SC: continúa (permitAll)
    SC->>AC: login(LoginRequest, HttpServletRequest, modo)
    AC->>AS: login(req, getRemoteAddr())
    AS->>OR: buscarPorDominio(dominio en minúsculas)
    AS->>L: reservarTodos(IP+org, cuenta+IP, cuenta global)
    alt cupo agotado
        L-->>AS: segundos de espera
        AS-->>B: 429 DEMASIADOS_INTENTOS (Retry-After)
    end
    AS->>UR: buscarPorCorreo(orgId, correo)
    AS->>PE: matches(password, hash o hash ficticio)
    alt org/usuario/clave/estado inválidos
        AS->>AU: registrar LOGIN_FALLIDO (acotado)
        AS-->>B: 401 credenciales inválidas (mensaje único)
    end
    AS->>L: reiniciar/liberar cupos
    AS->>M: iniciarLogin(org, usuario)
    alt factor MFA usable
        M-->>AS: LoginResponse.requiereMfa(desafioId, tipo)
        AS-->>AC: ResultadoLogin.sinSesion
        AC-->>B: 200 {requiereMfa} (sin cookie)
        B->>M: POST /api/auth/mfa/verificar (MfaController) -> MfaService.verificar
        M->>E: emitir(org, usuario)
    else sin factor
        AS->>E: emitir(org, usuario)
    end
    E->>UR: bloquear(usuarioId, orgId) y compara hash vigente
    E->>SR: save(Sesion con SHA-256 del token)
    E->>AU: registrar LOGIN_EXITOSO
    E-->>AC: ResultadoLogin(token, ttl)
    AC->>CK: responder -> Set-Cookie sesión (HttpOnly) + XSRF-TOKEN
    CK-->>B: 200 LoginResponse (token solo en modo laboratorio)
```

Explicación: el filtro no autentica la ruta pública; `AuthController` solo delega. `AuthService` reserva cupos antes del costoso BCrypt, compara siempre un hash y responde un único error. Si hay factor usable no se emite sesión: solo un desafío (`desafios_verificacion`); la sesión nace después, en `EmisorSesion`, tras `MfaService.verificar`. El token jamás se guarda ni se devuelve en claro salvo la cookie (y el cuerpo solo en laboratorio).

**Lista exacta**: `AuthController` → `LoginRequest` (DTO, validado con `@Valid`) → `AuthService` → `OrganizacionRepository`/`UsuarioRepository` → tablas `organizaciones`, `usuarios`; → `MfaService` → `FactorMfaRepositorio` (`factores_mfa`), `DesafioRepositorio` (`desafios_verificacion`); → `EmisorSesion` → `SesionRepository` (`sesiones`); → `AuditoriaService` → `EventoAuditoriaRepository` (`eventos_auditoria`).

### Flujo de una petición autenticada

```mermaid
flowchart TD
    A[Petición con cookie] --> B[SesionCookieFilter: Origin y CSRF]
    B --> C[SesionAutenticador.autenticar]
    C --> D{sesión, usuario y organización vigentes?}
    D -- no --> E[anónimo: 401 NO_AUTENTICADO]
    D -- sí --> F[renovarSiHaceFalta + autoridades PERM_*]
    F --> G["@PreAuthorize en controlador"]
    G -- sin permiso --> H[403 ACCESO_DENEGADO]
    G -- con permiso --> I[Servicio usa actor.organizacionId]
```

## 7. Flujo de datos

Entrada: DTO `record` con Bean Validation. Salida: DTO `record` (nunca entidades). La organización efectiva viene de `UsuarioAutenticado.organizacionId()`, nunca del cliente; los servicios filtran por ella y un recurso de otra organización responde 404 (`ApiException.noEncontrado`). Detalle de aislamiento en [02_organizaciones_plataforma_usuarios](02_organizaciones_plataforma_usuarios.md).

## 8. Dependencias

Spring Security (filtros, `@PreAuthorize`, BCrypt), Spring Data JPA y `JdbcTemplate`, Spring Mail (`JavaMailSender`, solo OTP por correo), Jackson (`tools.jackson`) en auditoría, JDK `javax.crypto` (AES-GCM, HMAC), PostgreSQL. Sin librerías TOTP externas: `Totp` es propio.

## 9. Validaciones

Login: `dominio` u `organizacionId` exactamente uno (`@AssertTrue`), correo ≤ 320, contraseña ≤ 128, sin NUL (`LoginRequestValidationTest`). Verificación MFA: `\d{6}` o código de recuperación `XXXXX-XXXXX`. Contraseñas: ver 4.13. Origen CORS y combinaciones de cookie: se valida al arrancar y se rechaza el arranque ante configuración peligrosa.

## 10. Seguridad (puntos verificados en código)

- Sesión opaca: el servidor guarda solo SHA-256; el frontend no ve el token.
- Cookie `__Host-` con `Secure`, `HttpOnly`, `SameSite=Strict` (salvo modo local).
- CSRF ligado a sesión (doble envío) + Origin.
- Rotación de token al cambiar contraseña; revocación de otras sesiones.
- Fuerza bruta: tres cupos atómicos; respuesta 429.
- Mismo mensaje y tiempo de respuesta para usuario inexistente.
- Auditoría de fallos acotada para no llenar `eventos_auditoria`.
- Secretos MFA solo por variable de entorno; `toString` de records sensibles enmascarado.
- Falla cerrado: un usuario con factor activo no utilizable no entra solo con contraseña.

## 11. Persistencia

Tablas: `organizaciones`, `usuarios`, `roles`, `permisos`, `usuario_roles`, `rol_permisos`, `sesiones`, `eventos_auditoria`, `historial_contrasenas`, `politicas_autenticacion`, `factores_mfa`, `codigos_recuperacion_mfa`, `desafios_verificacion`. `ddl-auto=validate`; el esquema lo gobierna la línea base (ver [05_BASE_DE_DATOS](../05_BASE_DE_DATOS.md)).

## 12. Pruebas

Unitarias (`*Test`, sin PostgreSQL): `AuthServiceTest`, `EmisorSesionTest`, `SesionServiceTest`, `SesionAutenticadorTest`, `SesionCookieFilterTest`, `SesionCookiesTest`, `ProteccionCsrfTest`, `TokenServiceTest`, `LimitadorLoginTest`, `PoliticaPasswordTest`, `PoliticaVencimientoTest`, `AuditoriaServiceTest`, `UsuarioAdminServiceTest`, `RolAdminServiceTest`, `SecurityConfigTest`, `SeguridadPropertiesTest`, `PermisosCatalogoTest`, `TotpTest`, `MfaCriptoTest` y las demás de `mfa/`. Integración (`*IT`, contra `Incidesec_test`): `AuthIT`, `FuerzaBrutaIT`, `SesionesIT`, `SesionCookieIT`, `SesionHttpRealIT`, `SesionLaboratorioIT`, `SesionConcurrenciaIT`, `InactividadRealIT`, `CambioPasswordIT`, `ExigirCambioPasswordIT`, `AdminIT`, `RolesAuditoriaIT`, `RbacModulosNuevosIT`, `SeguridadPoliticaIT`, `PoliticaPrivilegiosIT`, `AuditoriaBootstrapIT`, `MfaFuncionalIT`, `MfaDisponibilidadIT`, `MfaSmtpCaidoIT`, `MailpitRealIT`. No se ejecutaron pruebas al redactar este documento: la existencia de los archivos no prueba que pasen; consúltese el último informe en `docs/pruebas/`.

## 13. Estado real

- Implementado y con pruebas: login por dominio/UUID, sesión opaca, cookie, CSRF, RBAC, políticas de contraseña, cambio y expiración, auditoría, administración de usuarios/roles.
- Implementado y probado solo en laboratorio: MFA TOTP y OTP por correo (apagado por defecto; `GuardiaTotpLaboratorio` impide TOTP fuera del perfil `test`).
- Validado: no se asevera aquí; la validación académica (usabilidad, regresión) se registra en `docs/pruebas/`.
- Discrepancias detectadas: (a) `CLAUDE.md` dice que el paquete `mfa` está "apagado": coincide con los valores por defecto. (b) `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md` existe, pero no se contrastó línea a línea con este documento; el código manda. (c) La clase `Organizacion` de `seguridad.entidad` convive con el paquete `organizaciones` (que solo contiene configuración); la entidad de organización vive en `seguridad`.

## 14. Limitaciones

- `LimitadorLogin` es en memoria y por instancia (no sirve tal cual con varias réplicas).
- La IP es solo `getRemoteAddr()`: `X-Forwarded-For` se ignora; tras un proxy habrá que configurar uno de confianza.
- Lista de contraseñas comunes local y corta.
- Sin recuperación de contraseña por autoservicio (el administrador exige el cambio; el restablecimiento de MFA de administradores es procedimiento externo a la API).
- MFA no habilitado fuera de laboratorio.

## 15. Próximos pasos

Decidir y documentar la habilitación de MFA en producción (reemplazando `GuardiaTotpLaboratorio` con su prueba, no saltándola); limitador compartido si hay más de una instancia; proxy de confianza para la IP real; lista de contraseñas comprometidas con k-anonimato.
