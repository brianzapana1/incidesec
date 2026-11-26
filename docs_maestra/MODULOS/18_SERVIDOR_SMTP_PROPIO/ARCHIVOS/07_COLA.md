# F2 — `cola/`: `IdCola`, `EstadoMensaje`, `SistemaArchivos`, `Metadatos` y `ColaDurable`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-25, commit local `730c414`). PENDIENTE DE VALIDACIÓN UBUNTU.** Código en `smtp/src/main/java/com/incidesec/smtp/cola/`, leído con `git show 730c414:<ruta>`. Las líneas citadas son las de `730c414`. Diseño, garantías y pruebas: `../13_IMPLEMENTACION_F2_COLA_DURABLE.md`.
>
> **Actualizado el 2026-11-25 (F4, commit local `c7b27fc`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** F3 (`2081c45`) no cambia `cola/`. F4 cambia tres archivos: `EstadoMensaje` (2 valores nuevos, §2), `Metadatos` (componente `atributos`, §4) y `ColaDurable` (record `Clasificacion`, interfaz `Clasificador`, segundo `abrir`, campo `clasificador` y clasificación dentro de `confirmar`, §5 y §6.3). Las líneas de las notas «F4» son las de `c7b27fc`. Diseño: `../15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md`.
>
> **Actualizado el 2026-11-25 con F8 (`767a315`): IMPLEMENTADO y PROBADO EN WINDOWS (con backend simulado); PENDIENTE DE VALIDACIÓN UBUNTU.** `EstadoMensaje` pasa a 41 líneas y **10 valores** (`PENDIENTE_EVALUACION` y `BLOQUEADO`) y `Metadatos` añade el espacio de atributos `evaluacion.`. Ningún método de `ColaDurable`, `SistemaArchivos`, `IdCola` ni de `Metadatos` cambia de firma. Explicado en **§7.12** (final de este archivo). Las líneas de las demás secciones siguen siendo las de `a3fcdb7` (en `Metadatos`, las constantes `ESPACIOS` y `CLAVE_ATRIBUTO` están ahora en las líneas 49–50).
>
> **Actualizado el 2026-11-25 (revisión `356406a`, F5 `fc258fb` y F7 `a3fcdb7`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Líneas de `a3fcdb7`. `IdCola` no cambia. `EstadoMensaje` (31 líneas) pasa a 8 valores; `SistemaArchivos` (110) añade `reemplazar`; `Metadatos` (191) añade espacios de atributos, `entrega(int)` y `con`; `ColaDurable` (684) corrige NUEVO-05/06/07 y añade `apartarSilencioso`, `sistemaArchivos`, `ObservadorRechazos`, `observarRechazos`, `identificadores`, `leer`, `contenido`, `cambiarEstado` y el `clasificar` de 3 argumentos. Todo lo nuevo, con A–J, en **§7**; las secciones anteriores llevan una nota «F5–F7» donde cambian.

Plantilla A–J por elemento, como en `01_ARRANQUE.md`:
- **A.** Firma y anotaciones.
- **B.** Propósito.
- **C.** Parámetros.
- **D.** Ejecución paso a paso.
- **E.** Llamadores y llamados.
- **F.** Errores, excepciones y respuestas.
- **G.** Ejemplo.
- **H.** Por qué así y alternativas.
- **I.** Pruebas.
- **J.** Pregunta de defensa.

| Archivo | Líneas | Contenido |
|---|---:|---|
| `IdCola.java` | 33 | Clase final, constantes `LONGITUD`, `ALFABETO` y `FORMA`, campo `azar`, `nuevo` y `valido` |
| `EstadoMensaje.java` | 10 | Enum con `ACEPTADO` |
| `SistemaArchivos.java` | 102 | Interfaz con 6 métodos abstractos y la constante `REAL`; clase anidada `Real` con constructor y 7 métodos |
| `Metadatos.java` | 137 | Record de 10 componentes, constantes de formato y validación, constructor compacto, `serializar`, `leer` y `requerido` |
| `ColaDurable.java` | 506 | Clase final con los records `Limites` y `Recuperacion`, 20 constructores y métodos, y la clase interna `BorradorDurable` con 8 |

Dependencias del paquete:
- `cola` importa `recepcion.Aceptacion` y `recepcion.Sobre` (`ColaDurable`) y `protocolo.RutaSmtp` (`Metadatos`);
- `recepcion` **no** importa `cola`: la sesión solo conoce la interfaz `Aceptacion`. Quien une las dos es `arranque.Principal`;
- solo JDK: `java.nio.file`, `java.nio.channels`, `java.security` y `java.util`. Ninguna dependencia nueva en el `pom.xml`.

---

# 1. `IdCola.java`

## 1.0 La clase

`public final class IdCola` (líneas 12–33).

Imports:
- `java.security.SecureRandom`: el generador impredecible;
- `java.util.regex.Pattern`: la forma válida.

| Miembro | Valor | Para qué |
|---|---|---|
| `public static final int LONGITUD` | 20 | Longitud fija del identificador; cabe en el máximo de 20 del contrato del backend |
| `private static final char[] ALFABETO` | `"0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray()` | 36 símbolos: cifras y mayúsculas, sin minúsculas (NTFS no distingue mayúsculas de minúsculas) |
| `private static final Pattern FORMA` | `[0-9A-Z]{20}` (construida con `LONGITUD`) | La única forma aceptada |
| `private final SecureRandom azar` | `new SecureRandom()` | Un generador por instancia; `ColaDurable` tiene una instancia (`ids`) |

No tiene constructor explícito: el implícito es público y sin parámetros.

## 1.1 `public String nuevo()` (líneas 21–27)

- **A.** Público, de instancia, sin anotaciones.
- **B.** Generar un identificador nuevo e impredecible.
- **C.** Ninguno.
- **D.**
  1. Crea `char[] c` de 20 posiciones.
  2. Bucle `for` de `i = 0` a 19: `c[i] = ALFABETO[azar.nextInt(ALFABETO.length)]`. `nextInt(36)` da un entero uniforme entre 0 y 35, sin el sesgo de `% 36`.
  3. Devuelve `new String(c)`.
- **E.** Lo llama `ColaDurable.abrir(Sobre, String, String)` dentro de un bucle `do … while` que comprueba la unicidad. Llama a `SecureRandom.nextInt`.
- **F.** No lanza excepciones. **No** garantiza la unicidad: la comprueba `ColaDurable`.
- **G.** `K3Q9Z0AB7M2X5C1D8E4F` (ilustrativo).
- **H.** `SecureRandom` es seguro entre hilos, así que dos sesiones pueden pedir identificadores a la vez. 36²⁰ ≈ 2¹⁰³ hace las colisiones despreciables. Alternativas: un contador (predecible) o `UUID` (36 caracteres con guiones, fuera del contrato).
- **I.** `F2-ID-01` (4 hilos × 5000, sin colisión y con la forma válida) y `F2-CON-01`.
- **J.** «¿Por qué no usar minúsculas, si hay más combinaciones?» Porque en NTFS `abc` y `ABC` son el mismo archivo: dos identificadores distintos podrían pisarse en Windows.

## 1.2 `public static boolean valido(String id)` (líneas 30–32)

- **A.** Público y estático.
- **B.** Decir si una cadena tiene exactamente la forma de un identificador de cola.
- **C.** `id`: la cadena, posiblemente `null`.
- **D.** Devuelve `id != null && FORMA.matcher(id).matches()`. `matches` exige que toda la cadena cumpla el patrón, no solo una parte.
- **E.** Lo llaman `Metadatos.leer` (el campo `id`) y `ColaDurable.idDe` (los nombres leídos del disco). Las pruebas lo usan en `F2-ID-01`.
- **F.** No lanza excepciones; con `null` devuelve `false`.
- **G.** `valido("../../etc/passwd")` → `false`; `valido("aaaaaaaaaaaaaaaaaaaa")` → `false` (minúsculas); `valido("AAAAAAAAAAAAAAAAAAAA")` → `true`.
- **H.** Validar antes de construir una ruta impide que un nombre con `/`, `..` o NUL salga del directorio. Es la defensa de recorrido de rutas (*path traversal*).
- **I.** `F2-ID-01` (7 cadenas malas y `null`) y `F2-MET-02` (id de otro archivo).
- **J.** «¿Puede un cliente SMTP elegir el nombre de un archivo?» No: el identificador lo genera el servidor, y cualquier nombre leído del disco pasa por `valido`.

---

# 2. `EstadoMensaje.java`

`public enum EstadoMensaje { ACEPTADO }` (líneas 7–10).

- **A.** Enum público con un valor.
- **B.** Estado de un mensaje **ya aceptado** (con `250`). `ACEPTADO` significa «durable y todavía sin decisión de política».
- **C.** No aplica.
- **D.** Solo el valor. `valueOf` y `values` son implícitos.
- **E.** Lo usan `BorradorDurable.confirmar` (al crear los `Metadatos`), `Metadatos.serializar` (`estado.name()`) y `Metadatos.leer` (`EstadoMensaje.valueOf`).
- **F.** `valueOf` con un texto desconocido lanza `IllegalArgumentException`, que `Metadatos.leer` convierte en `IOException`.
- **G.** `estado=ACEPTADO` en el archivo; `estado=ENTREGADO` hace el estado corrupto (`F2-MET-02`).
- **H.** Ningún valor significa «entregado», porque la entrega es F6. Un mensaje aceptado nunca se borra por cambiar de estado. Los demás estados de la propuesta (`03_FLUJOS_COMPLETOS.md` §3) se añadirán cuando exista su código.
- **I.** `F2-MET-01`, `F2-MET-02` y `F2-ACE-01`.
- **J.** «¿Por qué un enum de un solo valor?» Para que el formato del archivo ya tenga el campo y la validación, y F4 añada valores sin cambiar el formato.

> **Modificado el 2026-11-25 (F4, `c7b27fc`; ahora 3 valores, líneas 7–14).** `public enum EstadoMensaje { ACEPTADO, PENDIENTE_ENTREGA, RETENIDO }`.
> - `ACEPTADO`: aceptado sin decisión de política (cola abierta sin clasificador, o mensaje guardado por F2). Desde F4 `Principal` siempre abre la cola con `ClasificadorPoliticas`, así que el JAR ya no lo produce; sigue siendo válido al leer (`F4-INT-05`).
> - `PENDIENTE_ENTREGA`: la política decidió ENTREGAR o ADVERTIR; se conserva hasta la entrega de F6. **No** significa entregado.
> - `RETENIDO`: la política decidió RETENER, o el análisis falló (fallo cerrado); espera una orden de liberación (F5).
> - El formato `incidesec-smtp-cola/1` no cambia: los estados de F2 siguen siendo válidos y la recuperación los cuenta igual.
> - **G (F4).** `estado=RETENIDO` en `F4-INT-01`; `estado=PENDIENTE_ENTREGA` en `F4-INT-03`.
> - **I (F4).** `F4-INT-01`, `03`, `04` y `05`.

> **Modificado en F5 (`fc258fb`; 8 valores, líneas 14–31).** Se añaden `LIBERADO`, `ENTREGADO`, `ENTREGA_FALLIDA`, `RECHAZADO` y `DIFERIDO`. Desde aquí **sí** hay un valor que significa «entregado» (`ENTREGADO`, F6), y la frase de la «H» de F2 deja de ser cierta. A–J en §7.1.

---

# 3. `SistemaArchivos.java`

## 3.0 La interfaz

`public interface SistemaArchivos` (líneas 21–102).

Imports: `IOException`, `FileChannel`, `FileAlreadyExistsException`, `FileSystems`, `Files`, `LinkOption`, `Path`, `StandardCopyOption`, `StandardOpenOption`, `FileAttribute`, `PosixFilePermissions`, `EnumSet` y `Locale`.

- Reúne **las operaciones de disco de las que depende la durabilidad** de la cola: 5 operaciones y la consulta `sincronizaDirectorios`.
- Existe como interfaz para que las pruebas inyecten un fallo en un paso concreto (`PruebasCola.Falla`). En producción solo se usa `REAL`.
- Lo que no afecta a la durabilidad (listar, leer, borrar, crear directorios) lo hace `ColaDurable` directamente con `Files`.
- **F5 (`fc258fb`, líneas 31–38):** método `default void reemplazar(Path origen, Path destino)`, renombrado atómico que **sí** sustituye el destino. A–J en §7.2. Las implementaciones de prueba lo heredan (no lo sobrescriben).

## 3.1 `FileChannel crear(Path archivo) throws IOException` (línea 24)

- **A.** Método abstracto.
- **B.** Crear un archivo **nuevo** solo para escritura, con 0600 en POSIX.
- **C.** `archivo`: la ruta, construida por `ColaDurable` con un identificador válido.
- **D.** Contrato: falla si el nombre ya existe, también si es un enlace.
- **E.** Lo llaman el constructor de `BorradorDurable` (contenido) y `confirmar` (estado). Implementaciones: `Real.crear` y `PruebasCola.Falla.crear`.
- **F.** `IOException`; en particular, `FileAlreadyExistsException`.
- **G.** `fs.crear(tmp.resolve(id + ".eml"))`.
- **H.** Ver `Real.crear` (§3.11).
- **I.** `F2-FAL-01` (primera llamada) y `F2-FAL-03` (segunda).
- **J.** «¿Por qué el contrato exige fallar si existe?» Para no escribir nunca a través de un enlace preparado ni pisar otro mensaje.

## 3.2 `void forzar(FileChannel canal) throws IOException` (línea 27)

- **A.** Método abstracto.
- **B.** Llevar al almacenamiento el contenido y los metadatos del archivo (`fsync`).
- **C.** `canal`: el canal abierto del archivo.
- **D.** Contrato: no vuelve hasta que el sistema operativo confirma la escritura.
- **E.** Lo llama `confirmar` dos veces (contenido y estado). Implementaciones: `Real.forzar` y `Falla.forzar`.
- **F.** `IOException` si el `fsync` falla.
- **G.** `fs.forzar(canal)`.
- **H.** Separarlo permite simular un `fsync` fallido, imposible de provocar a voluntad con un disco real.
- **I.** `F2-FAL-02` y `F2-FAL-04`.
- **J.** «¿Qué haces si falla un `fsync`?» Respondo 451 y descarto el intento. No reintento, porque en Linux un segundo `fsync` puede «tener éxito» sin haber escrito.

## 3.3 `void mover(Path origen, Path destino) throws IOException` (línea 30)

- **A.** Método abstracto.
- **B.** Renombrar de forma atómica dentro del mismo sistema de archivos, **sin reemplazar** un destino existente.
- **C.** `origen` y `destino`.
- **D.** Contrato descrito en B.
- **E.** Lo llaman `confirmar` (dos publicaciones) y `apartar` (recuperación). Implementaciones: `Real.mover` y `Falla.mover`.
- **F.** `IOException`; `FileAlreadyExistsException` si el destino existe; `AtomicMoveNotSupportedException` si cruza sistemas de archivos.
- **G.** `fs.mover(tmp/X.properties, estado/X.properties)`.
- **H.** El segundo `mover` de `confirmar` es el punto de aceptación; debe ser atómico.
- **I.** `F2-FAL-05`, `F2-FAL-07` y `F2-REC-01` (apartados).
- **J.** «¿Por qué no reemplazar?» Porque reemplazar un estado existente podría borrar un mensaje ya aceptado.

## 3.4 `void sincronizarDirectorio(Path directorio) throws IOException` (línea 33)

- **A.** Método abstracto.
- **B.** Llevar al almacenamiento las entradas del directorio: los nombres creados, renombrados o borrados.
- **C.** `directorio`.
- **D.** Contrato descrito en B. Puede no hacer nada si la plataforma no lo permite (ver `sincronizaDirectorios`).
- **E.** Lo llaman `confirmar` (tras cada `mover`), `recuperar` (los 5 directorios) y `sincronizarSilencioso`. Implementaciones: `Real` y `Falla`.
- **F.** `IOException`.
- **G.** `fs.sincronizarDirectorio(estado)`.
- **H.** Sin él, el renombrado es atómico pero no durable.
- **I.** `F2-FAL-06` (sexta llamada) y `F2-FAL-08` (séptima).
- **J.** «¿Por qué la sexta llamada?» Porque la recuperación ya hizo 5 al abrir la cola.

## 3.5 `long espacioUtil(Path directorio) throws IOException` (línea 36)

- **A.** Método abstracto.
- **B.** Octetos disponibles para este proceso en el sistema de archivos de `directorio`.
- **C.** `directorio`: la base de la cola.
- **D.** Contrato descrito en B.
- **E.** Lo llama `ColaDurable.abrir(Sobre, …)`. Implementaciones: `Real` y `Falla` (que devuelve su campo `espacio`).
- **F.** `IOException`.
- **G.** `fs.espacioUtil(base) < minLibre + maxOctetosMensaje` → `SinEspacio`.
- **H.** Pasarlo por la interfaz permite simular un disco casi lleno sin llenarlo.
- **I.** `F2-LIM-03`.
- **J.** «¿Por qué no basta la cuota de la cola?» Porque el disco lo comparten otros programas; la cuota no sabe cuánto ocupan.

## 3.6 `boolean sincronizaDirectorios()` (línea 39)

- **A.** Método abstracto.
- **B.** Decir si `sincronizarDirectorio` hace algo en esta plataforma.
- **C.** Ninguno.
- **D.** Contrato: `false` si no puede hacer nada.
- **E.** Lo llama `recuperar` para registrar el aviso. Implementaciones: `Real` y `Falla` (que delega en `REAL`).
- **F.** No lanza excepciones.
- **G.** En Windows, `false`.
- **H.** El programa debe **decir** que no puede garantizar algo, en lugar de callarlo.
- **I.** Indirecta: todas las pruebas que abren una cola en Windows registran el aviso (capturado por `PruebasSmtp`, sin aserción propia).
- **J.** «¿Cómo sabe el operador que está en una plataforma sin garantía?» Por el aviso en el registro al abrir la cola.

## 3.7 `SistemaArchivos REAL = new Real();` (línea 41)

- **A.** Constante de la interfaz (implícitamente `public static final`).
- **B.** La única implementación de producción.
- **C.** No aplica.
- **D.** Se crea al cargar la interfaz.
- **E.** La usan `Principal.main` y las pruebas.
- **F.** No aplica.
- **G.** `ColaDurable.abrir(dir, limites, SistemaArchivos.REAL)`.
- **H.** `Real` no tiene estado propio: una instancia basta. Su constructor privado impide crear otras.
- **I.** Todas las pruebas de `PruebasCola` con `SistemaArchivos.REAL`, y `Falla` la usa por dentro.
- **J.** Sin observaciones.

## 3.8 La clase `Real`

`final class Real implements SistemaArchivos` (líneas 44–101), anidada y por tanto implícitamente `static` y pública.

| Constante | Valor | Para qué |
|---|---|---|
| `private static final boolean POSIX` | `FileSystems.getDefault().supportedFileAttributeViews().contains("posix")` | Decide si se aplican permisos POSIX |
| `private static final boolean WINDOWS` | `System.getProperty("os.name", "")` en minúsculas (`Locale.ROOT`) empieza por `windows` | Decide si se intenta el `fsync` de directorio |

`Locale.ROOT` evita que `toLowerCase` dependa del idioma del sistema (en turco, `I` en minúscula no es `i`).

## 3.9 `private Real()` (líneas 53–54)

- **A.** Constructor privado y vacío.
- **B.** Impedir otras instancias además de `REAL`.
- **C.** Ninguno.
- **D.** No hace nada.
- **E.** Lo llama solo la inicialización de `REAL`.
- **F.** No aplica.
- **G.** No aplica.
- **H.** Sin estado, una instancia basta.
- **I.** Indirecta.
- **J.** Sin observaciones.

## 3.10 `static FileAttribute<?>[] permisos(String rwx)` (líneas 56–59)

- **A.** Estático y de paquete.
- **B.** Convertir `rwx------` o `rw-------` en el atributo de creación, solo en POSIX.
- **C.** `rwx`: los 9 caracteres de permisos.
- **D.** Si `POSIX`, devuelve un arreglo con `PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(rwx))`. Si no, un arreglo vacío.
- **E.** Lo llaman `Real.crear` y `ColaDurable.abrir` (directorios y `cola.lock`).
- **F.** `fromString` lanza `IllegalArgumentException` con un texto mal formado; las llamadas usan constantes correctas.
- **G.** `permisos("rw-------")` → 0600.
- **H.** En Windows, pasar un atributo POSIX haría fallar la creación con `UnsupportedOperationException`. El arreglo vacío deja las ACL heredadas.
- **I.** Sin prueba automática de los permisos resultantes; **PENDIENTE DE VALIDACIÓN UBUNTU** (`ls -l`).
- **J.** «¿Quedan 0600 de verdad?» Al crear, la `umask` puede quitar bits, nunca añadirlos, así que 0600 queda 0600 o más restrictivo. Los directorios se fijan además con `restringir`.

## 3.11 `public FileChannel crear(Path archivo) throws IOException` (líneas 61–66)

- **A.** `@Override`, público.
- **B.** Crear el archivo con `CREATE_NEW` y `WRITE`, y 0600 en POSIX.
- **C.** `archivo`.
- **D.** `FileChannel.open(archivo, EnumSet.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), permisos("rw-------"))`. `CREATE_NEW` equivale a `O_CREAT|O_EXCL`: si el nombre existe, incluso como enlace, falla y no sigue el enlace.
- **E.** Lo llaman `BorradorDurable` y `confirmar` (a través de `fs`) y `Falla.crear`.
- **F.** `FileAlreadyExistsException` y cualquier `IOException` de apertura.
- **G.** Un enlace `tmp/X.eml` → `/etc/passwd` hace fallar la creación; la sesión responde 451.
- **H.** Sin `READ`: el canal solo escribe. La lectura para la huella de la recuperación abre el archivo otra vez con `NOFOLLOW_LINKS`.
- **I.** `F2-ACE-01` (camino normal) y `F2-FAL-01` y `03` (con `Falla`).
- **J.** «¿Y si dos sesiones generan el mismo id?» No ocurre, porque `abrir` lo reserva en `enCurso` bajo `synchronized`; y si ocurriera, `CREATE_NEW` fallaría.

## 3.12 `public void forzar(FileChannel canal) throws IOException` (líneas 68–71)

- **A.** `@Override`, público.
- **B.** `fsync` del archivo y de sus metadatos.
- **C.** `canal`.
- **D.** `canal.force(true)`. El `true` incluye los metadatos (tamaño y bloques); con `false` solo el contenido.
- **E.** Lo llaman `confirmar` y `Falla.forzar`.
- **F.** `IOException`.
- **G.** Tras escribir 39 octetos, `force(true)` los lleva al disco.
- **H.** Sin los metadatos, el tamaño del archivo podría quedar en 0 tras un corte aunque los datos estuvieran escritos.
- **I.** `F2-FAL-02` y `04` (fallo inyectado); la llamada real la recorren `F2-ACE-01` y `F2-PRO-01`.
- **J.** «¿`force(true)` es lo mismo que cerrar?» No. Cerrar no lleva nada al disco.

## 3.13 `public void mover(Path origen, Path destino) throws IOException` (líneas 73–80)

- **A.** `@Override`, público.
- **B.** Renombrar de forma atómica sin reemplazar.
- **C.** `origen` y `destino`.
- **D.**
  1. Si `Files.exists(destino, NOFOLLOW_LINKS)`, lanza `FileAlreadyExistsException` con el nombre del destino.
  2. `Files.move(origen, destino, StandardCopyOption.ATOMIC_MOVE)`.
- **E.** Lo llaman `confirmar`, `apartar` y `Falla.mover`.
- **F.** `FileAlreadyExistsException`, `AtomicMoveNotSupportedException` y otras `IOException`.
- **G.** `mover(tmp/X.eml, mensajes/X.eml)`.
- **H.**
  - `rename(2)` (POSIX) y `MoveFileEx` con reemplazo (Windows) sustituyen el destino en silencio. Por eso se comprueba antes.
  - La comprobación y el renombrado no son una sola operación (hay una ventana entre ambas). Es aceptable porque un solo proceso usa la cola (cerrojo) y los identificadores son únicos.
  - Alternativa: `renameat2` con `RENAME_NOREPLACE` en Linux, que Java no ofrece sin código nativo.
- **I.** `F2-ACE-01`, `F2-FAL-05`, `F2-FAL-07` y `F2-REC-01`.
- **J.** «¿Hay una carrera entre `exists` y `move`?» Sí, en teoría; la cierra el cerrojo de proceso y la unicidad de los identificadores.

## 3.14 `public void sincronizarDirectorio(Path directorio) throws IOException` (líneas 82–90)

- **A.** `@Override`, público.
- **B.** `fsync` de un directorio.
- **C.** `directorio`.
- **D.**
  1. Si `WINDOWS`, vuelve sin hacer nada.
  2. Si no, `try (FileChannel canal = FileChannel.open(directorio, StandardOpenOption.READ)) { canal.force(true); }`. El *try-with-resources* cierra el canal.
- **E.** Lo llaman `confirmar`, `recuperar`, `sincronizarSilencioso` y `Falla.sincronizarDirectorio`.
- **F.** `IOException` de la apertura o del `force`.
- **G.** `sincronizarDirectorio(estado)` tras publicar el estado.
- **H.** En Windows, Java no puede abrir un directorio como `FileChannel`. NTFS registra los renombrados en su diario, pero el programa no lo comprueba: por eso existe `sincronizaDirectorios()` y el aviso.
- **I.** En Windows, solo la lógica con fallos inyectados (`F2-FAL-06` y `08`). La llamada real en Linux: **PENDIENTE DE VALIDACIÓN UBUNTU**.
- **J.** «Entonces, ¿en Windows tu `250` es durable?» El programa no lo garantiza. Windows es solo el laboratorio de desarrollo.

## 3.15 `public long espacioUtil(Path directorio) throws IOException` (líneas 92–95)

- **A.** `@Override`, público.
- **B.** Espacio disponible para el proceso.
- **C.** `directorio`.
- **D.** `Files.getFileStore(directorio).getUsableSpace()`.
- **E.** Lo llama `ColaDurable.abrir(Sobre, …)`.
- **F.** `IOException`.
- **G.** Con 10 GiB libres, unos 10 737 418 240.
- **H.** `getUsableSpace` descuenta lo que el proceso no puede usar (por ejemplo, los bloques reservados para root en ext4), a diferencia de `getUnallocatedSpace`.
- **I.** El camino real lo recorren todas las pruebas con `REAL`; el caso de poco espacio, `F2-LIM-03` con `Falla`.
- **J.** Sin observaciones.

## 3.16 `public boolean sincronizaDirectorios()` (líneas 97–100)

- **A.** `@Override`, público.
- **B.** Informar si el `fsync` de directorio funciona.
- **C.** Ninguno.
- **D.** Devuelve `!WINDOWS`.
- **E.** Lo llama `recuperar`.
- **F.** No lanza excepciones.
- **G.** En Ubuntu, `true`.
- **H.** Ver §3.6.
- **I.** Indirecta.
- **J.** Sin observaciones.

---

# 4. `Metadatos.java`

## 4.0 El record

`public record Metadatos(String id, EstadoMensaje estado, Instant recibido, String helo, String remitente, List<String> destinatarios, long octetos, String sha256, String sesion, String ipCliente)` (líneas 31–137).

Imports: `RutaSmtp`, `ByteArrayInputStream`, `ByteArrayOutputStream`, `IOException`, `Instant`, `DateTimeParseException`, `ArrayList`, `List`, `Properties` y `Pattern`.

| Constante | Valor | Para qué |
|---|---|---|
| `public static final String FORMATO` | `incidesec-smtp-cola/1` | Versión del formato; un cambio incompatible usará otra |
| `public static final int MAX_OCTETOS_ARCHIVO` | 65 536 | Tope de un archivo de estado: no se carga en memoria uno mayor |
| `private static final Pattern SHA256` | `[0-9a-f]{64}` | Huella en minúsculas |
| `private static final Pattern TEXTO` | `[\x21-\x7E]{0,512}` | HELO y remitente: ASCII visible, como mucho una línea de comando |
| `private static final Pattern SESION` | `c[0-9]{1,19}` | El identificador de conexión de `ServidorSmtp` |
| `private static final Pattern IP` | `[0-9A-Fa-f.:%]{1,64}` | IPv4 o IPv6, con `%` para la zona |

Componentes: ver la tabla de `../13_IMPLEMENTACION_F2_COLA_DURABLE.md` §4.2.

> **Modificado el 2026-11-25 (F4, `c7b27fc`; ahora 11 componentes y 165 líneas, líneas 34–165).** Componente nuevo `Map<String, String> atributos`: el resultado del análisis (`analisis.*`) y de la política (`decision.*`); vacío en F2. Imports nuevos: `Map` y `TreeMap`. Constantes nuevas:
>
> | Constante | Valor | Para qué |
> |---|---|---|
> | `private static final Pattern CLAVE_ATRIBUTO` (línea 46) | `(analisis\|decision)\.[A-Za-z0-9.]{1,60}` | Solo dos espacios de nombres: un atributo nunca pisa un campo de control (`estado`, `sha256`, `destinatario.1`…) |
> | `private static final Pattern VALOR_ATRIBUTO` (línea 47) | `[\x20-\x7E]{0,8192}` | ASCII imprimible, sin caracteres de control, como mucho 8192 |
> | `static final int MAX_ATRIBUTOS` (línea 48) | 64 | Tope de atributos por mensaje |

## 4.1 Constructor compacto `public Metadatos { … }` (líneas 42–44)

> **F5 (`fc258fb`; en `a3fcdb7` constantes 38–53 y compacto 55–69).** `MAX_OCTETOS_ARCHIVO` pasa de 64 KiB a **256 KiB** (hasta 100 destinatarios con su entrega); `MAX_ATRIBUTOS` de 64 a **512**; nueva lista `ESPACIOS` (`analisis.`, `decision.`, `orden.`, `entrega.`, `autenticacion.`) y `CLAVE_ATRIBUTO` = `(analisis|decision|orden|entrega|autenticacion)\.[A-Za-z0-9.]{1,60}`; el compacto rechaza además un `entrega.<n>.estado` distinto de `PENDIENTE|ENTREGADO|FALLIDO` («estado de entrega no valido»). `PruebasPoliticas` ajusta su caso de «demasiados atributos» de 70 a 520. Ver §7.3.

- **A.** Constructor canónico compacto del record.
- **B.** Hacer inmutable la lista de destinatarios.
- **C.** Los 10 componentes.
- **D.** `destinatarios = List.copyOf(destinatarios)`.
- **E.** Lo llaman `BorradorDurable.confirmar`, `Metadatos.leer` y `PruebasCola.ejemplo`.
- **F.** `List.copyOf` lanza `NullPointerException` con una lista o un elemento nulo.
- **G.** `new Metadatos(id, ACEPTADO, Instant.now(), "cliente.test", "", List.of("buzon@lab.invalid"), 39, sha, "c1", "127.0.0.1")`.
- **H.** El `Sobre` ya copia la lista, pero el record no debe depender de eso. No valida los demás campos: los valida `leer`, al cruzar la frontera del disco.
- **I.** `F2-MET-01` (la igualdad del record leído).
- **J.** Sin observaciones.

> **Modificado el 2026-11-25 (F4, `c7b27fc`; ahora líneas 50–61).** Tras copiar los destinatarios:
> 1. si `atributos.size() > MAX_ATRIBUTOS`, `IllegalArgumentException("demasiados atributos")`;
> 2. bucle sobre las entradas: una clave que no cumple `CLAVE_ATRIBUTO` o un valor que no cumple `VALOR_ATRIBUTO` → `IllegalArgumentException("atributo no valido")`;
> 3. `atributos = Map.copyOf(new TreeMap<>(atributos))`: copia inmutable (el `TreeMap` intermedio solo comprueba que no haya claves nulas; `Map.copyOf` no conserva el orden).
> - **C (F4).** 11 componentes. **E (F4).** Lo llaman `confirmar` (con `cl.atributos()`), `leer` y `PruebasCola.ejemplo` (con `Map.of()`).
> - **F (F4).** `IllegalArgumentException`; en `confirmar` provoca `deshacer()` y el `451 4.3.0` de `SesionSmtp.confiar` (H-F4-07: un `decision.coincidentes` de más de 8192 caracteres).
> - **H (F4).** A diferencia de los campos de F2, los atributos **sí** se validan al construir, porque los produce el análisis de un contenido controlado por el remitente; un nombre o un valor inesperado no debe llegar al disco.
> - **I (F4).** `F4-INT-06` (dos `Clasificacion` y los atributos manipulados) y todas las `F4-INT-*`.

## 4.2 `public byte[] serializar() throws IOException` (líneas 47–67)

> **F5 (`fc258fb`):** `destinatario.<n>.entrega` ya no es siempre `PENDIENTE`: escribe `entrega(n)` (el valor de `entrega.<n>.estado`, F6). Ver §7.3.

- **A.** Público, de instancia.
- **B.** Producir el texto del archivo de estado.
- **C.** Ninguno (usa los componentes).
- **D.**
  1. Crea `Properties p`.
  2. Fija `formato`, `id`, `estado` (`estado.name()`), `recibido` (`recibido.toString()`, ISO-8601 en UTC), `helo`, `remitente` y `destinatarios` (el número).
  3. Bucle `for` de 0 a `destinatarios.size() - 1`: fija `destinatario.<i+1>` con el buzón y `destinatario.<i+1>.entrega` con `PENDIENTE`. La numeración empieza en 1.
  4. Fija `octetos`, `sha256`, `sesion` e `ipCliente`.
  5. `p.store(salida, null)` en un `ByteArrayOutputStream`: ISO-8859-1 con escapes `\uXXXX`, así que el archivo es ASCII. Añade una línea de comentario con la fecha.
  6. Devuelve los octetos.
- **E.** Lo llaman `confirmar` y las pruebas. Llama a `Properties.setProperty` y `Properties.store`.
- **F.** Declara `IOException` porque `store` la declara; sobre un `ByteArrayOutputStream` no ocurre. `setProperty` con un valor nulo lanzaría `NullPointerException` (`Properties` es una `Hashtable`).
- **G.** Ver el ejemplo de `../13_IMPLEMENTACION_F2_COLA_DURABLE.md` §3.12.
- **H.** El orden de las líneas no está garantizado (`Properties` es una tabla hash), y no importa porque se lee por clave. Alternativa: JSON, descartada sin dependencias (`13` §12 a).
- **I.** `F2-MET-01` (todos los octetos < 0x80 e ida y vuelta exacta).
- **J.** «¿Qué pasa con un buzón con caracteres no ASCII?» `store` lo escapa como `\uXXXX`. En F2 no ocurre: `RutaSmtp.buzonValido` no los admite.

> **Modificado el 2026-11-25 (F4, `c7b27fc`; ahora líneas 64–85).** Antes de `store`, `atributos.forEach(p::setProperty)` añade cada atributo con su clave (`analisis.indicadores=…`, `decision.regla=…`). No se comprueba que el archivo resultante quepa en `MAX_OCTETOS_ARCHIVO`, que `leer` sí exige (H-F4-08, **POR_VERIFICAR**). **I (F4).** `F4-INT-01` lee los atributos del archivo escrito.

## 4.3 `public static Metadatos leer(byte[] datos, String idEsperado, long maxOctetosMensaje) throws IOException` (líneas 75–128)

> **F5 (`fc258fb`):** recoge como atributos las claves de cualquiera de los 5 `ESPACIOS` (antes solo `analisis.` y `decision.`); `estado=` admite los 8 valores de `EstadoMensaje` (`PruebasCola` cambia su caso «estado inventado» de `ENTREGADO` a `INVENTADO`).

- **A.** Público y estático.
- **B.** Leer y **validar** un archivo de estado. Lo que no cumple es corrupto: no se «arregla».
- **C.**
  - `datos`: el contenido del archivo;
  - `idEsperado`: el identificador que indica el nombre del archivo;
  - `maxOctetosMensaje`: el tamaño máximo configurado.
- **D.**
  1. Si `datos.length > MAX_OCTETOS_ARCHIVO`, `IOException("archivo de estado demasiado grande")`.
  2. `p.load(new ByteArrayInputStream(datos))`. Un `\u` mal formado lanza `IllegalArgumentException`, que se convierte en `IOException("archivo de estado ilegible")`.
  3. Si `formato` no es `FORMATO`, `IOException("formato desconocido")`.
  4. Si `id` no es válido o no es igual a `idEsperado`, `IOException("el identificador no coincide con el nombre del archivo")`.
  5. En un bloque `try`, lee con `requerido` y convierte `estado` (`valueOf`), `recibido` (`Instant.parse`), `octetos` (`Long.parseLong`) y `destinatarios` (`Integer.parseInt`). `IllegalArgumentException` (incluida `NumberFormatException`) o `DateTimeParseException` dan `IOException("campo de estado no valido")`.
  6. Si `octetos < 0` o `> maxOctetosMensaje`, `IOException("tamano fuera de rango")`.
  7. Si el número de destinatarios no está entre 1 y 100, `IOException("numero de destinatarios fuera de rango")`.
  8. Bucle `for` de 1 a n: cada `destinatario.<i>` debe existir y pasar `RutaSmtp.buzonValido`; si no, `IOException("destinatario no valido")`.
  9. Lee `sha256`, `helo`, `remitente`, `sesion` e `ipCliente` con `requerido` y comprueba sus patrones. Si alguno falla, `IOException("campo de estado con forma no valida")`.
  10. Devuelve el record.
- **E.** Lo llaman `ColaDurable.verificar` y las pruebas. Llama a `IdCola.valido`, `RutaSmtp.buzonValido` y `requerido`.
- **F.** Solo `IOException`, con textos fijos sin datos del archivo (los mensajes no incluyen direcciones).
- **G.** `estado=ENTREGADO` → «campo de estado no valido»; `octetos=99999` con un máximo de 2048 → «tamano fuera de rango».
- **H.**
  - El tope de 64 KiB va **antes** de analizar, para no gastar memoria en un archivo arbitrario.
  - El tope de 100 destinatarios coincide con el rango máximo de `max-destinatarios` en `Configuracion`.
  - No se leen las claves `destinatario.<n>.entrega`: hoy siempre valen `PENDIENTE`.
- **I.** `F2-MET-01` y `F2-MET-02` (10 manipulaciones y el archivo de 64 KiB + 1), `F2-REC-01` (estado que «no es un estado») y `F2-ACE-01`.
- **J.** «¿Por qué validar lo que escribió tu propio programa?» Porque el disco es una frontera: otro proceso, un operador o un error de hardware pueden cambiarlo, y la entrega (F6) confiará en estos datos.

> **Modificado el 2026-11-25 (F4, `c7b27fc`; ahora líneas 93–156).** Tras el paso 9:
> - 9b. Recorre `p.stringPropertyNames()` y copia a un `TreeMap` las claves que empiezan por `analisis.` o `decision.`. Las demás claves desconocidas se **ignoran** (como en F2).
> - 10. Construye el record dentro de un `try`: si el constructor compacto lanza `IllegalArgumentException` (atributo con forma inválida o más de 64), `IOException("atributo de estado no valido", e)`.
> - `EstadoMensaje.valueOf` acepta ahora `PENDIENTE_ENTREGA` y `RETENIDO`.
> - **G (F4).** `decision.accion=a\u0007b` (un carácter de control) o 70 atributos `analisis.x<n>` → `IOException`; `extra.clave=ignorada` → se ignora y el record es igual al original (`F4-INT-06`).
> - **I (F4).** `F4-INT-05` (recuperación con `validos == 2` de un estado F2 y uno F4) y `F4-INT-06`.

## 4.4 `private static String requerido(Properties p, String clave) throws IOException` (líneas 130–136)

- **A.** Privado y estático.
- **B.** Obtener una clave obligatoria.
- **C.** `p` y `clave`.
- **D.** `p.getProperty(clave)`; si es `null`, `IOException("falta el campo " + clave)`; si no, el valor.
- **E.** Lo llama `leer`.
- **F.** `IOException` con el nombre de la clave, que es una constante del programa, no un dato.
- **G.** Sin `sha256` → «falta el campo sha256».
- **H.** Evita una `NullPointerException` más adelante y da un motivo claro.
- **I.** Indirecta: `F2-MET-02` («sin destinatarios» cambia el número; ninguna variante borra una clave). La rama «falta el campo» no tiene prueba propia.
- **J.** Sin observaciones.

---

# 5. `ColaDurable.java`

## 5.0 La clase

`public final class ColaDurable implements Aceptacion, AutoCloseable` (líneas 46–506).

Imports:
- del proyecto: `recepcion.Aceptacion` (la interfaz que implementa) y `recepcion.Sobre`;
- de E/S: `BufferedOutputStream`, `IOException`, `InputStream` y `OutputStream`;
- de NIO: `ByteBuffer`, `Channels`, `FileChannel`, `FileLock`, `OverlappingFileLockException`, `DirectoryStream`, `FileSystems`, `Files`, `LinkOption`, `Path`, `StandardOpenOption` y `PosixFilePermissions`;
- de seguridad: `MessageDigest` y `NoSuchAlgorithmException`;
- utilidades: `Instant`, `ArrayList`, `HashSet`, `HexFormat`, `List`, `Set` y `Logger`.

| Constante | Valor |
|---|---|
| `LOG` | `Logger` de la clase |
| `TMP`, `MENSAJES`, `ESTADO`, `CORRUPTOS`, `HUERFANOS` | `tmp`, `mensajes`, `estado`, `corruptos`, `huerfanos` |
| `EXT_CUERPO`, `EXT_ESTADO` | `.eml`, `.properties` |
| `CERROJO` | `cola.lock` |
| `BUFER` | 65 536 (búfer de escritura y de lectura para la huella) |

| Campo | Tipo | Protegido por |
|---|---|---|
| `base`, `tmp`, `mensajes`, `estado`, `corruptos`, `huerfanos` | `Path` (finales) | Inmutables |
| `limites` | `Limites` | Inmutable |
| `fs` | `SistemaArchivos` | Inmutable |
| `ids` | `IdCola` | Seguro entre hilos (`SecureRandom`) |
| `canalCerrojo`, `cerrojo` | `FileChannel`, `FileLock` | `close` (`synchronized`) |
| `enCurso` | `Set<String>` (`HashSet`) | `synchronized (this)` |
| `recuperacion` | `Recuperacion` | Final, fijado en el constructor |
| `aceptados`, `octetos`, `cerrada` | `int`, `long`, `boolean` | `synchronized (this)` |
| `clasificador` (**F4**, línea 112) | `Clasificador` | Final; se llama **fuera** de toda sección sincronizada |

> **F4 (`c7b27fc`, ahora 552 líneas):** import nuevo `java.util.Map`; record `Clasificacion` (§5.2a), interfaz `Clasificador` (§5.2b), segundo `abrir` (§5.4a) y el campo `clasificador`.

## 5.1 `public record Limites(int maxMensajes, long maxOctetos, long minLibre, int maxOctetosMensaje)` (líneas 65–66)

- **A.** Record público anidado, sin cuerpo.
- **B.** Agrupar los cuatro límites de la cola.
- **C.**
  - `maxMensajes`: mensajes aceptados como máximo, más los que están en recepción;
  - `maxOctetos`: octetos guardados como máximo, con una reserva de `maxOctetosMensaje` por recepción;
  - `minLibre`: espacio libre que se deja siempre en el sistema de archivos;
  - `maxOctetosMensaje`: el tamaño máximo de un mensaje (el de SIZE).
- **D.** No aplica (record sin validación propia; los rangos los valida `Configuracion`).
- **E.** Lo construyen `Principal.main` y las pruebas; lo leen `abrir`, `verificar` y `recuperar`.
- **F.** No aplica.
- **G.** `new Limites(100, 10 * 1024 * 1024, 0, 2048)` (`PruebasCola.LIMITES`).
- **H.** Un record en lugar de pasar `Configuracion` entera: la cola no depende del paquete `arranque`.
- **I.** `F2-LIM-01` a `03`.
- **J.** Sin observaciones.

## 5.2 `public record Recuperacion(int validos, int temporalesBorrados, int corruptos, int huerfanos, int ignorados)` (líneas 69–70)

- **A.** Record público anidado.
- **B.** Resultado de la recuperación al abrir la cola.
- **C.** Los 5 contadores de `../13_IMPLEMENTACION_F2_COLA_DURABLE.md` §6.
- **D.** No aplica.
- **E.** Lo crea `recuperar`; lo lee `recuperacion()`.
- **F.** No aplica.
- **G.** `Recuperacion(1, 1, 3, 1, 1)` en `F2-REC-01`.
- **H.** Hace observable la recuperación sin leer el registro.
- **I.** `F2-REC-01`, `F2-REC-02`, `F2-RUT-01`, `F2-CON-01` y `F2-PRO-01`.
- **J.** Sin observaciones.

## 5.2a `public record Clasificacion(EstadoMensaje estado, String rechazo, Map<String, String> atributos)` y su constructor compacto (líneas 80–90) — **nuevo el 2026-11-25 (F4)**

- **A.** Record público anidado con constructor compacto.
- **B.** El resultado de clasificar un mensaje válido antes de aceptarlo: **o** se acepta con un estado, **o** se rechaza con una respuesta SMTP.
- **C.** `estado` (`null` si se rechaza); `rechazo` (respuesta completa `4xx` o `5xx` si **no** se acepta; `null` si se acepta); `atributos` (`analisis.*` y `decision.*`).
- **D.** Constructor compacto:
  1. `(estado == null) == (rechazo == null)` → `IllegalArgumentException("o se acepta con un estado o se rechaza con una respuesta")`: exactamente uno de los dos.
  2. Un `rechazo` que no empieza por `4` ni por `5` → `IllegalArgumentException("un rechazo debe ser 4xx o 5xx")`: un clasificador no puede colar un `250`.
  3. `atributos = Map.copyOf(atributos)`.
- **E.** Lo crean `ClasificadorPoliticas.clasificar` y `Clasificador.SIN_ANALISIS`; lo lee `BorradorDurable.confirmar`.
- **F.** `IllegalArgumentException`; `NullPointerException` con atributos `null`.
- **G.** `new Clasificacion(null, "550 5.7.1 Message rejected by policy", atributos)`; `new Clasificacion(null, "250 OK", Map.of())` → error (`F4-INT-06`).
- **H.** El tipo hace imposibles los estados ambiguos (aceptar **y** rechazar, o ninguno). El `250` solo lo puede producir `confirmar`, tras el compromiso.
- **I.** `F4-INT-06` (dos combinaciones inválidas) y todas las `F4-INT-*`.
- **J.** «¿Puede un clasificador aceptar un mensaje sin estado?» No: el constructor lo impide.

## 5.2b `@FunctionalInterface public interface Clasificador` y `Clasificador.SIN_ANALISIS` (líneas 96–102) — **nuevo el 2026-11-25 (F4)**

> **F7 (`a3fcdb7`, líneas 96–107):** nuevo método `default Clasificacion clasificar(Path contenido, Sobre sobre, String ipCliente)` que por defecto ignora la IP; `BorradorDurable.confirmar` llama ahora a este. A–J en §7.4.

- **A.** Interfaz funcional pública anidada con un método abstracto `Clasificacion clasificar(Path contenido, Sobre sobre) throws IOException` y la constante `SIN_ANALISIS`.
- **B.** Decidir, con el contenido ya en disco (`tmp/<id>.eml`, forzado y cerrado), si se acepta y con qué estado. Se ejecuta **antes** del punto de aceptación: un rechazo no deja rastro (comentario del código).
- **C.** `contenido`: la ruta del temporal; `sobre`: el sobre SMTP.
- **D.** `SIN_ANALISIS = (contenido, sobre) -> new Clasificacion(EstadoMensaje.ACEPTADO, null, Map.of())`: el comportamiento de F2.
- **E.** Implementaciones: `SIN_ANALISIS` y `politicas.ClasificadorPoliticas`. La llama `BorradorDurable.confirmar`.
- **F.** `IOException` si no se puede leer el contenido.
- **G.** `ColaDurable.abrir(dir, limites, fs, new ClasificadorPoliticas(politica))`.
- **H.** La interfaz vive en `cola` y la implementa `politicas`: así `cola` no depende del análisis (inversión de dependencias). `@FunctionalInterface` permite lambdas, como `SIN_ANALISIS`. `throws IOException` deja que un fallo de lectura acabe en `451`, no en un fallo cerrado.
- **I.** `F4-REG-01` (`SIN_ANALISIS` → `ACEPTADO`), `F4-INT-01` a `05`.
- **J.** «¿Por qué el clasificador recibe la ruta y no los octetos?» Para no obligar a la cola a leer el mensaje en memoria si el clasificador no lo necesita (`SIN_ANALISIS` no lo lee).

## 5.3 `private ColaDurable(Path base, Limites limites, SistemaArchivos fs, FileChannel canalCerrojo, FileLock cerrojo) throws IOException` (líneas 89–102)

> **Modificado el 2026-11-25 (F4, `c7b27fc`; ahora líneas 122–135).** Firma nueva: `private ColaDurable(Path base, Limites limites, SistemaArchivos fs, Clasificador clasificador, FileChannel canalCerrojo, FileLock cerrojo) throws IOException`. Antes: `private ColaDurable(Path base, Limites limites, SistemaArchivos fs, FileChannel canalCerrojo, FileLock cerrojo)`. El primer paso guarda `this.clasificador = clasificador`; el resto no cambia.


- **A.** Constructor privado.
- **B.** Guardar el estado y ejecutar la recuperación.
- **C.** La base ya resuelta, los límites, el sistema de archivos y el cerrojo ya tomado.
- **D.**
  1. Guarda `base` y resuelve los 5 subdirectorios.
  2. Guarda `limites`, `fs`, `canalCerrojo` y `cerrojo`.
  3. `this.recuperacion = recuperar()`.
- **E.** Lo llama solo `abrir(Path, …)`. Llama a `recuperar`.
- **F.** Propaga la `IOException` de `recuperar`; `abrir` cierra entonces el canal del cerrojo.
- **G.** No aplica.
- **H.** Privado para que nadie obtenga una cola sin cerrojo ni sin recuperación.
- **I.** Todas las de `PruebasCola` que abren una cola.
- **J.** «¿Puede una sesión usar la cola antes de recuperarla?» No: la instancia no existe hasta que `recuperar` termina.

## 5.4 `public static ColaDurable abrir(Path directorio, Limites limites, SistemaArchivos fs) throws IOException` (líneas 109–145)

- **A.** Fábrica pública y estática.
- **B.** Crear la estructura si falta, tomar el cerrojo y recuperar.
- **C.**
  - `directorio`: el de `--directorio-cola`;
  - `limites`;
  - `fs`: `SistemaArchivos.REAL` en producción.
- **D.**
  1. `Files.createDirectories(directorio, permisos("rwx------"))`.
  2. `base = directorio.toRealPath()`: resuelve enlaces de la base y la hace absoluta.
  3. `restringir(base)`.
  4. Bucle sobre `tmp`, `mensajes`, `estado`, `corruptos` y `huerfanos`:
     - si es un enlace simbólico, `IOException("la cola contiene un enlace simbolico: <nombre>")`;
     - si no existe (sin seguir enlaces), lo crea con 0700;
     - si no es un directorio, `IOException("la cola contiene un archivo donde se esperaba un directorio: <nombre>")`;
     - `restringir(d)`.
  5. Abre `cola.lock` con `CREATE`, `WRITE` y `NOFOLLOW_LINKS`, y 0600.
  6. `canal.tryLock()`. Una `OverlappingFileLockException` (la misma JVM ya la tiene) se trata como `null`.
  7. Si el cerrojo es `null`, cierra el canal y lanza `IOException("la cola ya la usa otro proceso o instancia")`.
  8. `new ColaDurable(...)`. Si lanza `IOException` o `RuntimeException`, cierra el canal (lo que suelta el cerrojo) y relanza.
- **E.** Lo llaman `Principal.main` y las pruebas. Llama a `Files`, `permisos`, `restringir`, `FileChannel.open` y `tryLock`.
- **F.** `IOException` por estructura insegura, cerrojo ocupado o fallo de disco. `Principal` la convierte en el código de salida 3.
- **G.** Dos `abrir` sobre el mismo directorio: el segundo lanza «la cola ya la usa otro proceso o instancia» (`F2-CER-01`).
- **H.**
  - La base sí puede ser un enlace (se resuelve); los subdirectorios no, porque son el contenido de la cola.
  - `tryLock` no espera: un segundo proceso falla enseguida en lugar de colgarse.
  - Alternativa: `flock` externo (`13` §12 e).
- **I.** `F2-CER-01`, `F2-RUT-01` (OMITIDA en Windows) y todas las pruebas con cola.
- **J.** «¿Qué impide que dos servidores escriban en la misma cola?» El cerrojo de `cola.lock`, que el sistema operativo suelta solo si el proceso muere.

> **Modificado el 2026-11-25 (F4, `c7b27fc`; ahora líneas 143–145).** Este `abrir` de 3 parámetros solo delega: `return abrir(directorio, limites, fs, Clasificador.SIN_ANALISIS)`. Toda la lógica de los pasos 1 a 8 está ahora en §5.4a. Lo llaman las pruebas de F2 y F3 y `F4-REG-01`; `Principal` usa el de 4 parámetros.

## 5.4a `public static ColaDurable abrir(Path directorio, Limites limites, SistemaArchivos fs, Clasificador clasificador) throws IOException` (líneas 148–185) — **nuevo el 2026-11-25 (F4)**

- **A.** Fábrica pública y estática.
- **B.** Lo mismo que §5.4, con un clasificador que decide antes de aceptar.
- **C.** Los de §5.4 y `clasificador`.
- **D.** Los pasos 1 a 8 de §5.4, sin cambios, salvo que el paso 8 llama a `new ColaDurable(base, limites, fs, clasificador, canal, lock)`.
- **E.** Lo llaman `Principal.main` (con `new ClasificadorPoliticas(politica)`), el `abrir` de 3 parámetros y las pruebas `F4-INT-*`.
- **F.** Los de §5.4.
- **G.** `ColaDurable.abrir(config.directorioCola(), limites, SistemaArchivos.REAL, new ClasificadorPoliticas(politica))`.
- **H.** Una sobrecarga en lugar de cambiar la firma conserva todas las pruebas de F2 sin tocarlas.
- **I.** `F4-INT-01` a `05`.
- **J.** «¿La recuperación usa el clasificador?» No: los mensajes recuperados ya tienen su estado; el clasificador solo actúa en `confirmar`.

## 5.5 `private static void restringir(Path d) throws IOException` (líneas 147–151)

- **A.** Privado y estático.
- **B.** Fijar 0700 en un directorio, solo en POSIX.
- **C.** `d`.
- **D.** Si el sistema de archivos admite la vista `posix`, `Files.setPosixFilePermissions(d, fromString("rwx------"))`.
- **E.** Lo llama `abrir`.
- **F.** `IOException` si no se pueden cambiar (por ejemplo, el directorio es de otro usuario).
- **G.** Un directorio existente con 0755 pasa a 0700.
- **H.** El atributo de creación lo recorta la `umask` y no se aplica a los directorios que ya existían. Fijarlo explícitamente cubre los dos casos.
- **I.** Sin prueba automática; **PENDIENTE DE VALIDACIÓN UBUNTU**.
- **J.** Sin observaciones.

## 5.6 `private Recuperacion recuperar() throws IOException` (líneas 157–215)

> **Revisión `356406a` (NUEVO-06; en `a3fcdb7` líneas 202–273).** Un archivo de `tmp/` que no se puede borrar ya no aborta el arranque: aviso «cola: no se pudo borrar un temporal (<clase>)» y cuenta como `ignorados`. Los corruptos y huérfanos se apartan con `apartarSilencioso` (§7.5): si falla, cuentan como `ignorados` y quedan donde estaban, **nunca** como aceptados (los vuelve a comprobar `verificar`). Regresión: suite F2.

- **A.** Privado, de instancia.
- **B.** Dejar la cola coherente tras cualquier interrupción, sin borrar nunca un mensaje que pudo recibir `250`.
- **C.** Ninguno.
- **D.**
  1. **`tmp/`:** bucle sobre `listar(tmp)`. Si es un archivo regular (sin seguir enlaces) o un enlace, `Files.delete` y `temporales++`; si no, `ignorados++`.
  2. **`estado/`:** bucle sobre `listar(estado)`:
     - `idDe(p, ".properties")`; si es `null`, `ignorados++` y `continue`;
     - añade el id a `conEstado`;
     - `verificar(id)`: si da -1, lo añade a `malos`; si no, `validos++`, `aceptados++` y `octetos += tamano`.
  3. Bucle sobre `malos`: `apartar(id, corruptos)`. Se apartan **después** del recorrido para no modificar el directorio mientras se lista.
  4. **`mensajes/`:** bucle sobre `listar(mensajes)`: `idDe(p, ".eml")`; si es `null`, `ignorados++`; si el id no está en `conEstado`, `apartar(id, huerfanos)` y `huerfanosMovidos++`.
  5. `octetos += tamanoDe(corruptos) + tamanoDe(huerfanos)`.
  6. Bucle: `fs.sincronizarDirectorio` de los 5 directorios.
  7. Crea el `Recuperacion` y registra la línea `cola: recuperacion …` en INFO.
  8. Si hay corruptos, huérfanos o ignorados, un aviso en WARNING.
  9. Si `!fs.sincronizaDirectorios()`, el aviso de plataforma en WARNING.
  10. Devuelve el resultado.
- **E.** Lo llama el constructor. Llama a `listar`, `idDe`, `verificar`, `apartar`, `tamanoDe` y `fs.sincronizarDirectorio`.
- **F.** `IOException` de `Files.delete`, `listar`, `apartar` o la sincronización: la cola no se abre y `Principal` sale con 3.
- **G.** Ver `F2-REC-01` en `../13_IMPLEMENTACION_F2_COLA_DURABLE.md` §14.
- **H.**
  - Borrar `tmp/` es seguro por la invariante I1: nada de `tmp/` recibió `250`.
  - Apartar en lugar de borrar conserva la evidencia para revisarla.
  - Los apartados cuentan en la cuota porque ocupan disco.
  - Alternativa descartada: borrar los huérfanos, como proponía DP-SMTP-03 (`13` §12 b).
- **I.** `F2-REC-01`, `F2-REC-02`, `F2-RUT-01`, `F2-CON-01` y `F2-PRO-01`.
- **J.** «¿La recuperación puede perder un mensaje aceptado?» No borra nada fuera de `tmp/`. Un par aceptado y coherente queda en su sitio; uno incoherente se aparta, no se borra.

## 5.7 `private long verificar(String id)` (líneas 218–235)

- **A.** Privado, de instancia.
- **B.** Decir si el par estado/contenido de un id es coherente.
- **C.** `id`: ya validado por `idDe`.
- **D.**
  1. Resuelve `estado/<id>.properties` y `mensajes/<id>.eml`.
  2. Si alguno no es un archivo regular (sin seguir enlaces) o el estado pasa de 64 KiB, -1.
  3. `Metadatos.leer(Files.readAllBytes(e), id, limites.maxOctetosMensaje())`.
  4. Si el tamaño del contenido no es `md.octetos()` o su `sha256` no es `md.sha256()`, -1.
  5. Si todo coincide, devuelve el tamaño.
  6. Cualquier `IOException` da -1.
- **E.** Lo llama `recuperar`. Llama a `Files.isRegularFile`, `Files.size`, `Files.readAllBytes`, `Metadatos.leer` y `sha256`.
- **F.** No lanza excepciones: todo fallo es -1.
- **G.** Contenido `12345` con un estado que dice 5 octetos y otra huella → -1 (`F2-REC-01`, caso D).
- **H.** Comprobar el tamaño antes que la huella evita leer entero un archivo que ya se sabe incorrecto. El límite de 64 KiB se comprueba también aquí, antes de `readAllBytes`, para no cargarlo.
- **I.** `F2-REC-01`, `F2-REC-02` y `F2-RUT-01`.
- **J.** «¿Por qué recalcular la huella al arrancar, si es lento?» Porque es lo único que demuestra que el contenido no cambió desde el `250`.

## 5.8 `private void apartar(String id, Path destino) throws IOException` (líneas 237–248)

> **Revisión `356406a`:** sin cambios en su cuerpo (líneas 304–315 en `a3fcdb7`); desde la recuperación se llama a través de `apartarSilencioso` (§7.5).

- **A.** Privado, de instancia.
- **B.** Mover el estado y el contenido de un id a `corruptos/` o `huerfanos/`.
- **C.** `id` y `destino`.
- **D.**
  1. Bucle sobre `estado/<id>.properties` y `mensajes/<id>.eml`, en ese orden:
     - si existe (sin seguir enlaces), calcula el destino con el mismo nombre;
     - si ese nombre ya existe en el destino, le añade `.<System.nanoTime()>`;
     - `fs.mover(origen, d)`.
  2. Registra «cola: mensaje `<id>` apartado a `<directorio>/`» en WARNING.
- **E.** Lo llama `recuperar`. Llama a `fs.mover`.
- **F.** `IOException` de `mover`.
- **G.** Estado `C…` sin contenido: se mueve solo el estado a `corruptos/`.
- **H.**
  - Mover un enlace mueve el enlace, no su destino (`F2-RUT-01`).
  - El sufijo de tiempo evita pisar un apartado anterior con el mismo id.
  - `existe(id)` no mira esos nombres con sufijo; no importa, porque el nombre sin sufijo sigue ocupado.
- **I.** `F2-REC-01`, `F2-REC-02` y `F2-RUT-01`.
- **J.** «¿Qué haces con los apartados?» Nada automático: se revisan a mano. Cuentan en la cuota mientras estén ahí.

## 5.9 `private static List<Path> listar(Path d) throws IOException` (líneas 250–256)

- **A.** Privado y estático.
- **B.** Listar un directorio en una lista.
- **C.** `d`.
- **D.** `try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) { ds.forEach(r::add); }` y devuelve `r`.
- **E.** Lo llaman `recuperar` y `tamanoDe`.
- **F.** `IOException` al abrir; un error durante la iteración llega como `DirectoryIteratorException` (no comprobada).
- **G.** `listar(estado)`.
- **H.** Copiar a una lista permite cerrar el flujo antes de mover archivos del mismo directorio.
- **I.** Indirecta, por todas las de recuperación.
- **J.** Sin observaciones.

## 5.10 `private static String idDe(Path p, String extension)` (líneas 259–266)

- **A.** Privado y estático.
- **B.** Extraer el identificador de un nombre de archivo si es exactamente `<id><extension>`.
- **C.** `p` y `extension`.
- **D.**
  1. Toma el nombre del archivo.
  2. Si no termina en `extension`, `null`.
  3. Quita la extensión y devuelve el resto si `IdCola.valido`; si no, `null`.
- **E.** Lo llama `recuperar`.
- **F.** No lanza excepciones.
- **G.** `notas.txt` → `null`; `ABCDEFGHIJ0123456789.properties` → `ABCDEFGHIJ0123456789`.
- **H.** Los nombres leídos del disco se validan igual que los generados: nunca se construye una ruta con un nombre sin validar.
- **I.** `F2-REC-01` (`notas.txt` ignorado).
- **J.** Sin observaciones.

## 5.11 `private static long tamanoDe(Path d) throws IOException` (líneas 268–276)

- **A.** Privado y estático.
- **B.** Sumar el tamaño de los archivos regulares de un directorio.
- **C.** `d`.
- **D.** Bucle sobre `listar(d)`: si es un archivo regular (sin seguir enlaces), suma `Files.size(p)`.
- **E.** Lo llama `recuperar` para `corruptos/` y `huerfanos/`.
- **F.** `IOException`.
- **G.** Dos archivos de 5 octetos → 10.
- **H.** Los enlaces no suman: su destino no ocupa la cola.
- **I.** `F2-REC-01` («los apartados cuentan en la cuota»).
- **J.** Sin observaciones.

## 5.12 `static String sha256(Path archivo) throws IOException` (líneas 278–287)

- **A.** Estático y de paquete.
- **B.** Calcular la SHA-256 de un archivo por *streaming*.
- **C.** `archivo`.
- **D.**
  1. `digest()`.
  2. `try (InputStream in = Files.newInputStream(archivo, NOFOLLOW_LINKS))`.
  3. Bucle `for (int n; (n = in.read(b)) > 0; ) md.update(b, 0, n)` con un búfer de 64 KiB.
  4. Devuelve `HexFormat.of().formatHex(md.digest())`.
- **E.** Lo llama `verificar`.
- **F.** `IOException`; con `NOFOLLOW_LINKS` sobre un enlace, la apertura falla en lugar de seguirlo (comportamiento del JDK en POSIX; **POR VERIFICAR** en Ubuntu).
- **G.** Un `.eml` de 39 octetos → 64 caracteres hexadecimales.
- **H.** La condición `> 0` es correcta: `InputStream.read` con un búfer no vacío devuelve al menos 1 o -1.
- **I.** `F2-REC-01`, `F2-REC-02` y `F2-PRO-01`.
- **J.** Sin observaciones.

## 5.13 `private static MessageDigest digest()` (líneas 289–295)

- **A.** Privado y estático.
- **B.** Obtener un `MessageDigest` de SHA-256.
- **C.** Ninguno.
- **D.** `MessageDigest.getInstance("SHA-256")`; `NoSuchAlgorithmException` se convierte en `IllegalStateException("el JDK no ofrece SHA-256")`.
- **E.** Lo llama `sha256(Path)`.
- **F.** `IllegalStateException`, imposible en la práctica: todo JDK debe ofrecer SHA-256.
- **G.** No aplica.
- **H.** Igual que `LectorDatos.digest`; no se comparte para no acoplar `cola` y `recepcion` por un ayudante de 6 líneas.
- **I.** La rama de excepción no tiene prueba.
- **J.** Sin observaciones.

## 5.14 `public Borrador abrir(Sobre sobre, String sesion, String ipCliente) throws IOException` (líneas 297–324)

> **Revisión `356406a` (NUEVO-05; en `a3fcdb7` líneas 365–393).** La comprobación de espacio libre se mueve **dentro** del bloque sincronizado y exige `espacioUtil ≥ minLibre + (enCurso + 1) · maxOctetosMensaje` (antes, `minLibre + maxOctetosMensaje` fuera del bloque): N recepciones simultáneas ya no pueden violar `minLibre`. Conservador: lo ya escrito por las recepciones en curso se descuenta dos veces (puede dar `452` antes de lo estricto, nunca llenar el disco).

- **A.** `@Override` de `Aceptacion.abrir`, público.
- **B.** Comprobar las cuotas, reservar un identificador y abrir el borrador, **antes** del `354`.
- **C.**
  - `sobre`: HELO, remitente y destinatarios;
  - `sesion`: `c<n>`;
  - `ipCliente`: la dirección del cliente.
- **D.**
  1. Bloque `synchronized (this)`:
     - si `cerrada`, `IOException("cola cerrada")`;
     - si `aceptados + enCurso.size() >= maxMensajes`, `SinEspacio("maximo de mensajes en cola")`;
     - si `octetos + (long) (enCurso.size() + 1) * maxOctetosMensaje > maxOctetos`, `SinEspacio("cuota de octetos de la cola")`. El `(long)` evita el desbordamiento;
     - bucle `do … while`: `id = ids.nuevo()` mientras `enCurso.contains(id) || existe(id)`;
     - `enCurso.add(id)`.
  2. Fuera del bloque, en un `try`:
     - si `fs.espacioUtil(base) < minLibre + maxOctetosMensaje`, `SinEspacio("espacio libre insuficiente en el disco")`;
     - devuelve `new BorradorDurable(id, sobre, sesion, ipCliente)`.
  3. `catch (IOException | RuntimeException e)`: `liberar(id)` y relanza.
- **E.** Lo llama `SesionSmtp.data`. Llama a `IdCola.nuevo`, `existe`, `fs.espacioUtil`, el constructor de `BorradorDurable` y `liberar`.
- **F.** `SinEspacio` → `452 4.3.1`; cualquier otra `IOException` (incluida «cola cerrada» y un fallo de `crear`) → `451 4.3.0`.
- **G.** Con `maxMensajes = 1` y un aceptado: `SinEspacio` (`F2-LIM-01`).
- **H.**
  - La reserva va dentro del bloque sincronizado para que la comprobación y la reserva sean una sola operación.
  - El espacio libre se consulta fuera para no tener el cerrojo durante una llamada al sistema lenta. Consecuencia: no descuenta las reservas de otras recepciones (`13` §7).
  - `existe` hace E/S dentro del bloque (7 comprobaciones): es breve y garantiza que el id no colisiona con un archivo apartado.
- **I.** `F2-LIM-01`, `02` y `03`, `F2-FAL-01` y `F2-CON-01`.
- **J.** «¿Por qué reservas el tamaño máximo y no el real?» Porque antes del `354` el tamaño real no se conoce; SIZE en MAIL es opcional y no es fiable.

## 5.15 `private boolean existe(String id)` (líneas 326–335)

- **A.** Privado, de instancia.
- **B.** Decir si algún archivo de la cola ya usa ese id.
- **C.** `id`.
- **D.** Bucle sobre 7 rutas: `tmp/<id>.eml`, `tmp/<id>.properties`, `mensajes/<id>.eml`, `estado/<id>.properties`, `corruptos/<id>.eml`, `corruptos/<id>.properties` y `huerfanos/<id>.eml`. Si alguna existe (sin seguir enlaces), `true`. Si ninguna, `false`.
- **E.** Lo llama `abrir(Sobre, …)` dentro del bloque sincronizado.
- **F.** No lanza excepciones (`Files.exists` devuelve `false` si no puede comprobarlo).
- **G.** Prácticamente siempre `false`.
- **H.** No mira `huerfanos/<id>.properties`, porque un huérfano es solo un contenido, ni los nombres con sufijo de `apartar`.
- **I.** Indirecta (`F2-CON-01`).
- **J.** Sin observaciones.

## 5.16 `private synchronized void liberar(String id)` (líneas 337–339)

- **A.** Privado y sincronizado.
- **B.** Quitar la reserva de un id.
- **C.** `id`.
- **D.** `enCurso.remove(id)`.
- **E.** Lo llaman `abrir(Sobre, …)` (si falla) y `BorradorDurable.close`.
- **F.** No lanza excepciones.
- **G.** No aplica.
- **H.** Sincronizado porque `enCurso` es un `HashSet` compartido.
- **I.** `F2-ACE-01`, `F2-ACE-02` y `F2-FAL-01` (`enCurso() == 0` al terminar).
- **J.** Sin observaciones.

## 5.17 `public Recuperacion recuperacion()` (líneas 341–343)

- **A.** Público, sin sincronizar.
- **B.** Devolver el resultado de la recuperación.
- **C.** Ninguno.
- **D.** Devuelve el campo final.
- **E.** Lo usan las pruebas. No tiene llamadores en `main`.
- **F.** No lanza excepciones.
- **G.** `cola.recuperacion().corruptos()`.
- **H.** No necesita `synchronized`: el campo es final y se fija en el constructor.
- **I.** `F2-REC-01`, `F2-REC-02`, `F2-RUT-01`, `F2-CON-01` y `F2-PRO-01`.
- **J.** Sin observaciones.

## 5.18 `public synchronized int aceptados()` (líneas 345–347)

- **A.** Público y sincronizado.
- **B.** Número de mensajes aceptados en la cola.
- **C.** Ninguno.
- **D.** Devuelve `aceptados`.
- **E.** Lo usan las pruebas.
- **F.** No lanza excepciones.
- **G.** 1 tras `F2-ACE-01`.
- **H.** Sincronizado para ver el último valor escrito por otro hilo.
- **I.** `F2-ACE-01`, `F2-ACE-02`, `F2-LIM-01`, `F2-REC-01`, `F2-REC-02` y `F2-ACK-01`.
- **J.** Sin observaciones.

## 5.19 `public synchronized long octetos()` (líneas 349–351)

- **A.** Público y sincronizado.
- **B.** Octetos que cuentan en la cuota (aceptados más apartados).
- **C.** Ninguno.
- **D.** Devuelve `octetos`.
- **E.** Lo usan las pruebas.
- **F.** No lanza excepciones.
- **G.** 39 tras un mensaje de `CONTENIDO`.
- **H.** Igual que `aceptados()`.
- **I.** `F2-LIM-02` y `F2-REC-01`.
- **J.** Sin observaciones.

## 5.20 `public synchronized int enCurso()` (líneas 353–355)

- **A.** Público y sincronizado.
- **B.** Número de recepciones con reserva.
- **C.** Ninguno.
- **D.** Devuelve `enCurso.size()`.
- **E.** Lo usan las pruebas.
- **F.** No lanza excepciones.
- **G.** 0 cuando no hay sesiones en DATA.
- **H.** Permite comprobar que ningún camino deja una reserva tomada.
- **I.** `F2-ACE-01`, `F2-ACE-02`, `F2-FAL-01`, `F2-LIM-03` y todas las `F2-FAL-*` con `falloEnCompromiso`.
- **J.** Sin observaciones.

## 5.21 `public Path directorio()` (líneas 357–359)

- **A.** Público.
- **B.** Devolver la base resuelta.
- **C.** Ninguno.
- **D.** Devuelve `base`.
- **E.** Lo usan las pruebas.
- **F.** No lanza excepciones.
- **G.** `dir.toRealPath()`.
- **H.** Campo final: no necesita sincronización.
- **I.** `F2-CER-01`.
- **J.** Sin observaciones.

## 5.22 `public synchronized void close()` (líneas 361–374)

- **A.** `@Override` de `AutoCloseable`, público y sincronizado.
- **B.** Soltar el cerrojo y no admitir más reservas.
- **C.** Ninguno.
- **D.**
  1. Si ya está cerrada, vuelve (idempotente).
  2. `cerrada = true`.
  3. `cerrojo.release()` y `canalCerrojo.close()`. Una `IOException` se registra en FINE con el nombre de la clase.
- **E.** Lo llaman el *shutdown hook* y la rama de puerto ocupado de `Principal.main`, y las pruebas con *try-with-resources*.
- **F.** No lanza excepciones.
- **G.** `try (ColaDurable cola = ColaDurable.abrir(...)) { … }`.
- **H.** No espera a los borradores abiertos: un compromiso en curso termina solo, y la siguiente reserva recibe «cola cerrada». La durabilidad no depende de este método (`F2-PRO-01`).
- **I.** `F2-CER-01` (tras cerrar, se puede reabrir).
- **J.** «¿Qué pasa si se cierra la cola en mitad de un compromiso?» El compromiso sigue con sus archivos; si la JVM termina antes, la recuperación lo resuelve al arrancar.

---

# 6. `ColaDurable.BorradorDurable`

## 6.0 La clase

`private final class BorradorDurable implements Borrador` (líneas 377–505). Es una clase **interna** (no estática): accede a `tmp`, `mensajes`, `estado`, `fs`, `aceptados`, `octetos` y `liberar` de su `ColaDurable`.

| Campo | Para qué |
|---|---|
| `id`, `sobre`, `sesion`, `ipCliente` | Datos del mensaje |
| `cuerpoTmp`, `estadoTmp`, `cuerpoFinal`, `estadoFinal` | Las 4 rutas: `tmp/<id>.eml`, `tmp/<id>.properties`, `mensajes/<id>.eml` y `estado/<id>.properties` |
| `canal` | El `FileChannel` del contenido |
| `salida` | `BufferedOutputStream` de 64 KiB sobre `Channels.newOutputStream(canal)` |
| `cuerpoPublicado`, `estadoPublicado` | Qué hay que retirar si falla |
| `confirmado`, `cerrado` | Ciclo de vida |

Un borrador lo usa un solo hilo (el de su sesión): sus campos no se sincronizan.

## 6.1 `BorradorDurable(String id, Sobre sobre, String sesion, String ipCliente) throws IOException` (líneas 393–404)

- **A.** Constructor de paquete de la clase interna.
- **B.** Crear `tmp/<id>.eml` y preparar la salida.
- **C.** Los datos del mensaje.
- **D.**
  1. Guarda los 4 datos.
  2. Calcula las 4 rutas.
  3. `canal = fs.crear(cuerpoTmp)`.
  4. `salida = new BufferedOutputStream(Channels.newOutputStream(canal), BUFER)`.
- **E.** Lo llama `ColaDurable.abrir(Sobre, …)`. Llama a `fs.crear`.
- **F.** `IOException` de `crear`; `abrir` libera entonces la reserva.
- **G.** No aplica.
- **H.** El archivo se crea **antes** del `354`: si el disco no deja crear, el cliente recibe 451 sin enviar el contenido (`F2-FAL-01`).
- **I.** `F2-FAL-01` y todas las aceptaciones.
- **J.** Sin observaciones.

## 6.2 `public OutputStream salida()` (líneas 406–409)

- **A.** `@Override`, público.
- **B.** Dar el destino del contenido a `LectorDatos`.
- **C.** Ninguno.
- **D.** Devuelve `salida`.
- **E.** Lo llama `SesionSmtp.data` (`LectorDatos.leer(lector, max, borrador.salida())`).
- **F.** Las escrituras pueden lanzar `IOException` (disco lleno), que `LectorDatos` convierte en `FALLO_DESTINO`.
- **G.** No aplica.
- **H.** El lector escribe sin saber que hay un archivo detrás.
- **I.** `F2-ACE-01` y `F2-DAT-03`.
- **J.** Sin observaciones.

## 6.3 `public Respuesta confirmar(long octetosMensaje, String sha256) throws IOException` (líneas 411–448)

> **F5 y F7 (`a3fcdb7`, líneas 569–624).** (1) La clasificación usa `clasificador.clasificar(cuerpoTmp, sobre, ipCliente)` (F7: la IP real para SPF). (2) Si hay rechazo, tras `deshacer()` se avisa al `observador` (`ObservadorRechazos`, F5) dentro de un `try/catch (RuntimeException)`: el evento es informativo y **nunca** cambia la respuesta SMTP. (3) Si `sobre.tls()` no está vacío, se añade `autenticacion.tls` a los atributos (F7). (4) Cualquier `IOException` o `RuntimeException` (incluido un atributo inválido en `new Metadatos`) → `deshacer()` y relanza; `SesionSmtp.confiar` responde `451 4.3.0`. Ver §7.6 y §7.4.

- **A.** `@Override` de `Borrador.confirmar`, público.
- **B.** Ejecutar el orden de compromiso y devolver el `250` solo si todo terminó.
- **C.**
  - `octetosMensaje`: el tamaño contado por `LectorDatos`;
  - `sha256`: la huella calculada mientras se escribía.
- **D.**
  1. Si `confirmado || cerrado`, `IllegalStateException` (fuera del `try`, sin `deshacer`).
  2. En un `try`:
     - `salida.flush()`;
     - si `canal.size() != octetosMensaje`, `IOException("el tamano escrito no coincide con el leido")`;
     - `fs.forzar(canal)` y `canal.close()`;
     - crea los `Metadatos` con `ACEPTADO`, `Instant.now()` y el sobre;
     - `try (FileChannel e = fs.crear(estadoTmp))`: `ByteBuffer.wrap(md.serializar())`, bucle `while (b.hasRemaining()) e.write(b)` y `fs.forzar(e)`;
     - `fs.mover(cuerpoTmp, cuerpoFinal)`, `cuerpoPublicado = true` y `fs.sincronizarDirectorio(mensajes)`;
     - `fs.mover(estadoTmp, estadoFinal)` (**punto de aceptación**), `estadoPublicado = true` y `fs.sincronizarDirectorio(estado)`;
     - bajo `synchronized (ColaDurable.this)`: `aceptados++` y `octetos += octetosMensaje`;
     - `confirmado = true`;
     - devuelve `new Respuesta("250 2.0.0 OK queued as " + id, id)`.
  3. `catch (IOException | RuntimeException e)`: `deshacer()` y relanza.
- **E.** Lo llama `SesionSmtp.confiar`. Llama a `fs.forzar`, `fs.crear`, `fs.mover`, `fs.sincronizarDirectorio`, `Metadatos` y `deshacer`.
- **F.** `IOException` o `RuntimeException`; `SesionSmtp.confiar` responde `451 4.3.0`. Tabla paso a paso: `../13_IMPLEMENTACION_F2_COLA_DURABLE.md` §4.6.
- **G.** `250 2.0.0 OK queued as K3Q9Z0AB7M2X5C1D8E4F`.
- **H.**
  - La comprobación de tamaño detecta un `flush` incompleto o una escritura perdida.
  - El instante `recibido` es el del compromiso, no el del inicio de DATA.
  - La suma de contadores va al final: un fallo nunca deja la cuota inflada.
- **I.** `F2-ACE-01`, `F2-FAL-02` a `08`, `F2-CON-01`, `F2-ACK-01` y `F2-PRO-01`.
- **J.** «¿Dónde está exactamente el punto de aceptación?» En el `mover` del estado a `estado/`, durable tras el `fsync` de `estado/`. Antes de eso no hay `250`.

> **Modificado el 2026-11-25 (F4, `c7b27fc`; ahora líneas 452–494).** Entre `canal.close()` y la creación de los `Metadatos` (líneas 463–468):
> 1. `Clasificacion cl = clasificador.clasificar(cuerpoTmp, sobre)`: análisis y política sobre el contenido **ya escrito y sincronizado**, antes del punto de aceptación (D-SMTP-F4-01).
> 2. Si `cl.rechazo() != null`: `deshacer()` (borra `tmp/<id>.eml`; todavía no hay nada publicado) y `return new Respuesta(cl.rechazo(), null)`. `confirmado` queda en `false`; el `close()` posterior del `try (borrador)` de `SesionSmtp.data` vuelve a llamar a `deshacer`, que no encuentra nada que borrar, y libera la reserva.
> 3. Si no, los `Metadatos` se crean con `cl.estado()` (en lugar de `ACEPTADO` fijo) y `cl.atributos()`.
> - **E (F4).** Llama además a `Clasificador.clasificar`.
> - **F (F4).** Una `IOException` del clasificador (lectura del temporal) o una `IllegalArgumentException` de `Metadatos` (atributo inválido) caen en el `catch (IOException | RuntimeException e)`: `deshacer()`, relanzar y `451 4.3.0` en `confiar`. Un `Error` no se captura aquí; lo limpia el `close()` del borrador (H-F4-06).
> - **H (F4).** El clasificador se ejecuta fuera de `synchronized (ColaDurable.this)`: dos sesiones pueden analizar a la vez. La reserva de cuota sigue tomada mientras se analiza, así que un rechazo por política no deja la cuota inflada (se libera en `close`).
> - **I (F4).** `F4-INT-01` (RETENIDO), `F4-INT-02` (RECHAZAR y DIFERIR con `sinRastro`), `F4-INT-03` (PENDIENTE_ENTREGA) y `F4-INT-04` (fallo cerrado).

## 6.4 `private void deshacer()` (líneas 454–468)

> **Revisión `356406a` (NUEVO-07; en `a3fcdb7` líneas 630–646).** Borra `estadoFinal` y `cuerpoFinal` si **existen**, aunque los indicadores `estadoPublicado`/`cuerpoPublicado` no llegaran a activarse (un `mover` que lanza después de renombrar). Es seguro: el identificador es exclusivo de este borrador (`abrir` comprobó que no existía). Regresión: suite F2.

- **A.** Privado.
- **B.** Borrar todo lo de este borrador. Solo se llama sin `250`.
- **C.** Ninguno.
- **D.**
  1. `cerrarSilencioso()`.
  2. Si `estadoPublicado`: `borrar(estadoFinal)` y `sincronizarSilencioso(estado)`.
  3. Si `cuerpoPublicado`: `borrar(cuerpoFinal)` y `sincronizarSilencioso(mensajes)`.
  4. `borrar(cuerpoTmp)` y `borrar(estadoTmp)`.
  5. Pone las dos marcas de publicación a `false`.
- **E.** Lo llaman `confirmar` (en el `catch`) y `close` (si no se confirmó).
- **F.** No lanza excepciones: cada paso registra su fallo.
- **G.** Fallo del paso 9: se borran el estado y el contenido publicados.
- **H.**
  - Primero el estado y después el contenido, para no dejar nunca un estado sin contenido (I2).
  - Borrar un estado ya publicado es correcto porque el cliente no recibió `250`. Si el borrado no llega al disco antes de una caída, la recuperación verá un par válido: duplicado, no pérdida.
- **I.** `F2-FAL-02` a `08` (`sinRastro`), `F2-ACE-02` y `F2-LIM-*`.
- **J.** «¿Y si `deshacer` falla a medias?» Lo que quede lo clasifica la recuperación al arrancar: `tmp/` se borra, un contenido solo es huérfano y un par completo es aceptado.

## 6.5 `private void cerrarSilencioso()` (líneas 470–476)

- **A.** Privado.
- **B.** Cerrar el canal del contenido sin lanzar.
- **C.** Ninguno.
- **D.** `canal.close()`; una `IOException` se registra en FINE con el nombre de la clase.
- **E.** Lo llama `deshacer`.
- **F.** No lanza excepciones.
- **G.** No aplica.
- **H.** Cerrar un canal ya cerrado no hace nada, así que se puede llamar tras el paso 4 de `confirmar`. No vacía `salida`: lo no escrito se descarta, que es lo que se quiere.
- **I.** Indirecta, en todas las `F2-FAL-*`.
- **J.** Sin observaciones.

## 6.6 `private void borrar(Path p)` (líneas 478–484)

- **A.** Privado.
- **B.** Borrar un archivo si existe, sin lanzar.
- **C.** `p`.
- **D.** `Files.deleteIfExists(p)`; una `IOException` se registra en WARNING: «no se pudo borrar un archivo del borrador `<id>`; la recuperacion lo apartara».
- **E.** Lo llama `deshacer`.
- **F.** No lanza excepciones.
- **G.** No aplica.
- **H.** El mensaje solo lleva el id, nunca la ruta completa ni datos del correo.
- **I.** La rama de fallo no tiene prueba automática.
- **J.** Sin observaciones.

## 6.7 `private void sincronizarSilencioso(Path d)` (líneas 486–492)

- **A.** Privado.
- **B.** Sincronizar un directorio tras un borrado, sin lanzar.
- **C.** `d`.
- **D.** `fs.sincronizarDirectorio(d)`; una `IOException` se registra en WARNING con el nombre del directorio y el id.
- **E.** Lo llama `deshacer`.
- **F.** No lanza excepciones.
- **G.** No aplica.
- **H.** Hace durable la retirada en lo posible; si falla, el peor caso es un duplicado.
- **I.** En `F2-FAL-08`, la sincronización 7 falla en `confirmar` y la siguiente, la de `deshacer`, funciona. La rama de fallo no tiene prueba propia.
- **J.** Sin observaciones.

## 6.8 `public void close()` (líneas 494–504)

- **A.** `@Override` de `Borrador.close` (y de `AutoCloseable`), público.
- **B.** Terminar el borrador: descartar si no se confirmó y liberar la reserva.
- **C.** Ninguno.
- **D.**
  1. Si `cerrado`, vuelve (idempotente).
  2. `cerrado = true`.
  3. Si `!confirmado`, `deshacer()`.
  4. `liberar(id)`.
- **E.** Lo llama el `try (borrador)` de `SesionSmtp.data`, al salir por cualquier camino.
- **F.** No lanza excepciones (el contrato de `Borrador.close` lo exige).
- **G.** El cliente corta la conexión durante DATA: `close` borra `tmp/<id>.eml` y libera la reserva (`F2-ACE-02`).
- **H.** Junto con el *try-with-resources* de la sesión, garantiza que ningún camino deja archivos ni reservas.
- **I.** `F2-ACE-02`, `F2-LIM-*` y todas las aceptaciones (`enCurso() == 0`).
- **J.** «¿Qué pasa con la reserva tras un `250`?» Se libera aquí, justo después de responder; mientras tanto el mensaje cuenta dos veces en la cuota, lo que la hace más estricta.

---

# 7. Añadidos de la revisión, F5, F6 y F7 (`356406a`, `fc258fb`, `a3fcdb7`; líneas de `a3fcdb7`)

**Quién usa lo nuevo:** `integracion/Outbox` (`identificadores`, `leer`, `sistemaArchivos`, `directorio`, `observarRechazos` vía `Principal`), `integracion/Ordenes` (`leer`, `cambiarEstado`), `integracion/Integracion.contenidoDe` (`leer`, `contenido`), `entrega/EntregaMaildir` (`identificadores`, `leer`, `contenido`, `cambiarEstado`, `sistemaArchivos`, `Metadatos.entrega/con`), `integracion/PoliticasRemotas` y `Ordenes` (`SistemaArchivos.reemplazar`), `politicas/ClasificadorPoliticas` (`clasificar` de 3 argumentos). **Controles nuevos:** `leer` y `contenido` validan el id con `IdCola.valido` (sin rutas); `cambiarEstado` es comparar-y-cambiar sincronizado y durable, y **nunca** toca el contenido.

## 7.1 `EstadoMensaje` — valores de F5 (líneas 14–31)
- **A.** Enum de 8 valores: `ACEPTADO`, `PENDIENTE_ENTREGA`, `RETENIDO` (F2/F4) y `LIBERADO`, `ENTREGADO`, `ENTREGA_FALLIDA`, `RECHAZADO`, `DIFERIDO` (F5).
- **B.** Estados de un mensaje aceptado y, para `RECHAZADO`/`DIFERIDO`, de los eventos de rechazo.
- **C.** No aplica. **D.** Solo valores; `values`/`valueOf` implícitos.
- **E.** `Ordenes.resolver`, `EntregaMaildir.ejecutar/entregar`, `Outbox.pendientes/filtrado/rechazado/rechazo`, `Metadatos.leer`.
- **F.** `valueOf` desconocido → `IOException` en `Metadatos.leer`.
- **G.** Transiciones del Javadoc: `RETENIDO → LIBERADO` (LIBERAR), `PENDIENTE_ENTREGA|LIBERADO → ENTREGADO|ENTREGA_FALLIDA` (F6), `PENDIENTE_ENTREGA|LIBERADO → RETENIDO` (RETENER); `ACEPTADO → RETENIDO` también lo admite `Ordenes`.
- **H.** `RECHAZADO` y `DIFERIDO` **nunca** están en `estado/`: solo en `outbox/rechazos/` (no se aceptaron). Liberado ≠ entregado.
- **I.** `F5-ORD-01`, `F6-ENT-*`, `F5-OUT-04`. **J.** «¿Un `ENTREGA_FALLIDA` se reintenta?» No; los destinatarios entregados constan por destinatario y los fallidos son permanentes.

## 7.2 `SistemaArchivos.reemplazar(Path origen, Path destino)` (líneas 31–38, `default`)
- **A.** Método por defecto público; `IOException`.
- **B.** Renombrado atómico que **sí** sustituye un destino existente (nueva versión de un estado o de una caché).
- **C.** Origen (temporal ya forzado) y destino.
- **D.** `Files.move(origen, destino, ATOMIC_MOVE, REPLACE_EXISTING)`: `rename(2)` en POSIX; `MoveFileEx` con reemplazo en Windows.
- **E.** `ColaDurable.cambiarEstado`, `PoliticasRemotas.escribirDurable`, `Ordenes.escribirDurable`.
- **F.** `AtomicMoveNotSupportedException` si cruza sistemas de archivos; `IOException`.
- **G.** `tmp/<id>.cambio` → `estado/<id>.properties`.
- **H.** Quien lee ve el archivo viejo o el nuevo, nunca uno a medias. `mover` sigue sin reemplazar para los casos en que un destino existente es un error.
- **I.** `F5-COL-01`, `F5-POL-*`, `F5-ORD-*`. **J.** «¿Por qué `default`?» Las implementaciones de prueba (`PruebasCola.Falla`, la anónima de `PruebasF6`) no tienen que cambiar.

## 7.3 `Metadatos.entrega(int n)` (167–169) y `Metadatos.con(EstadoMensaje nuevo, Map<String,String> cambios)` (172–182)
- **A.** Públicos de instancia.
- **B.** Estado de entrega del destinatario `n` (1..N); copia con otro estado y atributos combinados.
- **C.** `n`; estado nuevo y cambios (valor vacío = eliminar el atributo).
- **D.** `entrega`: `atributos.getOrDefault("entrega.<n>.estado", "PENDIENTE")`. `con`: `TreeMap` de los atributos actuales; por cambio, vacío → `remove`, si no `put`; nuevo `Metadatos` con los mismos campos de control (pasa por el compacto: se revalidan claves, valores y `entrega.*.estado`).
- **E.** `entrega`: `serializar`, `Outbox.entrega`, `EntregaMaildir.entregar`, pruebas. `con`: `ColaDurable.cambiarEstado`, `EntregaMaildir.entregar` (estado previsto).
- **F.** `con` lanza `IllegalArgumentException` con un atributo fuera de los espacios (`ajeno.clave`, `F5-COL-01`) o un estado de entrega inválido.
- **G.** `md.con(LIBERADO, Map.of("orden.liberar.id", id))`.
- **H.** Inmutabilidad: el registro original no cambia; los campos de control (id, recepción, remitente, destinatarios, octetos, huella, sesión, IP) no se pueden alterar con `con`.
- **I.** `F5-COL-01`, `F6-ENT-03`, `F6-OUT-01`. **J.** «¿Por qué un valor vacío borra?» Para quitar `entrega.siguiente` al terminar sin otro método.

## 7.4 `ColaDurable.Clasificador.clasificar(Path contenido, Sobre sobre, String ipCliente)` (líneas 101–103, `default`)
A: método por defecto público; `IOException`. B: clasificar con la IP real del cliente (SPF). C: contenido en `tmp/`, sobre, IP literal. D: por defecto llama a `clasificar(contenido, sobre)` (ignora la IP). E: lo llama `BorradorDurable.confirmar` (línea 581); lo sobrescribe `ClasificadorPoliticas`. F: `IOException`. G: `SIN_ANALISIS` lo hereda. H: mantener la interfaz funcional (una sola abstracta) y compatible con F4. I: `F7-POL-01`. J: «¿De dónde sale la IP?» De `socket.getInetAddress()` en `SesionSmtp.data`, pasada a `abrir` y guardada en el borrador.

## 7.5 `private boolean apartarSilencioso(String id, Path destino)` (294–302) — **revisión `356406a`**
A: privado. B: apartar sin abortar el arranque (NUEVO-06). C: id y destino (`corruptos/` o `huerfanos/`). D: `apartar(id, destino)`; `true`; `IOException` → aviso «cola: no se pudo apartar <id> (<clase>); queda sin aceptar» y `false`. E: `recuperar`. F: no lanza. G: un archivo sin permisos → `ignorados+1`. H: un archivo no debe dejar sin servicio al servidor; lo no apartado nunca se toma como aceptado. I: suite F2 (regresión). J: «¿Se pierde el archivo?» No: queda donde estaba.

## 7.6 `ObservadorRechazos` y `observarRechazos` (líneas 434–444) — **F5**
- **`@FunctionalInterface public interface ObservadorRechazos { void rechazado(Sobre sobre, String sesion, String ipCliente, String respuesta, Map<String,String> atributos); }`** — A: interfaz pública funcional. B: recibir los mensajes **no** aceptados por la política. C: sobre, sesión, IP, respuesta (`550 …`/`451 …`), atributos de análisis y decisión. D: lo implementa `Outbox.rechazado`. E: llamado por `BorradorDurable.confirmar` tras `deshacer()`. F: una `RuntimeException` se registra y no cambia la respuesta. G: RECHAZAR `@spam.test` (`F5-OUT-04`). H: `cola` no importa `integracion`. I: `F5-OUT-04`. J: «¿Bloquea la sesión?» Hace un `fsync` pequeño dentro de DATA (mejor esfuerzo).
- **`private volatile ObservadorRechazos observador`** (440) y **`public void observarRechazos(ObservadorRechazos o)`** (442–444) — A–J: asigna el observador (`volatile`: lo leen los hilos de sesión); lo llama `Principal.main` (línea 111) solo con integración; `F5-OUT-04`; «¿y sin observador?» Los rechazos no se informan.

## 7.7 `public SistemaArchivos sistemaArchivos()` (430–432)
A–J: público; devuelve `fs`; lo usan `Outbox`, `Ordenes` y `EntregaMaildir` para escribir con las mismas garantías (y los mismos fallos inyectados en pruebas, `F6-ENT-05`); «¿por qué no `REAL` directamente?» Para que las pruebas puedan inyectar fallos.

## 7.8 `public List<String> identificadores()` (447–457)
A: público; `IOException`. B: ids con estado publicado, ordenados. C: ninguno. D: lista `estado/`; `idDe(p, ".properties")` válido → añade; ordena. E: `Outbox.pendientes`, `EntregaMaildir.ejecutar`. F: `IOException` al listar. G: `[0K3…, 9ZA…]`. H: el id es aleatorio, así que el orden no da prioridad a los más antiguos (comentario del código). I: `F5-OUT-*`, `F6-*`. J: «¿Incluye los temporales?» No: solo `estado/`.

## 7.9 `public java.util.Optional<Metadatos> leer(String id)` (460–472)
A: público; `IOException`. B: estado de un mensaje. C: id. D: id no válido → vacío; no existe como archivo regular (sin seguir enlaces) → vacío; tamaño > `MAX_OCTETOS_ARCHIVO` → `IOException("estado demasiado grande")`; `Metadatos.leer(bytes, id, maxOctetosMensaje)`. E: `Outbox`, `Ordenes`, `Integracion.contenidoDe`, `EntregaMaildir`, `cambiarEstado`, pruebas. F: `IOException` (corrupto). G: `leer("AAAAAAAAAAAAAAAAAAAA")` → vacío (`F5-ORD-01`). H: un id de la API no puede formar rutas (`IdCola.valido`: 20 `[0-9A-Z]`). I: `F5-*`, `F6-*`. J: «¿Y si lo lee mientras otro hilo lo reemplaza?» `rename` es atómico: ve el viejo o el nuevo.

## 7.10 `public Path contenido(String id)` (475–480)
A–J: público; id inválido → `IllegalArgumentException`; devuelve `mensajes/<id>.eml` (sin comprobar existencia); lo usan `Integracion.contenidoDe` y `EntregaMaildir.entregar` (que comprueban tamaño y SHA-256); `F5-CON-01`, `F6-ENT-06`; «¿se puede modificar?» El contenido es inmutable: nada en el código lo reescribe.

## 7.11 `public synchronized java.util.Optional<Metadatos> cambiarEstado(String id, Set<EstadoMensaje> desde, EstadoMensaje nuevo, Map<String,String> cambios)` (490–517)
- **A.** Público, sincronizado; `IOException`.
- **B.** Transición durable y atómica con comparar-y-cambiar.
- **C.** Id, estados de partida aceptados, estado nuevo, cambios de atributos.
- **D.** 1) cola cerrada → `IOException("cola cerrada")`; 2) `leer(id)`; vacío o estado fuera de `desde` → `Optional.empty()`; 3) `actual.con(nuevo, cambios)` y `serializar`; > `MAX_OCTETOS_ARCHIVO` → `IOException`; 4) borra `tmp/<id>.cambio` previo; `fs.crear` + escribir + `fs.forzar`; 5) `fs.reemplazar(tmp/<id>.cambio → estado/<id>.properties)`; 6) `fs.sincronizarDirectorio(estado)`; 7) devuelve el nuevo.
- **E.** `Ordenes.resolver`, `EntregaMaildir.entregar`, pruebas.
- **F.** `IOException`; `IllegalArgumentException` de `con`.
- **G.** `cambiarEstado(id, {PENDIENTE_ENTREGA}, RETENIDO, {orden.retener.id=x})` conserva el SHA-256 (`F5-COL-01`).
- **H.** Una caída en medio deja el estado anterior completo; el `tmp/<id>.cambio` lo borra la recuperación al arrancar (todo `tmp/` se limpia). `synchronized` sobre la cola serializa las transiciones entre el hilo de integración y cualquier otro.
- **I.** `F5-COL-01`, `F5-ORD-01`, `F6-ENT-*`. **J.** «¿Puede cambiar el contenido?» No: solo escribe en `estado/`.

