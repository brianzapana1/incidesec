# Pruebas de la revisión previa, F5, F6 y F7: `PruebasPoliticas.registrarRevision`, `PruebasF5`, `PruebasF6` y `PruebasF7`

> **Historial (2026-11-25):** el cuerpo de las 37 pruebas F5–F7 se explicó sobre `a3fcdb7`. Después: **`08c129c`** añadió `PruebasF7.registrarRevisionDocumental` con `REV2-01` a `REV2-05` (§4.2) y cambió la aserción de `F6-ENT-07` (§3.1); **`2709d22`** añadió `REV3-01` y cambió `PruebasF7.almacen` para pasar la contraseña de `keytool` por entorno (§4.0). Las pruebas de F8 y F9 (`PruebasF8`) están en `16_EVALUACION_F8_Y_PERFIL_F9.md` §7. Totales actuales: **190 registradas** (178 + 6 + 6); **189 ejecutadas correctas, 1 omitida** (`F2-RUT-01`) según `smtp/target/surefire-reports/com.incidesec.smtp.PruebasSmtpTest.txt` generado el 2026-11-25 a las 23:09 (informe del coordinador; el documentador no ejecutó nada).
>
> **Qué se afirma y qué no.** Este documento explica el **cuerpo real** de cada prueba (preparación, acción, aserciones y defecto que detectaría), leído con `git show a3fcdb7:smtp/src/test/java/com/incidesec/smtp/<archivo>`. **El documentador no ejecutó ninguna prueba.** Resultado informado por el coordinador (Windows, `mvn -B -ntp verify`, 2026-11-25): **178 registradas, 177 correctas, 0 fallos, 1 omitida** (`F2-RUT-01`: Windows no crea enlaces simbólicos sin privilegio). **Ubuntu: NO EJECUTADO** (paso 2 de `validar-f5-f7-ubuntu.sh`, que exige 0 omitidas). Inventario contrastado con `javap -p` sobre `smtp/target/test-classes` (compilado a las 17:14:50, tras la última edición de las pruebas a las 17:14:47; árbol igual a `a3fcdb7`).
>
> Marco de pruebas (sin JUnit), aserciones `igual`, `verdadero`, `lanza` y ejecutor `prueba(nombre, cuerpo)`: `06_PRUEBAS.md` §1–§2. Las tres suites nuevas se registran en `PruebasSmtp.main` después de `PruebasPoliticas.registrar()` y antes de `PruebasAbuso.registrarRevisionDelRegistro()` (que sigue siendo la última).

| Archivo | Líneas | Métodos explícitos (`javap`) | Tipos | Pruebas |
|---|---:|---:|---|---:|
| `PruebasPoliticas.java` (solo lo nuevo) | 477 | +2 (`parteNombrada`, `registrarRevision`) | — | +7 `REV-*` |
| `PruebasF5.java` | 434 | 15 (10 de la clase + 5 de `Simulado`) | clase, record `Peticion`, clase `Simulado` | 16 |
| `PruebasF6.java` | 281 | 14 (8 de la clase + 6 de la clase anónima `PruebasF6$1`) | clase + anónima | 9 |
| `PruebasF7.java` | 558 | 16 (+ `registrarRevisionDocumental`) | clase | 20 (14 + `REV2-01`..`05` + `REV3-01`) |

Recuento de pruebas: 132 (F4) + 7 = 139 (revisión, 138 + 1 omitida); + 16 = 155 (F5); + 9 = 164 (F6); + 14 = **178** (F7); + 6 (`REV2-01`..`05`, `REV3-01`) = 184; + 6 de `PruebasF8` (`F8-EVA-01`..`05` y `F9-PUB-01`) = **190**. Implícitos fuera del recuento: accesores y constructor canónico de `Peticion`; constructor de `PruebasF6$1`; las lambdas de cada `prueba(...)`.

---

# 1. `PruebasPoliticas` (añadidos de la revisión, `356406a`)

## 1.1 `static String parteNombrada(String disposicion)` (≈ 407–410)
A: estático de paquete. B: una parte MIME `application/octet-stream` en base64 (`TVo=` = `MZ`) con `Content-Disposition: attachment; <disposicion>` escrita a mano. C: el texto de los parámetros. D: concatena. E: `REV-EXT-01`, `REV-MIM-05`. F: no lanza. G: `parteNombrada("filename=\"factura.exe.\"")`. H: probar codificaciones del nombre sin pasar por el generador `adjunto`. I: —. J: «¿Por qué `MZ`?» Cabecera típica de un ejecutable de Windows; el análisis no la usa, es realismo.

## 1.2 `static void registrarRevision()` (≈ 413–476) — las 7 pruebas
A: estático de paquete; lo llama `registrar()` al final. B–J por prueba:

