# 01_SEGURIDAD — Mapa del módulo

Paquete real: `backend/src/main/java/com/incidesec/backend/seguridad/`.

**Fuente de los datos:** lectura directa del código el 2026-11-19 (HEAD `2fd509b`), sin ejecutar pruebas. El paquete tiene 70 archivos `.java` y 5 777 líneas.

**Documentos hermanos:**
- `01_INVENTARIO_Y_RESPONSABILIDADES.md`
- `02_MAPA_DE_DEPENDENCIAS.md`
- `03_FLUJOS_COMPLETOS.md`
- `04_GLOSARIO_SEGURIDAD.md`
- `05_PREGUNTAS_DE_DEFENSA.md`
- `ARCHIVOS/`: la explicación por método (plantilla A–J) de los 70 archivos. Cobertura: **464/464** métodos (100 %), verificada con `javap` el 2026-11-20 (`06_INDICE_METODOS_Y_COBERTURA.md` §1):
  - `01_SECURITYCONFIG_FILTRO_Y_CSRF.md`, `02_TOKEN_AUTENTICADOR_Y_SESION.md`, `03_DTOS_AUTENTICACION.md` y `04_AUTHCONTROLLER_Y_AUTHSERVICE.md` (lotes 1 y 2);
  - `05_EMISION_ROTACION_Y_LIMITADOR.md`, `06_PERSISTENCIA_SESION_Y_USUARIO.md` y `07_SEGURIDADPROPERTIES.md` (lote 3);
  - `08_POLITICA_AUTENTICACION.md` y `09_CAMBIO_PASSWORD_E_HISTORIAL.md` (lote 4);
  - `10_ERRORES_Y_AUDITORIA.md`, `11_RBAC_ENTIDADES_Y_REPOSITORIOS.md`, `12_ADMINISTRACION_USUARIOS_Y_ROLES.md`, `13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md`, `14_MFA_DISPONIBILIDAD_Y_CORREO.md`, `15_MFA_SERVICIO_Y_CONTROLADOR.md`, `16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md` y `17_DTOS_ADMIN_MFA_AUDITORIA.md` (lote 5).
- `06_INDICE_METODOS_Y_COBERTURA.md`

Los términos en **negrita** se definen en `04_GLOSARIO_SEGURIDAD.md`.

---

## 1. ¿Qué es el módulo Seguridad?

Es el paquete Java del monolito que decide **quién** hace una petición y **qué** puede hacer. También guarda el rastro de lo que se hizo. No es un servicio aparte: corre en el mismo proceso (un solo JAR) que incidentes, riesgos o integraciones.

Funciona como una pieza de **Spring Security**. Aporta una **SecurityFilterChain** propia, un filtro que convierte una cookie en identidad y la configuración de **CORS**. También aporta el **RBAC** por permisos, el segundo factor (**MFA**), las políticas de contraseña y la auditoría.

## 2. ¿Para qué existe en IncideSec?

IncideSec guarda incidentes de seguridad de varias organizaciones (MYPES y PYMES) en la misma base. Sin este módulo:
- cualquiera podría leer los incidentes de otra organización;
- no habría forma de revocar un acceso;
- no quedaría constancia de quién cambió qué.

`CLAUDE.md` (sección «Seguridad») exige:
- aislamiento entre organizaciones;
- autenticación y autorización en el backend;
- permisos por recurso;
- auditoría;
- no exponer secretos.

Este paquete implementa la mayoría de esos requisitos.

## 3. ¿Qué problemas de seguridad resuelve?

