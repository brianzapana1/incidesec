# 18 — Apagado ordenado y registro del receptor F1 (revisión del 2026-11-25)

> Documento pedagógico de cero a experto sobre **cómo se detiene** el receptor SMTP F1 y **por qué** puede faltar la línea `servidor detenido` en un registro capturado con `tee`.
>
> - **Base:** lectura del código de `smtp/` (idéntico en `24fb61d`, `e5121dd`, `198693f`, `b5fb6c7` y `e073374`), más `javap -c -p` sobre la clase `java.util.logging.LogManager$Cleaner` del JDK 21 instalado en Windows.
> - **Alcance:** no se modificó código. No se ejecutó el servidor. Las evidencias de Ubuntu (`~/incidesec-lab/evidencias/f1/`) las comunica el estudiante; Claude **no** accedió a ellas.
> - **Explicación A–J por método:** ya existe y no se repite aquí. `Principal.main` está en `ARCHIVOS/01_ARRANQUE.md`; `ServidorSmtp.iniciar`, `aceptarConexiones`, `atender`, `close` y `cerrarSilencioso` están en `ARCHIVOS/02_RED.md`; `SesionSmtp.atender` está en `ARCHIVOS/04_SESION.md`. El índice de cobertura sigue en 50/50 (`06_INDICE_METODOS_Y_COBERTURA.md`): este documento no añade métodos.

## 1. Archivos que intervienen

| Archivo (ruta exacta) | Papel en el apagado | Imports que importan aquí |
|---|---|---|
| `smtp/src/main/java/com/incidesec/smtp/arranque/Principal.java` | Registra el *shutdown hook* en la línea 37 y fija el formato del registro en las líneas 17–20 | `java.util.logging.Logger` |
| `smtp/src/main/java/com/incidesec/smtp/red/ServidorSmtp.java` | `close()` (líneas 121–135): cierra la escucha, cierra las sesiones, para el ejecutor y escribe `servidor detenido` | `java.net.ServerSocket`, `java.net.Socket`, `java.util.concurrent.ExecutorService`, `java.util.concurrent.TimeUnit`, `java.util.logging.Logger` |
| `smtp/src/main/java/com/incidesec/smtp/sesion/SesionSmtp.java` | `atender()` (líneas 59–88): cuando le cierran el socket, su lectura falla y la sesión termina | `java.net.SocketTimeoutException`, `java.io.IOException`, `java.util.logging.Logger` |

**Entradas:** una señal del sistema operativo (SIGINT o SIGTERM). **Salidas:** el puerto 2525 queda libre, los hilos terminan, las líneas del registro van a `System.err` y el proceso acaba.

**Llamadores:** el único llamador de `close()` en producción es el hilo `smtp-parada`, que crea la JVM al recibir la señal. En las pruebas lo llaman el `try`-con-recursos y `I-PAR-01`.

## 2. Términos técnicos, de cero

- **Proceso.** Un programa en ejecución. En Ubuntu, `java -jar incidesec-smtp-0.1.0-F1.jar` es un proceso con un número propio, el PID (4253 en UB-F1-02).
- **Señal.** Un aviso corto que el sistema operativo entrega a un proceso. En IncideSec importan cuatro:
  - **SIGINT**, «interrumpir». La envía la terminal al pulsar `Ctrl+C`.
  - **SIGTERM**, «terminar, por favor». La envía `kill <PID>` sin opciones o `systemctl stop`.
  - **SIGKILL**, «muere ya». La envía `kill -9`. No se puede atrapar.
  - **SIGPIPE**, «escribiste en una tubería sin lector».