| Prueba | Preparación | Acción | Aserciones | Defecto que detecta |
|---|---|---|---|---|
| `REV-MIM-01` | `CABECERAS_OK` + una línea `linea sin dos puntos` + un multipart con `factura.exe` | `ind(texto)` (análisis) | contiene `ISC_CABECERA_MALFORMADA` **y** `ISC_ADJUNTO_EJECUTABLE` | NUEVO-01: que `separar` deje de leer tras una línea malformada y no vea el Content-Type posterior |
| `REV-MIM-02` | 50 PDF + `factura.exe` como parte 51 | `analizar` | `ISC_LIMITE_ANALISIS` y `ISC_ADJUNTO_EJECUTABLE`; lista de adjuntos = `MAX_ADJUNTOS` (50) | NUEVO-02: no revisar extensiones a partir del tope |
| `REV-MIM-03` | boundary de 71 `x`, cola con `Politica.PREDETERMINADA` (ENTREGAR) | `enviar` por la cola | estado `RETENIDO`, regla `SUELO_ANALISIS_INCOMPLETO`, `ISC_MIME_MALFORMADO` en los indicadores | NUEVO-03: que un cuerpo sin analizar quede `PENDIENTE_ENTREGA` |
| `REV-EXT-01` | 7 disposiciones: RFC 2047 B y Q, continuaciones RFC 2231 planas y cifradas, `factura.exe.`, `factura.exe :`, `factura.exe:flujo`; y un charset inexistente | `ind(multipart(parteNombrada(d)))` | todas dan `ISC_ADJUNTO_EJECUTABLE`; el charset inexistente da `ISC_MIME_MALFORMADO` | H-F4-01, 02 y 04: evasión del filtro de extensiones |
| `REV-MIM-04` | `message/rfc822` que contiene un multipart con `dentro.scr`; y otro `message/rfc822` en base64 | `ind` | el primero da `ISC_ADJUNTO_EJECUTABLE`; el segundo `ISC_MIME_MALFORMADO` | H-F4-03: adjuntos dentro de un correo adjunto invisibles |
| `REV-MIM-05` | `filename` repetido con valores distintos; dos `Content-Type` | `ind` | ambos `ISC_MIME_MALFORMADO` | NUEVO-04: ambigüedad entre lectores |
| `REV-POL-01` | política de 25 reglas ADVERTIR con códigos de ~72 caracteres | `evaluar` y `comoAtributos` | 25 coincidentes; el atributo guarda 20; `decision.coincidentes.total = 25` | H-F4-07: estado ilegible por un atributo > 8192 |

**No cubierto:** que `filename` y `name` (o `filename` y `filename*`) **distintos** se detecten (H-DOC-F5F7-05, `08_ANALISIS.md` §4).

---

# 2. `PruebasF5.java` (`fc258fb`)

## 2.0 Ayudantes (A–J común)
| Miembro | Líneas | Qué hace |
|---|---:|---|
| `private PruebasF5()` | 56–57 | impide instancias |
| `CLAVE` | 59 | clave ficticia con la forma `isc_<16>.<43>`; **no es un secreto real** |
| `record Peticion(metodo, ruta, clave, cuerpo)` | 63–64 | petición registrada por el simulado |
| `static final class Simulado implements AutoCloseable` | 67–111 | **backend SIMULADO** con `com.sun.net.httpserver.HttpServer` en `127.0.0.1:<puerto efímero>`; `rutas` = mapa `«MÉTODO ruta» → función` que devuelve `{estado, cuerpo[, cabecera, valor]}`; 404 por defecto; registra cada petición (método, ruta, valor de `X-Incidesec-Api-Key`, cuerpo) |
| `Simulado()` | 72–92 | crea el servidor y su único contexto `/`; cuerpo `String` o `Json.escribir`; `Content-Type: application/json`; longitud −1 si vacío |
| `base()`, `cliente()`, `de(m, r)`, `close()` | 94–110 | URL base; `ClienteIncideSec` con las 3 claves y 3 s de espera; filtrar peticiones; `stop(0)` |
| `static String sha256(String)` | 113–115 | huella hexadecimal (también la usa `PruebasF6`) |
| `POL_ID`, `DES_ID` | 117–118 | UUID fijos de política y despliegue |
| `static String config(accion, activa, condiciones)` | 120–123 | config JSON con las 7 claves exactas, `codigo=retener-lab`, `prioridad=10`, `version=2` |
| `static Map despliegue(id, tipo, config)` | 125–127 | despliegue con `hash = sha256(config)` |
| `static ColaDurable colaCon(dir, remotas)` | 129–132 | cola con `ClasificadorPoliticas(remotas::actual, "INCIDESEC", AnalizadorMensaje::analizar)` |
| `static List eventosDe(Peticion)` | 135–137 | eventos de un lote recibido |
| `static void registrar()` | 139–421 | registra las 16 pruebas |
| `orden(...)`, `texto(Optional)` | 423–429 | orden de prueba; `«ESTADO CODIGO»` o `VACIO` |
| `static List<String> lista(String...)` | 431–433 | **sin llamadores** (código muerto en pruebas, H-DOC-F5F7-08, INFORMATIVO) |

