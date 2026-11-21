# Lote 3 (parte C): `SeguridadProperties.java`

**Archivo:** `backend/src/main/java/com/incidesec/backend/seguridad/config/SeguridadProperties.java` (75 líneas), leído completo el 2026-11-19 (HEAD `2fd509b`).

**Elementos.** 7 records: el principal y 6 anidados. Tienen 37 componentes en total, un constructor compacto y 2 `toString`. El inventario automático coincide con la lectura manual.

Los **usos** de cada propiedad salen de `grep` de los accesores sobre `backend/src/main`, descartando los comentarios. **No se leyeron ni se documentan** los valores de los secretos: `INCIDESEC_MFA_SECRET`, `INCIDESEC_MFA_TOTP_KEY` y la contraseña del bootstrap.

---

## 1. Qué es y cómo funciona el enlace de propiedades

| Concepto | Explicación |
|---|---|
| `@ConfigurationProperties("incidesec")` (línea 8) | Spring Boot rellena el objeto con las claves que empiezan por `incidesec.` del entorno: `application*.properties`, variables de entorno y argumentos `--`. |
| Registro del bean | `@EnableConfigurationProperties(SeguridadProperties.class)` en `SecurityConfig.java:41`. Sin esa línea, no existiría el bean. |
| Enlace por constructor | En un **record**, Spring Boot crea el objeto con su **constructor canónico** y pasa cada valor como argumento (*constructor binding*). Resultado: el objeto es **inmutable**; no hay *setters*, así que nadie cambia la configuración en ejecución. |
| Nombres relajados | `ttlMinutos` en Java corresponde a `incidesec.sesion.ttl-minutos` en el archivo y a la variable de entorno `INCIDESEC_SESION_TTLMINUTOS`. Spring también acepta otras formas; las exactas dependen de las reglas de *relaxed binding* de Spring Boot. Los scripts del proyecto (`iniciar.ps1`) usan sus propias variables, como `INCIDESEC_SESION_COOKIE_SECURE`, a través de *placeholders* `${…}` en `application.properties`. |
| `@DefaultValue("x")` | El valor si la clave no existe. En un componente de tipo record (`@DefaultValue Sesion sesion`), Spring crea el record anidado **con sus propios valores por defecto**, aunque no haya ninguna clave `incidesec.sesion.*`. |
| Validación | No hay `@Validated` ni Bean Validation. Las comprobaciones están (a) en el constructor compacto de `Login`, (b) en `SesionCookies.validar` y (c) en `SecurityConfig` (`passwordEncoder` y `cors`). Ver §5. |

**Ambigüedad de nombres.** `SeguridadProperties.Sesion` (la configuración) **no** es la entidad `seguridad.entidad.Sesion` (la fila de la tabla). Comparten nombre en paquetes distintos.

---

## 2. Record principal `SeguridadProperties` (líneas 8–15)

`public record SeguridadProperties(@DefaultValue Sesion sesion, @DefaultValue Cors cors, @DefaultValue Login login, @DefaultValue Mfa mfa, @DefaultValue Bootstrap bootstrap, @DefaultValue("12") int bcryptStrength)`

| Componente | Tipo | Clave | Defecto | Usado por (`archivo:línea`) |
|---|---|---|---|---|
| `sesion` | `Sesion` | `incidesec.sesion.*` | El record con sus valores por defecto | Ver §3.1 |
| `cors` | `Cors` | `incidesec.cors.*` | `origins = [http://localhost:5173]` | Ver §3.3 |
| `login` | `Login` | `incidesec.login.*` | Ver §3.4 | Ver §3.4 |
| `mfa` | `Mfa` | `incidesec.mfa.*` | Ver §3.5 | Ver §3.5 |
| `bootstrap` | `Bootstrap` | `incidesec.bootstrap.*` | `enabled = false` | `BootstrapRunner.java:46` |
| `bcryptStrength` | `int` | `incidesec.bcrypt-strength` | `12`; `application-test.properties:15` lo pone en `4` | `SecurityConfig.java:93, 96` |

