# F7 — `autenticacion/`: `ResolutorDns`, `Spf`, `Dkim`, `Dmarc` y `Autenticador`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS con DNS de LABORATORIO (`ResolutorDns.Zona`) (2026-11-25, commit `a3fcdb7`).** `ResolutorDns.Jndi` (DNS del sistema) está implementado pero **NO VALIDADO**. **PENDIENTE DE VALIDACIÓN UBUNTU.** No es conformidad normativa completa (`../20_IMPLEMENTACION_F7_TLS_AUTENTICACION.md` §7). Código leído con `git show a3fcdb7:<ruta>`; líneas de `a3fcdb7`; inventario contrastado con `javap -p`. Las normas (RFC 7208, 6376, 8301, 8463, 8601 y 9989) las consultó el coordinador el 2026-11-25 (doc 20, cabecera); esta pasada **no** consultó fuentes externas: lo que aquí se dice de las normas procede de los comentarios del código y del doc 20.

| Archivo | Líneas | Contenido explícito |
|---|---:|---|
| `autenticacion/ResolutorDns.java` | 282 | interfaz (5 abstractos + 2 estáticos), `Temporal` (constructor), `Zona` (10 métodos), `Jndi` (constructor + 6) |
| `autenticacion/Spf.java` | 447 | clase, enum `Resultado`, record `Evaluacion`, `Corte` (constructor), 16 métodos |
| `autenticacion/Dkim.java` | 356 | clase, enum `Resultado`, records `Firma` y `Cabecera`, 12 métodos |
| `autenticacion/Dmarc.java` | 273 | clase, enum `Resultado`, record `Evaluacion`, `Temporal` (constructor), 11 métodos |
| `autenticacion/Autenticador.java` | 114 | clase, constructor y 3 métodos |

**Implícitos (fuera del recuento):** `values`/`valueOf` y constructor privado de los enums `Spf.Resultado`, `Dkim.Resultado`, `Dmarc.Resultado`; accesores, `equals`, `hashCode`, `toString` y constructor canónico de `Spf.Evaluacion`, `Dkim.Firma`, `Dkim.Cabecera` y `Dmarc.Evaluacion`; el constructor público por defecto de `ResolutorDns.Zona`; lambdas sintéticas en `Zona` (1), `Jndi` (1), `Spf` (1), `Dkim` (1) y `Autenticador` (3).

Dependencias: `autenticacion` solo importa `cola.Metadatos` (en `Autenticador.cabecera`) y el JDK (`java.net`, `java.security`, `javax.naming`). La invocan `politicas/ClasificadorPoliticas.clasificar` (evaluación, antes de decidir) y `arranque/Principal.main` (construcción y la lambda `CabecerasExtra` de la entrega). **Ninguna dependencia nueva.**

---

# 0. Conceptos

**DNS (sistema de nombres)**
1. La guía telefónica de Internet.
2. Base distribuida de registros por nombre: `A`/`AAAA` (direcciones), `MX` (servidores de correo), `TXT` (texto), `PTR` (inverso). NXDOMAIN = el nombre no existe; SERVFAIL o tiempo agotado = fallo transitorio.
3. Preguntar en recepción por la extensión de alguien.
4. SPF, DKIM y DMARC publican sus datos en DNS.
5. `ResolutorDns`: `Zona` (archivo de laboratorio) o `Jndi` (sistema).
6. La interfaz separa «no hay registro» (lista vacía) de «no se pudo preguntar» (`Temporal`), que distingue `none` de `temperror` en las tres normas.
7. `Zona` busca en un mapa; `Jndi` usa `com.sun.jndi.dns.DnsContextFactory` con 3 s y 1 reintento.
8. dnsjava (dependencia), un resolutor propio sobre UDP (complejo).
9. Sin DNS no hay autenticación de remitente.
10. «Las pruebas no consultan DNS reales ni a terceros: usan una zona de archivo.»

**SPF (Sender Policy Framework, RFC 7208)**
1. Lista pública de quién puede enviar correo por un dominio.
2. Registro TXT `v=spf1 …` con mecanismos (`ip4`, `a`, `mx`, `include`, `exists`, `ptr`, `all`) y calificadores (`+ - ~ ?`); `check_host()` da pass, fail, softfail, neutral, none, temperror o permerror.
3. La lista de personas autorizadas a recoger un paquete.
4. Detectar que una IP no autorizada usa un dominio en MAIL FROM.
5. `Spf.evaluar` con la IP **real del socket**, MAIL FROM (o `postmaster@HELO`) y HELO.
6. Es la comprobación más barata y la que DMARC combina.
7. Recorre los términos de izquierda a derecha; el primero que coincide decide; límites de 10 consultas y 2 vacías.
8. Ninguna (sin SPF no hay DMARC por SPF).
9. Cualquier IP podría enviar como cualquier dominio sin que se note.
10. «SPF valida el MAIL FROM, no el `From:` que ve el usuario.»

