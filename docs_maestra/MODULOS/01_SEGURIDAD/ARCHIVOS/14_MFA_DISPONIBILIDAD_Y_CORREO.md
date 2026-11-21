# Lote 5 (grupo C, parte 2): MFA — disponibilidad, guardias de arranque y correo saliente

**Alcance (8 de los 18 archivos de MFA):**
- disponibilidad: `MfaDisponibilidad`;
- guardias de arranque: `GuardiaSmtpRelajado`, `GuardiaTotpLaboratorio`, `DiagnosticoClaveTotp` y `VerificacionSmtp`;
- correo: `MfaMailer`, `SmtpMfaMailer` y `MfaEnvioException`.

Plantilla A–J. Código leído completo el 2026-11-20 (HEAD `2fd509b`). **No se ejecutó ninguna prueba ni se arrancó el backend.**

| Archivo (bajo `.../seguridad/mfa/`) | Líneas | Elementos (contrastados con `javap -p`) |
|---|---|---|
| `MfaDisponibilidad.java` | 129 | `@Component`, 5 campos, constructor y 9 métodos |
| `GuardiaSmtpRelajado.java` | 48 | `@Component`, constructor y 3 métodos estáticos |
| `GuardiaTotpLaboratorio.java` | 39 | `@Component`, constructor y 2 sobrecargas de `verificar` |
| `DiagnosticoClaveTotp.java` | 77 | `@Component` `ApplicationRunner`, 4 campos, constructor, `run` y `exigirContinuidad` |
| `VerificacionSmtp.java` | 50 | `@Component` `SmartInitializingSingleton`, 4 campos, constructor y `afterSingletonsInstantiated` |
| `MfaMailer.java` | 13 | Interfaz: `enviar` (abstracto) y `capturaLocal` (`default`) |
| `SmtpMfaMailer.java` | 120 | `@Component`, 4 campos, 3 constructores y 5 métodos |
| `MfaEnvioException.java` | 20 | Excepción no comprobada, 1 campo, 2 constructores y `codigo` |

---

# 0. Orden de arranque (qué falla, cuándo y por qué)

Spring crea los *beans* singleton durante `refresh()`. El servidor web incrustado (Tomcat) empieza a escuchar al final, en `finishRefresh`, cuando arranca el ciclo de vida. Los `ApplicationRunner` se ejecutan **después**, con el puerto ya abierto.

| Momento | Componente | Qué comprueba | Si falla |
|---|---|---|---|
| Construcción del *bean* | `MfaDisponibilidad` | Banderas, claves válidas y distintas, SMTP configurado | **Aborta el arranque** |
| Construcción | `GuardiaSmtpRelajado` | Una relajación SMTP solo contra *loopback* | Aborta |
| Construcción | `GuardiaTotpLaboratorio` | TOTP solo en `test` o en `staging` autorizado | Aborta |
| Construcción | `DiagnosticoClaveTotp.exigirContinuidad` | Factores de los dominios protegidos cifrados con otra clave | Aborta |
| Tras crear todos los *singletons* y antes de abrir el puerto | `VerificacionSmtp.afterSingletonsInstantiated` | Conexión, TLS y autenticación SMTP reales | **No aborta**: deja de ofrecer el correo |
| Con el puerto ya abierto | `DiagnosticoClaveTotp.run` | Cuántos factores tienen otra versión de clave | Solo un aviso en el log |

```mermaid
sequenceDiagram
  participant S as Spring refresh
  participant D as MfaDisponibilidad
  participant G as Guardias SMTP y TOTP
  participant C as DiagnosticoClaveTotp
  participant V as VerificacionSmtp
  participant W as Tomcat
  S->>D: constructor (valida claves)
  S->>G: constructores (validan propiedades)
  S->>C: constructor, exigirContinuidad
  S->>V: afterSingletonsInstantiated, testConnection
  S->>W: finishRefresh, abre el puerto
  S->>C: run, diagnóstico en el log
```

---

# 1. `MfaDisponibilidad.java`

## 1.0 La clase

Javadoc: **única** fuente de disponibilidad de los métodos de segundo factor por despliegue. Un método está disponible solo si su bandera está activa **y** se cumplen sus requisitos; si la bandera está activa y falta un requisito, el arranque **falla** con un mensaje claro, nunca con el valor de la clave. Con las banderas apagadas no se exige ninguna clave y las operaciones MFA responden 409 `MFA_NO_DISPONIBLE`.

