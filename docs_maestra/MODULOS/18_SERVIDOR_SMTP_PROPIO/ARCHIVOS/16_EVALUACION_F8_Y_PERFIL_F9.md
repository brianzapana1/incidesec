# F8 y F9 — `integracion/Evaluaciones`, perfil público y guiones de validación real

> **Estado (2026-11-25/26): IMPLEMENTADO y PROBADO EN WINDOWS con un backend SIMULADO (`PruebasF8`: `F8-EVA-01` a `05` y `F9-PUB-01`). NO VALIDADO contra el backend real ni en Ubuntu: `validar-f8-real.sh` NO SE HA EJECUTADO.** F9 (perfil público) está **IMPLEMENTADO como configuración y guardas**, sin apertura real de un socket público: el piloto con `mayecy.com` es **NO-GO** hasta cumplir `../24_F9_PILOTO_MAYECY_RUNBOOK.md`. Código leído con `git show 8f3c21a:<ruta>` y el árbol de trabajo (que coincide con `HEAD` para `smtp/`); **el documentador no ejecutó ninguna prueba ni ningún guion**. Diseño y contrato: `../22_F8_DECISION_PREENTREGA_DOS_IA.md`; validación real prevista: `../23_F8_VALIDACION_REAL.md` (no se repiten).

**Commits que explican este archivo:** `2709d22` (presupuesto DNS y `keytool -storepass:env`; se documenta en `12_AUTENTICACION.md` §1.6/§5.2), `767a315` (F8: estados, `Evaluaciones`, canales, órdenes, opciones, cableado), `fbdeafd` (guiones `escenarios_f8.py` y `validar-f8-real.sh`) y `8f3c21a` (F9: `escucha`, `dominiosPiloto`, `exigirPerfilPublico`).

| Archivo | Líneas | Contenido explícito |
|---|---:|---|
| `integracion/Evaluaciones.java` | 309 | **nuevo.** clase, record `Resultado` (+`comoJson`), clase anónima de `obligatoria` (2 métodos) y 12 métodos propios (15 en total con los anteriores), más constantes. A–J en §2 |
| `scripts/validar-f8-real.sh` | 191 | **nuevo.** guion Bash de validación F8 real en Ubuntu (10 pasos). Comando a comando en §5 |
| `scripts/escenarios_f8.py` | 63 | **nuevo.** seis mensajes SINTÉTICOS por SMTP en loopback. Comando a comando en §4 |
| `test/.../PruebasF8.java` | 198 | **nuevo.** 6 pruebas (§7) |
| Cambios en otros archivos | — | `EstadoMensaje`, `Metadatos` (`07_COLA.md` §7.12); `Ordenes`, `Integracion` (`10_INTEGRACION.md` §5.4, §6.2, §6.5, §6.7, §6.16, §6.17); `Opciones`, `Principal`, `Configuracion` (`01_ARRANQUE.md` §1.0c, §1.4a, §3, §4); `ServidorSmtp` (`02_RED.md` §1.2). Resumen en §3 |

**Implícitos (fuera del recuento):** accesores, `equals`, `hashCode`, `toString` y constructor canónico de `Evaluaciones.Resultado`. `javap -p` sobre `smtp/target/classes` (compilado el 2026-11-25 23:09, **después** de la última edición de `Evaluaciones.java` a las 22:56) lista `Evaluaciones`, `Evaluaciones$1` (clase anónima de `obligatoria`) y `Evaluaciones$Resultado`.

---

# 1. Conceptos de F8 y F9

## 1.1 Qué cambia respecto de F7

Hasta F7 la política local (o la de IncideSec) decidía ENTREGAR / ADVERTIR / RETENER y el mensaje pasaba a `PENDIENTE_ENTREGA` o `RETENIDO`. Con **`--evaluacion-obligatoria`** (F8) toda aceptación pasa por las **dos IA de IncideSec** (clasificador TF-IDF + LinearSVC y Nexo con Qwen local; decide **código determinista** del backend, no un modelo) **después** del `250` (**desde 2026-11-28, D-IA-ARQ-01, el backend decide solo con IA 1 y Nexo solo explica**; este archivo y los demás de `ARCHIVOS/` describen el código de `smtp/`, que no cambió: sus menciones a «las dos IA» son del contrato v1, ver `22_F8_DECISION_PREENTREGA_DOS_IA.md` §11). Mientras no haya veredicto, el mensaje espera en `PENDIENTE_EVALUACION`: **fallo cerrado**.

```mermaid
stateDiagram-v2
    [*] --> PENDIENTE_EVALUACION: 250 durable (obligatoria envuelve la politica)
    PENDIENTE_EVALUACION --> PENDIENTE_ENTREGA: ENTREGAR + LEGITIMO
    PENDIENTE_EVALUACION --> RETENIDO: RETENER_LIBERABLE + LEGITIMO
    PENDIENTE_EVALUACION --> BLOQUEADO: RETENER_NO_LIBERABLE + SPAM
    PENDIENTE_EVALUACION --> BLOQUEADO: BLOQUEAR + PHISHING o MALWARE_INDICIO
    PENDIENTE_ENTREGA --> ENTREGADO: EntregaMaildir
    RETENIDO --> LIBERADO: orden LIBERAR
    LIBERADO --> ENTREGADO: EntregaMaildir
    BLOQUEADO --> [*]: cuarentena (evidencia)
```

> Diagrama escrito a mano a partir del código (`Evaluaciones.resolver`, `Ordenes.resolver`, `EntregaMaildir.ejecutar`); **no se verificó su renderizado**.

## 1.2 Dos canales nuevos en el hilo de integración

| Canal | Ámbito de la clave | Qué hace | Va |
|---|---|---|---|
| `EVALUACION` | INGESTA | `POST /evaluaciones` con la entrada mínima de cada pendiente (≤ 20 por vuelta) | **después** de `INGESTA` (el backend decide cuando ya hay señal FILTRADO) |
| `VEREDICTOS` | ORDENES | `GET /ordenes/veredictos`, aplicar, `POST /ordenes/veredictos/<id>/resultado` | **antes** de `CONTENIDO` y de la entrega (un veredicto cambia el estado) |

## 1.3 Mapa del veredicto (código en `Evaluaciones.resolver`, 257–263)

| `veredicto` | `categoria` exigida | Estado destino |
|---|---|---|
| `ENTREGAR` | `LEGITIMO` | `PENDIENTE_ENTREGA` |
| `RETENER_LIBERABLE` | `LEGITIMO` | `RETENIDO` |
| `RETENER_NO_LIBERABLE` | `SPAM` | `BLOQUEADO` |
| `BLOQUEAR` | `PHISHING` o `MALWARE_INDICIO` | `BLOQUEADO` |
| cualquier otra combinación | — | **ninguno** → `FALLIDO VEREDICTO_INVALIDO` (p. ej. `ENTREGAR` + `PHISHING`) |

## 1.4 F9: perfil público

F9 no añade un protocolo: añade **dos parámetros** (`--escucha`, `--dominios-piloto`) y una **guarda** (`Principal.exigirPerfilPublico`). Por defecto el servidor escucha en 127.0.0.1 y acepta solo dominios reservados. El piloto real (`incidesec.mayecy.com`) y sus condiciones están en el doc 24; aquí solo el código. **GO/NO-GO:** NO-GO hasta ejecutar la validación real F8 y la lista del doc 24.

---

# 2. `Evaluaciones.java` (309 líneas)

**Dónde vive:** `smtp/src/main/java/com/incidesec/smtp/integracion/Evaluaciones.java`. **Por qué:** concentrar en una clase lo que F8 añade en el lado SMTP: envolver el clasificador, construir la entrada mínima para las IA, recordar qué entradas ya confirmó IncideSec y aplicar los veredictos con comparar-y-cambiar. **Quién la usa:** `Principal.main` (`Evaluaciones.obligatoria(...)` en `abrirCola` y `new Evaluaciones(cola)` para `Integracion`), `Integracion.evaluacion` y `Integracion.veredictos`, y `PruebasF8`. **A quién llama:** `ColaDurable` (`identificadores`, `leer`, `contenido`, `cambiarEstado`, `directorio`, `sistemaArchivos`), `ExtractorContenido.extraer`, `Integracion.sha256`, `Ordenes.UUID`, `IdCola.valido`, `SistemaArchivos` (`crear`, `forzar`, `reemplazar`, `sincronizarDirectorio`). **Datos:** `evaluaciones/<id>` (marcador «entrada confirmada», contenido `REGISTRADA` o `HTTP_<n>`) y `veredictos/<uuid>` (resultado guardado `<ESTADO> <CODIGO>`). **Controles:** huella SHA-256 comprobada antes de enviar; UUID de veredicto; `sha256` del veredicto igual al del original; estado de partida único; nada se borra; ningún dato del mensaje en el registro salvo ids.

## 2.0 La clase `public final class Evaluaciones` (43–309)
- **A.** Final; constantes `MAX_TEXTO = 20_000`, `MAX_ASUNTO = 998`, `MAX_URLS = 50`, `MAX_URL = 2048`, `MAX_ADJUNTOS = 50` (de paquete), `ETIQUETA` (`<[^>]*>`), `SHA` (`[0-9a-f]{64}`), `ACCIONES` (`ENTREGAR`, `ADVERTIR`, `RETENER`); campos finales `cola`, `fs`, `enviadas` (`evaluaciones/`), `veredictos` (`veredictos/`).
- **B.** Lado SMTP del contrato v1 de F8. **C–F.** Ver métodos. **G.** `new Evaluaciones(cola)`.
- **H.** Los límites son **los mismos que valida el backend** (`EvaluacionCorreoValidador`: asunto ≤ 998, texto ≤ 20 000, ≤ 50 URL de ≤ 2048, ≤ 50 adjuntos): lo que se corta aquí no se rechaza allá, sino que se marca `truncado = true`.
- **I.** `F8-EVA-01` a `04`. **J.** «¿Quién decide si un mensaje se entrega?» No esta clase: solo **aplica** un veredicto que ya viene decidido; aquí no hay clasificación.

