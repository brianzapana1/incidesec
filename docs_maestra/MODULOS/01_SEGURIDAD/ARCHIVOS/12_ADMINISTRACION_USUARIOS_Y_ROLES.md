# Lote 5 (grupo B, parte 2): administración de usuarios y roles

**Alcance:** `RolAdminService`, `UsuarioAdminService` y `AdminController`.

Plantilla A–J. Código leído completo el 2026-11-20 (HEAD `2fd509b`). **No se ejecutó ninguna prueba**: se citan las existentes.

| Archivo (bajo `backend/src/main/java/com/incidesec/backend/seguridad/`) | Líneas | Elementos (contrastados con `javap -p`) |
|---|---|---|
| `servicio/RolAdminService.java` | 147 | Clase, 4 campos, constructor y 11 métodos |
| `servicio/UsuarioAdminService.java` | 271 | Clase, `ROL_ADMIN` y 9 campos, constructor y 15 métodos |
| `web/AdminController.java` | 147 | Clase, 3 campos, constructor y 13 métodos de *endpoint* |

Las entidades y los repositorios están en `11_RBAC_ENTIDADES_Y_REPOSITORIOS.md`; los métodos de `UsuarioRepository` (`permisosDe`, `rolesDe`, `contarAdminsActivos`, `bloquear`, `asignarRol` y `quitarRoles`), en `06_PERSISTENCIA_SESION_Y_USUARIO.md`. `PoliticaAutenticacionService.reautenticar` y `efectiva` están en `08_POLITICA_AUTENTICACION.md`.

---

# 0. Las reglas de privilegio (Javadoc de ambos servicios)

| # | Regla | Dónde se impone |
|---|---|---|
| R1 | Solo se ven y se tocan recursos de la propia organización; lo ajeno da 404 | Todas las consultas reciben `actor.organizacionId()` |
| R2 | El rol `ADMIN` no se crea, ni se renombra, ni cambia de permisos por la API | `RolAdminService.crear` y `exigirNoProtegido` |
| R3 | **Techo de privilegios en roles:** un operador solo concede permisos que él posee; para cambiar un rol existente, también los permisos **actuales** del rol deben estar dentro de los suyos | `RolAdminService.exigirTecho` |
| R4 | Solo un administrador asigna o quita `ADMIN`, o modifica a un administrador | `UsuarioAdminService.exigirPuedeAsignar` y `cambiarEstado` |
| R5 | Un no administrador no cambia sus propios roles ni concede permisos que no tiene, ni actúa sobre alguien con más permisos | `exigirPuedeAsignar` |
| R6 | La organización nunca se queda sin un administrador activo | `exigirOtroAdminActivo` y `OrganizacionRepository.bloquear` |
| R7 | Exigir un cambio de contraseña o restablecer el MFA de otro exige reautenticación, nunca se aplica a uno mismo ni a un administrador, y respeta el techo | `exigirCambioPassword` y `restablecerMfa` |

Todo intento de escalada denegado deja un evento `ESCALADA_DENEGADA` en una transacción propia (`AuditoriaService.registrar`), que sobrevive al *rollback* de la petición.

---

# 1. `RolAdminService.java`

## 1.0 Campos y constructor (líneas 35–45)

| Campo | Tipo | Uso |
|---|---|---|
| `roles` | `RolRepository` | Lectura y escritura de roles y `rol_permisos` |
| `permisos` | `PermisoRepository` | Catálogo global |
| `usuarios` | `UsuarioRepository` | `permisosDe` del actor (techo) |
| `auditoria` | `AuditoriaService` | `registrarCambio` y `registrar` |

El constructor (40–45) asigna los cuatro campos; Spring los inyecta.

## 1.1 `@Transactional(readOnly = true) public List<PermisoResponse> catalogo()` (líneas 47–51)

- **A.** Público, de solo lectura. Endpoint: `GET /api/admin/permisos` (`PERM_ROLES_LEER`).
- **B.** Lista el catálogo global para que el frontend ofrezca los permisos al editar un rol.
- **C.** Ninguna entrada: el catálogo no depende de la organización.
- **D.** `permisos.findAll()` → `PermisoResponse(codigo, descripcion)` → orden por `codigo` (`Comparator.comparing(PermisoResponse::codigo)`) → `toList()` (inmutable).
- **F.** Las 37 entradas (o las que tenga la base), ordenadas.
- **G.** La primera es `AGENTES_APROBAR` (orden alfabético).
- **H.** Ordenar en Java es trivial con 37 filas.
- **I.** `RolesAuditoriaIT.elCatalogoDePermisosEsDeSoloLecturaPorLaApi`.

## 1.2 `@Transactional(readOnly = true) public RolResponse obtener(UsuarioAutenticado actor, UUID rolId)` (líneas 53–57)

- **A.** `GET /api/admin/roles/{id}` (`PERM_ROLES_LEER`).
- **D.** `rolDe(actor, rolId)` (404 si es ajeno o no existe) → `respuesta(r, roles.permisosDeRol(org, id))`.
- **G.** Un rol de otra organización produce `404 "Rol no encontrado."`.
- **Frontend.** `adminApi.ts` **no** llama a este *endpoint* (usa `GET /roles`, que ya incluye los permisos).
- **I.** `RolesAuditoriaIT.adminCreaConsultaYEditaUnRolDeSuOrganizacion` y `nadiePuedeVerNiEditarRolesDeOtraOrganizacion`.

## 1.3 `@Transactional public RolResponse crear(UsuarioAutenticado actor, CrearRolRequest req)` (líneas 59–75)

