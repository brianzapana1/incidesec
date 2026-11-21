# 01_SEGURIDAD — Inventario y responsabilidades

## 0. Método y cifras comprobadas

- **Universo de archivos:** `find backend/src/main/java/com/incidesec/backend/seguridad -type f`, ejecutado el 2026-11-19 sobre HEAD `2fd509b`.
  - Resultado: **70 archivos `.java`** y **5 777 líneas**.
  - Coincide con las «~70 clases» de la auditoría de la fase 1. La cifra está verificada, no se presupuso.
  - Dentro de `seguridad/` no hay archivos de configuración propios. Su configuración vive en `backend/src/main/resources/application*.properties` (§9).
- **Prefijo de ruta.** Todas las rutas de las tablas son relativas a `backend/src/main/java/com/incidesec/backend/`; por ejemplo, `seguridad/config/SecurityConfig.java`. El apéndice A lista las 70 rutas completas, relativas al repositorio.
- **«Usado por»** se calculó así:
  1. `grep -w <Clase>` sobre `backend/src/main/java`;
  2. se descartaron las líneas de comentario;
  3. se revisaron a mano los casos dudosos.

  Formato: `módulo:Clase` cuando el usuario está fuera de `seguridad`. Hay dos coincidencias por nombre, no por uso, que se corrigen a mano:
  - el registro anidado `SeguridadProperties.Sesion` no es la entidad `Sesion`;
  - `RolAdminService` usa solo la constante `UsuarioAdminService.ROL_ADMIN`.
- **«Depende de»** sale de los constructores (inyección) y de las llamadas estáticas leídas.
- **Estado de la documentación:**

  | Estado | Significado |
  |---|---|
  | **Profundo** | Explicado por método en `ARCHIVOS/` (lotes 1 a 5). Desde el 2026-11-20, los 70 archivos están en este estado. |
  | **Mapeado** | Leído completo y usado en `03_FLUJOS_COMPLETOS.md` o `02_MAPA_DE_DEPENDENCIAS.md`; sin explicación línea a línea. |
  | **Inventariado** | Se leyeron el encabezado, la Javadoc y las firmas. El detalle interno queda pendiente. |

El estado **por método** de cada archivo está en `06_INDICE_METODOS_Y_COBERTURA.md`.

## 1. Resumen por carpeta

| Carpeta | Archivos | Líneas aprox. | Categoría dominante |
|---|---|---|---|
| `seguridad/` (raíz) | 1 | 110 | Catálogo de permisos |
| `seguridad/config/` | 2 | 208 | Configuración de Spring Security y propiedades |
| `seguridad/seguridad/` | 7 | 408 | Filtro, identidad, cookies y CSRF |
| `seguridad/servicio/` | 18 | 1 832 | Servicios transaccionales y utilidades |
| `seguridad/repositorio/` | 8 | 258 | Repositorios Spring Data JPA |
| `seguridad/entidad/` | 9 | 541 | Entidades JPA y utilidades de tiempo |
| `seguridad/mfa/` | 17 | 1 660 | Segundo factor: servicio, JDBC, criptografía y guardas |
| `seguridad/web/` y `web/dto/` | 8 | 760 | Controladores REST, DTO y errores |
| **Total** | **70** | **5 777** | |

Las líneas se midieron con `cat <carpeta>/*.java | wc -l`. La suma por carpeta coincide con el total.

## 2. `seguridad/` (raíz) y `seguridad/config/`

| # | Archivo | Declara | Categoría | Responsabilidad y efecto | Usado por | Depende de | Flujo | Doc |
|---|---|---|---|---|---|---|---|---|
| 1 | `seguridad/Permisos.java` (110 l.) | `final class Permisos` | Catálogo (constantes) | Define las **37** constantes de permiso (`USUARIOS_LEER` … `CORREO_LIBERAR_DIRECTO`) y el mapa `CATALOGO` (código → descripción). Las autoridades de Spring llevan el prefijo `PERM_`. No escribe en la base: el bootstrap y el SQL maestro siembran la tabla `permisos`. | `BootstrapService`, `ia:ChatService`, `ia:IaService`, `ia:Pantalla`, `incidentes:IncidenteService`, `notificaciones:CorreoAvisos`, `plataforma:PlataformaService` | `java.util.Map` | RBAC | Profundo (`ARCHIVOS/11`, lote 5) |
| 2 | `seguridad/config/SecurityConfig.java` (133 l.) | `class SecurityConfig` (`@Configuration`, `@EnableMethodSecurity`) | Configuración | Crea la `SecurityFilterChain` general, el `PasswordEncoder` BCrypt y el `CorsConfigurationSource`. Valida los orígenes CORS al arrancar. Ofrece `escribir()` para respuestas JSON de error. | Spring (beans); `escribir()`: `SesionCookieFilter`, `ia:LimiteCuerpoIaConfig`, `integraciones:ColectorSecurityConfig`, `plataforma:PlataformaSesionFilter` | `SesionAutenticador`, `SesionCookies`, `SeguridadProperties`, `ObjectProvider<plataforma.web.PlataformaSesionFilter>` | Toda petición HTTP | **Profundo** (`ARCHIVOS/01`) |
| 3 | `seguridad/config/SeguridadProperties.java` (75 l.) | `record SeguridadProperties` con `Sesion`, `Cookie`, `Cors`, `Login`, `Mfa` y `Bootstrap` | Configuración tipada | Enlaza las propiedades `incidesec.*` con valores por defecto (inactividad 1800 s, TTL 480 min, BCrypt 12, 5 / 30 / 100 intentos, ventana de 15 min). Valida los mínimos de `Login` y oculta los secretos en `toString`. | 12 clases: `AuthService`, `SecurityConfig`, `SesionCookieFilter`, `MfaService`, `notificaciones:CorreoAvisos`, `plataforma:PlataformaConfig`… | `@ConfigurationProperties`, `@DefaultValue` | Arranque | **Profundo** (`ARCHIVOS/07`) |

## 3. `seguridad/seguridad/` (filtro e identidad)

