# 18 — Índice de métodos y cobertura documental (F1)

> Creado el 2026-11-20 con la implementación F1 (`10_IMPLEMENTACION_F1.md`). El inventario se verificó con `javap -p` sobre `smtp/target/classes`, compilado ese día desde las fuentes actuales. **Reverificado con `javap -p` el 2026-11-24** tras `6a1b793`.
>
> **Criterio:** igual que en `../01_SEGURIDAD/06_INDICE_METODOS_Y_COBERTURA.md`. `EXPLICADO_COMPLETO` significa que el elemento tiene una sección con la plantilla A–J. Los triviales comparten una fila y un A–J común, sin omitir ninguno.
>
> **Fuera del recuento:**
> - los miembros implícitos de los records (accesores, `equals`, `hashCode` y `toString`);
> - los `values` y `valueOf` de los enum;
> - los constructores implícitos;
> - las lambdas sintéticas: `lambda$static$0` de `Aceptacion`, `lambda$new$0` de `LectorLineas` (la `Espera` vacía) y las de `SesionSmtp`. Desde el 2026-11-24, `PoliticaDestinatarios` ya no tiene lambda: usa referencias a métodos.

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

**Cobertura de código:** no se midió con una herramienta, porque JaCoCo sería una dependencia nueva sin aprobar. La comprobación por revisión es que cada rama de la tabla de `ARCHIVOS/04_SESION.md` §2.1 tiene al menos una prueba que la recorre, según la columna «I» de cada método.

Ramas sin prueba automática:
- `Principal.main` entero (llama a `System.exit`; probado a mano);
- el registro de `ServidorSmtp.aceptarConexiones` cuando falla `accept` con el socket abierto;
- la rama `RejectedExecutionException`;
- el aviso de `close()` cuando quedan sesiones tras 5 s;
- la rama `NoSuchAlgorithmException` de `sha256`.

## 2. Índice por elemento