- **A.** `POST /api/admin/roles` (`PERM_ROLES_GESTIONAR`), respuesta 201.
- **B.** Crea un rol de la organización con un conjunto inicial de permisos.
- **C.** `req.codigo()`: `[A-Za-z][A-Za-z0-9_]{1,59}` (2–60 caracteres); `req.nombre()`: hasta 100 caracteres, sin NUL; `req.permisos()`: hasta 50 códigos no vacíos, o `null` (validación de `CrearRolRequest`, `17_DTOS_ADMIN_MFA_AUDITORIA.md` §3.2).
- **D.**
  1. `org` sale del actor.
  2. `codigo = trim().toUpperCase(Locale.ROOT)`: los códigos se guardan en mayúsculas. `Locale.ROOT` evita las reglas de mayúsculas de un idioma (por ejemplo la «i» turca).
  3. Si `codigo` es `ADMIN`, 409 `ROL_PROTEGIDO` («El código ADMIN está reservado.»). Como se compara después de pasar a mayúsculas, `admin` y `Admin` también se rechazan.
  4. `roles.buscarPorCodigo(org, codigo en minúsculas)`: si ya existe, 409 `ROL_DUPLICADO`.
  5. `permisosExistentes(req.permisos())`: 404 si alguno no existe.
  6. `exigirTecho(actor, codigos pedidos, Set.of())`: un rol nuevo no tiene permisos actuales.
  7. `roles.saveAndFlush(new Rol(org, codigo, nombre.trim()))`: el `flush` obtiene el `id` y hace saltar ya el índice único si hubo una carrera.
  8. `asignarPermiso` por cada permiso.
  9. `auditoria.registrarCambio(..., "ROL_CREADO", "rol", id, codigo, pedidos, Set.of())`.
  10. Respuesta con los códigos ordenados.
- **E.** `RolRepository` (`buscarPorCodigo`, `saveAndFlush`, `asignarPermiso`), `PermisoRepository.findByCodigoIn`, `UsuarioRepository.permisosDe` y `AuditoriaService`.
- **F.** Inserta en `roles`, `rol_permisos` y `eventos_auditoria`, todo en una transacción. Ante cualquier excepción se revierte todo, excepto el evento `ESCALADA_DENEGADA`.
- **G.**

| Caso | Resultado |
|---|---|
| `{"codigo":"operador","nombre":"Operador","permisos":["INCIDENTES_LEER"]}`, actor con ese permiso | 201, `codigo = OPERADOR` |
| `codigo = "Admin"` | 409 `ROL_PROTEGIDO` |
| El código ya existe | 409 `ROL_DUPLICADO` |
| Un permiso inexistente | 404 `NO_ENCONTRADO` («Permiso no encontrado.») |
| Un permiso que el actor no tiene | 403 `ELEVACION_NO_PERMITIDA` y evento `ESCALADA_DENEGADA` |
| Dos creaciones simultáneas con el mismo código | Una gana; la otra recibe 409 `CONFLICTO` (índice `ux_roles_codigo_vigente`) |

- **H.** La comprobación previa da un código claro; el índice único es la garantía definitiva.
- **I.**
  - `RolAdminServiceTest`: `creaUnRolConPermisosDentroDelTecho`, `noPuedeCrearUnRolConPermisosQueNoPosee`, `elCodigoAdminEstaReservadoSinImportarMayusculas`, `rechazaCodigoDuplicadoYPermisoDesconocido`;
  - `RolesAuditoriaIT`: `adminCreaConsultaYEditaUnRolDeSuOrganizacion`, `validaCodigoFormatoDuplicadoReservadoYPermisoDesconocido`, `unOperadorNoPuedeDarAUnRolPermisosQueNoPosee`.

## 1.4 `@Transactional public RolResponse renombrar(UsuarioAutenticado actor, UUID rolId, String nombre)` (líneas 77–85)

- **A.** `PUT /api/admin/roles/{id}` con `ActualizarRolRequest` (`PERM_ROLES_GESTIONAR`).
- **D.**
  1. `rolDe` (404 si es ajeno).
  2. `exigirNoProtegido` (409 si es `ADMIN`).
  3. `r.setNombre(nombre.trim())` y `saveAndFlush`. Como `Rol` no tiene `@Version`, dos renombrados simultáneos se resuelven con «el último gana».
  4. `registrarCambio(..., "ROL_RENOMBRADO", ..., r.getCodigo(), Set.of(), Set.of())`. **El nombre nuevo no queda en la auditoría**: solo el código del rol (O-5.7).
  5. Respuesta con los permisos actuales.
- **F.** `UPDATE roles SET nombre = ...` y un evento.
- **G.** Renombrar `OPERADOR` a «Operador de turno» produce 200. Renombrar `ADMIN` produce 409 `ROL_PROTEGIDO`.
- **H.** Renombrar no cambia privilegios, por eso no aplica el techo.
- **I.** `RolAdminServiceTest.elRolAdminNoSePuedeRenombrarNiCambiarSusPermisos` y `RolesAuditoriaIT.elRolAdminEsInmutableParaLaApi`.

## 1.5 `@Transactional public RolResponse reemplazarPermisos(UsuarioAutenticado actor, UUID rolId, List<String> codigos)` (líneas 87–104)