| # | Archivo | Declara | Categoría | Responsabilidad y efecto | Usado por | Depende de | Flujo | Doc |
|---|---|---|---|---|---|---|---|---|
| 4 | `SesionCookieFilter.java` (77 l.) | `class SesionCookieFilter extends OncePerRequestFilter` (no es un bean) | Filtro HTTP | Para métodos no seguros con cookie, y para login y MFA públicos, verifica el `Origin` y el CSRF. Responde 403 `ORIGEN_NO_PERMITIDO` o `CSRF_INVALIDO`. Después autentica por la cookie y rellena el `SecurityContextHolder`. Excluye `/api/plataforma/` e `/api/invitaciones/`. | `SecurityConfig` (lo instancia con `new`) | `SesionAutenticador`, `SesionCookies`, `SeguridadProperties`, `ProteccionCsrf`, `TokenService`, `SecurityConfig.escribir` | Petición autenticada | **Profundo** (`ARCHIVOS/01`) |
| 5 | `SesionAutenticador.java` (78 l.) | `@Component class SesionAutenticador` | Autenticación | Convierte un token opaco en `SesionAuthentication`. Comprueba en la base la sesión, el usuario y la organización vigentes. Desliza la expiración y calcula las autoridades: `PERM_*`, o una sola autoridad restringida. | `SecurityConfig`, `SesionCookieFilter`, `ia:ChatController` (revalida durante el streaming) | `SesionRepository`, `UsuarioRepository`, `OrganizacionRepository`, `SesionService`, `PoliticaAutenticacionService`, `MfaService`, `TokenService` | Petición autenticada | **Profundo** (`ARCHIVOS/02`) |
| 6 | `SesionAuthentication.java` (27 l.) | `class SesionAuthentication extends AbstractAuthenticationToken` | Identidad | Objeto `Authentication` de Spring con el `UsuarioAutenticado` como principal y credenciales vacías. Nace autenticado. | `SesionAutenticador`, `SecurityConfig` (comprobación `instanceof` en `decision`) | Spring Security | Petición autenticada | **Profundo** (`ARCHIVOS/02`) |
| 7 | `UsuarioAutenticado.java` (7 l.) | `record UsuarioAutenticado(usuarioId, organizacionId, sesionId, correo, nombre)` | Identidad (principal) | Es el principal que reciben los controladores con `@AuthenticationPrincipal`. Lleva la organización **efectiva** obtenida de la base. | **46 archivos** de 10 módulos (controladores y servicios) | — | Todos | **Profundo** (`ARCHIVOS/02`) |
| 8 | `SesionCookies.java` (124 l.) | `@Component class SesionCookies` | Cookies HTTP | Valida al arrancar la combinación de nombre, `Secure`, modo local, TTL y bearer. Lee la cookie de sesión. Emite y borra la cookie HttpOnly de sesión y la `XSRF-TOKEN`. Decide si el token entra en el cuerpo (solo en laboratorio). | `AuthController`, `MfaController`, `RotadorSesion`, `SecurityConfig`, `SesionCookieFilter`, `ia:ChatController` | `SeguridadProperties`, `Environment`, `ProteccionCsrf`, `ResultadoLogin`, `Dtos.LoginResponse`, `ResponseCookie` | Login, MFA, logout y rotación | **Profundo** (`ARCHIVOS/01`) |
| 9 | `ProteccionCsrf.java` (62 l.) | `final class ProteccionCsrf` (métodos estáticos) | CSRF (lógica pura) | Indica qué métodos HTTP son seguros. Calcula `token = base64url(SHA-256("incidesec-csrf\|"+sesión))`, lo compara en tiempo constante y valida el `Origin` o, en su defecto, el `Referer`. | `SesionCookieFilter`, `SesionCookies`, `plataforma:PlataformaSesionFilter` | `MessageDigest`, `Base64`, `URI` | Petición autenticada, login | **Profundo** (`ARCHIVOS/01`) |
| 10 | `RotadorSesion.java` (33 l.) | `@Component class RotadorSesion` | Sesión | Tras un evento sensible, rota el identificador de la sesión actual y publica las cookies nuevas en la respuesta en curso. Solo actúa si la petición se autenticó **por cookie**. | `CambioPasswordService`, `MfaService` | `SesionService`, `SesionCookies`, `RequestContextHolder` | Cambio de contraseña, MFA | **Profundo** (`ARCHIVOS/05`) |

## 4. `seguridad/servicio/`

