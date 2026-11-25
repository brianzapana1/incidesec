# 18 — Implementación F3: controles de abuso

> **ESTADO (2026-11-25, commit local `2081c45`, padre `730c414`): IMPLEMENTADO y PROBADO EN WINDOWS. PENDIENTE DE VALIDACIÓN UBUNTU.**
>
> - **Versión:** `smtp/pom.xml` pasa de `0.2.0-F2` a `0.3.0-F3`.
> - **Prueba en Windows (2026-11-25, JDK 21.0.9, `mvn -B -ntp verify` sobre `2081c45`):** 110 correctas, 0 fallos, 1 OMITIDA (`F2-RUT-01`: Windows no permite enlaces simbólicos sin privilegio). Resultado aportado por Claude principal; este documento no reejecutó nada.
> - **F4 (`c7b27fc`) no cambia** `ServidorSmtp.java` ni `SesionSmtp.java`: las líneas citadas aquí valen para `2081c45` y para `c7b27fc`. `Configuracion.java` sí cambia en F4 (componente `politicas`); sus líneas se citan en `ARCHIVOS/01_ARRANQUE.md`.
> - **NO EJECUTADO:** nada de F3 en Ubuntu. La validación acumulada F2-F4 está en `16_VALIDACION_UBUNTU_F2_F4.md`.
> - Fuentes leídas con `git show 2081c45:<ruta>` y `git diff 730c414 2081c45 -- smtp/`. Explicación por método: `ARCHIVOS/02_RED.md` (§1.3 a §1.5c), `ARCHIVOS/04_SESION.md` (§2.3, §2.6 y §2.8) y `ARCHIVOS/01_ARRANQUE.md` (§1.0b y §1.1c).

---

## 1. Qué hace F3, en una frase

F3 impide que **un solo cliente** (o un error de programación) acapare el servidor: limita las conexiones simultáneas por dirección IP, los comandos por sesión y los mensajes por sesión, y convierte cualquier excepción inesperada de una sesión en un `421` limpio en vez de una conexión colgada.

F1 y F2 ya tenían muchos controles (cupo global, tiempos de espera, tope de errores, cuotas de la cola). F3 **revisa todas las amenazas de abuso**, reutiliza lo que ya existía y añade solo lo que faltaba: 4 controles nuevos en 3 archivos (`+107 −10` líneas de `main`).

---

## 2. Conceptos técnicos nuevos

Cada concepto sigue el mismo orden: definición sencilla, explicación técnica, ejemplo, aplicación en IncideSec, justificación, alternativas y qué pasaría si faltara.

**2.1 Agotamiento de recursos (*resource exhaustion*)**
- **Definición sencilla:** un atacante no rompe el servidor; lo **llena** hasta que no queda sitio para los demás.
- **Explicación técnica:** todo servidor tiene recursos finitos: descriptores de archivo, hilos, memoria, disco y cupos de conexión. Un ataque de denegación de servicio (DoS) consume uno de ellos más rápido de lo que se libera.
- **Ejemplo:** 8 conexiones abiertas que nunca envían nada ocupan los 8 cupos; la novena recibe `421` aunque sea legítima.
- **Aplicación en IncideSec:** cada recurso tiene un tope: cupos (`Semaphore cupos`), conexiones por IP (`porIp`), tiempo (`timeoutLecturaMs`, `duracionMaxSesionMs`), comandos (`maxComandosSesion`), mensajes (`maxMensajesSesion`), memoria (`PRESUPUESTO_MENSAJES`) y disco (cuotas de `ColaDurable`).
- **Justificación:** un receptor SMTP está, por diseño, abierto a clientes desconocidos.
- **Alternativas:** delegar la protección a un cortafuegos (`iptables`, `nftables`) o a un proxy delante. Son complementarias, no sustitutas: no ven los comandos SMTP.
- **Si faltara:** un único cliente podría dejar sin servicio a todos los demás.