- **A.** `PUT /api/admin/roles/{id}/permisos` con `PermisosRolRequest` (`PERM_ROLES_GESTIONAR`).
- **B.** Sustituye el conjunto completo de permisos de un rol.
- **C.** `codigos`: lista no nula (validación del DTO), de hasta 50 elementos no vacíos. Una lista vacía deja al rol **sin** permisos.
- **D.**
  1. `rolDe` y `exigirNoProtegido`.
  2. `nuevos = permisosExistentes(codigos)`.
  3. `antes = permisosDeRol(org, id)` como conjunto.
  4. `exigirTecho(actor, nuevos, antes)`: el actor debe poseer **la unión** de los nuevos y los actuales. Así no puede **retirar** un permiso que él no tiene (lo que sería otra forma de alterar privilegios ajenos).
  5. `quitarPermisos` y `asignarPermiso` por cada nuevo.
  6. `agregados = despues − antes` y `retirados = antes − despues` (operaciones de conjunto con `removeAll`).
  7. `registrarCambio(..., "ROL_PERMISOS_ACTUALIZADOS", ..., codigo, agregados, retirados)`.
- **F.** Borrado e inserciones en `rol_permisos` en una transacción. Los usuarios con ese rol cambian de permisos **en su siguiente petición**: `SesionAutenticador` recalcula las autoridades cada vez.
- **G.** Rol con `{A, B}`, petición `{B, C}`, actor con `{A, B, C}`: 200 y auditoría `agregados = [C]`, `retirados = [A]`. Si el actor tuviera solo `{B, C}`: 403, porque no posee `A`.
- **Concurrencia.** No se bloquea la fila del rol. Dos reemplazos simultáneos ejecutan `DELETE` e `INSERT ... ON CONFLICT DO NOTHING`:
  - con `READ COMMITTED`, el segundo `DELETE` espera a que confirme el primero y luego borra lo que este dejó;
  - el resultado final suele ser el conjunto del último en confirmar, pero la auditoría del segundo usa un «antes» leído sin bloqueo.

  Riesgo bajo (dos administradores editando el mismo rol a la vez). Se registra como O-5.8, sin reproducir.
- **I.** `RolAdminServiceTest.reemplazarPermisosExigeQueLosActualesTambienEstenDentroDelTecho` y `reemplazarPermisosDentroDelTechoSustituyeElConjunto`; `RolesAuditoriaIT.cambiarLosPermisosDeUnRolSurteEfectoInmediatoEnSusUsuarios`.

## 1.6 `private Rol rolDe(UsuarioAutenticado actor, UUID rolId)` (líneas 106–109)

- **D.** `roles.findByIdAndOrganizacionIdAndDeletedAtIsNull(rolId, actor.organizacionId()).orElseThrow(() -> ApiException.noEncontrado("Rol"))`.
- **H.** Filtrar por la organización **en la consulta**, y no comparar después, impide incluso medir la existencia de un rol ajeno.

## 1.7 `private static void exigirNoProtegido(Rol r)` (líneas 111–115)

- **D.** `ROL_ADMIN.equalsIgnoreCase(r.getCodigo())` lanza 409 `ROL_PROTEGIDO` («El rol ADMIN no puede modificarse por la API.»).
- **H.** Sin esta regla, un administrador podría quitarle permisos a `ADMIN` y dejar a la organización sin capacidad de administrar.

## 1.8 `private List<Permiso> permisosExistentes(List<String> codigos)` (líneas 118–126)

- **D.**
  1. `null` o vacía devuelve `List.of()`.
  2. `pedidos`: los códigos sin espacios (`trim`) y **sin repetir** (`Collectors.toSet()`).
  3. `findByCodigoIn(pedidos)`.
  4. Si `encontrados.size() != pedidos.size()`, 404 `Permiso`.
- **G.** `["ROLES_LEER","ROLES_LEER"]` cuenta como 1 pedido y 1 encontrado: válido. `["roles_leer"]`: 404, porque la búsqueda distingue mayúsculas.
- **H.** El conjunto evita que un duplicado provoque un 404 falso.

## 1.9 `private void exigirTecho(UsuarioAutenticado actor, Set<String> nuevos, Set<String> actuales)` (líneas 128–138)

- **D.**
  1. `requeridos = nuevos ∪ actuales`.
  2. `propios = permisosDe(org, actor)`, leído **de la base** en ese momento (no de la sesión).
  3. Si `propios` no contiene a todos los `requeridos`:
     - `auditoria.registrar(..., "ESCALADA_DENEGADA", "rol", null, "ELEVACION_NO_PERMITIDA")` (transacción propia);
     - 403 `ELEVACION_NO_PERMITIDA` («No puede conceder ni retirar permisos que usted no posee.»).
- **H.** Un administrador tiene todos los permisos (el *bootstrap* se los asigna), así que la regla no lo limita; sí limita a un gestor parcial con `ROLES_GESTIONAR`.
- **Matiz.** A diferencia de `UsuarioAdminService`, aquí **no** hay una exención explícita para `ADMIN`: el administrador pasa porque posee todos los permisos. Si a un permiso nuevo del catálogo aún no se le hubiera asignado al rol `ADMIN` (sin un *bootstrap* posterior), ni el administrador podría concederlo.
- **I.** `RolAdminServiceTest.noPuedeCrearUnRolConPermisosQueNoPosee`.

## 1.10 `private static Set<String> codigosDe(List<Permiso> ps)` (líneas 140–142)

Proyecta los códigos a un `Set` (sin orden). Se usa para el techo, la auditoría y la respuesta (que se ordena aparte).

## 1.11 `private static RolResponse respuesta(Rol r, List<String> permisosDelRol)` (líneas 144–146)

`new RolResponse(id, codigo, nombre, permisos)`. Separa la entidad del DTO: la entidad nunca sale por la API.

---

# 2. `UsuarioAdminService.java`

## 2.0 Constante, campos y constructor

