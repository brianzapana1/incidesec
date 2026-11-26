# F4 — `analisis/`: `Indicador`, `Analisis` y `AnalizadorMensaje`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-25, commit local `c7b27fc`). PENDIENTE DE VALIDACIÓN UBUNTU.** Código en `smtp/src/main/java/com/incidesec/smtp/analisis/`, leído con `git show c7b27fc:<ruta>`; las líneas citadas son las de `c7b27fc`. Inventario contrastado con `javap -p` sobre `smtp/target/classes` (compilado desde `c7b27fc`). Diseño, límites y pruebas: `../15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md`.

Plantilla A–J por elemento, como en `07_COLA.md`: **A** firma y anotaciones; **B** propósito; **C** parámetros; **D** ejecución paso a paso; **E** llamadores y llamados; **F** errores, excepciones y respuestas; **G** ejemplo; **H** por qué así y alternativas; **I** pruebas; **J** pregunta de defensa.

| Archivo | Líneas | Contenido |
|---|---:|---|
| `Indicador.java` | 54 | Enum con 17 valores, campo `peso`, constructor y `peso()` |
| `Analisis.java` | 53 | Record de 5 componentes, record anidado `Adjunto`, constructor compacto, `adjuntosSha256` y `comoAtributos` |
| `AnalizadorMensaje.java` | 472 | Clase final con 9 constantes, los records `Cabecera` y `Seccion` (con `valor` y `cuantas`), la clase `Acumulado`, constructor privado y 21 métodos estáticos |

Dependencias del paquete:
- `analisis` **no importa** ningún otro paquete de IncideSec: recibe octetos y una cadena, y devuelve un `Analisis`;
- lo usan `politicas.ClasificadorPoliticas` (llama a `analizar`) y `politicas.Politica` (lee `Analisis` e `Indicador`);
- solo JDK: `java.nio.charset`, `java.security`, `java.util`, `java.util.regex` y `java.util.stream`. Ninguna dependencia nueva en el `pom.xml`.