## 2.1 `public record Resultado(String estado, String codigo)` y `Map<String,Object> comoJson()` (55–59)
A: record público; `comoJson` de paquete. B: el cuerpo de `POST /ordenes/veredictos/<id>/resultado`. C: `estado` (`APLICADO` o `FALLIDO`) y `codigo`. D: `Map.of("estado", …, "codigo", …)`. E: `aplicar`, `Integracion.veredictos`. F: `Map.of` lanza con `null` (no ocurre). G: `{"codigo":"APLICADO","estado":"APLICADO"}` (el orden de claves lo decide `Json.escribir`; `F8-EVA-04` mide solo la longitud). H: mismo formato que `Ordenes.Resultado`. I: `F8-EVA-04`. J: «¿Códigos posibles?» `APLICADO`, `VEREDICTO_INVALIDO`, `NO_EN_COLA`, `HASH_DISTINTO`, `ESTADO_NO_EVALUABLE` (los de doc 22 §5.3).

## 2.2 `public Evaluaciones(ColaDurable cola) throws IOException` (66–71)
- **A.** Constructor público; `IOException`. **B.** Preparar los dos directorios de estado de F8.
- **C.** La cola abierta. **D.** 1) guarda `cola`; 2) `fs = cola.sistemaArchivos()` (el mismo sistema de archivos que la cola, real o de prueba); 3) `enviadas = directorio(cola.directorio().resolve("evaluaciones"))`; 4) `veredictos = directorio(… "veredictos")`.
- **E.** `Principal.main` (línea 131) y `PruebasF8`. **F.** `IOException` (enlace simbólico). **G.** `cola/evaluaciones/` y `cola/veredictos/` junto a `estado/` y `ordenes/`.
- **H.** Mismo sistema de archivos que la cola: el `reemplazar` es un renombrado atómico. Solo se crea con evaluación obligatoria.
- **I.** Todas las `F8-EVA-*`. **J.** «¿Hace falta crearlo sin evaluación obligatoria?» No: `Principal` pasa `null` a `Integracion` y no se crea.

## 2.3 `private static Path directorio(Path d) throws IOException` (73–84)
- **A.** Privado estático. **B.** Crear o validar un directorio privado. **C.** La ruta.
- **D.** 1) `Files.isSymbolicLink(d)` → `IOException("<nombre>: enlace simbolico")`; 2) si no existe (sin seguir enlaces) → `Files.createDirectory(d)`; 3) si el sistema de archivos admite la vista `posix` → permisos `rwx------`; 4) devuelve `d`.
- **E.** El constructor (dos veces). **F.** `IOException`. **G.** `evaluaciones/` con modo 0700 en Linux.
- **H.** Igual patrón que `Ordenes` y `PoliticasRemotas`: un enlace llevaría las escrituras fuera de la cola. `createDirectory` (no `createDirectories`) porque el padre es la cola y **ya existe**.
- **I.** Indirecta (todas). En Windows no se puede comprobar el modo 0700 ni el enlace simbólico: **PENDIENTE UBUNTU**. **J.** «¿Y un enlace en el componente padre?» `isSymbolicLink` solo mira el último; el padre lo fija la cola (ya validada).

## 2.4 `public static ColaDurable.Clasificador obligatoria(ColaDurable.Clasificador base)` (89–101) y su clase anónima
- **A.** Público estático; devuelve una clase anónima (`Evaluaciones$1`) con dos métodos `@Override`: `clasificar(Path, Sobre)` y `clasificar(Path, Sobre, String)`.
- **B.** Envolver el clasificador de políticas: todo lo que la política **acepta** queda pendiente de la evaluación de IncideSec.
- **C.** El clasificador base (normalmente `ClasificadorPoliticas`). **D.** Cada método llama al del `base` (con la IP o sin ella) y pasa el resultado por `pendiente(...)` (§2.5).
- **E.** `Principal.abrirCola` (línea 237) y `PruebasF8.cola`. **F.** `IOException` del base. **G.** Política ENTREGAR → `PENDIENTE_EVALUACION` con `decision.accion = ENTREGAR`.
- **H.** Se **conservan los dos métodos**: la cola llama al de tres argumentos (con la IP del cliente) para la autenticación F7; omitir uno dejaría pasar el valor del `default` sin envolver. El patrón decorador deja `ClasificadorPoliticas` intacto.
- **I.** `F8-EVA-01`. **J.** «¿Se rechaza algo diferente?» No: `RECHAZAR` y `DIFERIR` (estado `null`) pasan igual y siguen respondiendo `550` y `451` **antes** del `250`.

## 2.5 `static ColaDurable.Clasificacion pendiente(ColaDurable.Clasificacion c)` (103–107)
- **A.** Estático de paquete. **B.** Convertir lo aceptado en `PENDIENTE_EVALUACION`.
- **C.** Una clasificación (estado, rechazo, atributos). **D.** Si `c.estado()` es `PENDIENTE_ENTREGA` **o** `RETENIDO` → `new Clasificacion(PENDIENTE_EVALUACION, null, c.atributos())` (se conservan los atributos, entre ellos `decision.accion`); si no, devuelve `c` tal cual (RECHAZAR/DIFERIR tienen `estado == null`; `ACEPTADO` sin política «no se da con integración», según el comentario).
- **E.** Los dos métodos de §2.4. **F.** No lanza.
- **G.** `RETENER` → `PENDIENTE_EVALUACION` (`F8-EVA-01`, segundo bloque). **H.** Incluso un mensaje que la política ya retenía pasa por la evaluación: así la IA ve **todo** lo aceptado y el backend decide `RETENER_LIBERABLE` por `accionPolitica=RETENER` (doc 22, tabla fila 9). **I.** `F8-EVA-01`.
- **J.** «¿Y si el estado fuera `ACEPTADO`?» Pasaría **sin** evaluación y quedaría fuera de F8; con `--evaluacion-obligatoria` hay siempre IncideSec y por tanto política, así que no ocurre (comentario del código; sin prueba).

## 2.6 `public List<String> pendientesDeEnvio(int max) throws IOException` (112–132)
- **A.** Público; `IOException`. **B.** Ids en `PENDIENTE_EVALUACION` cuya entrada aún no confirmó IncideSec.
- **C.** `max`: tope de resultados.
- **D, bloque a bloque.** 1) `r` vacío; 2) por cada id de `cola.identificadores()` (orden alfabético): si `r.size() >= max` → `break`; si existe `evaluaciones/<id>` (sin seguir enlaces) → `continue` (ya enviada); 3) `cola.leer(id)`; `IOException` → `continue` (corrupto: lo aparta la recuperación al arrancar); 4) si hay metadatos y el estado es `PENDIENTE_EVALUACION` → `r.add(id)`.
- **E.** `Integracion.evaluacion` (con `max = 20`) y las pruebas. **F.** `IOException` solo del listado.
- **G.** `F8-EVA-01`: `[id]` antes de `enviada`, `[]` después.
- **H.** El marcador `evaluaciones/<id>` hace al envío **idempotente** a través de reinicios.
- **I.** `F8-EVA-01`, `F8-EVA-04`. **J.** «¿Orden de envío?» Alfabético por id; **un id sin marcador y sin `entrada` válida se queda en las primeras posiciones y puede acaparar la ventana de 20** (H-F8-02, §6).

## 2.7 `public Optional<Map<String,Object>> entrada(String id) throws IOException` (138–220)
- **A.** Público; `IOException`. **B.** Construir la **entrada mínima** para las IA (contrato v1), o vacío si no se debe evaluar.
- **C.** El id de cola.
- **D, bloque a bloque.**
  1. (139–142) `cola.leer(id)`; vacío o estado ≠ `PENDIENTE_EVALUACION` → `Optional.empty()`.
  2. (143–147) `p = cola.contenido(id)`; si no es un archivo regular (sin seguir enlaces) o su tamaño ≠ `m.octetos()` → vacío.
  3. (148–152) `datos = Files.readAllBytes(p)`; si `Integracion.sha256(datos)` ≠ `m.sha256()` → registro `severe` «el original de <id> no coincide con su huella; no se evalua ni se entrega» y vacío. **No se evalúa un contenido distinto del aceptado.**
  4. (153–160) `ExtractorContenido.extraer(datos)`; `truncado` parte de `c.truncado()`; `texto` = el texto plano si no está en blanco; si no, el HTML con las etiquetas sustituidas por espacios (`ETIQUETA`); si supera 20 000 caracteres → se corta y `truncado = true`.
  5. (161–165) `asunto` = cabecera `subject` (o vacío), cortado a 998 con `truncado = true`.
  6. (166–173) `urls`: por cada URL extraída, si ya hay 50 **o** la URL supera 2048 → `truncado = true` y se omite (no se corta una URL: se descarta entera).
  7. (174–185) `adj`: por cada adjunto, a los 50 → `truncado = true` y `break`; cada uno con `nombre` (≤ 255), `tipo` (≤ 255) y `tamano`, **sin contenido** y **sin `sha256`** (el DTO del backend admite `sha256` nulo: `EvaluacionCorreoValidador`).
  8. (186–193) `auth`: `spf`, `dkim`, `dmarc` de los atributos `autenticacion.*` **solo si** casan con `[A-Z]{2,12}`.
  9. (194–199) `indicadores`: los de `analisis.indicadores` (separados por coma) que casan con `ISC_[A-Z_]{1,60}`, hasta 64.
  10. (200–203) `accion` = `decision.accion`; si no está en {ENTREGAR, ADVERTIR, RETENER} → vacío («no debería ocurrir: `PENDIENTE_EVALUACION` solo nace de esas tres acciones»).
  11. (204–219) El mapa: `smtpQueueId`, `sha256`, `remitente` (`<>` si es vacío), `destinatarios`, `asunto`, `texto`, `urls`, `adjuntos`, `autenticacion`, `indicadores`, `accionPolitica`, `versionPolitica` (`<origen>:<versión>`, p. ej. `LOCAL:0`), `truncado`, `fechaAceptacion` (ISO-8601 del instante de recepción).