| Problema | Mecanismo real | Clase principal |
|---|---|---|
| Suplantación (robo de identidad) | Contraseña **BCrypt** y segundo factor opcional (TOTP u OTP por correo) | `AuthService`, `MfaService` |
| Robo del token desde JavaScript (XSS) | Token en una **cookie HttpOnly**; el frontend nunca lo ve | `SesionCookies` |
| Robo del token desde la base | En la base solo se guarda el **hash** SHA-256 del token | `TokenService.hash`, `Sesion.tokenHash` |
| Falsificación de peticiones desde otro sitio (**CSRF**) | Verificación de `Origin`/`Referer` y token CSRF ligado a la sesión | `SesionCookieFilter`, `ProteccionCsrf` |
| Lectura de la API desde orígenes no autorizados | CORS con lista blanca exacta; arranque fallido si la configuración es peligrosa | `SecurityConfig.cors`, `validarOrigenes` |
| Fuerza bruta y rociado de contraseñas | Tres cupos atómicos por ventana (IP+organización, cuenta+IP y cuenta global) | `LimitadorLogin`, `AuthService.login` |
| Enumeración de usuarios | Mismo error `CREDENCIALES_INVALIDAS` y comparación BCrypt aunque el usuario no exista | `AuthService` (`hashFicticio`) |
| Sesión eterna o abandonada | Inactividad deslizante (1800 s) y techo absoluto (480 min) | `SesionService` |
| Acceso tras retirar permisos o desactivar la cuenta | Revalidación en la base **en cada petición** | `SesionAutenticador.autenticar` |
| Fijación de sesión tras eventos sensibles | Rotación del identificador (compare-and-set) | `RotadorSesion`, `SesionService.rotar` |
| Escalada de privilegios entre administradores | Techo de permisos, rol ADMIN inmutable y nunca dejar a la organización sin administrador | `RolAdminService`, `UsuarioAdminService` |
| Acceso a datos de otra organización | La organización sale de la sesión (`UsuarioAutenticado.organizacionId`), nunca del cliente | `UsuarioAutenticado` y todos los servicios |
| Fuga de detalles internos en los errores | Respuestas uniformes sin trazas ni valores recibidos | `GlobalExceptionHandler` |
| Falta de trazabilidad | Tabla `eventos_auditoria` de solo inserción (un trigger impide modificar o borrar) | `AuditoriaService`, `EventoAuditoria` |
| Configuración insegura por descuido | Guardas que impiden el arranque | `SesionCookies.validar`, `SecurityConfig.passwordEncoder`, `PerfilTestGuard`, `GuardiaSmtpRelajado`, `GuardiaTotpLaboratorio`, `MfaDisponibilidad` |

## 4. Responsabilidades que contiene (subáreas reales)

Las subáreas se derivan de las carpetas y clases existentes; no se inventó ningún paquete.

| Subárea | Clases reales (carpeta) | Notas |
|---|---|---|
| Configuración de Spring Security | `config/SecurityConfig`, `config/SeguridadProperties` | Una `SecurityFilterChain` sin `securityMatcher`: cubre todo lo que no capture otra cadena. |
| Autenticación por sesión (filtro) | `seguridad/SesionCookieFilter`, `seguridad/SesionAutenticador`, `seguridad/SesionAuthentication`, `seguridad/UsuarioAutenticado` | La subcarpeta se llama `seguridad` dentro del paquete `seguridad`. |
| Sesiones y cookies | `seguridad/SesionCookies`, `seguridad/RotadorSesion`, `servicio/TokenService`, `servicio/SesionService`, `servicio/EmisorSesion`, `servicio/LimpiezaSesionesJob`, `entidad/Sesion`, `repositorio/SesionRepository` | |
| CSRF y CORS | `seguridad/ProteccionCsrf`, `SecurityConfig.cors` | El CSRF de Spring está deshabilitado y lo reemplaza un mecanismo propio (D100). |
| Login | `web/AuthController`, `servicio/AuthService`, `servicio/ResultadoLogin`, `web/dto/Dtos` (`LoginRequest`, `LoginResponse`, `PerfilResponse`) | |
| Limitación de intentos (rate limiting) | `servicio/LimitadorLogin` | Solo en memoria de una instancia. También lo usan MFA, cambio de contraseña y `plataforma`. |
| Autorización RBAC y permisos efectivos | `Permisos` (raíz), `entidad/Permiso`, `entidad/Rol`, `repositorio/PermisoRepository`, `repositorio/RolRepository`, `UsuarioRepository.permisosDe`, `@PreAuthorize` en los controladores | 37 constantes en `Permisos.java`. |
| Administración de usuarios y roles | `web/AdminController`, `servicio/UsuarioAdminService`, `servicio/RolAdminService` | 13 endpoints `/api/admin`. |
| MFA TOTP | `mfa/Totp`, `mfa/Base32`, `mfa/MfaCripto`, `mfa/FactorMfa`, `mfa/FactorMfaRepositorio`, `mfa/MfaService`, `web/MfaController` | Apagado por defecto (`totp-disponible=false`). |
| MFA OTP por correo | `mfa/Desafio`, `mfa/DesafioRepositorio`, `mfa/JdbcDesafioRepositorio`, `mfa/MfaMailer`, `mfa/SmtpMfaMailer`, `mfa/MfaEnvioException`, `mfa/VerificacionSmtp` | Apagado por defecto (`correo-disponible=false`). D103 lo considera el factor más débil. |
| Disponibilidad y guardas de MFA | `mfa/MfaDisponibilidad`, `mfa/GuardiaTotpLaboratorio`, `mfa/GuardiaSmtpRelajado`, `mfa/DiagnosticoClaveTotp` | Se ejecutan al arrancar. |
| Contraseñas y políticas de autenticación | `servicio/CambioPasswordService`, `servicio/PoliticaAutenticacionService`, `servicio/PoliticaPassword`, `servicio/PoliticaVencimiento`, `entidad/PoliticaAutenticacion`, `entidad/HistorialContrasena`, `repositorio/PoliticaAutenticacionRepository`, `repositorio/HistorialContrasenaRepository`, `web/SeguridadController` | |
| Recuperación de contraseña | **No existe** un flujo de autoservicio («olvidé mi contraseña»); la búsqueda en `backend/src/main` y `frontend/src` no lo encontró. Existen tres mecanismos: el cambio de la propia contraseña, «exigir cambio» por un administrador (D104) y los códigos de recuperación del **MFA**. | Ver `03_FLUJOS_COMPLETOS.md` §8. |
| Auditoría | `servicio/AuditoriaService`, `servicio/AuditoriaConsultaService`, `entidad/EventoAuditoria`, `entidad/MarcaTiempo`, `repositorio/EventoAuditoriaRepository` | `AuditoriaService` lo usan 30 clases (grep). |
| Errores HTTP uniformes | `web/ApiException`, `web/ApiError`, `web/GlobalExceptionHandler` | Transversal: `ApiException` aparece en 46 archivos. |
| Arranque controlado (bootstrap) | `servicio/BootstrapRunner`, `servicio/BootstrapService`, `servicio/PerfilTestGuard` | Solo con `incidesec.bootstrap.enabled=true` y una base permitida. |
| Organización como identidad | `entidad/Organizacion`, `repositorio/OrganizacionRepository` | La entidad de la tabla `organizaciones` vive en `seguridad`, no en `organizaciones` (§6). |

