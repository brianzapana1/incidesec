# F6 — `entrega/`: `EntregaMaildir` y `VisorBuzon`

> **Historial (2026-11-25):** A–J escrito sobre `a3fcdb7`. **`08c129c`** cambió `ejecutar` (captura `RuntimeException` por mensaje, §1.4) y la expresión de `neutralizar` (§1.8), y con ello cerró H-DOC-F5F7-01 (parte b) y H-DOC-F5F7-02 (§3). **F8** (`767a315`) no cambia este archivo, pero sí lo que `ejecutar` ve: los estados `PENDIENTE_EVALUACION` y `BLOQUEADO` nunca se entregan (§1.4). Líneas actuales de `8f3c21a`: `EntregaMaildir.java` tiene 278.
>
> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-25, commit `7baa204`; F7 añade `with ESMTPS`, `Authentication-Results` y `neutralizar` en `a3fcdb7`).** **PENDIENTE DE VALIDACIÓN UBUNTU** (la durabilidad del renombrado en `new/` depende del `fsync` de directorio, que Windows no hace). Código leído con `git show a3fcdb7:<ruta>`; líneas de `a3fcdb7`; inventario contrastado con `javap -p`. Diseño, alternativas y cabeceras: `../19_IMPLEMENTACION_F6_ENTREGA.md` (no se repite).

| Archivo | Líneas | Contenido explícito |
|---|---:|---|
| `entrega/EntregaMaildir.java` | 278 | clase, interfaz `CabecerasExtra` (`para`), constructor y 9 métodos |
| `entrega/VisorBuzon.java` | 73 | clase, constructor privado y 3 métodos |

Implícitos: ninguno relevante (no hay records ni enums). `javap` muestra un inicializador estático en cada clase (patrones y formato de fecha), fuera del recuento.

Dependencias: `entrega` importa `cola` (`ColaDurable`, `EstadoMensaje`, `Metadatos`, `SistemaArchivos`). No importa `integracion` ni `autenticacion`: las cabeceras de autenticación entran por la interfaz `CabecerasExtra`, que `Principal.main` rellena con `md -> Autenticador.cabecera(md, config.nombreServidor())`.

---

# 0. Conceptos

**Maildir**
1. Una carpeta por buzón donde cada correo es un archivo.
2. Formato de almacén con `tmp/`, `new/` y `cur/`: el escritor crea en `tmp/`, fuerza al disco y **renombra** a `new/`; el lector mueve a `cur/` con un sufijo de banderas (`:2,S` = visto).
3. Un casillero de correos: el cartero deja la carta dentro de un sobre cerrado y solo la mete en el casillero cuando está completa.
4. Que nadie lea un correo a medio escribir y que no hagan falta cerrojos.
5. `EntregaMaildir.publicar`; nombre determinista `<id>.<n>.incidesec`.
6. D-SMTP-F6-01: sin dependencias, verificable archivo a archivo, autorizado.
7. `rename(2)` es atómico dentro del mismo sistema de archivos; el `fsync` del directorio hace durable el nombre nuevo (solo POSIX).
8. mbox (un archivo por buzón: requiere cerrojos), LMTP a Dovecot (no autorizado).
9. Un lector podría ver mensajes truncados o habría que coordinar con cerrojos.
10. «Maildir no es IMAP: es almacenamiento; el visor lo lee en la misma máquina.»

**MTA, MDA y MUA**
1. Quien transporta, quien deposita y quien lee el correo.
2. *Mail Transfer Agent* (SMTP entre servidores), *Mail Delivery Agent* (escribe en el buzón final) y *Mail User Agent* (cliente de correo que lee).
3. Camión de reparto, cartero que deja la carta, persona que la abre.
4. Separar responsabilidades: aceptar ≠ entregar ≠ leer.
5. `SesionSmtp` + `ColaDurable` hacen de MTA receptor; `EntregaMaildir` hace de MDA; `VisorBuzon` simula un MUA mínimo de solo lectura.
6. Cada papel tiene sus normas (RFC 5321 para el MTA; la traza `Received` y `Return-Path` la añade la entrega final, §4.4).
7. El MDA solo actúa sobre mensajes ya aceptados y decididos (`PENDIENTE_ENTREGA` o `LIBERADO`).
8. Delegar el MDA en Dovecot (no autorizado).
9. Sin MDA el correo se aceptaría pero nunca llegaría a un buzón.
10. «LIBERADO no es entregado: entregar es otro hecho, con su propio evento ENTREGA.»

