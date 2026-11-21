# Lote 5 (grupo A): errores de la API y auditoría

**Alcance:**
- `ApiException`;
- `ApiError`;
- `GlobalExceptionHandler`;
- `AuditoriaService`;
- `AuditoriaConsultaService`;
- la entidad `EventoAuditoria`;
- `EventoAuditoriaRepository`;
- `MarcaTiempo`.

Plantilla A–J. Código leído completo el 2026-11-20 (HEAD `2fd509b`, sin cambios en `seguridad/` respecto a las clases compiladas en `backend/target/classes`). Esquema citado: `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql`. **No se ejecutó ninguna prueba** en este lote: las pruebas se citan porque existen y se leyeron sus nombres.

| Archivo (bajo `backend/src/main/java/com/incidesec/backend/seguridad/`) | Líneas | Elementos (contrastados con `javap -p`) |
|---|---|---|
| `web/ApiException.java` | 43 | Clase, 4 campos, 2 constructores, `conMotivos`, 4 *getters*, `credencialesInvalidas`, `noEncontrado` |
| `web/ApiError.java` | 20 | Record de 5 componentes, 2 fábricas `de` |
| `web/GlobalExceptionHandler.java` | 86 | Clase, `log`, 8 métodos (5 `@ExceptionHandler` y 3 `@Override`); constructor por defecto implícito |
| `servicio/AuditoriaService.java` | 99 | Clase, 5 campos, constructor y 9 métodos |
| `servicio/AuditoriaConsultaService.java` | 108 | Clase, 4 campos, constructor y 4 métodos |
| `entidad/EventoAuditoria.java` | 66 | Entidad de 9 campos, 2 constructores y `getId` |
| `repositorio/EventoAuditoriaRepository.java` | 10 | Interfaz sin métodos propios |
| `entidad/MarcaTiempo.java` | 26 | Clase final, 1 campo, constructor privado y `siguiente` |

**Relación con los flujos:** el formato de error aparece en todas las respuestas descritas en `../03_FLUJOS_COMPLETOS.md`; la auditoría está en su §19 (añadida en este lote).

---

# 1. `ApiException.java`

## 1.0 La clase y sus campos

`public class ApiException extends RuntimeException` (línea 6). Javadoc: «Error de negocio con código estable y mensaje seguro (sin detalles internos)».

- Es **no comprobada** (`RuntimeException`): los servicios la lanzan sin declararla y, si ocurre dentro de un método `@Transactional`, Spring **revierte** la transacción (la regla por defecto revierte con `RuntimeException`).
- La usan 47 archivos del backend (`grep -rln ApiException`). Es la forma única de comunicar un error de negocio al cliente. Por eso H-19 la registra como «núcleo compartido».

| Campo | Línea | Tipo | Uso |
|---|---|---|---|
| `estado` | 8 | `HttpStatus` (final) | Código HTTP de la respuesta |
| `codigo` | 9 | `String` (final) | Código estable que lee el frontend (p. ej. `ROL_DUPLICADO`) |
| `reintentarEnSegundos` | 10 | `Long` (final, puede ser `null`) | Si no es `null`, cabecera `Retry-After` |
| `motivos` | 23 | `List<String>` (**no** final) | Lista opcional de motivos; solo la usan `PASSWORD_DEBIL` y `FUENTE_INCOMPLETA` |

El mensaje humano se guarda en `Throwable.message` (`super(mensaje)`). `getMessage()` es heredado.

## 1.1 `public ApiException(HttpStatus estado, String codigo, String mensaje)` (líneas 12–14)

- **A.** Constructor público de 3 parámetros. Sin anotaciones.
- **B.** Atajo para el caso habitual sin `Retry-After`.
- **C.** `estado` (cualquier `HttpStatus`), `codigo` (texto estable en mayúsculas por convención; no se valida), `mensaje` (texto en español sin datos internos; no se valida).
- **D.** Una sola línea: `this(estado, codigo, mensaje, null)` delega en el constructor de 4 parámetros con `reintentarEnSegundos = null`.
- **E.** Lo invocan casi todos los servicios. Llama a 1.2.
- **F.** Objeto nuevo; sin efectos.
- **G.** `new ApiException(HttpStatus.CONFLICT, "ROL_DUPLICADO", "Ya existe un rol con ese codigo.")` produce un 409 sin `Retry-After`.
- **H.** Encadenar constructores evita duplicar la asignación de campos.
- **I.** Indirectas: toda prueba que comprueba un código de error (por ejemplo `RolesAuditoriaIT.validaCodigoFormatoDuplicadoReservadoYPermisoDesconocido`).

## 1.2 `public ApiException(HttpStatus estado, String codigo, String mensaje, Long reintentarEnSegundos)` (líneas 16–21)

- **A.** Constructor público de 4 parámetros.
- **B.** Constructor completo, para los errores con espera (429 y 503).
- **C.** `reintentarEnSegundos`: `null` o un número de segundos. No se valida (un negativo llegaría tal cual a la cabecera).
- **D.**
  1. `super(mensaje)`: guarda el mensaje en `Throwable` y captura la traza de pila (coste habitual de crear una excepción).
  2. Asigna los tres campos finales.
- **E.** Lo usan, por ejemplo, `MfaService.demasiados()` (429 con `60L`), `MfaService.reenviar` (429 con `intervaloReenvio + 1`) y `LimitadorLogin` (ver `05_EMISION_ROTACION_Y_LIMITADOR.md`).
- **F.** Sin efectos.
- **G.** `new ApiException(TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "...", 60L)` produce 429 con `Retry-After: 60`.
- **H.** `Long` (objeto) y no `long` para que `null` signifique «sin cabecera».
- **I.** `FuerzaBrutaIT` comprueba los 429 del login.

## 1.3 `public ApiException conMotivos(List<String> motivos)` (líneas 25–28)

- **A.** Método público de instancia; devuelve la misma instancia.
- **B.** Adjunta la lista de motivos con estilo fluido (`throw new ApiException(...).conMotivos(lista)`).
- **C.** `motivos`: cualquier lista, también `null`. Por contrato (Javadoc de `ApiError`) solo contiene **códigos**, nunca la contraseña.
- **D.** Asigna `this.motivos = motivos` y devuelve `this`.
- **E.** Llamadores: `CambioPasswordService` (`PASSWORD_DEBIL`, línea 90) e `integraciones/servicio/FuenteService` (`FUENTE_INCOMPLETA`, línea 110).
- **F.** **Muta** la excepción: el campo no es final. No es un problema porque cada excepción se crea y se lanza en la misma expresión.
- **G.** Una contraseña sin mayúsculas produce `{"codigo":"PASSWORD_DEBIL", ..., "motivos":["MAYUSCULA"]}` (los códigos exactos están en `09_CAMBIO_PASSWORD_E_HISTORIAL.md` §2).
- **H.** Un *setter* fluido evita un tercer constructor.
- **I.** `CambioPasswordIT` comprueba los motivos.

## 1.4 *Getters* (líneas 30–34)