**Firma digital**
1. Un sello que solo el dueño de una clave puede poner y cualquiera puede comprobar.
2. Esquema asimétrico: se firma el resumen (hash) con la clave privada; se verifica con la pública (RSA-PKCS#1 v1.5 con SHA-256, Ed25519).
3. Un sello de lacre con el anillo del remitente.
4. Detectar alteraciones y atribuir el mensaje a un dominio.
5. DKIM (`Dkim.una`) con `Signature` del JDK.
6. Primitivas del JDK; ningún algoritmo propio.
7. `Signature.initVerify(clave)`, `update(datos)`, `verify(b)`.
8. HMAC (clave compartida, no sirve entre desconocidos).
9. No se podría saber si un mensaje se alteró en tránsito.
10. «Verificamos, no firmamos: el servidor no tiene claves DKIM propias.»

**DKIM (DomainKeys Identified Mail, RFC 6376 con RFC 8301 y 8463)**
1. Una firma digital del dominio sobre cabeceras y cuerpo.
2. Cabecera `DKIM-Signature` con `v, a, b, bh, d, h, s` (y `c, i, l, x` opcionales); clave pública en `s._domainkey.d` (TXT `v=DKIM1; k=…; p=…`).
3. El sello del lacre más la dirección donde mirar el anillo.
4. Atribuir el mensaje a un dominio aunque pase por otros servidores.
5. `Dkim.verificar` sobre el **original** guardado (no la copia).
6. RFC 8301: `rsa-sha1` no válido y RSA ≥ 1024 bits; RFC 8463: Ed25519.
7. `bh` = SHA-256 del cuerpo canonicalizado; `b` = firma de las cabeceras de `h=` + la propia firma con `b=` vacío.
8. ARC (no implementado).
9. DMARC solo podría apoyarse en SPF, que se rompe con reenvíos.
10. «`l=` se rechaza por política local: permitiría añadir contenido no firmado.»

**Canonicalización**
1. Normalizar el texto antes de firmar para tolerar cambios inofensivos.
2. DKIM: `simple` (casi tal cual) o `relaxed` (nombre en minúsculas, plegados y blancos reducidos) para cabeceras y cuerpo (`c=cab/cuerpo`).
3. Comparar dos textos ignorando espacios repetidos.
4. Los servidores intermedios reescriben blancos o pliegan cabeceras.
5. `Dkim.canonica`, `cuerpoSimple`, `cuerpoRelajado`.
6. La norma lo exige; el vector de RFC 6376 §3.4.5 lo comprueba (`F7-DKIM-01`).
7. Ver los métodos 3.6–3.8.
8. Firmar los octetos exactos (frágil).
9. Firmas legítimas fallarían tras cualquier reformateo.
10. «`relaxed` tolera blancos, no cambios de contenido.»

**DMARC (RFC 9989)**
1. La regla del dueño del dominio: «exijo que SPF o DKIM pasen con mi dominio visible».
2. Registro `_dmarc.<dominio>` TXT `v=DMARC1; p=none|quarantine|reject; sp; np; adkim; aspf; t; psd; rua`; resultado pass si SPF o DKIM pasan **alineados** con el dominio del `From:`.
3. El banco dice: «solo valen los cheques con mi sello y mi membrete».
4. Suplantación del `From:` visible, que SPF y DKIM solos no impiden.
5. `Dmarc.evaluar` con los froms del original, el SPF de MAIL FROM y los dominios DKIM con PASS.
6. RFC 9989 (mayo de 2026) sustituye a RFC 7489 y 9091; cambia el cálculo del dominio organizacional (tree walk).
7. Ver §4.
8. Solo SPF y DKIM (no protegen el `From:`).
9. Un correo con `From: banco` firmado por otro dominio pasaría.
10. «Política publicada ≠ resultado ≠ acción local: la acción la decide la política de IncideSec.»

**Alineación**
1. Que el dominio verificado sea el mismo (o de la misma organización) que el del `From:`.
2. Estricta (`s`): idéntico; relajada (`r`, por defecto): mismo **dominio organizacional**.
3. El sello es del mismo banco aunque sea de otra sucursal.
4. Sin alineación, un SPF pass de `otro.test` validaría un `From: banco.test`.
5. `Dmarc.alineados`.
6. Es el núcleo de DMARC.
7. Compara en minúsculas; en relajado compara organizacionales calculados con el tree walk.
8. Comparar «las dos últimas etiquetas» (falla con `co.uk`, `gob.bo`).
9. DMARC no protegería nada.
10. «SPF pass no alineado = DMARC FAIL (`F7-DMARC-01`).»

**DNS Tree Walk (RFC 9989 §4.10)**
1. Subir por las etiquetas del dominio preguntando por `_dmarc.`.
2. Consultas a `_dmarc.<dominio>` quitando etiquetas por la izquierda, como mucho 8; si el dominio tiene más de 8 etiquetas, tras la primera consulta se salta a las 7 últimas; `psd=y/n` cortan el recorrido.
3. Preguntar en la oficina, luego en la sucursal, luego en la central.
4. Encontrar el dominio organizacional sin una lista de sufijos públicos (PSL).
5. `Dmarc.arbol` y `Dmarc.organizacional`.
6. Lo exige RFC 9989; evita depender de una lista externa.
7. Ver §4.5–4.6.
8. PSL (RFC 7489, sustituido), «dos últimas etiquetas» (incorrecto).
9. La alineación relajada daría resultados erróneos con sufijos de varias etiquetas.
10. «El organizacional es el de menos etiquetas con registro, salvo que `psd` diga otra cosa.»

---

# 1. `ResolutorDns.java`

**Dónde vive:** `autenticacion/ResolutorDns.java`. **Por qué:** una interfaz mínima con las cinco consultas que usan las tres normas, y la distinción vacío/temporal. **Quién lo llama:** `Principal.main` (línea 85: `Zona.cargar(--dns-zona)` o `new Jndi(3000)`); `Spf`, `Dkim`, `Dmarc` (consultas); pruebas (`Zona.desde`). **A quién llama:** `java.nio.file`, `InetAddress` (solo literales), JNDI (`InitialDirContext`). **Datos:** zona de texto `nombre TIPO valor` (≤ 1 MiB) o respuestas DNS. **Controles:** las direcciones devueltas deben ser literales (`literal`), nunca un nombre que provoque otra consulta; la zona no puede ser un enlace (`NOFOLLOW_LINKS`).

## 1.0 La interfaz `public interface ResolutorDns` (29–282)
A: interfaz pública con 5 abstractos, 2 estáticos y 3 tipos anidados. B: consultas DNS. C–F: ver miembros. G: `Zona.desde("a.test TXT \"v=spf1 -all\"")`. H: inyectable para pruebas. I: todas las `F7-*`. J: «¿Por qué no usar `InetAddress.getAllByName`?» Mezcla caché y `/etc/hosts`, no da TXT ni MX y no distingue NXDOMAIN de SERVFAIL.

## 1.1 `final class Temporal extends IOException` y `public Temporal(String motivo)` (32–38)
A: clase anidada pública (implícitamente `static`), constructor público. B: fallo DNS transitorio. C: motivo. D: `super(motivo)`. E: lanzada por `Zona.de/existe`, `Jndi.consultar`, `literal`; capturada en `Spf`, `Dkim.una`, `Dmarc.existe/registro`. F: no aplica. G: `caido.test TEMPFAIL`. H: el resultado será TEMPERROR, **nunca PASS**. I: `F7-SPF-01`, `F7-DKIM-03`, `F7-DMARC-02`. J: «¿Por qué hereda de `IOException`?» Es un fallo de E/S y obliga a tratarlo.

## 1.2 Métodos abstractos `txt(String)`, `direcciones(String)`, `mx(String)`, `ptr(InetAddress)`, `existe(String)` (41–53) — A–J común
A: abstractos públicos; lanzan `Temporal`. B: TXT con cadenas ya concatenadas; A+AAAA; nombres MX en el orden devuelto; nombres PTR; ¿existe el nombre (algún registro)? C: nombre o IP. D: los implementan `Zona` y `Jndi`. E: `Spf.checkHost/coincide`, `Dkim.una`, `Dmarc.registro/existe`. F: `Temporal`. G: `txt("_dmarc.ejemplo.test")`. H: `existe` es para el `np=` de DMARC. I: `F7-*`. J: «¿Una lista vacía es error?» No: «no hay registros de ese tipo».

## 1.3 `static InetAddress literal(String v)` (256–265) y `static String inverso(InetAddress ip)` (268–281)
A: estáticos de interfaz (públicos implícitos). B: convertir un literal IPv4/IPv6 sin DNS; nombre de búsqueda inversa. C: texto; IP. D: `literal`: si no casa con `[0-9.]+|[0-9A-Fa-f:.]+` → `Temporal`; `getByName` (literal) o `Temporal`. `inverso`: IPv4 → `d.c.b.a.in-addr.arpa`; IPv6 → 32 nibbles invertidos + `ip6.arpa`. E: `Zona/Jndi.direcciones`, `ptr`. F: `Temporal`. G: `192.0.2.10` → `10.2.0.192.in-addr.arpa`. H: una respuesta con un nombre en lugar de una IP se trata como fallo, no como consulta nueva. I: `F7-SPF-02` (A), indirecta. J: «¿Por qué `Temporal` y no PERMERROR?» Una respuesta mal formada del DNS se considera fallo del servidor DNS.

## 1.4 `final class Zona implements ResolutorDns` (60–172)
**Campos:** `registros` (`LinkedHashMap<String, List<String[]>>`, nombre → `[tipo, valor]`), `consultas` (`public final AtomicInteger`, para que las pruebas cuenten consultas).
- **1.4.1 `public static Zona cargar(Path archivo)` (64–69).** A: público estático; `IOException`. B: cargar la zona del operador. C: ruta. D: archivo regular sin seguir enlaces y ≤ 1 MiB o `IOException("zona DNS ausente, enlazada o demasiado grande")`; `desde(readString(UTF-8))`. E: `Principal.main` (línea 85). F: `IOException`; `IllegalArgumentException` de `desde` (ambas → `Principal` sale con 2). G: `smtp/scripts/zona-laboratorio.txt`. H: tamaño acotado. I: paso 5 de `validar-f5-f7-ubuntu.sh` (PENDIENTE). J: «¿Puede apuntar a un DNS real?» No: es un archivo.
- **1.4.2 `public static Zona desde(String texto)` (71–90).** A: público estático. B: interpretar líneas. C: texto. D: por línea (`split("\n")`): `strip`; vacía o `#` → salta; `split("\\s+", 3)`; < 2 partes → `IllegalArgumentException("linea de zona invalida")`; tipo en mayúsculas; TXT → `cadenas`; añade bajo `nombre(p[0])`. E: `cargar`, pruebas. F: la citada. G: `doble.test TXT "v=spf1 -all"` dos veces → dos registros. H: formato mínimo, no es el formato de zona de BIND. I: todas las `F7-*`. J: «¿`TEMPFAIL` es un tipo DNS?» No; es una marca de laboratorio.
- **1.4.3 `private static String cadenas(String v)` (93–108).** A: privado estático (también lo usa `Jndi.txt`). B: concatenar `"a" "b"` → `ab`. C: valor. D: alterna «dentro/fuera» con `"`, admite `\x`. E: `desde`, `Jndi.txt`. F: no lanza. G: `"v=DKIM1; k=rsa; p="` → `v=DKIM1; k=rsa; p=`. H: RFC 7208 §3.3 y RFC 6376 §3.6.2.2: las cadenas de un TXT se unen sin separador. I: `F7-DKIM-*`. J: «¿Texto fuera de comillas?» Se ignora.
- **1.4.4 `private static String nombre(String n)` (110–113).** A–J: minúsculas y sin punto final; usado por `desde`, `de`, `existe`, `mx`, `ptr`; «¿`Ejemplo.TEST.`?» = `ejemplo.test`.
- **1.4.5 `private List<String> de(String nombre, String tipo)` (115–128).** A: privado; `Temporal`. B: valores de un tipo. C: nombre y tipo. D: cuenta la consulta; si el nombre tiene `TEMPFAIL` → `Temporal`; filtra por tipo. E: `txt`, `direcciones`, `mx`, `ptr`. F: `Temporal("fallo transitorio simulado")`. G: `caido.test TEMPFAIL` → TEMPERROR. H: un `TEMPFAIL` afecta a todos los tipos del nombre. I: `F7-SPF-01`, `F7-DKIM-03`, `F7-DMARC-02`. J: «¿Cuenta las consultas?» Sí, en `consultas`.
- **1.4.6 `txt` (130–133), `direcciones` (135–144), `mx` (146–154), `ptr` (156–159), `existe` (161–171) — `@Override`, A–J común.** A: públicos; `Temporal`. B: implementación de laboratorio. D: `txt` = `de(TXT)`; `direcciones` = `literal` de A y AAAA; `mx` = última palabra de cada valor (`10 mx.raiz.test` → `mx.raiz.test`) normalizada; `ptr` = `de(inverso(ip), PTR)` normalizados; `existe` = hay algún registro (o `Temporal`). E: `Spf`, `Dkim`, `Dmarc`. G: `raiz.test MX 10 mx.raiz.test`. H: `mx` ignora la preferencia (orden de aparición). I: `F7-SPF-02`, `F7-DMARC-02` (`existe.org.psd A`). J: «¿`existe` cuenta como consulta?» Sí.

## 1.5 `final class Jndi implements ResolutorDns` (178–253) — **NO VALIDADO**
**Campo:** `entorno` (`Hashtable`): `java.naming.factory.initial = com.sun.jndi.dns.DnsContextFactory`, `com.sun.jndi.dns.timeout.initial = <ms>`, `com.sun.jndi.dns.timeout.retries = 1`.
- **1.5.1 `public Jndi(int timeoutMs)` (181–185).** A–J: constructor público; fija el entorno; `Principal` usa 3000 ms; sin prueba automática (no se consultan DNS reales); «¿qué servidor DNS usa?» El que configura el sistema para JNDI (POR_VERIFICAR en Ubuntu).
- **1.5.2 `private List<String> consultar(String nombre, String tipo)` (187–209).** A: privado; `Temporal`. B: consulta JNDI. D: `InitialDirContext(entorno)`; `getAttributes("dns:/" + nombre, {tipo})`; recoge `String.valueOf` de cada valor; `close`; `NameNotFoundException` → vacío (NXDOMAIN); otra `NamingException` → `Temporal("dns: <clase>")`. E: los 5 métodos. F: `Temporal`. G: `consultar("ejemplo.test","TXT")`. H: un contexto por consulta (sin estado compartido). I: ninguna. J: «¿Respeta un límite total de tiempo?» No; cada consulta tiene el suyo (ver **H-DOC-F5F7-10**).
- **1.5.3 `txt` (211–218), `direcciones` (220–229), `mx` (231–240), `ptr` (242–247), `existe` (249–252) — `@Override`, A–J común.** `txt` une cadenas con `Zona.cadenas` si el valor trae comillas; `direcciones` = `literal` de A/AAAA; `mx` = última palabra sin punto final; `ptr` en minúsculas sin punto final; `existe` = consulta de tipo `*` no vacía. Sin pruebas; «¿`*` es fiable para «existe»?» POR_VERIFICAR (depende del servidor DNS).

---

# 2. `Spf.java`

**Dónde vive:** `autenticacion/Spf.java`. **Por qué:** `check_host()` de RFC 7208 completo con macros y límites. **Quién lo llama:** `Autenticador.evaluar` (líneas 44–45), pruebas `F7-SPF-*`; `Dkim.una` y `Dmarc` usan `Spf.dominioValido`. **A quién llama:** `ResolutorDns.txt/direcciones/mx/ptr`. **Datos:** IP del socket, MAIL FROM, HELO, nombre del receptor. **Controles:** 10 términos con DNS, 2 búsquedas vacías, 10 MX y 10 PTR por mecanismo, recursión ≤ 10, macro con caracteres imprimibles, dominio validado (etiquetas de 1–63, ≤ 253, al menos un punto).

## 2.0 La clase `public final class Spf` (21–447)
A: final; `MAX_CONSULTAS = 10`, `MAX_VACIAS = 2`, `ETIQUETA` y `MACRO` (privados); campos `dns`, `receptor` (finales), `consultas`, `vacias` (contadores de una evaluación). B: una instancia por evaluación. C–F: ver métodos. G: `Spf.evaluar(zona, ip, "a@ejemplo.test", "cliente.test", "smtp.lab.invalid")`. H: sin efectos: no aplica política. I: `F7-SPF-01` a `04`. J: «¿Se comparte entre hilos?» No; `evaluar` crea una nueva.

## 2.1 `public enum Resultado { NONE, NEUTRAL, PASS, FAIL, SOFTFAIL, TEMPERROR, PERMERROR }` (23–25) y `public record Evaluacion(Resultado resultado, String dominio, String motivo)` (28–29)
A: enum y record públicos sin métodos explícitos. B: los 7 resultados de RFC 7208 §2.6; resultado con dominio evaluado y motivo corto. C: componentes. D: implícitos. E: `evaluar`, `evaluarHelo`, `Autenticador`, `Dmarc.evaluar`. F: no aplica. G: `Evaluacion(PERMERROR, "n0.test", "DEMASIADAS_CONSULTAS")`. H: el motivo es para auditoría y no lleva datos personales. I: `F7-SPF-*`. J: «¿`NONE` y `NEUTRAL` son iguales?» No: NONE = sin registro; NEUTRAL = el dueño no afirma nada.

## 2.2 `private static final class Corte extends Exception` y `Corte(Resultado r, String motivo)` (36–44)
A: anidada privada; constructor de paquete; campo `resultado`. B: cortar toda la evaluación con PERMERROR o TEMPERROR. C: resultado y motivo. D: `super(motivo, null, false, false)` (sin traza: barato). E: lanzada en `checkHost`, `contar`, `vacia`, `coincide`, `dominioYCidr`, `red`, `expandir`, `valor`; capturada en `evaluar`/`evaluarHelo`. F: no aplica. G: `Corte(PERMERROR, "VARIOS_REGISTROS")`. H: un error en un `include` anidado termina la evaluación entera, como pide la norma. I: `F7-SPF-03`. J: «¿Por qué sin traza?» Es control de flujo, no un error del programa.

## 2.3 `private Spf(ResolutorDns dns, String receptor)` (51–54)
A–J: constructor privado; guarda dns y receptor; contadores a 0; lo usan `evaluar` y `evaluarHelo`; «¿por qué privado?» Para que cada evaluación empiece con contadores a cero.

## 2.4 `public static Evaluacion evaluar(ResolutorDns dns, InetAddress ip, String mailFrom, String helo, String receptor)` (62–78)
- **A.** Público estático. **B.** SPF de la identidad MAIL FROM (o `postmaster@HELO` si está vacía, §2.4).
- **C.** Resolutor, IP del socket (nunca de una cabecera), MAIL FROM, HELO, receptor (`%{r}`).
- **D.** 1) remitente = MAIL FROM o `postmaster@<helo>`; dominio = tras la última `@`; 2) parte local vacía → `postmaster`; 3) dominio no válido → `NONE DOMINIO_NO_VALIDO` (§4.3); 4) `checkHost(normalizar(ip), dominio, remitente, helo, 0)`; `Corte` → su resultado y motivo.
- **E.** `Autenticador.evaluar`, pruebas. **F.** No lanza.
- **G.** `a@sinpunto` → NONE (`F7-SPF-01`); `""` con HELO `cliente.test` → identidad `postmaster@cliente.test` y PASS (`F7-SPF-04`).
- **H.** La IP sale de `socket.getInetAddress()` en `SesionSmtp.data`, nunca de los datos del cliente.
- **I.** `F7-SPF-01` a `04`. **J.** «¿Loopback es una IP de Internet?» No; en el laboratorio la zona autoriza 127.0.0.1 para simular un remitente legítimo.