**2.2 Límite por dirección IP**
- **Definición sencilla:** cada dirección IP puede tener a la vez, como mucho, N conexiones abiertas.
- **Explicación técnica:** el servidor guarda un contador por dirección. Al aceptar, lo incrementa si no llega al tope; al cerrar, lo decrementa. Es un límite de **concurrencia** (cuántas a la vez), no de **tasa** (cuántas por minuto).
- **Ejemplo:** con tope 2, dos sesiones de `127.0.0.1` funcionan y la tercera recibe `421 4.7.0 Too many connections from your address, try again later` (prueba `F3-IP-01`).
- **Aplicación en IncideSec:** `ServidorSmtp.entrarIp` y `salirIp` sobre `ConcurrentHashMap<InetAddress, Integer> porIp`, con tope `Configuracion.maxConexionesPorIp()` (4 por defecto).
- **Justificación:** el cupo global (F1) protege al servidor, pero deja que **una** IP se lleve los 8 cupos. El límite por IP reparte.
- **Alternativas:** límite por red (/24 en IPv4, /64 en IPv6), más justo frente a un atacante con muchas direcciones contiguas; o límite de tasa con *token bucket*. No se implementaron (§6).
- **Si faltara:** un cliente con 8 conexiones bloquearía a todos.

**2.3 `ConcurrentHashMap.compute` (actualización atómica de una entrada)**
- **Definición sencilla:** leer, decidir y escribir el contador de una IP **como un solo paso** que ningún otro hilo puede interrumpir.
- **Explicación técnica:** `compute(clave, función)` ejecuta la función con el valor actual y guarda el resultado, con la entrada bloqueada. Si la función devuelve `null`, la entrada se elimina. Dos hilos que llaman a `compute` sobre la misma clave se serializan; sobre claves distintas pueden ir en paralelo.
- **Ejemplo:** dos conexiones de `127.0.0.1` llegan a la vez con el contador en 3 y tope 4. Sin atomicidad, las dos leerían 3 y las dos escribirían 4: entrarían 5. Con `compute`, la segunda ve 4 y se rechaza.
- **Aplicación en IncideSec:** `entrarIp` usa `compute`; `salirIp` usa `computeIfPresent`, que devuelve `null` al llegar a 0 para borrar la entrada.
- **Justificación:** el hilo aceptador es uno solo, pero `salirIp` se llama desde los hilos virtuales de las sesiones: hay concurrencia real entre entrar y salir.
- **Alternativas:** `synchronized` sobre todo el mapa (más simple, serializa todas las IP); `AtomicInteger` por IP (no resuelve borrar la entrada a 0 sin carreras).
- **Si faltara:** el contador podría quedar desfasado y bloquear para siempre a una IP, o dejar pasar más conexiones de las permitidas.

**2.4 Código SMTP temporal (4xx) frente a permanente (5xx)**
- **Definición sencilla:** `4xx` significa «ahora no, inténtalo más tarde»; `5xx` significa «no, y no lo repitas igual».
- **Explicación técnica:** RFC 5321 §4.2.1. Un cliente que recibe `4yz` conserva el mensaje y reintenta; con `5yz` lo devuelve al remitente. `421` además anuncia que el servidor cierra el canal (§3.8).
- **Ejemplo:** `421 4.7.0 Too many commands, closing connection` frente a `550 5.7.1 Relaying denied`.
- **Aplicación en IncideSec:** todos los límites de abuso de F3 responden `421`: son condiciones **del momento** (demasiadas conexiones, demasiados comandos en esta sesión), no un juicio sobre el mensaje. El *relay* y el *smuggling* siguen siendo `5xx` porque reintentar no cambia el resultado.
- **Justificación:** un tope de abuso puede alcanzarlo un cliente legítimo con mala suerte; un `5xx` le haría devolver correo válido.
- **Alternativas:** `554` (rechazo permanente de la conexión), que castigaría a clientes legítimos.
- **Si faltara:** un cliente legítimo perdería correo por un límite pensado para atacantes.

**2.5 Error interno controlado (`421 4.3.0`)**
- **Definición sencilla:** si el programa falla de forma inesperada, se avisa al cliente con un código temporal y se cierra, sin enseñar detalles.
- **Explicación técnica:** una `RuntimeException` (por ejemplo, `IllegalStateException` o `NullPointerException`) no está declarada y atraviesa los `catch (IOException)`. `SesionSmtp.atender` la captura al final, registra **solo el nombre de la clase** y responde `421 4.3.0 Internal error, closing connection`.
- **Ejemplo:** `F3-EXC-01` inyecta un `OutputStream` que lanza `IllegalStateException("error de programacion simulado")` al escribir; el cliente recibe `421 4.3.0` y otra conexión posterior recibe `220`.
- **Aplicación en IncideSec:** `SesionSmtp.atender`, `catch (RuntimeException e)`.
- **Justificación:** el mensaje de una excepción puede contener datos del cliente (una dirección o un trozo de contenido). Registrar solo la clase evita filtrarlos (`F3-LOG-01`).
- **Alternativas:** dejar que la excepción llegue al hilo y que el *handler* por defecto imprima la traza completa en `stderr`.
- **Si faltara:** el cliente vería un corte sin respuesta y el registro podría contener datos privados.

