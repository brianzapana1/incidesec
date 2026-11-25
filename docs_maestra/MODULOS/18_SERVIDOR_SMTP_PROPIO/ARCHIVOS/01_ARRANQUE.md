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

---

# 2. `Principal.java`

## 2.1 `private Principal()` (línea 12)

Constructor privado vacío, para que nadie instancie una clase que solo tiene `main`. Es trivial: A–J común con 1.3, sin pruebas propias.

## 2.2 `public static void main(String[] args)` (líneas 15–40)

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