Las **invitaciones y activaciones** no están en este paquete: viven en `plataforma` (`InvitacionService`) y reutilizan `LimitadorLogin`, `PoliticaPassword` y `ApiException`.

## 5. Responsabilidades que pertenecen a otros módulos

| Responsabilidad | Módulo real | Relación con Seguridad |
|---|---|---|
| Sesión del superadministrador de plataforma | `plataforma` (`PlataformaSesionFilter`, tabla `sesiones_plataforma`) | `SecurityConfig` añade ese filtro si existe; `SesionCookieFilter.shouldNotFilter` excluye `/api/plataforma/` e `/api/invitaciones/`. |
| Autenticación del gateway y de Wazuh (claves API) | `integraciones` (`ColectorSecurityConfig`, `AutenticadorColector`) | Es **otra** `SecurityFilterChain` con `@Order(1)` y `securityMatcher("/api/ingesta/**")`; reutiliza `SecurityConfig.escribir`. |
| Configuración visible de la organización (nombre, colores, logotipo, zona horaria) | `organizaciones` (`ConfiguracionOrganizacionService`) | Seguridad lee la zona horaria (`PoliticaAutenticacionService.zonaDe`). |
| Reglas de negocio de incidentes, evidencias, riesgos… | Sus módulos | Reciben `UsuarioAutenticado` y lanzan `ApiException`; cada controlador declara su `@PreAuthorize`. |
| Interfaz de login, MFA y administración | `frontend/src/features/{auth,mfa,admin,seguridad,cuenta}` | Consume `/api/auth`, `/api/auth/mfa`, `/api/admin` y `/api/seguridad`. |

## 6. ¿Dónde empieza y dónde termina su responsabilidad?

- **Empieza** cuando una petición HTTP entra a la cadena de Spring Security y no la capturó la cadena del colector (`/api/ingesta/**`). `SesionCookieFilter` corre antes de `AuthorizationFilter`.
- **Termina** cuando:
  - Spring decide si la petición llega al controlador (`authorizeHttpRequests` y `@PreAuthorize`);
  - el controlador de destino recibe un `UsuarioAutenticado` con la organización ya fijada.

  A partir de ahí la lógica pertenece al módulo de destino. Seguridad vuelve a intervenir solo si ese módulo la llama: para auditar, lanzar un `ApiException` o comprobar la política de contraseña.
- **Límite difuso** (hallazgo, no corregido):
  - `seguridad` contiene la entidad `Organizacion` y su repositorio, que otros módulos usan.
  - También contiene el manejador global de errores de todo el monolito (`GlobalExceptionHandler`).
  - Por eso es a la vez «módulo de seguridad» y «núcleo compartido».