| Método | Línea | Devuelve | Lo lee |
|---|---|---|---|
| `getMotivos()` | 30 | `motivos` (o `null`) | `GlobalExceptionHandler.negocio` |
| `getEstado()` | 32 | `estado` | `GlobalExceptionHandler.negocio`; también `CambioPasswordService` y `PoliticaAutenticacionService` al inspeccionar el código |
| `getCodigo()` | 33 | `codigo` | `GlobalExceptionHandler.negocio`; `CambioPasswordService` (compara con `PASSWORD_ACTUAL_INCORRECTA`) |
| `getReintentarEnSegundos()` | 34 | `reintentarEnSegundos` (o `null`) | `GlobalExceptionHandler.negocio` |

Sin lógica. Pruebas: indirectas.

## 1.5 `public static ApiException credencialesInvalidas()` (líneas 36–38)

- **A.** Fábrica estática pública.
- **B.** Un único 401 para todo fallo de credenciales, de modo que el cliente no pueda distinguir «usuario inexistente» de «contraseña incorrecta» (anti-enumeración).
- **D.** Devuelve `new ApiException(UNAUTHORIZED, "CREDENCIALES_INVALIDAS", "Credenciales invalidas.")`.
- **E.** Llamadores: `AuthService.login` (línea 109) y `EmisorSesion.emitir` (línea 46).
- **F.** Objeto nuevo.
- **G.** Cualquier fallo de login responde exactamente el mismo cuerpo, con `timestamp` y `correlacion` distintos.
- **H.** Centralizar el texto evita que dos llamadores lo escriban distinto y así filtren información.
- **I.** `AuthIT` (casos de credenciales incorrectas).

## 1.6 `public static ApiException noEncontrado(String que)` (líneas 40–42)

- **A.** Fábrica estática pública.
- **B.** El 404 uniforme. Es también el **mecanismo de aislamiento** entre organizaciones: un recurso de otra organización se informa como inexistente.
- **C.** `que`: nombre del recurso en singular («Rol», «Usuario», «Factor», «Permiso», «Desafio»).
- **D.** `new ApiException(NOT_FOUND, "NO_ENCONTRADO", que + " no encontrado.")`.
- **E.** Lo usan los servicios de casi todos los módulos. En Seguridad: `RolAdminService`, `UsuarioAdminService` y `MfaService`.
- **G.** `noEncontrado("Rol")` produce `404 {"codigo":"NO_ENCONTRADO","mensaje":"Rol no encontrado."}`.
- **H.** El texto concuerda en masculino (`"Permiso no encontrado."`). Con un sustantivo femenino quedaría mal concordado; ningún llamador de Seguridad lo hace.
- **I.** `AdminIT.nadiePuedeTocarUsuariosNiRolesDeOtraOrganizacion` y `RolesAuditoriaIT.nadiePuedeVerNiEditarRolesDeOtraOrganizacion`.

## 1.7 Defensa de `ApiException`

- *«¿Por qué no un código de error distinto para cada clase de excepción?»* Porque el código estable viaja como dato (`codigo`) y el frontend lo traduce con i18n. Una jerarquía de clases no añadiría información al cliente.
- *«¿Dónde se convierte en HTTP?»* En `GlobalExceptionHandler.negocio` (§3.1), nunca en el servicio.

---

# 2. `ApiError.java`

## 2.0 El record

```java
public record ApiError(String codigo, String mensaje, Instant timestamp, UUID correlacion,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<String> motivos)
```

| Componente | Tipo | Serialización JSON |
|---|---|---|
| `codigo` | `String` | Siempre |
| `mensaje` | `String` | Siempre |
| `timestamp` | `Instant` | Siempre; Jackson lo escribe como cadena ISO-8601 (configuración por defecto de Spring Boot: `WRITE_DATES_AS_TIMESTAMPS` desactivado; **POR_VERIFICAR** que ninguna propiedad del proyecto lo cambie) |
| `correlacion` | `UUID` | Siempre |
| `motivos` | `List<String>` | **Solo si no es `null`**, por `@JsonInclude(NON_NULL)` sobre el componente |

**Precisión importante sobre `correlacion`.** Es un `UUID.randomUUID()` **nuevo por respuesta de error**. No es un identificador de la petición ni coincide con `eventos_auditoria.correlacion_id`. Solo sirve para enlazar la respuesta 500 con la línea de log de `GlobalExceptionHandler.inesperado` (§3.5).

**Métodos implícitos:** constructor canónico, 5 accesores (`codigo()`, `mensaje()`, `timestamp()`, `correlacion()`, `motivos()`), `equals`, `hashCode` y `toString`. Jackson serializa a partir de los accesores. `toString` no se redefine: no contiene secretos.

## 2.1 `public static ApiError de(String codigo, String mensaje)` (líneas 13–15)

- **A.** Fábrica estática.
- **B.** Error sin motivos.
- **D.** `new ApiError(codigo, mensaje, Instant.now(), UUID.randomUUID(), null)`.
- **E.** Lo llaman los manejadores de §3 (excepto `negocio`, que usa 2.2) y `SecurityConfig.escribir` **no** (esa escribe JSON a mano: H-10).
- **F.** Lee el reloj y el generador aleatorio.
- **I.** `FugasDeSecretosTest.elErrorInesperadoNoRegistraElMensajeDeLaExcepcionNiLaDevuelveAlCliente`.

## 2.2 `public static ApiError de(String codigo, String mensaje, List<String> motivos)` (líneas 17–19)

- Igual que 2.1, pero con `motivos`. Con `motivos == null` el JSON es idéntico al de 2.1.
- Llamador único: `GlobalExceptionHandler.negocio`.

**Defensa.** *«¿Por qué un record?»* Es inmutable y Jackson 3 (`tools.jackson`, el que usa Spring Boot 4) serializa records sin configuración adicional.

---

# 3. `GlobalExceptionHandler.java`

## 3.0 La clase

```java
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler
```

- `@RestControllerAdvice` = `@ControllerAdvice` + `@ResponseBody`: Spring MVC consulta esta clase cuando un **controlador** (o la conversión de argumentos de MVC) lanza una excepción, y escribe el valor devuelto como JSON.
- **Límite de alcance.** Solo actúa sobre excepciones ocurridas **dentro de `DispatcherServlet`**. Los errores de la cadena de filtros de Spring Security (401 por sesión ausente o 403 por CSRF) **no** pasan por aquí: los escribe `SecurityConfig.escribir` (`01_SECURITYCONFIG_FILTRO_Y_CSRF.md`).
- **Matiz de `AccessDeniedException`.** Un `@PreAuthorize` denegado lanza `AccessDeniedException` desde el *proxy* del controlador, ya dentro de MVC. Por eso lo captura **este** manejador (§3.3), no el `AccessDeniedHandler` de la cadena de filtros.
- `ResponseEntityExceptionHandler` (de Spring) ya trae manejadores para las excepciones estándar de MVC: JSON ilegible, método no permitido, tipo de contenido no soportado, recurso estático inexistente y otras. La clase **redefine** tres de sus métodos para imponer el formato `ApiError`.
- Constructor: el implícito por defecto (`javap` lo muestra; no está en el fuente).
- `log` (línea 24): `Logger` de SLF4J.

**Orden de resolución.** Con varios `@ExceptionHandler` aplicables, Spring elige el de la clase más cercana en la jerarquía de la excepción (`ExceptionDepthComparator`). Así, una `ApiException` va a `negocio` y no a `inesperado(Exception)`.