---

# 1. `EntregaMaildir.java`

**Dónde vive:** `smtp/src/main/java/com/incidesec/smtp/entrega/EntregaMaildir.java`. **Por qué:** entregar en buzones de laboratorio todo lo que la política deja para entrega, con estado por destinatario y sin duplicados tras una caída. **Quién lo llama:** `Principal.main` (construcción, líneas 115–116; `maildir::ejecutar` como `Integracion.Paso`), `Integracion.ciclo` → canal ENTREGA (línea 98), pruebas `PruebasF6` y `F7-POL-01`. **A quién llama:** `ColaDurable.identificadores/leer/contenido/cambiarEstado/sistemaArchivos`, `Metadatos.entrega/con/atributos`, `SistemaArchivos.crear/forzar/mover/sincronizarDirectorio`, `CabecerasExtra.para` (en producción `Autenticador.cabecera`). **Datos:** `<raíz>/<dirección>/{tmp,new,cur}/`, atributos `entrega.<n>.estado|sha256|motivo`, `entrega.intentos`, `entrega.siguiente`, `entrega.instante`. **Controles:** buzones 0700 sin enlaces simbólicos; dirección apta como directorio (`BUZON`); SHA-256 del original antes de entregar; HELO saneado; cabeceras extra sin CR/LF; copia 0600 (`SistemaArchivos.Real.crear`); el original de `mensajes/` nunca se modifica.

## 1.0 La clase `public final class EntregaMaildir` (49–274)
- **A.** Final. Constantes: `LOG`; `BUZON` = `[a-z0-9_+-][a-z0-9._+-]{0,63}@[a-z0-9-]+(\.[a-z0-9-]+)+` (paquete); `MAX_INTENTOS = 8`; `ESPERA_BASE = 30 s`; `FECHA` (`EEE, d MMM yyyy HH:mm:ss Z`, inglés, UTC); `HELO_SEGURO` = `[^A-Za-z0-9.:\[\]-]`. Campos finales `cola`, `fs`, `raiz`, `servidor`, `extra`, `reloj`.
- **B.** MDA Maildir de laboratorio. **C–F.** Ver métodos.
- **G.** `new EntregaMaildir(cola, Path.of("buzones"), "smtp.lab.invalid", Set.of("buzon@lab.invalid"), md -> List.of(), Instant::now)`.
- **H.** Reloj inyectable (`Supplier<Instant>`) para probar las esperas sin dormir.
- **I.** `F6-ENT-01` a `07`, `F6-OUT-01`, `F6-REC-01`, `F7-POL-01`. **J.** «¿Hay cuotas por buzón?» No (laboratorio, doc 19 §6).

## 1.1 `@FunctionalInterface public interface CabecerasExtra { List<String> para(Metadatos md); }` (61–64)
A: interfaz pública funcional, un método abstracto. B: cabeceras propias para la copia. C: metadatos del mensaje. D: devuelve líneas completas sin CR/LF. E: la llama `copia`; la implementa `Autenticador.cabecera` (F7) o una lambda vacía. F: una línea con CR o LF hace que `copia` lance `IllegalArgumentException`. G: `["Authentication-Results: smtp.lab.invalid; spf=pass …"]`. H: desacopla `entrega` de `autenticacion`. I: `F6-ENT-07`, `F7-POL-01`. J: «¿Por qué no admitir cabeceras plegadas?» Una cabecera con salto es un error de programación y una vía de inyección.