> **Historial (2026-11-25, `08c129c`):** `AnalizadorMensaje.hoja` compara el `filename` de `Content-Disposition` con el `name` de `Content-Type` (H-DOC-F5F7-05): §3.13 y §4.1/§4.5. `AnalizadorMensaje.java` pasa a 586 líneas; **`hoja` ocupa ahora 270–302** y los métodos posteriores se desplazan 7 líneas respecto de `a3fcdb7`. Ningún otro método de este archivo cambió; las líneas de las demás secciones siguen siendo las de `a3fcdb7`/`c7b27fc` (aproximadas).
>
> **Actualizado el 2026-11-25 (revisión `356406a` y F5 `fc258fb`; líneas de `a3fcdb7`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** `AnalizadorMensaje.java` pasa a 579 líneas. La revisión corrige NUEVO-01/02/04 y H-F4-01/02/03/04 en `separar`, `parte`, `hoja`, `revisarExtensiones`, `nombreArchivo` y `parametros`, y añade `nombreArchivo` de 3 argumentos, `continuaciones`, `palabrasCodificadas`, `parametros` de 2 argumentos y la constante `PALABRA_CODIFICADA`. F5 quita el `private` de `Acumulado`, `partesMultipart` y `decodificar` para reutilizarlos en el **nuevo** `ExtractorContenido.java` (143 líneas, A–J en `10_INTEGRACION.md` §7). `Indicador` y `Analisis` no cambian. Lo nuevo, con A–J, en **§4**; las secciones de §3 llevan una nota donde cambian.

---

# 1. `Indicador.java`

## 1.0 El tipo

`public enum Indicador` (líneas 9–54). Sin imports.

- **A.** Enum público con 17 valores, cada uno con un argumento entero: `ISC_SIN_FROM(3)`, `ISC_FROM_MULTIPLE(3)`, `ISC_SIN_DATE(1)`, `ISC_SIN_MESSAGE_ID(1)`, `ISC_CABECERA_MALFORMADA(2)`, `ISC_REPLY_TO_DISTINTO(2)`, `ISC_REMITENTE_SOBRE_DISTINTO(1)`, `ISC_MIME_MALFORMADO(3)`, `ISC_LIMITE_ANALISIS(2)`, `ISC_ADJUNTO(0)`, `ISC_ADJUNTO_EJECUTABLE(6)`, `ISC_ADJUNTO_MACROS(4)`, `ISC_DOBLE_EXTENSION(4)`, `ISC_HTML(0)`, `ISC_URL(0)`, `ISC_URL_IP(3)` e `ISC_ERROR_ANALISIS(0)`. Campo `private final int peso`.
- **B.** Catálogo cerrado de las pistas que el análisis local puede producir, con su peso para la puntuación.
- **C.** No aplica.
- **D.** Cada constante llama al constructor con su peso al cargar la clase. `values()` y `valueOf` son implícitos.
- **E.** Lo usan `AnalizadorMensaje` (añade valores a `Acumulado.indicadores`), `Analisis` (conjunto de indicadores), `Politica.esIndicador` (valida los nombres de la política) y `Politica.Regla.cumple` (compara nombres). `ClasificadorPoliticas` crea `ISC_ERROR_ANALISIS`.
- **F.** No lanza.
- **G.** `Indicador.ISC_URL_IP.peso()` → 3.
- **H.** El prefijo `ISC_` los separa de los símbolos de Rspamd (comentario del enum y H-INT-18). Un enum, y no cadenas sueltas, hace que una política con un nombre inexistente se rechace al cargar. Los pesos 0 son informativos: sirven para reglas por indicador sin subir la puntuación. Alternativa: pesos en el archivo de política (más flexible, pero la huella de la política tendría que incluirlos y la puntuación dejaría de ser comparable entre políticas).
- **I.** Todas las pruebas `F4-*`; `F4-POL-02` rechaza `BAYES_SPAM`.
- **J.** «¿Por qué `ISC_HTML` pesa 0?» Porque el HTML no es sospechoso en sí: un boletín legítimo lo usa. Se marca para que una regla lo combine con otra condición, como hace `advertir-html` con `dominiosDestino`.

## 1.1 `Indicador(int peso)` (líneas 47–49)

- **A.** Constructor de enum (implícitamente privado).
- **B.** Guardar el peso de cada valor.
- **C.** `peso`: entero fijo de la tabla del código.
- **D.** `this.peso = peso`.
- **E.** Lo llama la JVM al inicializar cada constante. Nadie más puede llamarlo.
- **F.** No lanza.
- **G.** `ISC_ADJUNTO_EJECUTABLE(6)` deja `peso = 6`.
- **H.** El peso vive en el código, no en la configuración: cambiarlo es un cambio revisado y probado.
- **I.** Indirecta: `F4-MIM-01` (puntuación 10 = 0 + 6 + 4) y `F4-CAB-02` (1).
- **J.** «¿Se puede cambiar el peso sin recompilar?» No, a propósito.

## 1.2 `public int peso()` (líneas 51–53)

- **A.** Público, de instancia.
- **B.** Devolver el peso.
- **C.** Ninguno.
- **D.** `return peso`.
- **E.** Lo llama `AnalizadorMensaje.analizar` (`mapToInt(Indicador::peso).sum()`).
- **F.** No lanza.
- **G.** `ISC_SIN_FROM.peso()` → 3.
- **H.** Accesor simple; el campo es privado para que nadie lo cambie.
- **I.** `F4-CAB-01` (puntuación 0) y `F4-MIM-01` (10).
- **J.** «¿Cuántas veces suma un indicador que aparece 3 veces?» Una: el análisis guarda un conjunto.

---

# 2. `Analisis.java`

## 2.0 El record

`public record Analisis(Set<Indicador> indicadores, int puntuacion, int partes, List<Adjunto> adjuntos, int urls)` (líneas 20–53).

Imports: `EnumSet`, `LinkedHashMap`, `List`, `Map`, `Set` y `Collectors`.

- **A.** Record público de 5 componentes.
- **B.** Resultado del análisis **sin contenido**: ni asunto, ni texto, ni direcciones; solo indicadores, recuentos y huellas.
- **C.** `indicadores` (conjunto), `puntuacion` (suma de pesos, escala propia), `partes` (partes MIME recorridas; la raíz cuenta como una), `adjuntos` (como mucho `MAX_ADJUNTOS`), `urls` (enlaces contados en partes de texto).
- **D.** Ver el constructor compacto (§2.2).
- **E.** Lo crean `AnalizadorMensaje.analizar` y `ClasificadorPoliticas.clasificar` (fallo cerrado). Lo leen `Politica.Regla.cumple` y `ClasificadorPoliticas` (`comoAtributos`).
- **F.** Ver §2.2.
- **G.** `Analisis[indicadores=[ISC_HTML], puntuacion=0, partes=1, adjuntos=[], urls=0]`.
- **H.** Un record es inmutable y compara por valor, lo que facilita las pruebas (`igual(Set.of(), …)`). Alternativa: devolver el `Acumulado` mutable (expondría el estado interno).
- **I.** Todas las `F4-CAB`, `F4-MIM`, `F4-URL` y `F4-POL-03` (construye `Analisis` a mano).
- **J.** «¿Por qué el resultado no lleva el asunto?» Porque se guarda en el estado de la cola y se registra; el asunto es contenido del usuario.

## 2.1 `public record Adjunto(String nombre, String tipo, long octetos, String sha256)` (líneas 28–29)

- **A.** Record anidado público, sin cuerpo.
- **B.** Metadatos de un adjunto.
- **C.** `nombre` saneado (`[A-Za-z0-9._-]`, ≤ 100, vacío si no tenía); `tipo` MIME en minúsculas; `octetos` del contenido **decodificado**; `sha256` en hexadecimal en minúsculas.
- **D.** Solo el constructor canónico implícito.
- **E.** Lo crea `AnalizadorMensaje.hoja`. Lo leen `adjuntosSha256` y `comoAtributos`.
- **F.** No valida: confía en `hoja`, que ya sanea.
- **G.** `Adjunto("factura.pdf.exe", "application/octet-stream", 7, "<64 hex>")` en `F4-MIM-01`.
- **H.** El tamaño y la huella del decodificado identifican el archivo real.
- **I.** `F4-MIM-01`, `F4-MIM-05`, `F4-POL-03`.
- **J.** «¿Por qué el nombre saneado y no el original?» Porque va a un archivo de estado ASCII; el original puede tener cualquier carácter.

## 2.2 Constructor compacto `public Analisis { … }` (líneas 31–34)

- **A.** Constructor compacto de record.
- **B.** Hacer inmutables las colecciones recibidas.
- **C.** Los 5 componentes.
- **D.**
  1. `indicadores`: si está vacío, `Set.of()`; si no, `Set.copyOf(EnumSet.copyOf(indicadores))`. `EnumSet.copyOf` falla con una colección vacía que no sea `EnumSet`, por eso el caso vacío va aparte.
  2. `adjuntos = List.copyOf(adjuntos)`.
- **E.** Lo invocan `AnalizadorMensaje.analizar`, `ClasificadorPoliticas.clasificar` y las pruebas.
- **F.** `NullPointerException` si `indicadores` o `adjuntos` son `null` o contienen `null` (`copyOf`).
- **G.** Un `EnumSet` mutable del acumulador pasa a ser un `Set` inmutable.
- **H.** El orden de iteración de `Set.copyOf` no está garantizado; `comoAtributos` ordena por nombre para que el texto sea estable.
- **I.** Indirecta en todas las `F4-*`.
- **J.** «Si el acumulador cambia después, ¿cambia el `Analisis`?» No: se copia.

## 2.3 `public List<String> adjuntosSha256()` (líneas 37–39)

- **A.** Público, de instancia.
- **B.** Las huellas de los adjuntos en orden de aparición.
- **C.** Ninguno.
- **D.** `adjuntos.stream().map(Adjunto::sha256).toList()`.
- **E.** Lo llaman `Politica.Regla.cumple` (condición `adjuntosSha256`) y `comoAtributos`.
- **F.** No lanza.
- **G.** `["9f…", "a1…"]`.
- **H.** Método derivado para no repetir el `stream` en dos sitios.
- **I.** `F4-POL-03` (regla por huella).
- **J.** «¿Una regla por huella coincide si el adjunto está en base64?» Sí: la huella es del contenido decodificado.

## 2.4 `public Map<String, String> comoAtributos()` (líneas 42–52)

- **A.** Público, de instancia.
- **B.** Convertir el análisis en atributos `analisis.*` para el estado de la cola.
- **C.** Ninguno.
- **D.** Crea un `LinkedHashMap` y añade, en este orden: `analisis.indicadores` (nombres ordenados y unidos por comas), `analisis.puntuacion`, `analisis.partes`, `analisis.urls`, `analisis.adjuntos` (número), `analisis.adjuntosSha256` (huellas por comas) y `analisis.adjuntosNombres` (nombres por comas).
- **E.** Lo llama `ClasificadorPoliticas.clasificar`. `Metadatos` valida claves y valores.
- **F.** No lanza.
- **G.** `analisis.indicadores=ISC_ADJUNTO,ISC_ADJUNTO_EJECUTABLE,ISC_DOBLE_EXTENSION`, `analisis.puntuacion=10`.
- **H.** Todos los valores son ASCII (nombres de enum, números, hexadecimal y nombres saneados). Ordenar los indicadores hace el texto independiente del orden del conjunto. Los nombres de archivo pueden revelar algo personal (H-F4-10).
- **I.** `F4-INT-01` y `F4-INT-04` leen `analisis.indicadores` del estado.
- **J.** «¿Qué pasa si un nombre saneado contiene una coma?» No puede: `sanear` solo deja `[A-Za-z0-9._-]`.

---

# 3. `AnalizadorMensaje.java`

## 3.0 La clase

`public final class AnalizadorMensaje` (líneas 27–472).

Imports: `ByteArrayOutputStream`, `StandardCharsets`, `MessageDigest`, `NoSuchAlgorithmException`, `ArrayList`, `Arrays`, `Base64`, `EnumSet`, `HashMap`, `HexFormat`, `List`, `Locale`, `Map`, `Set`, `Matcher` y `Pattern`.

| Miembro | Valor | Para qué |
|---|---|---|
| `public static final int MAX_CABECERAS` | 200 | Cabeceras guardadas por entidad |
| `public static final int MAX_PARTES` | 100 | Partes recorridas en total |
| `public static final int MAX_PROFUNDIDAD` | 5 | Anidamiento de `multipart` |
| `public static final int MAX_ADJUNTOS` | 50 | Adjuntos guardados |
| `static final int MAX_BOUNDARY` | 70 | RFC 2046 §5.1.1 |
| `static final Set<String> EJECUTABLES` | 25 extensiones | Indicador `ISC_ADJUNTO_EJECUTABLE` |
| `static final Set<String> MACROS` | 9 extensiones | Indicador `ISC_ADJUNTO_MACROS` |
| `private static final Pattern URL` | `(?i)\bhttps?://(\[[^\]\s]{1,64}\]\|[^\s/:?#"'<>\[\]]+)` | Esquema http(s) y el anfitrión: IPv6 entre corchetes (hasta 64) o un nombre sin `/ : ? #`, comillas, ángulos ni corchetes. `(?i)` sin distinguir mayúsculas; `\b` exige un límite de palabra antes de `http` |
| `private static final Pattern ANFITRION_NUMERICO` | `(?i)(0x[0-9a-f]+\|[0-9]+)(\.(0x[0-9a-f]+\|[0-9]+)){0,3}` | De 1 a 4 grupos decimales o hexadecimales separados por puntos: `10.0.0.1`, `2130706433`, `0x7f.0.0.1` |
| `private static final Pattern NOMBRE_CABECERA` | `[\x21-\x39\x3B-\x7E]+` | Caracteres imprimibles del 33 al 126 salvo `:` (0x3A), RFC 5322 §2.2 |
| `private static final Pattern BASE64` | `[A-Za-z0-9+/=\r\n\t ]*` | Alfabeto base64 más saltos y blancos |

- **A.** Clase final, sin estado: todos los métodos son estáticos.
- **B.** Análisis local y acotado de un mensaje guardado, solo con el JDK.
- **C.** No aplica.
- **D.** Punto de entrada `analizar`; el resto son ayudantes.
- **E.** Lo usa `ClasificadorPoliticas` (referencia `AnalizadorMensaje::analizar`) y las pruebas `PruebasPoliticas`.
- **F.** Regla de diseño (comentario de la clase): ante una estructura inválida marca un indicador y sigue; **nunca lanza por el contenido**. La única excepción posible es `IllegalStateException` si el JDK no tiene SHA-256.
- **G.** Ver §3.5.
- **H.** Trabaja sobre `byte[]` con índices (`int inicio, int fin`) y no sobre cadenas, para no copiar el mensaje en cada nivel. Decodifica cada línea con ISO-8859-1 (un carácter por octeto, sin errores de decodificación posibles). Alternativa: Jakarta Mail, dependencia no autorizada.
- **I.** `F4-CAB-*`, `F4-MIM-*`, `F4-URL-01`, `F4-FUZ-01`.
- **J.** «¿Por qué ISO-8859-1 y no UTF-8?» Porque ISO-8859-1 asigna un carácter a cada uno de los 256 octetos: nunca falla ni cambia la longitud, así que los índices del `String` coinciden con los del `byte[]`.

## 3.1 `record Cabecera(String nombre, String valor)` (líneas 47–48)

- **A.** Record anidado privado del paquete, sin cuerpo.
- **B.** Una cabecera desplegada.
- **C.** `nombre` en minúsculas; `valor` sin los saltos de plegado y sin blancos a los extremos.
- **D.** Constructor canónico implícito.
- **E.** Lo crea `agregar`; lo leen `Seccion.valor` y `Seccion.cuantas`.
- **F.** No valida.
- **G.** `Cabecera("subject", "una  linea plegada")`.
- **H.** Nombre en minúsculas: los nombres de cabecera no distinguen mayúsculas (RFC 5322 §1.2.2).
- **I.** `F4-CAB-02`.
- **J.** «¿`FROM:` y `From:` son la misma cabecera?» Sí: ambos se guardan como `from`.

## 3.2 `record Seccion(List<Cabecera> cabeceras, int cuerpoInicio, int fin)` (líneas 51–64)

- **A.** Record anidado privado del paquete.
- **B.** Las cabeceras de una entidad (el mensaje o una parte) y el rango `[cuerpoInicio, fin)` de su cuerpo dentro del `byte[]`.
- **C.** `cabeceras`, `cuerpoInicio` (primer octeto del cuerpo), `fin` (exclusivo).
- **D.** Constructor canónico implícito; métodos `valor` y `cuantas`.
- **E.** Lo crea `separar`; lo usan `analizar`, `parte` y `hoja`.
- **F.** No lanza.
- **G.** `Seccion([from, to, date…], 180, 260)`.
- **H.** Índices en lugar de copiar el cuerpo.
- **I.** Indirecta en todas las `F4-*` del analizador.
- **J.** «¿Por qué no se copia el cuerpo?» Para no duplicar el mensaje en cada nivel de anidamiento.

### 3.2.1 `String valor(String nombre)` (líneas 52–59)

- **A.** De instancia, visibilidad de paquete.
- **B.** El valor de la **primera** cabecera con ese nombre, o `null`.
- **C.** `nombre` en minúsculas.
- **D.** Bucle `for` sobre `cabeceras`; devuelve el primer `valor()` cuyo nombre coincide con `equals`; si no hay, `null`.
- **E.** Lo llaman `analizar` (`date`, `message-id`, `from`, `reply-to`), `parte` (`content-type`) y `hoja` (`content-disposition`, `content-transfer-encoding`).
- **F.** No lanza.
- **G.** `valor("date")` → `Wed, 25 Nov 2026 10:00:00 -0400`.
- **H.** La primera, porque es la que leen la mayoría de los clientes de correo; un `From` repetido se marca aparte con `cuantas`.
- **I.** `F4-CAB-01`.
- **J.** «Si hay dos `Content-Type`, ¿cuál se usa?» El primero.

### 3.2.2 `long cuantas(String nombre)` (líneas 61–63)

- **A.** De instancia, visibilidad de paquete.
- **B.** Cuántas cabeceras tienen ese nombre.
- **C.** `nombre` en minúsculas.
- **D.** `cabeceras.stream().filter(c -> c.nombre().equals(nombre)).count()`.
- **E.** Lo llama `analizar` para `from`.
- **F.** No lanza.
- **G.** Dos `From` → 2 → `ISC_FROM_MULTIPLE`.
- **H.** `long` porque es lo que devuelve `count()`.
- **I.** `F4-CAB-01`.
- **J.** «¿Por qué importa un `From` repetido?» Porque distintos clientes muestran uno u otro: el usuario puede ver un remitente distinto del que se comprobó.

## 3.3 `private static final class Acumulado` (líneas 67–72)

> **F5 (`fc258fb`):** pasa a `static final class Acumulado` (visibilidad de paquete) para que `ExtractorContenido` cree el suyo. Mismos campos.

- **A.** Clase anidada privada, final, sin métodos (constructor implícito).
- **B.** Estado mutable de **un** análisis.
- **C.** Campos: `final EnumSet<Indicador> indicadores = EnumSet.noneOf(Indicador.class)`, `final List<Analisis.Adjunto> adjuntos = new ArrayList<>()`, `int partes`, `int urls`.
- **D.** No tiene lógica.
- **E.** Lo crea `analizar` y lo reciben casi todos los ayudantes como último parámetro.
- **F.** No aplica.
- **G.** Tras `F4-MIM-01`: `indicadores = {ISC_ADJUNTO, ISC_ADJUNTO_EJECUTABLE, ISC_DOBLE_EXTENSION}`, `partes = 3`.
- **H.** Pasar un acumulador evita devolver tuplas desde cada método recursivo. Lo usa un solo hilo (comentario), así que no necesita sincronización. `EnumSet` es un conjunto compacto (un mapa de bits) para enums.
- **I.** Indirecta.
- **J.** «¿Pueden dos sesiones compartir un `Acumulado`?» No: cada llamada a `analizar` crea el suyo.

## 3.4 `private AnalizadorMensaje()` (líneas 74–75)

- **A.** Constructor privado vacío.
- **B.** Impedir instanciar una clase de utilidades.
- **C.** Ninguno.
- **D.** Nada.
- **E.** Nadie lo llama.
- **F.** No aplica.
- **G.** `new AnalizadorMensaje()` no compila fuera de la clase.
- **H.** Patrón habitual de clase de utilidades (como `LectorDatos`).
- **I.** No aplica.
- **J.** «¿Por qué no es una interfaz?» Porque es una única implementación sin estado; la interfaz la da `BiFunction` en `ClasificadorPoliticas`.

## 3.5 `public static Analisis analizar(byte[] mensaje, String remitenteSobre)` (líneas 81–108)

- **A.** Público y estático.
- **B.** Analizar un mensaje completo.
- **C.** `mensaje`: el contenido guardado (sin *dot-stuffing*, `CR LF` en cada línea); `remitenteSobre`: la ruta de `MAIL FROM`, vacía para `<>`.
- **D.**
  1. Crea un `Acumulado`.
  2. `raiz = separar(mensaje, 0, mensaje.length, a)`.
  3. `froms = raiz.cuantas("from")`: 0 → `ISC_SIN_FROM`; más de 1 → `ISC_FROM_MULTIPLE`.
  4. Sin `date` → `ISC_SIN_DATE`; sin `message-id` → `ISC_SIN_MESSAGE_ID`.
  5. `dominioFrom = dominio(valor("from"))` y `dominioReplyTo = dominio(valor("reply-to"))`; si los dos existen y son distintos → `ISC_REPLY_TO_DISTINTO`.
  6. `dominioSobre = dominio(remitenteSobre)`; si existe junto con `dominioFrom` y es distinto → `ISC_REMITENTE_SOBRE_DISTINTO`.
  7. `parte(mensaje, raiz, 0, a)`: recorre la estructura MIME.
  8. `puntuacion = suma de peso()` de los indicadores.
  9. Devuelve `new Analisis(a.indicadores, puntuacion, a.partes, a.adjuntos, a.urls)`.
- **E.** Lo llama `ClasificadorPoliticas.clasificar` (vía `BiFunction`) y las pruebas (`PruebasPoliticas.analizar`). Llama a `separar`, `Seccion.cuantas`, `Seccion.valor`, `dominio` y `parte`.
- **F.** No lanza por el contenido (`F4-FUZ-01`). `NullPointerException` si `mensaje` o `remitenteSobre` son `null` (el remitente nunca lo es: `Sobre` usa `""` para `<>`).
- **G.** `Subject: x\r\n\r\nhola\r\n` → `{ISC_SIN_FROM, ISC_SIN_DATE, ISC_SIN_MESSAGE_ID}`, puntuación 5, 1 parte.
- **H.** Las comprobaciones de cabeceras solo miran la raíz: las de las partes son de MIME, no del mensaje. Alternativa: comparar con el sobre la dirección completa; se compara el dominio, que es lo que comprobaría SPF/DMARC en F7.
- **I.** `F4-CAB-01`, `F4-CAB-02`, `F4-MIM-01`.
- **J.** «Con `MAIL FROM:<>`, ¿se marca `ISC_REMITENTE_SOBRE_DISTINTO`?» No: `dominio("")` es `null` y no se compara (`F4-CAB-02`).

## 3.6 `private static int finDeLinea(byte[] m, int desde, int fin)` (líneas 111–118)

- **A.** Privado y estático.
- **B.** Índice del `CR` de la siguiente secuencia `CR LF` desde `desde`, o `fin` si no hay.
- **C.** `m` (mensaje), `desde` (inicio de búsqueda), `fin` (límite exclusivo).
- **D.** Bucle `for (i = desde; i + 1 < fin; i++)`: si `m[i] == '\r'` y `m[i + 1] == '\n'`, devuelve `i`. Al terminar, `fin`.
- **E.** Lo llaman `separar` y `partesMultipart`.
- **F.** No lanza (la condición `i + 1 < fin` evita salir del rango).
- **G.** En `ab\r\ncd`, desde 0 → 2.
- **H.** Busca `CR LF` y no `LF`, porque el contenido guardado ya tiene `CR LF` estricto (F1/F2 rechazan los sueltos). Un `LF` aislado dentro de una codificación no corta la línea.
- **I.** Indirecta en todas las del analizador.
- **J.** «¿Qué pasa si la última línea no termina en `CR LF`?» Devuelve `fin` y la línea llega hasta el final.

## 3.7 `private static int siguienteLinea(int finLinea, int fin)` (líneas 120–122)

- **A.** Privado y estático.
- **B.** Inicio de la línea siguiente.
- **C.** `finLinea` (índice del `CR`), `fin`.
- **D.** `Math.min(finLinea + 2, fin)`: salta `CR LF` sin pasarse.
- **E.** Lo llaman `separar` y `partesMultipart`.
- **F.** No lanza.
- **G.** `siguienteLinea(2, 6)` → 4.
- **H.** El `min` evita índices mayores que `fin` cuando la línea final no tiene `CR LF`.
- **I.** Indirecta.
- **J.** «¿Por qué un método para una suma?» Para no repetir el `min` en cinco sitios y equivocarse en uno.

## 3.8 `static Seccion separar(byte[] m, int inicio, int fin, Acumulado a)` (líneas 128–161)

> **Revisión `356406a` (NUEVO-01, BLOQUEANTE para F6; líneas 128–164 en `a3fcdb7`):** una línea sin `nombre:` válido **ya no corta** la lectura de cabeceras: se marca `ISC_CABECERA_MALFORMADA`, se salta la línea (`pos = siguienteLinea`) y se sigue. Antes (`break`), el resto se trataba como cuerpo y un `Content-Type` posterior quedaba sin ver (adjunto invisible y ENTREGAR). El indicador activa el suelo `SUELO_ANALISIS_INCOMPLETO` (`09_POLITICAS.md` §4). El Javadoc del método conserva la frase antigua («se toma como inicio del cuerpo»), que ya no describe el código (INFORMATIVO). Prueba: `REV-MIM-01`. Lo usa también `ExtractorContenido`.

- **A.** Estático, visibilidad de paquete.
- **B.** Separar las cabeceras y el cuerpo de la entidad `[inicio, fin)`.
- **C.** `m`, `inicio`, `fin`, `a`.
- **D.**
  1. `cabeceras` vacía, `actual = null` (valor en construcción), `nombre = null`, `pos = inicio`.
  2. Bucle `while (pos < fin)`: `fl = finDeLinea(…)`, `linea` en ISO-8859-1.
  3. Línea vacía → `pos` pasa a la siguiente y `break`: empieza el cuerpo.
  4. Empieza por espacio o tabulador y hay una cabecera en curso → plegado: `actual.append(linea)` (se quita solo el `CR LF`) y `continue`.
  5. `dosPuntos = indexOf(':')`. Si es `≤ 0` o el nombre no cumple `NOMBRE_CABECERA` → `ISC_CABECERA_MALFORMADA` y `break` **sin avanzar `pos`**: esa línea y el resto son cuerpo.
  6. Si había una cabecera en curso, `agregar` la guarda.
  7. Nuevo `nombre` en minúsculas (`Locale.ROOT`) y `actual` con lo que sigue a `:`.
  8. Avanza `pos`.
  9. Tras el bucle, guarda la última cabecera en curso.
  10. Devuelve `new Seccion(cabeceras, min(pos, fin), fin)`.
- **E.** Lo llaman `analizar` (raíz) y `parte` (cada parte de un `multipart`). Llama a `finDeLinea`, `siguienteLinea` y `agregar`.
- **F.** No lanza.
- **G.** `esto no es cabecera` tras las cabeceras válidas → `ISC_CABECERA_MALFORMADA` (`F4-CAB-02`).
- **H.** `Locale.ROOT` evita el problema de la «i» turca en `toLowerCase`. Una línea de continuación sin cabecera previa (`actual == null`) cae en el paso 5 y se marca malformada.
- **I.** `F4-CAB-02`, `F4-CAB-03`.
- **J.** «¿Una parte sin cabeceras es válida?» Sí: empieza con una línea vacía, no hay cabeceras y todo es cuerpo (RFC 2046 lo permite; el tipo por defecto es `text/plain`).

## 3.9 `private static void agregar(List<Cabecera> cabeceras, String nombre, StringBuilder valor, Acumulado a)` (líneas 163–169)

- **A.** Privado y estático.
- **B.** Guardar una cabecera respetando `MAX_CABECERAS`.
- **C.** La lista, el nombre, el valor acumulado y el acumulador.
- **D.** Si ya hay 200 → `ISC_LIMITE_ANALISIS` y vuelve. Si no, `add(new Cabecera(nombre, valor.toString().strip()))`.
- **E.** Lo llama `separar`.
- **F.** No lanza.
- **G.** La cabecera 201 de `F4-CAB-03` no se guarda.
- **H.** El límite es por entidad. Las cabeceras siguientes se siguen leyendo (para encontrar el cuerpo), pero no se guardan: la memoria de la lista queda acotada.
- **I.** `F4-CAB-03`.
- **J.** «¿Puede un atacante esconder el `From` en la cabecera 201?» Se guardaría solo si fuera de las primeras 200; si no, falta el `From` y se marcan `ISC_SIN_FROM` e `ISC_LIMITE_ANALISIS`.

## 3.10 `private static void parte(byte[] m, Seccion s, int profundidad, Acumulado a)` (líneas 172–197)

> **Revisión `356406a` (líneas 175–221 en `a3fcdb7`).** (1) NUEVO-04: si la entidad tiene más de un `Content-Type`, `Content-Disposition` o `Content-Transfer-Encoding` → `ISC_MIME_MALFORMADO`. (2) Los parámetros se leen con `parametros(tipoCompleto, a)` (marca repetidos). (3) H-F4-03: `message/rfc822` deja de ser hoja opaca: se trata como hoja (por si tiene nombre) **y** se analiza por dentro con `parte(separar(cuerpo), profundidad + 1)`; con un `Content-Transfer-Encoding` distinto de `7bit`/`8bit`/`binary` → `ISC_MIME_MALFORMADO` (RFC 2046 §5.2.1); en el tope de profundidad → `ISC_LIMITE_ANALISIS`. (4) NUEVO-03: un boundary ausente, vacío o > 70 sigue marcando `ISC_MIME_MALFORMADO`, que ahora activa el suelo. Pruebas: `REV-MIM-03`, `REV-MIM-04`, `REV-MIM-05`.

- **A.** Privado, estático y recursivo.
- **B.** Recorrer una entidad: dividir un `multipart` o analizar una hoja.
- **C.** `m`, la `Seccion`, la `profundidad` (0 en la raíz) y el acumulador.
- **D.**
  1. Si `a.partes >= MAX_PARTES` → `ISC_LIMITE_ANALISIS` y vuelve.
  2. `a.partes++`.
  3. `tipoCompleto = s.valor("content-type")`, `tipo = tipo(tipoCompleto)`, `parametros = parametros(tipoCompleto)`.
  4. Si `tipo` empieza por `multipart/`:
     - `profundidad >= MAX_PROFUNDIDAD` → `ISC_LIMITE_ANALISIS` y vuelve;
     - `boundary` ausente, vacío o de más de 70 → `ISC_MIME_MALFORMADO` y vuelve;
     - por cada rango de `partesMultipart`, `parte(m, separar(m, r[0], r[1], a), profundidad + 1, a)`; y vuelve.
  5. Si no, `hoja(m, s, tipo, parametros, a)`.
- **E.** Lo llaman `analizar` y él mismo. Llama a `Seccion.valor`, `tipo`, `parametros`, `partesMultipart`, `separar` y `hoja`.
- **F.** No lanza. La recursión está acotada por `MAX_PROFUNDIDAD` (6 marcos como mucho).
- **G.** `F4-MIM-02`: raíz `multipart/mixed` (1) → `multipart/alternative` (2) → `text/plain` (3) y `text/html` (4).
- **H.** Contar la parte **antes** de dividir hace que la raíz cuente y que el tope también frene un `multipart` con miles de partes vacías. Solo se divide `multipart/*`: `message/rfc822` es una hoja (H-F4-03).
- **I.** `F4-MIM-02`, `F4-MIM-03`, `F4-MIM-04`.
- **J.** «¿Puede un mensaje anidado provocar `StackOverflowError`?» No: a partir de 5 niveles la rama no se abre.

## 3.11 `private static List<int[]> partesMultipart(byte[] m, int inicio, int fin, String boundary, Acumulado a)` (líneas 203–235)

> **F5 (`fc258fb`):** pasa a visibilidad de paquete (líneas 227–259 en `a3fcdb7`) para `ExtractorContenido.recorrer`. Cuerpo igual.

- **A.** Privado y estático.
- **B.** Rangos de octetos de las partes de un `multipart` (RFC 2046 §5.1.1).
- **C.** `m`, el rango del cuerpo, el `boundary` y el acumulador.
- **D.**
  1. `delimitador = "--" + boundary`; `rangos` vacía; `abierta = -1`; `cerrado = false`.
  2. Bucle por líneas: `linea = stripFinal(…)`; `esCierre = linea.equals(delimitador + "--")`.
  3. Si es delimitador o cierre: si había una parte abierta, añade `{abierta, max(abierta, pos - 2)}` (el `CR LF` anterior pertenece al delimitador). Si es cierre, `cerrado = true` y `break`. Si no, `abierta` = inicio de la línea siguiente.
  4. Avanza a la línea siguiente.
  5. Sin cierre → `ISC_MIME_MALFORMADO` y, si hay una parte abierta con contenido, se añade hasta `fin`.
  6. Sin ninguna parte → `ISC_MIME_MALFORMADO`.
  7. Devuelve `rangos`.
- **E.** Lo llama `parte`. Llama a `finDeLinea`, `stripFinal` y `siguienteLinea`.
- **F.** No lanza. `max(abierta, pos - 2)` evita un rango negativo con una parte vacía.
- **G.** `--b1`, `Content-Type: text/plain`, vacía, `hola`, `--b1--` → un rango con la parte.
- **H.** El preámbulo (antes del primer delimitador) y el epílogo (tras el cierre) se ignoran, como manda la RFC. Analizar la parte abierta aunque falte el cierre evita que un atacante esconda un adjunto quitando el `--b--`.
- **I.** `F4-MIM-03` (sin cierre, sin *boundary*), `F4-MIM-01`.
- **J.** «¿Qué pasa si el *boundary* aparece dentro del contenido de un adjunto?» Se tomaría como delimitador; por eso los generadores eligen *boundaries* que no aparecen en el contenido. En base64 no puede aparecer `--`.

## 3.12 `private static String stripFinal(String s)` (líneas 238–244)

- **A.** Privado y estático.
- **B.** Quitar espacios y tabuladores **finales** (*transport padding*).
- **C.** `s`.
- **D.** Bucle hacia atrás mientras el último carácter sea `' '` o `'\t'`; devuelve `substring(0, i)`.
- **E.** Lo llama `partesMultipart`.
- **F.** No lanza.
- **G.** `"--b1  "` → `"--b1"`.
- **H.** No usa `String.strip()` porque `strip` también quita los blancos iniciales y otros caracteres Unicode: un delimitador con un espacio delante **no** es válido.
- **I.** Indirecta.
- **J.** «¿Por qué solo al final?» Porque la RFC solo admite el relleno detrás del delimitador.

## 3.13 `private static void hoja(byte[] m, Seccion s, String tipo, Map<String, String> parametrosTipo, Acumulado a)` (líneas 270–302 desde `08c129c`; 246–270 en F4)

> **Historial (`08c129c`, H-DOC-F5F7-05):** se añadieron las líneas 278–284 (el paso 2b de abajo). Prueba: `REV2-03`.

> **Revisión `356406a` (NUEVO-02, BLOQUEANTE para F6; líneas 270–294 en `a3fcdb7`).** `ISC_ADJUNTO` y `revisarExtensiones` se aplican a **todo** adjunto, también por encima de `MAX_ADJUNTOS`; el tope solo limita la lista guardada en el estado (y añade `ISC_LIMITE_ANALISIS`). Antes, desde el adjunto 51 no se revisaba la extensión. Los parámetros de `Content-Disposition` se leen con `parametros(disp, a)` y el nombre con `nombreArchivo(disp, tipo, a)` (continuaciones y RFC 2047). Prueba: `REV-MIM-02`.

- **A.** Privado y estático.
- **B.** Analizar una entidad que no es `multipart`.
- **C.** `m`, la `Seccion`, el `tipo` en minúsculas, los parámetros de `Content-Type` y el acumulador.
- **D.**
  1. `text/html` → `ISC_HTML`.
  2. `disposicion = valor("content-disposition")`, sus parámetros y `nombre = nombreArchivo(…)`.
  2b. **(`08c129c`)** `nombreTipo = nombreArchivo(Map.of(), parametrosTipo, a)`: el nombre que dice **solo** `Content-Type` (`name=`). Si `nombre` y `nombreTipo` no son nulos y **difieren** (sin distinguir mayúsculas): `ISC_MIME_MALFORMADO` y `revisarExtensiones(nombreTipo en minúsculas)`. Motivo: cada cliente de correo puede mostrar el uno o el otro; con `filename="factura.pdf"` y `name="factura.exe"` antes solo se revisaba `factura.pdf`. Ahora se revisan **los dos** y la ambigüedad es un indicador de suelo de retención.
  3. `adjunto = tipo(disposicion).equals("attachment") || nombre != null`.
  4. `codificacion` = `content-transfer-encoding` en minúsculas, o `7bit` si falta.
  5. `contenido = decodificar(…)`.
  6. Si es adjunto: con 50 ya → `ISC_LIMITE_ANALISIS`; si no, `ISC_ADJUNTO`, `revisarExtensiones(nombre en minúsculas)` y `adjuntos.add(new Adjunto(sanear(nombre), tipo, contenido.length, sha256(contenido)))`.
  7. Si `tipo` empieza por `text/`, `contarEnlaces(new String(contenido, ISO_8859_1))`.
- **E.** Lo llama `parte`. Llama a `Seccion.valor`, `parametros`, `nombreArchivo`, `tipo`, `decodificar`, `revisarExtensiones`, `sanear`, `sha256` y `contarEnlaces`.
- **F.** No lanza.
- **G.** `text/plain; name=t.txt` en quoted-printable → adjunto (por el nombre) con la huella del texto decodificado (`F4-MIM-05`). `Content-Type: application/octet-stream; name="factura.exe"` + `Content-Disposition: attachment; filename="factura.pdf"` → `ISC_ADJUNTO_EJECUTABLE` **y** `ISC_MIME_MALFORMADO` (`REV2-03`).
- **H.** Un nombre de archivo basta para tratar la parte como adjunto, aunque diga `inline`: es lo que el usuario podría guardar. Los enlaces se buscan en el texto **decodificado**, para que un quoted-printable no los esconda. Un `text/*` con nombre cuenta como adjunto **y** se le buscan enlaces.
- **I.** `F4-MIM-01`, `F4-MIM-02`, `F4-MIM-05`.
- **J.** «¿Se buscan enlaces en un PDF adjunto?» No: solo en partes `text/*`.

## 3.14 `static void revisarExtensiones(String nombre, Acumulado a)` (líneas 272–287)

> **Revisión `356406a` (H-F4-04; líneas 296–318 en `a3fcdb7`).** (1) Si hay `:` en posición > 0, se revisa **también** lo anterior (recursión): `factura.exe:flujo` (flujo alternativo de NTFS) se detecta. (2) Se quitan los puntos, espacios y tabuladores **finales** antes de partir por `.`: `factura.exe.` y `factura.exe ` se detectan (Windows los ignora al abrir). Prueba: `REV-EXT-01`.

- **A.** Estático, visibilidad de paquete.
- **B.** Marcar extensiones ejecutables, de macros y dobles.
- **C.** `nombre` en minúsculas (vacío si no tenía).
- **D.**
  1. `trozos = nombre.split("\\.", -1)` (`-1` conserva los trozos vacíos finales).
  2. Menos de 2 trozos (sin punto) → vuelve.
  3. `ultima = trozos[último].strip()`.
  4. Si está en `EJECUTABLES` → `ISC_ADJUNTO_EJECUTABLE`; y si hay 3 trozos o más y el penúltimo no está vacío → `ISC_DOBLE_EXTENSION`.
  5. Si está en `MACROS` → `ISC_ADJUNTO_MACROS`.
- **E.** Lo llama `hoja`.
- **F.** No lanza.
- **G.** `factura.pdf.exe` → ejecutable y doble; `a..exe` → solo ejecutable (penúltimo vacío); `.exe` → ejecutable.
- **H.** El `strip()` de la última extensión atrapa `factura.exe ` (con espacio). Un punto final (`factura.exe.`) deja la última vacía y **no** se marca (H-F4-04). La lista es corta y explícita, no exhaustiva.
- **I.** `F4-MIM-01`, `F4-MIM-05`.
- **J.** «¿`informe.docx.pdf` es doble extensión?» No para este indicador: solo se marca la doble extensión cuando la última es ejecutable.

## 3.15 `static String nombreArchivo(Map<String, String> disposicion, Map<String, String> tipo)` (líneas 290–300)

> **Revisión `356406a` (líneas 321–323 en `a3fcdb7`):** ahora solo delega en `nombreArchivo(disposicion, tipo, new Acumulado())` (§4.1); el cuerpo descrito abajo es el de F4 y lo sustituye el de 3 argumentos.

- **A.** Estático, visibilidad de paquete.
- **B.** El nombre de archivo de una parte.
- **C.** Parámetros de `Content-Disposition` y de `Content-Type`.
- **D.**
  1. Si hay `filename*`: toma lo que sigue a la **última** comilla simple (salta `UTF-8''`) y lo pasa por `porcentaje`.
  2. Si no, `filename`.
  3. Si no, el `name` de `Content-Type`, o `null`.
- **E.** Lo llama `hoja`. Llama a `porcentaje`.
- **F.** No lanza.
- **G.** `filename*=UTF-8''nota%2Edocm` → `nota.docm` (`F4-MIM-05`).
- **H.** `filename*` tiene preferencia (RFC 2231 §4). No une continuaciones (H-F4-02) ni decodifica RFC 2047 (H-F4-01). El juego de caracteres se ignora: cada `%XX` se convierte en el carácter Latin-1 de ese octeto, suficiente para encontrar el punto y la extensión.
- **I.** `F4-MIM-01`, `F4-MIM-05`.
- **J.** «Si `filename` y `filename*` difieren, ¿cuál gana?» `filename*`.

## 3.16 `private static String porcentaje(String s)` (líneas 302–314)

- **A.** Privado y estático.
- **B.** Decodificar `%XX`.
- **C.** `s`.
- **D.** Recorre los caracteres; ante `%` seguido de dos cifras hexadecimales (`hex(...) >= 0`) añade el carácter `(char) (alto * 16 + bajo)` y salta 2; si no, copia el carácter.
- **E.** Lo llama `nombreArchivo`. Llama a `hex`.
- **F.** No lanza: un `%` incompleto se copia tal cual.
- **G.** `nota%2Edocm` → `nota.docm`; `100%` → `100%`.
- **H.** Decodificación tolerante: el objetivo es descubrir la extensión, no reproducir el nombre exacto.
- **I.** `F4-MIM-05`.
- **J.** «¿`%2e` en minúsculas funciona?» Sí: `Character.digit` acepta mayúsculas y minúsculas.

## 3.17 `static String sanear(String nombre)` (líneas 317–323)

- **A.** Estático, visibilidad de paquete.
- **B.** Nombre apto para el estado: solo `[A-Za-z0-9._-]`, como mucho 100.
- **C.** `nombre`, posiblemente `null`.
- **D.** `null` → `""`. Si no, `replaceAll("[^A-Za-z0-9._-]", "_")` y corta a 100.
- **E.** Lo llama `hoja`.
- **F.** No lanza.
- **G.** `nómina 2026.pdf` → `n_mina_2026.pdf`.
- **H.** El estado es ASCII y separa los nombres por comas: el saneado garantiza que un nombre no rompe el formato (`Metadatos.VALOR_ATRIBUTO`).
- **I.** `F4-MIM-01`, `F4-MIM-05`.
- **J.** «¿El saneado afecta a la detección?» No: las extensiones se revisan antes, sobre el nombre original en minúsculas.

## 3.18 `static String tipo(String valor)` (líneas 326–333)

- **A.** Estático, visibilidad de paquete.
- **B.** El tipo MIME sin parámetros, en minúsculas.
- **C.** El valor de `Content-Type` (o de `Content-Disposition`), posiblemente `null`.
- **D.** `null` → `text/plain`. Si no, lo anterior al primer `;`, sin blancos y en minúsculas; vacío → `text/plain`.
- **E.** Lo llaman `parte` (tipo de la entidad) y `hoja` (tipo de la disposición: `attachment` o `inline`).
- **F.** No lanza.
- **G.** `Multipart/Mixed; boundary=b1` → `multipart/mixed`.
- **H.** RFC 2045 §5.2: sin `Content-Type`, el tipo es `text/plain`. Reutilizarlo para `Content-Disposition` da `text/plain` cuando falta, que no es `attachment`.
- **I.** Indirecta en todas.
- **J.** «Una parte sin `Content-Type`, ¿se analiza?» Sí, como `text/plain`: se le buscan enlaces.

## 3.19 `static Map<String, String> parametros(String valor)` (líneas 336–374)

> **Revisión `356406a` (líneas 438–440 en `a3fcdb7`):** ahora delega en `parametros(valor, new Acumulado())` (§4.4); el cuerpo de abajo pasa a ese método, con una diferencia: un parámetro repetido (`putIfAbsent` devuelve no nulo) marca `ISC_MIME_MALFORMADO` (NUEVO-04).

- **A.** Estático, visibilidad de paquete.
- **B.** Los parámetros `; nombre=valor` de una cabecera (RFC 2045 §5.1).
- **C.** El valor de la cabecera, posiblemente `null`.
- **D.**
  1. `null` → mapa vacío.
  2. `i` = primer `;`. Bucle mientras haya `;`: busca `=`; sin `=` → `break`.
  3. `nombre` entre `;` y `=`, sin blancos y en minúsculas.
  4. Salta blancos tras `=`.
  5. Valor entre comillas: copia hasta la comilla de cierre, tratando `\` como escape del carácter siguiente; luego busca el siguiente `;`.
  6. Valor simple: hasta el siguiente `;` o el final.
  7. `putIfAbsent(nombre, valor.strip())`: se queda con el **primero** de un nombre repetido.
- **E.** Lo llaman `parte` y `hoja`.
- **F.** No lanza; una comilla sin cerrar toma hasta el final.
- **G.** `attachment; filename="factura.pdf.exe"` → `{filename=factura.pdf.exe}`.
- **H.** Implementación propia y tolerante. Un `;` dentro de un valor entre comillas no corta el valor. No une continuaciones RFC 2231.
- **I.** Indirecta en `F4-MIM-*`; `F4-FUZ-01` comprueba que no lanza con comillas y barras al azar.
- **J.** «¿Por qué `putIfAbsent`?» Para que un segundo `boundary` o `filename` añadido por un atacante no sustituya al primero, que es el que usa la mayoría de los clientes.

## 3.20 `private static byte[] decodificar(byte[] m, int inicio, int fin, String codificacion, Acumulado a)` (líneas 376–403)

> **F5 (`fc258fb`):** pasa a visibilidad de paquete (línea 483 en `a3fcdb7`) para `ExtractorContenido.recorrer`. Cuerpo igual.

- **A.** Privado y estático.
- **B.** El contenido de una hoja según su codificación de transferencia.
- **C.** `m`, el rango del cuerpo, la `codificacion` en minúsculas y el acumulador.
- **D.**
  1. `bruto = Arrays.copyOfRange(m, inicio, max(inicio, fin))`.
  2. `switch` sobre la codificación:
     - `7bit`, `8bit`, `binary` → `bruto`;
     - `base64` → si `bruto` no cumple `BASE64` → `ISC_MIME_MALFORMADO` y `bruto`; si no, `Base64.getMimeDecoder().decode(bruto)`, y si lanza `IllegalArgumentException` → `ISC_MIME_MALFORMADO` y `bruto`;
     - `quoted-printable` → `quotedPrintable(bruto, a)`;
     - cualquier otra → `ISC_MIME_MALFORMADO` y `bruto`.
- **E.** Lo llama `hoja`. Llama a `quotedPrintable`.
- **F.** Captura la `IllegalArgumentException` del decodificador; no lanza.
- **G.** `%%%%` en base64 → `ISC_MIME_MALFORMADO` (`F4-MIM-03`).
- **H.** La comprobación previa existe porque `getMimeDecoder()` **ignora** los caracteres ajenos al alfabeto (comentario del código): sin ella, un base64 manipulado pasaría por válido. `switch` con flechas (Java 14+) sin `break`. Copiar el rango cuesta memoria (§4.3 de `15`), pero simplifica el resto.
- **I.** `F4-MIM-01`, `F4-MIM-03`, `F4-MIM-05`.
- **J.** «¿Por qué no `Base64.getDecoder()`, que sí es estricto?» Porque no admite los saltos de línea que MIME exige cada 76 caracteres.

## 3.21 `static byte[] quotedPrintable(byte[] b, Acumulado a)` (líneas 406–422)

- **A.** Estático, visibilidad de paquete.
- **B.** Decodificar quoted-printable (RFC 2045 §6.7).
- **C.** `b` (octetos codificados), el acumulador.
- **D.** Bucle sobre los octetos:
  - distinto de `=` → se copia;
  - `=` seguido de `CR LF` → salto suave: se eliminan los tres;
  - `=` seguido de dos cifras hexadecimales → el octeto correspondiente;
  - otro caso → `ISC_MIME_MALFORMADO` y se copia el `=`.
- **E.** Lo llama `decodificar`. Llama a `hex`.
- **F.** No lanza.
- **G.** `hola=3Dmundo=\r\n sigue` → `hola=mundo sigue`.
- **H.** `ByteArrayOutputStream(b.length)`: la salida nunca es mayor que la entrada. Los blancos finales de línea no se eliminan (la RFC lo pide al decodificar); para la huella y los enlaces no importa en los casos probados.
- **I.** `F4-MIM-05`.
- **J.** «¿Qué es un salto suave?» Un `=` al final de una línea que indica que la línea continúa: sirve para respetar el límite de longitud sin cambiar el texto.

## 3.22 `private static int hex(char c)` (líneas 424–426)

- **A.** Privado y estático.
- **B.** Valor de una cifra hexadecimal o −1.
- **C.** `c`.
- **D.** `Character.digit(c, 16)`.
- **E.** Lo llaman `porcentaje` y `quotedPrintable`.
- **F.** No lanza.
- **G.** `hex('D')` → 13; `hex('z')` → −1.
- **H.** En `quotedPrintable` se llama con `(char) b[i]`: un octeto negativo da un carácter de `ﾀ` a `￿`, que no es una cifra.
- **I.** Indirecta.
- **J.** «¿Por qué no `Integer.parseInt`?» Porque lanza con caracteres no válidos; `digit` devuelve −1.

## 3.23 `private static void contarEnlaces(String texto, Acumulado a)` (líneas 428–438)

- **A.** Privado y estático.
- **B.** Contar enlaces http(s) y marcar los que apuntan a una IP.
- **C.** `texto` decodificado de una parte de texto; el acumulador.
- **D.** `Matcher` de `URL`; por cada coincidencia: `urls++`, `ISC_URL`, y si el anfitrión (`group(1)`) empieza por `[` o cumple `ANFITRION_NUMERICO` → `ISC_URL_IP`.
- **E.** Lo llama `hoja`.
- **F.** No lanza.
- **G.** `http://2130706433/`, `http://0x7f.0.0.1/`, `https://[2001:db8::1]/x` y `HTTP://10.0.0.1:8080/` → `ISC_URL_IP` (`F4-URL-01`).
- **H.** Nunca abre el enlace ni resuelve el nombre. Las formas decimal y hexadecimal son trucos conocidos para ocultar una IP a un usuario. No reconoce enlaces con entidades HTML ni sin esquema.
- **I.** `F4-MIM-02`, `F4-URL-01`.
- **J.** «¿`http://123/` es una IP?» Sí para el indicador: un anfitrión solo numérico se interpreta como un entero IPv4.

## 3.24 `static String dominio(String valor)` (líneas 441–463)

- **A.** Estático, visibilidad de paquete.
- **B.** Dominio en minúsculas de la última dirección de una cabecera o ruta, o `null`.
- **C.** Valor de `From`, `Reply-To` o la ruta de `MAIL FROM`.
- **D.**
  1. `null` → `null`.
  2. Si hay `<…>`, se queda con lo de dentro (el último par).
  3. Última `@`; sin ella o al final → `null`.
  4. Lo que sigue, sin blancos y en minúsculas; corta en el primer carácter que no sea letra, cifra, `.` o `-`.
  5. Vacío → `null`.
- **E.** Lo llama `analizar`.
- **F.** No lanza.
- **G.** `Ana <ana@origen.test>` → `origen.test`; `""` → `null`.
- **H.** No es un analizador de direcciones RFC 5322 completo (comentarios, grupos y comillas); basta para comparar dominios.
- **I.** `F4-CAB-02`.
- **J.** «¿Por qué la última `@`?» Porque la parte local puede contener `@` entre comillas; el dominio va detrás de la última.

## 3.25 `static String sha256(byte[] datos)` (líneas 465–471)

- **A.** Estático, visibilidad de paquete.
- **B.** Huella SHA-256 en hexadecimal en minúsculas.
- **C.** `datos`.
- **D.** `HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos))`.
- **E.** Lo llama `hoja`.
- **F.** `IllegalStateException("el JDK no ofrece SHA-256")` si falta el algoritmo (todo JDK debe tenerlo; rama sin prueba).
- **G.** Huella de los 7 octetos de `F4-MIM-01`.
- **H.** Repite el patrón de `ColaDurable.digest` y `LectorDatos.digest`; no se comparte para no acoplar `analisis` con `cola`.
- **I.** `F4-MIM-01`, `F4-MIM-05`.
- **J.** «¿La huella del adjunto es la del mensaje?» No: la del mensaje la calcula `LectorDatos` sobre todo el contenido; esta es la de cada adjunto decodificado.

---

# 4. Añadidos de la revisión previa a F5 (`356406a`; líneas de `a3fcdb7`)

**Por qué:** la revisión focalizada (`../17_REVISION_FOCALIZADA_PREVIA_F5_F7.md`) encontró evasiones del filtro de adjuntos que F6 habría entregado. **Quién los llama:** `hoja` (`nombreArchivo`, `parametros`), `parte` (`parametros`), `ExtractorContenido.extraer` (`palabrasCodificadas`) y `ExtractorContenido.recorrer` (`nombreArchivo`, `parametros`). **Controles:** un charset desconocido o una codificación inválida marcan `ISC_MIME_MALFORMADO` y dejan el texto como estaba (nunca lanzan); los repetidos también marcan.

## 4.1 `static String nombreArchivo(Map<String,String> disposicion, Map<String,String> tipo, Acumulado a)` (329–346)
- **A.** Estático de paquete. **B.** Nombre de archivo con continuaciones RFC 2231 §3 y palabras RFC 2047.
- **C.** Parámetros de `Content-Disposition`, de `Content-Type` y el acumulador.
- **D.** Para `disposicion` (base `filename`) y luego `tipo` (base `name`): 1) `continuaciones(p, base)` no nulo → lo devuelve; 2) `base*` (extendido) → quita `charset'idioma'` y decodifica `%XX` con `porcentaje`; 3) `base` → `palabrasCodificadas`. Ninguno → `null`.
- **E.** `hoja`, `ExtractorContenido.recorrer`, el de 2 argumentos.
- **F.** No lanza.
- **G.** `filename="=?UTF-8?B?ZmFjdHVyYS5leGU=?="` → `factura.exe`; `filename*0="fact"; filename*1="ura.exe"` → `factura.exe` (`REV-EXT-01`).
- **H.** Muchos clientes usan RFC 2047 en nombres aunque la norma no lo prevea ahí; ignorarlo permitía ocultar `.exe`.
- **I.** `REV-EXT-01`.
- **J.** «¿Y si `filename` y `name` dicen cosas distintas?» `nombreArchivo` sigue devolviendo **el primero** encontrado (orden: continuaciones, `filename*`, `filename`, luego los de `name`); lo que cambió en `08c129c` es que **`hoja`** compara además `filename`/`name` (§3.13, paso 2b) y marca `ISC_MIME_MALFORMADO`, revisando también la extensión del `name`. **Sigue sin cubrirse** (lectura del código, sin prueba): un `filename` y un `filename*` distintos **dentro de `Content-Disposition`** (ambos salen de la misma llamada y gana el primero del orden), y un `filename*N` frente a `name` si el nombre completo coincide por casualidad. H-DOC-F5F7-05: **CORREGIDO parcialmente**; POR_VERIFICAR qué nombre muestran los clientes reales.