---

## 3. Amenazas y controles

Cada fila: la amenaza, el control (nuevo de F3 o existente de F1/F2) con su clase y método reales, el límite, por qué, el código SMTP y lo que se observa. Los valores por defecto son los de `Configuracion.desdeArgumentos()`.

| # | Amenaza | Control (clase y método) | Límite (por defecto) | Justificación | Código SMTP | Comportamiento observable | Prueba |
|---|---|---|---|---|---|---|---|
| A1 | Agotamiento global de conexiones | **Existente F1:** `Semaphore cupos` en `ServidorSmtp.aceptarConexiones` (`tryAcquire`) y `rechazar(socket, DEMASIADAS_CONEXIONES, …)` | `maxConexiones` = 8 (rango 1–64) | Hilos, sockets y memoria finitos | `421 4.7.0 Too many connections, try again later` (temporal) | La conexión sobrante recibe la línea y se cierra; registro `conexion rechazada: limite de conexiones alcanzado` | `I-LIM-05` |
| A2 | Agotamiento por **una sola IP** | **Nuevo F3:** `ServidorSmtp.entrarIp(InetAddress)` con `porIp.compute`; `salirIp` en `atender` (`finally`) y en la rama `RejectedExecutionException` | `maxConexionesPorIp` = `min(4, maxConexiones)` (rango 1–`maxConexiones`) | Que una IP no se lleve todos los cupos | `421 4.7.0 Too many connections from your address, try again later` (temporal) | La tercera conexión (tope 2) recibe la línea; el cupo global se devuelve (`cupos.release()`) antes de rechazar | `F3-IP-01` |
| A3 | Crecimiento sin límite del mapa por IP | **Nuevo F3:** `salirIp` borra la entrada al llegar a 0 (`n <= 1 ? null : n - 1`) | Entradas ≤ conexiones activas ≤ `maxConexiones` | Un mapa que solo crece es una fuga de memoria | Ninguno | `direccionesActivas()` vuelve a 0 tras 50 conexiones seguidas | `F3-IP-02` |
| A4 | Clientes lentos (*slowloris*) | **Existente F1:** `timeoutLecturaMs` vía `LectorLineas.Espera` en `SesionSmtp.atender` | 30 000 ms por lectura (rango 100–600 000) | Una conexión que no habla ocupa un cupo | `421 4.4.2 Timeout, closing connection` (temporal) | Los dos clientes que ocupan los 2 cupos reciben el `421` y los cupos se liberan | `I-TMP-01`, `F3-LEN-01` |
| A5 | Sesiones inactivas o eternas (goteo de bytes) | **Existente F1:** `duracionMaxSesionMs`; cada lectura espera el mínimo entre el tiempo de lectura y lo que queda de sesión (H-F1-05) | 300 000 ms por sesión (rango 100–3 600 000) | Un cliente que envía un octeto cada 29 s esquivaría el tiempo de lectura | `421 4.4.2 Timeout, closing connection` | Corte al agotar la duración aunque el cliente siga enviando | `I-TMP-02`, `I-TMP-03` |
| A6 | Abuso de comandos (NOOP o RSET en bucle) | **Nuevo F3:** contador `comandos` en `SesionSmtp.atender`, comprobado **antes** de `procesar` | `maxComandosSesion` = 1000 (rango 10–100 000) | Los comandos válidos no suman errores: sin tope, un bucle de NOOP retendría la sesión hasta su duración máxima | `421 4.7.0 Too many commands, closing connection` (temporal) | Con tope 10, los 10 NOOP reciben `250` y el 11.º `421`; la sesión se cierra | `F3-CMD-01` |
| A7 | Comandos erróneos repetidos | **Existente F1:** `errores >= maxErrores` en `atender` | `maxErrores` = 10 (rango 1–100) | Un escáner prueba verbos y sintaxis | `421 4.7.0 Too many errors, closing connection` | Cierre tras el décimo error | `I-SEQ-03` |
| A8 | Mensajes excesivos en una sesión | **Nuevo F3:** contador `transacciones` (se incrementa en `data` al entrar en `DATOS`, antes del `354`) y comprobación en `mail` | `maxMensajesSesion` = 20 (rango 1–1000) | Una sola conexión no debe llenar la cola con cientos de mensajes | `421 4.7.0 Too many messages in this session, closing connection` (temporal) | Con tope 2, el tercer `MAIL FROM` recibe `421` y la sesión se cierra | `F3-MSG-01` |
| A9 | Mensaje demasiado grande | **Existente F1/F2:** `SIZE` en `mail` y `LectorDatos.leer` con `maxOctetosMensaje` | 1 MiB (rango 1 octeto–10 MiB) | Memoria y disco | `552 5.3.4` (permanente: el mismo mensaje volverá a ser grande) | Rechazo en `MAIL` si se declara, o tras DATA si no | `I-LIM-01`, `I-LIM-02` |
| A10 | Memoria total | **Existente F1:** `maxConexiones × maxOctetosMensaje ≤ PRESUPUESTO_MENSAJES` en el constructor compacto de `Configuracion` | 32 MiB | Tope conservador de la carga simultánea | Ninguno: la configuración inválida no arranca (salida 2) | `Configuracion invalida: max-conexiones x max-octetos-mensaje supera 32 MiB` | Unitarias de `Configuracion` (`PruebasUnitarias`) |
| A11 | Disco lleno | **Existente F2:** cuotas en `ColaDurable.abrir(Sobre, String, String)`: mensajes, octetos con reserva y espacio libre mínimo | 1000 mensajes, 256 MiB, 64 MiB libres | Un `250` sin espacio sería una mentira | `452 4.3.1 Insufficient system storage` **antes del 354** (temporal) | Con cuota de 5 y 12 intentos concurrentes: exactamente 5 aceptados, 7 con `452` y `tmp/` vacío | `F2-LIM-01` a `03`, `F3-DSK-01` |
| A12 | Acceso a los archivos de la cola por otros usuarios | **Existente F2:** permisos `rwx------`/`rw-------` (`SistemaArchivos.Real.permisos`, `ColaDurable.restringir`) y rechazo de enlaces simbólicos | 0700 y 0600 (solo POSIX) | El contenido es privado | Ninguno | En Windows no se aplican; en Ubuntu lo comprueba `16_VALIDACION_UBUNTU_F2_F4.md` (UB-F2-04) | `F2-RUT-01` (OMITIDA en Windows) |
| A13 | Manipulación de los estados en disco | **Existente F2:** `Metadatos.leer` valida cada campo; **F4** añade la validación de `analisis.*` y `decision.*` | 64 KiB por archivo; 64 atributos | Un estado manipulado no debe pasar por válido | Ninguno | La recuperación lo aparta a `corruptos/` y lo cuenta en `corruptos=`; nunca lo borra | `F2-MET-02`, `F4-INT-06` |
| A14 | *SMTP smuggling* | **Existente F1/F2:** `LectorDatos` exige `CR LF . CR LF` estricto; un LF o CR sueltos son defecto | — | Un fin de datos ambiguo permite inyectar un segundo mensaje | `550 5.6.0 Bare CR or LF not allowed in message` (permanente) | Con la cola activa: una sola respuesta, nada aceptado ni a medias, y `NOOP` sigue respondiendo `250` | `I-DAT-03`, `F3-SMU-01` |
| A15 | *Open relay* (retransmisión abierta) | **Existente F1:** `PoliticaDestinatarios.evaluar` y `RutaSmtp.analizar` | Solo los buzones de laboratorio configurados | Un relay abierto convierte el servidor en emisor de spam | `550 5.7.1 Relaying denied`; `%-hack` → `550 5.1.1`; ruta de origen y punto final → `5xx` | Con la cola activa no entra nada: `DATA` → `554 5.5.1 No valid recipients` y `aceptados() == 0` | `I-REL-01`, `F3-REL-01` |
| A16 | Registros con datos sensibles | **Existente F1/F2:** los registros solo llevan identificadores, recuentos, defectos y huellas; **F3** registra solo el nombre de la clase de la excepción | — | Los registros se copian, se archivan y se leen con menos protección que la cola | Ninguno | Ninguna línea de F1-F4 contiene direcciones, contenido ni el marcador `CUERPO-PRIVADO-7f3a` | `I-LOG-01`, `F3-LOG-01` |
| A17 | Concurrencia (carreras) | **Existente F2:** reserva dentro de `synchronized (this)` en `ColaDurable.abrir(Sobre, …)`; **F3:** `compute` atómico por IP | — | Sin atomicidad, dos sesiones podrían superar la cuota o el tope por IP | El de cada límite | `F3-DSK-01` comprueba que la cuota se respeta con 4 hilos | `F2-CON-01`, `F3-DSK-01`, `I-MUL-01` |
| A18 | Excepciones inesperadas | **Nuevo F3:** `catch (RuntimeException e)` en `SesionSmtp.atender` | — | Un error de programación no debe dejar la conexión a medias ni trazas con datos | `421 4.3.0 Internal error, closing connection` (temporal) | El cliente recibe el `421`; el servidor sigue aceptando | `F3-EXC-01` |