## 3.1 `ResponseEntity<ApiError> negocio(ApiException e)` (líneas 26–31)

- **A.** `@ExceptionHandler(ApiException.class)`, visibilidad de paquete (Spring lo invoca por reflexión).
- **B.** Convierte la excepción de negocio en la respuesta HTTP.
- **C.** `e`: la excepción lanzada por un servicio.
- **D.**
  1. `ResponseEntity.status(e.getEstado())`: constructor de respuesta con el estado elegido por el servicio.
  2. `if (e.getReintentarEnSegundos() != null)`: añade la cabecera `Retry-After` con el número como texto. La variable `r` se reasigna porque `header(...)` devuelve el *builder*.
  3. `r.body(ApiError.de(codigo, mensaje, motivos))`.
- **E.** Llamado por Spring MVC. Llama a los *getters* de `ApiException` y a `ApiError.de` (2.2).
- **F.** Respuesta con el estado, la cabecera opcional y el cuerpo. El mensaje **sí** se devuelve: por contrato, el mensaje de una `ApiException` es seguro.
- **G.** `MfaService.demasiados()` produce `429`, `Retry-After: 60` y `{"codigo":"DEMASIADOS_INTENTOS",...}`.
- **H.** Un solo punto de conversión mantiene el formato uniforme en todos los módulos.
- **I.** Indirectas en todas las IT que esperan un código de error.

## 3.2 `protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException e, HttpHeaders headers, HttpStatusCode status, WebRequest request)` (líneas 34–39)

- **A.** `@Override` del método de `ResponseEntityExceptionHandler`.
- **B.** Un archivo mayor que el límite *multipart* del contenedor (`spring.servlet.multipart.max-file-size`) devuelve `413` con un código estable.
- **D.** `new ResponseEntity<>(ApiError.de("ARCHIVO_DEMASIADO_GRANDE", ...), headers, HttpStatus.CONTENT_TOO_LARGE)`. Descarta el `status` recibido y fija 413 explícitamente.
- **E.** Afecta a la subida de evidencias y del logotipo (módulos `evidencias` y `organizaciones`), que validan además su propio tope funcional.
- **G.** Subir un archivo mayor que el límite produce `413 {"codigo":"ARCHIVO_DEMASIADO_GRANDE",...}`.
- **I.** **POR_VERIFICAR**: no se localizó en `seguridad/` una prueba específica. Puede existir en los módulos de evidencias u organizaciones (no revisados en este lote).

## 3.3 `ResponseEntity<ApiError> denegado(AccessDeniedException e)` (líneas 41–45)

- **A.** `@ExceptionHandler(AccessDeniedException.class)`.
- **B.** `@PreAuthorize` denegado produce `403 ACCESO_DENEGADO`.
- **D.** `ResponseEntity.status(FORBIDDEN).body(ApiError.de("ACCESO_DENEGADO", "No tiene permiso para esta operacion."))`.
- **G.** Un usuario sin `PERM_AUDITORIA_LEER` que pide `GET /api/admin/auditoria` recibe 403.
- **H.** Sin este manejador, la excepción caería en `inesperado` y daría 500.
- **I.** `AdminIT.permisoFaltanteDa403YPermisoPresenteDa200`, `RolesAuditoriaIT.auditoriaExigeElPermisoAuditoriaLeer`.

## 3.4 `ResponseEntity<ApiError> tipoInvalido(MethodArgumentTypeMismatchException e)` (líneas 47–50)

- **A.** `@ExceptionHandler(MethodArgumentTypeMismatchException.class)`.
- **B.** Un parámetro de ruta o de consulta que no se puede convertir (un `{id}` que no es UUID) produce 400.
- **D.** `badRequest().body(ApiError.de("SOLICITUD_INVALIDA", "Parametro invalido: " + e.getName()))`. Devuelve **el nombre** del parámetro, nunca el valor recibido.
- **G.** `PATCH /api/admin/usuarios/abc/estado` produce `400 "Parametro invalido: id"`.
- **I.** `AdminIT.identificadorNoUuidEnLaRutaDa400`.

## 3.5 `ResponseEntity<ApiError> conflicto(Exception e)` (líneas 52–56)

- **A.** `@ExceptionHandler({ ObjectOptimisticLockingFailureException.class, DataIntegrityViolationException.class })`.
- **B.** Dos situaciones de concurrencia o integridad producen 409:
  - versión optimista obsoleta (`@Version` de `Usuario`, `PoliticaAutenticacion` y otras entidades);
  - violación de una restricción de PostgreSQL (`UNIQUE`, `CHECK`, `FOREIGN KEY`).
- **D.** Respuesta fija `409 CONFLICTO` con un mensaje genérico. No se registra en el log ni se devuelve el detalle (contendría SQL).
- **G.** Dos `POST /api/admin/roles` simultáneos con el mismo código: el segundo viola `ux_roles_codigo_vigente` y recibe `409 CONFLICTO` (si la comprobación previa de `RolAdminService.crear` no lo detectó antes con `ROL_DUPLICADO`).
- **H.** El índice único es la garantía final; el código `ROL_DUPLICADO` es la respuesta amable del caso normal.
- **I.** `SesionConcurrenciaIT` cubre carreras de sesión; un 409 por `DataIntegrityViolationException` concreto **no** se localizó en las pruebas de Seguridad (POR_VERIFICAR).
- **Límite.** También convierte en 409 los fallos de `CHECK` causados por un **defecto del código** (no por el cliente), que quedan sin registrar en el log. Ver la observación O-5.1 al final.

## 3.6 `ResponseEntity<ApiError> inesperado(Exception e)` (líneas 58–65)

- **A.** `@ExceptionHandler(Exception.class)`: la red de seguridad final.
- **B.** Cualquier excepción no tratada produce 500 sin filtrar datos internos.
- **D.**
  1. Crea `error = ApiError.de("ERROR_INTERNO", "Error interno.")`.
  2. Comentario (línea 61): no se registra el mensaje ni la traza completa, porque pueden contener valores de la petición (correo, claves) o fragmentos de SQL.
  3. `donde`: el primer elemento de la traza (clase, método y línea donde nació la excepción), o `null` si la traza está vacía.
  4. `log.error("Error no controlado correlacion={} tipo={} en={}", error.correlacion(), e.getClass().getName(), donde)`.
  5. Devuelve 500 con `error`.
- **E.** Llamado por MVC. Usa `ApiError.de` y el log.
- **F.** Una línea de log de nivel ERROR y la respuesta 500. El `correlacion` del cuerpo coincide con el del log: el operador busca ese UUID.
- **G.** Una `IllegalArgumentException("Detalle de auditoria demasiado largo")` lanzada por `AuditoriaService.registrarDetalle` produce `500 ERROR_INTERNO`; el log contiene el tipo y la línea, **no** el mensaje.
- **H.** Compromiso: se pierde el mensaje para depurar a cambio de no filtrar datos. El primer marco de la traza suele bastar para localizar el fallo.
- **I.** `FugasDeSecretosTest.elErrorInesperadoNoRegistraElMensajeDeLaExcepcionNiLaDevuelveAlCliente`.

