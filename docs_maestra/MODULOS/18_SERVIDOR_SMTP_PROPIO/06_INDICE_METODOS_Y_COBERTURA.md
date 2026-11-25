# 18 — Índice de métodos y cobertura documental (F1 y F2)

> Creado el 2026-11-20 con la implementación F1 (`10_IMPLEMENTACION_F1.md`). El inventario se verificó con `javap -p` sobre `smtp/target/classes`, compilado ese día desde las fuentes actuales. **Reverificado con `javap -p` el 2026-11-24** tras `6a1b793`.
>
> **Actualizado el 2026-11-25 con F2 (commit local `730c414`, `13_IMPLEMENTACION_F2_COLA_DURABLE.md`).** El recuento se hizo **a mano sobre `git show 730c414:<ruta>`**, declaración por declaración, porque el árbol de trabajo de `smtp/` cambia en paralelo con F3 y `javap` no estaba disponible en el entorno de esta sincronización. La lista de `smtp/target/classes` (que puede ser ya de F3) contiene las clases esperadas, incluidas `Aceptacion$1` y `ColaDurable$BorradorDurable`. Reverificar con `javap -p` sobre un compilado de `730c414`: **POR_VERIFICAR**.
>
> **Criterio adicional desde F2:** las **clases anónimas con métodos explícitos** (`Aceptacion$1`, y en las pruebas los `Borrador` y `OutputStream` anónimos) cuentan como tipo y sus métodos como métodos, igual que el `Handler` anónimo de `PruebasSmtp`. Los inicializadores estáticos (`<clinit>`) no cuentan.
>
> **Criterio:** igual que en `../01_SEGURIDAD/06_INDICE_METODOS_Y_COBERTURA.md`. `EXPLICADO_COMPLETO` significa que el elemento tiene una sección con la plantilla A–J. Los triviales comparten una fila y un A–J común, sin omitir ninguno.
>
> **Fuera del recuento:**
> - los miembros implícitos de los records (accesores, `equals`, `hashCode` y `toString`);
> - los `values` y `valueOf` de los enum;
> - los constructores implícitos;
> - las lambdas sintéticas: `lambda$static$0` de `Aceptacion`, `lambda$new$0` de `LectorLineas` (la `Espera` vacía) y las de `SesionSmtp`. Desde el 2026-11-24, `PoliticaDestinatarios` ya no tiene lambda: usa referencias a métodos. Desde F2 (2026-11-25), también la lambda del *shutdown hook* de `Principal.main`; la de `SIN_PERSISTENCIA_F1` sigue siendo una lambda, pero devuelve una clase anónima que **sí** cuenta (criterio de arriba).

## 1. Totales

| Medida | Total | Explicado completo | Porcentaje |
|---|---:|---:|---:|
| Archivos de `main` | 12 | 12 | 100 % |
| Tipos de `main` (clases, records, enum e interfaces, con los anidados) | 19 | 19 | 100 % |
| Métodos y constructores explícitos de `main` | 50 | 50 | 100 % |
| Archivos de prueba | 5 | 5 (A–J común por archivo) | 100 % |
| Métodos de prueba (ayudantes y ejecutor) | 36 | 36 (en tabla) | 100 % |
| Pruebas registradas y ejecutadas en Windows (2026-11-24, `mvn verify` y ejecutor directo) | 68 | 68 correctas | 100 % |
| Pruebas ejecutadas en Ubuntu (UB-F1-01, dos ejecuciones, 2026-11-24) | 68 | 68 correctas (**DECLARADO** por el estudiante; evidencias sin archivar) | 100 % declarado |

**Totales desde F2 (`730c414`, recontados a mano; los de arriba son los de F1 y se conservan):**

| Medida | Total | Explicado completo | Porcentaje |
|---|---:|---:|---:|
| Archivos de `main` | 17 (12 + 5 de `cola/`) | 17 | 100 % |
| Tipos de `main` (con anidados y anónimos con métodos) | 31 | 31 | 100 % |
| Métodos y constructores explícitos de `main` | 112 | 112 | 100 % |
| Archivos de prueba | 6 (5 + `PruebasCola`) | 6 (A–J común por archivo) | 100 % |
| Métodos de prueba (ayudantes, ejecutor y métodos de clases anónimas) | 73 | 73 (en tabla) | 100 % |
| Pruebas registradas | 99 | — | — |
| Pruebas ejecutadas en Windows (2026-11-25, `mvn -B -ntp verify`) | 98 (1 OMITIDA: `F2-RUT-01`) | 98 correctas | 100 % de las ejecutadas |
| Pruebas de F2 ejecutadas en Ubuntu | 0 | — | **PENDIENTE DE VALIDACIÓN UBUNTU** |