## 1.2 `public EntregaMaildir(ColaDurable cola, Path raiz, String servidor, Set<String> destinatarios, CabecerasExtra extra, Supplier<Instant> reloj)` (77–95)
- **A.** Constructor público; `IOException`; `IllegalArgumentException`.
- **B.** Preparar la raíz y un buzón por dirección permitida.
- **C.** Cola, raíz (`--buzones`), nombre del servidor (para `Received`), direcciones de `--destinatarios`, cabeceras extra, reloj.
- **D.** 1) guarda campos y `fs = cola.sistemaArchivos()`; 2) `raiz = directorio(raiz)`; 3) por dirección: minúsculas; si no casa con `BUZON` o contiene `..` → `IllegalArgumentException("destinatario no apto como buzon local: …")`; 4) `directorio(raiz/<dir>)` y sus `tmp`, `new`, `cur`.
- **E.** `Principal.main` (líneas 115–116), pruebas.
- **F.** `IOException` (enlace, no directorio) e `IllegalArgumentException` → `Principal` sale con 3 tras cerrar la cola (líneas 121–125).
- **G.** `.oculto@lab.invalid` → error (`F6-ENT-07`).
- **H.** Una dirección no puede empezar por punto ni contener `/` o `..`: el nombre del buzón se usa como nombre de directorio.
- **I.** `F6-ENT-07`. **J.** «¿Se crean buzones para cualquier destinatario?» No, solo los de `--destinatarios`; otro destinatario da FALLIDO `BUZON_INEXISTENTE`.

## 1.3 `private static Path directorio(Path d)` (97–111)
A: privado estático; `IOException`. B: crear o validar un directorio privado. C: ruta. D: enlace simbólico → error; `createDirectories` si no existe; no directorio → error; `rwx------` en POSIX. E: constructor. F: `IOException("buzones: enlace simbolico en …")` y «se esperaba un directorio». G: `buzones/buzon@lab.invalid/new` 0700. H: un enlace llevaría la entrega fuera de la raíz. I: `F6-ENT-07` (indirecta). J: «¿Y un enlace en un nivel intermedio de `raiz`?» `isSymbolicLink` solo mira el último componente; la raíz la elige el operador.

## 1.4 `public void ejecutar()` (114–131)
> **Historial (`08c129c`):** `entregar(md.get())` pasa a ir dentro de un `try/catch (RuntimeException)` (líneas 123–127). Antes una `RuntimeException` salía de `ejecutar` y cortaba la vuelta.
A: público; `IOException`. B: una vuelta de entrega. C: ninguno. D: por cada id de `cola.identificadores()` (orden alfabético): `cola.leer` (error → se salta); si el estado es `PENDIENTE_ENTREGA` o `LIBERADO` y `toca(md)` → `entregar(md)` dentro del `try` descrito en F. Cualquier otro estado (`RETENIDO`, `PENDIENTE_EVALUACION`, `BLOQUEADO`, `ENTREGADO`…) se ignora: con la evaluación obligatoria (F8) **nada llega aquí sin el veredicto `ENTREGAR`/`LEGITIMO`** o una orden LIBERAR sobre un retenido liberable. E: `Integracion.ciclo` (canal ENTREGA), pruebas. F: `IOException` del listado y la que lance `entregar` (lectura del original o `cambiarEstado`): **interrumpe la vuelta entera**. Una `RuntimeException` de `entregar` (p. ej. `IllegalArgumentException` de una cabecera extra con salto) **ya no**: se registra `entrega: error inesperado con <id> (<clase>); se reintentara` y se sigue con el siguiente. Como ese mensaje no recibe `entrega.intentos` ni `entrega.siguiente`, **se reintenta en cada vuelta sin espera** (ver H-F8-04, §3). G: RETENIDO no se entrega (`F6-ENT-02`); `PENDIENTE_EVALUACION` tampoco (`F8-EVA-01`). H: `RETENIDO` nunca se entrega; solo una orden LIBERAR lo habilita. I: `F6-ENT-*` (`F6-ENT-07` comprueba que `conSalto.ejecutar()` ya no lanza y que el otro mensaje sigue `PENDIENTE_ENTREGA`), `F8-EVA-01`, `F8-EVA-04`. J: «¿Qué pasa si un mensaje hace fallar siempre `entregar`?» Desde `08c129c` no bloquea a los demás (**H-DOC-F5F7-01 parte b, corregido**); sí queda reintentándose en cada vuelta y registrando un aviso (H-F8-04).