| Campo | Tipo | Significado |
|---|---|---|
| `totp` | `boolean` (final) | `incidesec.seguridad.mfa.totp-disponible` |
| `correo` | `boolean` (final) | `incidesec.seguridad.mfa.correo-disponible` |
| `claveHmac` | `SecretKey` (final) | De `INCIDESEC_MFA_SECRET`; `null` si no hay ningún método |
| `claveTotp` | `SecretKey` (final) | De `INCIDESEC_MFA_TOTP_KEY`; `null` sin TOTP |
| `fallaSmtp` | `volatile String` | Código del fallo de `VerificacionSmtp`, o `null` |

## 1.1 Constructor (líneas 30–57)

- **A.** `public MfaDisponibilidad(SeguridadProperties props, ObjectProvider<JavaMailSender> mail, @Value("${incidesec.seguridad.mfa.totp-disponible:false}") boolean totp, @Value("${incidesec.seguridad.mfa.correo-disponible:false}") boolean correo)`.
- **C.** `ObjectProvider<JavaMailSender>`: no obliga a que exista el *bean* de correo (Spring Boot solo lo crea si hay `spring.mail.host`).
- **D.**
  1. Guarda las banderas; `secreto = props.mfa().secret()`.
  2. Con algún método activo: `claveHmac = claveDesdeBase64(secreto, "INCIDESEC_MFA_SECRET")`; si no, `null`.
  3. Con TOTP:
     - `k = props.mfa().totpKey()` y `claveDesdeBase64(k, ...)`, que también valida la entropía mínima;
     - la clave debe decodificar a **exactamente** 32 bytes (AES-256); si no, `IllegalStateException`;
     - `k.trim().equals(secreto.trim())`: las dos claves deben ser distintas;
     - `claveTotp = new SecretKeySpec(bytes, "AES")`.
  4. `correo && mail.getIfAvailable() == null`: «MFA por correo disponible pero no hay SMTP saliente configurado: defina SPRING_MAIL_HOST (y SPRING_MAIL_PORT).»
- **F.** Excepción en el constructor = arranque abortado. Los mensajes nombran la variable, nunca su valor.
- **G.** `totp-disponible=true` con una `INCIDESEC_MFA_TOTP_KEY` de 16 bytes: «INCIDESEC_MFA_TOTP_KEY debe decodificar a exactamente 32 bytes (AES-256).» El backend no arranca.
- **H.** Fallar al arrancar es mejor que descubrir en el primer login que la clave falta. Claves distintas: si se filtra una, no compromete el otro uso.
- **I.** `MfaDisponibilidadTest`: `conBanderasApagadasNoExigeClavesNiSmtp`, `totpExigeClaveDe32BytesDistintaDeLasDemas`, `correoExigeSecretoValidoYUnJavaMailSenderReal` y `elMensajeDeErrorNuncaContieneLaClave`. `MfaDisponibilidadIT.losBeansMfaSeCarganSiempreConLasBanderasApagadas`.

## 1.2 `public static SecretKey claveDesdeBase64(String base64, String nombre)` (líneas 60–85)

- **B.** Valida y decodifica una clave Base64. Rechaza las ausentes, las mal codificadas, las cortas y las **degeneradas**.
- **D.**
  1. `null` o en blanco: «Falta <nombre> (Base64 de >= 32 bytes aleatorios).»
  2. `Base64.getDecoder().decode(trim)`. Si lanza `IllegalArgumentException`: «no es Base64 válido» (la causa no se encadena).
  3. Menos de 32 bytes: error.
  4. Cuenta los **valores de byte distintos** con un `boolean[256]` (`b & 0xff` para el índice sin signo). Menos de 8 distintos: «es degenerado (muy pocos valores distintos)».
  5. Devuelve `SecretKeySpec(bytes, "HmacSHA256")`.