Cómo se llega a 31 tipos: 19 de F1 − 1 (`Aceptacion.Resultado`, eliminado) + 4 de `Aceptacion` (`Respuesta`, `SinEspacio`, `Borrador` y la clase anónima de `SIN_PERSISTENCIA_F1`) + 9 de `cola/` (`IdCola`, `EstadoMensaje`, `SistemaArchivos`, `SistemaArchivos.Real`, `Metadatos`, `ColaDurable`, `ColaDurable.Limites`, `ColaDurable.Recuperacion` y `ColaDurable.BorradorDurable`).

Cómo se llega a 112 métodos (por archivo): `Configuracion` 8, `Principal` 2, `ServidorSmtp` 10, `LectorLineas` 7, `Comando` 1, `RutaSmtp` 2, `EstadoSesion` 0, `SesionSmtp` 14, `LectorDatos` 6, `Aceptacion` 8, `Sobre` 1, `PoliticaDestinatarios` 5, `IdCola` 2, `EstadoMensaje` 0, `SistemaArchivos` 14 (6 abstractos + 8 de `Real`), `Metadatos` 4 y `ColaDurable` 28 (20 + 8 de `BorradorDurable`). Suma: 8 + 2 + 10 + 7 + 1 + 2 + 0 + 14 + 6 + 8 + 1 + 5 + 2 + 0 + 14 + 4 + 28 = 112.

Cómo se llega a 73 métodos de prueba: `PruebasSmtp` 14 (13 + el constructor de `Omitida`), `ClientePrueba` 8, `PruebasUnitarias` 4, `PruebasIntegracion` 18 (10 − `Captura.aceptar` + `Captura.abrir` + 3 de su `Borrador` anónimo + `Confirmacion.confirmar` + `confirmaCon` + 3 de su `Borrador` anónimo), `PruebasSmtpTest` 1 y `PruebasCola` 28 (constructor, `ConDirectorio.ejecutar`, 12 ayudantes estáticos, 8 de `Falla` y 6 de las 3 clases anónimas de `registrar`).

Cómo se llega a 99 pruebas: 33 unitarias + 37 de integración (35 + `I-ACE-03` + `I-ACE-04`) + 29 de `PruebasCola`.

**Cobertura de código:** no se midió con una herramienta, porque JaCoCo sería una dependencia nueva sin aprobar. La comprobación por revisión es que cada rama de la tabla de `ARCHIVOS/04_SESION.md` §2.1 tiene al menos una prueba que la recorre, según la columna «I» de cada método.

Ramas sin prueba automática:
- `Principal.main` entero (llama a `System.exit`; probado a mano);
- el registro de `ServidorSmtp.aceptarConexiones` cuando falla `accept` con el socket abierto;
- la rama `RejectedExecutionException`;
- el aviso de `close()` cuando quedan sesiones tras 5 s;
- la rama `NoSuchAlgorithmException` de `sha256`.

Ramas sin prueba automática añadidas por F2 (`730c414`):
- el código de salida 3 de `Principal.main` y el cierre de la cola en el *hook*;
- `Configuracion.largo` y `Configuracion.ruta` con valores erróneos, y los rangos de las 3 claves nuevas;
- `Configuracion.conCola` (sin llamadores);
- la rama «cola cerrada» de `ColaDurable.abrir(Sobre, …)`;
- los registros de fallo de `BorradorDurable.borrar` y `sincronizarSilencioso`;
- `Metadatos.requerido` cuando falta una clave;
- las ramas `NoSuchAlgorithmException` de `LectorDatos.digest` y `ColaDurable.digest`;
- `LectorDatos.sha256(byte[])`, que no tiene llamadores en `730c414`;
- en Windows, toda la rama de enlaces simbólicos (`F2-RUT-01` OMITIDA) y el `fsync` real de directorio.

## 2. Índice por elemento