## 1.5 `private boolean toca(Metadatos md)` (129–136)
A: privado. B: ¿llegó el momento del siguiente intento? C: metadatos. D: `entrega.siguiente` ausente → sí; si no, `!Instant.parse(s).isAfter(reloj.get())`; ilegible → sí. E: `ejecutar`. F: no lanza. G: tras un fallo temporal, la vuelta inmediata no reintenta (`F6-ENT-05`). H: un atributo ilegible no debe bloquear la entrega para siempre. I: `F6-ENT-05`. J: «¿`entrega.siguiente=""`?» Se borra al terminar (`Metadatos.con` elimina los valores vacíos).

## 1.6 `void entregar(Metadatos md)` (139–202)
- **A.** Paquete; `IOException`.
- **B.** Entregar a cada destinatario pendiente y anotar todo en **una** transición de estado.
- **C.** Metadatos del mensaje.
- **D.** 1) lee el original; `integro` = tamaño y SHA-256 coinciden; 2) por destinatario `n` con `entrega(n) = PENDIENTE`: si no íntegro, dirección no apta o sin `new/` → `FALLIDO` con motivo `INTEGRIDAD_FALLIDA` o `BUZON_INEXISTENTE`; si no: `copia(...)` (fuera del `try`), nombre `<id>.<n>.incidesec`; en `try`: si no `yaEntregado` → `publicar`; anota `ENTREGADO` y `entrega.<n>.sha256` de la copia; `IOException` → `temporal = true` y aviso; 3) `previsto = md.con(md.estado(), cambios)`; calcula si quedan pendientes o fallidos; 4) pendientes y temporal → `entrega.intentos+1`; con 8 → todos los pendientes `FALLIDO REINTENTOS_AGOTADOS`; si no, `entrega.siguiente = ahora + 30 s × 2^min(intentos,10)`; 5) sin pendientes → `ENTREGA_FALLIDA` si hubo fallidos, si no `ENTREGADO`, `entrega.instante`, `entrega.siguiente=""`; 6) sin cambios → sale; 7) `cola.cambiarEstado(id, {estado actual}, nuevo, cambios)`; registro.
- **E.** `ejecutar`, pruebas.
- **F.** `IOException` al leer el original o al cambiar el estado; `IllegalArgumentException` de `copia` (cabecera con salto) y cualquier `RuntimeException` de `CabecerasExtra.para` se propagan **a `ejecutar`, que desde `08c129c` las captura por mensaje** (§1.4).
- **G.** Dos destinatarios, uno sin buzón → `ENTREGADO` + `FALLIDO BUZON_INEXISTENTE` → `ENTREGA_FALLIDA` (`F6-ENT-03`).
- **H.** Una transición por vuelta: el estado nunca queda a medias entre destinatarios. La integridad se comprueba antes de entregar: un original alterado no se entrega y **no se borra** (evidencia).
- **I.** `F6-ENT-01` a `07`, `F6-REC-01`. **J.** «¿Por qué la espera empieza en 30 s?» Fallos de disco o permisos no se arreglan en un segundo; con 8 intentos el último llega a unos 64 min.

