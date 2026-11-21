# Lote 5 (grupo E): `Dtos.java`, los 20 records restantes

**Alcance:** los records de `backend/src/main/java/com/incidesec/backend/seguridad/web/dto/Dtos.java` que quedaban `INVENTARIADO`.
- Los 8 ya explicados están en `03_DTOS_AUTENTICACION.md` (`LoginRequest`, `LoginResponse`, `PerfilResponse` y `CambioPasswordRequest`) y en `08_POLITICA_AUTENTICACION.md` §5 (`ActualizarPoliticaRequest`, `ReautenticacionRequest`, `MetodosMfaDisponibles` y `PoliticaAutenticacionResponse`).
- La clase contenedora, `SIN_NUL`, `CODIGO_MFA` y «qué es un record» están en `03_DTOS_AUTENTICACION.md` §2–3.

Código leído completo el 2026-11-20 (HEAD `2fd509b`). **No se ejecutó ninguna prueba.**

## 0. Reglas comunes a todos los records de este documento

| Aspecto | Comportamiento |
|---|---|
| **Qué son** | Objetos de transporte inmutables. **No ejecutan** lógica ni llamadas: los construye un servicio (respuestas) o Jackson (peticiones) |
| **Deserialización** (peticiones) | Jackson 3 crea el record con su **constructor canónico**, asociando cada propiedad JSON con un componente por su nombre. Una propiedad ausente da `null` (o `false`/`0` en los primitivos). El tratamiento de las propiedades desconocidas sigue POR_VERIFICAR (índice §1, pendiente heredado) |
| **Validación** | Las anotaciones de Bean Validation (`jakarta.validation.constraints`) se evalúan **solo** con `@Valid` en el controlador. Un fallo produce `400 VALIDACION_FALLIDA` con los nombres de campo (`GlobalExceptionHandler.handleMethodArgumentNotValid`) |
| **Serialización** (respuestas) | Jackson escribe un objeto JSON con una propiedad por accesor. `Instant` sale en ISO-8601; `UUID`, como texto; `List`, como arreglo |
| **Métodos implícitos** | Constructor canónico, un accesor por componente, `equals`, `hashCode` y `toString`. Solo se redefine `toString` cuando hay secretos |
| **`SIN_NUL`** | `[^\u0000]*`: rechaza el carácter NUL, que PostgreSQL no admite en `text` (`03_DTOS_AUTENTICACION.md` §2.2) |
| **`CODIGO_MFA`** | `\d{6}\|[A-Za-z2-7]{5}-?[A-Za-z2-7]{5}`: un TOTP, un código de correo o uno de recuperación |

Las validaciones de **contenedor** (`List<@NotNull UUID>`, `List<@NotBlank @Size(max = 100) String>`) validan **cada elemento**. En el error, el campo aparece con su índice (por ejemplo `rolIds[0]`).

---

# 1. Records de MFA

## 1.1 `InscripcionTotpResponse(UUID factorId, String secreto, String otpauthUri)` (líneas 125–130)

| Componente | Tipo | Contenido |
|---|---|---|
| `factorId` | `UUID` | El factor `PENDIENTE` recién creado |
| `secreto` | `String` | El secreto en Base32 (32 caracteres), para teclearlo |
| `otpauthUri` | `String` | La URI `otpauth://totp/IncideSec:<correo>?secret=...` para el QR |

- **Javadoc:** es la respuesta **única** de la inscripción TOTP: el secreto y la URI no se vuelven a mostrar.
- **`toString()` propio** (126–129): `InscripcionTotpResponse[factorId=..., secreto=***, otpauthUri=***]`. Si se registrara en el log, no filtraría el secreto.
- **La construye** `MfaService.inscribirTotp`; la devuelve `POST /api/auth/mfa/totp/inscribir`.
- **Riesgo funcional:** un *proxy* o una herramienta que registre los **cuerpos** de las respuestas sí vería el secreto; el `toString` solo protege los logs de la aplicación.
- **Prueba:** `FugasDeSecretosTest.toStringDeLosDtoMfaOcultaSecretosCodigosYUri`.

## 1.2 `ConfirmarTotpRequest(@NotNull UUID factorId, @NotBlank @Pattern(regexp = "\\d{6}") String codigo)` (líneas 132–137)

- **Validación:** el factor es obligatorio y el código, exactamente 6 dígitos. **No** admite un código de recuperación (aún no existe ninguno).
- **`toString()` propio:** `codigo=***`.
- **Lo usa** `POST /api/auth/mfa/totp/confirmar` y llega a `MfaService.confirmarTotp(actor, factorId, codigo)`.
- **Errores:** 400 por formato; 404 por un factor ajeno o no pendiente; 400 `MFA_CODIGO_INCORRECTO`; 409 `MFA_FACTOR_ILEGIBLE`; 429.

