# Guía completa del módulo de seguridad de IncideSec

Guía didáctica para estudiar y defender el código. Todo lo que se afirma sale de los archivos del repositorio (rutas relativas a `backend/src/main/java/com/incidesec/backend/seguridad/`, salvo indicación). Fecha de redacción: 2026-11-08. Los resultados de pruebas citados son los del informe `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`; **no se reejecutaron** al escribir esta guía.

Cómo usarla: lea A (conceptos) si algo le suena a jerga; B y C para ubicar cada archivo; D, I, N para seguir flujos completos; O para preparar la defensa.

Abreviaturas: `org` = organización (la empresa/cliente); "paquete" = carpeta de código Java; `PK` clave primaria; `FK` clave foránea.

---

## A. Fundamentos (cada concepto, ligado a una clase real)

### A.1 Java
Lenguaje compilado, fuertemente tipado. Cada archivo `.java` define una clase (o `record`, `interface`). `mvn package` compila a bytecode que ejecuta la JVM (`java -jar ...`). Este proyecto usa **Java 21**: por eso hay `record` (clases inmutables compactas) como `Dtos.LoginRequest` o `UsuarioAutenticado(usuarioId, organizacionId, sesionId, correo, nombre)`, y `Optional`, `List.of`, `Duration`, `Instant`.

### A.2 Spring Framework y Spring Boot
- **Spring Framework**: contenedor que crea y conecta objetos ("beans"). Usted no escribe `new AuthService(...)`; Spring lo hace.
- **Spring Boot**: arranca todo con valores razonables. `BackendApplication.java` tiene `@SpringBootApplication` y un `main` que llama a `SpringApplication.run`. Eso (1) escanea el paquete `com.incidesec.backend` buscando clases anotadas (`@Service`, `@RestController`, `@Component`, `@Configuration`, `@Repository`), (2) lee `application.properties`, (3) abre Tomcat embebido en el puerto 8080 (no se fija `server.port`, se usa el valor por defecto), (4) conecta a la base.
- Versión: Spring Boot **4.1.2** (`backend/pom.xml`, parent `spring-boot-starter-parent`).

### A.3 Inyección de dependencias
Una clase declara lo que necesita en su constructor y Spring se lo entrega. Ejemplo `AuthService` (constructor): recibe `OrganizacionRepository`, `UsuarioRepository`, `SesionService`, `PasswordEncoder`, `EmisorSesion`, `AuditoriaService`, `LimitadorLogin`, `MfaService`, `SeguridadProperties`. Ventajas: se puede probar con objetos falsos (Mockito en `AuthServiceTest`) y las dependencias quedan explícitas. Desde 2026-11-09 `MfaService` se inyecta directamente: los beans MFA se cargan siempre y cada método se activa con `incidesec.seguridad.mfa.totp-disponible` o `correo-disponible` (ya no hay `Optional<MfaService>` ni `incidesec.mfa.enabled`).

### A.4 Capas: controlador, servicio, DTO, entidad, repositorio
| Capa | Qué hace | Ejemplo real |
|---|---|---|
| Controlador (`@RestController`) | Recibe HTTP, valida forma de la entrada, llama al servicio, devuelve JSON. Sin lógica de negocio | `web/AuthController` |
| DTO (Data Transfer Object) | Forma exacta del JSON de entrada/salida. Nunca expone `password_hash` | `web/dto/Dtos.java` (`LoginRequest`, `LoginResponse`, `PerfilResponse`...) |
| Servicio (`@Service`) | Reglas de negocio y transacciones | `servicio/AuthService`, `UsuarioAdminService` |
| Entidad (`@Entity`) | Objeto Java que representa una fila de una tabla | `entidad/Usuario` ↔ tabla `usuarios` |
| Repositorio | Acceso a datos (consultas) | `repositorio/UsuarioRepository` |

### A.5 API REST, HTTP y JSON
Una API REST expone recursos por URL y usa los verbos HTTP: `GET` leer, `POST` crear/acción, `PUT` reemplazar, `PATCH` modificar parcialmente. La respuesta lleva un **código de estado**: 200 OK, 201 creado, 204 sin contenido, 400 entrada inválida, 401 no autenticado, 403 sin permiso, 404 no existe, 409 conflicto, 429 demasiados intentos, 500 error interno. Los cuerpos viajan en **JSON** (`{"dominio":"lab-a.example","correo":"...","password":"..."}`). Spring convierte JSON ↔ `record` automáticamente (`@RequestBody`). "Stateless" = el servidor no recuerda al cliente entre peticiones; el cliente manda su token en cada una.

### A.6 Maven
`backend/pom.xml` declara dependencias (qué bibliotecas usa) y plugins. Comandos: `mvn test` (unitarias), `mvn verify -Pintegracion` (integración), `mvn package` (genera `target/backend-0.0.1-SNAPSHOT.jar`). Dependencias clave: `spring-boot-starter-webmvc` (web), `-security`, `-data-jpa`, `-validation`, `-mail`, `postgresql` (driver, scope runtime), y de pruebas `-test`, `-webmvc-test`, `-security-test`, `greenmail-junit5`.

### A.7 JDBC, JPA e Hibernate
- **JDBC**: API de Java para hablar con bases de datos (enviar SQL). El driver `org.postgresql` la implementa. La **URL JDBC** `jdbc:postgresql://localhost:5432/Incidesec_test` dice: protocolo, servidor, puerto, nombre de la base.
- **JPA**: estándar para mapear clases a tablas (`@Entity`, `@Table`, `@Column`). **Hibernate** es la implementación que genera el SQL. **Spring Data JPA** agrega interfaces como `JpaRepository` que ya traen `save`, `findById`, etc., y permite escribir consultas con `@Query`.
- En este proyecto `spring.jpa.hibernate.ddl-auto=validate`: Hibernate **solo comprueba** que las tablas coincidan con las entidades; jamás crea ni cambia tablas.
- Se usa también `JdbcTemplate`/`NamedParameterJdbcTemplate` (SQL directo) en: `AuditoriaConsultaService`, `JdbcDesafioRepositorio`, `BootstrapRunner` y `PerfilTestGuard` (para `SELECT current_database()`).

### A.8 PostgreSQL
Motor de base de datos relacional. Escucha por defecto en el **puerto 5432**. Aquí guarda las 34 tablas del esquema (`docs/IncideSec_Esquema_Completo_34_Tablas.sql`). Impone reglas que el código no puede saltarse: claves únicas, claves foráneas, `CHECK`, y un **trigger** que impide modificar o borrar auditoría. Ver G.

### A.9 Transacciones
Una transacción agrupa operaciones: o se aplican todas (`COMMIT`) o ninguna (`ROLLBACK`). `@Transactional` en un método de servicio abre la transacción. Ejemplo: `UsuarioAdminService.crear` inserta el usuario, asigna roles y escribe la auditoría; si algo falla, no queda nada a medias. `AuditoriaService.registrar` usa `PROPAGATION_REQUIRES_NEW` (transacción propia) para que un rollback del llamador no borre el evento (ver K).

### A.10 Spring Security
Módulo que intercepta cada petición con una cadena de filtros (`SecurityFilterChain`) antes de llegar al controlador. Decide: ¿quién es? (**autenticación**) y ¿qué puede hacer? (**autorización**). Aquí se configura en `config/SecurityConfig.java`. Ver E.

### A.11 Autenticación, autorización y sesiones
- **Autenticación**: demostrar quién es (correo + contraseña → `AuthService.login`).
- **Autorización**: qué puede hacer (permisos `PERM_*` + `@PreAuthorize`).
- **Sesión**: periodo en que ya se autenticó. Aquí la sesión es una **fila de la tabla `sesiones`** + una cookie HttpOnly con un token opaco que apunta a ella (sin JWT desde 2026-11-09). Ver F y R.

### A.12 Token opaco en cookie (sustituye al JWT desde 2026-11-09)
Hasta el 2026-11-09 la sesión llevaba un JWT HS256. Se eliminó: `JwtConfig` y `oauth2-resource-server` ya no existen (commit `71b3363`). Ahora el token es un valor aleatorio de 32 bytes (`SecureRandom`, base64url, 43 caracteres) que viaja en la cookie `__Host-incidesec_sid` (HttpOnly). En BD solo se guarda su SHA-256. Un valor con otra forma (por ejemplo, un JWT antiguo con puntos) se rechaza sin consultar la BD. Lo genera `TokenService.generar`; lo leen `SesionCookieFilter` y `SesionAutenticador`. Decisión D99.

### A.13 BCrypt
Función de hash de contraseñas lenta a propósito y con *sal* aleatoria incluida en el resultado (`$2a$12$...`). No se puede revertir; se verifica con `encoder.matches(claveEscrita, hashGuardado)`. El "coste" (12 en producción; 4 solo en el perfil `test`) es el número de rondas (2^coste). Clase: `BCryptPasswordEncoder`, creada en `SecurityConfig.passwordEncoder`. La columna es `usuarios.password_hash`.

---

## B. Arquitectura modular en capas

Todo el módulo vive bajo `.../backend/seguridad`. Cada paquete tiene una responsabilidad y solo depende "hacia abajo":

| Paquete | Responsabilidad | Clases |
|---|---|---|
| `web` | Entrada/salida HTTP, errores uniformes | `AuthController`, `AdminController`, `MfaController`, `GlobalExceptionHandler`, `ApiException`, `ApiError` |
| `web/dto` | Formas JSON y validaciones de entrada | `Dtos` (todos los records) |
| `servicio` | Reglas de negocio, transacciones, auditoría, límites | `AuthService`, `EmisorSesion`, `SesionService`, `TokenService`, `LimitadorLogin`, `PoliticaPassword`, `AuditoriaService`, `AuditoriaConsultaService`, `UsuarioAdminService`, `RolAdminService`, `BootstrapService`, `BootstrapRunner`, `PerfilTestGuard`, `LimpiezaSesionesJob` |
| `seguridad` | Traduce la cookie (o el token de laboratorio) en identidad verificada en BD | `SesionAutenticador`, `SesionCookieFilter`, `SesionAuthentication`, `UsuarioAutenticado` |
| `config` | Seguridad HTTP, CORS, propiedades | `SecurityConfig`, `SeguridadProperties` |
| `entidad` | Mapeo JPA de 6 tablas | `Organizacion`, `Usuario`, `Rol`, `Permiso`, `Sesion`, `EventoAuditoria` |
| `repositorio` | Consultas | `OrganizacionRepository`, `UsuarioRepository`, `RolRepository`, `PermisoRepository`, `SesionRepository`, `EventoAuditoriaRepository` |
| `mfa` | Segundo factor por correo (apagado) | `MfaService`, `Desafio`, `DesafioRepositorio`, `JdbcDesafioRepositorio`, `MfaMailer`, `SmtpMfaMailer`, `MfaEnvioException` |
| (raíz) | Catálogo de permisos | `Permisos` |

### B.1 Diagrama de dependencias (PlantUML, solo dependencias presentes en los constructores)
```plantuml
@startuml
skinparam componentStyle rectangle
package web {
  [AuthController] [AdminController] [MfaController] [GlobalExceptionHandler]
}
package servicio {
  [AuthService] [EmisorSesion] [SesionService] [TokenService] [LimitadorLogin]
  [AuditoriaService] [AuditoriaConsultaService] [UsuarioAdminService] [RolAdminService]
  [BootstrapRunner] [BootstrapService]
}
package mfa { [MfaService] [MfaMailer] [DesafioRepositorio] }
package seguridad { [SesionAutenticador] [SesionCookieFilter] }
package config { [SecurityConfig] }
package repositorio {
  [OrganizacionRepository] [UsuarioRepository] [RolRepository]
  [PermisoRepository] [SesionRepository] [EventoAuditoriaRepository]
}
database PostgreSQL

[AuthController] --> [AuthService]
[AdminController] --> [UsuarioAdminService]
[AdminController] --> [RolAdminService]
[AdminController] --> [AuditoriaConsultaService]
[MfaController] --> [MfaService]

[AuthService] --> [OrganizacionRepository]
[AuthService] --> [UsuarioRepository]
[AuthService] --> [SesionService]
[AuthService] --> [EmisorSesion]
[AuthService] --> [AuditoriaService]
[AuthService] --> [LimitadorLogin]
[AuthService] ..> [MfaService] : Optional
[EmisorSesion] --> [TokenService]
[EmisorSesion] --> [SesionRepository]
[EmisorSesion] --> [SesionService]
[EmisorSesion] --> [AuditoriaService]
[TokenService] : token opaco (sin firma)
[SesionService] --> [SesionRepository]
[AuditoriaService] --> [EventoAuditoriaRepository]
[UsuarioAdminService] --> [UsuarioRepository]
[UsuarioAdminService] --> [RolRepository]
[UsuarioAdminService] --> [SesionRepository]
[UsuarioAdminService] --> [OrganizacionRepository]
[UsuarioAdminService] --> [AuditoriaService]
[RolAdminService] --> [RolRepository]
[RolAdminService] --> [PermisoRepository]
[RolAdminService] --> [UsuarioRepository]
[RolAdminService] --> [AuditoriaService]
[BootstrapRunner] --> [BootstrapService]
[BootstrapService] --> [OrganizacionRepository]
[BootstrapService] --> [PermisoRepository]
[BootstrapService] --> [RolRepository]
[BootstrapService] --> [UsuarioRepository]
[BootstrapService] --> [AuditoriaService]
[MfaService] --> [DesafioRepositorio]
[MfaService] --> [MfaMailer]
[MfaService] --> [EmisorSesion]
[MfaService] --> [AuditoriaService]
[MfaService] --> [LimitadorLogin]
[SecurityConfig] --> [SesionCookieFilter]
[SesionCookieFilter] --> [SesionAutenticador]
[SesionAutenticador] --> [SesionRepository]
[SesionAutenticador] --> [UsuarioRepository]
[SesionAutenticador] --> [OrganizacionRepository]
[SesionAutenticador] --> [SesionService]

[OrganizacionRepository] --> PostgreSQL
[UsuarioRepository] --> PostgreSQL
[RolRepository] --> PostgreSQL
[PermisoRepository] --> PostgreSQL
[SesionRepository] --> PostgreSQL
[EventoAuditoriaRepository] --> PostgreSQL
[AuditoriaConsultaService] --> PostgreSQL : JDBC
[DesafioRepositorio] --> PostgreSQL : JDBC
@enduml
```
Nota: `PasswordEncoder` (de `SecurityConfig`) lo usan `AuthService`, `UsuarioAdminService` y `BootstrapService`; no se dibuja para no saturar.

---

## C. Inventario de archivos

Convención de las tablas: **Usa** = a quién llama; **Lo invocan** = quién lo llama; **Tablas** = tablas PostgreSQL que lee (R) o escribe (W).

### C.1 Arranque y configuración
> Desde 2026-11-08 el arranque cotidiano se hace con `backend/scripts/iniciar.cmd dev|lab` (envoltorio de `iniciar.ps1`, que reutiliza `iniciar-laboratorio.ps1`). Carga la configuración no sensible de `backend/config/local.psd1`, los secretos desde variables de entorno o desde archivos DPAPI en `%LOCALAPPDATA%\IncideSec`, verifica `current_database()` y **no ejecuta bootstrap** salvo `lab -Bootstrap`. Los pasos internos y su explicación están en `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` (el bootstrap en sí sigue descrito en la sección I).

