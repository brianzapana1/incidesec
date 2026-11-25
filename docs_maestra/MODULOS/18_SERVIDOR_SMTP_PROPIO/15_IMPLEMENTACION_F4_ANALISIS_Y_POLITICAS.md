# 18 — Implementación F4: análisis local de mensajes y motor de políticas

> **ESTADO (2026-11-25, commit local `c7b27fc`, padre `2081c45`): IMPLEMENTADO y PROBADO EN WINDOWS. PENDIENTE DE VALIDACIÓN UBUNTU.**
>
> - **Versión:** `smtp/pom.xml` pasa de `0.3.0-F3` a `0.4.0-F4`.
> - **Prueba en Windows (2026-11-25, JDK 21.0.9, `mvn -B -ntp verify` sobre `c7b27fc`):** 131 correctas, 0 fallos, 1 OMITIDA (`F2-RUT-01`). Resultado aportado por Claude principal.
> - **JAR:** `smtp/target/incidesec-smtp-0.4.0-F4.jar`, SHA-256 en Windows `27db00221899666958d38bbdf1404355033ef3e72009dbf2962d6d49e4f15446`.
> - **Prueba manual en Windows:** el JAR arrancado con `--puerto=2526 --directorio-cola=<temporal> --politicas=smtp/scripts/politica-laboratorio.properties` y `python -I smtp/scripts/escenarios_f2_f4.py 2526` dieron **9/9 OK** y salida 0. Registro de arranque: `politica version=1 sha256=76bb4fff…187c79 reglas=4` (huella acortada tal como se aportó). Detalle de los 9 escenarios en §10.2.
> - **NO EJECUTADO:** nada de F4 en Ubuntu (`16_VALIDACION_UBUNTU_F2_F4.md`); ningún correo real; ningún antivirus ni SPF/DKIM/DMARC (no existen).
> - Fuentes leídas con `git show c7b27fc:<ruta>` y `git diff 2081c45 c7b27fc -- smtp/`. Inventario verificado con `javap -p` sobre `smtp/target/classes`, compilado desde `c7b27fc` (el árbol de `smtp/` coincide con `c7b27fc`). Explicación por método: `ARCHIVOS/08_ANALISIS.md`, `ARCHIVOS/09_POLITICAS.md` y, para la cola, `ARCHIVOS/07_COLA.md` §2, §4 y §5.

---

## 1. Estado por pieza

| Pieza | Estado | Código | Prueba (Windows) |
|---|---|---|---|
| Análisis de cabeceras RFC 5322 con plegado | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `AnalizadorMensaje.separar`, `agregar` y `analizar` | `F4-CAB-01` a `03` |
| Estructura MIME (RFC 2045 y 2046) con límites | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `parte`, `partesMultipart`, `hoja` | `F4-MIM-02` a `04` |
| Decodificación base64 (alfabeto comprobado) y quoted-printable | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `decodificar`, `quotedPrintable` | `F4-MIM-01`, `03`, `05` |
| Adjuntos: nombre (incluido RFC 2231 `filename*`), extensiones peligrosas y SHA-256 decodificado | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `nombreArchivo`, `revisarExtensiones`, `sanear`, `sha256` | `F4-MIM-01`, `F4-MIM-05` |
| Enlaces y direcciones IP ocultas | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `contarEnlaces` | `F4-MIM-02`, `F4-URL-01` |
| Robustez ante entradas aleatorias (nunca lanza) | IMPLEMENTADO, PROBADO EN WINDOWS (500 mensajes aleatorios) | Todo `AnalizadorMensaje` | `F4-FUZ-01` |
| Política en archivo `.properties` con esquema cerrado | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `Politica.cargar`, `desde`, `lista` | `F4-POL-02`, `F4-CFG-01` |
| Evaluación (Y entre condiciones, O en listas, prioridad, desempate por código, predeterminada) | IMPLEMENTADO, PROBADO EN WINDOWS | `Politica.Regla.cumple`, `Politica.evaluar` | `F4-POL-03` |
| Huella SHA-256 canónica y conflictos `PRIORIDAD_IGUAL` | IMPLEMENTADO, PROBADO EN WINDOWS | `canonica`, `huella`, `conflictos` | `F4-POL-01` |
| Decisión al final de DATA, antes del `250` | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `ColaDurable.BorradorDurable.confirmar` → `ClasificadorPoliticas.clasificar` | `F4-INT-01` a `04` |
| Estados `PENDIENTE_ENTREGA` y `RETENIDO` con atributos `analisis.*` y `decision.*` | IMPLEMENTADO, PROBADO EN WINDOWS, PENDIENTE DE VALIDACIÓN UBUNTU | `EstadoMensaje`, `Metadatos` | `F4-INT-01`, `03`, `05`, `06` |
| Fallo cerrado ante un error del análisis (`RETENIDO`, `ERROR_ANALISIS`) | IMPLEMENTADO, PROBADO EN WINDOWS | `ClasificadorPoliticas.clasificar` | `F4-INT-04` |
| Política inválida impide arrancar (salida 2) | IMPLEMENTADO; la salida 2 de `Principal` **sin prueba automática** (llama a `System.exit`) | `Principal.main` | `F4-CFG-01` prueba la excepción, no la salida |
| Entrega (ENTREGAR o ADVERTIR llegan a un buzón) | **NO IMPLEMENTADO** (F6) | — | — |
| Liberación de un `RETENIDO` | **NO IMPLEMENTADO** (orden de IncideSec, F5) | — | — |
| SPF, DKIM, DMARC | **NO IMPLEMENTADO** (F7); la política los rechaza al cargar | `Politica.NO_EVALUABLES` | `F4-POL-02` |
| Antivirus, ejecución de adjuntos, apertura de enlaces | **NO SE HACE** por diseño | — | — |

---

## 2. Qué hace F4, en una frase

Cuando el cliente termina el contenido (`.`), y **antes** de responder, el servidor lee el mensaje ya escrito en `tmp/`, extrae **indicadores** explicables (falta `From`, adjunto `.exe`, enlace a una IP…), suma sus pesos, evalúa la **política de laboratorio** y, según la acción, acepta el mensaje con el estado `PENDIENTE_ENTREGA` o `RETENIDO`, o lo rechaza con `550 5.7.1` o `451 4.7.1` sin dejar rastro.

| Palabra | Qué significa en F4 | ¿Existe? |
|---|---|---|
| **Análisis** | Recorrer cabeceras y MIME y producir indicadores, recuentos y huellas | Sí |
| **Decisión** | La acción que elige la política (ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR) | Sí |
| **Aceptación** | `250` tras el compromiso en disco (F2) | Sí, solo si la decisión no es RECHAZAR ni DIFERIR |
| **Retención** | El mensaje aceptado queda en `RETENIDO` y no saldrá sin orden | Sí (el estado); la orden es F5 |
| **Entrega** | Llevar el mensaje al buzón | **No** (F6). `ENTREGAR` solo deja `PENDIENTE_ENTREGA` |

---

## 3. Conceptos técnicos nuevos

Cada concepto: definición sencilla, explicación técnica, ejemplo, aplicación en IncideSec, justificación, alternativas y qué pasaría si faltara.

**3.1 Cabecera RFC 5322 y plegado (*folding*)**
- **Definición sencilla:** las primeras líneas de un correo son pares `Nombre: valor`, hasta una línea vacía. Una cabecera larga puede continuar en la línea siguiente si esta empieza con un espacio o un tabulador.
- **Explicación técnica:** RFC 5322 §2.2: el nombre son caracteres imprimibles del 33 al 126 salvo `:`; §2.2.3: el «desplegado» (*unfolding*) consiste en quitar el `CR LF` que precede al blanco. §3.6: `From` y `Date` son obligatorias y únicas; `Message-ID` es recomendada.
- **Ejemplo:** `Subject: una\r\n  linea plegada` es **una** cabecera con valor `una  linea plegada`.
- **Aplicación en IncideSec:** `AnalizadorMensaje.separar` lee línea a línea (ISO-8859-1, un carácter por octeto), une las continuaciones y valida el nombre con `NOMBRE_CABECERA = [\x21-\x39\x3B-\x7E]+`. Indicadores: `ISC_SIN_FROM`, `ISC_FROM_MULTIPLE`, `ISC_SIN_DATE`, `ISC_SIN_MESSAGE_ID`, `ISC_CABECERA_MALFORMADA`.
- **Justificación:** sin desplegar, un atacante escondería un `From` repartido en dos líneas.
- **Alternativas:** Jakarta Mail (`MimeMessage`), una dependencia nueva no autorizada (DP-SMTP-02 fija «solo JDK»).
- **Si faltara:** las comprobaciones de `From` y `Reply-To` serían fáciles de esquivar.

