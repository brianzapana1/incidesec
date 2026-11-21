# Lote 5 (grupo B, parte 1): catálogo RBAC, entidades y repositorios

**Alcance:**
- `Permisos` (catálogo de códigos);
- las entidades `Permiso`, `Rol`, `Usuario` y `Organizacion`;
- `PermisoRepository`, `RolRepository` y `OrganizacionRepository`.

`UsuarioRepository` ya está en `06_PERSISTENCIA_SESION_Y_USUARIO.md` (lote 3). Aquí solo se cita.

Plantilla A–J, condensada para los *getters* y *setters*. Código leído completo el 2026-11-20 (HEAD `2fd509b`). Esquema citado: `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql`. **No se ejecutó ninguna prueba.**

| Archivo (bajo `backend/src/main/java/com/incidesec/backend/seguridad/`) | Líneas | Elementos (contrastados con `javap -p`) |
|---|---|---|
| `Permisos.java` | 110 | Clase final, 37 constantes, `CATALOGO` y el constructor privado |
| `entidad/Permiso.java` | 38 | Entidad de 3 campos, 2 constructores y 3 *getters* |
| `entidad/Rol.java` | 47 | Entidad de 5 campos, 2 constructores, 4 *getters* y `setNombre` |
| `entidad/Usuario.java` | 80 | Entidad de 11 campos, 2 constructores, 14 *getters* y *setters* y `estaVigente` |
| `entidad/Organizacion.java` | 50 | Entidad de 5 campos, 2 constructores, 6 *getters* y *setters* y `estaVigente` |
| `repositorio/PermisoRepository.java` | 12 | `findByCodigoIn` |
| `repositorio/RolRepository.java` | 48 | 8 métodos (4 derivados, 4 con `@Query`) |
| `repositorio/OrganizacionRepository.java` | 26 | `findByIdAndDeletedAtIsNull`, `bloquear` y `buscarPorDominio` |

---

# 0. El modelo RBAC de IncideSec en una página

```mermaid
erDiagram
  organizaciones ||--o{ usuarios : "organizacion_id"
  organizaciones ||--o{ roles : "organizacion_id"
  usuarios ||--o{ usuario_roles : "(organizacion_id, usuario_id)"
  roles ||--o{ usuario_roles : "(organizacion_id, rol_id)"
  roles ||--o{ rol_permisos : "(organizacion_id, rol_id)"
  permisos ||--o{ rol_permisos : "permiso_id"
```

- **`permisos`**: catálogo **global**, sin organización. 37 códigos; `permisos_codigo_key UNIQUE (codigo)`.
- **`roles`**: **por organización**. Índice único `ux_roles_codigo_vigente (organizacion_id, lower(codigo)) WHERE deleted_at IS NULL`: el código es único dentro de la organización, sin distinguir mayúsculas.
- **`rol_permisos`** y **`usuario_roles`**: tablas puente con clave primaria compuesta que **incluye `organizacion_id`**, y FK compuestas `(organizacion_id, rol_id)` → `roles(organizacion_id, id)` y `(organizacion_id, usuario_id)` → `usuarios(organizacion_id, id)`. Las sostienen las restricciones `UNIQUE (organizacion_id, id)` de `roles` y `usuarios` (`uq_roles_organizacion_id`, `uq_usuarios_organizacion_id`).

  **Consecuencia:** la base **impide** asignar a un usuario un rol de otra organización, aunque el código Java tuviera un defecto.
- **De la base a Spring Security:** `UsuarioRepository.permisosDe(org, usuario)` reúne los códigos de los roles del usuario. `SesionAutenticador` los convierte en autoridades `PERM_<codigo>` en **cada petición**, por eso un cambio de rol surte efecto de inmediato (`01_SECURITYCONFIG_FILTRO_Y_CSRF.md`, `02_TOKEN_AUTENTICADOR_Y_SESION.md`).
- **Autorización en los controladores:** `@PreAuthorize("hasAuthority('PERM_X')")`.

---

# 1. `Permisos.java`

## 1.0 La clase

`public final class Permisos` en el paquete raíz `seguridad`. Javadoc: «Catálogo inicial de permisos (código → descripción). Las autoridades de Spring llevan el prefijo PERM_».

