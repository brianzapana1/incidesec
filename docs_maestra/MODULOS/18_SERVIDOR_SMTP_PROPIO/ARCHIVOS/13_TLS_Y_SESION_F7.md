# F7 — STARTTLS: `red/ContextoTls`, `ServidorSmtp`, `SesionSmtp`, `LectorLineas.pendientes` y `Sobre.tls`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS con un certificado de laboratorio (2026-11-25, commit `a3fcdb7`).** **PENDIENTE DE VALIDACIÓN UBUNTU.** Sin certificado público; sin autenticación de cliente; sin MTA-STS ni DANE. Código leído con `git show a3fcdb7:<ruta>`; líneas de `a3fcdb7`; inventario contrastado con `javap -p`. Diseño y diagramas de estado: `../20_IMPLEMENTACION_F7_TLS_AUTENTICACION.md` §3 (no se repiten).
>
> Este documento explica el archivo **nuevo** `ContextoTls` y **solo los miembros nuevos o cambiados por F7** en `ServidorSmtp`, `SesionSmtp`, `LectorLineas` y `Sobre`. Las fichas de F1–F4 de esos archivos siguen en `02_RED.md`, `03_PROTOCOLO.md`, `04_SESION.md` y `05_RECEPCION_Y_DESTINATARIOS.md`, que remiten aquí en cada sección afectada.

| Archivo | Líneas | Nuevo o cambiado en F7 |
|---|---:|---|
| `red/ContextoTls.java` | 70 | **nuevo**: clase, constructor privado y `cargar` |
| `red/ServidorSmtp.java` | 216 | campos `tls`, `tlsObligatorio`; **nuevo** constructor de 4 argumentos; el de 2 delega; `atender` pasa TLS a la sesión |
| `sesion/SesionSmtp.java` | 401 | campos `socket` (ya no final), `tls`, `tlsObligatorio`, `tlsInfo`, `limiteNanos`; **nuevo** constructor de 7 argumentos y **nuevo** `starttls`; cambian el constructor de 5, `atender`, `procesar`, `saludar`, `mail` y `data` |
| `protocolo/LectorLineas.java` | 137 | **nuevo** `pendientes()` |
| `recepcion/Sobre.java` | 25 | componente `tls`; constructor compacto cambiado; **nuevo** constructor de 3 argumentos |

Implícitos: el accesor `tls()` y el constructor canónico de 4 componentes de `Sobre` (el compacto explícito es su cuerpo), y las lambdas de `SesionSmtp` (`Espera` del lector), fuera del recuento.

---

# 0. Conceptos

**TLS (*Transport Layer Security*)**
1. Un túnel cifrado entre dos programas.
2. Protocolo (RFC 8446 para 1.3) que da confidencialidad, integridad y autenticación del servidor con claves acordadas en un *handshake* y un certificado X.509.
3. Hablar por teléfono con una línea a prueba de escuchas y con identificador de llamada verificado.
4. Que nadie en la red lea ni modifique el correo en tránsito entre el cliente y este servidor.
5. JSSE del JDK (`SSLContext`, `SSLSocket`); solo TLS 1.2 y 1.3 (RFC 8996 retira 1.0/1.1).
6. Sin criptografía propia: suites y protocolos los elige JSSE.
7. `SSLSocket` montado sobre el socket TCP existente.
8. Implementar cifrado propio (nunca); un proxy TLS externo (stunnel; dependencia).
9. El contenido y las direcciones viajarían en claro.
10. «TLS cifra el **enlace**, no es cifrado extremo a extremo: el servidor ve el contenido.»

**STARTTLS (RFC 3207)**
1. Empezar a hablar en claro y pasar a cifrado en la misma conexión.
2. Extensión SMTP: el servidor la anuncia en EHLO; el cliente envía `STARTTLS`, recibe `220` y empieza el *handshake* sobre el mismo TCP; después todo el estado SMTP se olvida (§4.2) y hay que repetir EHLO.
3. Entrar a una sala y, ya dentro, cerrar la puerta antes de hablar en privado.
4. El puerto 25 no tiene TLS implícito; STARTTLS lo añade.
5. `SesionSmtp.starttls`; `--tls-almacen` y `--tls-obligatorio`.
6. Es el mecanismo estándar entre MTA.
7. Ver §3.7.
8. TLS implícito (SMTPS, puerto 465, para envío de clientes).
9. Sin él, el correo entre servidores iría siempre en claro.
10. «**Oportunista** = solo si el cliente lo pide (un atacante en medio puede quitar el anuncio); **obligatorio** = `530` a MAIL sin TLS.»

