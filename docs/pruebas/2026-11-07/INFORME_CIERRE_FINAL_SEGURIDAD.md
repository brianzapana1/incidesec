# Informe de cierre final — módulo de seguridad de IncideSec

Fecha: 2026-11-07. Etapa 3: 2026-11-12. Sustituye como referencia vigente a `INFORME_MODULO_SEGURIDAD.md` e `INFORME_CIERRE_SEGURIDAD.md` (que quedan como historial). Todo lo que figura como "validado" tiene una ejecución real citada; lo demás se declara como no validado, diseñado o pendiente.

**Leyenda:** IMPL+VAL = implementada y validada · IMPL-NOVAL = implementada no validada · DISEÑADA · PENDIENTE · BLOQUEADA = depende de algo externo.

## 0. Resumen ejecutivo

| Pregunta | Respuesta |
|---|---|
| ¿Funciona el módulo? | Sí: autenticación, perfil, logout, sesiones revocables, usuarios, roles, permisos, auditoría y aislamiento multiempresa se validaron con pruebas automatizadas y llamadas HTTP reales contra `Incidesec_test`. |
| Pruebas | **117 unitarias y 90 de integración, 0 fallos, 0 omitidas (dos pasadas completas)** (ver §7) + 23 llamadas HTTP reales correctas (repetidas tras las últimas correcciones). |
| ¿Funciona el MFA? | **Implementado y probado en su lógica** (repositorio en memoria + SMTP local en memoria), **NO validado contra PostgreSQL** ni con un buzón real: la tabla `desafios_verificacion` no existe (migración sin aprobar, §5). Está apagado por defecto. |
| ¿Se ejecutó Postman? | **No.** La colección (54 peticiones) está generada y validada solo estructuralmente; no hay Postman/Newman instalado. |
| Esquema físico | **Sin cambios**: sigue con 34 tablas, 394 columnas y 80 FK. La migración V35 (35 tablas / 406 columnas) está preparada y **no aplicada**. |
| Escrituras en `incidesec_dev` | **Ninguna** (0 filas en las tablas de identidad/auditoría; verificado al final). |

## 1. Arquitectura final

Monolito modular en capas (`com.incidesec.backend.seguridad`), sin microservicios:

```
web (controladores REST + DTO + errores)            ← valida entrada, autoriza con @PreAuthorize
  └─ servicio (lógica transaccional)                ← AuthService, EmisorSesion, SesionService, UsuarioAdminService,
  │                                                    RolAdminService, AuditoriaService, AuditoriaConsultaService,
  │                                                    LimitadorLogin, BootstrapService, TokenService, PoliticaPassword
  └─ mfa (segundo factor)                           ← MfaService, DesafioRepositorio (JDBC), SmtpMfaMailer   [apagado]
  └─ seguridad (JWT → autenticación)                ← SesionJwtConverter: valida la sesión en BD en CADA petición
  └─ repositorio / entidad (JPA + PostgreSQL)       ← FK compuestas (organizacion_id, id) impuestas por la BD
config: SecurityConfig (stateless, CSRF off justificado, CORS validado), JwtConfig (HS256 + rotación), SeguridadProperties
```

Decisiones clave: JWT firmado por los componentes oficiales de Spring Security; el token **no basta**: cada petición revalida sesión (hash SHA-256, revocación, expiración), usuario y organización activos y recarga los permisos desde BD, por lo que revocar o cambiar permisos surte efecto inmediato. La organización efectiva sale siempre de la sesión.

## 2. Estructura de clases y responsabilidades