## 3.7 `protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e, HttpHeaders headers, HttpStatusCode status, WebRequest request)` (líneas 68–76)

- **A.** `@Override`. Javadoc: «Solo nombres de campo: nunca el valor rechazado (podría ser una contraseña)».
- **B.** Un `@Valid @RequestBody` que no cumple Bean Validation produce `400 VALIDACION_FALLIDA`.
- **D.**
  1. `campos`: los nombres (`getField()`) de los errores de campo, sin repetir (`distinct`).
  2. `globales`: los mensajes por defecto de los errores **de objeto** (no de campo). En Seguridad el único es `@AssertTrue isIdentificadorUnico` de `LoginRequest`: su mensaje está fijado en la anotación (ver `03_DTOS_AUTENTICACION.md` §4.3).

     **Matiz.** `@AssertTrue` sobre un método `isX()` lo trata Hibernate Validator como una **propiedad** (`identificadorUnico`), así que normalmente aparece en `campos`, no en `globales`. Cuál de las dos listas lo contiene queda POR_VERIFICAR (ya registrado en el índice como «texto exacto del 400 de `isIdentificadorUnico`»).
  3. `detalle = "Solicitud invalida."` más ` Campos: a, b.` si hay campos, más los mensajes globales.
  4. `badRequest().body(ApiError.de("VALIDACION_FALLIDA", detalle))`.
- **G.** `POST /api/admin/usuarios` con correo inválido y sin nombre produce `400 "Solicitud invalida. Campos: correo, nombre."`.
- **H.** El valor rechazado nunca sale: aunque el campo sea `password`, solo viaja su nombre.
- **I.** `AdminIT.crearUsuarioValidaEntradas`, `web/LoginRequestValidationTest`.

## 3.8 `protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request)` (líneas 80–85)

- **A.** `@Override` del embudo común de `ResponseEntityExceptionHandler`: todos sus manejadores estándar terminan aquí.
- **B.** Las excepciones estándar de MVC conservan su estado HTTP, pero con el formato `ApiError`.
- **D.**
  1. `codigo = 404 ? "NO_ENCONTRADO" : "SOLICITUD_INVALIDA"`.
  2. Mensaje: `"Recurso no encontrado."` o `"Solicitud invalida."`.
  3. `new ResponseEntity<>(ApiError.de(...), headers, status)`: **descarta** el `body` que preparó Spring (un `ProblemDetail`) y conserva las cabeceras y el estado.
- **G.**
  - Un JSON mal formado produce `400 SOLICITUD_INVALIDA`.
  - `DELETE` sobre una ruta que solo admite `GET` produce `405` con `codigo = SOLICITUD_INVALIDA` y la cabecera `Allow`.
  - Una ruta inexistente produce `404 NO_ENCONTRADO`.
- **H.** El cliente siempre recibe el mismo esquema JSON.
- **Límite (O-5.2).** Para las excepciones estándar que Spring clasifica como 5xx (por ejemplo `HttpMessageNotWritableException`, 500, o `AsyncRequestTimeoutException`, 503) el código sale `SOLICITUD_INVALIDA` aunque el estado sea 5xx, y no se escribe en el log. Además, Spring comprueba en su versión de este método si la respuesta ya está confirmada (`isCommitted`); esta redefinición no lo hace. Ambos puntos se dedujeron de la lectura; **no** se reprodujeron.
- **I.** Indirectas. No se localizó una prueba del 405.

## 3.9 Defensa de `GlobalExceptionHandler`

- *«¿Qué ve el cliente ante un error inesperado?»* `{"codigo":"ERROR_INTERNO","mensaje":"Error interno.","timestamp":...,"correlacion":...}`. Ni traza, ni SQL, ni el mensaje.
- *«¿Y cómo se diagnostica?»* Con el `correlacion` del cuerpo se busca la línea `Error no controlado correlacion=...` del log, que da el tipo y la línea de origen.
- *«¿Por qué un 409 genérico ante un `UNIQUE`?»* Para no revelar nombres de restricciones ni columnas; el caso normal ya tiene un código específico calculado antes de escribir.

---

# 4. `AuditoriaService.java`

## 4.0 La clase y sus campos

`@Service public class AuditoriaService`. Escribe en `eventos_auditoria`, tabla **solo de inserción**: el disparador `trg_proteger_auditoria` (`BEFORE DELETE OR UPDATE ... EXECUTE FUNCTION fn_impedir_modificacion_historial()`) lanza `La tabla eventos_auditoria conserva registros historicos: no se permite UPDATE|DELETE`.

| Campo | Línea | Uso |
|---|---|---|
| `log` | 18 | Log de respaldo cuando la auditoría no se persiste |
| `repo` | 20 | `EventoAuditoriaRepository` (`save`, `saveAndFlush`) |
| `nuevaTx` | 21 | `TransactionTemplate` con `PROPAGATION_REQUIRES_NEW` |
| `DETALLE` | 59 | `tools.jackson.databind.json.JsonMapper` (Jackson 3) estático, para `registrarDetalle` |
| `CODIGO` | 60 | Patrón `[A-Za-z0-9_:. -]{1,120}` para `registrarCambio` |

**Cuatro formas de auditar** (la elección depende de la transacción del llamador):

| Método | Transacción | Si falla | Contenido de `despues` |
|---|---|---|---|
| `registrar` | **Propia** (`REQUIRES_NEW`) | Se registra en el log y **no** se propaga | `{"motivo":"..."}` o `null` |
| `registrarAtomico` | La del llamador | Se propaga y **revierte todo** | `{"motivo":"..."}` o `null` |
| `registrarDetalle` | La del llamador (con `flush`) | Se propaga | Objeto JSON de pares clave-valor |
| `registrarCambio` | La del llamador | Se propaga | `{"ref":...,"agregados":[...],"retirados":[...]}` |

Llamadores (búsqueda `grep` en `backend/src/main/java`):
- `registrar`: 11 archivos (`AuthService`, `EmisorSesion`, `CambioPasswordService`, `PoliticaAutenticacionService`, `RolAdminService`, `UsuarioAdminService`, `MfaService`, `AgenteService`, `AutenticadorColector`, `VerificacionGatewayService`, `WazuhPullService`).
- `registrarAtomico`: 12 (entre ellos `IncidenteService`, `RiesgoService`, `EvidenciaService`, `FuenteService`, `BootstrapService` y `UsuarioAdminService`).
- `registrarDetalle`: 9 (`SenalService`, `OrdenCorreoService`, `ContenidoCorreoService`, `IaService`, `ChatService`, `NotificacionService` y otros).
- `registrarCambio`: 3 (`RolAdminService`, `UsuarioAdminService`, `PoliticaAutenticacionService`).

## 4.1 Constructor (líneas 23–27)

- **A.** `public AuditoriaService(EventoAuditoriaRepository repo, PlatformTransactionManager tm)`.
- **B/D.** Guarda el repositorio y crea un `TransactionTemplate` sobre el gestor de transacciones de JPA, con `setPropagationBehavior(PROPAGATION_REQUIRES_NEW)`.
- **E.** Spring inyecta ambos argumentos.
- **H.** Una plantilla programática y no `@Transactional(propagation = REQUIRES_NEW)` porque esa anotación no se aplicaría si `registrar` se llamara desde la misma clase (el *proxy* no intercepta autollamadas). Con la plantilla, el comportamiento no depende del *proxy*.

