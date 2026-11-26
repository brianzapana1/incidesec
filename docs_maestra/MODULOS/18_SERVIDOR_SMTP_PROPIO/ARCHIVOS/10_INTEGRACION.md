# F5 — `integracion/` y `analisis/ExtractorContenido`: conexión autenticada con IncideSec

> **Historial (2026-11-25):** A–J escrito sobre `a3fcdb7`; actualizado al código de `8f3c21a`. `08c129c` cambió `Json.cadena` (`\u` estricto, §1.6), `ClienteIncideSec.AGENTE` y `ClienteIncideSec.enviar` (tiempo total, §2.0 y §2.9) y cerró H-DOC-F5F7-03, -04 y -12 (§8). **F8** (`767a315`) añadió en `Integracion` los canales `VEREDICTOS` y `EVALUACION`, un segundo constructor y los métodos `veredictos()` y `evaluacion()` (§6.2, §6.5, §6.7, §6.16 y §6.17), y en `Ordenes` los códigos `NO_LIBERABLE` y `NO_APLICABLE` (§5.4). La clase nueva `Evaluaciones` se documenta en `16_EVALUACION_F8_Y_PERFIL_F9.md`. Las líneas citadas son las actuales salvo que se diga lo contrario; las de `Outbox`, `PoliticasRemotas` y `ExtractorContenido` siguen siendo las de `a3fcdb7` (no cambiaron).
>
> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS con un backend SIMULADO (2026-11-25, commit `fc258fb`; revisión estable leída: `a3fcdb7`).** Sin prueba extremo a extremo contra el backend Spring Boot real (condición de F8, `../18_IMPLEMENTACION_F5_INTEGRACION.md` §9). **PENDIENTE DE VALIDACIÓN UBUNTU.** Código leído con `git show a3fcdb7:smtp/src/main/java/com/incidesec/smtp/<ruta>`; las líneas citadas son las de `a3fcdb7`. Inventario contrastado con `javap -p` sobre `smtp/target/classes` (compilado a las 16:58 del 2026-11-25, después de la última edición de las fuentes de `main`; el árbol de `smtp/` coincide con `a3fcdb7`).
>
> Contexto y decisiones (no se repiten aquí): `../18_IMPLEMENTACION_F5_INTEGRACION.md` (matriz de contrato §2, decisiones D-SMTP-F5-01 a 05 §4, flujos §5, pruebas §7). Este documento explica **cada clase y cada método** con la plantilla A–J (A firma y modificadores, B propósito, C parámetros, D ejecución paso a paso, E quién lo llama y a quién llama, F errores y salidas, G ejemplo, H decisiones y motivos, I pruebas que lo recorren, J pregunta de defensa).

| Archivo | Líneas | Contenido explícito |
|---|---:|---|
| `integracion/Json.java` | 282 | 1 clase, 17 métodos (constructor incluido) |
| `integracion/ClienteIncideSec.java` | 217 | clase, enum `Ambito`, record `Respuesta` (+`exito`), 10 métodos |
| `integracion/Outbox.java` | 345 | clase, record `Pendiente`, 18 métodos |
| `integracion/PoliticasRemotas.java` | 332 | clase, `Invalido` (constructor), record `Resultado` (+`comoJson`), 14 métodos |
| `integracion/Ordenes.java` | 153 | clase, record `Resultado` (+`comoJson`), 5 métodos |
| `integracion/Integracion.java` | 414 | clase, interfaces `Paso` y `Tarea`, enum `Canal` (7 valores desde F8), clase `Fallo` (constructor), 16 métodos (13 + segundo constructor, `veredictos` y `evaluacion`) |
| `integracion/Evaluaciones.java` | 309 | **nuevo en F8**; ver `16_EVALUACION_F8_Y_PERFIL_F9.md` |
| `analisis/ExtractorContenido.java` | 143 | clase, records `Adjunto` y `Contenido`, clase `Estado`, 6 métodos |

**Miembros implícitos o sintéticos (fuera del recuento A–J, pero existen):** accesores, `equals`, `hashCode` y `toString` de los records `Respuesta`, `Pendiente`, `Resultado` (dos), `Adjunto` y `Contenido` y su constructor canónico; `values`/`valueOf` de `Ambito` y `Canal`; el constructor por defecto de `ExtractorContenido.Estado`; la clase sintética `Outbox$1` (tabla de ordinales del `switch` sobre `EstadoMensaje` en `filtrado`); y las lambdas `lambda$…` que `javap` muestra en `ClienteIncideSec` (1), `PoliticasRemotas` (2), `Ordenes` (5) e `Integracion` (3).

Dependencias del paquete: `integracion` importa `cola` (`ColaDurable`, `EstadoMensaje`, `IdCola`, `Metadatos`, `SistemaArchivos`), `politicas.Politica`, `recepcion.Sobre` y `analisis.ExtractorContenido`. Solo JDK 21 (`java.net.http`, `java.nio`, `java.security`). **Ninguna dependencia nueva.** Quien crea los objetos es `arranque/Principal.main` (ver `01_ARRANQUE.md` §4).

---

# 0. Conceptos nuevos de F5

Cada concepto con: (1) definición sencilla, (2) técnica, (3) analogía, (4) problema que resuelve, (5) dónde se aplica aquí, (6) por qué así, (7) funcionamiento interno, (8) alternativas, (9) qué pasaría si faltara, (10) cómo defenderlo.

**Outbox (bandeja de salida durable)**
1. Una lista de «cosas por avisar» que sobrevive a un apagón.
2. Patrón *transactional outbox*: el hecho de negocio y el mensaje que lo anuncia se registran juntos de forma atómica; un proceso aparte entrega el mensaje y marca lo entregado.
3. Un buzón de cartas por enviar junto a la puerta: si te vas sin enviarlas, siguen ahí al volver.
4. Evita aceptar un correo (250) y perder el aviso a IncideSec si el proceso cae justo después.
5. `Outbox`: el pendiente es el propio `estado/<id>.properties`; solo se guarda el marcador `outbox/enviados/<id>.F` o `.E`.
6. D-SMTP-F5-01: aceptar y «tener pendiente el evento» son el mismo `fsync`; no hay segundo archivo que pueda faltar.
7. `pendientes` compara `estado/` con `outbox/enviados/`; lo no marcado se envía; `confirmar` escribe el marcador.
8. Escribir `outbox/<id>.evt` aparte en `confirmar()` (un `fsync` más y un caso de caída entre dos archivos); enviar el evento dentro de DATA (acopla la recepción a IncideSec).
9. Un corte entre el 250 y el envío perdería la señal: IncideSec no sabría de un correo aceptado.
10. «El estado aceptado ES el outbox; por eso no hay ventana de pérdida.»

**Idempotencia**
1. Repetir una operación no cambia el resultado.
2. Propiedad de una operación f tal que aplicarla n ≥ 1 veces equivale a aplicarla una vez; se obtiene con una identidad estable por operación.
3. Pulsar dos veces el botón del ascensor no lo llama dos veces.
4. Con reintentos (red caída, respuesta perdida) se reenvía lo mismo; sin idempotencia habría duplicados o reejecuciones.
5. `idempotenciaClave` del lote (`Integracion.enviarLote`), identidad de evento (cola, destinatario, fase, segundo), `ordenes/<id>` y `politicas-incidesec/resultados/<id>` guardados antes de confirmar.
6. Es la única forma honesta de «al menos una vez» sin duplicar efectos.
7. Antes de ejecutar se busca el resultado guardado con el mismo id; si existe, se devuelve sin reejecutar.
8. Transacciones distribuidas (2PC): no existen entre un archivo local y PostgreSQL remoto.
9. Una orden LIBERAR repetida liberaría de nuevo o fallaría con un código engañoso.
10. «No prometemos exactamente una vez; prometemos al menos una vez con efectos idempotentes.»

**Reconciliación**
1. Comparar dos registros y arreglar las diferencias.
2. Procedimiento que deriva el trabajo pendiente comparando el estado real (disco) con lo confirmado, sin depender de memoria.
3. Cuadrar la caja al final del día con los recibos.
4. Tras `kill -9` no queda memoria de qué se envió.
5. `Outbox.pendientes`, `Ordenes.resolver` (reconoce `orden.liberar.id`), `EntregaMaildir.yaEntregado`, la caché de `PoliticasRemotas`.
6. Todo es durable antes de confirmarse; la memoria se puede perder sin perder garantías.
7. Cada vuelta recalcula «estado − marcadores».
8. Un registro en memoria con volcado periódico (se pierde lo último).
9. Habría reenvíos ciegos o huecos tras reiniciar.
10. «Al reiniciar no hay nada que recuperar a mano: la vuelta siguiente reconcilia.»

**Backoff exponencial con dispersión (*jitter*)**
1. Esperar cada vez más entre reintentos.
2. Espera `min(máx, base·2ⁿ)` tras n fallos, con un componente aleatorio para no sincronizar clientes.
3. Si nadie contesta al teléfono, no llamas cada segundo.
4. Evita saturar un backend caído y llenar el registro.
5. `Integracion.canal`: base `intervaloMs`, tope `ESPERA_MAXIMA_MS` = 300 000 ms, dispersión en [espera/2, espera]; respeta `Retry-After`. `EntregaMaildir.entregar`: 30 s × 2ⁿ (n ≤ 10), 8 intentos.
6. Estándar para dependencias remotas; `Retry-After` lo pide RFC 9110 §10.2.3 a quien recibe 429/503.
7. Un mapa `fallos` y `proximo` por canal; un canal en espera no bloquea a los demás.
8. Reintento fijo (martilla) o sin reintento (pierde).
9. Un backend caído recibiría una petición cada vuelta y el registro crecería sin control.
10. «Cada canal tiene su propio reintento: un fallo de políticas no frena la ingesta.»

**Tiempo de espera (*timeout*)**
1. Un límite para no esperar para siempre.
2. Duración máxima de una operación de E/S tras la cual se aborta con excepción.
3. Colgar si en un minuto nadie responde.
4. Un backend lento no puede bloquear el hilo de integración.
5. `ClienteIncideSec`: `connectTimeout` y `HttpRequest.timeout` = `--integracion-timeout-ms` (500–120 000, por defecto 15 000).
6. Sin timeouts, un fallo de red deja el hilo parado sin error.
7. JDK lanza `HttpConnectTimeoutException` / `HttpTimeoutException`.
8. Hilos múltiples por petición (más complejidad).
9. El hilo único quedaría bloqueado y nada se reintentaría.
10. «Límite configurable y acotado.» El timeout de `HttpRequest` solo cubre hasta recibir las cabeceras; desde `08c129c` `enviar` acota además el TOTAL (cabeceras + cuerpo) a `2 × timeout` con `sendAsync` y `Future.get` (**H-DOC-F5F7-03 corregido**, §2.9).

**`HttpClient` (cliente HTTP del JDK)**
1. La pieza de Java que hace peticiones web.
2. `java.net.http.HttpClient` (JDK 11+): HTTP/1.1 y HTTP/2, TLS con JSSE, síncrono o asíncrono.
3. Un mensajero que lleva y trae sobres.
4. Hablar con la API REST de IncideSec sin librerías externas.
5. `ClienteIncideSec`: `followRedirects(NEVER)`, `HTTP_1_1`, `connectTimeout`.
6. Sin dependencias nuevas (regla del proyecto).
7. `send(req, BodyHandlers.ofInputStream())` devuelve estado, cabeceras y un flujo de cuerpo.
8. Apache HttpClient, OkHttp (dependencias).
9. Habría que escribir HTTP a mano sobre sockets.
10. «Es la API estándar del JDK y valida certificados y nombres por defecto.»

**HTTPS**
1. HTTP cifrado y con identidad comprobada del servidor.
2. HTTP sobre TLS: confidencialidad, integridad y autenticación del servidor por certificado X.509 y nombre (RFC 9110, RFC 8446).
3. Un sobre lacrado entregado solo a quien muestra su carné.
4. La clave `X-Incidesec-Api-Key` no puede viajar en claro por una red.
5. `ClienteIncideSec.validarBase`: HTTPS siempre; HTTP solo a loopback literal (D-SMTP-F5-05).
6. Loopback no sale del equipo; cualquier otra red exige cifrado.
7. JSSE valida la cadena con el *TrustStore* por defecto y el nombre del anfitrión.
8. Confiar en todo (inseguro), HTTP siempre (expone la clave).
9. La clave técnica de la fuente se filtraría.
10. «`localhost` no vale porque depende del resolutor; solo `127.0.0.1` o `[::1]` literales.»

---

# 1. `Json.java`

**Dónde vive:** `smtp/src/main/java/com/incidesec/smtp/integracion/Json.java`. **Por qué existe:** hablar JSON con la API de IncideSec sin dependencias, tratando la respuesta del servidor como frontera de confianza (RFC 8259 estricto). **Quién lo llama:** `ClienteIncideSec.post` (`escribir`), `ClienteIncideSec.enviar` (`leer`), `Integracion.ordenes/contenido/politicas/enviarLote` (`objeto`, `lista`), `PoliticasRemotas.leerConfig` y `traducir` (`leer`, `objeto`, `lista`, `texto`). **A quién llama:** solo JDK (`BigDecimal`, colecciones). **Datos:** texto JSON de entrada; mapas, listas, `String`, `BigDecimal`, `Boolean`, `null`. **Controles:** profundidad ≤ 32, claves repetidas = error, texto sobrante = error, control < 0x20 sin escapar = error, números con la gramática de RFC 8259 §6 y ≤ 64 caracteres.

