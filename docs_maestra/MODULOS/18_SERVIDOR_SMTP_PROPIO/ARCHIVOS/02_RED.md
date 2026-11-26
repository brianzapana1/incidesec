# F1 — `red/`: `ServidorSmtp`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-20). NO VALIDADO EN UBUNTU.** Archivo `smtp/src/main/java/com/incidesec/smtp/red/ServidorSmtp.java` (152 líneas). Plantilla A–J como en `01_ARRANQUE.md`.
>
> **F3 (2026-11-25, `2081c45`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** El archivo pasa a 196 líneas: campo `porIp`, constante `DEMASIADAS_POR_IP`, cambios en `aceptarConexiones` y `atender`, cuatro métodos nuevos (`entrarIp`, `salirIp`, `conexionesDe`, `direccionesActivas`) y `rechazar` con firma nueva. F4 (`c7b27fc`) no cambia este archivo. Las líneas de las secciones marcadas «F3» son las de `2081c45`, iguales en `c7b27fc`; las secciones no tocadas conservan la numeración de F1. Amenazas y pruebas: `../14_IMPLEMENTACION_F3_ABUSO.md`.
>
> **F9 (`8f3c21a`, 2026-11-25): IMPLEMENTADO y PROBADO EN WINDOWS solo en lo que la prueba alcanza (`F9-PUB-01` no abre sockets); PENDIENTE DE VALIDACIÓN UBUNTU.** `iniciar` pasa a atar el socket a `config.escucha()` cuando no es `null` (perfil público); `direccion()` solo cambia su comentario. Las líneas de `iniciar` y de `direccion()` son 68–75 y 83–85. El archivo sigue en 216 líneas. §1.2 y la tabla de §1.7 llevan la nota; el resto de este documento no cambia.
>
> **Revisión `356406a` y F7 `a3fcdb7` (2026-11-25): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** El archivo pasa a 216 líneas: la revisión añade `pausa()` (NUEVO-09, §1.5d) y quita la dirección del registro de `atender` (NUEVO-08); F7 añade los campos `tls` y `tlsObligatorio`, el constructor de 4 argumentos y pasa ambos a la sesión. Detalle A–J de F7: `13_TLS_Y_SESION_F7.md` §2.

## 1.0 La clase

`public final class ServidorSmtp implements AutoCloseable`.

| Campo | Tipo | Para qué |
|---|---|---|
| `LOG` | `Logger` | Registro (JUL, del JDK) |
| `DEMASIADAS_CONEXIONES` | `byte[]` | `421 4.7.0 Too many connections, try again later\r\n` en ASCII |
| `DEMASIADAS_POR_IP` (**F3**) | `byte[]` | `421 4.7.0 Too many connections from your address, try again later\r\n` en ASCII |
| `config` | `Configuracion` | Límites |
| `aceptacion` | `Aceptacion` | Se pasa a cada sesión. **Corregido el 2026-11-25:** sin `--directorio-cola` es `Aceptacion.SIN_PERSISTENCIA_F1` (todo DATA válido recibe 451); con `--directorio-cola` es la `ColaDurable` (desde F2), y desde F4 esa cola lleva un `ClasificadorPoliticas`. El texto anterior decía que en producción era siempre `SIN_PERSISTENCIA_F1`, cierto solo en F1 |
| `politica` | `PoliticaDestinatarios` | Una sola instancia inmutable, compartida por todas las sesiones |
| `cupos` | `Semaphore(maxConexiones)` | Límite **global** de conexiones simultáneas |
| `activos` | `Set<Socket>` concurrente | Sockets abiertos, para cerrarlos en `close()` |
| `porIp` (**F3**, línea 45) | `ConcurrentHashMap<InetAddress, Integer>` | Conexiones abiertas por dirección. Una entrada desaparece al llegar a 0, así que nunca hay más entradas que conexiones activas (como mucho `maxConexiones`) |
| `hilos` | `Executors.newVirtualThreadPerTaskExecutor()` | Un hilo virtual por conexión (Java 21) |
| `contador` | `AtomicLong` | Identificador `c1`, `c2`… para el log |
| `escucha` | `ServerSocket` | El puerto abierto |

**Concurrencia:** solo el hilo `smtp-aceptador` usa `escucha` después de `iniciar`; la asignación ocurre antes de `Thread.start`, que garantiza la visibilidad. `activos` es concurrente porque lo modifican el aceptador y los hilos de sesión. `porIp` (F3) también: el aceptador suma (`entrarIp`) y los hilos de sesión restan (`salirIp`); cada cambio de una entrada es atómico (`compute`/`computeIfPresent`).

## 1.1 `public ServidorSmtp(Configuracion config, Aceptacion aceptacion)` (líneas 43–48)

> **F7 (`a3fcdb7`, líneas 53–55):** ahora delega en el constructor de 4 argumentos con `tls = null` y `tlsObligatorio = false`; el trabajo descrito abajo lo hace el nuevo (líneas 58–66). Ver `13_TLS_Y_SESION_F7.md` §2.2–§2.3.

- **A.** Constructor público. Lo llaman `Principal.main` y `PruebasIntegracion.con`.
- **B.** Preparar el servidor **sin** abrir el puerto.
- **C.** `config` y `aceptacion`.
- **D.** Guarda ambos, crea la `PoliticaDestinatarios` a partir de `config.destinatarios()` y el semáforo con `maxConexiones` permisos.
- **E.** Usa `PoliticaDestinatarios`.
- **F.** No lanza excepciones propias.
- **G.** `new ServidorSmtp(Configuracion.desdeArgumentos(), Aceptacion.SIN_PERSISTENCIA_F1)`.
- **H.** Separar «construir» de «iniciar» permite a las pruebas elegir el puerto efímero y arrancar en un punto conocido.
- **I.** Lo cubren todas las pruebas `I-*`.
- **J.** Sin observaciones.

## 1.2 `public synchronized void iniciar() throws IOException` (líneas 51–58; 68–75 en `8f3c21a`)

> **Modificado en F9 (`8f3c21a`, línea 72):** la dirección de enlace ya no es siempre `loopback()`: `new ServerSocket(config.puerto(), 50, config.escucha() == null ? loopback() : config.escucha())`. Sin `--escucha` (o con `--escucha=127.0.0.1`), el comportamiento es el de F1–F8. Con una IP explícita, el socket queda atado **solo a esa IP** (no a todas las interfaces: `Configuracion` rechaza `0.0.0.0` y `::`). Las condiciones para llegar a ese punto las comprueba antes `Principal.exigirPerfilPublico` (`01_ARRANQUE.md` §4.5), **no** esta clase.

- **A.** Público y sincronizado.
- **B.** Abrir el puerto **solo** en 127.0.0.1 (o, desde F9, **solo** en la IP explícita del perfil público) y empezar a aceptar.
- **C.** Ninguna.
- **D.**
  1. Si ya se inició, lanza `IllegalStateException`.
  2. `new ServerSocket(config.puerto(), 50, config.escucha() == null ? loopback() : config.escucha())`: el tercer argumento (*bindAddr*) ata el socket a 127.0.0.1 o, con F9, a la IP indicada. Sin él, Java escucharía en **todas** las interfaces (0.0.0.0). El 50 es la cola de conexiones pendientes del sistema operativo (*backlog*).
  3. `Thread.ofPlatform().name("smtp-aceptador").start(this::aceptarConexiones)`.
  4. Registra en el log «escuchando en localhost/127.0.0.1:<puerto>» (o la IP de F9: `escucha.getLocalSocketAddress()`).
- **E.** Usa `loopback()` y `aceptarConexiones()`.
- **F.** Si el puerto está ocupado, `IOException` (`BindException`).
- **G.** Puerto 0: el sistema asigna uno libre, que devuelve `puerto()`.
- **H.** El aceptador es un hilo de **plataforma** no *daemon*, para que el proceso siga vivo cuando termina `main`.
- **I.** `I-CON-02`: `direccion()` es `127.0.0.1`. Desde la IPv4 de otra interfaz, la conexión **no** se establece:
  - en la ejecución del 2026-11-20 en Windows, el cortafuegos la descartó (tiempo de espera);
  - en Linux se espera un rechazo, `ConnectException` (**NO EJECUTADO**).

  Manual: `Get-NetTCPConnection` mostró `127.0.0.1:2525 Listen` (`06_PRUEBAS.md` §3).
- **J.** «¿Cómo demuestras que no escucha hacia la red?» Con `sudo ss -ltnp | grep 2525` en Ubuntu, que debe mostrar `127.0.0.1:2525` y no `0.0.0.0` (pendiente), y con la prueba `I-CON-02`. **En F9 esa afirmación ya no vale por sí sola:** con `--escucha=<IP>` el servidor sí escucha hacia la red; la defensa es `exigirPerfilPublico` más el paso 3 de `validar-f8-real.sh` (que verifica que, **sin** F9, la escucha es de loopback). No hay prueba que abra el socket con una IP no loopback (`F9-PUB-01` solo valida objetos).

## 1.3 `private void aceptarConexiones()` (líneas 70–95; **77–109 desde F3**)

> **Revisión `356406a` (NUEVO-09; líneas 87–120 en `a3fcdb7`):** cuando `accept()` falla con el socket abierto, además de registrar la clase de la excepción se llama a `pausa()` (100 ms) antes de continuar. Sin la pausa, un fallo persistente (por ejemplo, sin descriptores de archivo, EMFILE) haría girar el bucle sin descanso llenando el registro. Sin prueba automática (no reproducible sin agotar descriptores).

- **A.** Privado. Es el cuerpo del hilo aceptador.
- **B.** Aceptar conexiones y aplicar el límite **antes** de crear un hilo.
- **D.** Mientras `escucha` no esté cerrado:
  1. `accept()`. Una `IOException` con el socket cerrado es la parada normal y sale del bucle. Con el socket abierto se registra y se continúa.
  2. `cupos.tryAcquire()` no bloquea. Si no hay cupo, `rechazar(socket)` y la siguiente conexión.
  3. Asigna `id = "c" + n` y añade el socket a `activos`.
  4. `hilos.execute(() -> atender(socket, id))`. Si el ejecutor ya está parado (`RejectedExecutionException`, carrera con `close()`), deshace lo anterior: quita el socket, libera el cupo y lo cierra.

  **Desde F3 (`2081c45`):**
  - el rechazo global pasa a ser `rechazar(socket, DEMASIADAS_CONEXIONES, "limite de conexiones alcanzado")`;
  - tras obtener el cupo global, `ip = socket.getInetAddress()` y `entrarIp(ip)`. Si devuelve `false`: `cupos.release()` (el cupo global se devuelve **antes** de responder) y `rechazar(socket, DEMASIADAS_POR_IP, "limite de conexiones por direccion alcanzado")`;
  - en la rama `RejectedExecutionException`, también `salirIp(ip)`.
- **E.** Usa `rechazar`, `atender` y `cerrarSilencioso`; desde F3, también `entrarIp` y `salirIp`.
- **F.** No propaga excepciones.
- **H.** Con `tryAcquire` antes de crear el hilo, un cliente que abre mil conexiones no crea mil hilos: recibe un 421 en cada una por encima del límite. Es el control de `08` §9, «Hilos ilimitados».
- **I.** `I-LIM-05`: con un límite de 2, la tercera conexión recibe `421 4.7.0` y se cierra; al liberar una, entra otra.
- **I (F3).** `F3-IP-01` (tercera conexión de la misma IP con tope 2: `421` por dirección) y `F3-LEN-01` (clientes lentos liberan los cupos).
- **J.** «¿Y el límite por IP de `08` §4?» En F1 no estaba implementado. **Implementado en F3** (`2081c45`): `entrarIp` con tope `maxConexionesPorIp` (4 por defecto). En *loopback* todos los clientes son `127.0.0.1`, así que hoy limita a esa dirección (`../14_IMPLEMENTACION_F3_ABUSO.md` §6). L-03 de `../10_IMPLEMENTACION_F1.md` queda resuelto.

## 1.4 `private void atender(Socket socket, String id)` (líneas 97–108; **111–123 desde F3**)

> **Revisión `356406a` (NUEVO-08) y F7 (`a3fcdb7`, líneas 122–135):** el paso 1 registra solo `«<id> conexion abierta»`, **sin** la dirección remota (dato personal; queda en el estado de la cola, 0600, y en la traza `Received` de la copia entregada). El paso 3 crea la sesión con `new SesionSmtp(socket, config, politica, aceptacion, id, tls, tlsObligatorio)` (`13_TLS_Y_SESION_F7.md` §2.4).

- **A.** Privado. Se ejecuta en el hilo virtual de cada conexión.
- **B.** Ejecutar una sesión y **siempre** liberar sus recursos.
- **D.**
  1. Registra en el log el id y la dirección remota (127.0.0.1:puerto).
  2. `try (socket)` cierra el socket al salir, pase lo que pase.
  3. `new SesionSmtp(...).atender()`.
  4. En `finally`: quita el socket de `activos`, libera el cupo y registra en el log «conexion cerrada». **Desde F3**, antes de liberar el cupo, `salirIp(socket.getInetAddress())`: el socket ya está cerrado, pero `getInetAddress()` sigue devolviendo la dirección conectada (contrato del JDK; hallazgo H-F3-02 de `../14_IMPLEMENTACION_F3_ABUSO.md`).
- **E.** Usa `SesionSmtp`; desde F3, `salirIp`.
- **F.** Captura la `IOException` del cierre y la registra en el nivel FINE. `SesionSmtp.atender` no lanza excepciones comprobadas.
- **H.** El `finally` garantiza que una sesión que termina por una excepción no consuma un cupo para siempre.
- **I.** `I-DES-01` (desconexión a mitad de DATA y nueva conexión aceptada) y `I-LIM-05` (cupo recuperado); desde F3, `F3-IP-01` (el cupo de la dirección se devuelve al cerrar) y `F3-IP-02` (el mapa vuelve a 0 entradas).
- **J.** Sin observaciones.

## 1.5 `private static void rechazar(Socket socket, byte[] respuesta, String motivo)` (líneas 154–161, **F3**)

Antes: `private static void rechazar(Socket socket)` (líneas 110–117 en F1), que siempre escribía `DEMASIADAS_CONEXIONES` y registraba «limite de conexiones alcanzado».

- **A–C.** Privado y estático; recibe el socket sobrante, la respuesta en ASCII y el motivo para el registro.
- **D.** Registra `conexion rechazada: <motivo>` como advertencia, escribe `respuesta` y cierra el socket (`try (socket)`).
- **E.** Lo llama `aceptarConexiones` con `DEMASIADAS_CONEXIONES` (cupo global) o `DEMASIADAS_POR_IP` (cupo por dirección).
- **F.** Si la escritura falla, lo registra en el nivel FINE.
- **G.** `rechazar(socket, DEMASIADAS_POR_IP, "limite de conexiones por direccion alcanzado")`.
- **H.** El 421 es la respuesta que RFC 5321 §3.8 prevé para un servicio no disponible: el cliente reintentará más tarde. Parametrizar evita duplicar el método para el segundo motivo. El motivo no incluye la dirección del cliente.
- **I.** `I-LIM-05`, `F3-IP-01`.
- **J.** «¿Por qué el rechazo por IP no dice qué IP?» Porque el registro no debe acumular direcciones; el cliente ya conoce la suya.

## 1.5a `private boolean entrarIp(InetAddress ip)` (líneas 126–137, **nuevo F3**)

- **A.** Privado, de instancia.
- **B.** Sumar una conexión de `ip` si no supera `config.maxConexionesPorIp()`, y decir si se admitió.
- **C.** `ip`: la dirección remota del socket aceptado.
- **D.**
  1. `boolean[] admitida = {false}`: un arreglo de un elemento, porque una lambda solo puede capturar variables efectivamente finales y aquí necesita «devolver» un segundo resultado.
  2. `porIp.compute(ip, (k, n) -> …)`: `actual = n == null ? 0 : n`. Si `actual >= tope`, devuelve `n` sin cambios (si era `null`, la entrada sigue sin existir). Si no, `admitida[0] = true` y devuelve `actual + 1`.
  3. Devuelve `admitida[0]`.
- **E.** Lo llama `aceptarConexiones`. Usa `ConcurrentHashMap.compute` y `Configuracion.maxConexionesPorIp`.
- **F.** No lanza.
- **G.** Con tope 2 y dos conexiones de `127.0.0.1` abiertas: el valor es 2, `compute` lo deja en 2 y el método devuelve `false`.
- **H.** `compute` hace la lectura, la decisión y la escritura de forma atómica para esa clave (`../14_IMPLEMENTACION_F3_ABUSO.md` §2.3). Alternativa: `synchronized` sobre todo el mapa.
- **I.** `F3-IP-01`.
- **J.** «¿Qué pasa si la función de `compute` lanza?» No puede: solo compara y suma.

## 1.5b `private void salirIp(InetAddress ip)` (líneas 140–142, **nuevo F3**)

- **A.** Privado, de instancia.
- **B.** Restar una conexión de `ip` y, al llegar a 0, borrar la entrada.
- **C.** `ip`.
- **D.** `porIp.computeIfPresent(ip, (k, n) -> n <= 1 ? null : n - 1)`: devolver `null` elimina la entrada.
- **E.** Lo llaman `atender` (en `finally`) y `aceptarConexiones` (rama `RejectedExecutionException`).
- **F.** No lanza. Si no hay entrada (no debería pasar), no hace nada.
- **G.** Valor 1 → la entrada desaparece y `direccionesActivas()` baja en 1.
- **H.** Borrar al llegar a 0 es lo que mantiene el mapa acotado (amenaza A3).
- **I.** `F3-IP-01`, `F3-IP-02`.
- **J.** «¿Por qué `computeIfPresent` y no `compute`?» Para no crear una entrada nueva si, por un error, se saliera dos veces.

## 1.5c `public int conexionesDe(InetAddress ip)` y `public int direccionesActivas()` (líneas 145–152, **nuevos F3**)

Dos consultas triviales, con A–J común.
- **A.** Públicas, de instancia.
- **B.** `conexionesDe`: conexiones abiertas ahora desde `ip` (`porIp.getOrDefault(ip, 0)`). `direccionesActivas`: direcciones distintas con alguna conexión (`porIp.size()`).
- **C.** `ip` en la primera; ninguno en la segunda.
- **D.** Lo indicado en B.
- **E.** Solo las pruebas (`F3-IP-01`, `F3-IP-02`, `F3-LEN-01`); el comentario del código dice «para pruebas y diagnóstico».
- **F.** No lanzan.
- **G.** `s.conexionesDe(InetAddress.getLoopbackAddress())` → 2.
- **H.** Lecturas sin bloqueo de un mapa concurrente: el valor puede cambiar justo después, por eso las pruebas esperan con `PruebasAbuso.esperar`.
- **I.** `F3-IP-01`, `F3-IP-02`, `F3-LEN-01`.
- **J.** «¿Exponen datos sensibles?» No se usan fuera de las pruebas y no se registran.

## 1.5d `private static void pausa()` (líneas 166–172, **nuevo en la revisión `356406a`**)

- **A.** Privado estático. **B.** Esperar 100 ms tras un `accept()` fallido (NUEVO-09).
- **C.** Ninguno. **D.** `Thread.sleep(100)`; si se interrumpe, restablece la marca de interrupción (`Thread.currentThread().interrupt()`).
- **E.** `aceptarConexiones` (rama de error con el socket abierto). **F.** No lanza.
- **G.** EMFILE persistente → como mucho 10 avisos por segundo en lugar de miles.
- **H.** Restablecer la interrupción conserva la señal de parada para quien la consulte.
- **I.** Sin prueba automática (no reproducible sin agotar descriptores; doc 17 §3).
- **J.** «¿Por qué 100 ms?» Suficiente para no saturar el registro y corto para recuperarse en cuanto haya descriptores.

## 1.6 `public synchronized void close()` (líneas 121–135)

- **A.** Implementa `AutoCloseable`, sin excepciones comprobadas. Lo llaman el *hook* de `Principal`, el `try`-con-recursos de las pruebas e `I-PAR-01`.
- **B.** Parada ordenada.
- **D.**
  1. Cierra `escucha`: `accept()` lanza la excepción y el aceptador termina.
  2. Cierra cada socket de `activos`: la lectura bloqueada de cada sesión lanza una excepción y la sesión termina.
  3. `hilos.shutdown()` y espera hasta 5 s. Si no terminan, lo advierte en el log.
  4. Si interrumpen la espera, restaura el indicador de interrupción.
  5. Escribe `servidor detenido` con `LOG.info`. Es la última acción, y puede perderse si el *hook* de `java.util.logging` (`LogManager.reset()`) termina antes o si el lector de la tubería ya murió (`../12_APAGADO_Y_REGISTRO_F1.md` §5.6).
- **F.** No lanza excepciones.
- **H.** Cerrar los sockets es necesario: si no, una sesión bloqueada en lectura esperaría hasta su tiempo de espera, de 30 s.
- **I.** `I-PAR-01`: después de `close()`, el cliente ve la conexión cerrada.
- **J.** «¿`ss` vacío prueba que `close()` se ejecutó?» No: el núcleo libera el puerto al morir el proceso, incluso con `kill -9`. Además, `close()` no comparte cerrojo con `aceptarConexiones()`: un socket aceptado durante la parada puede quedar sin cerrar explícitamente hasta que la JVM termine (impacto bajo; `../12_APAGADO_Y_REGISTRO_F1.md` §5.7).

## 1.7 Métodos triviales (A–J común)

| Método (líneas) | Qué hace |
|---|---|
| `public int puerto()` (61–63) | `escucha.getLocalPort()`: el puerto real, útil con el puerto 0 |
| `public InetAddress direccion()` (66–68; 83–85 en `8f3c21a`) | `escucha.getInetAddress()`; el javadoc pasa a «127.0.0.1 salvo el perfil público F9». `I-CON-02` sigue comprobando 127.0.0.1 sin `--escucha` |
| `private static void cerrarSilencioso(AutoCloseable)` (137–143) | `close()`; registra el error en el nivel FINE y nunca lo propaga |
| `private static InetAddress loopback()` (145–151) | `InetAddress.getByAddress("localhost", {127,0,0,1})`, sin resolución DNS. La `UnknownHostException`, imposible con 4 octetos, se convierte en `IllegalStateException` |

- **A–C.** Consultas y utilidades sin estado propio.
- **H.** `loopback()` no usa `InetAddress.getLoopbackAddress()`, que podría devolver `::1` con `java.net.preferIPv6Addresses=true`. La dirección queda explícita y no depende de la configuración de la JVM.
- **I.** `puerto()` y `direccion()`, en todas las `I-*` y en `I-CON-02`.
- **D–G y J.** Lo de la tabla.

# Cómo explicarlo en voz alta (cambio de F9, ≈ 1 minuto)

«`ServidorSmtp` siempre abrió el puerto solo en 127.0.0.1. En F9 hay una excepción controlada: si el operador pasa `--escucha=<IP>`, el socket se ata solo a esa IP, nunca a todas. Pero esta clase no decide si es seguro: eso lo hace `Principal.exigirPerfilPublico` antes de crearla. Por defecto nada cambia y los `ss -ltn` de las validaciones siguen mostrando 127.0.0.1.»

# Preguntas difíciles (F9)

1. **¿Dónde se impide escuchar en `0.0.0.0`?** En el constructor de `Configuracion` (`isAnyLocalAddress`), no en `ServidorSmtp`; esta clase ataría a lo que reciba.
2. **¿Qué pasa si la IP configurada no existe en el equipo?** `ServerSocket` lanza `BindException` (`IOException`) y `Principal` sale con 1 (con un mensaje que aún dice «127.0.0.1», H-F8-06).
3. **¿Está probado que el servidor escuche en una IP pública?** No: la prueba `F9-PUB-01` valida configuración y requisitos, no abre el socket.
