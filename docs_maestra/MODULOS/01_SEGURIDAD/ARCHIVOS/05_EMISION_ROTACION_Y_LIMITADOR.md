# Lote 3 (parte A): EmisorSesion, ResultadoLogin, RotadorSesion y LimitadorLogin

Explicación **por elemento**, con la plantilla A–J de `../06_INDICE_METODOS_Y_COBERTURA.md` §0. En los métodos triviales los apartados se condensan, sin omitir ninguna expresión.

Código leído completo el 2026-11-19 (HEAD `2fd509b`, sin cambios de código en el árbol). Los llamadores salen de `grep` sobre `backend/src/main` y `backend/src/test`. **No se ejecutó ninguna prueba.**

| Archivo | Líneas | Elementos inventariados (comprobados a mano) |
|---|---|---|
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/EmisorSesion.java` | 57 | La clase, el constructor y `emitir` |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/ResultadoLogin.java` | 16 | El record, `sinSesion` y `toString`, más los métodos implícitos |
| `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/RotadorSesion.java` | 33 | La clase, el constructor y `rotar` |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/LimitadorLogin.java` | 108 | La clase, los records `Cupo` y `Ventana`, el constructor, `reservar`, `reservarTodos`, `liberar`, `reiniciar`, `tamano` y `hacerHueco` |

**Comprobación del inventario automático.** Para estos cuatro archivos, el extractor por expresiones regulares lista exactamente los mismos tipos, constructores y métodos que la lectura manual: no omitió nada. Las lambdas y los métodos implícitos se documentan dentro de su contenedor.

---

# 1. `EmisorSesion.java`

## 1.0 La clase

| Elemento | Explicación |
|---|---|
| `@Service public class EmisorSesion` (líneas 18–19) | Bean de servicio. La Javadoc de la línea 17 dice: «Único punto que crea sesiones y emite el token opaco completo (login directo o tras superar el segundo factor).» |
| `private final SesionRepository sesiones` (21) | Inserción de la fila de sesión |
| `private final SesionService sesionService` (22) | Política temporal: expiración inicial, techo y TTL |
| `private final AuditoriaService auditoria` (23) | Evento `LOGIN_EXITOSO` |
| `private final UsuarioRepository usuarios` (25) | Bloqueo de la fila del usuario |
| Imports | `Instant`, `UUID`, `@Service`, `@Transactional`, las entidades `Organizacion`, `Sesion` y `Usuario`, los dos repositorios, `ApiException` (de la capa web; ver el hallazgo H-04 de capas) y `Dtos.LoginResponse` |

**Por qué existe como clase aparte.** Hay **dos** caminos que crean sesiones: el login sin MFA (`AuthService.login`) y la verificación MFA (`MfaService.verificar`). Centralizarlos garantiza que ambos apliquen la misma comprobación de carrera y la misma auditoría.

## 1.1 Constructor `EmisorSesion(SesionRepository, SesionService, AuditoriaService, UsuarioRepository)` (líneas 27–33)

- **A.** `public`, sin anotaciones. Spring lo usa para la inyección por constructor, porque es el único constructor.
- **B.** Recibir los cuatro colaboradores.
- **C.** Beans singleton. Si falta uno, el arranque falla (comportamiento estándar de Spring).
- **D.** Cuatro asignaciones a los campos `final`.
- **E.** En las pruebas unitarias se construye a mano: `EmisorSesionTest.java:33` usa `new EmisorSesion(repo, sesionService, mock(AuditoriaService.class), usuarios)`.
- **F.** El bean listo. No produce efectos.

## 1.2 `ResultadoLogin emitir(Organizacion org, Usuario usuario)` (líneas 35–56)

### A. Identificación

| Campo | Valor |
|---|---|
| Firma | `public ResultadoLogin emitir(Organizacion org, Usuario usuario)` |
| Anotación | `@Transactional` (de `org.springframework.transaction.annotation`): una transacción de lectura y escritura, con propagación `REQUIRED` por defecto |
| Llamado por | `seguridad/servicio/AuthService.java:117` (`orElseGet(() -> emisor.emitir(org, usuario))`) y `seguridad/mfa/MfaService.java:239` (`return emisor.emitir(org, u)`) |

### B. Propósito

La Javadoc (líneas 35–40) explica tres cosas:
1. Es una transacción corta, **solo de base de datos, sin red**.
2. Bloquea la fila del usuario y emite la sesión solo si el hash validado por el llamador sigue vigente.
3. Serializa contra `CambioPasswordService`, que bloquea la misma fila: o la sesión se confirma antes y el cambio la revoca, o el cambio gana y esta emisión se rechaza.

Así no quedan sesiones «tardías» creadas con la contraseña vieja. Es la decisión **D101**.

**Escenario sin este control.** Un atacante prueba la contraseña antigua justo cuando la víctima la cambia:
1. el `matches` de BCrypt (fuera de esta transacción) da `true` con el hash viejo;
2. mientras tanto, se confirma el cambio, que revoca las sesiones existentes;
3. después se inserta una sesión nueva, que **no** estaba en la lista revocada.

Esa sesión sobreviviría al cambio de contraseña.

### C. Entradas

| Parámetro | Procedencia | Garantía previa |
|---|---|---|
| `org` | `AuthService.login`, que la resolvió, o `MfaService.verificar` | Vigente en el momento de la comprobación del llamador |
| `usuario` | Una entidad cargada por el llamador **en otra transacción o contexto**: `buscarPorCorreo` en `AuthService`, `findByIdAndOrganizacionIdAndDeletedAtIsNull` en `MfaService` | Su `passwordHash` es el que validó `matches` (o el vigente al verificar el MFA) |

Ninguno puede ser `null` en los usos reales. Un `null` provocaría `NullPointerException` en `usuario.getId()`.

### D. Ejecución paso a paso

| Líneas | Código | Qué y por qué |
|---|---|---|
| 43–44 | `Usuario actual = usuarios.bloquear(usuario.getId(), org.getId()).filter(Usuario::estaVigente).orElseThrow(ApiException::credencialesInvalidas);` | `bloquear` es una consulta JPQL con `@Lock(PESSIMISTIC_WRITE)`: Hibernate emite `SELECT … FOR UPDATE` sobre `usuarios` (ver `06_PERSISTENCIA…` §3.8). Si otra transacción tiene la fila bloqueada (un cambio de contraseña en curso), **esta espera**. Después exige que el usuario siga vigente: si se desactivó o se borró mientras tanto, responde 401 `CREDENCIALES_INVALIDAS`, el mismo error genérico del login. |
| 45–47 | `if (!java.util.Objects.equals(actual.getPasswordHash(), usuario.getPasswordHash())) throw ApiException.credencialesInvalidas();` | Compara el hash **actual**, recién leído con bloqueo, con el hash que **validó** el llamador. Si difieren, alguien cambió la contraseña entre la verificación y la emisión: se rechaza. `Objects.equals` tolera `null`, aunque la columna es `NOT NULL` con un `CHECK` de no vacío. Comparar hashes por igualdad es correcto **aquí**, porque se compara el mismo valor almacenado, no una contraseña contra un hash. `CambioPasswordService` sí debe usar `matches`, porque compara texto en claro. |
| 48 | `UUID sesionId = UUID.randomUUID();` | El id se genera en Java, sin esperar al `DEFAULT gen_random_uuid()` de la tabla, para conocerlo antes de auditar |
| 49 | `String token = TokenService.generar();` | 32 bytes de `SecureRandom` en base64url (ver `02_TOKEN…` §5) |
| 50 | `Instant ahora = Instant.now();` | Un único instante para `creada_at` y `expira_at` |
| 51–52 | `sesiones.save(new Sesion(sesionId, org.getId(), usuario.getId(), TokenService.hash(token), ahora, sesionService.expiracionInicial(ahora, sesionService.techoAbsoluto(ahora))));` | Crea la entidad. `techoAbsoluto(ahora)` = ahora + 480 min; `expiracionInicial` = mín(ahora + 1800 s, techo). `save` hace `persist`, un `INSERT` sin `SELECT` previo, porque `Sesion.isNew()` devuelve `true` (ver `06_…` §1). En la base solo va el **hash**. El `INSERT` real ocurre al vaciar la sesión de JPA, como tarde en el `COMMIT`. |
| 53 | `auditoria.registrar(org.getId(), usuario.getId(), "LOGIN_EXITOSO", "sesion", sesionId, null);` | Transacción **independiente** (`REQUIRES_NEW`): se confirma enseguida, aunque la transacción exterior no ha terminado. Un fallo se registra en el log y no interrumpe el login. Ver H-17. |
| 54 | `long ttl = sesionService.ttlSegundos();` | 28 800 s con los valores por defecto |
| 55 | `return new ResultadoLogin(LoginResponse.completo(null, ttl), token, ttl);` | La respuesta JSON **sin** token (`completo(null, …)`); el token va aparte, para la cookie. El comentario de la línea 39 lo dice: «La respuesta JSON NO lleva el token: viaja solo en la cookie HttpOnly». |

### E. Dependencias

| Destino | Método | Envía | Recibe |
|---|---|---|---|
| `UsuarioRepository` | `bloquear(UUID id, UUID org)` | Los ids del usuario y la organización | `Optional<Usuario>` gestionado y bloqueado |
| `TokenService` | `generar()` y `hash(token)` | — / el token | El token y el hash hexadecimal |
| `SesionService` | `techoAbsoluto`, `expiracionInicial` y `ttlSegundos` | Instantes | Instantes y segundos |
| `SesionRepository` | `save(Sesion)`, heredado de `CrudRepository` | La entidad nueva | La misma entidad |
| `AuditoriaService` | `registrar(...)` | Organización, actor, acción, entidad, id y motivo `null` | `void` |

### F. Salida y efectos

| Situación | Resultado | Efectos |
|---|---|---|
| Normal | `ResultadoLogin(respuesta, token, ttl)` | `INSERT sesiones` (confirmado al terminar el método), `INSERT eventos_auditoria` (confirmado antes, en su propia transacción) y el bloqueo de la fila del usuario mientras dura la transacción |
| Usuario no vigente, o hash cambiado | `ApiException` 401 `CREDENCIALES_INVALIDAS` | `ApiException` extiende `RuntimeException`, así que Spring hace **rollback**. No se inserta la sesión y el bloqueo se libera. |
| Fallo de la base en el `INSERT` | La excepción se propaga, y la convierte `GlobalExceptionHandler` (409 `CONFLICTO` para `DataIntegrityViolationException` y 500 para otras) | La auditoría `LOGIN_EXITOSO` **ya** está confirmada (H-17) |

### G. Escenarios (ilustrativos)

| Caso | Lo que ocurre |
|---|---|
| Login normal | Bloquea, coincide, inserta, audita y devuelve el token |
| Un cambio de contraseña en curso tiene la fila bloqueada | `bloquear` espera. Cuando el cambio confirma, el `SELECT … FOR UPDATE` devuelve el hash nuevo, que no coincide con el validado, y responde 401. |
| El cambio de contraseña llega justo después de la emisión | La sesión ya está confirmada. El cambio la revoca (`revocarOtras` conserva solo la sesión del que cambia), así que la sesión del atacante queda revocada. |
| El administrador desactiva la cuenta durante el login | `filter(estaVigente)` falla y responde 401 |

### H. Justificación técnica

| Opción | Ventaja | Inconveniente |
|---|---|---|
| Bloqueo pesimista y comparación de hash (la actual, D101) | Correcta ante carreras; transacción corta | Espera a la otra transacción; bloquea la fila del usuario durante la emisión |
| Bloqueo optimista (`@Version` en `Usuario`, que existe) | Sin esperas | Exige reintentos y no da exclusión mutua con un cambio no confirmado |
| Sin control | Simple | Sesiones con la contraseña antigua |

**Precondición implícita (hallazgo H-20).** La comprobación de la línea 45 compara dos objetos **distintos** solo porque `spring.jpa.open-in-view=false` (`application.properties:10`):
- con *Open Session In View* desactivado, `AuthService.login`, que no es transaccional, y `emitir` usan **contextos de persistencia distintos**;
- por eso `bloquear` devuelve una entidad recién leída con el hash actual.

Si alguien activara `open-in-view`, el `usuario` del llamador y el `actual` podrían ser **la misma instancia gestionada**. Hibernate no sobrescribe una entidad ya gestionada al volver a consultarla, así que la comparación vería el hash antiguo en los dos lados y la protección D101 se debilitaría **en silencio**.

Ninguna prueba fija esta precondición: `SesionConcurrenciaIT` llama a `emitir` directamente, fuera de una petición HTTP. Ver `../../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md` H-20.

### I. Pruebas

| Prueba | Tipo | Qué cubre |
|---|---|---|
| `backend/src/test/java/com/incidesec/backend/seguridad/servicio/EmisorSesionTest.java`, `emiteTokenOpacoGuardaSoloSuHashYNoLoPoneEnElCuerpo` (línea 29) | Unitaria (mocks) | El hash guardado (líneas 52–53), la expiración (54) y que el cuerpo no lleve el token |
| `backend/src/test/java/com/incidesec/backend/seguridad/SesionConcurrenciaIT.java`, `emitirConElHashYaReemplazadoSeRechazaYNoCreaSesion` (líneas 63–74) | Integración (PostgreSQL) | Cambia la clave y emite con la entidad obsoleta: 401 y sin sesión nueva |
| `SesionConcurrenciaIT.laEmisionEsperaElBloqueoDelCambioYDespuesSeRechaza` (líneas 77 y siguientes) | Integración, con dos hilos y `CountDownLatch` | Espera real del `FOR UPDATE` y rechazo posterior |
| `SesionConcurrenciaIT.sinCambioConcurrenteLaEmisionFunciona` | Integración | El camino normal |

**No probado:** el comportamiento con `open-in-view=true` (H-20) y el fallo del `INSERT` después de la auditoría (H-17).

## 1.3 Defensa de `EmisorSesion`

**En un minuto.** `EmisorSesion` es el único lugar donde nace una sesión. Abre una transacción corta y bloquea la fila del usuario con `SELECT … FOR UPDATE`. Comprueba que el hash de contraseña siga siendo el que se acaba de verificar. Después genera el token aleatorio, guarda solo su SHA-256 con su expiración inicial, audita `LOGIN_EXITOSO` y devuelve el token para la cookie. El bloqueo hace que un login y un cambio de contraseña simultáneos no puedan dejar viva una sesión con la contraseña vieja.

**Preguntas:**

1. *«¿Por qué comparan hashes con `equals` si BCrypt es salado?»*
   Porque comparan el **mismo** valor almacenado, leído dos veces, no una contraseña contra un hash.
2. *«¿Qué pasa si la auditoría falla?»*
   Se registra en el log y el login continúa: `registrar` usa una transacción propia y traga el error.
3. *«¿Qué garantiza que el hash leído sea el actual?»*
   El `FOR UPDATE` y `open-in-view=false`, que obliga a usar contextos de persistencia separados (H-20).

**Errores que debe evitar:**
- Decir que «el login entero es una transacción»: solo `emitir` lo es.
- Decir que el token se guarda en la base: se guarda el hash.

---

# 2. `ResultadoLogin.java`

## 2.0 El record

`public record ResultadoLogin(LoginResponse respuesta, String token, long maxAgeSegundos)` (línea 6).

La Javadoc de la línea 5 lo define como el resultado **interno** del login o de la verificación MFA: `token` solo existe con una sesión emitida, nunca con un desafío MFA pendiente.

| Componente | Tipo | Significado |
|---|---|---|
| `respuesta` | `LoginResponse` | Lo que irá en el JSON |
| `token` | `String` | El token en claro, o `null` si no hay sesión. **Nunca** sale en el JSON, salvo en el laboratorio. |
| `maxAgeSegundos` | `long` | El `Max-Age` de la cookie; 0 si no hay sesión |

**Métodos implícitos usados:**
- `token()`, `respuesta()` y `maxAgeSegundos()`, en `SesionCookies.responder` (líneas 115–117);
- el constructor canónico, en `EmisorSesion.java:55`.

`equals` y `hashCode` no tienen uso relevante.

**Capa.** Es un tipo de `servicio/` que lleva un DTO de la web dentro. Es el puente entre el servicio y el componente de cookies.

## 2.1 `static ResultadoLogin sinSesion(LoginResponse respuesta)` (líneas 8–10)

- **A.** `public static`. Devuelve un `ResultadoLogin`.
- **B.** Construye el resultado «sin sesión», cuando hay un desafío MFA. Hace explícito que no hay token.
- **C.** `respuesta`: un `LoginResponse.requiereMfa(...)`.
- **D.** `return new ResultadoLogin(respuesta, null, 0);`.
- **E.** Llamadores:
  - `AuthService.java:117`, como referencia de método `ResultadoLogin::sinSesion` dentro de `Optional.map`;
  - en pruebas, `SesionCookiesTest.java:165`.
- **F.** Con `token == null`, `SesionCookies.responder` no emite ninguna cookie (línea 115).
- **G.** `sinSesion(requiereMfa(id, "TOTP", false))` da `token = null` y `maxAge = 0`.
- **I.** `SesionCookiesTest.sinSesionEmitidaNoSePoneNingunaCookie` y `AuthServiceTest.conSegundoFactorRequeridoNoSeEmiteTokenYSeDevuelveElDesafio`.

## 2.2 `toString()` (líneas 12–15)

- **A.** `@Override public String toString()`.
- **B.** El `toString` generado incluiría `token=<valor>`. Este devuelve `"ResultadoLogin[respuesta=" + respuesta + ", token=***]"`. `respuesta` usa su propio `toString`, que también oculta `accessToken` (`03_DTOS…` §5.6). `maxAgeSegundos` no aparece.
- **I.** No se localizó ninguna prueba específica de este `toString`: `FugasDeSecretosTest` no lo incluye.

Contraste: `SesionService.TokenRotado` **no** oculta su token (H-13).

## 2.3 Defensa

**En un minuto.** `ResultadoLogin` es el sobre interno que sale del servicio de login: lleva la respuesta para el cliente y, aparte, el token y su duración para que el componente de cookies lo ponga en la cookie. Si hay un desafío MFA, el token es nulo y no se emite nada. Su `toString` oculta el token.

**Error que debe evitar:** decir que `ResultadoLogin` se serializa al cliente. Lo que se serializa es su `respuesta`.

---

# 3. `RotadorSesion.java`

## 3.0 La clase

| Elemento | Explicación |
|---|---|
| `@Component public class RotadorSesion` (16–17) | Bean |
| Javadoc (11–15) | Rota el identificador de la sesión actual tras un evento sensible y publica las cookies nuevas en la respuesta en curso. Solo actúa si la petición se autenticó **por cookie**. Los servicios lo invocan al **final** de la operación: no hay lógica HTTP en los controladores. |
| `private final SesionService sesiones` (19) | La rotación en la base |
| `private final SesionCookies cookies` (20) | Las cookies nuevas |

**Su posición en la arquitectura es particular.** Es un componente del borde HTTP que usan **servicios** (`CambioPasswordService` y `MfaService`). Para acceder a la respuesta sin recibirla como parámetro, usa `RequestContextHolder`, el almacén de la petición actual por hilo de Spring.

## 3.1 Constructor `RotadorSesion(SesionService, SesionCookies)` (22–25)

Es la inyección por constructor, con dos asignaciones. Sin efectos.

## 3.2 `public void rotar(UsuarioAutenticado p)` (27–32)

### A–B. Identificación y propósito

`public void rotar(UsuarioAutenticado p)`, sin anotaciones. No es transaccional por sí mismo: la transacción está en `SesionService.rotar`.

Existe para evitar la **fijación de sesión**. Tras un evento sensible, el identificador anterior deja de valer, porque alguien podría haberlo capturado antes. Los eventos sensibles son:
- el cambio de contraseña;
- la activación de un factor TOTP o de correo;
- la regeneración de códigos de recuperación;
- la revocación de un factor.

### C. Entradas

`p`: el principal de la petición actual. Usa `sesionId` y `organizacionId`.

### D. Ejecución

1. **Línea 28.** `if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a) || a.getResponse() == null) return;`.
   - Si no hay una petición HTTP en el hilo (una tarea programada, una prueba sin MockMvc) o no hay respuesta disponible, **no hace nada**.
   - Usa *pattern matching* (`instanceof … a`): declara `a` solo si el tipo coincide.
   - Es una salida silenciosa: no hay cookie que actualizar.
2. **Línea 29.** `if (!Boolean.TRUE.equals(a.getRequest().getAttribute(SesionCookies.ATTR_VIA_COOKIE))) return;`.
   - Solo rota si `SesionCookieFilter` marcó la petición como autenticada por **cookie** (`SesionCookieFilter.java:72`).
   - En el modo Bearer de laboratorio, el cliente no tiene dónde recibir el token nuevo, y rotarlo lo dejaría con un token inválido.
   - `Boolean.TRUE.equals(...)` tolera que el atributo sea `null`.
3. **Líneas 30–31.** `sesiones.rotar(p.sesionId(), p.organizacionId(), Instant.now()).ifPresent(t -> cookies.emitir(a.getResponse(), t.token(), t.maxAgeSegundos()));`.
   - `SesionService.rotar` hace el *compare-and-set* en la base (ver `02_TOKEN…` §9).
   - Si devuelve un `TokenRotado`, la **lambda** emite las dos cookies: la de sesión, con el token nuevo, y la `XSRF-TOKEN` derivada, con `Max-Age` = la vida restante hasta el techo.
   - Si devuelve vacío (la sesión ya no está activa u otra petición ganó la carrera), no hace nada.

### E. Llamadores

| Archivo y línea | Método | Momento |
|---|---|---|
| `seguridad/servicio/CambioPasswordService.java:76` | `cambiar` | Después de confirmar la transacción del cambio |
| `seguridad/mfa/MfaService.java:339` | `confirmarTotp` | Tras activar el TOTP |
| `seguridad/mfa/MfaService.java:403` | `confirmarCorreo` | Tras activar el correo |
| `seguridad/mfa/MfaService.java:433` | `regenerarCodigos` | Tras regenerar los códigos |
| `seguridad/mfa/MfaService.java:469` | `revocar` | Tras revocar un factor |

### F. Salida y efectos

`void`. Efectos:
- un `UPDATE sesiones SET token_hash` (transacción de `SesionService.rotar`);
- dos `Set-Cookie` añadidos a la respuesta en curso.

`RotadorSesion` no lanza excepciones propias. Las de la base se propagarían al servicio llamador, que para entonces ya confirmó su cambio. Por tanto:
- la contraseña quedaría cambiada;
- la sesión seguiría con el token antiguo;
- la respuesta sería un error.

No hay una prueba de ese caso (PENDIENTE DE VERIFICAR).

### G. Escenarios

| Contexto | Resultado |
|---|---|
| Cambio de contraseña desde el navegador (cookie) | Token nuevo y dos `Set-Cookie`; la cookie anterior deja de servir |
| La misma operación con Bearer (perfil `test`) | No rota; el token se conserva |
| Dos peticiones sensibles simultáneas de la misma sesión | Solo una rota (*compare-and-set*). La otra no emite cookie, y su cliente conserva la cookie vieja, que ya no vale: la petición siguiente daría 401. Es un caso borde sin prueba. |

### H. Justificación

Rotar dentro del servicio, y no en el controlador, mantiene los controladores sin lógica HTTP (Javadoc). El precio es una dependencia implícita de `RequestContextHolder`, que solo funciona en el hilo de la petición.

Alternativa: devolver el token nuevo al controlador y que este emita la cookie. Es más explícito, pero obliga a cambiar las firmas de los servicios.

### I. Pruebas

- `SesionCookieIT.elCambioDeContrasenaRotaElIdentificadorYElValorAnteriorDejaDeServir` (integración).
- `SesionServiceTest` cubre la rotación en sí.
- No hay una prueba unitaria propia de `RotadorSesion`: no se encontró ningún `RotadorSesionTest`.

## 3.3 Defensa

**En un minuto.** `RotadorSesion` cambia el identificador de la sesión actual después de una operación sensible y entrega la cookie nueva en la misma respuesta. Solo actúa si la sesión llegó por cookie y si hay una petición HTTP en curso. La rotación en la base es atómica: el valor anterior deja de servir en cuanto se confirma.

**Preguntas:**

1. *«¿Cómo llega la cookie nueva si el servicio no recibe la respuesta?»*
   Por `RequestContextHolder`, que da acceso a la respuesta del hilo actual (línea 28).
2. *«¿Por qué no rota en el modo laboratorio?»*
   Porque el cliente Bearer no tiene cookie donde recibir el token nuevo (línea 29).

**Error que debe evitar:** decir que la rotación crea una sesión nueva. Es la **misma** fila con otro hash.

---

# 4. `LimitadorLogin.java`

## 4.0 La clase y su estado

| Elemento | Línea | Explicación |
|---|---|---|
| Javadoc | 16–26 | Límite de intentos por clave en una **ventana fija**. Cada intento reserva su cupo de forma atómica **antes** de comprobar la clave. Limitaciones declaradas: el estado vive en la memoria de **una** instancia (se pierde al reiniciar y no se comparte); hay un tope de memoria `maxClaves` con desalojo de la clave de menos intentos. |
| `@Component public class LimitadorLogin` | 27–28 | Singleton: **un único** mapa compartido por todos sus usuarios (§4.9) |
| `private final Map<String, Ventana> ventanas = new ConcurrentHashMap<>()` | 37 | Clave → ventana. `ConcurrentHashMap` permite operaciones atómicas por clave (`compute`, `computeIfPresent`) sin un bloqueo global |
| `private final Duration duracion` | 38 | La longitud de la ventana: `incidesec.login.ventana-minutos`, 15 por defecto |
| `private final int maxClaves` | 39 | El número máximo de claves en memoria: `incidesec.login.max-claves`, 10 000 por defecto |

## 4.1 `public record Cupo(String clave, int maximo)` (líneas 30–32)

- **Qué es.** Un record **público** anidado: «una clave y su máximo de intentos por ventana» (Javadoc de la línea 30).
- **Componentes.** `clave` (el identificador del contador) y `maximo`.
- **Métodos implícitos.** El constructor canónico y los accesores `clave()` y `maximo()`, que usa `reservarTodos` en la línea 76. No declara métodos.
- **Quién lo crea:**
  - `AuthService.java:83–85` (tres cupos);
  - `plataforma/servicio/PlataformaService.java:84–85` (tres cupos: `plat:ci:`, `plat:c:` y `plat:ip:`);
  - `plataforma/servicio/InvitacionService.java:47` (un cupo, `inv:ip:`, de 20).
- **Validación.** Ninguna. Un `maximo ≤ 0` no bloquea el primer intento de cada ventana (§4.4 G).

## 4.2 `private record Ventana(int intentos, Instant inicio)` (líneas 34–35)

- **Qué es.** Un record **privado** e inmutable: el estado de una clave.
- **Componentes.** `intentos` (cuántos se concedieron en la ventana) e `inicio` (cuándo empezó la ventana).
- **Por qué inmutable.** Cada cambio crea un `Ventana` nuevo dentro de `compute`, así que no hay mutación compartida entre hilos.
- **Accesores implícitos.** `intentos()` e `inicio()`, usados en `reservar`, `liberar` y `hacerHueco`.

## 4.3 Constructor `LimitadorLogin(SeguridadProperties props)` (líneas 41–44)

- **D.** Convierte una sola vez:
  - `duracion = Duration.ofMinutes(props.login().ventanaMinutos())`;
  - `maxClaves = props.login().maxClaves()`.
- **C.** `props.login()` ya pasó el constructor compacto de `Login`. Ese constructor **no** valida `ventanaMinutos` ni `maxClaves` (ver `07_SEGURIDADPROPERTIES.md` §5, H-21).
- **E.** Spring. En las pruebas, `new LimitadorLogin(PropsTest.props(...))`.

## 4.4 `public long reservar(String clave, int maximo)` (líneas 46–67)

### A–B

- **Firma:** `public long reservar(String clave, int maximo)`.
- **Javadoc (46–49):** reserva atómicamente un intento. Devuelve **0** si se concede, y el cupo queda consumido. Devuelve los **segundos de espera** si la clave ya alcanzó el máximo; en ese caso **no** consume cupo.
- Es la primitiva sobre la que se construye todo lo demás.

### C. Entradas

| Parámetro | Valores reales |
|---|---|
| `clave` | Textos con un prefijo por uso: `i:`, `ci:` y `c:` (hashes del login); `aud:` y `audres:` (cuota de auditoría); `mfaini:`, `mfa:`, `mfa:u:`, `mfaconf:`, `mfaconfu:`, `mfaop:`, `mfains:`, `audmfa:` y `audmfares:` (MFA); `pw:` (contraseña); el prefijo de reautenticación de `PoliticaAutenticacionService`; `plat:*` e `inv:ip:` (plataforma) |
| `maximo` | Entero; 1 en los resúmenes de auditoría y hasta 100 en otros usos. No se valida. |

`clave == null` provocaría `NullPointerException` en `ConcurrentHashMap`, que no admite claves nulas. Ningún llamador real pasa `null`.

### D. Ejecución

1. **Línea 51.** `Instant ahora = Instant.now();`.
2. **Líneas 52–54.** `if (ventanas.size() >= maxClaves && !ventanas.containsKey(clave)) hacerHueco(ahora);`. Si el mapa está lleno y la clave es nueva, primero hace sitio. Las claves existentes nunca provocan desalojo.
   - **No es atómico** respecto de otros hilos: dos claves nuevas simultáneas pueden pasar la comprobación a la vez, y el mapa puede superar `maxClaves` brevemente. La prueba `elTamanoNuncaSuperaElTope` es de un solo hilo (§4.10).
3. **Línea 55.** `AtomicLong espera = new AtomicLong();`. Es un contenedor mutable para sacar un valor de la lambda: Java exige que las variables capturadas sean *efectivamente finales*.
4. **Líneas 56–65.** `ventanas.compute(clave, (k, v) -> { … })`. `compute` ejecuta la **lambda de forma atómica para esa clave**: ningún otro hilo modifica la misma entrada a la vez. Dentro de la lambda:
   - **Líneas 57–59.** `if (v == null || !v.inicio().plus(duracion).isAfter(ahora)) return new Ventana(1, ahora);`. Si no hay ventana, o la existente **venció** (`inicio + duración ≤ ahora`), se abre una nueva con 1 intento: se concede.
     - Consecuencia: el **primer** intento de una ventana se concede **siempre**, aunque `maximo` sea 0 o negativo.
   - **Líneas 60–63.** `if (v.intentos() >= maximo) { espera.set(Math.max(1, Duration.between(ahora, v.inicio().plus(duracion)).toSeconds())); return v; }`. Si está lleno, calcula los segundos hasta el fin de la ventana. `toSeconds()` trunca, y `max(1, …)` evita informar 0, que significaría «concedido». Devuelve la **misma** ventana: no consume cupo.
   - **Línea 64.** `return new Ventana(v.intentos() + 1, v.inicio());`. Concede e incrementa, conservando el inicio. Por eso es una ventana **fija**, no deslizante.
5. **Línea 66.** `return espera.get();`: 0 si se concedió y más de 0 si se bloqueó.

### E. Dependencias

Solo `ConcurrentHashMap` y `hacerHueco`.

### F. Salida y efectos

| Retorno | Efecto |
|---|---|
| `0` | La entrada se crea o se incrementa |
| `> 0` | Sin cambios en la entrada; es la espera para `Retry-After` |

No lanza excepciones, salvo con una clave `null`.

### G. Escenarios (con `maximo = 5` y una ventana de 15 min)

| Intento | Estado previo | Retorno | Estado después |
|---|---|---|---|
| 1.º a las 10:00 | ninguno | 0 | (1, 10:00) |
| 5.º a las 10:03 | (4, 10:00) | 0 | (5, 10:00) |
| 6.º a las 10:04 | (5, 10:00) | 660 (11 min) | (5, 10:00) |
| 7.º a las 10:15:00 | (5, 10:00) | 0, ventana nueva | (1, 10:15) |
| `maximo = 0`, primer intento | ninguno | **0** | (1, …) |
| `maximo = 0`, segundo intento | (1, …) | > 0 | — |

### H. Justificación

| Elección | Ventaja | Inconveniente |
|---|---|---|
| Ventana fija | Simple y O(1) | Ráfaga en el borde: hasta 2 × `maximo` en poco tiempo alrededor del cambio de ventana |
| *Sliding log* o *token bucket* | Más precisos | Más memoria o complejidad |
| Almacén externo (BD o Redis) | Compartido entre instancias | No existe esa infraestructura (Javadoc) |

### I. Pruebas

`LimitadorLoginTest`:
- `concedeHastaElMaximoYBloqueaDespues` (líneas 23–26)
- `reiniciarYLiberarDevuelvenCupo`
- `laVentanaExpiradaYaNoBloquea`
- `bajoConcurrenciaNuncaSeConcedeMasDelMaximo`, multihilo, en la misma clave

No probado: `maximo ≤ 0`.

## 4.5 `public long reservarTodos(List<Cupo> cupos)` (líneas 69–84)

- **A–B.** Javadoc (69–72): reserva todos los cupos o ninguno. Si alguno está agotado, devuelve lo ya reservado y la espera de ese cupo. Un intento bloqueado no consume cupo en ninguna clave.
- **C.** Una lista ordenada de `Cupo`. El orden importa: el primero que bloquee corta el recorrido.
- **D.**
  1. `List<String> reservadas = new ArrayList<>();` (línea 74).
  2. Para cada `c`: `espera = reservar(c.clave(), c.maximo())` (línea 76).
  3. Si `espera > 0`, `reservadas.forEach(this::liberar)` devuelve los cupos ya tomados en **esta** llamada (con una referencia de método) y retorna la espera (líneas 77–80).
  4. Si no, añade la clave a `reservadas` (línea 81).
  5. Si todos se concedieron, devuelve `0` (línea 83).
- **Matiz de concurrencia.** «Todo o nada» vale para la llamada propia, pero **no** es una transacción aislada entre claves. Mientras una llamada reserva la clave 1 y comprueba la 2, otra puede ver la clave 1 ya incrementada y bloquearse por un cupo que después se libera. El efecto posible es un rechazo de más, nunca una concesión de más. No hay prueba multihilo con varias claves.
- **E.** Llamadores:
  - `AuthService.java:82`;
  - `PlataformaService.java:84`;
  - `InvitacionService.java:47`.
- **F.** 0, o la espera del primer cupo agotado.
- **G.** Con los cupos `[i:100, ci:5, c:30]` y `ci` agotado: se reserva `i` (+1); `ci` bloquea; se libera `i` (−1). Resultado: la espera de `ci`.
- **I.** `LimitadorLoginTest.reservarTodosEsAtomicoYUnBloqueoNoConsumeNingunCupo` (líneas 54–56), `otroOrigenNoQuedaBloqueadoPorLosFallosDeUnaIp` y `elTopeGlobalDeLaCuentaFrenaUnAtaqueDistribuidoDesdeMuchasIp`.

## 4.6 `public void liberar(String clave)` (líneas 86–89)

- **B.** Javadoc: devuelve un cupo reservado (tras un login correcto); nunca baja de cero.
- **D.** `ventanas.computeIfPresent(clave, (k, v) -> v.intentos() <= 1 ? null : new Ventana(v.intentos() - 1, v.inicio()));`.
  - Solo actúa si la clave existe.
  - Si queda 1 intento o menos, la lambda devuelve `null`, y `computeIfPresent` **elimina** la entrada.
  - Si no, decrementa y conserva el inicio.
- **E.** Llamadores:
  - `AuthService.java:114` (libera `i:` tras el éxito);
  - `MfaService.java:232` (libera `mfa:<ip>`);
  - el propio `reservarTodos` (línea 78).
- **G.** (3, t) pasa a (2, t); (1, t) se elimina; una clave inexistente no hace nada (`LimitadorLoginTest.java:41`).
- **I.** `reiniciarYLiberarDevuelvenCupo`.

## 4.7 `public void reiniciar(String clave)` (líneas 91–93)

- **D.** `ventanas.remove(clave);`: el contador vuelve a cero.
- **Diferencia con `liberar`.** `liberar` devuelve **un** intento; `reiniciar` borra **todos**.
- **E.** Llamadores:
  - `AuthService.java:112–113` (`ci:` y `c:`);
  - `MfaService.java:233, 337, 401, 482`;
  - `CambioPasswordService.java:77`;
  - `PoliticaAutenticacionService.java:119`;
  - `PlataformaService.java:149`.
- **I.** `reiniciarYLiberarDevuelvenCupo` (línea 33).

## 4.8 `int tamano()` (líneas 95–97)

- **A.** Visibilidad **de paquete**: no es `public`. Devuelve `ventanas.size()`.
- **B.** Existe solo para que las pruebas del mismo paquete comprueben el tope de memoria.
- **E.** Solo `LimitadorLoginTest.java:91`. Ningún uso en producción.

## 4.9 `private void hacerHueco(Instant ahora)` (líneas 99–107)

- **B.** Libera espacio cuando el mapa alcanza `maxClaves`, **sin** borrar los contadores útiles (Javadoc de las líneas 24–25).
- **D.**
  1. **Línea 100.** `ventanas.entrySet().removeIf(e -> !e.getValue().inicio().plus(duracion).isAfter(ahora));` elimina **todas** las ventanas vencidas.
  2. **Líneas 101–106.** Si sigue lleno: `ventanas.entrySet().stream().min(Comparator.comparingInt(intentos).thenComparing(inicio)).ifPresent(e -> ventanas.remove(e.getKey()))`. Busca la entrada con **menos intentos**; a igualdad, la de inicio más antiguo. Elimina solo **una**.
- **Por qué la de menos intentos.** Un atacante que inunde con claves nuevas, cada una con 1 intento, solo desaloja otras claves de 1 intento. Las claves cercanas al bloqueo (por ejemplo, 4 de 5) sobreviven. Es lo que comprueba `alLlenarseDescartaLaVentanaDeMenosIntentosYConservaLasCercanasAlBloqueo`.
- **Costo.** O(n) por cada clave nueva con el mapa lleno: recorre hasta 10 000 entradas dos veces. Con una inundación de claves, cada petición nueva paga ese recorrido. Es una amplificación de CPU acotada, no medida. Registrado como parte de H-22.
- **I.** `elTamanoNuncaSuperaElTope` y `alLlenarseDescartaLaVentanaDeMenosIntentosYConservaLasCercanasAlBloqueo`.

## 4.10 Visión de conjunto: un mapa compartido por todo el sistema

`LimitadorLogin` es un **singleton**: los inicios de sesión, el MFA, los cambios de contraseña, la reautenticación, las cuotas de auditoría y el plano de plataforma (`PlataformaConfig.java:69, 79` inyecta el mismo bean) comparten **un mismo** mapa de como máximo 10 000 claves.

Consecuencias (hallazgo **H-22**):
- Una inundación en cualquiera de esos usos llena el mapa común. El desalojo de «menos intentos» protege los contadores altos, entre ellos la cuota `aud:` de un ataque en curso. En cambio, las claves de **1 intento** son las primeras en desaparecer, por ejemplo `audres:` (el resumen de auditoría, con máximo 1) o un `ci:` con un solo fallo. Si se desaloja `audres:`, la siguiente vez se escribe **otra** fila `LOGIN_FALLIDO_LIMITADO` en la misma ventana. Si se desaloja un `ci:`, ese origen recupera sus intentos. Es un efecto acotado, sin prueba, deducido del código.
- `PlataformaService` usa claves con **correo e IP en claro** (`"plat:ci:" + c + "|" + ip`, `"plat:c:" + c`), mientras que `AuthService` las hashea con SHA-256 (líneas 73–75). Es una inconsistencia de minimización de datos personales en memoria. Es de bajo impacto: no se persiste ni se registra en logs.

## 4.11 Defensa de `LimitadorLogin`

**En un minuto.** `LimitadorLogin` cuenta intentos por clave en ventanas fijas de 15 minutos, guardadas en un `ConcurrentHashMap`. Cada intento se reserva de forma atómica con `compute` antes de hacer el trabajo costoso, así que por muchas peticiones simultáneas que lleguen, nunca se concede más del máximo. Un intento bloqueado no consume cupo, y un login correcto lo devuelve. Para no agotar la memoria, admite como máximo 10 000 claves y, al llenarse, descarta primero las vencidas y luego la de menos intentos, que nunca es una cercana al bloqueo. Su límite reconocido es que vive en la memoria de una sola instancia.

**Preguntas:**

1. *«¿Qué garantiza que dos peticiones simultáneas no superen el máximo?»*
   `ConcurrentHashMap.compute` ejecuta la lambda de forma atómica por clave (líneas 56–65). Lo prueba `bajoConcurrenciaNuncaSeConcedeMasDelMaximo`.
2. *«¿Es una ventana deslizante?»*
   No, es fija: el inicio se conserva (línea 64). Puede haber ráfagas en el borde.
3. *«¿Qué pasa al reiniciar el servidor?»*
   Se pierden todos los contadores (Javadoc de las líneas 21–23).
4. *«¿Un atacante puede borrar los contadores inundando con claves?»*
   Solo los de menos intentos. Los cercanos al bloqueo sobreviven (§4.9). Pero el mapa es compartido con otros usos (§4.10).

**Errores que debe evitar:**
- Decir que «bloquea la cuenta»: limita los intentos durante una ventana.
- Decir que funciona entre varias instancias.
- Decir que `liberar` y `reiniciar` son lo mismo.