## 4.2 `public void registrar(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String motivo)` (líneas 33–39)

- **A.** Público, sin anotaciones.
- **B.** Auditoría de **eventos de seguridad** que deben sobrevivir aunque la operación principal falle (login fallido, escalada denegada, fallos de MFA).
- **C.**
  - `organizacionId` (obligatorio por la columna `NOT NULL`);
  - `actorId` (`null` = sistema o anónimo);
  - `accion` (texto en mayúsculas; `CHECK` de no vacío; máximo 100);
  - `entidad` (minúsculas por convención; máximo 80);
  - `entidadId` (opcional);
  - `motivo` (opcional; debe cumplir `json()`, §4.9).
- **D.**
  1. `nuevaTx.executeWithoutResult(s -> guardar(...))`: **suspende** la transacción del llamador (si la hay), abre otra con **otra conexión** del *pool*, inserta y confirma.
  2. `catch (RuntimeException e)`: cualquier fallo (motivo no permitido, FK inexistente, base caída) se registra con `registrarFalloEnLog` y **no** se propaga.
- **E.** Llama a `guardar` (§4.10) y, si falla, a `registrarFalloEnLog` (§4.8).
- **F.**
  - Una fila nueva en `eventos_auditoria`, confirmada aunque después el llamador revierta.
  - Ocupa temporalmente una **segunda conexión** del *pool* mientras la primera sigue abierta (observación O-5.3).
- **G.**
  - `RolAdminService.exigirTecho` registra `ESCALADA_DENEGADA` y después lanza 403: la petición se revierte, pero el evento queda.
  - Con `motivo = "a\"b"` la inserción no ocurre y el log dice `AUDITORIA_NO_PERSISTIDA ... causa=IllegalArgumentException`.
- **H.** Una auditoría de seguridad que dependiera del éxito de la operación desaparecería justo en los casos que más interesan (los rechazos).
- **Bloqueos.** La inserción comprueba las FK `(organizacion_id)` → `organizaciones` y `(organizacion_id, actor_id)` → `usuarios`. PostgreSQL toma un bloqueo `FOR KEY SHARE` sobre esas filas referenciadas.
  - Si el llamador tiene esas filas bloqueadas con `FOR UPDATE`, la transacción nueva esperaría al llamador, que a su vez espera a la nueva: **autobloqueo** sin detección (son dos conexiones de un mismo hilo Java).
  - `UsuarioAdminService.cambiarEstado` bloquea la organización (`OrganizacionRepository.bloquear`, `PESSIMISTIC_WRITE`) y, en el caso del no administrador, llama a `prohibido`, que usa este método. Las pruebas `PoliticaPrivilegiosIT.gestorNoPuedeAlterarNiDesactivarAUnAdministrador` recorren ese camino y, según el último informe del 2026-11-18, la suite de integración terminó 445/0.
  - Esto es **coherente** con que Hibernate traduzca `PESSIMISTIC_WRITE` en PostgreSQL a `FOR NO KEY UPDATE`, que **no** entra en conflicto con `FOR KEY SHARE`. **POR_VERIFICAR** con el SQL real (`spring.jpa.show-sql`). Se registra como observación O-5.4: si el dialecto cambiara a `FOR UPDATE`, ese camino se bloquearía.
- **I.** `AuditoriaServiceTest` (2 pruebas sobre `json`), `AuditoriaBootstrapIT.auditoriaRechazaMotivosQueNoSonLiteralesInternos`, `FuerzaBrutaIT` (eventos que sobreviven al rechazo).

## 4.3 `public void registrarAtomico(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String motivo)` (líneas 42–44)

- **A.** Público.
- **B.** Auditoría de **operaciones administrativas**, que deben existir solo si la operación se confirma: «o ambas cosas o ninguna».
- **D.** Llama directamente a `guardar(...)`: sin transacción propia y sin `try`.
- **E.** Si no hay transacción activa en el llamador, `repo.save` abre y confirma una propia (comportamiento de `SimpleJpaRepository.save`, que es `@Transactional`).
- **F.** La inserción queda pendiente en el contexto de persistencia y se envía en el `flush`, como tarde en el `commit`. Un motivo inválido lanza `IllegalArgumentException`, que revierte la operación (y da 500 por `inesperado`).
- **G.** `UsuarioAdminService.cambiarEstado` registra `USUARIO_DESACTIVADO` con `SESIONES_REVOCADAS:2`. Si el `commit` fallara, no quedaría ni el cambio ni el evento.
- **H.** Un evento «usuario desactivado» sin la desactivación real sería falso.
- **I.** `AdminIT.operacionesAdministrativasQuedanAuditadas`.

## 4.4 `public void registrarDetalle(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, Map<String, String> campos)` (líneas 50–57)

- **A.** Público. Javadoc: el detalle se construye con un serializador JSON, no concatenando texto; admite texto libre acotado.
- **B.** Eventos con datos de contexto variables y a veces libres (por ejemplo el motivo escrito por un analista al descartar una señal).
- **C.** `campos`: mapa de texto a texto; los valores pueden ser `null`. **Las claves no se validan**: son literales del código del llamador.
- **D.**
  1. `obj = DETALLE.createObjectNode()`.
  2. Por cada par: si `v.length() > 1000`, `IllegalArgumentException`; si no, `obj.put(k, v)`. Jackson escapa comillas, barras y caracteres de control.
  3. `repo.saveAndFlush(new EventoAuditoria(..., DETALLE.writeValueAsString(obj), UUID.randomUUID()))`.
- **E.** Lo usan sobre todo los módulos de señales, correo, IA y notificaciones.
- **F.** Inserción con `flush` inmediato. Comentario (línea 56): «el historial se lee por JDBC en la misma transacción»; sin el `flush`, una consulta JDBC posterior no vería el evento que Hibernate aún no envió.
- **G.** `registrarDetalle(org, actor, "SENAL_DESCARTADA", "senal", id, Map.of("motivo", "Prueba \"interna\""))` produce `despues = {"motivo":"Prueba \"interna\""}`, bien escapado.
- **H.** Ante texto libre, la serialización con Jackson es la única defensa correcta contra la inyección JSON. Por eso existe junto a `json()`, que solo admite literales.
- **I.** Las pruebas están en los módulos llamadores (por ejemplo `NotificacionesIT`); no hay una prueba unitaria de `registrarDetalle` en `seguridad/`.

## 4.5 `public void registrarCambio(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String referencia, Collection<String> agregados, Collection<String> retirados)` (líneas 66–70)

- **A.** Público.
- **B.** Cambios de roles o permisos con su diferencia: qué se agregó y qué se retiró.
- **C.**
  - `referencia`: código del rol o literal (`"alta"`, `"asignacion"`, `"politica"`);
  - `agregados` y `retirados`: colecciones de códigos. **No pueden ser `null`**: `lista()` llamaría a `stream()` y lanzaría `NullPointerException`. Todos los llamadores pasan `Set.of()` o `List.of()` cuando no hay elementos.