## 4.2 `private static String continuaciones(Map<String,String> p, String base)` (349–369)
A: privado estático. B: unir `base*0[*]`, `base*1[*]`… en orden (RFC 2231 §3). C: parámetros y base. D: para `i` de 0 a `MAX_PARTES-1`: `base*i*` (cifrado) o `base*i` (plano); ninguno → `null` si `i == 0`, si no lo acumulado; cifrado → en el trozo 0 quita `charset'idioma'`; `porcentaje`; plano → tal cual. E: `nombreArchivo` (3). F: no lanza. G: `filename*0*=UTF-8''fact; filename*1*=ura%2Eexe` → `factura.exe` (`REV-EXT-01`). H: se corta en el primer hueco (como la norma). I: `REV-EXT-01`. J: «¿Y un `*0` y un `*0*` a la vez?» Gana el cifrado; ambos son el mismo nombre repetido para `parametros`, que los guarda con claves distintas (no marca).

## 4.3 `private static final Pattern PALABRA_CODIFICADA` (371) y `static String palabrasCodificadas(String valor, Acumulado a)` (377–402)
- **A.** Constante privada `=\?([^?\s]{1,40})\?([BbQq])\?([^?\s]*)\?=` y método estático de paquete.
- **B.** Decodificar palabras `=?charset?B|Q?texto?=` (RFC 2047 §4).
- **C.** Valor y acumulador.
- **D.** Sin coincidencias → el valor tal cual. Por cada palabra: el texto entre la anterior y esta se añade salvo que sea **solo blanco entre dos palabras codificadas** (RFC 2047 §6.2); `Charset.forName`; `B` → `Base64.getDecoder().decode`; `Q` → `_` = espacio y `quotedPrintable`; `new String(b, cs)`; `IllegalArgumentException` (charset ilegal o no soportado, base64 inválido) → `ISC_MIME_MALFORMADO` y se deja la palabra tal cual; al final, el resto.
- **E.** `nombreArchivo` (3), `ExtractorContenido.extraer` (cabeceras).
- **F.** No lanza.
- **G.** `=?ISO-8859-1?Q?factura=2Eexe?=` → `factura.exe`; `=?charset-inexistente?B?eA==?=` → malformado (`REV-EXT-01`).
- **H.** Un charset raro no debe romper el análisis ni pasar sin aviso (suelo de análisis incompleto).
- **I.** `REV-EXT-01`, `F5-CON-01` (asunto).
- **J.** «¿El decodificador base64 admite saltos?» No (`getDecoder` básico); una palabra con saltos no casa con la expresión, que excluye blancos.