- **G.** 32 bytes a cero (`AAAA...`) tienen 1 valor distinto: se rechaza. 32 bytes aleatorios tienen unos 28 valores distintos de media: se acepta.
- **H.** Es una heurística barata contra claves de ejemplo (`0000...` o `abab...`), no una medida real de entropía: una clave con 8 valores repetidos en patrón pasaría.
- **E.** Solo el constructor (§1.1). Es `public` y `static`, pero ningún otro archivo de `backend/src/main/java` lo llama (búsqueda `grep`); lo invocan las pruebas.

## 1.3 Consultas de disponibilidad (líneas 87–118)

| Método | Líneas | Devuelve | Uso |
|---|---|---|---|
| `public boolean totp()` | 87–89 | La bandera TOTP | `MfaService` (105, 120, 423 y 451), `DiagnosticoClaveTotp` y `plataforma/PlataformaConfig` (línea 72: la plataforma **exige** TOTP para arrancar). `GuardiaTotpLaboratorio` no lo usa: lee la propiedad directamente |
| `public boolean correo()` | 91–93 | La bandera de correo | `MfaService.usable` (para **exigir** un factor de correo ya activo), `reenviar` y `VerificacionSmtp` |
| `public boolean alguno()` | 95–97 | `totp \|\| correo` | `MfaService.inscripcionRequerida`, `iniciarLogin` y `verificar` |
| `void smtpNoVerificado(String codigo)` | 107–109 | — (fija `fallaSmtp`) | Solo `VerificacionSmtp` (visibilidad de paquete) |
| `public boolean correoInscribible()` | 112–114 | `correo && fallaSmtp == null` | Solo `MfaService`: `exigirMetodo` (120), `inscripcionRequerida` (137) y `estado` (415) |
| `public String fallaSmtp()` | 116–118 | El código o `null` | **Sin llamadores** en `backend/src/main/java` (búsqueda `grep`) |
| `SecretKey claveHmac()` | 121–123 | La clave HMAC | `MfaCripto.hmac` (visibilidad de paquete) |
| `SecretKey claveTotp()` | 126–128 | La clave AES | `MfaCripto` (visibilidad de paquete) |

**La distinción clave: `correo()` frente a `correoInscribible()`** (Javadoc 102–106).
- Si el SMTP real se rechazó al arrancar, se deja de **ofrecer** e **inscribir** el correo, pero `correo()` sigue siendo `true`.
- Un factor de correo ya activo **sigue exigiéndose** en el login y falla cerrado (503 `MFA_ENVIO_FALLIDO`).
- Apagarlo del todo haría que esas cuentas entraran solo con la contraseña.
- Nunca se cambia a Mailpit.

**Visibilidad de las claves.** `claveHmac()` y `claveTotp()` son de paquete: solo `MfaCripto` (mismo paquete) las obtiene; ningún controlador ni servicio de otro paquete puede pedirlas.

---

# 2. `GuardiaSmtpRelajado.java`

## 2.0 Propósito

Javadoc: el SMTP de laboratorio (Mailpit en la misma máquina) relaja tres cosas: confía en un certificado autofirmado (`mail.smtp.ssl.trust`), no autentica (`mail.smtp.auth=false`) y no exige STARTTLS. Eso solo es aceptable contra *loopback*. Si alguna relajación está activa y el servidor no es `localhost`, `127.0.0.1` o `::1`, el arranque **falla**: el código de verificación jamás viaja sin una identidad verificada hacia un proveedor real.

## 2.1 Constructor (líneas 18–25)

- **D.** Lee de `Environment`:
  - `spring.mail.host`;
  - `...mail.smtp.ssl.trust`;
  - `...mail.smtp.auth` (por defecto `"true"`);
  - `...mail.smtp.starttls.required` (por defecto `"true"`);
  - `...mail.smtp.ssl.enable` (por defecto `"false"`).

  Llama a `verificar(...)` y después a `verificarIdentidad(host, ...ssl.checkserveridentity con "true" por defecto)`.
- **F.** Una excepción aborta el arranque.

## 2.2 `static void verificarIdentidad(String host, String checkServerIdentity)` (líneas 28–33)

- **D.** Sin host, o con un host *loopback*: `return`. Con `checkServerIdentity = "false"` (sin distinguir mayúsculas): `IllegalStateException`.
- **H.** Javadoc (auditoría M1): sin verificar el nombre del servidor, un SMTP real podría **suplantarse** y recibir los códigos y la clave SMTP.