## 1.0 La clase `public final class Json` (líneas 15–282)
- **A.** Clase final; campos `MAX_PROFUNDIDAD = 32` (paquete), `texto` (final) y `pos` (cursor).
- **B.** Analizador descendente recursivo de un valor JSON y escritor con escapes.
- **C.** No aplica.
- **D.** Lectura: una instancia por texto con cursor `pos`; escritura: métodos estáticos.
- **E.** Ver arriba.
- **F.** Siempre `IllegalArgumentException` con un motivo genérico, sin eco del texto.
- **G.** `Json.leer("{\"a\":[1]}")` → `{a=[1]}`.
- **H.** Estricto a propósito: un JSON ambiguo (claves repetidas) puede interpretarse distinto por cada lector.
- **I.** `F5-JSON-01`.
- **J.** «¿Por qué no Jackson?» Sería una dependencia nueva; el contrato es pequeño y conocido.

## 1.1 `private Json(String texto)` (líneas 23–25)
A: constructor privado. B: fija el texto. C: `texto`. D: asigna. E: solo `leer`. F: no lanza. G: interno. H: impide instancias externas con cursor compartido. I: indirecta. J: «¿Es seguro entre hilos?» Cada `leer` crea su instancia.

## 1.2 `public static Object leer(String texto)` (líneas 28–37)
- **A.** Público estático; lanza `IllegalArgumentException`.
- **B.** Leer exactamente un valor JSON.
- **C.** `texto` completo.
- **D.** 1) instancia; 2) `blancos()`; 3) `valor(0)`; 4) `blancos()`; 5) si `pos != length` → «texto sobrante».
- **E.** Llamado por `ClienteIncideSec.enviar` (respuesta), `PoliticasRemotas.leerConfig` (config) y las pruebas.
- **F.** Sobrante, incompleto o inválido → `IllegalArgumentException`.
- **G.** `"{} x"` → error (`F5-JSON-01`).
- **H.** Rechazar texto sobrante evita aceptar `{"ok":1}{"ok":0}`.
- **I.** `F5-JSON-01`, `F5-POL-03`.
- **J.** «¿Una cadena vacía?» Error «JSON incompleto».

## 1.3 `private Object valor(int profundidad)` (líneas 39–56)
- **A.** Privado de instancia.
- **B.** Despachar según el primer carácter.
- **C.** `profundidad` actual.
- **D.** Si `> 32` → error; si fin → error; `switch`: `{`→`objeto`, `[`→`lista`, `"`→`cadena`, `t/f/n`→`literal`, otro→`numero`.
- **E.** De `leer`, `objeto`, `lista`.
- **F.** «JSON demasiado anidado», «JSON incompleto».
- **G.** 40 corchetes anidados → error (`F5-JSON-01`).
- **H.** El tope evita desbordar la pila con entradas hostiles.
- **I.** `F5-JSON-01`. J: «¿Por qué 32?» Las respuestas usan 3–4 niveles; 32 da margen sin riesgo de pila.

## 1.4 `private Map<String, Object> objeto(int profundidad)` (líneas 58–83)
- **A.** Privado. **B.** Leer `{…}` en un `LinkedHashMap` (conserva el orden). **C.** profundidad.
- **D.** Salta `{`; vacío → `{}`; bucle: exige `"`, lee clave, `:`, `valor(p+1)`, si la clave existe → «clave repetida»; repite mientras haya `,`; exige `}`.
- **E.** De `valor`. **F.** «se esperaba una clave», «clave repetida», «se esperaba '}'».
- **G.** `{"a":1,"a":2}` → error. **H.** Claves repetidas = ambigüedad (RFC 8259 §4 solo dice SHOULD ser únicas). **I.** `F5-JSON-01`. **J.** «¿Por qué el orden?» Para escribir y depurar de forma estable; la semántica no depende de él.

## 1.5 `private List<Object> lista(int profundidad)` (líneas 85–99)
A: privado. B: leer `[…]`. C: profundidad. D: salta `[`; vacío; bucle de `valor(p+1)` separados por `,`; exige `]`. E: `valor`. F: «se esperaba ']'». G: `[1,2.5]`. H: igual que objeto. I: `F5-JSON-01`. J: «¿`[1,]`?» Error: tras la coma se exige un valor.

## 1.6 `private String cadena()` (líneas 101–144)
- **A.** Privado. **B.** Leer una cadena con escapes. **C.** Ninguno (cursor en la comilla).
- **D.** Salta `"`; por carácter: `"` termina; `< 0x20` → error; normal → añade; `\` → `" \ /` literales, `b f n r t`, `uXXXX`: exige que haya 4 caracteres y que casen con `[0-9A-Fa-f]{4}` (**desde `08c129c`**, antes solo `Integer.parseInt(…,16)`) y añade `(char)` del valor; otro → «escape desconocido».
- **E.** `valor`, `objeto` (claves). **F.** «cadena sin cerrar», «caracter de control sin escapar», «escape \\u incompleto/invalido», «escape desconocido».
- **G.** `"x\né"` → `x⏎é`. **H.** Los controles crudos se rechazan porque RFC 8259 §7 obliga a escaparlos.
- **I.** `F5-JSON-01` (`"\q"`, control 0x01) y `REV2-05` (`\u+041`).
- **J.** «¿Es 100 % estricto?» Casi. Desde `08c129c` `\u+041` y `\u-001` se rechazan (la expresión `[0-9A-Fa-f]{4}` va antes de `parseInt`, que aceptaba signo; prueba `REV2-05`: «escape \\u incompleto»). Se siguen admitiendo sustitutos (*surrogates*) sueltos, porque cada `\uXXXX` se convierte a un `char` sin emparejar (**H-DOC-F5F7-04 corregido en lo del signo; lo de los sustitutos sigue registrado**).

## 1.7 `private Object literal(String palabra, Object valor)` (líneas 146–152)
A: privado. B: leer `true`, `false`, `null`. C: palabra esperada y valor. D: `startsWith(palabra, pos)` o error; avanza. E: `valor`. F: «literal invalido». G: `tru` → error. H: comparación exacta y sensible a mayúsculas. I: `F5-JSON-01`. J: «¿`True`?» Cae en `numero` y falla.

## 1.8 `private BigDecimal numero()` (líneas 154–165)
- **A.** Privado. **B.** Leer un número sin pérdida. **C.** Ninguno.
- **D.** Avanza sobre `+-0123456789.eE`; si > 64 caracteres o no casa con `-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?` → error; `new BigDecimal`.
- **E.** `valor`. **F.** «numero invalido». **G.** `01`, `+1` → error; `-3e2` → `-3E+2`, que `escribir` emite como `-300`.
- **H.** `BigDecimal` evita el redondeo de `double` (los ids y prioridades llegan como números). **I.** `F5-JSON-01`. **J.** «¿Y `1e999999999`?» La gramática lo admite y `BigDecimal` lo representa con escala; no se usa en cálculos.

## 1.9 Auxiliares del cursor: `blancos()` (167–171), `consumir(char)` (173–179), `esperar(char)` (181–185) — A–J común
A: privados. B: saltar `espacio, \t, \r, \n`; consumir un carácter si coincide; exigirlo. C: el carácter. D: comparación directa con `pos`. E: todos los lectores. F: `esperar` lanza «se esperaba 'c'». G: `esperar(':')`. H: solo los cuatro blancos de RFC 8259. I: `F5-JSON-01`. J: «¿Un tabulador vertical?» No es blanco JSON: error.

## 1.10 `public static String escribir(Object v)` (líneas 190–194) y `private static void escribir(Object v, StringBuilder s)` (196–233)
- **A.** Público estático (fachada) y privado recursivo.
- **B.** Serializar mapas, listas, cadenas, `Boolean`, `Integer`, `Long`, `BigDecimal` y `null`.
- **C.** El valor (y el acumulador).
- **D.** `null`→`null`; `String`→`cadena`; `Boolean/Integer/Long`→`toString`; `BigDecimal`→`toPlainString`; `Map`→`{…}` **omitiendo las entradas con valor `null`**; `List`→`[…]`; otro tipo → error.
- **E.** `ClienteIncideSec.post`, las pruebas y `PruebasF5.Simulado`.
- **F.** «tipo no serializable: <clase>». **G.** `Map.of("k","\"\\\u0007")` → `{"k":"\"\\\u0007"}`.
- **H.** Omitir `null` en mapas permite construir respuestas con `Resultado.comoJson()` sin campos vacíos (`error: null` no viaja). **I.** `F5-JSON-01`. **J.** «¿Por qué `toPlainString`?» Evita `1E+3`, que algunos lectores tratan distinto.

## 1.11 `private static void cadena(String t, StringBuilder s)` (líneas 235–255)
A: privado. B: escapar una cadena. C: texto y acumulador. D: `"`→`\"`, `\`→`\\`, `\n \r \t` cortos; `< 0x20`, U+2028 y U+2029 → `\uXXXX`; resto literal. E: `escribir`. F: no lanza. G: control 0x07 → `\u0007`. H: U+2028/2029 se escapan porque rompen JavaScript incrustado. I: `F5-JSON-01`. J: «¿Y los no ASCII?» Van tal cual en UTF-8 (`post` codifica en UTF-8).

## 1.12 Lectura tipada: `objeto(Object, String)` (261–266), `lista(Object, String)` (269–274), `texto(Object, String)` (276–281) — A–J común
A: estáticos de paquete; los dos primeros con `@SuppressWarnings("unchecked")`. B: convertir un `Object` leído al tipo esperado o fallar con contexto. C: valor y nombre del campo (`que`). D: `instanceof` y conversión. E: `Integracion.*`, `PoliticasRemotas.leerConfig/traducir`. F: «<que>: se esperaba un objeto/lista/texto». G: `Json.objeto(null,"ordenes")` → error (respuesta 200 sin JSON). H: centraliza la validación de forma. I: `F5-POL-02` (`CONFIG_INVALIDA`), `F5-ORD-02`. J: «¿Qué pasa si el backend manda un número donde se espera texto?» Error de forma; el canal entra en espera o el despliegue es `CONFIG_INVALIDA`.

---

# 2. `ClienteIncideSec.java`

**Dónde vive:** `integracion/ClienteIncideSec.java`. **Por qué:** un único punto que sabe hablar con `…/api/ingesta/correo` con la credencial correcta y los controles de transporte. **Quién lo llama:** `Principal.main` (construcción, `clavesDelEntorno`, `accesoDelEntorno`), `Integracion.ciclo` (`tiene`), `Integracion.ordenes/contenido/politicas/enviarLote` (`get`, `post`). **A quién llama:** `java.net.http.HttpClient`, `Json`. **Datos:** URL base, claves por ámbito, cabeceras de Cloudflare Access opcionales. **Controles:** HTTPS o loopback literal, sin usuario/consulta/fragmento, sin redirecciones, clave validada por forma y nunca en mensajes de error, ruta con patrón `(/[A-Za-z0-9-]+)*`, respuesta ≤ 1 MiB, `Retry-After` solo numérico de 1–6 dígitos.

## 2.0 La clase `public final class ClienteIncideSec` (líneas 31–217)
- **A.** Final; constantes `MAX_RESPUESTA = 1 048 576`, `CLAVE` = `isc_[A-Za-z0-9]{16,32}\.[A-Za-z0-9_-]{43}`, `VALOR_CABECERA` = `[\x21-\x7E]{1,200}`, `AGENTE = "IncideSec-SMTP"` (línea 49; **`08c129c`** quitó el sufijo `/0.5`); campos `base`, `claves`, `acceso`, `http`, `timeout` (finales).
- **B.** Cliente HTTP del colector. **C.** No aplica. **D.** Ver métodos. **E.** Ver arriba. **F.** Ver métodos.
- **G.** `new ClienteIncideSec(URI.create("http://127.0.0.1:8080/api/ingesta/correo"), claves, Map.of(), Duration.ofSeconds(15))`.
- **H.** Una clave por ámbito (INGESTA, POLITICAS, ORDENES) porque el backend (`ColectorSecurityConfig`) separa permisos por credencial (H-14 del backend).
- **I.** `F5-CLI-01`, `F5-CLI-02`, y todas las pruebas con `Simulado`.
- **J.** «¿Por qué el `User-Agent` no lleva versión?» Antes decía `IncideSec-SMTP/0.5` frente a una versión real distinta (`0.7.0-F7`, luego `0.8.0-F8`); `08c129c` lo dejó sin versión y la procedencia real viaja en `motivoTecnico` con `Principal.VERSION` (**H-DOC-F5F7-12 corregido**).

## 2.1 `public enum Ambito { INGESTA, POLITICAS, ORDENES }` (líneas 34–36)
A: enum público anidado. B: ámbitos de la credencial técnica. C: no aplica. D: 3 valores; `values`/`valueOf` implícitos. E: `clavesDelEntorno` (nombre de variable `INCIDESEC_SMTP_CLAVE_<AMBITO>`), `peticion`, `Integracion`. F: no lanza. G: `Ambito.ORDENES` también cubre el contenido bajo demanda. H: mismos nombres que el backend. I: `F5-CLI-01`. J: «¿Por qué contenido usa ORDENES?» Así lo define el backend (`ContenidoCorreoController` bajo `/ordenes/contenido`).

## 2.2 `public record Respuesta(int estado, Object cuerpo, Optional<Long> reintentarTrasSegundos)` (39–43) y `public boolean exito()` (40–42)
A: record público con un método explícito. B: respuesta ya leída; `cuerpo` es `null` si estaba vacía o no era JSON. C: estado HTTP, cuerpo, `Retry-After`. D: `exito()` = `200 ≤ estado < 300`. E: la crea `enviar`; la usan `Integracion.*` y `Integracion.fallo`. F: no lanza. G: `Respuesta(503, {...}, Optional.of(30))`. H: separar transporte (excepción) de respuesta HTTP (valor). I: `F5-OUT-02`, `F5-CLI-02` (302 se devuelve como respuesta). J: «¿Un 302 es éxito?» No; se devuelve tal cual y el canal lo trata como fallo.

## 2.3 `public ClienteIncideSec(URI base, Map<Ambito,String> claves, Map<String,String> acceso, Duration timeout)` (62–79)
- **A.** Constructor público.
- **B.** Validar todo antes de crear el cliente.
- **C.** `base` (URL de `/api/ingesta/correo`), `claves` (ámbito→clave; un ámbito ausente no se usa), `acceso` (cabeceras CF, ambas o ninguna), `timeout`.
- **D.** 1) `validarBase`; 2) cada clave casa con `CLAVE` o → «clave de <ámbito> con forma invalida» **sin el valor**; 3) cada valor de `acceso` casa con `VALOR_CABECERA`; 4) copias inmutables; 5) `HttpClient` con `Redirect.NEVER`, `connectTimeout(timeout)` y `HTTP_1_1`.
- **E.** `Principal.main` (líneas 66–67) y `PruebasF5.Simulado.cliente`.
- **F.** `IllegalArgumentException` (`Principal` sale con 2).
- **G.** Clave `"secreto-no-valido"` → error cuyo mensaje no contiene el secreto (`F5-CLI-01`).
- **H.** `HTTP_1_1` fijo: el backend exige `Content-Length` y no se negocia HTTP/2 en claro; sin redirecciones porque llevarían la clave a otro destino.
- **I.** `F5-CLI-01`. **J.** «¿Dónde se guarda la clave?» Solo en memoria (mapa inmutable); viene del entorno.

## 2.4 `public static URI validarBase(URI u)` (82–101)
- **A.** Público estático. **B.** Aceptar solo destinos seguros. **C.** La URI del operador.
- **D.** Esquema en minúsculas; con usuario, consulta, fragmento o sin anfitrión → error; `http` solo si `loopbackLiteral(host)`; otro esquema que no sea `https` → error; quita una barra final; reconstruye la URI sin partes extra.
- **E.** Constructor y pruebas. **F.** `IllegalArgumentException` con el motivo.
- **G.** `https://incidesec.example/api/ingesta/correo/` → sin barra; `http://localhost:8080/x` → error; `http://10.0.0.1/x` → error.
- **H.** D-SMTP-F5-05. **I.** `F5-CLI-01`. **J.** «¿Por qué no `localhost`?» Depende de `/etc/hosts` y del resolutor; un literal no.