| Archivo | Responsabilidad / métodos | Usa | Lo invocan | Tablas |
|---|---|---|---|---|
| `backend/BackendApplication.java` | `main` → `SpringApplication.run`. `@SpringBootApplication` activa el escaneo | Spring | JVM | — |
| `resources/application.properties` | Propiedades: BD por `${INCIDESEC_DB_*}`, `ddl-auto=validate`, `incidesec.sesion.*` (`ttl-minutos`=480, `inactividad-segundos`=1800, cookie, modo local, bearer de laboratorio), CORS (`incidesec.cors.origins`), multipart (`max-file-size=11MB`, `max-request-size=12MB`), directorios privados de logotipos y evidencias (`${INCIDESEC_LOGO_DIR:}`, `${INCIDESEC_EVIDENCIAS_DIR:}`), límites de login (5 cuenta+IP, 30 cuenta global, 100 por IP, ventana 15 min, 100 filas de auditoría), MFA (`incidesec.mfa.*` y `incidesec.seguridad.mfa.*`; métodos apagados), bootstrap (apagado; la base permitida es la constante `Incidesec_test`, D107) | — | Spring | — |
| `resources/application-test.properties` | Perfil `test`: BD por `${INCIDESEC_TEST_DB_*}`, `incidesec.bcrypt-strength=4`, `login.max-intentos-ip=1000`, bootstrap apagado. Está en `src/main/resources`, por eso viaja dentro del jar | — | Spring con `--spring.profiles.active=test` | — |
| `config/SeguridadProperties.java` | `@ConfigurationProperties("incidesec")`: record con sub-records `Sesion` (cookie y bearer de laboratorio), `Cors`, `Login`, `Mfa` (`totp-disponible`, `correo-disponible`), `Bootstrap` y `bcryptStrength` (defecto 12). Los `toString` ocultan secretos | — | casi todos los servicios | — |
| `seguridad/SesionCookies.java` | Cookie de sesión (`__Host-incidesec_sid`, HttpOnly, Secure, SameSite=Strict; sin Domain), cookie `XSRF-TOKEN`, cabeceras `X-XSRF-TOKEN` y `X-Incidesec-Token-Mode`. Valida el nombre (con `secure=true` debe empezar por `__Host-`) | `SeguridadProperties` | `SesionCookieFilter`, `AuthController`, `MfaController` | — |
| `config/SecurityConfig.java` | `filtros(...)` define la cadena; `passwordEncoder(...)` (BCrypt; coste < 10 solo con perfil `test`); `cors(...)` (bean `@Bean("corsConfigurationSource")`, con `DELETE` permitido desde `bb6a221`; la lista blanca `incidesec.cors.origins` se aplica desde ese commit, D62) + `validarOrigenes`; `resolvedorSinRutasPublicas`; `escribir` (JSON de 401/403) | `SesionCookieFilter`, `SeguridadProperties` | Spring | — |
| `Permisos.java` | Constantes y `CATALOGO` (Map código→descripción) de **18 permisos** (cifra actual; D75): seguridad (`USUARIOS_LEER/CREAR/EDITAR`, `ROLES_LEER/ASIGNAR/GESTIONAR`, `AUDITORIA_LEER`; 7), incidentes (6), riesgos (2), `ORGANIZACION_CONFIGURAR` (1, módulo de organización desde `bb6a221`; ver `GUIA_COMPLETA_MODULO_ORGANIZACION.md`) y `EVIDENCIAS_LEER` / `EVIDENCIAS_GESTIONAR` (2, módulo de evidencias; ver `GUIA_COMPLETA_MODULO_EVIDENCIAS.md`) | — | `BootstrapService`, `IntegracionBase` | alimenta `permisos` (W, vía bootstrap) |

### C.2 Entidades (mapeo JPA)
| Archivo | Tabla | Notas |
|---|---|---|
| `entidad/Organizacion.java` | `organizaciones` | `nombre`, `dominio`, `activa`; `estaVigente()` (activa y sin `deleted_at`) |
| `entidad/Usuario.java` | `usuarios` | `@Version` (bloqueo optimista), `organizacionId` no actualizable, `passwordHash`, `activo`, `deletedAt`; `estaVigente()` |
| `entidad/Rol.java` | `roles` | `codigo`, `nombre`, `setNombre` |
| `entidad/Permiso.java` | `permisos` | catálogo global |
| `entidad/Sesion.java` | `sesiones` | implementa `Persistable<UUID>`: el id se asigna antes de guardar, así `save` hace INSERT directo. `estaActiva(ahora)` = no revocada y `expiraAt > ahora` |
| `entidad/EventoAuditoria.java` | `eventos_auditoria` | todas las columnas `updatable=false` (append-only). Mapea `despues` (JSON); la columna `antes` existe en BD pero la entidad no la usa |

### C.3 Repositorios
| Archivo | Métodos importantes | Tablas |
|---|---|---|
| `repositorio/OrganizacionRepository` | `findByIdAndDeletedAtIsNull`, `buscarPorDominio` (minúsculas), `bloquear` (`PESSIMISTIC_WRITE`: `SELECT ... FOR UPDATE` para serializar cambios de administradores) | organizaciones R |
| `repositorio/UsuarioRepository` | `buscarPorCorreo(org, correo)`, `findByIdAndOrganizacionIdAndDeletedAtIsNull`, `permisosDe` (join usuario_roles→roles→rol_permisos→permisos), `rolesDe`, `rolesDeOrganizacion`, `contarAdminsActivos`, `quitarRoles` (DELETE), `asignarRol` (INSERT ... ON CONFLICT DO NOTHING) | usuarios R/W; usuario_roles, roles, rol_permisos, permisos R; usuario_roles W |
| `repositorio/RolRepository` | `buscarPorCodigo`, `findByOrganizacionIdAndIdIn...`, `permisosDeOrganizacion`, `permisosDeRol`, `quitarPermisos`, `asignarPermiso` | roles R/W; rol_permisos R/W |
| `repositorio/PermisoRepository` | `findByCodigoIn` + los de `JpaRepository` | permisos R/W |
| `repositorio/SesionRepository` | `buscar(id, org, usuario)`, `revocar`, `extender`, `revocarTodasDe`, `eliminarVencidasAntesDe` (todas con `organizacion_id` en el filtro) | sesiones R/W |
| `repositorio/EventoAuditoriaRepository` | solo `save` (heredado) | eventos_auditoria W |

### C.4 Servicios
| Archivo | Responsabilidad y métodos | Usa | Lo invocan | Tablas |
|---|---|---|---|---|
| `servicio/AuthService` | `login(req, ip)`, `logout(principal)`, `perfil(principal, permisos)`, `auditarFallo` | repos org/usuario, `SesionService`, `PasswordEncoder`, `EmisorSesion`, `AuditoriaService`, `LimitadorLogin`, `MfaService` opc. | `AuthController` | organizaciones R, usuarios R, usuario_roles/roles R |
| `servicio/EmisorSesion` | `emitir(org, usuario)` (transacción corta, M2): bloquea la fila del usuario con `UsuarioRepository.bloquear`, comprueba que el hash validado sigue vigente, genera el id de sesión y el token opaco, guarda `Sesion` con su hash y audita `LOGIN_EXITOSO` | `TokenService`, `SesionRepository`, `SesionService`, `AuditoriaService` | `AuthService`, `MfaService` | sesiones W, eventos_auditoria W |
| `servicio/TokenService` | `generar()` (32 bytes de `SecureRandom` en base64url), `formaValida(token)` (43 caracteres), `hash(token)` SHA-256 hex | — | `EmisorSesion`, `AuthService`, `SesionAutenticador` | — |
| `servicio/SesionService` | `expiracionInicial`, `renovarSiHaceFalta`, `revocar`, `revocarTodas`, `limpiarVencidas` | `SesionRepository` | `AuthService`, `EmisorSesion`, `SesionAutenticador`, `LimpiezaSesionesJob` | sesiones W |
| `servicio/LimitadorLogin` | `reservar`, `reservarTodos`, `liberar`, `reiniciar` (memoria, `ConcurrentHashMap`, atómico con `compute`) | `SeguridadProperties` | `AuthService`, `MfaService` | — (memoria) |
| `servicio/PoliticaPassword` | `validar(password, correo)`: ≥12 caracteres, ≤72 bytes (límite BCrypt), no repetida, no obvia, no contiene el correo | — | `UsuarioAdminService`, `BootstrapService` | — |
| `servicio/AuditoriaService` | `registrar` (tx nueva, tolerante a fallo), `registrarAtomico` (tx del llamador), `json` (valida motivo con regex) | `EventoAuditoriaRepository`, `PlatformTransactionManager` | todos los servicios | eventos_auditoria W |
| `servicio/AuditoriaConsultaService` | `consultar(...)`: filtros con listas blancas, SQL parametrizado, paginación (máx. 100) | `NamedParameterJdbcTemplate` | `AdminController` | eventos_auditoria R |
| `servicio/UsuarioAdminService` | `listar`, `crear`, `cambiarEstado`, `asignarRoles`, `listarRoles`; privados `exigirPuedeAsignar`, `exigirOtroAdminActivo`, `rolesDeLaOrganizacion` | repos, `PasswordEncoder`, `AuditoriaService` | `AdminController` | usuarios R/W, usuario_roles W, sesiones W, organizaciones (lock) |
| `servicio/RolAdminService` | `catalogo`, `obtener`, `crear`, `renombrar`, `reemplazarPermisos`; `exigirTecho`, `exigirNoProtegido` | `RolRepository`, `PermisoRepository`, `UsuarioRepository`, `AuditoriaService` | `AdminController` | roles W, rol_permisos W, permisos R |
| `servicio/BootstrapService` | `ejecutar(Bootstrap)` en una transacción (ver I) | repos, `PasswordEncoder`, `AuditoriaService` | `BootstrapRunner` | organizaciones, permisos, roles, rol_permisos, usuarios, usuario_roles W; eventos_auditoria W |
| `servicio/BootstrapRunner` | `ApplicationRunner` condicional (`incidesec.bootstrap.enabled=true`): comprueba `current_database()` y llama al servicio | `BootstrapService`, `JdbcTemplate` | Spring al arrancar | `SELECT current_database()` |
| `servicio/PerfilTestGuard` | `@Profile("test")`: aborta si la base efectiva no es `Incidesec_test` | `JdbcTemplate` | Spring | `SELECT current_database()` |
| `servicio/LimpiezaSesionesJob` | `@Scheduled` diario 03:30; solo existe con `incidesec.sesion.limpieza-activa=true` (apagado) | `SesionService` | Spring scheduler | sesiones W |

### C.5 Seguridad (autenticación por petición)
| Archivo | Responsabilidad | Usa | Lo invocan |
|---|---|---|---|
| `seguridad/SesionAutenticador` | `autenticar(token)`: valida la forma, el hash, la sesión, el usuario y la organización en BD, y carga permisos (ver E.2) | `SesionRepository`, `UsuarioRepository`, `OrganizacionRepository`, `SesionService`, `TokenService.hash` | Spring Security (configurado en `SecurityConfig`) |
| `seguridad/SesionAuthentication` | Objeto `Authentication` con el principal y las autoridades | — | `SesionAutenticador` |
| `seguridad/UsuarioAutenticado` | record principal: `usuarioId, organizacionId, sesionId, correo, nombre` | — | controladores (`@AuthenticationPrincipal`) y servicios |

### C.6 Web
| Archivo | Endpoints / responsabilidad |
|---|---|
| `web/AuthController` | `POST /api/auth/login`, `GET /api/auth/me`, `POST /api/auth/logout` |
| `web/AdminController` | `/api/admin/usuarios` (GET, POST), `/usuarios/{id}/estado` (PATCH), `/usuarios/{id}/roles` (PUT), `/roles` (GET, POST), `/roles/{id}` (GET, PUT), `/roles/{id}/permisos` (PUT), `/permisos` (GET), `/auditoria` (GET). Cada método con `@PreAuthorize("hasAuthority('PERM_...')")` |
| `web/MfaController` | `POST /api/auth/mfa/verificar` y `/reenviar`; existe solo con MFA encendido |
| `web/GlobalExceptionHandler` | Convierte excepciones en JSON uniforme `{codigo, mensaje, timestamp, correlacion}`: `ApiException`, `AccessDeniedException`→403, validación→400 `VALIDACION_FALLIDA` (solo nombres de campo), conflicto de datos→409, `MaxUploadSizeExceededException`→**413 `ARCHIVO_DEMASIADO_GRANDE`** (límite del contenedor multipart; el tope funcional lo valida cada controlador: logotipos 512 KB, evidencias 10 MB), resto→500 sin traza ni valores |
| `web/ApiException`, `web/ApiError` | Excepción de negocio con estado HTTP + código; y su cuerpo JSON |
| `web/dto/Dtos` | Records de entrada/salida con validaciones (`@NotBlank`, `@Size`, `@Pattern` sin NUL, `@AssertTrue` para "dominio o organizacionId, exactamente uno") |

### C.7 MFA (apagado por defecto; implementado y probado automáticamente, 2026-11-09; ampliado el 2026-11-10 con Mailpit local, guardia de SMTP y QR; ver J)
| Archivo | Responsabilidad |
|---|---|
| `mfa/MfaService` | Inscripción TOTP y correo, confirmación, códigos de recuperación, revocación, `verificar` del login, `reenviar`; límites y reautenticación |
| `mfa/Desafio` | record del desafío (solo guarda el HMAC del código) |
| `mfa/DesafioRepositorio` | interfaz (permite repositorio en memoria en pruebas) |
| `mfa/JdbcDesafioRepositorio` | SQL contra `desafios_verificacion` con la forma de V36 (`finalidad`, `max_reenvios`; sin `enviado_at`). Compatible desde 2026-11-09 |
| `mfa/MfaMailer`, `mfa/SmtpMfaMailer`, `mfa/MfaEnvioException` | Envío SMTP con `JavaMailSender`; el error no filtra destino ni código |
| `mfa/Totp`, `mfa/Base32` | RFC 6238 (HMAC-SHA1, 6 dígitos, 30 s, ventana ±1); decodificación Base32 |
| `mfa/MfaCripto` | AES-256-GCM para el secreto TOTP (AAD `factorId:usuarioId`, versión `v1`) y HMAC para códigos de correo y recuperación |
| `mfa/FactorMfa`, `mfa/FactorMfaRepositorio`, `mfa/MfaDisponibilidad` | Factor TOTP o CORREO (`ACTIVO`, `PENDIENTE`, `REVOCADO`) y su repositorio; disponibilidad por despliegue (falla al arrancar si faltan claves o SMTP) |
| `web/MfaController` | `/api/auth/mfa/*` (ver J) |
| `mfa/GuardiaSmtpRelajado` | Impide relajar STARTTLS o la verificación del certificado fuera de localhost (2026-11-10; D-MFA-LAB-14; `GuardiaSmtpRelajadoTest`) |