- **E.** `Integracion.evaluacion`, `PruebasF8`. **F.** `IOException` de lectura. Un original grande se lee entero en memoria (acotado por `maxOctetosMensaje`).
- **G.** `F8-EVA-01`: asunto `prueba`, URL `http://banco.example/login` como **texto**, texto con «Visite», `accionPolitica = ENTREGAR`, `sha256` igual al de los metadatos.
- **H.** **Privacidad por diseño:** solo texto, URL como cadena (nunca se abren), nombres y tamaños de adjuntos (nunca su contenido), resultados de autenticación e indicadores. Qué sale de la máquina SMTP hacia IncideSec es **asunto y texto de cada mensaje** (hasta 20 000 caracteres): es un riesgo de privacidad aceptado por el diseño (doc 22), que conviene explicar al usuario. El `texto` puede venir de HTML sin etiquetas con un reemplazo simple (`<[^>]*>`): no es un sanitizador ni importa porque no se renderiza.
- **I.** `F8-EVA-01` (caso feliz con texto plano). **No se prueba:** HTML sin texto, truncados (texto, asunto, URL, adjuntos), original ausente o alterado, `decision.accion` desconocida.
- **J.** «¿Y si el original se alteró?» No se envía ni se entrega; el mensaje queda `PENDIENTE_EVALUACION` (y vuelve a acaparar la ventana de `pendientesDeEnvio`, H-F8-02). «¿Por qué `<>`?» El MAIL FROM vacío (rebotes) llega como cadena vacía a la cola y el contrato exige un valor.

## 2.8 `private static String recortar(String s, int n)` (222–224)
A–J: privado estático; `s.length() > n ? s.substring(0, n) : s`; lo usa `entrada` para `nombre` y `tipo`; sin prueba directa; «¿corta en medio de un par suplente?» Sí, puede partir un `char` suplente (sin consecuencias para IncideSec; el backend aplica su propia limpieza: `texto(…, 255)`).

## 2.9 `public void enviada(String id, String codigo) throws IOException` (227–229)
- **A.** Público; `IOException`. **B.** Anotar que IncideSec confirmó la entrada (o la rechazó sin remedio).
- **C.** Id y código (`REGISTRADA`, `HTTP_400` o `HTTP_409`). **D.** `escribirDurable(enviadas, enviadas.resolve(id), codigo en US-ASCII)` (§2.13).
- **E.** `Integracion.evaluacion`, `PruebasF8`. **F.** `IOException`.
- **G.** `evaluaciones/<id>` con `REGISTRADA`. **H.** El **contenido** del marcador no se lee: basta con que exista; `HTTP_400/409` impiden reintentos que no cambiarían, pero **no** entregan el mensaje (queda pendiente).
- **I.** `F8-EVA-01`, `F8-EVA-04`. **J.** «¿Se puede reenviar un `HTTP_409`?» Solo borrando el marcador a mano.

## 2.10 `public synchronized Optional<Resultado> aplicar(Map<String,Object> v) throws IOException` (234–250)
- **A.** Público, sincronizado; `IOException`. **B.** Aplicar un veredicto autenticado de IncideSec **de forma idempotente**.
- **C.** El veredicto `{id, smtpQueueId, sha256, veredicto, categoria, versionMotor}` (como mapa JSON).
- **D, bloque a bloque.**
  1. (235–237) `id` no es `String` o no casa con `Ordenes.UUID` (minúsculas con guiones) → `Optional.empty()` («no hay a quién informar»).
  2. (238–245) `guardado = veredictos/<id>`; si es un archivo regular: lee `<ESTADO> <CODIGO>`; con **2** tokens devuelve ese `Resultado` **sin reaplicar**; si no → `IOException("resultado de veredicto ilegible")`.
  3. (246) `r = resolver(id, v)` (§2.11).
  4. (247) `escribirDurable(veredictos, guardado, "<estado> <codigo>")` **antes de devolver**.
  5. (248–249) registro `veredicto <id> <ESTADO> <CODIGO>` y `Optional.of(r)`.
- **E.** `Integracion.veredictos`, `PruebasF8`. **F.** `IOException`.
- **G.** `F8-EVA-02`: el mismo `BLOQUEAR`/`PHISHING` dos veces → `APLICADO` las dos, sin segunda transición.
- **H.** **Guardar-antes-de-confirmar:** si el POST del resultado se pierde, la vuelta siguiente recibe el mismo veredicto, lee el resultado guardado y **solo repite la confirmación**. Un veredicto con `id` repetido pero cuerpo distinto responde igual que la primera vez.
- **I.** `F8-EVA-02`, `F8-EVA-04`. **J.** «¿Y si cae entre el cambio de estado y la escritura de `veredictos/<id>`?» `resolver` reconoce `evaluacion.veredicto.id` en los atributos y responde `APLICADO` (§2.11 paso 6). «¿Por qué `synchronized`?» Porque `aplicar` lee y escribe en `veredictos/` y la cola; solo hay un hilo de integración, pero es la misma defensa que en `Ordenes.tratar`.

## 2.11 `private Resultado resolver(String id, Map<String,Object> v) throws IOException` (252–290)
- **A.** Privado; `IOException`. **B.** Decidir y aplicar la transición de un veredicto.
- **C.** El id del veredicto y el mapa.
- **D, bloque a bloque.**
  1. (253–256) `q`, `sha`, `veredicto`, `categoria` = el valor si es `String`, o `""`.
  2. (257–263) `destino`: `switch (veredicto)` según §1.3; cualquier otra combinación o veredicto desconocido → `null`.
  3. (264–267) «segunda barrera tras el CHECK de V10»: si `destino == null`, o `q` no es un id de cola válido (`IdCola.valido`), o `sha` no casa con `[0-9a-f]{64}` → `FALLIDO VEREDICTO_INVALIDO`.
  4. (268–271) `cola.leer(q)`; vacío → `FALLIDO NO_EN_COLA`.
  5. (272–274) `md.sha256()` ≠ `sha` → `FALLIDO HASH_DISTINTO` («habla de otro contenido: no se aplica»).
  6. (275–279) Si el estado ya **no** es `PENDIENTE_EVALUACION`: si `evaluacion.veredicto.id` de los atributos es **este** id → `APLICADO APLICADO` (caída entre el cambio y el registro); si no → `FALLIDO ESTADO_NO_EVALUABLE`.
  7. (280–287) `cambios`: `evaluacion.veredicto.id`, `evaluacion.veredicto`, `evaluacion.categoria`, `evaluacion.motor` (solo si `versionMotor` casa con `[A-Za-z0-9._-]{1,40}`) y `evaluacion.instante` (`Instant.now()`).
  8. (288–289) `cola.cambiarEstado(q, Set.of(PENDIENTE_EVALUACION), destino, cambios)`: comparar-y-cambiar; si devuelve un valor → `APLICADO APLICADO`; si no (otro hilo cambió el estado entre `leer` y aquí) → `FALLIDO ESTADO_NO_EVALUABLE`.
- **E.** `aplicar`. **F.** `IOException` de `cola.leer` o `cambiarEstado`.
- **G.** `F8-EVA-02`: `ENTREGAR`+`PHISHING` → `VEREDICTO_INVALIDO`; otro `sha256` → `HASH_DISTINTO`; `BLOQUEAR`+`PHISHING` → `BLOQUEADO` con `evaluacion.categoria=PHISHING`; luego `ENTREGAR`+`LEGITIMO` sobre ese bloqueado → `ESTADO_NO_EVALUABLE` y sigue `BLOQUEADO`; y los casos `RETENER_NO_LIBERABLE`/`SPAM` → `BLOQUEADO`, `RETENER_LIBERABLE`/`LEGITIMO` → `RETENIDO`, `ENTREGAR`/`LEGITIMO` → `PENDIENTE_ENTREGA`, `BLOQUEAR`/`MALWARE_INDICIO` → `BLOQUEADO`.
- **H.** **Defensa en dos capas:** el backend ya tiene un `CHECK` (V10) contra combinaciones incoherentes y aquí se vuelve a comprobar; un backend comprometido o con un error no podría hacer `ENTREGAR` un `PHISHING`. **Lo que no hace:** no reconcilia `ENTREGAR` con `decision.accion = RETENER`: si el backend responde `ENTREGAR`+`LEGITIMO` para un mensaje que la política retenía, se entrega (H-F8-07, §6); la intención de la política depende del motor del backend.
- **I.** `F8-EVA-02` (todas las ramas salvo `NO_EN_COLA` y el «ya aplicado con el mismo id tras caída»). **J.** «¿Por qué `HASH_DISTINTO` es un fallo y no se ignora?» Porque IncideSec debe saber que habló de otro contenido (resultado `FALLIDO`), y el mensaje sigue pendiente. «¿El id de cola se confía?» No: `IdCola.valido` (20 `[0-9A-Z]`).