- **Grupo de procesos en primer plano.** Todos los procesos de una orden con tuberías (`java … | tee …`) forman un grupo. `Ctrl+C` envía SIGINT **a todo el grupo**, no solo al primero.
- ***Shutdown hook* (gancho de apagado).** Un hilo que el programa entrega a la JVM con `Runtime.getRuntime().addShutdownHook(hilo)`. La JVM no lo arranca hasta que empieza a apagarse. En IncideSec es el hilo `smtp-parada`, que ejecuta `servidor::close`.
- **Socket de escucha.** El «enchufe» TCP que espera conexiones nuevas. En IncideSec es `ServerSocket escucha`, atado a 127.0.0.1:2525 con una cola de espera de 50.
- **Socket de sesión.** El enchufe de una conexión ya aceptada, uno por cliente. IncideSec los guarda en `Set<Socket> activos`.
- **Hilo virtual.** Un hilo ligero de Java 21 que gestiona la JVM, no el sistema operativo. Cada sesión SMTP corre en uno (`Executors.newVirtualThreadPerTaskExecutor()`).
- **Hilo *daemon*.** Un hilo que no mantiene vivo el proceso. `smtp-aceptador` **no** es *daemon*: por eso el proceso sigue vivo cuando `main` termina.
- **`java.util.logging` (JUL).** El sistema de registro que trae Java, sin dependencias. IncideSec lo usa con `Logger.getLogger(...)` y sin archivo de configuración propio.
- ***Handler* (manejador).** La pieza de JUL que lleva cada línea a un destino. Sin configuración, el registrador raíz tiene un solo `ConsoleHandler`, que escribe en **`System.err`** (la salida de error, el descriptor 2).
- **Tubería (*pipe*).** El canal `|` que conecta la salida de un proceso con la entrada de otro.
- **`tee`.** Una orden que copia lo que recibe a la pantalla y a un archivo a la vez.
- **Carrera (*race condition*).** Un resultado que depende de qué hilo llega primero.

## 3. Tecnologías y órdenes que intervienen

### 3.1 *Shutdown hook* de la JVM
- **Qué es:** un hilo registrado que la JVM arranca al apagarse de forma ordenada.
- **Qué hace en IncideSec:** llama a `ServidorSmtp.close()`.
- **Por qué existe:** el proceso necesita una última oportunidad para soltar los recursos y avisar en el registro.
- **Por qué lo elegimos:** viene con Java, no añade dependencias y basta para un proceso de laboratorio.
- **Cómo funciona por dentro:**
  1. La JVM recibe SIGINT o SIGTERM, o se llama a `System.exit`.
  2. Arranca **todos** los *hooks* registrados, en un orden no especificado y **en paralelo**.
  3. Espera a que terminen todos.
  4. Detiene el proceso. Los hilos que sigan vivos, *daemon* o no, se cortan.
- **Qué problema resuelve:** sin él, el puerto se libera igual al morir el proceso, pero las sesiones no reciben un cierre explícito y el registro no dice que la parada fue ordenada.
- **Alternativas:**
  - `sun.misc.Signal`: API interna, no recomendada.
  - Un servicio de systemd con `ExecStop`: ya es infraestructura, propuesta para fases futuras.
  - Una orden SMTP o HTTP de administración: más superficie de ataque.
- **Qué ocurriría si faltara:** el proceso moriría con SIGINT sin escribir `servidor detenido`, y el sistema operativo liberaría el puerto igualmente.

### 3.2 Señales SIGINT, SIGTERM y SIGKILL
- **Qué son:** avisos del sistema operativo (§2).
- **Qué hacen con la JVM:**
  - SIGINT y SIGTERM: apagado ordenado con *hooks*. El código de salida es 130 con SIGINT y 143 con SIGTERM (128 más el número de la señal).
  - SIGKILL: el núcleo mata el proceso sin *hooks*.
- **Por qué existen:** distinguen pedir que un programa termine de obligarlo a terminar.
- **Por qué se usa SIGINT en UB-F1-05:** es lo que produce `Ctrl+C` en la terminal donde corre el servidor (`10_IMPLEMENTACION_F1.md` §7.8).
- **Alternativa para aislar la prueba:** `kill -INT <PID>` o `kill -TERM <PID>` envían la señal **solo** a Java, no a `tee`.
- **Qué ocurriría si se usara `kill -9`:** no se ejecutaría `close()`. El puerto quedaría libre igualmente, porque el núcleo cierra los descriptores del proceso muerto.