## 2.5 `private static boolean loopbackLiteral(String host)` (103–113)
A: privado estático. B: decidir si el anfitrión es una IP de loopback escrita literalmente. C: anfitrión (con o sin corchetes). D: quita `[ ]`; si no es `[0-9.]+` ni `[0-9A-Fa-f:]+` → `false`; `InetAddress.getByName` (con literal no consulta DNS) e `isLoopbackAddress`. E: `validarBase`. F: `UnknownHostException` → `false`. G: `127.0.0.1` → `true`; `[::1]` → `true`; `10.0.0.1` → `false`. H: la expresión impide que un nombre provoque una consulta DNS. I: `F5-CLI-01`. J: «¿`127.0.0.2`?» También es loopback (127/8) y se acepta.

## 2.6 `public boolean tiene(Ambito ambito)` (115–117)
A: público. B: saber si hay clave para un ámbito. C: ámbito. D: `containsKey`. E: `Integracion.ciclo`. F: no lanza. G: sin `INCIDESEC_SMTP_CLAVE_POLITICAS` el canal POLITICAS no se ejecuta. H: un ámbito sin clave queda desactivado, no es un error. I: `F5-OUT-*` (solo INGESTA). J: «¿Arranca sin ninguna clave?» Sí; el hilo no llama a nada (posible configuración olvidada).

## 2.7 `public Respuesta get(String ruta, Ambito ambito)` (119–121) y `public Respuesta post(String ruta, Object cuerpo, Ambito ambito)` (123–128)
A: públicos; `IOException`, `InterruptedException`. B: GET o POST JSON. C: ruta relativa, cuerpo (para POST), ámbito. D: GET: `enviar(peticion(...).GET())`. POST: `Json.escribir` → UTF-8 → `Content-Type: application/json` y `BodyPublishers.ofByteArray` (fija `Content-Length`). E: `Integracion.*`. F: errores de transporte como excepción; HTTP como `Respuesta`. G: `post("", lote, INGESTA)` = `POST /api/ingesta/correo`. H: el backend responde 411 sin `Content-Length`. I: `F5-CLI-02`, `F5-OUT-*`, `F5-POL-04`, `F5-ORD-02`. J: «¿Por qué `ofByteArray`?» Conoce el tamaño y lo envía en `Content-Length`.

## 2.8 `private HttpRequest.Builder peticion(String ruta, Ambito ambito)` (130–142)
- **A.** Privado. **B.** Componer la petición común.
- **C.** Ruta y ámbito.
- **D.** Sin clave → `IllegalStateException`; ruta que no casa con `(/[A-Za-z0-9-]+)*` → `IllegalArgumentException`; URI = `base + ruta`; `timeout`; cabeceras `X-Incidesec-Api-Key`, `User-Agent`, `Accept: application/json`; añade las de Cloudflare Access.
- **E.** `get`, `post`. **F.** Las dos excepciones citadas (el canal las trata como fallo).
- **G.** `/../admin` → error (`F5-CLI-02`).
- **H.** Las rutas se componen con ids ya validados (UUID); el patrón es defensa en profundidad contra una ruta con `..`.
- **I.** `F5-CLI-02`. **J.** «¿Puede un correo influir en la URL?» No: solo ids validados y constantes.

## 2.9 `private Respuesta enviar(HttpRequest req)` (144–181)
> **Historial:** reescrito en `08c129c` (H-DOC-F5F7-03). En `a3fcdb7` hacía `http.send(req, ofInputStream())` y `readNBytes` sin tope de tiempo para el cuerpo (líneas 144–164).
- **A.** Privado; `IOException`, `InterruptedException`.
- **B.** Enviar y leer la respuesta con tope de **tamaño** (1 MiB) y de **tiempo total**.
- **C.** La petición.
- **D, bloque a bloque.**
  1. `AtomicReference<InputStream> flujo`: guarda el flujo del cuerpo en cuanto llegan las cabeceras, para poder cerrarlo desde fuera si el tiempo vence.
  2. `http.sendAsync(req, ofInputStream()).thenApply(resp -> …)`: la petición corre en el ejecutor del `HttpClient`; al llegar las cabeceras guarda `resp.body()` en `flujo`, lee `readNBytes(MAX_RESPUESTA + 1)` dentro de un *try-with-resources* y devuelve el par `{resp, octetos}`. Una `IOException` de lectura se envuelve en `UncheckedIOException` (una lambda no puede lanzar la comprobada).
  3. `f.get(timeout.toMillis() * 2, MILLISECONDS)`: el hilo de integración espera como mucho **2 × timeout** en total (el `timeout` de `HttpRequest` cubre las cabeceras; el segundo valor deja otro tanto para el cuerpo).
  4. `TimeoutException`: `f.cancel(true)`, cierra el flujo si ya existía (así `readNBytes` en el otro hilo termina con error en vez de quedar colgado) y lanza `HttpTimeoutException("respuesta incompleta en el tiempo maximo")`.
  5. `ExecutionException`: desenvuelve `UncheckedIOException` → su causa; si la causa es `IOException` la relanza; si no, `IOException(<clase>)` (o «fallo HTTP»). Así `enviar` solo lanza `IOException` (o `InterruptedException` de `get`).
  6. Casteo de `res[0]`/`res[1]` (con `@SuppressWarnings("unchecked")`); si `datos.length > MAX_RESPUESTA` → `IOException("respuesta demasiado grande")`.
  7. Texto UTF-8; si no está en blanco y `Content-Type` contiene `json` → `Json.leer` (error → `IOException("respuesta JSON invalida")`); `Retry-After` solo si casa con `[0-9]{1,6}`; `Respuesta`.
- **E.** `get`, `post`. **F.** `HttpTimeoutException` (subclase de `IOException`) si cabeceras o cuerpo no llegan a tiempo; tamaño; JSON inválido; `InterruptedException` si interrumpen al hilo.
- **G.** Cuerpo de 1 MiB + 12 → `IOException` (`F5-CLI-02`). Servidor que envía `{` y se duerme 8 s con `timeout` de 700 ms → `IOException` en menos de 5 s (`REV2-04`).
- **H.** Leer `MAX+1` octetos basta para saber que se excede sin cargar más. Un `Retry-After` con fecha HTTP se ignora. **Coste de la corrección:** la lectura del cuerpo ocurre en un hilo del `HttpClient` y el hilo de integración solo espera; cada petición crea un `CompletableFuture`. El tope total es `2 × timeout` (con 15 s por defecto de `--integracion-timeout-ms`, hasta 30 s por petición).
- **I.** `F5-CLI-02` y `REV2-04`.
- **J.** «¿El timeout cubre la lectura del cuerpo?» **Sí desde `08c129c`**, como suma de los dos tramos (≤ `2 × timeout`); antes no (H-DOC-F5F7-03). «¿Y si el servidor responde bien pero lento en cabeceras (casi `timeout`) y luego en el cuerpo?» Cada tramo puede consumir su `timeout`, pero el límite del `get` es la suma: 2 × timeout. «¿Qué pasa con los hilos de fondo?» Al cerrar el flujo la lectura falla y el futuro termina; si el servidor ni siquiera envió cabeceras, el `timeout` propio de `HttpRequest` termina la petición (POR_VERIFICAR que no queden hilos colgados con un servidor que acepta la conexión y calla: no hay prueba).

## 2.10 `public static Map<Ambito,String> clavesDelEntorno(Map<String,String> entorno)` (170–179) y `public static Map<String,String> accesoDelEntorno(Map<String,String> entorno)` (182–192)
A: públicos estáticos. B: leer las claves `INCIDESEC_SMTP_CLAVE_{INGESTA,POLITICAS,ORDENES}` y el *Service Token* `INCIDESEC_CF_ACCESS_CLIENT_ID`/`_SECRET`. C: el entorno (inyectable para pruebas). D: claves: `EnumMap` con las no vacías. Acceso: ambas vacías → `Map.of()`; solo una → error; ambas → `CF-Access-Client-Id` y `CF-Access-Client-Secret`. E: `Principal.main` (líneas 65–67 y 148, donde solo se registran los **nombres** de los ámbitos). F: acceso incompleto → `IllegalArgumentException`. G: `Map.of("INCIDESEC_SMTP_CLAVE_ORDENES", CLAVE)` → `{ORDENES=…}` (`F5-CLI-01`). H: mismas variables que el adaptador Python del gateway. I: `F5-CLI-01`. J: «¿Por qué no un archivo?» Regla del proyecto: secretos solo en el entorno.

---

# 3. `Outbox.java`

**Dónde vive:** `integracion/Outbox.java`. **Por qué:** convertir el estado durable de la cola en eventos `EventoCorreo` del contrato `LoteCorreoRequest` y llevar la cuenta de lo confirmado (D-SMTP-F5-01). **Quién lo llama:** `Principal.main` (construcción y `cola.observarRechazos(outbox)`), `ColaDurable.BorradorDurable.confirmar` (vía `ObservadorRechazos.rechazado`), `Integracion.ingesta/enviarLote` (`pendientes`, `confirmar`, `descartar`). **A quién llama:** `ColaDurable.identificadores/leer/sistemaArchivos/directorio`, `Metadatos.leer/serializar/entrega`, `IdCola.nuevo`, `SistemaArchivos.crear/forzar/mover/sincronizarDirectorio`. **Datos:** `outbox/enviados/` (marcadores vacíos `<id>.F`, `<id>.E` y rechazos confirmados `R<rid>.properties`), `outbox/rechazos/<rid>.properties`, `outbox/descartados/<marcador>` (motivo ASCII). **Controles:** directorios 0700 sin enlaces simbólicos; tope de 10 000 rechazos pendientes; los campos de Rspamd nunca se rellenan; `motivoTecnico` ≤ 2000; motivo de descarte saneado a `[A-Za-z0-9_.:-]` y ≤ 120.

## 3.0 La clase `public final class Outbox implements ColaDurable.ObservadorRechazos` (líneas 44–345)
- **A.** Final; constantes `DIR = "outbox"`, `MAX_RECHAZOS = 10 000`, `MAX_ADJUNTOS = 20`; campos `cola`, `fs`, `version`, `enviados`, `rechazos`, `descartados`.
- **B.** Outbox derivado del estado + rechazos durables.
- **C–F.** Ver métodos. **G.** `new Outbox(cola, "0.8.0-F8")` (`Principal.VERSION`).
- **H.** Entrega **al menos una vez**: tras perder un 200 el reenvío lleva la misma identidad y el backend lo cuenta como DUPLICADA.
- **I.** `F5-OUT-01` a `04`, `F6-OUT-01`. **J.** «¿Por qué los rechazos sí se escriben aparte?» Porque un RECHAZAR/DIFERIR no deja estado en la cola.

## 3.1 `public record Pendiente(String marcador, List<Map<String,Object>> eventos, Path rechazo)` (52–53)
A: record público sin métodos explícitos. B: una unidad de envío: los eventos de un hecho y su marcador. C: `marcador` (`<id>.F`, `<id>.E` o `R<rid>`), `eventos`, `rechazo` (archivo en `rechazos/` o `null`). D: implícitos. E: lo crea `pendientes`; lo usan `confirmar`, `descartar`, `Integracion.enviarLote`. F: no aplica. G: `Pendiente("ABC….F", [2 eventos], null)`. H: una unidad nunca se parte entre lotes (todos los destinatarios de un hecho se confirman juntos). I: `F5-OUT-01`, `F6-OUT-01`. J: «¿Por qué agrupar por unidad?» Porque el marcador es por hecho, no por evento.