## 2.12 `private static Resultado fallido(String codigo)` (292–294)
A–J: privado estático; `new Resultado("FALLIDO", codigo)`; lo usa `resolver`; `F8-EVA-02`; sin observaciones.

## 2.13 `private void escribirDurable(Path dir, Path destino, byte[] datos) throws IOException` (296–308)
- **A.** Privado; `IOException`. **B.** Publicar un archivo pequeño de forma atómica y durable.
- **C.** Directorio, destino y octetos. **D.** 1) `temporal = destino + ".tmp"`; `Files.deleteIfExists(temporal)`; 2) `fs.crear(temporal)` (canal nuevo) y escribe hasta vaciar el `ByteBuffer`; 3) `fs.forzar(c)` (`fsync`); 4) `fs.reemplazar(temporal, destino)` (renombrado atómico que **sí** reemplaza); 5) `fs.sincronizarDirectorio(dir)`.
- **E.** `enviada`, `aplicar`. **F.** `IOException`.
- **G.** `veredictos/<uuid>` con `APLICADO APLICADO`.
- **H.** Mismo patrón que `Ordenes.escribirDurable` y la cola: tras una caída se ve el archivo viejo o el nuevo, nunca uno a medias. En Windows `sincronizarDirectorio` no es un `fsync` real: **PENDIENTE UBUNTU**.
- **I.** Indirecta. **J.** «¿Por qué `.tmp` en el mismo directorio?» Para que el renombrado sea atómico (mismo sistema de archivos).

---

# 3. Resumen de lo que cambia en los demás archivos (el A–J vive en cada ficha)

| Archivo | Cambio | Ficha |
|---|---|---|
| `cola/EstadoMensaje` | `PENDIENTE_EVALUACION` y `BLOQUEADO` | `07_COLA.md` §7.12 |
| `cola/Metadatos` | espacio de atributos `evaluacion.` | `07_COLA.md` §7.12 |
| `integracion/Ordenes.resolver` | `NO_LIBERABLE` (LIBERAR un `BLOQUEADO`) y `NO_APLICABLE` (RETENER un pendiente o bloqueado) | `10_INTEGRACION.md` §5.4 |
| `integracion/Integracion` | `Canal.VEREDICTOS` y `EVALUACION`; constructor de 8 parámetros; `veredictos()` y `evaluacion()` | `10_INTEGRACION.md` §6.2, §6.5, §6.7, §6.16 y §6.17 |
| `arranque/Opciones` | `--evaluacion-obligatoria` (exige `--incidesec-url`) | `01_ARRANQUE.md` §3 |
| `arranque/Principal` | claves INGESTA y ORDENES obligatorias con evaluación; `Evaluaciones.obligatoria` en `abrirCola`; `new Evaluaciones(cola)`; `exigirPerfilPublico`; `PoliticaInvalida` | `01_ARRANQUE.md` §4 |
| `arranque/Configuracion` | `escucha` y `dominiosPiloto`; `literal` | `01_ARRANQUE.md` §1.0c y §1.4a |
| `red/ServidorSmtp` | `iniciar` ata a `config.escucha()` si existe | `02_RED.md` §1.2 |
| `smtp/pom.xml` | versión `0.8.0-F8` (`Principal.VERSION`) | `01_ARRANQUE.md` §4.1 |

Otras dos pruebas y una clase no tocadas: `PruebasF7` y `PruebasF6` cambian por la revisión (ver `14_PRUEBAS_F5_F7.md`).

---

# 4. `smtp/scripts/escenarios_f8.py` (63 líneas), comando a comando

> **Estado:** escrito; **NO ejecutado por el documentador**. El coordinador lo usa dentro de `validar-f8-real.sh` (paso 4), que **no se ha ejecutado en Ubuntu**. Solo mensajes inventados, solo `127.0.0.1`, sin TLS (la prueba TLS es de F7).

| Líneas | Qué hace |
|---|---|
| 1–9 | Docstring: uso `python3 -I escenarios_f8.py PUERTO SALIDA_TSV`; envía **seis** mensajes a `buzon@lab.invalid`; escribe `caso<TAB>respuesta<TAB>idCola`; dominios `.invalid`/`.example`/`.test` que nunca se abren; el «adjunto» `.exe` es texto inerte; **no se fijan resultados de la IA**; salida 0 si los seis reciben `250`. |
| 10–13 | `import base64, re, smtplib, sys`: todo de la biblioteca estándar (por eso `python3 -I`: modo aislado, sin `PYTHON*`, sin directorio del usuario ni el actual en `sys.path`, para que no cargue un `smtplib.py` plantado). |
| 15–16 | `PUERTO = int(sys.argv[1])`, `SALIDA = sys.argv[2]`: sin validación (un argumento ausente lanza `IndexError`). |
| 18–19 | `CABECERAS`: plantilla con `From`, `To: buzon@lab.invalid`, `Date` fija (25 nov 2026), `Message-ID: <{caso}@lab.invalid>` y `Subject`; `\r\n` explícitos. |
| 21–34 | `CASOS`: 1) `legitimo-es`, 2) `legitimo-en` (reuniones), 3) `phishing-es` (urgencia + `http://banco-falso.invalid/verificar`), 4) `spam-en` (premios, `http://ofertas.invalid/premio`), 5) `indicio-malware` (cuerpo `None`: se construye multipart con un «adjunto»), 6) `incierto-corto` (asunto `re:`, cuerpo `ok`, para que la IA se **abstenga**). |
| 37–45 | `mensaje(...)`: con cuerpo → cabeceras + línea vacía + cuerpo + CRLF. Sin cuerpo: `base64.b64encode(b"NO ES UN PROGRAMA - texto inerte.")` y un `multipart/mixed` con `boundary="b1"`, una parte `text/plain` («Adjunto la factura, abrala hoy.») y una parte `application/octet-stream` con `Content-Disposition: attachment; filename="factura.exe"` y `Content-Transfer-Encoding: base64`. El comentario dice «32 octetos»; el texto mide **33** (comprobado con `len`): diferencia sin efecto (H-F8-11). |
| 48 | `fallos = 0`. |
| 49 | `open(SALIDA, "w", encoding="ascii")`: el TSV de ids (todo ASCII). |
| 50–62 | Por cada caso: 51 `smtplib.SMTP("127.0.0.1", PUERTO, local_hostname="cliente.test", timeout=30)`; 52 `ehlo("cliente.test")`; 53 `mail(de)`; 54 `rcpt("buzon@lab.invalid")`; 55 `codigo, texto = s.data(mensaje(...))` (respuesta al punto final; `smtplib` hace el *dot-stuffing*); 56 `quit()`; 57 decodifica; 58 `re.search(r"queued as ([0-9A-Z]{20})")`: el id de cola que el servidor anuncia en el `250`; 59 `ident` o `-`; 60 imprime `OK    <caso> -> 250 …` o `FALLO …`; 61 cuenta fallo si el código no es 250 **o** no hay id; 62 escribe `caso\tcódigo\tid`. |
| 63 | `sys.exit(1 if fallos else 0)`. |

**Qué no hace:** `mail` y `rcpt` no se comprueban (`smtplib` devuelve el código sin lanzar); si el servidor rechaza un `RCPT`, `data` lanzaría `SMTPDataError` y el script terminaría con traza (código 1) con el TSV incompleto. **Qué demuestra:** que la aceptación durable (`250 … queued as <id>`) se produce **antes** de cualquier decisión de la IA. **No** demuestra nada sobre la IA.

---

# 5. `smtp/scripts/validar-f8-real.sh` (191 líneas), comando a comando

> **Estado:** escrito y revisado; **NO EJECUTADO**. Es la validación **real** de F8 (backend Spring Boot + PostgreSQL `Incidesec_test` + FastAPI + Ollama), **distinta** de los guiones de F2–F4 y F5–F7, y **nunca** arranca un backend simulado. Exige que `smtp/` no tenga cambios locales (la evidencia lleva el hash del commit). El resultado de la validación lo escribe el coordinador en el doc 23; aquí solo qué hace cada línea.

> **Desactualizado en el paso 6 (2026-11-28, D-IA-ARQ-01; cambio de `validar-f8-real.sh` sin confirmar, ahora 249 líneas).** Las filas «128–134», «142» y «144» de la tabla de abajo describen el guion original: el paso 6 ahora consulta `GET /ordenes/evaluaciones/estado` (clave ORDENES) para esperar a que todas las evaluaciones sean terminales (`INCIERTA` cuenta como terminal), guarda `estados_backend.tsv`, informa las INCIERTAS por separado, registra `6-espera FALLO` si quedan evaluaciones sin terminar y vuelve a la condición antigua si el backend no responde 200. Descripción vigente: `22_F8_DECISION_PREENTREGA_DOS_IA.md` §11.6. Los números de línea de esta tabla, y los de H-F8-10 y H-F8-11, quedaron desplazados y **no se rehicieron** (la fila «144» ya estaba por detrás del código: el guion tiene también `6-veredictos-reales`). Comentarios del guion y de `escenarios_f8_suplementarios.py`: ahora dicen IA 1 en lugar de «ambas IA»; sin cambio de comportamiento propio.