| Clase | Responsabilidad |
|---|---|
| `AuthService` | Login: resuelve organización, reserva cupos anti fuerza bruta, BCrypt siempre, error uniforme, auditoría acotada, decide MFA/JWT; logout (revoca primero, audita después) |
| `EmisorSesion` | Único punto que crea sesión y emite el JWT (login directo o tras MFA) |
| `SesionService` | Ventana de inactividad deslizante con techo absoluto, revocación, limpieza de sesiones vencidas |
| `SesionJwtConverter` | Valida la sesión/usuario/organización en BD y carga permisos en cada petición; renueva la ventana |
| `TokenService` / `JwtConfig` | Emisión HS256, hash del token, validación de la clave, rotación (`INCIDESEC_JWT_SECRET_ANTERIOR`) |
| `LimitadorLogin` | Cupos atómicos en memoria (IP+org, cuenta+IP, cuenta global), tope de memoria |
| `UsuarioAdminService` | Usuarios y roles de usuarios con la política de privilegios y protección del último admin |
| `RolAdminService` | Crear/renombrar roles y fijar permisos con techo de privilegios; ADMIN inmutable |
| `AuditoriaService` / `AuditoriaConsultaService` | Escritura (tolerante o atómica) y consulta paginada con filtros validados |
| `BootstrapService` / `BootstrapRunner` | Organización + administrador inicial, idempotente; solo corre sobre la base permitida |
| `PerfilTestGuard` | El perfil `test` solo arranca contra `Incidesec_test` |
| `MfaService`, `JdbcDesafioRepositorio`, `SmtpMfaMailer`, `MfaController` | Segundo factor por correo (apagado) |
| `GlobalExceptionHandler` | Errores JSON uniformes sin trazas ni valores recibidos |

## 3. Endpoints reales

Ver tabla completa en `backend/README.md §6`. Públicos: `POST /api/auth/login`, `POST /api/auth/mfa/verificar` y `/reenviar` (solo con MFA). Autenticados: `GET /api/auth/me`, `POST /api/auth/logout`. Administración (`/api/admin`): usuarios (listar, crear, estado, roles), roles (listar, consultar, crear, renombrar, permisos), catálogo de permisos (solo lectura), auditoría (paginada y filtrada).

## 4. Correspondencia con requisitos

> Los textos exactos de RF-01, RF-02 y los RNF están en el documento académico, que **no está en el repositorio**; la correspondencia usa los identificadores y el alcance descritos en el plan aprobado (`CLAUDE.md` y plan de arquitectura). Verifique la redacción contra el documento antes de entregar.

| Requisito | Cobertura | Estado |
|---|---|---|
| RF-01 Autenticación (login, sesión, logout, perfil) | `AuthService`, `EmisorSesion`, `SesionService` | IMPL+VAL |
| RF-01 Segundo factor por correo | `mfa/*` | IMPL-NOVAL (sin tabla) |
| RF-02 Gestión de usuarios, roles y permisos | `UsuarioAdminService`, `RolAdminService` | IMPL+VAL (sin borrado/edición de datos personales de usuarios ni eliminación de roles) |
| RNF-01 Control de acceso / aislamiento por organización | `@PreAuthorize`, filtros por organización, 404 entre organizaciones, política de privilegios | IMPL+VAL |
| RNF-02 Sesiones seguras y revocables | hash de token, revocación inmediata, inactividad + techo absoluto | IMPL+VAL |
| RNF-04 Auditoría trazable | `eventos_auditoria` append-only, consulta con `AUDITORIA_LEER` | IMPL+VAL (los intentos con organización inexistente solo van a log) |

## 5. Cambios al esquema físico

**Aplicados: ninguno.** Esquema vigente: 34 tablas / 394 columnas / 80 FK (verificado por JDBC de solo lectura en `incidesec_dev` e `Incidesec_test` al final del trabajo).

**Preparados, no aplicados** (`backend/sql/`):

