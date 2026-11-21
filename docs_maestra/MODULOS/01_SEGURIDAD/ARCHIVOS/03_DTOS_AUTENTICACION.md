# Lote 2 (parte A): `Dtos.java`, DTO de autenticación

**Archivo:** `backend/src/main/java/com/incidesec/backend/seguridad/web/dto/Dtos.java` (238 líneas). Se leyó completo el 2026-11-19, con HEAD `2fd509b`.

**Alcance de este documento:**
- explicación completa, elemento por elemento, de la clase contenedora, sus constantes, su constructor y los cuatro records que usa el login: `LoginRequest`, `LoginResponse`, `PerfilResponse` y `CambioPasswordRequest`;
- los otros 24 records se explican en `08_POLITICA_AUTENTICACION.md` §5 (4) y en `17_DTOS_ADMIN_MFA_AUDITORIA.md` (20) (actualizado el 2026-11-20; ver §8);
- la cobertura detallada está en `../06_INDICE_METODOS_Y_COBERTURA.md`.

No se ejecutó ninguna prueba en esta fase.

> **Corrección de nombre.** El encargo menciona un método `identificadorValido()`. **No existe.** El método real es `public boolean isIdentificadorUnico()` (líneas 29–32). Se documenta con su nombre real.

---

## 1. Qué es `Dtos.java` y dónde encaja

| Campo | Valor |
|---|---|
| Ruta | `backend/src/main/java/com/incidesec/backend/seguridad/web/dto/Dtos.java` |
| Paquete | `com.incidesec.backend.seguridad.web.dto` |
| Tipo principal | `public final class Dtos` |
| Contenido | 28 `public record` anidados, 2 constantes `static final String` y un constructor privado |
| Capa | Web (contratos de la API REST). `CLAUDE.md` exige DTO separados de las entidades. |
| Usado por | 24 archivos; por ejemplo `AuthController`, `AuthService`, `EmisorSesion`, `SesionCookies`, `MfaService` y `AdminController`, más archivos de `agentes`, `incidentes` y `notificaciones` |

Un **DTO** (*Data Transfer Object*) es un objeto que solo transporta datos entre el cliente y el servidor. En IncideSec, los DTO:
- **nunca** son entidades JPA;
- **nunca** incluyen `password_hash`, como dice la Javadoc de la línea 13.

Así, cambiar una tabla no cambia el JSON por accidente, y ningún campo interno sale por error.

## 2. La clase contenedora `Dtos`

### 2.1 Declaración: `public final class Dtos` (línea 14)

- **`final`:** nadie puede heredar de ella.
- **Uso:** solo sirve como «carpeta» de records anidados. Se usan como `Dtos.LoginRequest`, o importándolos directamente: `import …Dtos.LoginRequest;`, como hace `AuthController.java:20`.
- **Por qué los records son estáticos:** un record anidado es **implícitamente `static`** según el lenguaje Java. No necesita una instancia de `Dtos`.

### 2.2 Constante `SIN_NUL` (línea 17)

```java
static final String SIN_NUL = "[^\u0000]*";
```

| Aspecto | Explicación |
|---|---|
| Visibilidad | De paquete (sin modificador): la ven solo las clases de `seguridad.web.dto`. Al usarla en anotaciones del mismo archivo no hace falta más. |
| `static final` | Es una constante de compilación. Las anotaciones exigen valores constantes, y esta lo es. |
| Valor | El compilador convierte `\u0000` en el carácter NUL (U+0000) **antes** de compilar, porque es un escape Unicode. La expresión regular resultante, `[^NUL]*`, significa «cualquier cantidad de caracteres que no sean NUL». |
| Para qué | La Javadoc de la línea 16 lo explica: PostgreSQL no admite U+0000 en campos de texto. Sin este control, un NUL llegaría al SQL y provocaría un **500**. Con `@Pattern(regexp = SIN_NUL)`, Bean Validation lo rechaza antes con un **400**. |
| Evidencia | `AuthIT.elCaracterNulEnLasEntradasDa400EnLugarDeError500` envía un NUL en el correo, en el dominio y en la contraseña, y espera 400. |

### 2.3 Constructor `private Dtos()` (líneas 19–20)

- **Firma:** `private Dtos() { }`, vacío.
- **Propósito:** impedir `new Dtos()`. La clase no tiene estado ni comportamiento propio.
- **Si no existiera:** Java generaría un constructor público implícito y se podrían crear instancias sin sentido. No sería un fallo de seguridad, pero sí de diseño.

### 2.4 Constante `CODIGO_MFA` (línea 121)

