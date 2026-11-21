# 01_SEGURIDAD — Preguntas de defensa

Cada respuesta indica:
- el **mecanismo existente**, con las rutas y métodos que permiten mostrarlo al panel;
- la **evidencia automatizada**;
- lo que **no** está garantizado o validado.

Las pruebas citadas existen, pero **no se ejecutaron** en esta fase: el último registro es `docs/estado/ESTADO_ACTUAL.md` §0.S20. Las rutas son relativas a `backend/src/main/java/com/incidesec/backend/`.

---

## 1. ¿Por qué IncideSec usa sesiones opacas en lugar de JWT?

**Mecanismo.** El token son 32 bytes aleatorios (`seguridad/servicio/TokenService.generar`) y en la base solo se guarda su SHA-256 (`seguridad/servicio/EmisorSesion.emitir`, línea 51). En cada petición se busca esa fila (`seguridad/seguridad/SesionAutenticador.autenticar`, línea 56).

**Razones observables** (D99 sustituye a D5, D6, D8 y D42):
- revocación inmediata, porque basta poner `revocada_at`;
- el token no contiene datos legibles;
- el frontend nunca lo ve: cookie HttpOnly.

Un JWT habría exigido una lista de revocación. De hecho, D6 ya revalidaba la sesión en la base con JWT, así que se perdía su ventaja de no consultarla.

**Costo admitido:** varias consultas por petición.

**Evidencia:** `SesionCookieIT.unJwtAntiguoOUnValorMalformadoComoCookieNoAutentica` y `SesionAutenticadorTest.rechazaUnJwtAntiguoYFormasInvalidasSinConsultarLaBd`.

## 2. ¿Qué diferencia hay entre autenticación y autorización?

- **Autenticación** es saber **quién** eres: la contraseña en `AuthService.login`, el segundo factor en `MfaService.verificar` y la cookie en `SesionAutenticador.autenticar`.
- **Autorización** es decidir **qué** puedes hacer:
  - las reglas de ruta (`SecurityConfig.java:61–77`);
  - `@PreAuthorize` (por ejemplo, `AdminController.java:54`);
  - el filtrado por organización en los servicios.

**Respuestas que lo distinguen en la práctica:**

| Respuesta | Significado |
|---|---|
| 401 `NO_AUTENTICADO` | Falla la autenticación (`SecurityConfig.java:51`). |
| 403 `ACCESO_DENEGADO` | Falla la autorización (línea 52 y `GlobalExceptionHandler.denegado`). |

## 3. ¿Por qué una cookie HttpOnly no elimina por sí sola el riesgo de CSRF?

HttpOnly impide que JavaScript **lea** la cookie, pero el navegador la **envía** automáticamente a la API aunque la petición la provoque otra página. Por eso IncideSec añade tres capas:

1. `SameSite=Strict` (`SesionCookies.construir`, línea 121);
2. la verificación de `Origin` o `Referer` contra la lista blanca (`ProteccionCsrf.origenPermitido`);
3. el token `X-XSRF-TOKEN`, que debe ser igual a SHA-256(`"incidesec-csrf|"` + token de sesión) (`ProteccionCsrf.valido`).

Las capas 2 y 3 las aplica `SesionCookieFilter.java:56–64`.

**Evidencia:** `SesionCookieFilterTest.postConOriginValidoSinCsrfEsCsrfInvalido`, `csrfDeOtraSesionEsInvalido` y `postConCookieSinOriginEsOrigenNoPermitido`.

**No validado:** un ataque real desde otro sitio en un navegador real.

## 4. ¿Cómo sabe el backend a qué organización pertenece una solicitud?

Por la **fila de sesión** en la base, nunca por un dato del cliente:
1. `SesionAutenticador.autenticar` lee `sesion.getOrganizacionId()` (línea 60);
2. con ese valor construye `UsuarioAutenticado(…, orgId, …)` (línea 76);
3. los controladores reciben el principal con `@AuthenticationPrincipal`.

La Javadoc de `UsuarioAutenticado.java:5` lo declara.

**Evidencia:** `SesionCookieIT.laCookieDeUnaOrganizacionNoVeDatosDeOtra`.

## 5. ¿Cómo se revoca una sesión?

Poniendo `revocada_at`, con una sentencia `UPDATE … SET revocada_at=:ahora WHERE … AND revocada_at IS NULL` (`seguridad/repositorio/SesionRepository.java`):

