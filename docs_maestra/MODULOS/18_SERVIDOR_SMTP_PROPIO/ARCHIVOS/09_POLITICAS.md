# F4 — `politicas/`: `Accion`, `Politica` y `ClasificadorPoliticas`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-25, commit local `c7b27fc`). PENDIENTE DE VALIDACIÓN UBUNTU.** Código en `smtp/src/main/java/com/incidesec/smtp/politicas/`, leído con `git show c7b27fc:<ruta>`; las líneas citadas son las de `c7b27fc`. Inventario contrastado con `javap -p` sobre `smtp/target/classes`. Diseño: `../15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md` §5 a §8.

Plantilla A–J por elemento, como en `07_COLA.md`.

> **Actualizado el 2026-11-25 (revisión `356406a`, F5 `fc258fb` y F7 `a3fcdb7`; líneas de `a3fcdb7`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** `Politica.java` pasa a 400 líneas: `comoAtributos` acota `decision.coincidentes` (H-F4-07); constantes `AUTENTICACION` y `RESULTADOS`; condiciones `spf`, `dkim`, `dmarc` evaluables solo con autenticación activa; **nuevos** `Regla.cumple` de 3 argumentos, `cargar` y `desde` con `boolean autenticacion`, `evaluable` (1 y 2 argumentos) y `evaluar` de 3 argumentos. `ClasificadorPoliticas.java` pasa a 146 líneas: suelo no configurable `SUELO_ANALISIS_INCOMPLETO` (NUEVO-03), proveedor de política (`Supplier`) y `decision.politica.origen` (F5), autenticación antes de decidir (F7); **nuevos** constructores de 3 y 4 argumentos, `clasificar` de 3 argumentos y `politicaDe` de 2. `Accion` no cambia. Lo nuevo, con A–J, en **§4**.

| Archivo | Líneas | Contenido |
|---|---:|---|
| `Accion.java` | 20 | Enum con 5 valores |
| `Politica.java` | 357 | Clase final con 9 constantes, records `Regla` (constructor compacto, `cumple`, `canonica`) y `Decision` (constructor compacto, `comoAtributos`), la constante `PREDETERMINADA`, constructor privado y 16 métodos |
| `ClasificadorPoliticas.java` | 87 | Implementación de `ColaDurable.Clasificador`: 2 constantes de respuesta, 2 constructores, `clasificar` y `politicaDe` |

`javap` muestra además `ClasificadorPoliticas$1`: es la clase **sintética** que el compilador genera para el `switch` sobre el enum `Accion` (tabla de ordinales). No es código fuente y no se cuenta (como `SesionSmtp$1`).

Dependencias del paquete:
- `politicas` importa `analisis` (`Analisis`, `AnalizadorMensaje`, `Indicador`), `cola` (`ColaDurable`, `EstadoMensaje`) y `recepcion.Sobre`;
- `cola` **no** importa `politicas`: solo conoce la interfaz `ColaDurable.Clasificador`. Quien une las dos es `arranque.Principal`;
- solo JDK. Ninguna dependencia nueva.

---

# 1. `Accion.java`

`public enum Accion { ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR }` (líneas 9–20). Sin imports.

- **A.** Enum público de 5 valores, sin campos ni constructor explícito.
- **B.** Las acciones de política, con los **mismos nombres** que `PoliticaCorreoValidador.ACCIONES` del backend.
- **C.** No aplica.
- **D.** Solo los valores; `values` y `valueOf` son implícitos.
- **E.** Lo usan `Politica.accion` (`valueOf`), `Politica.Regla`, `Politica.Decision` y `ClasificadorPoliticas.clasificar` (`switch`).
- **F.** `valueOf` con un nombre desconocido lanza `IllegalArgumentException`, que `Politica.accion` traduce a un mensaje con las 5 opciones.
- **G.** `Accion.valueOf("RETENER")`.
- **H.** Los comentarios fijan el significado en F4: ENTREGAR y ADVERTIR dejan el mensaje pendiente de F6; RETENER lo retiene hasta F5; RECHAZAR es `550 5.7.1` y DIFERIR `451 4.7.1`, sin guardar nada. Mismos nombres que el backend para que F5 no tenga que traducir.
- **I.** `F4-POL-02` (`BORRAR` se rechaza), `F4-POL-03`, `F4-INT-01` a `03`.
- **J.** «¿ADVERTIR cambia el mensaje?» No en F4: el aviso se añadirá al entregar, en F6; el contenido guardado es el recibido.

---

# 2. `Politica.java`

## 2.0 La clase

`public final class Politica` (líneas 41–357).

Imports: `Analisis`, `Indicador`, `Sobre`, `IOException`, `InputStream`, `BigDecimal`, `RoundingMode`, `StandardCharsets`, `Files`, `LinkOption`, `Path`, `MessageDigest`, `NoSuchAlgorithmException`, `ArrayList`, `Comparator`, `HexFormat`, `HashSet`, `LinkedHashMap`, `List`, `Locale`, `Map`, `Properties`, `Set`, `TreeMap`, `TreeSet` y `Pattern`.

| Miembro | Valor | Para qué |
|---|---|---|
| `public static final String FORMATO` | `incidesec-smtp-politica/1` | Versión del formato del archivo |
| `static final int MAX_REGLAS` | 200 | Reglas por política |
| `static final int MAX_LISTA` | 50 | Valores por lista (igual que el backend) |
| `static final Set<String> CONDICIONES` | `indicadores`, `puntuacionMinima`, `dominiosDestino`, `remitentes`, `adjuntosSha256` | Condiciones evaluables |
| `static final Set<String> NO_EVALUABLES` | `spf`, `dkim`, `dmarc`, `simbolos` | Condiciones del backend que este servidor no sabe evaluar: error explícito |
| `private static final Pattern CODIGO` | `[A-Za-z0-9][A-Za-z0-9_.-]{0,79}` | Mismo patrón que `PoliticaCorreoValidador.codigo` |
| `private static final String ETIQUETA` | `[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?` | Una etiqueta DNS de 1 a 63 caracteres sin guion a los extremos |
| `private static final Pattern DOMINIO` | `ETIQUETA(\.ETIQUETA)+` | Al menos dos etiquetas |
| `private static final Pattern REMITENTE` | Parte local `[a-z0-9!#$%&'*+/=?^_\`{\|}~.-]{0,64}` + `@` + dominio | Dirección completa o `@dominio` (parte local vacía) |
| `private static final Pattern SHA256` | `[0-9a-f]{64}` | Huella en minúsculas |
| `private static final Pattern CLAVE_REGLA` | `regla\.([1-9][0-9]{0,2})\.([A-Za-z][A-Za-z0-9]*)` | `regla.N.campo`, con `N` de 1 a 999 sin ceros iniciales |
| `public static final Politica PREDETERMINADA` | `new Politica(0, ENTREGAR, List.of())` | Política sin archivo |
| Campos | `version`, `predeterminada`, `reglas` (ordenadas), `huella` | Inmutables |

- **A.** Clase final, inmutable.
- **B.** Política de laboratorio: misma semántica que el backend y el Lua del gateway, con esquema cerrado.
- **C.** No aplica.
- **D.** Se construye con `cargar` (archivo) o `desde` (`Properties`); se usa con `evaluar`.
- **E.** La crean `ClasificadorPoliticas.politicaDe` y las pruebas. La usan `ClasificadorPoliticas.clasificar` y `Principal.main` (registro de versión, huella y conflictos).
- **F.** Los errores de validación son `IllegalArgumentException` con motivos sin datos sensibles; `cargar` los convierte en `IOException`.
- **G.** `smtp/scripts/politica-laboratorio.properties`: 4 reglas, versión 1.
- **H.** Configuración local de laboratorio, **no** una segunda fuente de verdad: en F5 la política vendrá de IncideSec (comentario de la clase). Se carga una vez al arrancar; no hay recarga en caliente.
- **I.** `F4-POL-01` a `03`, `F4-CFG-01`.
- **J.** «¿Se puede cambiar la política sin reiniciar?» No: se lee una vez al arrancar, y un cambio exige reiniciar, lo que deja la versión y la huella en el registro.

## 2.1 `public record Regla(String codigo, int prioridad, Accion accion, Map<String, List<String>> listas, BigDecimal puntuacionMinima)` (líneas 63–106)

- **A.** Record anidado público.
- **B.** Una regla validada y en forma canónica.
- **C.** `codigo` único; `prioridad` de 1 a 100 000 (menor se evalúa antes); `accion`; `listas` (condiciones de lista con valores ordenados y sin duplicados); `puntuacionMinima` o `null`.
- **D.** Constructor compacto, `cumple` y `canonica`.
- **E.** La crea `desde`; la usan `evaluar`, `conflictos`, `canonica` y las pruebas (`reglas()`).
- **F.** Ver los métodos.
- **G.** `Regla("advertir-html", 40, ADVERTIR, {dominiosDestino=[lab.invalid], indicadores=[ISC_HTML]}, null)`.
- **H.** Separar la regla validada del texto del archivo hace que `evaluar` no tenga que volver a interpretar cadenas.
- **I.** `F4-POL-01`, `F4-POL-03`.
- **J.** «¿Por qué `BigDecimal` para un umbral entero?» Porque el backend admite decimales y compara exacto; `double` daría problemas de redondeo en la forma canónica.

### 2.1.1 Constructor compacto `public Regla { … }` (líneas 66–68)

- **A.** Constructor compacto.
- **B.** Hacer inmutable el mapa de listas.
- **C.** Los 5 componentes.
- **D.** `listas = Map.copyOf(listas)`.
- **E.** Lo invoca `desde`.
- **F.** `NullPointerException` si `listas` es `null`.
- **G.** Un `TreeMap` pasa a un mapa inmutable.
- **H.** No valida el resto: lo validó `desde`. Las listas internas ya son inmutables (`List.copyOf` en `lista`). Como el record es público, se podría construir una `Regla` sin validar desde fuera, pero el constructor de `Politica` es privado y solo acepta reglas de `desde`.
- **I.** Indirecta.
- **J.** «¿`Map.copyOf` conserva el orden?» No; por eso `canonica` vuelve a ordenar con `TreeMap`.

### 2.1.2 `public boolean cumple(Analisis analisis, Sobre sobre)` (líneas 71–94)

> **F7 (`a3fcdb7`, líneas 74–76):** ahora delega en `cumple(analisis, sobre, Map.of())` (§4.1); el cuerpo descrito abajo es el del de 3 argumentos, que antes comprueba las condiciones de autenticación.

- **A.** Público, de instancia.
- **B.** Decir si la regla coincide: **Y** entre condiciones, **O** dentro de cada lista.
- **C.** El análisis y el sobre.
- **D.** Devuelve `false` en cuanto falla una condición presente:
  1. `puntuacionMinima`: `BigDecimal.valueOf(puntuacion).compareTo(minima) < 0` → `false`.
  2. `indicadores`: ningún nombre del análisis en la lista → `false`.
  3. `dominiosDestino`: ningún destinatario con dominio (`Politica.dominio`) en la lista → `false`.
  4. `remitentes`: el remitente en minúsculas ni su `@dominio` en la lista → `false`. Con `<>` (vacío) nunca coincide.
  5. `adjuntosSha256`: `true` si no está o si alguna huella está en la lista.
- **E.** Lo llama `evaluar`. Llama a `Analisis.indicadores`, `Analisis.adjuntosSha256` y `Politica.dominio`.
- **F.** No lanza con datos válidos.
- **G.** `advertir-html` con HTML y destino `x@otro.invalid` → `false` (falla `dominiosDestino`) (`F4-POL-03`).
- **H.** Misma semántica que `PoliticaCorreoSimulador.cumple` del backend. Las listas están en minúsculas desde la carga; el remitente se pasa a minúsculas aquí.
- **I.** `F4-POL-03`.
- **J.** «Una regla con `remitentes` y `indicadores`, ¿coincide si solo se cumple una?» No: es un Y.

### 2.1.3 `String canonica()` (líneas 96–105)

- **A.** De instancia, visibilidad de paquete.
- **B.** Texto único de la regla para la huella.
- **C.** Ninguno.
- **D.** `regla=<codigo>|<prioridad>|<accion>`, después `|clave=v1,v2` por cada lista en orden de clave (`TreeMap`), y `|puntuacionMinima=<toPlainString>` si existe.
- **E.** Lo llama `Politica.canonica`.
- **F.** No lanza.
- **G.** `regla=advertir-html|40|ADVERTIR|dominiosDestino=lab.invalid|indicadores=ISC_HTML`.
- **H.** `toPlainString` evita la notación científica (`8E+0`); la escala fija de 3 decimales hace que `8` y `8.0` den `8.000`. El separador `|` no puede aparecer en un código ni en un valor validado.
- **I.** `F4-POL-01`.
- **J.** «¿`8` y `8.000` dan la misma huella?» Sí.

## 2.2 `public record Decision(Accion accion, String regla, int version, String huella, List<String> coincidentes)` (líneas 114–130)

- **A.** Record anidado público.
- **B.** Trazabilidad de una decisión.
- **C.** `accion`; `regla` (código aplicado, `PREDETERMINADA` o `ERROR_ANALISIS`); `version` y `huella` de la política; `coincidentes` en orden de evaluación (la primera es la aplicada).
- **D.** Constructor compacto y `comoAtributos`.
- **E.** La crean `evaluar` y `ClasificadorPoliticas.clasificar` (fallo cerrado).
- **F.** Ver los métodos.
- **G.** `Decision(RETENER, "retener-ejecutables", 3, "…", [retener-ejecutables, diferir-puntuacion, advertir-html])`.
- **H.** Guardar todas las coincidentes permite revisar después qué otras reglas habrían actuado.
- **I.** `F4-POL-03`, `F4-INT-01`.
- **J.** «¿Por qué guardar la versión si ya está la huella?» La versión es legible para una persona; la huella prueba el contenido exacto.

### 2.2.1 Constructor compacto `public Decision { … }` (líneas 116–118)

- **A.** Constructor compacto.
- **B.** Hacer inmutable la lista de coincidentes.
- **C.** Los 5 componentes.
- **D.** `coincidentes = List.copyOf(coincidentes)`.
- **E.** Lo invocan `evaluar` y `clasificar`.
- **F.** `NullPointerException` si es `null`.
- **G.** `List.of()` para la predeterminada.
- **H.** Inmutabilidad por defecto de los records del proyecto.
- **I.** Indirecta.
- **J.** «¿Hay un tope de coincidentes?» No (H-F4-07): con 200 reglas de códigos largos, su texto podría superar el máximo de un atributo.

### 2.2.2 `public Map<String, String> comoAtributos()` (líneas 121–129)

> **Revisión `356406a` (H-F4-07; líneas 138–149 en `a3fcdb7`):** `decision.coincidentes` guarda como mucho los **20** primeros códigos (20 × 80 < 8192, el tope de un valor del estado) y se añade `decision.coincidentes.total` con el número real. La «J» de §2.2 y la «F» de abajo quedan resueltas. Prueba: `REV-POL-01`.

- **A.** Público, de instancia.
- **B.** Atributos `decision.*` para el estado.
- **C.** Ninguno.
- **D.** `LinkedHashMap` con `decision.accion`, `decision.regla`, `decision.politica.version`, `decision.politica.sha256` y `decision.coincidentes` (por comas).
- **E.** Lo llama `ClasificadorPoliticas.clasificar`. `Metadatos` valida los valores.
- **F.** No lanza; `Metadatos` puede rechazar un valor de más de 8192 caracteres (H-F4-07).
- **G.** `decision.regla=retener-ejecutables`.
- **H.** Todos los valores son ASCII.
- **I.** `F4-INT-01`, `F4-INT-03`, `F4-INT-04`.
- **J.** «Si el estado se manipula para cambiar `decision.accion`, ¿qué pasa?» En F4 nadie lee ese atributo para actuar; el estado que manda es `estado=`. Un valor con caracteres de control hace el estado corrupto (`F4-INT-06`).

## 2.3 `private Politica(int version, Accion predeterminada, List<Regla> reglas)` (líneas 140–145)

- **A.** Constructor privado.
- **B.** Crear una política ya validada, con las reglas ordenadas y la huella calculada.
- **C.** `version`, `predeterminada`, `reglas` (en cualquier orden).
- **D.**
  1. Guarda la versión y la acción.
  2. `reglas` ordenadas con `Comparator.comparingInt(Regla::prioridad).thenComparing(Regla::codigo)` y `toList()` (inmutable).
  3. `huella = sha256(canonica())`.
- **E.** Lo llaman `desde` y la inicialización de `PREDETERMINADA`.
- **F.** `IllegalStateException` si falta SHA-256.
- **G.** Prioridades 30 y 30 con códigos `diferir-puntuacion` y `advertir-html` → `advertir-html` primero.
- **H.** Ordenar una vez al construir hace que `evaluar` solo recorra. Privado: nadie puede crear una política sin pasar por la validación.
- **I.** `F4-POL-01`.
- **J.** «¿Cómo se desempata entre dos reglas de la misma prioridad?» Por el código, en orden de `String`.

## 2.4 `public static Politica cargar(Path archivo) throws IOException` (líneas 148–163)

> **F7 (`a3fcdb7`, líneas 167–169):** delega en `cargar(archivo, false)` (§4.2), que contiene el cuerpo de abajo y llama a `desde(p, autenticacion)`. Desde F5 la llama `ClasificadorPoliticas.politicaDe(Path, boolean)` y un error hace salir a `Principal` con **3** (no 2): ver `01_ARRANQUE.md` §4.3 (H-DOC-F5F7-14).

- **A.** Público y estático.
- **B.** Leer y validar un archivo `.properties`.
- **C.** `archivo`.
- **D.**
  1. No es un archivo regular sin seguir enlaces, o mide más de 256 KiB → `IOException("archivo de politica ausente, enlazado o demasiado grande")`.
  2. `Properties.load` desde `Files.newInputStream(archivo, NOFOLLOW_LINKS)`; una `IllegalArgumentException` (secuencia `\u` mal formada) → `IOException("archivo de politica ilegible")`.
  3. `desde(p)`; una `IllegalArgumentException` → `IOException("politica invalida: " + motivo)`.
- **E.** Lo llama `ClasificadorPoliticas.politicaDe`. Llama a `desde`.
- **F.** `IOException` en todos los errores; `Principal` sale con 2.
- **G.** Un archivo con `regla.4.dkim=PASS` → `IOException` (`F4-CFG-01`).
- **H.** El tope de tamaño evita cargar en memoria un archivo arbitrario. `NOFOLLOW_LINKS` en la apertura evita seguir un enlace creado entre la comprobación y la lectura. Las claves repetidas no se detectan (H-F4-09).
- **I.** `F4-CFG-01`.
- **J.** «¿Por qué convertir a `IOException`?» Para que `Principal` trate igual un archivo ilegible y uno inválido: los dos impiden arrancar.

## 2.5 `public static Politica desde(Properties p)` (líneas 170–226)

> **F7 (`a3fcdb7`, líneas 193–196):** delega en `desde(p, false)` (§4.3). En el de 2 argumentos, el paso 5 cambia: `spf`, `dkim` y `dmarc` solo son «no evaluables» si `autenticacion` es `false`; con `true` se aceptan y `lista` exige valores de `RESULTADOS`. `simbolos` sigue siendo siempre no evaluable en archivo local.

- **A.** Público y estático.
- **B.** Validar una política ya leída y construirla.
- **C.** `p`.
- **D.**
  1. `formato` debe ser `FORMATO` → si no, «formato desconocido».
  2. `version = entero(…, 1, MAX_VALUE)`.
  3. `predeterminada = accion(…, "ENTREGAR" por defecto)`; RECHAZAR o DIFERIR → error.
  4. `n = entero(reglas, 0, 200)`.
  5. Por cada clave que no sea de las 4 generales: debe cumplir `CLAVE_REGLA` con `N ≤ n`; el campo no puede ser `NO_EVALUABLES` (mensaje que cita F7 y Rspamd) ni desconocido; se agrupa en `porRegla` (un `TreeMap` por número).
  6. Para `i` de 1 a `n`: `codigo` válido y no repetido (`HashSet.add`); `prioridad` de 1 a 100 000; `accion`; cada campo `puntuacionMinima` → `puntuacion`, el resto → `lista`; sin condiciones → error. Crea la `Regla`.
  7. `new Politica(version, predeterminada, reglas)`.
- **E.** Lo llaman `cargar` y las pruebas (`PruebasPoliticas.politica`). Llama a `entero`, `accion`, `puntuacion` y `lista`.
- **F.** `IllegalArgumentException` con el motivo; nunca incluye el valor rechazado.
- **G.** Las 15 variantes de `F4-POL-02`.
- **H.** Esquema cerrado (§5.2 de `15`). Recorrer `1..n` detecta una regla que falta (su código sería vacío). `Set.of(…).contains` crea un conjunto en cada vuelta del bucle; con 256 KiB como mucho, no importa.
- **I.** `F4-POL-01`, `F4-POL-02`, `F4-POL-03`.
- **J.** «Si `reglas=2` y solo existe `regla.1.*`, ¿qué pasa?» La regla 2 tiene código vacío: «regla 2: codigo invalido o repetido».

## 2.6 `private static int entero(String v, int min, int max, String que)` (líneas 228–238)

- **A.** Privado y estático.
- **B.** Un entero dentro de un rango.
- **C.** El texto, los límites y el nombre del campo para el mensaje.
- **D.** `Integer.parseInt` del texto sin blancos (`""` si es `null`); fuera de rango → «<que> fuera de rango»; `NumberFormatException` → «<que> no es un entero».
- **E.** Lo llama `desde` (versión, reglas y prioridades).
- **F.** `IllegalArgumentException`.
- **G.** `version=cero` → «version no es un entero».
- **H.** Mensajes con el campo y sin el valor.
- **I.** `F4-POL-02`.
- **J.** «¿Una prioridad 0 es válida?» No: el mínimo es 1, como en el backend.

## 2.7 `private static Accion accion(String v)` (líneas 240–246)

- **A.** Privado y estático.
- **B.** Una acción válida.
- **C.** El texto.
- **D.** `Accion.valueOf` del texto sin blancos y en mayúsculas; `IllegalArgumentException` → mensaje con las 5 opciones.
- **E.** Lo llama `desde`.
- **F.** `IllegalArgumentException`.
- **G.** `retener` → `RETENER`; `BORRAR` → error.
- **H.** Admite minúsculas para que el archivo sea cómodo de escribir.
- **I.** `F4-POL-02`.
- **J.** «¿Una acción vacía?» Error: `valueOf("")` no existe.

## 2.8 `private static BigDecimal puntuacion(String v, int i)` (líneas 248–258)

- **A.** Privado y estático.
- **B.** Un umbral entre −1000 y 1000 con 3 decimales.
- **C.** El texto y el número de regla.
- **D.** `new BigDecimal(v.strip())`; valor absoluto mayor que 1000 → error; `setScale(3, HALF_UP)`; `NumberFormatException` → «no numerica».
- **E.** Lo llama `desde`.
- **F.** `IllegalArgumentException`.
- **G.** `8` → `8.000`; `5000` → «puntuacionMinima fuera de rango».
- **H.** La escala fija hace estable la forma canónica.
- **I.** `F4-POL-02`, `F4-POL-03`.
- **J.** «¿Un umbral negativo tiene sentido?» Coincide siempre (la puntuación es ≥ 0): se admite porque el backend lo admite, pero no aporta nada.

## 2.9 `private static List<String> lista(String campo, String valor, int i)` (líneas 261–281)

> **F7 (`a3fcdb7`, líneas 298–319):** nuevo caso `spf`, `dkim`, `dmarc` → el valor en **mayúsculas** debe pertenecer a `RESULTADOS` (`PASS, FAIL, SOFTFAIL, NEUTRAL, NONE, TEMPERROR, PERMERROR`).

- **A.** Privado y estático.
- **B.** Una lista separada por comas, validada y canónica.
- **C.** El campo, el valor y el número de regla.
- **D.**
  1. `TreeSet` (ordena y quita duplicados).
  2. Por cada trozo (`split(",", -1)`, que conserva los vacíos), sin blancos, un `switch` que **normaliza y valida** a la vez (asignación dentro de la expresión: `v = v.toUpperCase(…)`): `indicadores` en mayúsculas y `esIndicador`; `dominiosDestino` en minúsculas, ≤ 253 y `DOMINIO`; `remitentes` en minúsculas, ≤ 320 y `REMITENTE`; `adjuntosSha256` en minúsculas y `SHA256`; otro campo → `false`.
  3. Un valor inválido → «valor no valido en <campo>».
  4. Vacía o con más de 50 → error.
  5. `List.copyOf(r)`.
- **E.** Lo llama `desde`. Llama a `esIndicador`.
- **F.** `IllegalArgumentException`.
- **G.** `isc_doble_extension, ISC_ADJUNTO_EJECUTABLE` → `[ISC_ADJUNTO_EJECUTABLE, ISC_DOBLE_EXTENSION]`.
- **H.** Un trozo vacío (`a,,b`) falla la validación: una coma de más es un error, no se ignora.
- **I.** `F4-POL-01` (misma huella reordenada), `F4-POL-02` (51 valores, `sin-arroba`, `BAYES_SPAM`).
- **J.** «¿`@spam.test` es un remitente válido?» Sí: la parte local puede estar vacía y entonces significa «cualquiera de ese dominio».

## 2.10 `private static boolean esIndicador(String v)` (líneas 283–290)

- **A.** Privado y estático.
- **B.** Si un texto es el nombre de un `Indicador`.
- **C.** El nombre en mayúsculas.
- **D.** Recorre `Indicador.values()` y compara con `equals`.
- **E.** Lo llama `lista`.
- **F.** No lanza (no usa `valueOf`).
- **G.** `ISC_HTML` → `true`; `BAYES_SPAM` → `false`.
- **H.** Recorrer 17 valores es más claro que capturar la excepción de `valueOf`.
- **I.** `F4-POL-02`.
- **J.** «¿Una política puede pedir `ISC_ERROR_ANALISIS`?» Sí, es un indicador; pero el fallo cerrado no evalúa la política (decide RETENER directamente).

## 2.11 `public Decision evaluar(Analisis analisis, Sobre sobre)` (líneas 293–300)

> **F7 (`a3fcdb7`, líneas 331–333):** delega en `evaluar(analisis, sobre, Map.of())` (§4.5), que filtra las reglas con `cumple` de 3 argumentos.

- **A.** Público, de instancia.
- **B.** Decidir la acción para un mensaje analizado; nunca lanza (comentario).
- **C.** El análisis y el sobre.
- **D.**
  1. `coincidentes` = códigos de las reglas que cumplen, en orden.
  2. Ninguna → `Decision(predeterminada, "PREDETERMINADA", version, huella, [])`.
  3. Si no, busca la regla de la primera coincidente y devuelve `Decision(su accion, su codigo, version, huella, coincidentes)`.
- **E.** Lo llama `ClasificadorPoliticas.clasificar`. Llama a `Regla.cumple`.
- **F.** `orElseThrow()` no puede fallar: la primera coincidente es una regla de la lista.
- **G.** `ejecutableYHtml` → RETENER con 3 coincidentes (`F4-POL-03`).
- **H.** Evalúa **todas** las reglas aunque solo se aplique la primera, para registrar las coincidentes; con 200 reglas como mucho, el coste es pequeño. Buscar la regla por código después de filtrar es redundante (se podría guardar la primera `Regla`), pero correcto.
- **I.** `F4-POL-03`.
- **J.** «¿Pueden combinarse dos acciones, por ejemplo RETENER y ADVERTIR?» No: gana una regla.

## 2.12 `public List<String> conflictos()` (líneas 306–316)

- **A.** Público, de instancia.
- **B.** Pares de reglas con la misma prioridad y distinta acción.
- **C.** Ninguno.
- **D.** Dos bucles: para cada `i`, recorre las `j` siguientes **mientras** tengan la misma prioridad (las reglas están ordenadas); si las acciones difieren, añade `PRIORIDAD_IGUAL <codigo i> <codigo j>`.
- **E.** Lo llama `Principal.main` (avisos al arrancar) y `F4-POL-01`.
- **F.** No lanza.
- **G.** `PRIORIDAD_IGUAL advertir-html diferir-puntuacion`.
- **H.** No es un error: el empate es determinista. Es un aviso para la persona que escribió la política. No detecta conflictos lógicos más finos (una regla que tapa a otra), que el backend sí intenta (`PoliticaCorreoSimulador.implica`).
- **I.** `F4-POL-01`.
- **J.** «¿Dos reglas con la misma prioridad y la misma acción son un conflicto?» No: el resultado es el mismo gane cual gane.

## 2.13 `String canonica()` (líneas 318–326)

- **A.** De instancia, visibilidad de paquete.
- **B.** Texto canónico de toda la política.
- **C.** Ninguno.
- **D.** `formato=…\nversion=…\npredeterminada=…\n` y una línea `Regla.canonica()` por regla, en el orden ya ordenado.
- **E.** Lo llama el constructor (para la huella).
- **F.** No lanza.
- **G.** 7 líneas para la política de laboratorio (3 generales y 4 reglas).
- **H.** El orden de las reglas es el de evaluación, así que la huella cambia si cambia el orden de evaluación, y no si solo cambia el orden en el archivo.
- **I.** `F4-POL-01`.
- **J.** «¿Un comentario en el archivo cambia la huella?» No: los comentarios no llegan a `Properties`.

## 2.14 `private static String sha256(String texto)` (líneas 328–334)

- **A.** Privado y estático.
- **B.** SHA-256 en hexadecimal del texto en ASCII.
- **C.** `texto`.
- **D.** `HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes(US_ASCII)))`.
- **E.** Lo llama el constructor.
- **F.** `IllegalStateException` si falta el algoritmo.
- **G.** `76bb4fff…187c79` para la política de laboratorio (registro de Windows).
- **H.** ASCII es seguro: todo lo validado es ASCII.
- **I.** `F4-POL-01`.
- **J.** «¿La huella depende del sistema operativo?» No: el texto canónico y la codificación son fijos (UB-F4-02 lo comprobará en Ubuntu).

## 2.15 `static String dominio(String direccion)` (líneas 336–339)

- **A.** Estático, visibilidad de paquete.
- **B.** Dominio en minúsculas de una dirección, o `null`.
- **C.** La dirección (no `null`).
- **D.** Última `@`; sin ella o al final → `null`; si no, lo que sigue en minúsculas.
- **E.** Lo llama `Regla.cumple` (destinatarios y remitente).
- **F.** `NullPointerException` con `null` (no ocurre: el sobre no tiene `null`).
- **G.** `x@SPAM.test` → `spam.test`.
- **H.** Más simple que `AnalizadorMensaje.dominio`, porque las rutas del sobre ya las validó `RutaSmtp`.
- **I.** `F4-POL-03`.
- **J.** «¿Por qué no reutilizar el de `AnalizadorMensaje`?» Aquel limpia cabeceras con nombres y ángulos; aquí la entrada ya es una dirección limpia.

## 2.16 `public int version()`, `public Accion predeterminada()`, `public List<Regla> reglas()` y `public String huella()` (líneas 341–356)

Cuatro accesores triviales, con un A–J común.
- **A.** Públicos, de instancia.
- **B.** Exponer la versión, la acción predeterminada, las reglas ordenadas (inmutables) y la huella.
- **C.** Ninguno.
- **D.** Devuelven el campo.
- **E.** `Principal.main` (registro de arranque), `ClasificadorPoliticas.clasificar` (versión y huella del fallo cerrado) y las pruebas.
- **F.** No lanzan.
- **G.** `version()` → 1; `reglas().size()` → 4.
- **H.** No es un record porque el constructor calcula campos derivados (orden y huella) y debe ser privado.
- **I.** `F4-POL-01`, `F4-CFG-01`, `F4-POL-03` (`PREDETERMINADA.version() == 0`).
- **J.** «¿Se pueden modificar las reglas a través de `reglas()`?» No: es una lista inmutable de records inmutables.

---

# 3. `ClasificadorPoliticas.java`

## 3.0 La clase

`public final class ClasificadorPoliticas implements ColaDurable.Clasificador` (líneas 33–87).

Imports: `Analisis`, `AnalizadorMensaje`, `Indicador`, `ColaDurable`, `EstadoMensaje`, `Sobre`, `IOException`, `Files`, `LinkOption`, `Path`, `LinkedHashMap`, `List`, `Map`, `Set`, `BiFunction` y `Logger`.

| Miembro | Valor |
|---|---|
| `private static final Logger LOG` | Registro de la clase |
| `public static final String RECHAZO` | `550 5.7.1 Message rejected by policy` |
| `public static final String DIFERIDO` | `451 4.7.1 Message deferred by policy, try again later` |
| `private final Politica politica` | La política vigente |
| `private final BiFunction<byte[], String, Analisis> analizador` | El análisis; normalmente `AnalizadorMensaje::analizar` |

- **A.** Clase final que implementa la interfaz de la cola.
- **B.** Unir el análisis y la política con la cola: leer, analizar, evaluar y traducir la acción a un estado o a un rechazo.
- **C.** No aplica.
- **D.** Ver los métodos.
- **E.** La crea `Principal.main`; la llama `ColaDurable.BorradorDurable.confirmar`.
- **F.** Ver `clasificar`.
- **G.** `new ClasificadorPoliticas(Politica.PREDETERMINADA)`.
- **H.** Implementar `ColaDurable.Clasificador` (y no al revés) mantiene `cola` sin dependencia de `politicas`: la cola de F2 funciona igual con `SIN_ANALISIS`.
- **I.** `F4-INT-01` a `05`, `F4-CFG-01`.
- **J.** «¿Por qué el analizador es un `BiFunction`?» Para poder inyectar en las pruebas uno que falle (`F4-INT-04`) sin tocar la clase.

> **Campos desde F5–F7 (`a3fcdb7`):** `SUELO = "SUELO_ANALISIS_INCOMPLETO"` (público) e `INCOMPLETO = {ISC_CABECERA_MALFORMADA, ISC_MIME_MALFORMADO, ISC_LIMITE_ANALISIS, ISC_ERROR_ANALISIS}` (revisión); `politica` se sustituye por `Supplier<Politica> fuente` y `String origen` (F5); `Autenticador autenticador` (F7, puede ser `null`).

## 3.1 `public ClasificadorPoliticas(Politica politica)` (líneas 42–44)

- **A.** Constructor público.
- **B.** El clasificador de producción.
- **C.** `politica`.
- **D.** `this(politica, AnalizadorMensaje::analizar)`.
- **E.** Lo llaman `Principal.main` y las pruebas `F4-INT-01`, `02`, `03` y `05`.
- **F.** No lanza.
- **G.** `new ClasificadorPoliticas(politica(POLITICA))`.
- **H.** Delegar en el otro constructor evita repetir la asignación.
- **I.** `F4-INT-01`.
- **J.** «¿Valida que la política no sea `null`?» No; con `null` fallaría la primera llamada a `evaluar`, y el fallo cerrado retendría el mensaje.

## 3.2 `public ClasificadorPoliticas(Politica politica, BiFunction<byte[], String, Analisis> analizador)` (líneas 47–50)

> **F5 (`fc258fb`; líneas 54–56 en `a3fcdb7`):** delega en `this(() -> politica, "LOCAL", analizador)` (§4.6); el de 1 argumento sigue delegando en este con `AnalizadorMensaje::analizar`.

- **A.** Constructor público.
- **B.** Con otro analizador, para probar el fallo cerrado (comentario).
- **C.** `politica` y `analizador`.
- **D.** Guarda los dos campos.
- **E.** Lo llaman el constructor anterior y `F4-INT-04`.
- **F.** No lanza.
- **G.** `(datos, remitente) -> { throw new IllegalStateException(…); }`.
- **H.** Inyección de dependencia mínima, sin interfaz nueva.
- **I.** `F4-INT-04`.
- **J.** «¿Lo usa producción?» No: solo el constructor de un parámetro.

## 3.3 `public ColaDurable.Clasificacion clasificar(Path contenido, Sobre sobre) throws IOException` (líneas 52–75)

> **Revisión, F5 y F7 (`a3fcdb7`, líneas 78–81):** delega en `clasificar(contenido, sobre, null)` (§4.7), que contiene el cuerpo de abajo **más**: la política se pide a `fuente.get()` una vez por mensaje; la autenticación (si hay `Autenticador` e IP); el **suelo** (NUEVO-03): ENTREGAR o ADVERTIR con algún indicador de `INCOMPLETO` → RETENER con regla `SUELO_ANALISIS_INCOMPLETO`; y los atributos `decision.politica.origen` y `autenticacion.*`.

- **A.** Público, `@Override` de `ColaDurable.Clasificador.clasificar`.
- **B.** Decidir, antes del `250`, si se acepta y con qué estado.
- **C.** `contenido`: `tmp/<id>.eml`, ya forzado y cerrado; `sobre`: HELO, remitente y destinatarios.
- **D.**
  1. `datos = Files.readAllBytes(contenido)` (como mucho `maxOctetosMensaje`).
  2. `try`: `analisis = analizador.apply(datos, sobre.remitente())` y `decision = politica.evaluar(analisis, sobre)`.
  3. `catch (RuntimeException e)`: registra `politica: fallo inesperado del analisis (<Clase>); se retiene` y usa `Analisis(Set.of(ISC_ERROR_ANALISIS), 0, 0, List.of(), 0)` y `Decision(RETENER, "ERROR_ANALISIS", version, huella, List.of())`.
  4. `atributos` = `analisis.comoAtributos()` más `decision.comoAtributos()`.
  5. Registra `politica: accion=… regla=… puntuacion=… indicadores=…`.
  6. `switch (decision.accion())`: ENTREGAR o ADVERTIR → `Clasificacion(PENDIENTE_ENTREGA, null, atributos)`; RETENER → `Clasificacion(RETENIDO, null, atributos)`; RECHAZAR → `Clasificacion(null, RECHAZO, atributos)`; DIFERIR → `Clasificacion(null, DIFERIDO, atributos)`.
- **E.** Lo llama `ColaDurable.BorradorDurable.confirmar`. Llama a `Files.readAllBytes`, al analizador, a `Politica.evaluar`, a `comoAtributos` y al constructor de `Clasificacion`.
- **F.**
  - `IOException` de la lectura: sale; `confirmar` hace `deshacer()` y `SesionSmtp.confiar` responde `451 4.3.0`.
  - `RuntimeException` del análisis o de la evaluación: fallo cerrado.
  - `Error`: no se captura (H-F4-06).
- **G.** El escenario del adjunto `factura.pdf.exe` → `RETENIDO` con `decision.regla=retener-ejecutables`.
- **H.** El `switch` sobre el enum es exhaustivo: si se añadiera una acción, no compilaría sin su caso. El registro no incluye remitente, destinatarios ni asunto. Los atributos se calculan también para RECHAZAR y DIFERIR, aunque la cola los descarte.
- **I.** `F4-INT-01` a `05`.
- **J.** «¿Por qué no se analiza el flujo mientras llega, en vez de releer el archivo?» Para analizar exactamente lo guardado y no mezclar el análisis con la lectura del protocolo; el coste es una lectura más del disco (probablemente desde la *page cache*).

## 3.4 `public static Politica politicaDe(Path archivo) throws IOException` (líneas 78–86)

> **F7 (`a3fcdb7`, líneas 133–135):** delega en `politicaDe(archivo, false)` (§4.8). Desde F5 `Principal` usa el de 2 argumentos dentro de `abrirCola` y un error sale con **3** (la «F» de abajo, «sale con 2», es la de F4; H-DOC-F5F7-14).

- **A.** Público y estático.
- **B.** La política del archivo, o la predeterminada si no hay archivo.
- **C.** `archivo` o `null`.
- **D.**
  1. `null` → `Politica.PREDETERMINADA`.
  2. Enlace simbólico o no regular (sin seguir enlaces) → `IOException("archivo de politica ausente o enlazado")`.
  3. `Politica.cargar(archivo)`.
- **E.** Lo llama `Principal.main` (y `F4-CFG-01`).
- **F.** `IOException`; `Principal` imprime `Politica invalida: …` y sale con 2.
- **G.** `politicaDe(null)` → `PREDETERMINADA` (versión 0, ENTREGAR).
- **H.** Repite la comprobación de enlaces de `cargar` por claridad en el punto de entrada.
- **I.** `F4-CFG-01`.
- **J.** «¿Sin `--politicas`, el servidor acepta todo?» Acepta todo mensaje **válido** y lo deja `PENDIENTE_ENTREGA`; los controles de F1 a F3 siguen actuando.

---

# 4. Añadidos de la revisión, F5 y F7 (`356406a`, `fc258fb`, `a3fcdb7`; líneas de `a3fcdb7`)

**Quién los llama:** `integracion/PoliticasRemotas.construir/traducir` (`desde(p, autenticacion)`, `evaluable(campo, autenticacion)`), `arranque/Principal.abrirCola` (constructor de 4 argumentos y `politicaDe(archivo, autenticacion)`), `ColaDurable.BorradorDurable.confirmar` (`clasificar` de 3 argumentos), pruebas `F5-*`, `F7-POL-*`, `REV-*`. **Controles:** lo no evaluado **nunca** equivale a PASS; las condiciones de autenticación solo existen si el servidor autentica de verdad; el suelo de análisis incompleto no se puede desactivar.

## 4.0 Constantes `AUTENTICACION = {spf, dkim, dmarc}` y `RESULTADOS` (Politica, líneas 50–51)
`AUTENTICACION` (paquete) agrupa las condiciones de F7; `RESULTADOS` (privado) los 7 valores admitidos. `NO_EVALUABLES` sigue conteniendo `spf, dkim, dmarc, simbolos`: con autenticación se exceptúan solo las tres primeras.

## 4.1 `public boolean Regla.cumple(Analisis analisis, Sobre sobre, Map<String,String> autenticacion)` (82–111)
- **A.** Público de instancia (record `Regla`). **B.** Coincidencia incluyendo autenticación.
- **C.** Análisis, sobre y resultados `{spf, dkim, dmarc}` → valor.
- **D.** 1) para cada campo de `AUTENTICACION` presente en la regla: si la lista **no** contiene `autenticacion.getOrDefault(campo, "NO_EVALUADO")` → `false`; 2) el resto, igual que §2.1.2 (puntuación, indicadores, dominios, remitentes, huellas).
- **E.** `Politica.evaluar` (3) y el `cumple` de 2 (con `Map.of()`).
- **F.** No lanza.
- **G.** Regla `dkim=PASS`: sin resultados → no coincide; `dkim=TEMPERROR` → no coincide (`F7-POL-02`).
- **H.** `NO_EVALUADO` no pertenece a `RESULTADOS`, así que nunca coincide: lo desconocido no se trata como PASS.
- **I.** `F7-POL-01`, `F7-POL-02`. **J.** «¿Una regla `dmarc=FAIL` rechaza un mensaje no autenticado?» No; sin resultado la condición no se cumple.