## 5.1 Cabecera y preparación (1–58)

| Líneas | Comando | Qué hace y por qué |
|---|---|---|
| 1 | `#!/usr/bin/env bash` | Se ejecuta con Bash (usa `[[ ]]`, `${!var}`, `PIPESTATUS`, `$'\t'`, que `sh` no tiene). |
| 2–19 | comentarios | Precondiciones: `INCIDESEC_F8_URL` (HTTPS, o `http://127.0.0.1:<puerto>` por túnel `ssh -L`), las tres claves `INCIDESEC_SMTP_CLAVE_INGESTA/POLITICAS/ORDENES` cargadas con `read -rs`, y `ESPERA_SEGUNDOS` (900 por defecto). Solo loopback para el SMTP (2530); sin DNS real (eso es F9). |
| 20 | `set -u` | Una variable no definida es error. **No** hay `set -e`: los fallos se registran con `resultado` y el guion continúa (decisión coherente con un informe de validación). |
| 22 | `RAIZ=$(git rev-parse --show-toplevel) \|\| { echo …; exit 2; }` | Raíz del repositorio; si no está dentro de un clon, mensaje y código 2. |
| 23–25 | `cd "$RAIZ" \|\| exit 2`; `COMMIT=$(git rev-parse --short HEAD)`; `FECHA=$(date +%Y%m%d-%H%M%S)` | Se sitúa en la raíz; el hash y la fecha nombran la evidencia. |
| 26–27 | `EVID="$HOME/incidesec-lab/evidencias/f8/$FECHA-$COMMIT"`; `mkdir -p "$EVID"` | Evidencias **fuera** del repositorio; `-p` crea los padres (`incidesec-lab/` existe desde aquí: la línea 28 lo necesita). |
| 28–29 | `LAB=$(mktemp -d "$HOME/incidesec-lab/f8-XXXXXXXX")`; `chmod 700 "$LAB"` | Directorio de trabajo temporal (cola, buzones, cabecera de clave) legible solo por el propietario. |
| 30–36 | `COLA`, `BUZONES`, `ESC`, `PUERTO=2530`, `ESPERA=${ESPERA_SEGUNDOS:-900}`, `FALLOS=0`, `PID=""` | Variables. `${V:-def}` da un valor por defecto si no está definida o está vacía. |
| 38 | `exec > >(tee "$EVID/resumen.txt") 2>&1` | **Redirige todo** (stdout y stderr) del guion a `tee` mediante sustitución de procesos: se ve en pantalla y se guarda en `resumen.txt`. `exec` sin comando cambia las redirecciones del shell actual. (Limitación: `tee` corre en segundo plano; la última salida puede aparecer después de que el guion acabe.) |
| 40 | `paso() { echo; echo "=== $1 ==="; }` | Imprime el encabezado de cada paso. |
| 41–43 | `resultado()` | `$2 = OK` → `RESULTADO <paso>: OK`; si no `RESULTADO …: FALLO (<motivo>)` y `FALLOS=$((FALLOS + 1))` (aritmética del shell). |
| 44 | `propio() { [ -n "$1" ] && kill -0 "$1" 2>/dev/null && grep -qa 'incidesec-smtp' "/proc/$1/cmdline"; }` | «¿El PID es **nuestro** Java?»: `-n` no vacío; `kill -0` **no envía señal**, solo comprueba que el proceso existe y se puede señalar; `grep -qa` (silencioso, trata el binario como texto) busca `incidesec-smtp` en `/proc/<pid>/cmdline` (los argumentos del proceso, separados por NUL). |
| 45–48 | `limpiar()` | Si `propio "$PID"`: `kill -9`; luego `rm -rf "$LAB"` (borra cola y buzones **temporales**; **no** toca `$EVID`). |
| 49 | `trap limpiar EXIT` | `limpiar` corre **siempre** al salir (éxito, `exit 1`, error o Ctrl-C). |
| 50 | `esperar_puerto() { for _ in $(seq 1 75); do ss -ltn "sport = :$1" \| grep -q LISTEN && return 0; sleep 0.2; done; return 1; }` | Hasta 75 × 0,2 s = 15 s a que el puerto esté en `LISTEN`. `ss -ltn`: sockets TCP (`-t`) en escucha (`-l`), numéricos (`-n`); `"sport = :N"` es un **filtro de `ss`** (puerto de origen). `_` es la variable «tirada». |
| 52–58 | `api()` | **Petición autenticada sin poner la clave en la línea de órdenes.** `local var="INCIDESEC_SMTP_CLAVE_$1"` (nombre de la variable según el ámbito); `( umask 077; printf 'X-Incidesec-Api-Key: %s\n' "${!var}" > "$LAB/cab" )`: en un **subshell** con `umask 077` (archivo 0600) se escribe la cabecera usando `${!var}` (expansión indirecta: el valor de la variable **cuyo nombre** está en `var`); `printf` es una orden **interna** del shell, así que la clave no aparece en `ps`. Luego `curl -sS --max-time 20 --proto '=https,http' --max-redirs 0 -o "$LAB/resp" -w '%{http_code}' -H @"$LAB/cab" "$INCIDESEC_F8_URL$2"`: `-sS` silencioso pero con errores; `--max-time 20` tope de 20 s; `--proto '=https,http'` solo esos protocolos; `--max-redirs 0` **sin seguir redirecciones** (la clave no puede reenviarse a otro sitio); `-o` guarda el cuerpo en un archivo; `-w '%{http_code}'` imprime **solo el código HTTP** (lo captura `$(api …)`; con fallo de conexión imprime `000`); **`-H @archivo`** (curl ≥ 7.55) lee la cabecera **del archivo** en vez de recibirla como argumento. Después `rm -f "$LAB/cab"`. |

## 5.2 Paso 1 — Precondiciones (60–84)

| Líneas | Comando | Qué hace y por qué |
|---|---|---|
| 60–64 | `{ echo commit…; echo fecha…; uname -a; java -version 2>&1; python3 --version; curl --version \| head -1; echo …; git status --short -- smtp; } \| tee "$EVID/entorno.txt"` | Un **grupo** `{ …; }` cuya salida junta va a `tee`: commit, fecha, núcleo, Java (`2>&1`: `java -version` escribe en stderr), Python, curl y el estado de `smtp/`. |
| 65 | `[ -z "$(git status --short -- smtp)" ] \|\| { resultado "1-arbol" FALLO …; exit 1; }` | `-z`: cadena vacía; si `smtp/` tiene cambios locales, falla: la evidencia debe corresponder a un commit. |
| 66 | `[ -n "${INCIDESEC_F8_URL:-}" ] \|\| {…; exit 1; }` | La URL es obligatoria (`:-` evita el error de `set -u`). |
| 67–70 | `case "$INCIDESEC_F8_URL" in https://*\|http://127.0.0.1:*/api/ingesta/correo) ;; *) …exit 1 ;; esac` | Solo `https://…` o `http://127.0.0.1:<puerto>…/api/ingesta/correo` (el patrón `*` de un `case` también cubre `/`: cualquier texto intermedio pasa; H-F8-11). Impide enviar la clave en claro por la red. |
| 71–74 | `for A in INGESTA POLITICAS ORDENES; do V="INCIDESEC_SMTP_CLAVE_$A"; [[ "${!V:-}" =~ ^isc_[A-Za-z0-9]{16,32}\.[A-Za-z0-9_-]{43}$ ]] \|\| {…; exit 1; }; done` | `[[ … =~ regex ]]`: la clave debe tener la forma `isc_<16–32>.<43>` (la misma que `ClienteIncideSec.CLAVE`). **Nunca se imprime**; el mensaje solo nombra el ámbito. |
| 75 | `ss -ltn "sport = :$PUERTO" \| grep -q LISTEN && { echo …; exit 2; }` | Si el puerto 2530 ya está ocupado, aborta con 2 (no se mata nada ajeno). |
| 76–78 | `C1=$(api ORDENES /ordenes); B1=$(head -c 300 "$LAB/resp")` (y `/ordenes/veredictos`; y `api POLITICAS /politicas`) | Tres GET reales; `$(…)` captura el código; `head -c 300` guarda los primeros 300 octetos del cuerpo. |
| 79 | `printf '…%s\n' … \| tee "$EVID/precondiciones.txt"` | Registra los tres códigos. |
| 80–84 | `if [ "$C1" = 200 ] && [[ "$B1" == *'"ordenes"'* ]] && … [[ "$B3" == *'"despliegues"'* ]]; then resultado … OK else … exit 1; fi` | El backend **responde el contrato F8**: 200 y las claves `"ordenes"`, `"veredictos"`, `"despliegues"` en el cuerpo (`==` con `*…*` es coincidencia de patrón en `[[ ]]`). Mensaje: 401 = clave, 404 = sin F8 o sin V10, 000 = sin canal. |

## 5.3 Paso 2 — Suite SMTP (86–92)

