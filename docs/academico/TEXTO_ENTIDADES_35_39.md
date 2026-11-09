# Entidades 35 a 39 del modelo relacional de IncideSec

El modelo relacional de IncideSec está integrado en una sola base de datos. Este texto describe cinco tablas de autenticación y segundo factor (entidades 35 a 39) y las dos columnas que se añaden a la tabla `usuarios`. Las columnas, tipos, restricciones y claves se corresponden con la definición del SQL del modelo y con el catálogo de la base de pruebas `Incidesec_test`, según la comparación del informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_A_POLITICAS_PASSWORD.md` §2 (comparación semántica; no byte a byte). Los nombres de tablas, columnas y restricciones son los del esquema.

Requisitos a los que responde este conjunto: RF-01 (autenticación), RF-02 (usuarios, roles y permisos), RNF-01 (control de acceso y aislamiento por organización), RNF-02 (sesiones revocables), RNF-03 (protección de contraseñas; ID por confirmar, ver `docs/academico/MATRIZ_TRAZABILIDAD.md`) y RNF-04 (auditoría). Los identificadores de requisitos están por confirmar con el documento académico.

Convención: `UUID` es identificador universal; `TIMESTAMPTZ` es instante con zona horaria; `NOT NULL` y `NULL` indican obligatoriedad; `DEFAULT` indica el valor que toma la columna si no se informa. Toda tabla con datos de una organización lleva `organizacion_id`, y las relaciones con `usuarios` usan la pareja `(organizacion_id, usuario_id)`, de modo que PostgreSQL impide mezclar organizaciones.

---

## Ampliación de la tabla `usuarios`

La tabla `usuarios` ya existía con sus columnas de identidad, contraseña y eliminación lógica. Se le añaden dos columnas que registran el estado de la contraseña.

| Atributo | Tipo de dato | Descripción y uso |
|---|---|---|
| `password_cambiada_at` | `TIMESTAMPTZ`, `NULL` | Instante del último cambio de contraseña. Un valor `NULL` indica una cuenta sin fecha conocida de cambio: el modelo no inventa fechas históricas. Junto con `politicas_autenticacion.rotacion_activada_at` determina cuándo vence la contraseña según la política de la organización. Lo fija el cambio de contraseña y el alta de usuario. |
| `cambio_password_obligatorio` | `BOOLEAN`, `NOT NULL`, `DEFAULT FALSE` | Indica que la persona debe cambiar su contraseña antes de usar el resto del sistema. Mientras esté en `TRUE`, las sesiones solo pueden consultar su perfil, cerrar sesión y cambiar la contraseña. Lo pone en `FALSE` el cambio correcto de contraseña. |

**Relaciones:** las mismas de `usuarios` (pertenece a una organización; tiene roles; tiene sesiones). Estas columnas no añaden claves foráneas.

---

## 1. Entidad 35: `politicas_autenticacion`

**Descripción.** Guarda la política de contraseñas y de segundo factor de cada organización. Hay una fila por organización, identificada por `organizacion_id`. Si una organización no tiene fila, el sistema usa la política por defecto: longitud mínima de 12 caracteres, sin rotación, sin reglas de mayúsculas, minúsculas, números o símbolos, historial de 3 contraseñas sin bloqueo de reutilización y sin segundo factor. La fila se crea cuando un administrador guarda la política por primera vez. La política se guarda separada de la identidad visual de la organización (`configuracion_organizacion`), porque tienen reglas de acceso distintas.

La rotación se activa y se desactiva con `rotacion_habilitada`. Al activarla se fija `rotacion_activada_at`, y una restricción impide activar la rotación sin esa fecha. El intervalo se expresa como un valor y una unidad (días, meses o años), con un máximo de 3650 unidades.

**Relaciones principales.**
- Pertenece a una organización (relación uno a uno, porque la clave primaria es `organizacion_id`).
- Puede referenciar al usuario que la guardó por última vez (`actualizada_por`), con la pareja `(organizacion_id, usuario_id)`.
- Es la fuente de las reglas de la entidad 36 (cuántas contraseñas anteriores se comparan) y, junto con `usuarios.password_cambiada_at`, de los cálculos de vencimiento.

| Atributo | Tipo de dato | Descripción y uso |
|---|---|---|
| `organizacion_id` | `UUID`, `NOT NULL`, clave primaria | Organización a la que aplica la política. Una sola fila por organización. |
| `rotacion_habilitada` | `BOOLEAN`, `NOT NULL`, `DEFAULT FALSE` | Si las contraseñas deben cambiarse periódicamente. |
| `rotacion_intervalo_valor` | `SMALLINT`, `NOT NULL`, `DEFAULT 90`, `CHECK` entre 1 y 3650 | Cantidad de unidades entre cambios obligatorios. |
| `rotacion_intervalo_unidad` | `VARCHAR(6)`, `NOT NULL`, `DEFAULT 'DIAS'`, `CHECK` en `'DIAS'`, `'MESES'`, `'ANIOS'` | Unidad del intervalo. El cálculo usa el calendario de la zona horaria de la organización. |
| `rotacion_activada_at` | `TIMESTAMPTZ`, `NULL` | Instante en que se activó la rotación. Base del vencimiento cuando la cuenta no tiene `password_cambiada_at`. |
| `longitud_minima` | `SMALLINT`, `NOT NULL`, `DEFAULT 12`, `CHECK` entre 12 y 128 | Longitud mínima de la contraseña. El suelo de 12 es el mínimo de la aplicación. |
| `exigir_mayusculas` | `BOOLEAN`, `NOT NULL`, `DEFAULT FALSE` | Exige al menos una letra mayúscula. |
| `exigir_minusculas` | `BOOLEAN`, `NOT NULL`, `DEFAULT FALSE` | Exige al menos una letra minúscula. |
| `exigir_numeros` | `BOOLEAN`, `NOT NULL`, `DEFAULT FALSE` | Exige al menos un número. |
| `exigir_simbolos` | `BOOLEAN`, `NOT NULL`, `DEFAULT FALSE` | Exige al menos un símbolo. |
| `bloquear_reutilizacion` | `BOOLEAN`, `NOT NULL`, `DEFAULT FALSE` | Si está activo, la contraseña vigente y las guardadas en el historial no pueden volver a usarse. |
| `historial_cantidad` | `SMALLINT`, `NOT NULL`, `DEFAULT 3`, `CHECK` entre 1 y 10 | Número de contraseñas anteriores que se comparan cuando el bloqueo está activo. |
| `mfa_obligatorio` | `BOOLEAN`, `NOT NULL`, `DEFAULT FALSE` | Si el segundo factor es obligatorio para iniciar sesión. Una restricción exige que haya al menos un método permitido. |
| `totp_permitido` | `BOOLEAN`, `NOT NULL`, `DEFAULT FALSE` | Permite el segundo factor con aplicación de códigos temporales (TOTP). |
| `correo_otp_permitido` | `BOOLEAN`, `NOT NULL`, `DEFAULT FALSE` | Permite el segundo factor por código enviado al correo. |
| `created_at` | `TIMESTAMPTZ`, `NOT NULL`, `DEFAULT now()` | Instante de creación de la fila. |
| `updated_at` | `TIMESTAMPTZ`, `NOT NULL`, `DEFAULT now()` | Instante del último cambio. Lo actualiza un disparador en cada modificación. Es distinto de `password_cambiada_at`. |
| `actualizada_por` | `UUID`, `NULL` | Usuario que guardó la última versión de la política. |

**Restricciones adicionales.** `ck_politicas_auth_mfa_posible`: si el segundo factor es obligatorio, debe haber al menos un método permitido. `ck_politicas_auth_rotacion_activada`: si la rotación está habilitada, debe existir `rotacion_activada_at`.

**Referencias FK declaradas.**
- `fk_politicas_auth_organizacion`: `(organizacion_id)` referencia `organizaciones(id)`, `ON DELETE RESTRICT`.
- `fk_politicas_auth_editor`: `(organizacion_id, actualizada_por)` referencia `usuarios(organizacion_id, id)`, `ON DELETE RESTRICT`.

---

## 2. Entidad 36: `historial_contrasenas`

**Descripción.** Guarda el hash de cada contraseña que una persona reemplaza. Nunca guarda contraseñas en claro. La tabla es de solo inserción: dos disparadores impiden cualquier modificación o borrado de sus filas. Su función es comparar una contraseña nueva con las anteriores cuando la política tiene activado el bloqueo de reutilización. Cuántas se comparan lo fija `historial_cantidad` de la entidad 35. Sin el bloqueo, la tabla se sigue llenando, pero no se consulta para rechazar. No hay purga automática: las filas se conservan.

**Relaciones principales.**
- Pertenece a un usuario de una organización, con la pareja `(organizacion_id, usuario_id)`.
- Pertenece también a la organización, con una clave simple.
- Se consulta con el índice por organización, usuario y fecha de reemplazo, en orden descendente.

| Atributo | Tipo de dato | Descripción y uso |
|---|---|---|
| `id` | `UUID`, `NOT NULL`, clave primaria, `DEFAULT gen_random_uuid()` | Identificador de la entrada del historial. |
| `organizacion_id` | `UUID`, `NOT NULL` | Organización del usuario. Forma parte de las claves foráneas. |
| `usuario_id` | `UUID`, `NOT NULL` | Usuario al que pertenecía la contraseña reemplazada. |
| `password_hash` | `VARCHAR(255)`, `NOT NULL`, `CHECK` que el valor no esté vacío | Hash de la contraseña reemplazada. Nunca se devuelve por la API ni se escribe en registros. |
| `reemplazada_at` | `TIMESTAMPTZ`, `NOT NULL`, `DEFAULT now()` | Instante en que la contraseña dejó de estar vigente. Ordena el historial. |

**Restricciones adicionales.** Un disparador `BEFORE UPDATE OR DELETE` impide modificar o borrar filas (función `fn_impedir_modificacion_historial`). Un índice `ix_historial_password_usuario_fecha` sobre `(organizacion_id, usuario_id, reemplazada_at DESC)` acelera la consulta de las últimas entradas.

**Referencias FK declaradas.**
- `fk_historial_password_org`: `(organizacion_id)` referencia `organizaciones(id)`, `ON DELETE RESTRICT`.
- `fk_historial_password_usuario`: `(organizacion_id, usuario_id)` referencia `usuarios(organizacion_id, id)`, `ON DELETE RESTRICT`.

---

## 3. Entidad 37: `factores_mfa`

**Descripción.** Registra los factores de segundo paso que una persona tiene inscritos. Un factor es de tipo TOTP (aplicación de códigos temporales, con un secreto cifrado por la aplicación) o de tipo CORREO (código enviado al correo, sin secreto propio). Cada factor pasa por los estados `PENDIENTE` (inscripción sin confirmar), `ACTIVO` (confirmado y usable) y `REVOCADO`. Un índice único parcial impide que una persona tenga dos factores vigentes (pendientes o activos) del mismo tipo. El secreto TOTP se guarda cifrado con autenticación; la clave de cifrado no está en la base de datos y se identifica con `clave_cifrado_version`.

**Relaciones principales.**
- Pertenece a un usuario de una organización, con la pareja `(organizacion_id, usuario_id)`.
- Es referenciado por los desafíos de verificación (entidad 38) y por los códigos de recuperación (entidad 39), con la terna `(organizacion_id, usuario_id, id)`.

| Atributo | Tipo de dato | Descripción y uso |
|---|---|---|
| `id` | `UUID`, `NOT NULL`, clave primaria, `DEFAULT gen_random_uuid()` | Identificador del factor. |
| `organizacion_id` | `UUID`, `NOT NULL` | Organización del usuario. |
| `usuario_id` | `UUID`, `NOT NULL` | Usuario titular del factor. |
| `tipo` | `VARCHAR(12)`, `NOT NULL`, `CHECK` en `'TOTP'`, `'CORREO'` | Método del segundo factor. |
| `secreto_cifrado` | `BYTEA`, `NULL` | Secreto TOTP cifrado por la aplicación. Debe existir para TOTP y no debe existir para CORREO. |
| `clave_cifrado_version` | `VARCHAR(80)`, `NULL` | Identificador de la clave con la que se cifró el secreto. Debe existir para TOTP y no debe existir para CORREO. |
| `estado` | `VARCHAR(12)`, `NOT NULL`, `DEFAULT 'PENDIENTE'`, `CHECK` en `'PENDIENTE'`, `'ACTIVO'`, `'REVOCADO'` | Situación del factor. |
| `creado_at` | `TIMESTAMPTZ`, `NOT NULL`, `DEFAULT now()` | Instante de la inscripción. |
| `confirmado_at` | `TIMESTAMPTZ`, `NULL` | Instante en que la persona confirmó el factor. Obligatorio si el estado es `ACTIVO`. |
| `revocado_at` | `TIMESTAMPTZ`, `NULL` | Instante de la revocación. |
| `ultimo_uso_at` | `TIMESTAMPTZ`, `NULL` | Último uso correcto del factor. |
| `version` | `INTEGER`, `NOT NULL`, `DEFAULT 0`, `CHECK` mayor o igual que 0 | Contador de versión para control de cambios concurrentes. |

**Restricciones adicionales.** `uq_factores_mfa_tenant_user_id`: `UNIQUE (organizacion_id, usuario_id, id)`. `ck_factores_mfa_secreto`: un factor TOTP exige secreto y versión de clave; un factor CORREO no admite ninguno de los dos. `ck_factores_mfa_activo_confirmado`: un factor `ACTIVO` exige `confirmado_at`. Índice único parcial `ux_factores_mfa_usuario_tipo_vigente` sobre `(organizacion_id, usuario_id, tipo)` con `WHERE estado IN ('PENDIENTE', 'ACTIVO')`.

**Referencias FK declaradas.**
- `fk_factores_mfa_org`: `(organizacion_id)` referencia `organizaciones(id)`, `ON DELETE RESTRICT`.
- `fk_factores_mfa_usuario`: `(organizacion_id, usuario_id)` referencia `usuarios(organizacion_id, id)`, `ON DELETE RESTRICT`.

---

## 4. Entidad 38: `desafios_verificacion`

**Descripción.** Registra cada desafío de verificación que el sistema envía a una persona: un código de un solo uso con finalidad propia, caducidad, número de intentos y de reenvíos acotados. Las finalidades previstas son `MFA_LOGIN` (segundo factor al iniciar sesión), `MFA_ALTA` (confirmar un factor nuevo), `CAMBIO_PASSWORD`, `RECUPERACION` y `VERIFICAR_CORREO`. El código nunca se guarda en claro: se guarda su hash en `codigo_hash`. Un desafío termina cuando se consume (`consumido_at`) o se invalida (`invalidado_at`). Un índice parcial permite consultar de forma rápida los desafíos pendientes de un usuario.

**Relaciones principales.**
- Pertenece a un usuario de una organización, con la pareja `(organizacion_id, usuario_id)`.
- Puede referenciar un factor (entidad 37), con la terna `(organizacion_id, usuario_id, factor_id)`. La columna `factor_id` puede ser nula, porque algunas finalidades no dependen de un factor inscrito.

| Atributo | Tipo de dato | Descripción y uso |
|---|---|---|
| `id` | `UUID`, `NOT NULL`, clave primaria, `DEFAULT gen_random_uuid()` | Identificador del desafío. |
| `organizacion_id` | `UUID`, `NOT NULL` | Organización del usuario. |
| `usuario_id` | `UUID`, `NOT NULL` | Usuario al que se envía el desafío. |
| `factor_id` | `UUID`, `NULL` | Factor relacionado, cuando la finalidad lo requiere. |
| `finalidad` | `VARCHAR(24)`, `NOT NULL`, `CHECK` en `'MFA_LOGIN'`, `'MFA_ALTA'`, `'CAMBIO_PASSWORD'`, `'RECUPERACION'`, `'VERIFICAR_CORREO'` | Motivo por el que se emitió el desafío. |
| `codigo_hash` | `VARCHAR(255)`, `NOT NULL`, `CHECK` que el valor no esté vacío | Hash del código enviado. Nunca se guarda el código en claro. |
| `expira_at` | `TIMESTAMPTZ`, `NOT NULL` | Instante a partir del cual el desafío ya no se acepta. |
| `intentos` | `SMALLINT`, `NOT NULL`, `DEFAULT 0`, `CHECK` mayor o igual que 0 | Intentos fallidos realizados. |
| `max_intentos` | `SMALLINT`, `NOT NULL`, `DEFAULT 5`, `CHECK` entre 1 y 20 | Límite de intentos del desafío. |
| `reenvios` | `SMALLINT`, `NOT NULL`, `DEFAULT 0`, `CHECK` mayor o igual que 0 | Reenvíos realizados. |
| `max_reenvios` | `SMALLINT`, `NOT NULL`, `DEFAULT 3`, `CHECK` entre 0 y 10 | Límite de reenvíos. |
| `consumido_at` | `TIMESTAMPTZ`, `NULL` | Instante en que se usó el código correctamente. Un desafío consumido no vuelve a aceptarse. |
| `invalidado_at` | `TIMESTAMPTZ`, `NULL` | Instante en que se anuló (por ejemplo, al emitir uno nuevo). |
| `creado_at` | `TIMESTAMPTZ`, `NOT NULL`, `DEFAULT now()` | Instante de emisión. |

**Restricciones adicionales.** `ck_desafios_fechas`: la caducidad es posterior a la creación. `ck_desafios_intentos` y `ck_desafios_reenvios`: los contadores no superan sus máximos. `ck_desafios_consumido` y `ck_desafios_invalidado`: los instantes no son anteriores a la creación. Índice parcial `ix_desafios_usuario_pendientes` sobre `(organizacion_id, usuario_id, expira_at DESC)` con `WHERE consumido_at IS NULL AND invalidado_at IS NULL`.

**Referencias FK declaradas.**
- `fk_desafios_org`: `(organizacion_id)` referencia `organizaciones(id)`, `ON DELETE RESTRICT`.
- `fk_desafios_usuario`: `(organizacion_id, usuario_id)` referencia `usuarios(organizacion_id, id)`, `ON DELETE RESTRICT`.
- `fk_desafios_factor`: `(organizacion_id, usuario_id, factor_id)` referencia `factores_mfa(organizacion_id, usuario_id, id)`, `ON DELETE RESTRICT`.

---

## 5. Entidad 39: `codigos_recuperacion_mfa`

**Descripción.** Guarda los códigos de recuperación de un factor de segundo paso, para que una persona pueda entrar si pierde el acceso a su factor. Cada código se guarda como hash (un hash por código) y es de un solo uso: al usarlo se fija `usado_at`. Un código puede revocarse con `revocado_at`. Cada código pertenece a un factor concreto. La lógica que genera y consume estos códigos existe desde 2026-11-09 y está probada automáticamente (ver la nota de estado).

**Relaciones principales.**
- Pertenece a un factor (entidad 37), con la terna `(organizacion_id, usuario_id, factor_id)`.
- Pertenece también a un usuario, con la pareja `(organizacion_id, usuario_id)`.

| Atributo | Tipo de dato | Descripción y uso |
|---|---|---|
| `id` | `UUID`, `NOT NULL`, clave primaria, `DEFAULT gen_random_uuid()` | Identificador del código. |
| `organizacion_id` | `UUID`, `NOT NULL` | Organización del usuario. |
| `usuario_id` | `UUID`, `NOT NULL` | Usuario titular del código. |
| `factor_id` | `UUID`, `NOT NULL` | Factor al que pertenece el código. |
| `codigo_hash` | `VARCHAR(255)`, `NOT NULL`, `CHECK` que el valor no esté vacío | Hash del código. La tabla no guarda el código en claro. |
| `creado_at` | `TIMESTAMPTZ`, `NOT NULL`, `DEFAULT now()` | Instante de generación. |
| `usado_at` | `TIMESTAMPTZ`, `NULL` | Instante en que se usó el código. Un código usado no se acepta de nuevo. |
| `revocado_at` | `TIMESTAMPTZ`, `NULL` | Instante en que se revocó el código. |

**Restricciones adicionales.** `ck_recuperacion_mfa_usado`: el uso no es anterior a la creación. `ck_recuperacion_mfa_revocado`: la revocación no es anterior a la creación. Índice `ix_recuperacion_mfa_usuario` sobre `(organizacion_id, usuario_id, usado_at)`.

**Referencias FK declaradas.**
- `fk_recuperacion_mfa_org`: `(organizacion_id)` referencia `organizaciones(id)`, `ON DELETE RESTRICT`.
- `fk_recuperacion_mfa_usuario`: `(organizacion_id, usuario_id)` referencia `usuarios(organizacion_id, id)`, `ON DELETE RESTRICT`.
- `fk_recuperacion_mfa_factor`: `(organizacion_id, usuario_id, factor_id)` referencia `factores_mfa(organizacion_id, usuario_id, id)`, `ON DELETE RESTRICT`.

---

## Nota de estado (fuera del texto de las entidades)

Esta nota no forma parte de la descripción del modelo. Recoge la situación de implementación a 2026-11-09 (actualizada tras el bloque MFA y sesiones).

- **Aplicación en bases de datos.** Las cinco tablas y las dos columnas de `usuarios` están creadas en `Incidesec_test`, la base de pruebas y laboratorio. **No están en `incidesec_dev`**, que sigue con el esquema de 34 tablas. El SQL de referencia `docs/IncideSec_Esquema_Completo_34_Tablas.sql` no se ha modificado.
- **Implementación.** `politicas_autenticacion` (entidad 35), `historial_contrasenas` (entidad 36) y las dos columnas de `usuarios` tienen código funcional y pruebas automáticas. **`factores_mfa` (37), `desafios_verificacion` (38) y `codigos_recuperacion_mfa` (39) tienen ahora código funcional y pruebas automáticas** (2026-11-09: TOTP, correo OTP y códigos de recuperación). Su segundo factor está apagado por defecto. El código JDBC de `desafios_verificacion` ya se corrigió para la forma de la tabla 38 (`finalidad` y `max_reenvios`; sin `enviado_at`).
- **Validación.** Las pruebas son automáticas y se ejecutaron sobre `Incidesec_test`. No hay validación con navegador ni con usuarios. Detalle: `docs/pruebas/2026-11-09/INFORME_CIERRE_BLOQUE_MFA_SESIONES.md`.
- **Número de identificación.** Las entidades 35 a 39 se numeran según la posición que ocupan en el modelo integrado (34 tablas previas más las cinco nuevas, en el orden de este texto).