## 4.2 `public static Politica cargar(Path archivo, boolean autenticacion)` (171–190)
A: público estático; `IOException`. B: como §2.4, con `desde(p, autenticacion)`. C: archivo y si hay autenticación. D: igual que §2.4. E: `ClasificadorPoliticas.politicaDe` (2), `cargar` (1). F: `IOException`. G: `politica-f7.properties` con `--dns-zona` → válida; sin él → «politica invalida: condicion dmarc no evaluable…». H: la misma política es válida o no según el servidor sepa evaluarla. I: `F7-POL-01` (vía `desde`). J: «¿Por qué no aceptar y no evaluar?» Una regla de RECHAZAR que nunca coincide da falsa seguridad.

## 4.3 `public static Politica desde(Properties p, boolean autenticacion)` (198–254)
A: público estático. B: como §2.5, con autenticación. C: propiedades y `autenticacion`. D: el paso 5 de §2.5 exceptúa `spf/dkim/dmarc` cuando `autenticacion` es `true`; las condiciones válidas son `CONDICIONES ∪ AUTENTICACION`; `lista` valida sus valores. E: `cargar` (2), `PoliticasRemotas.construir`, `F7-POL-01/02`. F: `IllegalArgumentException`. G: `regla.1.dmarc=FAIL` con `true` → regla con `listas={dmarc=[FAIL]}`. H: un único validador para archivo local y política remota. I: `F7-POL-01`, `F7-POL-02`, `F5-POL-02` (sin autenticación, `spf` falla). J: «¿`dmarc=fail` en minúsculas?» Se acepta y se guarda en mayúsculas.