- `static final String ROL_ADMIN = "ADMIN"` (línea 44): visibilidad de paquete; la reutiliza `RolAdminService`.
- Campos (46–54): `usuarios`, `roles`, `sesiones` (`SesionRepository`), `organizaciones`, `encoder` (BCrypt), `auditoria`, `politicas` (`PoliticaAutenticacionService`), `factoresMfa` (`FactorMfaRepositorio`) y `desafiosMfa` (`DesafioRepositorio`).
- Constructor (56–68): asigna los nueve. Las dos dependencias MFA atan este servicio al paquete `mfa` (solo para `restablecerMfa`).

## 2.1 `@Transactional(readOnly = true) public List<UsuarioResponse> listar(UsuarioAutenticado actor)` (líneas 70–76)

- **A.** `GET /api/admin/usuarios` (`PERM_USUARIOS_LEER`).
- **D.**
  1. `usuarios.rolesDeOrganizacion(org)`: filas `[usuario_id, codigo_rol]` de toda la organización, agrupadas en `Map<UUID, List<String>>` (`groupingBy` y `mapping`).
  2. `findByOrganizacionIdAndDeletedAtIsNullOrderByCorreo(org)`: usuarios no borrados, ordenados por correo.
  3. Cada usuario pasa a `UsuarioResponse` con sus roles (`List.of()` si no tiene).
- **F.** Dos consultas en total, sin N+1. Incluye a los usuarios **inactivos** (no borrados).
- **I.** `AdminIT.listadoDeUsuariosSoloMuestraLaPropiaOrganizacion`.

## 2.2 `@Transactional public UsuarioResponse crear(UsuarioAutenticado actor, CrearUsuarioRequest req)` (líneas 78–103)

- **A.** `POST /api/admin/usuarios` (`PERM_USUARIOS_CREAR`), respuesta 201.
- **C.** `correo` (`@Email`, hasta 320), `nombre` (hasta 160), `password` (hasta 128) y `rolIds` (hasta 8 UUID no nulos, o `null`).
- **D.**
  1. `correo = trim().toLowerCase(Locale.ROOT)`.
  2. `PoliticaPassword.validar(password, correo)`: mínimos fijos. Si lanza `IllegalArgumentException`, 400 `PASSWORD_NO_VALIDA` con **el mensaje de la regla**, que no contiene la contraseña (`09_CAMBIO_PASSWORD_E_HISTORIAL.md` §2).
  3. `PoliticaPassword.motivos(password, correo, politicas.efectiva(org))`: la política de la organización (longitud y clases de caracteres). Si hay motivos, 400 `PASSWORD_NO_VALIDA` con un mensaje genérico **sin** la lista de motivos (a diferencia del cambio de contraseña, que sí la devuelve).
  4. `buscarPorCorreo(org, correo)`: si existe, 409 `CORREO_DUPLICADO`.
  5. `rolesDeLaOrganizacion(org, rolIds)`: 404 si alguno es ajeno o no existe.
  6. `exigirPuedeAsignar(actor, null, rolesPedidos)`: `null` = usuario nuevo.
  7. `new Usuario(org, correo, nombre.trim(), encoder.encode(password))`, con `passwordCambiadaAt = now` y `cambioPasswordObligatorio = true` (comentario M8: la clave la eligió el operador y la persona debe cambiarla en su primer acceso).
  8. `saveAndFlush` y `asignarRol` por cada rol.
  9. `registrarCambio(..., "USUARIO_CREADO", "usuario", id, "alta", códigos de rol, List.of())`.
- **F.** Inserta en `usuarios`, `usuario_roles` y `eventos_auditoria`. La contraseña nunca se guarda ni se audita en claro.
- **Orden de las comprobaciones.** La contraseña se valida **antes** que el duplicado: un correo existente con una contraseña débil devuelve 400, no 409. No filtra información relevante (el operador ya administra esa organización).
- **G.**

| Caso | Resultado |
|---|---|
| Datos válidos, actor administrador | 201; el nuevo usuario debe cambiar la contraseña al entrar |
| `password = "123"` | 400 `PASSWORD_NO_VALIDA` |
| Correo existente (sin distinguir mayúsculas) | 409 `CORREO_DUPLICADO` |
| `rolIds` con un rol de otra organización | 404 «Rol no encontrado.» |
| Un gestor no administrador pide el rol `ADMIN` | 403 `ELEVACION_NO_PERMITIDA` |

- **I.**
  - `AdminIT`: `crearUsuarioFuncionaYElNuevoPuedeIniciarSesion`, `crearUsuarioValidaEntradas`, `elMismoCorreoPuedeExistirEnOtraOrganizacion`, `usuarioNuevoQuedaPendienteDeCambioYSoloUsaLaApiTrasCambiarla`;
  - `UsuarioAdminServiceTest.crearConClaveDebilODuplicadoFallaSinGuardar` y `PoliticaPrivilegiosIT.gestorNoPuedeCrearUnUsuarioConRolAdmin`.

## 2.3 `@Transactional public UsuarioResponse cambiarEstado(UsuarioAutenticado actor, UUID usuarioId, boolean activo)` (líneas 105–126)

- **A.** `PATCH /api/admin/usuarios/{id}/estado` con `EstadoRequest` (`PERM_USUARIOS_EDITAR`).
- **D.**
  1. `organizaciones.bloquear(org)`: serializa con cualquier otra operación sobre administradores de la organización.
  2. Busca al usuario (404 si es ajeno o está borrado).
  3. Desactivarse a uno mismo: 409 `AUTODESACTIVACION`.
  4. Si el objetivo es administrador:
     - el actor no administrador recibe 403 (`prohibido`);
     - al desactivar a un administrador activo se exige que quede otro (`exigirOtroAdminActivo`, 409 `ULTIMO_ADMIN`).
  5. `exigirPuedeAsignar(actor, u.getId(), List.of())`: el mismo techo que al asignar roles; un gestor no activa ni desactiva a quien tiene más permisos que él.
  6. `u.setActivo(activo)` y `saveAndFlush`. Con `@Version`, una edición concurrente produce 409 `CONFLICTO`.
  7. Al desactivar: `sesiones.revocarTodasDe(u.getId(), org, now)`. Al activar: `0`.
  8. `registrarAtomico(..., "USUARIO_ACTIVADO" o "USUARIO_DESACTIVADO", ..., "SESIONES_REVOCADAS:" + revocadas)`.
  9. Respuesta con los roles actuales.