## 2.5 `public static Evaluacion evaluarHelo(ResolutorDns dns, InetAddress ip, String helo, String receptor)` (81–92)
A: público estático. B: SPF de la identidad HELO (§2.3), **informativa**. C: resolutor, IP, HELO, receptor. D: HELO en minúsculas; no válido → `NONE HELO_NO_ES_DOMINIO`; `checkHost` con `postmaster@<helo>`. E: `Autenticador.evaluar` (atributo `autenticacion.spf.helo`). F: no lanza. G: `[127.0.0.1]` → NONE (`F7-SPF-04`). H: DMARC solo usa MAIL FROM (RFC 9989 §4.4.2). I: `F7-SPF-04`. J: «¿Influye en la política?» No; las condiciones usan `autenticacion.spf`.

## 2.6 `static InetAddress normalizar(InetAddress ip)` (95–111) y `static boolean dominioValido(String d)` (113–123)
A: estáticos de paquete. B: IPv4 mapeada en IPv6 (`::ffff:a.b.c.d`) → IPv4 (§5); validar un dominio. C: IP; dominio. D: `normalizar`: 10 ceros + `ff ff` → `getByAddress` de los 4 últimos. `dominioValido`: no vacío, ≤ 253, sin punto final, con punto, cada etiqueta con `ETIQUETA`. E: `evaluar`, `evaluarHelo`; `Dkim.una`, `Dmarc.evaluar/alineados`. F: `UnknownHostException` imposible → `IllegalStateException`. G: `::ffff:203.0.113.5` → `203.0.113.5` (`F7-SPF-02`). H: un cliente IPv4 por un socket IPv6 debe evaluarse como IPv4. I: `F7-SPF-02`, `F7-SPF-01`. J: «¿`dominioValido` acepta guion bajo?» No (`_dmarc` se compone aparte).