## 7. Componentes reales (vista por capas)

```mermaid
flowchart TB
    subgraph web["web/ (controladores, DTO y errores)"]
        AC[AuthController /api/auth]
        MC[MfaController /api/auth/mfa]
        ADC[AdminController /api/admin]
        SC[SeguridadController /api/seguridad]
        GEH[GlobalExceptionHandler]
        DTO[dto/Dtos]
    end
    subgraph filtro["seguridad/ (filtro e identidad)"]
        SCF[SesionCookieFilter]
        SA[SesionAutenticador]
        SAU[SesionAuthentication]
        UA[UsuarioAutenticado]
        CK[SesionCookies]
        CSRF[ProteccionCsrf]
        ROT[RotadorSesion]
    end
    subgraph servicio["servicio/"]
        AS[AuthService]
        ES[EmisorSesion]
        SS[SesionService]
        TS[TokenService]
        LL[LimitadorLogin]
        PAS[PoliticaAutenticacionService]
        CPS[CambioPasswordService]
        UAS[UsuarioAdminService]
        RAS[RolAdminService]
        AUD[AuditoriaService]
    end
    subgraph mfa["mfa/"]
        MS[MfaService]
        MCR[MfaCripto]
        TOTP[Totp]
        FMR[FactorMfaRepositorio JDBC]
        JDR[JdbcDesafioRepositorio JDBC]
    end
    subgraph repo["repositorio/ y entidad/ (JPA)"]
        SR[SesionRepository]
        UR[UsuarioRepository]
        OR[OrganizacionRepository]
    end
    CFG[config/SecurityConfig] --> SCF
    SCF --> CSRF
    SCF --> CK
    SCF --> SA
    SA --> SR
    SA --> UR
    SA --> OR
    SA --> SS
    SA --> PAS
    SA --> MS
    AC --> AS
    AC --> CPS
    AC --> CK
    AS --> LL
    AS --> MS
    AS --> ES
    AS --> AUD
    ES --> SR
    ES --> UR
    MS --> ES
    MS --> FMR
    MS --> JDR
    MS --> ROT
    CPS --> ROT
    ROT --> SS
    ROT --> CK
    SS --> SR
    DB[(PostgreSQL)]
    SR --> DB
    UR --> DB
    OR --> DB
    FMR --> DB
    JDR --> DB
    AUD --> DB
```

Las aristas salen de los constructores e imports leídos. Por legibilidad se omitieron `TokenService` (lo usan `SesionCookieFilter`, `SesionAutenticador`, `AuthService`, `EmisorSesion` y `SesionService`), `MfaDisponibilidad` y los demás repositorios. La lista completa está en `02_MAPA_DE_DEPENDENCIAS.md`.

## 8. Puntos de entrada

| Tipo | Punto de entrada | Detalle |
|---|---|---|
| Filtro HTTP | `SesionCookieFilter.doFilterInternal` | Toda petición `/api/**` salvo `/api/plataforma/`, `/api/invitaciones/` y `/api/ingesta/**` (otra cadena). |
| REST | `AuthController` | `POST /api/auth/login`, `GET /api/auth/me`, `POST /api/auth/logout`, `POST /api/auth/password` |
| REST | `MfaController` | 9 rutas bajo `/api/auth/mfa`: `verificar`, `reenviar`, `factores`, `totp/inscribir`, `totp/confirmar`, `correo/inscribir`, `correo/confirmar`, `codigos-recuperacion/regenerar` y `factores/{id}/revocar` |
| REST | `AdminController` | 13 rutas bajo `/api/admin`: usuarios, roles, permisos y auditoría |
| REST | `SeguridadController` | `GET` y `PUT /api/seguridad/politica` |
| Arranque (`ApplicationRunner`) | `BootstrapRunner`, `PerfilTestGuard`, `DiagnosticoClaveTotp` | Se ejecutan al iniciar la aplicación. |
| Arranque (constructor o `SmartInitializingSingleton`) | `SesionCookies` (valida propiedades), `SecurityConfig.passwordEncoder` y `cors`, `MfaDisponibilidad`, `GuardiaSmtpRelajado`, `GuardiaTotpLaboratorio`, `VerificacionSmtp` | Si una configuración es inválida, el arranque falla. |
| Tarea programada | `LimpiezaSesionesJob.limpiar` (cron `0 30 3 * * *`) | Solo con `incidesec.sesion.limpieza-activa=true`; `application-staging.properties` lo activa. |