| Líneas | Comando | Qué hace y por qué |
|---|---|---|
| 87–88 | `mvn -B -ntp -f smtp/pom.xml clean verify > "$EVID/maven-verify.txt" 2>&1`; `CODIGO_MVN=$?` | Compila y ejecuta **toda** la suite en Ubuntu (`-B` por lotes, `-ntp` sin progreso de descargas); `$?` es el código **justo después** del comando. |
| 89 | `grep -E "Pruebas ejecutadas\|BUILD" …` | Muestra el resumen de la suite y el `BUILD`. |
| 90 | `if [ $CODIGO_MVN -eq 0 ] && grep -q "fallos: 0, omitidas: 0" …` | Exige código 0 **y** **cero omitidas**: en Ubuntu `F2-RUT-01` (enlaces simbólicos) **debe** ejecutarse. |
| 91–92 | `JAR=$(ls smtp/target/incidesec-smtp-*.jar \| head -1)`; `sha256sum "$JAR" \| tee …` | El JAR recién compilado (tras `clean` solo queda uno) y su huella en la evidencia. |

## 5.4 Arranque (94–101) y paso 3 (103–109)

| Líneas | Comando | Qué hace y por qué |
|---|---|---|
| 94–100 | `arrancar() { java -jar "$JAR" --puerto=$PUERTO --directorio-cola="$COLA" --buzones="$BUZONES" --dns-zona="$ESC/zona-laboratorio.txt" --incidesec-url="$INCIDESEC_F8_URL" --evaluacion-obligatoria=true --integracion-intervalo-ms=2000 > "$1" 2>&1 & PID=$!; esperar_puerto $PUERTO; }` | Arranca el SMTP con **evaluación obligatoria**: cola, buzones Maildir, DNS de laboratorio, URL real, vuelta de integración cada 2 s. `&` lo lanza en segundo plano; `PID=$!` guarda el PID del último; el código de la función es el de `esperar_puerto`. **No** se pasa `--escucha`: escucha en 127.0.0.1. |
| 101 | `export INCIDESEC_SMTP_CLAVE_INGESTA …_POLITICAS …_ORDENES` | Las exporta para que las vea el `java` hijo (el servidor lee las claves del entorno). |
| 104 | `if arrancar "$EVID/servidor-1.log"; then` | Registra el arranque en el log y espera el puerto. |
| 105 | `ss -ltnp "sport = :$PUERTO" \| tee "$EVID/ss-escucha.txt"` | `-p` añade el proceso que escucha. |
| 106–108 | `if ss -ltn … \| awk 'NR>1 {print $4}' \| grep -vqE "^(127\.0\.0\.1\|\[::ffff:127\.0\.0\.1\]):$PUERTO$"; then FALLO else OK` | `awk 'NR>1 {print $4}'` imprime la **columna de dirección local** saltando la cabecera; `grep -v` selecciona las líneas que **no** son loopback; si hay alguna → FALLO «escucha fuera de loopback». |
| 109 | `else resultado "3-escucha" FALLO "no arranco"; exit 1; fi` | Si no arrancó, aborta. |

## 5.5 Pasos 4 a 6 (111–144)

| Líneas | Comando | Qué hace y por qué |
|---|---|---|
| 112–113 | `python3 -I "$ESC/escenarios_f8.py" $PUERTO "$EVID/ids.tsv" \| tee "$EVID/envio.txt"`; `if [ "${PIPESTATUS[0]}" -eq 0 ]` | Envía los seis mensajes. En un *pipe*, `$?` es el de `tee`; **`${PIPESTATUS[0]}`** es el código del **primer** comando (Python). |
| 115 | `estado_de() { grep -h "^$2=" "$COLA/estado/$1.properties" 2>/dev/null \| cut -d= -f2-; }` | Lee el valor de la clave `$2` del archivo de estado del id `$1` (formato `Properties`): `-h` sin nombre de archivo; `cut -d= -f2-` todo lo que sigue al **primer** `=`. |
| 117–120 | `sleep 3`; `N0=$(ls … \| wc -l)`; `PEND=$(grep -l '^estado=PENDIENTE_EVALUACION' "$COLA"/estado/*.properties 2>/dev/null \| wc -l)` | Cuenta copias en el buzón y mensajes aún pendientes (`grep -l` lista archivos que casan). |
| 121–124 | `for ID in $(cut -f3 "$EVID/ids.tsv")`: `[ "$(estado_de "$ID" evaluacion.veredicto)" = "" ] && grep -lq "X-IncideSec-Cola: $ID" "$BUZONES"/buzon@lab.invalid/new/* 2>/dev/null && ENTREGADO_ANTES=1` | `cut -f3`: la tercera columna (id). Si un mensaje **sin veredicto** tiene copia en el buzón (la copia lleva `X-IncideSec-Cola: <id>`), la invariante «sin veredicto no se entrega» está rota. |
| 125 | resultado `5-sin-veredicto-sin-entrega` | OK si `ENTREGADO_ANTES` sigue en 0. |
| 128–134 | `FIN=$((SECONDS + ESPERA))`; `while [ $SECONDS -lt $FIN ]; do … QUEDAN=…; [ $QUEDAN -eq 0 ] && break; sleep 10; done` | `SECONDS` es una variable especial de Bash (segundos desde que arrancó el shell). Cada 10 s cuenta los mensajes que siguen en `PENDIENTE_EVALUACION` y sale cuando no queda ninguno o vence `ESPERA` (900 s por defecto). |
| 135–141 | `sleep 5` (una vuelta de entrega); `printf … > "$EVID/estados.tsv"`; `while IFS=$'\t' read -r CASO COD ID; do printf … >> …; done < "$EVID/ids.tsv"`; `column -t -s $'\t' …` | Construye `estados.tsv` con `caso, id, estado, veredicto, categoria, entrega`. `IFS=$'\t'` fija **solo para `read`** el tabulador como separador (`$'\t'` es el literal ANSI-C); `read -r` no interpreta barras; `column -t` alinea en tabla. |
| 142 | `echo "pendientes sin veredicto al terminar la espera: $QUEDAN (INCIERTA …)"` | Informa los que quedan (una IA que se abstiene queda aquí: fallo cerrado, no error). **Si `ESPERA_SEGUNDOS=0`, `QUEDAN` no está definida y `set -u` aborta** el guion (H-F8-11). |
| 144 | `resultado "6-veredictos-registrados" OK` | **Siempre OK**: «lo que decidió la IA se REGISTRA; no se compara con una etiqueta fija» (los modelos pueden discrepar del caso sintético). |

## 5.6 Pasos 7 a 10 (146–191)

| Líneas | Comando | Qué hace y por qué |
|---|---|---|
| 148–153 | `for F in "$BUZONES"/buzon@lab.invalid/new/*; do [ -e "$F" ] \|\| continue; ID=$(grep -m1 -o 'X-IncideSec-Cola: [0-9A-Z]\{20\}' "$F" \| awk '{print $2}'); V=$(estado_de "$ID" evaluacion.veredicto); if [ "$V" != "ENTREGAR" ] && [ "$(estado_de "$ID" orden.liberar.id)" = "" ]; then …INV=1; fi; done` | **Invariante 1:** toda copia entregada tiene veredicto `ENTREGAR` o viene de una orden LIBERAR. `[ -e "$F" ] \|\| continue` evita procesar el patrón literal si no hay archivos; `grep -m1 -o` primer fragmento que casa; `awk '{print $2}'` el id. |
| 154–156 | `for ID in $(grep -l '^estado=BLOQUEADO' "$COLA"/estado/*.properties 2>/dev/null \| xargs -r -n1 basename \| sed 's/\.properties$//'); do grep -lq … && {…INV=1; }; done` | **Invariante 2:** ningún `BLOQUEADO` está en el buzón. `xargs -r -n1 basename` aplica `basename` a cada ruta (`-r`: no ejecutar si no hay entrada); `sed` quita la extensión. |
| 157 | `for ID in …; do [ -e "$COLA/evaluaciones/$ID" ] \|\| {…INV=1; }; done` | **Invariante 3:** cada mensaje tiene su marcador «entrada enviada». |
| 158 | resultado `7-invariantes` | OK si `INV` es 0. |
| 161–163 | `java -cp "$JAR" com.incidesec.smtp.entrega.VisorBuzon "$BUZONES" buzon@lab.invalid \| tee …`; `for F in …; do [ -e "$F" ] && head -8 "$F"; done > …` | Lee el buzón con el visor real (no `cat`) y guarda las 8 primeras líneas de cada copia (traza y `Authentication-Results`). `-cp` y no `-jar` porque el `Main-Class` del JAR es `Principal`. Siempre `OK`. |
| 166–168 | `cp … "$LAB/antes.tsv"`; `N1=…`; `propio "$PID" && kill -9 "$PID"; wait "$PID" 2>/dev/null; PID=""` | Guarda el estado previo y el recuento de copias; mata el servidor con **SIGKILL** (sin *shutdown hook*) solo si `propio`; `wait` recoge el proceso; `;` hace que `wait` y `PID=""` corran **siempre**. **SIGKILL no es un corte de energía** (la caché del disco no se pierde). |
| 169–170 | `arrancar "$EVID/servidor-2.log" \|\| { …; exit 1; }`; `sleep 15` | Rearranca sobre la **misma** cola y espera a que recupere. |
| 171–177 | `N2=…; CAMBIOS=0; while IFS=$'\t' read -r CASO ID ESTADO V CAT ENT; do [ "$CASO" = caso ] && continue; [ "$ESTADO" = "PENDIENTE_EVALUACION" ] && continue; [ "$(estado_de "$ID" evaluacion.veredicto)" = "$V" ] \|\| CAMBIOS=1; done < "$LAB/antes.tsv"` | Compara, para los mensajes ya decididos antes del corte, que el veredicto no haya cambiado (`&& continue`: salta la cabecera y los pendientes, que pueden decidirse ahora). |
| 178–181 | `echo copias…; if [ "$N2" -ge "$N1" ] && [ $CAMBIOS -eq 0 ] && [ "$(ls "$COLA"/mensajes \| wc -l)" -eq "$(cut -f3 … \| wc -l)" ]; then OK else FALLO` | Exige: sin pérdida de copias (`N2 ≥ N1`), sin decisiones cambiadas y 6 mensajes en `mensajes/`. **Limitación:** `N2 ≥ N1` **no detecta duplicados** (un mensaje pendiente puede entregarse legítimamente tras el reinicio y subir `N2`); la no-duplicación la garantiza el nombre determinista `<id>.<n>.incidesec` de `EntregaMaildir`, no esta comprobación (H-F8-10). |
| 184–186 | `propio "$PID" && kill -TERM "$PID"; wait "$PID"; CODIGO=$?; PID=""`; `if [ "$CODIGO" -eq 143 ] \|\| [ "$CODIGO" -eq 0 ]` | Parada ordenada (SIGTERM; el *hook* cierra integración, servidor y cola). `wait` devuelve el código del proceso: 143 = 128 + 15 (señal 15, SIGTERM). Se admite también 0. |
| 188–191 | `echo "Lleve $EVID/ids.tsv a Windows y ejecute backend/scripts/verificar-f8.ps1 -Ids <ruta> …"`; `echo "fallos: $FALLOS"`; `[ $FALLOS -eq 0 ] && exit 0 \|\| exit 1` | Cierra: la verificación en PostgreSQL (`Incidesec_test`, solo lectura) se hace **en Windows** con `backend/scripts/verificar-f8.ps1` (existe en el árbol). Código de salida 0 solo si no hubo fallos. |