H: el simulado **no es IncideSec**: estas pruebas no demuestran la integración con el backend Spring Boot (condición de F8). J: «¿Por qué no Mockito?» Dependencia nueva; el JDK trae un servidor HTTP.

## 2.1 Las 16 pruebas

| Prueba | Preparación | Acción | Aserciones | Defecto que detecta |
|---|---|---|---|---|
| `F5-JSON-01` | — | `Json.leer` de un documento mixto; 9 entradas malas; `escribir` de un control | ida y vuelta exacta (`-3e2` → `-300`); las 9 lanzan (clave repetida, sobrante, control, 40 niveles, `01`, `+1`, `{"a":}`, `\q`, vacío); `\u0007` escapado | aceptar JSON ambiguo o malformado del backend |
| `F5-CLI-01` | — | `validarBase` con 2 buenas y 6 malas; constructor con clave inválida; `clavesDelEntorno`; `accesoDelEntorno` incompleto | barra final quitada; `localhost`, HTTP a otra IP, `ftp`, usuario, consulta → error; el mensaje **no** contiene la clave; solo ORDENES; acceso incompleto → error | enviar la clave en claro o filtrarla en un error |
| `F5-CLI-02` | `Simulado` con 302 + `Location`, 1 MiB + 10 y una respuesta retrasada 4 s | `get` de cada ruta; ruta `/../admin` | 302 devuelto (1 petición, no sigue); la clave llegó en su cabecera; > 1 MiB → `IOException`; 4 s con espera de 3 → `IOException`; ruta con `..` → error | seguir redirecciones, aceptar respuestas enormes o esperar sin límite **a las cabeceras** (no prueba un cuerpo que gotea: H-DOC-F5F7-03) |
| `F5-OUT-01` | cola con `PoliticasRemotas` vacía; mensaje con texto y PDF | `pendientes`; `Integracion.ciclo` con 200 REGISTRADA; reapertura de la cola | 1 unidad; `smtpQueueId`, `FILTRADO`, `ENTREGAR`, 250, `PENDIENTE`, destinatario; sin campos de Rspamd; `motivoTecnico` con procedencia y `politica.origen=INCIDESEC`; 1 adjunto; 1 POST; 0 pendientes también tras reiniciar | evento sin procedencia, campos de Rspamd rellenos, reenvío tras confirmar |
| `F5-OUT-02` | simulado 503 | `ciclo`; aceptar otro mensaje; `ciclo` inmediato; luego 200 con otra `Integracion` | 1 pendiente tras el 503; la recepción sigue; el segundo `ciclo` **no** llama (backoff); al volver, 0 pendientes y el lote lleva 2 eventos | marcar enviado lo no confirmado o acoplar la recepción al backend |
| `F5-OUT-03` | 2 mensajes; simulado: 400 si el lote trae > 1 evento, si no 200 RECHAZADA `CONFLICTO_IDENTIDAD` | `ciclo` | 3 POST (lote + uno por unidad); 0 pendientes; 2 archivos en `outbox/descartados` | reintento en bucle de un evento inválido |
| `F5-OUT-04` | política remota RECHAZAR `@spam.test`; `observarRechazos(outbox)` | `enviar` de `malo@spam.test`; `pendientes`; `confirmar` | respuesta `550 5.7.1`; 0 aceptados; 1 unidad `RECHAZAR`, 550, `NO_APLICA`, `smtpSesionId` `c<n>-<20>` y sin `smtpQueueId`; 0 tras confirmar | perder el evento de un rechazo o guardar su contenido |
| `F5-POL-01` | config RETENER con `simbolos:[ISC_URL_IP]` y `dominiosDestino` | `tratar`; nueva instancia sobre el mismo directorio; `tratar` del mismo id con `config:"{}"` | CONFIRMADO con el hash; 1 regla con `indicadores=[ISC_URL_IP]`; misma huella tras reiniciar; mismo resultado sin reaplicar | traducción errónea, caché no durable, reaplicación |
| `F5-POL-02` | política vigente; 4 despliegues no evaluables o inválidos; uno con hash `000…` | `tratar` de cada uno | `CONDICION_NO_EVALUABLE:simbolos`, `:puntuacionMinima`, `:spf` (sin autenticación), `CONFIG_INVALIDA`, `HASH_NO_COINCIDE`; la huella vigente no cambia | ignorar condiciones, aceptar contenido alterado |
| `F5-POL-03` | PUBLICAR | DESACTIVAR; manipular `<POL_ID>.json`; nueva instancia | CONFIRMADO y 0 reglas; la caché manipulada lanza `IOException` | arrancar con una caché dañada (más permisivo) |
| `F5-POL-04` | simulado: GET `/politicas` con 1 despliegue y POST resultado 200 | `ciclo`; aceptar un mensaje | el POST lleva `CONFIRMADO` y `hashAplicado`; el mensaje queda `RETENIDO` con `decision.regla=retener-lab` | no aplicar la política descargada al mensaje siguiente |
| `F5-ORD-01` | política RETENER `@retener.test`; un retenido y un pendiente | 11 llamadas a `Ordenes.tratar` y una caída simulada (`cambiarEstado` a mano con `orden.liberar.id`) | `EJECUTADA LIBERADA` (dos veces), `NO_EN_HOLD`, `NO_EN_COLA`, `MENSAJE_DISTINTO`, `ORDEN_INVALIDA`, vacío para un id no UUID, `EJECUTADA RETENIDA`, `YA_EN_HOLD`, y `EJECUTADA LIBERADA` tras la caída | transiciones indebidas, falta de idempotencia, reejecución tras caída |
| `F5-ORD-02` | simulado: GET `/ordenes` con LIBERAR; POST resultado 409; contenido vacío | `ciclo` dos veces | estado `LIBERADO`; el POST lleva `EJECUTADA`/`LIBERADA` | reejecutar por un 409 |
| `F5-CON-01` | mensaje con `Received`, `multipart/alternative` (texto con URL y HTML) y PDF | `contenidoDe` con destinatario en mayúsculas; inexistente; otro destinatario; tras cambiar un bit del original | `LISTO`; sin `received`; asunto; texto con la URL; HTML; `urls` = la URL; 1 adjunto; `COLA_NO_ENCONTRADA`; `MENSAJE_DISTINTO`; `INTEGRIDAD_FALLIDA` | mostrar cabeceras sensibles o un original alterado |
| `F5-CFG-01` | — | `Opciones.desdeArgumentos` con URL e intervalo; 3 entradas malas; vacío | 2000 ms; intervalo 10 fuera de rango; `--tls-obligatorio` sin almacén; clave desconocida → error; vacío = `NINGUNA` | opciones mal validadas |
| `F5-COL-01` | cola con `PREDETERMINADA` y un mensaje | `cambiarEstado` desde un estado incorrecto; desde el correcto; con un atributo ajeno; reapertura | vacío; RETENIDO con el mismo SHA-256; `ajeno.clave` → `IllegalArgumentException`; tras reiniciar, 1 válido y RETENIDO | transición no atómica, contenido tocado, atributos fuera de espacio de nombres |