### 3.3 `java.util.logging`
- **Qué es:** el registro estándar de Java.
- **Qué hace en IncideSec:** cada clase tiene un `LOG` y el formato de una línea se fija en `Principal.main`.
- **Por qué lo elegimos:** F1 prohíbe dependencias nuevas, y SLF4J o Logback lo serían.
- **Cómo funciona por dentro en el apagado:**
  - `LogManager` registra **su propio** *shutdown hook*, la clase interna `LogManager$Cleaner`.
  - Comprobado con `javap -c -p` en el JDK 21: su `run()` toma un `ReentrantLock` y llama a `LogManager.reset()`.
  - `reset()` cierra y **quita** todos los manejadores. Después de eso, un `LOG.info(...)` no llega a ningún destino.
  - `ConsoleHandler` vacía su búfer en cada línea, así que lo ya publicado no se pierde por quedarse en un búfer.
- **Qué problema resuelve:** registro sin dependencias y con niveles (`INFO`, `WARNING` y `FINE`).
- **Alternativas:** Logback, Log4j 2 o `System.Logger`. Logback y Log4j 2 también tienen ganchos de apagado y comportamientos parecidos.
- **Qué ocurriría si faltara:** no habría trazas de las sesiones ni de la parada.

### 3.4 `tee` y la tubería
- **Qué es:** la orden `tee archivo` copia su entrada a la pantalla y al archivo.
- **Por qué se usó:** guardar la evidencia y verla a la vez.
- **Cómo funciona en el apagado:**
  - `Ctrl+C` envía SIGINT a Java **y** a `tee`.
  - `tee` sin `-i` termina de inmediato.
  - El *hook* de Java sigue corriendo y escribe en una tubería que ya no tiene lector.
  - La JVM ignora SIGPIPE y la escritura falla con un `IOException`. `PrintStream`, que es lo que hay detrás de `System.err`, descarta ese error en silencio.
- **Detalle importante:** JUL escribe en `System.err`. Con `java … | tee`, sin `2>&1`, el registro **no** pasa por la tubería: va a la terminal y el archivo de `tee` no lo recibe.
- **Alternativas:**
  - `tee -i`, que ignora SIGINT.
  - Una redirección directa a archivo, `> archivo 2>&1`.
  - `script` o `journald` cuando haya un servicio.

### 3.5 `ss`
- **Qué es:** la herramienta de Linux que lista los sockets.
- **Qué hace:** `ss -ltn 'sport = :2525'` muestra solo los sockets TCP en escucha (`-l`) del puerto 2525, en forma numérica (`-n`).
- **Por qué la elegimos:** viene con Ubuntu (paquete `iproute2`), reemplaza a `netstat` y no exige instalar nada.
- **Qué demuestra y qué no:** ver §6.

## 4. Diagramas

### 4.1 Arquitectura de la parada

```mermaid
flowchart LR
    T[Terminal Ctrl+C] -->|SIGINT al grupo| J[Proceso Java]
    T -->|SIGINT al grupo| TE[tee]
    J --> H1[Hook smtp-parada]
    J --> H2[Hook LogManager Cleaner]
    H1 --> C[ServidorSmtp.close]
    C --> E[Cierra ServerSocket 127.0.0.1:2525]
    C --> A[Cierra sockets activos]
    C --> X[hilos.shutdown y espera 5 s]
    C --> L[LOG.info servidor detenido]
    H2 --> R[LogManager.reset quita los handlers]
    L -->|si hay handler| SE[System.err]
    SE -->|tubería, solo si stderr se redirige| TE
    TE --> F[Archivo de evidencia]
```

### 4.2 Secuencia con `Ctrl+C` y `tee`

```mermaid
sequenceDiagram
    participant U as Terminal
    participant J as JVM
    participant P as Hook smtp-parada
    participant G as Hook LogManager
    participant S as Sesiones virtuales
    participant T as tee
    U->>J: SIGINT
    U->>T: SIGINT
    T-->>T: termina sin -i
    J->>P: arranca
    J->>G: arranca en paralelo
    P->>P: cierra escucha
    P->>S: cierra cada socket
    S-->>S: lectura lanza SocketException y sale
    P->>P: shutdown y awaitTermination 5 s
    G->>G: reset, quita handlers
    P->>P: LOG.info servidor detenido
    Note over P,T: Si G ganó, la línea no tiene destino. Si T murió, la línea no tiene lector.
    J-->>U: proceso termina, el núcleo libera el puerto
```

### 4.3 Estados del servidor