## 1.7 `byte[] copia(Metadatos md, byte[] original, String buzon)` (205–227)
- **A.** Paquete.
- **B.** Construir la copia entregada: cabeceras de traza + original (con los `Authentication-Results` falsos neutralizados).
- **C.** Metadatos, original, buzón (dirección en minúsculas).
- **D.** 1) `Return-Path: <remitente>` (vacío → `<>`); 2) `Received: from <HELO saneado> ([<ip>])` + `\tby <servidor> (IncideSec-SMTP) with ESMTPS|ESMTP id <id>` (ESMTPS si existe `autenticacion.tls`) + `\tfor <buzón>; <fecha de aceptación>`; 3) por cada línea de `extra.para(md)`: si contiene CR o LF → `IllegalArgumentException`; si no, se añade; 4) si `decision.accion = ADVERTIR` → `X-IncideSec-Advertencia: politica=<regla>`; 5) `X-IncideSec-Cola: <id>; sha256-original=<huella>`; 6) cabeceras en US-ASCII + `neutralizar(original, servidor)`.
- **E.** `entregar`. **F.** `IllegalArgumentException` (cabecera con salto).
- **G.** `Return-Path: <a@origen.test>\r\nReceived: from cliente.test ([127.0.0.1])\r\n\tby smtp.lab.invalid (IncideSec-SMTP) with ESMTP id …` (`F6-ENT-01`); HELO `raro;(x)` → `raro__x_` (`F6-ENT-07`).
- **H.** RFC 5321 §4.4: la entrega final añade `Return-Path` y la traza `Received`; se fecha con la aceptación. Las cabeceras se anteponen: no alteran las firmadas por DKIM ni el cuerpo.
- **I.** `F6-ENT-01`, `F6-ENT-07`, `F7-POL-01`, paso 7 de `validar-f5-f7-ubuntu.sh` (PENDIENTE). **J.** «¿La IP del cliente aparece en la copia?» Sí, en `Received` (obligación de traza); el registro del servidor ya no la lleva (NUEVO-08).

## 1.8 `static byte[] neutralizar(byte[] original, String servidor)` (238–245)
> **Historial (`08c129c`):** el patrón cambió de `(?:[ \t;]|\r$)` a `(?:[ \t;(]|$)` (H-DOC-F5F7-02). Antes la rama `\r$` era inalcanzable.
- **A.** Paquete estático. **B.** RFC 8601 §5: renombrar en la copia los `Authentication-Results` que llegan con **nuestro** authserv-id.
- **C.** Original y nombre del servidor.
- **D.** 1) texto ISO-8859-1; 2) cabeceras hasta el primer `\r\n\r\n`; 3) patrón `(?im)^Authentication-Results:(?=[ \t]*<servidor>(?:[ \t;(]|$))` → `X-IncideSec-AR-Externo:`; el `(?m)` hace que `$` case antes de un fin de línea, y en Java **ese fin de línea incluye `\r\n` como una unidad: `$` casa antes del `\r`**, de modo que un authserv-id seguido de salto de línea (plegado o no) también se neutraliza; el `(` admite un comentario RFC 5322 justo después del nombre; el `Pattern.quote` evita que el nombre se interprete como expresión; 4) sin cambios → el original tal cual; si no, cabeceras nuevas + cuerpo.
- **E.** `copia`. **F.** No lanza.
- **G.** `Authentication-Results: smtp.lab.invalid; dmarc=pass (falsificado)` → `X-IncideSec-AR-Externo: smtp.lab.invalid; dmarc=pass (falsificado)`; el original de la cola sigue igual (`F7-POL-01`). Con el cambio también: `…: smtp.lab.invalid\r\n\tdkim=pass` (plegado), `…: smtp.lab.invalid (x); dmarc=pass` y `authentication-results: SMTP.LAB.INVALID; spf=pass` (mayúsculas: `(?i)`); un authserv-id ajeno (`otro.test`) no se toca (`REV2-02`).
- **H.** Ningún lector debe tomar un resultado ajeno como propio; solo se toca la copia.
- **I.** `F7-POL-01` (caso con `;`) y `REV2-02` (plegado, comentario, mayúsculas y authserv-id ajeno; llama al método por reflexión).
- **J.** «¿Cubre todas las formas?» Las de `REV2-02`. Sigue sin cubrir un authserv-id con un sufijo de dominio (`smtp.lab.invalid.otro`: la comprobación exige espacio, `;`, `(` o fin de línea justo después del nombre, así que **no** se neutraliza, y es correcto porque ya es otro nombre) ni una cabecera cuyo nombre se escriba con espacios antes de `:` (RFC 5322 lo prohíbe; **POR_VERIFICAR** cómo la trata un lector concreto). **H-DOC-F5F7-02 corregido en `08c129c`.**