**3.2 MIME *multipart* y *boundary***
- **Definición sencilla:** un correo con adjuntos es una «caja» con varias partes separadas por una línea marcadora.
- **Explicación técnica:** RFC 2046 §5.1.1: `Content-Type: multipart/mixed; boundary="b1"`; cada parte empieza tras una línea `--b1` y el conjunto termina con `--b1--`. El `CR LF` que precede al delimitador pertenece al delimitador. El *boundary* tiene de 1 a 70 caracteres y puede ir seguido de blancos (*transport padding*). Las partes pueden anidarse.
- **Ejemplo:** `multipart/mixed` con una parte `text/plain` y otra `application/octet-stream` = 3 partes contadas (la raíz y dos hojas), como en `F4-MIM-01`.
- **Aplicación en IncideSec:** `parte` (recursiva, con `MAX_PROFUNDIDAD = 5` y `MAX_PARTES = 100`), `partesMultipart` (rangos de octetos) y `stripFinal` (blancos finales).
- **Justificación:** los adjuntos peligrosos viven dentro de partes; hay que recorrerlas sin perder el control de la memoria ni de la recursión.
- **Alternativas:** una biblioteca MIME (no autorizada); analizar solo la primera parte (insuficiente).
- **Si faltara:** un `.exe` en la segunda parte pasaría inadvertido.

**3.3 `Content-Transfer-Encoding`: base64 y quoted-printable**
- **Definición sencilla:** SMTP clásico transporta texto de 7 bits; para meter binarios se «traducen» a letras.
- **Explicación técnica:** RFC 2045 §6.8 (base64: 64 símbolos `A–Z a–z 0–9 + /` y relleno `=`) y §6.7 (quoted-printable: `=XX` en hexadecimal y `=` al final de línea como salto suave). **Trampa del JDK:** `Base64.getMimeDecoder()` **ignora** los caracteres que no son del alfabeto, en lugar de fallar. Un adjunto `%%%%` se decodificaría como vacío sin aviso.
- **Ejemplo:** `hola=3Dmundo=\r\n sigue` se decodifica como `hola=mundo sigue` (`F4-MIM-05`).
- **Aplicación en IncideSec:** `decodificar` comprueba primero el alfabeto con `BASE64 = [A-Za-z0-9+/=\r\n\t ]*` y, si no lo cumple, marca `ISC_MIME_MALFORMADO` y devuelve los octetos crudos; `quotedPrintable` decodifica a mano. La huella del adjunto se calcula sobre el contenido **decodificado**, que es el archivo real.
- **Justificación:** una huella del texto base64 no coincidiría con la del archivo que conoce un analista o una lista de huellas.
- **Alternativas:** `Base64.getDecoder()` (estricto, pero no admite los saltos de línea de MIME).
- **Si faltara:** las listas `adjuntosSha256` de la política nunca coincidirían.

**3.4 RFC 2231: `filename*`**
- **Definición sencilla:** una forma de escribir nombres de archivo con caracteres especiales, codificados con `%XX`.
- **Explicación técnica:** `filename*=UTF-8''nota%2Edocm`: juego de caracteres, idioma (vacío) y valor con `%` hexadecimal. RFC 2231 permite además **continuaciones** (`filename*0*`, `filename*1*`).
- **Ejemplo:** `nota%2Edocm` → `nota.docm` → `ISC_ADJUNTO_MACROS` (`F4-MIM-05`).
- **Aplicación en IncideSec:** `nombreArchivo` prefiere `filename*`, toma lo que sigue a la última comilla simple y lo pasa por `porcentaje`. Después prueba `filename` y, por último, el `name` de `Content-Type`. **No** une continuaciones (hallazgo H-F4-02).
- **Justificación:** sin decodificar, `nota%2Edocm` no tendría extensión visible.
- **Alternativas:** Jakarta Mail (`ParameterList`), no autorizado.
- **Si faltara:** un nombre codificado escondería la extensión peligrosa.

**3.5 Indicador y puntuación propia**
- **Definición sencilla:** una pista con nombre fijo (`ISC_URL_IP`) y un peso entero; la puntuación del mensaje es la suma de los pesos.
- **Explicación técnica:** `enum Indicador` con 17 valores y su `peso()`. `Analisis.indicadores` es un **conjunto**: un indicador cuenta una vez aunque aparezca 10 veces. El prefijo `ISC_` los distingue de los símbolos de Rspamd.
- **Ejemplo:** `Subject: sin cabeceras` + `http://10.1.1.1/` → `ISC_SIN_FROM` (3) + `ISC_SIN_DATE` (1) + `ISC_SIN_MESSAGE_ID` (1) + `ISC_URL` (0) + `ISC_URL_IP` (3) = **8**, que la política de laboratorio difiere con `451 4.7.1`.
- **Aplicación en IncideSec:** `AnalizadorMensaje.analizar` suma los pesos; `Politica.Regla.cumple` compara con `puntuacionMinima`.
- **Justificación:** cada decisión se puede explicar indicador por indicador en la defensa y en la auditoría.
- **Alternativas:** un modelo estadístico (bayesiano, como Rspamd); no explicable con la misma sencillez y sin datos de entrenamiento.
- **Si faltara:** solo habría reglas por remitente o destino.

**3.6 Fallo cerrado (*fail-closed*)**
- **Definición sencilla:** si el control de seguridad falla, el sistema elige la opción segura, no la cómoda.
- **Explicación técnica:** ante una `RuntimeException` del análisis o de la evaluación, `ClasificadorPoliticas.clasificar` sustituye el resultado por `Analisis(Set.of(ISC_ERROR_ANALISIS), 0, 0, List.of(), 0)` y `Decision(RETENER, "ERROR_ANALISIS", …)`.
- **Ejemplo:** `F4-INT-04` inyecta un analizador que lanza `IllegalStateException`: el mensaje se acepta (`250`) y queda `RETENIDO` con `decision.regla=ERROR_ANALISIS`.
- **Aplicación en IncideSec:** se **acepta y retiene**, no se rechaza: un mensaje que siempre rompe el análisis provocaría reintentos sin fin si se respondiera `451`, y se perdería si se respondiera `550`.
- **Justificación:** retener no entrega nada sin revisar y no pierde el mensaje.
- **Alternativas:** fallo abierto (entregar si el análisis falla), inaceptable en un sistema de seguridad; `451` (bucle de reintentos).
- **Si faltara:** un error de programación entregaría mensajes sin analizar.

**3.7 Esquema cerrado**
- **Definición sencilla:** el archivo de política solo admite las claves que el servidor sabe evaluar; cualquier otra impide arrancar.
- **Explicación técnica:** `Politica.desde` rechaza claves desconocidas, condiciones `NO_EVALUABLES` (`spf`, `dkim`, `dmarc`, `simbolos`) y valores con forma inválida. Es la misma idea que `PoliticaCorreoValidador` del backend.
- **Ejemplo:** `regla.4.spf=FAIL` → `IOException: politica invalida: condicion spf no evaluable por este servidor (SPF/DKIM/DMARC llegan en F7; no hay simbolos de Rspamd)` → salida 2.
- **Aplicación en IncideSec:** `Politica.desde` y `lista`.
- **Justificación:** una condición ignorada en silencio haría que una regla «retener si SPF falla» no retuviera nunca, sin que nadie lo supiera.
- **Alternativas:** esquema abierto con avisos (más cómodo, más peligroso).
- **Si faltara:** errores de configuración invisibles.

**3.8 Forma canónica y huella SHA-256**
- **Definición sencilla:** escribir la política de una sola manera posible (ordenada) y calcular su «huella dactilar».
- **Explicación técnica:** `Politica.canonica` escribe `formato`, `version`, `predeterminada` y cada regla ya ordenada por (prioridad, código), con sus listas ordenadas y sin duplicados, y `puntuacionMinima` con 3 decimales. La huella es el SHA-256 de ese texto en ASCII.
- **Ejemplo:** `ISC_ADJUNTO_EJECUTABLE,ISC_DOBLE_EXTENSION` y `isc_doble_extension, ISC_ADJUNTO_EJECUTABLE` dan la **misma** huella; cambiar `version=3` por `version=4` la cambia (`F4-POL-01`).
- **Aplicación en IncideSec:** cada decisión guarda `decision.politica.version` y `decision.politica.sha256`: se sabe con qué política exacta se decidió.
- **Justificación:** dos archivos iguales en significado deben ser indistinguibles; uno distinto, nunca.
- **Alternativas:** el SHA-256 del archivo tal cual (cambia con un espacio o un comentario).
- **Si faltara:** no se podría probar qué reglas aplicó el servidor a un mensaje.

