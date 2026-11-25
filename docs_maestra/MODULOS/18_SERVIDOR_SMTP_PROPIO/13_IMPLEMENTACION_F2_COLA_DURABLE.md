# 18 — Implementación F2: cola durable en archivos

> **ESTADO (2026-11-25, commit local `730c414`, padre `445a5e3`): IMPLEMENTADO y PROBADO EN WINDOWS. PENDIENTE DE VALIDACIÓN UBUNTU.**
>
> - **Autorización:** DP-SMTP-03 se autorizó el 2026-11-25: cola en archivos, Java 21 y sin dependencias. Lo dicen el comentario de `ColaDurable` y el mensaje del commit `730c414`.
> - **Versión:** `smtp/pom.xml` pasa de `0.1.0-F1` a `0.2.0-F2`.
> - **Prueba en Windows (2026-11-25):** `mvn -B -ntp verify` dio `BUILD SUCCESS` y `Pruebas ejecutadas: 98, correctas: 98, fallos: 0, omitidas: 1`.
>   - La prueba omitida es `F2-RUT-01`: Windows no permite crear enlaces simbólicos sin privilegio.
>   - SHA-256 del JAR `target/incidesec-smtp-0.2.0-F2.jar` en Windows: `c74e13231ae0a3cc6f1ed54d73a1d896f638e0f8fcfd3c89b34246f5e6a04bf4`.
> - **NO EJECUTADO:**
>   - las pruebas en Ubuntu sobre ext4, con `fsync` real de directorios;
>   - un corte de energía real;
>   - la prueba `F2-RUT-01` (enlaces simbólicos).
> - Las fuentes de este documento se leyeron con `git show 730c414:<ruta>`, no del árbol de trabajo, porque `smtp/` cambia en paralelo con F3.
> - Explicación por método: `ARCHIVOS/07_COLA.md`. Cambios en las clases existentes: `ARCHIVOS/01`, `04`, `05` y `06`.

---

## 1. Estado por pieza

Estados posibles:
- **PROPUESTO**: diseñado, sin código;
- **IMPLEMENTADO**: el código existe en `730c414`;
- **PROBADO EN WINDOWS**: lo recorre al menos una prueba que pasó el 2026-11-25;
- **PENDIENTE DE VALIDACIÓN UBUNTU**: nada de F2 se ha ejecutado en Ubuntu.

| Pieza | Estado | Código | Prueba (Windows) |
|---|---|---|---|
| Disposición `cola.lock`, `tmp/`, `mensajes/`, `estado/`, `corruptos/` y `huerfanos/` | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `ColaDurable.abrir` | `F2-ACE-01`, `F2-REC-01` |
| Identificador de 20 `[0-9A-Z]` con `SecureRandom` | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `IdCola` | `F2-ID-01`, `F2-CON-01` |
| Estado en `Properties` ASCII, validado al leer | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `Metadatos` | `F2-MET-01`, `F2-MET-02` |
| Contenido por *streaming* a `tmp/<id>.eml`, con SHA-256 incremental | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `LectorDatos.leer(…, OutputStream)` y `BorradorDurable` | `F2-DAT-03`, `F2-ACE-01` |
| Orden de compromiso con `fsync` del archivo y renombrado atómico | IMPLEMENTADO, PROBADO EN WINDOWS (la lógica), PENDIENTE DE VALIDACIÓN UBUNTU | `BorradorDurable.confirmar` | `F2-FAL-02` a `08` |
| `fsync` de directorio tras el renombrado | IMPLEMENTADO; **en Windows no hace nada** (aviso en el registro); PENDIENTE DE VALIDACIÓN UBUNTU | `SistemaArchivos.Real.sincronizarDirectorio` | Solo la lógica, con fallos inyectados: `F2-FAL-06` y `08` |
| `250 2.0.0 OK queued as <id>` solo tras el compromiso | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `confirmar` y `SesionSmtp.confiar` | `F2-ACE-01`, `I-ACE-04` |
| 451 y retirada completa ante un fallo antes del punto de aceptación | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `BorradorDurable.deshacer` | `F2-FAL-01` a `09`, `I-ACE-01`, `I-ACE-03` |
| Recuperación al arrancar | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `recuperar`, `verificar` y `apartar` | `F2-REC-01`, `F2-REC-02`, `F2-PRO-01` |
| Cuotas (mensajes, octetos con reserva y espacio libre): 452 antes del 354 | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `ColaDurable.abrir(Sobre, …)` | `F2-LIM-01` a `03` |
| Un solo proceso por cola (`FileChannel.tryLock`) | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `ColaDurable.abrir(Path, …)` | `F2-CER-01` |
| Rechazo de enlaces simbólicos en la estructura | IMPLEMENTADO; **prueba OMITIDA en Windows**; PENDIENTE DE VALIDACIÓN UBUNTU | `abrir` y `verificar` | `F2-RUT-01` (OMITIDA) |
| Permisos 0700 y 0600 | IMPLEMENTADO solo en POSIX (en Windows no se aplican); PENDIENTE DE VALIDACIÓN UBUNTU | `SistemaArchivos.Real.permisos` y `restringir` | Ninguna automática |
| Rechazo del octeto NUL (`550 5.6.0`) | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `LectorDatos.octetoInvalido` | `F2-DAT-01`, `F2-ACE-02` |
| Fallo del destino durante DATA (451, sesión sincronizada) | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `LectorDatos`, defecto `FALLO_DESTINO` | `F2-DAT-02`, `F2-FAL-09` |
| Supervivencia tras matar el proceso (sin *shutdown hook*) | IMPLEMENTADO, PROBADO EN WINDOWS (`TerminateProcess`), PENDIENTE DE VALIDACIÓN UBUNTU (SIGKILL) | Recuperación | `F2-PRO-01` |
| Modo F1 sin `--directorio-cola` (todo 451) | IMPLEMENTADO, PROBADO EN WINDOWS | `Aceptacion.SIN_PERSISTENCIA_F1` | `F2-REG-01`, `I-ACE-02` |
| Cabecera `Received` | **PROPUESTO**, no implementado. DECISIÓN F2 pendiente de revisión (§12 d) | — | — |
| Deduplicación por huella | **PROPUESTO** (no se hace; plan maestro F2) | — | — |
| `outbox/`, `ordenes/` y `politicas/cache` | **PROPUESTO** para F5 | — | — |
| Corte de energía real | NO EJECUTADO (no se reinicia el equipo) | — | — |

---

## 2. Qué hace F2, en una frase

F2 hace que el `250` de DATA signifique lo que la RFC 5321 exige: **el servidor ya guardó el mensaje de forma que sobrevive a una caída**. Antes de F2, F1 validaba el mensaje y respondía siempre `451`, porque no podía guardarlo.

Cinco palabras que no deben confundirse:

| Palabra | Qué significa | ¿Existe en F2? |
|---|---|---|
| **Aceptación** | El servidor responde `250` y asume la responsabilidad del mensaje (RFC 5321 §6.1) | Sí |
| **Almacenamiento** | El mensaje queda en disco, en `mensajes/` y `estado/` | Sí |
| **Procesamiento** | Análisis MIME, SPF, DKIM, DMARC y políticas | No (F4) |
| **Retención** | Se guarda sin entregar hasta una orden de IncideSec | No (F4 y F5) |
| **Entrega** | El mensaje llega al buzón o al siguiente servidor | No (F6). El estado de cada destinatario es siempre `PENDIENTE` |

---

## 3. Conceptos técnicos nuevos

Cada concepto sigue el mismo orden: definición sencilla, explicación técnica, ejemplo, aplicación en IncideSec, justificación, alternativas y qué pasaría si faltara.

**3.1 `fsync`**
- **Definición sencilla:** pedir al sistema operativo que lleve **ya** al disco lo que se escribió en un archivo, y esperar a que termine.
- **Explicación técnica:** `write` deja los datos en la memoria del núcleo (*page cache*). `fsync(fd)` los escribe en el dispositivo, junto con los metadatos del archivo (tamaño y bloques), y no vuelve hasta que el dispositivo confirma. En Java se pide con `FileChannel.force(true)`; el `true` incluye los metadatos.
- **Ejemplo:** se escriben 39 octetos y el equipo se apaga 1 ms después. Sin `fsync`, el archivo puede quedar vacío o con 0 octetos al reiniciar. Con `fsync` terminado, los 39 octetos están en el disco.
- **Aplicación:** `SistemaArchivos.forzar` llama a `canal.force(true)` dos veces en cada compromiso: una para el contenido y otra para el estado.
- **Justificación:** el `250` promete durabilidad. Sin `fsync`, la promesa dependería del azar del planificador de escrituras del núcleo.
- **Alternativas:**
  - abrir con `StandardOpenOption.SYNC` o `DSYNC`, que sincroniza cada escritura y es mucho más lento con muchas escrituras pequeñas;
  - no sincronizar y aceptar la pérdida, que contradice el `250`.
- **Si faltara:** un `250` seguido de una caída perdería el mensaje sin que el remitente lo supiera, porque el remitente ya lo borró de su cola.

**3.2 *Page cache***
- **Definición sencilla:** memoria del sistema operativo donde se guardan los datos de los archivos antes de escribirlos en el disco.
- **Explicación técnica:** el núcleo agrupa escrituras y las vuelca más tarde: en Linux, por defecto, un hilo del núcleo escribe las páginas «sucias» tras unos 30 s (`dirty_expire_centisecs`, valor **POR VERIFICAR** en la laptop Ubuntu), y ext4 confirma su diario cada 5 s (`commit=5`). Un `read` de otro proceso ya ve los datos, aunque no estén en el disco.
- **Ejemplo:** `cat mensajes/<id>.eml` muestra el contenido justo después del `write`. Eso **no** prueba que el contenido esté en el disco.
- **Aplicación:** por eso las pruebas de Windows prueban la **lógica**, no la durabilidad física: un archivo que se lee bien puede estar solo en la *page cache*.
- **Justificación:** hace rápido el sistema, pero obliga a `fsync` para tener garantías.
- **Alternativas:** E/S directa (`O_DIRECT`), que Java no ofrece en `FileChannel` sin opciones del JDK y que complica la alineación de los búferes. No se usa.
- **Si faltara:** el sistema sería mucho más lento; no hay forma de «desactivarla» desde la aplicación.

**3.3 Renombrado atómico (`rename`, `ATOMIC_MOVE`)**
- **Definición sencilla:** cambiar el nombre de un archivo de modo que cualquier observador ve el nombre viejo o el nuevo, nunca un estado intermedio.
- **Explicación técnica:** `rename(2)` en POSIX es atómico **dentro del mismo sistema de archivos**. Java lo pide con `Files.move(origen, destino, StandardCopyOption.ATOMIC_MOVE)`. Si los dos caminos están en sistemas de archivos distintos, Java lanza `AtomicMoveNotSupportedException` en lugar de copiar.
  - En POSIX, `rename` **reemplaza** en silencio un destino que ya existe. En Windows, Java usa `MoveFileEx` con reemplazo. Por eso `SistemaArchivos.Real.mover` comprueba antes que el destino no exista.