## 1.9 `private static boolean yaEntregado(Path buzon, String nombre)` (243–251)
A: privado estático; `IOException`. B: ¿la copia ya existe? C: buzón y nombre determinista. D: existe `new/<nombre>` → sí; si no, `DirectoryStream(cur, nombre + "*")` con alguna entrada → sí. E: `entregar`. F: `IOException`. G: copia en `cur/` con `:2,S` (`;2,S` en Windows) → no se duplica (`F6-ENT-04`). H: el nombre determinista permite reconocer una entrega anterior a una caída; los ids son `[0-9A-Z]`, sin metacaracteres de *glob*. I: `F6-ENT-04`. J: «¿Y si el usuario borra la copia antes de que se anote?» Se vuelve a crear: aún no constaba como entregada (doc 19 §6).

## 1.10 `private void publicar(Path buzon, String nombre, byte[] copia)` (253–265)
A: privado; `IOException`. B: publicar en Maildir. C: buzón, nombre, octetos. D: borra un `tmp/<nombre>` previo (nunca fue visible); `fs.crear(tmp/<nombre>)` (CREATE_NEW, 0600); escribe; `fs.forzar`; `fs.mover(tmp → new)` (nunca reemplaza); `fs.sincronizarDirectorio(new)`. E: `entregar`. F: `IOException` (temporal → reintento). G: copia en `new/` con permisos 600 (paso 7 del guion Ubuntu, PENDIENTE). H: «escribir en tmp, forzar, renombrar, forzar el directorio» = convención Maildir + durabilidad de F2. I: `F6-ENT-01`, `05`. J: «¿Qué pasa si se corta la luz tras el `rename`?» En Linux, el `fsync` de `new/` lo hace durable; la prueba de corte real no se ha hecho.

## 1.11 `static String sha256(byte[] b)` (267–273)
A: paquete estático. B: huella hexadecimal. C: octetos. D: `MessageDigest` + `HexFormat`. E: `entregar`, `VisorBuzon.listar`. F: `IllegalStateException` imposible en un JDK. G: huella de 64 caracteres. H: mismo formato que el estado. I: `F6-ENT-01`. J: «¿Por qué se guarda la huella de la copia?» Relaciona copia y original (`entrega.<n>.sha256` y `X-IncideSec-Cola`).

---

# 2. `VisorBuzon.java`

**Dónde vive:** `entrega/VisorBuzon.java`. **Por qué:** demostrar la **lectura** en el destino sin IMAP ni webmail. **Quién lo llama:** el operador con `java -cp incidesec-smtp-<v>.jar com.incidesec.smtp.entrega.VisorBuzon <raíz> <dirección>` (paso 7 de `validar-f5-f7-ubuntu.sh`); `PruebasF6.visor` por reflexión (`listar`). **A quién llama:** `EntregaMaildir.BUZON` y `EntregaMaildir.sha256`. **Datos:** archivos de `new/` y `cur/`. **Controles:** solo lee; no mueve a `cur/`; dirección validada con `BUZON`; buzón enlazado → «buzon inexistente»; asunto sin controles y ≤ 200; solo los primeros 16 KiB se examinan para las cabeceras.

## 2.0 La clase `public final class VisorBuzon` (22–73)
A: final; `COLA` = `(?m)^X-IncideSec-Cola: ([0-9A-Z]{20}); sha256-original=([0-9a-f]{64})$`, `ASUNTO` = `(?im)^Subject:([^\r\n]{0,200})`. B: visor de laboratorio. C–F: ver métodos. G: ver 2.3. H: no abre enlaces ni adjuntos. I: `F6-ENT-01`. J: «¿Es un cliente de correo?» No; solo lista.

## 2.1 `private VisorBuzon()` (27–28)
A: constructor privado. B: impedir instancias. C–D: vacío. E: nadie. F: no aplica. G: —. H: clase de utilidades. I: ninguna. J: «¿Por qué?» Solo tiene métodos estáticos.