`static final String CODIGO_MFA = "\\d{6}|[A-Za-z2-7]{5}-?[A-Za-z2-7]{5}"`: seis dígitos, o un código de recuperación de 5 + 5 caracteres Base32 con guion opcional. Pertenece a los DTO de MFA. Se usa en `OperacionMfaRequest` y `RevocarFactorRequest` (`17_DTOS_ADMIN_MFA_AUDITORIA.md` §1.6–1.7). Está duplicada en `MfaController.VerificarRequest` (H-36).

---

## 3. Qué es un `record` en Java (base para todo lo que sigue)

`public record LoginRequest(String dominio, UUID organizacionId, String correo, String password) { … }` declara una **clase especial, inmutable**.

| Concepto | Qué es | En `LoginRequest` |
|---|---|---|
| **Record** | Una clase `final` cuyo estado lo definen sus **componentes** | `LoginRequest` |
| **Componente** | Cada elemento entre los paréntesis de la cabecera, con un tipo y un nombre | `dominio`, `organizacionId`, `correo`, `password` |
| **Atributo (campo)** | Java crea un campo `private final` por componente | `private final String dominio;` y los demás (implícitos) |
| **Constructor canónico** | Java crea un constructor con todos los componentes en orden | `new LoginRequest(dominio, organizacionId, correo, password)` (implícito) |
| **Accesor** | Un método **público** por componente, con el mismo nombre y **sin** prefijo `get` | `dominio()`, `organizacionId()`, `correo()`, `password()` (implícitos) |
| **`equals` / `hashCode`** | Comparación por el valor de todos los componentes | Implícitos |
| **`toString`** | Por defecto, `LoginRequest[dominio=…, …, password=…]` | **Sobrescrito** para ocultar la contraseña |
| **Método declarado** | Un método escrito a mano en el cuerpo del record | `isIdentificadorUnico()` y `toString()` |

Diferencias clave que no deben confundirse:
- un **componente** no es un método, aunque genere un accesor con su nombre;
- el **constructor** crea el objeto; los **métodos** operan sobre él;
- un record **no** tiene *setters*: tras construirlo, sus valores no cambian.

---

## 4. `LoginRequest` (líneas 22–39)

### 4.1 Identificación del record

| Campo | Valor |
|---|---|
| Firma | `public record LoginRequest(String dominio, UUID organizacionId, String correo, String password)` |
| Líneas | 23–39 (la Javadoc está en la 22) |
| Anotaciones del tipo | Ninguna. Las anotaciones van sobre los componentes y sobre un método. |
| Responsabilidad | Ser el cuerpo JSON de `POST /api/auth/login` |
| Javadoc | «Se identifica la organización por dominio o por UUID: exactamente uno.» |

### 4.2 Componentes, tipos y validaciones

| Componente | Tipo | Anotaciones | Significado | ¿Admite `null`? |
|---|---|---|---|---|
| `dominio` | `String` | `@Size(max = 255)`, `@Pattern(regexp = SIN_NUL)` | Dominio de la organización (por ejemplo, `empresa.bo`) | **Sí**: `@Size` y `@Pattern` consideran válido el `null`. Si falta, lo decide `isIdentificadorUnico`. |
| `organizacionId` | `UUID` | Ninguna | Identificador de la organización, como alternativa al dominio | Sí |
| `correo` | `String` | `@NotBlank`, `@Size(max = 320)`, `@Pattern(SIN_NUL)` | Correo del usuario | **No**: `@NotBlank` rechaza `null`, `""` y los espacios. |
| `password` | `String` | `@NotBlank`, `@Size(max = 128)`, `@Pattern(SIN_NUL)` | Contraseña en claro, tal como la escribió la persona | No |

Qué hace cada anotación (**Bean Validation**, `jakarta.validation.constraints`):

| Anotación | Regla | Por qué en este campo |
|---|---|---|
| `@NotBlank` | No `null`, no vacía y no solo espacios en blanco | Sin correo o contraseña no hay login posible |
| `@Size(max = N)` | Longitud ≤ N; `null` se acepta | Limita el tamaño de entrada. 320 es la longitud máxima práctica de un correo (RFC 5321: 64 + 1 + 255); 255, el máximo de un nombre de dominio; 128 coincide con el límite de las demás contraseñas del sistema. |
| `@Pattern(regexp = SIN_NUL)` | Debe coincidir con la expresión **completa**; `null` se acepta | Rechaza U+0000 (§2.2) |
| `@AssertTrue` (sobre el método, §4.3) | El valor devuelto debe ser `true` | Valida una regla **entre dos campos** |