## 9. ¿Cómo participa en una solicitud HTTP?

```mermaid
sequenceDiagram
    autonumber
    participant N as Navegador (React)
    participant T as Tomcat
    participant C as Cadena Spring Security (SecurityConfig.filtros)
    participant F as SesionCookieFilter
    participant A as SesionAutenticador
    participant Z as AuthorizationFilter
    participant K as Controlador + @PreAuthorize
    participant DB as PostgreSQL
    N->>T: PATCH /api/incidentes/{id} con cookie __Host-incidesec_sid, Origin y X-XSRF-TOKEN
    T->>C: no coincide con /api/ingesta/** (cadena @Order(1)), entra la cadena general
    C->>F: doFilterInternal (antes de AuthorizationFilter)
    F->>F: metodo no seguro y hay cookie: Origin en lista blanca y CSRF valido
    F->>A: autenticar(token)
    A->>DB: sesiones por token_hash, usuarios, organizaciones, politica, factores y permisos
    A-->>F: SesionAuthentication(UsuarioAutenticado, PERM_*)
    F->>F: SecurityContextHolder con la autenticacion
    F->>Z: chain.doFilter
    Z->>Z: anyRequest: SesionAuthentication sin autoridades restringidas
    Z->>K: invoca el metodo
    K->>K: @PreAuthorize hasAuthority('PERM_...')
    K-->>N: 200 / 403 ACCESO_DENEGADO / 404
```

Respuestas que produce el propio módulo, sin llegar al controlador:

| Respuesta | Código | Quién la emite |
|---|---|---|
| Origen no autorizado | 403 `ORIGEN_NO_PERMITIDO` | `SesionCookieFilter` |
| Token CSRF ausente o incorrecto | 403 `CSRF_INVALIDO` | `SesionCookieFilter` |
| Sin sesión válida | 401 `NO_AUTENTICADO` | `AuthenticationEntryPoint` de `SecurityConfig` |
| Sin permiso | 403 `ACCESO_DENEGADO` | `AccessDeniedHandler`; desde un `@PreAuthorize`, `GlobalExceptionHandler.denegado` |

## 10. ¿Cómo funciona una sesión autenticada?

1. **Emisión** (`EmisorSesion.emitir`):
   - genera 32 bytes aleatorios en **base64url** (43 caracteres) y los entrega en la cookie;
   - guarda en `sesiones.token_hash` solo el SHA-256 hexadecimal;
   - fija `expira_at` = ahora + 1800 s, sin superar el techo `creada_at` + 480 min.
2. **Uso** (`SesionAutenticador.autenticar`), en cada petición:
   - busca la fila por el hash;
   - comprueba que la sesión no esté revocada, que `expira_at` sea futuro y que no se haya superado el techo absoluto;
   - comprueba que el usuario y la organización estén vigentes;
   - **desliza** la expiración si queda menos de la mitad de la ventana;
   - recalcula las autoridades.
3. **Fin**: puede ser de tres formas.
   - *Logout*: `revocada_at` = ahora.
   - *Inactividad o techo*: la siguiente petición falla y responde 401.
   - *Revocación administrativa*: `revocarTodasDe` o `revocarOtrasDe`.

   Las filas vencidas se borran después de 30 días, solo si la limpieza está activa.

Detalle completo en `ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md`.

## 11. ¿Cómo aplica los permisos?

Hay dos niveles, ambos en el backend:

1. **Por ruta** (`SecurityConfig`, `authorizeHttpRequests`):
   - las rutas públicas son `POST /api/auth/login`, `/mfa/verificar`, `/mfa/reenviar` y `OPTIONS`;
   - `/me`, `/logout` y `/password` exigen solo estar autenticado;
   - la inscripción de MFA admite la sesión restringida por «MFA obligatorio»;
   - el resto exige una sesión normal, sin autoridades restringidas.
2. **Por método** (`@EnableMethodSecurity` y `@PreAuthorize("hasAuthority('PERM_X')")` en cada controlador). Los permisos efectivos salen de la consulta nativa `UsuarioRepository.permisosDe`: `usuario_roles` ⨝ `roles` vigentes ⨝ `rol_permisos` ⨝ `permisos`.

   La consulta se ejecuta **en cada petición**. Por eso retirar un permiso surte efecto en la petición siguiente, sin cerrar la sesión.