## 3.2 `public Outbox(ColaDurable cola, String version)` (62–70)
A: constructor; `IOException`. B: preparar los tres directorios. C: cola y versión del servidor (para `motivoTecnico`). D: `fs = cola.sistemaArchivos()`; `crear(cola/outbox)`, `crear(enviados)`, `crear(rechazos)`, `crear(descartados)`. E: `Principal.main` (línea 110) y pruebas. F: enlace simbólico o no directorio → `IOException` (`Principal` sale con 3). G: `outbox/` dentro del directorio de la cola. H: misma raíz que la cola, así los `rename` son del mismo sistema de archivos. I: `F5-OUT-*`. J: «¿Se puede compartir entre dos servidores?» No; el cerrojo de la cola lo impide.

## 3.3 `private static Path crear(Path d)` (72–86)
A: privado estático; `IOException`. B: crear o validar un directorio privado. C: ruta. D: enlace simbólico → error; si no existe, `createDirectory`; si no es directorio → error; en POSIX `rwx------`. E: constructor. F: `IOException`. G: `outbox/enviados` 0700. H: no se siguen enlaces (otro usuario podría redirigir los marcadores). I: indirecta. J: «¿Y en Windows?» No hay permisos POSIX; la prueba de enlaces se omite allí.

## 3.4 `public void rechazado(Sobre sobre, String sesion, String ipCliente, String respuesta, Map<String,String> atributos)` (90–107, `@Override`)
- **A.** Público; implementa `ColaDurable.ObservadorRechazos`; no lanza.
- **B.** Guardar el evento de un mensaje **no aceptado** por la política.
- **C.** Sobre, id de sesión (`c<n>`), IP del cliente, respuesta SMTP (`550 …` o `451 …`), atributos de análisis/decisión.
- **D.** 1) si `contar(rechazos) ≥ 10 000` → aviso y sale; 2) `rid = new IdCola().nuevo()`; 3) estado `RECHAZADO` si la respuesta empieza por `5`, si no `DIFERIDO`; 4) añade `decision.respuesta` = los 3 primeros caracteres; 5) `Metadatos` con 0 octetos y el SHA-256 de la cadena vacía (`e3b0c442…b855`); 6) `escribirDurable(rechazos/<rid>.properties)`.
- **E.** Llamado por `ColaDurable.BorradorDurable.confirmar` (línea 587) tras `deshacer()`, dentro de un `try/catch (RuntimeException)`.
- **F.** `IOException` o `RuntimeException` → solo aviso (mejor esfuerzo): la respuesta SMTP no cambia.
- **G.** Política RECHAZAR para `@spam.test` → `outbox/rechazos/<rid>.properties` con `estado=RECHAZADO` (`F5-OUT-04`).
- **H.** No se guarda el contenido (no fue aceptado); el tope evita que un atacante llene el disco con rechazos.
- **I.** `F5-OUT-04`. **J.** «¿Se pierde algún rechazo?» Sí puede, si falla el disco o se supera el tope; está documentado como mejor esfuerzo.

## 3.5 `public List<Pendiente> pendientes(int max)` (112–160)
- **A.** Público; `IOException`. **B.** Hasta `max` eventos pendientes, por unidades completas.
- **C.** `max` (Integracion usa 100, tope del contrato `eventos[1..100]`).
- **D.** 1) Para cada `id` de `cola.identificadores()` (orden alfabético): `cola.leer` (corrupto → se salta); si no hay marcador `<id>.F` → unidad FILTRADO; si lo hay y el estado es `ENTREGADO` o `ENTREGA_FALLIDA` sin `<id>.E` → unidad ENTREGA. 2) Si la unidad no está vacía y cabe, se añade; si no cabe → **devuelve lo acumulado**. 3) Para cada archivo `*.properties` regular y ≤ `MAX_OCTETOS_ARCHIVO` de `rechazos/` (orden alfabético): `Metadatos.leer` (error → se salta) → unidad `R<rid>`.
- **E.** `Integracion.ingesta`, pruebas.
- **F.** `IOException` al listar.
- **G.** Mensaje con 1 destinatario → 1 unidad de 1 evento (`F5-OUT-01`).
- **H.** ENTREGA solo después de FILTRADO porque el backend exige la fase FILTRADO previa. Como `maxDestinatarios ≤ 100` (`Configuracion`, `rango("max-destinatarios",…,1,100)`), una unidad nunca supera 100 eventos y siempre cabe en un lote vacío.
- **I.** `F5-OUT-01` a `04`, `F6-OUT-01`.
- **J.** «¿Lee todos los estados cada 10 s?» Sí; coste O(n) por vuelta y los marcadores no se purgan (**H-DOC-F5F7-09**, BAJA).

## 3.6 `private List<Map<String,Object>> filtrado(Metadatos md)` (162–178)
A: privado. B: eventos FILTRADO (uno por destinatario). C: metadatos. D: `accion` = `DESCONOCIDA` si `ACEPTADO` (F2 sin política), si no `decision.accion`; `estadoRelay` = `PENDIENTE` para ENTREGAR/ADVERTIR, `NO_APLICA` en otro caso; por destinatario: `base(...)` + `smtpQueueId`, `accionSmtp`, `codigoRespuestaSmtp=250`, `estadoRelay`. E: `pendientes`. F: no lanza. G: ENTREGAR → `estadoRelay=PENDIENTE`. H: no se inventa una acción para mensajes sin política. I: `F5-OUT-01`. J: «¿Un RETENIDO es FILTRADO?» Sí, con `accionSmtp=RETENER` y `NO_APLICA`.

## 3.7 `private List<Map<String,Object>> entrega(Metadatos md)` (180–196)
A: privado. B: eventos ENTREGA (F6). C: metadatos. D: `cuando` = `entrega.instante` o la recepción; por destinatario no PENDIENTE: `base(...,"ENTREGA",cuando)`, `smtpQueueId`, `accionSmtp` = ADVERTIR si la decisión fue ADVERTIR, si no ENTREGAR (también tras liberar), `estadoRelay` = ENTREGADO o FALLIDO. E: `pendientes`. F: no lanza. G: dos destinatarios, uno sin buzón → `ENTREGADO` y `FALLIDO` (`F6-OUT-01`). H: el backend exige ENTREGAR o ADVERTIR para un ENTREGADO. I: `F6-OUT-01`. J: «¿Qué acción lleva un mensaje liberado?» ENTREGAR: la entrega es la acción efectiva.

## 3.8 `private List<Map<String,Object>> rechazo(Metadatos md)` (198–210)
A: privado. B: eventos de un rechazo. C: metadatos leídos de `rechazos/`. D: por destinatario: `base`, `smtpSesionId = <sesion>-<rid>` (sin `smtpQueueId`), `accionSmtp` RECHAZAR/DIFERIR, `codigoRespuestaSmtp` de `decision.respuesta` (por defecto 550/451), `estadoRelay=NO_APLICA`. E: `pendientes`. F: `NumberFormatException` si `decision.respuesta` no es numérico (siempre lo es: lo escribe `rechazado`). G: `smtpSesionId` = `c3-ABC…` (`F5-OUT-04`). H: sin cola no hay `smtpQueueId`; el rid da una identidad única. I: `F5-OUT-04`. J: «¿Por qué `smtpSesionId`?» El contrato admite la sesión como identidad cuando no hay cola.

## 3.9 `private Map<String,Object> base(Metadatos md, String destinatario, String fase, Instant cuando)` (213–232)
- **A.** Privado. **B.** Campos comunes del evento.
- **C.** Metadatos, destinatario, fase, instante.
- **D.** `remitente` (o `<>`), `destinatario`, `fase`, `fechaEvento` truncada a segundos; `resultadoSpf/Dkim/Dmarc` **solo** si `autenticacion.<x>` existe y es uno de los 7 resultados (F7); `motivoTecnico = motivo(md)`; `referenciaLog = incidesec-smtp:<id>`; `adjuntos` si hay.
- **E.** `filtrado`, `entrega`, `rechazo`. **F.** No lanza.
- **G.** Sin autenticación activa no viaja ningún `resultado*`.
- **H.** D-SMTP-F5-03: `accionRspamd`, `puntuacionRspamd` y `simbolosRspamd` **nunca** se rellenan; la fecha truncada forma parte de la identidad estable del evento.
- **I.** `F5-OUT-01`. **J.** «¿Por qué truncar a segundos?» Para que el reenvío produzca exactamente el mismo evento.

## 3.10 `String motivo(Metadatos md)` (234–246)
A: paquete. B: componer la procedencia. C: metadatos. D: `motor=incidesec-smtp/<version>; procedencia=analisis propio ISC (no Rspamd)` + `politica.origen`, `politica.version`, `politica.sha256` (16 primeros), `regla`, `puntuacionIsc`, `indicadores`, `orden` (si existen, vía `appendSi`); recorta a 2000. E: `base`. F: no lanza. G: `…; politica.origen=INCIDESEC; regla=retener-lab`. H: la procedencia queda explícita para no confundir indicadores ISC con símbolos de Rspamd. I: `F5-OUT-01`. J: «¿Por qué 2000?» Tope del campo en el contrato.

## 3.11 `private static void appendSi(StringBuilder s, String clave, String valor)` (248–252), `private static Instant instante(String v, Instant defecto)` (273–279) — A–J común
A: privados estáticos. B: añadir `; clave=valor` si hay valor; leer un instante con valor por defecto. C: acumulador/clave/valor; texto/defecto. D: comprobación de nulo/vacío; `Instant.parse` con `catch RuntimeException`. E: `motivo`; `entrega`. F: no lanzan. G: `entrega.instante` ilegible → fecha de recepción. H: un atributo dañado no impide informar. I: `F5-OUT-01`, `F6-OUT-01`. J: «¿Por qué no fallar?» El evento sigue siendo útil con la fecha de recepción.

## 3.12 `private static List<Map<String,Object>> adjuntos(Metadatos md)` (254–271)
A: privado estático. B: lista `adjuntos` del evento. C: metadatos. D: `analisis.adjuntosSha256` partido por comas; nombres de `analisis.adjuntosNombres` (si hay); como mucho 20 (`MAX_ADJUNTOS`) con `nombreOriginal` y `sha256`. E: `base`. F: no lanza. G: 1 PDF → 1 adjunto (`F5-OUT-01`). H: los nombres ya están saneados por `AnalizadorMensaje.sanear` (`[A-Za-z0-9._-]`), así que no contienen comas. I: `F5-OUT-01`. J: «¿Y si hay 50 adjuntos?» Se informan 20 (tope del contrato).

## 3.13 `public void confirmar(Pendiente p)` (284–291) y `public void descartar(Pendiente p, String motivo)` (294–303)
- **A.** Públicos; `IOException`.
- **B.** Confirmar: IncideSec registró o ya tenía la unidad. Descartar: IncideSec la rechazó por un motivo que no cambiará.
- **C.** La unidad (y el motivo).
- **D.** Confirmar: rechazo → `fs.mover(rechazos/<rid>, enviados/R<rid>.properties)`; si no, `escribirDurable(enviados/<marcador>, vacío)`; `sincronizarDirectorio(enviados)`. Descartar: motivo saneado y ≤ 120 a `descartados/<marcador>`; rechazo → borra el archivo; si no, marca en `enviados/` para no reintentar; aviso en el registro.
- **E.** `Integracion.enviarLote`, pruebas.
- **F.** `IOException`.
- **G.** `RECHAZADA` con `CONFLICTO_IDENTIDAD` → `descartados/` (`F5-OUT-03`).
- **H.** Sin descarte, un evento inválido se reintentaría en bucle para siempre.
- **I.** `F5-OUT-01`, `F5-OUT-03`, `F5-OUT-04`, `F6-OUT-01`. **J.** «¿Se borra el estado del mensaje al confirmar?» No; la cola conserva la evidencia.

## 3.14 `private boolean marcado(String marcador)` (305–307)
A: privado. B: ¿ya confirmado? C: marcador. D: `Files.exists(enviados/<m>, NOFOLLOW_LINKS)`. E: `pendientes`. F: no lanza. G: tras reinicio, `<id>.F` existente → no se reenvía (`F5-OUT-01`). H: la existencia del archivo es el dato. I: `F5-OUT-01`. J: «¿Y si alguien borra el marcador?» Se reenvía y el backend responde DUPLICADA.

## 3.15 `private void escribirDurable(Path destino, byte[] datos)` (309–325)
A: privado; `IOException`. B: publicar un archivo de forma atómica y durable. C: destino y datos. D: borra `<destino>.tmp` previo; `fs.crear` (CREATE_NEW, 0600) + escribir + `fs.forzar`; `fs.mover` (nunca reemplaza; si ya existe → borra el temporal); `sincronizarDirectorio(padre)`. E: `rechazado`, `confirmar`, `descartar`. F: `IOException`. G: marcador vacío. H: «escribir, forzar, renombrar, forzar el directorio» = mismo patrón que la cola (F2). I: indirecta. J: «¿Por qué no reemplazar?» Un marcador ya presente significa lo mismo; no hay versión nueva.

## 3.16 `private static List<Path> listar(Path d)` (327–334) y `private static int contar(Path d)` (336–344)
A: privados estáticos; `IOException`. B: listar ordenado; contar entradas. C: directorio. D: `DirectoryStream`; orden natural; contador. E: `pendientes`; `rechazado`. F: `IOException`. G: 3 rechazos → 3. H: orden estable para lotes reproducibles. I: `F5-OUT-04`. J: «¿`contar` cuenta los `.tmp`?» Sí; es un tope aproximado y conservador.

---

# 4. `PoliticasRemotas.java`