## 2.3 `static void verificar(String host, String trust, String auth, String starttlsRequerido, String tlsImplicito)` (líneas 35–42)

- **D.**
  1. Sin host: `return` («sin SMTP configurado no hay nada que relajar»).
  2. `relajado` si se cumple alguna de estas condiciones:
     - `trust` no está vacío;
     - `auth` es `"false"`;
     - `starttlsRequerido` es `"false"` **y** `tlsImplicito` no es `"true"`. Con TLS implícito (puerto 465), STARTTLS no aplica.
  3. `relajado && !esLoopback(host)`: `IllegalStateException` con un mensaje que explica la configuración segura.
- **G.**

| host | auth | starttls.required | ssl.enable | Resultado |
|---|---|---|---|---|
| `127.0.0.1` | `false` | `false` | `false` | Permitido (Mailpit) |
| `smtp.gmail.com` | `true` | `true` | `false` | Permitido |
| `smtp.gmail.com` | `true` | `false` | `true` | Permitido (465 con TLS implícito) |
| `smtp.gmail.com` | `false` | `true` | `false` | **Aborta** |

- **I.** `GuardiaSmtpRelajadoTest`: `sinSmtpOConValoresSegurosNoHayRestriccion`, `tlsImplicitoEnProveedorRealNoEsUnaRelajacion` y `laRelajacionSoloSePermiteContraLoopback`.

## 2.4 `private static boolean esLoopback(String host)` (líneas 44–47)

- **D.** `trim().toLowerCase(Locale.ROOT)` y la igualdad exacta con `localhost`, `127.0.0.1`, `::1` o `[::1]`.
- **Límite.** `127.0.0.2` (también *loopback*) o un nombre que resuelva a `127.0.0.1` **no** cuentan: la lista es literal, lo que la hace más restrictiva, no más permisiva.

---

# 3. `GuardiaTotpLaboratorio.java`

## 3.0 Propósito

Javadoc: TOTP está autorizado en el laboratorio (perfil `test`) y, con autorización **explícita**, en la demostración privada (perfil `staging`): `incidesec.seguridad.mfa.totp-autorizado-staging=true`, *cookie* `Secure` y `modo-local=false` (`docs/despliegue/MFA_STAGING.md`). En cualquier otro caso, `totp-disponible=true` hace **fallar** el arranque. Así, una variable olvidada no habilita TOTP en `dev`.

## 3.1 Constructor (líneas 17–26)

- **D.**
  1. Si los perfiles `test` y `staging` están activos a la vez: `IllegalStateException` (el laboratorio no puede relajar `staging`).
  2. `verificar(totp, test activo, stagingAutorizado)`, donde `stagingAutorizado` se cumple solo con las cuatro condiciones a la vez:
     - perfil `staging` activo;
     - `totp-autorizado-staging = true` (por defecto `false`);
     - `incidesec.sesion.cookie.secure = true` (por defecto `true`);
     - `incidesec.sesion.modo-local` **no** `true` (por defecto `false`).
- **E.** `Environment.acceptsProfiles(Profiles.of(...))`.

## 3.2 `static void verificar(boolean totpDisponible, boolean perfilLaboratorio)` (líneas 28–30)

Sobrecarga de compatibilidad con `stagingAutorizado = false`. La usan las pruebas (`GuardiaTotpLaboratorioTest.totpSoloSePermiteEnElPerfilDeLaboratorio`).

## 3.3 `static void verificar(boolean totpDisponible, boolean perfilLaboratorio, boolean stagingAutorizado)` (líneas 32–38)

- **D.** `totpDisponible && !perfilLaboratorio && !stagingAutorizado` lanza `IllegalStateException` con las instrucciones (quitar la variable o usar `iniciar.cmd lab`).
- **G.** `dev` con `totp-disponible=true`: aborta. `lab` (perfil `test`): permitido. `staging` sin `totp-autorizado-staging`: aborta.
- **I.** `GuardiaTotpLaboratorioTest`: `conEntornoRealElPerfilTestLoAutorizaYOtrosPerfilesNo` y `stagingSoloConAutorizacionExplicitaCookieSecureYSinModoLocal`.