---

# 3. `PruebasF6.java` (`7baa204`)

## 3.0 Ayudantes (A–J común)
| Miembro | Líneas | Qué hace |
|---|---:|---|
| `private PruebasF6()` | 41–42 | impide instancias |
| `LIMITES`, `BUZONES` | 44–45 | límites de prueba; `buzon@lab.invalid` y `postmaster@lab.invalid` |
| `static String aceptar(cola, destinatarios, texto)` | 48–56 | acepta por la API de la cola (sin SMTP) con sesión `c1` e IP `127.0.0.1`; exige `250` |
| `static ColaDurable cola(dir, p)` | 58–60 | cola en `dir/cola` con `ClasificadorPoliticas(p)` |
| `static EntregaMaildir maildir(c, dir, buzones, reloj)` | 62–64 | entrega a `dir/buzones`, servidor `smtp.lab.invalid`, sin cabeceras extra y con **reloj controlado** |
| `en(dir, buzon, sub)` / `politica(texto)` | 66–72 | archivos de un subdirectorio; política de texto |
| `RETENER_TODO` | 74–75 | política RETENER para `lab.invalid` |
| `static void registrar()` | 77–274 | registra las 9 pruebas |
| `static int visor(args, out)` | 276–280 | llama a `VisorBuzon.listar` por reflexión (es de paquete) |
| clase anónima `PruebasF6$1 implements SistemaArchivos` | 155–188 | 6 métodos: `crear` falla con «disco lleno simulado» mientras `romper` y la ruta contenga `buzones`; `forzar`, `mover`, `sincronizarDirectorio`, `espacioUtil` y `sincronizaDirectorios` delegan en `REAL` |

## 3.1 Las 9 pruebas