**Dónde vive:** `integracion/PoliticasRemotas.java`. **Por qué:** IncideSec es la fuente de verdad de las políticas; este servidor descarga cada despliegue, comprueba su huella, lo **traduce** a su formato (D-SMTP-F5-02, H-INT-18), lo valida como conjunto, lo guarda en una caché durable y lo activa de forma atómica. **Quién lo llama:** `Principal.abrirCola` (construcción con `autenticador != null`, proveedor `remotas::actual`), `ClasificadorPoliticas.clasificar` (vía el `Supplier`), `Integracion.politicas` (`tratar`). **A quién llama:** `Json`, `Politica.desde/evaluable/huella/reglas/FORMATO`, `SistemaArchivos.crear/forzar/reemplazar/sincronizarDirectorio`, `MessageDigest`. **Datos:** `politicas-incidesec/<politicaId>.json` (config tal como la firmó IncideSec) y `politicas-incidesec/resultados/<despliegueId>` (`CONFIRMADO <sha256>` o `FALLIDO <código>`). **Controles:** UUID estrictos, SHA-256 del texto exacto, ≤ 64 KiB, claves de config y de condición cerradas, valores sin comas ni vacíos, `simbolos` solo `ISC_*`, `puntuacionMinima` nunca, `spf/dkim/dmarc` solo con autenticación activa; caché ilegible = no arranca.

## 4.0 La clase `public final class PoliticasRemotas` (líneas 47–332)
- **A.** Final; constantes `DIR`, `CLAVES_CONFIG` (`accion, activa, codigo, condiciones, politicaId, prioridad, version`), `CLAVES_CONDICION` (`dominiosDestino, remitentes, simbolos, spf, dkim, dmarc, adjuntosSha256, puntuacionMinima`), `UUID`, `SHA256`, `MAX_CONFIG = 65 536`; campos `dir`, `resultados`, `fs`, `autenticacion`, `vigente` (`AtomicReference<Politica>`), `aplicadas` (`TreeMap` politicaId→texto).
- **B–F.** Ver métodos. **G.** Ver `F5-POL-01`.
- **H.** Si IncideSec no responde se sigue con la última configuración confirmada (nunca una incompleta).
- **I.** `F5-POL-01` a `04`, `F7-POL-01`. **J.** «¿Qué pasa si se borra la caché?» Arranca sin reglas (ENTREGAR + suelo); hay que volver a publicar (H-F5-01).

## 4.1 `static final class Invalido extends Exception` y `Invalido(String codigo)` (59–67)
A: clase anidada de paquete; constructor de paquete; campo `codigo`. B: rechazo de un despliegue con un código fijo. C: código. D: `super(codigo)`. E: lanzada por `aplicar`, `construir`, `leerConfig`, `traducir`; capturada por `tratar` y el constructor. F: no aplica. G: `CONDICION_NO_EVALUABLE:simbolos`. H: códigos fijos sin texto del usuario: los ven personas con `FUENTES_LEER`. I: `F5-POL-02`. J: «¿Por qué no `IllegalArgumentException`?» Excepción comprobada: obliga a tratar el caso.

## 4.2 `public record Resultado(String estado, String hashAplicado, String error)` (116–124) y `Map<String,Object> comoJson()` (117–123)
A: record público + método de paquete. B: resultado para `POST /politicas/{id}/resultado` (`ResultadoGatewayRequest`). C: `CONFIRMADO`/`FALLIDO`, huella, código. D: `LinkedHashMap` con los tres; los `null` los omite `Json.escribir`. E: `tratar`, `Integracion.politicas`. F: no lanza. G: `{estado:CONFIRMADO, hashAplicado:…}`. H: mismo contrato que el adaptador Python. I: `F5-POL-04`. J: «¿Viaja `error:null`?» No.

## 4.3 `public PoliticasRemotas(Path directorioCola, SistemaArchivos fs)` (81–83) y `public PoliticasRemotas(Path directorioCola, SistemaArchivos fs, boolean autenticacion)` (86–108)
- **A.** Constructores públicos; `IOException`.
- **B.** Cargar y validar la caché.
- **C.** Directorio de la cola, sistema de archivos, `autenticacion` (F7: SPF/DKIM/DMARC evaluables).
- **D.** El de 2 delega con `false`. El de 3: crea `politicas-incidesec/` y `resultados/` (0700, sin enlaces); por cada `*.json` regular: nombre UUID y ≤ 64 KiB o → `IOException("cache de politicas: archivo no valido …")`; lee el texto; `vigente.set(construir(aplicadas, autenticacion))` (Invalido → `IOException("cache de politicas no valida: <código>")`); registra número y huella.
- **E.** `Principal.abrirCola` (línea 181) y pruebas.
- **F.** `IOException` → `Principal` sale con 3.
- **G.** Caché con `{no es json` → no arranca (`F5-POL-03`).
- **H.** Aplicar el resto de una caché dañada podría ser **más permisivo** (faltaría una regla RECHAZAR). Una política guardada con `dmarc` y un arranque sin `--dns-*` también impide arrancar (el conjunto deja de ser evaluable).
- **I.** `F5-POL-01`, `F5-POL-03`, `F7-POL-01`. **J.** «¿Por qué fallar en vez de ignorar?» Fallo cerrado.

## 4.4 `public Politica actual()` (111–113)
A: público. B: la política vigente. C: ninguno. D: `vigente.get()`. E: `ClasificadorPoliticas.clasificar` (una lectura por mensaje, vía `remotas::actual`). F: no lanza. G: tras PUBLICAR, el mensaje siguiente usa la nueva (`F5-POL-04`). H: `AtomicReference`: un mensaje se decide con la anterior o la nueva, nunca con una mezcla. I: `F5-POL-04`. J: «¿Hace falta `synchronized`?» No para leer; la referencia es atómica.

## 4.5 `public synchronized Resultado tratar(Map<String,Object> d)` (130–148)
- **A.** Público, sincronizado; `IOException`.
- **B.** Tratar un despliegue `{id, tipo, politicaId, config, hash}` de forma idempotente.
- **C.** El despliegue del JSON.
- **D.** 1) `id` UUID o `IOException("despliegue sin id valido")`; 2) `guardado(id)` presente → devolverlo; 3) `aplicar(d)`; `Invalido` → `Resultado("FALLIDO", null, código)` y aviso; 4) `guardar(id, r)`; 5) devolver.
- **E.** `Integracion.politicas` (línea 263) y pruebas.
- **F.** `IOException` (sin id; disco).
- **G.** Repetir un despliegue ya tratado con `config:"{}"` devuelve el mismo resultado sin reaplicar (`F5-POL-01`).
- **H.** El resultado se guarda **antes** de confirmarlo a IncideSec: si se pierde la confirmación, se reconfirma.
- **I.** `F5-POL-01`, `02`, `03`, `04`, `F7-POL-01`. **J.** «¿Un FALLIDO también se recuerda?» Sí; un despliegue fallido no se reintenta (IncideSec debe publicar otro).

## 4.6 `private Resultado aplicar(Map<String,Object> d)` (150–186)
- **A.** Privado; `Invalido`, `IOException`.
- **B.** Validar, construir el conjunto candidato y activarlo.
- **C.** Despliegue.
- **D.** 1) `tipo` ∈ {PUBLICAR, DESACTIVAR}, `politicaId` UUID, `config` texto ≤ 64 KiB, `hash` SHA-256 o `DESPLIEGUE_MALFORMADO`; 2) `sha256(config) == hash` o `HASH_NO_COINCIDE`; 3) `leerConfig`; `politicaId` y `activa` (true si PUBLICAR) coherentes o `CONFIG_INVALIDA`; 4) candidato = copia de `aplicadas` ± esta política; 5) `construir(candidato, autenticacion)` **antes de tocar nada**; 6) PUBLICAR → `escribirDurable(<politicaId>.json)`; DESACTIVAR → borrar y sincronizar; 7) `aplicadas` = candidato; `vigente.set(nueva)`; registro; 8) `CONFIRMADO` con el hash.
- **E.** `tratar`. **F.** `Invalido` con el código; `IOException`.
- **G.** `simbolos:["BAYES_SPAM"]` → `CONDICION_NO_EVALUABLE:simbolos` y la vigente no cambia (`F5-POL-02`).
- **H.** La huella se calcula sobre el texto **exacto** recibido, igual que el backend; validar el conjunto entero evita una política vigente inválida.
- **I.** `F5-POL-01` a `04`. **J.** «¿Qué pasa si cae entre escribir la caché y guardar el resultado?» Al reintentar llega el mismo despliegue, mismo hash, y se confirma.

## 4.7 `static Politica construir(Map<String,String> configs, boolean autenticacion)` (189–205)
A: paquete estático; `Invalido`. B: traducir todas las configuraciones a una `Politica` propia. C: politicaId→texto y `autenticacion`. D: `Properties` con `formato`, `version=1`, `predeterminada=ENTREGAR`, `reglas=<n>`; por cada config (orden de `politicaId`), `traducir(leerConfig(c), i, p, autenticacion)`; `Politica.desde(p, autenticacion)` (error → `POLITICA_INVALIDA`). E: constructor, `aplicar`. F: `Invalido`. G: 0 configs → política sin reglas (ENTREGAR). H: ENTREGAR por defecto = semántica del backend; el suelo de análisis incompleto sigue aplicando. I: `F5-POL-*`. J: «¿Y la `version` propia es siempre 1?» Sí; la trazabilidad va en la huella del conjunto.

## 4.8 `static Map<String,Object> leerConfig(String config)` (207–218)
A: paquete estático; `Invalido`. B: leer la config y exigir el conjunto exacto de claves. C: texto. D: `Json.objeto(Json.leer(config))` (error → `CONFIG_INVALIDA`); `keySet().equals(CLAVES_CONFIG)` o `CONFIG_INVALIDA`. E: `aplicar`, `construir`. F: `Invalido`. G: una clave de más → inválida. H: esquema cerrado: una clave desconocida podría ser una condición nueva que no sabemos evaluar. I: `F5-POL-02`, `F5-POL-03`. J: «¿Y si el backend añade un campo?» El despliegue falla de forma visible; hay que actualizar el servidor.

## 4.9 `private static void traducir(Map<String,Object> cfg, int i, Properties p, boolean autenticacion)` (220–266)
- **A.** Privado estático; `Invalido`.
- **B.** Traducir una configuración a `regla.<i>.*`.
- **C.** Config, índice, propiedades destino, `autenticacion`.
- **D.** 1) `codigo` y `accion` texto, `prioridad` y `version` numéricos o `CONFIG_INVALIDA`; 2) copia `codigo`, `accion`, `prioridad`; 3) `condiciones` objeto no vacío con claves de `CLAVES_CONDICION`; 4) por condición: `puntuacionMinima` → `CONDICION_NO_EVALUABLE:puntuacionMinima`; la lista debe ser de textos, no vacía, sin comas ni blancos; `simbolos` → todos `ISC_*` (si no, `CONDICION_NO_EVALUABLE:simbolos`) y se renombra a `indicadores`; `Politica.evaluable(destino, autenticacion)` o `CONDICION_NO_EVALUABLE:<campo>`; 5) `regla.<i>.<destino> = valores unidos por comas`.
- **E.** `construir`. **F.** `Invalido`.
- **G.** `{"simbolos":["ISC_URL_IP"],"dominiosDestino":["lab.invalid"]}` → `regla.1.indicadores=ISC_URL_IP`, `regla.1.dominiosDestino=lab.invalid` (`F5-POL-01`).
- **H.** `puntuacionMinima` es la escala de Rspamd; reinterpretarla con la ISC daría decisiones erróneas (H-INT-18). Las comas se prohíben porque son el separador de `Properties`.
- **I.** `F5-POL-01`, `F5-POL-02`, `F7-POL-01`. **J.** «¿Por qué no ignorar lo no evaluable?» Ignorar una condición convierte una regla estrecha en una amplia.

## 4.10 `private Optional<Resultado> guardado(String despliegue)` (270–283) y `private void guardar(String despliegue, Resultado r)` (285–288)
A: privados; `IOException`. B: leer/escribir el resultado de un despliegue. C: id (y resultado). D: leer: si no existe → vacío; `CONFIRMADO <sha>` o `FALLIDO <código>`; otro → `IOException("resultado guardado ilegible")`. Escribir: una línea ASCII vía `escribirDurable`. E: `tratar`. F: `IOException`. G: `resultados/aaaaaaaa-…` = `CONFIRMADO 3f…`. H: el id del despliegue ya es UUID validado (sin rutas). I: `F5-POL-01`. J: «¿Puede un id con `..` escapar del directorio?» No; se validó contra `UUID`.

## 4.11 `private void escribirDurable(Path, byte[])` (290–302), `private static Path crear(Path)` (304–315), `private static List<Path> listar(Path)` (317–323), `static String sha256(String)` (325–331) — A–J común
A: privados (y `sha256` de paquete). B: publicar con `fs.reemplazar` (sí sustituye: es una versión nueva); crear directorio privado; listar; SHA-256 hexadecimal de UTF-8. C: rutas/datos/texto. D: igual que `Outbox` salvo `reemplazar` en lugar de `mover`. E: `aplicar`, `guardar`, constructor. F: `IOException`; `NoSuchAlgorithmException` → `IllegalStateException` (no ocurre en un JDK). G: caché `<politicaId>.json`. H: reemplazo atómico: quien lee ve la versión vieja o la nueva. I: `F5-POL-01`, `03`. J: «¿Por qué `reemplazar` aquí y `mover` en el outbox?» Aquí hay versiones; allí un marcador repetido es idéntico.

---

# 5. `Ordenes.java`

**Dónde vive:** `integracion/Ordenes.java`. **Por qué:** ejecutar en la cola las órdenes LIBERAR y RETENER **ya autorizadas** por IncideSec (permisos, doble aprobación o liberación directa, auditoría), comprobando antes el estado real. **Quién lo llama:** `Principal.main` (construcción, solo con cliente), `Integracion.ordenes` (`tratar`), pruebas (`F6-ENT-02` libera directamente). **A quién llama:** `ColaDurable.leer/cambiarEstado/sistemaArchivos/directorio`, `IdCola.valido`, `SistemaArchivos.crear/forzar/reemplazar/sincronizarDirectorio`. **Datos:** `ordenes/<ordenId>` = `<ESTADO> <CODIGO>`. **Controles:** UUID de orden, id de cola de 20 `[0-9A-Z]`, destinatario coincidente (sin distinguir mayúsculas), comparar-y-cambiar.