**Métodos implícitos:**
- el constructor canónico, que usa Spring y también `PropsTest.java` en las pruebas;
- los accesores `sesion()`, `cors()`, `login()`, `mfa()`, `bootstrap()` y `bcryptStrength()`;
- `equals` y `hashCode`;
- `toString`, que es seguro porque delega en los `toString` de los records anidados, y los de `Mfa` y `Bootstrap` ocultan los secretos.

No declara métodos propios.

**Quién inyecta el bean completo** (12 clases): `AuthService`, `BootstrapRunner`, `BootstrapService`, `CambioPasswordService`, `LimitadorLogin`, `MfaDisponibilidad`, `MfaService`, `PoliticaAutenticacionService`, `SecurityConfig`, `SesionCookies` (`SesionCookieFilter` lo recibe de `SecurityConfig`), `notificaciones:CorreoAvisos` y `plataforma:PlataformaConfig`.

---

## 3. Records anidados

### 3.1 `Sesion(long inactividadSegundos, boolean limpiezaActiva, long retencionDias, long ttlMinutos, boolean bearerHabilitado, boolean modoLocal, Cookie cookie)` (líneas 23–27)

La Javadoc (17–22) define cuatro propiedades:
- `inactividadSegundos`: sin uso durante este tiempo, la sesión deja de ser válida;
- `ttlMinutos`: la vida **absoluta** máxima;
- `bearerHabilitado`: **solo** laboratorio y pruebas (perfil `test`);
- `modoLocal`: admite la cookie sin `Secure` (`http://localhost`) y exige orígenes CORS locales.

| Componente | Defecto | Valor en `application.properties` | Efecto | Usado por | Validación |
|---|---|---|---|---|---|
| `inactividadSegundos` | 1800 | `inactividad-segundos=1800` (línea 29) | Ventana deslizante | `SesionService.java:30`, `SesionCookies.java:62` | > 0 (`SesionCookies.validar`) |
| `limpiezaActiva` | `false` | `${INCIDESEC_LIMPIEZA_SESIONES:false}` (31); `true` en staging | Activa `LimpiezaSesionesJob` | **Ningún uso del accesor.** El job se activa por `@ConditionalOnProperty(prefix="incidesec.sesion", name="limpieza-activa", havingValue="true")` (`LimpiezaSesionesJob.java:15`), que lee la **misma** clave. El componente queda solo por coherencia de enlace. | — |
| `retencionDias` | 30 | `retencion-dias=30` (32) | Antigüedad para el borrado físico | `SesionService.java:31` | **Ninguna** (§5) |
| `ttlMinutos` | 480 | `ttl-minutos=480` (21) | Techo absoluto y `Max-Age` de la cookie | `SesionService.java:32`, `SesionCookies.java:59` | > 0 (`SesionCookies.validar`) |
| `bearerHabilitado` | `false` | `${INCIDESEC_SESION_BEARER_HABILITADO:false}` (28); `true` en `application-test.properties:14` | Modo laboratorio (Bearer y token en el cuerpo) | `SesionCookieFilter.java:34`, `SesionCookies.java:47, 79` | Solo con el perfil `test` (`SesionCookies.validar:79–81`) |
| `modoLocal` | `false` | `${INCIDESEC_SESION_MODO_LOCAL:false}` (26) | Cookie sin `Secure` y orígenes locales | `SesionCookies.java:68, 75`, `plataforma/PlataformaConfig.java:74` | Coherencia con `secure` y CORS (`SesionCookies.validar`) |
| `cookie` | Un `Cookie` por defecto | — | Ver §3.2 | `SesionCookies.java:46, 53–55`, `PlataformaConfig.java:85` | — |

### 3.2 `Cookie(boolean secure, String nombre)` (líneas 29–31)