## 4.4 `static Map<String,String> parametros(String valor, Acumulado a)` (443–481)
A: estático de paquete. B: parámetros `; nombre=valor` (RFC 2045 §5.1) marcando repetidos. C: valor de la cabecera y acumulador. D: igual que el F4 de §3.19 (nombres en minúsculas, valores simples o entre comillas con `\` de escape); `putIfAbsent` ≠ `null` → `ISC_MIME_MALFORMADO` (se conserva el primero). E: `parte`, `hoja`, `ExtractorContenido.recorrer`, el de 1 argumento. F: no lanza. G: `filename="a.txt"; filename="factura.exe"` → malformado y `a.txt` (`REV-MIM-05`). H: un parámetro repetido es ambiguo: cada cliente puede elegir uno distinto. I: `REV-MIM-05`. J: «¿Por qué se queda el primero?» Es lo que ya hacía F4; el suelo retiene el mensaje de todos modos.

## 4.5 Hallazgo de esta sección

| Id | Severidad | Evidencia | Descripción | Estado |
|---|---|---|---|---|
| H-DOC-F5F7-05 | MEDIA (evasión del filtro de adjuntos de F4 que F6 entregaría) | `nombreArchivo` (3) 329–346 y `hoja` 278–284 | Solo se revisaba el primer nombre encontrado; nombres distintos en `filename`, `filename*` y `name` no se marcaban | **CORREGIDO parcialmente en `08c129c`**: `filename` frente a `name` (prueba `REV2-03`). Sigue sin marcarse `filename` ≠ `filename*` dentro de `Content-Disposition`; POR_VERIFICAR con una prueba y con los clientes reales |

# 5. Cómo explicarlo en voz alta (cambio de `08c129c`, ≈ 1 minuto)

«El analizador mira cada parte MIME. Un adjunto puede declarar su nombre en dos sitios: `filename` en `Content-Disposition` y `name` en `Content-Type`, y cada cliente de correo puede enseñar uno distinto. Antes solo revisaba el primero, y un `.exe` escondido en el segundo pasaba. Ahora, si los dos existen y difieren, marca MIME malformado, que es un indicador de retención, y revisa también la extensión del segundo. Cubre ese caso; no cubre que `filename` y `filename*` difieran dentro de la misma cabecera.»

# 6. Preguntas difíciles (cambio de `08c129c`)

1. **¿Qué compara exactamente `hoja`?** El nombre que devuelve `nombreArchivo(Map.of(), parametrosTipo, a)` (solo `Content-Type`) con el que devolvió la llamada completa (disposición primero), sin distinguir mayúsculas; si difieren, `ISC_MIME_MALFORMADO` y `revisarExtensiones` del segundo.
2. **¿Queda alguna evasión por nombres?** Sí, probable: `filename` frente a `filename*` en la misma `Content-Disposition` (gana el primero del orden y no se compara con el otro). No hay prueba ni se ha medido qué muestran los clientes reales.
3. **¿Y si ambos nombres son iguales pero maliciosos?** Entonces solo se revisa uno, que es el mismo: `revisarExtensiones` lo marca como siempre (`REV-EXT-01`).