## 5.0 La clase `public final class Ordenes` (39–153)
A: final; `UUID` (paquete, también lo usa `Integracion.contenido`); campos `cola`, `fs`, `dir`. B: ejecutor de órdenes. C–F: ver métodos. G: ver `F5-ORD-01`. H: liberar **no** es entregar: la entrega (F6) es posterior y se informa aparte. Códigos compatibles con el adaptador Python (`LIBERADA`, `NO_EN_HOLD`, …) y, desde F8, `NO_LIBERABLE` y `NO_APLICABLE` (§5.4). I: `F5-ORD-01`, `02`, `F6-ENT-02`. J: «¿Quién decide si se puede liberar?» IncideSec; este servidor solo comprueba que la orden tiene sentido sobre su cola.

## 5.1 `public record Resultado(String estado, String codigo)` (44–48) y `Map<String,Object> comoJson()` (45–47)
A: record público + método de paquete. B: resultado para `POST /ordenes/{id}/resultado` (`ResultadoOrdenRequest`). C: `EJECUTADA`/`FALLIDA` y código. D: `Map.of(...)`. E: `tratar`, `Integracion.ordenes`. F: `Map.of` lanza con `null` (nunca hay `null`). G: `{estado:EJECUTADA, codigo:LIBERADA}`. H: contrato del backend. I: `F5-ORD-02`. J: «¿Por qué siempre dos campos?» El backend los exige.

## 5.2 `public Ordenes(ColaDurable cola)` (54–67)
A: constructor; `IOException`. B: preparar `ordenes/`. C: cola. D: `dir = cola/ordenes`; enlace simbólico → error; crear; 0700 en POSIX. E: `Principal.main` y pruebas. F: `IOException`. G: `ordenes/` junto a `estado/`. H: mismo sistema de archivos que la cola. I: `F5-ORD-*`. J: «¿Se crea sin cliente?» No: `Principal` solo lo crea si hay integración.

## 5.3 `public synchronized Optional<Resultado> tratar(Map<String,Object> o)` (70–86)
- **A.** Público, sincronizado; `IOException`.
- **B.** Tratar una orden de forma idempotente.
- **C.** La orden `{id, tipo, smtpQueueId, destinatario}`.
- **D.** 1) `id` no UUID → `Optional.empty()` (no hay a quién informar); 2) si existe `ordenes/<id>` → leer `ESTADO CODIGO` (dos tokens o `IOException`); 3) `resolver`; 4) `escribirDurable(ordenes/<id>)` **antes** de devolver; 5) registro `orden <id> <estado> <codigo>`.
- **E.** `Integracion.ordenes` (línea 166), pruebas.
- **F.** `IOException`.
- **G.** La misma LIBERAR dos veces → `EJECUTADA LIBERADA` ambas, sin segunda transición (`F5-ORD-01`).
- **H.** El resultado guardado es el que se reconfirma si se pierde el POST.
- **I.** `F5-ORD-01`, `F5-ORD-02`, `F6-ENT-02`. **J.** «¿Y si cae entre el cambio de estado y `ordenes/<id>`?» `resolver` reconoce `orden.liberar.id` (ver 5.4).

## 5.4 `private Resultado resolver(String id, Map<String,Object> o)` (88–134)
> **Historial (`767a315`, F8):** dos ramas nuevas para `BLOQUEADO` y `PENDIENTE_EVALUACION`.
- **A.** Privado; `IOException`.
- **B.** Decidir y aplicar la transición.
- **C.** Id y orden.
- **D.** 1) `tipo` ∉ {LIBERAR, RETENER} o cola inválida → `ORDEN_INVALIDA`; 2) `cola.leer` vacío → `NO_EN_COLA`; 3) destinatario indicado y ausente → `MENSAJE_DISTINTO`; 4) LIBERAR: `LIBERADO` con `orden.liberar.id == id` → `EJECUTADA LIBERADA` (ya aplicada); `ENTREGADO`/`ENTREGA_FALLIDA` → `YA_ENTREGADO`; **`BLOQUEADO` → `FALLIDA NO_LIBERABLE` (F8, línea 112: spam, phishing o indicio de malware; ninguna orden lo libera)**; no `RETENIDO` → `NO_EN_HOLD` (incluye `PENDIENTE_EVALUACION`: liberar un pendiente no se puede); si no, `cambiarEstado(RETENIDO → LIBERADO, orden.liberar.id/instante)` o `NO_EN_HOLD`. 5) RETENER: **`PENDIENTE_EVALUACION` o `BLOQUEADO` → `FALLIDA NO_APLICABLE` (F8, líneas 121–124: retener un pendiente lo haría liberable sin veredicto; un bloqueado ya está fuera de la entrega)**; `RETENIDO` → `EJECUTADA RETENIDA` si `orden.retener.id == id`, si no `YA_EN_HOLD`; entregado → `YA_ENTREGADO`; si no, `cambiarEstado({PENDIENTE_ENTREGA, LIBERADO, ACEPTADO} → RETENIDO, orden.retener.*)` o `YA_ENTREGADO`.
- **E.** `tratar`. **F.** `IOException`.
- **G.** LIBERAR sobre un `PENDIENTE_ENTREGA` → `FALLIDA NO_EN_HOLD`; cola `AAAA…` → `NO_EN_COLA`; `BORRAR` → `ORDEN_INVALIDA` (`F5-ORD-01`).
- **H.** Comparar-y-cambiar dentro de `ColaDurable.cambiarEstado` (sincronizado): aunque el estado cambie entre la lectura y la escritura, la transición solo se aplica desde el estado esperado.
- **I.** `F5-ORD-01`, `F8-EVA-03` (`NO_APLICABLE`, `NO_EN_HOLD`, `NO_LIBERABLE`, y un `RETENER_LIBERABLE` que sí se libera → `LIBERADA`). **J.** «¿Por qué RETENER desde ACEPTADO?» Mensajes de F2 sin política también pueden retenerse. «¿Por qué `NO_LIBERABLE` y no `NO_EN_HOLD`?» Para que IncideSec distinga «no está retenido» de «está retenido y NO se puede liberar»; el segundo es una decisión de la IA, no un estado de carrera. «¿Un analista puede forzar la liberación de un spam?» No por esta vía (la orden falla); la cuarentena es evidencia (`BLOQUEADO`).

## 5.5 `private static Resultado fallida(String codigo)` (129–131) y `private void escribirDurable(Path, byte[])` (133–145) — A–J común
A: privados. B: resultado FALLIDA; publicación con `fs.reemplazar` y `sincronizarDirectorio(dir)`. C: código; destino/datos. D: constructor del record; escribir-forzar-reemplazar-sincronizar. E: `resolver`; `tratar`. F: `IOException`. G: `FALLIDA YA_EN_HOLD`. H: mismo patrón durable que la cola. I: `F5-ORD-01`. J: «¿Por qué reemplazar?» Un resultado previo ilegible no debe bloquear para siempre (aunque `tratar` lo detecta antes y lanza).

---

# 6. `Integracion.java`

**Dónde vive:** `integracion/Integracion.java`. **Por qué:** un **único hilo** (`smtp-integracion`) atiende por turnos órdenes, contenido, políticas, entrega local (F6) e ingesta, con reintento propio por canal (D-SMTP-F5-04). **Quién lo llama:** `Principal.main` (construcción línea 119, `iniciar` línea 145, `close` en el *hook* `smtp-parada`), pruebas (`ciclo`, `contenidoDe`). **A quién llama:** `ClienteIncideSec`, `Ordenes.tratar`, `PoliticasRemotas.tratar`, `Outbox.pendientes/confirmar/descartar`, el `Paso` de entrega (`EntregaMaildir.ejecutar`), `ColaDurable.leer/contenido`, `ExtractorContenido.extraer`. **Datos:** respuestas JSON del backend; lotes de eventos. **Controles:** nunca lanza fuera de `ciclo`; registra solo la clase de la excepción y el código HTTP (nunca clave, cuerpo ni direcciones); contenido solo de mensajes de esta cola con destinatario coincidente y SHA-256 verificado.

## 6.0 La clase `public final class Integracion implements AutoCloseable` (36–414)
A: final; `ESPERA_MAXIMA_MS = 300 000`; campos `cliente`, `cola`, `outbox`, `politicas`, `ordenes`, `entrega`, `evaluaciones` (F8; `null` sin evaluación obligatoria), `intervaloMs`, `fallos` y `proximo` (`EnumMap<Canal,…>`), `activa` (`volatile`), `hilo`. B: trabajador de integración. C–F: ver métodos. G: `new Integracion(cliente, cola, outbox, remotas, ordenes, maildir::ejecutar, 10_000)`. H: la recepción SMTP nunca espera a este hilo; un solo hilo evita carreras entre RETENER y la entrega del mismo mensaje. I: `F5-*`, `F6-*`. J: «¿Qué pasa con el estado de reintento al reiniciar?» Vive en memoria y se pierde: se reintenta enseguida (H-F5-02); no pierde datos.

## 6.1 `public interface Paso { void ejecutar() throws IOException; }` (42–45, `@FunctionalInterface`)
A: interfaz pública funcional con un método abstracto. B: paso local opcional por vuelta (F6). C: ninguno. D: lo implementa `EntregaMaildir::ejecutar`. E: `ciclo`. F: `IOException`/`RuntimeException` → backoff del canal ENTREGA. G: `entrega = maildir::ejecutar` en `Principal`. H: `integracion` no depende de `entrega`. I: `F6-*` (directo). J: «¿Por qué una interfaz?» Para no acoplar paquetes.

## 6.2 `enum Canal { ORDENES, VEREDICTOS, CONTENIDO, POLITICAS, INGESTA, EVALUACION, ENTREGA }` (47–49)
> **Historial (`767a315`):** de 5 a 7 valores; `VEREDICTOS` y `EVALUACION` son de F8.
A: enum de paquete. B: claves de `fallos`/`proximo` y del registro. C–D: 7 valores (`VEREDICTOS`: aplicar los veredictos de las dos IA; `EVALUACION`: enviar a IncideSec la entrada de cada mensaje pendiente). E: `ciclo`, `canal`. F: no aplica. G: «canal INGESTA fallo (ConnectException)». H: un canal = un reintento independiente. I: `F5-OUT-02`. J: «¿El orden del enum importa?» No; el orden lo fija `ciclo`.

## 6.3 `private interface Tarea { Long ejecutar() throws IOException, InterruptedException, Fallo; }` (108–112, `@FunctionalInterface`)
A: interfaz privada funcional. B: trabajo de un canal. C: ninguno. D: devuelve segundos de `Retry-After` o `null` (en el código siempre `null`; los `Retry-After` viajan en `Fallo`). E: `canal`. F: las tres excepciones. G: `this::ingesta`. H: permite pasar los canales como referencias a método. I: indirecta. J: «¿Se usa el `Long` devuelto?» No; es un valor reservado.

## 6.4 `static final class Fallo extends Exception` y `Fallo(String motivo, Long reintentarTras)` (115–123)
A: clase anidada de paquete y su constructor. B: respuesta HTTP que obliga a esperar (no es error de transporte). C: motivo `HTTP_<código>` y segundos. D: `super(motivo)`. E: creada por `fallo(Respuesta)`; capturada en `canal`. F: no aplica. G: `HTTP_503` con `Retry-After: 30`. H: distinguir «el servidor dijo que esperes» de «no hubo red». I: `F5-OUT-02`. J: «¿Se registra el cuerpo?» No, solo el código.

## 6.5 `public Integracion(ClienteIncideSec cliente, ColaDurable cola, Outbox outbox, PoliticasRemotas politicas, Ordenes ordenes, Paso entrega, long intervaloMs)` (63–69) y el constructor con `Evaluaciones` (70–80)
> **Historial (`767a315`):** el de 7 parámetros pasa a delegar en uno nuevo de 8 con `Evaluaciones evaluaciones` antes de `intervaloMs` (`this(…, entrega, null, intervaloMs)`). Compatible hacia atrás: F5–F7 y sus pruebas siguen usando el de 7 (sin evaluación).
A: constructores públicos. B: inyectar dependencias (todas pueden ser `null` salvo `cola`; con `evaluaciones ≠ null` se activan los canales de F8). C: ver firma. D: asignaciones. E: `Principal.main`, pruebas. F: no lanza. G: solo entrega local: `cliente = null`, `entrega ≠ null`. H: inyección explícita = probable con dobles. I: todas. J: «¿Puede no tener cliente?» Sí, en F6 sin IncideSec.

## 6.6 `public synchronized void iniciar()` (74–85)
A: público, sincronizado. B: arrancar el hilo. C: ninguno. D: hilo de plataforma `smtp-integracion`, *daemon*; bucle mientras `activa`: `ciclo()` y `Thread.sleep(intervaloMs)`; interrupción → termina. E: `Principal.main` (línea 145). F: no lanza. G: vuelta cada 10 s por defecto. H: *daemon* para no impedir la salida de la JVM; la consistencia no depende del apagado. I: arranque del JAR (doc 18 §7, humo). J: «¿Qué pasa si `ciclo` lanza?» No lanza: `canal` captura todo.