**Constantes (líneas 8–67), 37 en total, agrupadas por módulo:**

| Grupo | Constantes |
|---|---|
| Administración (7) | `USUARIOS_LEER`, `USUARIOS_CREAR`, `USUARIOS_EDITAR`, `ROLES_LEER`, `ROLES_ASIGNAR`, `ROLES_GESTIONAR`, `AUDITORIA_LEER` |
| Incidentes (6) | `INCIDENTES_LEER`, `INCIDENTES_CREAR`, `INCIDENTES_EDITAR`, `INCIDENTES_CAMBIAR_ESTADO`, `INCIDENTES_ASIGNAR`, `INCIDENTES_SEGUIMIENTO` |
| Riesgos (2) | `RIESGOS_LEER`, `RIESGOS_EVALUAR` |
| Organización (1) | `ORGANIZACION_CONFIGURAR` (leer la configuración propia no exige permiso) |
| Evidencias (2) | `EVIDENCIAS_LEER`, `EVIDENCIAS_GESTIONAR` |
| Seguridad (2) | `SEGURIDAD_LEER`, `SEGURIDAD_CONFIGURAR` (comentario: «NO se concede a ningún rol existente») |
| Fuentes (2) | `FUENTES_LEER`, `FUENTES_GESTIONAR` |
| Señales (4) | `SENALES_LEER`, `SENALES_REVISAR`, `SENALES_ASOCIAR`, `SENALES_LEER_CONTENIDO` |
| Agentes Wazuh (3) | `AGENTES_LEER`, `AGENTES_SOLICITAR`, `AGENTES_APROBAR` |
| IA (2) | `IA_USAR`, `IA_DECIDIR` |
| Gateway de correo (6) | `CORREO_POLITICAS_GESTIONAR`, `CORREO_POLITICAS_PUBLICAR`, `CORREO_RETENER`, `CORREO_LIBERAR_SOLICITAR`, `CORREO_LIBERAR_APROBAR`, `CORREO_LIBERAR_DIRECTO` |

**`CATALOGO` (líneas 69–106):** `Map.ofEntries(...)` **inmutable** con las 37 entradas código → descripción. `Map.ofEntries` lanza `IllegalArgumentException` al cargar la clase si hay una clave repetida: una defensa gratuita contra duplicados.

**Para qué sirve el catálogo.** Es la **semilla**: `BootstrapService` inserta los permisos que falten en la tabla `permisos` (`16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md` §2). En ejecución, la verdad está en la base, no en este mapa. Las anotaciones `@PreAuthorize` escriben los códigos como literales (`'PERM_USUARIOS_LEER'`), **no** usan estas constantes: un error tipográfico en un `@PreAuthorize` no lo detectaría el compilador.

**Prueba:** `PermisosCatalogoTest`:
- `elCatalogoTiene37PermisosEIncluyeLosDeSeguridad`: comprueba el tamaño 37 con un comentario «36 + CORREO_LIBERAR_DIRECTO (V9)»;
- `elCatalogoIncluyeLosPermisosDeRiesgos`.

## 1.1 `private Permisos()` (líneas 108–109)

Constructor privado y vacío: impide instanciar una clase que solo contiene constantes. Sin llamadores.

**Defensa.** *«¿Qué pasa si se añade un permiso nuevo?»* Se añade la constante y su entrada en `CATALOGO`; se actualiza `PermisosCatalogoTest` (el tamaño). En las bases existentes, el permiso se crea al ejecutar el *bootstrap* o con el SQL de datos maestros (`docs/sql/BASE DE DATOS FINAL 48 TABLAS/02_DATOS_MAESTROS.sql`). El rol `ADMIN` lo recibe en el siguiente *bootstrap*, que le asigna **todos** los permisos.

---

# 2. `Permiso.java` (entidad)

`@Entity @Table(name = "permisos")`. Javadoc: «Catálogo global de permisos (no pertenece a una organización)».

| Campo | Columna | Mapeo |
|---|---|---|
| `id` | `id` | `@Id @GeneratedValue(strategy = UUID)` |
| `codigo` | `codigo` | `nullable = false, length = 100`; en la base, `UNIQUE` y `CHECK btrim <> ''` |
| `descripcion` | `descripcion` | `length = 300` |