**Orden en que se aplican los límites de conexión** (`ServidorSmtp.aceptarConexiones`, líneas 77–109):
1. `accept()`.
2. Cupo global: si `cupos.tryAcquire()` falla, `421` genérico.
3. Cupo por IP: si `entrarIp(ip)` falla, primero `cupos.release()` y después `421` por dirección.
4. Se registra el socket y se lanza la sesión en un hilo virtual.

El global va primero porque es el más barato y protege al propio mapa: si el servidor está lleno, ni siquiera se toca `porIp`.

---

## 4. Diagramas

### 4.1 Estados de una conexión con los cupos global y por IP

```mermaid
stateDiagram-v2
  [*] --> Aceptada: accept
  Aceptada --> RechazoGlobal: cupos.tryAcquire falla
  Aceptada --> CupoGlobal: cupos.tryAcquire correcto
  CupoGlobal --> RechazoIp: entrarIp devuelve false
  CupoGlobal --> EnSesion: entrarIp devuelve true
  RechazoIp --> Cerrada: cupos.release y 421 por direccion
  RechazoGlobal --> Cerrada: 421 global
  EnSesion --> Cerrada: QUIT, 421 de limite, tiempo agotado o error interno
  Cerrada --> [*]: salirIp y cupos.release solo si entro en sesion
```