- **D.**
  1. Construye el texto concatenando `{"ref":"` + `seguro(referencia)` + `","agregados":` + `lista(agregados)` + `,"retirados":` + `lista(retirados)` + `}`.
  2. `repo.save(new EventoAuditoria(...))`.
- **E.** Llama a `seguro` (§4.6) y `lista` (§4.7).
- **F.** Inserción en la transacción del llamador (sin `flush`).
- **G.** `RolAdminService.reemplazarPermisos` produce `{"ref":"OPERADOR","agregados":["INCIDENTES_LEER"],"retirados":["RIESGOS_LEER"]}`.
- **H.** Concatenar es seguro **solo** porque cada valor pasa por la lista blanca `CODIGO`, que excluye comillas y barras invertidas.
- **I.** `RolesAuditoriaIT.adminCreaConsultaYEditaUnRolDeSuOrganizacion` (comprueba el evento del rol).

## 4.6 `private static String seguro(String v)` (líneas 72–75)

- **D.** Si `v == null` o no cumple `[A-Za-z0-9_:. -]{1,120}`, lanza `IllegalArgumentException("Valor de auditoria no permitido")`; si lo cumple, devuelve `v` sin cambios.
- **H.** La lista blanca garantiza que el valor no puede cerrar la cadena JSON.
- **G.** `seguro("ROL_X")` devuelve `"ROL_X"`; `seguro("a\"b")` lanza la excepción.

## 4.7 `private static String lista(Collection<String> valores)` (líneas 77–79)

- **D.** `valores.stream().sorted()` (orden natural, para que el JSON sea determinista) → `map(v -> "\"" + seguro(v) + "\"")` → `joining(",", "[", "]")`.
- **G.** `{"B","A"}` produce `["A","B"]`; una colección vacía produce `[]`.
- **H.** Ordenar hace comparables dos eventos con los mismos elementos, aunque el conjunto (`HashSet`) los entregue en otro orden.

## 4.8 `private static void registrarFalloEnLog(UUID org, UUID actor, String accion, UUID entidadId, RuntimeException e)` (líneas 82–85)

- **D.** `log.error("AUDITORIA_NO_PERSISTIDA accion={} org={} actor={} entidadId={} causa={}", ..., e.getClass().getSimpleName())`.
- **F.** Solo una línea de log. No incluye el motivo ni el mensaje de la excepción (podría contener SQL).
- **H.** Deja una huella mínima con la que reconstruir el evento perdido.

## 4.9 `static String json(String motivo)` (líneas 92–98)

- **A.** Estático, de visibilidad de paquete (la prueba unitaria lo invoca directamente).
- **B.** Convierte el motivo literal en `{"motivo":"..."}`.
- **D.**
  1. `motivo == null` devuelve `null` (la columna `despues` queda `NULL`).
  2. Si no cumple `[A-Za-z0-9_,:. -]{1,300}`, lanza `IllegalArgumentException("Motivo de auditoria no permitido")`.
  3. Devuelve `"{\"motivo\":\"" + motivo + "\"}"`.
- **G.**
  - `json("SESIONES_REVOCADAS:2")` devuelve `{"motivo":"SESIONES_REVOCADAS:2"}`.
  - `json("FACTORES_REVOCADOS:1,SESIONES_REVOCADAS:0")` es válido (la coma está permitida aquí, no en `CODIGO`).
  - `json("x\"}")` lanza la excepción.
- **H.** La regex es la defensa: sin comillas, llaves ni barras invertidas no hay forma de romper el JSON. Se usa `String.matches`, que compila el patrón en cada llamada (coste menor).
- **I.** `AuditoriaServiceTest.construyeJsonSoloConLiteralesPermitidos` y `rechazaCualquierCosaQuePermitaInyectarJson`.

## 4.10 `private void guardar(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String motivo)` (líneas 87–89)

- **D.** `repo.save(new EventoAuditoria(organizacionId, actorId, accion, entidad, entidadId, json(motivo), UUID.randomUUID()))`.
- **F.** `correlacion_id` es un UUID **aleatorio por evento**: no agrupa eventos de una misma petición.
- **E.** Llamado por `registrar` (dentro de `nuevaTx`) y por `registrarAtomico`.

## 4.11 Defensa de `AuditoriaService`

- *«¿Se puede borrar un evento?»* No desde la aplicación (no hay método) ni desde SQL: el disparador lo impide (`AuditoriaBootstrapIT.eventoDeAuditoriaNoSePuedeModificarNiEliminar`).
- *«¿Qué pasa si la base de auditoría falla durante un login?»* `registrar` traga el error y deja una línea `AUDITORIA_NO_PERSISTIDA`; el login sigue su curso. Es una decisión consciente de disponibilidad.
- *«¿Por qué dos estilos de JSON?»* Los literales internos se validan con una regex (barato y suficiente); el texto libre se serializa con Jackson.

---

# 5. `AuditoriaConsultaService.java`

## 5.0 La clase

`@Service`. Javadoc: consulta de solo lectura; la organización sale siempre del principal; los filtros se validan con listas blancas y viajan como parámetros enlazados.

| Constante o campo | Línea | Valor |
|---|---|---|
| `TAMANO_MAXIMO` | 28 | `100` |
| `ACCION` | 29 | `[A-Z][A-Z0-9_]{0,99}` |
| `ENTIDAD` | 30 | `[a-z][a-z0-9_]{0,79}` |
| `jdbc` | 32 | `NamedParameterJdbcTemplate` |

**Constructor (34–36):** guarda `jdbc`. Sin lógica.

## 5.1 `@Transactional(readOnly = true) public PaginaResponse<AuditoriaResponse> consultar(UsuarioAutenticado actor, Integer pagina, Integer tamano, String accion, String entidad, UUID actorId, UUID entidadId, String desde, String hasta)` (líneas 38–72)

- **A.** Público y transaccional de solo lectura. Lo llama `AdminController.auditoria` (`GET /api/admin/auditoria`, `PERM_AUDITORIA_LEER`).
- **B.** Historial paginado y filtrado de la organización del actor, con la identidad legible del actor.
- **C.**

| Parámetro | Origen | Valores válidos | Inválido |
|---|---|---|---|
| `actor` | Sesión (`@AuthenticationPrincipal`) | — | — |
| `pagina` | `?pagina=` | `null` (=0) o 0–100 000 | 400 `FILTRO_INVALIDO` |
| `tamano` | `?tamano=` | `null` (=20) o 1–100 | 400 |
| `accion` | `?accion=` | `null` o `ACCION` | 400 `Filtro invalido: accion.` |
| `entidad` | `?entidad=` | `null` o `ENTIDAD` | 400 |
| `actorId`, `entidadId` | `?actorId=`, `?entidadId=` | UUID | Un no-UUID da 400 `SOLICITUD_INVALIDA` en `tipoInvalido`, antes de llegar al servicio |
| `desde`, `hasta` | `?desde=`, `?hasta=` | `null`, vacío o un instante ISO-8601 con zona (`Instant.parse`) | 400; también si `desde > hasta` |