### C.8 Scripts, SQL, herramientas, Postman
| Archivo | Para qué |
|---|---|
| `backend/scripts/iniciar-laboratorio.ps1` | Arranque de laboratorio (ver H.9) |
| `backend/tools/VerificarEsquema.java` | Programa de un solo archivo que, por JDBC y solo lectura, imprime base efectiva y cuenta tablas/columnas/FK |
| `backend/sql/V35__desafios_verificacion.sql` / `_ROLLBACK.sql` | Versión provisional de la tabla del MFA. **Obsoleta, nunca aplicada** (sustituida por V36) |
| `backend/sql/V36__autenticacion_politicas_mfa.sql` | Tablas de política, historial, factores, desafíos y códigos de recuperación. **Aplicada solo en `Incidesec_test`** (2026-11-09) |
| `backend/sql/privilegios_minimos_aplicacion.sql` | Trigger anti-`TRUNCATE` y rol de aplicación. **No aplicado** |
| `backend/sql/README.md` | Cómo aplicarlos con respaldo |
| `backend/postman/*.json` | Colección (54 peticiones) y entorno sin secretos |
| `docs/IncideSec_Esquema_Completo_34_Tablas.sql` | Esquema oficial |

### C.9 Pruebas (`backend/src/test/java/com/incidesec/backend/`)
Detalle en L. Auxiliares: `GuardiaBdPruebas` (inicializador que aborta si la BD no es `Incidesec_test`), `seguridad/IntegracionBase` (clase base de los IT), `seguridad/PropsTest` (fábrica de propiedades para unitarias).

---

## D. Flujo completo de login (de "Send" en Postman a la respuesta)

**Petición**: `POST http://localhost:8080/api/auth/login` con cuerpo `{"dominio":"lab-a.example","correo":"admin@lab-a.example","password":"<clave>"}` (variables `{{baseUrl}}`, `{{dominio}}`, `{{correo}}`, `{{password}}` de Postman).

| # | Qué ocurre | Archivo y método |
|---|---|---|
| 1 | Tomcat (puerto 8080) recibe la petición y la pasa a la cadena de filtros de Spring Security | `config/SecurityConfig.filtros` |
| 2 | `SesionCookieFilter` lee la cookie de sesión (o el Bearer solo en modo laboratorio); las rutas públicas (login y MFA) ignoran una sesión existente, así que una cookie caducada no impide entrar | `SesionCookieFilter.doFilterInternal` |
| 3 | `AuthorizationFilter`: la ruta está en `permitAll()` para `POST` | `SecurityConfig.filtros` |
| 4 | Spring MVC convierte el JSON a `LoginRequest` y ejecuta Bean Validation (`@Valid`): `correo` y `password` no vacíos, máximos de longitud, sin carácter NUL, y exactamente uno entre `dominio` y `organizacionId`. Si falla → 400 `VALIDACION_FALLIDA` (solo nombres de campo) | `web/AuthController.login`, `web/dto/Dtos.LoginRequest`, `web/GlobalExceptionHandler.handleMethodArgumentNotValid` |
| 5 | El controlador llama `auth.login(req, http.getRemoteAddr())`. La IP es la del socket; `X-Forwarded-For` se ignora | `AuthController.login` |
| 6 | **Identificar la organización**: `dominio` en minúsculas → `organizaciones.buscarPorDominio`; o `findByIdAndDeletedAtIsNull(organizacionId)`. Si no existe, `org` queda `null` (no se rompe el flujo) | `AuthService.login` → `OrganizacionRepository` |
| 7 | **Limitador**: arma 3 claves con SHA-256 (IP+org, cuenta+IP, cuenta global) y llama `limitador.reservarTodos`. Reserva de forma atómica o no consume nada. Si alguna está agotada → `ApiException` 429 `DEMASIADOS_INTENTOS` con `Retry-After` | `AuthService.login` → `LimitadorLogin.reservarTodos/reservar` |
| 8 | **Buscar usuario**: `usuarios.buscarPorCorreo(org.getId(), correo)` (solo de esa organización y no eliminado) | `UsuarioRepository.buscarPorCorreo` |
| 9 | **BCrypt siempre**: `encoder.matches(password, hashDelUsuario)`; si el usuario no existe se compara contra `hashFicticio` (generado en el constructor) para que el tiempo no delate si la cuenta existe | `AuthService.login` → `BCryptPasswordEncoder` |
| 10 | Se decide el motivo de fallo (`ORG_NO_DISPONIBLE`, `USUARIO_INEXISTENTE`, `CLAVE_INCORRECTA`, `USUARIO_INACTIVO`). Si hay fallo: `auditarFallo` (tope de filas) y se lanza `ApiException.credencialesInvalidas()` → 401 `CREDENCIALES_INVALIDAS`, **siempre el mismo mensaje** | `AuthService.login/auditarFallo` |
| 11 | Éxito: se reinician los contadores de cuenta y se libera el cupo de IP | `LimitadorLogin.reiniciar/liberar` |
| 12 | Si el usuario tiene un segundo factor usable o la política lo exige → responde `mfaRequerido=true` y `desafioId`, sin cookie (ver J). POR VERIFICAR la condición exacta en `AuthService.login`. Si no: | `AuthService.login` |
| 13 | `EmisorSesion.emitir`: bloquea la fila del usuario (M2) y genera el id de sesión | `servicio/EmisorSesion.emitir` |
| 14 | **Generar el token**: `TokenService.generar()` produce 32 bytes aleatorios en base64url (43 caracteres). No contiene datos: solo vale con su hash en `sesiones` | `servicio/TokenService.generar` |
| 15 | **Cookies**: `SesionCookies` fija `__Host-incidesec_sid` (HttpOnly, Secure, SameSite=Strict, Path=/) y `XSRF-TOKEN` (legible; derivada del token con SHA-256 y el prefijo `incidesec-csrf|`). Sin JWT ni clave de firma | `seguridad/SesionCookies` |
| 16 | **Crear sesión**: `new Sesion(sesionId, orgId, usuarioId, hash(token), creadaAt, expiraAt)` y `sesiones.save` → `INSERT INTO sesiones`. Solo se guarda el SHA-256 del token. `expira_at` inicial = menor entre ahora+30 min y el techo de 8 h | `EmisorSesion.emitir`, `SesionService.expiracionInicial`, `entidad/Sesion` |
| 17 | **Auditar** `LOGIN_EXITOSO` → `INSERT INTO eventos_auditoria` en transacción propia | `AuditoriaService.registrar` |
| 18 | Respuesta `200` con `LoginResponse`: `accessToken` en `null` (solo viene en modo laboratorio con `X-Incidesec-Token-Mode: body`), `tokenType`, `expiresIn=28800`, `mfaRequerido=false`, y las cookies | `web/dto/Dtos.LoginResponse` |

**Permisos en el login**: el login es público, no requiere permiso. Los permisos se cargan **después**, en cada petición autenticada (E.2).

**Consultas SQL (Hibernate/JPA, forma simplificada)**: `select ... from organizaciones where lower(dominio)=? and deleted_at is null`; `select ... from usuarios where organizacion_id=? and lower(correo)=? and deleted_at is null`; `insert into sesiones (...)`; `insert into eventos_auditoria (...)`. Los valores viajan como parámetros (no se concatena texto), lo que impide inyección SQL.

**Transacciones**: `AuthService.login` **no** es `@Transactional` a propósito (comentario en el código): el camino de fallo no debe depender de una transacción que pueda revertirse. Cada llamada a repositorio y cada auditoría usan su propia transacción corta.

### D.1 Diagrama de secuencia (nombres reales)
```plantuml
@startuml
actor Postman
participant "SecurityFilterChain\n(SecurityConfig.filtros)" as SEC
participant AuthController
participant AuthService
participant OrganizacionRepository
participant LimitadorLogin
participant UsuarioRepository
participant "BCryptPasswordEncoder" as BC
participant AuditoriaService
participant EmisorSesion
participant TokenService
participant SesionRepository
database PostgreSQL

Postman -> SEC : POST /api/auth/login (JSON)
SEC -> AuthController : permitAll (sin cookie ni Authorization)
AuthController -> AuthController : @Valid LoginRequest
AuthController -> AuthService : login(req, getRemoteAddr())
AuthService -> OrganizacionRepository : buscarPorDominio(dominio)
OrganizacionRepository -> PostgreSQL : SELECT organizaciones
AuthService -> LimitadorLogin : reservarTodos(3 cupos)
alt cupo agotado
  AuthService --> Postman : 429 DEMASIADOS_INTENTOS (Retry-After)
end
AuthService -> UsuarioRepository : buscarPorCorreo(org, correo)
UsuarioRepository -> PostgreSQL : SELECT usuarios
AuthService -> BC : matches(password, hash o hashFicticio)
alt credenciales invalidas
  AuthService -> AuditoriaService : registrar(LOGIN_FALLIDO)
  AuditoriaService -> PostgreSQL : INSERT eventos_auditoria
  AuthService --> Postman : 401 CREDENCIALES_INVALIDAS
end
AuthService -> LimitadorLogin : reiniciar / liberar
AuthService -> EmisorSesion : emitir(org, usuario)
EmisorSesion -> TokenService : generar()
TokenService -> TokenService : 32 bytes SecureRandom en base64url (sin firma)
EmisorSesion -> SesionRepository : save(Sesion con hash SHA-256)
SesionRepository -> PostgreSQL : INSERT sesiones
EmisorSesion -> AuditoriaService : registrar(LOGIN_EXITOSO)
AuditoriaService -> PostgreSQL : INSERT eventos_auditoria
AuthService --> Postman : 200 {accessToken: null} + cookies de sesión y XSRF-TOKEN
@enduml
```

---

## E. Spring Security en detalle

### E.1 `SecurityFilterChain` (`config/SecurityConfig.filtros`)
Configuración, línea por línea:
- CSRF propio (`ProteccionCsrf`), no `csrf(disable)`: la sesión va en cookie y cada método no seguro exige `X-XSRF-TOKEN` (D100).
- `cors(withDefaults)`: usa el bean `corsConfigurationSource` (método `cors(...)`; desde `bb6a221` el bean lleva ese nombre explícito, porque Spring Security solo detecta ese nombre y antes la lista blanca no se aplicaba): solo orígenes exactos (`https://dominio` o `http://localhost[:puerto]`; `*`, patrones o rutas impiden el arranque, `validarOrigenes`), métodos GET/POST/PUT/PATCH/DELETE/OPTIONS (`DELETE` desde `bb6a221`), cabeceras `Authorization` y `Content-Type`, sin credenciales. Por defecto `http://localhost:5173` (Vite). Postman no es un navegador y no se ve afectado por CORS.
- `sessionManagement(STATELESS)`: Spring Security nunca crea ni usa `HttpSession`.
- `authorizeHttpRequests`: `POST /api/auth/login`, `/mfa/verificar`, `/mfa/reenviar` y `OPTIONS /**` son públicos; **todo lo demás** `authenticated()`.
- `exceptionHandling`: `noAutenticado` escribe 401 `NO_AUTENTICADO` (con `WWW-Authenticate: Bearer`); `denegado` escribe 403 `ACCESO_DENEGADO`.
- Filtro `SesionCookieFilter`: autentica por cookie, valida Origin y CSRF; el modo laboratorio Bearer solo con `bearer-habilitado` (perfil `test`).

### E.2 Validación de la sesión en cada petición
1. `SesionCookieFilter` lee la cookie `__Host-incidesec_sid` (o `Authorization: Bearer` solo en modo laboratorio).
2. `TokenService.formaValida` comprueba la forma (43 caracteres base64url; un JWT con puntos se rechaza sin consultar la BD). El token no tiene firma ni `exp`: el vencimiento está en la fila de `sesiones`.
   (Antes, con el JWT, `JwtDecoder` verificaba la firma HS256 y `exp`; eso ya no aplica, D99.)
3. `SesionAutenticador.autenticar(token)` calcula el SHA-256 y comprueba lo que un token sin datos no puede garantizar:
   - lee `jti` (sesión), `sub` (usuario), `org`; UUID inválido → 401;
   - `sesiones.buscar(sesionId, orgId, usuarioId)`: debe existir **con esa organización y ese usuario**;
   - compara en tiempo constante `SHA-256(token)` con `sesiones.token_hash` (`MessageDigest.isEqual`);
   - `sesion.estaActiva(ahora)`: no revocada y no vencida;
   - el usuario sigue `activo` y sin `deleted_at`; la organización sigue activa;
   - `sesionService.renovarSiHaceFalta(...)` empuja la ventana de inactividad;
   - `usuarios.permisosDe(orgId, usuarioId)` → lista de permisos **actuales** → autoridades `PERM_<CODIGO>`;
   - devuelve `SesionAuthentication(UsuarioAutenticado, autoridades)`.
   Cualquier fallo deja la petición sin autenticar → 401 `NO_AUTENTICADO`.

### E.3 `Authentication` y `authorities`
`SesionAuthentication` (subclase de `AbstractAuthenticationToken`) guarda el *principal* (`UsuarioAutenticado`) y las *authorities* (`PERM_USUARIOS_LEER`, ...). Los controladores lo reciben con `@AuthenticationPrincipal UsuarioAutenticado actor`. `GET /api/auth/me` reconstruye la lista de permisos quitando el prefijo `PERM_`.

### E.4 `@PreAuthorize`
`@EnableMethodSecurity` (en `SecurityConfig`) habilita anotaciones. En `AdminController` cada método lleva `@PreAuthorize("hasAuthority('PERM_...')")`; p. ej. `GET /api/admin/usuarios` exige `PERM_USUARIOS_LEER`. Sin ese permiso Spring lanza `AccessDeniedException` → `GlobalExceptionHandler.denegado` → **403 ACCESO_DENEGADO**. Autenticación (¿quién?) y permiso (¿puede?) son controles separados.

### E.5 Cuándo aparece 401, 403 y 404
| Código | Cuándo | Quién lo produce |
|---|---|---|
| 401 `NO_AUTENTICADO` | Sin token, token inválido/alterado/expirado, sesión revocada o vencida en BD, usuario u organización inactivos | `SecurityConfig` (`noAutenticado`) |
| 401 `CREDENCIALES_INVALIDAS` | Login fallido (cualquier causa) | `AuthService` + `ApiException` |
| 403 `ACCESO_DENEGADO` | Autenticado sin el permiso del endpoint | `@PreAuthorize` + `GlobalExceptionHandler.denegado` |
| 403 `ELEVACION_NO_PERMITIDA` | Intento de dar privilegios que no se poseen | `UsuarioAdminService`, `RolAdminService` |
| 404 `NO_ENCONTRADO` | Recurso inexistente **o de otra organización** (no se distingue), o ruta inexistente | `ApiException.noEncontrado`, `GlobalExceptionHandler.handleExceptionInternal` |