Hay dos ausencias que conviene conocer:
- `correo` **no** tiene `@Email` en el backend; el formato se valida en el frontend (`loginSchema.ts`, `.email(...)`). Un correo con un formato extraño simplemente no encuentra usuario y responde 401.
- `password` no tiene longitud mínima en el DTO, a propósito: la contraseña se compara, no se crea. La política (mínimo de 15) se aplica al **crearla o cambiarla**. Una contraseña de más de 72 bytes llega a BCrypt; la prueba `AuthServiceTest.passwordDemasiadoLargaParaBcryptSeTrataComoCredencialInvalida` confirma que se trata como credencial inválida.

**Cómo se propagan las anotaciones de un componente.** En un record, una anotación escrita sobre un componente se copia a los elementos generados que su `@Target` admite. Las restricciones de Jakarta admiten campo, método, parámetro y uso de tipo. Hibernate Validator valida las restricciones del **campo**. El accesor `dominio()` no es un *getter* JavaBeans (no empieza por `get` ni `is`), así que no se cuenta dos veces.

La prueba `LoginRequestValidationTest.aceptaDominioOUuidPeroNoAmbosNiNinguno` cuenta exactamente **1** violación en los casos inválidos, lo que es coherente con esta explicación. El detalle interno de Hibernate Validator no se leyó: POR_VERIFICAR si se quiere citar con autoridad.

### 4.3 Método `isIdentificadorUnico()` (líneas 29–32)

#### A. Identificación

| Campo | Valor |
|---|---|
| Firma | `public boolean isIdentificadorUnico()` |
| Contenedor | `record Dtos.LoginRequest` |
| Líneas | 29 (anotación) y 30–32 (cuerpo) |
| Modificadores | `public`, de instancia |
| Retorno | `boolean` |
| Anotación | `@AssertTrue(message = "Indique dominio u organizacionId, exactamente uno")` |
| Responsabilidad | Exigir que la organización se identifique de **una sola** forma |

#### B. Propósito

`AuthService.login` decide cómo resolver la organización con `porDominio`. Si llegaran **ambos** identificadores, habría que elegir uno arbitrariamente, y podrían contradecirse. Si no llegara **ninguno**, no habría organización y el servicio fallaría.

Una anotación de un solo campo no puede expresar «uno y solo uno de dos». Por eso se usa un **método validado**.

Pertenece al record porque es una regla sobre sus propios datos. Si no existiera:
- con ambos identificadores, el servicio usaría el dominio e ignoraría el UUID en silencio;
- con ninguno, llamaría a `findByIdAndDeletedAtIsNull(null)`, lo que en Spring Data provoca un error de argumento (previsiblemente un 500; POR_VERIFICAR).

#### C. Entradas

No recibe parámetros. Lee dos componentes de la instancia: `dominio` (puede ser `null`, `""`, espacios o texto) y `organizacionId` (puede ser `null` o un UUID).

#### D. Ejecución paso a paso

```java
return (dominio != null && !dominio.isBlank()) ^ (organizacionId != null);
```

1. `dominio != null` evita una `NullPointerException` en el paso siguiente. `&&` es **cortocircuito**: si es falso, no se evalúa `isBlank()`.
2. `!dominio.isBlank()`: un dominio de solo espacios se considera **ausente**. `isBlank()` (Java 11 o posterior) es verdadero para una cadena vacía o de espacios en blanco.
3. Resultado del lado izquierdo, `A`: «hay un dominio útil».
4. `organizacionId != null` da `B`: «hay un UUID».
5. `A ^ B`: **XOR** lógico, verdadero solo si **exactamente uno** de los dos es verdadero.

**Por qué `^` y no `||` o `&&`.** `||` aceptaría ambos a la vez; `&&` exigiría ambos. Solo `^` expresa «uno u otro, pero no los dos».

Con operandos `boolean`, `^` es el XOR lógico, no el XOR de bits, y evalúa los dos lados. Aquí eso no importa, porque ninguno tiene efectos secundarios.

#### E. Dependencias y conexiones

- **Quién lo invoca.** No lo llama ningún código de IncideSec. Lo invoca el **validador** de Bean Validation (Hibernate Validator) cuando valida el objeto:
  1. Spring MVC lo dispara, porque `AuthController.login` declara `@Valid @RequestBody LoginRequest req` (`AuthController.java:55`);
  2. `@AssertTrue` está sobre un método con nombre de *getter* JavaBeans (`is` + `IdentificadorUnico`, que devuelve `boolean`);
  3. por eso el validador lo trata como la **propiedad** `identificadorUnico` y llama al método para obtener su valor.