**Handshake**
1. El saludo inicial en que cliente y servidor acuerdan cómo cifrar.
2. Intercambio TLS: versión, suite, claves efímeras (ECDHE), certificado del servidor y prueba de posesión de su clave privada.
3. Dos personas que acuerdan un idioma y se enseñan el carné antes de hablar.
4. Establecer claves sin que un tercero las conozca.
5. `SSLSocket.startHandshake()` en `starttls`.
6. Si falla, la conexión se cierra: **nunca** se vuelve a texto plano.
7. JSSE envía y recibe los mensajes del *handshake* por el socket.
8. Ninguna.
9. No habría claves.
10. «Un *handshake* fallido no recibe respuesta SMTP en claro (`F7-TLS-02`).»

**Certificado X.509**
1. Un carné digital del servidor.
2. Estructura firmada que une una clave pública con un nombre (`CN`, `SAN`) y una vigencia, emitida por una autoridad (CA).
3. Un DNI con foto y sello del registro civil.
4. Que el cliente sepa que habla con el servidor correcto.
5. `ContextoTls.cargar` exige uno vigente y avisa si caduca en < 30 días; el de laboratorio es EC P-256, `CN=smtp.lab.invalid`, `SAN=dns:smtp.lab.invalid`, 2 días.
6. Rechazar caducados evita servir un TLS que los clientes rechazarían.
7. `X509Certificate.checkValidity()`.
8. Claves sin certificado (no interoperable con SMTP).
9. El cliente no podría verificar la identidad.
10. «Es de laboratorio: no lo emite una CA pública y nadie fuera de la prueba confía en él.»

**PKI (infraestructura de clave pública)**
1. El sistema de autoridades que avalan certificados.
2. Jerarquía de CA raíz e intermedias; el cliente confía en las raíces de su almacén y verifica la cadena hasta una de ellas.
3. El registro civil que emite DNI y en el que todos confían.
4. Confiar en desconocidos sin compartir secretos antes.
5. En el laboratorio no hay CA: el cliente de prueba confía solo en el certificado concreto (`PruebasF7.clienteConfiado`, `escenarios_f5_f7.py` con `cafile`).
6. Es la base de HTTPS y de TLS en correo.
7. Cadena de firmas certificado → CA.
8. DANE (registros TLSA con DNSSEC), confianza explícita por huella.
9. No habría forma general de verificar servidores.
10. «Un certificado autofirmado no es inseguro en laboratorio si el cliente lo fija explícitamente.»

**KeyStore**
1. El almacén de la clave privada y el certificado propios.
2. `java.security.KeyStore`, aquí de tipo PKCS12 protegido por contraseña; lo lee un `KeyManagerFactory`.
3. La caja fuerte donde se guarda el sello.
4. El servidor necesita su clave privada para el *handshake*.
5. `--tls-almacen=<p12>`; contraseña en `INCIDESEC_SMTP_TLS_CLAVE`; creado con `keytool` (paso 4 de `validar-f5-f7-ubuntu.sh`).
6. Formato estándar del JDK, sin dependencias.
7. `KeyStore.load(in, clave)`; exactamente una entrada de clave.
8. PEM sueltos (requieren código de carga propio).
9. No habría TLS de servidor.
10. «La contraseña nunca va en un argumento ni en un archivo versionado.»

**TrustStore**
1. El almacén de las autoridades en las que se confía.
2. `KeyStore` de certificados de CA que usa un `TrustManagerFactory` para validar al otro extremo.
3. La lista de registros civiles cuyos DNI aceptas.
4. Decidir en qué certificados ajenos confiar.
5. El servidor SMTP no valida clientes (`ctx.init(km, null, null)`: sin TrustManager propio). El cliente HTTPS hacia IncideSec usa el del JDK (o `javax.net.ssl.trustStore`). Las pruebas crean uno con el certificado de laboratorio.
6. Sin «confiar en todo».
7. `TrustManagerFactory.init(almacen)`.
8. Confiar en todo (inseguro).
9. Cualquiera podría hacerse pasar por el servidor.
10. «Un cliente que no confía en la CA de laboratorio aborta el *handshake* (`F7-TLS-02`).»