| Script | Cambio | Justificación | Estado |
|---|---|---|---|
| `V35__desafios_verificacion.sql` | Tabla nueva `desafios_verificacion` (12 columnas, 1 índice) → 35 tablas / 406 columnas | El MFA necesita estado por desafío (uso único, caducidad, intentos, reenvíos); `sesiones` y `notificaciones` no sirven | Preparado, **no aplicado** (autorización: no ejecutar migraciones; además no hay respaldo hecho) |
| `V35__desafios_verificacion_ROLLBACK.sql` | `DROP TABLE desafios_verificacion` | Reversión | Preparado, no aplicado |
| `privilegios_minimos_aplicacion.sql` | Trigger contra `TRUNCATE` en `eventos_auditoria` y rol de aplicación sin DDL/TRUNCATE y con solo SELECT/INSERT en auditoría | El trigger append-only existente no cubre `TRUNCATE` | Preparado, no aplicado |

**La expiración por inactividad NO requirió cambio de esquema**: se implementó con ventana deslizante sobre `sesiones.expira_at` (existente). Limitación: no registra "último uso" exacto (la precisión es la mitad de la ventana).

Si se aprueba V35, el documento académico debe pasar de "34 tablas y 394 atributos" a "35 tablas y 406 atributos" (y actualizar el diagrama y el diccionario de datos).

## 6. Cambios de seguridad de esta iteración

| Hallazgo previo | Corrección | Prueba |
|---|---|---|
| Bloqueo de cuenta por terceros (5 fallos de cualquiera bloqueaban a la víctima) | Cupos por **cuenta+IP** (5), **IP+organización** (20) y tope **global de cuenta** (30): 5 fallos desde una IP ya no impiden entrar desde otra | `FuerzaBrutaIT`, `LimitadorLoginTest` |
| IP afecta a todos los usuarios | El cupo por IP es **por organización**; `X-Forwarded-For` se ignora | `FuerzaBrutaIT`, `AuthIT` |
| Dos contadores (dominio y UUID) | Clave basada en la organización **resuelta** | `FuerzaBrutaIT`, `AuthServiceTest` |
| Desalojo del limitador con inundación | Se descarta la ventana de **menos intentos**, no la más antigua | `LimitadorLoginTest` |
| Auditoría crece sin límite por fallos masivos | Máx. 100 filas `LOGIN_FALLIDO` por organización y ventana; el exceso se resume en 1 evento `LOGIN_FALLIDO_LIMITADO` | `FuerzaBrutaIT`, `AuthServiceTest` |
| Pérdida silenciosa de auditoría | Si falla la escritura, queda una línea `AUDITORIA_NO_PERSISTIDA` con acción/organización/actor | revisión + `AuthServiceTest` |
| Logout no atómico (podía dejar el token vivo) | Revoca primero (transacción propia); la auditoría va después y su fallo no lo revierte | `AuthServiceTest` (orden), `AuthIT` |
| Sin inactividad / sesión indefinida | Ventana deslizante de 30 min + techo absoluto de 8 h | `SesionServiceTest`, `SesionesIT`, `InactividadRealIT` |
| Sesiones vencidas acumuladas | `SesionService.limpiarVencidas` (solo muertas hace > 30 días; no toca auditoría) + job diario apagado por defecto | `SesionesIT` |
| CORS aceptaba cualquier valor | Solo `https://dominio` o `http://localhost`; `*`/patrones/rutas impiden el arranque | `SecurityConfigTest` |
| Perfil `test` débil podía usarse en otro entorno | BCrypt < 10 solo con perfil `test`; `PerfilTestGuard` exige `Incidesec_test` | `SecurityConfigTest`, `PerfilTestGuardTest` |
| Sin plan de rotación de clave JWT | `INCIDESEC_JWT_SECRET_ANTERIOR` (solo verifica) | `JwtConfigTest` |
| Entropía del secreto | Se rechazan claves con menos de 8 valores de byte distintos | `JwtConfigTest` |
| Bootstrap podía correr en producción | Exige base efectiva = `bd-permitida` (por defecto `Incidesec_test`) | `BootstrapRunnerTest` |
| Faltaban funciones administrativas | Roles (crear/consultar/renombrar/permisos) y auditoría con paginación | `RolesAuditoriaIT`, `RolAdminServiceTest` |