- **Ejemplo:** `tmp/X.properties` pasa a `estado/X.properties`. Otro proceso que lista `estado/` ve el archivo completo o no lo ve; nunca ve uno a medio escribir.
- **Aplicación:** publica el contenido (`tmp/` → `mensajes/`) y, después, el estado (`tmp/` → `estado/`). El segundo renombrado es el **punto de aceptación**.
- **Justificación:** escribir directamente en `estado/` dejaría ver, tras una caída, un estado truncado con un nombre válido.
- **Alternativas:**
  - escribir con un marcador de «completo» al final, lo que obliga a leer el archivo entero para saberlo;
  - una base de datos (SQLite), descartada en DP-SMTP-03 (`07` §3) porque añade una dependencia nativa.
- **Si faltara:** la recuperación no podría distinguir un estado completo de uno truncado por el nombre del archivo.

**3.4 `fsync` de directorio**
- **Definición sencilla:** llevar al disco la **lista de nombres** de un directorio, no el contenido de un archivo.
- **Explicación técnica:** un directorio es un archivo especial con las entradas nombre → inodo. Un `rename` cambia ese archivo especial. Hacer `fsync` del archivo renombrado guarda su contenido, pero **no** garantiza que el nuevo nombre esté en el disco. POSIX solo lo garantiza con `fsync` del directorio. En Linux, Java lo permite abriendo el directorio como `FileChannel` de lectura y llamando a `force(true)`.
- **Ejemplo:** se renombra `tmp/X.properties` a `estado/X.properties` y el equipo se apaga. Sin `fsync` de `estado/`, al reiniciar el archivo puede seguir en `tmp/`, que la recuperación borra: el mensaje se pierde **después** del `250`.
- **Aplicación:** `confirmar` sincroniza `mensajes/` tras el primer renombrado y `estado/` tras el segundo. Solo después de este último responde `250`.
- **Justificación:** sin él, el renombrado sería atómico, pero no durable.
- **Alternativas:** ninguna portable. En Windows, Java no puede abrir un directorio como `FileChannel`, así que `sincronizarDirectorio` no hace nada (§5.3).
- **Si faltara:** se perdería, como en el ejemplo, un mensaje ya confirmado con `250`.

**3.5 `FileChannel`**
- **Definición sencilla:** objeto de Java para leer y escribir un archivo con control fino (posición, tamaño, `force`, cerrojos).
- **Explicación técnica:** `java.nio.channels.FileChannel` envuelve un descriptor del sistema operativo. Se crea con `FileChannel.open(ruta, opciones, atributos)`. Ofrece `write(ByteBuffer)`, `size()`, `force(boolean)` y `tryLock()`.
- **Ejemplo:** `FileChannel.open(archivo, EnumSet.of(CREATE_NEW, WRITE), permisos("rw-------"))`.
- **Aplicación:**
  - `SistemaArchivos.Real.crear` crea con él los dos archivos de cada mensaje;
  - `confirmar` comprueba con `canal.size()` que lo escrito coincide con lo leído;
  - `ColaDurable.abrir` lo usa para el cerrojo `cola.lock`.
- **Justificación:** `Files.newOutputStream` no da acceso a `force` ni a `size` del mismo descriptor.
- **Alternativas:** `RandomAccessFile` (API antigua, sin `CREATE_NEW` con atributos POSIX en la misma llamada).
- **Si faltara:** no habría forma directa de hacer `fsync` desde Java.

**3.6 `ByteBuffer`**
- **Definición sencilla:** un envoltorio de un arreglo de octetos que recuerda cuánto se ha leído o escrito.
- **Explicación técnica:** tiene posición, límite y capacidad. `FileChannel.write(b)` puede escribir **menos** de lo pedido y avanza la posición; `b.hasRemaining()` dice si queda algo.
- **Ejemplo:** `ByteBuffer b = ByteBuffer.wrap(md.serializar()); while (b.hasRemaining()) { e.write(b); }`.
- **Aplicación:** escribe el archivo de estado en `confirmar`.
- **Justificación:** el bucle garantiza que se escribe entero aunque el sistema devuelva una escritura parcial.
- **Alternativas:** `Files.write`, que no da el `FileChannel` para hacer `force` antes de cerrarlo.
- **Si faltara el bucle:** un estado podría quedar truncado; `Metadatos.leer` lo rechazaría al arrancar y el mensaje pasaría a `corruptos/`.

**3.7 `Channels.newOutputStream`**
- **Definición sencilla:** convierte un canal en un `OutputStream`, la forma clásica de escribir octetos en Java.
- **Explicación técnica:** cada `write` del flujo se traduce en un `write` del canal, que sigue siendo el mismo descriptor. Así se puede hacer `force` sobre el canal después de escribir por el flujo.
- **Ejemplo:** `new BufferedOutputStream(Channels.newOutputStream(canal), 64 * 1024)` en el constructor de `BorradorDurable`.
- **Aplicación:** `LectorDatos.leer` escribe en un `OutputStream` sin saber que detrás hay un archivo de la cola.
- **Justificación:** desacopla el lector de DATA (paquete `recepcion`) de la cola (paquete `cola`).
- **Alternativas:** pasar el `FileChannel` al lector, que ataría `recepcion` a `java.nio`.
- **Si faltara:** el lector tendría que conocer la cola, y el modo F1 (`OutputStream.nullOutputStream()`) no sería tan simple.

**3.8 `BufferedOutputStream`**
- **Definición sencilla:** un búfer en la memoria de la JVM que junta escrituras pequeñas en una grande.
- **Explicación técnica:** guarda hasta 64 KiB (`BUFER`) y solo llama al canal cuando se llena o con `flush()`. Lo que está en ese búfer **no** ha llegado al sistema operativo: ni siquiera está en la *page cache*.
- **Ejemplo:** cada línea de DATA son dos `write` (la línea y el CR LF). Sin búfer, serían dos llamadas al sistema por línea.
- **Aplicación:** `confirmar` llama primero a `salida.flush()`, después compara `canal.size()` y solo entonces hace `forzar(canal)`.
- **Justificación:** rendimiento. El `flush` previo evita hacer `fsync` de un archivo al que todavía le faltan octetos.
- **Alternativas:** escribir sin búfer (más llamadas al sistema).
- **Si faltara el `flush` antes del `force`:** el último trozo del mensaje quedaría en la JVM. La comprobación de tamaño lo detectaría como «el tamano escrito no coincide» y la sesión respondería 451.

**3.9 *Streaming***
- **Definición sencilla:** procesar los datos a medida que llegan, sin tenerlos enteros en memoria.
- **Explicación técnica:** `LectorDatos.leer(lector, max, destino)` lee una línea, quita el *dot-stuffing*, actualiza la huella y la escribe en `destino`. La memoria por sesión queda en el búfer de 64 KiB más una línea (como mucho 1000 octetos), en lugar del mensaje entero.
- **Ejemplo:** un mensaje de 1 MiB ocupa unos 64 KiB de memoria mientras se recibe, no 1 MiB ni 3 MiB.
- **Aplicación:** sustituye el atajo de F1 (`// shortcut:` del mensaje en memoria). Es la razón por la que `PRESUPUESTO_MENSAJES` queda solo como límite conservador (`ARCHIVOS/01_ARRANQUE.md` §1.1).
- **Justificación:** con 8 conexiones y 1 MiB, F1 podía llegar a unos 24 MiB de pico solo en mensajes.
- **Alternativas:** guardar en memoria y escribir al final, como F1, que no escala.
- **Si faltara:** un atacante con muchas conexiones y mensajes grandes podría agotar el *heap*.

**3.10 SHA-256 incremental (`MessageDigest.update`)**
- **Definición sencilla:** calcular la huella de un mensaje trozo a trozo, sin juntarlo.
- **Explicación técnica:** `MessageDigest.getInstance("SHA-256")` crea el estado; cada `update(b, desde, n)` añade octetos; `digest()` da los 32 octetos finales. El resultado es idéntico a hacer `digest` del mensaje entero.
- **Ejemplo:** `huella.update(b, desde, b.length - desde); huella.update(CRLF);` en cada línea de `LectorDatos.leer`.
- **Aplicación:**
  - la huella se guarda en `estado/<id>.properties` (`sha256`);
  - al arrancar, `ColaDurable.sha256(Path)` recalcula la del archivo con un bucle de lecturas de 64 KiB y la compara (`verificar`).
- **Justificación:** detecta un contenido alterado o truncado tras la aceptación (`F2-REC-02`).
- **Alternativas:** CRC32 (detecta errores accidentales, pero no es una huella criptográfica); no guardar huella.
- **Si faltara:** un contenido cambiado en el disco se entregaría (F6) sin que nadie lo notara.

**3.11 `SecureRandom`**
- **Definición sencilla:** generador de números aleatorios **impredecibles**, apto para seguridad.
- **Explicación técnica:** `java.security.SecureRandom` toma entropía del sistema operativo (en Linux, normalmente `/dev/urandom` o `getrandom`; el proveedor exacto en la laptop está **POR VERIFICAR**). `java.util.Random`, en cambio, es predecible si se conocen algunas salidas.
- **Ejemplo:** `ALFABETO[azar.nextInt(36)]`, 20 veces: 36²⁰ ≈ 1,3 × 10³¹ posibilidades, unos 103 bits.
- **Aplicación:** `IdCola.nuevo()`. El identificador es el nombre de los archivos y aparece en el `250` que recibe el cliente.
- **Justificación:** un identificador predecible permitiría adivinar los de otros mensajes. Hoy no hay ninguna operación por identificador expuesta al cliente, pero las habrá en F5 (órdenes y contenido bajo demanda).
- **Alternativas:**
  - un contador, predecible y que se reinicia con el proceso;
  - `UUID.randomUUID()`, que también usa `SecureRandom`, pero tiene guiones y 36 caracteres, fuera del contrato `[0-9A-Za-z]{6,20}` del backend.
- **Si faltara:** con `Random` y la misma semilla, dos arranques podrían generar los mismos identificadores. `existe(id)` lo evitaría, pero con más reintentos.