## 7.12 F8 (`767a315`): `EstadoMensaje.PENDIENTE_EVALUACION`, `EstadoMensaje.BLOQUEADO` y el espacio `evaluacion.` de `Metadatos` — **nuevo**

> **Historial:** `a3fcdb7` tenía 8 valores y 5 espacios de atributos. Ahora 10 y 6. Los dos valores se insertan **antes** de `RECHAZADO` y `DIFERIDO` (líneas 26–36 de `EstadoMensaje.java`); el orden no importa porque el estado se guarda por **nombre** (`estado.name()` y `EstadoMensaje.valueOf`), nunca por ordinal. Un archivo de estado escrito por F7 sigue leyéndose igual.

### `PENDIENTE_EVALUACION` (línea 26–31)
- **A.** Valor del enum público. **B.** F8: mensaje aceptado (ya recibió `250`) que espera el veredicto de las dos IA de IncideSec; **no se entrega, no se libera y no se retiene por orden**.
- **C–D.** No aplica; lo asigna `Evaluaciones.pendiente` al envolver el clasificador (cuando la política decidió `PENDIENTE_ENTREGA` o `RETENIDO`).
- **E.** Lo leen `Evaluaciones.pendientesDeEnvio/entrada/resolver`, `Ordenes.resolver` (`NO_APLICABLE`/`NO_EN_HOLD`), `Outbox.filtrado` (por `default`: usa `decision.accion`). `EntregaMaildir.ejecutar` lo **ignora** (solo mira `PENDIENTE_ENTREGA` y `LIBERADO`).
- **F.** `valueOf` desconocido en un lector antiguo → `IOException`: F7 **no** sabría leer un estado `PENDIENTE_EVALUACION` (no hay marcha atrás sin migrar).
- **G.** Transiciones (solo desde este estado, con comparar-y-cambiar de `cambiarEstado`): `→ PENDIENTE_ENTREGA` (`ENTREGAR`+`LEGITIMO`), `→ RETENIDO` (`RETENER_LIBERABLE`+`LEGITIMO`), `→ BLOQUEADO` (`RETENER_NO_LIBERABLE`+`SPAM`, o `BLOQUEAR`+`PHISHING|MALWARE_INDICIO`).
- **H.** Es el **fallo cerrado** de F8: un backend caído, una IA que no responde o un veredicto incoherente dejan el mensaje aquí; nunca se entrega por defecto.
- **I.** `F8-EVA-01`, `F8-EVA-02`, `F8-EVA-04`. **J.** «¿Cuánto tiempo puede estar así?» Sin límite: no hay caducidad ni purga (H-F8-01, `16_EVALUACION_F8_Y_PERFIL_F9.md` §6).

