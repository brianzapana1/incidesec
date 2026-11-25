# F1 — `red/`: `ServidorSmtp`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-20). NO VALIDADO EN UBUNTU.** Archivo `smtp/src/main/java/com/incidesec/smtp/red/ServidorSmtp.java` (152 líneas). Plantilla A–J como en `01_ARRANQUE.md`.

## 1.0 La clase

`public final class ServidorSmtp implements AutoCloseable`.

| Campo | Tipo | Para qué |
|---|---|---|
| `LOG` | `Logger` | Registro (JUL, del JDK) |
| `DEMASIADAS_CONEXIONES` | `byte[]` | `421 4.7.0 Too many connections, try again later\r\n` en ASCII |
| `config` | `Configuracion` | Límites |
| `aceptacion` | `Aceptacion` | Se pasa a cada sesión (en producción F1 es `SIN_PERSISTENCIA_F1`) |
| `politica` | `PoliticaDestinatarios` | Una sola instancia inmutable, compartida por todas las sesiones |
| `cupos` | `Semaphore(maxConexiones)` | Límite **global** de conexiones simultáneas |
| `activos` | `Set<Socket>` concurrente | Sockets abiertos, para cerrarlos en `close()` |
| `hilos` | `Executors.newVirtualThreadPerTaskExecutor()` | Un hilo virtual por conexión (Java 21) |
| `contador` | `AtomicLong` | Identificador `c1`, `c2`… para el log |
| `escucha` | `ServerSocket` | El puerto abierto |

**Concurrencia:** solo el hilo `smtp-aceptador` usa `escucha` después de `iniciar`; la asignación ocurre antes de `Thread.start`, que garantiza la visibilidad. `activos` es concurrente porque lo modifican el aceptador y los hilos de sesión.

## 1.1 `public ServidorSmtp(Configuracion config, Aceptacion aceptacion)` (líneas 43–48)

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

## 1.2 `public synchronized void iniciar() throws IOException` (líneas 51–58)

- **A.** Público y sincronizado.
- **B.** Abrir el puerto **solo** en 127.0.0.1 y empezar a aceptar.
- **C.** Ninguna.
- **D.**
  1. Si ya se inició, lanza `IllegalStateException`.
  2. `new ServerSocket(config.puerto(), 50, loopback())`: el tercer argumento (*bindAddr*) ata el socket a 127.0.0.1. Sin él, Java escucharía en **todas** las interfaces (0.0.0.0). El 50 es la cola de conexiones pendientes del sistema operativo (*backlog*).
  3. `Thread.ofPlatform().name("smtp-aceptador").start(this::aceptarConexiones)`.
  4. Registra en el log «escuchando en localhost/127.0.0.1:<puerto>».
- **E.** Usa `loopback()` y `aceptarConexiones()`.
- **F.** Si el puerto está ocupado, `IOException` (`BindException`).
- **G.** Puerto 0: el sistema asigna uno libre, que devuelve `puerto()`.
- **H.** El aceptador es un hilo de **plataforma** no *daemon*, para que el proceso siga vivo cuando termina `main`.
- **I.** `I-CON-02`: `direccion()` es `127.0.0.1`. Desde la IPv4 de otra interfaz, la conexión **no** se establece:
  - en la ejecución del 2026-11-20 en Windows, el cortafuegos la descartó (tiempo de espera);
  - en Linux se espera un rechazo, `ConnectException` (**NO EJECUTADO**).

  Manual: `Get-NetTCPConnection` mostró `127.0.0.1:2525 Listen` (`06_PRUEBAS.md` §3).
- **J.** «¿Cómo demuestras que no escucha hacia la red?» Con `sudo ss -ltnp | grep 2525` en Ubuntu, que debe mostrar `127.0.0.1:2525` y no `0.0.0.0` (pendiente), y con la prueba `I-CON-02`.

## 1.3 `private void aceptarConexiones()` (líneas 70–95)