**3.12 `Properties`**
- **Definición sencilla:** formato de texto `clave=valor` del JDK.
- **Explicación técnica:** `Properties.store` escribe en ISO-8859-1 y escapa como `\uXXXX` todo carácter fuera de ese rango; también escapa `:` y `=` en los valores. `Properties.load` hace lo inverso y lanza `IllegalArgumentException` con un `\u` mal formado.
- **Ejemplo:** la forma de un `estado/<id>.properties` (valores ilustrativos, con los del mensaje de `F2-ACE-01`; `store` añade antes una línea de comentario con la fecha, y el orden de las líneas lo decide `Properties`, no está garantizado):

  ```properties
  formato=incidesec-smtp-cola/1
  id=ABCDEFGHIJ0123456789
  estado=ACEPTADO
  recibido=2026-11-25T12\:00\:00Z
  helo=cliente.test
  remitente=remitente@origen.test
  destinatarios=1
  destinatario.1=buzon@lab.invalid
  destinatario.1.entrega=PENDIENTE
  octetos=39
  sha256=<64 hexadecimales>
  sesion=c1
  ipCliente=127.0.0.1
  ```

- **Aplicación:** `Metadatos.serializar` y `Metadatos.leer`.
- **Justificación:** el JDK no trae un analizador JSON, y DP-SMTP-03 se autorizó sin dependencias (§12 a).
- **Alternativas:**
  - JSON con Jackson o Gson (dependencia nueva);
  - un formato propio (más código y más errores).
- **Si faltara:** habría que escribir un analizador, que es justamente el tipo de código donde aparecen errores de seguridad.

**3.13 `FileLock` y `tryLock`**
- **Definición sencilla:** un cerrojo sobre un archivo que impide que otro proceso lo tome a la vez.
- **Explicación técnica:** `FileChannel.tryLock()` pide un cerrojo exclusivo de todo el archivo sin esperar. Devuelve `null` si otro proceso lo tiene. Si la **misma JVM** ya lo tiene, lanza `OverlappingFileLockException`. En Linux usa `fcntl` (cerrojos POSIX, **consultivos**: un proceso que no pide el cerrojo no queda bloqueado); en Windows, `LockFileEx` (obligatorio).
- **Ejemplo:** se arrancan dos servidores con el mismo `--directorio-cola`. El segundo termina con el código 3 y el mensaje «la cola ya la usa otro proceso o instancia».
- **Aplicación:** `cola.lock` en `ColaDurable.abrir`. El cerrojo se suelta en `close()` o cuando el proceso muere (lo libera el sistema operativo).
- **Justificación:** la cola supone un solo escritor. `mover` comprueba la existencia del destino y después renombra, y eso solo es seguro si nadie más escribe.
- **Alternativas:** `flock` externo en el servicio de systemd, como sugería DP-SMTP-03 (§12 e).
- **Si faltara:** dos procesos podrían recuperar la misma cola a la vez y borrar los `tmp/` del otro en plena recepción.

**3.14 `CREATE_NEW` y `O_EXCL`**
- **Definición sencilla:** «crear el archivo; si ya existe, fallar».
- **Explicación técnica:** `StandardOpenOption.CREATE_NEW` se traduce en `O_CREAT | O_EXCL` en POSIX. Con `O_EXCL`, si el nombre ya existe (también si es un enlace simbólico, aunque apunte a un archivo inexistente), `open` falla con `EEXIST` y **no sigue** el enlace.
- **Ejemplo:** un atacante local crea el enlace `tmp/X.eml` → `/etc/passwd` antes de la recepción. `crear` lanza `FileAlreadyExistsException` y la sesión responde 451.
- **Aplicación:** `SistemaArchivos.Real.crear`, para el contenido y para el estado.
- **Justificación:** impide escribir a través de un enlace preparado.
- **Alternativas:** `CREATE` más `TRUNCATE_EXISTING`, que sí seguiría el enlace.
- **Si faltara:** el proceso escribiría el correo donde apuntara el enlace, con sus permisos.

**3.15 `NOFOLLOW_LINKS`**
- **Definición sencilla:** «mira este nombre tal cual; si es un enlace simbólico, no lo sigas».
- **Explicación técnica:** `LinkOption.NOFOLLOW_LINKS` hace que `Files.exists`, `Files.isRegularFile`, `Files.isDirectory` o `Files.newInputStream` traten el enlace como enlace. `Files.isRegularFile(enlace, NOFOLLOW_LINKS)` es `false`.
- **Ejemplo:** `estado/F….properties` es un enlace a un archivo de fuera. `verificar` lo ve como «no regular», devuelve -1 y `apartar` mueve el **enlace** a `corruptos/`; el archivo de destino no se toca (`F2-RUT-01`).
- **Aplicación:** en `abrir` (directorios y `cola.lock`), `recuperar`, `verificar`, `apartar`, `existe`, `tamanoDe`, `sha256` y `mover`.
- **Justificación:** el contenido de la cola nunca debe salir de su directorio.
- **Alternativas:** resolver cada ruta con `toRealPath()` y comprobar el prefijo (más código y con carreras).
- **Si faltara:** la recuperación podría leer o mover archivos ajenos.

**3.16 Permisos POSIX 0600 y 0700**
- **Definición sencilla:** solo el dueño puede leer y escribir (archivos, 0600) o entrar y listar (directorios, 0700).
- **Explicación técnica:** `PosixFilePermissions.asFileAttribute(fromString("rw-------"))` aplica los permisos **al crear**, pero la `umask` del proceso puede quitar bits (nunca añadirlos). Por eso los directorios se fijan además con `Files.setPosixFilePermissions(d, "rwx------")` en `restringir`. En Windows (`POSIX == false`) no se aplica nada y el archivo hereda las ACL del directorio padre.
- **Ejemplo:** `ls -l mensajes/` en Ubuntu debería mostrar `-rw-------` (**PENDIENTE DE VALIDACIÓN UBUNTU**).
- **Aplicación:** el estado contiene direcciones y el contenido es el correo: son datos personales.
- **Justificación:** otro usuario de la laptop no debe leer el correo recibido.
- **Alternativas:** un usuario de sistema dedicado con systemd (`User=`), que es complementario y queda para el despliegue (`11`).
- **Si faltara:** con la `umask` habitual (022), los archivos quedarían legibles para todos los usuarios.

**3.17 Cuota y reserva**
- **Definición sencilla:** un tope de lo que la cola puede ocupar, contando lo que **todavía se está recibiendo**.
- **Explicación técnica:** al abrir un borrador, la cola reserva `maxOctetosMensaje` por cada recepción en curso (§7). La reserva se libera al cerrar el borrador; si se confirmó, el tamaño real ya se sumó a `octetos`.
- **Ejemplo:** `F2-LIM-02`. Con una cuota de 2060 y un máximo de 2048 por mensaje, el primer mensaje entra (0 + 2048 ≤ 2060). Tras guardar sus 39 octetos, el segundo ya no (39 + 2048 > 2060).
- **Aplicación:** `ColaDurable.abrir(Sobre, String, String)` y `452 4.3.1` en `SesionSmtp.data`.
- **Justificación:** sin reserva, ocho sesiones simultáneas podrían pasar la comprobación con la cola casi llena y desbordarla entre todas.
- **Alternativas:** comprobar solo al confirmar, cuando el cliente ya envió el mensaje entero en balde.
- **Si faltara:** un disco lleno a mitad del compromiso daría 451 tras transferir todo el mensaje, y podría afectar a otros servicios del equipo.

**3.18 Idempotencia y duplicados**
- **Definición sencilla:** una operación es idempotente si repetirla no cambia el resultado. Recibir un correo **no** lo es: repetirlo crea otro mensaje.
- **Explicación técnica:** si el `250` se pierde (corte de la conexión tras el compromiso), el remitente no sabe si el servidor aceptó y reintenta. SMTP no tiene un identificador de transacción que permita al servidor reconocer el reintento. RFC 5321 §6.1 prefiere el duplicado a la pérdida.
- **Ejemplo:** `F2-ACK-01`: el cliente envía el mensaje y cierra sin leer la respuesta; la cola tiene 1 aceptado. Si ese cliente reintenta, habrá 2.
- **Aplicación:** F2 garantiza **como mínimo una vez**, no **exactamente una vez**. No hay deduplicación por huella (plan maestro F2).
- **Justificación:** deduplicar por huella descartaría dos mensajes legítimamente iguales (por ejemplo, dos alertas automáticas idénticas).
- **Alternativas:** deduplicar por `Message-ID` en F4 o F5, una vez analizadas las cabeceras (PROPUESTO, sin decidir).
- **Si faltara la regla:** se intentaría «exactamente una vez», que en SMTP no es posible sin arriesgar pérdidas.

**3.19 *try-with-resources***
- **Definición sencilla:** un bloque `try (recurso) { … }` que cierra el recurso al salir, pase lo que pase.
- **Explicación técnica:** el recurso debe implementar `AutoCloseable`. Desde Java 9 se puede escribir `try (variable)` con una variable ya declarada y efectivamente final.
- **Ejemplo:** `try (borrador) { … }` en `SesionSmtp.data`: si el cliente corta la conexión durante DATA, `LectorDatos.leer` lanza `EOFException`, el bloque sale y `borrador.close()` descarta `tmp/<id>.eml`.
- **Aplicación:** `SesionSmtp.data`, `confirmar` (archivo de estado), `listar` (`DirectoryStream`), `sha256` (`InputStream`) y `sincronizarDirectorio` (`FileChannel` del directorio).
- **Justificación:** ningún camino de error deja un borrador abierto ni una reserva tomada.
- **Alternativas:** `try … finally` manual (más líneas y más fácil de olvidar).
- **Si faltara:** una desconexión dejaría la reserva tomada para siempre y la cola se «llenaría» sin mensajes.

**3.20 `synchronized`**
- **Definición sencilla:** solo un hilo a la vez puede ejecutar el bloque protegido por el mismo objeto.
- **Explicación técnica:** también garantiza la visibilidad: lo que un hilo escribe antes de salir del bloque lo ve el siguiente al entrar.
- **Ejemplo:** dos sesiones llaman a `abrir` a la vez con una cuota de 1 mensaje. Dentro de `synchronized (this)`, la primera suma su reserva antes de que la segunda compruebe, así que la segunda recibe `SinEspacio`.
- **Aplicación:**
  - `synchronized (this)` en `abrir(Sobre, …)`;
  - `synchronized (ColaDurable.this)` en `confirmar` para sumar `aceptados` y `octetos`;
  - métodos `synchronized`: `liberar`, `aceptados`, `octetos`, `enCurso` y `close`.
- **Justificación:** los contadores y el conjunto `enCurso` los comparten todas las sesiones (cada una en su hilo virtual).
- **Alternativas:** `AtomicLong` y un conjunto concurrente. No bastan, porque la comprobación de dos contadores y la reserva deben ser una sola operación.
- **Si faltara:** dos sesiones podrían superar la cuota a la vez o generar el mismo identificador.

---

## 4. Diseño

### 4.1 Estructura de directorios

Bajo el directorio de `--directorio-cola` (constantes de `ColaDurable`):