La Javadoc dice: «`nombre` vacío = por defecto (`__Host-incidesec_sid` con `secure`, `incidesec_sid` sin `secure`)».

| Componente | Defecto | Configuración | Usado por |
|---|---|---|---|
| `secure` | `true` | `${INCIDESEC_SESION_COOKIE_SECURE:true}` (24); `true` en staging | `SesionCookies.java:46, 53` y **`PlataformaConfig.java:85`** (la cookie de plataforma usa el mismo indicador) |
| `nombre` | `null` | `${INCIDESEC_SESION_COOKIE_NOMBRE:}` (25), vacío | `SesionCookies.validar:54–55` |

### 3.3 `Cors(List<String> origins)` (líneas 33–34)

- **Defecto:** `@DefaultValue("http://localhost:5173")`, el puerto del servidor de desarrollo de Vite. Spring convierte el texto en una lista de un elemento; con comas, en varios.
- **Configuración:** `${INCIDESEC_CORS_ORIGINS:http://localhost:5173}` (línea 34).
- **Usos:**
  - `SecurityConfig.java:102, 104` (validación y lista blanca de CORS);
  - `SesionCookieFilter.java:35` (la lista de `Origin` para el CSRF);
  - `SesionCookies.java:75` (coherencia con el modo local);
  - `PlataformaConfig.java:85` (la lista de `Origin` del filtro de plataforma).
- **Una sola lista para CORS y CSRF:** si se añade un dominio, sirve para ambos.

### 3.4 `Login(int maxIntentosCuenta, int maxIntentosIp, long ventanaMinutos, int maxClaves, int maxIntentosCuentaGlobal, int maxAuditoriaFallos)` (líneas 41–50)

La Javadoc (36–40) define los cupos:
- `maxIntentosCuenta`: fallos por cuenta e IP;
- `maxIntentosCuentaGlobal`: fallos por cuenta desde cualquier IP (tope contra los ataques distribuidos);
- `maxIntentosIp`: fallos por IP y organización;
- `maxAuditoriaFallos`: filas `LOGIN_FALLIDO` por organización y ventana.

| Componente | Defecto | `application.properties` | Usado por |
|---|---|---|---|
| `maxIntentosCuenta` | 5 | `max-intentos-cuenta=5` (37) | `AuthService.java:84` (cupo `ci:`), **`CambioPasswordService.java:56`** (intentos de cambio de contraseña, `pw:`) y **`PoliticaAutenticacionService.java:73`** (intentos de reautenticación). La misma cifra gobierna tres límites distintos. |
| `maxIntentosIp` | 100 | `max-intentos-ip=100` (43); `1000` en el perfil `test` | `AuthService.java:83` (cupo `i:`) |
| `ventanaMinutos` | 15 | `ventana-minutos=15` (44) | `LimitadorLogin.java:42`: la **única** ventana de todos los usos del limitador, incluidos MFA y plataforma |
| `maxClaves` | 10000 | (no definida: rige el valor por defecto) | `LimitadorLogin.java:43` |
| `maxIntentosCuentaGlobal` | 30 | `max-intentos-cuenta-global=30` (38) | `AuthService.java:85` (cupo `c:`) |
| `maxAuditoriaFallos` | 100 | `max-auditoria-fallos=100` (45) | `AuthService.java:132` |

#### Constructor compacto `public Login { … }` (líneas 44–49)

