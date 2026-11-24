# 11_PLATAFORMA — `PlataformaRepositorio`

> Código: `plataforma/repositorio/PlataformaRepositorio.java` (254 líneas). **30** métodos explícitos: el constructor, 28 métodos y `Admin.toString`. Tiene además 3 records. Todo el SQL es **fijo y parametrizado** (`?`, sin concatenar valores). Verificado el 2026-11-24.

## 0. La clase (líneas 14–42)

- **A.** `public class PlataformaRepositorio`. **No** es `@Repository`: lo crea `PlataformaConfig` solo con la plataforma habilitada y la V6 presente. Su único campo es `final JdbcTemplate jdbc`.
- **B.** Todo el acceso a datos del plano: las tablas de la V6 y la creación de una organización **pendiente** con su ADMIN inicial.
- **H.**
  - **JDBC en vez de JPA:** el plano no tiene entidades JPA. Las tablas de la V6 no forman parte del modelo de dominio de la organización, y con `ddl-auto=validate` unas entidades JPA harían fallar el arranque cuando la V6 no existe (plataforma apagada). Con JDBC, nada se valida si el *bean* no se crea.
  - **Alternativa descartada:** entidades JPA más un `@ConditionalOnProperty` sobre el escaneo de entidades. Es más complejo y frágil.
  - **Riesgo:** escribe en tablas de `seguridad` sin pasar por sus servicios (H-18 / H-PLA-02).
- **J.** «¿Hay riesgo de inyección SQL?» No: cada valor viaja como parámetro. Los únicos literales son constantes del código.

## 0.1 Records

| Record (líneas) | Componentes | Uso |
|---|---|---|
| `Admin` (22–28) | `id`, `correo`, `nombre`, `passwordHash`, `totpCifrado`, `totpConfirmado`, `estado`, `ultimoPaso` y `creadoAt` | Principal de la sesión de plataforma (`@AuthenticationPrincipal Admin`) y resultado de las búsquedas |
| `Invitacion` (30–32) | `id`, `organizacionId`, `usuarioId`, `correo`, `estado`, `expiraAt`, `organizacion` (nombre) y `dominio` | Validación, aceptación, reenvío y suspensión |
| `OrganizacionResumen` (34–36) | `id`, `nombre`, `dominio`, `activa`, `creadaAt`, `usuarios` (conteo), `invitacionEstado`, `invitacionExpira` y `envioEstado` | Respuesta de `GET /api/plataforma/organizaciones` (JSON) |

### `Admin.toString()` (líneas 24–27): método explícito

- **A.** Sobrescribe el `toString` implícito del record.
- **B.** Que **nunca** se registre el hash de la contraseña ni la semilla TOTP cifrada. El `toString` implícito de un record imprime **todos** los componentes.
- **D.** Devuelve `"Admin[id=…, estado=…]"`.
- **H.** El `Admin` es el principal de Spring Security, y cualquier registro de depuración del `SecurityContext` lo imprimiría (auditoría 2026-11-13, B4).
- **J.** «¿Por qué no usar un DTO sin el hash como principal?» Bastaría con eso. El `toString` seguro es la medida mínima que se aplicó, y el principal nunca se serializa a JSON: `yo()` devuelve solo el correo y el nombre.

## 1. Utilidades

| Método (líneas) | Qué hace |
|---|---|
| `public PlataformaRepositorio(JdbcTemplate)` (40–42) | Guarda `jdbc` (trivial) |
| `private static Instant t(ResultSet, String)` (44–47) | Lee un `TIMESTAMPTZ` como `OffsetDateTime` y lo convierte a `Instant`; `null` si es nulo (trivial) |
| `private static Admin admin(ResultSet, int)` (65–69) | Correspondencia entre una fila de `SELECT_ADMIN` y `Admin` (trivial) |

## 2. `public boolean esquemaDisponible()` (líneas 49–56)

- **D.** `SELECT count(*) FROM unnest(ARRAY['administradores_plataforma','sesiones_plataforma','eventos_plataforma','invitaciones_admin']) t WHERE to_regclass('public.' || t) IS NOT NULL`. Devuelve `n == 4`.
- **E.** `PlataformaConfig.plataformaRepositorio`.
- **H.** `to_regclass` devuelve `NULL` si la tabla no existe, sin error. **No** comprueba `verificaciones_dominio`, que el código no usa.

## 3. Administradores