```text
<directorio-cola>/            0700 (POSIX)
  cola.lock                   0600; cerrojo: un solo proceso usa la cola
  tmp/<id>.eml                recepción en curso; nunca está aceptado; se borra al arrancar
  tmp/<id>.properties         estado escrito, todavía sin publicar
  mensajes/<id>.eml           contenido tal como se recibió (sin dot-stuffing); inmutable
  estado/<id>.properties      Metadatos; su publicación es el PUNTO DE ACEPTACIÓN
  corruptos/                  pares inconsistentes detectados al arrancar (nunca se borran)
  huerfanos/                  contenidos sin estado: nunca recibieron 250 (se conservan para revisión)
```

- Todos los subdirectorios cuelgan de la misma base, así que los renombrados ocurren dentro del mismo sistema de archivos.
- No se comprueba que ningún subdirectorio sea un punto de montaje distinto. Si lo fuera, `ATOMIC_MOVE` fallaría y la sesión respondería 451: el fallo es seguro, aunque el servicio quedaría inútil.
- La base sí puede ser un enlace simbólico: `abrir` la resuelve con `toRealPath()`. Solo se rechazan los **subdirectorios** enlazados.

### 4.2 Formato

- **Contenido (`.eml`):** los octetos de DATA **sin** el *dot-stuffing* y con CR LF al final de cada línea, sin la línea final `.`. Es el formato que espera un intérprete MIME. No se añade ninguna cabecera (§12 d).
- **Estado (`.properties`):** las claves que escribe `Metadatos.serializar`, todas obligatorias al leer:

| Clave | Valor | Validación en `Metadatos.leer` |
|---|---|---|
| `formato` | `incidesec-smtp-cola/1` | Igual a `FORMATO` |
| `id` | El identificador | `IdCola.valido` e igual al nombre del archivo |
| `estado` | `ACEPTADO` | `EstadoMensaje.valueOf` |
| `recibido` | Instante ISO-8601 en UTC (`Instant.toString`) | `Instant.parse` |
| `helo` | Argumento de HELO o EHLO | `[\x21-\x7E]{0,512}` |
| `remitente` | Ruta inversa; vacía para `<>` | `[\x21-\x7E]{0,512}` |
| `destinatarios` | Número de destinatarios | Entero de 1 a 100 |
| `destinatario.<n>` | Buzón canónico n (desde 1) | `RutaSmtp.buzonValido` |
| `destinatario.<n>.entrega` | `PENDIENTE` | **No** se lee: solo se escribe |
| `octetos` | Tamaño del contenido | Entre 0 y `maxOctetosMensaje` |
| `sha256` | Huella hexadecimal en minúsculas | `[0-9a-f]{64}` |
| `sesion` | `c<n>`, el identificador de la conexión | `c[0-9]{1,19}` |
| `ipCliente` | Dirección del cliente | `[0-9A-Fa-f.:%]{1,64}` |

- Un archivo de estado de más de 64 KiB (`MAX_OCTETOS_ARCHIVO`) no se lee: es corrupto. Evita cargar en memoria un archivo arbitrario.
- Ningún campo se «arregla»: un archivo que no cumple es corrupto.
- Observación: `destinatario.<n>.entrega` se escribe, pero `leer` no lo carga ni lo valida. Hoy es informativo; F6 tendrá que leerlo.

### 4.3 Identificador

- 20 caracteres de `[0-9A-Z]` (`IdCola.ALFABETO`), generados con `SecureRandom`. Unos 103 bits.
- **Por qué solo mayúsculas:** NTFS (Windows) no distingue mayúsculas de minúsculas por defecto. `abc…` y `ABC…` serían el mismo archivo. Con un solo tipo de letra, dos identificadores distintos son siempre dos archivos distintos en los dos sistemas.
- **Compatibilidad:** cabe en el contrato actual del backend, `[0-9A-Za-z]{6,20}` (`../07_INTEGRACIONES/ARCHIVOS/06_ORDENES_Y_CONTENIDO_DE_CORREO.md`; también un CHECK de V8). F2 no se conecta con el backend.
- **Unicidad:** `abrir` repite la generación mientras el identificador esté en `enCurso` o `existe(id)` encuentre alguno de sus archivos en `tmp/`, `mensajes/`, `estado/`, `corruptos/` o `huerfanos/`.
- **Nunca procede del cliente:** es la única parte variable del nombre de los archivos (§11).

### 4.4 Estados

- `EstadoMensaje` tiene un solo valor en F2: `ACEPTADO`. Significa «aceptado de forma durable y todavía sin decisión de política».
- Ningún valor significa «entregado»: la entrega es F6.
- Cada destinatario tiene `destinatario.<n>.entrega=PENDIENTE`.
- Los estados de la propuesta (`RETENIDO`, `PENDIENTE_ENTREGA`, `DIFERIDO`, `ENTREGADO` y `FALLIDO`, en `03_FLUJOS_COMPLETOS.md` §3) siguen **PROPUESTOS**.

### 4.5 Invariantes de persistencia

1. **I1.** Un archivo de `tmp/` nunca está aceptado. La recuperación lo borra sin mirarlo.
2. **I2.** Un `estado/<id>.properties` se publica **solo** después de que `mensajes/<id>.eml` esté publicado y sincronizado. Si aparece un estado sin contenido, algo externo intervino: es corrupto.
3. **I3.** Un `mensajes/<id>.eml` sin estado **nunca recibió 250**: es huérfano.
4. **I4.** Un par válido (estado legible, tamaño y huella iguales) es un mensaje **aceptado**, aunque el cliente no recibiera el `250` (§9).
5. **I5.** La cola nunca borra un mensaje aceptado. `deshacer` solo borra lo de un intento que todavía no ha devuelto `250`.
6. **I6.** El contenido no se modifica después de publicarse.

### 4.6 Orden de compromiso y punto de aceptación

`BorradorDurable.confirmar(octetos, sha256)`:

| Paso | Operación | Si falla |
|---|---|---|
| 1 | `salida.flush()`: lo que quedaba en el búfer de la JVM pasa al canal | `deshacer`, 451 |
| 2 | `canal.size() != octetos` → `IOException` | `deshacer`, 451 |
| 3 | `fs.forzar(canal)`: `fsync` de `tmp/<id>.eml` | `deshacer`, 451 (`F2-FAL-02`) |
| 4 | `canal.close()` | `deshacer`, 451 |
| 5 | `fs.crear(tmp/<id>.properties)`, escritura entera y `fs.forzar` | `deshacer`, 451 (`F2-FAL-03` y `04`) |
| 6 | `fs.mover(tmp/<id>.eml, mensajes/<id>.eml)` | `deshacer`, 451 (`F2-FAL-05`) |
| 7 | `fs.sincronizarDirectorio(mensajes)` | `deshacer` retira el contenido publicado, 451 (`F2-FAL-06`) |
| 8 | `fs.mover(tmp/<id>.properties, estado/<id>.properties)`: **punto de aceptación** | `deshacer` retira el contenido, 451 (`F2-FAL-07`) |
| 9 | `fs.sincronizarDirectorio(estado)`: el punto de aceptación es durable | `deshacer` retira estado y contenido, 451 (`F2-FAL-08`) |
| 10 | Suma `aceptados` y `octetos` bajo `synchronized` | — |
| 11 | Devuelve `250 2.0.0 OK queued as <id>` | — |

- El **punto de aceptación** es el paso 8, y queda durable con el paso 9. Solo después del paso 9 existe un `250`.
- Si el paso 9 falla, el estado ya está publicado. `deshacer` lo borra, porque el cliente no recibió `250`. Si ese borrado no llega al disco antes de una caída, la recuperación verá un par válido y lo dará por aceptado: **duplicado, nunca pérdida** (§9).
- `deshacer` borra primero el estado y después el contenido. Así nunca deja un estado sin su contenido (I2).

---

## 5. Garantías y limitaciones del sistema de archivos

### 5.1 Las capas de una escritura

| Capa | Dónde están los datos | Quién los ve | ¿Sobreviven a matar el proceso? | ¿Sobreviven a un corte de energía? |
|---|---|---|---|---|
| Memoria de la JVM | `BufferedOutputStream` (64 KiB) | Solo el proceso | No | No |
| *Page cache* del núcleo | Tras `write` del canal (o `flush` del búfer) | Todos los procesos | **Sí** | No |
| Dispositivo | Tras `fsync` (`FileChannel.force(true)`) | — | Sí | Sí, si el hardware no miente (§5.5) |
| Nombre en el directorio | Tras `rename` y `fsync` del directorio | — | Sí desde el `rename` | Solo tras el `fsync` del directorio |

Consecuencias:
- **Cerrar un archivo NO es `fsync`.** `close()` libera el descriptor; los datos pueden seguir en la *page cache*.
- **`ATOMIC_MOVE` solo da atomicidad**, no durabilidad: el nombre nuevo puede perderse en un corte si no se sincroniza el directorio.
- **`force()` solo da durabilidad del archivo**, no de su nombre.
- Hacen falta las dos cosas, en ese orden: `fsync` del archivo **antes** del `rename` (para que el nombre nunca apunte a un contenido incompleto) y `fsync` del directorio **después** (para que el nombre persista).

### 5.2 Ubuntu con ext4 y `data=ordered`

- En ext4, el modo por defecto es `data=ordered`: el núcleo escribe los bloques de datos de un archivo **antes** de confirmar en el diario los metadatos que los referencian.
- Aun así se hace `fsync` del archivo y del directorio, por cuatro razones:
  1. `data=ordered` ordena, pero **no adelanta**: sin `fsync`, el diario se confirma cuando le toca (cada 5 s por defecto). Un `250` dentro de esa ventana se perdería.
  2. Con la asignación diferida (*delalloc*) de ext4, los bloques ni siquiera están asignados hasta el volcado. La heurística `auto_da_alloc` solo protege el reemplazo de un archivo existente por `rename`; aquí el destino nunca existe, así que no aplica (comportamiento según la documentación del núcleo, `ext4.rst`; la versión de la laptop está **POR VERIFICAR**).
  3. El modo de montaje puede ser otro (`data=writeback`) o el sistema de archivos otro (XFS, btrfs). POSIX solo garantiza la durabilidad con `fsync`.
  4. Un error de `fsync` en Linux puede marcar las páginas como limpias, así que reintentar el `fsync` puede «tener éxito» sin haber escrito. F2 **no reintenta**: ante cualquier fallo, `deshacer` y 451.
- **PENDIENTE DE VALIDACIÓN UBUNTU:** que `sincronizarDirectorio` funcione (abrir un directorio como `FileChannel` de lectura y hacer `force(true)`) y que el registro **no** muestre el aviso «esta plataforma no permite sincronizar directorios».

### 5.3 Windows

- `FileChannel.force(true)` sí hace algo (el JDK llama a `FlushFileBuffers`).
- `SistemaArchivos.Real.sincronizarDirectorio` **no hace nada** en Windows: Java no puede abrir un directorio como `FileChannel` allí. NTFS registra los renombrados en su diario, pero esa garantía **no** la comprueba el programa.
- `sincronizaDirectorios()` devuelve `false` y `recuperar` registra el aviso: «la durabilidad del renombrado no queda garantizada por el programa (solo laboratorio)».
- **Conclusión:** las 98 pruebas de Windows prueban la **lógica** del compromiso y de la recuperación, con fallos inyectados por `PruebasCola.Falla`. **No** prueban la durabilidad física.