### `BLOQUEADO` (línea 32–36)
- **A.** Valor del enum. **B.** F8: retenido **no liberable** por veredicto (spam, phishing o indicio de malware); se conserva como evidencia en `mensajes/` con su SHA-256; el detalle está en `evaluacion.*`.
- **E.** Lo asigna `Evaluaciones.resolver`; lo ven `Ordenes.resolver` (`NO_LIBERABLE` para LIBERAR, `NO_APLICABLE` para RETENER) y `EntregaMaildir` (lo ignora). **F.** Igual que arriba.
- **G.** Estado final: ninguna transición sale de aquí por código de F8 (`F8-EVA-02`: `ENTREGAR`+`LEGITIMO` posterior da `ESTADO_NO_EVALUABLE` y el estado sigue `BLOQUEADO`).
- **H.** Nunca se genera un rebote ni un `550` después del `250` (doc 22 §2): un bloqueo es una **cuarentena**. Distinto de `RETENIDO`, que sí se libera por orden.
- **I.** `F8-EVA-02`, `F8-EVA-03`, `F8-EVA-04`. **J.** «¿Se puede liberar un bloqueado a mano?» No hay orden ni método para ello; solo editar el archivo de estado fuera del programa (y entonces la huella del original sigue siendo comprobable).

### `Metadatos`: espacio `evaluacion.` (líneas 47–50)
- **A.** `ESPACIOS` (paquete, `List<String>`) gana `"evaluacion."` y `CLAVE_ATRIBUTO` pasa a `(analisis|decision|orden|entrega|autenticacion|evaluacion)\.[A-Za-z0-9.]{1,60}`; el comentario de la constante añade «evaluacion: F8».
- **B.** Permitir guardar y leer los atributos que `Evaluaciones.resolver` escribe sin que puedan pisar campos de control (`estado`, `sha256`…).
- **D.** Atributos que se guardan: `evaluacion.veredicto.id` (UUID del veredicto), `evaluacion.veredicto`, `evaluacion.categoria`, `evaluacion.motor` (solo si `versionMotor` casa con `[A-Za-z0-9._-]{1,40}`) y `evaluacion.instante`. Los valores siguen sujetos a `VALOR_ATRIBUTO` (ASCII imprimible ≤ 8192) y el total a `MAX_ATRIBUTOS = 512`.
- **E.** `Metadatos.leer` (línea 155: recoge las claves de cualquiera de los 6 espacios) y el constructor compacto (línea 61). **F.** `IllegalArgumentException("atributo no valido")` → `IOException` al leer.
- **G.** `evaluacion.categoria=PHISHING`. **H.** Sin el espacio nuevo, `new Metadatos(...)` rechazaría el atributo y `cambiarEstado` fallaría. **I.** `F8-EVA-02` (`bloqueado.atributos().get("evaluacion.categoria")`).
- **J.** «¿Por qué un espacio de nombres y no campos nuevos?» Un archivo de estado mantiene su forma y un lector solo ve `evaluacion.*` como atributos opcionales.