| # | Método (líneas) | SQL | Comentario |
|---|---|---|---|
| 1 | `int contarAdmins()` (71–73) | `SELECT count(*) FROM administradores_plataforma` | Lo usa el *bootstrap* |
| 2 | `Optional<Admin> adminPorCorreo(String)` (75–77) | `… WHERE lower(correo) = lower(?)` | Encaja con el índice único `lower(correo)` |
| 3 | `Optional<Admin> admin(UUID)` (79–81) | `… WHERE id = ?` | **Sin llamadores en el código de producción** (verificado con `grep`: H-PLA-12) |
| 4 | `UUID crearAdmin(correo, nombre, passwordHash, creadoPor)` (83–87) | `INSERT … RETURNING id` | El estado por defecto es `PENDIENTE_MFA` |
| 5 | `boolean renovarAltaVencida(correo, hash, Duration ventana)` (89–99) | `UPDATE … SET password_hash=?, totp_secreto_cifrado=NULL, created_at=now() WHERE lower(correo)=lower(?) AND estado='PENDIENTE_MFA' AND created_at < now() - make_interval(secs => ?) AND NOT EXISTS (… estado='ACTIVO')` | Solo renueva un alta **vencida**, y solo si no hay ningún ACTIVO. `make_interval(secs => double)` |
| 6 | `void guardarTotpPendiente(UUID, String cifrado)` (101–104) | `UPDATE … SET totp_secreto_cifrado=? WHERE id=? AND totp_confirmado_at IS NULL` | Nunca sobrescribe un TOTP ya confirmado |
| 7 | `boolean confirmarTotp(UUID, long paso, String nuevoHash)` (106–113) | `UPDATE … SET totp_confirmado_at=now(), totp_ultimo_paso=?, estado='ACTIVO', password_hash=?, cambio_password_requerido=false WHERE id=? AND totp_confirmado_at IS NULL AND totp_secreto_cifrado IS NOT NULL` | **Atómico:** activar la cuenta, fijar el paso y cambiar la contraseña ocurren en una sola sentencia. Una segunda confirmación no actualiza nada (`false`) |
| 8 | `boolean consumirPaso(UUID, long paso)` (115–118) | `UPDATE … SET totp_ultimo_paso=? WHERE id=? AND totp_ultimo_paso < ?` | **Anti-reutilización atómica:** dos peticiones con el mismo código no pueden ganar las dos; solo avanza si el paso es estrictamente mayor |

- **H.** Las reglas de estado están **en el `WHERE`**: el SQL decide, y no hay ventana de carrera entre leer y escribir. Además, el CHECK de la tabla impide un `ACTIVO` sin TOTP.
- **I.** `PlataformaBdTemporalIT.superadminExigeTotpNoReutilizaCodigosYLaTemporalDejaDeServir` y `elAltaVencidaNoSeCompleta…`.

## 4. Sesiones

| # | Método (líneas) | SQL |
|---|---|---|
| 9 | `void crearSesion(UUID adminId, String tokenHash, Instant expira, String ip)` (122–127) | `INSERT INTO sesiones_plataforma (administrador_id, token_hash, mfa_verificado_at, expira_at, ip_origen) VALUES (?, ?, now(), ?, ?::inet)` |
| 10 | `Optional<Admin> adminDeSesion(String tokenHash)` (129–137) | `JOIN` con la sesión, `WHERE s.token_hash=? AND s.revocada_at IS NULL AND s.expira_at > now() AND a.estado='ACTIVO'` |
| 11 | `void tocarSesion(String tokenHash)` (139–141) | `UPDATE … SET ultimo_uso_at=now()` |
| 12 | `void revocarSesion(String tokenHash)` (143–145) | `UPDATE … SET revocada_at=now() WHERE token_hash=? AND revocada_at IS NULL` |

- **H.**
  - En la base solo está el **hash** del token: una copia de la BD no permite suplantar sesiones.
  - `adminDeSesion` exige que el administrador siga ACTIVO: suspender la cuenta corta sus sesiones en la siguiente petición.
  - `ultimo_uso_at` se escribe en **cada** petición, pero ningún código lo lee: no hay caducidad por inactividad (H-PLA-08).
  - `?::inet` falla si la IP no es válida. `getRemoteAddr()` siempre devuelve una IP.

## 5. `void evento(UUID adminId, String accion, UUID organizacionId, String detalleJson)` (líneas 147–152)

- **D.** `INSERT INTO eventos_plataforma (…, detalle, correlacion_id) VALUES (?, ?, ?, ?::jsonb, gen_random_uuid())`.
- **H.**
  - El trigger de la V6 hace la tabla de **solo inserción**.
  - Los llamadores pasan un JSON fijo (`"{}"`) o construido con valores validados: el dominio en `crearOrganizacion` (patrón `DOMINIO`) o el JSON que arma Jackson en `PlataformaWazuhService.detalle`.
  - **Nunca** se pasan tokens, contraseñas ni códigos.

## 6. Organizaciones

### 6.1 `boolean dominioOcupado(String dominio)` (líneas 156–159)

`SELECT EXISTS (… FROM organizaciones WHERE lower(dominio)=lower(?) AND deleted_at IS NULL)`.
- **Límite:** no es atómico respecto del `INSERT` posterior. La integridad la garantiza el índice único `ux_organizaciones_dominio_vigente ON organizaciones (lower(dominio)) WHERE dominio IS NOT NULL AND deleted_at IS NULL` (V1, líneas 44–46).
  - En una carrera, la segunda alta falla en el `INSERT` con `DuplicateKeyException`, una `DataIntegrityViolationException`.
  - `GlobalExceptionHandler` responde `409 CONFLICTO` en lugar de `409 DOMINIO_DUPLICADO`: solo cambia el código de error (H-PLA-11).

### 6.2 `UUID[] crearOrganizacionPendiente(nombre, dominio, correoAdmin, nombreAdmin, hashInutilizable, Map<String,String> catalogo)` (líneas 161–177)