| Caso | Método |
|---|---|
| Una sesión | `revocar` |
| Todas las del usuario | `revocarTodasDe` |
| Todas salvo la actual | `revocarOtrasDe` |

Quién lo dispara:
- el logout (`AuthService.logout`);
- el cambio de contraseña, que revoca las otras (`CambioPasswordService.aplicar`);
- el administrador:
  - al desactivar (`UsuarioAdminService.java:122`);
  - al exigir el cambio (`:148`);
  - al restablecer el MFA (`:175`).

Desde la petición siguiente, `Sesion.estaActiva` es falso y la respuesta es 401.

**Evidencia:** `SesionCookieIT.logoutRevocaEnBdBorraLasCookiesYLaCookieAnteriorYaNoSirve` y `SesionesIT`.

## 6. ¿Qué pasa cuando un administrador retira un permiso?

Los permisos **no** están en la cookie ni en una caché: `SesionAutenticador` los recalcula en cada petición con `UsuarioRepository.permisosDe` (líneas 74 y 27–34, SQL nativo sobre `usuario_roles`, `roles`, `rol_permisos` y `permisos`). La petición siguiente ya no tiene `PERM_X`, y `@PreAuthorize` responde 403. La sesión no se cierra.

**Límite.** Una petición que ya estaba en curso conserva las autoridades con que empezó. Una respuesta en streaming de IA es la excepción, porque `ChatController` revalida durante el flujo.

## 7. ¿Qué ocurre cuando el código TOTP es inválido?

**En el login** (`MfaService.verificar`):
1. se cuenta el intento de forma atómica (`registrarIntento`);
2. si el código no coincide, se responde **401 `MFA_INVALIDO`**, el mismo para todas las causas, para no dar pistas (`falloDesafio` → `invalido()`, líneas 542–553);
3. al alcanzar `maxIntentos` (5) se invalida el desafío;
4. hay límites por IP (100) y por usuario (10), con 429 `DEMASIADOS_INTENTOS`;
5. los fallos se auditan de forma acotada (`auditarFalloAcotado`).

Un código ya usado tampoco vale: `Totp.verificar` exige un paso estrictamente mayor que el último, y `FactorMfaRepositorio.registrarUsoTotp` lo registra de forma atómica.

**En operaciones con sesión**, como confirmar la inscripción, se responde **400 `MFA_CODIGO_INCORRECTO`**, porque un 401 cerraría la sesión del cliente (`codigoIncorrecto()`, al final de `MfaService.java`).

**Evidencia:** `MfaFuncionalIT` (838 líneas) y `TotpTest`.

**No validado:** el uso con una app autenticadora en un teléfono real.

## 8. ¿Cómo se evita que un usuario consulte recursos de otra organización?

Hay cuatro capas:
1. La organización sale de la sesión (pregunta 4).
2. Las consultas filtran por `organizacion_id`. En seguridad, por ejemplo, `findByIdAndOrganizacionIdAndDeletedAtIsNull` y todas las sentencias de `SesionRepository`.
3. Un recurso ajeno responde **404** (`ApiException.noEncontrado`), sin confirmar su existencia.
4. En la base, FK compuestas `(organizacion_id, id)`; por ejemplo `sesiones_organizacion_id_usuario_id_fkey` en `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql:3777`.

**Límite.** El aislamiento de cada módulo de negocio depende de que sus servicios filtren correctamente. Se documentará en cada bloque.

## 9. ¿Por qué hay controles de seguridad en el backend y no solo en React?

Porque cualquiera puede llamar a la API sin la interfaz, con `curl` o con Postman, y modificar el JavaScript del navegador. React solo **oculta** opciones según `PerfilResponse.permisos` (`AuthController.me`). Las decisiones reales las toman `SecurityConfig`, `@PreAuthorize` y los servicios.

`CLAUDE.md` lo exige («Autenticación y autorización backend»; «el riesgo oficial lo calcula el backend»).

**Evidencia:** `RbacModulosNuevosIT` y `AdminIT` llaman a la API directamente.

## 10. ¿Cómo se almacena el identificador de sesión?