| Elemento | Líneas | Explicación |
|---|---|---|
| `protected Permiso()` | 27–28 | Para JPA |
| `public Permiso(String codigo, String descripcion)` | 30–33 | Solo lo usa `BootstrapService` al sembrar el catálogo |
| `getId()` | 35 | Lo usan `RolAdminService` y `BootstrapService` para `RolRepository.asignarPermiso` |
| `getCodigo()` | 36 | Lo usan `RolAdminService.codigosDe` y `catalogo`, y `BootstrapService` |
| `getDescripcion()` | 37 | Lo usa `RolAdminService.catalogo` |

No hay *setters*: la API no modifica el catálogo («no existe endpoint para modificarlo», `AdminController.java:131`). Prueba: `RolesAuditoriaIT.elCatalogoDePermisosEsDeSoloLecturaPorLaApi`.

---

# 3. `Rol.java` (entidad)

`@Entity @Table(name = "roles")`.

| Campo | Columna | Mapeo |
|---|---|---|
| `id` | `id` | UUID generado |
| `organizacionId` | `organizacion_id` | `nullable = false, updatable = false`: un rol no cambia de organización |
| `codigo` | `codigo` | `nullable = false, length = 60`. Sin *setter*: inmutable tras crearse |
| `nombre` | `nombre` | `nullable = false, length = 100` |
| `deletedAt` | `deleted_at` | Borrado lógico; ningún método de la aplicación lo modifica |

**Columnas de la tabla no mapeadas:** `created_at` y `updated_at`, que tienen `DEFAULT now()`. Al no mapearlas, Hibernate no las envía en el `INSERT` y la base pone el valor por defecto. `updated_at` **no se actualiza** al renombrar, salvo que exista un disparador. **POR_VERIFICAR**: no se buscó un disparador de `updated_at` sobre `roles` en este lote.

| Elemento | Líneas | Explicación |
|---|---|---|
| `protected Rol()` | 33–34 | Para JPA |
| `public Rol(UUID organizacionId, String codigo, String nombre)` | 36–40 | Lo usan `RolAdminService.crear` (código en mayúsculas) y `BootstrapService` (`"ADMIN"`, `"Administrador"`) |
| `getId()` | 42 | Identificador |
| `getOrganizacionId()` | 43 | **Sin llamadores en Seguridad**: los servicios filtran la organización en la consulta (`findByIdAndOrganizacionIdAndDeletedAtIsNull`), no comparando después |
| `getCodigo()` | 44 | Comparación con `ADMIN` (`exigirNoProtegido`, `esRolAdmin`) y respuestas |
| `getNombre()` | 45 | Respuestas |
| `setNombre(String)` | 46 | Único cambio permitido; lo usa `RolAdminService.renombrar` |

---

# 4. `Usuario.java` (entidad)

`@Entity @Table(name = "usuarios")`. Javadoc: `organizacion_id` es una columna simple; las FK compuestas `(organizacion_id, id)` las impone PostgreSQL.

| Campo | Columna | Mapeo y significado |
|---|---|---|
| `id` | `id` | UUID generado |
| `organizacionId` | `organizacion_id` | `nullable = false, updatable = false` |
| `correo` | `correo` | `length = 320`. Se guarda en minúsculas (lo hacen los servicios). Índice único `ux_usuarios_correo_vigente (organizacion_id, lower(correo)) WHERE deleted_at IS NULL` |
| `nombre` | `nombre` | `length = 160` |
| `passwordHash` | `password_hash` | Hash BCrypt (`$2a$`/`$2b$`); nunca la contraseña |
| `activo` | `activo` | `true` por defecto en Java |
| `passwordCambiadaAt` | `password_cambiada_at` | Javadoc: `NULL` significa fecha desconocida (cuenta anterior a la migración V36); no se inventa una fecha |
| `cambioPasswordObligatorio` | `cambio_password_obligatorio` | Fuerza el cambio en el próximo acceso |
| `version` | `version` | `@Version`: bloqueo optimista. Hibernate añade `WHERE version = ?` a cada `UPDATE` e incrementa el valor; si otra transacción cambió la fila, lanza `ObjectOptimisticLockingFailureException`, que se convierte en 409 `CONFLICTO` |
| `deletedAt` | `deleted_at` | Borrado lógico |
| `deletedBy` | `deleted_by` | FK compuesta `fk_usuarios_deleted_by`; sin *getter* ni uso en Seguridad |