| Prueba | Preparación | Acción | Aserciones | Defecto que detecta |
|---|---|---|---|---|
| `F6-ENT-01` | reloj fijo; mensaje a `buzon@` | `ejecutar`; leer la copia; `visor` | 1 archivo `<id>.1.incidesec` en `new/`, `tmp/` vacío; empieza por `Return-Path`/`Received` exactos con `with ESMTP`; `X-IncideSec-Cola` con la huella; termina con el original; `ENTREGADO`, `entrega(1)=ENTREGADO`, SHA-256 original igual, `entrega.1.sha256` de 64; `mensajes/` intacto; visor 0 con cola, huella y asunto | copia sin traza, original modificado, estado incorrecto |
| `F6-ENT-02` | `RETENER_TODO` | `ejecutar`; `Ordenes.tratar` LIBERAR; `ejecutar` | sin copia y `RETENIDO`; tras liberar `LIBERADO` y aún sin copia; luego 1 copia y `ENTREGADO` | entregar un retenido; confundir liberado con entregado |
| `F6-ENT-03` | 2 destinatarios, solo existe `buzon@` | `ejecutar` | `ENTREGADO` y `FALLIDO BUZON_INEXISTENTE`; `ENTREGA_FALLIDA`; el estado escribe `destinatario.1.entrega=ENTREGADO` | marcar todos como entregados |
| `F6-ENT-04` | 2 mensajes; copia previa en `new/` del primero y en `cur/` con banderas (`:2,S`, o `;2,S` en Windows) del segundo | `ejecutar` | 1 en `new/`, 1 en `cur/`; ambos `ENTREGADO` | duplicar tras una caída o tras la lectura del usuario |
| `F6-ENT-05` | `SistemaArchivos` anónimo que falla al crear en `buzones`; reloj fijo | `ejecutar`; desactivar el fallo; `ejecutar` sin avanzar el reloj; avanzar 1 h; `ejecutar` | `PENDIENTE_ENTREGA`, `entrega.intentos=1`, `PENDIENTE`; sin copia antes de tiempo; luego `ENTREGADO` y 1 copia | reintentar en bucle o perder el mensaje |
| `F6-ENT-06` | original con un bit cambiado (mismo tamaño) | `ejecutar` | sin copia; `INTEGRIDAD_FALLIDA`; el original sigue existiendo | entregar o borrar evidencia alterada |
| `F6-ENT-07` | política ADVERTIR; HELO `raro;(x)`, MAIL FROM vacío; otra entrega con cabecera extra `X-A: b\r\nX-Inyectada: 1`; buzón `.oculto@lab.invalid` | `ejecutar` de cada una; constructor | `Return-Path: <>` y `Received: from raro__x_ (`; `X-IncideSec-Advertencia: politica=adv`; con la cabecera con salto, **`conSalto.ejecutar()` ya no lanza** (desde `08c129c`; antes `lanza(IllegalArgumentException.class, conSalto::ejecutar)`) y el otro mensaje sigue `PENDIENTE_ENTREGA`; el buzón no apto lanza | inyección de cabeceras; nombres de buzón peligrosos. Demuestra el aislamiento por mensaje de `EntregaMaildir.ejecutar` (H-DOC-F5F7-01 parte b). **No** comprueba el aviso registrado ni que el mensaje se reintente en cada vuelta (H-F8-04) |
| `F6-OUT-01` | 2 destinatarios, uno sin buzón; `Outbox` | `ejecutar`; `pendientes`; `confirmar`; `pendientes`; `confirmar` | primero solo `<id>.F`; luego `<id>.E` con `ENTREGA`, `ENTREGADO` y `FALLIDO`; 0 al final | informar ENTREGA antes de FILTRADO |
| `F6-REC-01` | mensaje entregado; cola cerrada y reabierta | borrar la copia; `ejecutar` | 1 válido, `ENTREGADO`; no se vuelve a entregar | reentregar tras reiniciar |

---

# 4. `PruebasF7.java` (`a3fcdb7`)