- **D.**
  1. Líneas 41–45: valores por defecto y rangos.
  2. Líneas 46–50: listas blancas y fechas (`instante`, §5.3).
  3. Línea 52: `p` contiene `org = actor.organizacionId()`. **La organización no es un parámetro del cliente.**
  4. Líneas 53–59: construye `where` añadiendo **solo nombres de columna fijos** y marcadores `:nombre`. Los valores viajan en `p`. Las fechas se convierten a `java.sql.Timestamp`.
  5. Línea 61: `SELECT count(*) FROM eventos_auditoria e` + `where`, para el total.
  6. Líneas 62–63: `lim = tam` y `off = (long) pag * tam`. El `long` evita un desbordamiento de `int` (100 000 × 100 = 10⁷ cabe en `int`, pero el *cast* lo deja explícito).
  7. Líneas 65–70: la consulta de datos:
     ```sql
     SELECT e.id, e.actor_id, e.accion, e.entidad, e.entidad_id, e.despues::text AS detalle, e.creado_at, e.correlacion_id,
            u.nombre AS u_nombre, u.correo AS u_correo, u.activo AS u_activo, u.deleted_at AS u_eliminado
       FROM eventos_auditoria e
       LEFT JOIN usuarios u ON u.organizacion_id = e.organizacion_id AND u.id = e.actor_id
      WHERE e.organizacion_id = :org [AND ...]
      ORDER BY e.creado_at DESC, e.id LIMIT :lim OFFSET :off
     ```
     - El `LEFT JOIN` por la **clave compuesta** `(organizacion_id, id)` impide resolver un actor de otra organización, aunque el UUID coincidiera.
     - `despues::text` entrega el JSONB como texto (el cliente lo recibe como cadena).
     - `ORDER BY ... e.id` desempata los eventos con la misma marca de tiempo, lo que hace estable la paginación.
     - Una sola consulta evita el problema N+1.
  8. Línea 71: `new PaginaResponse<>(filas, pag, tam, total == null ? 0 : total)`.
- **E.** Llama a `instante`, `invalido` y `fila`. JDBC directo sobre `eventos_auditoria` y `usuarios`.
- **F.** Sin escrituras. Dos consultas en la misma transacción de solo lectura. Con `READ COMMITTED` (el nivel por defecto de PostgreSQL), un evento insertado entre ambas puede hacer que `total` y `contenido` no cuadren por uno: es inofensivo.
- **G.**
  - `?accion=ROL_CREADO&tamano=5` produce como mucho 5 filas de esa acción.
  - `?accion=rol' OR 1=1` produce 400 (no cumple `ACCION`); nunca llega al SQL.
  - `?desde=2026-11-07` (sin hora) produce 400, porque `Instant.parse` exige el instante completo.
- **H.** Listas blancas **y** parámetros enlazados: doble defensa contra la inyección SQL. JDBC en lugar de JPA, porque el *join* con `usuarios` y la proyección son más simples en SQL.
- **Rendimiento (O-5.5).** El único índice útil es `ix_auditoria_entidad (organizacion_id, entidad, entidad_id, creado_at DESC)`. Sin filtro de entidad, la consulta usa como mucho su primera columna y ordena todos los eventos de la organización. Además, `OFFSET` alto obliga a recorrer y descartar las filas anteriores. Sin `EXPLAIN` sobre datos reales: **POR_VERIFICAR**. Volumen de una MYPE: bajo.
- **I.** `RolesAuditoriaIT`:
  - `auditoriaSoloMuestraEventosDeLaPropiaOrganizacionConPaginacionYFiltros`;
  - `auditoriaResuelveIdentidadLegibleDelActorSinCruzarOrganizacionesNiInventarDatos`;
  - `auditoriaRechazaFiltrosInvalidosEInyeccion`;
  - `auditoriaAceptaRangoDeFechasValido`.

## 5.2 `private static AuditoriaResponse fila(ResultSet rs) throws SQLException` (líneas 74–94)

- **B.** Convierte una fila en el DTO, clasificando al actor.
- **D.**
  1. Lee `actor_id` y `accion`.
  2. Sin actor (`actorId == null`): `tipo = "INTEGRACION"` si la acción empieza por `INGESTA_`; si no, `"SISTEMA"`. `estado`, `nombre` y `correo` quedan `null`.
  3. Con actor: `tipo = "USUARIO"`, se leen nombre y correo y:
     - `u_nombre == null`: `estado = "NO_DISPONIBLE"`. El `LEFT JOIN` no encontró al usuario; comentario: «no se inventa nada».
     - `u_eliminado != null`: `"ELIMINADO"`;
     - si no, `"ACTIVO"` o `"INACTIVO"` según `u_activo`.
  4. Construye `AuditoriaResponse` con 12 valores; `creado_at` pasa a `Instant`.
- **G.** Un evento del *bootstrap* (`actor_id NULL`, `accion = BOOTSTRAP`) se clasifica como `actorTipo = SISTEMA`; uno de `AutenticadorColector` (`INGESTA_...`), como `INTEGRACION`.
- **Límite.** Por la FK `(organizacion_id, actor_id) → usuarios ... ON DELETE RESTRICT`, un actor no puede desaparecer físicamente. `NO_DISPONIBLE` es una defensa ante datos anómalos, no un caso esperado.
- **H.** Clasificar en el servidor evita que el frontend deduzca nada a partir del UUID.

## 5.3 `private static Instant instante(String valor, String campo)` (líneas 96–103)

- **D.** `null` o en blanco devuelve `null`; si no, `Instant.parse(valor.trim())`. Ante `DateTimeParseException`, lanza `invalido(campo + " debe ser un instante ISO-8601 (ej. 2026-11-07T00:00:00Z)")`.
- **G.** `"2026-11-07T00:00:00Z"` es válido; `"2026-11-07T00:00:00-04:00"` también lo es (con Java 21, `Instant.parse` acepta desplazamientos); `"07/11/2026"` produce 400.

## 5.4 `private static ApiException invalido(String detalle)` (líneas 105–107)

- **D.** `new ApiException(BAD_REQUEST, "FILTRO_INVALIDO", "Filtro invalido: " + detalle + ".")`.
- **H.** El detalle nombra el filtro, nunca el valor recibido.

## 5.5 Defensa

*«¿Puede un administrador ver la auditoría de otra empresa?»* No. `:org` sale de la sesión; ningún parámetro del cliente lo sustituye; y el *join* usa la clave compuesta.

---

# 6. `EventoAuditoria.java`

## 6.0 La entidad

`@Entity @Table(name = "eventos_auditoria")`. Javadoc: solo de inserción; por eso todas las columnas son `updatable = false`.

| Campo | Columna | Mapeo | Restricción en BD |
|---|---|---|---|
| `id` | `id` | `@Id @GeneratedValue(strategy = UUID)`: Hibernate genera el UUID en Java | PK |
| `organizacionId` | `organizacion_id` | `nullable = false` | FK → `organizaciones` |
| `actorId` | `actor_id` | Opcional | FK compuesta → `usuarios(organizacion_id, id)` |
| `accion` | `accion` | `length = 100`, obligatorio | `CHECK btrim <> ''` |
| `entidad` | `entidad` | `length = 80`, obligatorio | `CHECK btrim <> ''` |
| `entidadId` | `entidad_id` | Opcional | Sin FK (polimórfica: puede apuntar a cualquier tabla) |
| `despues` | `despues` | `@JdbcTypeCode(SqlTypes.JSON)`: Hibernate envía el texto como JSON a la columna `jsonb` | — |
| `creadoAt` | `creado_at` | Inicializado con `MarcaTiempo.siguiente()` | `DEFAULT now()`, no usado porque Java siempre lo envía |
| `correlacionId` | `correlacion_id` | Opcional | Índice parcial `ix_auditoria_correlacion` |

