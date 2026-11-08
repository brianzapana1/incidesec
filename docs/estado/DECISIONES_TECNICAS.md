# DECISIONES_TECNICAS — IncideSec

Solo decisiones confirmadas en el código o en los informes. Se agrega una entrada cuando exista una decisión nueva; no se reescribe el archivo. Detalle de hallazgos y correcciones: `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`.

| # | Decisión | Justificación | Dónde |
|---|---|---|---|
| D1 | Monolito modular en capas (web → servicio → repositorio/entidad), sin microservicios | Alcance de proyecto de grado; menos complejidad operativa | `seguridad/*` |
| D2 | El esquema SQL de 34 tablas es la fuente de verdad; `ddl-auto=validate` | Hibernate nunca debe crear ni alterar tablas; los cambios son migraciones controladas | `application.properties` |
| D3 | Cambios de esquema solo como scripts en `backend/sql/`, no ejecutados por la app, con aprobación y respaldo | Regla del proyecto (no destructivo) | `backend/sql/README.md` |
| D4 | Dos bases: `incidesec_dev` (desarrollo) e `Incidesec_test` (única donde se escribe) | Evitar pruebas destructivas sobre desarrollo | `GuardiaBdPruebas`, `PerfilTestGuard`, `BootstrapRunner` |
| D5 | JWT HS256 con componentes oficiales de Spring (Nimbus), secreto Base64 ≥ 32 bytes solo por variable de entorno | No implementar criptografía propia; no guardar secretos en archivos | `JwtConfig`, `TokenService` |
| D6 | El JWT no basta: cada petición revalida la sesión en BD (hash SHA-256, revocación, expiración), usuario y organización activos, y recarga permisos | Revocación y cambios de permisos inmediatos | `SesionJwtConverter` |
| D7 | En BD se guarda solo el hash SHA-256 del token | Un volcado de `sesiones` no da tokens utilizables | `TokenService.hash`, `Sesion` |
| D8 | Expiración: techo absoluto 8 h (claim `exp`) + inactividad 30 min con ventana deslizante sobre `sesiones.expira_at` | Cumple inactividad sin agregar columna (sin migración) | `SesionService` |
| D9 | Contraseñas con BCrypt (coste 12); coste < 10 solo con perfil `test`, protegido por `PerfilTestGuard` | Seguridad en producción, rapidez en pruebas | `SecurityConfig.passwordEncoder` |
| D10 | La organización efectiva sale siempre de la sesión, nunca del cliente; recurso de otra organización responde 404 | Aislamiento multiempresa sin revelar existencia | `UsuarioAutenticado`, servicios admin |
| D11 | FK compuestas `(organizacion_id, id)` impuestas por PostgreSQL; las entidades JPA mapean `organizacion_id` como columna simple | La BD garantiza que no se mezclen organizaciones | esquema SQL, `entidad/*` |
| D12 | Permisos como autoridades `PERM_<CODIGO>` con `@PreAuthorize("hasAuthority(...)")` en cada endpoint | Autorización por recurso en backend | `AdminController`, `Permisos` |
| D13 | Política de privilegios: solo ADMIN asigna ADMIN; nadie concede permisos que no posee; ADMIN inmutable por API; la organización conserva ≥ 1 admin activo (bloqueo pesimista de la organización) | Evitar escalada de privilegios | `UsuarioAdminService`, `RolAdminService` |
| D14 | API stateless: CSRF deshabilitado, CORS con lista blanca de orígenes exactos | Bearer en cabecera, sin cookies de sesión | `SecurityConfig` |
| D15 | Login: error uniforme `CREDENCIALES_INVALIDAS`, BCrypt siempre (hash ficticio), 3 cupos atómicos (IP+org, cuenta+IP, cuenta global) | No enumerar usuarios; no permitir que terceros bloqueen cuentas | `AuthService`, `LimitadorLogin` |
| D16 | Limitador en memoria de una instancia | No hay infraestructura compartida; limitación documentada | `LimitadorLogin` |
| D17 | Auditoría append-only (trigger en PostgreSQL); `registrar` en transacción propia (autenticación) y `registrarAtomico` (admin); motivos solo literales | Trazabilidad que no se pierda con un rollback; sin datos libres del cliente | `AuditoriaService` |
| D18 | Logout revoca primero y audita después | La auditoría no puede dejar vivo un token | `AuthService.logout` |
| D19 | DTO separados de entidades; mensajes de error sin trazas ni valores recibidos | No exponer `password_hash` ni internals | `Dtos`, `GlobalExceptionHandler` |
| D20 | Bootstrap = `ApplicationRunner` apagado por defecto, idempotente, en una transacción, solo si `current_database()` es la base permitida | Crear el primer administrador sin endpoint público ni credenciales por defecto | `BootstrapRunner`, `BootstrapService` |
| D21 | Laboratorio por script PowerShell que verifica la base por JDBC antes de arrancar | Reproducibilidad y seguridad de la base | `scripts/iniciar-laboratorio.ps1` |
| D22 | MFA por correo con tabla nueva `desafios_verificacion` (JDBC directo), apagado por defecto; código HMAC-SHA256 con clave distinta a la del JWT | Estado por desafío (un uso, caducidad, intentos); `ddl-auto=validate` impide una entidad sin tabla | `seguridad/mfa/*`, `sql/V35__*` |
| D23 | Pruebas: unitarias (`*Test`, Surefire, sin BD) separadas de integración (`*IT`, Failsafe, perfil Maven `integracion`, solo `Incidesec_test`) | `mvn test` no toca PostgreSQL | `pom.xml` |
| D24 | Datos de prueba de integración no se borran (auditoría append-only, FK RESTRICT); se usan sufijos aleatorios | Compatible con las restricciones de la BD | `IntegracionBase` |
| D25 | Máquina de estados de incidentes en código (`EstadoIncidente`): transiciones explícitas; estados finales exigen motivo, fijan `cerrado_at` y reabrir lo limpia | El `CHECK` de `estado` valida valores, no transiciones | `incidentes/servicio/EstadoIncidente`, `IncidenteService.cambiarEstado` |
| D26 | Historial de incidentes en `acciones_seguimiento` (append-only por trigger de BD) escrito en la misma transacción que el cambio, además de `eventos_auditoria` | Trazabilidad que no se puede alterar y que no queda a medias si falla el cambio | `IncidenteService.historial`, `AccionSeguimiento` |
| D27 | Permisos separados por operación (`INCIDENTES_LEER`, `_CREAR`, `_EDITAR`, `_CAMBIAR_ESTADO`, `_ASIGNAR`, `_SEGUIMIENTO`) con `@PreAuthorize` en cada endpoint | Mínimo privilegio: registrar seguimiento no implica poder cerrar | `Permisos`, `IncidenteController` |
| D28 | Código correlativo `INC-%06d` por organización, generado tras bloquear la fila de la organización (`PESSIMISTIC_WRITE`) y contando también los eliminados | Sin colisiones en altas simultáneas y sin reutilizar códigos (`UNIQUE (organizacion_id, codigo)`) | `IncidenteService.crear`, `OrganizacionRepository.bloquear` |
| D29 | El responsable asignado debe tener `INCIDENTES_LEER` por sus propios permisos; asignar no concede acceso (409 `RESPONSABLE_SIN_ACCESO`) | Evitar escalada indirecta por asignación | `IncidenteService.asignarResponsable` |
| D30 | Tipos de acción reservados al sistema (`CREACION`, `ACTUALIZACION`, `CAMBIO_ESTADO`, `ASIGNACION`): un usuario no puede escribirlos (400 `TIPO_RESERVADO`) | El historial no se puede falsificar desde la API | `IncidenteService.registrarAccion`, `TIPOS_RESERVADOS` |