**Por qué existe** (para la defensa): TOTP está **diseñado e implementado**, pero su uso en producción no está aprobado por el proyecto. La guardia convierte esa decisión en una regla que se comprueba al arrancar.

---

# 4. `DiagnosticoClaveTotp.java`

## 4.0 Propósito

Javadoc: la continuidad de la clave TOTP entre arranques.
- Al arrancar con TOTP, cuenta cuántos factores vigentes se cifraron con **otra** clave: no podrán verificarse.
- **Solo diagnostica**: nunca regenera, ni descifra, ni modifica, ni imprime la clave.
- La base de laboratorio puede tener factores de pruebas automáticas con claves aleatorias; por eso es una advertencia y no un bloqueo.
- **Excepción:** para las organizaciones de `incidesec.seguridad.mfa.dominios-continuidad` (las de laboratorio del estudiante, que fija `iniciar.ps1 lab`), un factor cifrado con otra clave **aborta** el arranque.

## 4.1 Constructor (líneas 32–39)

- **A.** `public DiagnosticoClaveTotp(MfaDisponibilidad disp, JdbcTemplate jdbc, MfaCripto cripto, @Value("${incidesec.seguridad.mfa.dominios-continuidad:}") List<String> dominiosContinuidad)`.
- **C.** `cripto` **no se guarda**: se inyecta solo para que Spring construya `MfaCripto` **antes**, y así `MfaCripto.versionActual()` ya tenga la huella de la clave vigente (dependencia de orden, Javadoc 30–31).
- **D.**
  1. Normaliza `dominiosContinuidad`: `trim`, descarta los vacíos y pasa a minúsculas. Con la propiedad vacía, Spring entrega una lista vacía (o con un elemento vacío, que se descarta).
  2. `if (disp != null && disp.totp()) exigirContinuidad()`.
- **H.** Hacer la comprobación en el constructor, y no en `run`, garantiza que el servidor **no** llegue a escuchar con una clave equivocada (`run` corre con el puerto abierto).

## 4.2 `public void run(ApplicationArguments args)` (líneas 41–60)

- **D.**
  1. Sin TOTP: `return`.
  2. `otra` = factores TOTP vigentes cuya versión empieza por `v1:` y es **distinta** de la actual.
  3. `iguales` = factores con la versión actual.
  4. `otra > 0`: `log.warn` con los dos números y la instrucción de recuperación (`mfa-lab.ps1 Importar` o el restablecimiento desde Administración). Si no: `log.info`.
  5. Cualquier `RuntimeException` produce un aviso con el nombre de la clase y **no** detiene el arranque.
- **Matiz de la consulta.** `LIKE 'v1:%'` **excluye** los factores sin versión o con la versión antigua `"v1"` (sin huella). Esos no se cuentan como «otra clave»: su clave es desconocida.

## 4.3 `void exigirContinuidad()` (líneas 63–76)

- **D.**
  1. Sin dominios protegidos: `return`.
  2. Consulta:
     ```sql
     SELECT count(*) FROM factores_mfa f JOIN organizaciones o ON o.id = f.organizacion_id
      WHERE f.tipo = 'TOTP' AND f.estado IN ('PENDIENTE','ACTIVO') AND lower(o.dominio) = ANY (?) AND o.deleted_at IS NULL
        AND f.clave_cifrado_version IS DISTINCT FROM ?
     ```
     - El parámetro `?` del `ANY` es un `String[]`: el controlador JDBC de PostgreSQL lo envía como `text[]`.
     - `IS DISTINCT FROM` trata `NULL` como un valor: un factor **sin** versión también cuenta (más estricto que `run`).
  3. `distintos > 0`: `IllegalStateException` con el número y los dominios (no la clave): «Arranque abortado para no dejar cuentas sin poder entrar. No se borró ni regeneró nada».
- **G.** El estudiante arranca `lab` con una clave TOTP nueva por error: el arranque se detiene antes de abrir el puerto y le indica restaurar la clave original.
- **I.** `DiagnosticoClaveTotpTest`: `factoresDeLasOrganizacionesProtegidasConOtraClaveAbortanSinTocarNada` y `sinFactoresDistintosOSinDominiosConfiguradosNoAborta`.
- **Límite.** No cubre el TOTP del administrador de plataforma (O-5.11, `13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md` §9).

---