```mermaid
stateDiagram-v2
    [*] --> Creado: new ServidorSmtp
    Creado --> Escuchando: iniciar abre el ServerSocket
    Escuchando --> HookRegistrado: addShutdownHook en main
    HookRegistrado --> Parando: SIGINT o SIGTERM
    Parando --> Detenido: close termina
    Detenido --> [*]: la JVM se detiene
    Escuchando --> Muerto: señal antes del hook o SIGKILL
    HookRegistrado --> Muerto: SIGKILL
    Muerto --> [*]: el núcleo libera el puerto sin close
```

### 4.4 Decisión para interpretar la ausencia de `servidor detenido`

```mermaid
flowchart TD
    A[Falta servidor detenido en el archivo] --> B{¿El archivo tiene otras líneas del registro Java?}
    B -->|No| C[El registro no pasó por tee: stderr sin redirigir]
    B -->|Sí| D{¿Se paró con Ctrl+C sobre la tubería?}
    D -->|Sí| E[Hipótesis 1: tee murió con SIGINT]
    D -->|No, kill -INT al PID| F{¿Falta en varias repeticiones?}
    F -->|Sí| G[Hipótesis 2: carrera con LogManager.reset]
    F -->|No| H[Era la hipótesis 1]
    E --> I[Repetir con salida a archivo y kill -INT]
    I --> F
```

## 5. Respuestas punto por punto

### 5.1 Cómo se registra el *hook*
- En la línea 37 de `Principal.main`: `Runtime.getRuntime().addShutdownHook(new Thread(servidor::close, "smtp-parada"))`.
- Se registra **después** de `servidor.iniciar()`.
- **Confirmado por el código:** hay una ventana muy corta, entre que se abre el puerto y que se registra el *hook*, en la que una señal mataría el proceso sin `close()`. No tiene efecto en la práctica: el puerto se libera igual.
- Después de registrarlo, `main` escribe la advertencia de F1 y termina. El proceso sigue vivo por el hilo `smtp-aceptador`, que no es *daemon*.

### 5.2 SIGINT y SIGTERM
- Las dos producen el mismo apagado ordenado: la JVM arranca los *hooks* en paralelo y sin orden.
- **Diferencia práctica en la prueba:** `Ctrl+C` alcanza a todo el grupo (Java y `tee`). `kill -TERM <PID>` o `kill -INT <PID>` alcanzan solo a Java.
- SIGKILL no ejecuta ningún *hook*.

### 5.3 El socket de escucha
- `close()` llama a `cerrarSilencioso(escucha)`.
- El `accept()` bloqueado en `smtp-aceptador` lanza una `IOException`. Como `escucha.isClosed()` ya es verdadero, no se registra ningún aviso. El `continue` vuelve a la condición del `while`, que es falsa, y el hilo termina.
- Las conexiones que estuvieran en la cola de espera (hasta 50) y no se hubieran aceptado las descarta el núcleo.

### 5.4 Cómo se cierran las sesiones
1. `activos.forEach(ServidorSmtp::cerrarSilencioso)` cierra cada socket de sesión.
2. La lectura bloqueada de cada `SesionSmtp.atender()` lanza una `SocketException`, que es una `IOException`. Cae en el `catch (IOException e)` y registra `conexion interrumpida en estado …`.
3. El `finally` de `ServidorSmtp.atender` quita el socket de `activos`, devuelve el cupo del semáforo y registra `conexion cerrada`.
4. El cliente no recibe ningún 421: ve la conexión cortada. Como F1 nunca da 250 a DATA, ningún correo se pierde: el cliente reintentará.

### 5.5 Recursos que se liberan
- El `ServerSocket` del 2525.
- Todos los sockets de sesión.
- Los hilos virtuales de las sesiones: `hilos.shutdown()` no admite tareas nuevas y `awaitTermination(5, SECONDS)` espera a que terminen.
- El hilo `smtp-aceptador`.
- No hay archivos, colas ni bases que cerrar: F1 no persiste nada (`Aceptacion.SIN_PERSISTENCIA_F1`).
- Si la espera se interrumpe, `close()` restaura el indicador de interrupción. Si pasan 5 s, avisa con `quedaron sesiones sin terminar tras 5 s`.