### 4.2 Secuencia del rechazo por IP

```mermaid
sequenceDiagram
  participant C as Cliente 127.0.0.1 tercera conexion
  participant A as Hilo smtp-aceptador
  participant S as Semaphore cupos
  participant M as porIp ConcurrentHashMap
  C->>A: conexion TCP
  A->>S: tryAcquire
  S-->>A: true
  A->>M: compute 127.0.0.1
  M-->>A: contador 2 igual al tope 2, sin cambios
  A->>S: release
  A->>C: 421 4.7.0 Too many connections from your address
  A->>C: cierre del socket
  Note over A: registro conexion rechazada limite de conexiones por direccion alcanzado
```

### 4.3 Árbol de decisión de los límites

```mermaid
flowchart TD
  N[Nueva conexion] --> G{Cupo global libre}
  G -->|No| R1[421 4.7.0 Too many connections]
  G -->|Si| I{Conexiones de la IP menores que el tope}
  I -->|No| R2[421 4.7.0 Too many connections from your address]
  I -->|Si| B[220 banner]
  B --> L{Leer linea antes del tiempo}
  L -->|Tiempo agotado| R3[421 4.4.2 Timeout]
  L -->|Linea| K{comandos mayor que maxComandosSesion}
  K -->|Si| R4[421 4.7.0 Too many commands]
  K -->|No| P[procesar]
  P --> E{errores igual o mayor que maxErrores}
  E -->|Si| R5[421 4.7.0 Too many errors]
  E -->|No| M{Es MAIL y transacciones igual o mayor que maxMensajesSesion}
  M -->|Si| R6[421 4.7.0 Too many messages in this session]
  M -->|No| D{Es DATA}
  D -->|Si| Q{Cuota de la cola}
  Q -->|Sin espacio| R7[452 4.3.1 antes del 354]
  Q -->|Hay espacio| X[354, transacciones mas 1 y lectura del contenido]
  D -->|No| L
  X --> L
  P -->|RuntimeException| R8[421 4.3.0 Internal error]
```

### 4.4 Concurrencia de `porIp`

```mermaid
sequenceDiagram
  participant A as Hilo aceptador entrarIp
  participant M as porIp entrada 127.0.0.1
  participant V as Hilo virtual de la sesion c7 salirIp
  Note over M: valor 4, tope 4
  A->>M: compute, entrada bloqueada
  V->>M: computeIfPresent, espera el bloqueo
  M-->>A: actual 4 no es menor que 4, devuelve el mismo valor
  Note over A: admitida false, release y 421
  M-->>V: 4 pasa a 3
  Note over M: valor 3, la siguiente conexion podra entrar
```