---

# 1. `red/ContextoTls.java`

**Dónde vive:** `smtp/src/main/java/com/incidesec/smtp/red/ContextoTls.java` (en `red` porque produce la fábrica de sockets que usa la sesión). **Por qué:** cargar el almacén PKCS12 de forma segura y producir un `SSLSocketFactory` de JSSE. **Quién lo llama:** `Principal.main` (línea 82) y `PruebasF7` (`F7-TLS-01` a `03`). **A quién llama:** `Files`, `KeyStore`, `X509Certificate`, `KeyManagerFactory`, `SSLContext`. **Datos:** archivo PKCS12 y su contraseña (`char[]`). **Controles:** archivo regular, no enlace, ≤ 1 MiB; exactamente una clave privada; certificado vigente; aviso si caduca en < 30 días; registra el sujeto y la fecha de fin, **nunca** la contraseña.

## 1.0 La clase `public final class ContextoTls` (28–70)
A: final, sin estado salvo `LOG`. B: utilidad de carga. C–F: ver `cargar`. G: ver 1.2. H: «sin criptografía propia»; la sesión limita a TLS 1.2/1.3. I: `F7-TLS-*`. J: «¿Se recarga el certificado sin reiniciar?» No.

## 1.1 `private ContextoTls()` (32–33)
A–J: constructor privado de clase de utilidades; nadie lo llama; «¿por qué?» Solo método estático.

## 1.2 `public static SSLSocketFactory cargar(Path almacen, char[] clave)` (35–69)
- **A.** Público estático; `IOException`, `GeneralSecurityException`.
- **B.** Cargar la clave y el certificado del servidor.
- **C.** Ruta del `.p12` y contraseña.
- **D.** 1) enlace, no regular o > 1 MiB → `IOException("almacen TLS ausente, enlazado o demasiado grande")`; 2) `KeyStore.getInstance("PKCS12").load(in, clave)` (abierto con `NOFOLLOW_LINKS`); 3) por alias con clave: cuenta; si su certificado es X.509: `checkValidity` (caducado o aún no válido → `GeneralSecurityException("certificado TLS fuera de vigencia")`); fin < ahora + 30 días → aviso; registro del sujeto y la fecha de fin; 4) claves ≠ 1 → `GeneralSecurityException`; 5) `KeyManagerFactory` por defecto con `ks` y `clave`; 6) `SSLContext.getInstance("TLS").init(km, null, null)`; 7) `getSocketFactory()`.
- **E.** `Principal.main` (líneas 77–83, solo si `--tls-almacen`), pruebas.
- **F.** Contraseña errónea → `IOException` de `KeyStore.load` (`F7-TLS-03`); almacén ausente → `IOException`; en `Principal`, todas salen con código 2 «Configuracion invalida (TLS o DNS)».
- **G.** Almacén EC P-256 de 2 días creado con `keytool` → fábrica válida (`F7-TLS-01`).
- **H.** Una sola clave evita que JSSE elija una distinta de la esperada. `TrustManager` nulo = el servidor no pide certificado al cliente.
- **I.** `F7-TLS-01`, `02`, `03`.
- **J.** «¿Se borra la contraseña de memoria?» No: `Principal` pasa `clave.toCharArray()` y no lo limpia (la contraseña ya está en el entorno como `String`). INFORMATIVO.

---

# 2. `red/ServidorSmtp.java` (solo lo nuevo o cambiado en F7)

## 2.1 Campos nuevos `private final javax.net.ssl.SSLSocketFactory tls` y `private final boolean tlsObligatorio` (50–51)
Se fijan en el constructor y se pasan sin cambios a cada `SesionSmtp`. `tls == null` = sin STARTTLS.

