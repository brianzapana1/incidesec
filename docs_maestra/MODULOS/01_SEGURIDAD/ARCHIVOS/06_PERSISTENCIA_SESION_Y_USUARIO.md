# Lote 3 (parte B): entidad `Sesion`, `SesionRepository` y `UsuarioRepository`

Explicación por elemento, con la plantilla A–J. En los métodos de repositorio, el «cuerpo» es la **consulta**: se explica la consulta y la sentencia SQL que produce.

Código leído completo el 2026-11-19 (HEAD `2fd509b`). El esquema citado es `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql`. Los llamadores salen de `grep`. **No se ejecutó ninguna prueba ni ningún `EXPLAIN`.**

| Archivo | Líneas | Elementos (comprobados a mano contra el extractor; sin omisiones) |
|---|---|---|
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/Sesion.java` | 69 | La clase, 7 campos, 2 constructores y 10 métodos |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/SesionRepository.java` | 47 | La interfaz y 8 métodos declarados |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/UsuarioRepository.java` | 86 | La interfaz y 13 métodos declarados |

**Conceptos previos:**
- **Spring Data JPA** genera en tiempo de ejecución la implementación de una interfaz que extiende `JpaRepository<Entidad, Id>`. Así se heredan `save`, `findById`, `delete`… sin escribir código.
- Un método **derivado** (`findByIdAndOrganizacionIdAndDeletedAtIsNull`) se traduce a una consulta según su nombre.
- Un método con `@Query` usa **JPQL**, que consulta entidades y atributos Java, o **SQL nativo** (`nativeQuery = true`), que consulta tablas y columnas reales.
- `@Modifying` marca un `UPDATE` o `DELETE`. Devuelve el número de filas afectadas y **exige** una transacción activa del llamador.
- `@Param("x")` enlaza el parámetro Java con `:x`. Siempre es un **parámetro enlazado**, nunca texto concatenado, y eso impide la inyección SQL.

---

# 1. `Sesion.java` (entidad JPA)

## 1.0 La clase y su mapeo

| Elemento | Línea | Explicación |
|---|---|---|
| Javadoc | 16 | «Solo se guarda el hash SHA-256 del token opaco (`token_hash` cambia al rotar el identificador de la sesión).» |
| `@Entity` | 17 | Hibernate la gestiona como entidad |
| `@Table(name = "sesiones")` | 18 | Tabla `public.sesiones` (esquema, líneas 1436–1446) |
| `public class Sesion implements Persistable<UUID>` | 19 | `Persistable` (Spring Data) deja que la entidad diga si es **nueva** (§1.4) |
| `@Id private UUID id` | 21–22 | Clave primaria. **Sin `@GeneratedValue`**: el id lo asigna el código (`EmisorSesion`, `UUID.randomUUID()`). La tabla tiene `DEFAULT gen_random_uuid()`, pero no se usa. |
| `organizacion_id` | 24–25 | `nullable = false, updatable = false`: una sesión nunca cambia de organización |
| `usuario_id` | 27–28 | `nullable = false, updatable = false` |
| `token_hash` | 30–31 | `nullable = false, length = 128`, que coincide con `VARCHAR(128)` en la base. Guarda 64 caracteres hexadecimales: sobra margen. Es **actualizable**, porque la rotación lo cambia. La base impone `sesiones_token_hash_key UNIQUE` (línea 1916). |
| `creada_at` | 33–34 | `updatable = false` |
| `expira_at` | 36–37 | Actualizable: la renovación deslizante la cambia |
| `revocada_at` | 39–40 | Nulo mientras la sesión está viva |
| `@Transient private boolean nueva = true` | 42–43 | Hibernate no lo persiste. Es un indicador en memoria para `isNew()`. |

**No tiene *setters*.** El estado de una sesión ya guardada solo cambia con las sentencias `@Modifying` de `SesionRepository` (`rotar`, `extender`, `revocar…`). Así ningún código puede, por error, modificar la entidad cargada y que Hibernate la vuelque al hacer `flush`.

**Restricciones en la base** que la entidad no repite:
- `sesiones_check: expira_at > creada_at`;
- `sesiones_check1: revocada_at IS NULL OR revocada_at >= creada_at`;
- la FK compuesta `(organizacion_id, usuario_id) → usuarios(organizacion_id, id)`, que impide una sesión de un usuario de otra organización;
- `ON DELETE RESTRICT`;
- el índice `ix_sesiones_usuario (organizacion_id, usuario_id, expira_at DESC)`.

## 1.1 Constructor `protected Sesion()` (líneas 45–46)

Es vacío y `protected`. **JPA lo exige**: Hibernate crea la instancia con él y después rellena los campos por reflexión, al leer de la base. Es `protected` para que el código de aplicación no cree sesiones vacías. Nadie lo llama directamente.

## 1.2 Constructor `public Sesion(UUID id, UUID organizacionId, UUID usuarioId, String tokenHash, Instant creadaAt, Instant expiraAt)` (líneas 48–55)

- **B.** Crear una sesión nueva con todos sus datos obligatorios. `revocadaAt` queda `null`, y `nueva`, `true`.
- **C.** Los parámetros no se validan en Java. Las restricciones `NOT NULL` y los `CHECK` de la base rechazarían valores incoherentes; por ejemplo, `expiraAt ≤ creadaAt` violaría `sesiones_check`.
- **D.** Seis asignaciones.
- **E.** Lo llaman `EmisorSesion.java:51` (único en producción) y algunas pruebas, como `SesionServiceTest`.

## 1.3 `@Override public UUID getId()` (línea 57)

Devuelve `id`. Implementa `Persistable.getId()`. Lo usan `SesionAutenticador.java:76` (`sesion.getId()` para el principal) y `SesionService.renovarSiHaceFalta` (`s.getId()`).

## 1.4 `@Override public boolean isNew()` (línea 58)

- **B.** Spring Data (`SimpleJpaRepository.save`) pregunta `isNew()`:
  - si es `true`, llama a `EntityManager.persist`, que hace `INSERT`;
  - si es `false`, llama a `merge`, que hace un `SELECT` previo y luego un `INSERT` o un `UPDATE`.
- Sin `Persistable`, Spring decide por el id. Como el id ya viene asignado (no es nulo), la consideraría **no nueva** y haría `merge`, con un `SELECT` innecesario.
- **D.** `return nueva;`.

## 1.5 `@PostLoad @PostPersist void marcarPersistida()` (línea 59)

- **A.** Tiene visibilidad de paquete y dos **callbacks de ciclo de vida JPA**: Hibernate lo llama después de cargar la entidad de la base (`@PostLoad`) y después de insertarla (`@PostPersist`).
- **D.** `nueva = false;`.
- **Efecto.** Una sesión leída de la base o ya insertada deja de considerarse nueva. Así un `save` posterior haría `merge`, aunque el código actual no vuelve a llamar a `save` sobre una sesión existente.

## 1.6 Getters (líneas 61–66)

| Método | Devuelve | Usado en producción por |
|---|---|---|
| `getOrganizacionId()` | `organizacionId` | `SesionAutenticador.java:60`, `SesionService.java:54` |
| `getUsuarioId()` | `usuarioId` | `SesionAutenticador.java:61` |
| `getCreadaAt()` | `creadaAt` | `SesionAutenticador.java:58`, `SesionService.java:58` (techo) |
| `getTokenHash()` | `tokenHash` | `SesionService.java:57` (valor «anterior» del *compare-and-set*) |
| `getExpiraAt()` | `expiraAt` | `SesionService.java:71, 73` |
| `getRevocadaAt()` | `revocadaAt` | **Ningún uso** en `main` ni en `test` (búsqueda del 2026-11-19); la revocación se comprueba con `estaActiva` |

## 1.7 `public boolean estaActiva(Instant ahora)` (línea 68)

- **B.** La regla de vida de una fila: no revocada y no vencida.
- **D.** `return revocadaAt == null && expiraAt.isAfter(ahora);`.
  - `isAfter` es estricto: si `expiraAt == ahora`, la sesión **ya no** está activa.
  - **No** comprueba el techo absoluto: eso lo hace `SesionAutenticador`, que usa `SesionService.techoAbsoluto`.
- **E.** `SesionAutenticador.java:59` y `SesionService.java:54` (filtro en `rotar`).

| `revocadaAt` | `expiraAt` frente a `ahora` | Resultado |
|---|---|---|
| `null` | Posterior | `true` |
| `null` | Igual o anterior | `false` |
| Con valor | Cualquiera | `false` |

## 1.8 Pruebas y defensa

- **Pruebas:** `SesionServiceTest`, `SesionAutenticadorTest.rechazaSesionRevocadaExpiradaOSobreElTechoAbsoluto` y `EmisorSesionTest` (líneas 52–54).
- **En un minuto:** `Sesion` es la fila de la tabla `sesiones`. Guarda a quién pertenece, el hash del token, cuándo se creó, cuándo expira y si se revocó. No tiene *setters*: sus cambios se hacen con sentencias `UPDATE` atómicas en el repositorio. Implementa `Persistable` para que guardar una sesión nueva sea un `INSERT` directo.
- **Error que debe evitar:** decir que `estaActiva` aplica el límite de 8 horas. Eso lo hace `SesionAutenticador`.

---

# 2. `SesionRepository.java`

`public interface SesionRepository extends JpaRepository<Sesion, UUID>` (línea 14). Hereda `save`, que usa `EmisorSesion`; `findById`, que usa `SesionService.rotar`; y los demás métodos estándar.

**Patrón común de las sentencias `@Modifying`:** todas filtran por `id` u `usuario_id` **y** `organizacion_id`, para que una operación nunca alcance a otra organización aunque recibiera un id ajeno. Se ejecutan en la transacción de `SesionService` o de `UsuarioAdminService`, que tienen `@Transactional`.

Ninguna usa `clearAutomatically`. Por tanto, una entidad `Sesion` ya cargada en el mismo contexto **no** se refresca tras el `UPDATE`. En los usos actuales no importa:
- en `SesionService.rotar`, la entidad cargada se usa **antes** del `UPDATE`;
- en `renovarSiHaceFalta`, la entidad viene de fuera.

## 2.1 `buscar(UUID id, UUID organizacionId, UUID usuarioId)` (líneas 16–17)

- **Consulta JPQL:** `select s from Sesion s where s.id = :id and s.organizacionId = :org and s.usuarioId = :usuario`.
- **Retorno:** `Optional<Sesion>`.
- **Llamadores:** **ninguno** en `main` ni en `test` (búsqueda de `sesiones.buscar(` y de `.buscar(` sobre el repositorio, 2026-11-19). Es código muerto. Probablemente quedó de una versión anterior, sin evidencia histórica. Ver H-23.

## 2.2 `Optional<Sesion> findByTokenHash(String tokenHash)` (línea 19)

- **Tipo:** método **derivado**. Spring genera `select s from Sesion s where s.tokenHash = ?1`.
- **Por qué no filtra por organización:** es el paso que **descubre** la organización. El hash es único en toda la tabla (`UNIQUE`), así que como mucho hay una fila. Sin el token completo no se puede llegar a esa fila.
- **Índice:** la restricción `UNIQUE` crea un índice, así que la búsqueda es por índice. No se verificó con `EXPLAIN`.
- **Llamador:** `SesionAutenticador.java:56`, en **cada** petición autenticada.
- **Pruebas:** `SesionAutenticadorTest`, con un mock, y `SesionCookieIT`, contra la base real.

## 2.3 `int rotar(UUID id, UUID organizacionId, String hashAnterior, String nuevoHash)` (líneas 21–24)

- **Javadoc:** «Rotación atómica compare-and-set: solo si el hash vigente sigue siendo el anterior (0 filas = otra petición ya rotó).»
- **JPQL:** `update Sesion s set s.tokenHash = :nuevo where s.id = :id and s.organizacionId = :org and s.revocadaAt is null and s.tokenHash = :anterior`.
- **Cada condición y su motivo:**

  | Condición | Motivo |
  |---|---|
  | `id`, `org` | Aislamiento |
  | `revocadaAt is null` | No se rota una sesión revocada |
  | `tokenHash = :anterior` | El *compare-and-set*: si otra transacción ya cambió el hash, se actualizan 0 filas. PostgreSQL bloquea la fila durante el `UPDATE`, así que dos rotaciones simultáneas se serializan y la segunda ya no encuentra el hash anterior. |

- **Retorno:** 1 o 0.
- **Llamador:** `SesionService.java:57`.
- **Pruebas:** `SesionConcurrenciaIT.rotarEsCompareAndSetSobreElHashAnterior_laSegundaRotacionConElMismoHashNoActualiza` y `SesionServiceTest.rotarPierdeLaCarreraSiOtraPeticionYaRoto_noDevuelveTokenNuevo`.

## 2.4 `int revocar(UUID id, UUID organizacionId, Instant ahora)` (líneas 26–28)

- **JPQL:** `update Sesion s set s.revocadaAt = :ahora where s.id = :id and s.organizacionId = :org and s.revocadaAt is null`.
- **`revocadaAt is null`:** hace la operación **idempotente** y conserva la primera fecha de revocación. Revocar dos veces da 0 filas la segunda vez.
- **Llamador:** `SesionService.java:80`, desde `AuthService.logout`.
- **Prueba:** `AuthIT.logoutRevocaLaSesionDeVerdad`.

## 2.5 `int extender(UUID id, UUID organizacionId, Instant nueva)` (líneas 30–32)

- **JPQL:** `update Sesion s set s.expiraAt = :nueva where s.id = :id and s.organizacionId = :org and s.revocadaAt is null and s.expiraAt < :nueva`.
- **`expiraAt < :nueva`:** la expiración solo avanza. Si dos peticiones renuevan a la vez con valores distintos, nunca retrocede.
- **`revocadaAt is null`:** no se revive una sesión revocada.
- **No comprueba el techo:** lo garantiza el llamador, porque `nueva` ya viene acotada por `expiracionInicial`.
- **Llamador:** `SesionService.java:74`. El valor devuelto se ignora.

## 2.6 `int revocarOtrasDe(UUID usuarioId, UUID organizacionId, UUID sesionId, Instant ahora)` (líneas 34–37)

- **Javadoc:** revoca las sesiones del usuario salvo la indicada (cambio de contraseña: conserva la sesión actual).
- **JPQL:** `update Sesion s set s.revocadaAt = :ahora where s.usuarioId = :usuario and s.organizacionId = :org and s.revocadaAt is null and s.id <> :conservar`.
- **Llamador:** `SesionService.java:90` (`revocarOtras`), desde `CambioPasswordService.aplicar`. El número de filas se audita como `SESIONES_REVOCADAS:n`.
- **Prueba:** `CambioPasswordIT`.

## 2.7 `int eliminarVencidasAntesDe(Instant corte)` (líneas 39–42)

- **Javadoc:** solo sesiones muertas hace más que el corte (vencidas o revocadas).
- **JPQL:** `delete from Sesion s where s.expiraAt < :corte or (s.revocadaAt is not null and s.revocadaAt < :corte)`.
- **Es un `DELETE` masivo,** el único borrado físico del módulo. El corte es ahora − 30 días (retención).
- **Índice:** no existe uno que empiece por `expira_at`, porque el índice existente empieza por `organizacion_id`. Es previsible un recorrido completo de la tabla una vez al día. Es aceptable con pocas filas; no se midió.
- **Llamador:** `SesionService.java:99`, desde `LimpiezaSesionesJob` (solo con `limpieza-activa=true`).
- **Prueba:** `SesionServiceTest.limpiarEliminaSoloLoMasViejoQueLaRetencion`, con un mock.

## 2.8 `int revocarTodasDe(UUID usuarioId, UUID organizacionId, Instant ahora)` (líneas 44–46)

- **JPQL:** `update Sesion s set s.revocadaAt = :ahora where s.usuarioId = :usuario and s.organizacionId = :org and s.revocadaAt is null`.
- **Llamadores:**
  - `SesionService.java:85` (`revocarTodas`);
  - **directamente** `UsuarioAdminService.java:122` (desactivar), `:148` (exigir cambio) y `:175` (restablecer MFA).
- **Observación (H-23).** `SesionService.revocarTodas` **no tiene llamadores**: `UsuarioAdminService` salta la capa de servicio de sesiones y usa el repositorio directamente. Funciona igual, porque `UsuarioAdminService` es transaccional, pero hay dos caminos para la misma operación.

## 2.9 Defensa de `SesionRepository`

**En un minuto.** Este repositorio es la única puerta a la tabla `sesiones`. Las búsquedas son por el hash del token. Las modificaciones son sentencias `UPDATE` condicionales que filtran siempre por la organización y no tocan sesiones ya revocadas. La rotación compara el hash anterior para que solo una petición gane, y la expiración solo puede avanzar. El único borrado elimina las sesiones muertas hace más de 30 días.

**Preguntas:**

1. *«¿Por qué no cargar la entidad, modificarla y guardarla?»*
   Porque una sentencia condicional es atómica y no tiene carreras de lectura y escritura. Además, la entidad no tiene *setters*.
2. *«¿Una sesión revocada puede reactivarse?»*
   No: `extender` y `rotar` exigen `revocadaAt is null`.

---

# 3. `UsuarioRepository.java`

`public interface UsuarioRepository extends JpaRepository<Usuario, UUID>` (línea 17).

Hereda `save` y `saveAndFlush`, que usan `CambioPasswordService` y `UsuarioAdminService`, entre otros.

Mezcla tres tipos de consulta:
- métodos derivados;
- JPQL;
- **SQL nativo** sobre las tablas de RBAC y de auditoría.

## 3.1 `Optional<Usuario> buscarPorCorreo(UUID organizacionId, String correoMinusculas)` (líneas 19–20)

- **JPQL:** `select u from Usuario u where u.organizacionId = :org and lower(u.correo) = :correo and u.deletedAt is null`.
- **Contrato:** el llamador debe pasar el correo **ya en minúsculas** (lo indica el nombre del parámetro). La consulta aplica `lower` a la columna, no al parámetro.
- **Base:** el índice único parcial `ux_usuarios_correo_vigente ON usuarios (organizacion_id, lower(correo)) WHERE deleted_at IS NULL` (esquema, línea 2648). Garantiza un solo usuario vigente por correo y organización, y puede servir para esta consulta. Que se use realmente queda POR_VERIFICAR con `EXPLAIN`.
- **Llamadores:**
  - `AuthService.java:91` (login);
  - `BootstrapService.java:110`;
  - `UsuarioAdminService.java:90` (comprueba que el correo no exista antes de crear el usuario).
- **Pruebas:** `AuthServiceTest`, `UsuarioAdminServiceTest` y `AuthIT.mismoCorreoEnDosOrganizacionesResuelveLaCorrecta`.

## 3.2 `Optional<Usuario> findByIdAndOrganizacionIdAndDeletedAtIsNull(UUID id, UUID organizacionId)` (línea 22)

- **Derivado:** `where u.id = ?1 and u.organizacionId = ?2 and u.deletedAt is null`.
- **El método más usado del repositorio.** Es el patrón de aislamiento: buscar por id **y** organización.
- **Llamadores:**
  - `SesionAutenticador.java:62` (en cada petición);
  - `AuthService.java:148`;
  - `MfaService.java:206, 269, 491`;
  - `PoliticaAutenticacionService.java:108`;
  - `UsuarioAdminService.java:109, 184`;
  - **`incidentes/servicio/IncidenteService.java:166`**, que comprueba el responsable de un incidente.
- **Pruebas:** `SesionAutenticadorTest`, `UsuarioAdminServiceTest` e `IncidenteServiceTest`, entre otras.

## 3.3 `List<Usuario> findByOrganizacionIdAndDeletedAtIsNullOrderByCorreo(UUID organizacionId)` (línea 24)

- **Derivado,** con `order by u.correo asc`.
- **Llamador:** `UsuarioAdminService.java:74` (listar los usuarios).
- No se localizó ninguna prueba que lo nombre. Se cubre indirectamente con `AdminIT`.

## 3.4 `List<String> permisosDe(UUID organizacionId, UUID usuarioId)` (líneas 26–34)

- **Javadoc:** permisos efectivos, solo de roles vigentes de la propia organización.
- **SQL nativo, cláusula por cláusula:**

  ```sql
  SELECT DISTINCT p.codigo FROM usuario_roles ur
    JOIN roles r ON r.organizacion_id = ur.organizacion_id AND r.id = ur.rol_id AND r.deleted_at IS NULL
    JOIN rol_permisos rp ON rp.organizacion_id = ur.organizacion_id AND rp.rol_id = ur.rol_id
    JOIN permisos p ON p.id = rp.permiso_id
   WHERE ur.organizacion_id = :org AND ur.usuario_id = :usuario
  ```

  1. `FROM usuario_roles ur`: los roles asignados al usuario.
  2. `JOIN roles r ON` la misma organización **y** `deleted_at IS NULL`: un rol borrado lógicamente deja de conceder permisos de inmediato.
  3. `JOIN rol_permisos rp ON` la misma organización y el mismo rol: los permisos del rol.
  4. `JOIN permisos p`: el catálogo global, para obtener el código. No filtra por organización porque `permisos` es global.
  5. `DISTINCT`: un permiso que llega por dos roles aparece una sola vez.
  6. `WHERE`: el usuario de **esa** organización.

- **Por qué SQL nativo:** no hay entidades JPA para `usuario_roles` ni `rol_permisos`, que son tablas de unión con FK compuestas.
- **No filtra si el usuario está activo:** eso ya lo comprobó `SesionAutenticador` antes de llamar.
- **Llamadores:**
  - `SesionAutenticador.java:74` (en cada petición);
  - `RolAdminService.java:131` (techo de privilegios);
  - `UsuarioAdminService.java:225–226` (techo de privilegios);
  - **`incidentes/servicio/IncidenteService.java:169`** (el responsable debe tener `INCIDENTES_LEER`).
- **Pruebas:** `SesionAutenticadorTest`, `RbacModulosNuevosIT`, `DatosMaestrosSqlTest`, `RolAdminServiceTest`, `UsuarioAdminServiceTest` e `IncidenteServiceTest`.

## 3.5 `List<String> rolesDe(UUID organizacionId, UUID usuarioId)` (líneas 36–41)

- **SQL nativo:** `SELECT r.codigo FROM usuario_roles ur JOIN roles r ON (misma organización, mismo rol, deleted_at IS NULL) WHERE ur.organizacion_id = :org AND ur.usuario_id = :usuario ORDER BY r.codigo`.
- **Llamadores:**
  - `AuthService.java:153` (perfil);
  - `UsuarioAdminService.java:125, 191, 232` (el 232 decide si alguien es ADMIN con `anyMatch(ROL_ADMIN::equalsIgnoreCase)`).
- **Prueba:** `UsuarioAdminServiceTest`.

## 3.6 `List<Object[]> rolesDeOrganizacion(UUID organizacionId)` (líneas 43–49)

- **Javadoc:** filas `(usuario_id, código de rol)` de toda la organización, para listar sin el problema **N+1**: una consulta por usuario.
- **SQL:** `SELECT ur.usuario_id, r.codigo FROM usuario_roles ur JOIN roles r … WHERE ur.organizacion_id = :org ORDER BY r.codigo`.
- **Retorno:** `Object[]`, un tipo débil. Cada fila es `[UUID, String]`, y el llamador debe convertirla.
- **Llamador:** `UsuarioAdminService.java:72`, que lo convierte a `Map<UUID, List<String>>`.
- No se localizó una prueba que lo nombre; se cubre indirectamente con `AdminIT`.

## 3.7 `long contarAdminsActivos(UUID organizacionId, UUID excluirUsuarioId)` (líneas 51–59)

- **SQL:**

  ```sql
  SELECT count(DISTINCT u.id) FROM usuarios u
    JOIN usuario_roles ur … JOIN roles r … r.deleted_at IS NULL
   WHERE u.organizacion_id = :org AND u.activo AND u.deleted_at IS NULL
     AND lower(r.codigo) = 'admin' AND u.id <> :excluir
  ```

- **`lower(r.codigo) = 'admin'`:** coincide con `UsuarioAdminService.ROL_ADMIN = "ADMIN"` comparado sin distinguir mayúsculas. La constante está **duplicada** como literal SQL.
- **Uso:** garantizar que la organización nunca se quede sin un ADMIN activo, contando a los demás.
- **Llamadores:** `UsuarioAdminService.java:240` (`exigirOtroAdminActivo`) y `BootstrapService.java:122`.
- **Concurrencia:** la consulta en sí no bloquea. La serialización la da `OrganizacionRepository.bloquear`, que llaman los servicios antes (`UsuarioAdminService.cambiarEstado:108`).

## 3.8 `Optional<Usuario> bloquear(UUID id, UUID organizacionId)` (líneas 61–64)

- **Anotaciones:** `@Lock(LockModeType.PESSIMISTIC_WRITE)` y `@Query("select u from Usuario u where u.id = :id and u.organizacionId = :org and u.deletedAt is null")`.
- **SQL resultante en PostgreSQL:** `SELECT … FROM usuarios … FOR UPDATE`. Otras transacciones que pidan la misma fila con `FOR UPDATE` **esperan**. Las lecturas normales sin bloqueo no esperan.
- **Javadoc:** serializa los cambios de contraseña de un mismo usuario (el patrón de `OrganizacionRepository.bloquear`).
- **Requiere una transacción activa;** si no, Hibernate lanza `TransactionRequiredException`. Todos los llamadores la tienen:
  - `EmisorSesion.java:43`, con `@Transactional`;
  - `CambioPasswordService.java:82`, dentro de `tx.executeWithoutResult`;
  - `UsuarioAdminService.java:138, 163`, con `@Transactional`.
- **Tiempo de espera:** no se configura uno (`javax.persistence.lock.timeout`). La espera depende de la configuración de PostgreSQL (`lock_timeout`, sin límite por defecto). Una transacción colgada con la fila bloqueada haría esperar a los logins de ese usuario. Es de bajo riesgo, porque las transacciones son cortas. Registrado en H-24.
- **Pruebas:** `SesionConcurrenciaIT` (espera real) y `EmisorSesionTest`.

## 3.9 `long contarActivos(UUID organizacionId)` (líneas 66–67)

- **JPQL:** `select count(u) from Usuario u where u.organizacionId = :org and u.activo = true and u.deletedAt is null`.
- **Llamador:** `PoliticaAutenticacionService.java:247` (respuesta de la política: `usuariosActivos`).
- Sin prueba localizada que lo nombre.

## 3.10 `long contarActivosSinFechaDeCambio(UUID organizacionId)` (líneas 69–70)

- **JPQL:** igual que el anterior, más `and u.passwordCambiadaAt is null`.
- **Qué cuenta:** las cuentas migradas sin fecha conocida de cambio. Si se activa la rotación, su vencimiento se calcula desde la activación (`PoliticaVencimiento`).
- **Llamador:** `PoliticaAutenticacionService.java:247` (`usuariosSinFechaDeCambio`), para advertir al administrador.

## 3.11 `void quitarRoles(UUID organizacionId, UUID usuarioId)` (líneas 72–74)

- **Anotaciones:** `@Modifying` y SQL nativo: `DELETE FROM usuario_roles WHERE organizacion_id = :org AND usuario_id = :usuario`.
- **Uso:** primera mitad de «reemplazar roles»: borrar todos y volver a asignarlos.
- **Llamador:** `UsuarioAdminService.java:192`, en una transacción, seguido de `asignarRol` en la 193.
- **Retorno:** `void`, así que no informa del número de filas.

## 3.12 `void asignarRol(UUID organizacionId, UUID usuarioId, UUID rolId)` (líneas 76–81)

- **SQL:** `INSERT INTO usuario_roles (organizacion_id, usuario_id, rol_id) VALUES (:org, :usuario, :rol) ON CONFLICT DO NOTHING`.
- **`ON CONFLICT DO NOTHING`:** el conflicto es con la clave primaria `usuario_roles_pkey (organizacion_id, usuario_id, rol_id)` (esquema, línea 2156). Si la asignación ya existe, no falla: la operación es idempotente.
- **Las FK compuestas de la base** impiden asignar un rol de otra organización: `usuario_roles_organizacion_id_rol_id_fkey (organizacion_id, rol_id) → roles(organizacion_id, id)` y `usuario_roles_organizacion_id_usuario_id_fkey (organizacion_id, usuario_id) → usuarios(organizacion_id, id)` (líneas 3801 y 3809). Un rol ajeno provoca `DataIntegrityViolationException`, que `GlobalExceptionHandler` convierte en 409.
- **Llamadores:** `UsuarioAdminService.java:99` (crear) y `:193` (reemplazar), y `BootstrapService.java:123`.
- **Pruebas:** `UsuarioAdminServiceTest`, `AuditoriaBootstrapIT` e `IntegracionBase` (preparación de datos).

## 3.13 `long contarInicios(UUID organizacionId, UUID usuarioId)` (líneas 83–85)

- **SQL nativo:** `SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = :org AND actor_id = :usuario AND accion = 'LOGIN_EXITOSO'`.
- **Javadoc:** inicios de sesión completados (ya con MFA). La auditoría es inmutable y no se purga como las sesiones.
- **Observación.** Un repositorio de **usuarios** consulta la tabla de **auditoría**: la usa como fuente de estado (es la variante interna del hallazgo H-06). Además, el recuento depende de que `AuditoriaService.registrar` no haya fallado (H-17).
- **Índice:** **no existe** uno sobre `(organizacion_id, actor_id, accion)`. Los índices de `eventos_auditoria` son `ix_auditoria_correlacion (correlacion_id)` e `ix_auditoria_entidad (organizacion_id, entidad, entidad_id, creado_at DESC)` (líneas 2228 y 2235). Previsiblemente, PostgreSQL filtra por `organizacion_id` y recorre los eventos de la organización en **cada** `GET /api/auth/me`. El costo crece con la auditoría acumulada, que no se purga. No se midió con `EXPLAIN`. Ver H-24.
- **Llamador:** `AuthService.java:154` (`primerAcceso`).
- **Prueba:** `AuthIT.perfilIndicaPrimerAccesoSoloEnElPrimerLoginCompletado`.

## 3.14 Defensa de `UsuarioRepository`

**En un minuto.** `UsuarioRepository` da acceso a la tabla `usuarios` y, con SQL nativo, a las tablas de roles y permisos. Toda búsqueda incluye la organización. Los permisos efectivos se calculan con un JOIN que descarta los roles borrados lógicamente y quita duplicados. Para serializar los cambios de contraseña con el login, `bloquear` emite `SELECT … FOR UPDATE`. Las asignaciones de roles son idempotentes (`ON CONFLICT DO NOTHING`).

**Preguntas:**

1. *«¿Por qué SQL nativo para los permisos?»*
   Porque no hay entidades para las tablas de unión, y la consulta necesita JOIN por la organización y el rol (FK compuestas).
2. *«¿Cómo evitan el SQL injection?»*
   Todos los valores son parámetros enlazados (`:org`, `:usuario`). No hay concatenación de texto.
3. *«¿Qué pasa si se borra un rol?»*
   `deleted_at IS NULL` en el JOIN hace que deje de conceder permisos en la petición siguiente.

**Errores que debe evitar:**
- Decir que `bloquear` impide leer la fila: impide **otros bloqueos y escrituras** concurrentes.
- Decir que `permisosDe` comprueba si el usuario está activo.