- **F.** `UPDATE usuarios`, `UPDATE sesiones` (revocación) y un evento, todo atómico. Las sesiones revocadas fallan en la siguiente petición del afectado: `SesionCookieFilter` y `SesionAutenticador` comprueban la sesión en la base.
- **G.** Desactivar a un analista con 2 sesiones abiertas: 200 y auditoría `SESIONES_REVOCADAS:2`; su navegador recibe 401 en la siguiente llamada.
- **H.** Revocar las sesiones al desactivar evita que una cuenta desactivada siga operando hasta que caduque su sesión.
- **I.**
  - `AdminIT.desactivarUsuarioRevocaSusSesionesYBloqueaNuevosLogins` y `nadiePuedeDesactivarSuPropiaCuenta`;
  - `UsuarioAdminServiceTest`: `desactivarRevocaTodasLasSesionesDelUsuarioDeEsaOrganizacion`, `activarNoRevocaSesiones`, `nadieSeDesactivaASiMismo`, `noSePuedeDesactivarNiQuitarElRolAlUltimoAdministradorActivo`, `conOtroAdminActivoSiSePuedeDesactivarAUnAdministrador`, `unNoAdminSiPuedeCambiarElEstadoDeQuienTienePermisosDentroDeLosSuyos`;
  - `PoliticaPrivilegiosIT.dosAdminsQueSeDesactivanALaVezNuncaDejanLaOrganizacionSinAdmin`.

## 2.4 `@Transactional public void exigirCambioPassword(UsuarioAutenticado actor, UUID usuarioId, String passwordActual)` (líneas 133–150)

- **A.** `POST /api/admin/usuarios/{id}/exigir-cambio-password` con `ReautenticacionRequest`; exige `PERM_USUARIOS_EDITAR` **y** `PERM_SEGURIDAD_CONFIGURAR`; responde 204.
- **B.** Obliga a otra cuenta a cambiar su contraseña en su próximo acceso. **No** fija ni revela ninguna contraseña.
- **D.**
  1. `politicas.reautenticar(actor, passwordActual, "EXIGIR_CAMBIO_PASSWORD")`: comprueba la contraseña del **operador**, con su propio límite de intentos. Va **antes** de los bloqueos, para no mantenerlos durante el BCrypt.
  2. `organizaciones.bloquear(org)` y `usuarios.bloquear(usuarioId, org)` (404 si no existe).
  3. Sobre uno mismo: 409 `AUTO_OPERACION`.
  4. Si el objetivo es administrador: 403 (`prohibido`), **también para un actor administrador**. Javadoc: la recuperación de un administrador es un procedimiento de mayor garantía.
  5. `exigirPuedeAsignar` (techo de permisos).
  6. `cambioPasswordObligatorio = true` y `saveAndFlush`.
  7. `revocarTodasDe` (cierra sus sesiones).
  8. `registrarAtomico(..., "CAMBIO_PASSWORD_EXIGIDO", ..., "SESIONES_REVOCADAS:n")`.
- **F.** El afectado pierde sus sesiones. En su siguiente login, el estado de la cuenta exige el cambio (`ExigirCambioPasswordIT`).
- **Transacción.** `reautenticar` se ejecuta **dentro** de la transacción `@Transactional` de este método. Su auditoría de fallo usa `registrar` (transacción propia), así que sobrevive al *rollback*. La transacción retiene una conexión durante el BCrypt (coste menor).
- **I.** `ExigirCambioPasswordIT` (5 pruebas): `operadorAutorizadoExigeElCambioRevocaSesionesYElObjetivoDebeCambiarAntesDeUsarLaApi`, `exigeAmbosPermisosYToken`, `reautenticacionIncorrectaOAusenteNoCambiaNada`, `otraOrganizacionDa404` y `noPuedeAplicarseASiMismoNiAAdministradoresNiSuperarElTecho`.

## 2.5 `@Transactional public void restablecerMfa(UsuarioAutenticado actor, UUID usuarioId, String passwordActual)` (líneas 158–178)

- **A.** `POST /api/admin/usuarios/{id}/restablecer-mfa`; los mismos permisos que 2.4; responde 204.
- **B.** Recuperación cuando alguien pierde el dispositivo y los códigos de recuperación.
- **D.**
  1. `reautenticar(..., "RESTABLECER_MFA")`.
  2. Los dos bloqueos de 2.4.
  3. Uno mismo: 409; un administrador: 403; techo.
  4. Con la misma marca `ahora`:
     - `factoresMfa.revocarTodos` (devuelve cuántos);
     - `factoresMfa.revocarCodigos`;
     - `desafiosMfa.invalidarTodos`;
     - `sesiones.revocarTodasDe`.
  5. `registrarAtomico(..., "MFA_RESTABLECIDO_POR_ADMIN", ..., "FACTORES_REVOCADOS:x,SESIONES_REVOCADAS:y")`.
- **F.** Si la política exige MFA, el afectado deberá inscribir un factor nuevo al volver a entrar (`MfaService.inscripcionRequerida`, `15_MFA_SERVICIO_Y_CONTROLADOR.md` §1.5). Las cuatro operaciones van en la misma transacción que el JDBC de los repositorios MFA: `JdbcTemplate` usa la conexión de la transacción de Spring.
- **I.** `MfaFuncionalIT.restablecimientoPorAdministradorRevocaFactoresCodigosYSesionesConSusProtecciones`.