### E.6 Separación por organización
- La organización del usuario sale de `UsuarioAutenticado.organizacionId()`, que viene de la sesión en BD, **nunca** del cuerpo ni de la URL.
- Toda consulta de servicios admin filtra por ese `organizacion_id` (`findByIdAndOrganizacionIdAndDeletedAtIsNull`, `rolesDeLaOrganizacion`, `AuditoriaConsultaService` con `WHERE organizacion_id = :org`).
- PostgreSQL lo refuerza con FK compuestas `(organizacion_id, id)`: no se puede asociar un rol de la organización A con un usuario de la B ni a nivel de datos.
- Un id de otra organización responde 404 para no revelar su existencia. Probado en `AdminIT.nadiePuedeTocarUsuariosNiRolesDeOtraOrganizacion`, `RolesAuditoriaIT.nadiePuedeVerNiEditarRolesDeOtraOrganizacion` y carpeta 5 de Postman.

### E.7 Prevención de escalada de privilegios
`UsuarioAdminService.exigirPuedeAsignar` y `RolAdminService.exigirTecho`:
1. Solo un ADMIN puede asignar el rol ADMIN o modificar a un administrador.
2. Un no administrador no puede modificar sus propios roles.
3. Nadie concede (ni retira) permisos que no posee ("techo de privilegios"); para cambiar un rol existente también sus permisos actuales deben estar dentro de los del operador.
4. El rol ADMIN es inmutable por API (`ROL_PROTEGIDO`), y el código `ADMIN` está reservado.
5. La organización conserva siempre ≥ 1 administrador activo (`exigirOtroAdminActivo`, 409 `ULTIMO_ADMIN`); las operaciones que cambian administradores bloquean la fila de la organización (`organizaciones.bloquear`, `SELECT ... FOR UPDATE`) para evitar carreras.
6. No se puede desactivar la propia cuenta (409 `AUTODESACTIVACION`).
7. (2026-11-09) Cada intento de conceder o retirar permisos no poseídos se registra como `ESCALADA_DENEGADA` (motivo `ELEVACION_NO_PERMITIDA`) en transacción propia, de modo que sobrevive al rollback.
Pruebas: `PoliticaPrivilegiosIT` (13), `UsuarioAdminServiceTest` (18), `RolAdminServiceTest` (8), `RbacModulosNuevosIT` (5; 2026-11-09, comunicado).
Detalle del RBAC (permisos efectivos, catálogo de 22 hoy (18 en el hito RBAC), relectura en frontend, O02): `docs/arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md`.

---

## F. Sesiones y logout

- **Dónde se crea**: `EmisorSesion.emitir` (único punto; también lo usa `MfaService.verificar`).
- **Cómo se almacena**: fila en `sesiones`: `id` (identificador de la sesión), `organizacion_id`, `usuario_id`, `token_hash` (SHA-256 del token; el token en sí **no** se guarda), `creada_at`, `expira_at`, `revocada_at`.
- **Cómo se verifica en cada petición**: `SesionAutenticador.autenticar` (E.2).
- **Cómo vence**: dos límites. *Techo absoluto*: `creada_at` + 480 min (`incidesec.sesion.ttl-minutos`; antes era el claim `exp` del JWT). *Inactividad*: `sesiones.expira_at` empieza en ahora+1800 s y se **desliza**: `SesionService.renovarSiHaceFalta` la empuja a ahora+30 min solo si queda menos de la mitad de la ventana (así hay como máximo ~2 escrituras por ventana) y nunca pasa del techo (`SesionRepository.extender` solo avanza y solo si no está revocada). Consecuencia: una sesión sin uso muere entre el 50 % y el 100 % de la ventana. Pruebas: `SesionServiceTest`, `SesionesIT`, `InactividadRealIT`.
- **Cómo se revoca**: `POST /api/auth/logout` → `AuthService.logout` → `SesionService.revocar` → `SesionRepository.revocar` (`UPDATE sesiones SET revocada_at = ahora WHERE id=? AND organizacion_id=? AND revocada_at IS NULL`). Primero se revoca y **después** se audita `LOGOUT` (si la auditoría fallara, el logout igual quedó hecho). También se revocan todas las sesiones de un usuario al desactivarlo (`UsuarioAdminService.cambiarEstado` → `revocarTodasDe`).
- **Por qué una sesión revocada deja de funcionar**: el token de la cookie no cambia, pero `SesionAutenticador` consulta la fila: `revocada_at` ya no es `NULL` → `estaActiva` es falso → 401. Una sesión revocada **no se reactiva** al usarla (`SesionesIT.unaSesionRevocadaNoSeReactivaAlUsarla`).
- **Limpieza**: `SesionService.limpiarVencidas` borra solo sesiones muertas hace más de 30 días y nunca toca la auditoría; el job diario (`LimpiezaSesionesJob`) está apagado por defecto.
- **Primer acceso y bienvenida (2026-11-10, commits `cb0d249` y `acdd358`):** `AuthService` calcula `primerAcceso` con `UsuarioRepository.contarInicios` (eventos `LOGIN_EXITOSO` del usuario en `eventos_auditoria`; es verdadero si hay como máximo uno, el de la sesión actual). `PerfilResponse` lo expone en `GET /api/auth/me`. Sin DDL. La bienvenida se puede omitir solo para la sesión actual (estado de React, sin `localStorage` ni `sessionStorage`); recargar durante el primer acceso la vuelve a mostrar, y las sesiones restringidas no la ven. La oferta de MFA aparece solo si la política y el despliegue lo permiten y no hay factor activo. Tras un logout voluntario, el siguiente login entra a `/` y no a la última ruta (flag `cierreVoluntario`). Decisión D-INI-01; la alternativa `usuarios.bienvenida_vista_at` es una propuesta NO aplicada. Pruebas: `frontend/src/features/shell/bienvenida.test.tsx` (API simulada). Prueba backend de `primerAcceso`: POR VERIFICAR.

---

## G. PostgreSQL: las ocho tablas de identidad

Fuente: `docs/IncideSec_Esquema_Completo_34_Tablas.sql`.

| Tabla | Entidad / acceso | Columnas relevantes y reglas |
|---|---|---|
| `organizaciones` | `Organizacion` | `id` UUID PK; `nombre`; `dominio` con índice único parcial `lower(dominio)` entre vigentes; `activa`; `deleted_at` (eliminación lógica) |
| `usuarios` | `Usuario` | `id` PK; `organizacion_id` FK→organizaciones; `correo` único por organización entre vigentes (`lower(correo)`); `password_hash`; `activo`; `version` (bloqueo optimista); `deleted_at`/`deleted_by`; **`UNIQUE (organizacion_id, id)`** para permitir FK compuestas |
| `roles` | `Rol` | `organizacion_id`; `codigo` único por organización entre vigentes; `deleted_at`; `UNIQUE (organizacion_id, id)` |
| `permisos` | `Permiso` | catálogo **global** (sin organización); `codigo` único |
| `usuario_roles` | consultas nativas | **PK compuesta** `(organizacion_id, usuario_id, rol_id)`; FK compuesta a `usuarios(organizacion_id,id)` y a `roles(organizacion_id,id)` |
| `rol_permisos` | consultas nativas | PK `(organizacion_id, rol_id, permiso_id)`; FK compuesta a roles y FK a permisos |
| `sesiones` | `Sesion` | `token_hash` único; FK compuesta `(organizacion_id, usuario_id)`; `CHECK (expira_at > creada_at)` |
| `eventos_auditoria` | `EventoAuditoria`, `AuditoriaConsultaService` | `actor_id` opcional (FK compuesta con la organización); `accion`, `entidad`, `entidad_id`, `antes`/`despues` JSONB, `creado_at`, `correlacion_id`; **trigger `trg_proteger_auditoria`**: prohíbe `UPDATE` y `DELETE` |

**Claves compuestas**: la pareja `(organizacion_id, id)` identifica a un usuario/rol *dentro de su organización*. Las tablas puente referencian esa pareja, por lo que PostgreSQL rechaza mezclar organizaciones aunque el código tuviera un error.
**Eliminación lógica**: `deleted_at` (no se borra la fila). Las consultas incluyen `deleted_at IS NULL`; los índices únicos parciales permiten reutilizar un correo tras eliminarlo.
**Auditoría**: append-only (trigger). Limitación conocida: el trigger no cubre `TRUNCATE`; el SQL `privilegios_minimos_aplicacion.sql` lo corrige pero no está aplicado.
**Triggers de `updated_at`** (`trg_usuarios_updated`, etc.) actualizan la fecha automáticamente.
**Tabla relacionada**: `configuracion_organizacion` (columna `preferencias` JSONB) guarda la bandera `mfa_correo` por organización, pero el código ya no la lee (2026-11-09). La personalización por organización (implementada desde `bb6a221`, ver `GUIA_COMPLETA_MODULO_ORGANIZACION.md`) actualiza solo sus propias columnas y conserva la columna `preferencias`.
**Entidades JPA**: `organizacion_id` se mapea como columna simple (`@Column(updatable=false)`); las FK compuestas no se mapean porque las impone PostgreSQL.

**Esquema tras V36 (Hito A, 2026-11-09; solo `Incidesec_test`):** 39 tablas, 453 columnas, 92 FK y 118 índices (antes 34, 394, 80 y 108). Se añaden `politicas_autenticacion`, `historial_contrasenas`, `factores_mfa`, `desafios_verificacion` y `codigos_recuperacion_mfa`, y dos columnas en `usuarios` (`password_cambiada_at`, `cambio_password_obligatorio`). Con entidad JPA solo hay `PoliticaAutenticacion` e `HistorialContrasena`; las otras tres no tienen código funcional. Texto de entidades 35 a 39: `docs/academico/TEXTO_ENTIDADES_35_39.md`. El SQL de referencia `docs/IncideSec_Esquema_Completo_34_Tablas.sql` no se ha modificado. `incidesec_dev` sigue en 34 tablas.

---

## H. PowerShell, variables de entorno y laboratorio

### H.1 Por qué PowerShell
Es la consola de Windows donde (1) se definen las variables con credenciales **sin escribirlas en ningún archivo**, (2) se lanza Java/Maven y (3) se automatiza el arranque de laboratorio (`backend/scripts/iniciar-laboratorio.ps1`). Es solo una herramienta de arranque: el backend no depende de PowerShell para funcionar.

### H.2 Qué es `$env:`
En PowerShell, `$env:NOMBRE` es el acceso a las **variables de entorno del proceso actual**.
```powershell
$env:INCIDESEC_TEST_DB_USER = "mi_usuario"     # crea/cambia la variable en ESTA ventana
$env:INCIDESEC_TEST_DB_USER                     # la lee
Remove-Item Env:INCIDESEC_TEST_DB_USER          # la elimina
```

### H.3 Cómo llegan las variables al proceso Java
Cuando PowerShell lanza `java -jar ...` (o el script usa `Start-Process java ...`), el nuevo proceso **hereda una copia** de las variables vigentes en ese instante. Si cambia una variable después de arrancar el servidor, Java no se entera: hay que reiniciarlo. Spring las lee de dos maneras:
- **Explícita**: `application.properties` contiene `spring.datasource.url=${INCIDESEC_DB_URL}`; Spring sustituye el marcador por la variable de entorno de ese nombre. Si falta y no hay valor por defecto, el arranque falla (a propósito).
- **Automática** (relaxed binding): `SPRING_MAIL_HOST` se convierte en `spring.mail.host`.

### H.4 URL JDBC
`jdbc:postgresql://localhost:5432/Incidesec_test` = protocolo `jdbc:postgresql` · servidor `localhost` (su propio PC) · puerto `5432` · base de datos `Incidesec_test`. El usuario y la contraseña van aparte (`INCIDESEC_TEST_DB_USER/PASSWORD`).

### H.5 PostgreSQL en el puerto 5432
Es el servicio de base de datos de su PC, que escucha conexiones TCP en 5432. Spring (a través del driver y del pool HikariCP) abre conexiones a él al arrancar. Si no está en marcha o la contraseña es errónea, el arranque falla antes de abrir el puerto 8080.

### H.6 `application.properties`, `application-test.properties` y perfiles
- `application.properties`: configuración base (siempre se carga). Usa `INCIDESEC_DB_*` (base de **desarrollo**).
- Un **perfil** de Spring es un conjunto de configuraciones activado por nombre. `--spring.profiles.active=test` (o `@ActiveProfiles("test")` en pruebas, o `spring.profiles.active=test` en Failsafe) carga además `application-test.properties`, que **sobrescribe** las claves repetidas: la URL pasa a `${INCIDESEC_TEST_DB_URL}`, BCrypt baja a coste 4 y el límite por IP sube a 1000. Como la clave de perfil reemplaza a la base, la variable `INCIDESEC_DB_URL` no se necesita (y la guía pide no definirla en la ventana de laboratorio).
- Dos beans ligados al perfil: `PerfilTestGuard` (`@Profile("test")`) y la regla de `SecurityConfig.passwordEncoder` (coste < 10 solo con `test`).

### H.7 `Test-Path Env:...`
```powershell
Test-Path Env:INCIDESEC_MFA_TOTP_KEY   # True si la variable existe en esta ventana; False si no
```
`True` solo dice que **existe una variable con ese nombre**: no que el valor sea correcto, que la contraseña de PostgreSQL sea válida, que el servicio esté corriendo ni que la base exista. La conexión real se comprueba al arrancar (o con `tools\VerificarEsquema.java`, que hace `SELECT current_database()`).

### H.8 Temporal vs persistente; `.env`
- Las variables definidas con `$env:` viven **solo en esa ventana de PowerShell**; al cerrarla desaparecen. Es lo deseado: los secretos no quedan en disco.
- Existe la forma persistente de Windows (variables de usuario/sistema), pero **no se usa** aquí y no se recomienda para contraseñas.
- **`.env`**: archivo de texto `CLAVE=valor` que algunas herramientas cargan solas. En este repositorio **no existe ningún `.env`** (comprobado), Spring Boot no lo lee por sí mismo y el proyecto no lo usa. `.gitignore` lo excluye por seguridad (`.env`, `.env.*`).

### H.9 `incidesec_dev`, `Incidesec_test`, "laboratorio" y el script
- **`incidesec_dev`**: base de desarrollo. No se escribe en ella con pruebas, bootstrap ni datos de laboratorio.
- **`Incidesec_test`** (con mayúscula; Java compara con `equals`, distingue mayúsculas): única base donde se escriben datos de prueba. Tiene las mismas 34 tablas.
- **Laboratorio**: ejecutar el servidor real (Spring Boot en `localhost:8080`) contra `Incidesec_test`, con datos ficticios, para probar con Postman.

Qué hace `iniciar-laboratorio.ps1` (en orden):
1. **Variables**: exige `INCIDESEC_TEST_DB_URL/USER/PASSWORD` y que la URL termine exactamente en `/Incidesec_test`.
2. **Clave JWT**: ya no existe (la sesión es opaca). No se genera ni se pide ninguna clave de firma.
3. **Verificación JDBC de solo lectura**: ejecuta `java -cp <postgresql.jar> tools\VerificarEsquema.java test` y exige `base=Incidesec_test`.
4. **Jar**: si falta `target\backend-0.0.1-SNAPSHOT.jar` (o con `-Reconstruir`) ejecuta `mvn -DskipTests package`. Comprueba que el puerto esté libre.
5. **Bootstrap** (solo con `-Bootstrap`): ver I.
6. **Arranque final**: `INCIDESEC_BOOTSTRAP_ENABLED=false` y `java -jar ... --spring.profiles.active=test --server.port=8080` en primer plano.