- **Qué pasaría si no siguiera la convención.** Si el método se llamara `identificadorValido()`, sin el prefijo `is`, Bean Validation no lo trataría como propiedad y la anotación **no se evaluaría**. Es una explicación del estándar JavaBeans y Bean Validation, coherente con las pruebas que lo ejercitan.

#### F. Salida y efectos

| `dominio` | `organizacionId` | A | B | Retorno | Consecuencia |
|---|---|---|---|---|---|
| `null` | `null` | false | false | **false** | 400 `VALIDACION_FALLIDA` |
| `""` o `"   "` | `null` | false | false | **false** | 400 |
| `"empresa.bo"` | `null` | true | false | **true** | Válido: login por dominio |
| `null` | UUID | false | true | **true** | Válido: login por UUID |
| `"   "` | UUID | false | true | **true** | Válido: el servicio usa el UUID, porque `porDominio` aplica la misma regla `isBlank` |
| `"empresa.bo"` | UUID | true | true | **false** | 400 |

No tiene efectos secundarios: no modifica nada. Es un método puro.

#### G. Ejemplo práctico (ilustrativo)

```json
{"dominio":"empresa.bo","organizacionId":"7c9e6679-7425-40de-944b-e07fc1f90ae7","correo":"ana@empresa.bo","password":"…"}
```

`isIdentificadorUnico()` devuelve `false`, la validación falla y la respuesta es 400 `VALIDACION_FALLIDA`.

**Cuerpo exacto de la respuesta (deducido):** `GlobalExceptionHandler.handleMethodArgumentNotValid` (líneas 68–76) lista **solo los nombres de campo** de los `FieldError`. Una violación sobre la propiedad `identificadorUnico` es un error de **campo**, así que el detalle previsto es `"Solicitud invalida. Campos: identificadorUnico."`. El texto del `message` de la anotación aparecería solo si fuera un error **global** (de clase).

Esta salida exacta **no** está probada: `AuthIT.loginExigeExactamenteUnIdentificadorDeOrganizacion` comprueba solo `status 400` y `codigo = VALIDACION_FALLIDA`. POR_VERIFICAR.

#### H. Justificación técnica

| Opción | Ventaja | Inconveniente |
|---|---|---|
| Método con `@AssertTrue` (la actual) | Simple; sin clases extra; la regla vive junto a los datos | El mensaje no llega al cliente (ver G); depende de la convención `is…` |
| Restricción de clase propia (`@IdentificadorUnico` con su `ConstraintValidator`) | Error global con mensaje | Más código |
| Validar en el servicio | Explícito | Mezcla validación de entrada con lógica de negocio; contradice `CLAUDE.md` («Validación de entradas» en la capa web) |

No hay una decisión documentada sobre esta elección concreta; las razones de la tabla son técnicas generales.

#### I. Pruebas

| Prueba | Tipo | Qué cubre |
|---|---|---|
| `backend/src/test/java/com/incidesec/backend/seguridad/web/LoginRequestValidationTest.java`, método `aceptaDominioOUuidPeroNoAmbosNiNinguno` (líneas 30–36) | Unitaria (validador real, sin Spring) | Dominio solo, 0 errores; UUID solo, 0; ambos, 1; ninguno, 1; dominio `"  "`, 1 |
| `AuthIT.loginExigeExactamenteUnIdentificadorDeOrganizacion` (líneas 92–104) | Integración (MockMvc y `Incidesec_test`) | Ambos y ninguno → 400 `VALIDACION_FALLIDA` |
| `AuthIT.loginPorOrganizacionIdTambienFunciona` | Integración | Solo UUID → login correcto |

**No cubierto por ninguna prueba localizada:** espacios en el dominio junto con un UUID (escenario de la quinta fila de F), y el texto exacto del detalle del error. Ejecución en esta fase: ninguna.

### 4.4 Método `toString()` de `LoginRequest` (líneas 34–38)

| Campo | Valor |
|---|---|
| Firma | `@Override public String toString()` |
| Retorno | `"LoginRequest[dominio=" + dominio + ", organizacionId=" + organizacionId + ", correo=" + correo + ", password=***]"` |

- **Propósito.** El `toString` que Java genera para un record incluye **todos** los componentes, también `password`. Si un objeto se registra en un log, se concatena en un mensaje de excepción o se inspecciona en una herramienta de depuración, la contraseña aparecería. Al sobrescribirlo, se muestran `dominio`, `organizacionId` y `correo`, y la contraseña se sustituye por el literal `***`.
- **Entradas:** ninguna.
- **Salida:** una cadena. No tiene efectos.
- **Límite:** el correo **sí** aparece. Es un dato personal, no un secreto.
- **Evidencia:** `FugasDeSecretosTest.toStringDeLasPeticionesOcultaLaContrasena` (unitaria).