Dos autoridades especiales sustituyen a todos los `PERM_*`:
- `CAMBIO_PASSWORD_PENDIENTE`, cuando la contraseña venció o el cambio es obligatorio;
- `MFA_INSCRIPCION_PENDIENTE`, cuando la política exige MFA y no hay factor usable.

Con cualquiera de las dos, todo `@PreAuthorize` responde 403.

## 12. ¿Qué almacena en PostgreSQL?

| Tabla | Acceso | Qué guarda | Clase |
|---|---|---|---|
| `sesiones` | JPA | id, organización, usuario, `token_hash` (UNIQUE), `creada_at`, `expira_at`, `revocada_at` | `Sesion`, `SesionRepository` |
| `usuarios` | JPA | correo, nombre, `password_hash` (BCrypt), activo, `password_cambiada_at`, `cambio_password_obligatorio`, `version`, borrado lógico | `Usuario`, `UsuarioRepository` |
| `organizaciones` | JPA | nombre, dominio, activa, borrado lógico | `Organizacion`, `OrganizacionRepository` |
| `roles`, `rol_permisos`, `usuario_roles`, `permisos` | JPA y SQL nativo | RBAC por organización; el catálogo de permisos es global | `Rol`, `Permiso`, `RolRepository`, `UsuarioRepository` |
| `politicas_autenticacion` | JPA | Rotación, longitud, clases de caracteres, historial, MFA obligatorio y métodos permitidos | `PoliticaAutenticacion` |
| `historial_contrasenas` | JPA | Hashes reemplazados; solo inserción (trigger) | `HistorialContrasena` |
| `eventos_auditoria` | JPA (escritura) y `NamedParameterJdbcTemplate` (consulta) | Acción, entidad, actor y detalle JSONB; solo inserción (trigger) | `EventoAuditoria`, `AuditoriaConsultaService` |
| `factores_mfa`, `codigos_recuperacion_mfa` | JDBC (`JdbcTemplate`) | Secreto TOTP cifrado con AES-256-GCM; códigos solo como HMAC | `FactorMfaRepositorio` |
| `desafios_verificacion` | JDBC | Desafío de login o alta de MFA; solo el HMAC del código | `JdbcDesafioRepositorio` |
| `configuracion_organizacion` (de otro módulo) | JPA, solo lectura | `zona_horaria`, para calcular vencimientos | `PoliticaAutenticacionService.zonaDe` |

Todas las tablas por organización tienen **FK compuestas** `(organizacion_id, id)` en PostgreSQL. Por ejemplo, `sesiones_organizacion_id_usuario_id_fkey` en `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql`. El código JPA usa columnas simples: la integridad la impone la base (comentario en `Usuario.java:14`).

## 13. Relación con Organizaciones y Plataforma

- **Organizaciones: dependencia circular en compilación.**
  - `seguridad.servicio.PoliticaAutenticacionService` importa `organizaciones.repositorio.ConfiguracionOrganizacionRepository` para leer la zona horaria.
  - En sentido inverso, cinco archivos de `organizaciones` importan `seguridad`: `ConfiguracionOrganizacionService`, `LogoAlmacen`, `LogoSanitizador`, `LogoValidador` y `OrganizacionController`. Usan `OrganizacionRepository`, `UsuarioAutenticado`, `AuditoriaService` y `ApiException`.
- **Plataforma: también hay ciclo.** La auditoría de la fase 1 no lo registró; la discrepancia se corrigió en `../../04_ARQUITECTURA_MONOLITO_MODULAR.md` el 2026-11-19.
  - `SecurityConfig` referencia el tipo `plataforma.web.PlataformaSesionFilter` (parámetro `ObjectProvider` y constante `AUTORIDAD`).
  - Cinco archivos de `plataforma` importan `seguridad` (`PlataformaConfig`, `PlataformaService`, `InvitacionService`, `PlataformaWazuhService` y `PlataformaSesionFilter`). Usan `MfaCripto`, `Totp`, `Base32`, `LimitadorLogin`, `PoliticaPassword`, `ProteccionCsrf`, `SecurityConfig.escribir` y `Permisos`.
  - El acoplamiento en tiempo de ejecución es opcional (`ObjectProvider.getIfAvailable()`), pero la dependencia de compilación existe.

Detalle en `02_MAPA_DE_DEPENDENCIAS.md` §5.

## 14. Relación con React