## 6.7 `public void ciclo()` (88–106)
- **A.** Público; nunca lanza.
- **B.** Una vuelta por los canales que toca.
- **C.** Ninguno.
- **D.** Orden: 1) con clave ORDENES: ORDENES, **VEREDICTOS (solo si `evaluaciones ≠ null`)** y CONTENIDO; 2) con clave POLITICAS y `politicas ≠ null`: POLITICAS; 3) con `entrega ≠ null`: ENTREGA; 4) con clave INGESTA: INGESTA y, **tras ella, EVALUACION (solo si `evaluaciones ≠ null`)**.
- **E.** El hilo de `iniciar`; pruebas.
- **F.** No lanza.
- **G.** `F5-OUT-02`: segunda llamada inmediata no vuelve a llamar (backoff).
- **H.** Primero lo que cambia el estado (órdenes y veredictos), luego la entrega, al final los eventos que lo reflejan: así un RETENER o un veredicto BLOQUEAR llegan antes de entregar y la ingesta informa el estado más reciente. `EVALUACION` va **después** de `INGESTA` porque el backend decide cuando ya existe la señal FILTRADO del mensaje (comentario del código); enviar la entrada antes de que IncideSec conozca el mensaje no tendría sentido.
- **I.** `F5-OUT-*`, `F5-POL-04`, `F5-ORD-02`, `F8-EVA-04` (el ciclo completo con backend simulado). **J.** «¿Por qué no hilos por canal?» Carreras entre RETENER y entrega. «¿Cada canal reintenta aparte?» Sí: un fallo en `EVALUACION` no frena la entrega de lo que ya se aprobó.

## 6.8 `private void canal(Canal c, Tarea t)` (125–149)
- **A.** Privado. **B.** Ejecutar un canal con reintento propio.
- **C.** Canal y tarea.
- **D.** 1) si `proximo[c] > ahora` → sale; 2) `t.ejecutar()`; éxito → borra `fallos[c]` y `proximo[c]`; 3) `InterruptedException` → reinterrumpe y `activa=false`; 4) `Fallo`, `IOException` o `RuntimeException` → `n = ++fallos[c]`; `espera = min(300 000, intervalo·2^min(n,16))`; dispersión `espera/2 + rand(0..espera/2)`; con `Retry-After` → `max(espera, min(300 000, s·1000))`; `proximo[c] = ahora + espera`; aviso con la clase (y el motivo si es `Fallo`).
- **E.** `ciclo`. **F.** No lanza.
- **G.** Backend caído en `127.0.0.1:9` → «canal INGESTA fallo (ConnectException); reintento en 1 s … 3 s» (humo del JAR, doc 18 §7).
- **H.** Dispersión para no sincronizar reintentos; tope de 5 min.
- **I.** `F5-OUT-02`. **J.** «¿Un error de programación en un canal detiene los demás?» No; se trata como fallo de ese canal.

## 6.9 `private static Fallo fallo(Respuesta r)` (151–153)
A: privado estático. B: convertir una respuesta no exitosa en `Fallo`. C: respuesta. D: `HTTP_<estado>` y `Retry-After`. E: canales. F: no lanza. G: 429 → `HTTP_429`. H: un único formato de motivo. I: `F5-OUT-02`. J: «¿Por qué no se registra el JSON del error?» Puede contener datos.

## 6.10 `private Long ordenes()` (157–179)
- **A.** Privado; `IOException`, `InterruptedException`, `Fallo`.
- **B.** Canal ORDENES.
- **D.** 1) `GET /ordenes` (ORDENES); no éxito → `Fallo`; 2) por cada elemento objeto de `ordenes`: `Ordenes.tratar`; vacío → siguiente; 3) `POST /ordenes/<id>/resultado` con `comoJson()`; 409 → aviso «ya la tiene cerrada», sin repetir; otro no éxito → `Fallo` (la vuelta siguiente reconfirma sin reejecutar).
- **E.** `ciclo`. **F.** Las tres excepciones (capturadas por `canal`).
- **G.** `F5-ORD-02`: GET devuelve LIBERAR, POST responde 409 → el mensaje queda LIBERADO y la orden no se reejecuta en la segunda vuelta.
- **H.** El backend vuelve a entregar las órdenes `EN_PROCESO` de esta credencial (`OrdenCorreoRepositorio`, consulta con `estado = 'EN_PROCESO' AND tomada_por_credencial = ?`), así que una confirmación perdida se reintenta.
- **I.** `F5-ORD-02`. **J.** «¿Qué pasa con una orden sin UUID?» Se ignora; en el backend quedaría EN_PROCESO hasta su alerta de «atascada».

## 6.11 `private Long contenido()` (181–200)
A: privado; mismas excepciones. B: canal CONTENIDO (bajo demanda). D: `GET /ordenes/contenido`; por solicitud con `id` UUID: `POST /ordenes/contenido/<id>` con `contenidoDe(s)`; 404 o 409 (caducada/cerrada) no son fallo; otro no éxito → `Fallo`. E: `ciclo`. F: ídem. G: solicitud caducada → 404 ignorado. H: el backend guarda el contenido solo en memoria (expira a los 90 s/5 min); no se reintenta lo caducado. I: `F5-ORD-02` (lista vacía); `F5-CON-01` (directo). J: «¿Se guarda el contenido en PostgreSQL?» No.

## 6.12 `public Map<String,Object> contenidoDe(Map<String,Object> s)` (203–249)
- **A.** Público; `IOException`.
- **B.** Respuesta a una solicitud de contenido (`ResultadoContenidoRequest`).
- **C.** Solicitud `{id, smtpQueueId, destinatario}`.
- **D.** 1) cola válida → `cola.leer`; si no, vacío → `COLA_NO_ENCONTRADA`; 2) destinatario indicado ausente → `MENSAJE_DISTINTO`; 3) `cola.contenido(q)` debe ser archivo regular del tamaño registrado o `CONTENIDO_NO_DISPONIBLE`; 4) leer y comparar SHA-256 → `INTEGRIDAD_FALLIDA`; 5) `ExtractorContenido.extraer`; mapa `contenido` con `cabeceras`, `texto`, `html`, `urls`, `adjuntos` (`nombre`, `tipo`, `tamano`), `truncado`; `estado=LISTO`, `codigo=LISTO`.
- **E.** `contenido()`, pruebas. **F.** `IOException` de lectura.
- **G.** Original con un bit cambiado → `INTEGRIDAD_FALLIDA` (`F5-CON-01`).
- **H.** Solo mensajes de **esta** cola; la organización la garantiza el backend con la clave. Se verifica la huella antes de mostrar para no presentar como evidencia un archivo alterado.
- **I.** `F5-CON-01`. **J.** «¿Se abren los enlaces?» No; se listan como texto.

## 6.13 `private Long politicas()` (251–279)
A: privado. B: canal POLITICAS. D: `GET /politicas`; por despliegue objeto: `PoliticasRemotas.tratar` (`IOException` = sin id → se ignora); `POST /politicas/<id>/resultado`; 409 → aviso; no éxito → `Fallo`; si se envió CONFIRMADO y el cuerpo del 200 trae `estado ≠ CONFIRMADO` → `SEVERE` «IncideSec no registro como CONFIRMADO…» (mitigación de NUEVO-11). E: `ciclo`. F: ídem. G: `F5-POL-04`: resultado `CONFIRMADO` con `hashAplicado`. H: el backend reenvía los despliegues `EN_PROCESO` (`PoliticaCorreoRepositorio.pendientesDeFuente`). I: `F5-POL-04`. J: «¿Qué pasa si el backend registra HASH_DISTINTO con 200?» Se registra como grave; no se repite en bucle.

## 6.14 `private Long ingesta()` (281–288) y `private void enviarLote(List<Outbox.Pendiente> unidades, boolean partirSiFalla)` (290–339)
- **A.** Privados; mismas excepciones.
- **B.** Enviar los eventos pendientes; aislar la unidad que el backend no acepta.
- **C.** Unidades y si se puede partir.
- **D.** `ingesta`: `outbox.pendientes(100)`; vacío → nada; si no, `enviarLote(…, true)`. `enviarLote`: 1) aplana eventos y recuerda su unidad; 2) `idempotenciaClave = "isc-" + SHA-256(marcadores unidos por \n)[0..40]`; 3) `POST ""` (INGESTA); 4) 400/413 con varias unidades y permiso → `enviarLote([u], false)` por unidad; 5) 400 con una unidad → `descartar(u, "HTTP_400")`; 6) no éxito → `Fallo`; 7) por cada `resultados[i]` con `resultado=RECHAZADA` → marca su unidad con el motivo; 8) unidades rechazadas → `descartar`; resto → `confirmar` (REGISTRADA o DUPLICADA); registro con el número de eventos.
- **E.** `ciclo`. **F.** Ídem.
- **G.** Dos unidades, el lote da 400 y cada unidad sola da RECHAZADA → 3 POST y 2 descartes (`F5-OUT-03`).
- **H.** La misma composición produce la misma clave: un reintento del mismo lote devuelve el resultado guardado por el backend.
- **I.** `F5-OUT-01` a `04`, `F6-OUT-01`.
- **J.** «¿Y si el 200 no trae `resultados`?» Todas las unidades se confirman como registradas; se confía en el contrato del backend (POR_VERIFICAR frente al backend real). «¿Y un 413 de una sola unidad?» Es `Fallo` y se reintenta; con ≤ 100 eventos y `motivoTecnico` ≤ 2000 el lote queda muy por debajo de 2 MiB.

## 6.15 `static String sha256(byte[] b)` (341–347) y `public synchronized void close()` (349–355)
A: paquete estático; público sincronizado. B: huella hexadecimal; parar el hilo. C: octetos; ninguno. D: `MessageDigest`; `activa=false` e `interrupt()`. E: `contenidoDe`, `enviarLote`; *hook* `smtp-parada`. F: `IllegalStateException` imposible; no lanza. G: `close()` en SIGTERM. H: el *hook* solo interrumpe; ninguna garantía depende de él. I: `F5-CON-01`; parada (paso 10 de `validar-f5-f7-ubuntu.sh`, PENDIENTE). J: «¿Espera a que termine la vuelta?» No; lo interrumpido se reconcilia al arrancar.

---

## 6.16 `private Long veredictos()` (195–217) — **nuevo en `767a315` (F8)**
- **A.** Privado; `IOException`, `InterruptedException`, `Fallo`. Canal `VEREDICTOS`; solo corre con clave ORDENES y `evaluaciones ≠ null`.
- **B.** Traer los veredictos de las dos IA que IncideSec tiene listos para esta fuente, aplicarlos a la cola y confirmar el resultado.
- **C.** Ninguno.
- **D, bloque a bloque.**
  1. `GET /ordenes/veredictos` (ámbito ORDENES); no éxito → `Fallo` (backoff del canal).
  2. `Json.lista(Json.objeto(r.cuerpo(), "veredictos").getOrDefault("veredictos", List.of()), "veredictos")`: la lista de veredictos del cuerpo `{veredictos: [...]}`; ausente → vacía.
  3. Por cada elemento: si no es un objeto → se ignora; `Evaluaciones.aplicar(v)`. Si devuelve vacío (id no válido) → siguiente: no hay a quién informar.
  4. `POST /ordenes/veredictos/<id>/resultado` con `{estado, codigo}` (ámbito ORDENES). `409` → aviso «IncideSec ya lo tiene cerrado (409); no se repite»; otro no éxito → `Fallo`: la vuelta siguiente vuelve a recibir el veredicto, `aplicar` devuelve el resultado **guardado** (sin reaplicar) y reintenta la confirmación.
- **E.** `ciclo`. **F.** Las tres excepciones (capturadas por `canal`); `IOException` de `Evaluaciones.aplicar` (p. ej. «resultado de veredicto ilegible» o un estado corrupto en `cola.leer`).
- **G.** `F8-EVA-04`: el GET devuelve un `BLOQUEAR/PHISHING` y el POST responde 200: el mensaje pasa a `BLOQUEADO` y el cuerpo confirmado es `{"codigo":"APLICADO","estado":"APLICADO"}`; en la vuelta siguiente no se reenvía nada.
- **H.** Mismo patrón que `ordenes()`: aplicar → guardar → confirmar. Una consecuencia: un veredicto cuyo `aplicar` lance `IOException` siempre (archivo guardado ilegible) se vuelve a traer en cada vuelta y **frena a los veredictos que vienen detrás en la misma lista** (H-F8-05).
- **I.** `F8-EVA-04` (con backend SIMULADO; el contrato real contra Spring Boot no se probó en Windows: ver `23_F8_VALIDACION_REAL.md`).
- **J.** «¿Y si IncideSec devuelve dos veredictos para el mismo mensaje?» El segundo encuentra el mensaje fuera de `PENDIENTE_EVALUACION` y responde `ESTADO_NO_EVALUABLE` (salvo que sea el mismo id): el primero manda. «¿Se puede abrir el veredicto con un id repetido?» `aplicar` devuelve lo guardado.

## 6.17 `private Long evaluacion()` (219–237) — **nuevo en `767a315` (F8)**
- **A.** Privado; las tres excepciones. Canal `EVALUACION`; solo con clave INGESTA y `evaluaciones ≠ null`, **después** de `ingesta()`.
- **B.** Enviar a IncideSec, por cada mensaje en `PENDIENTE_EVALUACION` cuya entrada aún no confirmó, la entrada mínima para las dos IA.
- **C.** Ninguno.
- **D, bloque a bloque.**
  1. `for (String id : evaluaciones.pendientesDeEnvio(20))`: como mucho 20 por vuelta.
  2. `evaluaciones.entrada(id)` vacío (original ausente, huella distinta o acción de política desconocida) → `continue`: no se envía y el mensaje sigue **sin entregarse**.
  3. `POST /evaluaciones` (ámbito **INGESTA**) con la entrada. Éxito (202, o 200 si ya la tenía) → `evaluaciones.enviada(id, "REGISTRADA")` crea el marcador `evaluaciones/<id>`.
  4. `409` o `400` → no cambiará al reintentar: `LOG.severe("evaluacion <id>: IncideSec la rechazo (HTTP_<n>); queda sin entregar")` y `enviada(id, "HTTP_<n>")` (se marca como enviada para no insistir); **el mensaje se queda en `PENDIENTE_EVALUACION` sin entregar** y «se revisa a mano».
  5. Cualquier otro no éxito → `Fallo` (backoff del canal; el marcador no se crea y se reintenta).