## 4.4 `public static boolean evaluable(String campo)` (257–259) y `public static boolean evaluable(String campo, boolean autenticacion)` (261–263)
A–J: públicos estáticos; el de 1 argumento delega con `false`; `CONDICIONES.contains(campo) || (autenticacion && AUTENTICACION.contains(campo))`; los usa `PoliticasRemotas.traducir`; `F5-POL-02` (`spf` sin autenticación → `CONDICION_NO_EVALUABLE:spf`), `F7-POL-01` (con autenticación → CONFIRMADO); «¿`simbolos` es evaluable?» No: `traducir` lo renombra a `indicadores` si todos son `ISC_*`.

## 4.5 `public Decision evaluar(Analisis analisis, Sobre sobre, Map<String,String> autenticacion)` (336–347)
A: público. B: decisión con resultados de autenticación. C: análisis, sobre, resultados. D: reglas que cumplen (`cumple` de 3) → códigos; ninguna → `PREDETERMINADA`; si no, la primera (orden de prioridad y código). E: `ClasificadorPoliticas.clasificar` (3), `evaluar` (2), pruebas. F: no lanza. G: `pol.evaluar(a, s, Map.of("dkim","PASS")).regla()` = `ok` (`F7-POL-02`). H: misma semántica que F4. I: `F7-POL-*`. J: «¿Los resultados vienen del mensaje?» No: de `Autenticador`, nunca de `Authentication-Results` recibidos.