## 1.3 `CodigosRecuperacionResponse(List<String> codigosRecuperacion)` (líneas 140–145)

- **Contenido:** los 10 códigos `XXXXX-XXXXX` en claro. Javadoc: se entregan **una sola vez**; en la base solo queda su hash.
- **`toString()` propio:** `codigosRecuperacion=***`.
- **La construyen** `MfaService.confirmarTotp` y `regenerarCodigos`.
- **Serialización:** `{"codigosRecuperacion":["ABCDE-FGHIJ", ...]}` (el frontend lo tipa así en `mfaApi.ts`).

## 1.4 `InscripcionCorreoResponse(UUID factorId, UUID desafioId, boolean correoLocal)` (líneas 147–148)

| Componente | Significado |
|---|---|
| `factorId` | El factor de correo `PENDIENTE` |
| `desafioId` | El desafío `MFA_ALTA`, que se usa en `/correo/confirmar` |
| `correoLocal` | `true` con Mailpit: la interfaz avisa de que el correo no salió de la máquina |

Sin secretos (el código viaja solo por correo). `toString` implícito. Lo construye `MfaService.inscribirCorreo`.

## 1.5 `ConfirmarCorreoRequest(@NotNull UUID desafioId, @NotBlank @Pattern(regexp = "\\d{6}") String codigo)` (líneas 150–155)

Igual que §1.2, pero con el desafío. `toString` oculta el código. Llega a `MfaService.confirmarCorreo`.

## 1.6 `OperacionMfaRequest(@NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String passwordActual, @NotBlank @Pattern(regexp = CODIGO_MFA) String codigo)` (líneas 158–164)

- **Javadoc:** reautenticación por contraseña **más** un código TOTP o de recuperación vigente.
- **Validación:** los dos son obligatorios. La contraseña tiene un máximo de 128 caracteres (el mismo límite que el login, que acota el coste de BCrypt) y no puede contener NUL.
- **`toString()`:** oculta ambos.
- **Lo usa** `POST /api/auth/mfa/codigos-recuperacion/regenerar`, que llega a `regenerarCodigos`.

## 1.7 `RevocarFactorRequest(@NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String passwordActual, @Pattern(regexp = CODIGO_MFA) String codigo)` (líneas 167–173)

- **Javadoc:** el código es obligatorio si el usuario tiene un TOTP activo (y el factor a revocar no es un pendiente). Esa regla la impone **el servicio**, no el DTO: por eso `codigo` **no** tiene `@NotBlank`.
- **Validación:** `@Pattern` sobre `null` es válido (Bean Validation considera válido `null` en `@Pattern`); con una cadena vacía, `""` no cumple el patrón y da 400.
- **`toString()`:** oculta ambos.
- **Frontend:** `mfaApi.ts` solo envía `codigo` si existe (`...(codigo ? { codigo } : {})`), y así evita la cadena vacía.
- **Lo usa** `POST /api/auth/mfa/factores/{id}/revocar`, que llega a `MfaService.revocar`.

## 1.8 `FactorMfaResponse(UUID id, String tipo, String estado, Instant creadoAt, Instant confirmadoAt, Instant ultimoUsoAt)` (líneas 175–177)

- **Contenido:** los metadatos del factor. **Nunca** `secretoCifrado` ni `claveVersion`.
- **Lo construye** `MfaService.respuesta(FactorMfa)`; aparece en `confirmarCorreo` y dentro de `MfaEstadoResponse.factores`.
- **`ultimoUsoAt`:** para TOTP es el **inicio del paso** usado (múltiplo de 30 s), no el instante exacto del uso.

## 1.9 `MfaEstadoResponse(boolean mfaObligatorio, MetodosMfaDisponibles disponibles, MetodosMfaDisponibles permitidos, List<FactorMfaResponse> factores, int codigosRecuperacionDisponibles)` (líneas 180–182)

- **Javadoc:** el estado MFA del propio usuario, sin secretos. `disponibles` = los del **despliegue**; `permitidos` = los de la **política**.
- **Composición:** reutiliza `MetodosMfaDisponibles(totp, correo)` (`08_...` §5) en dos componentes con significados distintos.
- **Lo construye** `MfaService.estado`; lo devuelve `GET /api/auth/mfa/factores`.
- **Ejemplo:** `{"mfaObligatorio":true,"disponibles":{"totp":true,"correo":false},"permitidos":{"totp":true,"correo":true},"factores":[{...}],"codigosRecuperacionDisponibles":10}`.

