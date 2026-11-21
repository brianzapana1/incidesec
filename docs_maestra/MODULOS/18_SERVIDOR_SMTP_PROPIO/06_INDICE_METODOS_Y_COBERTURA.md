# 18 — Índice de métodos y cobertura documental (F1)

> Creado el 2026-11-20 con la implementación F1 (`10_IMPLEMENTACION_F1.md`). El inventario se verificó con `javap -p` sobre `smtp/target/classes`, compilado ese día desde las fuentes actuales.
>
> **Criterio:** igual que en `../01_SEGURIDAD/06_INDICE_METODOS_Y_COBERTURA.md`. `EXPLICADO_COMPLETO` significa que el elemento tiene una sección con la plantilla A–J. Los triviales comparten una fila y un A–J común, sin omitir ninguno.
>
> **Fuera del recuento:**
> - los miembros implícitos de los records (accesores, `equals`, `hashCode` y `toString`);
> - los `values` y `valueOf` de los enum;
> - los constructores implícitos;
> - las lambdas sintéticas (`lambda$new$0` de `PoliticaDestinatarios` y `lambda$static$0` de `Aceptacion`).

## 1. Totales

| Medida | Total | Explicado completo | Porcentaje |
|---|---:|---:|---:|
| Archivos de `main` | 12 | 12 | 100 % |
| Tipos de `main` (clases, records, enum e interfaces, con los anidados) | 18 | 18 | 100 % |
| Métodos y constructores explícitos de `main` | 45 | 45 | 100 % |
| Archivos de prueba | 4 | 4 (A–J común por archivo) | 100 % |
| Métodos de prueba (ayudantes y ejecutor) | 33 | 33 (en tabla) | 100 % |
| Pruebas registradas y ejecutadas en Windows | 56 | 56 correctas | 100 % |
| Pruebas ejecutadas en Ubuntu | 0 | — | 0 % (**NO EJECUTADAS**) |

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
| `arranque/Configuracion.java` | 14 | TIPO | `record Configuracion` (9 componentes) | EXPLICADO_COMPLETO | `ARCHIVOS/01_ARRANQUE.md` §1.0 |
| `arranque/Configuracion.java` | 28 | CONSTRUCTOR | `Configuracion` (compacto) | EXPLICADO_COMPLETO | §1.1 |
| `arranque/Configuracion.java` | 60 | METODO | `desdeArgumentos(String...)` | EXPLICADO_COMPLETO | §1.2 |
| `arranque/Configuracion.java` | 94 | METODO | `entero(String, String)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| `arranque/Configuracion.java` | 102 | METODO | `rango(String, long, long, long)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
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
| `protocolo/LectorLineas.java` | 34 | CONSTRUCTOR | `LectorLineas(InputStream, long)` | EXPLICADO_COMPLETO (trivial) | §1.1 |
| `protocolo/LectorLineas.java` | 47 | METODO | `leer(int)` | EXPLICADO_COMPLETO | §1.2 |
| `protocolo/LectorLineas.java` | 83 | METODO | `siguiente()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| `protocolo/LectorLineas.java` | 90 | METODO | `espiar()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| `protocolo/LectorLineas.java` | 97 | METODO | `llenar()` | EXPLICADO_COMPLETO | §1.3 |
| `protocolo/Comando.java` | 12 | TIPO | `record Comando` | EXPLICADO_COMPLETO | `ARCHIVOS/03_PROTOCOLO.md` §2 |
| `protocolo/Comando.java` | 18 | METODO | `analizar(byte[])` | EXPLICADO_COMPLETO | §2.1 |
| `protocolo/RutaSmtp.java` | 12 | TIPO | `record RutaSmtp` | EXPLICADO_COMPLETO | `ARCHIVOS/03_PROTOCOLO.md` §3 |
| `protocolo/RutaSmtp.java` | 25 | METODO | `analizar(String, String)` | EXPLICADO_COMPLETO | §3.1 |
| `protocolo/RutaSmtp.java` | 50 | METODO | `buzonValido(String)` | EXPLICADO_COMPLETO | §3.2 |
| `sesion/EstadoSesion.java` | 4 | TIPO | `enum EstadoSesion` (6 valores) | EXPLICADO_COMPLETO | `ARCHIVOS/04_SESION.md` §1 |
| `sesion/SesionSmtp.java` | 28 | TIPO | `final class SesionSmtp` | EXPLICADO_COMPLETO | `ARCHIVOS/04_SESION.md` §2.0 y §2.1 |
| `sesion/SesionSmtp.java` | 49 | CONSTRUCTOR | `SesionSmtp(Socket, Configuracion, PoliticaDestinatarios, Aceptacion, String)` | EXPLICADO_COMPLETO (trivial) | §2.2 |
| `sesion/SesionSmtp.java` | 59 | METODO | `atender()` | EXPLICADO_COMPLETO | §2.3 |
| `sesion/SesionSmtp.java` | 89 | METODO | `procesar(Linea)` | EXPLICADO_COMPLETO | §2.4 |
| `sesion/SesionSmtp.java` | 123 | METODO | `saludar(String, boolean)` | EXPLICADO_COMPLETO | §2.5 |
| `sesion/SesionSmtp.java` | 139 | METODO | `mail(String)` | EXPLICADO_COMPLETO | §2.6 |
| `sesion/SesionSmtp.java` | 165 | METODO | `rcpt(String)` | EXPLICADO_COMPLETO | §2.7 |
| `sesion/SesionSmtp.java` | 196 | METODO | `data(String)` | EXPLICADO_COMPLETO | §2.8 |
| `sesion/SesionSmtp.java` | 225 | METODO | `confiar(Mensaje)` | EXPLICADO_COMPLETO | §2.9 |
| `sesion/SesionSmtp.java` | 240 | METODO | `reiniciarTransaccion()` | EXPLICADO_COMPLETO | §2.10 |
| `sesion/SesionSmtp.java` | 246 | TIPO | `interface Accion` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 247 | METODO | `Accion.ejecutar()` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 250 | METODO | `sinArgumento(Comando, Accion)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 258 | METODO | `cerrar(String)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 264 | METODO | `responder(String)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `recepcion/LectorDatos.java` | 17 | TIPO | `final class LectorDatos` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §1 |
| `recepcion/LectorDatos.java` | 19 | TIPO | `enum Defecto` | EXPLICADO_COMPLETO | §1.0 |
| `recepcion/LectorDatos.java` | 27 | TIPO | `record Mensaje` | EXPLICADO_COMPLETO | §1.0 |
| `recepcion/LectorDatos.java` | 33 | CONSTRUCTOR | `LectorDatos()` privado | EXPLICADO_COMPLETO (trivial) | §1.2 |
| `recepcion/LectorDatos.java` | 39 | METODO | `leer(LectorLineas, int)` | EXPLICADO_COMPLETO | §1.1 |
| `recepcion/LectorDatos.java` | 76 | METODO | `sha256(byte[])` | EXPLICADO_COMPLETO (trivial) | §1.2 |
| `recepcion/Aceptacion.java` | 8 | TIPO | `interface Aceptacion` y `SIN_PERSISTENCIA_F1` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §2 |
| `recepcion/Aceptacion.java` | 10 | TIPO | `enum Resultado` | EXPLICADO_COMPLETO | §2.1 |
| `recepcion/Aceptacion.java` | 17 | METODO | `aceptar(Sobre, byte[])` | EXPLICADO_COMPLETO | §2.1 |
| `recepcion/Sobre.java` | 12 | TIPO | `record Sobre` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §3 |
| `recepcion/Sobre.java` | 14 | CONSTRUCTOR | `Sobre` (compacto) | EXPLICADO_COMPLETO | §3.1 |
| `destinatarios/PoliticaDestinatarios.java` | 13 | TIPO | `final class PoliticaDestinatarios` | EXPLICADO_COMPLETO | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §4 |
| `destinatarios/PoliticaDestinatarios.java` | 15 | TIPO | `enum Decision` | EXPLICADO_COMPLETO | §4.2 |
| `destinatarios/PoliticaDestinatarios.java` | 20 | CONSTRUCTOR | `PoliticaDestinatarios(Set<String>)` | EXPLICADO_COMPLETO | §4.1 |
| `destinatarios/PoliticaDestinatarios.java` | 30 | METODO | `evaluar(String)` | EXPLICADO_COMPLETO | §4.2 |
| `destinatarios/PoliticaDestinatarios.java` | 38 | METODO | `dominio(String)` | EXPLICADO_COMPLETO (trivial) | §4.3 |
| `test/PruebasSmtp.java` | — | ARCHIVO | 12 métodos (ejecutor, aserciones y captura del registro) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/06_PRUEBAS.md` §2 |
| `test/ClientePrueba.java` | — | ARCHIVO | 8 métodos | EXPLICADO_COMPLETO (A–J común) | §2 |
| `test/PruebasUnitarias.java` | — | ARCHIVO | 4 métodos y 28 pruebas | EXPLICADO_COMPLETO (A–J común) | §2 y §3 |
| `test/PruebasIntegracion.java` | — | ARCHIVO | 9 métodos y 28 pruebas | EXPLICADO_COMPLETO (A–J común) | §2 y §3 |

**Recuento de `main`:**
- 18 filas de tipo;
- 45 filas de método o constructor: 4 + 2 + 10 + 5 + 1 + 2 + 0 + 13 + 3 + 1 + 1 + 3.

## 3. Registro de cambios

| Fecha | Cambio |
|---|---|
| 2026-11-20 | Creación con la implementación F1 (sin confirmar en Git): 12 archivos, 18 tipos y 45 métodos `EXPLICADO_COMPLETO` |