(Las correcciones de la iteración anterior —escalada a ADMIN, último administrador, fugas en `toString`/logs, bootstrap que restauraba ADMIN— siguen cubiertas por `PoliticaPrivilegiosIT`, `FugasDeSecretosTest` y `AuditoriaBootstrapIT`.)

## 7. Pruebas ejecutadas (resultados reales)

| Suite | Comando | Ejecutadas | Fallos | Errores | Omitidas |
|---|---|---|---|---|---|
| Unitarias (JUnit 5 + Mockito, sin PostgreSQL) | `mvn -B -ntp test` | **117** | 0 | 0 | 0 |
| Integración (Spring Boot Test + MockMvc, `Incidesec_test`) | `mvn -B -ntp verify -Pintegracion` | **90** | 0 | 0 | 0 |

Desglose integración (90): `BackendApplicationIT` 1 · `AdminIT` 16 · `AuditoriaBootstrapIT` 9 · `AuthIT` 22 · `FuerzaBrutaIT` 6 · `InactividadRealIT` 1 · `MfaDisponibilidadIT` 4 · `PoliticaPrivilegiosIT` 13 · `RolesAuditoriaIT` 12 · `SesionesIT` 6.
Desglose unitarias (117): `MfaServiceTest` 22 · `UsuarioAdminServiceTest` 18 · `AuthServiceTest` 13 · `LimitadorLoginTest` 9 · `RolAdminServiceTest` 8 · `SesionJwtConverterTest` 7 · `JwtConfigTest` 6 · `SesionServiceTest` 6 · `GuardiaBdPruebasTest` 5 · `SecurityConfigTest` 5 · `PoliticaPasswordTest` 4 · `BootstrapRunnerTest` 3 · `FugasDeSecretosTest` 3 · `AuditoriaServiceTest` 2 · `LoginRequestValidationTest` 2 · `PerfilTestGuardTest` 2 · `SmtpMfaMailerTest` 2.

Reportes auténticos de Surefire/Failsafe: `docs/pruebas/2026-11-07/reportes/`. Los errores que aparecieron durante el desarrollo (todos corregidos): TTL de JWT fijado a 30 en `application.properties` (`AuthIT`, `SesionesIT`); código de rol de 1 carácter que daba 400 antes del 403 (`RolesAuditoriaIT`); un `when()` anidado en una prueba de mocks (`RolAdminServiceTest`); choque de nombre `org`/paquete en pruebas.

**Pruebas de aislamiento, privilegios y roles:** `PoliticaPrivilegiosIT`, `AdminIT`, `RolesAuditoriaIT`. **Negativas de seguridad:** `AuthIT`, `FuerzaBrutaIT`, `FugasDeSecretosTest`, `JwtConfigTest` (alg=none, token alterado/expirado/clave ajena). **Regresión:** las dos suites completas se ejecutaron dos veces seguidas (`mvn clean test` + `verify -Pintegracion`, y de nuevo `test` + `verify -Pintegracion`): 117/117 y 90/90 en ambas pasadas.

### 7.1 MFA — qué se probó y qué no
| Aspecto | Cómo | Resultado |
|---|---|---|
| Generación segura, un solo uso, caducidad, intentos, reenvíos, invalidación de códigos previos, hash HMAC, comparación en tiempo constante, error uniforme, fallo SMTP → 503 sin token, concurrencia (20 hilos → 1 token), código ausente de logs | `MfaServiceTest` con repositorio **en memoria** que replica la semántica de las sentencias atómicas | 22/22 |
| Entrega SMTP | `SmtpMfaMailerTest` contra **GreenMail** (SMTP local en memoria) | 2/2. **No es entrega a un buzón real** |
| Preferencia por organización, endpoints públicos que validan entrada, **falla cerrado** (sin token si el almacén no está disponible) | `MfaDisponibilidadIT` contra `Incidesec_test` | 4/4 |
| SQL de `JdbcDesafioRepositorio` y atomicidad real en PostgreSQL | — | **NO probado** (falta la tabla) |