## 4.0 Ayudantes (A–J común)
| Miembro | Líneas | Qué hace |
|---|---:|---|
| `private PruebasF7()` | 62–63 | impide instancias |
| `LOOPBACK`, `LIMITES` | 65–66 | dirección de loopback; límites |
| `ip(s)`, `spf(zona, ip, mailFrom)` | 68–74 | literal → `InetAddress`; `Spf.evaluar` con HELO `cliente.test` y receptor `smtp.lab.invalid` |
| `static String firmar(mensaje, d, s, h, k, ed25519, extra)` | 79–99 | **firmante DKIM solo de prueba** (`relaxed/relaxed`): `bh` del cuerpo relajado; cabecera `DKIM-Signature` con `b=` vacío; datos = cabeceras de `h` relajadas + la firma relajada; firma con `SHA256withRSA` o `Ed25519` sobre el SHA-256; antepone la firma completa |
| `cabeceraRelajada(l)`, `relajado(cuerpo)` | 101–116 | canonicalización relajada independiente (no reutiliza `Dkim`, así compara dos implementaciones) |
| `claveDns(kp, ed25519)` | 118–124 | TXT `v=DKIM1; k=…; p=<base64>`; Ed25519 con los 32 octetos crudos (RFC 8463) |
| `MENSAJE`, `dkim(m, zona)` | 126–131 | mensaje de `ana@correo.ejemplo.test`; `Dkim.verificar` con instante fijo |
| `static Path almacen(dir, clave)` | 136–148 | ejecuta `keytool -genkeypair … -storepass:env ISC_PRUEBA_CLAVE -keypass:env ISC_PRUEBA_CLAVE` del JDK en un directorio temporal, con la contraseña en el **entorno del proceso hijo** (`pb.environment().put`) y no en su línea de órdenes (H-DOC-F5F7-07, `2709d22`; antes `-storepass <clave>`); exige código 0 en ≤ 60 s |
| `clienteConfiado(almacen, clave)` | 148–161 | `SSLSocketFactory` cliente cuyo TrustStore contiene **solo** el certificado de laboratorio |
| `respuesta(r)`, `escribir(o, l)`, `config()` | 164–184 | lee respuestas SMTP multilínea; escribe una línea CR LF; `Configuracion` mínima (puerto efímero, `buzon@lab.invalid`) |
| `static void registrar()` | 189–485 | registra las 14 pruebas |
| `static void registrarRevisionDocumental()` | 488–551 | **nuevo (`08c129c`/`2709d22`)**: registra `REV2-01` a `REV2-05` y `REV3-01` (§4.2); la llama `PruebasSmtp.ejecutar` después de `PruebasF7.registrar()` |
| `metodo(nombre)` | 553–557 | `cuerpoRelajado`/`cuerpoSimple` de `Dkim` por reflexión |

H: claves RSA/Ed25519 y certificados se generan en cada ejecución en directorios temporales; nada de esto se versiona. J: «¿Por qué no hay vector criptográfico fijo de RFC 8463?» No está en el repositorio (pendiente, doc 20 §6).

## 4.1 Las 14 pruebas

| Prueba | Preparación | Acción | Aserciones | Defecto que detecta |
|---|---|---|---|---|
| `F7-SPF-01` | zona con `ip4/24 -all`, `~all`, `?all`, dos registros, `TEMPFAIL`, TXT no SPF | `spf(...)` × 8 | PASS, FAIL, SOFTFAIL, NEUTRAL, NONE, PERMERROR, TEMPERROR, NONE (`a@sinpunto`) | resultados básicos mal calculados |
| `F7-SPF-02` | `include`, `a:/24`, `mx`, `redirect`, `exists:%{ir}.%{v}…`, `ip6:/32` | `spf(...)` × 10 | PASS por include, a/24, mx y redirect; FAIL fuera; PASS/FAIL de la macro; PASS IPv6; ip6 no casa con IPv4; PASS con `::ffff:203.0.113.5` | mecanismos, CIDR, macros, IPv4 mapeada |
| `F7-SPF-03` | 12 `include` encadenados; 3 `a:` vacíos; `include` sin registro; `foo:bar` | `spf(...)` × 4 | PERMERROR × 4 | amplificación DNS y mecanismos desconocidos aceptados |
| `F7-SPF-04` | `cliente.test` autoriza 127.0.0.1 | `evaluar` con MAIL FROM vacío; `evaluarHelo` con nombre y con `[127.0.0.1]` | PASS con dominio `cliente.test`; HELO PASS; literal → NONE | identidad de rebote mal tomada |
| `F7-DKIM-01` | vector de RFC 6376 §3.4.5 | `cuerpoRelajado`, `cuerpoSimple`, vacíos; `cabeceraRelajada("A: X")` | ` C\r\nD E\r\n`; ` C \r\nD \t E\r\n`; `\r\n`; ``; `a:X` | canonicalización incorrecta |
| `F7-DKIM-02` | RSA-2048 y Ed25519 nuevas; zona con sus claves | firmar y verificar; alterar cuerpo; alterar asunto; cambiar blancos; mensaje sin firma | PASS (RSA y Ed25519) con `d=ejemplo.test`; `CUERPO_ALTERADO`; `FIRMA_NO_VALIDA`; PASS con relaxed; `resumen` NONE | verificación criptográfica errónea |
| `F7-DKIM-03` | claves revocada, de 512 bits y `TEMPFAIL` | firmar con cada variante | `CLAVE_REVOCADA`, `ALGORITMO_NO_ACEPTADO` (rsa-sha1), `CLAVE_CORTA`, `L_NO_ADMITIDO`, `FROM_NO_FIRMADO`, `CADUCADA` (`x=1000`), TEMPERROR | aceptar firmas débiles o inválidas. **No** comprueba qué `d=`/`s=` se devuelven en esos PERMERROR (H-DOC-F5F7-01) |
| `F7-DMARC-01` | `_dmarc.ejemplo.test p=reject`; `_dmarc.estricto.test` con `adkim=s; aspf=s` | `Dmarc.evaluar` × 5 | PASS relajado por árbol (`organizacional=ejemplo.test`, `DKIM_ALINEADO`); SPF PASS de `otro.test` → FAIL con disposición `reject`; estricto FAIL desde un subdominio; estricto PASS por SPF igual; NONE sin registro | alineación mal calculada |
| `F7-DMARC-02` | `t=y`, `TEMPFAIL`, `v=` no primera, `p=bogus`, PSD con `np=reject; psd=y` | `Dmarc.evaluar` × 8 | PERMERROR (dos `From`; dos dominios); TEMPERROR; disposición `quarantine`; NONE; NONE; `org.psd` y `reject` para un inexistente; `quarantine` para uno existente | registros mal interpretados, `np`/`psd` |
| `F7-POL-01` | política `dmarc=FAIL → RECHAZAR`; zona con `bueno.test` y `ejemplo.test`; `Autenticador`; cola con clasificador autenticado | cargar la política sin autenticación; enviar uno suplantado y uno bueno con un AR falso; entregar; `PoliticasRemotas(…, true).tratar` con `dmarc` | sin autenticación la política es inválida; 550 al suplantado; `spf=PASS`, `dmarc=PASS`, `dkim=NONE`; copia con el `Authentication-Results` propio exacto y el falso renombrado a `X-IncideSec-AR-Externo`; el original conserva el AR; la política remota con `dmarc` se CONFIRMA | decisión sin autenticación real; AR falsificado tomado por propio. **No** prueba un AR falso plegado tras el authserv-id (H-DOC-F5F7-02) |
| `F7-POL-02` | política `dkim=PASS → RETENER` | `evaluar` sin resultados, con PASS y con TEMPERROR | `PREDETERMINADA`, `ok`, `PREDETERMINADA` | que lo no evaluado o TEMPERROR cuente como PASS |
| `F7-TLS-01` | almacén de laboratorio con contraseña aleatoria; servidor con TLS obligatorio | sesión completa: EHLO, MAIL, STARTTLS, *handshake* con cliente que confía solo en ese certificado, MAIL, EHLO, MAIL, RCPT, DATA, STARTTLS | `250-STARTTLS`; `530`; `220`; TLS 1.2 o 1.3; `503` (falta EHLO); sin `STARTTLS` en el nuevo EHLO; `250` × 2; id con `autenticacion.tls` que empieza por `TLSv1.`; `503 TLS already active` | no reiniciar el estado, anunciar STARTTLS dentro de TLS, aceptar MAIL sin TLS |
| `F7-TLS-02` | servidor con TLS no obligatorio y `SIN_PERSISTENCIA_F1` | cliente con el TrustStore por defecto; inyección `STARTTLS\r\nMAIL…`; `EHLO` en claro tras el 220 | el cliente lanza `SSLException`; `554 … data after STARTTLS` y conexión cerrada; tras un *handshake* inválido nunca llega una respuesta SMTP en claro | volver a texto plano; inyección de comandos |
| `F7-TLS-03` | almacén válido | `cargar` con otra contraseña; con un archivo inexistente; servidor sin TLS | `IOException` × 2; EHLO sin `STARTTLS`; `502` | arrancar con un almacén erróneo; anunciar lo no configurado |