### 4.5 Métodos implícitos relevantes

| Método implícito | Uso real |
|---|---|
| Constructor canónico `LoginRequest(String, UUID, String, String)` | Lo invoca **Jackson** al convertir el JSON en objeto (Spring MVC, `@RequestBody`). En las pruebas se llama directamente: `new LoginRequest("empresa.example", null, …)`. |
| `dominio()`, `organizacionId()`, `correo()`, `password()` | `AuthService.login` los usa (líneas 63–68 y 96) |
| `equals` / `hashCode` | Sin uso relevante localizado |

**Cómo se construye el objeto.**
1. El cliente envía JSON.
2. El convertidor HTTP de Spring MVC usa Jackson.
3. Jackson llama al constructor canónico del record, emparejando las propiedades JSON con los nombres de los componentes.
4. Un UUID mal formado en `organizacionId` hace fallar la conversión. Spring lanza `HttpMessageNotReadableException`, que `GlobalExceptionHandler.handleExceptionInternal` convierte en 400 `SOLICITUD_INVALIDA`.

Qué hace Jackson con propiedades JSON desconocidas depende de la configuración por defecto de Spring Boot 4 y Jackson 3. POR_VERIFICAR.

### 4.6 Recorrido completo de `LoginRequest`

```mermaid
sequenceDiagram
    participant R as React (authApi.login)
    participant J as Jackson (Spring MVC)
    participant V as Bean Validation (@Valid)
    participant C as AuthController.login
    participant S as AuthService.login
    participant H as GlobalExceptionHandler
    R->>J: JSON {dominio, correo, password}
    J->>J: new LoginRequest(...) (constructor canonico)
    J-->>V: objeto
    V->>V: @NotBlank/@Size/@Pattern en campos; isIdentificadorUnico() por @AssertTrue
    alt alguna violacion
        V->>H: MethodArgumentNotValidException
        H-->>R: 400 VALIDACION_FALLIDA (solo nombres de campo)
    else valido
        V->>C: login(req, http, res, modo)
        C->>S: login(req, remoteAddr)
        S->>S: correo.trim().toLowerCase(); dominio.trim().toLowerCase()
        Note over S: la contrasena solo va a encoder.matches; nunca se registra
    end
```

**Cuándo se valida.** Antes de que el método del controlador se ejecute. Lo hace el resolvedor de argumentos `@RequestBody` de Spring MVC cuando encuentra `@Valid`. Si los datos no son válidos, el controlador **no** se ejecuta y el servicio no ve nada.

**Qué pasa con los datos dentro del servicio** (`AuthService.login`, ver `04_AUTHCONTROLLER_Y_AUTHSERVICE.md` §2.2):
- el correo y el dominio se normalizan con `trim` y `toLowerCase(Locale.ROOT)`;
- la contraseña solo se pasa a `PasswordEncoder.matches`. No se guarda ni se audita ni se registra.

**Mecanismos que evitan exponer datos sensibles:**
1. `toString` sin la contraseña.
2. `GlobalExceptionHandler` nunca devuelve los valores rechazados (comentario de la línea 67).
3. `AuthService` audita solo **códigos de motivo** (`CLAVE_INCORRECTA`…), nunca la contraseña.
4. Sin organización resoluble, solo se escribe un `log.warn` con una correlación aleatoria, sin el correo.

**Resultado del proceso completo:**
- con datos válidos, una `ResultadoLogin` que termina en cookies (ver el lote 1);
- con datos inválidos, un 400 sin pistas.

### 4.7 Defensa de `LoginRequest`

**En un minuto.** `LoginRequest` es un record de Java, es decir, una clase inmutable que el lenguaje completa sola con su constructor, sus accesores, `equals`, `hashCode` y `toString`. Representa el JSON del login. Sus anotaciones de Bean Validation exigen correo y contraseña no vacíos, con longitudes máximas y sin el carácter NUL, que PostgreSQL no admite. El método `isIdentificadorUnico`, marcado con `@AssertTrue`, usa un XOR para exigir que la organización llegue por dominio **o** por UUID, nunca por los dos ni por ninguno. Spring valida todo esto antes de entrar al controlador gracias a `@Valid`, y si algo falla responde 400 sin repetir los datos. Su `toString` oculta la contraseña.

**Preguntas difíciles:**