### 5.4 Matar el proceso frente a cortar la energía

| Evento | Qué se pierde | Probado |
|---|---|---|
| Matar el proceso (`kill -9`, `TerminateProcess`, `destroyForcibly`) | Solo la memoria de la JVM. Lo que está en la *page cache* sobrevive | `F2-PRO-01` en Windows; SIGKILL en Ubuntu **PENDIENTE** |
| Corte de energía o pánico del núcleo | La *page cache* entera; solo sobrevive lo sincronizado | **NO EJECUTADO**: no se reinicia el equipo |

`F2-PRO-01` demuestra que la cola no depende del *shutdown hook*. **No** demuestra la durabilidad frente a un corte, porque tras matar el proceso la *page cache* sigue intacta.

### 5.5 El hardware puede mentir

- `fsync` pide al disco que vacíe su caché de escritura. Un disco o un controlador con caché **volátil** que ignore esa orden, o que confirme antes de escribir, rompe la garantía, y ningún programa puede detectarlo.
- En una máquina virtual, el hipervisor también puede ignorar la orden según su configuración de caché.
- La laptop Ubuntu y su disco: **POR VERIFICAR** (modelo, caché de escritura y protección ante cortes).

---

## 6. Recuperación al arrancar

`ColaDurable.abrir` crea la estructura, toma el cerrojo y llama a `recuperar()` desde el constructor. El resultado queda en `recuperacion()` como `Recuperacion(validos, temporalesBorrados, corruptos, huerfanos, ignorados)`.

Pasos de `recuperar()`:
1. **`tmp/`:** borra cada archivo regular o enlace simbólico (I1) y cuenta `temporalesBorrados`. Lo demás (un subdirectorio) lo cuenta en `ignorados` y no lo toca.
2. **`estado/`:** por cada entrada:
   - si el nombre no es exactamente `<id>.properties` con un `id` válido, `ignorados++` y no se toca (por ejemplo, `notas.txt`);
   - si no, anota el `id` y llama a `verificar(id)`.
3. **`verificar(id)`** devuelve el tamaño si el par es coherente y -1 si no. Es coherente si:
   - el estado y el contenido son archivos regulares (sin seguir enlaces);
   - el estado no pasa de 64 KiB;
   - `Metadatos.leer` lo acepta;
   - el tamaño del contenido es igual a `octetos`;
   - la SHA-256 del contenido es igual a `sha256`.

   Cualquier `IOException` también da -1.
4. Los coherentes suman a `aceptados` y `octetos`. Los incoherentes se apartan a `corruptos/` con `apartar(id, corruptos)`, que mueve el estado y el contenido si existen.
5. **`mensajes/`:** cada `<id>.eml` válido cuyo `id` no tenía estado se aparta a `huerfanos/` (I3). Un nombre no válido cuenta en `ignorados`.
6. El tamaño de lo que hay en `corruptos/` y `huerfanos/` **cuenta en la cuota** (`octetos`): ocupa disco, aunque no sean mensajes aceptados.
7. Sincroniza los 5 directorios.
8. Registra `cola: recuperacion validos=… temporales_borrados=… corruptos=… huerfanos=… ignorados=…`. Si hay corruptos, huérfanos o ignorados, añade un aviso: «revisarlos a mano (nunca se borran solos)».
9. Si la plataforma no sincroniza directorios, añade el aviso de §5.3.

Detalles de `apartar`:
- usa `fs.mover`, así que tampoco reemplaza;
- si el nombre ya existe en el destino, añade `.<System.nanoTime()>`;
- registra «mensaje `<id>` apartado a `corruptos/`» (o `huerfanos/`), sin direcciones.

Lo que la recuperación **no** hace:
- no borra nada fuera de `tmp/`;
- no «repara» un estado;
- no vuelve a meter en la cola lo apartado: eso es manual.

---

## 7. Cuotas

`ColaDurable.abrir(Sobre, String, String)` comprueba, en este orden:

| # | Condición para seguir | Dónde | Si no se cumple |
|---|---|---|---|
| 1 | La cola no está cerrada | `synchronized` | `IOException("cola cerrada")` → `451 4.3.0` |
| 2 | `aceptados + enCurso < maxMensajes` | `synchronized` | `SinEspacio("maximo de mensajes en cola")` → `452 4.3.1` |
| 3 | `octetos + (enCurso + 1) × maxOctetosMensaje ≤ maxOctetos` | `synchronized` | `SinEspacio("cuota de octetos de la cola")` → `452 4.3.1` |
| 4 | `espacioUtil(base) ≥ minLibre + maxOctetosMensaje` | **Fuera** del bloque | `SinEspacio("espacio libre insuficiente en el disco")` → `452 4.3.1` |

- Todo esto ocurre **antes** del `354`. Un cliente sin sitio recibe `452 4.3.1 Insufficient system storage` y no envía el contenido en balde. La sesión sigue en LISTO (`F2-LIM-01`: `NOOP` responde 250).
- `452` es transitorio: el remitente conserva el mensaje y reintenta.
- Valores predeterminados de `Configuracion`: 1000 mensajes, 256 MiB y 64 MiB libres siempre.
- **Limitación (código):** la comprobación 4 mira el espacio libre real, pero no descuenta las reservas de las demás recepciones en curso. Con N recepciones a la vez, solo asegura sitio para una por encima de `minLibre`. Las comprobaciones 2 y 3 sí cuentan todas las recepciones.
- **Observación (código):** tras un `250`, el mensaje cuenta en `aceptados` y su reserva sigue en `enCurso` hasta que `SesionSmtp.data` cierra el borrador, justo después de responder. Durante ese instante el mensaje cuenta dos veces: la cuota es más estricta, nunca más laxa.

---

## 8. Concurrencia

- Cada sesión vive en su hilo virtual (`ServidorSmtp`). Todas comparten **una** `ColaDurable`.
- **Bajo `synchronized (this)`:** `cerrada`, `aceptados`, `octetos` y `enCurso` (un `HashSet` de identificadores en recepción).
- **Fuera del bloque, en paralelo:** la escritura del contenido, el `fsync` y los renombrados. Cada borrador escribe solo sus archivos, cuyos nombres llevan su identificador único.
- **Entre procesos:** el cerrojo `cola.lock`.

```mermaid
flowchart TB
  subgraph PROC["Un proceso java, con cerrojo en cola.lock"]
    S1["Sesión c1, hilo virtual"]
    S2["Sesión c2, hilo virtual"]
    subgraph SYNC["synchronized en ColaDurable"]
      CNT["aceptados, octetos, cerrada"]
      EC["enCurso, conjunto de ids reservados"]
    end
    B1["BorradorDurable id A"]
    B2["BorradorDurable id B"]
  end
  P2["Segundo proceso"]
  LOCK[("cola.lock")]
  S1 -- "abrir: comprueba cuotas y reserva A" --> SYNC
  S2 -- "abrir: comprueba cuotas y reserva B" --> SYNC
  S1 --> B1
  S2 --> B2
  B1 -- "escribe tmp/A, fsync y rename, sin cerrojo" --> FS[("Sistema de archivos")]
  B2 -- "escribe tmp/B, fsync y rename, sin cerrojo" --> FS
  B1 -- "confirmar: suma contadores" --> SYNC
  B1 -- "close: liberar A" --> SYNC
  PROC -- "tryLock concedido" --> LOCK
  P2 -- "tryLock devuelve null: código de salida 3" --> LOCK
```

Prueba: `F2-CON-01` (4 sesiones × 5 mensajes: 20 identificadores distintos y 20 pares válidos al reabrir) y `F2-ID-01` (4 hilos × 5000 identificadores sin colisión).

---

## 9. Garantías SMTP

| Situación | Qué responde el servidor | Qué queda en la cola | Resultado para el remitente |
|---|---|---|---|
| Cola llena o sin espacio | `452 4.3.1` antes del `354` | Nada | Reintenta más tarde |
| Fallo al abrir el borrador (por ejemplo, `crear` falla) | `451 4.3.0` antes del `354` (`F2-FAL-01`, `I-ACE-01`) | Nada | Reintenta |
| Contenido con defecto (tamaño, CR/LF suelto, línea larga, 8 bits, NUL) | `552` o `550 5.6.0` tras el contenido | Nada (`close` → `deshacer`) | Rebote permanente |
| El disco falla al escribir durante DATA | `451 4.3.0` tras leer hasta el punto final (`FALLO_DESTINO`) | Nada | Reintenta |
| Fallo en el compromiso antes del paso 9 | `451 4.3.0` | Nada: `deshacer` lo retira (`F2-FAL-02` a `08`) | Reintenta |
| El cliente se desconecta durante DATA | Nada | Nada (`F2-ACE-02`) | Reintenta |
| Compromiso completo | `250 2.0.0 OK queued as <id>` | Un par válido | Borra el mensaje de su cola |
| Compromiso completo y el `250` no llega (ACK perdido) | El `250` se escribe en un socket roto o nadie lo lee | Un par válido (`F2-ACK-01`) | Reintenta: **duplicado** |
| Caída del proceso o corte durante el compromiso (resultado incierto) | Ninguna | Al reiniciar: un par completo y coherente es **aceptado**; uno incompleto, temporal, corrupto o huérfano, no | Reintenta: posible **duplicado**, nunca pérdida |

Reglas:
- **Nunca `250` sin compromiso.** `SesionSmtp.confiar` además trata como fallo un `250` sin identificador de cola (`I-ACE-04`) y una aceptación que confirma con `4xx` no se trata como aceptada (`F2-REG-02`).
- **No** se promete «exactamente una vez» ni hay deduplicación por huella (§3.18).
- Si falla la escritura del `250` en el socket, el mensaje ya es durable. Lo dice el comentario de `SesionSmtp.data`: «el cliente reintentará y habrá un duplicado, no una pérdida».

---

## 10. Apagado

Relación con `12_APAGADO_Y_REGISTRO_F1.md`:
- El *shutdown hook* de `Principal` ahora cierra **el servidor y después la cola** (`servidor.close()` y `colaFinal.close()`, si existe).
- `ServidorSmtp.close()` cierra los sockets. Una sesión en mitad de DATA recibe una `IOException`, sale del `try (borrador)` y el borrador se descarta. Una sesión en mitad de `confirmar` sigue hasta terminar o hasta que la JVM se detenga.
- `ColaDurable.close()` solo marca la cola como cerrada y suelta el cerrojo. Los borradores abiertos ya no pueden reservar (`abrir` lanza «cola cerrada»), pero un compromiso en curso no se interrumpe.
- **La durabilidad no depende del *hook*.** `F2-PRO-01` lanza el servidor real en otra JVM, envía un mensaje, recibe el `250` y mata el proceso con `destroyForcibly()` (`TerminateProcess` en Windows; SIGKILL en Linux), que no ejecuta *hooks*. Al reabrir la cola, el mensaje es válido y el contenido es idéntico.
- La línea `servidor detenido` del registro **no** se usa como prueba de nada: puede faltar por la carrera de `java.util.logging` descrita en `12` §5.6.