- **A.** Es un **constructor compacto** de record: sin lista de parámetros. Se ejecuta **antes** de asignar los campos, con los parámetros ya disponibles por nombre. Su Javadoc (línea 44) dice que `maxIntentosIp` es un tope contra el rociado masivo, porque detrás de un NAT o un proxy muchos usuarios legítimos comparten IP.
- **D.** `if (maxIntentosCuenta < 1 || maxIntentosIp < 1 || maxIntentosCuentaGlobal < 1) throw new IllegalStateException("incidesec.login.max-intentos-* debe ser al menos 1.");`.
- **F.** Lanza la excepción durante el enlace de propiedades, al arrancar. Spring la envuelve en un error de enlace y **la aplicación no arranca**.
- **Lo que NO valida (H-21):** `ventanaMinutos`, `maxClaves` ni `maxAuditoriaFallos`. Ver §5.
- **I.** `backend/src/test/java/com/incidesec/backend/seguridad/config/SeguridadPropertiesTest.java`, `topesDeLoginMenoresDeUnoFallan`: comprueba los tres casos con 0 o negativos, que el mensaje contenga `"max-intentos"` y un caso válido.

### 3.5 `Mfa(String secret, String totpKey, long ttlMinutos, int maxIntentos, int maxReenvios, long intervaloReenvioSegundos, String remitente, int maxVerificacionesIp)` (líneas 57–65)

La Javadoc (52–56) dice:
- `secret`: Base64 de 32 bytes o más (HMAC de los códigos de correo y de recuperación);
- `totpKey`: Base64 de **exactamente** 32 bytes (AES-256-GCM del secreto TOTP), distinta de las demás claves;
- ambas, **solo** por variable de entorno;
- la disponibilidad por despliegue la resuelve `MfaDisponibilidad`.

| Componente | Defecto | Configuración | Usado por |
|---|---|---|---|
| `secret` | `null` | Variable de entorno (no versionada) | `MfaDisponibilidad.java:35` (validación y clave HMAC) |
| `totpKey` | `null` | Variable de entorno | `MfaDisponibilidad.java:42` |
| `ttlMinutos` | 10 | `incidesec.mfa.ttl-minutos=10` (55) | `MfaService.java:95` (vigencia del desafío) |
| `maxIntentos` | 5 | `max-intentos=5` (56) | `MfaService.java:96` (intentos por desafío) |
| `maxReenvios` | 3 | `max-reenvios=3` (58) | `MfaService.java:98` |
| `intervaloReenvioSegundos` | 30 | `intervalo-reenvio-segundos=30` (59) | `MfaService.java:99` |
| `remitente` | `noreply@incidesec.local` | `${INCIDESEC_MFA_REMITENTE:…}` (60) | `SmtpMfaMailer.java:38`, `notificaciones/servicio/CorreoAvisos.java:72` y `plataforma/PlataformaConfig.java:74`: el mismo remitente para el MFA, los avisos y la plataforma |
| `maxVerificacionesIp` | 100 | `max-verificaciones-ip=100` (57) | `MfaService.java:97` |

`secret` y `totpKey` pueden ser `null` cuando los métodos de MFA están apagados (`totp-disponible=false`, `correo-disponible=false`). `MfaDisponibilidad` solo las exige si un método está activo.

#### `@Override public String toString()` de `Mfa` (líneas 61–64)

- **D.** `return "Mfa[secret=***, totpKey=***, ttlMinutos=" + ttlMinutos + "]";`.
- **B.** El `toString` generado imprimiría las **claves criptográficas**. Este las oculta y muestra solo `ttlMinutos`; los demás componentes no aparecen.
- **I.** `FugasDeSecretosTest.toStringDeLaConfiguracionOcultaSecretoYContrasenaDeBootstrap` (unitaria).

### 3.6 `Bootstrap(boolean enabled, String orgDominio, String orgId, String orgNombre, String adminCorreo, String adminNombre, String adminPassword)` (líneas 67–74)

La Javadoc (línea 67) dice: «Apagado por defecto. Los valores llegan solo por variables de entorno».