| # | Archivo | Declara | Categoría | Responsabilidad y efecto | Usado por | Depende de | Flujo | Doc |
|---|---|---|---|---|---|---|---|---|
| 11 | `AuthService.java` (156 l.) | `@Service class AuthService` | Servicio | `login`: reserva tres cupos, compara siempre con BCrypt (usa un hash ficticio si el usuario no existe), audita el fallo y devuelve un desafío MFA o una sesión. `logout`: revoca y audita. `perfil`: arma `PerfilResponse`. | `AuthController` | `OrganizacionRepository`, `UsuarioRepository`, `SesionService`, `PasswordEncoder`, `EmisorSesion`, `AuditoriaService`, `LimitadorLogin`, `MfaService`, `SeguridadProperties`, `PoliticaAutenticacionService` | Login, logout, `/me` | **Profundo** (`ARCHIVOS/04`) |
| 12 | `EmisorSesion.java` (57 l.) | `@Service class EmisorSesion` | Servicio | Único punto que **crea** sesiones. Bloquea la fila del usuario (`FOR UPDATE`), exige que el hash de contraseña no haya cambiado, inserta la sesión, audita `LOGIN_EXITOSO` y devuelve el token. | `AuthService`, `MfaService` | `SesionRepository`, `SesionService`, `AuditoriaService`, `UsuarioRepository`, `TokenService` | Login, MFA | **Profundo** (`ARCHIVOS/05`) |
| 13 | `SesionService.java` (101 l.) | `@Service class SesionService` con `record TokenRotado` | Servicio | Techo absoluto, expiración inicial, renovación deslizante, rotación compare-and-set, revocar (una, todas u otras) y limpieza. | `AuthService`, `CambioPasswordService`, `EmisorSesion`, `LimpiezaSesionesJob`, `RotadorSesion`, `SesionAutenticador` | `SesionRepository`, `SeguridadProperties`, `TokenService` | Sesión | **Profundo** (`ARCHIVOS/02`) |
| 14 | `TokenService.java` (41 l.) | `final class TokenService` (estática; **no** es un bean pese al nombre) | Utilidad criptográfica | `generar()`: 32 bytes `SecureRandom` en base64url. `formaValida()`: regex `[A-Za-z0-9_-]{43}`. `hash()`: SHA-256 hexadecimal. | `AuthService`, `EmisorSesion`, `SesionAutenticador`, `SesionCookieFilter`, `SesionService` | `SecureRandom`, `MessageDigest`, `HexFormat` | Sesión | **Profundo** (`ARCHIVOS/02`) |
| 15 | `ResultadoLogin.java` (16 l.) | `record ResultadoLogin(respuesta, token, maxAgeSegundos)` | Valor interno | Transporta la respuesta de login o MFA junto con el token, que solo existe si hay sesión emitida. `toString` oculta el token. | `AuthService`, `EmisorSesion`, `MfaService`, `SesionCookies` | `Dtos.LoginResponse` | Login, MFA | **Profundo** (`ARCHIVOS/05`) |
| 16 | `LimitadorLogin.java` (108 l.) | `@Component class LimitadorLogin` con `record Cupo` | Limitación de intentos | Ventana fija por clave en un `ConcurrentHashMap`. `reservar`, `reservarTodos` (todo o nada), `liberar` y `reiniciar`. Tiene un tope de `maxClaves` con desalojo de la clave de menos intentos. Solo en memoria. | `AuthService`, `CambioPasswordService`, `MfaService`, `PoliticaAutenticacionService`, `plataforma:InvitacionService`, `plataforma:PlataformaConfig`, `plataforma:PlataformaService` | `SeguridadProperties.Login` | Login, MFA, contraseña, plataforma | **Profundo** (`ARCHIVOS/05`) |
| 17 | `CambioPasswordService.java` (116 l.) | `@Service class CambioPasswordService` | Servicio | Cambio de la propia contraseña:<br>1. limita los intentos;<br>2. bloquea la fila;<br>3. verifica la contraseña actual;<br>4. valida la política y la reutilización;<br>5. guarda el historial, el nuevo hash y la fecha;<br>6. revoca las **otras** sesiones;<br>7. audita;<br>8. rota la sesión actual. | `AuthController` | `UsuarioRepository`, `HistorialContrasenaRepository`, `PoliticaAutenticacionService`, `PasswordEncoder`, `SesionService`, `AuditoriaService`, `LimitadorLogin`, `SeguridadProperties`, `PlatformTransactionManager`, `RotadorSesion` | Cambio de contraseña | **Profundo** (`ARCHIVOS/09`) |
| 18 | `PoliticaAutenticacionService.java` (249 l.) | `@Service class PoliticaAutenticacionService` con `record EstadoPassword` | Servicio | Calcula la política efectiva (virtual si no hay fila), la obtiene y la actualiza (con reautenticación). `reautenticar` sirve a operaciones sensibles. `estadoPassword` (vencimiento) se usa en cada petición. `zonaDe` lee `configuracion_organizacion`. | `AuthService`, `CambioPasswordService`, `MfaService`, `SeguridadController`, `SesionAutenticador`, `UsuarioAdminService`, `agentes:AgenteService`, `integraciones:CredencialFuenteService`, `integraciones:CredencialSalienteService`, `integraciones:WazuhPullConfig` | `PoliticaAutenticacionRepository`, **`organizaciones:ConfiguracionOrganizacionRepository`**, `UsuarioRepository`, `OrganizacionRepository`, `PasswordEncoder`, `AuditoriaService`, `LimitadorLogin`, `SeguridadProperties`, `PlatformTransactionManager`, `MfaDisponibilidad`, `FactorMfaRepositorio` | Política, petición autenticada | **Profundo** (`ARCHIVOS/08`) |
| 19 | `PoliticaPassword.java` (69 l.) | `final class PoliticaPassword` | Regla de dominio | Mínimo del sistema de **15** caracteres, como máximo 72 bytes UTF-8, una lista local de claves comunes y los requisitos de la política. Devuelve códigos de incumplimiento (`LONGITUD`, `BYTES`, `PREDECIBLE`…). | `BootstrapService`, `CambioPasswordService`, `UsuarioAdminService`, `plataforma:InvitacionService`, `plataforma:PlataformaConfig`, `plataforma:PlataformaService` | `PoliticaAutenticacion` | Contraseña | **Profundo** (`ARCHIVOS/09`) |
| 20 | `PoliticaVencimiento.java` (50 l.) | `final class PoliticaVencimiento` | Regla de dominio | Calcula el vencimiento en calendario según la zona de la organización (días, meses o años). Devuelve vacío si no hay rotación. | `PoliticaAutenticacionService` | `ZoneId`, `PoliticaAutenticacion` | Vencimiento | **Profundo** (`ARCHIVOS/09`) |
| 21 | `AuditoriaService.java` (99 l.) | `@Service class AuditoriaService` | Auditoría | `registrar` usa una transacción propia `REQUIRES_NEW`: si falla, escribe un log y el flujo continúa. `registrarAtomico` participa en la transacción del llamador. `registrarDetalle` y `registrarCambio` escriben JSONB. Valida que el motivo sea un literal controlado. | **30 archivos** de 9 módulos | `EventoAuditoriaRepository`, `PlatformTransactionManager` | Todos | Profundo (`ARCHIVOS/10`, lote 5) |
| 22 | `AuditoriaConsultaService.java` (108 l.) | `@Service class AuditoriaConsultaService` | Consulta | Consulta paginada de `eventos_auditoria` con filtros de lista blanca y parámetros enlazados. La organización sale del principal. | `AdminController` | `NamedParameterJdbcTemplate` | Auditoría | Profundo (`ARCHIVOS/10`, lote 5) |
| 23 | `UsuarioAdminService.java` (271 l.) | `@Service class UsuarioAdminService` (constante `ROL_ADMIN`) | Servicio | Listar, crear, cambiar el estado, exigir cambio de contraseña, restablecer MFA y asignar roles. Aplica las reglas de privilegio: solo un ADMIN toca a otro ADMIN, nunca se deja a la organización sin ADMIN y hay un techo de permisos. | `AdminController`; `RolAdminService` (solo la constante) | `UsuarioRepository`, `RolRepository`, `SesionRepository`, `OrganizacionRepository`, `PasswordEncoder`, `AuditoriaService`, `PoliticaAutenticacionService`, `FactorMfaRepositorio`, `DesafioRepositorio` | Administración | Profundo (`ARCHIVOS/12`, lote 5) |
| 24 | `RolAdminService.java` (147 l.) | `@Service class RolAdminService` | Servicio | Catálogo de permisos (solo lectura), obtener, crear y renombrar roles, y reemplazar sus permisos. El ADMIN es inmutable y se aplica el techo de privilegios. | `AdminController` | `RolRepository`, `PermisoRepository`, `UsuarioRepository`, `AuditoriaService` | Administración | Profundo (`ARCHIVOS/12`, lote 5) |
| 25 | `BootstrapRunner.java` (48 l.) | `@Component class BootstrapRunner implements ApplicationRunner` (`@ConditionalOnProperty bootstrap.enabled=true`) | Arranque | Comprueba `current_database()` contra la lista fija (`Incidesec_test`, `incidesec_staging`, `incidesec_recon_[a-z0-9]{8}`) y llama a `BootstrapService.ejecutar`. | Spring (`ApplicationRunner`) | `BootstrapService`, `SeguridadProperties`, `JdbcTemplate` | Bootstrap | Profundo (`ARCHIVOS/16`, lote 5) |
| 26 | `BootstrapService.java` (133 l.) | `@Service class BootstrapService` con `record Resultado` | Arranque | Reconciliación idempotente en una transacción: crea solo la organización, los permisos, el rol y el administrador que falten. No modifica un administrador existente. | `BootstrapRunner` | `OrganizacionRepository`, `PermisoRepository`, `RolRepository`, `UsuarioRepository`, `PasswordEncoder`, `AuditoriaService` (además `Permisos`, `PoliticaPassword`) | Bootstrap | Profundo (`ARCHIVOS/16`, lote 5) |
| 27 | `PerfilTestGuard.java` (33 l.) | `@Component @Profile("test") class PerfilTestGuard implements ApplicationRunner` | Guarda de arranque | Con el perfil `test`, aborta si la base efectiva no es exactamente `Incidesec_test`. | Spring | `JdbcTemplate` | Arranque | Profundo (`ARCHIVOS/16`, lote 5) |
| 28 | `LimpiezaSesionesJob.java` (30 l.) | `@Configuration @EnableScheduling class LimpiezaSesionesJob` (condicional `limpieza-activa=true`) | Tarea programada | Con el cron `0 30 3 * * *` llama a `SesionService.limpiarVencidas` y registra el número eliminado. | Planificador de Spring | `SesionService` | Limpieza | Profundo (`ARCHIVOS/16`, lote 5) |