**3.9 Decisión en el final de DATA (*milter*)**
- **Definición sencilla:** analizar el mensaje **mientras el cliente espera la respuesta**, para poder rechazarlo en la misma conversación.
- **Explicación técnica:** un *milter* (*mail filter*, el protocolo de Sendmail/Postfix que usa el gateway con Rspamd) recibe el mensaje completo tras el `.` y devuelve aceptar, rechazar o diferir **antes** de que el MTA responda.
- **Ejemplo:** `malo@spam.test` recibe `550 5.7.1 Message rejected by policy` en la misma sesión; no se guarda nada.
- **Aplicación en IncideSec:** `ColaDurable.BorradorDurable.confirmar` llama a `clasificador.clasificar(cuerpoTmp, sobre)` tras el `fsync` del contenido y **antes** del punto de aceptación (D-SMTP-F4-01, §6).
- **Justificación:** rechazar en SMTP deja la responsabilidad en el remitente y evita generar rebotes.
- **Alternativas:** aceptar y analizar después (§6).
- **Si faltara:** RECHAZAR y DIFERIR serían imposibles: todo mensaje recibiría `250`.

---

## 4. `AnalizadorMensaje`: qué analiza

### 4.1 Recorrido

1. `analizar(mensaje, remitenteSobre)` separa las cabeceras de la raíz (`separar`).
2. Comprueba `From` (0 o más de 1), `Date`, `Message-ID`, el dominio de `Reply-To` frente al de `From`, y el dominio del sobre (`MAIL FROM`) frente al de `From`. Con `MAIL FROM:<>` (remitente vacío) no hay dominio y no se compara.
3. Recorre la entidad con `parte`: si el tipo es `multipart/*`, comprueba la profundidad y el *boundary*, divide con `partesMultipart` y vuelve a `parte` con cada trozo; si no, `hoja`.
4. `hoja`: `text/html` → `ISC_HTML`; nombre de archivo y `Content-Disposition` → ¿adjunto?; decodifica; si es adjunto, `ISC_ADJUNTO`, extensiones, nombre saneado, tamaño y SHA-256; si es `text/*`, cuenta enlaces.
5. Suma los pesos y devuelve `Analisis`.

### 4.2 Límites

| Constante | Valor | Qué limita | Al alcanzarlo |
|---|---:|---|---|
| `MAX_CABECERAS` | 200 | Cabeceras guardadas por entidad (mensaje o parte) | `ISC_LIMITE_ANALISIS`; las siguientes se leen, pero no se guardan |
| `MAX_PARTES` | 100 | Partes recorridas en total (la raíz cuenta como 1) | `ISC_LIMITE_ANALISIS`; el resto no se analiza (`F4-MIM-04`: 120 partes → `partes() == 100`) |
| `MAX_PROFUNDIDAD` | 5 | Anidamiento de `multipart` | `ISC_LIMITE_ANALISIS`; la rama no se abre (`F4-MIM-04`: 6 niveles) |
| `MAX_ADJUNTOS` | 50 | Adjuntos guardados en `Analisis.adjuntos` | `ISC_LIMITE_ANALISIS`; los siguientes no se cuentan |
| `MAX_BOUNDARY` | 70 | Longitud del *boundary* (RFC 2046 §5.1.1) | `ISC_MIME_MALFORMADO`; el `multipart` no se divide (`F4-MIM-03`: 71) |

La recursión de `parte` está acotada por `MAX_PROFUNDIDAD`, así que no puede desbordar la pila. Cada nivel vuelve a recorrer su rango, de modo que el trabajo total es, como mucho, unas 6 pasadas sobre el mensaje.

### 4.3 Memoria

- `ClasificadorPoliticas.clasificar` lee el contenido **una vez más** con `Files.readAllBytes`: como mucho `maxOctetosMensaje` (por defecto 1 MiB; máximo 10 MiB).
- Encima de eso, `decodificar` copia el rango de cada hoja (`Arrays.copyOfRange`); la comprobación base64 crea un `String` del mismo tamaño; el contenido decodificado ocupa hasta 3/4 del base64; y `contarEnlaces` crea otro `String` de las partes de texto. Las hojas no se solapan, así que cada copia suma, como mucho, el tamaño del mensaje.
- **Estimación por lectura del código (no medida): un pico de 3 a 4 veces `maxOctetosMensaje` por sesión que analiza.** Con `PRESUPUESTO_MENSAJES` (32 MiB = `maxConexiones × maxOctetosMensaje`), el peor caso simultáneo rondaría 100–130 MiB de montículo. `Configuracion.java` ya avisaba: «shortcut: tope fijo, no derivado del heap; revisarlo si F4 necesita más memoria por análisis». La revisión no se hizo en F4: **POR_VERIFICAR** con una medida real (hallazgo H-F4-05).
- El análisis ocurre **fuera** de cualquier bloque `synchronized` de la cola: dos sesiones analizan en paralelo.

### 4.4 Formatos inválidos

Regla del código: **marcar un indicador y seguir; nunca lanzar por el contenido**.
- Línea de cabecera sin `nombre:` → `ISC_CABECERA_MALFORMADA` y el resto se trata como cuerpo.
- `multipart` sin *boundary*, con uno de más de 70, sin cierre `--b--` o sin partes → `ISC_MIME_MALFORMADO` (sin cierre: la última parte abierta se analiza igualmente).
- base64 con caracteres ajenos, o que el decodificador rechaza → `ISC_MIME_MALFORMADO` y se usan los octetos crudos.
- quoted-printable con un `=` no seguido de dos cifras hexadecimales ni de `CR LF` → `ISC_MIME_MALFORMADO`.
- Codificación desconocida (`x-raro`) → `ISC_MIME_MALFORMADO`.
- `F4-FUZ-01` envía 500 mensajes aleatorios (semilla fija `20261125`) de hasta 400 caracteres de un alfabeto con `:`, `;`, `=`, comillas, `--`, `boundary`, `base64` y saltos: ninguno lanza.
- Si, aun así, algo lanzara una `RuntimeException`, el fallo cerrado de `ClasificadorPoliticas` (§3.6) retiene el mensaje.

### 4.5 Indicadores y pesos

| Indicador | Peso | Cuándo se marca (método) |
|---|---:|---|
| `ISC_SIN_FROM` | 3 | No hay cabecera `From` (`analizar`) |
| `ISC_FROM_MULTIPLE` | 3 | Más de un `From` (`analizar`) |
| `ISC_SIN_DATE` | 1 | No hay `Date` (`analizar`) |
| `ISC_SIN_MESSAGE_ID` | 1 | No hay `Message-ID` (`analizar`) |
| `ISC_CABECERA_MALFORMADA` | 2 | Una línea de cabeceras sin la forma `nombre: valor` (`separar`) |
| `ISC_REPLY_TO_DISTINTO` | 2 | El dominio de `Reply-To` no es el de `From` (`analizar`) |
| `ISC_REMITENTE_SOBRE_DISTINTO` | 1 | El dominio de `MAIL FROM` no es el de `From` (`analizar`) |
| `ISC_MIME_MALFORMADO` | 3 | Estructura o codificación inválidas (`parte`, `partesMultipart`, `decodificar`, `quotedPrintable`) |
| `ISC_LIMITE_ANALISIS` | 2 | Se alcanzó un límite de §4.2 (`agregar`, `parte`, `hoja`) |
| `ISC_ADJUNTO` | 0 | Hay al menos un adjunto (informativo) (`hoja`) |
| `ISC_ADJUNTO_EJECUTABLE` | 6 | Última extensión en `EJECUTABLES` (25: `exe`, `com`, `scr`, `pif`, `bat`, `cmd`, `js`, `jse`, `vbs`, `vbe`, `wsf`, `wsh`, `hta`, `ps1`, `msi`, `msp`, `jar`, `lnk`, `dll`, `cpl`, `reg`, `iso`, `img`, `vhd`, `apk`) (`revisarExtensiones`) |
| `ISC_ADJUNTO_MACROS` | 4 | Última extensión en `MACROS` (9: `docm`, `dotm`, `xlsm`, `xltm`, `xlam`, `pptm`, `potm`, `ppsm`, `sldm`) (`revisarExtensiones`) |
| `ISC_DOBLE_EXTENSION` | 4 | Ejecutable con una extensión no vacía delante, como `factura.pdf.exe` (`revisarExtensiones`) |
| `ISC_HTML` | 0 | Una parte `text/html` (informativo) (`hoja`) |
| `ISC_URL` | 0 | Al menos un enlace `http://` o `https://` en una parte de texto (informativo) (`contarEnlaces`) |
| `ISC_URL_IP` | 3 | Un enlace cuyo anfitrión es una IP: IPv4 con puntos, entero decimal (`2130706433`), hexadecimal (`0x7f.0.0.1`) o IPv6 entre corchetes (`contarEnlaces`) |
| `ISC_ERROR_ANALISIS` | 0 | El análisis falló de forma inesperada (lo pone `ClasificadorPoliticas`, no el analizador) |