## 2.7 `private Resultado checkHost(InetAddress ip, String dominio, String remitente, String helo, int profundidad)` (125–197)
- **A.** Privado; `Corte`. **B.** `check_host()` (§4).
- **C.** IP, dominio, remitente, HELO, profundidad de recursión.
- **D.** 1) `profundidad > 10` → PERMERROR `RECURSION`; 2) TXT del dominio (`Temporal` → TEMPERROR `DNS_TXT`); se quedan los que son `v=spf1` exacto o empiezan por `v=spf1 ` (§4.5); 3) ninguno → NONE; varios → PERMERROR `VARIOS_REGISTROS`; 4) términos separados por espacios; 5) modificador `nombre=valor`: `redirect` (duplicado → PERMERROR), `exp` (duplicado → PERMERROR; se ignora su contenido), desconocidos se ignoran; 6) mecanismo: calificador (`+` por defecto) y `coincide(...)` → devuelve el calificador; 7) sin coincidencia y con `redirect` → `contar()`, `expandir`, `checkHost(destino, p+1)`; NONE → PERMERROR `REDIRECT_SIN_REGISTRO`; 8) si no, NEUTRAL (§4.7).
- **E.** `evaluar`, `evaluarHelo`, `coincide` (`include`) y él mismo (`redirect`).
- **F.** `Corte`. **G.** `red.test` → `redirect=raiz.test` → PASS (`F7-SPF-02`).
- **H.** `redirect` solo actúa si ningún mecanismo coincidió (§6.1). **I.** `F7-SPF-01` a `03`.
- **J.** «¿Por qué se compila el patrón del modificador en cada término?» Simplicidad; coste menor frente a las consultas DNS.

## 2.8 `private void contar()` (199–203) y `private void vacia(boolean esVacia)` (205–209)
A–J común: privados; `Corte`; `contar` suma una consulta y > 10 → PERMERROR `DEMASIADAS_CONSULTAS`; `vacia` suma si la respuesta estaba vacía y > 2 → PERMERROR `DEMASIADAS_BUSQUEDAS_VACIAS` (§4.6.4); los llaman `checkHost` y `coincide`; `F7-SPF-03` (12 `include` encadenados; 3 `a:` vacíos); «¿por qué limitar?» Un registro hostil podría multiplicar consultas DNS (amplificación).

## 2.9 `private boolean coincide(String m, InetAddress ip, String dominio, String remitente, String helo, int prof)` (211–276)
- **A.** Privado; `Corte`. **B.** Evaluar un mecanismo.
- **C.** Mecanismo sin calificador y el contexto.
- **D.** `all` → sí. `include:` → `contar`, `checkHost` del destino expandido: PASS → sí; FAIL/SOFTFAIL/NEUTRAL → no; TEMPERROR → TEMPERROR `INCLUDE_TEMPERROR`; PERMERROR o NONE → PERMERROR `INCLUDE_SIN_REGISTRO` (§5.2). `a`, `a:`, `a/` → `contar`, `dominioYCidr`, `direcciones`, `vacia`, `contiene`. `mx` → `contar`, MX (`vacia`; > 10 → PERMERROR `DEMASIADOS_MX`), direcciones de cada MX (`vacia`) y `contiene`. `ptr`, `ptr:` → `contar`, PTR de la IP (`vacia`), hasta 10 nombres que acaben en el objetivo y cuyas direcciones contengan la IP. `ip4:`/`ip6:` → `red`. `exists:` → `contar`, direcciones del nombre expandido (`vacia`), sí si hay alguna IPv4 (§5.7). `Temporal` → TEMPERROR `DNS`. Otro → PERMERROR `MECANISMO_DESCONOCIDO` (§4.6.1).
- **E.** `checkHost`. **F.** `Corte`.
- **G.** `exists:%{ir}.%{v}.permitidos.test` con 192.0.0.10 → `10.0.0.192.in-addr.permitidos.test` existe → PASS (`F7-SPF-02`); `foo:bar` → PERMERROR (`F7-SPF-03`).
- **H.** `ptr` está desaconsejado (§5.5) pero se evalúa porque un registro real puede usarlo.
- **I.** `F7-SPF-02`, `F7-SPF-03`. **J.** «¿`include` sin registro es NONE?» No: PERMERROR (§5.2).

## 2.10 `private String[] dominioYCidr(String resto, InetAddress ip, String dominio, String remitente, String helo)` (279–303)
A: privado; `Corte`. B: interpretar `[:dominio][/cidr4][//cidr6]`. C: resto del mecanismo y contexto. D: separa `//c6`, luego `/c4`; `:dominio` → `expandir`; otro texto → PERMERROR `SINTAXIS`; c4 ∈ 0–32 y c6 ∈ 0–128 o PERMERROR `CIDR`; devuelve `{d, c4, c6}`. E: `coincide` (`a`, `mx`). F: `Corte`. G: `a:web.test/24` → `{web.test, 24, 128}`. H: por defecto /32 y /128. I: `F7-SPF-02`. J: «¿`a/24//64`?» Válido.

## 2.11 `private static boolean contiene(List<InetAddress> red, InetAddress ip, String[] dc)` (305–313), `private static boolean red(String valor, InetAddress ip, boolean v4)` (315–340), `static boolean prefijo(byte[] a, byte[] b, int bits)` (342–353)
A: estáticos (`red` lanza `Corte`). B: ¿la IP está en alguna red de la lista?; evaluar `ip4:`/`ip6:`; comparar los `bits` primeros. C: ver firmas. D: `contiene`: por dirección, misma familia (`getClass`) y `prefijo` con c4 o c6. `red`: separa `/bits` (≤ 32 o ≤ 128) o PERMERROR `CIDR`; formato de dirección o PERMERROR `DIRECCION`; literal; familia distinta → no coincide; `prefijo`. `prefijo`: longitudes iguales y bit a bit con máscara. E: `coincide`. F: `Corte`. G: `ip6:2001:db8::/32` no casa con 192.0.2.1 (`F7-SPF-02`). H: un `ip4` nunca casa con un cliente IPv6 y al revés. I: `F7-SPF-01`, `02`. J: «¿`ip4:192.0.2.0/33`?» PERMERROR `CIDR`.