## 4.1 Constructores

- `protected Usuario()` (54–55): para JPA.
- `public Usuario(UUID organizacionId, String correo, String nombre, String passwordHash)` (57–62): asigna los cuatro valores. `activo` queda `true`, `cambioPasswordObligatorio` queda `false` y `passwordCambiadaAt` queda `null`; los llamadores ajustan estos dos últimos.
  - Llamadores (búsqueda de `new Usuario(` en `backend/src/main/java`): solo `UsuarioAdminService.crear` (fija `passwordCambiadaAt = now` y `cambioPasswordObligatorio = true`) y `BootstrapService.ejecutar` (fija solo `passwordCambiadaAt`). El módulo `plataforma` crea usuarios con SQL propio (`plataforma/repositorio/PlataformaRepositorio.java`, `INSERT INTO usuarios`), sin esta entidad: el mismo patrón que H-06 y H-18.

## 4.2 *Getters* y *setters* (líneas 64–77)

| Método | Línea | Llamadores principales |
|---|---|---|
| `getId()` | 64 | Casi todos los servicios |
| `getOrganizacionId()` | 65 | `MfaService.inscripcionRequerida` |
| `getCorreo()` | 66 | Respuestas, `PoliticaPassword` (la contraseña no puede contener el correo), envío MFA (`MfaService`) y URI TOTP |
| `getNombre()` | 67 | Respuestas (`UsuarioResponse`, `PerfilResponse`) |
| `getPasswordHash()` | 68 | `AuthService.login` (`PasswordEncoder.matches`), `CambioPasswordService`, `PoliticaAutenticacionService.reautenticar` |
| `setPasswordHash(String)` | 69 | `CambioPasswordService.aplicar` |
| `getPasswordCambiadaAt()` | 70 | `PoliticaAutenticacionService` (línea 228, calcula el vencimiento con `PoliticaVencimiento`) y `MfaService.verificar` (línea 211: invalida un desafío anterior a un cambio de contraseña) |
| `setPasswordCambiadaAt(Instant v)` | 71 | Alta y cambio de contraseña |
| `isCambioPasswordObligatorio()` | 72 | `PoliticaAutenticacionService` (línea 231, `EstadoPassword`), que consumen `SesionAutenticador` y `AuthService.perfil` (`GET /api/auth/me`) |
| `setCambioPasswordObligatorio(boolean v)` | 73 | `UsuarioAdminService.crear` y `exigirCambioPassword` (`true`); `CambioPasswordService` (`false`, línea 103) |
| `isActivo()` | 74 | `UsuarioAdminService.cambiarEstado` y `asignarRoles` (solo protegen al último administrador **activo**) |
| `setActivo(boolean)` | 75 | `UsuarioAdminService.cambiarEstado` |
| `getVersion()` | 76 | Sin llamadores de negocio localizados; lo gestiona Hibernate |
| `getDeletedAt()` | 77 | Sin llamadores directos localizados; `estaVigente` usa el campo |

## 4.3 `public boolean estaVigente()` (línea 79)

- **B.** Un usuario puede autenticarse solo si está activo **y** no está borrado.
- **D.** `activo && deletedAt == null`.
- **E.** `MfaService` (`filter(Usuario::estaVigente)`, líneas 206, 270 y 491), `AuthService.login` (línea 105), `SesionAutenticador` (línea 62), `CambioPasswordService` (82), `EmisorSesion` (43), `PoliticaAutenticacionService` (109) e `incidentes/IncidenteService` (166, responsable vigente).
- **G.** Usuario desactivado: `false`; reactivado: `true`; borrado lógicamente: `false` aunque `activo = true`.
- **I.** `AdminIT.desactivarUsuarioRevocaSusSesionesYBloqueaNuevosLogins`.

**Defensa.** *«¿Por qué `organizacionId` no es una relación `@ManyToOne`?»* Porque el aislamiento se hace con FK compuestas en PostgreSQL y filtros explícitos en cada consulta. Una relación JPA permitiría cargar la organización por navegación y complicaría el control. Es un compromiso a favor de la simplicidad.