- **A.** Privado. Es el cuerpo del hilo aceptador.
- **B.** Aceptar conexiones y aplicar el límite **antes** de crear un hilo.
- **D.** Mientras `escucha` no esté cerrado:
  1. `accept()`. Una `IOException` con el socket cerrado es la parada normal y sale del bucle. Con el socket abierto se registra y se continúa.
  2. `cupos.tryAcquire()` no bloquea. Si no hay cupo, `rechazar(socket)` y la siguiente conexión.
  3. Asigna `id = "c" + n` y añade el socket a `activos`.
  4. `hilos.execute(() -> atender(socket, id))`. Si el ejecutor ya está parado (`RejectedExecutionException`, carrera con `close()`), deshace lo anterior: quita el socket, libera el cupo y lo cierra.
- **E.** Usa `rechazar`, `atender` y `cerrarSilencioso`.
- **F.** No propaga excepciones.
- **H.** Con `tryAcquire` antes de crear el hilo, un cliente que abre mil conexiones no crea mil hilos: recibe un 421 en cada una por encima del límite. Es el control de `08` §9, «Hilos ilimitados».
- **I.** `I-LIM-05`: con un límite de 2, la tercera conexión recibe `421 4.7.0` y se cierra; al liberar una, entra otra.
- **J.** «¿Y el límite por IP de `08` §4?» No está implementado: en F1 todas las conexiones vienen de 127.0.0.1, así que un límite por IP sería igual al global. Queda para cuando se escuche fuera de *loopback* (L-03 en `../10_IMPLEMENTACION_F1.md`).

## 1.4 `private void atender(Socket socket, String id)` (líneas 97–108)

- **A.** Privado. Se ejecuta en el hilo virtual de cada conexión.
- **B.** Ejecutar una sesión y **siempre** liberar sus recursos.
- **D.**
  1. Registra en el log el id y la dirección remota (127.0.0.1:puerto).
  2. `try (socket)` cierra el socket al salir, pase lo que pase.
  3. `new SesionSmtp(...).atender()`.
  4. En `finally`: quita el socket de `activos`, libera el cupo y registra en el log «conexion cerrada».
- **E.** Usa `SesionSmtp`.
- **F.** Captura la `IOException` del cierre y la registra en el nivel FINE. `SesionSmtp.atender` no lanza excepciones comprobadas.
- **H.** El `finally` garantiza que una sesión que termina por una excepción no consuma un cupo para siempre.
- **I.** `I-DES-01` (desconexión a mitad de DATA y nueva conexión aceptada) y `I-LIM-05` (cupo recuperado).
- **J.** Sin observaciones.

## 1.5 `private static void rechazar(Socket socket)` (líneas 110–117)

- **A–C.** Privado y estático; recibe el socket sobrante.
- **D.** Registra una advertencia en el log, escribe `DEMASIADAS_CONEXIONES` y cierra el socket (`try (socket)`).
- **F.** Si la escritura falla, lo registra en el nivel FINE.
- **H.** El 421 es la respuesta que RFC 5321 §3.8 prevé para un servicio no disponible: el cliente reintentará más tarde.
- **I.** `I-LIM-05`.
- **E, G y J.** Sin observaciones.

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
| `public InetAddress direccion()` (66–68) | `escucha.getInetAddress()` |
| `private static void cerrarSilencioso(AutoCloseable)` (137–143) | `close()`; registra el error en el nivel FINE y nunca lo propaga |
| `private static InetAddress loopback()` (145–151) | `InetAddress.getByAddress("localhost", {127,0,0,1})`, sin resolución DNS. La `UnknownHostException`, imposible con 4 octetos, se convierte en `IllegalStateException` |

- **A–C.** Consultas y utilidades sin estado propio.
- **H.** `loopback()` no usa `InetAddress.getLoopbackAddress()`, que podría devolver `::1` con `java.net.preferIPv6Addresses=true`. La dirección queda explícita y no depende de la configuración de la JVM.
- **I.** `puerto()` y `direccion()`, en todas las `I-*` y en `I-CON-02`.
- **D–G y J.** Lo de la tabla.