Desde que ejecuta el script hasta que Spring escucha en 8080: JVM carga el jar → `BackendApplication.main` → `application.properties` + `application-test.properties` + variables de entorno → se crean los beans: `SeguridadProperties`, `SesionCookies` (si el nombre de cookie no encaja con `secure`, **falla aquí**), `SecurityConfig`, conexión a PostgreSQL (HikariCP), Hibernate `validate` (si una tabla no coincide con la entidad, falla) → se ejecutan los `ApplicationRunner` (`PerfilTestGuard` comprueba `current_database()`; `BootstrapRunner` solo si está encendido) → Tomcat abre el puerto 8080 → el script (en la fase de bootstrap) sondea `GET /api/auth/me` esperando una respuesta HTTP.

---

## I. Bootstrap: de un comando PowerShell a usuarios en PostgreSQL

**Cadena**: `iniciar-laboratorio.ps1 -Bootstrap` → `Leer-Clave` → `Ejecutar-Bootstrap` → variables `INCIDESEC_BOOTSTRAP_*` → `java -jar` → `SeguridadProperties.Bootstrap` → `BootstrapRunner` → `BootstrapService.ejecutar` → repositorios → PostgreSQL.

1. **Contraseñas**: `Leer-Clave` toma `LAB_ADMIN_A_PASSWORD`, `LAB_ADMIN_B_PASSWORD` y `LAB_SINPERMISOS_PASSWORD` del entorno o las pide con `Read-Host -AsSecureString` (oculta, mínimo 12 caracteres).
2. **Variables** (por organización, en este orden: primero B, luego A): `Ejecutar-Bootstrap` fija `INCIDESEC_BOOTSTRAP_ENABLED=true`, `_ORG_DOMINIO`, `_ORG_NOMBRE`, `_ADMIN_CORREO`, `_ADMIN_PASSWORD`. Un bloque `finally` las **elimina** al terminar.
3. **Arranque**: `Arrancar-Y-Esperar` lanza `java -jar` oculto con `--spring.profiles.active=test`, redirigiendo logs a `%TEMP%\incidesec-lab-bootstrap.out.log`. Espera la respuesta HTTP y luego la línea `Bootstrap completado` (o `Bootstrap abortado`) en el log.
4. **Binding**: `application.properties` mapea `incidesec.bootstrap.*` ← `${INCIDESEC_BOOTSTRAP_*}`; `SeguridadProperties.Bootstrap` es el record resultante.
5. **`BootstrapRunner`** (`@ConditionalOnProperty enabled=true`, `ApplicationRunner`): ejecuta `SELECT current_database()`; si no es exactamente `Incidesec_test` (constante fija, D107; la propiedad `bd-permitida` se eliminó) lanza `IllegalStateException("Bootstrap abortado ... No se escribio nada.")`. Si coincide llama `BootstrapService.ejecutar(props.bootstrap())`.
6. **`BootstrapService.ejecutar`** — `@Transactional`: todo o nada.
   - Valida correo y contraseña (`PoliticaPassword.validar`).
   - **Organización**: por UUID, o por dominio (`buscarPorDominio`); si no existe la crea (`new Organizacion(nombre, dominio)`, `saveAndFlush` → `INSERT organizaciones`) y audita `BOOTSTRAP / ORGANIZACION_CREADA`.
   - **Permisos**: inserta en `permisos` los códigos de `Permisos.CATALOGO` que falten (7).
   - **Rol ADMIN**: lo crea si no existe (`INSERT roles`, auditoría `ROL_CREADO`) y le asigna **todos** los permisos (`INSERT rol_permisos ... ON CONFLICT DO NOTHING`).
   - **Usuario administrador**: si no existe, `new Usuario(orgId, correo, nombre, encoder.encode(password))` → el hash BCrypt se calcula aquí → `INSERT usuarios`; audita `ADMIN_CREADO`.
   - **Rol del admin**: `usuarios.asignarRol` (`INSERT usuario_roles ... ON CONFLICT DO NOTHING`) solo si el admin es nuevo **o** la organización quedó sin ningún admin activo.
7. **Usuario "sin permisos"**: no lo crea el bootstrap. Con el servidor del último bootstrap aún en pie, el script hace `POST /api/auth/login` como admin A y luego `POST /api/admin/usuarios` (sin roles) con `LAB_SINPERMISOS_PASSWORD`. Un 409 significa "ya existía".
8. **Cierre**: `Parar-Servidor` detiene ese proceso; luego el arranque final con bootstrap apagado.

**Idempotencia**: repetirlo no duplica nada (busca antes de crear; `ON CONFLICT DO NOTHING`). Si el usuario administrador **ya existe** no se le cambia contraseña ni estado, y solo recupera el rol ADMIN si la organización no tiene otro admin activo (`AuditoriaBootstrapIT` lo verifica).
**Usuario de PostgreSQL ≠ usuario de IncideSec**: el primero (`INCIDESEC_TEST_DB_USER`) es una cuenta del *servidor de base de datos* con la que Spring se conecta; el segundo es una fila de la tabla `usuarios` con la que una persona inicia sesión en la aplicación.

```plantuml
@startuml
actor Estudiante
participant "iniciar-laboratorio.ps1" as PS
participant "Proceso java -jar\n(perfil test)" as JVM
participant BootstrapRunner
participant BootstrapService
participant "Repositorios JPA" as R
participant PasswordEncoder
participant AuditoriaService
database "Incidesec_test" as DB

Estudiante -> PS : -Bootstrap (pide LAB_* ocultas)
PS -> PS : $env:INCIDESEC_BOOTSTRAP_* = ...
PS -> JVM : Start-Process java -jar --spring.profiles.active=test
JVM -> DB : conexion JDBC (INCIDESEC_TEST_DB_*) + Hibernate validate
JVM -> BootstrapRunner : run() (enabled=true)
BootstrapRunner -> DB : SELECT current_database()
alt no es Incidesec_test
  BootstrapRunner --> JVM : IllegalStateException (nada escrito)
end
BootstrapRunner -> BootstrapService : ejecutar(Bootstrap) [@Transactional]
BootstrapService -> R : buscarPorDominio / saveAndFlush(Organizacion)
R -> DB : INSERT organizaciones
BootstrapService -> AuditoriaService : registrarAtomico(BOOTSTRAP)
BootstrapService -> R : permisos (CATALOGO), Rol ADMIN, asignarPermiso
R -> DB : INSERT permisos, roles, rol_permisos
BootstrapService -> PasswordEncoder : encode(password)
BootstrapService -> R : saveAndFlush(Usuario) + asignarRol
R -> DB : INSERT usuarios, usuario_roles
JVM --> PS : log "Bootstrap completado"
PS -> PS : Remove-Item Env:INCIDESEC_BOOTSTRAP_*
PS -> JVM : POST /api/auth/login (admin A) y POST /api/admin/usuarios (sin permisos)
PS -> JVM : Parar-Servidor, luego arranque final (bootstrap=false)
@enduml
```

---

## J. MFA (segundo factor: TOTP, correo y recuperación; apagado por defecto; ver también §S)

**Estado real (no confundir):**
| Aspecto | Estado |
|---|---|
| Código desarrollado | Sí, `seguridad/mfa/*` + `web/MfaController` |
| Encendido por defecto | Los beans se cargan siempre; cada método está apagado: `incidesec.seguridad.mfa.totp-disponible=false` y `correo-disponible=false`. Con un método apagado, sus operaciones responden 409 `MFA_NO_DISPONIBLE`. `incidesec.mfa.enabled` e `INCIDESEC_MFA_ENABLED` ya no existen |
| Migración | `desafios_verificacion` nace en **V36** (2026-11-09), aplicada solo en `Incidesec_test`. V35 es obsoleta y nunca se aplicó. **Compatibilidad resuelta (2026-11-09):** `JdbcDesafioRepositorio` usa `finalidad` y `max_reenvios` (sin `enviado_at`); el último envío se deduce de `expira_at` menos la vigencia. Probado contra `Incidesec_test` en `MfaFuncionalIT` |
| SMTP | GreenMail (pruebas) y, desde el 2026-11-10, Mailpit local en loopback con STARTTLS (`MailpitRealIT` 4/4 con Mailpit activo; `MfaSmtpCaidoIT` 1/1). SMTP real del estudiante (587 STARTTLS o 465 SSL, `-SmtpReal`) y buzón externo: NO verificados. Nunca se ha enviado un código a un buzón externo real. Guía: `docs/arquitectura/GUIA_SMTP_Y_OTP_CORREO.md` |
| Pruebas | `MfaServiceTest` 22 (repositorio en memoria), `SmtpMfaMailerTest` 2, `MfaDisponibilidadIT` 4. SQL real de `JdbcDesafioRepositorio`: **no probado** |

**Archivos**: `MfaService` (lógica), `DesafioRepositorio` (interfaz) + `JdbcDesafioRepositorio` (SQL), `Desafio` (record), `MfaMailer`/`SmtpMfaMailer`/`MfaEnvioException` (correo), `MfaController` (HTTP), `SeguridadProperties.Mfa`, `backend/sql/V36__autenticacion_politicas_mfa.sql` (tabla `desafios_verificacion` en su forma definitiva; la V35 provisional queda obsoleta).

**Flujo (si estuviera activo)**:
1. `AuthService.login` valida credenciales; luego consulta si debe exigirse el segundo factor (POR VERIFICAR la condición exacta). Ya no se lee `preferencias->>'mfa_correo'`.
2. Si es requerido: `MfaService.iniciar` limita desafíos (5/ventana por usuario), invalida pendientes, **genera el código** con `generarCodigo()` (`SecureRandom`, 6 dígitos), guarda `HMAC-SHA256(clave MFA, desafioId:codigo)` (`hash`) — nunca el código —, envía el correo (`SmtpMfaMailer.enviar`) y responde `LoginResponse.requiereMfa(desafioId)` **sin token**. Si el SMTP falla: invalida el desafío y responde 503.
3. `POST /api/auth/mfa/verificar` → `MfaService.verificar`: límite por IP (30) y por usuario (10), `registrarIntento` (UPDATE atómico), **valida el código** recalculando el HMAC y comparando en tiempo constante (`MessageDigest.isEqual`), `consumir` (uso único) y recién entonces `EmisorSesion.emitir` → cookie de sesión. Todos los fallos devuelven el mismo 401 `MFA_INVALIDO`.
4. `POST /api/auth/mfa/reenviar`: respeta intervalo mínimo (30 s) y máximo de reenvíos (3); responde igual exista o no el desafío.
La clave TOTP (`INCIDESEC_MFA_TOTP_KEY`) es distinta de `INCIDESEC_MFA_SECRET` (códigos de recuperación y OTP). Si una clave falta o es débil, el arranque falla con mensaje claro (POR VERIFICAR la prueba concreta de esa comprobación).

**QR de inscripción TOTP (2026-11-10, commit `54c0e2a`):** `frontend/src/features/mfa/components/QrOtpauth.tsx` genera el QR en el navegador (`qrcode.react`, SVG) a partir de la URI `otpauth` con emisor y cuenta; no hay red externa ni almacenamiento, y al cancelar se descarta. La clave manual y la URI siguen como alternativa. Decisión D-MFA-LAB-15. Escaneo con teléfono real: NO EJECUTADO (`docs/pruebas/GUIA_PRUEBA_QR_TOTP_CON_TELEFONO.md`).

---

## K. Administración y auditoría

> Actualización 2026-11-09: los permisos efectivos, el catálogo de 18 permisos y la relectura en la interfaz están en `docs/arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md`. Esa guía también explica la auditoría con detalle (`agregados`/`retirados`) y `ESCALADA_DENEGADA`.

- **Alta con cambio de contraseña obligatorio (M8, 2026-11-09):** el usuario creado por la API queda con `cambio_password_obligatorio=true` y su sesión es `CAMBIO_PASSWORD_PENDIENTE`: solo responden `/api/auth/me`, `/api/auth/password`, `/api/auth/logout` y la inscripción de MFA; el resto responde 403. El flag baja al cambiar la contraseña. Las cuentas existentes no se modifican. Límites del auditor (ALTO A4, decisión pendiente): el operador conoce la clave inicial; no hay evento de primer acceso ni caducidad. Decisión D110; `AdminIT` 17.
- **Crear usuarios** (`POST /api/admin/usuarios`, permiso `USUARIOS_CREAR`): `AdminController.crear` → `UsuarioAdminService.crear` (`@Transactional`): normaliza correo, `PoliticaPassword.validar` (400 `PASSWORD_NO_VALIDA`), correo duplicado en la organización (409 `CORREO_DUPLICADO`; el mismo correo sí puede existir en otra organización), roles pedidos deben pertenecer a la organización (si no, 404), `exigirPuedeAsignar`, `INSERT usuarios` con hash BCrypt, `INSERT usuario_roles`, auditoría `USUARIO_CREADO` en la misma transacción.
- **Activar/desactivar** (`PATCH .../estado`, `USUARIOS_EDITAR`): desactivar revoca todas las sesiones del usuario al instante y audita `SESIONES_REVOCADAS:n`.
- **Asignar roles** (`PUT .../roles`, `ROLES_ASIGNAR`): reemplaza el conjunto de roles.
- **Roles** (`/api/admin/roles`): `RolAdminService` crear (código en mayúsculas, `ADMIN` reservado), renombrar, fijar permisos (con techo de privilegios). **Catálogo de permisos** (`GET /api/admin/permisos`): solo lectura, no existe endpoint que lo modifique (405).
- **Auditoría**: `AuditoriaService` escribe; acciones presentes en el código: `LOGIN_EXITOSO`, `LOGIN_FALLIDO`, `LOGIN_FALLIDO_LIMITADO`, `LOGOUT`, `USUARIO_CREADO`, `USUARIO_ACTIVADO`, `USUARIO_DESACTIVADO`, `ROLES_ASIGNADOS`, `ROL_CREADO`, `ROL_RENOMBRADO`, `ROL_PERMISOS_ACTUALIZADOS`, `BOOTSTRAP`, y las `MFA_*`. El campo `despues` solo admite motivos literales (`[A-Za-z0-9_,:. -]{1,300}`): no se puede inyectar JSON ni guardar datos libres del cliente. Los fallos de login masivos se acotan a 100 filas por organización y ventana más un resumen, porque la tabla no se puede purgar.
- **Consulta de auditoría** (`GET /api/admin/auditoria`, `AUDITORIA_LEER`): paginada (máx. 100), filtros `accion`, `entidad`, `actorId`, `entidadId`, `desde`, `hasta` validados con listas blancas y SQL parametrizado; siempre `WHERE organizacion_id = :org`.
- **Identidad legible del actor (2026-11-10, commit `7d48928`):** cada evento devuelve `actorTipo` (USUARIO, SISTEMA o INTEGRACION; INTEGRACION para las acciones `INGESTA_*`), `actorNombre`, `actorCorreo` y `actorEstado` (ACTIVO, INACTIVO, ELIMINADO o NO_DISPONIBLE, que nunca se inventa). Se resuelve con un único `LEFT JOIN usuarios` por (`organizacion_id`, `actor_id`) en `AuditoriaConsultaService`, sin consulta por evento. El `actor_id` original se conserva y los registros históricos no se modifican. Decisión D-AUD-01. La instantánea inmutable del actor es una propuesta NO aplicada (D-AUD-02). Prueba Postman «Consultar auditoria (paginada)»: no ejecutada.
- **Último administrador**: `contarAdminsActivos(org, excluir)` + bloqueo de la organización: no se puede desactivar ni degradar al único admin activo (409 `ULTIMO_ADMIN`); `PoliticaPrivilegiosIT.dosAdminsQueSeDesactivanALaVezNuncaDejanLaOrganizacionSinAdmin` prueba la concurrencia.
- **Consumo desde el frontend (hito de administración, 2026-11-08, sin commit)**: `frontend/src/features/admin` llama a `GET` y `POST /api/admin/usuarios`, `PATCH .../usuarios/{id}/estado`, `PUT .../usuarios/{id}/roles`, `GET` y `POST /api/admin/roles`, `PUT /api/admin/roles/{id}` (renombrar), `PUT .../roles/{id}/permisos`, `GET /api/admin/permisos` y `GET /api/admin/auditoria`. No se añadieron endpoints ni cambió la autorización. La interfaz solo oculta menús y acciones (espejo de UX); `@PreAuthorize` decide. Permisos reales usados por la interfaz: `ROLES_GESTIONAR` para crear rol y cambiar permisos (no existe `ROLES_CREAR`), `ROLES_LEER` para listar.
- **Campo `despues` (hallazgo M9 del auditor del frontend)**: el escritor general de `eventos_auditoria` es `AuditoriaService.guardar`, que pasa el motivo por `json()` con la lista blanca `[A-Za-z0-9_,:. -]{1,300}` y lo guarda como `{"motivo":"..."}`. Desde 2026-11-09 hay un segundo escritor, `AuditoriaService.registrarCambio`, que guarda `{"ref":..., "agregados":[...], "retirados":[...]}` solo con códigos controlados (regex sin comillas ni barras) para roles y usuarios (`d3a5244`; D84). Esto está verificado en código. **POR VERIFICAR:** no se ha comprobado sobre las filas reales de `Incidesec_test`.
- **Aislamiento**: ver E.6.