Nota: `Planificador.java` (paquete raíz del backend) menciona `LimpiezaSesionesJob` solo en un comentario de la línea 10, no en el código.

## 5. `seguridad/repositorio/`

| # | Archivo | Declara | Categoría | Responsabilidad y efecto | Usado por | Depende de | Flujo | Doc |
|---|---|---|---|---|---|---|---|---|
| 29 | `SesionRepository.java` (47 l.) | `interface SesionRepository extends JpaRepository<Sesion, UUID>` | Repositorio JPA | `findByTokenHash`; `rotar` (UPDATE compare-and-set sobre `token_hash`); `revocar`; `extender` (solo hacia adelante); `revocarOtrasDe`; `revocarTodasDe`; `eliminarVencidasAntesDe`; `buscar`. Todas filtran por organización. | `EmisorSesion`, `SesionAutenticador`, `SesionService`, `UsuarioAdminService` | `Sesion`, JPQL `@Modifying` | Sesión | **Profundo** (`ARCHIVOS/06`) |
| 30 | `UsuarioRepository.java` (86 l.) | `interface UsuarioRepository extends JpaRepository<Usuario, UUID>` | Repositorio JPA y SQL nativo | `buscarPorCorreo`; `findByIdAndOrganizacionIdAndDeletedAtIsNull`; `permisosDe` y `rolesDe` (SQL nativo con JOIN de roles vigentes); `contarAdminsActivos`; `bloquear` (`PESSIMISTIC_WRITE`); `asignarRol` y `quitarRoles`; `contarInicios` (lee `eventos_auditoria`). | 11 clases, incluidas `evidencias:EvidenciaService` e `incidentes:IncidenteService` | `Usuario`, consultas nativas sobre `usuario_roles`, `roles`, `rol_permisos`, `permisos` y `eventos_auditoria` | Login, RBAC, administración | **Profundo** (`ARCHIVOS/06`) |
| 31 | `OrganizacionRepository.java` (26 l.) | `interface OrganizacionRepository extends JpaRepository<Organizacion, UUID>` | Repositorio JPA | `findByIdAndDeletedAtIsNull`, `buscarPorDominio` (en minúsculas) y `bloquear` (`PESSIMISTIC_WRITE`, serializa los cambios de administradores). | `AuthService`, `BootstrapService`, `MfaService`, `PoliticaAutenticacionService`, `SesionAutenticador`, `UsuarioAdminService`, `incidentes:IncidenteService`, `organizaciones:ConfiguracionOrganizacionService` | `Organizacion` | Login, administración | Profundo (`ARCHIVOS/11`, lote 5) |
| 32 | `RolRepository.java` (48 l.) | `interface RolRepository extends JpaRepository<Rol, UUID>` | Repositorio JPA y SQL nativo | Rol por código, filas (rol, permiso) de la organización y reemplazo de `rol_permisos` (DELETE e INSERT nativos). | `BootstrapService`, `RolAdminService`, `UsuarioAdminService` | `Rol` | RBAC | Profundo (`ARCHIVOS/11`, lote 5) |
| 33 | `PermisoRepository.java` (12 l.) | `interface PermisoRepository extends JpaRepository<Permiso, UUID>` | Repositorio JPA | Búsqueda en el catálogo global (métodos derivados; PENDIENTE DE VERIFICAR la lista exacta). | `BootstrapService`, `RolAdminService` | `Permiso` | RBAC | Profundo (`ARCHIVOS/11`, lote 5) |
| 34 | `PoliticaAutenticacionRepository.java` (11 l.) | `interface … extends JpaRepository<PoliticaAutenticacion, UUID>` | Repositorio JPA | La clave primaria es la organización: no hay lectura cruzada. | `PoliticaAutenticacionService` | `PoliticaAutenticacion` | Política | **Profundo** (`ARCHIVOS/08`) |
| 35 | `HistorialContrasenaRepository.java` (18 l.) | `interface … extends JpaRepository<HistorialContrasena, UUID>` | Repositorio JPA | `ultimos(org, usuario, Pageable)`: hashes más recientes primero. | `CambioPasswordService` | `HistorialContrasena` | Cambio de contraseña | **Profundo** (`ARCHIVOS/09`) |
| 36 | `EventoAuditoriaRepository.java` (10 l.) | `interface … extends JpaRepository<EventoAuditoria, UUID>` | Repositorio JPA | Solo `save` heredado (la tabla es de solo inserción). | `AuditoriaService` | `EventoAuditoria` | Auditoría | Profundo (`ARCHIVOS/10`, lote 5) |

## 6. `seguridad/entidad/`