1. *«¿`LoginRequest` es una función?»*
   No. Es un **record**, un tipo, con cuatro componentes y dos métodos declarados (`isIdentificadorUnico` y `toString`).
2. *«¿Quién llama a `isIdentificadorUnico`?»*
   Ningún código propio. Lo llama el validador al validar la propiedad `identificadorUnico`, porque el método sigue la convención `is…` y está anotado con `@AssertTrue`.
3. *«¿Por qué XOR?»*
   Porque la regla es «exactamente uno». La tabla de §4.3 F muestra que `||` aceptaría ambos.
4. *«¿Qué pasa si envío `dominio` con espacios y un UUID?»*
   `isBlank()` trata los espacios como ausencia: el resultado es `true` y el servicio usa el UUID. Ninguna prueba localizada lo cubre.
5. *«¿Por qué no hay `@Email`?»*
   Un correo mal formado no puede existir como usuario y la respuesta es el mismo 401. El frontend sí valida el formato.

**Errores que debe evitar:**
- Llamar al método `identificadorValido`.
- Decir que «el record valida solo»: valida Bean Validation, gracias a `@Valid`.
- Decir que el mensaje «Indique dominio u organizacionId…» llega al cliente (ver §4.3 G).
- Decir que el DTO aplica la política de contraseñas.

---

## 5. `LoginResponse` (líneas 41–67)

### 5.1 Identificación y componentes

`public record LoginResponse(String accessToken, String tokenType, long expiresIn, boolean mfaRequerido, UUID desafioId, String metodoMfa, boolean correoLocal)`

Las Javadoc de las líneas 41–42 dicen:
- `accessToken` es `null` por defecto, porque la sesión viaja en una cookie;
- con un segundo factor pendiente, `mfaRequerido = true` y llega `desafioId`;
- `correoLocal` indica que el código se quedó en una captura SMTP local (Mailpit).

| Componente | Tipo | Valor en sesión normal | Valor con MFA pendiente | Significado |
|---|---|---|---|---|
| `accessToken` | `String` | `null`; en laboratorio, el token | `null` | Token, solo en modo laboratorio |
| `tokenType` | `String` | `null`; en laboratorio, `"Bearer"` | `null` | Tipo de token |
| `expiresIn` | `long` | `ttl` en segundos (28 800) | `0` | Vida de la sesión |
| `mfaRequerido` | `boolean` | `false` | `true` | ¿Falta el segundo factor? |
| `desafioId` | `UUID` | `null` | El id del desafío | Para `/mfa/verificar` |
| `metodoMfa` | `String` | `null` | `"TOTP"` o `"CORREO"` | Método del desafío |
| `correoLocal` | `boolean` | `false` | `true` si es correo con captura local | Aviso de laboratorio |

Los nombres `accessToken`, `tokenType` y `expiresIn` recuerdan la etapa JWT (D5, superada por D99). Se conservan en el contrato; no hay una fuente que explique por qué.

**Serialización.** Al devolverlo un `@RestController`, Jackson escribe un JSON con un campo por componente, leído mediante los accesores. Que se incluyan los campos `null` (en lugar de omitirlos) depende de la configuración de Jackson; el ejemplo del lote 1 muestra `"accessToken":null` (POR_VERIFICAR con una respuesta real).

### 5.2 `static LoginResponse completo(String token, long expiresIn)` (líneas 45–48)

| Apartado | Contenido |
|---|---|
| Firma | `public static LoginResponse completo(String token, long expiresIn)` |
| Propósito | Construir la respuesta de un login **completado**, con la sesión emitida |
| Entradas | `token`: `null` en el uso real (`EmisorSesion.java:55` pasa `null`). `expiresIn`: los segundos de vida. |
| Ejecución | `new LoginResponse(token, token == null ? null : "Bearer", expiresIn, false, null, null, false)`. El ternario evita anunciar `"Bearer"` cuando no hay token. |
| Salida | Un record nuevo. Sin efectos. |
| Usado por | `EmisorSesion.emitir` |
| Ejemplo | `completo(null, 28800)` → `{accessToken:null, tokenType:null, expiresIn:28800, mfaRequerido:false, desafioId:null, metodoMfa:null, correoLocal:false}` |
| Pruebas | `EmisorSesionTest.emiteTokenOpacoGuardaSoloSuHashYNoLoPoneEnElCuerpo`; `SesionCookieIT.loginNoLlevaTokenEnElCuerpoYEmiteLaCookieHttpOnlyYLaXsrf` |

### 5.3 `LoginResponse conToken(String token)` (líneas 50–52)