## 4.6 Constructores `ClasificadorPoliticas(Supplier<Politica> fuente, String origen, BiFunction<…> analizador)` (63–65) y `ClasificadorPoliticas(Supplier<Politica> fuente, String origen, BiFunction<…> analizador, Autenticador autenticador)` (68–74)
A: públicos. B: clasificador con política variable (F5) y autenticación opcional (F7). C: proveedor, origen (`LOCAL` o `INCIDESEC`), analizador, autenticador (o `null`). D: el de 3 delega con `null`; el de 4 asigna. E: `Principal.abrirCola` (4), `PruebasF5.colaCon` (3), `F7-POL-01` (4). F: no lanzan. G: `new ClasificadorPoliticas(remotas::actual, "INCIDESEC", AnalizadorMensaje::analizar, aut)`. H: el `Supplier` permite que `PoliticasRemotas` cambie la política sin recrear la cola. I: `F5-POL-04`, `F7-POL-01`. J: «¿Qué significa `origen`?» Queda en `decision.politica.origen` y en `motivoTecnico`.

## 4.7 `public ColaDurable.Clasificacion clasificar(Path contenido, Sobre sobre, String ipCliente)` (83–130, `@Override`)
- **A.** Público; `IOException`. **B.** Analizar, autenticar y decidir antes del punto de aceptación.
- **C.** Contenido en `tmp/`, sobre, IP literal (o `null`).
- **D.** 1) `politica = fuente.get()` (**una** lectura por mensaje); 2) `readAllBytes` (≤ `maxOctetosMensaje`); 3) con autenticador e IP: `autenticador.evaluar(...)`; `RuntimeException` → aviso y `autenticacion.motivo=ERROR_INTERNO` (sin resultados); 4) `resultados` = `spf/dkim/dmarc` presentes; 5) `analizador.apply` y `politica.evaluar(analisis, sobre, resultados)`; `RuntimeException` → `ISC_ERROR_ANALISIS` y RETENER `ERROR_ANALISIS`; 6) **suelo**: ENTREGAR o ADVERTIR con algún indicador de `INCOMPLETO` → RETENER con regla `SUELO` (conserva versión, huella y coincidentes); 7) atributos = análisis + decisión + `decision.politica.origen` + autenticación; registro de acción, regla, puntuación e indicadores; 8) `switch`: ENTREGAR/ADVERTIR → `PENDIENTE_ENTREGA`; RETENER → `RETENIDO`; RECHAZAR → `550 5.7.1`; DIFERIR → `451 4.7.1`.
- **E.** `BorradorDurable.confirmar` (línea 581), el de 2 argumentos.
- **F.** `IOException` de lectura (→ `451 4.3.0` en la sesión).
- **G.** Boundary de 71 caracteres con `PREDETERMINADA` → RETENIDO `SUELO_ANALISIS_INCOMPLETO` (`REV-MIM-03`); `dmarc=FAIL` → 550 (`F7-POL-01`).
- **H.** El suelo protege justo el caso en que el análisis no sabe lo que hay dentro; RECHAZAR y DIFERIR se respetan por ser más estrictos. La autenticación va **antes** de la decisión para que la política pueda usarla.
- **I.** `REV-MIM-03`, `F5-POL-04`, `F7-POL-01`. **J.** «¿Puede la política de IncideSec desactivar el suelo?» No: está en el código, no en la política.

## 4.8 `public static Politica politicaDe(Path archivo, boolean autenticacion)` (137–145)
A–J: público estático; `null` → `PREDETERMINADA`; enlace o no regular → `IOException`; `Politica.cargar(archivo, autenticacion)`; lo llama `Principal.abrirCola` (sin cliente); `F4-CFG-01` (vía el de 1); «¿qué código de salida da un error?» **3** desde F5 (H-DOC-F5F7-14).