## 2.12 `String expandir(String spec, InetAddress ip, String dominio, String remitente, String helo)` (359–399) y `private String valor(Matcher m, …)` (401–430)
- **A.** Paquete / privado; `Corte`.
- **B.** Expandir macros (§7): `%{letra[dígitos][r][delimitadores]}`, `%%`, `%_`, `%-`.
- **C.** Especificación y contexto.
- **D.** `expandir`: carácter literal fuera de 0x21–0x7E → PERMERROR `MACRO`; `%` final suelto → `MACRO`; `%%`→`%`, `%_`→espacio, `%-`→`%20`; otra forma debe casar con `MACRO` en esa posición; recorta etiquetas por la izquierda mientras supere 253 (§7.3); minúsculas. `valor`: `s` remitente, `l` parte local, `o` dominio del remitente, `d` dominio actual, `i` IP con puntos (o nibbles), `p` = `unknown` (no se consulta), `v` = `in-addr`/`ip6`, `h` HELO, `r` receptor; `c` y `t` → PERMERROR `MACRO_SOLO_EXP`; divide por los delimitadores (por defecto `.`), `r` invierte, dígitos `k` toman las k últimas (0 → `MACRO`); une con `.`.
- **E.** `checkHost` (`redirect`), `coincide` (`include`, `ptr:`, `exists:`), `dominioYCidr`.
- **F.** `Corte`.
- **G.** `%{ir}.%{v}` con 192.0.0.10 → `10.0.0.192.in-addr` (`F7-SPF-02`).
- **H.** `%{p}` no hace consultas PTR (desaconsejado y costoso).
- **I.** `F7-SPF-02`. **J.** «¿Por qué `r` solo en `exp`?» El comentario lo dice; el código lo **admite** también fuera de `exp` (solo `c` y `t` se rechazan). Diferencia menor, sin efecto de seguridad (el receptor es un nombre propio).

## 2.13 `static String puntos(InetAddress ip)` (433–446)
A–J: estático de paquete; IPv4 `a.b.c.d`; IPv6 32 nibbles separados por puntos (alto, bajo); lo usa `valor('i')`; `F7-SPF-02`; «¿por qué nibbles?» Así lo define §7.3 para IPv6.

---

# 3. `Dkim.java`

**Dónde vive:** `autenticacion/Dkim.java`. **Por qué:** verificación DKIM sobre el contenido **original** de la cola. **Quién lo llama:** `Autenticador.evaluar` (líneas 46 y 48: `verificar`, `cabeceras`, `finCabeceras`), pruebas `F7-DKIM-*` (también por reflexión `cuerpoRelajado` y `cuerpoSimple`). **A quién llama:** `ResolutorDns.txt`, `Spf.dominioValido`, `KeyFactory`, `Signature`, `MessageDigest`, `Base64`. **Datos:** cabeceras del original, cuerpo, claves públicas TXT. **Controles:** ≤ 5 firmas, ≤ 1000 cabeceras, `v=1`, `rsa-sha256` (≥ 1024 bits) o `ed25519-sha256`, `h=` con `from`, `i=` dentro de `d=`, `l=` rechazado, `x=` caducada, `bh` comparado en tiempo constante (`MessageDigest.isEqual`), clave `p=` vacía = revocada, `t=s` estricto.

## 3.0 La clase `public final class Dkim` (31–356)
A: final; `MAX_FIRMAS = 5`, `PREFIJO_ED25519` (12 octetos DER de un SPKI Ed25519), `WSP` = `[ \t]+`. B: verificador sin estado. C–F: ver métodos. G: ver `F7-DKIM-02`. H: «verifica, no firma». I: `F7-DKIM-01` a `03`, `F7-POL-01`. J: «¿Por qué 5 firmas?» Acota el coste de un mensaje con cientos de firmas.

## 3.1 `public enum Resultado { NONE, PASS, FAIL, NEUTRAL, TEMPERROR, PERMERROR }` (33–35), `public record Firma(Resultado resultado, String dominio, String selector, String motivo)` (38–39), `record Cabecera(String nombre, String bruta)` (46–47)
A: enum público, record público, record de paquete; sin métodos explícitos. B: resultado; resultado por firma; cabecera con su texto **exacto** (nombre, `:`, valor y plegados, sin el CR LF final). C: componentes. D: implícitos. E: `una`, `verificar`, `resumen`, `cabeceras`, `Autenticador`. F: no aplica. G: `Firma(PASS, "ejemplo.test", "sel", "")`. H: `bruta` exacta es imprescindible para la canonicalización `simple`. I: `F7-DKIM-*`. J: «¿`NEUTRAL` se produce?» Ningún camino de `una` lo devuelve; existe por completitud de la norma.

## 3.2 `private Dkim()` (49–50)
A–J: constructor privado (clase de utilidades); ninguna prueba; «¿por qué?» Solo métodos estáticos.

## 3.3 `public static List<Firma> verificar(byte[] mensaje, ResolutorDns dns, Instant ahora)` (53–67)
A: público estático. B: verificar todas las firmas (≤ 5); lista vacía = sin firmas. C: original, resolutor, instante (para `x=`). D: `finCabeceras`; `cabeceras`; cuerpo = desde el fin de cabeceras; por cada `DKIM-Signature` (sin distinguir mayúsculas) hasta 5: `una(...)`. E: `Autenticador.evaluar` (línea 46), `PruebasF7.dkim`. F: no lanza. G: mensaje sin firma → `[]` (`F7-DKIM-02`, `resumen` = NONE). H: el reloj inyectado hace reproducible `CADUCADA`. I: `F7-DKIM-02`, `03`. J: «¿Qué firma se verifica primero?» La de más arriba.

## 3.4 `public static Resultado resumen(List<Firma> firmas)` (70–77)
A: público estático. B: resumen para la política. C: firmas. D: devuelve el primero presente de PASS, FAIL, TEMPERROR, PERMERROR, NEUTRAL; si no hay firmas, NONE. E: `Autenticador.evaluar` (`autenticacion.dkim`). F: no lanza. G: una PASS y una FAIL → PASS. H: basta una firma válida (RFC 6376 permite varias). I: `F7-DKIM-02`, `F7-POL-01`. J: «¿Una FAIL es peor que una PASS de otro dominio?» Para DMARC lo que cuenta es la alineación del PASS (`Dmarc`).

## 3.5 `private static Firma una(Cabecera firma, List<Cabecera> todas, byte[] cuerpo, ResolutorDns dns, Instant ahora)` (79–243)
- **A.** Privado estático. **B.** Verificar una firma.
- **C.** La cabecera de la firma, todas las cabeceras, el cuerpo, el resolutor, el instante.
- **D.** 1) etiquetas del valor (error → `PERMERROR SINTAXIS`, con `d` y `s` vacíos); 2) `d` y `s` en minúsculas **(sin validar todavía)**; 3) faltan `v,a,b,bh,d,h,s` → `PERMERROR FALTA_<X>` (§6.1.1); 4) `v≠1` → `VERSION`; 5) `a` ≠ `rsa-sha256`/`ed25519-sha256` → `ALGORITMO_NO_ACEPTADO` (incluye `rsa-sha1`, RFC 8301); 6) `h` sin `from` → `FROM_NO_FIRMADO` (§5.4); 7) `i` fuera de `d` → `I_FUERA_DE_D`; 8) `l` presente → `L_NO_ADMITIDO`; 9) `x` caducada → `CADUCADA` (o `SINTAXIS`); 10) `c` válido o `CANONICALIZACION`; 11) **ahora** `Spf.dominioValido(d)` y `s` con `[a-z0-9_-]+(\.[a-z0-9_-]+)*` o `D_O_S_INVALIDO`; 12) TXT de `s._domainkey.d` (`Temporal` → `TEMPERROR DNS`); ≠ 1 registro → `SIN_CLAVE`/`VARIAS_CLAVES`; etiquetas (`CLAVE_SINTAXIS`); `v` ≠ `DKIM1` → `CLAVE_VERSION`; `k` coherente con `a` → si no `CLAVE_TIPO`; `h=` de la clave sin `sha256` → `CLAVE_HASH`; `p` vacía → `CLAVE_REVOCADA`; `t=s` con `i` en subdominio → `T_S_ESTRICTO`; 13) clave: RSA X.509 (≥ 1024 bits o `CLAVE_CORTA`) o Ed25519 (32 octetos crudos + `PREFIJO_ED25519`); error → `CLAVE_INVALIDA`; 14) `bh` (`BH_SINTAXIS`) comparado con `isEqual` con el SHA-256 del cuerpo canonicalizado → si no `FAIL CUERPO_ALTERADO`; 15) datos: por cada nombre de `h`, la instancia **no usada más baja** (de abajo arriba; sin instancia no aporta nada), canonicalizada + CR LF; 16) la propia firma con `b=` vaciado (expresión `([:;][ \t\r\n]*b[ \t\r\n]*=)[^;]*`), canonicalizada, sin CR LF final; 17) `b` en base64 (`B_SINTAXIS`); 18) RSA: `SHA256withRSA` sobre los datos; Ed25519: `Ed25519` sobre el **SHA-256** de los datos (RFC 8463 §3); `PASS` o `FAIL FIRMA_NO_VALIDA`.
- **E.** `verificar`. **F.** No lanza (todo se convierte en un resultado).
- **G.** RSA-2048 y Ed25519 → PASS; cuerpo alterado → `CUERPO_ALTERADO`; asunto alterado → `FIRMA_NO_VALIDA`; `hola  mundo ` → `hola mundo` sigue PASS con relaxed (`F7-DKIM-02`).
- **H.** Se verifica sobre el original sin cabeceras añadidas por este servidor.
- **I.** `F7-DKIM-02`, `F7-DKIM-03`.
- **J.** «¿Los valores `d` y `s` de una firma inválida son fiables?» **No.** En los pasos 3–10 se devuelven tal como los escribió el remitente, sin la validación del paso 11; `Autenticador` los copia al estado y `Autenticador.cabecera` los vuelve a partir por comas y espacios (**H-DOC-F5F7-01**, ALTA, `11_ENTREGA.md` §3).