# 5. `VerificacionSmtp.java`

## 5.0 Propósito

Javadoc: al arrancar con OTP por correo y un SMTP **real**, comprueba la conexión, el TLS y la autenticación **sin enviar ningún mensaje** (`JavaMailSenderImpl.testConnection`). Si falla, registra un código estable y deja de **ofrecer** e **inscribir** el correo; no cambia a Mailpit ni detiene el resto del sistema. Retrasa el arranque como mucho lo que duren los tiempos de espera SMTP (5 s + 8 s). Nunca registra el usuario ni la contraseña.

## 5.1 Constructor (líneas 26–30)

`sender = ObjectProvider.getIfAvailable()` (puede ser `null`), `mailer` y `disp`.

## 5.2 `public void afterSingletonsInstantiated()` (líneas 34–49)

- **A.** `@Override` de `SmartInitializingSingleton`: Spring lo llama cuando ya existen **todos** los *singletons* y antes de arrancar el ciclo de vida (y por tanto Tomcat). Javadoc (auditoría B10): ninguna inscripción entra mientras se verifica.
- **D.**
  1. Sin correo, o si `sender` no es un `JavaMailSenderImpl` (*pattern matching* `instanceof ... s`): `return`.
  2. Con `mailer.capturaLocal()`: aviso «SMTP de LABORATORIO (captura local en host:puerto): los códigos NO llegan a buzones externos» y `return`.
  3. `s.testConnection()`: abre la conexión, negocia TLS y autentica.
  4. Éxito: `log.info("SMTP VERIFICADO ... (no se envió ningún mensaje)")`.
  5. Fallo: `codigo = SmtpMfaMailer.clasificar(e)`, `disp.smtpNoVerificado(codigo)` y un aviso con el código y el host.
- **F.** El único efecto es `fallaSmtp` en `MfaDisponibilidad` y el log.
- **I.** `VerificacionSmtpTest` (6 pruebas): `credencialValida_verificado_yElCorreoSigueInscribible`, `credencialIncorrecta_SMTP_AUTENTICACION_correoNoInscribible_sinSecretosEnLog`, `proveedorDesconectado_SMTP_CONEXION`, `falloTls_SMTP_TLS`, `mailpitSeleccionadoExplicitamente_noSeVerificaNiSeDeshabilita` y `smtpRealNuncaEnviaADominiosReservadosDePrueba`.

---

# 6. `MfaMailer.java` (interfaz)

Javadoc: adaptador de correo **saliente** (SMTP), independiente del gateway Postfix y Rspamd de correo **entrante** (`../../14_GATEWAY_SMTP_LINUX/`).

| Método | Línea | Contrato |
|---|---|---|
| `void enviar(String correoDestino, String codigo, Duration vigencia) throws MfaEnvioException` | 7 | Entrega el código al servidor SMTP. El `throws` de una excepción no comprobada es solo documental |
| `default boolean capturaLocal()` | 10–12 | `true` si el SMTP es una captura local de laboratorio (Mailpit): el mensaje no sale de la máquina. Por defecto, `false` |

Única implementación: `SmtpMfaMailer`. La interfaz permite sustituirla en las pruebas (`MfaSmtpCaidoIT`). También la usa `notificaciones/CorreoAvisos` (llama a `capturaLocal()`, línea 72).

---

# 7. `SmtpMfaMailer.java`

## 7.0 La clase

Javadoc:
- envía el código por SMTP saliente (`spring.mail.*` o las variables `SPRING_MAIL_HOST`, `_PORT`, `_USERNAME` y `_PASSWORD`);
- el código solo viaja en el cuerpo y no se registra en el log;
- **que `send()` termine sin error significa que el servidor SMTP ACEPTÓ el mensaje, no que llegó al buzón**;
- con un host *loopback* (Mailpit), el mensaje se queda en la máquina.

| Campo | Uso |
|---|---|
| `log` | Log de metadatos sin secretos |
| `sender` | `JavaMailSender` o `null` |
| `remitente` | `incidesec.mfa.remitente` (por defecto `noreply@incidesec.local`) |
| `capturaDeclarada` | `incidesec.mfa.captura-local`. Solo lo declara `iniciar.ps1 -Correo` (Mailpit); un relay real en `localhost`, como un Postfix local, **no** es captura local (auditoría M4) |