**La columna `antes` (`jsonb`) existe en la tabla pero no está mapeada.** Con `ddl-auto=validate`, Hibernate solo valida las columnas mapeadas, así que esto no falla. Nadie escribe `antes`.

## 6.1 `protected EventoAuditoria()` (líneas 51–52)

Constructor vacío que exige JPA para instanciar al leer. `protected` impide usarlo desde el código de negocio.

## 6.2 `public EventoAuditoria(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String despues, UUID correlacionId)` (líneas 54–63)

- **B/D.** Asigna los siete campos; `id` lo genera Hibernate al persistir y `creadoAt` ya se fijó en el inicializador del campo (es decir, **al construir** el objeto, no al insertar).
- **E.** Llamado solo por `AuditoriaService` (§4.4, §4.5, §4.10). `PlataformaRepositorio` inserta en la tabla con SQL propio (H-18).
- **F.** Sin efectos hasta `save`.

## 6.3 `public UUID getId()` (línea 65)

Devuelve `id`. **POR_VERIFICAR** si tiene algún llamador: no se encontró ninguno en `grep` sobre `backend/src/main/java` para `EventoAuditoria` seguido de `getId`. Es un *getter* sin lógica.

**Defensa.** *«¿Qué impide modificar un evento?»* Tres capas: `updatable = false` en JPA, la ausencia de métodos de modificación y el disparador de PostgreSQL.

---

# 7. `EventoAuditoriaRepository.java`

```java
public interface EventoAuditoriaRepository extends JpaRepository<EventoAuditoria, UUID> { }
```

- **Sin métodos propios.** Hereda de `JpaRepository`, entre otros, `save`, `saveAndFlush`, `findById` y `deleteById`.
- `AuditoriaService` solo usa `save` y `saveAndFlush`. Los métodos heredados de borrado **existen** pero fallarían contra el disparador.
- La lectura de la auditoría no usa este repositorio, sino JDBC (§5).
- Elementos para el índice: solo el tipo. No hay métodos explícitos.

---

# 8. `MarcaTiempo.java`

## 8.0 La clase

`public final class MarcaTiempo` con constructor privado (líneas 17–18; no instanciable). Javadoc: marca de tiempo **estrictamente creciente** con resolución de microsegundo (la de `TIMESTAMPTZ`), para registros cuyo orden es parte de la trazabilidad (auditoría y acciones de seguimiento).

**Motivo histórico (Javadoc):** en Windows el reloj de la JVM avanza a saltos de hasta unos 15 ms; dos eventos seguidos podían recibir la misma marca y ordenarse al azar (hallazgo de `AuthIT` y `SenalesIT`, 2026-11-13).

`ULTIMA_MICROS` (línea 15): `AtomicLong` estático con la última marca entregada, en microsegundos desde 1970.

## 8.1 `public static Instant siguiente()` (líneas 21–25)

- **A.** Estático público. Comentario `shortcut:` (línea 20): monótona solo dentro de **una** JVM; con varias réplicas haría falta una secuencia en la base.
- **B.** Una marca única y creciente, sin adelantar el reloj más de lo necesario.
- **D.**
  1. `ahora = ChronoUnit.MICROS.between(Instant.EPOCH, Instant.now())`: microsegundos actuales.
  2. `ULTIMA_MICROS.accumulateAndGet(ahora, (previa, actual) -> Math.max(previa + 1, actual))`: de forma **atómica** (un bucle CAS interno), la nueva marca es el mayor entre «la anterior más 1 µs» y «ahora». Con varios hilos a la vez, cada uno recibe un valor distinto.
  3. `Instant.EPOCH.plus(m, MICROS)`: vuelve a `Instant`.
- **E.** Llamadores: `EventoAuditoria.creadoAt` y `incidentes/entidad/AccionSeguimiento.creadaAt` (inicializadores de campo).
- **F.** Actualiza el estado estático. Sin E/S.
- **G.**
  - Reloj en 1 000 000 µs y última marca en 999 990: devuelve 1 000 000.
  - Reloj **estancado** en 1 000 000 tras dar ya 1 000 000: devuelve 1 000 001, 1 000 002...
- **H.** La alternativa correcta para varias instancias, una secuencia en PostgreSQL, sería una migración; el monolito tiene una sola instancia.
- **Límite.** Si el reloj del sistema retrocede (ajuste NTP), las marcas siguen creciendo de 1 µs en 1 µs hasta que el reloj real las alcance. Por diseño: «nunca adelanta la hora real más de lo que exige el desempate».
- **I.** `entidad/MarcaTiempoTest.marcasEstrictamenteCrecientesYUnicasAunConHilosYCercanasALaHoraReal`.

---

# 9. Observaciones del lote (sin corrección de código)

| Id | Observación | Evidencia | Tipo |
|---|---|---|---|
| O-5.1 | `conflicto` convierte en 409 **sin log** también las violaciones de `CHECK` causadas por defectos propios. Ejemplo: `max_intentos` fuera de 1–20 en `desafios_verificacion` si `incidesec.mfa.max-intentos` > 20. | `GlobalExceptionHandler.java:52–56`; DDL de `desafios_verificacion` | Diagnóstico (robustez) |
| O-5.2 | `handleExceptionInternal` etiqueta `SOLICITUD_INVALIDA` también los 5xx estándar de MVC, sin log, y no comprueba `isCommitted` | `GlobalExceptionHandler.java:80–85` | Diagnóstico (menor) |
| O-5.3 | `AuditoriaService.registrar` ocupa una segunda conexión del *pool* mientras la primera sigue abierta: con el *pool* agotado podría esperar hasta el tiempo de espera de Hikari | `AuditoriaService.java:35` | Disponibilidad bajo carga (hipótesis; no medida) |
| O-5.4 | `registrar` (`REQUIRES_NEW`) tras un `PESSIMISTIC_WRITE` sobre `organizaciones` funciona **solo** si el bloqueo no entra en conflicto con `FOR KEY SHARE` (`FOR NO KEY UPDATE`) | `UsuarioAdminService.java:108, 115, 248`; pruebas que pasan | Precondición implícita (POR_VERIFICAR con el SQL) |
| O-5.5 | Consulta de auditoría sin índice `(organizacion_id, creado_at)` y paginación por `OFFSET` | `AuditoriaConsultaService.java:61–70`; DDL | Rendimiento (POR_VERIFICAR con `EXPLAIN`) |
| O-5.6 | `ApiError.correlacion` y `eventos_auditoria.correlacion_id` son UUID aleatorios distintos: el nombre sugiere una trazabilidad que no existe | `ApiError.java:14`, `AuditoriaService.java:88` | Documental o diseño |

Estas observaciones se consolidan, sin duplicar, en `../../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md` (H-28 a H-36).