# Cómo explicarlo en voz alta (F8, ≈ 1 minuto)

«La cola guarda cada mensaje con un estado. F8 añade dos: `PENDIENTE_EVALUACION`, donde entra todo lo aceptado cuando la evaluación es obligatoria y de donde solo saca un veredicto autenticado de IncideSec, y `BLOQUEADO`, el destino del spam, el phishing y los indicios de malware: es una cuarentena que conserva el original como evidencia y que ninguna orden libera. El estado se guarda por nombre, así que no cambia el formato; los datos del veredicto van en atributos `evaluacion.*`. El estado cerrado es la regla: si algo falla, el correo espera.»

# Preguntas difíciles (F8, cola)

1. **¿Qué pasa con un mensaje que se queda en `PENDIENTE_EVALUACION` para siempre?** Nada lo caduca ni lo purga (H-F8-01); ocupa el cupo de la cola (`maxMensajesCola`) y queda a la espera de un operador.
2. **¿Un archivo de estado de F8 se puede leer con el JAR de F7?** No: `valueOf` fallaría con los valores nuevos (`IOException` en `Metadatos.leer`); cómo lo trataría la recuperación (¿corrupto?) es POR_VERIFICAR.
3. **¿Quién garantiza que solo salga de `PENDIENTE_EVALUACION` una vez?** `cambiarEstado` con `desde = {PENDIENTE_EVALUACION}`: es comparar-y-cambiar sincronizado y durable.