## 3.6 `static Map<String,String> etiquetas(String texto)` (246–264)
A: estático de paquete. B: lista `a=b; c=d` (§3.2). C: texto. D: por `;`: `strip`; vacío → salta; sin `=` o al principio → error; nombre `strip`; valor sin plegados (`[ \t]*\r\n[ \t]+` → espacio) y `strip`; repetido → error. E: `una` (firma y clave). F: `IllegalArgumentException`. G: `v=1; a=rsa-sha256; …`. H: nombre repetido = ambigüedad. I: `F7-DKIM-*`. J: «¿Los espacios internos del valor se conservan?» Sí (por eso `s=x pass` llega entero a `Firma`).

## 3.7 `static String canonica(Cabecera c, String modo)` (267–275)
A: estático de paquete. B: canonicalización de cabeceras (§3.4.1 simple, §3.4.2 relaxed). C: cabecera y modo. D: simple → `bruta`; relaxed → nombre `strip` en minúsculas + `:` + valor sin CR LF, blancos reducidos a uno y sin los de los extremos. E: `una`. F: no lanza. G: `A: X` → `a:X` (`F7-DKIM-01`). H: exacto según la norma. I: `F7-DKIM-01`, `02`. J: «¿Se quitan los blancos antes de los dos puntos?» Sí, con `strip` del nombre.

## 3.8 `static byte[] cuerpoSimple(byte[] b)` (278–287) y `static byte[] cuerpoRelajado(byte[] b)` (290–309)
A: estáticos de paquete. B: canonicalización del cuerpo (§3.4.3 y §3.4.4). C: cuerpo. D: simple: quita líneas vacías finales; vacío o sin CR LF final → añade CR LF. Relaxed: por línea, blancos → un espacio y sin blanco final; quita líneas vacías finales; `\r\n` solo → vacío. E: `una`; pruebas por reflexión. F: no lanzan. G: ` C \r\nD \t E\r\n\r\n\r\n` → relaxed ` C\r\nD E\r\n`, simple ` C \r\nD \t E\r\n`; vacío → simple `\r\n`, relaxed `` (`F7-DKIM-01`, vector de RFC 6376 §3.4.5). H: ISO-8859-1 conserva cada octeto. I: `F7-DKIM-01`. J: «¿Por qué un cuerpo vacío difiere entre modos?» Así lo define la norma.

## 3.9 `static int finCabeceras(byte[] m)` (312–319), `static List<Cabecera> cabeceras(byte[] m, int fin)` (321–340), `private static void agregar(List<Cabecera> r, String bruta)` (342–347), `static byte[] sha256(byte[] b)` (349–355)
A: estáticos (agregar privado). B: índice del primer octeto del cuerpo; lista de cabeceras exactas; añadir con tope; SHA-256. C: ver firmas. D: `finCabeceras`: primer CR LF que empieza en 0 o tras otro CR LF → `i+2`; si no hay, la longitud. `cabeceras`: corta la línea vacía, parte por CR LF, una línea que empieza por espacio o tabulador continúa la anterior (con su CR LF), cada cabecera con `:` en posición > 0, ≤ 1000. `sha256`: `MessageDigest`. E: `verificar`, `Autenticador.evaluar` (froms). F: `IllegalStateException` imposible. G: 2 cabeceras plegadas → 1 entrada con su `\r\n\t`. H: el tope evita listas enormes. I: `F7-DKIM-*`, `F7-POL-01`. J: «¿Una línea sin `:` en las cabeceras?» Se descarta (no cuenta como cabecera).

---

# 4. `Dmarc.java`

**Dónde vive:** `autenticacion/Dmarc.java`. **Por qué:** resultado DMARC del receptor según RFC 9989, con el dominio organizacional por **DNS Tree Walk**. **Quién lo llama:** `Autenticador.evaluar` (línea 55), pruebas `F7-DMARC-*`. **A quién llama:** `ResolutorDns.txt/existe`, `Spf.dominioValido`. **Datos:** valores de todas las cabeceras `From`, evaluación SPF (o `null`), dominios DKIM con PASS. **Controles:** un único `From` con un único dominio (si no, PERMERROR); `v=DMARC1` como primera etiqueta exacta; varios registros válidos → se descartan todos; 8 consultas por árbol; caché por evaluación.

## 4.0 La clase `public final class Dmarc` (20–273)
A: final; `MAX_CONSULTAS_ARBOL = 8`, `DIRECCION` = `[^\s<>",;()]+@([A-Za-z0-9.-]+)`, `POLITICAS = {none, quarantine, reject}`; campos `dns`, `registros` (dominio → etiquetas o `null`), `organizacionales` (caché). B: una instancia por evaluación. C–F: ver métodos. G: ver `F7-DMARC-01`. H: no genera informes (RFC 9990/9991 fuera de alcance). I: `F7-DMARC-01`, `02`, `F7-POL-01`. J: «¿Aplica la política `reject`?» No; informa la disposición; decide IncideSec.

## 4.1 `public enum Resultado { NONE, PASS, FAIL, TEMPERROR, PERMERROR }` (22–24), `public record Evaluacion(Resultado resultado, String dominio, String organizacional, String politica, String disposicion, String motivo)` (30–32), `private static final class Temporal extends Exception` y `Temporal()` (47–53)
A: enum y record públicos; excepción privada con constructor de paquete (`super(null, null, false, false)`, sin traza). B: resultado; evaluación con dominio del autor, organizacional, política aplicable, disposición solicitada (tras `t=y`) y motivo; fallo DNS interno. C: componentes. D: implícitos. E: `evaluar`, `evaluarAutor`, `Autenticador`. F: no aplica. G: `Evaluacion(FAIL, "correo.ejemplo.test", "ejemplo.test", "reject", "reject", "SIN_ALINEACION")`. H: separar política y disposición permite el modo de prueba. I: `F7-DMARC-*`. J: «¿Por qué otra excepción `Temporal`?» Para no exponer la de `ResolutorDns` fuera del cálculo y cortar el recorrido entero.

## 4.2 `private Dmarc(ResolutorDns dns)` (42–44)
A–J: constructor privado; guarda el resolutor; mapas vacíos; lo usa `evaluar`; «¿por qué privado?» Caché limpia por evaluación.