**Qué demostraría una ejecución correcta (y qué no):** que con un backend real las seis entradas se aceptan, ninguna se entrega sin veredicto, los `BLOQUEADO` nunca llegan al buzón y un reinicio con `kill -9` no cambia las decisiones. **No** demuestra la calidad de la IA (el paso 6 no compara etiquetas), ni F9, ni un corte de energía, ni la escalabilidad.

---

# 6. Hallazgos de este documento

| Id | Severidad | Evidencia | Descripción | Estado |
|---|---|---|---|---|
| **H-F8-01** | MEDIA (operación y disponibilidad) | `Evaluaciones.pendiente` (103–107); `Integracion.evaluacion` (219–237) | `PENDIENTE_EVALUACION` **no tiene caducidad ni purga**: un backend o una IA caídos, un `400/409` de IncideSec (que marca la entrada como «enviada» y deja el mensaje pendiente), un original alterado o un veredicto `INCIERTA` lo dejan **para siempre**, ocupando cupo de la cola (`maxMensajesCola`). Es el fallo cerrado **buscado**, pero sin alarma más que un registro `SEVERE`/`warning`; con un backend caído durante horas la cola alcanza `maxMensajesCola` y `ColaDurable` lanza `SinEspacio`: el servidor responde `452 4.3.1 Insufficient system storage` a todo DATA nuevo (`SesionSmtp` línea 271) | Registrado (lectura del código); sin prueba. **Parcial 2026-11-26** (D-CORREO-IA-03): alerta a 60 min implementada (`Integracion.evaluacion` + `Evaluaciones.sinVeredictoDesde`, solo registro `SEVERE`, prueba `F8-EVA-08`); el 452 por capacidad ya existía; reevaluación autorizada y purga siguen pendientes |
| **H-F8-02** | BAJA | `Evaluaciones.pendientesDeEnvio` (112–132) y `entrada` (138–220) | `pendientesDeEnvio(20)` devuelve los **primeros** 20 ids sin marcador, en orden alfabético; un mensaje cuya `entrada` sale vacía (original ausente o alterado, `decision.accion` desconocida) **nunca** recibe marcador y vuelve a ocupar una plaza en cada vuelta. Con 20 así, los demás no se envían | **Corregido 2026-11-26** (`Integracion.evaluacion` recorre todos los pendientes y el tope de 20 cuenta envíos, no ids); `mvn verify` 189 correctas, 0 fallos, 1 omitida; sin prueba específica nueva |
| **H-F8-03** | **MEDIA** (para F9) | `Principal.exigirPerfilPublico` (196–205) | Exige `--tls-almacen` pero **no** `--tls-obligatorio=true`: con certificado y sin la obligatoriedad, STARTTLS se ofrece pero un cliente puede enviar en claro. El mensaje de la guarda y el javadoc hablan de «TLS»/«STARTTLS». `F9-PUB-01` pasa con `--tls-almacen` y **sin** `--tls-obligatorio` | Registrado; **sin corregir** (el documentador no toca código). Comunicar al coordinador |
| H-F8-04 | BAJA | `EntregaMaildir.ejecutar` (123–127) | Una `RuntimeException` de `entregar` se captura pero no anota intento ni espera: reintento cada vuelta con aviso en el registro (detalle en `11_ENTREGA.md` §3) | Registrado |
| H-F8-05 | BAJA | `Integracion.veredictos` (195–217); `Evaluaciones.aplicar` | Una `IOException` al aplicar un veredicto corta el canal y el mismo veredicto vuelve primero en cada vuelta; los siguientes de la lista esperan | **Corregido 2026-11-26** (`Integracion.veredictos` captura la `IOException` por veredicto, registra y sigue con los demás; sin prueba específica: requiere inyectar la excepción) |
| H-F8-06 | BAJA / INFORMATIVO | `Configuracion.literal` (225–235); `Principal.main` (148) | (a) `literal` valida solo la **forma** (`[0-9.]{7,15}` o `[0-9A-Fa-f:]{2,39}`): `999.999.999.999` o `10.0.1` casan; qué hace `InetAddress.getByName` con ellos (error, forma abreviada o una consulta DNS de un «nombre» numérico) no se probó; una IPv4 mapeada (`::ffff:1.2.3.4`) se rechaza. (b) El mensaje de error del bind dice siempre «No se pudo escuchar en 127.0.0.1:<puerto>» aunque la IP sea otra | POR_VERIFICAR (a); (b) cosmético; sin corregir |
| H-F8-07 | INFORMATIVO (defensa en profundidad) | `Evaluaciones.resolver` (257–263) | SMTP aplica `ENTREGAR`+`LEGITIMO` **sin reconciliar** con `decision.accion = RETENER`: si el motor del backend responde ENTREGAR a un mensaje que la política retenía, se entrega. La regla «RETENER → RETENER_LIBERABLE» (doc 22 tabla fila 9) vive **solo en el backend**. Es coherente con el diseño (la política viaja como dato), pero la barrera local no la comprueba | **Corregido 2026-11-26** (`Evaluaciones.resolver`: `ENTREGAR` sobre `decision.accion=RETENER` → `RETENIDO`, con aviso en el registro; prueba `F8-EVA-07`) |
| H-F8-08 | INFORMATIVO | `Evaluaciones.entrada` (174–185) frente al ejemplo de doc 22 §5.1 | La entrada **no envía `adjuntos[].sha256`** (el ejemplo del doc 22 lo muestra); `EvaluacionCorreoValidador` lo admite nulo, así que es un campo opcional no enviado | Registrado; POR_VERIFICAR con el backend real |
| H-F8-09 | INFORMATIVO | `Evaluaciones.entrada` (153–160, 201) | El `texto` enviado a IncideSec incluye el contenido legible de cada mensaje (≤ 20 000 caracteres): es **salida de datos del correo** hacia el backend (por diseño); conviene explicarlo en la defensa de privacidad | Registrado |
| H-F8-10 | BAJA (guion) | `validar-f8-real.sh` 178–181 | El paso 9 usa `N2 -ge N1`: no detecta una reentrega (que aumentaría `N2`) y la afirmación «sin reentrega» del encabezado del paso descansa en el nombre determinista de la copia, no en esa comprobación | Registrado |
| H-F8-11 | INFORMATIVO (guion) | `validar-f8-real.sh` 67–70 y 142; `escenarios_f8.py` 41 | (a) El `case` admite `http://127.0.0.1:<x>/…/api/ingesta/correo` con cualquier texto intermedio; (b) con `ESPERA_SEGUNDOS=0` `QUEDAN` queda sin definir y `set -u` aborta; (c) el comentario «32 octetos» del adjunto inerte son 33 | Registrado |
| (H-DOC-F5F7-10) | — | `ResolutorDns.conPresupuesto` | Corregido en `2709d22`: ver `12_AUTENTICACION.md` §1.6 | CORREGIDO |

> **Comunicado al coordinador:** H-F8-03 (MEDIA, F9) y H-F8-01 (MEDIA, operación). Ninguno se corrigió: el documentador solo escribe Markdown.

---

# 7. `PruebasF8.java` (198 líneas) — 6 pruebas

> **Marco:** el mismo de `06_PRUEBAS.md` (sin JUnit; `prueba(nombre, cuerpo)`, `igual`, `verdadero`, `lanza`, `enTemporal`). **Todas usan el backend SIMULADO** (`PruebasF5.Simulado`) o ninguno: verifican el **lado SMTP** del contrato, no la integración real. Registradas por `PruebasSmtp.ejecutar` (`PruebasF8.registrar()` antes de `PruebasAbuso.registrarRevisionDelRegistro()`). Resultado informado por el coordinador (Windows, `mvn verify`, `smtp/target/surefire-reports/…PruebasSmtpTest.txt`, 2026-11-25 23:09): **190 registradas, 189 correctas, 1 omitida (`F2-RUT-01`)**. Ubuntu: NO EJECUTADO.