| # | Archivo | Declara | Categoría | Responsabilidad y efecto | Usado por | Depende de | Flujo | Doc |
|---|---|---|---|---|---|---|---|---|
| 37 | `Sesion.java` (69 l.) | `@Entity @Table("sesiones") class Sesion implements Persistable<UUID>` | Entidad JPA | Fila de sesión con `tokenHash`, `creadaAt`, `expiraAt` y `revocadaAt`. `estaActiva(ahora)`. `isNew()` controlado con `@PostLoad`/`@PostPersist`, para que `save` haga `INSERT` con un id asignado. | `EmisorSesion`, `SesionAutenticador`, `SesionRepository`, `SesionService` | JPA | Sesión | **Profundo** (`ARCHIVOS/06`) |
| 38 | `Usuario.java` (80 l.) | `@Entity @Table("usuarios") class Usuario` | Entidad JPA | Correo, nombre, `passwordHash`, activo, `passwordCambiadaAt`, `cambioPasswordObligatorio`, `@Version` y borrado lógico. `estaVigente()`. | 10 clases, incluida `incidentes:IncidenteService` | JPA | Login, administración | Profundo (`ARCHIVOS/11`, lote 5) |
| 39 | `Organizacion.java` (50 l.) | `@Entity @Table("organizaciones") class Organizacion` | Entidad JPA | Nombre, dominio, activa y `deletedAt`. `estaVigente()`. **Vive en `seguridad`**, no en `organizaciones`. | `AuthService`, `BootstrapService`, `EmisorSesion`, `MfaService`, `OrganizacionRepository`, `SesionAutenticador`, `plataforma:PlataformaService` | JPA | Login | Profundo (`ARCHIVOS/11`, lote 5) |
| 40 | `Rol.java` (47 l.) | `@Entity @Table("roles") class Rol` | Entidad JPA | Rol por organización con código, nombre y borrado lógico. | `BootstrapService`, `RolAdminService`, `RolRepository`, `UsuarioAdminService` | JPA | RBAC | Profundo (`ARCHIVOS/11`, lote 5) |
| 41 | `Permiso.java` (38 l.) | `@Entity @Table("permisos") class Permiso` | Entidad JPA | Catálogo **global** con código y descripción. | `BootstrapService`, `PermisoRepository`, `RolAdminService` | JPA | RBAC | Profundo (`ARCHIVOS/11`, lote 5) |
| 42 | `PoliticaAutenticacion.java` (121 l.) | `@Entity @Table("politicas_autenticacion") class PoliticaAutenticacion` | Entidad JPA | Rotación, longitud mínima, clases de caracteres, historial y MFA (obligatorio, TOTP y correo). `porDefecto(org)` es la política virtual sin fila. | 6 clases (`PoliticaAutenticacionService`, `MfaService`, `PoliticaPassword`…) | JPA | Política | **Profundo** (`ARCHIVOS/08`) |
| 43 | `HistorialContrasena.java` (44 l.) | `@Entity @Table("historial_contrasenas") class HistorialContrasena` | Entidad JPA | Hash reemplazado, con `updatable=false` (un trigger impide modificarlo). | `CambioPasswordService`, `HistorialContrasenaRepository` | JPA | Cambio de contraseña | **Profundo** (`ARCHIVOS/09`) |
| 44 | `EventoAuditoria.java` (66 l.) | `@Entity @Table("eventos_auditoria") class EventoAuditoria` | Entidad JPA | Acción, entidad, actor, `despues` (JSONB) y `correlacion_id`. Todo es `updatable=false` porque la tabla es de solo inserción. | `AuditoriaService`, `EventoAuditoriaRepository` | JPA, `@JdbcTypeCode(JSON)`, `MarcaTiempo` | Auditoría | Profundo (`ARCHIVOS/10`, lote 5) |
| 45 | `MarcaTiempo.java` (26 l.) | `final class MarcaTiempo` | Utilidad | `siguiente()` devuelve un `Instant` estrictamente creciente (microsegundos, `AtomicLong`). Evita empates de reloj en Windows. Su comentario `shortcut:` reconoce que la garantía vale solo dentro de una JVM. | `EventoAuditoria`, `incidentes:AccionSeguimiento` | `AtomicLong` | Auditoría, seguimiento | Profundo (`ARCHIVOS/10`, lote 5) |

## 7. `seguridad/mfa/`