## 4.3 `public static Evaluacion evaluar(ResolutorDns dns, List<String> froms, Spf.Evaluacion spf, List<String> dkimPass)` (60–82)
- **A.** Público estático. **B.** Evaluar DMARC de un mensaje.
- **C.** Resolutor, valores de **todas** las cabeceras `From`, SPF de MAIL FROM (`null` si MAIL FROM vacío, §4.4.2), dominios `d=` con PASS.
- **D.** 1) dominios de todas las direcciones (`DIRECCION`) en minúsculas; 2) no hay exactamente 1 `From` y 1 dominio → `PERMERROR FROM_NO_EVALUABLE` (§5.3.1, §4.4); 3) dominio no válido → `PERMERROR`; 4) `evaluarAutor`; `Temporal` → `TEMPERROR DNS` (§5.3.6).
- **E.** `Autenticador.evaluar`. **F.** No lanza.
- **G.** `a@x.test, b@y.test` → PERMERROR; dos `From` → PERMERROR (`F7-DMARC-02`).
- **H.** Una dirección escondida en un nombre visible entre comillas o en un comentario también se cuenta: dos dominios = PERMERROR (fallo cerrado).
- **I.** `F7-DMARC-01`, `02`, `F7-POL-01`. **J.** «¿Y las palabras codificadas RFC 2047 en el `From`?» No se decodifican; una dirección dentro de una palabra codificada no se vería (POR_VERIFICAR su efecto).

## 4.4 `private Evaluacion evaluarAutor(String autor, Spf.Evaluacion spf, List<String> dkimPass)` (84–131)
- **A.** Privado; `Temporal`. **B.** Política y alineación para un dominio de autor.
- **D.** 1) `arbol(autor)` vacío → `NONE SIN_REGISTRO` (§4.10.1); 2) `org = organizacional(autor, encontrados)`; 3) el autor tiene registro → etiqueta `p`; si no, el registro del organizacional o, si falta, el `psd`: `np` si existe y el autor **no existe** en DNS; si no `sp`; si no `p`; sin origen → NONE; 4) política (por defecto `none`); `p` o la elegida inválidas: con `rua` que contenga `:` → se actúa como `none`; sin `rua` → `NONE POLITICA_INVALIDA` (§4.10.1); 5) `aspf`/`adkim` = `s` → estricto; 6) SPF PASS alineado → `SPF_ALINEADO`; si no, algún DKIM alineado → `DKIM_ALINEADO`; 7) disposición: `none` si alineado; si no la política, y con `t=y` `reject→quarantine`, `quarantine→none`; 8) PASS o FAIL.
- **E.** `evaluar`. **F.** `Temporal`.
- **G.** `p=reject; t=y` y sin alineación → disposición `quarantine` (`F7-DMARC-02`); `p=bogus` sin `rua` → NONE.
- **H.** RFC 9989: `np` para dominios inexistentes.
- **I.** `F7-DMARC-01`, `02`. **J.** «¿`t=y` cambia el resultado?» No; solo la disposición solicitada.

## 4.5 `private boolean alineados(String identificador, String autor, String orgAutor, boolean estricto)` (134–143)
A: privado; `Temporal`. B: §4.4. C: dominio SPF o DKIM, autor, organizacional del autor, modo. D: igual al autor → sí; estricto o identificador no válido → no; relajado → `organizacional(id, arbol(id)).equals(orgAutor)`. E: `evaluarAutor`. F: `Temporal`. G: `d=ejemplo.test` con autor `correo.ejemplo.test` → relajado sí, estricto no (`F7-DMARC-01`). H: el organizacional del identificador también se calcula con el árbol. I: `F7-DMARC-01`. J: «¿Mayúsculas?» Se comparan en minúsculas.

## 4.6 `private List<String> arbol(String dominio)` (146–171), `private String organizacional(String inicio, List<String> encontrados)` (174–199), `private static String unoDebajo(String inicio, String psd)` (201–205), `private String psd(List<String> encontrados)` (207–214)
- **A.** Privados (`arbol` lanza `Temporal`; `unoDebajo` estático).
- **B.** Tree walk (§4.10), selección del organizacional (§4.10.2), «una etiqueta por debajo» de un PSD, primer PSD encontrado.
- **D.** `arbol`: mientras queden etiquetas y < 8 consultas: `registro(objetivo)`; si hay registro, se añade; `psd=n` o `psd=y` → corta (pasos 2 y 6); tras la primera consulta, con > 8 etiquetas, salta a las 7 últimas (paso 4); si no, quita la etiqueta de la izquierda. `organizacional`: caché; primer encontrado con `psd=n` → él; con `psd=y` distinto del inicio → `unoDebajo`; si no, el último (el de **menos etiquetas**); si no hay, el propio inicio. `unoDebajo`: etiqueta inmediatamente a la izquierda del PSD + PSD. `psd`: primer registro con `psd=y`.
- **E.** `evaluarAutor`, `alineados`.
- **F.** `Temporal` desde `registro`.
- **G.** `correo.ejemplo.test` → `_dmarc.correo.ejemplo.test` (no), `_dmarc.ejemplo.test` (sí), `_dmarc.test` (no) → organizacional `ejemplo.test`; `noexiste.org.psd` con `_dmarc.psd` `psd=y` → organizacional `org.psd`, política `np=reject` (`F7-DMARC-02`).
- **H.** Sin lista de sufijos públicos (PSL).
- **I.** `F7-DMARC-01`, `02`. **J.** «¿Por qué el de menos etiquetas?» Es la regla de RFC 9989 cuando no hay `psd` (doc 20 §4).

## 4.7 `private boolean existe(String dominio)` (216–222), `private Map<String,String> registro(String dominio)` (225–245), `static Map<String,String> etiquetas(String txt)` (248–272)
A: privados (`etiquetas` estático de paquete); los dos primeros lanzan `Temporal`. B: ¿existe el nombre?; registro válido de `_dmarc.<dominio>` (con caché); etiquetas DMARC. C: dominio; TXT. D: `existe`: `dns.existe` (`Temporal` → `Temporal`). `registro`: caché; TXT de `_dmarc.`; se quedan los que `etiquetas` acepta; exactamente uno → él, si no `null` (varios = todos descartados); se guarda. `etiquetas`: por `;`; la **primera** debe ser `v=DMARC1` exacto (si no → `null`); errores posteriores se ignoran (§4.8); nombres en minúsculas; primera aparición gana; sin etiquetas → `null`. E: `evaluarAutor`, `arbol`, `organizacional`, `psd`. F: `Temporal`. G: `p=reject; v=DMARC1` → `null` → NONE (`F7-DMARC-02`). H: la caché evita repetir consultas dentro de una evaluación. I: `F7-DMARC-01`, `02`. J: «¿`v=dmarc1` en minúsculas?» No vale: la norma exige `DMARC1` exacto.

---

# 5. `Autenticador.java`

**Dónde vive:** `autenticacion/Autenticador.java`. **Por qué:** orquestar SPF, DKIM y DMARC **antes** de decidir la política y producir los atributos `autenticacion.*` y la cabecera `Authentication-Results` propia. **Quién lo llama:** `Principal.main` (línea 86: construcción; línea 116: `cabecera` en la lambda de `EntregaMaildir`), `ClasificadorPoliticas.clasificar` (`evaluar`, dentro de un `try/catch RuntimeException`), pruebas `F7-POL-01`. **A quién llama:** `Spf.evaluar/evaluarHelo`, `Dkim.verificar/cabeceras/finCabeceras/resumen`, `Dmarc.evaluar`, `InetAddress.getByName` (literal), `Metadatos.atributos`. **Datos:** original, IP literal del socket, MAIL FROM, HELO. **Controles:** valores del estado reducidos a ASCII imprimible (`[^\x20-\x7E]` → `?`); la cabecera usa `seguro` (`[A-Za-z0-9._-]`) para dominios y selectores; **nunca** se lee un `Authentication-Results` del mensaje.

## 5.0 La clase `public final class Autenticador` (22–114)
A: final; campos `dns`, `servidor`, `reloj` (finales). B: orquestador. C–F: ver métodos. G: `new Autenticador(Zona.cargar(p), "smtp.lab.invalid", Instant::now)`. H: un error temporal es TEMPERROR, nunca PASS. I: `F7-POL-01`. J: «¿Por qué antes de la política?» Para que la política pueda RECHAZAR o DIFERIR en la misma sesión SMTP.

## 5.1 `public Autenticador(ResolutorDns dns, String servidor, Supplier<Instant> reloj)` (28–32)
A–J: constructor público; guarda dependencias; lo llaman `Principal.main` y `F7-POL-01`; no lanza; «¿qué es `servidor`?» El authserv-id de `Authentication-Results` y el `%{r}` de SPF.