| Apartado | Contenido |
|---|---|
| Firma | `public LoginResponse conToken(String token)`, de instancia |
| Propósito | Devolver una **copia** con el token en el cuerpo (los records son inmutables, así que no se modifica el original) |
| Ejecución | `new LoginResponse(token, "Bearer", expiresIn, mfaRequerido, desafioId, metodoMfa, correoLocal)` |
| Usado por | Solo `SesionCookies.responder` (línea 117), y solo si `bearerHabilitado` y la cabecera `X-Incidesec-Token-Mode: body` |
| Riesgo | Expone el token en JSON. Por eso está restringido al perfil `test` (D106). |
| Pruebas | `SesionCookiesTest.elTokenSoloEntraAlCuerpoEnModoLaboratorio` |

### 5.4 `static LoginResponse requiereMfa(UUID desafioId, String metodo)` (líneas 54–56)

Una sobrecarga de comodidad: llama a `requiereMfa(desafioId, metodo, false)`. **No se usa en el código principal**: `MfaService.java:175` usa la versión de tres parámetros. Solo la usan las pruebas, en `SesionCookiesTest.java:165` y `AuthServiceTest.java:231`.

### 5.5 `static LoginResponse requiereMfa(UUID desafioId, String metodo, boolean correoLocal)` (líneas 58–60)

| Apartado | Contenido |
|---|---|
| Ejecución | `new LoginResponse(null, null, 0, true, desafioId, metodo, correoLocal)` |
| Significado | No hay sesión todavía: token nulo, `expiresIn = 0` y `mfaRequerido = true` |
| Usado por | `MfaService.iniciarLogin`: `LoginResponse.requiereMfa(id, f.tipo(), correo && mailer.capturaLocal())` |
| Qué hace el frontend | `AuthProvider.tsx:125` lee `mfaRequerido` y `desafioId` y muestra `MfaStep` |

### 5.6 `toString()` (líneas 62–66)

Devuelve `"LoginResponse[accessToken=***, tokenType=…, expiresIn=…, mfaRequerido=…]"`. Oculta **siempre** el token, aunque sea `null`, y omite `desafioId`, `metodoMfa` y `correoLocal`. **No se localizó ninguna prueba** de este `toString`: `FugasDeSecretosTest` cubre `LoginRequest` y `CrearUsuarioRequest` (líneas 30–31), pero no `LoginResponse`.

### 5.7 Defensa de `LoginResponse`

- **En un minuto:** es la respuesta del login. Indica si la sesión ya existe (`mfaRequerido = false`, `expiresIn` > 0) o si falta el segundo factor (`desafioId`). El token no viaja aquí: va en la cookie HttpOnly, salvo en el laboratorio.
- **Pregunta:** *«¿Por qué `expiresIn` si el token no viaja?»* Informa al frontend de la vida máxima. La validez real la decide la base.
- **Error que debe evitar:** decir que `tokenType: "Bearer"` significa que se usa JWT.

---

## 6. `PerfilResponse` (líneas 68–71)

`public record PerfilResponse(UUID usuarioId, UUID organizacionId, String organizacion, String correo, String nombre, List<String> roles, List<String> permisos, boolean cambioPasswordRequerido, java.time.Instant passwordVenceEn, boolean mfaInscripcionRequerida, boolean primerAcceso)`

No tiene métodos declarados; solo los implícitos.

| Componente | Origen en `AuthService.perfil` / `AuthController.me` | Significado |
|---|---|---|
| `usuarioId`, `organizacionId`, `correo`, `nombre` | `UsuarioAutenticado` (`p`) | Identidad |
| `organizacion` | `organizaciones.findByIdAndDeletedAtIsNull(...).map(getNombre).orElse("")` | Nombre visible de la organización |
| `roles` | `usuarios.rolesDe(org, usuario)`, SQL nativo ordenado por código | Códigos de rol |
| `permisos` | `AuthController.me`: las autoridades `PERM_*` sin el prefijo, ordenadas | `[]` con la autoridad restringida por contraseña |
| `cambioPasswordRequerido` | `politicas.estadoPassword(u, now).cambioRequerido()` | Cambio obligatorio o contraseña vencida |
| `passwordVenceEn` | `estado.venceEn()` | `null` si no hay rotación (Javadoc de la línea 68) |
| `mfaInscripcionRequerida` | `!cambioRequerido && mfa.inscripcionRequerida(u)` | Debe inscribir un segundo factor |
| `primerAcceso` | `usuarios.contarInicios(org, usuario) <= 1` | Primer login completado |