Suma máxima teórica (todos menos los incompatibles `ISC_SIN_FROM`/`ISC_FROM_MULTIPLE` a la vez): 3 + 1 + 1 + 2 + 2 + 1 + 3 + 2 + 6 + 4 + 4 + 3 = 32. `Politica.puntuacion` acepta umbrales entre −1000 y 1000.

### 4.6 Qué NO hace

- No ejecuta adjuntos ni los abre con ningún programa.
- No abre enlaces ni resuelve nombres: **ninguna conexión de red**.
- No es un antivirus: una extensión inocente con contenido malicioso no se detecta; la huella solo sirve si alguien la conoce.
- No es un detector completo de *phishing*: no compara el texto del enlace con su destino, no reconoce dominios parecidos ni lee HTML (un enlace con entidades `&#58;` no se reconoce).
- No evalúa SPF, DKIM ni DMARC hasta F7 (y la política lo dice al cargar).
- No decodifica RFC 2047 (`=?UTF-8?B?…?=`) en los nombres de archivo: la extensión de un nombre así queda oculta (hallazgo H-F4-01).
- No une las continuaciones de RFC 2231 (`filename*0*`, `filename*1*`) (H-F4-02).
- No abre `message/rfc822`: un correo adjunto dentro de otro se trata como una hoja (H-F4-03).
- No modifica el mensaje: los octetos guardados son los recibidos.
- No copia el asunto ni el texto en el estado ni en el registro: solo indicadores, recuentos, nombres saneados y huellas.

---

## 5. Motor de políticas

### 5.1 Formato del archivo

Un `.properties` del JDK (ISO-8859-1, `#` comentario), de 256 KiB como mucho, que no puede ser un enlace simbólico. Ejemplo real (`smtp/scripts/politica-laboratorio.properties`):

```properties
formato=incidesec-smtp-politica/1
version=1
predeterminada=ENTREGAR
reglas=4
regla.1.codigo=retener-ejecutables
regla.1.prioridad=10
regla.1.accion=RETENER
regla.1.indicadores=ISC_ADJUNTO_EJECUTABLE,ISC_DOBLE_EXTENSION
regla.2.codigo=rechazar-spam
regla.2.prioridad=20
regla.2.accion=RECHAZAR
regla.2.remitentes=@spam.test
regla.3.codigo=diferir-puntuacion
regla.3.prioridad=30
regla.3.accion=DIFERIR
regla.3.puntuacionMinima=8
regla.4.codigo=advertir-html
regla.4.prioridad=40
regla.4.accion=ADVERTIR
regla.4.indicadores=ISC_HTML
regla.4.dominiosDestino=lab.invalid
```

| Clave | Obligatoria | Forma | Validación (método) |
|---|---|---|---|
| `formato` | Sí | Exactamente `incidesec-smtp-politica/1` | `desde` |
| `version` | Sí | Entero 1 a `Integer.MAX_VALUE` | `entero` |
| `predeterminada` | No (`ENTREGAR`) | `ENTREGAR`, `ADVERTIR` o `RETENER` | `accion`; RECHAZAR y DIFERIR prohibidas |
| `reglas` | No (`0`) | Entero 0 a 200 (`MAX_REGLAS`) | `entero` |
| `regla.N.codigo` | Sí por regla | `[A-Za-z0-9][A-Za-z0-9_.-]{0,79}`, único | `desde` |
| `regla.N.prioridad` | Sí por regla | 1 a 100 000 | `entero` |
| `regla.N.accion` | Sí por regla | Una de las 5 acciones (mayúsculas o minúsculas) | `accion` |
| `regla.N.indicadores` | Condición | Lista de nombres de `Indicador` | `lista` → `esIndicador` |
| `regla.N.puntuacionMinima` | Condición | Decimal entre −1000 y 1000; se guarda con 3 decimales | `puntuacion` |
| `regla.N.dominiosDestino` | Condición | Lista de dominios en minúsculas (≤ 253) | `lista` (`DOMINIO`) |
| `regla.N.remitentes` | Condición | Lista de direcciones o `@dominio` (≤ 320) | `lista` (`REMITENTE`) |
| `regla.N.adjuntosSha256` | Condición | Lista de 64 hexadecimales (se pasan a minúsculas) | `lista` (`SHA256`) |

`N` va de 1 a `reglas`, sin ceros a la izquierda (`regla\.([1-9][0-9]{0,2})\.`). Cada lista tiene de 1 a 50 valores (`MAX_LISTA`). Cada regla necesita al menos una condición.

### 5.2 Esquema cerrado

Se rechaza al cargar (excepción → `Politica invalida: …` → salida 2):
- `formato` distinto, `version` no entera o fuera de rango;
- cualquier clave que no sea de las cuatro generales ni `regla.N.<campo>`, o con `N` mayor que `reglas`;
- `spf`, `dkim`, `dmarc` y `simbolos`, con el mensaje «no evaluable por este servidor»;
- cualquier otro campo (`regla.4.asunto=gratis` → «condicion desconocida»);
- acción desconocida (`BORRAR`), código repetido, indicador inexistente (`BAYES_SPAM`), remitente sin `@`, umbral 5000, lista de 51 valores, regla sin condiciones, `predeterminada=RECHAZAR`.

Las 15 variantes están en `F4-POL-02`.

### 5.3 Condiciones y operadores

`Politica.Regla.cumple(analisis, sobre)`:
- **Y** entre las condiciones presentes: basta que una falle para que la regla no coincida.
- **O** dentro de cada lista: basta un valor.

| Condición | Se cumple si… |
|---|---|
| `puntuacionMinima` | `analisis.puntuacion() ≥ puntuacionMinima` (comparación con `BigDecimal`) |
| `indicadores` | Algún indicador del análisis está en la lista |
| `dominiosDestino` | Algún destinatario del sobre tiene un dominio de la lista |
| `remitentes` | El remitente del sobre (en minúsculas) está en la lista, o su `@dominio`. `MAIL FROM:<>` no coincide nunca |
| `adjuntosSha256` | Algún adjunto tiene una huella de la lista |

Es la misma semántica que `PoliticaCorreoSimulador.cumple` del backend (`../07_INTEGRACIONES/ARCHIVOS/07_POLITICAS_DE_CORREO.md`).

### 5.4 Acciones

| Acción | Respuesta SMTP | Estado en la cola | Qué significa |
|---|---|---|---|
| `ENTREGAR` | `250 2.0.0 OK queued as <id>` | `PENDIENTE_ENTREGA` | Se entregará cuando exista F6 |
| `ADVERTIR` | `250 … queued as <id>` | `PENDIENTE_ENTREGA` (con `decision.accion=ADVERTIR`) | Se entregará con un aviso en F6; el contenido no se modifica |
| `RETENER` | `250 … queued as <id>` | `RETENIDO` | No saldrá sin una orden de liberación (F5) |
| `RECHAZAR` | `550 5.7.1 Message rejected by policy` | Ninguno: nada se guarda | Rechazo permanente |
| `DIFERIR` | `451 4.7.1 Message deferred by policy, try again later` | Ninguno | El cliente reintentará |

### 5.5 Prioridad, desempate y combinación

- El constructor privado de `Politica` ordena las reglas por prioridad ascendente y, en empate, por código (orden de `String`).
- `evaluar` calcula **todas** las reglas que coinciden, en ese orden (`coincidentes`), y aplica la **primera**. No hay suma ni combinación de acciones: gana una regla.
- Si ninguna coincide, se aplica `predeterminada` con `regla=PREDETERMINADA`.
- Las demás coincidentes quedan registradas en `decision.coincidentes` (`F4-POL-03`: `retener-ejecutables,diferir-puntuacion,advertir-html`, y se aplica RETENER).

### 5.6 Conflictos `PRIORIDAD_IGUAL`

`conflictos()` devuelve `PRIORIDAD_IGUAL <codigo> <codigo>` para cada par de reglas con la **misma prioridad** y **distinta acción**. No impide arrancar: `Principal` escribe un aviso por conflicto (`politica: PRIORIDAD_IGUAL advertir-html diferir-puntuacion (el empate se resuelve por codigo; revisar)`), porque el desempate por código es determinista, pero probablemente no es lo que quiso quien escribió la política.

### 5.7 Acción predeterminada

- Sin archivo (`--politicas` ausente), `ClasificadorPoliticas.politicaDe(null)` devuelve `Politica.PREDETERMINADA`: versión 0, sin reglas, `ENTREGAR`. El registro lo dice: `(sin archivo: predeterminada de laboratorio)`.
- Con archivo, la predeterminada **no puede** ser RECHAZAR ni DIFERIR: un error de configuración (una regla mal escrita que nunca coincide) bloquearía todo el correo.

### 5.8 Versión y huella