- **Navegador:** como valor de la cookie `__Host-incidesec_sid` (`HttpOnly`, `Secure`, `SameSite=Strict`, `Path=/`, sin `Domain`) (`SesionCookies.java:29`, `:120–123`).
- **Servidor:** solo `sesiones.token_hash` = SHA-256 en hexadecimal (`TokenService.hash`), con restricción `UNIQUE`. El token en claro no se guarda ni se registra; `ResultadoLogin.toString` lo oculta.
- **Frontend:** nunca lo ve. `LoginResponse.accessToken` es `null` salvo en el modo laboratorio (`SesionCookies.responder`, línea 117).

## 11. ¿Qué sucede cuando expira una sesión?

Hay dos límites (`SesionService`):
- **inactividad:** `expira_at`, que se desliza cuando queda menos de la mitad de los 1800 s;
- **techo absoluto:** `creada_at + 480 min`.

Cuando se supera alguno:
1. `SesionAutenticador.autenticar` devuelve vacío (línea 59);
2. la petición queda anónima;
3. responde 401 `NO_AUTENTICADO`;
4. el frontend lo interpreta como sesión vencida y cierra localmente (`frontend/src/shared/api/http.ts:172`).

La fila no se borra en el momento: la limpieza diaria (si está activa) la elimina 30 días después.

**Evidencia:** `SesionServiceTest` (9 casos) e `InactividadRealIT`.

---

## Preguntas adicionales probables

### 12. ¿Qué ocurre si alguien prueba contraseñas sin parar?

`LimitadorLogin` reserva tres cupos **antes** del BCrypt:

| Cupo | Máximo |
|---|---|
| IP + organización | 100 |
| Cuenta + IP | 5 |
| Cuenta global | 30 |

La ventana es de 15 minutos. Al superarlo se responde 429 con `Retry-After`. El error de credenciales es siempre el mismo y la comparación BCrypt se hace aunque el usuario no exista (`hashFicticio`), para no permitir la enumeración.

**Límite:** los contadores viven en memoria. Se pierden al reiniciar y no se comparten entre instancias (`LimitadorLogin.java:20–25`).

**Evidencia:** `FuerzaBrutaIT` y `LimitadorLoginTest`.

### 13. ¿Qué pasa si la contraseña cambia mientras alguien inicia sesión con la anterior?

`EmisorSesion.emitir` bloquea la fila del usuario (`FOR UPDATE`) y rechaza la emisión si el hash cambió. El MFA invalida los desafíos creados antes del cambio (`MfaService.verificar`, `PASSWORD_CAMBIADA`).

**Evidencia:** `SesionConcurrenciaIT.laEmisionEsperaElBloqueoDelCambioYDespuesSeRechaza`.

### 14. ¿Existe «olvidé mi contraseña»?

No. Solo existen:
- el cambio de la propia contraseña;
- «exigir el cambio» por un administrador, que no fija ni revela ninguna contraseña;
- los códigos de recuperación del MFA, que recuperan el segundo factor y no la contraseña.

Es una **limitación funcional** que hay que reconocer, no presentarla como implementada.

### 15. ¿Por qué el frontend y la API deben estar en el mismo sitio?

Por `SameSite=Strict` (`SesionCookies.java:21–24`). En desarrollo lo resuelve el proxy de Vite (`/api` → `localhost:8080`) y en la demo, Caddy con un único dominio.

### 16. ¿Qué dependencia circular tiene el módulo?

Con dos módulos:
- **`organizaciones`:** `PoliticaAutenticacionService.zonaDe` lee `ConfiguracionOrganizacionRepository` para la zona horaria, y `organizaciones` usa `OrganizacionRepository`, `UsuarioAutenticado`, `AuditoriaService` y `ApiException`.
- **`plataforma`:** `SecurityConfig` referencia `PlataformaSesionFilter`, y `plataforma` usa `MfaCripto`, `Totp`, `LimitadorLogin` y otras clases.

Son ciclos de compilación, no de beans. Ver `02_MAPA_DE_DEPENDENCIAS.md` §5. No se refactorizaron.

---

## Afirmaciones que NO se deben hacer ante el panel

- «El sistema usa JWT». Lo eliminó D99.
- «No hay protección CSRF porque está deshabilitada». La de Spring está deshabilitada y la sustituye una propia.
- «El MFA está validado con teléfonos reales». No consta.
- «Los permisos se guardan en la sesión». Se recalculan en cada petición.
- «Las sesiones se borran al expirar». Se invalidan; el borrado es posterior y opcional.
- «El limitador funciona en un clúster». Solo funciona en una instancia.
- «Hay recuperación de contraseña». No existe.