## 2.2 `public static void main(String[] args)` (30–32)
A: público estático; `IOException`. B: punto de entrada. C: `<raíz> <dirección>`. D: `System.exit(listar(args, System.out))`. E: la JVM. F: código 0 (buzón existe) o 2 (uso o buzón inexistente); una `IOException` termina con traza y código 1 de la JVM. G: `… VisorBuzon /tmp/buzones buzon@lab.invalid`. H: separar `main` de `listar` permite probar sin `System.exit`. I: `F6-ENT-01` (vía `listar`). J: «¿Por qué `-cp` y no `-jar`?» El `Main-Class` del JAR es `Principal`.

## 2.3 `static int listar(String[] args, PrintStream out)` (34–59)
- **A.** Paquete estático; `IOException`. **B.** Listar los mensajes de un buzón.
- **C.** Argumentos y salida.
- **D.** 1) dos argumentos y dirección con `BUZON` o «uso: …» y 2; 2) `new/` debe ser directorio y el buzón no enlace o «buzon inexistente» y 2; 3) por `new` y `cur`, por archivo regular (ordenado): lee, toma 16 KiB como cabeceras, imprime `sub/nombre sha256=<huella>` + `cola=<id> sha256-original=<h>` (o «(sin traza IncideSec)») + `asunto=<texto sin controles>`; 4) «N mensaje(s)» y 0.
- **E.** `main`, `PruebasF6.visor`.
- **F.** `IOException` de lectura.
- **G.** `new/ABC….1.incidesec sha256=… cola=ABC… sha256-original=… asunto=prueba` y `1 mensaje(s)` (`F6-ENT-01`).
- **H.** El asunto se muestra con `?` en lugar de controles para que la salida no pueda manipular la terminal.
- **I.** `F6-ENT-01`; paso 7 del guion Ubuntu (PENDIENTE). **J.** «¿Lee el archivo entero?» Sí (para la huella); los mensajes están acotados por `maxOctetosMensaje`.

## 2.4 `private static List<Path> archivos(Path d)` (61–72)
A: privado estático; `IOException`. B: archivos regulares ordenados. C: directorio. D: `DirectoryStream`, `isRegularFile(NOFOLLOW_LINKS)`, ordenar. E: `listar`. F: `IOException`. G: ignora subdirectorios y enlaces. H: no seguir enlaces de un buzón. I: `F6-ENT-01`. J: «¿Un enlace a `/etc/passwd` en `new/`?» No se lee.

---

# 3. Hallazgos de este documento