- `version` la escribe la persona que edita el archivo; el servidor no la incrementa.
- `huella()` es el SHA-256 de `canonica()` (§3.8), calculado una vez en el constructor.
- Se registran al arrancar y en cada decisión (`decision.politica.version` y `decision.politica.sha256`).

### 5.9 Manejo de errores

| Error | Dónde | Resultado |
|---|---|---|
| Archivo ausente, enlace simbólico, mayor de 256 KiB | `ClasificadorPoliticas.politicaDe`, `Politica.cargar` | `IOException` → `Politica invalida: …` → **salida 2** |
| `\u` mal formado en el archivo | `Properties.load` lanza `IllegalArgumentException`; `cargar` la envuelve | Ídem |
| Esquema o valores inválidos | `desde` lanza `IllegalArgumentException`; `cargar` la envuelve como `politica invalida: <motivo>` | Ídem |
| `--politicas` sin `--directorio-cola` | Constructor compacto de `Configuracion` | `Configuracion invalida: --politicas requiere --directorio-cola (sin cola no se acepta correo)` → salida 2 |
| `RuntimeException` en el análisis o la evaluación | `ClasificadorPoliticas.clasificar` | **Fallo cerrado**: `250` y `RETENIDO` con `ERROR_ANALISIS` |
| `IOException` al leer `tmp/<id>.eml` | `Files.readAllBytes` en `clasificar` | Sale de `clasificar`; `confirmar` hace `deshacer()` y relanza; `SesionSmtp.confiar` responde `451 4.3.0` |
| `Error` (por ejemplo `OutOfMemoryError`) | No se captura en `clasificar`, `confirmar` ni `confiar` (captura `Exception`) | Sale del hilo; ver H-F3-01 y H-F4-06 |

Los motivos de error no contienen datos sensibles: nunca copian el valor rechazado, solo el campo y el número de regla.

### 5.10 Trazabilidad

Atributos que `ClasificadorPoliticas.clasificar` añade al estado (`estado/<id>.properties`), con el ejemplo del escenario «adjunto ejecutable» de `escenarios_f2_f4.py`:

| Atributo | Origen | Ejemplo |
|---|---|---|
| `analisis.indicadores` | `Analisis.comoAtributos`, ordenados por nombre | `ISC_ADJUNTO,ISC_ADJUNTO_EJECUTABLE,ISC_DOBLE_EXTENSION` |
| `analisis.puntuacion` | Suma de pesos | `10` |
| `analisis.partes` | Partes recorridas | `3` |
| `analisis.urls` | Enlaces contados | `0` |
| `analisis.adjuntos` | Adjuntos guardados | `1` |
| `analisis.adjuntosSha256` | Huellas, separadas por comas | (64 hexadecimales; no se registró su valor) |
| `analisis.adjuntosNombres` | Nombres saneados | `factura.pdf.exe` |
| `decision.accion` | `Decision.comoAtributos` | `RETENER` |
| `decision.regla` | Código aplicado, `PREDETERMINADA` o `ERROR_ANALISIS` | `retener-ejecutables` |
| `decision.politica.version` | Versión | `1` |
| `decision.politica.sha256` | Huella | `76bb4fff…187c79` |
| `decision.coincidentes` | Coincidentes en orden | `retener-ejecutables,diferir-puntuacion` (la puntuación es 0 + 6 + 4 = 10 ≥ 8, así que también coincide la regla 3; se aplica la primera) |

`Metadatos` solo admite claves `(analisis|decision)\.[A-Za-z0-9.]{1,60}`, valores ASCII imprimibles de hasta 8192 caracteres y 64 atributos como mucho, y los vuelve a validar al leer. El registro de la aplicación solo escribe `politica: accion=… regla=… puntuacion=… indicadores=…`.

---

## 6. DECISIÓN D-SMTP-F4-01: evaluar al final de DATA, antes del `250`

**Contexto.** Hay dos momentos posibles para analizar y decidir.

| Criterio | A. Antes del `250` (elegida) | B. Después del `250` |
|---|---|---|
| RECHAZAR y DIFERIR | Posibles: `550` o `451` en la misma sesión | Imposibles en SMTP: habría que generar un **rebote** (NDR) al remitente, que puede ser falso (*backscatter*) |
| Responsabilidad | Si se rechaza, el mensaje sigue siendo del remitente | Tras el `250`, el servidor es responsable de él |
| Coherencia con el gateway | Igual que Postfix con el *milter* de Rspamd | Distinta |
| Tiempo de respuesta al cliente | Aumenta lo que tarde el análisis (acotado por §4.2) | No cambia |
| Fallo del análisis | Fallo cerrado: aceptar y retener | Igual, pero ya aceptado |
| Rastro de un rechazo | Ninguno (`deshacer`) | Un mensaje aceptado y luego «rechazado» |

**Decisión.** A: `ColaDurable.BorradorDurable.confirmar` llama al `Clasificador` **después** de `fs.forzar(canal)` y `canal.close()` (el contenido ya está completo y en disco en `tmp/`) y **antes** de escribir el estado y de los dos renombrados. Si la clasificación devuelve un rechazo, `deshacer()` borra `tmp/<id>.eml` y la respuesta es la del rechazo.

**Consecuencias.**
- La decisión ocurre fuera de la sección `synchronized` de la cola: no bloquea a otras sesiones.
- El análisis lee el archivo ya escrito, no el flujo de red: se analiza exactamente lo que se guardaría.
- El cliente espera un poco más tras el `.`. RFC 5321 §4.5.3.2.6 da al cliente 10 minutos para esperar la respuesta al fin de datos; con el límite de 10 MiB el análisis es mucho más corto (**no medido**: POR_VERIFICAR).
- Un `RETENER` responde `250`: para el remitente, el mensaje se aceptó.

---

## 7. Decisión frente a entrega, y estados del mensaje

- **`decision.accion=ENTREGAR` no es una entrega.** En F4 no existe ningún código que lleve un mensaje a un buzón. El estado es `PENDIENTE_ENTREGA` y cada destinatario sigue con `destinatario.N.entrega=PENDIENTE` (`F4-INT-03` lo comprueba).
- **`RETENIDO` espera una orden de F5** (liberar o descartar, desde IncideSec). En F4 no hay forma de cambiarlo: ni comando ni API.
- **`ACEPTADO`** sigue existiendo para la cola abierta sin clasificador (`ColaDurable.abrir` de 3 parámetros, usado en pruebas) y para los mensajes guardados por F2. `Principal` siempre abre la cola **con** `ClasificadorPoliticas` desde F4, así que el JAR ya no produce `ACEPTADO`.
- Un mensaje aceptado nunca se borra por cambiar de estado (comentario de `EstadoMensaje`).

---

## 8. Compatibilidad futura con IncideSec (F5)

Contraste con `../07_INTEGRACIONES/` (`ARCHIVOS/05_CORREO_INGESTA_Y_VERIFICACION.md`, `ARCHIVOS/07_POLITICAS_DE_CORREO.md`, `ARCHIVOS/11_DTO.md`, `04_HALLAZGOS.md` H-INT-18) y con `09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md`. **Hoy no hay integración:** F4 no envía nada a IncideSec.

| Contrato de IncideSec | Lo que produce F4 | Adaptación necesaria para F5 (no aplicada) |
|---|---|---|
| Identificador de cola `[0-9A-Za-z]{6,20}` (`smtp_queue_id`, CHECK de V8) | `IdCola`: `[0-9A-Z]{20}` | Ninguna: cumple |
| `EventoCorreo.puntuacionRspamd` | `analisis.puntuacion` (escala propia, 0 a 32) | Enviarla **sin** presentarla como Rspamd: la fuente debe identificarse como motor propio (E0 de `09` §3) o con el campo opcional `motorAnalisis` (E1, requiere aprobación) |
| `EventoCorreo.simbolosRspamd` (`SimboloRspamd(nombre, puntuacion)`, nombre `[A-Za-z0-9_.:-]{1,100}`) | `analisis.indicadores` (nombres `ISC_*`, que cumplen el patrón) y los pesos de `Indicador` | Traducir cada indicador a `SimboloRspamd(nombre, peso)`; documentar que **no** son símbolos de Rspamd (comentario de `Indicador`, H-INT-18) |
| `EventoCorreo.accionRspamd` (la **propuesta** del filtro) y `accionSmtp` (lo **ejecutado**) | `decision.accion` (ENTREGAR…DIFERIR) y la respuesta SMTP real | Mapear la acción a los valores que acepta `CorreoNormalizador` (**POR_VERIFICAR**: el conjunto exacto de valores de `accionRspamd` no se revisó en esta tarea) y no inferir una de la otra |
| `EventoCorreo.adjuntos` (metadatos acotados, sin contenido) | `analisis.adjuntosNombres` y `analisis.adjuntosSha256` | Construir la lista con nombre saneado, tipo, tamaño y huella; respetar los topes de `CorreoNormalizador` |
| Políticas del backend: JSON por regla con `codigo`, `prioridad`, `accion`, `version`, `condiciones` y huella SHA-256 de su configuración canónica | Un archivo `.properties` con todas las reglas, una `version` global y una huella propia | F5 debe leer las políticas del backend, comprobar **la huella del backend** sobre el texto recibido (no la de `Politica.canonica`, que es otra forma) y construir la `Politica` en memoria. Hay que decidir qué huella se confirma al backend |
| `condiciones.simbolos` | El esquema propio lo **rechaza** (`NO_EVALUABLES`) y usa `indicadores` | Aceptar `simbolos` con nombres `ISC_*` como sinónimo de `indicadores`, o añadir `indicadores` al validador del backend; cualquiera de las dos es una decisión (DP-SMTP-05) |
| `condiciones.spf`, `dkim`, `dmarc` | Rechazadas hasta F7 | En F5, una política de la fuente propia con estas claves **no** debe aceptarse en silencio: o el backend no la publica para esta fuente, o el servidor confirma un fallo (`FALLIDO`) |
| `puntuacionMinima` («sin puntuación cuenta como 0») | Siempre hay puntuación | Compatible |
| Acción predeterminada | `predeterminada` del archivo | **POR_VERIFICAR**: el backend no tiene este campo en las secciones revisadas; en el gateway la decide Rspamd |
| Órdenes de liberación (`GET …/ordenes`, `POST …/resultado`) | El estado `RETENIDO` existe; la orden no | Implementar en F5 la lectura de órdenes y el cambio de estado, sin borrar nunca el mensaje |