- **Archivo de contacto:** `frontend/src/shared/api/http.ts`.
  - Envía `credentials: 'include'`, así que el navegador adjunta la cookie de sesión.
  - En cada petición no segura relee la cookie `XSRF-TOKEN` y la copia en la cabecera `X-XSRF-TOKEN` (líneas 62–66 y 100).
  - Un 401 en una petición no pública, con la sesión que se creía activa, se interpreta como sesión vencida (línea 172).
- **Endpoints consumidos:**
  - `features/auth/api/authApi.ts` usa `/api/auth/{login,me,logout,password}` y `/api/auth/mfa/{verificar,reenviar}`;
  - `features/mfa/api/mfaApi.ts`, `features/admin/api/adminApi.ts` y `features/seguridad/api/seguridadApi.ts` consumen el resto.
- **Lo que React nunca recibe:** el token de sesión. `LoginResponse.accessToken` es `null` salvo en el modo laboratorio del perfil `test`.
- **Uso de los permisos:** React lee los permisos de `GET /api/auth/me` (`PerfilResponse.permisos`) solo para mostrar u ocultar opciones. La autorización real la repite el backend.
- **Requisito de sitio:** la cookie es `SameSite=Strict`, así que el frontend debe servirse desde el mismo sitio que la API. En desarrollo lo resuelve el proxy de Vite; en la demo, Caddy en un único dominio. Comentario en `SesionCookies.java:21–24`.

## 15. Dependencias externas

| Dependencia | Uso en Seguridad |
|---|---|
| Spring Security (`spring-boot-starter-security`) | `SecurityFilterChain`, `OncePerRequestFilter`, `AbstractAuthenticationToken`, `@PreAuthorize`, `BCryptPasswordEncoder`, CORS |
| Spring Data JPA (Hibernate) | Entidades y repositorios; `@Lock(PESSIMISTIC_WRITE)` |
| Spring JDBC | `JdbcTemplate` para MFA; `NamedParameterJdbcTemplate` para la consulta de auditoría |
| Spring Mail (Jakarta Mail) | `SmtpMfaMailer` y `VerificacionSmtp` (OTP por correo) |
| Jakarta Validation | `@NotBlank`, `@Size`, `@Pattern` y `@AssertTrue` en `Dtos` |
| JDK (`java.security`, `javax.crypto`) | `SecureRandom`, SHA-256, HMAC-SHA256, HMAC-SHA1 (TOTP) y AES-256-GCM |
| PostgreSQL | Las tablas de §12, con triggers de solo inserción |

No usa JWT (lo eliminó la decisión D99) ni librerías externas de TOTP: `Totp.java` implementa RFC 6238 con el JDK.

## 16. Limitaciones conocidas (observadas en el código)

1. **El limitador vive en memoria:** se pierde al reiniciar y no se comparte entre instancias. El comentario de `LimitadorLogin.java:20–25` lo reconoce.
2. **Consultas por petición:** cada petición autenticada hace varias lecturas: sesión, usuario, organización, política, configuración (zona) y, con MFA disponible, factores y permisos. A cambio, la revocación y el cambio de permisos son inmediatos. No hay caché ni medición de rendimiento documentada.
3. **Modo laboratorio:** con `bearer-habilitado=true` (solo se admite con el perfil `test`, D106), basta la cabecera `X-Incidesec-Token-Mode: body` para que una petición con cookie quede **exenta** de la verificación de Origin y CSRF (`SesionCookieFilter.java:50,56`). Las guardas de arranque impiden activarlo fuera de `test`, pero conviene saberlo.
4. **IP del cliente:**
   - `AuthController` usa `getRemoteAddr()`, y su comentario dice que `X-Forwarded-For` se ignora.
   - Pero `application-staging.properties:7–10` configura `server.forward-headers-strategy=native` y `remoteip.internal-proxies`. Con eso Tomcat reescribe `getRemoteAddr()` desde `X-Forwarded-For` cuando la conexión llega de un proxy interno, como Caddy.
   - No es una contradicción en el código: el comentario anticipa el caso del «proxy de confianza configurado». Debe explicarse bien en la defensa.
5. **No hay recuperación de contraseña por autoservicio** (§4).
6. **Comentarios desactualizados:**
   - `PoliticaAutenticacionService.java:36` dice «12 caracteres», pero `PoliticaPassword.MINIMO_SISTEMA` es **15** (D105).
   - D95, en `DECISIONES_TECNICAS.md`, también dice «longitud 12». Es una discrepancia documental, no del comportamiento.