---

# 5. `Organizacion.java` (entidad)

`@Entity @Table(name = "organizaciones")`. Esta clase vive en Seguridad aunque exista el módulo `organizaciones`, que tiene su propia configuración (`ConfiguracionOrganizacion`): H-02 y H-19.

| Campo | Columna | Mapeo |
|---|---|---|
| `id` | `id` | UUID generado |
| `nombre` | `nombre` | `length = 160` |
| `dominio` | `dominio` | `length = 255`, opcional. Índice único `ux_organizaciones_dominio_vigente (lower(dominio)) WHERE dominio IS NOT NULL AND deleted_at IS NULL` |
| `activa` | `activa` | `true` por defecto |
| `deletedAt` | `deleted_at` | Borrado lógico |

| Elemento | Líneas | Explicación |
|---|---|---|
| `protected Organizacion()` | 33–34 | Para JPA |
| `public Organizacion(String nombre, String dominio)` | 36–39 | Único llamador: `BootstrapService` (línea 79) |
| `getId()` | 41 | Identificador |
| `getNombre()` | 42 | Respuestas de perfil |
| `getDominio()` | 43 | Respuestas y depuración |
| `isActiva()` | 44 | Sin llamadores localizados (`estaVigente` lee el campo) |
| `setActiva(boolean)` | 45 | **Sin llamadores** en `backend/src/main/java`: la suspensión y la reactivación de una organización las hace `PlataformaRepositorio` con `UPDATE organizaciones SET activa = ...` (líneas 194 y 249). Código sin uso (se añade a la observación H-23) |
| `getDeletedAt()` | 46 | Sin llamadores localizados |
| `estaVigente()` | 49 | Javadoc: «Vigente = utilizable para iniciar sesión». `activa && deletedAt == null`. Lo usan `AuthService.login` (102), `SesionAutenticador` (64), `MfaService.verificar` (204) y `BootstrapService` (83) |

**Prueba:** `AdminIT.unaOrganizacionDeshabilitadaPierdeLaAdministracion`.

---

# 6. `PermisoRepository.java`

`public interface PermisoRepository extends JpaRepository<Permiso, UUID>`.

## 6.1 `List<Permiso> findByCodigoIn(Collection<String> codigos)` (línea 11)

- **A.** Consulta derivada de Spring Data.
- **B.** Resuelve varios códigos en una sola consulta.
- **D.** Spring Data genera `select p from Permiso p where p.codigo in (:codigos)`. Con una colección vacía, Hibernate genera una condición que no devuelve filas; `RolAdminService.permisosExistentes` no lo invoca con una colección vacía.
- **E.** Único llamador: `RolAdminService.permisosExistentes`.
- **F.** Lista sin orden garantizado.
- **G.** `{"ROLES_LEER","NO_EXISTE"}` devuelve 1 elemento; el servicio compara tamaños y responde 404.
- **H.** Comparar tamaños detecta los códigos desconocidos sin una consulta por código.
- **I.** `RolAdminServiceTest.rechazaCodigoDuplicadoYPermisoDesconocido` y `RolesAuditoriaIT.validaCodigoFormatoDuplicadoReservadoYPermisoDesconocido`.

`findAll()` (heredado) lo usan `RolAdminService.catalogo` y `BootstrapService`.

---

# 7. `RolRepository.java`

`public interface RolRepository extends JpaRepository<Rol, UUID>`. **Todas** las consultas reciben la organización.

## 7.1 `List<Rol> findByOrganizacionIdAndDeletedAtIsNullOrderByCodigo(UUID organizacionId)` (línea 16)

- **D.** Consulta derivada: `where organizacion_id = ? and deleted_at is null order by codigo`.
- **E.** `UsuarioAdminService.listarRoles` (`GET /api/admin/roles`).
- **I.** `AdminIT.listarRolesIncluyeSusPermisos`.

## 7.2 `List<Rol> findByOrganizacionIdAndIdInAndDeletedAtIsNull(UUID organizacionId, Collection<UUID> ids)` (línea 18)