| Archivo | Línea | Tipo | Elemento | Estado | Documento |
|---|---:|---|---|---|---|
| `arranque/Configuracion.java` | 15 | TIPO | `record Configuracion` (9 componentes) | EXPLICADO_COMPLETO | `ARCHIVOS/01_ARRANQUE.md` §1.0 |
| `arranque/Configuracion.java` | 36 | CONSTRUCTOR | `Configuracion` (compacto, modificado) | EXPLICADO_COMPLETO | §1.1 |
| `arranque/Configuracion.java` | 75 | METODO | `desdeArgumentos(String...)` | EXPLICADO_COMPLETO | §1.2 |
| `arranque/Configuracion.java` | 109 | METODO | `entero(String, String)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| `arranque/Configuracion.java` | 117 | METODO | `rango(String, long, long, long)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| `arranque/Principal.java` | 10 | TIPO | `final class Principal` | EXPLICADO_COMPLETO | `ARCHIVOS/01_ARRANQUE.md` §2 |
| `arranque/Principal.java` | 12 | CONSTRUCTOR | `Principal()` privado | EXPLICADO_COMPLETO (trivial) | §2.1 |
| `arranque/Principal.java` | 15 | METODO | `main(String[])` | EXPLICADO_COMPLETO | §2.2 |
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
| `sesion/SesionSmtp.java` | 59 | METODO | `atender()` (modificado) | EXPLICADO_COMPLETO | §2.3 |
| `sesion/SesionSmtp.java` | 89 | METODO | `procesar(Linea)` | EXPLICADO_COMPLETO | §2.4 |
| `sesion/SesionSmtp.java` | 123 | METODO | `saludar(String, boolean)` | EXPLICADO_COMPLETO | §2.5 |
| `sesion/SesionSmtp.java` | 139 | METODO | `mail(String)` | EXPLICADO_COMPLETO | §2.6 |
| `sesion/SesionSmtp.java` | 166 | METODO | `rcpt(String)` (modificado) | EXPLICADO_COMPLETO | §2.7 |
| `sesion/SesionSmtp.java` | 199 | METODO | `data(String)` (modificado) | EXPLICADO_COMPLETO | §2.8 |
| `sesion/SesionSmtp.java` | 225 | METODO | `confiar(Mensaje)` | EXPLICADO_COMPLETO | §2.9 |
| `sesion/SesionSmtp.java` | 240 | METODO | `reiniciarTransaccion()` | EXPLICADO_COMPLETO | §2.10 |
| `sesion/SesionSmtp.java` | 246 | TIPO | `interface Accion` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 247 | METODO | `Accion.ejecutar()` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 250 | METODO | `sinArgumento(Comando, Accion)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 258 | METODO | `cerrar(String)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 264 | METODO | `responder(String)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `recepcion/LectorDatos.java` | 17 | TIPO | `final class LectorDatos` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §1 |
| `recepcion/LectorDatos.java` | 23 | TIPO | `enum Defecto` (5 valores desde el 2026-11-24) | EXPLICADO_COMPLETO | §1.0 |
| `recepcion/LectorDatos.java` | 31 | TIPO | `record Mensaje` | EXPLICADO_COMPLETO | §1.0 |
| `recepcion/LectorDatos.java` | 37 | CONSTRUCTOR | `LectorDatos()` privado | EXPLICADO_COMPLETO (trivial) | §1.2 |
| `recepcion/LectorDatos.java` | 43 | METODO | `leer(LectorLineas, int)` (modificado) | EXPLICADO_COMPLETO | §1.1 |
| `recepcion/LectorDatos.java` | 82 | METODO | `tiene8Bits(byte[])` (nuevo) | EXPLICADO_COMPLETO (trivial) | §1.2 |
| `recepcion/LectorDatos.java` | 91 | METODO | `sha256(byte[])` | EXPLICADO_COMPLETO (trivial) | §1.2 |
| `recepcion/Aceptacion.java` | 8 | TIPO | `interface Aceptacion` y `SIN_PERSISTENCIA_F1` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §2 |
| `recepcion/Aceptacion.java` | 10 | TIPO | `enum Resultado` | EXPLICADO_COMPLETO | §2.1 |
| `recepcion/Aceptacion.java` | 17 | METODO | `aceptar(Sobre, byte[])` | EXPLICADO_COMPLETO | §2.1 |
| `recepcion/Sobre.java` | 12 | TIPO | `record Sobre` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §3 |
| `recepcion/Sobre.java` | 14 | CONSTRUCTOR | `Sobre` (compacto) | EXPLICADO_COMPLETO | §3.1 |
| `destinatarios/PoliticaDestinatarios.java` | 17 | TIPO | `final class PoliticaDestinatarios` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §4 |
| `destinatarios/PoliticaDestinatarios.java` | 19 | TIPO | `enum Decision` | EXPLICADO_COMPLETO | §4.2 |
| `destinatarios/PoliticaDestinatarios.java` | 29 | CONSTRUCTOR | `PoliticaDestinatarios(Set<String>)` (modificado) | EXPLICADO_COMPLETO | §4.1 |
| `destinatarios/PoliticaDestinatarios.java` | 38 | METODO | `evaluar(String)` | EXPLICADO_COMPLETO | §4.2 |
| `destinatarios/PoliticaDestinatarios.java` | 47 | METODO | `buzonCanonico(String)` (nuevo) | EXPLICADO_COMPLETO | §4.2a |
| `destinatarios/PoliticaDestinatarios.java` | 52 | METODO | `clave(String)` (nuevo) | EXPLICADO_COMPLETO (trivial) | §4.2b |
| `destinatarios/PoliticaDestinatarios.java` | 56 | METODO | `dominio(String)` | EXPLICADO_COMPLETO (trivial) | §4.3 |
| `test/PruebasSmtp.java` | — | ARCHIVO | 13 métodos (ejecutor, `ejecutar`, aserciones y captura del registro) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/06_PRUEBAS.md` §2 |
| `test/ClientePrueba.java` | — | ARCHIVO | 8 métodos | EXPLICADO_COMPLETO (A–J común) | §2 |
| `test/PruebasUnitarias.java` | — | ARCHIVO | 4 métodos y 33 pruebas | EXPLICADO_COMPLETO (A–J común) | §2 y §3 |
| `test/PruebasIntegracion.java` | — | ARCHIVO | 10 métodos y 35 pruebas | EXPLICADO_COMPLETO (A–J común) | §2, §3 y §3b |
| `test/PruebasSmtpTest.java` | — | ARCHIVO | 1 método (`testSuiteCompletaF1`), nuevo el 2026-11-24 | EXPLICADO_COMPLETO (A–J común) | §1 y §2 |

**Recuento de `main`:**
- 19 filas de tipo;
- 50 filas de método o constructor: 4 + 2 + 10 + 7 + 1 + 2 + 0 + 13 + 4 + 1 + 1 + 5 (desde el 2026-11-24; antes 45).

## 3. Registro de cambios

| Fecha | Cambio |
|---|---|
| 2026-11-20 | Creación con la implementación F1 (sin confirmar en Git): 12 archivos, 18 tipos y 45 métodos `EXPLICADO_COMPLETO` |
| 2026-11-24 | `6a1b793` (H-F1-01, 03, 05, 06 y 07): 1 tipo y 5 métodos nuevos (`Espera`, `Espera.fijar`, constructor de 3 parámetros, `tiene8Bits`, `buzonCanonico` y `clave`); 7 modificados (`Configuracion`, `llenar`, `atender`, `rcpt`, `data`, `LectorDatos.leer` y el constructor de `PoliticaDestinatarios`); `PruebasSmtpTest` nuevo; 68 pruebas. Líneas reverificadas en los archivos modificados |