---

## L. Pruebas

### L.1 Herramientas
- **JUnit 5**: marco de pruebas (`@Test`, `@BeforeEach`, `@Tag`). Cada método `@Test` es un caso.
- **Mockito**: crea dobles de dependencias (p. ej. un `UsuarioRepository` falso) para probar un servicio **aislado**; con `verify` comprueba qué se llamó y en qué orden (`AuthServiceTest.logoutRevocaPrimeroYAuditaDespues...`).
- **`org.junit.jupiter.api.Assertions`** (`assertEquals`, `assertTrue`, `assertThrows`...): afirmaciones sobre resultados y excepciones. En integración, `MockMvcResultMatchers` (`status()`, `jsonPath`).
- **Spring Boot Test** (`@SpringBootTest`) + **MockMvc**: levanta el contexto real de Spring y simula peticiones HTTP sin red, contra PostgreSQL real (`IntegracionBase`).
- **GreenMail**: servidor SMTP falso en memoria para `SmtpMfaMailerTest`.
- **Surefire** (plugin Maven): ejecuta las pruebas **unitarias** (`*Test`) en `mvn test`; excluye `*IT` y las etiquetadas `integration`. **Failsafe**: ejecuta las **de integración** (`*IT`) en `mvn verify -Pintegracion` con perfil `test`; en ese perfil Surefire se omite.
- **Unitaria**: una clase aislada, sin BD. **Integración**: varias capas + PostgreSQL real (`Incidesec_test`). **Regresión**: volver a ejecutar todo tras un cambio; el informe registra dos pasadas completas seguidas con el mismo resultado. **Postman**: pruebas manuales/automáticas de la API por HTTP real (ver M).
- Guarda de seguridad: `GuardiaBdPruebas` (ejecutada antes de crear el contexto) y `IntegracionBase` impiden usar otra base que `Incidesec_test`.

### L.2 Clases y qué verifican (cantidades del informe del 2026-11-07)
**Unitarias — 117, sin PostgreSQL** (`mvn -B -ntp test`)
| Clase | N | Verifica |
|---|---|---|
| `mfa/MfaServiceTest` | eliminado (2026-11-09) | Cobertura unitaria con repositorio en memoria perdida. La cubren `MfaFuncionalIT` (18), `TotpTest`, `MfaCriptoTest`, `SmtpMfaMailerTest` (2) y `MfaDisponibilidadIT` (4). Anotado en `ESTADO_ACTUAL` §5 |
| `servicio/UsuarioAdminServiceTest` | 18 | revocar sesiones al desactivar, 404 entre organizaciones, techo de privilegios, último admin, bloqueo de organización |
| `servicio/AuthServiceTest` | 13 | 3 cupos antes de BCrypt, hash ficticio, errores uniformes, 429, tope de auditoría, rama MFA, orden del logout |
| `servicio/LimitadorLoginTest` | 9 | máximo, ventana, reserva atómica, tope global, política de desalojo, concurrencia |
| `servicio/RolAdminServiceTest` | 8 | techo, `ADMIN` reservado/inmutable, 404 entre organizaciones |
| `seguridad/SesionAutenticadorTest` | POR VERIFICAR (recuento) | forma del token, hash, sesión revocada, expirada, otra organización, usuario u organización inactivos |
| `seguridad/SesionCookieIT`, `SesionCookieFilterTest`, `ProteccionCsrfTest` | POR VERIFICAR (recuento) | cookie HttpOnly y Secure, CSRF (`X-XSRF-TOKEN`), Origin/Referer, logout, modo laboratorio |
| `servicio/SesionServiceTest` | 6 | expiración inicial, renovación a la mitad, techo, limpieza |
| `GuardiaBdPruebasTest` | 5 | extracción del nombre de BD, rechazo de dev y nombres engañosos |
| `config/SecurityConfigTest` | 5 | CORS válido/ inválido, BCrypt barato solo con `test` |
| `servicio/PoliticaPasswordTest` | 4 | longitud, repetida/obvia/con correo, > 72 bytes |
| `servicio/BootstrapRunnerTest` | 3 | aborta en `incidesec_dev`, distingue mayúsculas |
| `web/FugasDeSecretosTest` | 3 | `toString` y errores sin contraseñas/secretos |
| `servicio/AuditoriaServiceTest` | 2 | JSON solo con literales permitidos |
| `web/LoginRequestValidationTest` | 2 | dominio xor organizacionId, límites |
| `servicio/PerfilTestGuardTest` | 2 | perfil `test` solo con `Incidesec_test` |
| `mfa/SmtpMfaMailerTest` | 2 | entrega a GreenMail; fallo sin filtrar datos |

**Integración — 90, contra `Incidesec_test`** (`mvn -B -ntp verify -Pintegracion`)
| Clase | N | Verifica |
|---|---|---|
| `AuthIT` | 22 | login por dominio/UUID, solo se guarda el hash, errores indistinguibles, 401, logout revoca de verdad, 429, `X-Forwarded-For` falso, concurrencia, auditoría sin secretos |
| `AdminIT` | 16 | 401/403/200 por permiso, aislamiento, crear usuario, validaciones, desactivar revoca sesiones, roles con efecto inmediato |
| `PoliticaPrivilegiosIT` | 13 | escalada a ADMIN, techo de permisos, último administrador, concurrencia |
| `RolesAuditoriaIT` | 12 | CRUD de roles, ADMIN inmutable, catálogo de solo lectura, auditoría paginada/filtrada/aislada, rechazo de inyección |
| `AuditoriaBootstrapIT` | 9 | auditoría inmodificable, bootstrap idempotente y controlado |
| `FuerzaBrutaIT` | 6 | cupos por cuenta+IP, IP+org y global; auditoría acotada |
| `SesionesIT` | 6 | ventana de inactividad, renovación, no reactivación, limpieza |
| `MfaDisponibilidadIT` | 4 | preferencia por organización; falla cerrado sin almacén |
| `BackendApplicationIT` | 1 | el contexto arranca y el esquema valida |
| `InactividadRealIT` | 1 | una sesión sin uso vence y con uso se mantiene (espera real) |

Evidencia: `docs/pruebas/2026-11-07/reportes/` y `evidencias/http_real.txt` (23 llamadas HTTP reales correctas). Las cantidades (117 y 90) son las del informe; para confirmar el estado actual hay que reejecutar los comandos.

---

## M. Postman

Base: `http://localhost:8080`. Colección `backend/postman/IncideSec.postman_collection.json` (autenticación Bearer a nivel colección con `{{accessToken}}`; el login lo rellena solo con la cabecera `X-Incidesec-Token-Mode: body` del modo laboratorio). Cadena por endpoint:

| Endpoint | Controlador → Servicio → Repositorio | Tablas | Respuesta |
|---|---|---|---|
| `POST /api/auth/login` | `AuthController.login` → `AuthService.login` → `OrganizacionRepository`, `UsuarioRepository`, `EmisorSesion` → `SesionRepository` | organizaciones R, usuarios R, sesiones W, eventos_auditoria W | 200 (cookie; `accessToken` solo en modo laboratorio) · 400 · 401 · 403 `ORIGEN_NO_PERMITIDO` · 429 |
| `GET /api/auth/me` | `AuthController.me` → `AuthService.perfil` → `OrganizacionRepository`, `UsuarioRepository.rolesDe` | organizaciones, usuarios, usuario_roles, roles R (+ sesiones/permisos en el filtro) | 200 perfil · 401 |
| `POST /api/auth/logout` | `AuthController.logout` → `AuthService.logout` → `SesionService.revocar` → `SesionRepository.revocar` | sesiones W, eventos_auditoria W | 204 · 401 |
| `GET/POST /api/admin/usuarios` | `AdminController` → `UsuarioAdminService.listar/crear` → `UsuarioRepository`, `RolRepository` | usuarios, usuario_roles, roles, rol_permisos, eventos_auditoria | 200/201 · 400 · 403 · 409 |
| `PATCH /api/admin/usuarios/{id}/estado` | → `UsuarioAdminService.cambiarEstado` → `SesionRepository.revocarTodasDe` | usuarios W, sesiones W | 200 · 403 · 404 · 409 |
| `PUT /api/admin/usuarios/{id}/roles` | → `UsuarioAdminService.asignarRoles` | usuario_roles W | 200 · 403 · 404 · 409 |
| `GET/POST /api/admin/roles`, `GET/PUT /roles/{id}`, `PUT /roles/{id}/permisos` | → `RolAdminService` → `RolRepository`, `PermisoRepository` | roles, rol_permisos, permisos | 200/201 · 403 · 404 · 409 |
| `GET /api/admin/permisos` | → `RolAdminService.catalogo` → `PermisoRepository.findAll` | permisos R | 200 (POST → 405) |
| `GET /api/admin/auditoria` | → `AuditoriaConsultaService.consultar` (JDBC) | eventos_auditoria R | 200 · 400 `FILTRO_INVALIDO` |
| `POST /api/auth/mfa/verificar`, `/reenviar` | `MfaController` → `MfaService` (solo con MFA encendido) | desafios_verificacion (no existe aún) | 401 `MFA_INVALIDO` · 400 |

**Hacer un recorrido manual en Postman**
1. Arranque el laboratorio (ver H.9 y `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`); importe colección y entorno; complete `dominio`, `correo`, `password`.
2. *Login*: ejecute "1. Autenticacion → Login correcto (por dominio)". Con la cabecera `X-Incidesec-Token-Mode: body` (modo laboratorio) el test guarda `accessToken`; no comparta la respuesta.
3. *Perfil*: "Perfil (me)" → 200 con roles y permisos, sin hash ni token.
4. *Permisos*: use el usuario sin permisos (carpeta 6): `GET /api/admin/usuarios` → 403 `ACCESO_DENEGADO`; con el admin → 200.
5. *Aislamiento*: carpeta 5, con el admin de otra organización → 404.
6. *Logout*: carpeta 9: "Logout" → 204; "Perfil con el token ya revocado" → 401.
La colección **no se ha ejecutado** en Postman (ver `ESTADO_ACTUAL.md` §8).

---

## N. Caso integral (de VS Code a logout)