| Archivo | Línea | Tipo | Elemento | Estado | Documento |
|---|---:|---|---|---|---|
| `arranque/Configuracion.java` | 19 | TIPO | `record Configuracion` (9 componentes; **13 desde F2**, `730c414`) | EXPLICADO_COMPLETO | `ARCHIVOS/01_ARRANQUE.md` §1.0 y §1.0a |
| `arranque/Configuracion.java` | 44 | CONSTRUCTOR | `Configuracion` (compacto, modificado en F2: 3 rangos nuevos) | EXPLICADO_COMPLETO | §1.1 (nota F2) |
| `arranque/Configuracion.java` | 88 | CONSTRUCTOR | `Configuracion(int, String, Set, int, int, int, int, long, int)` (**nuevo, F2**) | EXPLICADO_COMPLETO | §1.1a |
| `arranque/Configuracion.java` | 96 | METODO | `conCola(Path)` (**nuevo, F2**; sin llamadores) | EXPLICADO_COMPLETO | §1.1b |
| `arranque/Configuracion.java` | 106 | METODO | `desdeArgumentos(String...)` (modificado en F2: 4 claves) | EXPLICADO_COMPLETO | §1.2 (nota F2) |
| `arranque/Configuracion.java` | 149 | METODO | `largo(String, String)` (**nuevo, F2**) | EXPLICADO_COMPLETO (trivial) | §1.4 |
| `arranque/Configuracion.java` | 158 | METODO | `ruta(String, String)` (**nuevo, F2**) | EXPLICADO_COMPLETO | §1.4 |
| `arranque/Configuracion.java` | 169 | METODO | `entero(String, String)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| `arranque/Configuracion.java` | 177 | METODO | `rango(String, long, long, long)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| `arranque/Principal.java` | 17 | TIPO | `final class Principal` | EXPLICADO_COMPLETO | `ARCHIVOS/01_ARRANQUE.md` §2 |
| `arranque/Principal.java` | 19 | CONSTRUCTOR | `Principal()` privado | EXPLICADO_COMPLETO (trivial) | §2.1 |
| `arranque/Principal.java` | 22 | METODO | `main(String[])` (modificado en F2: cola, código 3 y *hook*) | EXPLICADO_COMPLETO | §2.2 (nota F2) |
| `red/ServidorSmtp.java` | 28 | TIPO | `final class ServidorSmtp implements AutoCloseable` | EXPLICADO_COMPLETO | `ARCHIVOS/02_RED.md` §1.0 |
| `red/ServidorSmtp.java` | 43 | CONSTRUCTOR | `ServidorSmtp(Configuracion, Aceptacion)` | EXPLICADO_COMPLETO | §1.1 |
| `red/ServidorSmtp.java` | 51 | METODO | `iniciar()` | EXPLICADO_COMPLETO | §1.2 |
| `red/ServidorSmtp.java` | 61 | METODO | `puerto()` | EXPLICADO_COMPLETO (trivial) | §1.7 |
| `red/ServidorSmtp.java` | 66 | METODO | `direccion()` | EXPLICADO_COMPLETO (trivial) | §1.7 |
| `red/ServidorSmtp.java` | 70 | METODO | `aceptarConexiones()` | EXPLICADO_COMPLETO | §1.3 |
| `red/ServidorSmtp.java` | 97 | METODO | `atender(Socket, String)` | EXPLICADO_COMPLETO | §1.4 |
| `red/ServidorSmtp.java` | 110 | METODO | `rechazar(Socket)` | EXPLICADO_COMPLETO | §1.5 |
| `red/ServidorSmtp.java` | 121 | METODO | `close()` | EXPLICADO_COMPLETO | §1.6 |
| `red/ServidorSmtp.java` | 137 | METODO | `cerrarSilencioso(AutoCloseable)` | EXPLICADO_COMPLETO (trivial) | §1.7 |
| `red/ServidorSmtp.java` | 145 | METODO | `loopback()` | EXPLICADO_COMPLETO (trivial) | §1.7 |
| `protocolo/LectorLineas.java` | 14 | TIPO | `final class LectorLineas` | EXPLICADO_COMPLETO | `ARCHIVOS/03_PROTOCOLO.md` §1.0 |
| `protocolo/LectorLineas.java` | 21 | TIPO | `record Linea` | EXPLICADO_COMPLETO | §1.0 |
| `protocolo/LectorLineas.java` | 26 | TIPO | `interface Espera` (nuevo, 2026-11-24) | EXPLICADO_COMPLETO | §1.1a |
| `protocolo/LectorLineas.java` | 28 | METODO | `Espera.fijar(int)` (nuevo) | EXPLICADO_COMPLETO | §1.1a |
| `protocolo/LectorLineas.java` | 39 | CONSTRUCTOR | `LectorLineas(InputStream, long)` | EXPLICADO_COMPLETO (trivial) | §1.1 |
| `protocolo/LectorLineas.java` | 49 | CONSTRUCTOR | `LectorLineas(InputStream, long, Espera)` (nuevo) | EXPLICADO_COMPLETO (trivial) | §1.1b |
| `protocolo/LectorLineas.java` | 64 | METODO | `leer(int)` | EXPLICADO_COMPLETO | §1.2 |
| `protocolo/LectorLineas.java` | 100 | METODO | `siguiente()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| `protocolo/LectorLineas.java` | 107 | METODO | `espiar()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| `protocolo/LectorLineas.java` | 114 | METODO | `llenar()` (modificado) | EXPLICADO_COMPLETO | §1.3 |
| `protocolo/Comando.java` | 12 | TIPO | `record Comando` | EXPLICADO_COMPLETO | `ARCHIVOS/03_PROTOCOLO.md` §2 |
| `protocolo/Comando.java` | 18 | METODO | `analizar(byte[])` | EXPLICADO_COMPLETO | §2.1 |
| `protocolo/RutaSmtp.java` | 12 | TIPO | `record RutaSmtp` | EXPLICADO_COMPLETO | `ARCHIVOS/03_PROTOCOLO.md` §3 |
| `protocolo/RutaSmtp.java` | 25 | METODO | `analizar(String, String)` | EXPLICADO_COMPLETO | §3.1 |
| `protocolo/RutaSmtp.java` | 50 | METODO | `buzonValido(String)` | EXPLICADO_COMPLETO | §3.2 |
| `sesion/EstadoSesion.java` | 4 | TIPO | `enum EstadoSesion` (6 valores) | EXPLICADO_COMPLETO | `ARCHIVOS/04_SESION.md` §1 |
| `sesion/SesionSmtp.java` | 28 | TIPO | `final class SesionSmtp` | EXPLICADO_COMPLETO | `ARCHIVOS/04_SESION.md` §2.0 y §2.1 |
| `sesion/SesionSmtp.java` | 49 | CONSTRUCTOR | `SesionSmtp(Socket, Configuracion, PoliticaDestinatarios, Aceptacion, String)` | EXPLICADO_COMPLETO (trivial) | §2.2 |
| `sesion/SesionSmtp.java` | 59 | METODO | `atender()` (modificado; en F2, banner sin «F1») | EXPLICADO_COMPLETO | §2.3 |
| `sesion/SesionSmtp.java` | 89 | METODO | `procesar(Linea)` | EXPLICADO_COMPLETO | §2.4 |
| `sesion/SesionSmtp.java` | 123 | METODO | `saludar(String, boolean)` | EXPLICADO_COMPLETO | §2.5 |
| `sesion/SesionSmtp.java` | 139 | METODO | `mail(String)` | EXPLICADO_COMPLETO | §2.6 |
| `sesion/SesionSmtp.java` | 166 | METODO | `rcpt(String)` (modificado) | EXPLICADO_COMPLETO | §2.7 |
| `sesion/SesionSmtp.java` | 199 | METODO | `data(String)` (modificado; en F2, reserva antes del 354 y `try (borrador)`) | EXPLICADO_COMPLETO | §2.8 (nota F2) |
| `sesion/SesionSmtp.java` | 252 | METODO | `rechazo(String)` (**nuevo, F2**) | EXPLICADO_COMPLETO (trivial) | §2.9a |
| `sesion/SesionSmtp.java` | 257 | METODO | `confiar(Borrador, Mensaje)` (**firma nueva en F2**; antes `confiar(Mensaje)` en la línea 225) | EXPLICADO_COMPLETO | §2.9 (nota F2) |
| `sesion/SesionSmtp.java` | 271 | METODO | `reiniciarTransaccion()` | EXPLICADO_COMPLETO | §2.10 |
| `sesion/SesionSmtp.java` | 277 | TIPO | `interface Accion` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 278 | METODO | `Accion.ejecutar()` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 281 | METODO | `sinArgumento(Comando, Accion)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 289 | METODO | `cerrar(String)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 295 | METODO | `responder(String)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `recepcion/LectorDatos.java` | 19 | TIPO | `final class LectorDatos` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §1 |
| `recepcion/LectorDatos.java` | 30 | TIPO | `enum Defecto` (5 valores desde el 2026-11-24; **7 desde F2**: `OCTETO_NUL` y `FALLO_DESTINO`) | EXPLICADO_COMPLETO | §1.0 |
| `recepcion/LectorDatos.java` | 40 | TIPO | `record Mensaje` | EXPLICADO_COMPLETO | §1.0 |
| `recepcion/LectorDatos.java` | 46 | CONSTRUCTOR | `LectorDatos()` privado | EXPLICADO_COMPLETO (trivial) | §1.2 |
| `recepcion/LectorDatos.java` | 50 | METODO | `leer(LectorLineas, int)` (modificado en F2: ahora en memoria, delega) | EXPLICADO_COMPLETO | §1.1 (nota F2) |
| `recepcion/LectorDatos.java` | 62 | METODO | `leer(LectorLineas, int, OutputStream)` (**nuevo, F2**) | EXPLICADO_COMPLETO | §1.1a |
| `recepcion/LectorDatos.java` | — | METODO | `tiene8Bits(byte[])` | **ELIMINADO** (2026-11-25, `730c414`; lo sustituye `octetoInvalido`) | §1.2 |
| `recepcion/LectorDatos.java` | 107 | METODO | `octetoInvalido(byte[])` (**nuevo, F2**) | EXPLICADO_COMPLETO (trivial) | §1.2 |
| `recepcion/LectorDatos.java` | 119 | METODO | `sha256(byte[])` (modificado en F2; sin llamadores) | EXPLICADO_COMPLETO (trivial) | §1.2 |
| `recepcion/LectorDatos.java` | 123 | METODO | `digest()` (**nuevo, F2**) | EXPLICADO_COMPLETO (trivial) | §1.2 |
| `recepcion/Aceptacion.java` | 13 | TIPO | `interface Aceptacion` (reescrita en F2), `RESPUESTA_F1` y `SIN_PERSISTENCIA_F1` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §2, §2.6 y §2.7 |
| `recepcion/Aceptacion.java` | — | TIPO | `enum Resultado` | **ELIMINADO** (2026-11-25, `730c414`) | §2.1 |
| `recepcion/Aceptacion.java` | — | METODO | `aceptar(Sobre, byte[])` | **ELIMINADO** (2026-11-25, `730c414`) | §2.1 |
| `recepcion/Aceptacion.java` | 19 | TIPO | `record Respuesta` (**nuevo, F2**) | EXPLICADO_COMPLETO | §2.2 |
| `recepcion/Aceptacion.java` | 23 | TIPO | `final class SinEspacio extends IOException` (**nuevo, F2**) | EXPLICADO_COMPLETO | §2.3 |
| `recepcion/Aceptacion.java` | 26 | CONSTRUCTOR | `SinEspacio(String)` (**nuevo, F2**) | EXPLICADO_COMPLETO (trivial) | §2.3 |
| `recepcion/Aceptacion.java` | 32 | TIPO | `interface Borrador extends AutoCloseable` (**nuevo, F2**) | EXPLICADO_COMPLETO | §2.4 |
| `recepcion/Aceptacion.java` | 35 | METODO | `Borrador.salida()` (**nuevo, F2**) | EXPLICADO_COMPLETO | §2.4 |
| `recepcion/Aceptacion.java` | 44 | METODO | `Borrador.confirmar(long, String)` (**nuevo, F2**) | EXPLICADO_COMPLETO | §2.4 |
| `recepcion/Aceptacion.java` | 48 | METODO | `Borrador.close()` (**nuevo, F2**) | EXPLICADO_COMPLETO | §2.4 |
| `recepcion/Aceptacion.java` | 60 | METODO | `abrir(Sobre, String, String)` (**nuevo, F2**) | EXPLICADO_COMPLETO | §2.5 |
| `recepcion/Aceptacion.java` | 66 | TIPO | Clase anónima `Aceptacion$1` de `SIN_PERSISTENCIA_F1` (**nuevo, F2**) | EXPLICADO_COMPLETO | §2.7 |
| `recepcion/Aceptacion.java` | 68 | METODO | `Aceptacion$1.salida()` | EXPLICADO_COMPLETO (trivial) | §2.7 |
| `recepcion/Aceptacion.java` | 73 | METODO | `Aceptacion$1.confirmar(long, String)` | EXPLICADO_COMPLETO (trivial) | §2.7 |
| `recepcion/Aceptacion.java` | 78 | METODO | `Aceptacion$1.close()` | EXPLICADO_COMPLETO (trivial) | §2.7 |
| `recepcion/Sobre.java` | 12 | TIPO | `record Sobre` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §3 |
| `recepcion/Sobre.java` | 14 | CONSTRUCTOR | `Sobre` (compacto) | EXPLICADO_COMPLETO | §3.1 |
| `destinatarios/PoliticaDestinatarios.java` | 17 | TIPO | `final class PoliticaDestinatarios` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §4 |
| `destinatarios/PoliticaDestinatarios.java` | 19 | TIPO | `enum Decision` | EXPLICADO_COMPLETO | §4.2 |
| `destinatarios/PoliticaDestinatarios.java` | 29 | CONSTRUCTOR | `PoliticaDestinatarios(Set<String>)` (modificado) | EXPLICADO_COMPLETO | §4.1 |
| `destinatarios/PoliticaDestinatarios.java` | 38 | METODO | `evaluar(String)` | EXPLICADO_COMPLETO | §4.2 |
| `destinatarios/PoliticaDestinatarios.java` | 47 | METODO | `buzonCanonico(String)` (nuevo) | EXPLICADO_COMPLETO | §4.2a |
| `destinatarios/PoliticaDestinatarios.java` | 52 | METODO | `clave(String)` (nuevo) | EXPLICADO_COMPLETO (trivial) | §4.2b |
| `destinatarios/PoliticaDestinatarios.java` | 56 | METODO | `dominio(String)` | EXPLICADO_COMPLETO (trivial) | §4.3 |
| `cola/IdCola.java` | 12 | TIPO | `final class IdCola` (**nuevo, F2**) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §1.0 |
| `cola/IdCola.java` | 21 | METODO | `nuevo()` | EXPLICADO_COMPLETO | §1.1 |
| `cola/IdCola.java` | 30 | METODO | `valido(String)` | EXPLICADO_COMPLETO | §1.2 |
| `cola/EstadoMensaje.java` | 7 | TIPO | `enum EstadoMensaje` (1 valor) (**nuevo, F2**) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §2 |
| `cola/SistemaArchivos.java` | 21 | TIPO | `interface SistemaArchivos` y la constante `REAL` (**nuevo, F2**) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §3.0 y §3.7 |
| `cola/SistemaArchivos.java` | 24 | METODO | `crear(Path)` | EXPLICADO_COMPLETO | §3.1 |
| `cola/SistemaArchivos.java` | 27 | METODO | `forzar(FileChannel)` | EXPLICADO_COMPLETO | §3.2 |
| `cola/SistemaArchivos.java` | 30 | METODO | `mover(Path, Path)` | EXPLICADO_COMPLETO | §3.3 |
| `cola/SistemaArchivos.java` | 33 | METODO | `sincronizarDirectorio(Path)` | EXPLICADO_COMPLETO | §3.4 |
| `cola/SistemaArchivos.java` | 36 | METODO | `espacioUtil(Path)` | EXPLICADO_COMPLETO | §3.5 |
| `cola/SistemaArchivos.java` | 39 | METODO | `sincronizaDirectorios()` | EXPLICADO_COMPLETO | §3.6 |
| `cola/SistemaArchivos.java` | 44 | TIPO | `final class Real` | EXPLICADO_COMPLETO | §3.8 |
| `cola/SistemaArchivos.java` | 53 | CONSTRUCTOR | `Real()` privado | EXPLICADO_COMPLETO (trivial) | §3.9 |
| `cola/SistemaArchivos.java` | 56 | METODO | `Real.permisos(String)` | EXPLICADO_COMPLETO | §3.10 |
| `cola/SistemaArchivos.java` | 62 | METODO | `Real.crear(Path)` | EXPLICADO_COMPLETO | §3.11 |
| `cola/SistemaArchivos.java` | 69 | METODO | `Real.forzar(FileChannel)` | EXPLICADO_COMPLETO | §3.12 |
| `cola/SistemaArchivos.java` | 74 | METODO | `Real.mover(Path, Path)` | EXPLICADO_COMPLETO | §3.13 |
| `cola/SistemaArchivos.java` | 83 | METODO | `Real.sincronizarDirectorio(Path)` | EXPLICADO_COMPLETO | §3.14 |
| `cola/SistemaArchivos.java` | 93 | METODO | `Real.espacioUtil(Path)` | EXPLICADO_COMPLETO | §3.15 |
| `cola/SistemaArchivos.java` | 98 | METODO | `Real.sincronizaDirectorios()` | EXPLICADO_COMPLETO | §3.16 |
| `cola/Metadatos.java` | 31 | TIPO | `record Metadatos` (10 componentes) (**nuevo, F2**) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §4.0 |
| `cola/Metadatos.java` | 42 | CONSTRUCTOR | `Metadatos` (compacto) | EXPLICADO_COMPLETO | §4.1 |
| `cola/Metadatos.java` | 47 | METODO | `serializar()` | EXPLICADO_COMPLETO | §4.2 |
| `cola/Metadatos.java` | 75 | METODO | `leer(byte[], String, long)` | EXPLICADO_COMPLETO | §4.3 |
| `cola/Metadatos.java` | 130 | METODO | `requerido(Properties, String)` | EXPLICADO_COMPLETO (trivial) | §4.4 |
| `cola/ColaDurable.java` | 46 | TIPO | `final class ColaDurable implements Aceptacion, AutoCloseable` (**nuevo, F2**) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §5.0 |
| `cola/ColaDurable.java` | 65 | TIPO | `record Limites` | EXPLICADO_COMPLETO | §5.1 |
| `cola/ColaDurable.java` | 69 | TIPO | `record Recuperacion` | EXPLICADO_COMPLETO | §5.2 |
| `cola/ColaDurable.java` | 89 | CONSTRUCTOR | `ColaDurable(Path, Limites, SistemaArchivos, FileChannel, FileLock)` privado | EXPLICADO_COMPLETO | §5.3 |
| `cola/ColaDurable.java` | 109 | METODO | `abrir(Path, Limites, SistemaArchivos)` estático | EXPLICADO_COMPLETO | §5.4 |
| `cola/ColaDurable.java` | 147 | METODO | `restringir(Path)` | EXPLICADO_COMPLETO (trivial) | §5.5 |
| `cola/ColaDurable.java` | 157 | METODO | `recuperar()` | EXPLICADO_COMPLETO | §5.6 |
| `cola/ColaDurable.java` | 218 | METODO | `verificar(String)` | EXPLICADO_COMPLETO | §5.7 |
| `cola/ColaDurable.java` | 237 | METODO | `apartar(String, Path)` | EXPLICADO_COMPLETO | §5.8 |
| `cola/ColaDurable.java` | 250 | METODO | `listar(Path)` | EXPLICADO_COMPLETO (trivial) | §5.9 |
| `cola/ColaDurable.java` | 259 | METODO | `idDe(Path, String)` | EXPLICADO_COMPLETO | §5.10 |
| `cola/ColaDurable.java` | 268 | METODO | `tamanoDe(Path)` | EXPLICADO_COMPLETO (trivial) | §5.11 |
| `cola/ColaDurable.java` | 278 | METODO | `sha256(Path)` | EXPLICADO_COMPLETO | §5.12 |
| `cola/ColaDurable.java` | 289 | METODO | `digest()` | EXPLICADO_COMPLETO (trivial) | §5.13 |
| `cola/ColaDurable.java` | 298 | METODO | `abrir(Sobre, String, String)` (`@Override`) | EXPLICADO_COMPLETO | §5.14 |
| `cola/ColaDurable.java` | 326 | METODO | `existe(String)` | EXPLICADO_COMPLETO | §5.15 |
| `cola/ColaDurable.java` | 337 | METODO | `liberar(String)` | EXPLICADO_COMPLETO (trivial) | §5.16 |
| `cola/ColaDurable.java` | 341 | METODO | `recuperacion()` | EXPLICADO_COMPLETO (trivial) | §5.17 |
| `cola/ColaDurable.java` | 345 | METODO | `aceptados()` | EXPLICADO_COMPLETO (trivial) | §5.18 |
| `cola/ColaDurable.java` | 349 | METODO | `octetos()` | EXPLICADO_COMPLETO (trivial) | §5.19 |
| `cola/ColaDurable.java` | 353 | METODO | `enCurso()` | EXPLICADO_COMPLETO (trivial) | §5.20 |
| `cola/ColaDurable.java` | 357 | METODO | `directorio()` | EXPLICADO_COMPLETO (trivial) | §5.21 |
| `cola/ColaDurable.java` | 363 | METODO | `close()` | EXPLICADO_COMPLETO | §5.22 |
| `cola/ColaDurable.java` | 377 | TIPO | `final class BorradorDurable implements Borrador` (interna) | EXPLICADO_COMPLETO | §6.0 |
| `cola/ColaDurable.java` | 393 | CONSTRUCTOR | `BorradorDurable(String, Sobre, String, String)` | EXPLICADO_COMPLETO | §6.1 |
| `cola/ColaDurable.java` | 407 | METODO | `BorradorDurable.salida()` | EXPLICADO_COMPLETO (trivial) | §6.2 |
| `cola/ColaDurable.java` | 412 | METODO | `BorradorDurable.confirmar(long, String)` | EXPLICADO_COMPLETO | §6.3 |
| `cola/ColaDurable.java` | 454 | METODO | `BorradorDurable.deshacer()` | EXPLICADO_COMPLETO | §6.4 |
| `cola/ColaDurable.java` | 470 | METODO | `BorradorDurable.cerrarSilencioso()` | EXPLICADO_COMPLETO (trivial) | §6.5 |
| `cola/ColaDurable.java` | 478 | METODO | `BorradorDurable.borrar(Path)` | EXPLICADO_COMPLETO (trivial) | §6.6 |
| `cola/ColaDurable.java` | 486 | METODO | `BorradorDurable.sincronizarSilencioso(Path)` | EXPLICADO_COMPLETO (trivial) | §6.7 |
| `cola/ColaDurable.java` | 495 | METODO | `BorradorDurable.close()` | EXPLICADO_COMPLETO | §6.8 |
| `test/PruebasSmtp.java` | — | ARCHIVO | 13 métodos (ejecutor, `ejecutar`, aserciones y captura del registro); **14 desde F2** (constructor de `Omitida`) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/06_PRUEBAS.md` §2 |
| `test/ClientePrueba.java` | — | ARCHIVO | 8 métodos | EXPLICADO_COMPLETO (A–J común) | §2 |
| `test/PruebasUnitarias.java` | — | ARCHIVO | 4 métodos y 33 pruebas | EXPLICADO_COMPLETO (A–J común) | §2 y §3 |
| `test/PruebasIntegracion.java` | — | ARCHIVO | 10 métodos y 35 pruebas; **18 métodos y 37 pruebas desde F2** (`Captura.aceptar` eliminado; `Captura.abrir`, `Confirmacion.confirmar`, `confirmaCon` y 6 métodos de 2 `Borrador` anónimos) | EXPLICADO_COMPLETO (A–J común) | §2, §3 y §3b |
| `test/PruebasSmtpTest.java` | — | ARCHIVO | 1 método (`testSuiteCompletaF1`), nuevo el 2026-11-24 | EXPLICADO_COMPLETO (A–J común) | §1 y §2 |
| `test/PruebasCola.java` | — | ARCHIVO | 28 métodos y 29 pruebas (**nuevo, F2**) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/06_PRUEBAS.md` §2 y `13_IMPLEMENTACION_F2_COLA_DURABLE.md` §14 |

**Recuento de `main`:**
- 19 filas de tipo;
- 50 filas de método o constructor: 4 + 2 + 10 + 7 + 1 + 2 + 0 + 13 + 4 + 1 + 1 + 5 (desde el 2026-11-24; antes 45).

**Recuento de `main` desde F2 (`730c414`):** 31 filas de tipo y 112 filas de método o constructor sin `ELIMINADO` (contadas en la tabla de arriba el 2026-11-25), más 3 filas `ELIMINADO` (`Resultado`, `aceptar` y `tiene8Bits`). Desglose en §1.

## 3. Registro de cambios

| Fecha | Cambio |
|---|---|
| 2026-11-20 | Creación con la implementación F1 (sin confirmar en Git): 12 archivos, 18 tipos y 45 métodos `EXPLICADO_COMPLETO` |
| 2026-11-24 | `6a1b793` (H-F1-01, 03, 05, 06 y 07): 1 tipo y 5 métodos nuevos (`Espera`, `Espera.fijar`, constructor de 3 parámetros, `tiene8Bits`, `buzonCanonico` y `clave`); 7 modificados (`Configuracion`, `llenar`, `atender`, `rcpt`, `data`, `LectorDatos.leer` y el constructor de `PoliticaDestinatarios`); `PruebasSmtpTest` nuevo; 68 pruebas. Líneas reverificadas en los archivos modificados |
| 2026-11-25 | `730c414` (F2, cola durable): 5 archivos nuevos en `cola/` (9 tipos y 48 métodos); en `Aceptacion`, 4 tipos y 8 métodos nuevos, y `Resultado` y `aceptar` **ELIMINADOS**; en `LectorDatos`, 3 métodos nuevos (`leer` de 3 parámetros, `octetoInvalido` y `digest`) y `tiene8Bits` **ELIMINADO**; en `Configuracion`, 4 nuevos (constructor de 9 argumentos, `conCola`, `largo` y `ruta`); en `SesionSmtp`, `rechazo` nuevo y `confiar` con firma nueva; modificados `Configuracion` (compacto), `desdeArgumentos`, `Principal.main`, `atender`, `data`, `LectorDatos.leer(LectorLineas, int)` y `sha256`. `PruebasCola` nuevo; 99 pruebas (98 ejecutadas y correctas en Windows, 1 OMITIDA). Totales: 17 archivos, 31 tipos y 112 métodos. Recuento a mano sobre `git show 730c414`; `javap` **POR_VERIFICAR** |