## 7.1 Constructores

| Firma | Líneas | Uso |
|---|---|---|
| `@Autowired public SmtpMfaMailer(ObjectProvider<JavaMailSender> sender, SeguridadProperties props, @Value("${incidesec.mfa.captura-local:false}") boolean capturaDeclarada)` | 34–39 | El que usa Spring (`@Autowired` elige este entre los tres). Delega con `sender.getIfAvailable()` |
| `public SmtpMfaMailer(JavaMailSender sender, String remitente)` | 42–44 | Para pruebas: equivale a una captura declarada (`true`) |
| `public SmtpMfaMailer(JavaMailSender sender, String remitente, boolean capturaDeclarada)` | 46–50 | El constructor completo, que asigna los campos |

## 7.2 `private String host()` (líneas 52–54)

Si `sender` es un `JavaMailSenderImpl` con host, lo devuelve sin espacios y en minúsculas; si no, `""`.

## 7.3 `public boolean capturaLocal()` (líneas 56–60)

`capturaDeclarada && host` *loopback* (la misma lista literal que `GuardiaSmtpRelajado`). **Las dos** condiciones son necesarias: una declaración sin *loopback* no basta, y un *loopback* sin declaración tampoco. Prueba: `SmtpMfaMailerTest.soloUnHostLoopbackEsCapturaLocal`.

## 7.4 `public void enviar(String correoDestino, String codigo, Duration vigencia)` (líneas 63–91)

- **D.**
  1. `sender == null`: `MfaEnvioException("SMTP_NO_CONFIGURADO", ...)`.
  2. Construye un `SimpleMailMessage`:
     - `from` = el remitente;
     - `to` = el destino;
     - `subject` = «IncideSec: codigo de verificacion»;
     - el texto con el código, la vigencia en minutos y el aviso «si usted no inició esta operación...».
  3. `dominio` = lo que sigue a la **última** `@`; o `"?"` si no hay ninguna.
  4. Si **no** es captura local y el dominio está reservado (`reservado`, §7.5): `log.warn("... NO ENVIADO codigo=SMTP_DESTINO_RESERVADO ... destino=***@dominio")` y `MfaEnvioException("SMTP_DESTINO_RESERVADO", ...)`. Comentario: por un SMTP real, las cuentas de prueba solo generarían rebotes y dañarían la reputación del remitente.
  5. `sender.send(m)`. Si lanza una `RuntimeException`, `codigoFallo = clasificar(e)`, un aviso de metadatos y `MfaEnvioException(codigoFallo, "No se pudo entregar el correo al servidor SMTP (" + nombre de la clase + ")", e)`. El mensaje original no se propaga: podría contener direcciones.
  6. Éxito: `log.info("... ACEPTADO por SMTP host puerto destino=***@dominio capturaLocal=... (aceptado no es entregado al buzon)")`.
- **F.** Envía un correo, o lanza la excepción. Nunca registra en el log el código, el usuario ni la dirección completa.
- **G.** Destino `ana@empresa.test` con un SMTP real: no se envía (`SMTP_DESTINO_RESERVADO`). El mismo destino con Mailpit declarado: se envía y queda en Mailpit.
- **I.** `SmtpMfaMailerTest`: `entregaElCodigoPorSmtpAlDestinatario` y `siElServidorSmtpNoResponde_lanzaMfaEnvioException_sinFiltrarCodigoNiDestino`. `MailpitRealIT` (requiere Mailpit activo; **NO EJECUTADA** en este lote).

## 7.5 `public static boolean reservado(String dominio)` (líneas 94–97)

- **D.** Normaliza el dominio. Es reservado si:
  - está vacío o es `"?"`;
  - cumple `(.+\.)?(example|test|invalid|localhost)`, es decir, si es o termina en uno de los TLD reservados por las RFC 2606 y 6761;
  - o cumple `(.+\.)?example\.(com|net|org)`.
- **G.** `empresa.test`, `example.com` y `correo.example.org` son reservados; `empresa.bo` no.

## 7.6 `public static String clasificar(Throwable e)` (líneas 100–119)