## 2.2 `public ServidorSmtp(Configuracion config, Aceptacion aceptacion)` (53–55) — **cambiado: ahora delega**
A: constructor público. B: servidor sin TLS (F1–F6). C: configuración y aceptación. D: `this(config, aceptacion, null, false)`. E: pruebas de F1–F6 y `F7-TLS-03`. F: no lanza. G: STARTTLS → `502`. H: conserva el contrato anterior. I: todas las de F1–F6, `F7-TLS-03`. J: «¿Cambia el comportamiento de F1–F6?» No.

## 2.3 `public ServidorSmtp(Configuracion config, Aceptacion aceptacion, javax.net.ssl.SSLSocketFactory tls, boolean tlsObligatorio)` (58–66) — **nuevo**
A: constructor público. B: servidor con STARTTLS opcional u obligatorio. C: configuración, aceptación, fábrica TLS (o `null`), obligatoriedad. D: guarda `tls`, `tlsObligatorio`, `config`, `aceptacion` y crea `PoliticaDestinatarios(config.destinatarios())` (igual que antes). E: `Principal.main` (línea 133), `F7-TLS-01`, `02`. F: no lanza. G: `new ServidorSmtp(config(), cola, servidorTls, true)`. H: la coherencia «obligatorio exige almacén» la valida `Opciones` (compacto), no aquí. I: `F7-TLS-01`, `02`. J: «¿Se puede pedir obligatorio sin fábrica?» `Opciones` lo impide; desde código, la sesión respondería `530` siempre y `502` a STARTTLS (POR_VERIFICAR: no hay prueba de esa combinación).

## 2.4 `private void atender(Socket socket, String id)` (122–135) — **cambiado en F7** (y en la revisión, NUEVO-08)
Línea 126: `new SesionSmtp(socket, config, politica, aceptacion, id, tls, tlsObligatorio).atender()`. El resto como en `02_RED.md` §1.4. El `try (socket)` cierra el socket TCP original aunque la sesión lo haya envuelto en un `SSLSocket` (que se creó con `autoClose = true`).

---

# 3. `sesion/SesionSmtp.java` (solo lo nuevo o cambiado en F7)

## 3.1 Campos nuevos o cambiados (38–45)
- `private Socket socket` — **ya no `final`**: tras STARTTLS apunta al `SSLSocket`.
- `private final SSLSocketFactory tls` y `private final boolean tlsObligatorio`.
- `private String tlsInfo = ""` — `«<protocolo> <suite>»` tras el *handshake*; vacío en texto plano.
- `private long limiteNanos` — instante límite de la sesión, guardado para crear el nuevo `LectorLineas` tras STARTTLS con el **mismo** plazo.

## 3.2 `public SesionSmtp(Socket, Configuracion, PoliticaDestinatarios, Aceptacion, String)` (61–64) — **cambiado: delega**
A–J: `this(…, null, false)`; lo usan las pruebas de F1–F4; sin TLS; «¿rompe algo?» No.

## 3.3 `public SesionSmtp(Socket socket, Configuracion config, PoliticaDestinatarios politica, Aceptacion aceptacion, String id, SSLSocketFactory tls, boolean tlsObligatorio)` (67–76) — **nuevo**
A: constructor público. B: sesión con STARTTLS. C: los 5 de siempre + fábrica y obligatoriedad. D: asignaciones. E: `ServidorSmtp.atender` (línea 126). F: no lanza. G: ver `F7-TLS-01`. H: la sesión sigue sin cerrar el socket (lo cierra `ServidorSmtp.atender`). I: `F7-TLS-*`. J: «¿Por qué no un *setter*?» Inmutabilidad de la configuración de la sesión.

## 3.4 `public void atender()` (79–122) — **cambiado**
Línea 82: `limiteNanos = System.nanoTime() + duracionMaxSesionMs·10⁶`; línea 83 crea el lector con ese valor y con la `Espera` `restanteMs -> socket.setSoTimeout(min(restanteMs, timeoutLecturaMs))`. Como `socket` es ahora un campo mutable, la lambda ajusta el tiempo de espera del socket **vigente** (el `SSLSocket` tras STARTTLS). El resto, como en `04_SESION.md` §2.3.

## 3.5 `private void procesar(LectorLineas.Linea linea)` (124–163) — **cambiado**
El caso `STARTTLS` se separa de `EXPN, HELP, AUTH, BDAT, ETRN, TURN`: con `tls == null` → `502 5.5.1 Command not implemented` (igual que antes); con `tls` → `starttls(c)`.