---

## 11. Seguridad

- **Rutas:**
  - los identificadores los genera el servidor; `IdCola.valido` comprueba `[0-9A-Z]{20}` antes de usar uno como nombre;
  - los nombres leídos de los directorios pasan por `idDe`, que exige exactamente `<id><extensión>`; cualquier otro nombre se ignora;
  - la ruta de la cola la indica el operador (`--directorio-cola`), nunca un cliente SMTP; `Configuracion.ruta` rechaza un valor vacío o con caracteres de control.
- **Enlaces simbólicos:**
  - un subdirectorio enlazado (`tmp`, `mensajes`, `estado`, `corruptos` o `huerfanos`) impide arrancar: «la cola contiene un enlace simbolico»;
  - un archivo donde se esperaba un directorio también impide arrancar;
  - los archivos se examinan con `NOFOLLOW_LINKS`; `CREATE_NEW` no sigue un enlace ya existente;
  - un estado enlazado se trata como corrupto y se mueve el enlace, no su destino.

  Prueba: `F2-RUT-01`, **OMITIDA en Windows**; PENDIENTE DE VALIDACIÓN UBUNTU.
- **Permisos:** 0700 en la base y en los subdirectorios, 0600 en los archivos, solo en POSIX. En Windows se heredan las ACL del padre.
- **Contenido:** el octeto NUL se rechaza **antes** de aceptar (`550 5.6.0 NUL octet not allowed in message`), porque muchos programas cortan las cadenas en NUL (RFC 5322 §3.5 y §4.1). Así ningún mensaje con NUL llega a la cola.
- **Registro:** solo el identificador de conexión, el de cola, los octetos, la huella, el defecto y los 3 dígitos de la respuesta. **Nunca** direcciones ni contenido. Los motivos de `SinEspacio` son textos fijos.
- **Datos en reposo:** el estado guarda las direcciones y el contenido es el correo. No se cifran; la protección es de permisos (POSIX). Cifrado en reposo: no propuesto en F2.

---

## 12. Contraste con DP-SMTP-03 y ajustes

`07_PROPUESTA_DECISIONES_DP_SMTP.md` §3 proponía:

| Propuesta DP-SMTP-03 | Implementación F2 | Estado |
|---|---|---|
| `tmp/`, `mensajes/<id>.eml`, `estado/<id>.json` | `tmp/`, `mensajes/<id>.eml`, `estado/<id>.properties` | Ajuste (a) |
| `outbox/`, `ordenes/resueltas.json`, `politicas/cache.json` | No existen | Ajuste (c) |
| Cuerpo en `tmp/` con `fsync` y SHA-256 en *streaming* | Igual | Cumplido |
| Estado con huella, tamaño, sobre y destinatarios con estado, con `fsync` | Igual, sin «política aplicada» (no hay políticas hasta F4) | Cumplido para F2 |
| Orden: `rename` del cuerpo, `rename` del estado, `fsync` de ambos directorios, `250` | `rename` del cuerpo y `fsync` de `mensajes/`; `rename` del estado y `fsync` de `estado/`; `250` | **Más estricto**: cada `fsync` va justo después de su `rename`, así el estado nunca se hace durable antes que el contenido |
| Estado sin cuerpo: corrupto y alerta | Igual (`corruptos/` y aviso en el registro) | Cumplido |
| Cuerpo sin estado: no aceptado, **se borra** | Se aparta a `huerfanos/` | Ajuste (b) |
| Huella distinta: corrupto, no se entrega | Igual | Cumplido |
| Cuerpo inmutable; cabeceras antes del compromiso o en la entrega | Inmutable; sin cabeceras | Ajuste (d) |
| Un solo escritor; con un proceso no hace falta `flock` | Un solo proceso garantizado con `FileChannel.tryLock` | Ajuste (e) |

Ajustes justificados:
- **(a) `Properties` en vez de JSON.** El JDK no trae un analizador JSON y DP-SMTP-03 se autorizó sin dependencias. `Properties` es del JDK, es texto legible y se valida campo a campo.
- **(b) Los huérfanos se apartan, no se borran.** Por prudencia: un huérfano nunca recibió `250`, así que borrarlo sería correcto según la RFC, pero conservarlo permite investigar por qué existe (por ejemplo, una caída entre los pasos 7 y 8). Ocupa cuota hasta que se revise.
- **(c) `outbox/`, `ordenes/` y `politicas/cache` quedan para F5**, cuando exista la integración con IncideSec. Crearlos ahora sería «configuración para después».
- **(d) La cabecera `Received` no se añade al contenido en F2.** Los datos de traza (HELO, IP, sesión e instante) quedan en el estado y se añadirán en la entrega (F6). Así el contenido guardado es exactamente lo recibido y la huella se calcula sobre eso. **DECISIÓN F2 pendiente de revisión**: la RFC 5321 §4.4 exige que el servidor que **acepta** añada `Received`; añadirla en la entrega retrasa ese deber, pero no lo elimina. Hay que confirmarlo antes de F6.
- **(e) Un solo proceso por cola mediante `FileChannel.tryLock`** sobre `cola.lock`, en vez de un `flock` externo. La garantía viaja con el programa y no depende de cómo se lance (systemd, a mano o en las pruebas).

---

## 13. Diagramas

### 13.1 Componentes de F2

```mermaid
flowchart LR
  C["Cliente SMTP"] -- "TCP 127.0.0.1" --> SRV["ServidorSmtp"]
  SRV --> SES["SesionSmtp"]
  SES --> LD["LectorDatos, streaming y SHA-256"]
  SES -- "abrir, confirmar, close" --> ACE["interfaz Aceptacion"]
  ACE -. "sin directorio de cola" .-> F1["SIN_PERSISTENCIA_F1, siempre 451"]
  ACE -. "con directorio de cola" .-> COLA["ColaDurable"]
  COLA --> BD["BorradorDurable"]
  COLA --> ID["IdCola"]
  BD --> MD["Metadatos"]
  COLA --> FSI["SistemaArchivos"]
  BD --> FSI
  FSI --> REAL["SistemaArchivos.Real"]
  REAL --> DISCO[("tmp, mensajes, estado, corruptos, huerfanos, cola.lock")]
  PRIN["Principal"] -- "abrir cola y crear servidor" --> COLA
  PRIN --> SRV
```

### 13.2 Clases

```mermaid
classDiagram
  class Aceptacion {
    <<interface>>
    +abrir(Sobre, String, String) Borrador
    +RESPUESTA_F1 String
    +SIN_PERSISTENCIA_F1 Aceptacion
  }
  class Borrador {
    <<interface>>
    +salida() OutputStream
    +confirmar(long, String) Respuesta
    +close()
  }
  class Respuesta {
    <<record>>
    +linea String
    +idCola String
  }
  class SinEspacio {
    +SinEspacio(String)
  }
  class ColaDurable {
    +abrir(Path, Limites, SistemaArchivos)$ ColaDurable
    +abrir(Sobre, String, String) Borrador
    +recuperacion() Recuperacion
    +aceptados() int
    +octetos() long
    +enCurso() int
    +directorio() Path
    +close()
    -recuperar() Recuperacion
    -verificar(String) long
    -apartar(String, Path)
  }
  class BorradorDurable {
    +salida() OutputStream
    +confirmar(long, String) Respuesta
    +close()
    -deshacer()
  }
  class Limites {
    <<record>>
    +maxMensajes int
    +maxOctetos long
    +minLibre long
    +maxOctetosMensaje int
  }
  class Recuperacion {
    <<record>>
    +validos int
    +temporalesBorrados int
    +corruptos int
    +huerfanos int
    +ignorados int
  }
  class Metadatos {
    <<record>>
    +serializar() bytes
    +leer(bytes, String, long)$ Metadatos
  }
  class IdCola {
    +nuevo() String
    +valido(String)$ boolean
  }
  class EstadoMensaje {
    <<enumeration>>
    ACEPTADO
  }
  class SistemaArchivos {
    <<interface>>
    +crear(Path) FileChannel
    +forzar(FileChannel)
    +mover(Path, Path)
    +sincronizarDirectorio(Path)
    +espacioUtil(Path) long
    +sincronizaDirectorios() boolean
  }
  class Real
  class LectorDatos {
    +leer(LectorLineas, int)$ Mensaje
    +leer(LectorLineas, int, OutputStream)$ Mensaje
  }
  class SesionSmtp {
    -data(String)
    -confiar(Borrador, Mensaje) Respuesta
    -rechazo(String)$ Respuesta
  }
  Aceptacion <|.. ColaDurable
  Borrador <|.. BorradorDurable
  Aceptacion ..> Borrador
  Borrador ..> Respuesta
  Aceptacion ..> SinEspacio
  ColaDurable *-- BorradorDurable
  ColaDurable --> Limites
  ColaDurable --> Recuperacion
  ColaDurable --> IdCola
  ColaDurable --> SistemaArchivos
  BorradorDurable --> Metadatos
  Metadatos --> EstadoMensaje
  SistemaArchivos <|.. Real
  SesionSmtp --> Aceptacion
  SesionSmtp --> LectorDatos
```

### 13.3 Secuencia de DATA con persistencia

```mermaid
sequenceDiagram
  participant C as Cliente
  participant S as SesionSmtp.data
  participant Q as ColaDurable
  participant B as BorradorDurable
  participant L as LectorDatos.leer
  participant F as SistemaArchivos
  C->>S: DATA
  S->>Q: abrir con Sobre, sesion e IP
  Q->>Q: synchronized, cuotas y reserva del id
  Q->>F: espacioUtil
  alt sin sitio
    Q-->>S: SinEspacio
    S-->>C: 452 4.3.1 Insufficient system storage
  else hay sitio
    Q->>B: new BorradorDurable
    B->>F: crear tmp/id.eml con CREATE_NEW y 0600
    Q-->>S: Borrador
    S-->>C: 354 End data
    C->>S: líneas y CRLF.CRLF
    S->>L: leer con borrador.salida
    L->>B: write de cada línea sin dot-stuffing
    L-->>S: Mensaje con octetos, sha256 y defecto
    alt defecto
      S-->>C: 552 o 550 5.6.0 o 451 si FALLO_DESTINO
    else sin defecto
      S->>B: confirmar con octetos y sha256
      B->>F: flush, size, forzar y close del contenido
      B->>F: crear, escribir y forzar tmp/id.properties
      B->>F: mover contenido a mensajes y sincronizar mensajes
      B->>F: mover estado a estado, punto de aceptación
      B->>F: sincronizar estado
      B-->>S: 250 2.0.0 OK queued as id
      S-->>C: 250 2.0.0 OK queued as id
    end
    S->>B: close al salir del try
    B->>Q: liberar id, y deshacer si no se confirmó
  end
```