| Paso | Qué pasa | Archivo y método responsable |
|---|---|---|
| 1 | En VS Code abre una terminal PowerShell en `backend\` | — |
| 2 | Define variables: `$env:INCIDESEC_TEST_DB_URL/USER/PASSWORD` (la contraseña con `Read-Host -AsSecureString`) | PowerShell (`GUIA_POSTMAN_WINDOWS.md` §1) |
| 3 | Ejecuta `.\scripts\iniciar-laboratorio.ps1 -Bootstrap`; el script valida URL (no hay clave JWT) | `iniciar-laboratorio.ps1` (pasos 1–2) |
| 4 | Comprueba por JDBC que la base es `Incidesec_test` | `tools/VerificarEsquema.java` |
| 5 | Compila el jar si falta | `mvn -DskipTests package` (pom.xml) |
| 6 | Arranca Spring Boot con el perfil `test` | `BackendApplication.main`; `application-test.properties` |
| 7 | Spring crea beans; valida la configuración de sesión y MFA; conecta a PostgreSQL; Hibernate valida el esquema | `SeguridadProperties`, `SesionCookies`, `spring.jpa.hibernate.ddl-auto=validate` |
| 8 | `PerfilTestGuard` confirma `Incidesec_test` | `PerfilTestGuard.run` |
| 9 | `BootstrapRunner` valida la base y `BootstrapService.ejecutar` inserta organización, permisos, rol ADMIN y administrador (con hash BCrypt) | `BootstrapRunner.run`, `BootstrapService.ejecutar` |
| 10 | El script crea el usuario sin permisos vía API y reinicia con bootstrap apagado | `iniciar-laboratorio.ps1`; `UsuarioAdminService.crear` |
| 11 | Tomcat escucha en `localhost:8080` | Spring Boot |
| 12 | En Postman: *Send* en login | `AuthController.login` → `AuthService.login` |
| 13 | Se resuelve la organización y se reservan cupos anti fuerza bruta | `OrganizacionRepository.buscarPorDominio`, `LimitadorLogin.reservarTodos` |
| 14 | Se busca el usuario y se compara la contraseña con **BCrypt** | `UsuarioRepository.buscarPorCorreo`, `BCryptPasswordEncoder.matches` |
| 15 | Se crea la **sesión** (hash del token) y se fijan las cookies | `EmisorSesion.emitir`, `TokenService.generar`, `SesionCookies`, `SesionRepository.save` |
| 16 | Se audita `LOGIN_EXITOSO` | `AuditoriaService.registrar` |
| 17 | Postman (laboratorio) guarda `accessToken` y lo envía en `Authorization: Bearer`; el navegador usa la cookie | colección Postman; `SesionCookieFilter` |
| 18 | `GET /api/auth/me`: valida la cookie (forma y hash), luego sesión+usuario+organización y permisos en BD | `SesionCookieFilter`, `SesionAutenticador.autenticar` |
| 19 | Devuelve el perfil | `AuthController.me`, `AuthService.perfil` |
| 20 | `GET /api/admin/usuarios`: se exige `PERM_USUARIOS_LEER` | `AdminController.listar` (`@PreAuthorize`), `UsuarioAdminService.listar` |
| 21 | Con el usuario sin permisos el mismo endpoint da 403 | `GlobalExceptionHandler.denegado` |
| 22 | `POST /api/auth/logout`: revoca la sesión y audita | `AuthService.logout`, `SesionRepository.revocar` |
| 23 | Reusar el mismo token tras el logout da 401 | `SesionAutenticador.autenticar` (`estaActiva`) |

---

## O. Defensa académica

### O.1 Correspondencia con requisitos
> Los textos exactos de los requisitos están en el documento académico, que **no está en el repositorio**. La tabla usa el alcance indicado en el informe final §4; confirme la redacción antes de defender.

| Requisito | Cobertura en el módulo | Estado |
|---|---|---|
| RF-01 Autenticación | Login, perfil, logout, sesión (`AuthService`, `EmisorSesion`, `SesionService`); MFA por correo como extensión | Login/sesión/logout validados; MFA implementado sin validar en BD |
| RF-02 Usuarios, roles y permisos | `UsuarioAdminService`, `RolAdminService`, `AdminController`, catálogo `Permisos` | Validado (sin edición de datos personales ni borrado de roles/usuarios) |
| RNF-01 Control de acceso / aislamiento | `@PreAuthorize`, filtro por organización, 404 entre organizaciones, política de privilegios, FK compuestas | Validado |
| RNF-02 Sesiones seguras y revocables | Hash del token, revocación inmediata, inactividad + techo absoluto, BCrypt | Validado |
| RNF-04 Auditoría trazable | `eventos_auditoria` append-only, `AuditoriaConsultaService` | Validado (intentos con organización inexistente solo en log) |

### O.2 Veinte preguntas con respuesta
1. **¿Qué tecnología usan y por qué un monolito modular?** Java 21 + Spring Boot 4.1.2, Spring Security, JPA, PostgreSQL. Un monolito en capas es suficiente para el alcance y evita la complejidad operativa de microservicios.
2. **¿Qué es una capa y qué hay en cada una?** `web` (HTTP/DTO), `servicio` (reglas y transacciones), `repositorio/entidad` (datos), `seguridad/config` (identidad y configuración). Cada una solo depende de las inferiores.
3. **¿Cómo se guarda la contraseña?** Con BCrypt (coste 12) en `usuarios.password_hash`; nunca en claro ni reversible. Se compara con `matches`.
4. **¿Qué contiene el token de sesión?** Nada: son 32 bytes aleatorios sin datos. En BD solo está su SHA-256.
5. **¿Por qué consultar la sesión en cada petición?** Porque una sesión revocada debe dejar de valer al instante. `SesionAutenticador` consulta la sesión, el usuario, la organización y los permisos en cada petición.
6. **¿Qué se guarda del token en la BD?** Solo su SHA-256 (`sesiones.token_hash`). Un volcado de la BD no permite usar tokens.
7. **¿Cómo funciona el logout?** `AuthService.logout` marca `revocada_at`; el siguiente uso del token falla con 401 porque la sesión ya no está activa.
8. **¿Cómo vence una sesión?** Techo absoluto de 8 h (`exp`) e inactividad de 30 min con ventana deslizante sobre `expira_at`.
9. **¿Cómo se evita saber si un correo existe?** Mismo 401 `CREDENCIALES_INVALIDAS` y misma comparación BCrypt (hash ficticio) exista o no el usuario.
10. **¿Cómo se frena la fuerza bruta sin permitir bloquear a otros?** Tres cupos atómicos: cuenta+IP (5), IP+organización (20) y cuenta global (30) por 15 min; devuelve 429 con `Retry-After`. Limitación: es en memoria de una instancia.
11. **¿Cómo se aíslan las organizaciones?** La organización sale de la sesión; todas las consultas la filtran; un recurso ajeno da 404; y PostgreSQL impone FK compuestas `(organizacion_id, id)`.
12. **¿Qué diferencia hay entre 401, 403 y 404?** 401: no autenticado/token inválido; 403: autenticado sin permiso; 404: no existe o es de otra organización.
13. **¿Cómo se autoriza?** Permisos `PERM_*` cargados de BD por petición y `@PreAuthorize("hasAuthority(...)")` en cada endpoint.
14. **¿Cómo se evita la escalada de privilegios?** Solo un ADMIN asigna ADMIN; nadie concede permisos que no tiene; ADMIN es inmutable por API; siempre queda un admin activo.
15. **¿Qué se audita y por qué no se puede alterar?** Login, logout, administración y bootstrap en `eventos_auditoria`; un trigger de PostgreSQL rechaza UPDATE/DELETE. `TRUNCATE` no está cubierto aún (SQL preparado).
16. **¿Cómo se crea el primer administrador?** Con el bootstrap: `ApplicationRunner` apagado por defecto, idempotente, transaccional y solo sobre `Incidesec_test`.
17. **¿Por qué usan variables de entorno?** Para que ni la contraseña de BD ni la clave TOTP estén en archivos del repositorio; viven solo en la ventana de PowerShell.
18. **¿Cómo prueban y qué demuestran los números?** 117 unitarias y 90 de integración, 0 fallos (informe 2026-11-07), más 23 llamadas HTTP reales. Son cifras de ese informe; Postman aún no se ejecutó.
19. **¿Qué falta y qué riesgos reconocen?** MFA sin validar en BD (V36 aplicada solo en `Incidesec_test`; `JdbcDesafioRepositorio` incompatible), limitador de una instancia, `TRUNCATE`, proxy, usabilidad/frontend pendientes.
20. **¿Por qué el MFA está apagado?** Necesita la tabla `desafios_verificacion` (cambia el esquema de 34 a 35 tablas) y una migración aprobada con respaldo; mientras tanto el sistema falla cerrado (no emite token si el almacén no está disponible).

---

## P. Próximo módulo recomendado (histórico)
Nota de 2026-11-09: este apartado es anterior a los módulos de incidentes, riesgos, organización, evidencias y al Hito A. El estado vigente está en `docs/estado/ESTADO_ACTUAL.md` §11.

**Registro y seguimiento de incidentes** sobre `incidentes`, `activos` y `evidencias` (tablas del esquema). Reutiliza `UsuarioAutenticado`, el prefijo `PERM_` (nuevos permisos `INCIDENTES_*` en el catálogo), `AuditoriaService.registrarAtomico` y el aislamiento por organización. Antes de codificar: leer el SQL de esas tablas, crear su guía con `PLANTILLA_GUIA_MODULO.md` y definir pruebas unitarias e integración.

---

## Q. Política de autenticación y cambio de contraseña (Hito A)

Fecha: 2026-11-09 · Commits locales (sin push): `13990af` (migración V36), `a0487d0` (restauración de V36 y `aplicar-sql.ps1`), `5a1606e` (backend), `8fb0315` (frontend) · Estado: **IMPLEMENTADO y PROBADO automáticamente; NO VALIDADO** (sin navegador ni HTTP real del módulo; la política no es accesible al ADMIN de laboratorio hasta O03).

### Q.1 Propósito y alcance
- Política de contraseñas **por organización**: longitud mínima (12 a 128), reglas de mayúsculas, minúsculas, números y símbolos, rotación por calendario (días, meses o años), bloqueo de reutilización con historial.
- **Cambio voluntario** de contraseña y **cambio obligatorio** cuando la contraseña vence o el administrador lo marca (`cambio_password_obligatorio`).
- **No incluye:** MFA (apagado; Hito B), sesiones por cookie, cambio de contraseña de otras personas, techo para `SEGURIDAD_CONFIGURAR` (M3) ni forzar el cambio desde la API (M4).

### Q.2 Archivos
| Ruta (bajo `backend/src/main/java/com/incidesec/backend/seguridad/`) | Clase | Responsabilidad |
|---|---|---|
| `web/SeguridadController.java` | `SeguridadController` | `GET` y `PUT /api/seguridad/politica` |
| `web/AuthController.java` | `AuthController` | `POST /api/auth/password` (`cambiarPassword`); `GET /api/auth/me` con `cambioPasswordRequerido` y `passwordVenceEn` |
| `web/dto/Dtos.java` | `CambioPasswordRequest`, `ActualizarPoliticaRequest`, `PoliticaAutenticacionResponse`, `PerfilResponse` | Contratos. `toString()` oculta las contraseñas |
| `servicio/PoliticaAutenticacionService.java` | `PoliticaAutenticacionService` | Lectura (valores por defecto sin fila), `PUT` con bloqueo de la organización, reautenticación, cálculo de diferencias para auditoría y estado de contraseña (vencida u obligatoria) |
| `servicio/CambioPasswordService.java` | `CambioPasswordService.cambiar` | Limitador, contraseña actual, política, reutilización, guardado del hash, historial, revocación de otras sesiones (`SesionService.revocarOtras`) y auditoría |
| `servicio/PoliticaPassword.java` | `motivos`, `validar` | Códigos `LONGITUD`, `BYTES`, `PREDECIBLE`, `MAYUSCULA`, `MINUSCULA`, `NUMERO`, `SIMBOLO`; mínimos de 12 caracteres y 72 bytes que no se relajan |
| `servicio/PoliticaVencimiento.java` | `fechaVencimiento`, `vencimiento`, `vencida`, `venceEn` | Cálculo del vencimiento por calendario (D96) |
| `entidad/PoliticaAutenticacion.java`, `entidad/HistorialContrasena.java`, `entidad/Usuario.java` | Entidades | Mapeo de `politicas_autenticacion`, `historial_contrasenas` y de las dos columnas nuevas de `usuarios` (`Usuario` tiene el `@Version`) |
| `repositorio/PoliticaAutenticacionRepository.java`, `repositorio/HistorialContrasenaRepository.java`, `repositorio/UsuarioRepository.java` | Repositorios | `UsuarioRepository.bloquear` con `PESSIMISTIC_WRITE`; `OrganizacionRepository.bloquear` para el `PUT` |
| `seguridad/SesionAutenticador.java` | `CAMBIO_PASSWORD_PENDIENTE` | Autoridad única cuando la contraseña vence: sin `PERM_*` |
| `config/SecurityConfig.java` | `SecurityConfig` | Con esa autoridad solo se permiten `/api/auth/me`, `/api/auth/logout` y `/api/auth/password` |
| `Permisos.java` | `SEGURIDAD_LEER`, `SEGURIDAD_CONFIGURAR` | Entradas del catálogo añadidas en este hito (D75 recuenta 18 antes de él; el recuento actual no se ha verificado) |
| `servicio/UsuarioAdminService.java` | alta de usuario | Aplica la política de la organización y fija `password_cambiada_at` |

Frontend (`frontend/src/`): `features/seguridad/*` (`SeguridadPage`, `PoliticaPasswordTab`, `MfaTab`, `ConfirmarGuardado`, `lib/formulario.ts`), `features/cuenta/*` (`CuentaSeguridadPage`, `CambioObligatorioPage`, `CambiarPasswordForm`), `app/routes.tsx`, `app/guards.tsx`. Detalle en `GUIA_COMPLETA_FRONTEND.md` §17.7.

### Q.3 Reglas de negocio
1. **Sin fila = valores por defecto** (D95). La fila se crea en el primer `PUT`.
2. **Lectura:** `GET` exige `SEGURIDAD_LEER`. **Escritura:** `PUT` exige `SEGURIDAD_CONFIGURAR` y `passwordActual`. Si la contraseña no coincide: **403 `REAUTENTICACION_REQUERIDA`** y no se guarda nada. Si falta el campo: 400 de validación (D97).
3. **Longitud:** el DTO acepta 12 a 128. La longitud efectiva es `max(12, longitudMinima)`.
4. **Rotación:** `rotacion_habilitada` exige `rotacion_activada_at` (CHECK). El vencimiento parte de `password_cambiada_at` o, si es `NULL`, de `rotacion_activada_at`, en la zona de la organización (D96). Las cuentas migradas no reciben fechas inventadas.
5. **MFA:** el `PUT` solo admite un método si el servidor lo declara disponible. Hoy `totp-disponible` y `correo-disponible` valen `false`: `MFA_NO_DISPONIBLE` (409) y `METODO_MFA_NO_DISPONIBLE` (409).
6. **Cambio voluntario** (`POST /api/auth/password`, 204): contraseña actual correcta (si no, 400 `PASSWORD_ACTUAL_INCORRECTA` y auditoría `CAMBIO_PASSWORD_FALLIDO`); nueva contraseña conforme (400 `PASSWORD_DEBIL` con `motivos`); no igual a la contraseña vigente (409 `PASSWORD_REUTILIZADA`, siempre); con el bloqueo activo, tampoco igual a las guardadas en el historial. Cupo agotado: 429 `DEMASIADOS_INTENTOS` (el cupo se consume antes de validar la política: B2).
7. **Efectos del cambio:** nuevo hash, `password_cambiada_at = now()`, `cambio_password_obligatorio = false`, hash anterior en `historial_contrasenas` (D98), revocación de las demás sesiones (la actual sigue válida) y auditoría `CAMBIO_PASSWORD` con `SESIONES_REVOCADAS:n`. Todo en una transacción.
8. **Contraseña vencida o cambio obligatorio:** la sesión lleva la autoridad `CAMBIO_PASSWORD_PENDIENTE` y `permisos = []`; `GET /api/auth/me` responde `cambioPasswordRequerido = true` y `passwordVenceEn`; el resto de endpoints responde 403.
9. **Historial:** `historial_contrasenas` es append-only (trigger). La contraseña vigente se rechaza siempre. Con `bloquear_reutilizacion` activo se comparan además los últimos `historial_cantidad` hashes; con el bloqueo apagado, esas anteriores se permiten (D98).
10. **Secretos:** ningún hash ni contraseña aparece en DTO, log ni auditoría.

### Q.4 Endpoints
| Método y ruta | Permiso | Controlador → servicio → repositorio | Tablas | Respuestas |
|---|---|---|---|---|
| `GET /api/seguridad/politica` | `SEGURIDAD_LEER` | `SeguridadController` → `PoliticaAutenticacionService` → `PoliticaAutenticacionRepository`, `UsuarioRepository` (contadores) | `politicas_autenticacion`, `usuarios` | 200; 401; 403 |
| `PUT /api/seguridad/politica` | `SEGURIDAD_CONFIGURAR` + `passwordActual` | `SeguridadController` → `PoliticaAutenticacionService.actualizar` → `OrganizacionRepository.bloquear`, `PoliticaAutenticacionRepository` | `politicas_autenticacion`, `eventos_auditoria` | 200; 400; 401; 403 (permiso o `REAUTENTICACION_REQUERIDA`); 409 `MFA_NO_DISPONIBLE` / `METODO_MFA_NO_DISPONIBLE`; 429 `DEMASIADOS_INTENTOS` |
| `POST /api/auth/password` | Cualquier autenticado (incluida la sesión con `CAMBIO_PASSWORD_PENDIENTE`) | `AuthController.cambiarPassword` → `CambioPasswordService.cambiar` → `UsuarioRepository.bloquear`, `HistorialContrasenaRepository`, `SesionService.revocarOtras` | `usuarios`, `historial_contrasenas`, `sesiones`, `politicas_autenticacion`, `eventos_auditoria` | 204; 400 `PASSWORD_ACTUAL_INCORRECTA` / `PASSWORD_DEBIL` / validación; 401; 409 `PASSWORD_REUTILIZADA`; 429 `DEMASIADOS_INTENTOS` |
| `GET /api/auth/me` | Autenticado | `AuthController.me` | `usuarios`, `politicas_autenticacion` | 200 con `cambioPasswordRequerido` y `passwordVenceEn`; 401 |

### Q.5 Pruebas (2026-11-09; ejecutadas por `pruebas-incidesec`)
| Clase | Tipo | Qué verifica | Resultado |
|---|---|---|---|
| `CambioPasswordIT` | integración | Cambio correcto y acceso con la nueva clave, historial append-only, reutilización con y sin bloqueo, concurrencia de dos cambios, revocación de otras sesiones, vencimiento, cambio obligatorio, alta con la política | 17 pruebas, 0 fallos (suite de integración 190/0) |
| `SeguridadPoliticaIT` | integración | Política virtual sin fila (`sinFilaDevuelveLaPoliticaPorDefectoVirtualSinInsertar`), `PUT` con diff auditado sin valores sensibles, `rotacionActivadaAt` solo en la transición de apagado a encendido, aislamiento entre organizaciones y reparto de permisos (`SEGURIDAD_CONFIGURAR`) | 11 pruebas, 0 fallos |
| `PoliticaPasswordTest`, `PoliticaVencimientoTest` | unitarias | Motivos de la política y cálculo de vencimiento | Incluidas en 185/0 |
| `seguridad.test.tsx`, `lib/formulario.test.ts` | frontend (`fetch` simulado) | Pantalla, reautenticación, errores traducidos, `historialCantidad` del servidor | Incluidas en 191/191 |

Comandos (desde `backend/`): `mvn -B -ntp test`; `mvn -B -ntp verify -Pintegracion` (solo `Incidesec_test`). Frontend: `pnpm test`, `pnpm exec tsc -b`, `pnpm lint`, `pnpm build`.

La suite de integración (190/0) incluye también `PoliticaPrivilegiosIT` (13), de RBAC previo al hito: no es una prueba específica de la política.

**No se probó:** navegador; carrera login/MFA frente al cambio (M2); 429 de la reautenticación; techo de `SEGURIDAD_CONFIGURAR` (M3); unitarias propias de `CambioPasswordService` y `PoliticaAutenticacionService` (A6 en `PLAN_TRABAJO_PENDIENTE.md`).

### Q.6 Postman
Carpeta `8e. Politica de autenticacion y cambio de contrasena` en `backend/postman/IncideSec.postman_collection.json`: 24 peticiones (política 17, cambio 7; longitud mínima 15), **no ejecutada**. Variables vacías: `passwordActual`, `passwordNueva`, `accessTokenNuevoAnterior`. La contraseña del usuario de prueba la genera la carpeta `2` (`usuarioNuevoPassword`). Precondición: el ADMIN debe tener `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` (O03, ejecutado el 2026-11-09 para A y B). Detalle en `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.7.

### Q.7 Configuración
`incidesec.seguridad.mfa.totp-disponible=false` y `incidesec.seguridad.mfa.correo-disponible=false` en `application.properties`. No hay propiedades nuevas para la política (vive en BD). `ddl-auto=validate`: `incidesec_dev` no tiene V36, así que arrancar el backend contra esa base falla (hallazgo B10).

### Q.8 Operación
- V36 se aplicó con `scripts/aplicar-sql.ps1` (ensayo con `ROLLBACK`, respaldo verificado previo, solo `Incidesec_test`). Ver `backend/sql/README.md` y D93, D94.
- Para activar una política: `PUT /api/seguridad/politica` con un ADMIN que tenga `SEGURIDAD_CONFIGURAR`. Sin ese permiso, la función no es accesible (A1).

### Q.9 Limitaciones y pendientes
Auditoría del Hito A (2026-11-09): M2, M3, M4 y bajos B1 a B11, en `docs/estado/ESTADO_ACTUAL.md` §10 y `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §0 (filas A1 a A9). Limitador en memoria (una instancia). Historial sin purga (B5).

### Q.10 Correspondencia académica
RF-01 (ampliación: cambio de contraseña), RF-02 (política y permisos), RNF-01, RNF-02 (revocación de sesiones), RNF-03 (política de contraseñas; **discrepancia**: la matriz usa el mismo ID para el logotipo), RNF-04 (auditoría). Todos los IDs están **por confirmar** con el documento académico. Ver `docs/academico/MATRIZ_TRAZABILIDAD.md` §1 y el informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_A_POLITICAS_PASSWORD.md`.

## R. Sesión por cookie HttpOnly, CSRF y Origin (2026-11-09; sustituye al JWT)

**Qué cambió.** El JWT y `oauth2-resource-server` se eliminaron (commit `71b3363`; `JwtConfig` ya no existe). La sesión es un token opaco de 32 bytes en la cookie `__Host-incidesec_sid`. En BD solo se guarda su SHA-256 (`sesiones.token_hash`; la tabla no cambió). Decisiones D99, D100 y D106.

**Archivos.** `seguridad/SesionCookies` (nombres, atributos, cookie `XSRF-TOKEN`, cabeceras), `seguridad/SesionCookieFilter` (autenticación por cookie, Origin y CSRF), `seguridad/ProteccionCsrf` (token CSRF = SHA-256 con prefijo `incidesec-csrf|`, comparación en tiempo constante), `seguridad/SesionAutenticador` (validación en BD y permisos), `seguridad/RotadorSesion` (rotación compare-and-set), `servicio/TokenService` (`generar`, `formaValida`, `hash`), `servicio/EmisorSesion`, `servicio/SesionService` (expiración).

**Reglas.**
1. Techo absoluto `creada_at + ttl-minutos` (480). Inactividad de 30 min (`inactividad-segundos`=1800).
2. Cada petición revalida la fila, el usuario, la organización y los permisos (D81).
3. Cookie de sesión: HttpOnly, Secure (por defecto), SameSite=Strict, Path=/, sin Domain. Con `secure=true` el nombre debe empezar por `__Host-`.
4. Cookie `XSRF-TOKEN` (legible): valor derivado del token de sesión. Cada POST, PUT, PATCH y DELETE autenticado por cookie exige `X-XSRF-TOKEN` (403 `CSRF_INVALIDO`).
5. `Origin` o `Referer` deben coincidir exactamente con `incidesec.cors.origins` (403 `ORIGEN_NO_PERMITIDO`). Login, verificación MFA y reenvío MFA son públicos, pero exigen Origin.
6. Rotación del identificador tras el cambio de contraseña y tras operaciones MFA sensibles.
7. Logout revoca la sesión y borra las cookies. `GET /api/auth/me` restaura la sesión.
8. Login con MFA pendiente: `mfaRequerido`, `desafioId`, `metodoMfa`, sin cookie ni token.

**Modo laboratorio (Postman).** Con `bearer-habilitado=true` (solo perfil `test`; el arranque falla si se activa fuera), la cabecera `X-Incidesec-Token-Mode: body` hace que el login devuelva `accessToken` en el cuerpo, y `Authorization: Bearer` autentica. Estas peticiones quedan exentas de Origin y CSRF, y no rotan la sesión.

**Variables.** `INCIDESEC_SESION_COOKIE_SECURE`, `INCIDESEC_SESION_COOKIE_NOMBRE`, `INCIDESEC_SESION_MODO_LOCAL`, `INCIDESEC_SESION_BEARER_HABILITADO` y `incidesec.sesion.ttl-minutos`. Detalle en `GUIA_ARRANQUE_LOCAL.md` §2.1.

**Pruebas (automatizadas, 2026-11-09).** `SesionCookieIT`, `SesionCookieFilterTest`, `SesionCookiesTest`, `ProteccionCsrfTest`, `SesionAutenticadorTest`, `SesionLaboratorioIT`, `SesionesIT`, `SesionConcurrenciaIT`, `EmisorSesionTest`, `TokenServiceTest`. Arranque real del JAR sin `INCIDESEC_JWT_SECRET` (`probar-arranque.ps1`). Detalle en `docs/pruebas/2026-11-09/INFORME_CIERRE_BLOQUE_MFA_SESIONES.md` §9.

**Límites.** No está validado en navegador. No hay HSTS ni redirección HTTPS en el repositorio (despliegue). Los limitadores son en memoria, por instancia. La exención CSRF de laboratorio no tiene prueba aislada (auditoría B). `SameSite=Strict` exige el mismo sitio entre frontend y API (proxy de Vite en desarrollo).

## S. Segundo factor: TOTP, correo y recuperación (2026-11-09; implementado y probado automáticamente; no validado)

Mapa de clases en §C.7. Flujos en `/api/auth/mfa/*` (`web/MfaController`):
- **TOTP.** `POST totp/inscribir` (reautenticación con contraseña) devuelve el factor, el secreto y el URI `otpauth`. `POST totp/confirmar` (factorId, código de 6 dígitos) activa el factor y devuelve 10 códigos de recuperación, que se muestran una sola vez. Un factor `ACTIVO` no se inscribe dos veces (409 `FACTOR_YA_ACTIVO`).
- **Correo (OTP).** `POST correo/inscribir` envía un código de 6 dígitos (solo HMAC en BD); `POST correo/confirmar` lo confirma. Factor más débil. Bloqueado para producción (D103).
- **Verificación en el login.** `POST verificar` (desafioId + código de 6 dígitos o de recuperación con formato `XXXXX-XXXXX`) emite la sesión por cookie. Todos los fallos devuelven 401 `MFA_INVALIDO`. Un código de recuperación se consume.
- **Reenvío.** `POST reenviar` (solo correo; `max-reenvios`, intervalo de 30 s).
- **Gestión.** `GET factores` (estado); `POST codigos-recuperacion/regenerar` (reautenticación y segundo factor; invalida los anteriores); `POST factores/{id}/revocar` (reautenticación y segundo factor; 204; un método con factores `ACTIVO` en la política no puede retirarse: 409 `METODO_MFA_EN_USO`).
- **Restablecimiento por administrador.** `POST /api/admin/usuarios/{id}/restablecer-mfa` (ver §T).
- **Límites.** 5 intentos por desafío, 10 por usuario, 100 por IP (`max-verificaciones-ip`). Anti-reutilización TOTP con `ultimo_uso_at`.
- **Sesión restringida.** `MFA_INSCRIPCION_PENDIENTE` cuando la política exige MFA y el usuario no tiene factor usable. Solo permite inscribirse.
- **Desactivación por defecto.** `totp-disponible=false` y `correo-disponible=false` en la configuración versionada. Con un método apagado, sus operaciones responden 409 `MFA_NO_DISPONIBLE`. `mfaObligatorio` no está activado (D108).
- **Pruebas.** `MfaFuncionalIT` (18), `TotpTest`, `MfaCriptoTest`, `SmtpMfaMailerTest` (GreenMail), `MfaDisponibilidadIT` (4). `MfaServiceTest` (22) se eliminó: pérdida de cobertura unitaria con mocks, anotada.
- **Límites.** No validado en navegador. Sin entrega a un SMTP de producción (M7: STARTTLS no forzado). Sin recuperación de cuentas sin dispositivo ni códigos (pendiente, PLAN P2).

## T. M2, M3, M4 y O03 (2026-11-09)

- **M2 (carrera login y cambio de contraseña).** `EmisorSesion.emitir` bloquea la fila del usuario (`UsuarioRepository.bloquear`, `PESSIMISTIC_WRITE`) en una transacción corta sin red, y rechaza si el hash validado ya no es el vigente. `CambioPasswordService` usa el mismo bloqueo. Un desafío MFA se invalida si `password_cambiada_at` es posterior a su creación. Prueba: `SesionConcurrenciaIT` (sin sleeps fijos) y `CambioPasswordIT`. Decisión D101.
- **M3 (límites de la política).** Mínimo del sistema de 15 caracteres (`PoliticaPassword.MINIMO_SISTEMA`); rotación DIAS 7 a 1095, MESES 1 a 36, ANIOS 1 a 3 (400 `ROTACION_FUERA_DE_LIMITES`); menos de 30 días exige `confirmarRotacionCorta` (409 `CONFIRMACION_REQUERIDA`). Quitar un método MFA con factores `ACTIVO` responde 409 `METODO_MFA_EN_USO`. La BD (V36) admite 12 a 128; la app impone 15 (D105). Lista local acotada de claves comunes: NO es base de datos de claves comprometidas. NIST SP 800-63B-4 recomienda al menos 15 caracteres como único factor y NO recomienda rotación periódica ni reglas de composición (son opciones de la organización).
- **M4 (exigir cambio de contraseña y restablecer MFA).** `POST /api/admin/usuarios/{id}/exigir-cambio-password` (204) y `POST /api/admin/usuarios/{id}/restablecer-mfa` (204). Requieren `USUARIOS_EDITAR` y `SEGURIDAD_CONFIGURAR`, reautenticación (`passwordActual`), y no aplican a uno mismo (409 `AUTO_OPERACION`), a administradores ni fuera del techo de permisos (403 `ELEVACION_NO_PERMITIDA`, auditada como `ESCALADA_DENEGADA`). Revocan las sesiones del objetivo y auditan `CAMBIO_PASSWORD_EXIGIDO`. No fijan ni revelan contraseñas (D104). **Limitaciones:** no hay olvido de contraseña por correo; los administradores protegidos requieren un procedimiento fuera de la API, no implementado.
- **O03 (permisos del ADMIN de laboratorio).** `backend/sql/organizacion/O03_conceder_seguridad_admin_laboratorio_PROPUESTO.sql` concede `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` al rol ADMIN de `lab-brian-a.example` y `lab-brian-b.example`. **Ejecutado el 2026-11-09** en `Incidesec_test`, con respaldo verificado y ensayo con `ROLLBACK`; efecto: 18 a 20 permisos en cada ADMIN, +4 `rol_permisos`, +2 `eventos_auditoria` (D109). No activa MFA ni rotación.
- **Pruebas.** `SeguridadPoliticaIT` (11), `PoliticaPasswordTest`, `PoliticaVencimientoTest`, `CambioPasswordIT` (17), `ExigirCambioPasswordIT`, `SesionConcurrenciaIT`. Detalle en `docs/pruebas/2026-11-09/INFORME_CIERRE_BLOQUE_MFA_SESIONES.md`.