| Componente | Usado por |
|---|---|
| `enabled` | **Sin uso del accesor.** `BootstrapRunner` se activa con `@ConditionalOnProperty(prefix="incidesec.bootstrap", name="enabled", havingValue="true")` (`BootstrapRunner.java:18`). |
| `orgDominio` | `BootstrapService.java:73` |
| `orgId` | `BootstrapService.java:69–70` (`UUID.fromString`: un valor inválido lanza `IllegalArgumentException` y hace fallar el bootstrap, es decir, el arranque) |
| `orgNombre` | `BootstrapService.java:76, 79` |
| `adminCorreo` | `BootstrapService.java:56` (se normaliza y se exige que tenga `@`) |
| `adminNombre` | `BootstrapService.java:113` |
| `adminPassword` | `BootstrapService.java:61` (`PoliticaPassword.validar`) y `:114` |

#### `@Override public String toString()` de `Bootstrap` (líneas 70–73)

- **D.** `"Bootstrap[enabled=" + enabled + ", orgDominio=" + orgDominio + ", adminCorreo=" + adminCorreo + ", adminPassword=***]"`.
- **Efecto:** oculta la contraseña; muestra `enabled`, el dominio y el **correo**, un dato personal y no secreto. Omite `orgId`, `orgNombre` y `adminNombre`.
- **I.** `FugasDeSecretosTest.toStringDeLaConfiguracionOcultaSecretoYContrasenaDeBootstrap`.

---

## 4. Cómo se usa en el flujo

```mermaid
flowchart LR
    P[application*.properties + variables de entorno] -->|binding por constructor| SP[SeguridadProperties]
    SP --> SC[SecurityConfig: bcrypt, CORS]
    SP --> CK[SesionCookies: valida cookie/TTL/bearer]
    SP --> SS[SesionService: inactividad, ttl, retencion]
    SP --> LL[LimitadorLogin: ventana, maxClaves]
    SP --> AS[AuthService: cupos login, auditoria]
    SP --> MS[MfaService: TTL, intentos, reenvios]
    SP --> MD[MfaDisponibilidad: claves]
    SP --> BR[BootstrapRunner/Service]
    SP --> PC[plataforma.PlataformaConfig]
    SP --> CA[notificaciones.CorreoAvisos]
```

Todo se lee **una vez**, al construir los beans. Cambiar una propiedad exige reiniciar la aplicación.

---

## 5. Validación incompleta de propiedades (hallazgo H-21)

| Propiedad | Validación actual | Valor problemático | Efecto deducido del código |
|---|---|---|---|
| `login.ventanaMinutos` | **Ninguna** | `0` | En `LimitadorLogin.reservar`, `inicio + 0` nunca está después de `ahora`, así que **cada** intento abre una ventana nueva y se concede: **el limitador deja de limitar**. Un valor negativo tendría el mismo efecto. |
| `login.maxClaves` | Ninguna | `0` o negativo | `size() >= maxClaves` siempre es cierto, así que cada clave nueva llama a `hacerHueco`, que elimina entradas. Los contadores se borran continuamente y el limitador deja de ser eficaz. |
| `login.maxAuditoriaFallos` | Ninguna | `0` | Se registra el primer fallo de cada ventana y no los demás: la cuota pierde sentido, pero no hay un riesgo de seguridad directo |
| `sesion.retencionDias` | Ninguna | `0` o negativo | La limpieza borraría las sesiones vencidas inmediatamente (o con un corte futuro). No afecta a la seguridad, porque solo borra filas ya inválidas. |
| `mfa.ttlMinutos`, `maxIntentos`, `maxReenvios`, `intervaloReenvioSegundos`, `maxVerificacionesIp` | **Ninguna** (verificado en el lote 5: ni `MfaDisponibilidad` ni `MfaService` los validan) | `ttlMinutos = 0`, `maxIntentos` fuera de 1–20, `maxReenvios` fuera de 0–10 | La base los rechaza al crear el desafío (`CHECK` de `desafios_verificacion`: `expira_at > creado_at`, `max_intentos` entre 1 y 20, `max_reenvios` entre 0 y 10). La `DataIntegrityViolationException` resultante se convierte en **409 `CONFLICTO` sin log** (H-28): el login MFA y la inscripción por correo fallarían de forma opaca. `intervaloReenvioSegundos = 0` permite reenviar sin espera (sigue acotado por `maxReenvios`). Detalle: `13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md` §6.3 |
| `bcryptStrength` | Mínimo 10 fuera de `test` (`SecurityConfig.java:93`) | Mayor que 31 | `BCryptPasswordEncoder` rechaza los costos fuera de 4 a 31 con `IllegalArgumentException`: el arranque falla. Es un comportamiento de Spring Security, no comprobado en su código fuente. |