**Lo que no debe hacerse:** presentar `analisis.puntuacion` como una puntuación de Rspamd, rellenar `accionRspamd` con algo que no sea una propuesta, o reutilizar las políticas de la fuente de Azure para la fuente propia.

---

## 9. Diagramas

### 9.1 Clases

```mermaid
classDiagram
  class AnalizadorMensaje {
    +MAX_CABECERAS 200
    +MAX_PARTES 100
    +MAX_PROFUNDIDAD 5
    +MAX_ADJUNTOS 50
    +analizar(byte[] mensaje, String remitenteSobre) Analisis
    ~separar(byte[], int, int, Acumulado) Seccion
    -parte(byte[], Seccion, int, Acumulado)
    -partesMultipart(byte[], int, int, String, Acumulado) List
    -hoja(byte[], Seccion, String, Map, Acumulado)
    -decodificar(byte[], int, int, String, Acumulado) byte[]
    -contarEnlaces(String, Acumulado)
  }
  class Analisis {
    +Set indicadores
    +int puntuacion
    +int partes
    +List adjuntos
    +int urls
    +adjuntosSha256() List
    +comoAtributos() Map
  }
  class Adjunto {
    +String nombre
    +String tipo
    +long octetos
    +String sha256
  }
  class Indicador {
    17 valores ISC
    +peso() int
  }
  class Politica {
    +PREDETERMINADA
    +cargar(Path) Politica
    +desde(Properties) Politica
    +evaluar(Analisis, Sobre) Decision
    +conflictos() List
    +huella() String
  }
  class Regla {
    +cumple(Analisis, Sobre) boolean
    ~canonica() String
  }
  class Decision {
    +Accion accion
    +String regla
    +comoAtributos() Map
  }
  class Accion {
    ENTREGAR
    ADVERTIR
    RETENER
    RECHAZAR
    DIFERIR
  }
  class ClasificadorPoliticas {
    +RECHAZO
    +DIFERIDO
    +clasificar(Path, Sobre) Clasificacion
    +politicaDe(Path) Politica
  }
  class Clasificador {
    interface
    +clasificar(Path, Sobre) Clasificacion
    +SIN_ANALISIS
  }
  class Clasificacion {
    +EstadoMensaje estado
    +String rechazo
    +Map atributos
  }
  class ColaDurable
  class BorradorDurable {
    +confirmar(long, String) Respuesta
  }
  Analisis *-- Adjunto
  Analisis o-- Indicador
  AnalizadorMensaje ..> Analisis : crea
  Politica *-- Regla
  Politica ..> Decision : crea
  Regla --> Accion
  Decision --> Accion
  ClasificadorPoliticas ..|> Clasificador
  ClasificadorPoliticas --> Politica
  ClasificadorPoliticas ..> AnalizadorMensaje : usa
  ClasificadorPoliticas ..> Clasificacion : crea
  ColaDurable *-- BorradorDurable
  ColaDurable --> Clasificador
  BorradorDurable ..> Clasificador : llama antes del punto de aceptacion
```

### 9.2 Secuencia de DATA con análisis y política

```mermaid
sequenceDiagram
  participant C as Cliente SMTP
  participant S as SesionSmtp.data
  participant Q as ColaDurable.abrir
  participant L as LectorDatos.leer
  participant B as BorradorDurable.confirmar
  participant K as ClasificadorPoliticas.clasificar
  participant A as AnalizadorMensaje.analizar
  participant P as Politica.evaluar
  participant F as SistemaArchivos
  C->>S: DATA
  S->>Q: abrir Sobre, sesion, ip
  Q-->>S: Borrador con tmp id.eml, cuota reservada
  S->>C: 354
  C->>L: contenido y punto final
  L->>F: escritura por streaming en tmp id.eml
  L-->>S: Mensaje con octetos y sha256
  S->>B: confirmar octetos, sha256
  B->>F: forzar y cerrar tmp id.eml
  B->>K: clasificar tmp id.eml, sobre
  K->>F: readAllBytes
  K->>A: analizar datos, remitente
  A-->>K: Analisis
  K->>P: evaluar Analisis, sobre
  P-->>K: Decision
  alt RECHAZAR o DIFERIR
    K-->>B: Clasificacion con rechazo 550 o 451
    B->>F: deshacer, borra tmp id.eml
    B-->>S: Respuesta 550 5.7.1 o 451 4.7.1
  else ENTREGAR, ADVERTIR o RETENER
    K-->>B: Clasificacion con estado y atributos
    B->>F: crear y forzar tmp id.properties
    B->>F: mover contenido a mensajes y sincronizar
    B->>F: mover estado a estado, punto de aceptacion, sincronizar
    B-->>S: 250 2.0.0 OK queued as id
  end
  S->>C: respuesta
```

### 9.3 Árbol de evaluación de reglas

```mermaid
flowchart TD
  I[Analisis y Sobre] --> O[Reglas ordenadas por prioridad y codigo]
  O --> R{Quedan reglas}
  R -->|No| F{Alguna coincidio}
  R -->|Si| C1{puntuacionMinima presente y puntuacion menor}
  C1 -->|Si| N[No coincide] --> R
  C1 -->|No| C2{indicadores presente y ninguno del analisis}
  C2 -->|Si| N
  C2 -->|No| C3{dominiosDestino presente y ningun destinatario coincide}
  C3 -->|Si| N
  C3 -->|No| C4{remitentes presente y ni la direccion ni su dominio}
  C4 -->|Si| N
  C4 -->|No| C5{adjuntosSha256 presente y ninguna huella}
  C5 -->|Si| N
  C5 -->|No| Y[Coincide, se anade a coincidentes] --> R
  F -->|No| D[Accion predeterminada, regla PREDETERMINADA]
  F -->|Si| G[Accion de la primera coincidente]
```

### 9.4 Estados del mensaje

```mermaid
stateDiagram-v2
  [*] --> EnRecepcion: 354
  EnRecepcion --> Descartado: defecto de DATA, 550 o 552
  EnRecepcion --> Clasificando: punto final valido y fsync del contenido
  Clasificando --> Descartado: RECHAZAR 550 5.7.1 o DIFERIR 451 4.7.1
  Clasificando --> PENDIENTE_ENTREGA: ENTREGAR o ADVERTIR, 250
  Clasificando --> RETENIDO: RETENER o fallo cerrado, 250
  Clasificando --> Descartado: fallo de disco, 451 4.3.0
  PENDIENTE_ENTREGA --> [*]: entrega en F6, no implementada
  RETENIDO --> [*]: orden de F5, no implementada
  note right of Descartado
    nada queda en la cola, deshacer
  end note
  [*] --> ACEPTADO: Clasificador SIN_ANALISIS
  note left of ACEPTADO
    solo cola sin clasificador o mensajes de F2
  end note
```

### 9.5 Manejo de errores