Lectura del diagrama: los dos hilos tocan la misma clave; `ConcurrentHashMap` ejecuta sus funciones una detrás de otra. El orden entre ellos no está fijado: si `salirIp` llegara primero, la conexión nueva entraría. Cualquiera de los dos órdenes es correcto; lo que no puede pasar es que el contador termine en un valor que no corresponda a las conexiones reales.

---

## 5. Pruebas de F3 (`PruebasAbuso.java`)

12 pruebas nuevas, registradas por `PruebasSmtp.main` después de las de F2: `PruebasAbuso.registrar()` (11) y, **siempre la última**, `PruebasAbuso.registrarRevisionDelRegistro()` (`F3-LOG-01`), para revisar todo el registro de la ejecución. Desde F4, `PruebasPoliticas.registrar()` se registra entre las dos, así que `F3-LOG-01` revisa también los registros de F4.

| Prueba (nombre real) | Amenaza | Precondición | Acción | Esperado | Real (Windows, 2026-11-25) | Limitación |
|---|---|---|---|---|---|---|
| `F3-IP-01 agotamiento por una sola direccion: la tercera conexion de la misma IP recibe 421` | A2 | `config(4, 3, 2048, 3000, 60_000, 10).conLimitesAbuso(2, 1000, 20)`, sin cola | Abrir 2 conexiones, luego una tercera; cerrar las dos y abrir una cuarta | La tercera: `421 4.7.0 Too many connections from your address, try again later` y cierre; `conexionesDe(loopback) == 2`; la cuarta, `220` | OK | Todas las conexiones vienen de `127.0.0.1`: no prueba dos IP distintas |
| `F3-IP-02 el mapa por direccion no crece: 50 conexiones seguidas dejan 0 entradas` | A3 | `base()`, sin cola | 50 conexiones seguidas con `QUIT` | `direccionesActivas() == 0` | OK | Conexiones secuenciales: no mide el pico con muchas IP |
| `F3-CMD-01 abuso de comandos: el comando 11 con tope 10 recibe 421 y se cierra` | A6 | `base().conLimitesAbuso(4, 10, 20)` | 10 `NOOP` y un 11.º | 10 × `250 2.0.0 OK`; el 11.º, `421 4.7.0 Too many commands, closing connection`; cierre | OK | Con el tope real (1000) no se prueba |
| `F3-MSG-01 demasiados mensajes en una sesion: el tercer MAIL con tope 2 recibe 421` | A8 | `base().conLimitesAbuso(4, 1000, 2)`, `PruebasIntegracion.Captura` (aceptación de prueba) | 2 mensajes completos y un tercer `MAIL FROM` | `250` y `250`; el tercero, `421 4.7.0 Too many messages in this session, closing connection`; cierre | OK | Aceptación de prueba, no la cola real |
| `F3-EXC-01 excepcion inesperada en la aceptacion: 421 sin detalles y el servidor sigue atendiendo` | A18 | Aceptación cuyo `OutputStream.write` lanza `IllegalStateException` | `DATA` y contenido | `421 4.3.0 Internal error, closing connection`; una conexión nueva recibe `220` | OK | Solo una clase de excepción y en un punto (la escritura) |
| `F3-LEN-01 clientes lentos ocupan todos los cupos: el tiempo de espera los libera` | A4 | `config(2, 3, 2048, 300, 60_000, 10)` (2 cupos, 300 ms) | 2 clientes que no envían nada | Ambos `421 4.4.2 Timeout, closing connection`; luego una conexión nueva recibe `220` | OK | Tiempos reducidos a 300 ms |
| `F3-DSK-01 presion concurrente sobre la cuota: exactamente 5 aceptados, el resto 452 y tmp/ vacio` | A11, A17 | Cola real en temporal con `Limites(5, 1 MiB, 0, 2048)` | 4 hilos × 3 mensajes = 12 intentos | 5 aceptados, 7 con `452 4.3.1`, `cola.aceptados() == 5`, `tmp/` vacío | OK | En Windows; el `fsync` de directorio no actúa (F2 §5.3) |
| `F3-REL-01 relay abierto con la cola activa: externos, %-hack y rutas raras no entran en la cola` | A15 | Cola real | `RCPT` a externo, `%-hack`, ruta de origen y dominio con punto final; luego `DATA` | `550 5.7.1`, `550 5.1.1`, `5xx`, `5xx`; `DATA` → `554 5.5.1 No valid recipients`; `aceptados() == 0` | OK | Lista de variantes finita |
| `F3-SMU-01 smuggling con la cola activa: 550 5.6.0 y nada aceptado ni a medias` | A14 | Cola real | Contenido con `\n.\n` y un `MAIL FROM` escondido | Una respuesta `550 5.6.0 Bare CR or LF not allowed in message`; `NOOP` → `250`; `aceptados() == 0`; `sinRastro(dir)` | OK | Una variante de *smuggling* (LF suelto) |
| `F3-CFG-01 limites de abuso: predeterminados, argumentos y valores fuera de rango` | Configuración | Ninguna | `desdeArgumentos()` con y sin las 3 claves nuevas, y 5 combinaciones fuera de rango | 4/1000/20 por defecto; 1/50/3 con argumentos; por IP = 2 con `--max-conexiones=2`; `IllegalArgumentException` en las 5 malas | OK | — |
| `F3-REG-01 regresion F2 con limites F3: un mensaje normal se acepta y se guarda integro` | Regresión | Cola real, `conLimitesAbuso(1, 20, 1)` (los topes más bajos que aún permiten un mensaje) | Un mensaje completo | `250 … queued as <id>`; `aceptados() == 1` | OK | — |
| `F3-LOG-01 registros sensibles: ninguna linea de F1-F3 contiene direcciones ni contenido` | A16 | Toda la ejecución anterior (registrada la última) | Revisar `PruebasSmtp.REGISTRO` | Hay líneas `cola: recuperacion`; ninguna contiene las 8 cadenas prohibidas (direcciones, `victima`, `parte1`, `CUERPO-PRIVADO-7f3a`…) | OK | Lista cerrada de cadenas: no detecta un dato privado nuevo que no esté en la lista |