## 4.2 Las 6 pruebas de la revisión documental (`PruebasF7.registrarRevisionDocumental`, 488–551)

| Prueba | Preparación | Acción | Aserciones | Defecto que detecta |
|---|---|---|---|---|
| `REV2-01` (H-01) | mensaje con `DKIM-Signature: …a=rsa-sha1; d=x,y; s=x pass; …` y zona vacía; `Autenticador` con `Zona.desde("")` | `evaluar` y, con los atributos en un `Metadatos` de ejemplo (`PENDIENTE_ENTREGA`), `Autenticador.cabecera` | `autenticacion.dkim` = `PERMERROR`; la cabecera contiene `dkim=permerror` y **no** `dkim=pass` | selector/dominio manipulado que fabrica un `pass` o rompe `cabecera` (H-DOC-F5F7-01) |
| `REV2-02` (H-02) | `EntregaMaildir.neutralizar` por reflexión (`setAccessible`) con tres `Authentication-Results` propios: plegado, con comentario `(x)` y en mayúsculas/minúsculas mezcladas; uno de `otro.test` | `neutralizar` | los tres empiezan por `X-IncideSec-AR-Externo:`; el ajeno queda **idéntico** | AR falsificado que sobrevive a la neutralización (H-DOC-F5F7-02) |
| `REV2-03` (H-05) | multipart con una parte `application/octet-stream; name="factura.exe"` y `Content-Disposition: attachment; filename="factura.pdf"` | `AnalizadorMensaje.analizar` | indicadores contienen `ISC_ADJUNTO_EJECUTABLE` **y** `ISC_MIME_MALFORMADO` | evasión por nombres distintos (H-DOC-F5F7-05; solo `filename` frente a `name`) |
| `REV2-04` (H-03) | `HttpServer` del JDK en loopback que envía cabeceras con `Content-Length: 100`, escribe `{` y duerme 8 s; `ClienteIncideSec` con `timeout` 700 ms | `get("/ordenes", ORDENES)` | lanza `IOException` y tarda menos de 5000 ms | cuerpo que gotea bloqueando el hilo (H-DOC-F5F7-03). **No** comprueba que el hilo de fondo termine |
| `REV2-05` (H-04) | — | `Json.leer("\"\\u+041\"")` | lanza `IllegalArgumentException` | `\u` con signo (H-DOC-F5F7-04) |
| `REV3-01` (H-10) | `Zona.desde("a.test TXT \"x\"\n")` | `conPresupuesto(z, 60_000, 2)`: `txt`, `existe`, `txt`; `conPresupuesto(z, -1, 100).mx` | `["x"]`; la tercera consulta lanza `Temporal`; con plazo negativo, la primera lanza `Temporal` | presupuesto DNS que no se agota (H-DOC-F5F7-10) |