### 7.2 HTTP real y Postman
- **HTTP real:** `scripts/iniciar-laboratorio.ps1 -Bootstrap` + 23 llamadas con PowerShell (login ×3, errores, roles, auditoría, aislamiento, último admin, logout, token revocado): **23/23 correctas**. Evidencia sin secretos: `docs/pruebas/2026-11-07/evidencias/http_real.txt`.
- **Postman:** 54 peticiones / 9 carpetas, **no ejecutada** (sin Postman/Newman; no se instaló ninguno). Estado: IMPL-NOVAL.

## 8. Clasificación por funcionalidad

| Funcionalidad | Estado |
|---|---|
| Login por dominio / UUID, BCrypt, JWT, sesión con hash | IMPL+VAL |
| Perfil, logout, revocación inmediata | IMPL+VAL |
| Errores indistinguibles, 429 con `Retry-After` | IMPL+VAL |
| Protección contra fuerza bruta (una instancia) | IMPL+VAL (limitación de despliegue, §10) |
| Expiración por inactividad + techo absoluto | IMPL+VAL |
| Limpieza de sesiones vencidas (job apagado por defecto) | IMPL+VAL (método); el job programado no se ejecutó en tiempo real |
| Rotación de clave JWT | IMPL+VAL (unitaria) |
| Usuarios: listar, crear, activar/desactivar, asignar roles | IMPL+VAL |
| Roles: crear, consultar, renombrar, fijar permisos; catálogo de solo lectura | IMPL+VAL |
| Política de privilegios y último administrador | IMPL+VAL |
| Aislamiento multiempresa | IMPL+VAL |
| Auditoría append-only + consulta paginada/filtrada | IMPL+VAL |
| Bootstrap controlado (solo `Incidesec_test`) | IMPL+VAL |
| Privilegios mínimos de PostgreSQL / trigger anti-TRUNCATE | DISEÑADA (SQL preparado, no aplicado) |
| MFA por correo | IMPL-NOVAL (lógica probada con repositorio en memoria y SMTP local; falta migración y prueba en BD) |
| Migración V35 | DISEÑADA (preparada, no aplicada) |
| Colección Postman | IMPL-NOVAL |
| Entrega real de correo a un buzón | BLOQUEADA (requiere SMTP/buzón real) |
| Limitador distribuido (varias instancias) | BLOQUEADA (requiere Redis/BD compartida) |

## 9. Auditoría final de solo lectura (`auditor-incidesec`)

Revisión de solo lectura con el agente `auditor-incidesec` sobre el código final. **Críticos: 0.** **Altos: 1, latente** (solo aplicaba con el MFA encendido; está apagado y sin tabla). Hallazgos y tratamiento:

| # | Gravedad | Hallazgo | Tratamiento |
|---|---|---|---|
| 1 | Alta (latente) | Fuerza bruta del código MFA sin tope por cuenta (login correcto reinicia contadores; reenviar reiniciaba intentos → hasta 20 intentos por desafío y sin tope por usuario) | **Corregido**: tope de 10 verificaciones por usuario y ventana (no se reinicia por login ni por desafío nuevo), tope de 5 desafíos iniciados por usuario, y el reenvío ya no reinicia los intentos. Pruebas: `MfaServiceTest` |
| 2 | Media | Un no-admin con `USUARIOS_EDITAR` podía (des)activar cuentas con más permisos que él | **Corregido** (mismo techo de privilegios en `cambiarEstado`). Pruebas: `PoliticaPrivilegiosIT`, `UsuarioAdminServiceTest` |
| 3 | Media | La auditoría de fallos MFA crecía sin tope | **Corregido** (máx. 100 filas por organización y ventana + 1 resumen `MFA_FALLIDO_LIMITADO`). **Sin prueba automatizada específica** (el patrón es el mismo de `FuerzaBrutaIT`, que sí lo prueba para el login) |
| 4 | Media | El SQL de privilegios no cubría la tabla de MFA | **Corregido en el SQL preparado** (V35 concede `SELECT, INSERT, UPDATE` si existe el rol `incidesec_app`). No aplicado |
| 5 | Media (conocido) | Bloqueo de cuenta por terceros (30 fallos globales) | **Aceptado** y documentado (§10) |
| 6 | Baja | El reenvío revivía desafíos vencidos | **Corregido** (`expira_at > ahora` en el UPDATE y en el repositorio de prueba). Prueba: `MfaServiceTest` |
| 7 | Baja | Un `Authorization: Bearer` caducado/revocado en `POST /auth/login` daba 401 | **Corregido** (las rutas públicas ignoran la cabecera). Prueba: `AuthIT.unTokenCaducadoORevocado…` |
| 8 | Baja | El script de laboratorio dejaría la contraseña del bootstrap en el entorno | **Falso positivo**: el `finally` ya elimina `INCIDESEC_BOOTSTRAP_*` (verificado en el código); solo permanecen las variables `LAB_*` que el propio usuario definió |
| 9 | Baja | Carácter NUL en entradas → 500 | **Corregido** (validación `@Pattern`, responde 400). Prueba: `AuthIT.elCaracterNul…` |
| 10 | Baja | Limitador lleno: O(n) por clave nueva | **Aceptado** (coste menor que BCrypt, no explotable de forma relevante) |
| 11 | Baja | Secreto MFA podía ser igual al JWT | **Corregido** (el arranque se rechaza). Prueba: `MfaServiceTest` |

Además, al volver a ejecutar la evidencia HTTP se detectó y corrigió una **condición de carrera en `iniciar-laboratorio.ps1`** (el servidor respondía antes de que terminara el bootstrap y el script lo daba por fallido); ahora espera el resultado del bootstrap.


## 10. Riesgos residuales (media y baja — no se declaran eliminados)

| Riesgo | Gravedad | Detalle |
|---|---|---|
| Limitador en memoria | Media | Se pierde al reiniciar; con N instancias el límite efectivo es N veces mayor y no se comparte. Requiere BD/Redis compartida (no disponible) |
| Detrás de un proxy | Media (si lo hay) | Todas las peticiones tendrían la IP del proxy; `X-Forwarded-For` se ignora a propósito. Antes de desplegar tras un proxy hay que configurar `server.forward-headers-strategy` con proxy de confianza |
| `TRUNCATE` sobre la auditoría | Media | El trigger existente no lo cubre; el SQL de `privilegios_minimos_aplicacion.sql` lo corrige pero **no está aplicado**; hoy depende de los privilegios del usuario de BD |
| Bloqueo de cuenta distribuido | Baja | El tope global (30 fallos/15 min) puede ser usado para molestar a un usuario desde ≥ 6 IP; compromiso consciente |
| Temporización por organización | Baja | El camino con organización existente escribe auditoría y es algo más lento que el de organización inexistente |
| Intentos con organización inexistente | Baja | Solo log técnico (`eventos_auditoria.organizacion_id` es NOT NULL) |
| Auditoría de login/logout tolerante | Baja | Si la BD de auditoría falla, el login/logout continúa y queda `AUDITORIA_NO_PERSISTIDA` en el log (no en BD) |
| Inactividad con precisión de media ventana | Baja | No hay columna `ultimo_uso` |
| Perfil `test` | Baja | BCrypt 4 y límites relajados; protegido por `PerfilTestGuard`, pero no debe usarse como producción |
| Entropía del secreto JWT | Baja | Solo se rechazan claves obviamente débiles; la aleatoriedad real depende de quien la genera |
| Datos de prueba acumulados en `Incidesec_test` | Baja | No se pueden borrar (auditoría append-only, FK RESTRICT) |
| Endpoints MFA públicos | Baja | Limitados por IP (30/ventana) y por intentos del desafío; hasta aplicar la migración están desactivados |
| Escalada por `ROLES_GESTIONAR` | Baja | Cubierta por el techo de privilegios; el rol ADMIN no es editable por la API |