| # | Archivo | Declara | Categoría | Responsabilidad y efecto | Usado por | Depende de | Flujo | Doc |
|---|---|---|---|---|---|---|---|---|
| 46 | `MfaService.java` (559 l.) | `@Service class MfaService` | Servicio | `iniciarLogin` (desafío y correo), `verificar` (emite la sesión vía `EmisorSesion`), `reenviar`, inscribir y confirmar TOTP y correo, `estado`, `regenerarCodigos`, `revocar` e `inscripcionRequerida` (se usa en cada petición). Tiene límites propios (constantes de 5, 10, 10 y 100 por ventana). | `AuthService`, `MfaController`, `SesionAutenticador` | `DesafioRepositorio`, `FactorMfaRepositorio`, `MfaMailer`, `MfaCripto`, `MfaDisponibilidad`, `EmisorSesion`, `OrganizacionRepository`, `UsuarioRepository`, `AuditoriaService`, `LimitadorLogin`, `PoliticaAutenticacionService`, `SeguridadProperties`, `PlatformTransactionManager`, `RotadorSesion` | MFA | Profundo (`ARCHIVOS/15`, lote 5) |
| 47 | `Totp.java` (81 l.) | `final class Totp` | Criptografía | RFC 6238: HMAC-SHA1, 6 dígitos, paso de 30 s, ventana ±1 y secreto de 20 bytes. `verificar` acepta solo un paso estrictamente mayor que el último usado y compara en tiempo constante. `uri` arma el `otpauth://`. | `MfaCripto`, `MfaService`, `plataforma:PlataformaService` | `javax.crypto.Mac`, `Base32` | MFA TOTP | Profundo (`ARCHIVOS/13`, lote 5) |
| 48 | `Base32.java` (44 l.) | `final class Base32` | Codificación | Base32 según RFC 4648, sin relleno, para las apps autenticadoras. | `MfaService`, `plataforma:PlataformaService` (y `Totp`) | — | MFA TOTP | Profundo (`ARCHIVOS/13`, lote 5) |
| 49 | `MfaCripto.java` (158 l.) | `@Component class MfaCripto` | Criptografía | AES-256-GCM del secreto TOTP (nonce de 12 bytes, AAD `factorId:usuarioId`); HMAC-SHA256 de los códigos de correo y de recuperación; `versionActual()` (huella de la clave); generación de códigos. | `DiagnosticoClaveTotp`, `FactorMfaRepositorio`, `MfaService`, `plataforma:PlataformaConfig`, `plataforma:PlataformaService` | `MfaDisponibilidad` | MFA | Profundo (`ARCHIVOS/13`, lote 5) |
| 50 | `MfaDisponibilidad.java` (129 l.) | `@Component class MfaDisponibilidad` | Configuración y guarda | Fuente única de qué métodos están disponibles. Valida las claves Base64 (≥ 32 bytes, distintas, no degeneradas) y hace fallar el arranque si falta un requisito. Marca el SMTP como no verificado. | `DiagnosticoClaveTotp`, `MfaCripto`, `MfaService`, `PoliticaAutenticacionService`, `VerificacionSmtp`, `plataforma:PlataformaConfig` | `SeguridadProperties`, `ObjectProvider<JavaMailSender>`, `@Value` | Arranque, MFA | Profundo (`ARCHIVOS/14`, lote 5) |
| 51 | `FactorMfa.java` (24 l.) | `record FactorMfa` con las constantes `TOTP`, `CORREO`, `PENDIENTE`, `ACTIVO`, `REVOCADO` | Valor (fila) | Factor inscrito. `toString` oculta el secreto. | `FactorMfaRepositorio`, `MfaService`, `PoliticaAutenticacionService` | — | MFA | Profundo (`ARCHIVOS/13`, lote 5) |
| 52 | `FactorMfaRepositorio.java` (127 l.) | `@Repository class FactorMfaRepositorio` (JDBC) | Repositorio JDBC | CRUD condicional de `factores_mfa` y `codigos_recuperacion_mfa`, siempre con organización y usuario. `registrarUsoTotp` es un anti-reuso atómico. `consumirCodigo` es de un solo uso. | `MfaService`, `PoliticaAutenticacionService`, `UsuarioAdminService` | `JdbcTemplate`, `JdbcDesafioRepositorio.ts/inst` (estáticos), `MfaCripto` | MFA | Profundo (`ARCHIVOS/13`, lote 5) |
| 53 | `Desafio.java` (25 l.) | `record Desafio` con las constantes `MFA_LOGIN` y `MFA_ALTA` | Valor (fila) | Desafío de verificación. Solo guarda el HMAC. `activo(ahora)`. | `DesafioRepositorio`, `JdbcDesafioRepositorio`, `MfaService` | — | MFA | Profundo (`ARCHIVOS/13`, lote 5) |
| 54 | `DesafioRepositorio.java` (42 l.) | `interface DesafioRepositorio` | Puerto de persistencia | Contrato atómico: crear, buscar, invalidar, `registrarIntento`, `consumir` y `reemplazarCodigo`. | `JdbcDesafioRepositorio` (implementación), `MfaService`, `UsuarioAdminService` | — | MFA | Profundo (`ARCHIVOS/13`, lote 5) |
| 55 | `JdbcDesafioRepositorio.java` (104 l.) | `@Repository class JdbcDesafioRepositorio implements DesafioRepositorio` | Repositorio JDBC | SQL condicional sobre `desafios_verificacion`. `ts()` e `inst()` son conversores estáticos que también usa `FactorMfaRepositorio`. | Spring (inyectado como `DesafioRepositorio`), `FactorMfaRepositorio` | `JdbcTemplate` | MFA | Profundo (`ARCHIVOS/13`, lote 5) |
| 56 | `MfaMailer.java` (13 l.) | `interface MfaMailer` | Puerto (correo saliente) | `enviar(correo, código, vigencia)` y `capturaLocal()`. Es independiente del gateway Postfix de entrada. | `MfaService`, `SmtpMfaMailer`, `VerificacionSmtp`, `notificaciones:CorreoAvisos` | — | OTP por correo | Profundo (`ARCHIVOS/14`, lote 5) |
| 57 | `SmtpMfaMailer.java` (120 l.) | `@Component class SmtpMfaMailer implements MfaMailer` | Adaptador SMTP | Envía el código con `JavaMailSender`. Rechaza los dominios reservados (RFC 2606/6761) y clasifica los fallos con códigos estables. `capturaLocal` solo si se declara y el host es de loopback. | `VerificacionSmtp`, `notificaciones:CorreoAvisos` (usa `reservado`) | `ObjectProvider<JavaMailSender>`, `SeguridadProperties`, `@Value` | OTP por correo | Profundo (`ARCHIVOS/14`, lote 5) |
| 58 | `MfaEnvioException.java` (20 l.) | `class MfaEnvioException extends RuntimeException` | Excepción | Fallo SMTP con un código estable (`SMTP_AUTENTICACION`, `SMTP_TLS`…). Nunca incluye el código ni el destinatario. | `MfaMailer`, `MfaService`, `SmtpMfaMailer` | — | OTP por correo | Profundo (`ARCHIVOS/14`, lote 5) |
| 59 | `VerificacionSmtp.java` (50 l.) | `@Component class VerificacionSmtp implements SmartInitializingSingleton` | Guarda de arranque | Con OTP por correo y SMTP real, ejecuta `testConnection()` sin enviar nada. Si falla, deja de **ofrecer** el correo, pero no detiene el sistema. | Spring | `ObjectProvider<JavaMailSender>`, `MfaMailer`, `MfaDisponibilidad` | Arranque | Profundo (`ARCHIVOS/14`, lote 5) |
| 60 | `GuardiaSmtpRelajado.java` (48 l.) | `@Component class GuardiaSmtpRelajado` | Guarda de arranque | Si el SMTP relaja TLS, autenticación o identidad y el host **no** es de loopback, el arranque falla. | Spring | `Environment` | Arranque | Profundo (`ARCHIVOS/14`, lote 5) |
| 61 | `GuardiaTotpLaboratorio.java` (39 l.) | `@Component class GuardiaTotpLaboratorio` | Guarda de arranque | `totp-disponible=true` solo con el perfil `test`, o con `staging` si `totp-autorizado-staging=true`, cookie Secure y sin modo local. En otro caso el arranque falla. | Spring | `Environment`, `@Value` | Arranque | Profundo (`ARCHIVOS/14`, lote 5) |
| 62 | `DiagnosticoClaveTotp.java` (77 l.) | `@Component class DiagnosticoClaveTotp implements ApplicationRunner` | Diagnóstico de arranque | Cuenta los factores cifrados con otra clave. Advierte, o aborta si son de las organizaciones de `dominios-continuidad`. No descifra ni modifica nada. | Spring | `MfaDisponibilidad`, `JdbcTemplate`, `MfaCripto`, `@Value` | Arranque | Profundo (`ARCHIVOS/14`, lote 5) |