**Severidad: baja.** Requiere un error de configuración del operador, porque los valores por defecto y los versionados son correctos. Aun así, el patrón del proyecto es «una configuración peligrosa impide el arranque» (`SesionCookies.validar`, `validarOrigenes`, `GuardiaSmtpRelajado`…), y `ventanaMinutos = 0` lo incumple **en silencio**.

**Corrección mínima propuesta (no aplicada):** ampliar el constructor compacto de `Login` con `ventanaMinutos < 1 || maxClaves < 1 || maxAuditoriaFallos < 1`, y añadir el caso a `SeguridadPropertiesTest`.

---

## 6. Pruebas

| Prueba | Qué cubre |
|---|---|
| `SeguridadPropertiesTest.topesDeLoginMenoresDeUnoFallan` | El constructor compacto de `Login` |
| `FugasDeSecretosTest.toStringDeLaConfiguracionOcultaSecretoYContrasenaDeBootstrap` | Los `toString` de `Mfa` y `Bootstrap` |
| `SesionCookiesTest` (9 casos de validación) | Las combinaciones de `Sesion` y `Cookie` y la coherencia con `Cors` |
| `SecurityConfigTest` | `bcryptStrength` y `cors.origins` |
| `PropsTest` (`backend/src/test/java/com/incidesec/backend/seguridad/PropsTest.java`) | **No es una prueba:** es una fábrica de propiedades para las pruebas unitarias, con constructores canónicos y valores fijos. Su nombre termina en `Test` pero no tiene ningún `@Test`. Incluye un valor Base64 de prueba para `mfa.secret`, que no es un secreto real y no se copia aquí. |

---

## 7. Defensa

**En un minuto.** `SeguridadProperties` reúne toda la configuración de seguridad bajo el prefijo `incidesec`: la sesión, la cookie, CORS, los límites de intentos, el MFA, el bootstrap y el costo de BCrypt. Son records de Java, así que Spring los crea una sola vez al arrancar con sus valores por defecto o con los del entorno, y nadie puede modificarlos después. Los secretos llegan solo por variables de entorno, y los `toString` los ocultan. Las combinaciones peligrosas impiden el arranque, gracias al constructor compacto de `Login` y a las validaciones de `SesionCookies` y `SecurityConfig`.

**Preguntas:**

1. *«¿Dónde se configura la duración de la sesión?»*
   En `incidesec.sesion.ttl-minutos` (480) e `inactividad-segundos` (1800). Los leen `SesionService` y `SesionCookies`.
2. *«¿Cómo evitan que un secreto termine en un log?»*
   Llega por variable de entorno, y `Mfa.toString` y `Bootstrap.toString` lo sustituyen por `***`. Lo prueba `FugasDeSecretosTest`.
3. *«¿Qué pasa si alguien pone `max-intentos-cuenta=0`?»*
   El constructor compacto lanza `IllegalStateException` y la aplicación no arranca.
4. *«¿Y `ventana-minutos=0`?»*
   No se valida. El limitador dejaría de limitar. Es una debilidad registrada (H-21).

**Errores que debe evitar:**
- Decir que las propiedades se pueden cambiar en caliente.
- Confundir `SeguridadProperties.Sesion` con la entidad `Sesion`.
- Decir que los secretos están en `application.properties`.