### 5.6 ¿Puede el registro impedir que aparezca el último mensaje?
Sí, por tres vías distintas:
1. **`LogManager.reset()`** del *hook* de JUL, si termina antes del `LOG.info("servidor detenido")`. Lo mismo vale para las líneas de las sesiones durante la parada.
2. **`tee` muerto:** la línea se escribe en `System.err`, pero no hay lector y `PrintStream` descarta el error.
3. **`System.err` fuera de la tubería:** sin `2>&1`, ninguna línea de JUL llega al archivo de `tee`.

### 5.7 ¿Existe una carrera durante el apagado?
- **Confirmado por el código y el JDK:** hay **dos** *hooks*, el de IncideSec y el de JUL. La JVM no garantiza su orden. Es una carrera real de diseño.
- **Confirmado por el código, impacto bajo:** `close()` y `aceptarConexiones()` no comparten cerrojo.
  - Un socket aceptado justo antes de cerrar la escucha puede entrar en `activos` **después** del `forEach`.
  - Si `hilos.execute` falla por estar parado, la rama `RejectedExecutionException` lo cierra.
  - Si se ejecutó antes del `shutdown()`, esa sesión no se cierra explícitamente. `awaitTermination` espera hasta 5 s y avisa. Después, la JVM termina y el núcleo cierra el socket.
- **Hipótesis, no confirmada:** que alguna de estas carreras sea la causa de lo observado en Ubuntu.

### 5.8 Qué demuestra `ss` y qué no

| `ss -ltn 'sport = :2525'` vacío demuestra | No demuestra |
|---|---|
| Que en ese momento ningún proceso escucha en TCP 2525 | Que `close()` se ejecutara: el núcleo libera el puerto al morir el proceso, también con `kill -9` |
| Junto con `ss -ltnp` antes de parar, que el socket era del proceso Java | Que las sesiones terminaran de forma ordenada |
| Que el puerto queda disponible para volver a arrancar | Que se escribiera `servidor detenido` |
| | Nada sobre las conexiones ya aceptadas, porque `-l` solo lista los sockets en escucha |

## 6. Problemas confirmados frente a hipótesis

| Afirmación | Tipo | Base |
|---|---|---|
| El *hook* se registra en `Principal.java:37` y llama a `ServidorSmtp.close()` | **Confirmado** | Código |
| `close()` escribe `servidor detenido` como su última acción | **Confirmado** | `ServidorSmtp.java:134` |
| JUL escribe por defecto en `System.err`; IncideSec no cambia los manejadores | **Confirmado** | Código (sin configuración JUL propia) y comportamiento documentado del JDK |
| JUL tiene un *hook* propio que llama a `LogManager.reset()` | **Confirmado** | `javap -c -p` en el JDK 21 de Windows |
| Los *hooks* corren en paralelo y sin orden | **Confirmado** | Contrato de `Runtime.addShutdownHook` |
| Ventana entre `iniciar()` y el registro del *hook* | **Confirmado**, sin impacto práctico | Código |
| Socket aceptado durante `close()` que no se cierra explícitamente | **Confirmado** que es posible; impacto bajo | Código |
| El puerto se liberó en Ubuntu | **Declarado** por el estudiante (dos ejecuciones anteriores y la última) | `ss`, no inspeccionado por Claude |
| La falta de la línea se debe a que `tee` murió con SIGINT | **Hipótesis 1**, la más probable | Coincide con `Ctrl+C` sobre una tubería |
| La falta de la línea se debe a la carrera con `LogManager.reset()` | **Hipótesis 2** | Posible en cualquier ejecución |
| La orden no tenía `2>&1` | **Hipótesis 3**, poco probable si el mismo archivo contiene otras líneas de Java | Falta la orden exacta |
| El servidor no se paró bien | **Sin evidencia** | Nada lo indica |