---

# 2. Records de administración de usuarios

## 2.1 `UsuarioResponse(UUID id, String correo, String nombre, boolean activo, List<String> roles)` (líneas 192–193)

- **Contenido:** los datos visibles de un usuario y los **códigos** de sus roles.
- **Nunca** el hash, la versión, las fechas ni `cambioPasswordObligatorio`.
- **Lo construye** `UsuarioAdminService.respuesta`; lo devuelven `listar`, `crear`, `cambiarEstado` y `asignarRoles`.
- **Privacidad:** contiene correos; solo llega a quien tiene `PERM_USUARIOS_LEER` o al operador que hizo la operación.

## 2.2 `CrearUsuarioRequest` (líneas 195–205)

| Componente | Validación |
|---|---|
| `correo` | `@NotBlank @Email @Size(max = 320) @Pattern(SIN_NUL)` |
| `nombre` | `@NotBlank @Size(max = 160) @Pattern(SIN_NUL)` |
| `password` | `@NotBlank @Size(max = 128) @Pattern(SIN_NUL)` |
| `rolIds` | `@Size(max = 8) List<@NotNull UUID>`; la lista puede ser `null` |

- **`@Email`** de Hibernate Validator acepta un formato amplio (por ejemplo `ana@empresa`, sin punto). La normalización (`trim` y minúsculas) la hace el servicio.
- **Los límites** coinciden con las columnas: `correo varchar(320)` y `nombre varchar(160)`.
- **`toString()` propio** (201–204): muestra el correo, el nombre y `rolIds`, y oculta `password`.
- **Lo usa** `POST /api/admin/usuarios`, que llega a `UsuarioAdminService.crear`.
- **Errores:** 400 `VALIDACION_FALLIDA` o `PASSWORD_NO_VALIDA`; 409 `CORREO_DUPLICADO`; 404 por un rol; 403 `ELEVACION_NO_PERMITIDA`.
- **Prueba:** `FugasDeSecretosTest.toStringDeLasPeticionesOcultaLaContrasena` y `AdminIT.crearUsuarioValidaEntradas`.

## 2.3 `EstadoRequest(@NotNull Boolean activo)` (líneas 207–208)

- **Por qué `Boolean` y no `boolean`:** con el primitivo, un JSON sin `activo` daría `false` y **desactivaría** al usuario por omisión. Con `Boolean`, la ausencia es `null` y `@NotNull` la rechaza con 400.
- **Lo usa** `PATCH /api/admin/usuarios/{id}/estado`; el controlador pasa `req.activo()` (con *unboxing* seguro tras la validación).

## 2.4 `AsignarRolesRequest(@NotNull @Size(max = 8) List<@NotNull UUID> rolIds)` (líneas 210–211)

- **Validación:** la lista es obligatoria (puede estar **vacía**, y entonces deja al usuario sin roles), con un máximo de 8 elementos no nulos.
- **Lo usa** `PUT /api/admin/usuarios/{id}/roles`, que llega a `asignarRoles`.

---

# 3. Records de roles y permisos

## 3.1 `RolResponse(UUID id, String codigo, String nombre, List<String> permisos)` (líneas 213–214)

Lo construyen `RolAdminService.respuesta` y `UsuarioAdminService.listarRoles`. `permisos`: los códigos ordenados.

## 3.2 `CrearRolRequest` (líneas 216–220)

| Componente | Validación |
|---|---|
| `codigo` | `@NotBlank @Pattern(regexp = "[A-Za-z][A-Za-z0-9_]{1,59}")`: empieza por una letra, de 2 a 60 caracteres, solo letras, dígitos y `_`. El tope coincide con `roles.codigo varchar(60)` |
| `nombre` | `@NotBlank @Size(max = 100) @Pattern(SIN_NUL)` |
| `permisos` | `@Size(max = 50) List<@NotBlank @Size(max = 100) String>`; puede ser `null` |

- El patrón del código **excluye** espacios y guiones: sin él, `"ROL X"` llegaría al servicio. El servicio pasa el código a mayúsculas.
- Sin `toString` propio (no hay secretos).
- **Prueba:** `RolesAuditoriaIT.validaCodigoFormatoDuplicadoReservadoYPermisoDesconocido`.

## 3.3 `ActualizarRolRequest(@NotBlank @Size(max = 100) @Pattern(regexp = SIN_NUL) String nombre)` (líneas 222–223)

Solo el nombre: el código es inmutable por diseño. Lo usa `PUT /api/admin/roles/{id}`.

