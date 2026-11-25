# F1 — `arranque/`: `Configuracion` y `Principal`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-20). NO VALIDADO EN UBUNTU.** Código en `smtp/src/main/java/com/incidesec/smtp/arranque/`, sin confirmar en Git.

Plantilla A–J por método:
- **A.** Identificación.
- **B.** Propósito.
- **C.** Entradas.
- **D.** Ejecución.
- **E.** Dependencias y llamadores.
- **F.** Salida y errores.
- **G.** Ejemplo.
- **H.** Justificación.
- **I.** Pruebas.
- **J.** Defensa.

Las líneas citadas corresponden al estado del 2026-11-20.

| Archivo | Líneas | Contenido |
|---|---:|---|
| `Configuracion.java` | 107 | `record` con 9 componentes, constante `DOMINIOS_RESERVADOS`, constructor compacto y 3 métodos estáticos |
| `Principal.java` | 41 | Constructor privado y `main` |

> **Actualizado el 2026-11-25 (F2, commit local `730c414`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.**
> - `Configuracion.java` pasa a 182 líneas: 13 componentes, 3 constantes públicas de la cola, un constructor de compatibilidad de 9 argumentos, `conCola` y 2 métodos estáticos nuevos (`largo` y `ruta`). Secciones §1.0a, §1.1a y §1.4.
> - `Principal.java` pasa a 74 líneas: abre la cola si hay `--directorio-cola`, tiene el código de salida 3 y el *hook* cierra servidor y cola. Sección §2.2, nota F2.
> - Las líneas de las notas «F2» son las de `730c414`; las del resto, las del 2026-11-20.
>
> **Actualizado el 2026-11-25 (F3 `2081c45` y F4 `c7b27fc`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.**
> - `Configuracion.java` pasa a 17 componentes y 217 líneas: F3 añade `maxConexionesPorIp`, `maxComandosSesion`, `maxMensajesSesion`, las constantes `MAX_*` y `conLimitesAbuso`; F4 añade `politicas` y su validación. Secciones §1.0b, §1.1 (nota F3/F4), §1.1c y §1.2 (nota F3/F4).
> - `Principal.java` pasa a 91 líneas (F4): carga la política, sale con 2 si es inválida, registra versión, huella y conflictos y abre la cola con `ClasificadorPoliticas`. Sección §2.2, nota F4.
> - Las líneas de las notas «F3/F4» son las de `c7b27fc`.
>
> **Actualizado el 2026-11-25 (revisión `356406a`, F5 `fc258fb`, F6 `7baa204` y F7 `a3fcdb7`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.**
> - `Configuracion.java` **no cambia** (`git diff c7b27fc a3fcdb7` vacío para el archivo).
> - **Nuevo** `Opciones.java` (126 líneas): opciones de F5 a F7 separadas de `Configuracion` (§3).
> - `Principal.java` pasa a 200 líneas: `VERSION`, campo estático `remotas`, `main` reescrito (cliente, TLS, DNS, outbox, entrega, integración) y **nuevo** `abrirCola` (§4). Líneas de `a3fcdb7`.

---

# 1. `Configuracion.java`

## 1.0 El record

| Componente | Tipo | Predeterminado | Rango aceptado | Uso |
|---|---|---|---|---|
| `puerto` | `int` | 2525 | 0 (efímero, para pruebas) o 1024–65535 | `ServidorSmtp.iniciar` |
| `nombreServidor` | `String` | `smtp.lab.invalid` | `[A-Za-z0-9.-]{1,253}` | Banner, HELO y EHLO |
| `destinatarios` | `Set<String>` | `buzon@lab.invalid`, `postmaster@lab.invalid` | Buzones válidos de dominios reservados | `PoliticaDestinatarios` |
| `maxConexiones` | `int` | 8 | 1–64 | Semáforo de `ServidorSmtp` |
| `maxDestinatarios` | `int` | 10 | 1–100 | `SesionSmtp.rcpt` (452) |
| `maxOctetosMensaje` | `int` | 1 048 576 (1 MiB) | 1–10 MiB | `SIZE` en EHLO; `SesionSmtp.mail` y `LectorDatos.leer` (552) |
| `timeoutLecturaMs` | `int` | 30 000 | 100–600 000 | `Socket.setSoTimeout` |
| `duracionMaxSesionMs` | `long` | 300 000 (5 min) | 100–3 600 000 | Plazo absoluto de `LectorLineas` |
| `maxErrores` | `int` | 10 | 1–100 | `SesionSmtp.atender` (421) |

`DOMINIOS_RESERVADOS = [".invalid", ".test", ".example", ".localhost"]` son los sufijos reservados por las RFC 2606 y 6761, que nunca existen en Internet.

**No hay componente de dirección de escucha:** 127.0.0.1 está fijo en `ServidorSmtp.loopback()`. Es una decisión de seguridad: una opción para escuchar en todas las interfaces se puede activar por error, y una que no existe no.

## 1.0a Componentes nuevos de F2 (2026-11-25, `730c414`, líneas 19–33 y 83–85)

| Componente | Tipo | Predeterminado | Rango aceptado | Clave | Uso |
|---|---|---|---|---|---|
| `directorioCola` | `Path` | `null` (modo F1: todo DATA válido da 451) | No vacío y sin caracteres de control (`ruta`) | `--directorio-cola` | `Principal.main` → `ColaDurable.abrir` |
| `maxMensajesCola` | `int` | `MAX_MENSAJES_COLA` = 1000 | 1–1 000 000 | `--max-mensajes-cola` | `ColaDurable.Limites.maxMensajes` |
| `maxOctetosCola` | `long` | `MAX_OCTETOS_COLA` = 256 MiB | `maxOctetosMensaje` – 64 GiB | `--max-octetos-cola` | `ColaDurable.Limites.maxOctetos` |
| `minLibreOctetos` | `long` | `MIN_LIBRE_OCTETOS` = 64 MiB | 0 – 1 TiB | `--min-libre-octetos` | `ColaDurable.Limites.minLibre` |

- Las tres constantes son `public static final` (líneas 83–85).
- El mínimo de `maxOctetosCola` es `maxOctetosMensaje`: con la reserva de la cola (`octetos + (enCurso + 1) × maxOctetosMensaje ≤ maxOctetos`), una cuota menor no admitiría ni un mensaje.
- **Nuevo sentido de `PRESUPUESTO_MENSAJES` (32 MiB, línea 42):** en F1 limitaba la memoria de los mensajes guardados enteros. Desde F2 el contenido va por *streaming* a disco, y el tope se conserva como **límite conservador de la carga simultánea** (`maxConexiones × maxOctetosMensaje`). El comentario `shortcut:` del código dice ahora «revisarlo si F4 necesita más memoria por análisis». El mensaje de error pasa a «(carga simultanea maxima)».
- Las rutas las indica el operador por la línea de órdenes, nunca un cliente SMTP.

## 1.0b Componentes nuevos de F3 y F4 (2026-11-25, `c7b27fc`, líneas 32–36 y 97–103)

| Componente | Tipo | Predeterminado | Rango aceptado | Clave | Uso |
|---|---|---|---|---|---|
| `maxConexionesPorIp` (F3) | `int` | `min(MAX_CONEXIONES_POR_IP, maxConexiones)` = 4 con los valores por defecto | 1 – `maxConexiones` | `--max-conexiones-por-ip` | `ServidorSmtp.entrarIp` (421 por dirección) |
| `maxComandosSesion` (F3) | `int` | `MAX_COMANDOS_SESION` = 1000 | 10 – 100 000 | `--max-comandos-sesion` | `SesionSmtp.atender` (421) |
| `maxMensajesSesion` (F3) | `int` | `MAX_MENSAJES_SESION` = 20 | 1 – 1000 | `--max-mensajes-sesion` | `SesionSmtp.mail` (421) |
| `politicas` (F4) | `Path` | `null` (política `PREDETERMINADA`: ENTREGAR, versión 0) | No vacío y sin caracteres de control (`ruta`); exige `directorioCola` | `--politicas` | `Principal.main` → `ClasificadorPoliticas.politicaDe` |

- Las tres constantes F3 son `public static final` (líneas 101–103). Su comentario: «Una sesión legítima de laboratorio usa unas decenas de comandos; estos topes solo cortan abusos».
- El por IP nunca supera el global: el valor por defecto se recorta con `Math.min` (en `desdeArgumentos` y en el constructor de 9 argumentos), y un valor explícito mayor que `maxConexiones` falla el rango.
- `PRESUPUESTO_MENSAJES` no cambia en F4, aunque su comentario pedía revisarlo si el análisis necesitaba memoria (hallazgo H-F4-05 de `../15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md`).

## 1.1 Constructor compacto `public Configuracion { … }` (líneas 36–69)

> **Modificado el 2026-11-24 (`6a1b793`):** dos validaciones nuevas, los pasos 3b y 4b de «D».
> - **Qué cambió:** se rechazan los destinatarios equivalentes repetidos (H-F1-01) y se limita el producto `maxConexiones × maxOctetosMensaje` a `PRESUPUESTO_MENSAJES` = 32 MiB (H-F1-06).
> - **Por qué:**
>   - con dos entradas equivalentes, la política no sabría cuál es la identidad canónica;
>   - con los rangos anteriores (64 × 10 MiB), el contenido en memoria podía llegar a 640 MiB, y en el pico de lectura a unas tres veces eso.
> - **Alternativa descartada para H-F1-06:** derivar el tope de `Runtime.maxMemory()`. Haría que la misma configuración fuera válida en un equipo e inválida en otro, y las pruebas dejarían de ser deterministas.
> - **Riesgo que corrige:** agotar el *heap* (`OutOfMemoryError`, que tumbaría todas las sesiones) con una configuración legal.
> - **Pruebas:** `U-CFG-04` (`a@lab.invalid,A@LAB.invalid` → rechazo) y `U-CFG-05` (64 × 1 MiB y 8 × 10 MiB → rechazo; 32 × 1 MiB y 3 × 10 MiB → aceptadas).
> - **Defensa:** «El presupuesto es un control temporal de F1, documentado con `shortcut:` en el código. En F2 el mensaje se escribirá por *streaming* a disco y el límite pasará a ser de espacio en disco, no de memoria.»
>
> **Memoria máxima teórica con el tope** (por mensaje en lectura):
> - el `ByteArrayOutputStream` de `LectorDatos` crece por duplicación: hasta unas 2 veces el tamaño mientras copia;
> - `toByteArray()` hace una copia final: 1 vez más;
> - pico ≈ 3 × 32 MiB ≈ 96 MiB para todas las sesiones simultáneas;
> - más, por conexión, 8 KiB del búfer de `LectorLineas`, como mucho ~1 KiB de línea y la pila de un hilo virtual.
>
> Con los valores predeterminados (8 × 1 MiB) el pico es ≈ 24 MiB.

- **A.** Constructor canónico compacto del record. Lo invocan `desdeArgumentos` y las pruebas.
- **B.** Impedir que exista una configuración insegura o incoherente: rechaza en el arranque, nunca durante una sesión.
- **C.** Los 9 componentes.
- **D.**
  1. `puerto`: si no es 0 y está fuera de 1024–65535, lanza `IllegalArgumentException`. Por debajo de 1024 haría falta root en Linux, que F1 prohíbe.
  2. `nombreServidor` debe cumplir `[A-Za-z0-9.-]{1,253}`, sin espacios ni caracteres de control. Viaja en el banner, así que un salto de línea inyectaría una respuesta SMTP falsa.
  3. `destinatarios` no puede ser nulo ni estar vacío. Cada uno debe:
     - pasar `RutaSmtp.buzonValido`;
     - tener un dominio (desde la `@`, en minúsculas) que termine en un sufijo reservado. `@lab.invalid` termina en `.invalid`; `@gmail.com` no, y se rechaza.
  3b. Si dos destinatarios tienen la misma `PoliticaDestinatarios.clave` (solo difieren en mayúsculas), lanza `IllegalArgumentException("destinatarios equivalentes repetidos …")`.
  4. `rango(...)` aplica los 6 límites numéricos.
  4b. Si `(long) maxConexiones * maxOctetosMensaje > PRESUPUESTO_MENSAJES` (32 MiB), lanza `IllegalArgumentException`. El `(long)` evita el desbordamiento de `int` en la multiplicación.
  5. `destinatarios = Set.copyOf(destinatarios)`: crea una copia inmutable, de modo que cambiar el conjunto original no altera la política.
- **E.** Usa `RutaSmtp.buzonValido` y `PoliticaDestinatarios.clave` (nueva dependencia `arranque → destinatarios`, sin ciclo: `destinatarios` no importa nada del proyecto). Lo llaman `desdeArgumentos`, `PruebasIntegracion.config` y `PruebasUnitarias`.
- **F.** `IllegalArgumentException` con la clave y el valor. `Set.copyOf` lanza `NullPointerException` si hay un elemento nulo (no ocurre desde los argumentos).
- **G.** `--destinatarios=yo@gmail.com` lanza «destinatario fuera de un dominio reservado de laboratorio».
- **H.** El límite de dominios reservados hace imposible que F1 «acepte» correo de un dominio real, aunque alguien lo configure por error.
- **I.** `U-CFG-03`: 10 configuraciones inválidas, incluidas `--puerto=25`, `--destinatarios=yo@gmail.com` y `--max-octetos-mensaje=20000000`.
- **J.** «¿Por qué no se puede usar un dominio real?» Porque F1 no tiene SPF, DKIM, TLS ni cola: anunciar un dominio real sería engañar al remitente.

> **Modificado el 2026-11-25 (F2, `730c414`; ahora líneas 44–81).** «C» pasa a 13 componentes. «D» paso 4 aplica 9 rangos (los 6 anteriores más `max-mensajes-cola`, `max-octetos-cola` y `min-libre-octetos`, tabla de §1.0a). `directorioCola` no se valida aquí: lo valida `ruta` al leerlo de la línea de órdenes, y `null` es válido. Pruebas: los rangos nuevos **no** tienen prueba automática propia; `F2-PRO-01` arranca con `--directorio-cola` y `--min-libre-octetos=0`.

> **Modificado el 2026-11-25 (F3 `2081c45` y F4 `c7b27fc`; ahora líneas 48–90).** «C» pasa a 17 componentes. «D» paso 4 aplica 12 rangos: los 9 anteriores más `max-conexiones-por-ip` (1 – `maxConexiones`), `max-comandos-sesion` (10 – 100 000) y `max-mensajes-sesion` (1 – 1000). **F4:** si `politicas != null` y `directorioCola == null`, lanza `IllegalArgumentException("--politicas requiere --directorio-cola (sin cola no se acepta correo)")`: sin cola, todo DATA recibe 451 y una política no tendría efecto. Pruebas: `F3-CFG-01` (5 valores fuera de rango) y `F4-CFG-01` (`--politicas` sin cola).

## 1.1a `public Configuracion(int puerto, String nombreServidor, Set<String> destinatarios, int maxConexiones, int maxDestinatarios, int maxOctetosMensaje, int timeoutLecturaMs, long duracionMaxSesionMs, int maxErrores)` (líneas 88–93) — **nuevo el 2026-11-25 (F2)**

- **A.** Constructor público, no canónico.
- **B.** Mantener la forma de 9 argumentos de F1: una configuración **sin** cola durable.
- **C.** Los 9 componentes de F1.
- **D.** `this(…, null, MAX_MENSAJES_COLA, MAX_OCTETOS_COLA, MIN_LIBRE_OCTETOS)`: delega en el canónico, que valida todo. **Desde F3/F4 (líneas 106–112)** pasa además `Math.min(MAX_CONEXIONES_POR_IP, maxConexiones)`, `MAX_COMANDOS_SESION`, `MAX_MENSAJES_SESION` y `politicas = null`.
- **E.** Lo llama `PruebasIntegracion.config` (las pruebas de protocolo).
- **F.** `IllegalArgumentException` del constructor canónico.
- **G.** `new Configuracion(0, "smtp.lab.invalid", Set.of("buzon@lab.invalid", "otro@lab.invalid"), …)`.
- **H.** Evita tocar todas las pruebas de F1 al añadir 4 componentes.
- **I.** Todas las pruebas `I-*`.
- **J.** Sin observaciones.

## 1.1b `public Configuracion conCola(Path directorio)` (líneas 96–100) — **nuevo el 2026-11-25 (F2)**

- **A.** Método público de instancia.
- **B.** Obtener la misma configuración con la cola en `directorio`.
- **C.** `directorio`.
- **D.** `new Configuracion(…, directorio, maxMensajesCola, maxOctetosCola, minLibreOctetos)` con los demás componentes iguales.
- **E.** **Sin llamadores** en `730c414` (ni en `main` ni en las pruebas). **Sigue sin llamadores en `c7b27fc`** (`git grep conCola c7b27fc -- smtp/src` solo encuentra la declaración, línea 115); F3 y F4 solo le añadieron los componentes nuevos.
- **F.** `IllegalArgumentException` del constructor canónico.
- **G.** `config.conCola(Path.of("/var/lib/incidesec-smtp"))`.
- **H.** Pensado para pruebas que partan de una configuración F1. Hoy no se usa: candidato a eliminarse si F3 no lo necesita.
- **I.** Ninguna.
- **J.** Sin observaciones.

## 1.1c `public Configuracion conLimitesAbuso(int porIp, int comandos, int mensajes)` (líneas 122–127) — **nuevo el 2026-11-25 (F3)**

- **A.** Método público de instancia.
- **B.** La misma configuración con otros límites de abuso.
- **C.** `porIp` (conexiones simultáneas por dirección), `comandos` (por sesión) y `mensajes` (por sesión).
- **D.** `new Configuracion(…, porIp, comandos, mensajes, politicas)` con los demás componentes iguales; el constructor canónico valida los rangos.
- **E.** Solo lo llaman las pruebas: `F3-IP-01` (`conLimitesAbuso(2, 1000, 20)`), `F3-CMD-01` (`4, 10, 20`), `F3-MSG-01` (`4, 1000, 2`) y `F3-REG-01` (`1, 20, 1`).
- **F.** `IllegalArgumentException` si un valor está fuera de rango.
- **G.** `base().conLimitesAbuso(4, 10, 20)`.
- **H.** Permite probar topes bajos sin cambiar el constructor de 9 argumentos que usan las pruebas de F1. Mismo patrón que `conCola` (que sigue sin llamadores).
- **I.** `F3-IP-01`, `F3-CMD-01`, `F3-MSG-01`, `F3-REG-01`.
- **J.** «¿Lo usa producción?» No: en producción los límites llegan por `desdeArgumentos`.

## 1.2 `public static Configuracion desdeArgumentos(String... args)` (líneas 75–107)

- **A.** Fábrica pública y estática. La llama `Principal.main`.
- **B.** Traducir la línea de órdenes a una `Configuracion` validada.
- **C.** `args` en la forma `--clave=valor`. Las claves son `puerto`, `nombre-servidor`, `destinatarios` (separados por comas), `max-conexiones`, `max-destinatarios`, `max-octetos-mensaje`, `timeout-lectura-ms`, `duracion-max-sesion-ms` y `max-errores`.
- **D.**
  1. Inicializa las 9 variables locales con los valores predeterminados.
  2. Por cada argumento:
     - exige que empiece por `--` y contenga `=`;
     - separa la clave y el valor por el **primer** `=`;
     - con un `switch` de reglas, asigna la variable o lanza la excepción «clave desconocida».
  3. Llama al constructor, que valida todo.
- **E.** Usa `entero(...)`. La llama `Principal.main`.
- **F.** Devuelve la `Configuracion`; si falla, lanza `IllegalArgumentException`.
- **G.** `desdeArgumentos("--puerto=2626", "--max-errores=3")`: puerto 2626, 3 errores y el resto predeterminado.
- **H.** Sin bibliotecas de línea de órdenes, por la regla de no añadir dependencias. No hay archivo de configuración porque F1 no lo necesita (se evita «configuración para después»), ni variables de entorno porque F1 no maneja secretos.
- **I.** `U-CFG-01` (valores predeterminados), `U-CFG-02` (análisis) y `U-CFG-03` (claves y formatos inválidos).
- **J.** «¿Una clave mal escrita se ignora?» No: falla el arranque. Un error tipográfico en `max-conexiones` no deja el límite sin efecto en silencio.

> **Modificado el 2026-11-25 (F2, `730c414`; ahora líneas 106–147).** Inicializa 13 variables (`directorioCola = null` y las tres de la cola con sus constantes) y el `switch` admite 4 claves nuevas: `directorio-cola` → `ruta`, `max-mensajes-cola` → `entero`, `max-octetos-cola` → `largo` y `min-libre-octetos` → `largo`. Llama al constructor canónico de 13 argumentos. Ejemplo: `--directorio-cola=/var/lib/incidesec-smtp --max-mensajes-cola=500`.

> **Modificado el 2026-11-25 (F3 `2081c45` y F4 `c7b27fc`; ahora líneas 132–182).** Cuatro claves más: `max-conexiones-por-ip` → `entero` (guardada en un `Integer porIp`, `null` si no se indica), `max-comandos-sesion` → `entero`, `max-mensajes-sesion` → `entero` y `politicas` → `ruta`. Al construir, `porIp == null ? Math.min(MAX_CONEXIONES_POR_IP, maxConexiones) : porIp`: el valor por defecto se adapta a un `--max-conexiones` menor que 4, y uno explícito se valida tal cual. Llama al constructor canónico de 17 argumentos. Pruebas: `F3-CFG-01` (predeterminados 4/1000/20, valores explícitos y `--max-conexiones=2` → por IP 2) y `F4-CFG-01` (`--politicas` leído).

## 1.3 Métodos auxiliares (A–J común)

| Método (líneas) | Qué hace | Error |
|---|---|---|
| `private static int entero(String clave, String valor)` (94–100) | `Integer.parseInt(valor)` | Convierte `NumberFormatException` en `IllegalArgumentException("<clave> debe ser un numero entero")` |
| `private static void rango(String clave, long valor, long min, long max)` (102–106) | Comprueba `min ≤ valor ≤ max` | `IllegalArgumentException("<clave> fuera de rango (min-max)")` |

- **A–C.** Privados y estáticos, sin estado. Los usan `desdeArgumentos` y el constructor.
- **D–F.** Lo de la tabla.
- **G.** `--puerto=x` da «puerto debe ser un numero entero: x».
- **H.** Los mensajes llevan la clave, para que el estudiante sepa qué corregir.
- **I.** `U-CFG-03`.
- **J.** Sin observaciones.

Desde `730c414`, `entero` está en las líneas 169–175 y `rango` en 177–181.

## 1.4 Métodos auxiliares nuevos de F2 (2026-11-25, `730c414`)

| Método (líneas) | Qué hace | Error |
|---|---|---|
| `private static long largo(String clave, String valor)` (149–155) | `Long.parseLong(valor)` | Convierte `NumberFormatException` en `IllegalArgumentException("<clave> debe ser un numero entero: <valor>")` |
| `private static Path ruta(String clave, String valor)` (158–167) | Si `valor.isBlank()` o algún carácter es de control (`Character::isISOControl`), lanza «`<clave>` invalido». Si no, `Path.of(valor)`; una `InvalidPathException` se convierte en `IllegalArgumentException("<clave> invalido: <motivo>")` | `IllegalArgumentException` |

- **A.** Privados y estáticos. Los usa `desdeArgumentos`.
- **B.** `largo` admite los tamaños de la cola, que no caben en un `int` (64 GiB). `ruta` convierte el texto del operador en un `Path`.
- **C.** La clave (para el mensaje) y el valor.
- **D.** Lo de la tabla.
- **E.** Usan `Long.parseLong`, `Character.isISOControl` y `Path.of`.
- **F.** `IllegalArgumentException`, que `Principal` convierte en el código de salida 2.
- **G.** `--directorio-cola=` (vacío) → «directorio-cola invalido».
- **H.** Rechazar los caracteres de control evita rutas con saltos de línea o NUL, que confundirían el registro o el sistema de archivos. `ruta` no comprueba que el directorio exista: lo crea `ColaDurable.abrir`.
- **I.** **Sin prueba automática** (ni de valores válidos ni de errores), salvo `--directorio-cola` válido en `F2-PRO-01`.
- **J.** «¿Puede un cliente SMTP influir en la ruta de la cola?» No: solo la línea de órdenes del operador.

---

# 2. `Principal.java`

## 2.1 `private Principal()` (línea 12)

Constructor privado vacío, para que nadie instancie una clase que solo tiene `main`. Es trivial: A–J común con 1.3, sin pruebas propias.

## 2.2 `public static void main(String[] args)` (líneas 15–40)

> **Reescrito en F5–F7 (`a3fcdb7`, líneas 44–170):** ver §4.2. En particular, la carga de la política pasa a `abrirCola` y una política inválida sale ahora con **3**, no con 2 (§4.3, H-DOC-F5F7-14).

- **A.** Punto de entrada declarado en el manifiesto del JAR (`maven-jar-plugin`, `mainClass`).
- **B.** Arrancar el receptor F1 con la aceptación **no durable** y pararlo de forma ordenada.
- **C.** `args`: los de `desdeArgumentos`.
- **D.**
  1. Si no está definida, fija la propiedad `java.util.logging.SimpleFormatter.format` a una línea por registro (fecha, nivel, clase y mensaje). Tiene que hacerse antes del primer uso de `Logger`, porque el formateador lee el formato al crearse.
  2. `Configuracion.desdeArgumentos(args)`. Si falla, escribe «Configuracion invalida: …» en `stderr` y termina con `System.exit(2)`.
  3. `new ServidorSmtp(config, Aceptacion.SIN_PERSISTENCIA_F1)`: aquí queda fijado que F1 **nunca** responde 250 a DATA.
  4. `servidor.iniciar()`. Si el puerto está ocupado, escribe «No se pudo escuchar en 127.0.0.1:<p>» y termina con `System.exit(1)`.
  5. Registra un *shutdown hook* que llama a `servidor.close()`. Se ejecuta con Ctrl+C o con SIGTERM (`kill`), pero **no** con `kill -9` ni con `Stop-Process` de Windows, que matan el proceso.
  6. Registra en el log la advertencia de F1.
  7. `main` termina, pero el proceso sigue vivo: el hilo `smtp-aceptador` es de plataforma, no *daemon*.
- **E.** Usa `Configuracion`, `ServidorSmtp` y `Aceptacion`.
- **F.** Códigos de salida:
  - 2: configuración inválida;
  - 1: no puede escuchar;
  - con el *hook*: la JVM termina con 130 tras SIGINT y con 143 tras SIGTERM (128 más el número de la señal), no con 0. Corregido el 2026-11-25; el valor real en Ubuntu está POR_VERIFICAR (`../12_APAGADO_Y_REGISTRO_F1.md` §6).
- **G.** `java -jar target/incidesec-smtp-0.1.0-F1.jar --puerto=2526`.
- **H.** Distintos códigos de salida permiten que un script o un servicio futuro distinga un error de configuración de un puerto ocupado.
- **I.** No tiene prueba automática (llamaría a `System.exit`). **Probado a mano en Windows** el 2026-11-20 (transcripción en `06_PRUEBAS.md` §3): arranque, escucha en `127.0.0.1:2525` y parada con `Stop-Process` (la parada ordenada por el *hook* **no** se probó). En Ubuntu (2026-11-24, DECLARADO): parada con `Ctrl+C` (SIGINT) y puerto liberado según `ss`; el registro capturado con `tee` no muestra `servidor detenido` y está pendiente de evidencia. Análisis completo del apagado en `../12_APAGADO_Y_REGISTRO_F1.md`.
- **J.** «¿Qué pasa con una sesión abierta al pulsar Ctrl+C?» El *hook* llama a `close()`, que cierra los sockets. La transacción en curso se pierde y el cliente reintenta, porque nunca recibió un 250.

> **Modificado el 2026-11-25 (F2, `730c414`; ahora líneas 22–73).**
> - **B (F2).** Arrancar el receptor en modo F1 (sin `--directorio-cola`) o con la cola durable, y pararlo de forma ordenada.
> - **D (F2).** Tras el paso 2:
>   1. `log = Logger.getLogger(Principal.class.getName())`; `cola = null`; `aceptacion = Aceptacion.SIN_PERSISTENCIA_F1`.
>   2. Si `config.directorioCola() != null`: `ColaDurable.abrir(directorio, new ColaDurable.Limites(maxMensajesCola, maxOctetosCola, minLibreOctetos, maxOctetosMensaje), SistemaArchivos.REAL)`. Si lanza `IOException`, escribe «No se pudo abrir la cola: `<mensaje>`» en `stderr` y termina con `System.exit(3)`. Si no, `aceptacion = cola`.
>   3. `new ServidorSmtp(config, aceptacion)`.
>   4. `servidor.iniciar()`. Si el puerto está ocupado, escribe el error, **cierra la cola** si existe y termina con `System.exit(1)`.
>   5. El *shutdown hook* (hilo `smtp-parada`) llama a `servidor.close()` y, si hay cola, a `colaFinal.close()`. `colaFinal` es una copia final de `cola`, necesaria para usarla dentro de la lambda.
>   6. Registra en INFO «modo F1: sin cola durable; todo DATA valido recibe 451 (no se acepta correo)» o «cola durable activa: un DATA valido recibe 250 solo tras el compromiso en disco».
> - **E (F2).** Usa además `ColaDurable`, `ColaDurable.Limites` y `SistemaArchivos.REAL`.
> - **F (F2).** Códigos de salida propios: 2 configuración inválida, 1 puerto ocupado, **3 cola inutilizable** (estructura insegura, otro proceso con el cerrojo o fallo de disco). Solo se captura `IOException`: una `RuntimeException` de la recuperación (por ejemplo, `DirectoryIteratorException`) saldría de `main` sin el código 3.
> - **G (F2).** `java -jar target/incidesec-smtp-0.2.0-F2.jar --directorio-cola=<ruta> --puerto=2525`.
> - **H (F2).** La durabilidad **no** depende del *hook*: sin él (`kill -9`, corte), la recuperación al arrancar deja la cola coherente (comentario de la clase). Cerrar la cola en el *hook* solo suelta el cerrojo antes.
> - **I (F2).** `F2-PRO-01` lanza `Principal` en otra JVM con `--directorio-cola`, `--puerto=0`, `--max-octetos-mensaje=2048` y `--min-libre-octetos=0`, y lo mata con `destroyForcibly()`. El código 3 y el cierre de la cola en el *hook* **no** tienen prueba automática.
> - **J (F2).** «¿Qué pasa si arrancas dos servidores con la misma cola?» El segundo no obtiene el cerrojo y termina con el código 3.

> **Modificado el 2026-11-25 (F4, `c7b27fc`; ahora líneas 24–90).**
> - **D (F4).** Dentro del `if (config.directorioCola() != null)`, **antes** de abrir la cola:
>   1. `politica = ClasificadorPoliticas.politicaDe(config.politicas())`. Si lanza `IOException`, escribe «Politica invalida: `<mensaje>`» en `stderr` y termina con `System.exit(2)` (el mismo código que una configuración inválida: es un error del operador).
>   2. Registra en INFO `politica version=<v> sha256=<huella> reglas=<n> predeterminada=<accion>`, más « (sin archivo: predeterminada de laboratorio)» si no hay `--politicas`. En Windows (2026-11-25): `politica version=1 sha256=76bb4fff…187c79 reglas=4`.
>   3. Por cada `politica.conflictos()`, una advertencia `politica: PRIORIDAD_IGUAL <a> <b> (el empate se resuelve por codigo; revisar)`.
>   4. `ColaDurable.abrir(…, SistemaArchivos.REAL, new ClasificadorPoliticas(politica))`: la sobrecarga de 4 parámetros. Desde F4, el JAR **siempre** clasifica cuando hay cola; el estado `ACEPTADO` ya no lo produce `Principal`.
> - **E (F4).** Usa además `ClasificadorPoliticas` y `Politica`.
> - **F (F4).** El código 2 cubre ahora también la política inválida. Una `RuntimeException` al cargar la política (no debería: `cargar` convierte las de validación) saldría de `main` sin código propio.
> - **G (F4).** `java -jar smtp/target/incidesec-smtp-0.4.0-F4.jar --puerto=2526 --directorio-cola=<temporal> --politicas=smtp/scripts/politica-laboratorio.properties` (ejecución de Windows del 2026-11-25).
> - **H (F4).** Cargar la política **antes** de abrir la cola evita bloquear el cerrojo y ejecutar la recuperación con una configuración que va a fallar. Registrar la huella al arrancar deja constancia de con qué política funcionó el proceso.
> - **I (F4).** `F4-CFG-01` prueba `politicaDe` y la excepción de configuración, no la salida 2 (llamaría a `System.exit`). Los 9 escenarios manuales de Windows (`../15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md` §10.2) arrancaron el JAR con política.
> - **J (F4).** «¿Qué pasa si la política tiene un error?» El servidor no arranca: mejor no recibir correo que recibirlo con reglas que no son las que se escribieron.

---

# 3. `Opciones.java` (F5–F7, nuevo en `fc258fb`; líneas de `a3fcdb7`)

**Dónde vive:** `smtp/src/main/java/com/incidesec/smtp/arranque/Opciones.java`. **Por qué:** añadir las opciones de F5 a F7 sin cambiar el contrato de `Configuracion` (F1–F4) ni sus pruebas. **Quién lo llama:** `Principal.main` (líneas 54–56: `separar` y `desdeArgumentos`), `PruebasF5` (`F5-CFG-01`). **A quién llama:** `URI`, `Path`. **Datos:** argumentos `--clave=valor` con prefijo `--incidesec-`, `--integracion-`, `--buzones`, `--tls-` o `--dns-`. **Controles:** rangos, booleanos estrictos (`true`/`false`), rutas sin controles, exclusiones (`--tls-obligatorio` exige `--tls-almacen`; `--dns-zona` y `--dns-sistema` excluyentes). Ningún secreto llega por argumento: las claves y la contraseña TLS van por el entorno.

## 3.0 `public record Opciones(URI incidesecUrl, long intervaloMs, long timeoutMs, Path buzones, Path almacenTls, boolean tlsObligatorio, Path zonaDns, boolean dnsSistema)` (23–126)
- **A.** Record público de 8 componentes; constantes `PREFIJOS` (paquete) y `NINGUNA` (pública).
- **B.** Opciones validadas de integración (F5), entrega (F6) y TLS/DNS (F7).
- **C.** `incidesecUrl` (`null` = sin integración), `intervaloMs` (500–600 000), `timeoutMs` (500–120 000), `buzones` (`null` = sin entrega), `almacenTls` (`null` = sin STARTTLS), `tlsObligatorio`, `zonaDns` (`null` = sin zona), `dnsSistema`.
- **D.** Ver miembros. Implícitos: accesores, `equals`, `hashCode`, `toString`.
- **E.** `Principal.main`. **F.** `IllegalArgumentException` (→ `Principal` sale con 2).
- **G.** `NINGUNA = (null, 10 000, 15 000, null, null, false, null, false)`.
- **H.** Separar las opciones nuevas evita tocar `Configuracion`, que ya tenía 17 componentes y su propio esquema.
- **I.** `F5-CFG-01`. **J.** «¿`--incidesec-url` y `--politicas` a la vez?» Lo rechaza `Principal.main` (una sola fuente de verdad).

## 3.1 Constructor compacto `public Opciones { … }` (28–37)
A: compacto. B: validar. C: los 8 componentes. D: `rango` de intervalo y timeout; `tlsObligatorio` sin `almacenTls` → «--tls-obligatorio requiere --tls-almacen»; `zonaDns` y `dnsSistema` → «--dns-zona y --dns-sistema son excluyentes». E: `desdeArgumentos`, `NINGUNA`. F: `IllegalArgumentException`. G: `--integracion-intervalo-ms=10` → fuera de rango (`F5-CFG-01`). H: validar en el compacto garantiza que no exista un `Opciones` inválido. I: `F5-CFG-01`. J: «¿Se valida que la URL sea segura?» Aquí no; lo hace `ClienteIncideSec.validarBase`.

## 3.2 `public boolean autenticacion()` (41–43)
A–J: público; `zonaDns != null || dnsSistema`; lo usa `Principal.main` (línea 84) para crear el `Autenticador`; «¿qué activa?» SPF, DKIM y DMARC y que las condiciones `spf/dkim/dmarc` sean evaluables.

## 3.3 `static List<List<String>> separar(String... args)` (46–53)
A: estático de paquete. B: repartir los argumentos entre `Configuracion` y `Opciones`. C: argumentos. D: por argumento, si empieza por algún `PREFIJOS` va a la lista `[1]`, si no a `[0]`. E: `Principal.main` (línea 54). F: no lanza. G: `--puerto=2525 --buzones=/x` → `[[--puerto=2525], [--buzones=/x]]`. H: cada parte la valida su clase (clave desconocida = error). I: indirecta (`F5-CFG-01` usa `desdeArgumentos`). J: «¿`--buzonesX=1`?» Va a `Opciones` y falla como clave desconocida.

## 3.4 `public static Opciones desdeArgumentos(List<String> args)` (55–84)
A: público estático. B: interpretar `--clave=valor`. C: la lista `[1]` de `separar`. D: valores por defecto de `NINGUNA`; por argumento: sin `=` → error; clave = `substring(2, igual)`; `switch`: `incidesec-url` → `uri`; `integracion-intervalo-ms` y `integracion-timeout-ms` → `largo`; `buzones`, `tls-almacen`, `dns-zona` → `ruta`; `tls-obligatorio`, `dns-sistema` → `booleano`; otra → «clave desconocida»; construye (valida el compacto). E: `Principal.main` (línea 56), pruebas. F: `IllegalArgumentException`. G: `--incidesec-url=http://127.0.0.1:8080/api/ingesta/correo --integracion-intervalo-ms=2000` (`F5-CFG-01`). H: el mismo formato que `Configuracion`. I: `F5-CFG-01`. J: «¿Una lista vacía?» Devuelve un valor igual a `NINGUNA`.

## 3.5 Auxiliares `uri(String)` (86–92), `booleano(String, String)` (94–100), `largo(String, String)` (102–108), `ruta(String, String)` (110–119), `rango(String, long, long, long)` (121–125) — A–J común
A: privados estáticos. B: convertir y validar. C: clave y valor (y límites). D: `new URI` (error → «incidesec-url invalida»); solo `true`/`false`; `Long.parseLong`; ruta no vacía, sin caracteres de control, `Path.of` (error → con el motivo); rango cerrado. E: `desdeArgumentos` y el compacto. F: `IllegalArgumentException` con la clave y, salvo en `uri`, el valor. G: `--dns-sistema=si` → «dns-sistema debe ser true o false». H: un error de configuración nunca arranca a medias. I: `F5-CFG-01`. J: «¿Por qué no aceptar `yes`?» Valores explícitos evitan ambigüedades.

---

# 4. `Principal.java` en F5–F7 (`a3fcdb7`)

**Quién lo llama:** la JVM (`Main-Class`). **A quién llama:** `Opciones`, `Configuracion`, `ClienteIncideSec`, `ContextoTls`, `ResolutorDns`, `Autenticador`, `PoliticasRemotas`, `ClasificadorPoliticas`, `ColaDurable`, `Outbox`, `EntregaMaildir`, `Ordenes`, `Integracion`, `ServidorSmtp`. **Controles:** secretos solo del entorno (`INCIDESEC_SMTP_CLAVE_*`, `INCIDESEC_CF_ACCESS_*`, `INCIDESEC_SMTP_TLS_CLAVE`); en el registro solo el esquema y el anfitrión de la URL y los **nombres** de los ámbitos con clave.

## 4.1 `public static final String VERSION = "0.7.0-F7"` (39) y `private static PoliticasRemotas remotas` (173)
`VERSION` viaja en `motivoTecnico` (`new Outbox(cola, VERSION)`, línea 110). `remotas` guarda las políticas remotas creadas en `abrirCola` para pasarlas a `Integracion` (línea 119); es estático y mutable porque `abrirCola` devuelve solo la cola (sin pruebas que lo ejerzan; diseño mejorable, INFORMATIVO).

## 4.2 `public static void main(String[] args)` (44–170) — **reescrito**
- **A.** Público estático. **B.** Arrancar el servidor con las fases activadas por opciones.
- **C.** Argumentos de `Configuracion` y de `Opciones`.
- **D.**
  1. Formato de registro de una línea (igual que antes).
  2. `Opciones.separar`; `Configuracion.desdeArgumentos(parte 0)`; `Opciones.desdeArgumentos(parte 1)`.
  3. Con `incidesecUrl`: exige `--directorio-cola`; rechaza `--politicas` («(laboratorio) y --incidesec-url son excluyentes»); crea `ClienteIncideSec` con las claves y el acceso del entorno y `Duration.ofMillis(timeoutMs)`.
  4. Cualquier `IllegalArgumentException` → «Configuracion invalida: …» y **2**.
  5. Con `almacenTls`: `INCIDESEC_SMTP_TLS_CLAVE` obligatoria; `ContextoTls.cargar`. Con `autenticacion()`: `ResolutorDns.Zona.cargar(zonaDns)` o `new ResolutorDns.Jndi(3000)`; `new Autenticador(dns, nombreServidor, Instant::now)`. Error (`IllegalArgumentException`, `IOException`, `GeneralSecurityException`) → «Configuracion invalida (TLS o DNS): <clase>: <mensaje>» y **2**.
  6. Con `--directorio-cola`: `abrirCola(...)`; `IOException` o `RuntimeException` → «No se pudo abrir la cola: …» y **3**.
  7. Con cliente o `--buzones`: con cliente, `new Outbox(cola, VERSION)` y `cola.observarRechazos(outbox)`; con `--buzones`, `new EntregaMaildir(cola, buzones, nombreServidor, destinatarios, md -> Autenticador.cabecera(md, nombreServidor), Instant::now)` y `entrega = maildir::ejecutar`; `new Integracion(cliente, cola, outbox, remotas, cliente == null ? null : new Ordenes(cola), entrega, intervaloMs)`. `IOException`/`IllegalArgumentException` → cierra la cola y **3**.
  8. Sin `--directorio-cola` pero con `--buzones` o `--incidesec-url` → **2**.
  9. `new ServidorSmtp(config, aceptacion, tls, tlsObligatorio)`; `iniciar` (puerto ocupado → cierra la cola y **1**).
  10. `integracion.iniciar()`; registros «integracion con IncideSec activa: <esquema>://<anfitrión> (claves: [ÁMBITOS])» y «entrega local Maildir activa (laboratorio; no es IMAP ni webmail)».
  11. *Hook* `smtp-parada`: `integracion.close()`, `servidor.close()`, `cola.close()`.
  12. Registro del modo (F1 sin cola o cola durable).
- **E.** Ver arriba. **F.** 1, 2, 3; con el *hook*, 143 tras SIGTERM (paso 10 del guion Ubuntu, PENDIENTE).
- **G.** Ver `15_GUIONES_F5_F7.md` §1.9 (`arrancar`).
- **H.** TLS y DNS se cargan **antes** de abrir la cola (no se bloquea el cerrojo con una configuración que va a fallar). La consistencia no depende del *hook*.
- **I.** Sin prueba automática (`System.exit`). Humo del JAR en Windows según el coordinador (doc 18 §7, doc 20 cabecera); Ubuntu PENDIENTE.
- **J.** «¿Puede arrancar con integración y sin ninguna clave?» Sí: el cliente se crea y el hilo no llama a nada; el registro muestra `claves: []`.

## 4.3 `private static ColaDurable abrirCola(Configuracion config, ClienteIncideSec cliente, Autenticador autenticador, Logger log)` (175–199) — **nuevo**
- **A.** Privado estático; `IOException`.
- **B.** Elegir la fuente de política y abrir la cola con su clasificador.
- **C.** Configuración, cliente (o `null`), autenticador (o `null`), registro.
- **D.** Con cliente: `Files.createDirectories(directorioCola)`; `remotas = new PoliticasRemotas(directorioCola.toAbsolutePath(), REAL, autenticador != null)`; fuente `remotas::actual`, origen `INCIDESEC`. Sin cliente: `ClasificadorPoliticas.politicaDe(config.politicas(), autenticador != null)`; registra versión, huella, reglas y predeterminada; avisa de cada conflicto; fuente constante, origen `LOCAL`. Después `ColaDurable.abrir(…, new ClasificadorPoliticas(fuente, origen, AnalizadorMensaje::analizar, autenticador))`.
- **E.** `main` (línea 99).
- **F.** `IOException` de la caché remota, de la política local o de la cola.
- **G.** `--politicas=smtp/scripts/politica-f7.properties --dns-zona=…` → origen `LOCAL` con condiciones `dmarc` y `spf`.
- **H.** `createDirectories` antes de `PoliticasRemotas` porque la caché vive dentro de la cola; `ColaDurable.abrir` restringe después los permisos.
- **I.** Indirecta (arranque del JAR). **J.** «¿Qué código de salida da una política local inválida?» **3**, con el mensaje «No se pudo abrir la cola: IOException: politica invalida: …». En F4 era **2** con «Politica invalida: …» (§2.2 nota F4). Es un cambio de comportamiento no documentado en `Principal` (su Javadoc dice «3 cola inutilizable») → **H-DOC-F5F7-14** (BAJA, discrepancia).