## 8. `seguridad/web/` y `seguridad/web/dto/`

| # | Archivo | Declara | Categoría | Responsabilidad y efecto | Usado por | Depende de | Flujo | Doc |
|---|---|---|---|---|---|---|---|---|
| 63 | `AuthController.java` (74 l.) | `@RestController @RequestMapping("/api/auth") class AuthController` | Controlador REST | `POST /login` (IP = `getRemoteAddr()`, cabecera opcional de modo); `GET /me` (filtra `PERM_` y arma el perfil); `POST /logout` (204 y borra las cookies); `POST /password` (204). | HTTP (frontend `features/auth/api/authApi.ts`) | `AuthService`, `CambioPasswordService`, `SesionCookies` | Login, `/me`, logout, contraseña | **Profundo** (`ARCHIVOS/04`) |
| 64 | `MfaController.java` (111 l.) | `@RestController @RequestMapping("/api/auth/mfa") class MfaController` con `record VerificarRequest` y `ReenviarRequest` | Controlador REST | 9 endpoints. `verificar` emite la cookie solo tras superar el segundo factor. | HTTP (`features/auth`, `features/mfa`) | `MfaService`, `SesionCookies` | MFA | Profundo (`ARCHIVOS/15`, lote 5) |
| 65 | `AdminController.java` (147 l.) | `@RestController @RequestMapping("/api/admin") class AdminController` | Controlador REST | 13 endpoints, cada uno con `@PreAuthorize` (`USUARIOS_*`, `ROLES_*`, `AUDITORIA_LEER`). Las operaciones que exigen cambio de contraseña o restablecen MFA piden además `SEGURIDAD_CONFIGURAR`. | HTTP (`features/admin/api/adminApi.ts`) | `UsuarioAdminService`, `RolAdminService`, `AuditoriaConsultaService` | Administración | Profundo (`ARCHIVOS/12`, lote 5) |
| 66 | `SeguridadController.java` (41 l.) | `@RestController @RequestMapping("/api/seguridad") class SeguridadController` | Controlador REST | `GET /politica` (`SEGURIDAD_LEER`) y `PUT /politica` (`SEGURIDAD_CONFIGURAR`). | HTTP (`features/seguridad/api/seguridadApi.ts`) | `PoliticaAutenticacionService` | Política | **Profundo** (`ARCHIVOS/08`) |
| 67 | `GlobalExceptionHandler.java` (86 l.) | `@RestControllerAdvice class GlobalExceptionHandler extends ResponseEntityExceptionHandler` | Errores (transversal) | `ApiException` → estado y código (con `Retry-After`); `AccessDeniedException` → 403; tipo inválido → 400; bloqueo optimista o violación de integridad → 409; archivo grande → 413; validación → 400 `VALIDACION_FALLIDA` (solo nombres de campo); MVC → 404 o 400; inesperado → 500 con log de correlación, sin mensaje. | Spring MVC (todo el monolito) | `ApiError`, `ApiException` | Todos | Profundo (`ARCHIVOS/10`, lote 5) |
| 68 | `ApiException.java` (43 l.) | `class ApiException extends RuntimeException` | Excepción de negocio | Lleva estado, código estable, mensaje seguro, `reintentarEnSegundos` y `motivos`. Fábricas `credencialesInvalidas()` y `noEncontrado()`. | **46 archivos** de 10 módulos | `HttpStatus` | Todos | Profundo (`ARCHIVOS/10`, lote 5) |
| 69 | `ApiError.java` (20 l.) | `record ApiError(codigo, mensaje, timestamp, correlacion, motivos)` | DTO de error | Cuerpo JSON uniforme; `motivos` solo si no es nulo. | `GlobalExceptionHandler` | Jackson `@JsonInclude` | Todos | Profundo (`ARCHIVOS/10`, lote 5) |
| 70 | `web/dto/Dtos.java` (238 l.) | `final class Dtos` con 28 `record` anidados (`LoginRequest`, `LoginResponse`, `PerfilResponse`, `CambioPasswordRequest`…) | DTO | Contratos de la API con Bean Validation (`SIN_NUL` rechaza U+0000). `toString` oculta contraseñas y tokens. `LoginRequest.isIdentificadorUnico`: dominio **o** `organizacionId`, exactamente uno. | 24 archivos, incluidos `agentes`, `incidentes`, `notificaciones`… | Jakarta Validation | Todos | Profundo: 28/28 records (`ARCHIVOS/03`, `08` §5 y `17`, lote 5) |

Nota sobre el n.º 70: `grep -c 'public record'` devuelve **28**.

## 9. Configuración que gobierna el módulo (fuera del paquete)

| Archivo | Claves relevantes (sin secretos) | Efecto |
|---|---|---|
| `backend/src/main/resources/application.properties` | `incidesec.sesion.ttl-minutos=480`, `inactividad-segundos=1800`, `cookie.secure=${…:true}`, `modo-local=${…:false}`, `bearer-habilitado=${…:false}`, `limpieza-activa=${…:false}`, `retencion-dias=30`; `incidesec.cors.origins=${INCIDESEC_CORS_ORIGINS:http://localhost:5173}`; `incidesec.login.*` (5 / 30 / 100 / 15 / 100); `incidesec.seguridad.mfa.totp-disponible=false`, `correo-disponible=false`; `incidesec.mfa.*` (TTL 10, intentos 5, reenvíos 3…) | Valores de producción por defecto |
| `backend/src/main/resources/application-staging.properties` | `server.forward-headers-strategy=native`, `server.tomcat.remoteip.*`, `cookie.secure=true`, `modo-local=false`, `bearer-habilitado=false`, `limpieza-activa=true`, `totp-autorizado-staging`, `server.error.include-*=never` | Demo privada detrás de Caddy |
| `backend/src/main/resources/application-test.properties` | `bearer-habilitado=true`, `bcrypt-strength=4`, `login.max-intentos-ip=1000` | Laboratorio y pruebas; las guardas `PerfilTestGuard` y `SecurityConfig.passwordEncoder` lo restringen |

Los valores de los secretos (`INCIDESEC_MFA_SECRET`, `INCIDESEC_MFA_TOTP_KEY`, SMTP y bootstrap) llegan por variables de entorno. No se leyeron ni se documentan.