## 3.4 `PermisosRolRequest(@NotNull @Size(max = 50) List<@NotBlank @Size(max = 100) String> permisos)` (líneas 225–226)

La lista es obligatoria (vacía = el rol sin permisos), con un máximo de 50 (el catálogo tiene 37). Lo usa `PUT /api/admin/roles/{id}/permisos`.

## 3.5 `PermisoResponse(String codigo, String descripcion)` (líneas 228–229)

Lo construye `RolAdminService.catalogo`. `descripcion` puede ser `null` (la columna lo admite).

---

# 4. Records de auditoría y paginación

## 4.1 `AuditoriaResponse` (líneas 231–234)

| Componente | Tipo | Origen (`AuditoriaConsultaService.fila`) |
|---|---|---|
| `id` | `UUID` | `e.id` |
| `actorId` | `UUID` | `e.actor_id` (puede ser `null`) |
| `accion` | `String` | `e.accion` |
| `entidad` | `String` | `e.entidad` |
| `entidadId` | `UUID` | `e.entidad_id` |
| `detalle` | `String` | `e.despues::text`: el JSONB **como texto**, no como objeto anidado |
| `creadoAt` | `Instant` | `e.creado_at` |
| `correlacionId` | `UUID` | `e.correlacion_id` |
| `actorTipo` | `String` | `USUARIO`, `SISTEMA` o `INTEGRACION` |
| `actorNombre` | `String` | `u.nombre` (`null` si no hay actor) |
| `actorCorreo` | `String` | `u.correo` |
| `actorEstado` | `String` | `ACTIVO`, `INACTIVO`, `ELIMINADO`, `NO_DISPONIBLE` o `null` |

- **Por qué `detalle` es texto:** el contenido varía según la acción (`{"motivo":...}` o `{"ref":...,"agregados":...}`), y el frontend lo muestra tal cual. Un objeto anidado exigiría un tipo por acción.
- **Privacidad:** contiene el correo del actor; solo con `PERM_AUDITORIA_LEER`.

## 4.2 `PaginaResponse<T>(List<T> contenido, int pagina, int tamano, long total)` (líneas 236–237)

- **Genérico:** `T` es el tipo de los elementos. En Seguridad se instancia con `AuditoriaResponse`. **Lo reutilizan otros cinco módulos** (`grep PaginaResponse`): `agentes`, `incidentes`, `notificaciones`, `riesgos` y `senales`, en sus servicios y controladores. Es otro ejemplo de Seguridad como núcleo compartido (H-19); un cambio en este record afecta a seis módulos.
- **Semántica:**
  - `pagina` empieza en 0;
  - `tamano` es el pedido, no el número devuelto (la última página puede traer menos);
  - `total` es el número de filas que cumplen los filtros.
- **El borrado de tipos** de Java no afecta a la serialización: Jackson inspecciona los objetos reales de la lista.

---

# 5. Recuento de cobertura de `Dtos.java` tras este documento

| Medida | Valor |
|---|---|
| Records en `Dtos.java` | 28 |
| Explicados antes del lote 5 | 8 |
| Explicados en este documento | 20 |
| **Explicados en total** | **28/28** |
| Constructores y métodos explícitos del archivo (inventario) | 18: el constructor privado de `Dtos`, `isIdentificadorUnico`, 3 fábricas estáticas de `LoginResponse` (`completo` y las dos `requiereMfa`), `LoginResponse.conToken` y 12 `toString` |
| Explicados | 18/18 (los 7 `toString` de §1.1–§1.7 y §2.2 se explican aquí) |

**Los 7 `toString` añadidos:**
- `InscripcionTotpResponse` (§1.1);
- `ConfirmarTotpRequest` (§1.2);
- `CodigosRecuperacionResponse` (§1.3);
- `ConfirmarCorreoRequest` (§1.5);
- `OperacionMfaRequest` (§1.6);
- `RevocarFactorRequest` (§1.7);
- `CrearUsuarioRequest` (§2.2).

# 6. Defensa

- *«¿Por qué todos los DTO en un solo archivo?»* Son records pequeños del mismo módulo y se importan como `Dtos.X`. Es un compromiso de legibilidad que el proyecto aceptó; dividirlos no cambiaría el comportamiento.
- *«¿Cómo se evita que una contraseña acabe en un log?»* Con tres medidas: `toString` redefinido en todo DTO con secretos; `GlobalExceptionHandler` que nunca devuelve ni registra los valores rechazados; y la prueba `FugasDeSecretosTest`, que lo comprueba.
- *«¿Por qué `Boolean` en `EstadoRequest`?»* Para que la ausencia del campo sea un error y no una desactivación silenciosa.