### 13.4 Estados de los archivos de un mensaje

```mermaid
stateDiagram-v2
  [*] --> EnTmp: abrir crea tmp/id.eml
  EnTmp --> Descartado: defecto, desconexión o fallo antes del paso 6
  EnTmp --> ContenidoPublicado: mover a mensajes y sincronizar
  ContenidoPublicado --> Descartado: fallo en los pasos 7 u 8, deshacer
  ContenidoPublicado --> EstadoPublicado: mover el estado a estado
  EstadoPublicado --> Descartado: fallo del fsync de estado, deshacer
  EstadoPublicado --> Aceptado: fsync de estado y respuesta 250
  ContenidoPublicado --> Huerfano: caída antes de publicar el estado
  EnTmp --> BorradoAlArrancar: caída, la recuperación borra tmp
  Aceptado --> Corrupto: al arrancar, huella o tamaño distintos
  EstadoPublicado --> Aceptado: caída tras el rename, par coherente al arrancar
  Descartado --> [*]
  BorradoAlArrancar --> [*]
  Aceptado --> [*]: queda en la cola hasta F6
  Corrupto --> [*]: revisión manual
  Huerfano --> [*]: revisión manual
```

### 13.5 Árbol de decisión de la recuperación

```mermaid
flowchart TD
  A["Entrada de un directorio"] --> B{"¿En tmp?"}
  B -- "sí, archivo o enlace" --> B1["Borrar: nunca aceptado"]
  B -- "sí, otra cosa" --> B2["Ignorar y contar"]
  B -- no --> C{"¿En estado?"}
  C -- sí --> D{"¿Nombre id.properties válido?"}
  D -- no --> D1["Ignorar, por ejemplo notas.txt"]
  D -- sí --> E{"¿Estado y contenido regulares, estado hasta 64 KiB?"}
  E -- no --> X["Apartar el par a corruptos"]
  E -- sí --> F{"¿Metadatos.leer lo acepta?"}
  F -- no --> X
  F -- sí --> G{"¿Tamaño y SHA-256 iguales?"}
  G -- no --> X
  G -- sí --> OK["Aceptado: suma a aceptados y octetos"]
  C -- no --> H{"¿En mensajes con nombre id.eml válido?"}
  H -- no --> H1["Ignorar y contar"]
  H -- sí --> I{"¿Tenía estado?"}
  I -- sí --> I1["Ya tratado con su estado"]
  I -- no --> HU["Apartar a huerfanos"]
```

### 13.6 Errores del compromiso

```mermaid
flowchart TD
  P1["1 a 4: flush, tamaño, fsync y cierre del contenido"] -- falla --> D1["Borrar tmp/id.eml y tmp/id.properties"]
  P5["5: crear, escribir y fsync del estado en tmp"] -- falla --> D1
  P6["6: mover el contenido a mensajes"] -- falla --> D1
  P7["7: sincronizar mensajes"] -- falla --> D2["Borrar mensajes/id.eml, sincronizar mensajes y borrar tmp"]
  P8["8: mover el estado a estado"] -- falla --> D2
  P9["9: sincronizar estado"] -- falla --> D3["Borrar estado/id.properties y sincronizar estado, después lo de D2"]
  D1 --> R["451 4.3.0 Temporary failure, la sesión sigue"]
  D2 --> R
  D3 --> R
  P9 -- "sin fallo" --> OK["250 2.0.0 OK queued as id"]
```

Si un borrado de `deshacer` falla, se registra «la recuperacion lo apartara» y la respuesta sigue siendo 451. Al arrancar, lo que haya quedado se trata según §6.

---

## 14. Pruebas de F2

Fuente: `smtp/src/test/java/com/incidesec/smtp/PruebasCola.java` en `730c414` (29 pruebas), más 2 nuevas en `PruebasIntegracion.java`. Resultado real en Windows el 2026-11-25 (`mvn -B -ntp verify`): todas OK salvo `F2-RUT-01`, OMITIDA. En Ubuntu: **NO EJECUTADAS**.

Todas usan directorios temporales propios (`enTemporal`) y datos ficticios; ninguna toca otra cola. `Falla` es un `SistemaArchivos` real que lanza una `IOException` en la n-ésima llamada de una operación. La recuperación al abrir ya hace 5 llamadas a `sincronizar`, por eso los fallos de sincronización se inyectan en las llamadas 6 y 7.

| Prueba (nombre real) | Amenaza o riesgo | Precondición | Acción | Resultado esperado | Windows | Limitación |
|---|---|---|---|---|---|---|
| `F2-ID-01 identificadores de 20 [0-9A-Z], validos para el backend y sin colision en 4 hilos x 5000` | Colisión de nombres; identificador fuera del contrato; ruta inyectada | Un `IdCola` | 4 hilos generan 5000 cada uno; se validan 7 cadenas malas y `null` | 20 000 distintos, todos válidos y dentro de `[0-9A-Za-z]{6,20}`; los malos (incluidos `../../etc/passwd` y minúsculas) se rechazan | OK | Estadística: no prueba la imposibilidad de colisión, que cubre `existe` |
| `F2-MET-01 metadatos: ida y vuelta exacta en formato Properties ASCII` | Pérdida de datos al serializar | `ejemplo(id)` | `serializar` y `leer` | Todos los octetos < 0x80; el record leído es igual al original | OK | Un solo ejemplo, sin caracteres no ASCII |
| `F2-MET-02 metadatos manipulados o incoherentes se rechazan` | Estado manipulado en disco | Un estado válido | 10 variantes (id ajeno, estado inventado, formato, huella, tamaños, sin destinatarios, destinatario con ruta, `\u` roto, fecha) y un archivo de 64 KiB + 1 | Cada una lanza `IOException` | OK | No cubre `helo`, `sesion` ni `ipCliente` manipulados |
| `F2-DAT-01 NUL en el contenido: defecto OCTETO_NUL; TAB y 7 bits siguen aceptados` | NUL que corta cadenas en otros programas | — | `leer` en memoria de `a\0b` y de `a\tb` | `OCTETO_NUL` y `NINGUNO` | OK | Unitaria, sin red |
| `F2-DAT-02 el destino falla a mitad de DATA: FALLO_DESTINO y se lee hasta el punto final` | Desincronización con el cliente si el disco falla | Un `OutputStream` que siempre falla | `leer` de dos líneas, el punto y `NOOP` | `FALLO_DESTINO`; la siguiente línea leída es `NOOP` | OK | Unitaria |
| `F2-DAT-03 streaming: la SHA-256 se calcula sobre lo escrito, sin dot-stuffing` | Huella distinta de lo guardado | Un búfer como destino | `leer` con una línea `..linea` | `contenido` es `null`; el destino es `CONTENIDO`; la huella coincide con la del destino | OK | — |
| `F2-ACE-01 aceptacion durable: 250 con id, contenido exacto, huella y sobre en estado/` | `250` sin persistencia; contenido o sobre alterados | Cola vacía con `SistemaArchivos.REAL` | Un mensaje por TCP y QUIT | `250 … queued as <id>`; `.eml` igual a `CONTENIDO`; estado con huella, tamaño, destinatario, remitente, HELO y `ACEPTADO`; `tmp/` vacío; 1 aceptado y 0 en curso | OK | La durabilidad física no se comprueba (§5.3) |
| `F2-ACE-02 NUL, CR suelto y desconexion a mitad de DATA: nada queda en la cola` | Restos de intentos rechazados | Cola vacía | NUL (550), CR suelto (550) y corte a mitad de DATA | 0 aceptados, 0 en curso; `tmp/`, `mensajes/` y `estado/` vacíos | OK | Espera activa de hasta 2 s a que se libere la reserva |
| `F2-FAL-01 no se puede crear el borrador: 451 antes del 354` | Fallo de disco al empezar | `Falla("crear", 1)` | DATA | `451 4.3.0` en lugar de `354`; 0 en curso; sin rastro | OK | — |
| `F2-FAL-02 falla el fsync del contenido: 451 y sin rastro` | `fsync` fallido | `Falla("forzar", 1)` | Mensaje completo | 451, `NOOP` 250, 0 aceptados, sin rastro | OK | Fallo simulado, no real |
| `F2-FAL-03 falla la escritura del estado: 451 y sin rastro` | No se puede crear el estado | `Falla("crear", 2)` | Mensaje completo | Igual que FAL-02 | OK | Fallo simulado |
| `F2-FAL-04 falla el fsync del estado: 451 y sin rastro` | `fsync` del estado fallido | `Falla("forzar", 2)` | Mensaje completo | Igual que FAL-02 | OK | Fallo simulado |
| `F2-FAL-05 falla la publicacion del contenido: 451 y sin rastro` | Renombrado fallido | `Falla("mover", 1)` | Mensaje completo | Igual que FAL-02 | OK | Fallo simulado |
| `F2-FAL-06 falla la sincronizacion de mensajes/: 451 y sin rastro` | `fsync` de directorio fallido | `Falla("sincronizar", 6)` | Mensaje completo | Igual que FAL-02; el contenido publicado se retira | OK | En Windows la sincronización real no hace nada; solo se prueba la reacción |
| `F2-FAL-07 falla la publicacion del estado: 451 y el contenido publicado se retira` | Fallo en el punto de aceptación | `Falla("mover", 2)` | Mensaje completo | Igual que FAL-02 | OK | Fallo simulado |
| `F2-FAL-08 falla el fsync de estado/ tras publicarlo: 451, estado y contenido retirados` | Estado publicado pero no durable | `Falla("sincronizar", 7)` | Mensaje completo | Igual que FAL-02 | OK | No prueba la caída **durante** el borrado (duplicado posible) |
| `F2-FAL-09 el destino falla durante DATA: 451 y la sesion sigue sincronizada` | Disco lleno a mitad del contenido | Borrador cuya salida siempre falla | Dos líneas y el punto | 451, `NOOP` 250; `confirmar` no se llama | OK | Doble de prueba, sin `ColaDurable` |
| `F2-LIM-01 cola llena por numero de mensajes: 452 4.3.1 antes del 354` | Llenado de la cola | `Limites(1, 1 MiB, 0, 2048)` | Dos transacciones | La primera 250; la segunda `452 4.3.1` al DATA; `NOOP` 250; 1 aceptado | OK | — |
| `F2-LIM-02 cuota de octetos y reserva por recepcion: 452 4.3.1` | Desbordar la cuota de octetos | `Limites(100, 2060, 0, 2048)` | Dos transacciones | La segunda `452 4.3.1`; `octetos` = 39 | OK | — |
| `F2-LIM-03 espacio libre del disco por debajo del minimo: 452 4.3.1` | Disco casi lleno | `Falla` con `espacio = 1000` | DATA | `452 4.3.1`; 0 en curso | OK | Espacio simulado |
| `F2-CER-01 una segunda instancia sobre la misma cola se rechaza (cerrojo)` | Dos procesos sobre la misma cola | Una cola abierta | Abrir otra sobre el mismo directorio y, después de cerrar, reabrir | `IOException`; al cerrar, se reabre; `directorio()` es la ruta real | OK | Dentro de la misma JVM (`OverlappingFileLockException`); entre procesos no se prueba aparte |
| `F2-REC-01 recuperacion: borra tmp/, aparta incoherentes, conserva validos y no toca lo desconocido` | Estados intermedios tras una caída | 1 válido y 6 archivos preparados | Reabrir | `Recuperacion(1, 1, 3, 1, 1)`; `tmp/` vacío; `notas.txt` intacto; B en `huerfanos/`; C, D y E en `corruptos/`; los apartados cuentan en la cuota | OK | Los estados se fabrican; no salen de una caída real |
| `F2-REC-02 integridad: un contenido alterado tras aceptarse se aparta a corruptos/ al reiniciar` | Alteración del contenido en disco | Un mensaje aceptado | Cambiar `hola` por `HOLA` y reabrir | 1 corrupto, 0 aceptados; el `.eml` se conserva en `corruptos/` | OK | Mismo tamaño: lo detecta la huella |
| `F2-RUT-01 enlaces simbolicos: subdirectorio enlazado rechaza el arranque; estado enlazado es corrupto` | Escritura o lectura fuera de la cola por enlaces | Cola creada y un directorio externo | Sustituir `estado/` por un enlace; después, un estado enlazado a `secreto.txt` | `IOException` al abrir; después, 1 corrupto y `secreto.txt` intacto | **OMITIDA** (sin privilegio de enlaces) | **PENDIENTE DE VALIDACIÓN UBUNTU** |
| `F2-CON-01 cuatro sesiones concurrentes x 5 mensajes: 20 ids distintos y todos validos al reabrir` | Carreras entre sesiones | Cola vacía | 4 sesiones con 5 mensajes cada una | 20 identificadores; 20 válidos y 0 corruptos al reabrir | OK | Carga baja |
| `F2-ACK-01 el cliente cierra sin leer el 250: el mensaje queda aceptado (posible duplicado, no perdida)` | ACK perdido | Cola vacía | Enviar el mensaje y cerrar sin leer | 1 aceptado | OK | No reintenta para mostrar el duplicado |
| `F2-PRO-01 proceso real terminado a la fuerza tras el 250 (sin shutdown hook): el mensaje sobrevive` | Muerte del proceso sin apagado ordenado | `Principal` en otra JVM con `--directorio-cola`, puerto 0 | Un mensaje, `destroyForcibly()` y reabrir | 1 válido; contenido idéntico | OK | Lanza las clases compiladas, no el JAR; no simula un corte de energía |
| `F2-REG-01 regresion F1: sin --directorio-cola todo DATA valido sigue en 451 y nada se guarda` | Regresión del modo F1 | `SIN_PERSISTENCIA_F1` | Un mensaje | `Aceptacion.RESPUESTA_F1` | OK | Comprueba la respuesta; «nada se guarda» se sigue de `OutputStream.nullOutputStream()` |
| `F2-REG-02 una aceptacion que confirma con 4xx no se trata como aceptada` | Una aceptación futura que difiera (F4) | `confirmaCon` con `451 4.7.1 diferido` | Un mensaje | Se responde `451 4.7.1 diferido` | OK | Doble de prueba |
| `I-ACE-03 fallo al confirmar: 451 tras el contenido y la sesion sigue` (nueva) | Fallo de `fsync` | `confirmaCon` que lanza `IOException` | Un mensaje y `NOOP` | 451 y `NOOP` 250 | OK | Doble de prueba |
| `I-ACE-04 un 250 sin identificador de cola se trata como fallo: 451` (nueva) | Una aceptación defectuosa que diga 250 sin custodia | `confirmaCon` con `250` e `idCola` nulo | Un mensaje | `451 …` | OK | Doble de prueba |