## 2.6 `@Transactional public UsuarioResponse asignarRoles(UsuarioAutenticado actor, UUID usuarioId, List<UUID> rolIds)` (líneas 180–201)

- **A.** `PUT /api/admin/usuarios/{id}/roles` con `AsignarRolesRequest` (`PERM_ROLES_ASIGNAR`).
- **B.** Sustituye el conjunto de roles del usuario.
- **D.**
  1. `bloquear(org)` y la búsqueda del usuario (404).
  2. `nuevos = rolesDeLaOrganizacion(org, rolIds)`. Una lista vacía deja al usuario sin roles.
  3. `exigirPuedeAsignar(actor, u.getId(), nuevos)`.
  4. `eraAdmin`, `seraAdmin`: si se le quita `ADMIN` a un administrador activo, debe quedar otro (`ULTIMO_ADMIN`).
  5. `rolesAntes`, `quitarRoles` y `asignarRol` por cada rol.
  6. Diferencias `agregados` y `retirados` y `registrarCambio(..., "ROLES_ASIGNADOS", ..., "asignacion", agregados, retirados)`.
- **F.** Los permisos del afectado cambian en su siguiente petición, **sin** cerrar sus sesiones.
- **G.** Quitarse uno mismo `ADMIN` siendo el único administrador: 409 `ULTIMO_ADMIN`. Un administrador, asignándose roles a sí mismo con otro administrador presente: permitido (la exención de `exigirPuedeAsignar` va antes de la regla de «propios roles»).
- **I.**
  - `AdminIT.cambiarRolesSurteEfectoInmediatoEnLosPermisos`;
  - `PoliticaPrivilegiosIT`: `gestorNoPuedeModificarSusPropiosRoles`, `soloUnAdministradorActivoPuedeAsignarElRolAdmin`, `elUnicoAdministradorNoPuedeQuitarseElRolAdmin`, `degradarAUnAdminPierdeLosPermisosDeInmediatoSinNuevoLogin`;
  - `UsuarioAdminServiceTest.asignarRolesReemplazaLosAnteriores`.

## 2.7 `@Transactional(readOnly = true) public List<RolResponse> listarRoles(UsuarioAutenticado actor)` (líneas 203–209)

- **A.** `GET /api/admin/roles` (`PERM_ROLES_LEER`). Vive en este servicio, no en `RolAdminService` (decisión histórica sin efecto funcional).
- **D.** `permisosPorRol(org)` (una consulta) y `findByOrganizacionIdAndDeletedAtIsNullOrderByCodigo(org)`; cada rol pasa a `RolResponse` con sus permisos.
- **I.** `AdminIT.listarRolesIncluyeSusPermisos`.

## 2.8 `private void exigirPuedeAsignar(UsuarioAutenticado actor, UUID objetivoId, List<Rol> nuevos)` (líneas 215–229)

- **B.** Núcleo anti-escalada para usuarios.
- **C.** `objetivoId`: `null` al crear un usuario; `nuevos`: roles a asignar (vacío al cambiar el estado o al exigir operaciones).
- **D.**
  1. Si el actor es administrador, `return`: queda exento. Sigue limitado a roles de su organización, porque `rolesDeLaOrganizacion` ya filtró.
  2. Sobre uno mismo: 403 «No puede modificar sus propios roles.»
  3. Si algún rol nuevo es `ADMIN`, o el objetivo ya es administrador: 403.
  4. `requeridos` = permisos de todos los roles nuevos (`permisosPorRol`) ∪ permisos actuales del objetivo (`permisosDe(objetivo)`).
  5. Si los permisos del actor no contienen todos los `requeridos`: 403.
- **G.** Un gestor con `{USUARIOS_EDITAR, INCIDENTES_LEER}` intenta desactivar a un analista con `{INCIDENTES_LEER, RIESGOS_EVALUAR}`: 403, porque el gestor no posee `RIESGOS_EVALUAR`.
- **H.** Incluir los permisos **actuales** del objetivo impide que un gestor «neutralice» (desactive o reasigne) a quien tiene más poder que él.
- **I.**
  - `UsuarioAdminServiceTest`: `noAdminNoPuedeConcederPermisosQueNoPosee`, `noAdminSiPuedeConcederUnSubconjuntoDeSusPermisos`, `unNoAdminNoPuedeDesactivarNiReactivarAQuienTieneMasPermisosQueEl`;
  - `PoliticaPrivilegiosIT.gestorNoPuedeReactivarNiDesactivarACuentasConMasPermisosQueEl`.

## 2.9 `private boolean esAdmin(UUID org, UUID usuarioId)` (líneas 231–233)

- **D.** `usuarios.rolesDe(org, usuarioId).stream().anyMatch(ROL_ADMIN::equalsIgnoreCase)`.
- **Matiz.** «Administrador» = tiene asignado el rol con código `ADMIN`, sin mirar si está activo. «Administrador **activo**» es otra cosa (`contarAdminsActivos`). El Javadoc de la clase dice «rol ADMIN vigente y usuario activo», pero el actor de una petición siempre está activo, porque `SesionAutenticador` rechaza a los inactivos.

## 2.10 `private static boolean esRolAdmin(Rol r)` (líneas 235–237)

`ROL_ADMIN.equalsIgnoreCase(r.getCodigo())`. Se usa como referencia a método en `anyMatch`.

## 2.11 `private void exigirOtroAdminActivo(UUID org, UUID excluir)` (líneas 239–244)