## 7.1 Ayudantes

| Miembro | Líneas | Qué hace |
|---|---|---|
| `private PruebasF8()` | 36–37 | impide instancias |
| `LIMITES`, `ENTREGAR_TODO`, `MENSAJE`, `V1`, `V2` | 39–44 | límites de cola; política que ENTREGA a `lab.invalid`; un mensaje con una URL; dos UUID de veredicto |
| `static ColaDurable cola(Path dir, String politica)` | 46–49 | abre una cola con `Evaluaciones.obligatoria(new ClasificadorPoliticas(PruebasPoliticas.politica(politica)))` |
| `static Map<String,Object> veredicto(String id, Metadatos md, String veredicto, String categoria)` | 51–60 | arma un veredicto con `smtpQueueId` y `sha256` del mensaje y `versionMotor = motor-correo-v1` |
| `static void registrar()` | 62–197 | registra las 6 pruebas |

## 7.2 Las 6 pruebas

| Prueba | Preparación | Acción | Aserciones | Defecto que detecta |
|---|---|---|---|---|
| `F8-EVA-01` | cola con política ENTREGAR; luego otra con RETENER | aceptar; `EntregaMaildir.ejecutar`; `pendientesDeEnvio`; `entrada`; `enviada` | `PENDIENTE_EVALUACION` y `decision.accion = ENTREGAR`; **sin copia** en el buzón; `[id]`; la entrada tiene el `sha256`, `asunto` `prueba`, `accionPolitica`, la URL **como texto** y «Visite»; tras `enviada` → `[]`; con RETENER también `PENDIENTE_EVALUACION` | entrega sin evaluación; RETENER que escapa; envío repetido; entrada incompleta |
| `F8-EVA-02` | cola ENTREGAR; un mensaje y 4 más | `aplicar` de veredictos inválidos, con hash distinto, `BLOQUEAR`, repetido, `ENTREGAR` sobre un bloqueado, sin UUID y los 4 casos válidos | `VEREDICTO_INVALIDO`; `HASH_DISTINTO` y el estado sigue pendiente; `APLICADO` y `BLOQUEADO` con `evaluacion.categoria = PHISHING`; repetición `APLICADO`; `ESTADO_NO_EVALUABLE` sin cambiar el bloqueo; `Optional.empty()` sin UUID; destinos `BLOQUEADO`, `RETENIDO`, `PENDIENTE_ENTREGA`, `BLOQUEADO` | veredictos incoherentes aplicados; un bloqueo convertido en entrega; no idempotente |
| `F8-EVA-03` | un pendiente `p` y un `r` | `Ordenes.tratar` RETENER y LIBERAR sobre `p`; veredicto `RETENER_NO_LIBERABLE`/`SPAM`; LIBERAR y RETENER de nuevo; `RETENER_LIBERABLE` sobre `r` y LIBERAR | `NO_APLICABLE`, `NO_EN_HOLD`, `NO_LIBERABLE`, `NO_APLICABLE`; `LIBERADA` y estado `LIBERADO` | liberar un pendiente o un bloqueado; retener un pendiente sin veredicto |
| `F8-EVA-04` | cola ENTREGAR + `Simulado` con rutas `POST /api/ingesta/correo`, `…/evaluaciones` (202), `GET …/ordenes`, `…/ordenes/contenido` y `…/ordenes/veredictos` (vacío); `Integracion` de 8 parámetros con `EntregaMaildir` | `ciclo()`; luego el simulado devuelve un veredicto `BLOQUEAR`/`PHISHING` y acepta el `POST …/resultado`; `ciclo()` ×2 | 1 `POST` a `/evaluaciones`; `PENDIENTE_EVALUACION` y sin copia; la entrada enviada tiene el `sha256`; `BLOQUEADO`; el cuerpo confirmado mide lo de `{"codigo":"APLICADO","estado":"APLICADO"}`; 2.ª vuelta sin reenviar y sin copias | canal EVALUACION o VEREDICTOS mal cableado; reenvío; entrega de un bloqueado |
| `F9-PUB-01` | solo `Configuracion` y `Opciones` | 7 llamadas (`lanza` o no) | `--destinatarios=piloto@incidesec.mayecy.com` **sin** piloto → error; con `--dominios-piloto`, `--escucha=10.0.0.4`, `--directorio-cola` → `dominiosPiloto = {incidesec.mayecy.com}`; destinatario de otro subdominio → error; `*.mayecy.com` → error; `0.0.0.0` → error; `mx.example` → error; `exigirPerfilPublico` con opciones incompletas → error y con `--tls-almacen --dns-sistema --evaluacion-obligatoria` → **no lanza**; sin `escucha` y opciones incompletas → no lanza | piloto con comodín; escucha en todas las interfaces; perfil público incompleto. **No** comprueba que `--tls-obligatorio` falte (H-F8-03) ni abre el socket |
| `F8-EVA-05` | — | `Opciones.desdeArgumentos` | `--evaluacion-obligatoria=true` sin URL → error; con URL → `evaluacionObligatoria()` | evaluación sin backend que decida |

> Nota: el orden en el archivo es EVA-01, 02, 03, 04, `F9-PUB-01`, EVA-05. `REV3-01` (presupuesto DNS) no está en `PruebasF8` sino en `PruebasF7.registrarRevisionDocumental` (`14_PRUEBAS_F5_F7.md` §4.2).

**Ramas sin prueba automática (lectura del código):** `entrada` con truncados, HTML sin texto, original ausente o alterado; `resolver` con `NO_EN_COLA`; `aplicar` con un archivo `veredictos/<id>` ilegible; el `HTTP_400/409` de `Integracion.evaluacion`; más de 20 pendientes; caída entre el POST de la entrada y el marcador; `exigirPerfilPublico` con `escucha` loopback explícita (`127.0.0.1`); el efecto de `Configuracion.literal` con formas raras de IP.

---

# 8. Cómo explicarlo en voz alta (≈ 1 minuto)

«F8 cambia el momento de decidir. El servidor sigue respondiendo `250` según lo local, pero con la evaluación obligatoria nada entra directo a la entrega: todo lo aceptado queda en `PENDIENTE_EVALUACION`. Un canal envía a IncideSec una entrada mínima de cada mensaje —asunto, texto, URLs como texto, nombres de adjuntos, resultados de autenticación e indicadores— y otro trae los veredictos de las dos IA. Antes de aplicar uno, `Evaluaciones` comprueba que el UUID es válido, que la huella coincide con el original y que el mensaje sigue pendiente; solo cuatro combinaciones de veredicto y categoría son válidas, y el spam, el phishing y el malware acaban en `BLOQUEADO`, una cuarentena que ninguna orden libera. El resultado se guarda antes de confirmarse, así que un corte no repite ni pierde nada. Si el backend cae, el correo espera: fallo cerrado. Todo esto está probado en Windows con un backend simulado; contra el real y en Ubuntu, no. F9 solo añade una guarda: si alguien escucha fuera de loopback, el arranque exige cola, certificado, evaluación, DNS del sistema y un dominio piloto exacto; hoy no exige que TLS sea obligatorio, y el piloto está en NO-GO.»

# 9. Preguntas difíciles

1. **¿Qué impide que un backend comprometido haga entregar un phishing?** `Evaluaciones.resolver` solo acepta cuatro combinaciones `veredicto`+`categoria` (`ENTREGAR` solo con `LEGITIMO`), exige el mismo `sha256` que el original y un mensaje todavía pendiente; el backend además tiene un `CHECK` (V10). Lo que no impide es un `ENTREGAR`+`LEGITIMO` falso: ese lo decide el motor (H-F8-07).
2. **¿Qué pasa si el backend o las IA están caídos horas?** Nada se entrega y todo se acumula en `PENDIENTE_EVALUACION`, sin caducidad ni alarma más que registros (H-F8-01); la cola puede llenarse. Eso es el fallo cerrado, pero necesita operación.
3. **¿Se pierde un veredicto si se corta la luz entre aplicarlo y confirmarlo?** No: `aplicar` guarda `veredictos/<id>` **antes** de devolver; la vuelta siguiente lo reconoce, no reaplica y repite solo la confirmación; y si el corte fue entre el cambio de estado y el archivo, `resolver` lo reconoce por `evaluacion.veredicto.id`.
4. **¿Qué datos del correo salen de la máquina SMTP?** Asunto, hasta 20 000 caracteres de texto, URLs como texto, nombre, tipo y tamaño de cada adjunto (no su contenido), SPF/DKIM/DMARC, indicadores `ISC_*` y la acción de la política (H-F8-09).
5. **¿Está validado F8 de extremo a extremo?** No. `PruebasF8` usa un backend simulado; `validar-f8-real.sh` (backend, FastAPI y Ollama reales) **no se ha ejecutado**, y el paso 9 no detecta duplicados por sí solo (H-F8-10).
6. **¿Por qué el perfil público no basta para abrir el puerto 25?** Porque `Configuracion` solo admite puertos ≥ 1024, `exigirPerfilPublico` no exige TLS obligatorio (H-F8-03), el DNS real no se midió y el doc 24 lo declara NO-GO hasta cumplir su lista.

**Errores a evitar:** decir «F8 validado» o «F9 desplegado»; decir que la IA decide en el servidor SMTP (decide el motor del backend); decir que `BLOQUEADO` se puede liberar; decir que `exigirPerfilPublico` obliga a TLS.