Pruebas F1 que cambian:
- `I-ACE-01` se renombra a «fallo al abrir la aceptacion: 451 antes del 354 y la sesion sigue». Ahora el fallo ocurre al abrir el borrador, así que el `451` llega en respuesta a `DATA`, sin `354`.
- `I-CON-01` espera el banner nuevo `220 smtp.lab.invalid ESMTP IncideSec-SMTP laboratorio`.
- `PruebasSmtp` añade el estado **OMITIDA** (`PruebasSmtp.Omitida`), que no cuenta como correcta ni como fallo. El resumen pasa a `Pruebas ejecutadas: <total − omitidas>, correctas: …, fallos: …, omitidas: …`.

Recuento: 68 pruebas de F1 + 29 de `PruebasCola` + 2 nuevas de integración = 99 registradas; 98 ejecutadas y correctas, 1 omitida.

---

## 15. Pendientes y `POR_VERIFICAR`

- **PENDIENTE DE VALIDACIÓN UBUNTU:** las 99 pruebas (con `F2-RUT-01` ejecutada de verdad), la ausencia del aviso de §5.3, los permisos 0600 y 0700 con `ls -l` y `F2-PRO-01` con SIGKILL.
- **NO EJECUTADO:** un corte de energía real.
- **POR VERIFICAR:**
  - el modelo del disco de la laptop y su caché de escritura (§5.5);
  - la versión del núcleo y las opciones de montaje de ext4 (`findmnt -no OPTIONS /`) (§5.2);
  - el proveedor de `SecureRandom` en el JDK de Ubuntu (§3.11);
  - la interoperabilidad del `452 4.3.1` y del `451` **en respuesta a DATA**, antes del `354`, con clientes reales: la secuencia de RFC 5321 §4.3.2 solo enumera `503` y `554` como errores directos a DATA, aunque un cliente debe tratar todo `4yz` como transitorio (§4.2.1). Solo se probó con el cliente propio de las pruebas.
- **DECISIÓN F2 pendiente de revisión:** la cabecera `Received` (§12 d).
- **Sin prueba automática:**
  - las claves nuevas de línea de órdenes, salvo las que usa `F2-PRO-01` (`--directorio-cola` y `--min-libre-octetos`); en particular, los errores de `Configuracion.largo` y `Configuracion.ruta`;
  - el código de salida 3 de `Principal`;
  - la rama `cola cerrada` de `abrir`;
  - el registro de los fallos de `borrar` y `sincronizarSilencioso` de `deshacer`.
- **Observación (código):** `Configuracion.conCola(Path)` no tiene llamadores en `730c414`, y `LectorDatos.sha256(byte[])` tampoco.
- **Observación (código):** `Principal` solo captura `IOException` de `ColaDurable.abrir`. Una `RuntimeException` (por ejemplo, `DirectoryIteratorException` al listar) saldría de `main` sin el código 3.

---

## 16. Para la defensa

### 16.1 Explicación oral de un minuto

> «En F1 el servidor validaba el correo, pero respondía siempre 451, porque no podía guardarlo. En F2 añadí una cola en archivos. Al llegar DATA, antes del 354, reservo sitio: si la cola está llena respondo 452 y el cliente no envía nada en balde. El contenido se escribe por *streaming* en un archivo temporal mientras calculo su SHA-256. Al terminar hago `fsync` del contenido, escribo el estado con la huella y el sobre y también le hago `fsync`. Después muevo el contenido a `mensajes/` y sincronizo el directorio, y por último muevo el estado a `estado/` y lo sincronizo. Ese último renombrado es el punto de aceptación: solo entonces respondo `250 queued as` y el identificador. Si algo falla antes, respondo 451 y retiro todo. Al arrancar, borro los temporales y verifico cada par por tamaño y huella; lo incoherente se aparta, nunca se borra. Puede haber duplicados si se pierde el 250, pero nunca pérdidas. Lo probé en Windows con fallos inyectados en cada paso y matando el proceso; la durabilidad física en Ubuntu está pendiente de validar.»

### 16.2 Preguntas difíciles

**¿Por qué no basta con `ATOMIC_MOVE`?**
Porque la atomicidad y la durabilidad son cosas distintas. `rename` garantiza que nadie ve un estado intermedio, pero el nombre nuevo puede estar solo en la memoria del núcleo. Tras un corte, el archivo podría volver a `tmp/` y la recuperación lo borraría, después de haber respondido `250`. Por eso hago `fsync` del archivo antes del `rename` y `fsync` del directorio después.

**Si el `fsync` del directorio no hace nada en Windows, ¿qué prueban tus pruebas?**
La lógica: que cada fallo posible del compromiso da 451 y deja la cola limpia, que la recuperación clasifica bien cada caso y que matar el proceso no pierde un mensaje confirmado. No prueban la durabilidad física frente a un corte. Eso necesita Ubuntu con ext4, y aun así no se ha probado un corte real.

**¿Qué pasa si el proceso muere justo entre el segundo `rename` y el `250`?**
Al arrancar hay un par completo y coherente, así que el mensaje se considera aceptado. El cliente no recibió el `250` y reintentará: habrá un duplicado. La RFC 5321 prefiere el duplicado a la pérdida, y no hay forma de saber en SMTP si el cliente leyó la respuesta.

**¿Por qué el estado se publica después del contenido y no al revés?**
Para que un estado publicado implique siempre un contenido completo y sincronizado. El estado es lo que dice «aceptado». Si se publicara primero, una caída podría dejar un mensaje «aceptado» sin contenido.

**¿Por qué `Properties` y no JSON?**
Porque DP-SMTP-03 se autorizó sin dependencias y el JDK no trae un analizador JSON. `Properties` es del JDK, el archivo es ASCII y `Metadatos.leer` valida cada campo; lo que no cumple es corrupto.

### 16.3 Errores conceptuales que evitar

- Decir que «cerrar el archivo lo guarda en disco». Cerrar no es `fsync`.
- Decir que el mensaje «está entregado». En F2 solo está aceptado y almacenado; la entrega es F6.
- Decir que se garantiza «exactamente una vez». Se garantiza «al menos una vez»: puede haber duplicados.
- Decir que «las pruebas demuestran la durabilidad». Demuestran la lógica en Windows; la durabilidad física está pendiente en Ubuntu, y el corte de energía no se probó.
- Decir que `F2-PRO-01` simula un corte de energía. Mata el proceso; la *page cache* sobrevive.
- Usar la línea `servidor detenido` como prueba de un apagado limpio (`12` §5.6).
- Decir que F2 está «validado en Ubuntu». No lo está.
- Decir que los permisos 0600 protegen en Windows. Solo se aplican en POSIX.