## 3.6 `private void saludar(String argumento, boolean extendido)` (165–180) y `private void mail(String argumento)` (182–215) — **cambiados**
- `saludar` (línea 179): la respuesta EHLO añade `250-STARTTLS` **solo** si `tls != null` y `tlsInfo` está vacío (RFC 3207 §4.2: no se anuncia dentro de TLS).
- `mail` (líneas 187–190): con `tlsObligatorio` y sin TLS → `530 5.7.0 Must issue a STARTTLS command first` (RFC 3207 §4), **después** de comprobar el estado (`503` si no hay EHLO) y **antes** del tope de transacciones de F3.

## 3.7 `private void data(String argumento)` (250–302) — **cambiado**
Línea 266: `aceptacion.abrir(new Sobre(helo, remitente, destinatarios, tlsInfo), id, socket.getInetAddress().getHostAddress())`. El `Sobre` lleva el TLS de la transacción, que `ColaDurable.BorradorDurable.confirmar` guarda como `autenticacion.tls`; la IP es la del socket (válida también para el `SSLSocket` superpuesto).

## 3.8 `private void starttls(Comando c)` (328–367) — **nuevo**
- **A.** Privado; `IOException`.
- **B.** Pasar la sesión a TLS sobre el mismo TCP (RFC 3207).
- **C.** El comando (debe venir sin argumento).
- **D.** 1) con argumento → `501 5.5.4 Syntax: STARTTLS`; 2) ya en TLS → `503 5.5.1 TLS already active`; 3) estado distinto de `SALUDO` o `LISTO` (en mitad de una transacción) → `503` de secuencia; 4) `lector.pendientes() > 0` (texto en claro ya recibido detrás de `STARTTLS`) → aviso y `cerrar("554 5.5.1 Error: data after STARTTLS")`; 5) `220 2.0.0 Ready to start TLS`; 6) `tls.createSocket(socket, ip, puerto, true)`; modo servidor; protocolos = los soportados ∩ {TLSv1.3, TLSv1.2}; `soTimeout = timeoutLecturaMs`; 7) `startHandshake()`; si falla → registro con la clase de la excepción y `estado = CERRADA` **sin respuesta** (el canal ya no es SMTP en claro); 8) éxito: `socket = s`, nuevo `LectorLineas` (mismo `limiteNanos`), nueva salida, `tlsInfo = protocolo + " " + suite`, `helo = null`, `reiniciarTransaccion()` (vuelve a `SALUDO`: hay que repetir EHLO), registro «sesion TLS establecida».
- **E.** `procesar`. **F.** `IOException` de escritura; el fallo del *handshake* no se propaga (cierra la sesión).
- **G.** `STARTTLS\r\nMAIL FROM:<inyectado@x.test>\r\n` en un solo paquete → `554` y cierre (`F7-TLS-02`); tras el *handshake*, `MAIL` sin EHLO → `503`; `EHLO` sin `STARTTLS` en la lista; `STARTTLS` repetido → `503 TLS already active` (`F7-TLS-01`).
- **H.** El texto plano pendiente se rechaza para evitar la **inyección de comandos** de RFC 3207 §6 (comandos en claro que se ejecutarían como si llegaran cifrados). Bytes que el cliente envíe después del `220` y antes del *handshake* no los lee el `LectorLineas` viejo: los consume JSSE como registros TLS y el *handshake* falla.
- **I.** `F7-TLS-01`, `F7-TLS-02`, escenarios 1–3 y 8 de `escenarios_f5_f7.py` (8/8 en Windows según el coordinador; Ubuntu PENDIENTE).
- **J.** «¿El *handshake* respeta la duración máxima de la sesión?» Solo el `timeoutLecturaMs` por lectura; un cliente lento en el *handshake* puede alargarlo varias lecturas (BAJA, sin prueba). «¿Se cuentan los comandos de antes?» Sí; el tope de comandos y de transacciones de F3 sigue contando en la sesión cifrada.

---