- **D.** Si `contarAdminsActivos(org, excluir) == 0`, 409 `ULTIMO_ADMIN` («La organización debe conservar al menos un administrador activo.»).
- **Precondición.** Que la organización esté bloqueada (todos los llamadores llaman antes a `bloquear`); si no, la cuenta podría quedar obsoleta.

## 2.12 `private ApiException prohibido(UsuarioAutenticado actor, String mensaje)` (líneas 246–250)

- **D.** `auditoria.registrar(..., "ESCALADA_DENEGADA", "usuario", null, "ELEVACION_NO_PERMITIDA")` y devuelve (no lanza) `ApiException(FORBIDDEN, "ELEVACION_NO_PERMITIDA", mensaje)`. El llamador hace `throw prohibido(...)`.
- **Bloqueos.** Se llama **con la organización ya bloqueada**. Ver la observación O-5.4 (`10_ERRORES_Y_AUDITORIA.md` §9).

## 2.13 `private Map<UUID, List<String>> permisosPorRol(UUID org)` (líneas 252–255)

Agrupa las filas de `RolRepository.permisosDeOrganizacion` por `rol_id`. Una consulta por llamada; `exigirPuedeAsignar` la ejecuta aunque `nuevos` esté vacío (consulta evitable, coste menor).

## 2.14 `private List<Rol> rolesDeLaOrganizacion(UUID organizacionId, List<UUID> ids)` (líneas 258–266)

- **D.** `null` o vacía devuelve una `ArrayList` vacía (mutable). Si no, quita los duplicados con `HashSet`, busca y, si el tamaño no coincide, 404 `Rol`.
- **H.** Un solo 404 para «no existe», «es de otra organización» y «está borrado»: no revela qué roles tienen otras empresas.

## 2.15 `private static UsuarioResponse respuesta(Usuario u, List<String> codigosRol)` (líneas 268–270)

`new UsuarioResponse(id, correo, nombre, activo, roles)`. Nunca incluye el hash, la versión ni las fechas.

---

# 3. `AdminController.java`

## 3.0 La clase

`@RestController @RequestMapping("/api/admin")`. Tres dependencias: `servicio` (`UsuarioAdminService`), `rolesServicio` (`RolAdminService`) y `auditoria` (`AuditoriaConsultaService`). Constructor (47–51) que las asigna. **Sin lógica**: valida la entrada (`@Valid`), autoriza (`@PreAuthorize`) y delega.

El principal se inyecta con `@AuthenticationPrincipal UsuarioAutenticado actor`: el resolvedor de argumentos de Spring Security toma `Authentication.getPrincipal()` del `SecurityContext` que fijó `SesionCookieFilter`, y `SesionAuthentication.getPrincipal()` devuelve el `UsuarioAutenticado` (`02_TOKEN_AUTENTICADOR_Y_SESION.md`). El mecanismo exacto de resolución sigue POR_VERIFICAR (índice 06 §1); las IT de administración lo ejercitan en cada petición.

**Antes de cualquier método**, la cadena de filtros ya exigió una sesión válida y, en las peticiones no seguras, el CSRF (`SecurityConfig`). Un 403 por falta de permiso lo produce `@PreAuthorize`, y lo convierte `GlobalExceptionHandler.denegado`.

## 3.1 Tabla de *endpoints*

| # | Método Java | Líneas | HTTP | Ruta | Autoridad exigida | Cuerpo y validación | Servicio | Respuesta |
|---|---|---|---|---|---|---|---|---|
| 1 | `listar` | 53–57 | GET | `/usuarios` | `PERM_USUARIOS_LEER` | — | `UsuarioAdminService.listar` | 200 `List<UsuarioResponse>` |
| 2 | `crear` | 59–64 | POST | `/usuarios` | `PERM_USUARIOS_CREAR` | `@Valid CrearUsuarioRequest` | `crear` | **201** `UsuarioResponse` |
| 3 | `estado` | 66–71 | PATCH | `/usuarios/{id}/estado` | `PERM_USUARIOS_EDITAR` | `@Valid EstadoRequest` | `cambiarEstado(actor, id, req.activo())` | 200 |
| 4 | `exigirCambioPassword` | 74–80 | POST | `/usuarios/{id}/exigir-cambio-password` | `PERM_USUARIOS_EDITAR` **y** `PERM_SEGURIDAD_CONFIGURAR` | `@Valid ReautenticacionRequest` | `exigirCambioPassword` | **204** |
| 5 | `restablecerMfa` | 83–89 | POST | `/usuarios/{id}/restablecer-mfa` | Igual que 4 | `@Valid ReautenticacionRequest` | `restablecerMfa` | **204** |
| 6 | `roles(actor, id, req)` | 91–96 | PUT | `/usuarios/{id}/roles` | `PERM_ROLES_ASIGNAR` | `@Valid AsignarRolesRequest` | `asignarRoles` | 200 |
| 7 | `roles(actor)` | 98–102 | GET | `/roles` | `PERM_ROLES_LEER` | — | `UsuarioAdminService.listarRoles` | 200 `List<RolResponse>` |
| 8 | `rol` | 104–108 | GET | `/roles/{id}` | `PERM_ROLES_LEER` | — | `RolAdminService.obtener` | 200 |
| 9 | `crearRol` | 110–115 | POST | `/roles` | `PERM_ROLES_GESTIONAR` | `@Valid CrearRolRequest` | `RolAdminService.crear` | **201** |
| 10 | `renombrarRol` | 117–122 | PUT | `/roles/{id}` | `PERM_ROLES_GESTIONAR` | `@Valid ActualizarRolRequest` | `renombrar` | 200 |
| 11 | `permisosDelRol` | 124–129 | PUT | `/roles/{id}/permisos` | `PERM_ROLES_GESTIONAR` | `@Valid PermisosRolRequest` | `reemplazarPermisos` | 200 |
| 12 | `permisos` | 132–136 | GET | `/permisos` | `PERM_ROLES_LEER` | — | `RolAdminService.catalogo` | 200 |
| 13 | `auditoria` | 138–146 | GET | `/auditoria` | `PERM_AUDITORIA_LEER` | 8 `@RequestParam(required = false)` | `AuditoriaConsultaService.consultar` | 200 `PaginaResponse<AuditoriaResponse>` |