- **B.** Un código estable del fallo, para la auditoría y el diagnóstico; nunca el texto del servidor.
- **D.**
  1. `MailAuthenticationException`: `SMTP_AUTENTICACION`.
  2. `MailSendException` **sin causa** (Spring guarda las causas por mensaje): clasifica cada una de `getMessageExceptions()` de forma recursiva y devuelve la primera distinta de `SMTP_ERROR`.
  3. Recorre la cadena de causas (`getCause()`), comparando por **nombre de clase**, para no depender de las clases de Jakarta Mail en tiempo de compilación:
     - `...AuthenticationFailedException`: `SMTP_AUTENTICACION`;
     - `SSLException` o un nombre que contenga `SSLHandshake`: `SMTP_TLS`;
     - `...AddressException`: `SMTP_DESTINATARIO`;
     - `...SendFailedException`: `SMTP_RECHAZADO` (destinatario, relay o política del proveedor);
     - `ConnectException`, `UnknownHostException` o `...MailConnectException`: `SMTP_CONEXION`;
     - `SocketTimeoutException`: `SMTP_TIEMPO_AGOTADO`.
  4. Si nada coincide: `SMTP_ERROR`.
- **H.** El orden importa: una autenticación fallida dentro de un TLS correcto debe clasificarse como autenticación.
- **I.** `SmtpMfaMailerTest.clasificaElFalloSinUsarElTextoDelServidor`.

---

# 8. `MfaEnvioException.java`

`public class MfaEnvioException extends RuntimeException`. Javadoc: un fallo al entregar el correo al servidor SMTP. El mensaje **nunca** contiene el código ni el destinatario.

| Elemento | Líneas | Explicación |
|---|---|---|
| `codigo` | 5 | Código estable (lista en la Javadoc, línea 11) |
| `public MfaEnvioException(String mensaje, Throwable causa)` | 7–9 | Con `codigo = "SMTP_ERROR"`. **Sin llamadores** en producción: los tres `throw` de `SmtpMfaMailer` usan el de 3 parámetros |
| `public MfaEnvioException(String codigo, String mensaje, Throwable causa)` | 12–15 | El completo |
| `public String codigo()` | 17–19 | Lo lee `MfaService` (líneas 367–368 y 526–527: auditoría `MFA_ENVIO_FALLIDO` con el código como motivo, y el log). `VerificacionSmtp` no lo usa: clasifica la excepción con `clasificar` |

**Por qué conserva la causa:** la cadena de causas sirve a `clasificar`. El `GlobalExceptionHandler` nunca la ve, porque `MfaService` la convierte en `ApiException` 503 `MFA_ENVIO_FALLIDO`.

---

# 9. Defensa del bloque

- *«¿Puede el sistema enviar códigos por un canal inseguro?»* Solo contra *loopback* (Mailpit) y declarándolo. Para un servidor real, `GuardiaSmtpRelajado` exige autenticación, STARTTLS o TLS implícito y la verificación de identidad, o el backend no arranca.
- *«¿Qué pasa si el SMTP cae?»*
  - Si cae **al arrancar**, se dejan de ofrecer nuevas inscripciones por correo.
  - Si cae **durante un login**, el desafío se invalida y se responde 503 `MFA_ENVIO_FALLIDO`; la cuenta no entra solo con la contraseña (`MfaSmtpCaidoIT.siElSmtpNoResponde_respondeControladoRevocaElFactorYAudita`).
- *«¿"Enviado" significa que el usuario lo recibió?»* No. Significa que el servidor SMTP aceptó el mensaje. El sistema lo dice así en el log y la interfaz distingue la captura local.
- *«¿TOTP está en producción?»* No. Está implementado y probado en el laboratorio; `GuardiaTotpLaboratorio` impide activarlo fuera de `test` o de un `staging` autorizado.

# 10. Observaciones de este documento

| Id | Observación | Evidencia | Tipo |
|---|---|---|---|
| O-5.14 | `claveDesdeBase64` mide la degeneración contando valores de byte distintos (≥ 8): es una heurística, no una medida de entropía | `MfaDisponibilidad.java:73–83` | Límite documentado |
| O-5.15 | `MfaEnvioException(String, Throwable)` y `MfaDisponibilidad.fallaSmtp()` sin llamadores en `backend/src/main/java` | `grep` | Código sin uso (se suma a H-23) |