7. **La auditoría del login va en una transacción propia** (`REQUIRES_NEW`), dentro de la transacción de `EmisorSesion`. Si el `COMMIT` de la sesión fallara después de insertar la auditoría, quedaría un `LOGIN_EXITOSO` sin sesión. Es un caso raro, sin prueba que lo cubra (PENDIENTE DE VERIFICAR).
8. **Ciclos de paquetes** con `organizaciones` y `plataforma` (§13).
9. **Nombres que confunden:**
   - el subpaquete `seguridad.seguridad`;
   - `TokenService`, que no es un bean de Spring sino una clase `final` con métodos estáticos.
10. **Validación real limitada:**
    - Las pruebas HTTP de sesión (`SesionHttpRealIT`) usan Tomcat real, pero su propia cabecera aclara que «NO es una prueba de navegador». No validan `SameSite` ni `Secure` en un navegador.
    - La validación en navegador real o staging no se comprobó en esta fase.

## 17. ¿Cómo encaja dentro del monolito modular?

```mermaid
flowchart LR
    subgraph JAR["backend-0.0.1-SNAPSHOT.jar (un proceso)"]
        SEG[seguridad]
        ORG[organizaciones]
        PLA[plataforma]
        INT[integraciones]
        OTROS[incidentes, riesgos, evidencias, senales, agentes, notificaciones, ia]
    end
    OTROS -- "UsuarioAutenticado, ApiException, AuditoriaService, Dtos" --> SEG
    INT -- "ApiException, AuditoriaService, PoliticaAutenticacionService, SecurityConfig.escribir" --> SEG
    ORG -- "OrganizacionRepository, UsuarioAutenticado, AuditoriaService, ApiException" --> SEG
    SEG -- "ConfiguracionOrganizacionRepository" --> ORG
    PLA -- "MfaCripto, Totp, LimitadorLogin, PoliticaPassword, ProteccionCsrf" --> SEG
    SEG -- "PlataformaSesionFilter (opcional)" --> PLA
    SEG --> PG[(PostgreSQL compartido)]
```

- Seguridad es el módulo **más importado** del monolito: los 10 módulos restantes lo importan. Archivos que importan `seguridad`, por módulo:

  | Módulo | Archivos |
  |---|---|
  | integraciones | 21 |
  | ia | 8 |
  | organizaciones | 5 |
  | plataforma | 5 |
  | evidencias | 4 |
  | incidentes | 3 |
  | notificaciones | 3 |
  | agentes | 2 |
  | riesgos | 2 |
  | senales | 2 |

- Respeta las capas `web` → `servicio` → `repositorio`/`entidad` que fija `CLAUDE.md`, con dos matices:
  - `SesionCookies` (componente del filtro) importa el DTO `web.dto.Dtos.LoginResponse`;
  - `EmisorSesion` y `AuthService`, que son servicios, importan `web.ApiException` y los DTO.

  Es un acoplamiento servicio → web que la auditoría de la fase 1 ya señaló de forma general.

## 18. Distinción de estados (resumen)

| Capacidad | Implementado | Probado (unitario) | Probado (IT, `Incidesec_test`) | Validado real |
|---|---|---|---|---|
| Sesión opaca en cookie, CSRF y CORS | Sí | `SesionCookieFilterTest`, `SesionCookiesTest`, `ProteccionCsrfTest`, `SecurityConfigTest` | `SesionCookieIT`, `SesionHttpRealIT` (Tomcat real, sin navegador) | No consta en esta fase |
| Inactividad y techo absoluto | Sí | `SesionServiceTest` | `InactividadRealIT` | No consta |
| Login con limitador | Sí | `AuthServiceTest`, `LimitadorLoginTest` | `AuthIT`, `FuerzaBrutaIT` | No consta |
| RBAC | Sí | `RolAdminServiceTest`, `UsuarioAdminServiceTest` | `AdminIT`, `RbacModulosNuevosIT`, `PoliticaPrivilegiosIT` | No consta |
| MFA TOTP | Sí (apagado por defecto) | `TotpTest`, `MfaCriptoTest` | `MfaFuncionalIT` | `03_ESTADO_Y_DECISIONES_VIGENTES.md` registra el MFA con teléfono real como **no validado** |
| OTP por correo | Sí (apagado por defecto) | `SmtpMfaMailerTest`, `VerificacionSmtpTest` | `MailpitRealIT` (Mailpit local), `MfaSmtpCaidoIT` | Solo captura local; un buzón externo no consta |

Ninguna prueba se ejecutó en esta fase. Los totales vigentes (unitarias 387/0, integración 445/0) proceden de `docs/estado/ESTADO_ACTUAL.md` §0.S20.