## 11. Evidencias disponibles
- Reportes Surefire/Failsafe: `docs/pruebas/2026-11-07/reportes/*.txt`.
- HTTP real: `docs/pruebas/2026-11-07/evidencias/http_real.txt`.
- Verificación de esquema (JDBC solo lectura): `backend/tools/VerificarEsquema.java` (salida citada en §0 y §5).
- Colección y entorno Postman: `backend/postman/`. Guía: `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`.
- SQL preparado: `backend/sql/`.

## 12. Comandos reales
```powershell
cd backend
mvn -B -ntp test                                  # unitarias
mvn -B -ntp verify -Pintegracion                  # integración (Incidesec_test)
.\scripts\iniciar-laboratorio.ps1 -Bootstrap      # servidor de laboratorio + datos ficticios
java -cp <postgresql.jar> tools\VerificarEsquema.java test      # verificación JDBC de solo lectura
```

## 13. Configuración segura del entorno
Ver `backend/README.md §3`. Resumen: claves y contraseñas solo por variables de entorno (nada en archivos), `INCIDESEC_JWT_SECRET` aleatoria de ≥ 32 bytes, CORS con orígenes exactos, bootstrap apagado tras su uso, perfil `test` solo en `Incidesec_test`, base de aplicación con privilegios mínimos (SQL preparado), rotación de claves con `INCIDESEC_JWT_SECRET_ANTERIOR`.

## 14. Archivos modificados o nuevos
Ver `git show --stat <commit>`. Principales: `seguridad/**` (≈ 55 clases), `application*.properties`, `pom.xml` (+`spring-boot-starter-mail`, +`greenmail-junit5` de prueba), pruebas `src/test/**`, `backend/sql/**`, `backend/scripts/iniciar-laboratorio.ps1`, `backend/postman/**`, `backend/README.md`, `docs/pruebas/**`.

## 15. Pendiente para completar el segundo factor (necesita su aprobación)
1. Aprobar y aplicar `V35__desafios_verificacion.sql` **solo en `Incidesec_test`**, con respaldo verificable (`backend/sql/README.md`).
2. Escribir y ejecutar las pruebas de integración del flujo MFA contra la tabla real (incluida la concurrencia sobre `UPDATE … RETURNING`).
3. Probar el envío contra un SMTP de captura (p. ej. Mailpit) o un SMTP real autorizado.
4. Actualizar el documento académico (35 tablas / 406 columnas) y el diagrama.
5. Aprobación independiente para `incidesec_dev`.

## 16. Identificador del commit
`49b4ed8` — `feat(seguridad): modulo de autenticacion, autorizacion, sesiones, roles, auditoria y MFA (apagado)` (local, sin push). Este informe se registro en un commit posterior de solo documentacion.

## 17. Correspondencia con el documento académico
El documento académico no está en el repositorio. Tablas útiles para el capítulo de pruebas: §7 (resultados), §6 (hallazgos y correcciones), §8 (estado por funcionalidad) y §10 (riesgos). Hay que **corregir** en el documento cualquier afirmación de "34 tablas y 394 atributos" si se aprueba V35, y declarar el MFA como "implementado, pendiente de validación en base de datos" mientras la migración no se aplique.

## 18. Siguiente módulo recomendado
Registro de incidentes (RF de gestión de incidentes sobre `incidentes`, `activos`, `evidencias`), reutilizando `UsuarioAutenticado`, los permisos `PERM_*` y la auditoría; el aislamiento por organización ya está resuelto de forma transversal.