## 10. Pruebas del módulo (`backend/src/test/java/com/incidesec/backend/seguridad/`)

- **Total:** 55 archivos de prueba, medidos con `find`: 34 `*Test.java`, 20 `*IT.java` y una base abstracta.
- **Unitarias (`*Test`, 34):** `SecurityConfigTest`, `SeguridadPropertiesTest`, `ConfiguracionMfaSeguraTest`, `DatosMaestrosSqlTest`, `MarcaTiempoTest`, `DiagnosticoClaveTotpTest`, `GuardiaSmtpRelajadoTest`, `GuardiaTotpLaboratorioTest`, `MfaCriptoTest`, `MfaCriptoVersionTest`, `MfaDisponibilidadTest`, `SmtpMfaMailerTest`, `TotpTest`, `VerificacionSmtpTest`, `PermisosCatalogoTest`, `PropsTest`, `ProteccionCsrfTest`, `SesionAutenticadorTest`, `SesionCookieFilterTest`, `SesionCookiesTest`, `AuditoriaServiceTest`, `AuthServiceTest`, `BootstrapRunnerTest`, `EmisorSesionTest`, `LimitadorLoginTest`, `PerfilTestGuardTest`, `PoliticaPasswordTest`, `PoliticaVencimientoTest`, `RolAdminServiceTest`, `SesionServiceTest`, `TokenServiceTest`, `UsuarioAdminServiceTest`, `FugasDeSecretosTest` y `LoginRequestValidationTest`.
- **Integración (`*IT`, 20):** `AdminIT`, `AuditoriaBootstrapIT`, `AuthIT`, `CambioPasswordIT`, `ExigirCambioPasswordIT`, `FuerzaBrutaIT`, `InactividadRealIT`, `MailpitRealIT`, `MfaDisponibilidadIT`, `MfaFuncionalIT` (838 l.), `MfaSmtpCaidoIT`, `PoliticaPrivilegiosIT`, `RbacModulosNuevosIT`, `RolesAuditoriaIT`, `SeguridadPoliticaIT`, `SesionConcurrenciaIT`, `SesionCookieIT`, `SesionesIT`, `SesionHttpRealIT` y `SesionLaboratorioIT`.
- **Base común:** `IntegracionBase` (clase abstracta).
- En esta fase **no se ejecutó ninguna prueba**.

## Apéndice A. Rutas completas relativas al repositorio (70)

```text
backend/src/main/java/com/incidesec/backend/seguridad/Permisos.java
backend/src/main/java/com/incidesec/backend/seguridad/config/SecurityConfig.java
backend/src/main/java/com/incidesec/backend/seguridad/config/SeguridadProperties.java
backend/src/main/java/com/incidesec/backend/seguridad/entidad/EventoAuditoria.java
backend/src/main/java/com/incidesec/backend/seguridad/entidad/HistorialContrasena.java
backend/src/main/java/com/incidesec/backend/seguridad/entidad/MarcaTiempo.java
backend/src/main/java/com/incidesec/backend/seguridad/entidad/Organizacion.java
backend/src/main/java/com/incidesec/backend/seguridad/entidad/Permiso.java
backend/src/main/java/com/incidesec/backend/seguridad/entidad/PoliticaAutenticacion.java
backend/src/main/java/com/incidesec/backend/seguridad/entidad/Rol.java
backend/src/main/java/com/incidesec/backend/seguridad/entidad/Sesion.java
backend/src/main/java/com/incidesec/backend/seguridad/entidad/Usuario.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/Base32.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/Desafio.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/DesafioRepositorio.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/DiagnosticoClaveTotp.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/FactorMfa.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/FactorMfaRepositorio.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/GuardiaSmtpRelajado.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/GuardiaTotpLaboratorio.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/JdbcDesafioRepositorio.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/MfaCripto.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/MfaDisponibilidad.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/MfaEnvioException.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/MfaMailer.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/MfaService.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/SmtpMfaMailer.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/Totp.java
backend/src/main/java/com/incidesec/backend/seguridad/mfa/VerificacionSmtp.java
backend/src/main/java/com/incidesec/backend/seguridad/repositorio/EventoAuditoriaRepository.java
backend/src/main/java/com/incidesec/backend/seguridad/repositorio/HistorialContrasenaRepository.java
backend/src/main/java/com/incidesec/backend/seguridad/repositorio/OrganizacionRepository.java
backend/src/main/java/com/incidesec/backend/seguridad/repositorio/PermisoRepository.java
backend/src/main/java/com/incidesec/backend/seguridad/repositorio/PoliticaAutenticacionRepository.java
backend/src/main/java/com/incidesec/backend/seguridad/repositorio/RolRepository.java
backend/src/main/java/com/incidesec/backend/seguridad/repositorio/SesionRepository.java
backend/src/main/java/com/incidesec/backend/seguridad/repositorio/UsuarioRepository.java
backend/src/main/java/com/incidesec/backend/seguridad/seguridad/ProteccionCsrf.java
backend/src/main/java/com/incidesec/backend/seguridad/seguridad/RotadorSesion.java
backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionAutenticador.java
backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionAuthentication.java
backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionCookieFilter.java
backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionCookies.java
backend/src/main/java/com/incidesec/backend/seguridad/seguridad/UsuarioAutenticado.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuditoriaConsultaService.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuditoriaService.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuthService.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/BootstrapRunner.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/BootstrapService.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/CambioPasswordService.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/EmisorSesion.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/LimitadorLogin.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/LimpiezaSesionesJob.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/PerfilTestGuard.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/PoliticaAutenticacionService.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/PoliticaPassword.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/PoliticaVencimiento.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/ResultadoLogin.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/RolAdminService.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/SesionService.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/TokenService.java
backend/src/main/java/com/incidesec/backend/seguridad/servicio/UsuarioAdminService.java
backend/src/main/java/com/incidesec/backend/seguridad/web/AdminController.java
backend/src/main/java/com/incidesec/backend/seguridad/web/ApiError.java
backend/src/main/java/com/incidesec/backend/seguridad/web/ApiException.java
backend/src/main/java/com/incidesec/backend/seguridad/web/AuthController.java
backend/src/main/java/com/incidesec/backend/seguridad/web/GlobalExceptionHandler.java
backend/src/main/java/com/incidesec/backend/seguridad/web/MfaController.java
backend/src/main/java/com/incidesec/backend/seguridad/web/SeguridadController.java
backend/src/main/java/com/incidesec/backend/seguridad/web/dto/Dtos.java
```