Lo usa el frontend: `frontend/src/features/auth/permisos.ts:66–67` normaliza `cambioPasswordRequerido`, `passwordVenceEn`, `mfaInscripcionRequerida` y `primerAcceso`.

Detalle: `List<String>` en un record **no** es inmutable por sí mismo; la inmutabilidad del record es superficial. Las listas vienen de `toList()` (inmutable) en `me()` y del resultado de la consulta en `rolesDe`; si esta última es mutable queda POR_VERIFICAR. No es un riesgo práctico, porque el objeto se serializa y se descarta.

Pruebas: `AuthIT.perfilDevuelveRolesPermisosYNuncaHashNiToken` y `AuthIT.perfilIndicaPrimerAccesoSoloEnElPrimerLoginCompletado`.

---

## 7. `CambioPasswordRequest` (líneas 74–82)

`public record CambioPasswordRequest(@NotBlank @Size(max=128) @Pattern(SIN_NUL) String passwordActual, @NotBlank @Size(max=128) @Pattern(SIN_NUL) String passwordNueva)`

- **Componentes:** dos contraseñas en claro, obligatorias, de como máximo 128 caracteres y sin NUL. La política (15 caracteres como mínimo, 72 bytes como máximo y clases de caracteres) **no** está aquí: la aplica `PoliticaPassword.motivos` en `CambioPasswordService`.
- **`toString()` (líneas 78–81):** `"CambioPasswordRequest[passwordActual=***, passwordNueva=***]"`, que oculta ambas.
- **Recibido por:** `AuthController.cambiarPassword(@Valid @RequestBody CambioPasswordRequest req)` (`AuthController.java:46`), que lo pasa a `CambioPasswordService.cambiar` (ver `03_FLUJOS_COMPLETOS.md` §8).
- **Pruebas:** `CambioPasswordIT`, para el flujo. Ninguna prueba localizada cubre este `toString`: `FugasDeSecretosTest` no incluye `CambioPasswordRequest`.

---

## 8. Records explicados en otros documentos (antes «INVENTARIADOS»)

> **Actualizado el 2026-11-20 (lote 5).** Los 24 records de esta tabla ya están explicados: 4 en `08_POLITICA_AUTENTICACION.md` §5 (lote 4) y 20 en `17_DTOS_ADMIN_MFA_AUDITORIA.md` (lote 5). La columna «Lote previsto» se conserva como registro histórico. La observación sobre `confirmarRotacionCorta` se trató en `08_POLITICA_AUTENTICACION.md` §5.

| Línea | Record | `toString` propio | Lote previsto |
|---|---|---|---|
| 85 | `ActualizarPoliticaRequest` (14 componentes con `@NotNull`, `@Min`, `@Max` y `@Pattern`) | Sí | Políticas |
| 110 | `ReautenticacionRequest` | Sí | Políticas y administración |
| 118 | `MetodosMfaDisponibles` | No | MFA |
| 125 | `InscripcionTotpResponse` | Sí (oculta el secreto y la URI) | MFA |
| 132 | `ConfirmarTotpRequest` | Sí | MFA |
| 140 | `CodigosRecuperacionResponse` | Sí | MFA |
| 147 | `InscripcionCorreoResponse` | No | MFA |
| 150 | `ConfirmarCorreoRequest` | Sí | MFA |
| 158 | `OperacionMfaRequest` | Sí | MFA |
| 167 | `RevocarFactorRequest` | Sí | MFA |
| 175 | `FactorMfaResponse` | No | MFA |
| 180 | `MfaEstadoResponse` | No | MFA |
| 184 | `PoliticaAutenticacionResponse` | No | Políticas |
| 192 | `UsuarioResponse` | No | Administración |
| 195 | `CrearUsuarioRequest` (con `@Email`) | Sí | Administración |
| 207 | `EstadoRequest` | No | Administración |
| 210 | `AsignarRolesRequest` | No | Administración |
| 213 | `RolResponse` | No | RBAC |
| 216 | `CrearRolRequest` | No | RBAC |
| 222 | `ActualizarRolRequest` | No | RBAC |
| 225 | `PermisosRolRequest` | No | RBAC |
| 228 | `PermisoResponse` | No | RBAC |
| 231 | `AuditoriaResponse` | No | Auditoría |
| 236 | `PaginaResponse<T>` (genérico) | No | Auditoría |

**Observación (no corregida).** La Javadoc de `ActualizarPoliticaRequest` describe `confirmarRotacionCorta`, el último componente, sin ninguna anotación, así que admite `null`. Cómo trata `null` el servicio queda POR_VERIFICAR en el lote de políticas.