Recuento: 99 pruebas de F2 + 12 de `PruebasAbuso` = **111 registradas** en `2081c45`; 110 ejecutadas y correctas, 1 OMITIDA (`F2-RUT-01`).

---

## 6. Qué NO se implementó (y por qué)

- **Límite de tasa de conexiones por tiempo** (por ejemplo, 30 conexiones por minuto por IP). F3 limita la **concurrencia**, no la frecuencia: un cliente puede abrir y cerrar conexiones tan rápido como quiera mientras no supere 4 a la vez (`F3-IP-02` hace 50 seguidas sin rechazo). Mitigación actual: el cupo global y los tiempos de espera. Una tasa exigiría guardar marcas de tiempo por IP con caducidad; queda para cuando haya recepción desde la red.
- **Límite por prefijo de red** (/24, /64). En el laboratorio solo hay `127.0.0.1`.
- **El límite por IP en *loopback* equivale a un límite sobre `127.0.0.1`.** El servidor solo escucha en `127.0.0.1`, así que **todo** cliente (también los túneles SSH, que llegan como conexiones locales) comparte la misma dirección. Con los valores por defecto, la capacidad efectiva es **4 sesiones simultáneas**, no 8. Hoy es intencionado (laboratorio); con recepción real (F8) el límite empezará a distinguir clientes.
- **Listas de bloqueo (DNSBL), *greylisting* y retardo del banner (*tarpitting*):** dependen de la red y de DNS; fuera del alcance de F3.
- **Aviso `421` a las sesiones abiertas al parar:** sigue como en F1 (`12_APAGADO_Y_REGISTRO_F1.md` §8, pregunta 3).

---

## 7. Hallazgos al leer el código (registrados, sin corregir)