- **E.** `ciclo`. **F.** Las tres excepciones. **G.** `F8-EVA-04`: un `POST /api/ingesta/correo/evaluaciones` por mensaje y, en la segunda vuelta, ninguno más.
- **H.** El marcador `evaluaciones/<id>` es el «ya enviado»; sin él, cada vuelta reenviaría. Ruta `/evaluaciones` con la clave INGESTA (no ORDENES): las órdenes salen de IncideSec, la entrada del mensaje sale del colector.
- **I.** `F8-EVA-04`. No hay prueba del 400/409, de la caída del POST a mitad ni de más de 20 pendientes.
- **J.** «¿Qué pasa con un mensaje cuya entrada nunca puede construirse?» Queda en `PENDIENTE_EVALUACION` para siempre y, si hay 20 así, ocupa la ventana de `pendientesDeEnvio(20)` y **hace esperar a los demás** (H-F8-02). «¿Se pierde el correo?» No: sigue en `mensajes/` como evidencia; simplemente no se entrega.

# 7. `analisis/ExtractorContenido.java`

**Dónde vive:** `smtp/src/main/java/com/incidesec/smtp/analisis/ExtractorContenido.java` (en `analisis` porque reutiliza los analizadores MIME de `AnalizadorMensaje`, a los que F5 quitó el `private`: `Acumulado`, `partesMultipart`, `decodificar`). **Por qué:** construir el `ContenidoMensaje` del backend para la consulta bajo demanda, solo como texto. **Quién lo llama:** `Integracion.contenidoDe` (línea 229). **A quién llama:** `AnalizadorMensaje.separar`, `palabrasCodificadas`, `tipo`, `parametros`, `partesMultipart`, `nombreArchivo`, `decodificar`, `MAX_PARTES`, `MAX_PROFUNDIDAD`, `MAX_BOUNDARY`. **Datos:** el original de la cola (≤ `maxOctetosMensaje`). **Controles:** cabeceras en **lista blanca** (`from, to, cc, reply-to, subject, date, message-id`; sin `Received` ni las de autenticación), controles y caracteres de formato (`\p{Cntrl}\p{Cf}\p{Zl}\p{Zp}` salvo `\n` y `\t`) eliminados, topes `MAX_TEXTO = 200 000`, `MAX_HTML = 400 000`, `MAX_URLS = 200`, `MAX_ADJUNTOS = 50`, cabecera ≤ 2000; URLs con `https?://` hasta 1990 caracteres, **nunca se abren**; adjuntos descritos, nunca copiados.

## 7.0 La clase `public final class ExtractorContenido` (20–143)
A: final, sin estado; constantes citadas y `URL`, `CONTROL` (privados). B: extracción de solo lectura. C–F: ver métodos. G: ver `F5-CON-01`. H: `truncado=true` si algo se recorta (el usuario sabe que no ve todo). I: `F5-CON-01`. J: «¿El HTML se interpreta?» No; viaja como texto y el frontend decide cómo mostrarlo.

## 7.1 `public record Adjunto(String nombre, String tipo, long tamano)` (31–32) y `public record Contenido(Map<String,String> cabeceras, String texto, String html, List<String> urls, List<Adjunto> adjuntos, boolean truncado)` (34–36)
A: records públicos sin métodos explícitos. B: forma de salida. C: ver componentes. D: implícitos. E: `extraer`, `Integracion.contenidoDe`. F: no aplica. G: `Adjunto("informe.pdf","application/octet-stream",3)`. H: inmutables (`List.copyOf` en `extraer`). I: `F5-CON-01`. J: «¿Por qué el tamaño y no el contenido?» El adjunto no debe salir de la cola.

## 7.2 `private static final class Estado` (38–45)
A: clase privada con constructor implícito. B: acumulador mutable de una extracción. C: no aplica. D: `a` (`Acumulado` nuevo, para reutilizar contadores e indicadores), `texto`, `html`, `urls` (`LinkedHashSet`, sin duplicados), `adjuntos`, `truncado`. E: `extraer`, `recorrer`, `anexar`, `urls`. F: no aplica. G: interno. H: un estado por llamada = sin estado compartido entre hilos. I: `F5-CON-01`. J: «¿Se usan los indicadores de `a`?» No para decidir; solo como parte de las llamadas reutilizadas.

## 7.3 `private ExtractorContenido()` (47–48)
A–J común con las utilidades: constructor privado, impide instancias; ninguna prueba lo llama; «¿por qué?» clase de métodos estáticos.

## 7.4 `public static Contenido extraer(byte[] m)` (50–68)
- **A.** Público estático. **B.** Extraer el contenido de un mensaje.
- **C.** Octetos del original (ya verificado por SHA-256 en `contenidoDe`).
- **D.** 1) `Estado`; 2) `separar(m, 0, length)`; 3) por cabecera de la lista blanca presente: `palabrasCodificadas` → quitar controles (`CONTROL` → espacio) y saltos → recorte a 2000 (`truncado`); 4) `recorrer(raiz, 0)`; 5) `Contenido` con copias inmutables.
- **E.** `Integracion.contenidoDe`. **F.** No lanza por el contenido (los analizadores marcan y siguen).
- **G.** `Subject: prueba` → `subject=prueba`; `Received` ausente (`F5-CON-01`).
- **H.** Decodificar RFC 2047 en las cabeceras para mostrar el texto real; quitar caracteres de formato evita trucos de dirección (RLO) en la interfaz.
- **I.** `F5-CON-01`. **J.** «¿Por qué no mostrar `Received`?» Lleva IP y nombres de equipos (dato personal) y no ayuda a decidir.

## 7.5 `private static void recorrer(byte[] m, AnalizadorMensaje.Seccion s, int profundidad, Estado e)` (70–112)
- **A.** Privado estático, recursivo. **B.** Recorrer partes MIME.
- **C.** Mensaje, sección, profundidad, estado.
- **D.** 1) `partes++ ≥ MAX_PARTES` o `profundidad > MAX_PROFUNDIDAD` → `truncado` y sale; 2) `multipart/*`: boundary válido (no vacío y ≤ 70) o `truncado`; por rango de `partesMultipart` → `recorrer(separar(r), p+1)`; 3) hoja: nombre con `nombreArchivo(disp, tipo, a)`; decodifica según `Content-Transfer-Encoding`; es adjunto si `attachment`, si tiene nombre o si no es `text/*`; adjunto → descripción (nombre saneado de controles, ≤ 255; tipo ≤ 120; tamaño decodificado) si caben, si no `truncado`; texto → `new String(datos, juego(charset))`, `urls`, y `anexar` a `html` (`text/html`) o a `texto`.
- **E.** `extraer` y él mismo. **F.** No lanza.
- **G.** `multipart/alternative` con `text/plain` y `text/html` → `texto` y `html` (`F5-CON-01`).
- **H.** `message/rfc822` no se recorre por dentro aquí: al no ser `text/*` se describe como adjunto (el análisis de seguridad sí lo recorre, `08_ANALISIS.md` §4).
- **I.** `F5-CON-01`. **J.** «¿Un `text/plain` con nombre es texto o adjunto?» Adjunto: tener nombre lo hace adjunto.

## 7.6 `private static StringBuilder anexar(StringBuilder actual, String t, int max, Estado e)` (114–123), `private static void urls(String t, Estado e)` (125–134), `private static Charset juego(String nombre)` (136–142) — A–J común
A: privados estáticos. B: añadir texto con tope y sin controles; recoger URLs con tope; elegir el juego de caracteres. C: acumulador/texto/tope; texto; nombre de charset. D: `anexar`: nueva línea entre partes, CR LF → LF, quita controles, recorta a lo que cabe (`truncado`). `urls`: `URL.matcher` hasta 200 (`truncado` al pasar). `juego`: `null` → US-ASCII; desconocido o inválido (`IllegalArgumentException`) → ISO-8859-1 (octeto a octeto, nunca falla). E: `recorrer`. F: no lanzan. G: `https://banco.example/login` en `urls` (`F5-CON-01`). H: mostrar algo legible antes que fallar con un charset raro. I: `F5-CON-01`. J: «¿Se deduplican URLs?» Sí (`LinkedHashSet`, conserva el orden).

---

# 8. Hallazgos de este documento

| Id | Severidad | Evidencia | Descripción | Estado |
|---|---|---|---|---|
| H-DOC-F5F7-03 | MEDIA (disponibilidad) | `ClienteIncideSec.enviar` (144–181) | El `timeout` de `HttpRequest` cubría hasta la respuesta; la lectura del cuerpo no estaba acotada. Un servidor que goteaba el cuerpo bloqueaba el hilo único | **CORREGIDO en `08c129c`** (`sendAsync` + `get(2 × timeout)` + cierre del flujo); prueba `REV2-04` |
| H-DOC-F5F7-04 | BAJA (estrictitud) | `Json.cadena` (130–140) | `Integer.parseInt(…,16)` aceptaba `+`/`-`: `\u-001`, `\u+041`; sustitutos sueltos admitidos | **CORREGIDO en `08c129c`** lo del signo (`REV2-05`); sustitutos sueltos: registrado |
| H-DOC-F5F7-09 | BAJA (crecimiento) | `Outbox.pendientes`, `confirmar` | Marcadores de `outbox/enviados/` y rechazos confirmados nunca se purgan; cada vuelta lee todos los estados | Registrado |
| H-DOC-F5F7-12 | INFORMATIVO | `ClienteIncideSec.AGENTE` = `IncideSec-SMTP/0.5` | No coincidía con `Principal.VERSION` (`0.7.0-F7`) | **CORREGIDO en `08c129c`**: `AGENTE = "IncideSec-SMTP"` |
| H-F8-02 | BAJA (disponibilidad de la evaluación) | `Evaluaciones.pendientesDeEnvio` (112–132) y `Integracion.evaluacion` (219–237) | `pendientesDeEnvio(20)` devuelve los **primeros** 20 ids sin marcador; un mensaje cuya `entrada()` sale vacía nunca recibe marcador y vuelve a ocupar un lugar en cada vuelta. Con 20 así, los demás no se envían | Registrado (lectura del código); sin prueba |
| H-F8-05 | BAJA | `Integracion.veredictos` (195–217), `Evaluaciones.aplicar` | Una `IOException` al aplicar un veredicto (archivo `veredictos/<id>` ilegible, `cola.leer` con estado corrupto) corta el canal y el mismo veredicto vuelve primero en cada vuelta: los siguientes de la lista no se aplican hasta intervenir | Registrado (lectura del código); sin prueba |

Los hallazgos de F5 ya registrados por el coordinador (H-F5-01 a 04) están en `../18_IMPLEMENTACION_F5_INTEGRACION.md` §8 y no se repiten.

# 9. Cómo explicarlo en voz alta (≈ 1 minuto)

«El paquete de integración tiene seis piezas. `Json` lee y escribe JSON de forma estricta porque la respuesta del backend es una frontera de confianza. `ClienteIncideSec` es el único que hace HTTP: solo HTTPS, o HTTP hacia 127.0.0.1, sin redirecciones, con una clave por ámbito sacada del entorno y respuestas de un mega como máximo. `Outbox` no guarda eventos: los calcula del estado de cada mensaje aceptado y solo anota lo que IncideSec confirmó; así un corte tras el 250 no pierde nada. `PoliticasRemotas` comprueba la huella de cada despliegue, lo traduce y, si no sabe evaluar una condición, lo informa como fallido en vez de ignorarla. `Ordenes` libera o retiene con comparar y cambiar y guarda el resultado antes de confirmarlo. `Integracion` reparte el trabajo en un solo hilo con reintentos crecientes por canal. En F8 añade dos canales: uno envía a IncideSec la entrada mínima de cada mensaje pendiente y otro trae los veredictos de las dos IA y los aplica; hasta que llega un veredicto, nada se entrega. Y desde la revisión, ninguna petición HTTP puede retener el hilo más de dos veces su tiempo máximo.»

# 10. Preguntas difíciles

1. **¿Qué impide que una orden de otra organización libere un correo tuyo?** La clave ORDENES identifica fuente y organización en el backend; aquí, además, la orden debe nombrar un id de **esta** cola y un destinatario que coincida.
2. **Si el backend responde 200 pero pierdes la respuesta, ¿duplicas el evento?** Se reenvía con la misma `idempotenciaClave` y la misma identidad de evento; el backend lo cuenta como DUPLICADA.
3. **¿Por qué `simbolos` con `ISC_*` se acepta y con `BAYES_SPAM` no?** Los `ISC_*` son indicadores propios que sabemos evaluar; los de Rspamd no existen en este servidor.
4. **¿Qué pasa si el hilo de integración se cuelga?** La recepción sigue y nada se pierde (todo es durable). Con el cuerpo HTTP acotado desde `08c129c` (2 × timeout), un servidor lento ya no lo cuelga; un `Paso` de entrega que no termine sí lo haría (no hay prueba de eso).
6. **¿Qué impide que una IA «libere» spam?** `Evaluaciones.resolver` solo mapea `ENTREGAR`+`LEGITIMO` a la entrega, y `BLOQUEADO` no se libera por orden (`NO_LIBERABLE`); un veredicto incoherente (`ENTREGAR` con `PHISHING`) se rechaza con `VEREDICTO_INVALIDO`.
7. **Si el backend cae durante F8, ¿qué se entrega?** Nada nuevo: todo lo aceptado queda en `PENDIENTE_EVALUACION` (fallo cerrado); los canales reintentan con backoff.
5. **¿El contenido bajo demanda puede mostrar un archivo manipulado?** No: si su SHA-256 no coincide con el aceptado, se responde `INTEGRIDAD_FALLIDA`.

**Errores a evitar:** decir que hay integración probada con el backend real (solo simulado); decir «exactamente una vez»; decir que la puntuación ISC es la de Rspamd; decir que el timeout de `HttpRequest` acota toda la petición (el tope total es el `2 × timeout` de `enviar`).