```mermaid
flowchart TD
  A[Arranque] --> B{politicas sin directorio-cola}
  B -->|Si| X2[Configuracion invalida, salida 2]
  B -->|No| C{Archivo de politica valido}
  C -->|No| X3[Politica invalida, salida 2]
  C -->|Si| D[Registro de version, huella y conflictos]
  D --> E[Cola con ClasificadorPoliticas]
  E --> M[Mensaje valido al final de DATA]
  M --> R{readAllBytes falla}
  R -->|Si| Y1[deshacer y 451 4.3.0]
  R -->|No| S{RuntimeException en analizar o evaluar}
  S -->|Si| Y2[Fallo cerrado, RETENIDO con ERROR_ANALISIS y 250]
  S -->|No| T{Accion}
  T -->|RECHAZAR| Y3[deshacer y 550 5.7.1]
  T -->|DIFERIR| Y4[deshacer y 451 4.7.1]
  T -->|ENTREGAR, ADVERTIR o RETENER| U{Metadatos valida los atributos}
  U -->|No, IllegalArgumentException| Y5[deshacer y 451 4.3.0]
  U -->|Si| V[Compromiso F2 y 250]
```

### 9.6 Flujo de datos del análisis MIME

```mermaid
flowchart LR
  F[tmp id.eml] -->|readAllBytes| B[byte array]
  B --> SR[separar raiz]
  SR --> H[Cabeceras desplegadas]
  H --> IC[Indicadores de cabecera]
  SR --> P{parte}
  P -->|multipart| PM[partesMultipart con boundary]
  PM -->|rango de cada parte| SP[separar parte]
  SP --> P
  P -->|hoja| HO[hoja]
  HO --> DC[decodificar 7bit, base64 o quoted-printable]
  DC -->|adjunto| AJ[nombre saneado, extensiones, tamano, SHA-256]
  DC -->|text| EN[contarEnlaces y anfitrion numerico]
  IC --> AN[Analisis]
  AJ --> AN
  EN --> AN
  AN -->|comoAtributos| AT[atributos analisis en el estado]
```

---

## 10. Pruebas de F4

### 10.1 `PruebasPoliticas.java`

21 pruebas con correos **sintéticos** (dominios reservados `.test` e `.invalid`). Se registran tras `PruebasAbuso.registrar()` y antes de `F3-LOG-01`.

| Prueba (nombre real) | Qué comprueba | Esperado | Real (Windows, 2026-11-25) |
|---|---|---|---|
| `F4-CAB-01 cabeceras completas sin indicadores; faltan From, Date y Message-ID; From repetido` | Cabeceras obligatorias | Sin indicadores y puntuación 0; `{ISC_SIN_FROM, ISC_SIN_DATE, ISC_SIN_MESSAGE_ID}`; `ISC_FROM_MULTIPLE` | OK |
| `F4-CAB-02 plegado, linea malformada, Reply-To y sobre de otro dominio` | Desplegado y dominios | Plegado sin indicadores; `ISC_CABECERA_MALFORMADA`; `ISC_REPLY_TO_DISTINTO`; `ISC_REMITENTE_SOBRE_DISTINTO` con puntuación 1; `MAIL FROM:<>` sin indicadores | OK |
| `F4-CAB-03 limite de cabeceras: mas de 200 marca ISC_LIMITE_ANALISIS` | `MAX_CABECERAS` | `ISC_LIMITE_ANALISIS` con 215 cabeceras | OK |
| `F4-MIM-01 adjunto base64 factura.pdf.exe: ejecutable, doble extension y SHA-256 del contenido decodificado` | Adjunto y huella | 3 indicadores; nombre `factura.pdf.exe`; huella y 7 octetos del binario; 3 partes; puntuación 10 | OK |
| `F4-MIM-02 multipart anidado con text/html y enlaces; texto plano sin adjuntos` | Anidamiento y enlaces | `ISC_HTML`, `ISC_URL`, `ISC_URL_IP`; 2 enlaces; 4 partes; 0 adjuntos | OK |
| `F4-MIM-03 MIME invalido: sin boundary, sin cierre, base64 roto y codificacion desconocida; nunca lanza` | Formatos inválidos | `ISC_MIME_MALFORMADO` en las 5 variantes (incluido *boundary* de 71) | OK |
| `F4-MIM-04 limites: profundidad MIME 6 y 120 partes marcan ISC_LIMITE_ANALISIS` | `MAX_PROFUNDIDAD`, `MAX_PARTES` | `ISC_LIMITE_ANALISIS`; `partes() == 100` | OK |
| `F4-MIM-05 macros y nombre RFC 2231 codificado; quoted-printable decodificado para la huella` | RFC 2231 y QP | `ISC_ADJUNTO_MACROS`, nombre `nota.docm`; huella de `hola=mundo sigue` | OK |
| `F4-URL-01 enlaces a IP ocultas (decimal, hexadecimal, IPv6) se marcan; un nombre no` | `ANFITRION_NUMERICO` | 4 formas marcadas; `intranet.lab.invalid` con `ISC_URL` y sin `ISC_URL_IP` | OK |
| `F4-FUZ-01 500 mensajes aleatorios de 7 bits: el analizador nunca lanza` | Robustez | Ninguna excepción | OK |
| `F4-POL-01 politica valida: orden de evaluacion, huella canonica y conflictos de prioridad` | Orden, huella, conflictos | Orden de 4 códigos; misma huella con listas reordenadas; huella distinta con otra versión; sin conflictos; `PRIORIDAD_IGUAL advertir-html diferir-puntuacion` con prioridades iguales | OK |
| `F4-POL-02 esquema cerrado: condiciones no evaluables, claves desconocidas y valores invalidos se rechazan` | Esquema cerrado | `IllegalArgumentException` en 15 variantes | OK |
| `F4-POL-03 semantica: Y entre claves, O en listas, primera por prioridad, predeterminada y remitente vacio` | Semántica | ENTREGAR/PREDETERMINADA; ADVERTIR; Y que falla por destino; RETENER con 3 coincidentes; RECHAZAR con `x@SPAM.test`; `<>` no coincide; DIFERIR con 8; huella de adjunto; `PREDETERMINADA` versión 0 | OK |
| `F4-INT-01 RETENER: 250 con id, estado RETENIDO con la decision trazable y contenido intacto` | Integración RETENER | `RETENIDO`, atributos `decision.*` y `analisis.indicadores`; contenido idéntico | OK |
| `F4-INT-02 RECHAZAR 550 5.7.1 y DIFERIR 451 4.7.1: nada se acepta ni queda a medias` | Integración rechazo | Respuestas exactas; `aceptados() == 0`; `sinRastro` | OK |
| `F4-INT-03 ENTREGAR y ADVERTIR quedan PENDIENTE_ENTREGA; la decision no se confunde con una entrega` | Decisión frente a entrega | Ambos `PENDIENTE_ENTREGA`; `destinatario.1.entrega=PENDIENTE` | OK |
| `F4-INT-04 error inesperado del analisis: fallo cerrado, se acepta RETENIDO con ERROR_ANALISIS` | Fallo cerrado | `RETENIDO`, `ERROR_ANALISIS`, `ISC_ERROR_ANALISIS` | OK |
| `F4-INT-05 reinicio: RETENIDO y PENDIENTE_ENTREGA se conservan con sus atributos; un estado F2 sigue valido` | Recuperación | `validos == 2`, `corruptos == 0`; `ACEPTADO` (F2) y `RETENIDO` con su regla | OK |
| `F4-INT-06 atributos manipulados en el estado: valor de control o demasiados se rechazan; ajenos se ignoran` | Manipulación del estado | Clave ajena ignorada; carácter de control y 70 atributos → `IOException`; `Clasificacion` inválida → `IllegalArgumentException` | OK |
| `F4-CFG-01 configuracion de politica: archivo valido, invalido impide arrancar, sin cola se rechaza` | Configuración | Ruta leída; versión 3; `politicaDe(null)` es la predeterminada; `dkim` → `IOException`; `--politicas` sin cola → `IllegalArgumentException`; nada más creado en el temporal | OK |
| `F4-REG-01 regresion: sin clasificador la cola F2 sigue aceptando con estado ACEPTADO` | Regresión F2 | `aceptados() == 1` | OK |

Cambios en pruebas existentes: `PruebasCola.ejemplo` pasa `Map.of()` como atributos (nuevo componente de `Metadatos`), y `PruebasSmtp.main` registra `PruebasPoliticas.registrar()` antes de `PruebasAbuso.registrarRevisionDelRegistro()`.

Recuento: 111 de F3 + 21 = **132 registradas**; 131 ejecutadas y correctas, 1 OMITIDA (`F2-RUT-01`).

### 10.2 Escenarios manuales con el JAR (Windows, 2026-11-25)

`python -I smtp/scripts/escenarios_f2_f4.py 2526` contra el JAR con la política de laboratorio (resultado aportado por Claude principal):