- **D.** `where organizacion_id = ? and id in (...) and deleted_at is null`.
- **E.** `UsuarioAdminService.rolesDeLaOrganizacion`. Si el tamaño no coincide con los ids pedidos, responde 404: un rol de otra organización **no aparece** en el resultado.
- **I.** `UsuarioAdminServiceTest.asignarRolesDeOtraOrganizacionDa404YNoCambiaNada` y `PoliticaPrivilegiosIT.unAdminDeOtraOrganizacionNoPuedeUsarNuestroRolAdmin`.

## 7.3 `Optional<Rol> buscarPorCodigo(UUID organizacionId, String codigoMinusculas)` (líneas 20–21)

- **A.** `@Query("select r from Rol r where r.organizacionId = :org and lower(r.codigo) = :codigo and r.deletedAt is null")`.
- **C.** El llamador **debe** pasar el código ya en minúsculas: la consulta aplica `lower` solo a la columna.
- **D.** La comparación `lower(codigo)` coincide con la expresión del índice único `ux_roles_codigo_vigente`, así que PostgreSQL **puede** usarlo (no verificado con `EXPLAIN`).
- **E.** `RolAdminService.crear` (duplicados) y `BootstrapService` (busca `"admin"`).
- **G.** Con `ADMIN` guardado, `buscarPorCodigo(org, "admin")` lo encuentra.

## 7.4 `List<Object[]> permisosDeOrganizacion(UUID organizacionId)` (líneas 23–28)

- **A.** `@Query(nativeQuery = true)`:
  ```sql
  SELECT rp.rol_id, p.codigo FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id
   WHERE rp.organizacion_id = :org ORDER BY p.codigo
  ```
- **F.** Filas `[UUID rol_id, String codigo]`. Los llamadores las agrupan por rol (`Collectors.groupingBy`).
- **E.** `UsuarioAdminService.permisosPorRol` (para `listarRoles` y para el techo de privilegios).
- **H.** Una sola consulta para todos los roles evita el problema N+1.

## 7.5 `Optional<Rol> findByIdAndOrganizacionIdAndDeletedAtIsNull(UUID id, UUID organizacionId)` (línea 30)

- **D.** Consulta derivada por id **y** organización.
- **E.** `RolAdminService.rolDe`: un rol de otra organización da `Optional.empty()` y, por tanto, 404.
- **I.** `RolAdminServiceTest.unRolDeOtraOrganizacionEsNoEncontrado`.

## 7.6 `List<String> permisosDeRol(UUID organizacionId, UUID rolId)` (líneas 32–36)

- **A.** SQL nativo: `SELECT p.codigo FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id WHERE rp.organizacion_id = :org AND rp.rol_id = :rol ORDER BY p.codigo`.
- **E.** `RolAdminService.obtener`, `renombrar` y `reemplazarPermisos` (estado «antes»).

## 7.7 `void quitarPermisos(UUID organizacionId, UUID rolId)` (líneas 38–40)

- **A.** `@Modifying` y SQL nativo `DELETE FROM rol_permisos WHERE organizacion_id = :org AND rol_id = :rol`.
- **F.** Borra **todas** las filas del rol. Debe ejecutarse en una transacción: lo hace `RolAdminService.reemplazarPermisos` (`@Transactional`).
- **H.** «Reemplazar» = borrar todo e insertar lo nuevo: es más simple que calcular la diferencia en SQL. La diferencia se calcula en Java solo para la auditoría.

## 7.8 `void asignarPermiso(UUID organizacionId, UUID rolId, UUID permisoId)` (líneas 42–47)

- **A.** `@Modifying`, SQL nativo:
  ```sql
  INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id) VALUES (:org, :rol, :permiso)
  ON CONFLICT DO NOTHING
  ```
- **D.** `ON CONFLICT DO NOTHING` hace la operación **idempotente**: repetir la asignación no da error.
- **E.** `RolAdminService.crear` y `reemplazarPermisos`; `BootstrapService` (asigna todos los permisos a `ADMIN` en cada ejecución).
- **F.** Si el rol fuera de otra organización, la FK compuesta `(organizacion_id, rol_id)` lo rechazaría (y daría 409 por `DataIntegrityViolationException`).