Los números 01 a 05 y el nombre «REV2» vienen del código (revisión 2 = hallazgos H-DOC-F5F7 de la documentación); `REV3-01` es la tercera tanda. H: cada prueba usa objetos de prueba temporales; ninguna escribe en PostgreSQL. I: se registran en `PruebasSmtp.ejecutar`. J: «¿`REV2-02` es una prueba de caja negra?» No: llama a un método de paquete por reflexión; si se renombra `neutralizar`, la prueba falla por `NoSuchMethodException`.

---

# 5. Lo que estas pruebas NO demuestran

- Integración con el **backend real** (Spring Boot + PostgreSQL): solo simulado.
- Comportamiento en **Ubuntu** (enlaces simbólicos, `fsync` de directorios, permisos POSIX reales).
- `ResolutorDns.Jndi` contra DNS reales.
- Los defectos H-DOC-F5F7-01, 02, 03, 04, 05 y 10 **sí** tienen prueba desde `08c129c`/`2709d22` (`REV2-01`..`05`, `REV3-01`), pero ninguna cubre: `filename` frente a `filename*`, el hilo de fondo de `ClienteIncideSec.enviar`, un DNS real (`Jndi`) ni el efecto del truncado a 100 caracteres de `ficha` sobre un dominio legítimo largo.
- La integración con el backend real de F8 (las pruebas de `PruebasF8` usan el doble `PruebasF5.Simulado`).
- Cobertura de código: no se mide (sin JaCoCo, dependencia no aprobada).

# 6. Cómo explicarlo en voz alta (≈ 1 minuto)

«Las pruebas de F5 a F7 siguen el mismo marco propio sin JUnit. Para F5 levanto un backend simulado con el servidor HTTP del JDK y compruebo el contrato: qué eventos salen, que no se rellenan los campos de Rspamd, que un 503 no marca nada, que un evento inválido se descarta, que las políticas se traducen o fallan con un código y que las órdenes son idempotentes. Para F6 entrego en buzones temporales con un reloj controlado y un sistema de archivos que falla a propósito. Para F7 genero claves RSA y Ed25519 y un certificado de laboratorio en cada ejecución, uso una zona DNS de texto y pruebo SPF, DKIM, DMARC y STARTTLS de extremo a extremo por socket. Tras la revisión añadí seis pruebas de regresión, una por hallazgo corregido (`REV2-01` a `05` y `REV3-01`). El coordinador ejecutó la suite completa en Windows: 189 correctas y una omitida, de 190 registradas; en Ubuntu siguen pendientes.»

# 7. Preguntas difíciles

1. **¿Probaste contra IncideSec real?** No; el «backend» es un simulado. Es la condición de F8.
2. **¿Por qué una prueba omitida?** `F2-RUT-01` necesita crear enlaces simbólicos, que Windows no permite sin privilegio; en Ubuntu debe ejecutarse.
3. **¿Cómo pruebas el *backoff* sin esperar minutos?** `F5-OUT-02` llama a `ciclo()` dos veces seguidas y comprueba que la segunda no hace petición; en F6 se inyecta el reloj.
4. **¿Tus pruebas encontrarían el defecto de `Authentication-Results`?** Antes no; desde `08c129c` `REV2-01` firma con `d=x,y; s=x pass` y exige `dkim=permerror`, y `REV2-02` cubre el plegado y el comentario.
5. **¿`REV2-04` demuestra que no queda ningún hilo colgado?** No: mide que `get` lanza `IOException` en menos de 5 s con un servidor que gotea; el hilo de fondo se cierra al cerrar el flujo, pero eso no se aserta.

**Errores a evitar:** decir que el documentador ejecutó las pruebas; presentar el backend simulado como IncideSec; decir que 189/190 es validación en Ubuntu (son pruebas de Windows con servicios simulados).