| # | Escenario | Esperado | Obtenido |
|---|---|---|---|
| 1 | F2 mensaje válido | `250 2.0.0 OK queued as …` | OK (`250 queued`) |
| 2 | F2 octeto NUL | `550 5.6.0` | OK |
| 3 | F3 NOOP dentro del tope | `250` | OK |
| 4 | F3 *relay* a dominio externo | `550` | OK |
| 5 | F3 `%-hack` | `550` | OK |
| 6 | F4 adjunto `factura.pdf.exe` | `250 … queued as` | OK; estado `RETENIDO`, regla `retener-ejecutables` |
| 7 | F4 remitente `malo@spam.test` | `550 5.7.1` | OK |
| 8 | F4 puntuación 8 | `451 4.7.1` | OK |
| 9 | F4 HTML | `250 … queued as` | OK; estado `PENDIENTE_ENTREGA`, regla `advertir-html` |

---

## 11. Hallazgos y `POR_VERIFICAR`

Hallazgos al leer el código (registrados, **sin corregir**):

| ID | Hallazgo | Evidencia | Impacto |
|---|---|---|---|
| H-F4-01 | Un nombre de archivo en RFC 2047 (`=?UTF-8?B?ZmFjdHVyYS5leGU=?=`) no se decodifica: no tiene punto visible y `revisarExtensiones` no ve el `.exe` | `nombreArchivo` y `revisarExtensiones` | Evasión del indicador de ejecutable. El adjunto sigue marcando `ISC_ADJUNTO` y su huella |
| H-F4-02 | Las continuaciones RFC 2231 (`filename*0*=…; filename*1*=…`) no se unen: `nombreArchivo` solo mira `filename*` y `filename` | `nombreArchivo` (líneas 290–300) | Evasión parecida a H-F4-01 si no hay `name` en `Content-Type` |
| H-F4-03 | `message/rfc822` se trata como hoja: un correo adjunto dentro de otro no se analiza por dentro | `parte` solo divide `multipart/*` (línea 181) | Un adjunto ejecutable dentro de un correo reenviado no se ve |
| H-F4-04 | Un punto final (`factura.exe.`) deja la última extensión vacía y no se marca `ISC_ADJUNTO_EJECUTABLE`; Windows ignora ese punto al guardar el archivo | `revisarExtensiones`: `split("\\.", -1)` y solo `strip()` de blancos | Evasión del indicador |
| H-F4-05 | El presupuesto de memoria (`PRESUPUESTO_MENSAJES`, 32 MiB) no se revisó para F4, aunque el propio código lo anunciaba; el análisis hace varias copias del mensaje (§4.3) | Comentario de `Configuracion.java:44` | Riesgo de memoria con muchas sesiones grandes a la vez: **POR_VERIFICAR** con medida |
| H-F4-06 | `ClasificadorPoliticas.clasificar` captura `RuntimeException`, no `Error`: un `OutOfMemoryError` en el análisis no aplica el fallo cerrado. `BorradorDurable.close` (por el `try (borrador)`) sí borra el temporal | `clasificar` (línea 60); `confirmar` captura `IOException \| RuntimeException` | El cliente ve un corte, sin `250`; reintenta |
| H-F4-07 | `decision.coincidentes` no tiene tope: con muchas reglas coincidentes de código largo (hasta 200 × 80 caracteres) supera los 8192 caracteres de `VALOR_ATRIBUTO`; `Metadatos` lanza `IllegalArgumentException` y el mensaje recibe `451 4.3.0` **en cada reintento** | `Decision.comoAtributos`, `Metadatos` (líneas 47 y 56) | Caso extremo de configuración; un mensaje así nunca se aceptaría |
| H-F4-08 | `Metadatos.serializar` no comprueba que el archivo quepa en `MAX_OCTETOS_ARCHIVO` (64 KiB), que sí se exige al leer. La estimación del peor caso (100 destinatarios, 50 nombres y 50 huellas, coincidentes) queda por debajo, pero **no está comprobada**: si se superara, un mensaje con `250` iría a `corruptos/` al reiniciar | `serializar` frente a `leer` (línea 94) | **POR_VERIFICAR** |
| H-F4-09 | `Politica.cargar` no detecta claves repetidas: `Properties.load` se queda con la última sin avisar | `Properties.load` del JDK | Una regla con dos `accion` aplica la última sin aviso |
| H-F4-10 | `analisis.adjuntosNombres` guarda nombres de archivo saneados en el estado: no es contenido, pero un nombre puede llevar datos personales («nomina_juan_perez.pdf») | `Analisis.comoAtributos` | El estado ya es privado (0600 en POSIX); el registro no los copia |

Hallazgos de F2 que siguen abiertos (sin cambios en F3 ni F4): `Configuracion.conCola` sigue sin llamadores (ni en `main` ni en las pruebas: `git grep conCola c7b27fc -- smtp/src` solo encuentra su declaración; F3 y F4 lo actualizaron para pasar los componentes nuevos) y `LectorDatos.sha256(byte[])` sin llamadores; una `RuntimeException` en la recuperación no da el código 3; el espacio libre se comprueba fuera del bloque sincronizado; `452`/`451` directos a DATA (interoperabilidad **POR_VERIFICAR**).

`POR_VERIFICAR`:
- tiempo real del análisis de un mensaje de 10 MiB y memoria pico (§4.3, §6);
- el conjunto de valores que `CorreoNormalizador` acepta en `accionRspamd` y si existe una acción predeterminada en el backend (§8);
- todo F4 en Ubuntu (`16_VALIDACION_UBUNTU_F2_F4.md`).

---

## 12. Para la defensa

### 12.1 Explicación oral de un minuto

> «En F4 el servidor ya no acepta a ciegas. Cuando el cliente termina el contenido, el mensaje ya está escrito y sincronizado en un temporal; antes de responder, lo leo y lo analizo solo con el JDK: cabeceras con su plegado, estructura MIME con límites de partes, profundidad y adjuntos, base64 comprobando el alfabeto porque el decodificador de Java ignora lo que no entiende, quoted-printable y nombres RFC 2231. El resultado son indicadores con nombre y peso, como "adjunto ejecutable" o "enlace a una IP", nunca el texto del correo. Después evalúo una política de laboratorio con esquema cerrado: todas las condiciones deben cumplirse, dentro de una lista basta un valor, y gana la primera regla por prioridad. Si la acción es rechazar o diferir, respondo 550 o 451 y borro el temporal; si es entregar, advertir o retener, guardo el mensaje con su estado y con la versión y la huella de la política que decidió. Si el análisis falla, retengo. Importante: entregar todavía no entrega nada; eso es F6. Está probado en Windows con 21 pruebas y 9 escenarios; en Ubuntu, pendiente.»

### 12.2 Preguntas difíciles

1. **¿Por qué decides antes del `250` si eso hace esperar al cliente?** Porque solo antes del `250` puedo rechazar sin generar un rebote. Después, el mensaje ya es mi responsabilidad y la única forma de «rechazarlo» sería enviar un aviso al remitente, que puede ser falso. El análisis está acotado por los límites de partes, profundidad y tamaño.
2. **Si el análisis falla, ¿por qué aceptas en vez de responder 451?** Porque un mensaje que rompe el analizador lo rompería en cada reintento: el cliente reintentaría durante días y el correo nunca llegaría a nadie. Aceptarlo y retenerlo no entrega nada sin revisar y no lo pierde.
3. **¿Tus indicadores son lo mismo que los símbolos de Rspamd?** No. Son reglas propias, sencillas y explicables, con prefijo `ISC_`, y su puntuación es una escala propia. Si en F5 viajan en los campos `simbolosRspamd` o `puntuacionRspamd` del backend, habrá que identificar la fuente como motor propio, para que nadie los lea con la escala de Rspamd (H-INT-18).
4. **¿Cómo sabes qué política decidió sobre un mensaje?** Cada estado guarda `decision.politica.version` y `decision.politica.sha256`. La huella es de la forma canónica, así que dos archivos con las mismas reglas en otro orden tienen la misma, y cualquier cambio de regla o de versión la cambia.
5. **¿Puede un atacante esconder un `.exe`?** Sí, de varias formas que he documentado: un nombre en RFC 2047, continuaciones RFC 2231, un punto final o un correo adjunto dentro de otro. El análisis no es un antivirus; es una primera capa explicable, y las evasiones conocidas están registradas como hallazgos H-F4-01 a 04.

### 12.3 Errores conceptuales que evitar

- Decir que `ENTREGAR` entrega el mensaje. Solo lo deja `PENDIENTE_ENTREGA`; la entrega es F6.
- Decir que F4 detecta virus o *phishing*. Produce indicadores explicables; no es un antivirus.
- Presentar la puntuación propia como una puntuación de Rspamd.
- Decir que SPF, DKIM o DMARC se evalúan. No existen hasta F7, y la política los rechaza al cargar.
- Decir que un `RETENIDO` se puede liberar. La orden es F5.
- Decir que un `RECHAZAR` deja una copia en la cola. No queda nada: `deshacer` borra el temporal.
- Decir que F4 está validado en Ubuntu. Solo está probado en Windows.