# 4. `protocolo/LectorLineas.java` — `public int pendientes()` (59–61) — **nuevo**
- **A.** Público. **B.** Octetos ya recibidos en el búfer y aún no leídos.
- **C.** Ninguno. **D.** `fin - pos`.
- **E.** `SesionSmtp.starttls` (paso 4). **F.** No lanza.
- **G.** Tras leer `STARTTLS\r\n` de un paquete que también traía `MAIL FROM:…\r\n`, devuelve > 0.
- **H.** Solo ve lo que ya está en el búfer de la aplicación; lo que siga en el búfer del núcleo no se cuenta (y no hace falta: lo consume el *handshake*).
- **I.** `F7-TLS-02`. **J.** «¿Por qué no leer y descartar lo pendiente?» Descartarlo en silencio ocultaría un ataque; se cierra la conexión.

---

# 5. `recepcion/Sobre.java` — record con `tls` (14–25)
- **5.1 Componente nuevo `String tls`** — «protocolo y suite de la sesión cifrada (p. ej. `TLSv1.3 TLS_AES_128_GCM_SHA256`); vacío si la transacción fue en texto plano».
- **5.2 Constructor compacto `public Sobre { … }` (16–19) — cambiado.** A: compacto. B: copia inmutable de destinatarios y `tls` nulo → `""`. C: los 4 componentes. D: `List.copyOf`; normaliza `tls`. E: lo invocan los dos constructores. F: `NullPointerException` si `destinatarios` es `null`. G: `new Sobre(h, r, d, null).tls()` = `""`. H: un `Sobre` nunca tiene `tls` nulo, así `ColaDurable` usa `isEmpty()`. I: `F7-TLS-01`. J: «¿Por qué no `Optional`?» Es un dato de texto para el estado.
- **5.3 `public Sobre(String helo, String remitente, List<String> destinatarios)` (22–24) — nuevo.** A–J: constructor de compatibilidad para F1–F6 y las pruebas; `this(…, "")`; «¿por qué?» Evitar cambiar decenas de llamadas existentes.
- **Uso:** `SesionSmtp.data` lo crea con `tlsInfo`; `ColaDurable.BorradorDurable.confirmar` (líneas 595–598) añade `autenticacion.tls`; `EntregaMaildir.copia` escribe `with ESMTPS` si existe.

---

# 6. Explicación oral (≈ 1 minuto)

«STARTTLS se apoya en tres cambios pequeños. `ContextoTls` carga un almacén PKCS12 con una sola clave y un certificado vigente; la contraseña viene del entorno. `ServidorSmtp` pasa esa fábrica a cada sesión. En `SesionSmtp`, EHLO anuncia STARTTLS solo si hay TLS configurado y la sesión aún no es cifrada; al recibir STARTTLS, si el cliente dejó texto en claro detrás, se corta con 554; si no, respondo 220, monto un `SSLSocket` sobre el mismo socket con TLS 1.2 o 1.3, y si el *handshake* falla cierro sin volver a texto plano. Tras el éxito olvido el HELO y obligo a repetir EHLO. Con `--tls-obligatorio`, MAIL sin TLS recibe 530. El protocolo y la suite viajan en el `Sobre` hasta el estado del mensaje.»

# 7. Preguntas difíciles

1. **¿Qué impide la degradación a texto plano?** Con `--tls-obligatorio`, nada se acepta sin TLS. Sin él, STARTTLS es oportunista y un atacante en medio puede quitar el anuncio: limitación conocida del SMTP oportunista (MTA-STS/DANE no aplicados).
2. **¿Por qué se reinicia el estado tras STARTTLS?** RFC 3207 §4.2: lo negociado en claro pudo ser manipulado; el cliente debe volver a saludar.
3. **¿Qué es la inyección tras STARTTLS?** Enviar comandos en claro pegados a `STARTTLS` para que el servidor los ejecute ya dentro de la sesión cifrada; se detecta con `pendientes()` y se cierra con 554.
4. **¿El servidor verifica al cliente?** No; no hay autenticación de cliente ni `TrustManager` propio.
5. **¿Tu TLS está validado en Ubuntu?** No; solo en Windows con un certificado de laboratorio.

**Errores a evitar:** «TLS = extremo a extremo»; «STARTTLS oportunista protege contra un atacante activo»; «el certificado de laboratorio es de confianza pública».