- **A.** Público. Devuelve `[organizacionId, usuarioId]`.
- **B.** Crear **todo** lo que necesita una organización nueva, en el estado pendiente.
- **D.** Seis pasos, dentro de la transacción del llamador (`TransactionTemplate` en `PlataformaService.crearOrganizacion`):
  1. `INSERT INTO organizaciones (nombre, dominio, activa) VALUES (?, ?, false) RETURNING id`;
  2. por cada permiso del catálogo: `INSERT INTO permisos (codigo, descripcion) … ON CONFLICT (codigo) DO NOTHING`, para que el catálogo global quede completo;
  3. `INSERT INTO roles (organizacion_id, codigo, nombre) VALUES (?, 'ADMIN', 'Administrador') RETURNING id`;
  4. `INSERT INTO rol_permisos … SELECT ?, ?, id FROM permisos WHERE codigo = ANY (?)`: **todos** los permisos del catálogo;
  5. `INSERT INTO usuarios (…, password_hash, activo) VALUES (…, ?, false)` con el hash **inutilizable** (BCrypt de 256 bits aleatorios que nadie conoce);
  6. `INSERT INTO usuario_roles`, y `INSERT INTO eventos_auditoria` con `ORGANIZACION_CREADA_PLATAFORMA` (`actor_id` NULL, `'{}'`).
- **F.** Si falla cualquier paso, la transacción entera se revierte.
- **H.**
  - El ADMIN no tiene una contraseña utilizable hasta aceptar la invitación. Nadie, ni el SUPERADMIN, conoce una credencial de la organización.
  - El rol ADMIN recibe el catálogo **completo**: es el administrador de la organización.
  - **Riesgo:** escribe 7 tablas de `seguridad` con SQL propio (H-PLA-02).
- **I.** `PlataformaBdTemporalIT.altaDeOrganizacionInvitacionYActivacionDeUnSoloUso`.

### 6.3 `List<OrganizacionResumen> organizaciones(int limite)` (líneas 179–191)

`SELECT` de `organizaciones` no borradas, con el conteo de usuarios (subconsulta) y la **última** invitación (`LEFT JOIN LATERAL … ORDER BY creada_at DESC LIMIT 1`), ordenadas por `created_at DESC` y con `LIMIT ?`. **Solo metadatos**: ningún dato de contenido. El llamador fija `limite = 500`, sin paginación (H-PLA-09).

### 6.4 `int fijarActiva(UUID org, boolean activa)` (líneas 193–195)

`UPDATE organizaciones SET activa=? WHERE id=? AND deleted_at IS NULL`. Devuelve las filas afectadas.

## 7. Invitaciones

| # | Método (líneas) | SQL y comentario |
|---|---|---|
| 13 | `UUID crearInvitacion(org, usuario, correo, tokenHash, expira, creadaPor)` (199–203) | `INSERT … RETURNING id`. El índice único parcial (una PENDIENTE por organización) obliga a `revocarPendientes` antes del reenvío |
| 14 | `int revocarPendientes(UUID org)` (205–208) | `UPDATE … SET estado='REVOCADA' WHERE organizacion_id=? AND estado='PENDIENTE'` |
| 15 | `void marcarEnvio(UUID invitacion, String estado)` (210–212) | `UPDATE … SET envio_estado=?`, con `ENVIADO` o `FALLIDO` (CHECK) |
| 16 | `Optional<Invitacion> invitacionPorHash(String tokenHash)` (214–222) | `JOIN organizaciones … WHERE i.token_hash = ?` |
| 17 | `Optional<Invitacion> ultimaInvitacion(UUID org)` (224–232) | `… ORDER BY (i.estado='USADA') DESC, i.creada_at DESC LIMIT 1`: si alguna se usó, devuelve **esa**, para saber si la organización ya se activó |
| 18 | `boolean consumir(UUID invitacion)` (234–238) | `UPDATE … SET estado='USADA', usada_at=now() WHERE id=? AND estado='PENDIENTE' AND expira_at > now()`. **Consumo atómico:** solo una petición gana |
| 19 | `void bloquearOrganizacion(UUID org)` (240–243) | `SELECT id FROM organizaciones WHERE id=? FOR UPDATE`. Serializa `aceptar` y `reenviar` |
| 20 | `boolean activarAdmin(UUID org, UUID usuario, String passwordHash)` (245–253) | Véase §7.1 |

### 7.1 `activarAdmin` (líneas 245–253)

- **D.**
  1. `UPDATE usuarios SET password_hash=?, password_cambiada_at=now(), activo=true WHERE organizacion_id=? AND id=? AND activo=false`. Si no afecta a **una** fila, devuelve `false`: no se sobrescribe la contraseña de un ADMIN ya activo.
  2. `UPDATE organizaciones SET activa=true WHERE id=?`.
  3. `INSERT INTO eventos_auditoria` con `ADMIN_INICIAL_ACTIVADO` (actor = el propio usuario).
- **I.** `PlataformaBdTemporalIT.dosActivacionesSimultaneasDelMismoEnlaceSoloUnaGana`.