**Métodos sobrecargados.** Hay dos métodos `roles` (filas 6 y 7) con firmas distintas: Java lo permite y Spring los distingue por el verbo y la ruta. El inventario los cuenta como **dos** elementos.

**Respuestas de error comunes a todos:**
- 401 sin sesión (`SecurityConfig`);
- 403 sin permiso (`denegado`) o por escalada (`ELEVACION_NO_PERMITIDA`);
- 400 si el DTO no es válido (`VALIDACION_FALLIDA`) o el `{id}` no es UUID (`SOLICITUD_INVALIDA`);
- 404 si el recurso es ajeno o no existe;
- 409 en conflictos de negocio o de versión.

## 3.2 Explicación A–J común

- **A.** Cada método es `public`, con `@GetMapping`/`@PostMapping`/`@PutMapping`/`@PatchMapping` y `@PreAuthorize`. `@ResponseStatus(CREATED)` en 2 y 9; `@ResponseStatus(NO_CONTENT)` en 4 y 5.
- **B.** Traducir HTTP en una llamada de servicio, sin lógica (regla de arquitectura de `CLAUDE.md`).
- **C.**
  - `@PathVariable UUID id`: Spring convierte el texto en UUID; si no puede, `MethodArgumentTypeMismatchException` y 400.
  - `@Valid @RequestBody`: Jackson deserializa y Bean Validation valida; si falla, `MethodArgumentNotValidException` y 400 `VALIDACION_FALLIDA`.
  - `@RequestParam(required = false)`: ausente = `null`.
- **D.** Una línea: `return servicio.metodo(actor, ...)`. Los métodos 4 y 5 son `void`.
- **E.** Los servicios de §1, §2 y `AuditoriaConsultaService` (`10_ERRORES_Y_AUDITORIA.md` §5).
- **F.** Sin efectos propios; los del servicio.
- **G.** `PUT /api/admin/roles/{id}/permisos` con `{"permisos":["INCIDENTES_LEER"]}` y la cookie de sesión, la cabecera `X-XSRF-TOKEN` y `PERM_ROLES_GESTIONAR` produce 200 con el rol actualizado.
- **H.** `@PreAuthorize` en el **método** (no en la clase) permite un permiso distinto por operación. Las operaciones 4 y 5 combinan dos permisos con `and` porque afectan a la seguridad de otra cuenta.
- **I.** `AdminIT` (17 pruebas), `RolesAuditoriaIT` (13), `PoliticaPrivilegiosIT` (13), `RbacModulosNuevosIT` (5) y `ExigirCambioPasswordIT` (5). Recuento de anotaciones `@Test` en los archivos; no son resultados de ejecución.
- **Frontend.** `frontend/src/features/admin/api/adminApi.ts` llama a 12 de los 13 *endpoints*; no usa `GET /roles/{id}`.

## 3.3 Defensa del bloque de administración

- *«¿Un gestor con `ROLES_GESTIONAR` puede darse más poder?»* No. Para crear o editar un rol necesita poseer cada permiso que concede o retira (`exigirTecho`). Para asignarse un rol, choca con «no puede modificar sus propios roles». Cada intento queda auditado como `ESCALADA_DENEGADA`.
- *«¿Dos administradores pueden desactivarse a la vez y dejar la empresa sin administrador?»* No. El bloqueo `PESSIMISTIC_WRITE` sobre la fila de la organización serializa ambas operaciones; la segunda vuelve a contar y recibe 409. Lo prueba `PoliticaPrivilegiosIT.dosAdminsQueSeDesactivanALaVezNuncaDejanLaOrganizacionSinAdmin`.
- *«¿Un administrador puede restablecer el MFA de otro administrador?»* No por la API; es un procedimiento fuera de ella, de mayor garantía.
- *«¿Qué pasa con las sesiones de un usuario desactivado?»* Se revocan en la misma transacción; su siguiente petición recibe 401.

---

# 4. Observaciones de este documento

| Id | Observación | Evidencia | Tipo |
|---|---|---|---|
| O-5.7 | `ROL_RENOMBRADO` no registra el nombre nuevo ni el anterior | `RolAdminService.java:83` | Trazabilidad (menor) |
| O-5.8 | `reemplazarPermisos` sin bloqueo del rol: la auditoría de dos ediciones simultáneas puede calcular un «antes» obsoleto | `RolAdminService.java:93–96` | Concurrencia (hipótesis, sin reproducir) |
| O-5.9 | La creación de usuario aplica la política de la organización pero no devuelve los motivos, a diferencia del cambio de contraseña (`PASSWORD_DEBIL` con `motivos`) | `UsuarioAdminService.java:87–89` | Consistencia de la API (menor) |
| O-5.10 | Un permiso nuevo del catálogo no asignado aún al rol `ADMIN` no puede concederlo ni el administrador (`exigirTecho` sin exención), hasta el siguiente *bootstrap* o una migración que se lo asigne | `RolAdminService.java:128–138`; `BootstrapService.java:105–107` | Operación (documentar el procedimiento) |
