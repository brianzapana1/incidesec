# Lote 4 (parte B): cambio de contraseña, reglas de contraseña, vencimiento e historial

**Alcance:**
- `CambioPasswordService`;
- `PoliticaPassword`;
- `PoliticaVencimiento`;
- la entidad `HistorialContrasena`;
- `HistorialContrasenaRepository`.

Se aplica la plantilla A–J. Código leído completo el 2026-11-19 (HEAD `2fd509b`). El esquema citado es `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql`. **No se ejecutó ninguna prueba.**

| Archivo | Líneas | Elementos (inventario automático comprobado a mano) |
|---|---|---|
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/CambioPasswordService.java` | 116 | La clase, 10 campos, el constructor, `cambiar`, `aplicar` y `coincide` |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/PoliticaPassword.java` | 69 | La clase, 2 constantes, el constructor privado, `motivos` y `validar` |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/PoliticaVencimiento.java` | 50 | La clase, el constructor privado, `fechaVencimiento`, `vencimiento`, `vencida` y `venceEn` |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/HistorialContrasena.java` | 44 | La clase, 5 campos, 2 constructores y `getPasswordHash` |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/HistorialContrasenaRepository.java` | 18 | La interfaz y `ultimos` |

El flujo funcional completo está en `../03_FLUJOS_COMPLETOS.md` §8, y su controlador en `04_AUTHCONTROLLER_Y_AUTHSERVICE.md` §1.2. Aquí se explica el código.

---

# 1. `CambioPasswordService.java`

## 1.0 La clase y sus campos

**Javadoc (líneas 25–30)**, que fija cuatro reglas:
1. Es el cambio de la contraseña **propia**, que puede hacer cualquier usuario autenticado, también con la contraseña vencida.
2. La transacción es **programática**: el fallo de la contraseña actual se audita **fuera** de ella, porque dentro competiría con el bloqueo de la fila del usuario.
3. «Nunca se compara por igualdad de hashes (están salados): siempre `PasswordEncoder.matches`».
4. Nunca se registra ni se devuelve una contraseña ni un hash.

| Campo | Línea | Uso |
|---|---|---|
| `usuarios` | 34 | `bloquear` y `saveAndFlush` |
| `historial` | 35 | `ultimos` y `save` |
| `politicas` | 36 | `efectiva` |
| `encoder` | 37 | `matches` y `encode` (BCrypt) |
| `sesiones` | 38 | `SesionService.revocarOtras` |
| `auditoria` | 39 | `registrar` y `registrarAtomico` |
| `limitador` | 40 | `reservar` y `reiniciar` |
| `maxIntentos` | 41 | `props.login().maxIntentosCuenta()` (5) |
| `tx` | 42 | `TransactionTemplate` |
| `rotador` | 43 | `RotadorSesion` |

## 1.1 Constructor (líneas 45–58)

Recibe 10 parámetros por inyección. Calcula `maxIntentos` y `tx = new TransactionTemplate(tm)` (propagación `REQUIRED`). Sin efectos.

## 1.2 `public void cambiar(UsuarioAutenticado actor, CambioPasswordRequest req)` (líneas 60–78)

### A. Identificación

| Campo | Valor |
|---|---|
| Firma | `public void cambiar(UsuarioAutenticado actor, CambioPasswordRequest req)` |
| Anotaciones | **Ninguna** (no es `@Transactional`) |
| Llamado por | `AuthController.cambiarPassword` (`seguridad/web/AuthController.java:47`) |

### B. Propósito

Orquesta tres fases con **transacciones distintas**:
1. limitar los intentos;
2. aplicar el cambio de forma atómica;
3. rotar la sesión y limpiar el contador.

### C. Entradas

- `actor`: el principal. Puede tener `CAMBIO_PASSWORD_PENDIENTE`.
- `req`: el DTO validado. Ambas contraseñas son `@NotBlank`, de 128 caracteres como máximo y sin NUL.

### D. Ejecución

| Líneas | Paso | Motivo |
|---|---|---|
| 61 | `clave = "pw:" + actor.usuarioId()` | Un contador por usuario |
| 62–65 | `espera = limitador.reservar(clave, maxIntentos)`; si es mayor que 0, 429 `DEMASIADOS_INTENTOS` con `Retry-After` | Impide probar contraseñas actuales con una sesión robada. Cada intento consume un cupo hasta que uno acierte. |
| 66–67 | `tx.executeWithoutResult(s -> aplicar(actor, req))` | El cambio, en una transacción; ver §1.3 |
| 68–74 | `catch (ApiException e)`: si `e.getCodigo()` es `PASSWORD_ACTUAL_INCORRECTA`, `auditoria.registrar(..., "CAMBIO_PASSWORD_FALLIDO", "usuario", actorId, "PASSWORD_ACTUAL_INCORRECTA")`; después, `throw e` | La transacción **ya terminó con rollback**, así que la auditoría (`REQUIRES_NEW`) se escribe sin competir con el bloqueo de la fila. Los demás errores (`PASSWORD_DEBIL`, `PASSWORD_REUTILIZADA`, `NO_ENCONTRADO`) **no** se auditan aquí. |
| 75–76 | `rotador.rotar(actor)` | Solo se llega aquí si la transacción confirmó. Cambia el identificador de la sesión actual y emite las cookies nuevas (ver `05_EMISION…` §3). |
| 77 | `limitador.reiniciar(clave)` | Cupo limpio tras el éxito |

### E–F. Salida y efectos

`void`. Las excepciones se propagan al controlador y de ahí a `GlobalExceptionHandler`.

| Resultado | Efectos |
|---|---|
| Éxito | El cambio confirmado (§1.3), la rotación (`UPDATE sesiones.token_hash` y dos `Set-Cookie`) y el limitador reiniciado |
| Fallo de la contraseña actual | Rollback, auditoría `CAMBIO_PASSWORD_FALLIDO` y un cupo consumido |
| Otros fallos | Rollback y un cupo consumido, sin auditoría |

**Excepción no controlada después del commit.** Si `rotador.rotar` fallara (por ejemplo, la base caída justo después), la contraseña quedaría cambiada y la sesión seguiría con el token anterior. Las **otras** sesiones ya estarían revocadas. Es un caso borde sin prueba (ver `05_EMISION…` §3.2 F).

### G. Escenarios

| Caso | Respuesta HTTP final |
|---|---|
| Correcto | 204 con dos `Set-Cookie` |
| Contraseña actual incorrecta | 400 `PASSWORD_ACTUAL_INCORRECTA`, auditado |
| La nueva no cumple la política | 400 `PASSWORD_DEBIL` con `motivos` |
| Repetir la actual o una del historial | 409 `PASSWORD_REUTILIZADA` |
| Sexto intento en la ventana | 429 |

### I. Pruebas

`CambioPasswordIT`:
- `claveActualIncorrectaDa400NuncaDa401NiCambiaNadaYSeAudita`
- `despuesDeVariosIntentosFallidosElLimiteDa429`
- `revocaLasDemasSesionesYConservaLaActual`

`SesionCookieIT.elCambioDeContrasenaRotaElIdentificadorYElValorAnteriorDejaDeServir`.

## 1.3 `private void aplicar(UsuarioAutenticado actor, CambioPasswordRequest req)` (líneas 80–107)

### A–B

Es privado y se ejecuta dentro de `tx`. Contiene todas las escrituras del cambio, que se confirman juntas o no se confirma ninguna.

### D. Ejecución por bloques

| Líneas | Código | Qué y por qué |
|---|---|---|
| 81 | `UUID org = actor.organizacionId()` | |
| 82–83 | `Usuario u = usuarios.bloquear(actor.usuarioId(), org).filter(Usuario::estaVigente).orElseThrow(() -> ApiException.noEncontrado("Usuario"))` | `SELECT … FOR UPDATE` sobre `usuarios`. Serializa este cambio contra `EmisorSesion.emitir` (D101) y contra otro cambio simultáneo del mismo usuario. Si el usuario no está vigente, 404. |
| 84–86 | `if (!coincide(req.passwordActual(), u.getPasswordHash())) throw new ApiException(400, "PASSWORD_ACTUAL_INCORRECTA", …)` | Verifica la contraseña actual con BCrypt (`coincide`, §1.4). Es **400 y no 401**, para no cerrar la sesión del cliente (prueba `claveActualIncorrectaDa400NuncaDa401…`). |
| 87 | `PoliticaAutenticacion politica = politicas.efectiva(org)` | La política vigente o la virtual |
| 88–91 | `motivos = PoliticaPassword.motivos(req.passwordNueva(), u.getCorreo(), politica)`; si no está vacía, 400 `PASSWORD_DEBIL` con `.conMotivos(motivos)` | Los motivos son **códigos** (`LONGITUD`, `SIMBOLO`…) y nunca la contraseña. `ApiError.motivos` los lleva al cliente. |
| 92–97 | Reutilización: `coincide(nueva, hashVigente) \|\| (politica.isBloquearReutilizacion() && historial.ultimos(org, u.getId(), PageRequest.of(0, politica.getHistorialCantidad())).stream().anyMatch(h -> coincide(nueva, h)))`; si es cierto, 409 `PASSWORD_REUTILIZADA` | Según el comentario de las líneas 92–93, repetir la **vigente** se rechaza siempre. Con el bloqueo activo, también las últimas N guardadas (si el historial se habilitó hace poco, solo existen las realmente guardadas). `\|\|` cortocircuita: si coincide con la vigente, no consulta el historial. `PageRequest.of(0, N)` produce `LIMIT N`. `anyMatch` se detiene en la primera coincidencia. |
| 98–99 | `historial.save(new HistorialContrasena(org, u.getId(), u.getPasswordHash()))` | Según el comentario de la línea 98, el hash **reemplazado** se conserva siempre, aunque el bloqueo esté apagado, para poder activarlo después. `INSERT INTO historial_contrasenas`. |
| 100 | `u.setPasswordHash(encoder.encode(req.passwordNueva()))` | Un BCrypt nuevo con una sal aleatoria. El hash en claro nunca sale del servidor. |
| 101 | `u.setPasswordCambiadaAt(Instant.now())` | La base del próximo vencimiento. También invalida los desafíos MFA anteriores: `MfaService.verificar` compara con `creadoAt`. |
| 102 | `u.setCambioPasswordObligatorio(false)` | Levanta el «cambio exigido» |
| 103 | `usuarios.saveAndFlush(u)` | `UPDATE usuarios`. `Usuario` tiene `@Version`, así que el `UPDATE` incluye `WHERE version = ?` (bloqueo **optimista**). Junto con el `FOR UPDATE`, un cambio concurrente no se pierde. El trigger `trg_usuarios_updated` actualiza `updated_at`. |
| 104 | `int revocadas = sesiones.revocarOtras(u.getId(), org, actor.sesionId(), Instant.now())` | `UPDATE sesiones SET revocada_at … AND id <> :actual` (`SesionRepository.revocarOtrasDe`). Las demás sesiones del usuario mueren; la actual se conserva y después se rota. |
| 105 | `auditoria.registrarAtomico(org, u.getId(), "CAMBIO_PASSWORD", "usuario", u.getId(), "SESIONES_REVOCADAS:" + revocadas)` | En la **misma** transacción: si la auditoría falla, se revierte todo el cambio. El motivo cumple `[A-Za-z0-9_,:. -]`. |

### E. Dependencias

`UsuarioRepository` (`bloquear` y `saveAndFlush`), `PoliticaAutenticacionService.efectiva`, `PoliticaPassword.motivos`, `HistorialContrasenaRepository` (`ultimos` y `save`), `PasswordEncoder` (`matches` y `encode`), `SesionService.revocarOtras` y `AuditoriaService.registrarAtomico`.

### F. Efectos sobre PostgreSQL, en orden

1. `SELECT … FROM usuarios … FOR UPDATE`;
2. `SELECT politicas_autenticacion` por la clave primaria;
3. si hay bloqueo de reutilización, `SELECT password_hash FROM historial_contrasenas … ORDER BY reemplazada_at DESC, id LIMIT N` (índice `ix_historial_password_usuario_fecha`);
4. `INSERT historial_contrasenas`;
5. `UPDATE usuarios … WHERE id = ? AND version = ?`;
6. `UPDATE sesiones` (las otras);
7. `INSERT eventos_auditoria`;
8. `COMMIT`.

El orden real de los `INSERT` y los `UPDATE` lo decide el vaciado de Hibernate; `saveAndFlush` fuerza el `UPDATE` de usuarios en el paso 5.

### Duración del bloqueo (hallazgo H-25)

Mientras la fila del usuario está bloqueada, `aplicar` ejecuta varios **BCrypt**:
- 1 para la contraseña actual;
- 1 contra la vigente;
- **hasta 10** contra el historial (`historialCantidad` máximo);
- 1 para codificar la nueva.

En total, hasta **13** operaciones con costo 12. Cada una tarda del orden de cientos de milisegundos, según el hardware; no se midió. Durante ese tiempo, un `EmisorSesion.emitir` del mismo usuario (un login) **espera** en su `FOR UPDATE`.

La Javadoc de `EmisorSesion` describe su propia transacción como «corta»; la de `aplicar` no lo es. Solo afecta al propio usuario y por segundos, así que es un riesgo bajo.

**Mitigación posible (no aplicada).** Verificar la contraseña actual y calcular el hash nuevo **antes** de bloquear, y dentro del bloqueo comprobar que el hash no cambió, como hace `EmisorSesion`. La comparación con el historial necesita el historial actual, así que se haría igualmente dentro.

### G. Escenarios (política con bloqueo y `historialCantidad = 3`)

| Nueva contraseña | Resultado |
|---|---|
| Igual a la vigente | 409 (aunque el bloqueo esté apagado) |
| Igual a la tercera más reciente del historial | 409 |
| Igual a la cuarta más reciente | Se acepta (fuera de N) |
| Con el bloqueo apagado e igual a una antigua | Se acepta (`conBloqueoApagadoSePermiteReutilizar`) |

### I. Pruebas

`CambioPasswordIT`:
- `cambioCorrectoPermiteEntrarConLaNuevaYNoConLaAnteriorYConservaElHashAnterior`
- `sinPoliticaRechazaCortaPredecibleYMasDe72BytesConMotivos`
- `laPoliticaDeLaOrganizacionExigeLongitudYClases`
- `repetirLaVigenteSiempreDa409`
- `conBloqueoActivoSeRechazanLosUltimosNHashes`
- `conBloqueoApagadoSePermiteReutilizar`
- `elHistorialEsAppendOnly`
- `dosCambiosSimultaneosUnoGanaYElOtroFallaDeFormaControlada`
- `elCambioObligatorioSeLevantaAlCambiarLaClave`

`SesionConcurrenciaIT`, para la serialización con el login.

## 1.4 `private boolean coincide(String claro, String hash)` (líneas 109–115)

- **D.** `try { return encoder.matches(claro, hash); } catch (IllegalArgumentException e) { return false; }`.
- **B.** Encapsula la comparación BCrypt y trata un hash mal formado como «no coincide», sin provocar un 500. Lo pide la Javadoc de la clase: siempre `matches`, nunca la igualdad.
- **E.** Lo llaman las líneas 84, 94 y 96 (en la lambda de `anyMatch`).

## 1.5 Defensa de `CambioPasswordService`

**En un minuto.** El cambio de contraseña tiene tres fases:
1. Limita los intentos a 5 por ventana.
2. En una transacción, bloquea la fila del usuario, verifica la contraseña actual con BCrypt, valida la nueva contra los mínimos del sistema y la política de la organización, impide reutilizar la vigente o, si se exige, las últimas N, guarda el hash anterior en un historial de solo inserción, escribe el hash nuevo, revoca las demás sesiones y audita, todo junto.
3. Si la transacción confirmó, rota el identificador de la sesión actual y devuelve cookies nuevas. Si la contraseña actual era incorrecta, audita el fallo fuera de la transacción.

**Preguntas:**

1. *«¿Por qué 400 y no 401 si la contraseña actual es incorrecta?»*
   Un 401 haría que el frontend cerrara la sesión. Además, la persona sí está autenticada.
2. *«¿Por qué se guarda el hash anterior aunque el bloqueo esté apagado?»*
   Para que, si se activa después, ya exista historial (comentario de la línea 98).
3. *«¿Cómo se compara la nueva contra el historial si los hashes están salados?»*
   Con `matches` sobre cada hash guardado. No se puede comparar por igualdad, porque cada hash tiene su propia sal.
4. *«¿Qué pasa con las demás sesiones?»*
   Se revocan en la misma transacción (`revocarOtras`); la actual se rota.

**Errores que debe evitar:**
- Decir que la contraseña o su hash se devuelven o se registran.
- Decir que el historial se puede borrar: un trigger lo impide.
- Decir que el bloqueo de reutilización es «siempre».

---

# 2. `PoliticaPassword.java`

## 2.0 La clase, las constantes y el constructor

| Elemento | Línea | Explicación |
|---|---|---|
| Javadoc de la clase | 11 | Política mínima de contraseñas para cuentas nuevas. BCrypt solo usa los primeros 72 bytes. |
| `public final class PoliticaPassword` | 12 | Utilidad sin estado: no es un bean |
| `public static final int MINIMO_SISTEMA = 15` | 14–15 | Mínimo obligatorio del sistema: ninguna política de organización puede bajarlo. Es el mínimo de NIST SP 800-63B para una contraseña como único factor (referencia general, no citada en el código) |
| `private static final Set<String> OBVIAS` | 17–23 | 15 contraseñas comunes, en minúsculas. Javadoc: es una lista **local y acotada**, no una base de claves comprometidas. No se consulta ningún servicio externo (por ejemplo, *Have I Been Pwned*), y sustituirla es una mejora pendiente. **7 de las 15** tienen menos de 15 caracteres (`password1234`, `contrasena123`, `123456789012`, `qwertyuiop12`, `administrador`, `adminadmin12`, `changeme1234`): ya las rechaza la longitud, y solo añaden el código `PREDECIBLE`. Las otras 8 tienen 15 o más. |
| `private PoliticaPassword()` | 25–26 | Constructor privado: impide crear instancias |

## 2.1 `public static List<String> motivos(String password, String correo, PoliticaAutenticacion politica)` (líneas 28–53)

### A–B

**Javadoc (28–37):**
- devuelve códigos de incumplimiento según los controles mínimos **siempre activos** (15 caracteres, 72 bytes UTF-8, no predecible) más la política de la organización;
- la longitud efectiva es `max(15, política)`;
- nunca incluye la contraseña;
- explica por qué se **rechaza** lo que supere 72 bytes en lugar de truncarlo: BCrypt solo procesa 72 **bytes**, y truncar en silencio haría que dos contraseñas distintas produjeran el mismo hash.

### C. Entradas

| Parámetro | Detalle |
|---|---|
| `password` | Puede ser `null`, que se trata como `""` |
| `correo` | El correo del usuario; puede ser `null` o estar en blanco |
| `politica` | No `null` (la efectiva o la virtual) |

### D. Ejecución (cada regla añade un código)

| Línea | Regla | Código | Detalle |
|---|---|---|---|
| 39–40 | `m = new ArrayList<>()`; `p = password == null ? "" : password` | — | |
| 41 | `p.length() < max(MINIMO_SISTEMA, politica.getLongitudMinima())` | `LONGITUD` | `length()` cuenta **unidades UTF-16**, no caracteres visibles. Un emoji ocupa 2. |
| 42 | `p.getBytes(UTF_8).length > 72` | `BYTES` | Por ejemplo, 40 caracteres con tilde ocupan unos 80 bytes |
| 43–47 | `repetida` (todos los caracteres iguales), o `OBVIAS.contains(minúsculas)`, o la contraseña **contiene el correo completo** (si el correo no está en blanco) | `PREDECIBLE` | Solo detecta el correo **completo** (`ana@x.bo`), no la parte local (`ana`) |
| 48 | Si se exigen mayúsculas y `noneMatch(Character::isUpperCase)` | `MAYUSCULA` | Evalúa cada `char`; admite letras Unicode (`Ñ`) |
| 49 | Ídem con `isLowerCase` | `MINUSCULA` | |
| 50 | Ídem con `isDigit` | `NUMERO` | |
| 51 | Si se exigen símbolos y `allMatch(c -> isLetterOrDigit(c) \|\| isWhitespace(c))` | `SIMBOLO` | El **espacio no cuenta** como símbolo. Una contraseña vacía cumple `allMatch`, así que también recibe `SIMBOLO`. |
| 52 | `return m` | — | La lista se devuelve en el orden de evaluación |

### E. Llamadores

- `CambioPasswordService.java:88`;
- `UsuarioAdminService.java:87` (la creación de usuarios, después de `validar`).

### F. Salida

Una lista vacía significa que es válida. Sin efectos y sin excepciones.

### G. Escenarios (con la política virtual)

| Contraseña | Códigos |
|---|---|
| `corta` | `LONGITUD` |
| `aaaaaaaaaaaaaaaa` (16) | `PREDECIBLE` |
| `passwordpassword` | `PREDECIBLE` |
| `mi.correo@x.bo-2026!` (contiene el correo) | `PREDECIBLE` |
| 80 bytes UTF-8 | `BYTES` |
| `una frase larga y distinta` (25) | `[]` |
| La misma, con la política «exigir símbolos» | `SIMBOLO` |

### I. Pruebas

`PoliticaPasswordTest`:
- `motivosDevuelveCodigosPorCadaIncumplimientoSinEcoDeLaClave`
- `elMinimoDelSistemaEs15YNoLoBajaUnaFilaAntiguaConValor12`
- `losMinimosFijosNoSeRelajanConUnaPoliticaPermisiva`
- `masDe72BytesUtf8SeRechazaAunqueTengaMenosDe72Caracteres`

`CambioPasswordIT.sinPoliticaRechazaCortaPredecibleYMasDe72BytesConMotivos`.

## 2.2 `public static void validar(String password, String correo)` (líneas 55–68)

### B

Es la validación **mínima**, sin política de organización, con excepciones en lugar de códigos. La usan las altas de cuentas.

### D

1. **Líneas 57–59.** `null` o con menos de 15 unidades lanza `IllegalArgumentException("La contraseña debe tener al menos 15 caracteres.")`.
2. **Líneas 60–62.** Más de 72 bytes lanza la excepción de 72 bytes.
3. **Líneas 63–67.** Repetida, en `OBVIAS`, o `correo != null && minusculas.contains(correo)`, lanza «demasiado predecible».

### Diferencias con `motivos`

| Aspecto | `validar` | `motivos` |
|---|---|---|
| Resultado | Corta en el primer fallo (excepción) | Lista todos los fallos |
| Política de la organización | No la aplica | Sí |
| Correo vacío | **No** comprueba `isBlank` | Sí |

**El caso del correo vacío.** Con `correo = ""`, `contains("")` es **siempre verdadero**, así que **toda** contraseña se rechazaría como predecible. Verifiqué los 6 llamadores, y todos garantizan un correo no vacío antes:
- `BootstrapService.java:57`, que exige `@`;
- `UsuarioAdminService.java:80`, con el DTO `@NotBlank @Email`;
- `PlataformaConfig.java:114` y siguientes, que exige `@`;
- `InvitacionService.java:68` y `PlataformaService.java:128`, con correos almacenados.

Es un riesgo latente, sin efecto actual.

### E. Llamadores

| Archivo | Líneas |
|---|---|
| `seguridad/servicio/BootstrapService.java` | 61 |
| `seguridad/servicio/UsuarioAdminService.java` | 82 |
| `plataforma/PlataformaConfig.java` | 118 y 128 |
| `plataforma/servicio/InvitacionService.java` | 68 |
| `plataforma/servicio/PlataformaService.java` | 128 |

Los llamadores convierten la excepción en un error propio: `PASSWORD_NO_VALIDA` (400) en `UsuarioAdminService`, o `IllegalStateException` al arrancar en el bootstrap.

**Nota sobre la plataforma.** Las altas de `plataforma` (superadministrador e invitaciones) usan **solo** `validar`. La política de la organización no aplica allí: una organización recién creada aún no tiene política. `UsuarioAdminService.crear` usa **ambas** (líneas 82 y 87).

### I. Pruebas

`PoliticaPasswordTest`:
- `aceptaUnaClaveLargaYDistinta`
- `rechazaCortaNulaRepetidaObviaYConElCorreo`
- `rechazaMasDe72BytesPorqueBcryptLosTruncaria`
- `elMensajeNoIncluyeLaContrasena`

## 2.3 Defensa de `PoliticaPassword`

**En un minuto.** `PoliticaPassword` aplica los mínimos que ninguna organización puede relajar: al menos 15 caracteres, como máximo 72 bytes (BCrypt ignoraría el resto), y no predecible (un solo carácter repetido, una contraseña de una lista común o que contenga el correo). Sobre eso añade las clases de caracteres que exija la organización. Devuelve códigos de motivo y nunca la contraseña.

**Preguntas:**

1. *«¿Por qué rechazar más de 72 bytes en vez de truncar?»*
   Para que dos contraseñas distintas no compartan el hash (Javadoc de las líneas 33–36).
2. *«¿Consultan bases de contraseñas filtradas?»*
   No. Es una lista local de 15 entradas, reconocida como una limitación en la Javadoc de las líneas 17–20.

**Error que debe evitar:** decir que hay una «comprobación contra contraseñas filtradas».

---

# 3. `PoliticaVencimiento.java`

## 3.0 La clase

**Javadoc (11–14):** el vencimiento es un cálculo de **calendario** en la zona horaria de la organización:
- 31 de enero + 1 mes = 28 o 29 de febrero;
- 29 de febrero + 1 año = 28 de febrero;
- un día conserva la misma hora local aunque cambie el horario de verano.

`public final class` con el constructor privado `PoliticaVencimiento()` (líneas 17–18). Es una utilidad sin estado.

## 3.1 `public static Instant fechaVencimiento(Instant base, int valor, String unidad, ZoneId zona)` (líneas 20–29)

- **D.**
  1. `z = base.atZone(zona)` convierte el instante (UTC) en una fecha y hora **locales** de la zona.
  2. Una expresión `switch` sobre `unidad`:
     - `DIAS` → `z.plusDays(valor)`;
     - `MESES` → `z.plusMonths(valor)`;
     - `ANIOS` → `z.plusYears(valor)`;
     - `default` → `IllegalArgumentException("Unidad de rotacion no valida")`.
  3. `return v.toInstant()`.
- **Por qué `ZonedDateTime` y no `Instant.plus(Duration)`.** Un «mes» no tiene una duración fija. `plusMonths` ajusta al último día válido del mes, y `plusDays` conserva la hora local incluso a través de un cambio de horario de verano.
- **E.** Solo lo llama `vencimiento` (línea 39), aparte de las pruebas.
- **G.**

  | Base (local) | Intervalo | Resultado (local) |
  |---|---|---|
  | 31 ene 10:00 | 1 MESES | 28 feb 10:00, o 29 si el año es bisiesto |
  | 29 feb 2028 | 1 ANIOS | 28 feb 2029 |

- **I.** `PoliticaVencimientoTest`:
  - `unMesDesdeFinDeMesUsaElUltimoDiaDelMesSiguiente`
  - `unAnioDesdeBisiestoCaeEl28DeFebrero`
  - `diasSumaDiasCalendarioEnLaZonaDeLaOrganizacion`
  - `laZonaCambiaElDiaCalendarioDeLaBase`
  - `unaDiaEnZonaConHorarioDeVeranoConservaLaHoraLocal`
  - `unidadDesconocidaSeRechaza`

## 3.2 `public static Optional<Instant> vencimiento(PoliticaAutenticacion p, Instant passwordCambiadaAt, ZoneId zona)` (líneas 31–40)

- **Javadoc:** devuelve el vencimiento, o vacío si no hay rotación. La base es la fecha del último cambio; si es desconocida (`NULL`, cuenta migrada), se usa la **activación** de la rotación: es una transición controlada y no se inventa una fecha histórica.
- **D.**
  1. Sin rotación, `Optional.empty()`.
  2. `base = passwordCambiadaAt != null ? passwordCambiadaAt : p.getRotacionActivadaAt()`.
  3. Si `base == null`, vacío.
  4. Si no, `Optional.of(fechaVencimiento(base, p.getRotacionIntervaloValor(), p.getRotacionIntervaloUnidad(), zona))`.
- **E.** Lo llama `PoliticaAutenticacionService.estadoPassword` (línea 228).
- **Efecto funcional.** Una cuenta migrada sin fecha **no** vence de golpe al activar la rotación: vence `intervalo` después de la activación. `PoliticaAutenticacionResponse.usuariosSinFechaDeCambio` cuenta esas cuentas.
- **I.** `PoliticaVencimientoTest.sinRotacionNoHayVencimientoYUsaLaActivacionSiLaFechaEsDesconocida` y `CambioPasswordIT.usuarioMigradoSinFechaNoVenceHastaLaActivacionMasElIntervalo`.

## 3.3 `public static boolean vencida(Instant vencimiento, Instant ahora)` (líneas 42–44)

- **D.** `return !ahora.isBefore(vencimiento);`: vencida si `ahora ≥ vencimiento`. En el **instante exacto** ya está vencida.
- **E.** `PoliticaAutenticacionService.estadoPassword` (línea 230).
- **I.** `PoliticaVencimientoTest.vencidaEnElInstanteExactoYVenceEn`.

## 3.4 `public static Duration venceEn(Instant vencimiento, Instant ahora)` (líneas 46–49)

- **D.** `return Duration.between(ahora, vencimiento);`: el tiempo restante; negativo si ya venció.
- **E.** **No se usa en el código principal.** El `venceEn()` de `AuthService.java:153` es el **accesor** del record `EstadoPassword`, no este método. Solo lo usa `PoliticaVencimientoTest.java:69–70`. Se registra en H-23 (código sin uso).

## 3.5 Defensa

**En un minuto.** `PoliticaVencimiento` calcula cuándo vence una contraseña sumando días, meses o años **en el calendario local de la organización**. Así «un mes» desde el 31 de enero cae a fin de febrero, y los cambios de horario no alteran la hora. Si la cuenta no tiene fecha de cambio conocida, cuenta desde que se activó la rotación, para no obligar a todos a cambiar de golpe.

**Error que debe evitar:** decir que el vencimiento se calcula en UTC o con 30 días por mes.

---

# 4. `HistorialContrasena.java` (entidad)

## 4.0 La clase y su tabla

- **Anotaciones:** `@Entity` y `@Table(name = "historial_contrasenas")` (líneas 14–16).
- **Javadoc (13):** es el hash **reemplazado** de un usuario, nunca la contraseña en claro. Es de solo inserción: un trigger rechaza `UPDATE` y `DELETE`.

| Campo | Línea | Columna | Notas |
|---|---|---|---|
| `id` | 18–20 | `uuid`, PK | `@GeneratedValue(strategy = GenerationType.UUID)`: Hibernate genera el UUID en Java antes del `INSERT` |
| `organizacionId` | 22–23 | `uuid NOT NULL` | `updatable = false` |
| `usuarioId` | 25–26 | `uuid NOT NULL` | FK compuesta `fk_historial_password_usuario (organizacion_id, usuario_id) → usuarios`; además, `fk_historial_password_org` |
| `passwordHash` | 28–29 | `varchar(255) NOT NULL` | `CHECK btrim(password_hash) <> ''` |
| `reemplazadaAt` | 31–32 | `timestamptz NOT NULL DEFAULT now()` | Valor inicial en Java: `Instant.now()`, en el momento de crear el objeto |

- **Todos los campos son `updatable = false`,** coherentes con el trigger `trg_proteger_historial_contrasenas BEFORE DELETE OR UPDATE … fn_impedir_modificacion_historial()` (esquema, línea 2795).
- **Índice:** `ix_historial_password_usuario_fecha (organizacion_id, usuario_id, reemplazada_at DESC)` (línea 2354), alineado con `ultimos`.

## 4.1 Constructores

- **`protected HistorialContrasena()`** (34–35): el constructor que requiere JPA.
- **`public HistorialContrasena(UUID organizacionId, UUID usuarioId, String passwordHash)`** (37–41): asigna los tres valores; `reemplazadaAt` toma `Instant.now()`. Lo llama `CambioPasswordService.java:99`.

## 4.2 `public String getPasswordHash()` (línea 43)

Es el único *getter*. **No se usa ni en `main` ni en `test`**: `ultimos` devuelve directamente la proyección `h.passwordHash`, no entidades. La única prueba que llama a `getPasswordHash()` es `EmisorSesionTest`, y lo hace sobre `Usuario`. Se registra en H-23.

## 4.3 Defensa

**En un minuto.** Es la tabla donde se acumulan los hashes de las contraseñas reemplazadas, para impedir que se reutilicen. Solo admite inserciones: un trigger de PostgreSQL bloquea cualquier modificación o borrado, y la entidad marca todo como no actualizable.

**Pregunta:** *«¿Guardan las contraseñas antiguas?»* No: solo sus hashes BCrypt, salados. Lo prueba `CambioPasswordIT.elHistorialEsAppendOnly`.

---

# 5. `HistorialContrasenaRepository.java`

## 5.1 `List<String> ultimos(UUID organizacionId, UUID usuarioId, Pageable limite)` (líneas 15–17)

- **A.** `@Query("select h.passwordHash from HistorialContrasena h where h.organizacionId = :org and h.usuarioId = :usuario order by h.reemplazadaAt desc, h.id")`. La Javadoc dice: «Hashes más recientes primero; el límite lo da el `Pageable`».
- **JPQL, cláusula por cláusula:**

  | Cláusula | Significado |
  |---|---|
  | `select h.passwordHash` | Una **proyección**: devuelve solo cadenas, sin cargar entidades |
  | `where h.organizacionId = :org and h.usuarioId = :usuario` | Aislamiento por organización y usuario |
  | `order by h.reemplazadaAt desc` | Lo más reciente primero |
  | `, h.id` | Desempate determinista si dos filas tienen el mismo instante. Como `id` es un UUID aleatorio, el desempate es estable pero **no cronológico**. |
  | `Pageable` (`PageRequest.of(0, N)`) | `LIMIT N OFFSET 0` |

- **E.** Lo llama `CambioPasswordService.java:95`, solo si `bloquearReutilizacion`.
- **Heredados que se usan:** `save` (`CambioPasswordService.java:99`).
- **I.** `CambioPasswordIT.conBloqueoActivoSeRechazanLosUltimosNHashes`.

---

# 6. Preguntas de defensa adicionales (lote 4)

| Pregunta | Respuesta verificada en el código |
|---|---|
| ¿Qué hace el sistema si alguien con la sesión de otra persona intenta cambiarle la contraseña? | Necesita la contraseña actual (`aplicar`, línea 84). Tiene 5 intentos por ventana (`cambiar`, línea 62) y cada fallo se audita. |
| ¿Por qué el cambio cierra las demás sesiones? | Si la contraseña se cambió porque estaba comprometida, otras sesiones podrían ser del atacante (`revocarOtras`, línea 104) |
| ¿Y la sesión actual? | Se conserva, pero con un **identificador nuevo** (`rotador.rotar`, línea 76) |
| ¿Cómo se evita una carrera entre el cambio y un login? | Las dos operaciones bloquean la misma fila (`bloquear`): `EmisorSesion` rechaza si el hash cambió (D101) |
| ¿Qué pasa si falla la auditoría del cambio? | Se revierte todo: es `registrarAtomico`, en la misma transacción |