| Id | Severidad | Evidencia | Descripción | Estado |
|---|---|---|---|---|
| **H-DOC-F5F7-01** (CORREGIDO, `08c129c`) | **ALTA** (integridad de la evidencia mostrada y disponibilidad de la entrega) | `Dkim.una` (líneas 86–131) devuelve `Firma(d, s)` con `d=` y `s=` **sin validar** en los PERMERROR tempranos (la validación `D_O_S_INVALIDO` está en la línea 132); `Autenticador.evaluar` (64–66) los une como `d=<d> s=<s> <RESULTADO> <MOTIVO>` separados por comas; `Autenticador.cabecera` (99–103) vuelve a partir ese texto con `split(",")` y `split(" ")` y toma `p[2]` como resultado; `EntregaMaildir.copia` (213) llama a `extra.para(md)` fuera del `try` | (a) Un remitente remoto puede firmar con `a=rsa-sha1; s=x pass` (u otra causa de PERMERROR temprano): la copia entregada muestra `Authentication-Results: …; dkim=pass header.d=<d> header.s=x` aunque el resultado real sea PERMERROR (DMARC y la política usan el resultado real; la cabecera mostrada al lector, no). (b) Con una coma en `d=` o `s=` (`d=x,y`), `p[2]` no existe: `ArrayIndexOutOfBoundsException` en `copia` → sale de `entregar` y de `ejecutar` (como demuestra `F6-ENT-07` con otra excepción) → el canal ENTREGA entra en espera y, en cada vuelta, los mensajes con id posterior no se entregan. Requiere `--buzones` y `--dns-zona` o `--dns-sistema` | **CORREGIDO en `08c129c`**: (a) `Autenticador.ficha` + `FICHA` (`12_AUTENTICACION.md` §5.5): `s=x pass` ya no muestra `dkim=pass`; (b) `Autenticador.cabecera` no lanza y `EntregaMaildir.ejecutar` aísla las `RuntimeException` por mensaje. Pruebas `REV2-01` y `F6-ENT-07`. Texto de la columna «Descripción» = estado en `a3fcdb7` |
| H-DOC-F5F7-02 (CORREGIDO, `08c129c`) | MEDIA (autenticación mostrada) | `EntregaMaildir.neutralizar` (238) | Rama `\r$` inalcanzable en Java; `Authentication-Results: <servidor>` seguido de salto plegado o de comentario no se renombraba | **CORREGIDO**: patrón `(?:[ \t;(]|$)`; prueba `REV2-02` |
| H-F8-04 | BAJA (operación) | `EntregaMaildir.ejecutar` (123–127) | Una `RuntimeException` de `entregar` se captura y se registra, pero no se anota ningún intento ni espera: el mensaje se reintenta (y se registra el aviso) en **cada vuelta** (cada `--integracion-intervalo-ms`, 10 s por defecto) mientras la causa persista. No bloquea a los demás. Una `IOException` de `entregar` (p. ej. al cambiar el estado) sigue cortando la vuelta | Registrado (lectura del código); sin prueba |

# 4. Cómo explicarlo en voz alta (≈ 1 minuto)

«`EntregaMaildir` es el agente de entrega del laboratorio. Cada vuelta del hilo de integración recorre la cola y solo toca los mensajes pendientes de entrega o liberados. Antes de entregar comprueba que el original sigue teniendo su huella; si no, no lo entrega ni lo borra. Por cada destinatario escribe una copia en `tmp/`, la fuerza al disco y la renombra a `new/`, así nadie ve una copia a medias. El nombre es fijo, de modo que tras una caída la encuentra y no la duplica. La copia lleva Return-Path, Received y, en F7, el resultado de autenticación propio; el original queda intacto como evidencia. Desde la revisión, un mensaje que hace fallar la entrega se anota en el registro y no impide entregar los demás, y los `Authentication-Results` falsificados con nuestro nombre se renombran aunque vengan plegados o con comentario. Con la evaluación obligatoria de F8, esta clase solo ve mensajes que IncideSec ya dio por legítimos. `VisorBuzon` solo lee el buzón y muestra la relación entre copia y original.»

# 5. Preguntas difíciles

1. **¿Por qué una sola transición de estado por mensaje y no una por destinatario?** Para que el estado nunca mezcle una vuelta a medias; los destinatarios tienen su propio atributo dentro de la misma escritura atómica.
2. **¿Un correo retenido puede llegar al buzón?** No: `ejecutar` solo mira `PENDIENTE_ENTREGA` y `LIBERADO`, y liberar exige una orden autorizada por IncideSec.
3. **¿Qué demuestra un archivo en `new/`?** Que hubo entrega en ese destino de laboratorio, no que una persona lo leyera.
4. **¿Puede un mensaje malicioso bloquear la entrega de los demás?** Ya no por una `RuntimeException`: `ejecutar` la captura por mensaje (`08c129c`). Sí lo cortaría una `IOException` al cambiar el estado, y el mensaje problemático se reintenta cada vuelta (H-F8-04).
5. **¿Un correo bloqueado o pendiente de evaluar puede llegar al buzón?** No: `ejecutar` solo mira `PENDIENTE_ENTREGA` y `LIBERADO`; `BLOQUEADO` ni siquiera es liberable (`Ordenes` responde `NO_LIBERABLE`).

**Errores a evitar:** «LIBERADO = entregado»; «Maildir = IMAP»; «la copia es la evidencia» (la evidencia es el original de `mensajes/` con su SHA-256).