**Pruebas del repositorio:** indirectas en `RolesAuditoriaIT`, `AdminIT` y `AuditoriaBootstrapIT`.

---

# 8. `OrganizacionRepository.java`

`public interface OrganizacionRepository extends JpaRepository<Organizacion, UUID>`.

## 8.1 `Optional<Organizacion> findByIdAndDeletedAtIsNull(UUID id)` (línea 17)

- **D.** Consulta derivada; excluye las organizaciones borradas.
- **E.** `AuthService`, `MfaService.verificar` (después añade `filter(Organizacion::estaVigente)`), `BootstrapService` (`orgId`).

## 8.2 `Optional<Organizacion> bloquear(UUID id)` (líneas 20–22)

- **A.** `@Lock(LockModeType.PESSIMISTIC_WRITE)` y `@Query("select o from Organizacion o where o.id = :id")`. Javadoc: serializa las operaciones que cambian administradores de una organización; evita dejarla sin administrador por una carrera.
- **B.** Un **cerrojo por organización** en la base.
- **D.** Hibernate añade la cláusula de bloqueo de escritura del dialecto de PostgreSQL. Otra transacción que pida el mismo bloqueo **espera** hasta el `commit` o el `rollback` de la primera.

  La cláusula exacta (`FOR UPDATE` o `FOR NO KEY UPDATE`) queda **POR_VERIFICAR**; la observación O-5.4 de `10_ERRORES_Y_AUDITORIA.md` explica por qué importa.
- **E.** `UsuarioAdminService.cambiarEstado`, `exigirCambioPassword`, `restablecerMfa` y `asignarRoles`; `PoliticaAutenticacionService` (`08_POLITICA_AUTENTICACION.md`).
- **F.** La fila queda bloqueada hasta el fin de la transacción. El valor devuelto se **ignora** en `UsuarioAdminService` (solo interesa el efecto). Si la organización no existe, devuelve vacío y el servicio sigue: el usuario buscado después tampoco existirá y dará 404.
- **G.** Dos administradores se desactivan mutuamente a la vez: el segundo espera, vuelve a contar los administradores activos al obtener el bloqueo y recibe 409 `ULTIMO_ADMIN` si ya no queda otro.
- **H.** Sin el bloqueo, las dos transacciones contarían «queda 1 administrador más» a la vez y la organización quedaría sin ninguno (anomalía de *write skew* en `READ COMMITTED`).
- **Límite.** No hay un tiempo de espera del bloqueo configurado (H-24 ya lo registra para `UsuarioRepository.bloquear`).
- **I.**
  - `PoliticaPrivilegiosIT.dosAdminsQueSeDesactivanALaVezNuncaDejanLaOrganizacionSinAdmin`;
  - `UsuarioAdminServiceTest.lasOperacionesQueCambianAdminsBloqueanLaOrganizacion` (unitaria: comprueba la llamada).

## 8.3 `Optional<Organizacion> buscarPorDominio(String dominioMinusculas)` (líneas 24–25)

- **A.** `@Query("select o from Organizacion o where lower(o.dominio) = :dominio and o.deletedAt is null")`.
- **C.** El parámetro debe llegar ya en minúsculas.
- **D.** La expresión coincide con el índice único `ux_organizaciones_dominio_vigente`.
- **E.** `AuthService.login` (cuando el login indica el dominio) y `BootstrapService`.
- **G.** `buscarPorDominio("empresa.bo")` encuentra la organización guardada como `Empresa.BO`.

---

# 9. Defensa del bloque RBAC

- *«¿Puede un usuario recibir un rol de otra empresa?»* No. El servicio lo impide (consulta por organización, 404) y, como segunda barrera, la FK compuesta de `usuario_roles` lo rechaza en la base.
- *«¿Dónde se comprueba un permiso?»* En `@PreAuthorize`, con las autoridades `PERM_*` que `SesionAutenticador` recalcula desde la base en cada petición. Por eso quitar un permiso surte efecto sin volver a iniciar sesión (`RolesAuditoriaIT.cambiarLosPermisosDeUnRolSurteEfectoInmediatoEnSusUsuarios`).
- *«¿Por qué los permisos son globales y los roles por organización?»* El permiso es una capacidad del software, igual para todos. El rol es una decisión de cada empresa.