## 5.2 `public Map<String,String> evaluar(byte[] mensaje, String ipCliente, String mailFrom, String helo)` (35–81)
- **A.** Público. **B.** Atributos `autenticacion.*` para el estado.
- **C.** Original, IP literal, MAIL FROM, HELO.
- **D.** 1) IP literal o `autenticacion.motivo=IP_INVALIDA` y fin; 2) `Spf.evaluar` y `Spf.evaluarHelo`; 3) `Dkim.verificar`; 4) valores de todas las `From` del original (texto tras `:`); 5) dominios DKIM con PASS; 6) `Dmarc.evaluar` con SPF solo si MAIL FROM no está vacío (§4.4.2); 7) atributos: `spf`, `spf.dominio`, `spf.motivo` (si hay), `spf.helo`, `dkim` (resumen), `dkim.firmas` (`d=<d> s=<s> <RESULTADO>[ <MOTIVO>]` unidas por comas), `dmarc`, `dmarc.dominio`, `dmarc.organizacional`, `dmarc.politica` y `dmarc.disposicion` (si hay), `dmarc.motivo`, `instante`; 8) todo valor a ASCII imprimible.
- **E.** `ClasificadorPoliticas.clasificar` (línea 89), pruebas.
- **F.** No lanza a propósito; un `RuntimeException` lo convierte `ClasificadorPoliticas` en `autenticacion.motivo=ERROR_INTERNO` sin resultados (nunca PASS). Un valor de más de 8192 caracteres (por ejemplo `dkim.firmas` con valores `d=`/`s=` no validados y plegados en muchas líneas de hasta 1000 octetos) hace fallar `new Metadatos` en `BorradorDurable.confirmar` → `451 4.3.0` solo para ese mensaje (**H-DOC-F5F7-11**, BAJA).
- **G.** `bueno.test` con SPF de 127.0.0.1 y `_dmarc` `p=reject` → `spf=PASS`, `dmarc=PASS`, `dkim=NONE` (`F7-POL-01`).
- **H.** Se ejecuta con el contenido ya sincronizado en `tmp/` y antes del punto de aceptación (D-SMTP-F4-01).
- **I.** `F7-POL-01`. **J.** «¿Los fallos DNS alargan la sesión?» Sí, dentro de DATA (3 s por consulta JNDI, sin tope total: H-DOC-F5F7-10).

## 5.3 `public static List<String> cabecera(Metadatos md, String servidor)` (87–108)
- **A.** Público estático. **B.** `Authentication-Results` (RFC 8601 §2.2) para la copia entregada, en **una** línea.
- **C.** Metadatos y authserv-id.
- **D.** 1) sin `autenticacion.spf` → `[]`; 2) `Authentication-Results: <servidor>; spf=<spf> smtp.mailfrom=<seguro(spf.dominio)>`; 3) sin `dkim.firmas` → `; dkim=none`; si no, por cada elemento de `firmas.split(",")`: `p = f.split(" ")`; `; dkim=<p[2]> header.d=<seguro(p[0][2..])> header.s=<seguro(p[1][2..])>`; 4) `; dmarc=<dmarc> header.from=<seguro(dmarc.dominio)>`.
- **E.** `Principal.main` (lambda `CabecerasExtra`, línea 116) → `EntregaMaildir.copia`; `F7-POL-01`.
- **F.** `ArrayIndexOutOfBoundsException` o `StringIndexOutOfBoundsException` si un `d=`/`s=` no validado contiene coma o espacio (**H-DOC-F5F7-01**).
- **G.** `Authentication-Results: smtp.lab.invalid; spf=pass smtp.mailfrom=bueno.test; dkim=none; dmarc=pass header.from=bueno.test` (`F7-POL-01`).
- **H.** Una sola línea porque `EntregaMaildir` no admite saltos en cabeceras extra; los dominios pasan por `seguro`. **El resultado DKIM, en cambio, se toma del texto partido y no se sanea:** con `s=x pass` la cabecera muestra `dkim=pass` (H-DOC-F5F7-01).
- **I.** `F7-POL-01` (solo sin firmas DKIM). **J.** «¿Por qué no construir la cabecera desde las `Firma`?» Porque en la entrega solo queda el estado serializado; habría que guardar los campos por separado o validarlos antes de unirlos (propuesta, no aplicada).

## 5.4 `private static String seguro(String v)` (110–113)
A–J: privado estático; deja `[A-Za-z0-9._-]` y vacío → `unknown`; lo usa `cabecera`; `F7-POL-01`; «¿por qué?» Evitar inyección de propiedades en `Authentication-Results`.

---

# 6. Hallazgos de este documento

| Id | Severidad | Evidencia | Descripción | Estado |
|---|---|---|---|---|
| **H-DOC-F5F7-01** | **ALTA** | `Dkim.una` 86–131 frente a 132; `Autenticador.evaluar` 64–66; `Autenticador.cabecera` 99–103 | `d=`/`s=` sin validar en PERMERROR tempranos; el texto se reparte por comas y espacios: cabecera `dkim=pass` falsificable y excepción que bloquea la entrega (detalle en `11_ENTREGA.md` §3) | NO corregido; POR_VERIFICAR con prueba; **comunicado** |
| H-DOC-F5F7-10 | BAJA (solo `Jndi`, no validado) | `ResolutorDns.Jndi`, `Spf.coincide` (`mx`, `ptr`) | Sin presupuesto total de tiempo: hasta 10 términos + 10 MX/PTR por mecanismo × 3 s (más el reintento) dentro de DATA. Un dominio hostil puede retener la sesión minutos | Registrado; POR_VERIFICAR en Ubuntu |
| H-DOC-F5F7-11 | BAJA | `Dkim.etiquetas` (une plegados), `Autenticador.evaluar` 64–66, `Metadatos` (`VALOR_ATRIBUTO` ≤ 8192) | Un `d=`/`s=` no validado y plegado en muchas líneas puede llevar `autenticacion.dkim.firmas` por encima de 8192 caracteres: falla el estado → `451` para ese mensaje (el remitente solo se perjudica a sí mismo). Un dominio del `From` no llega a ese tamaño (líneas ≤ 1000 octetos y la expresión `DIRECCION` no cruza plegados) | Registrado; POR_VERIFICAR con prueba |
| H-DOC-F5F7-13 | INFORMATIVO | `Spf.valor` 413 | La macro `%{r}` se admite fuera de `exp` (el comentario dice «solo en exp») | Registrado |

# 7. Explicación oral (≈ 1 minuto)

«La autenticación tiene cinco piezas. `ResolutorDns` hace las consultas y distingue «no hay registro» de «no pude preguntar»; en el laboratorio lee un archivo de zona. `Spf` comprueba si la IP real del cliente está autorizada para el dominio de MAIL FROM, con todos los mecanismos y los límites de diez consultas y dos vacías. `Dkim` verifica las firmas sobre el original con las primitivas del JDK y rechaza SHA-1, claves cortas y `l=`. `Dmarc` exige un único From, busca la política subiendo por el árbol DNS como pide RFC 9989 y comprueba la alineación. `Autenticador` lo junta antes de la política y escribe los resultados en el estado; el resultado decide solo a través de la política de IncideSec, y un error temporal nunca cuenta como aprobado.»

# 8. Preguntas difíciles

1. **¿Por qué SPF pass no basta para DMARC?** SPF valida MAIL FROM; DMARC exige que coincida (alineado) con el `From:` que ve el usuario.
2. **¿Por qué verificas DKIM sobre el original y no sobre la copia?** La copia lleva cabeceras añadidas por nosotros; la firma se hizo sobre lo que llegó.
3. **¿Qué pasa si el DNS falla a mitad?** TEMPERROR; la política puede DIFERIR (`politica-f7.properties`, regla `spf=TEMPERROR`).
4. **¿Tu `Authentication-Results` es siempre fiable?** Hoy no del todo: un selector DKIM con espacios puede hacer que muestre `dkim=pass` sin serlo (H-DOC-F5F7-01, registrado y no corregido). La política sí usa el resultado real.
5. **¿Validaste con DNS reales?** No; solo con una zona de laboratorio. `Jndi` está sin validar.

**Errores a evitar:** «DMARC pass = remitente legítimo seguro» (prueba autorización del dominio, no intención); «DNS de laboratorio = DNS real validado»; «el servidor firma DKIM» (solo verifica).