**Comprobación propuesta al estudiante (no ejecutada por Claude):**
```bash
java -jar incidesec-smtp-0.1.0-F1.jar > "$EVID/parada.log" 2>&1 &
PID=$!
ss -ltnp 'sport = :2525' | tee "$EVID/ss-antes.txt"
kill -INT "$PID"; wait "$PID"; echo "salida=$?" | tee "$EVID/salida-parada.txt"
ss -ltn 'sport = :2525' | tee "$EVID/ss-despues.txt"
grep -n "servidor detenido" "$EVID/parada.log"
```
- `> archivo 2>&1` lleva `stdout` y `stderr` al archivo, sin tubería ni `tee`.
- `&` deja el servidor en segundo plano y `$!` guarda su PID.
- `kill -INT` envía SIGINT **solo** a Java.
  - **Nota del 2026-11-25:** si estas órdenes se ejecutan **dentro de un guion** (no escritas a mano en la terminal), Bash arranca el `java … &` con SIGINT ignorado y la JVM puede no atenderlo; `wait` no volvería. Riesgo R2 de `16_VALIDACION_UBUNTU_F2_F4.md` §2 (**POR_VERIFICAR**).
- `wait` espera a que termine y `$?` da su código de salida (se espera 130).
- Repetir 3–5 veces:
  - si la línea aparece siempre, la causa era la hipótesis 1;
  - si falta a veces, se confirma la hipótesis 2 y se registraría como limitación de F1.
- Una posible corrección futura, **no autorizada ni aplicada**, es escribir esa línea directamente en `System.err` dentro de `close()`, sin pasar por JUL.

## 7. Explicación oral de un minuto

«Cuando pulso Ctrl+C, Linux envía SIGINT a Java y también a `tee`, porque están en la misma tubería. La JVM arranca dos ganchos de apagado a la vez: el nuestro, que cierra el puerto 2525, corta las sesiones, espera hasta cinco segundos a sus hilos y escribe "servidor detenido", y el del propio sistema de registro de Java, que quita sus destinos. Si el de registro gana, o si `tee` ya murió, esa última línea se pierde, aunque el servidor se haya parado bien. Por eso `ss` vacío solo prueba que nadie escucha en el 2525: el sistema operativo libera el puerto al morir el proceso, con gancho o sin él. Para separar las dos causas, se redirige el registro a un archivo sin `tee` y se envía la señal solo al PID de Java. Ningún correo se pierde en la parada, porque F1 nunca responde 250: el cliente siempre reintenta.»

## 8. Preguntas difíciles

1. **¿`ss` vacío prueba que el apagado fue ordenado?** No. Solo prueba que no hay ningún socket en escucha en el 2525. Con `kill -9` también saldría vacío.
2. **¿Por qué no se pierde correo al cortar una sesión a mitad de DATA?** Porque F1 responde 451 o un error a todo DATA, y un servidor solo asume la responsabilidad del correo cuando responde 250. Sin 250, el cliente lo conserva y reintenta.
3. **¿Por qué no se envía 421 a las sesiones abiertas al parar?** `close()` cierra los sockets directamente, porque una sesión bloqueada en lectura no puede escribir hasta que la desbloqueen. Mandar 421 exigiría coordinar cada sesión, una mejora posible para F2 o fases posteriores, no requerida en F1.
4. **¿El orden de los dos *hooks* se puede fijar?** No con la API estándar. La salida es no depender de JUL para la última línea, o gestionar el apagado de JUL con una configuración propia; las dos cosas serían cambios de código, no autorizados.
5. **¿Qué pasa si una sesión no termina en 5 s?** Se registra `quedaron sesiones sin terminar tras 5 s`, `close()` termina y la JVM se detiene igualmente.
6. **¿Por qué el hilo aceptador es de plataforma y no virtual?** Para que no sea *daemon* y mantenga vivo el proceso cuando `main` termina. Los hilos virtuales son siempre *daemon*.
7. **¿Es grave la ventana entre `iniciar()` y `addShutdownHook`?** No. Una señal en esa ventana mataría el proceso sin `close()`, pero el núcleo libera el puerto y no hay datos que perder.
8. **¿Por qué `tee -i` arreglaría la captura y no el servidor?** Porque `-i` solo hace que `tee` ignore SIGINT y siga leyendo hasta que Java cierre la tubería. No cambia la carrera con `LogManager.reset()`.
9. **¿Qué código de salida debe dar Java al pararlo con SIGINT?** 130 (128 + 2) en la práctica. La tabla F de `ARCHIVOS/01_ARRANQUE.md` decía «0: se para con el *hook*»; se corrigió el 2026-11-25. El valor real en Ubuntu sigue pendiente de confirmar con la prueba de §6.