| ID | Hallazgo | Evidencia | Impacto |
|---|---|---|---|
| H-F3-01 | `SesionSmtp.atender` captura `RuntimeException`, pero no `Error` (por ejemplo, `OutOfMemoryError`). Un `Error` saldría del hilo virtual sin `421`; `ServidorSmtp.atender` cerraría el socket en su `finally` y devolvería los cupos | `SesionSmtp.java:97` (`catch (RuntimeException e)`) | Bajo: el cliente ve un corte, no recibe `250`; reintenta |
| H-F3-02 | `ServidorSmtp.atender` llama a `salirIp(socket.getInetAddress())` **después** de cerrar el socket. Funciona porque `Socket.getInetAddress()` sigue devolviendo la dirección conectada tras `close()` (contrato del JDK), pero es asimétrico con `aceptarConexiones`, que usa la variable `ip` | `ServidorSmtp.java:113` a `119` | Ninguno hoy; conviene recordarlo si se cambia el tipo de socket |
| H-F3-03 | `transacciones` cuenta las transacciones que llegaron al `354`, **también** las rechazadas después (`550 5.6.0`, `552`, y desde F4 `550 5.7.1` y `451 4.7.1` de la política). Es coherente con su comentario («llegaron a enviar contenido»), pero un cliente con 20 rechazos también agota el tope | `SesionSmtp.java:253` | Bajo: el tope es de abuso |
| H-F3-04 | Con los valores por defecto, el tope por IP (4) es la mitad del global (8) y, en *loopback*, todo cliente es `127.0.0.1` (§6) | `Configuracion.java` (`MAX_CONEXIONES_POR_IP = 4`) | Capacidad efectiva de 4 sesiones en el laboratorio |

---

## 8. Para la defensa

### 8.1 Explicación oral de un minuto

> «En F3 hice un inventario de las formas de abusar del servidor y comprobé qué control cubría cada una. Muchas ya estaban: el cupo global de 8 conexiones, los tiempos de espera, el tope de errores, el tamaño máximo y las cuotas de la cola. Añadí cuatro cosas. Un contador de conexiones por dirección IP, con `ConcurrentHashMap.compute` para que leer y sumar sea atómico, y que borra la entrada al llegar a cero para que el mapa no crezca. Un tope de 1000 comandos por sesión, porque un NOOP en bucle no es un error y retenía la conexión. Un tope de 20 mensajes por sesión. Y una captura de cualquier excepción inesperada que responde `421 4.3.0` y registra solo el nombre de la clase. Todos los límites responden `421`, temporal, porque son condiciones del momento y un cliente legítimo no debe perder correo. Lo probé en Windows con 12 pruebas, incluida una de presión concurrente sobre la cuota; en Ubuntu está pendiente. No limité la tasa de conexiones por minuto, y en el laboratorio todo viene de 127.0.0.1.»

### 8.2 Preguntas difíciles

1. **¿Por qué el límite por IP no basta contra un atacante con muchas direcciones?** Porque es por dirección exacta: 100 direcciones distintas tendrían 4 conexiones cada una. Lo frena el cupo global (8), que es el que protege al servidor; el límite por IP solo reparte entre clientes. Contra muchas direcciones haría falta un límite por prefijo de red y, en la red real, un cortafuegos.
2. **¿Por qué `421` y no `554` cuando se supera el tope de comandos?** Porque `554` es permanente y el cliente devolvería el correo. El tope puede alcanzarlo una sesión legítima muy larga; con `421` el cliente vuelve a conectar y sigue.
3. **¿Qué pasa si dos conexiones de la misma IP llegan a la vez justo en el límite?** Solo hay un hilo aceptador, así que `entrarIp` nunca corre dos veces a la vez. La concurrencia real es entre `entrarIp` y `salirIp` (hilos de sesión). `compute` y `computeIfPresent` sobre la misma clave se ejecutan uno tras otro, así que el contador siempre coincide con las conexiones reales.
4. **¿Por qué el tope de comandos se comprueba antes de `procesar` y no después?** Para que el comando 1001 no se ejecute: si fuera un `DATA` o un `MAIL`, ya habría consumido recursos. Con la comprobación antes, la respuesta al comando sobrante es el `421`.
5. **Si capturas `RuntimeException`, ¿no ocultas errores de programación?** No los oculto: quedan en el registro con su clase y el estado de la sesión. Lo que evito es la traza completa con el mensaje, que podría llevar datos del cliente, y una conexión cerrada sin respuesta.

### 8.3 Errores conceptuales que evitar

- Decir que F3 «protege contra DoS». Reduce el daño de **un** cliente abusivo; un DoS distribuido sigue llenando el cupo global.
- Confundir concurrencia (4 a la vez) con tasa (4 por minuto). F3 solo limita la concurrencia.
- Decir que el límite por IP distingue clientes en el laboratorio. En *loopback*, todos son `127.0.0.1`.
- Decir que un `421` pierde el mensaje. Es temporal: el cliente lo conserva y reintenta.
- Decir que F3 está validado en Ubuntu. Solo está probado en Windows.
