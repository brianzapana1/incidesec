# 18 — Índice de métodos y cobertura documental (F1 a F4)

> Creado el 2026-11-20 con la implementación F1 (`10_IMPLEMENTACION_F1.md`). El inventario se verificó con `javap -p` sobre `smtp/target/classes`, compilado ese día desde las fuentes actuales. **Reverificado con `javap -p` el 2026-11-24** tras `6a1b793`.
>
> **Actualizado el 2026-11-25 con F2 (commit local `730c414`, `13_IMPLEMENTACION_F2_COLA_DURABLE.md`).** El recuento se hizo **a mano sobre `git show 730c414:<ruta>`**, declaración por declaración, porque el árbol de trabajo de `smtp/` cambia en paralelo con F3 y `javap` no estaba disponible en el entorno de esta sincronización. La lista de `smtp/target/classes` (que puede ser ya de F3) contiene las clases esperadas, incluidas `Aceptacion$1` y `ColaDurable$BorradorDurable`. Reverificar con `javap -p` sobre un compilado de `730c414`: **POR_VERIFICAR**.
>
> **Actualizado el 2026-11-25 con F3 (`2081c45`, `14_IMPLEMENTACION_F3_ABUSO.md`) y F4 (`c7b27fc`, `15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md`).** Inventario **verificado con `javap -p`** (JDK 21, `C:\Program Files\Java\jdk-21\bin\javap.exe`) sobre `smtp/target/classes` y `smtp/target/test-classes`, compilados el 2026-11-25 a las 03:47 desde `c7b27fc` (el árbol de `smtp/` coincide con `c7b27fc`: `git diff c7b27fc -- smtp/` vacío). Se filtraron los miembros implícitos (accesores, `equals`, `hashCode`, `toString`, `values`, `valueOf`, `$values`, constructores implícitos, `static {}` y lambdas) y cada miembro restante se contrastó con `git show c7b27fc:<ruta>`. El recuento de F2 (31 tipos y 112 métodos) queda **reverificado** de forma indirecta: los miembros de F2 tienen en `c7b27fc` las mismas firmas, salvo los cambios de F3/F4 que se descuentan en §1. F3 se cuenta sobre el código de `2081c45`; `ServidorSmtp`, `SesionSmtp` y `PruebasAbuso` no cambian entre `2081c45` y `c7b27fc`.
>
> **Actualizado el 2026-11-25 con la revisión `356406a`, F5 `fc258fb`, F6 `7baa204` y F7 `a3fcdb7`** (`17` a `21` y `ARCHIVOS/10` a `15`). Inventario **verificado con `javap -p`** sobre `smtp/target/classes` y `smtp/target/test-classes`, compilados desde un árbol idéntico a `a3fcdb7` (detalle en §1, «Totales desde F7»). Totales: 39 archivos, 88 tipos y 394 métodos/constructores de `main`; 11 archivos y 138 métodos de prueba; 178 pruebas registradas.
>
> **Clases sintéticas fuera del recuento:** `ClasificadorPoliticas$1` y `SesionSmtp$1` (y desde F5 `Outbox$1`), que el compilador genera para los `switch` sobre enums (tablas de ordinales); no corresponden a ninguna declaración del código.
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

**Totales desde F3 (`2081c45`):**

| Medida | Total | Explicado completo | Porcentaje |
|---|---:|---:|---:|
| Archivos de `main` | 17 (sin archivos nuevos) | 17 | 100 % |
| Tipos de `main` | 31 (sin tipos nuevos) | 31 | 100 % |
| Métodos y constructores explícitos de `main` | 117 (112 + `conLimitesAbuso` + `entrarIp`, `salirIp`, `conexionesDe` y `direccionesActivas`) | 117 | 100 % |
| Archivos de prueba | 7 (6 + `PruebasAbuso`) | 7 (A–J común por archivo) | 100 % |
| Métodos de prueba | 81 (73 + 8 de `PruebasAbuso`: constructor, `esperar`, `registrar`, `registrarRevisionDelRegistro` y 4 de sus 2 clases anónimas) | 81 (en tabla) | 100 % |
| Pruebas registradas | 111 (99 + 12 `F3-*`) | — | — |
| Pruebas ejecutadas en Windows (2026-11-25, `mvn -B -ntp verify`) | 110 (1 OMITIDA: `F2-RUT-01`) | 110 correctas | 100 % de las ejecutadas |
| Pruebas de F3 ejecutadas en Ubuntu | 0 | — | **PENDIENTE DE VALIDACIÓN UBUNTU** |

**Totales desde F4 (`c7b27fc`, verificados con `javap -p`):**

| Medida | Total | Explicado completo | Porcentaje |
|---|---:|---:|---:|
| Archivos de `main` | 23 (17 + 3 de `analisis/` + 3 de `politicas/`) | 23 | 100 % |
| Tipos de `main` | 45 | 45 | 100 % |
| Métodos y constructores explícitos de `main` | 175 | 175 | 100 % |
| Archivos de prueba | 8 (7 + `PruebasPoliticas`) | 8 (A–J común por archivo) | 100 % |
| Métodos de prueba | 92 (81 + 11 de `PruebasPoliticas`) | 92 (en tabla) | 100 % |
| Pruebas registradas | 132 (111 + 21 `F4-*`) | — | — |
| Pruebas ejecutadas en Windows (2026-11-25, `mvn -B -ntp verify`, JDK 21.0.9) | 131 (1 OMITIDA: `F2-RUT-01`) | 131 correctas | 100 % de las ejecutadas |
| Pruebas de F2 a F4 ejecutadas en Ubuntu | 0 | — | **PENDIENTE DE VALIDACIÓN UBUNTU** (`16_VALIDACION_UBUNTU_F2_F4.md`) |

Cómo se llega a 45 tipos: 31 de F2 + 2 de `cola/` (`ColaDurable.Clasificacion` y `ColaDurable.Clasificador`) + 7 de `analisis/` (`Indicador`, `Analisis`, `Analisis.Adjunto`, `AnalizadorMensaje`, `AnalizadorMensaje.Cabecera`, `AnalizadorMensaje.Seccion` y `AnalizadorMensaje.Acumulado`) + 5 de `politicas/` (`Accion`, `Politica`, `Politica.Regla`, `Politica.Decision` y `ClasificadorPoliticas`). `javap` lista 47 clases en `smtp/target/classes`: las 45 y las 2 sintéticas.

Cómo se llega a 175 métodos (por archivo): `Configuracion` 9, `Principal` 2, `ServidorSmtp` 14, `LectorLineas` 7, `Comando` 1, `RutaSmtp` 2, `EstadoSesion` 0, `SesionSmtp` 14, `LectorDatos` 6, `Aceptacion` 8, `Sobre` 1, `PoliticaDestinatarios` 5, `IdCola` 2, `EstadoMensaje` 0, `SistemaArchivos` 14, `Metadatos` 4, `ColaDurable` 31 (23 + 8 de `BorradorDurable`), `Indicador` 2, `Analisis` 3, `AnalizadorMensaje` 24 (22 + 2 de `Seccion`), `Accion` 0, `Politica` 22 (17 + 3 de `Regla` + 2 de `Decision`) y `ClasificadorPoliticas` 4. Suma: 9 + 2 + 14 + 7 + 1 + 2 + 0 + 14 + 6 + 8 + 1 + 5 + 2 + 0 + 14 + 4 + 31 + 2 + 3 + 24 + 0 + 22 + 4 = 175. Por fase: F2 112; F3 +5 (117); F4 +58 (3 de `cola/`, 29 de `analisis/` y 26 de `politicas/`).

Cómo se llega a 92 métodos de prueba: los 73 de F2 (§1, sin cambios: `PruebasCola.ejemplo` y `PruebasSmtp.ejecutar` cambian su cuerpo, no su número), 8 de `PruebasAbuso` (4 de la clase, 3 de su `Borrador` anónimo y 1 del `OutputStream` anónimo interior) y 11 de `PruebasPoliticas` (constructor y 10 estáticos).

**Totales desde F7 (`a3fcdb7`; revisión `356406a`, F5 `fc258fb`, F6 `7baa204`), verificados con `javap -p`:**

| Medida | Total | Explicado completo | Porcentaje |
|---|---:|---:|---:|
| Archivos de `main` | 39 (23 + 16: 6 de `integracion/`, 5 de `autenticacion/`, 2 de `entrega/`, `analisis/ExtractorContenido`, `arranque/Opciones` y `red/ContextoTls`) | 39 | 100 % |
| Tipos de `main` | 88 (45 + 42 de los archivos nuevos + `ColaDurable.ObservadorRechazos`) | 88 | 100 % |
| Métodos y constructores explícitos de `main` | 394 (175 + 186 de los archivos nuevos + 33 nuevos en archivos existentes) | 394 | 100 % |
| Archivos de prueba | 11 (8 + `PruebasF5`, `PruebasF6`, `PruebasF7`) | 11 (A–J común por archivo) | 100 % |
| Métodos de prueba | 138 (92 + 2 de `PruebasPoliticas` + 15 + 14 + 15) | 138 (en tabla, `ARCHIVOS/14_PRUEBAS_F5_F7.md`) | 100 % |
| Guiones de laboratorio nuevos | 5 (`smtp/scripts/`) | 5 (línea a línea) | 100 % |
| Pruebas registradas | 178 (132 + 7 `REV-*` + 16 `F5-*` + 9 `F6-*` + 14 `F7-*`) | — | — |
| Pruebas ejecutadas en Windows (2026-11-25, `mvn -B -ntp verify`, **informado por el coordinador**; el documentador no las ejecutó) | 177 (1 OMITIDA: `F2-RUT-01`) | 177 correctas | 100 % de las ejecutadas |
| Pruebas de F5 a F7 ejecutadas en Ubuntu | 0 | — | **PENDIENTE DE VALIDACIÓN UBUNTU** (`21_VALIDACION_UBUNTU_F5_F7.md`) |

**Cómo se verificó:** `smtp/target/classes` se compiló el 2026-11-25 a las 16:58:06, después de la última edición de las fuentes de `main` (16:58:03), y `smtp/target/test-classes` a las 17:14:50, después de la última de las pruebas (17:14:47); `git diff a3fcdb7 -- smtp` está vacío, así que los compilados corresponden a `a3fcdb7`. Se ejecutó `javap -p` (JDK 21, `C:\Program Files\Java\jdk-21\bin\javap.exe`) sobre las clases nuevas y modificadas; se filtraron `toString`, `hashCode`, `equals`, `values`, `valueOf`, `$values`, `static {}`, las lambdas, los accesores y constructores canónicos de los records, los constructores por defecto implícitos (`ResolutorDns.Zona`, `ExtractorContenido.Estado`, enums) y la clase sintética `Outbox$1` (tabla de ordinales del `switch` de `Outbox.filtrado`). `smtp/target/classes` contiene 91 clases = 88 tipos + 3 sintéticas (`ClasificadorPoliticas$1`, `SesionSmtp$1`, `Outbox$1`); `Aceptacion$1` es la anónima con métodos que ya contaba como tipo.

Cómo se llega a 186 métodos en los archivos nuevos: `Json` 17, `ClienteIncideSec` 11, `Outbox` 18, `PoliticasRemotas` 16, `Ordenes` 6, `Integracion` 16, `ExtractorContenido` 6, `Opciones` 9, `EntregaMaildir` 11, `VisorBuzon` 4, `ResolutorDns` 25, `Spf` 17, `Dkim` 12, `Dmarc` 12, `Autenticador` 4 y `ContextoTls` 2. Suma: 17 + 11 + 18 + 16 + 6 + 16 + 6 + 9 + 11 + 4 + 25 + 17 + 12 + 12 + 4 + 2 = 186. Lambdas sintéticas excluidas: 18 (`Integracion` 3, `Ordenes` 5, `PoliticasRemotas` 2, `ClienteIncideSec` 1, `Autenticador` 3, `Spf` 1, `Dkim` 1, `ResolutorDns.Zona` 1, `ResolutorDns.Jndi` 1).

Cómo se llega a 33 métodos nuevos en archivos existentes: `AnalizadorMensaje` 4, `ColaDurable` 9 (`Clasificador.clasificar` de 3, `apartarSilencioso`, `sistemaArchivos`, `ObservadorRechazos.rechazado`, `observarRechazos`, `identificadores`, `leer`, `contenido`, `cambiarEstado`), `Metadatos` 2, `SistemaArchivos` 1, `Politica` 6, `ClasificadorPoliticas` 4, `LectorLineas` 1, `Sobre` 1, `ServidorSmtp` 2, `SesionSmtp` 2 y `Principal` 1. `Configuracion`, `IdCola`, `Indicador`, `Analisis`, `Accion`, `Aceptacion`, `LectorDatos`, `Comando`, `RutaSmtp`, `EstadoSesion` y `PoliticaDestinatarios` **no cambian**.

Ramas sin prueba automática añadidas por la revisión y F5–F7 (lectura del código; ninguna medición):
- `Principal.main` y `abrirCola` (llaman a `System.exit`): salidas 2 y 3 nuevas, incluida la de política inválida (H-DOC-F5F7-14);
- `ServidorSmtp.pausa` (EMFILE);
- `ClienteIncideSec.enviar` con un cuerpo que gotea (H-DOC-F5F7-03);
- `Integracion.enviarLote` con 413 de una sola unidad o un 200 sin `resultados`;
- `Integracion.ordenes` con una orden sin UUID;
- `EntregaMaildir.neutralizar` con un `Authentication-Results` plegado (H-DOC-F5F7-02); `Autenticador.cabecera` con `d=`/`s=` con comas o espacios (H-DOC-F5F7-01);
- `ResolutorDns.Jndi` entero (no validado);
- `AnalizadorMensaje.nombreArchivo` con `filename` y `name` distintos (H-DOC-F5F7-05);
- `ContextoTls.cargar` con un certificado caducado, con dos claves o a punto de caducar;
- `SesionSmtp.starttls` en mitad de una transacción (`503`) y con argumento (`501`).

**Cobertura documental frente a cobertura de pruebas.** El 100 % de estas tablas es **documental**: cada elemento tiene su sección A–J. No dice qué porcentaje del código recorren las pruebas, que no se ha medido con ninguna herramienta.

Ramas sin prueba automática añadidas por F3 y F4:
- `Principal.main`: la salida 2 por política inválida y el registro de conflictos (`System.exit`);
- `ServidorSmtp.aceptarConexiones`: la rama `RejectedExecutionException` con `salirIp`;
- `SesionSmtp.atender`: la rama en que el `421 4.3.0` no se puede escribir;
- `Configuracion.conCola` (sigue sin llamadores);
- `AnalizadorMensaje.sha256` y `Politica.sha256`: la rama `NoSuchAlgorithmException`;
- `Politica.cargar`: archivo de más de 256 KiB, enlace simbólico (en Windows) y `\u` mal formado;
- `ClasificadorPoliticas.clasificar`: la `IOException` de `Files.readAllBytes`;
- `Metadatos` con un `decision.coincidentes` de más de 8192 caracteres (H-F4-07).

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
| `arranque/Configuracion.java` | 19 | TIPO | `record Configuracion` (9 componentes; 13 desde F2, `730c414`; **16 desde F3 y 17 desde F4**) | EXPLICADO_COMPLETO | `ARCHIVOS/01_ARRANQUE.md` §1.0, §1.0a y §1.0b |
| `arranque/Configuracion.java` | 48 | CONSTRUCTOR | `Configuracion` (compacto; F2: 3 rangos; **F3: 3 rangos más; F4: `--politicas` exige cola**) | EXPLICADO_COMPLETO | §1.1 (notas F2 y F3/F4) |
| `arranque/Configuracion.java` | 106 | CONSTRUCTOR | `Configuracion(int, String, Set, int, int, int, int, long, int)` (nuevo en F2; **modificado en F3/F4**: valores por defecto de los componentes nuevos) | EXPLICADO_COMPLETO | §1.1a |
| `arranque/Configuracion.java` | 115 | METODO | `conCola(Path)` (nuevo en F2; **modificado en F3/F4**; sigue sin llamadores) | EXPLICADO_COMPLETO | §1.1b |
| `arranque/Configuracion.java` | 122 | METODO | `conLimitesAbuso(int, int, int)` (**nuevo, F3**) | EXPLICADO_COMPLETO | §1.1c |
| `arranque/Configuracion.java` | 132 | METODO | `desdeArgumentos(String...)` (F2: 4 claves; **F3: 3 claves; F4: `politicas`**) | EXPLICADO_COMPLETO | §1.2 (notas F2 y F3/F4) |
| `arranque/Configuracion.java` | 184 | METODO | `largo(String, String)` (nuevo en F2) | EXPLICADO_COMPLETO (trivial) | §1.4 |
| `arranque/Configuracion.java` | 193 | METODO | `ruta(String, String)` (nuevo en F2; desde F4 también para `--politicas`) | EXPLICADO_COMPLETO | §1.4 |
| `arranque/Configuracion.java` | 204 | METODO | `entero(String, String)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| `arranque/Configuracion.java` | 212 | METODO | `rango(String, long, long, long)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| `arranque/Principal.java` | 19 | TIPO | `final class Principal` | EXPLICADO_COMPLETO | `ARCHIVOS/01_ARRANQUE.md` §2 |
| `arranque/Principal.java` | 21 | CONSTRUCTOR | `Principal()` privado | EXPLICADO_COMPLETO (trivial) | §2.1 |
| `arranque/Principal.java` | 24 | METODO | `main(String[])` (F2: cola, código 3 y *hook*; **F4: política, salida 2, registro de versión, huella y conflictos, `ClasificadorPoliticas`**) | EXPLICADO_COMPLETO | §2.2 (notas F2 y F4) |
| `red/ServidorSmtp.java` | 28 | TIPO | `final class ServidorSmtp implements AutoCloseable` (**F3:** campo `porIp` y constante `DEMASIADAS_POR_IP`) | EXPLICADO_COMPLETO | `ARCHIVOS/02_RED.md` §1.0 |
| `red/ServidorSmtp.java` | 50 | CONSTRUCTOR | `ServidorSmtp(Configuracion, Aceptacion)` | EXPLICADO_COMPLETO | §1.1 |
| `red/ServidorSmtp.java` | 58 | METODO | `iniciar()` | EXPLICADO_COMPLETO | §1.2 |
| `red/ServidorSmtp.java` | 68 | METODO | `puerto()` | EXPLICADO_COMPLETO (trivial) | §1.7 |
| `red/ServidorSmtp.java` | 73 | METODO | `direccion()` | EXPLICADO_COMPLETO (trivial) | §1.7 |
| `red/ServidorSmtp.java` | 77 | METODO | `aceptarConexiones()` (**modificado en F3**: cupo por IP) | EXPLICADO_COMPLETO | §1.3 |
| `red/ServidorSmtp.java` | 111 | METODO | `atender(Socket, String)` (**modificado en F3**: `salirIp`) | EXPLICADO_COMPLETO | §1.4 |
| `red/ServidorSmtp.java` | 154 | METODO | `rechazar(Socket, byte[], String)` (**firma nueva en F3**; antes `rechazar(Socket)` en la línea 110) | EXPLICADO_COMPLETO | §1.5 |
| `red/ServidorSmtp.java` | 126 | METODO | `entrarIp(InetAddress)` (**nuevo, F3**) | EXPLICADO_COMPLETO | §1.5a |
| `red/ServidorSmtp.java` | 140 | METODO | `salirIp(InetAddress)` (**nuevo, F3**) | EXPLICADO_COMPLETO | §1.5b |
| `red/ServidorSmtp.java` | 145 | METODO | `conexionesDe(InetAddress)` (**nuevo, F3**) | EXPLICADO_COMPLETO (trivial) | §1.5c |
| `red/ServidorSmtp.java` | 150 | METODO | `direccionesActivas()` (**nuevo, F3**) | EXPLICADO_COMPLETO (trivial) | §1.5c |
| `red/ServidorSmtp.java` | 165 | METODO | `close()` | EXPLICADO_COMPLETO | §1.6 |
| `red/ServidorSmtp.java` | 181 | METODO | `cerrarSilencioso(AutoCloseable)` | EXPLICADO_COMPLETO (trivial) | §1.7 |
| `red/ServidorSmtp.java` | 189 | METODO | `loopback()` | EXPLICADO_COMPLETO (trivial) | §1.7 |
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
| `sesion/SesionSmtp.java` | 28 | TIPO | `final class SesionSmtp` (**F3:** campos `comandos` y `transacciones`) | EXPLICADO_COMPLETO | `ARCHIVOS/04_SESION.md` §2.0 y §2.1 |
| `sesion/SesionSmtp.java` | 53 | CONSTRUCTOR | `SesionSmtp(Socket, Configuracion, PoliticaDestinatarios, Aceptacion, String)` | EXPLICADO_COMPLETO (trivial) | §2.2 |
| `sesion/SesionSmtp.java` | 63 | METODO | `atender()` (modificado; en F2, banner sin «F1»; **F3: tope de comandos y `catch (RuntimeException)` con 421 4.3.0**) | EXPLICADO_COMPLETO | §2.3 (nota F3) |
| `sesion/SesionSmtp.java` | 108 | METODO | `procesar(Linea)` | EXPLICADO_COMPLETO | §2.4 |
| `sesion/SesionSmtp.java` | 142 | METODO | `saludar(String, boolean)` | EXPLICADO_COMPLETO | §2.5 |
| `sesion/SesionSmtp.java` | 158 | METODO | `mail(String)` (**modificado en F3**: tope de mensajes) | EXPLICADO_COMPLETO | §2.6 (nota F3) |
| `sesion/SesionSmtp.java` | 189 | METODO | `rcpt(String)` (modificado) | EXPLICADO_COMPLETO | §2.7 |
| `sesion/SesionSmtp.java` | 222 | METODO | `data(String)` (modificado; en F2, reserva antes del 354 y `try (borrador)`; **F3: `transacciones++`**) | EXPLICADO_COMPLETO | §2.8 (notas F2 y F3) |
| `sesion/SesionSmtp.java` | 276 | METODO | `rechazo(String)` (nuevo en F2) | EXPLICADO_COMPLETO (trivial) | §2.9a |
| `sesion/SesionSmtp.java` | 281 | METODO | `confiar(Borrador, Mensaje)` (firma nueva en F2; antes `confiar(Mensaje)` en la línea 225) | EXPLICADO_COMPLETO | §2.9 (nota F2) |
| `sesion/SesionSmtp.java` | 295 | METODO | `reiniciarTransaccion()` | EXPLICADO_COMPLETO | §2.10 |
| `sesion/SesionSmtp.java` | 301 | TIPO | `interface Accion` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 302 | METODO | `Accion.ejecutar()` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 305 | METODO | `sinArgumento(Comando, Accion)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 313 | METODO | `cerrar(String)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
| `sesion/SesionSmtp.java` | 319 | METODO | `responder(String)` | EXPLICADO_COMPLETO (trivial) | §2.11 |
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
| `cola/EstadoMensaje.java` | 7 | TIPO | `enum EstadoMensaje` (1 valor, nuevo en F2; **3 valores desde F4**: `PENDIENTE_ENTREGA` y `RETENIDO`) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §2 (nota F4) |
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
| `cola/Metadatos.java` | 34 | TIPO | `record Metadatos` (10 componentes, nuevo en F2; **11 desde F4**: `atributos`) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §4.0 (nota F4) |
| `cola/Metadatos.java` | 50 | CONSTRUCTOR | `Metadatos` (compacto; **modificado en F4**: valida los atributos) | EXPLICADO_COMPLETO | §4.1 (nota F4) |
| `cola/Metadatos.java` | 64 | METODO | `serializar()` (**modificado en F4**: escribe los atributos) | EXPLICADO_COMPLETO | §4.2 (nota F4) |
| `cola/Metadatos.java` | 93 | METODO | `leer(byte[], String, long)` (**modificado en F4**: lee y valida `analisis.*` y `decision.*`) | EXPLICADO_COMPLETO | §4.3 (nota F4) |
| `cola/Metadatos.java` | 158 | METODO | `requerido(Properties, String)` | EXPLICADO_COMPLETO (trivial) | §4.4 |
| `cola/ColaDurable.java` | 47 | TIPO | `final class ColaDurable implements Aceptacion, AutoCloseable` (nuevo en F2; **F4:** campo `clasificador`) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §5.0 |
| `cola/ColaDurable.java` | 66 | TIPO | `record Limites` | EXPLICADO_COMPLETO | §5.1 |
| `cola/ColaDurable.java` | 70 | TIPO | `record Recuperacion` | EXPLICADO_COMPLETO | §5.2 |
| `cola/ColaDurable.java` | 80 | TIPO | `record Clasificacion` (**nuevo, F4**) | EXPLICADO_COMPLETO | §5.2a |
| `cola/ColaDurable.java` | 81 | CONSTRUCTOR | `Clasificacion` (compacto, **nuevo, F4**) | EXPLICADO_COMPLETO | §5.2a |
| `cola/ColaDurable.java` | 97 | TIPO | `interface Clasificador` con `SIN_ANALISIS` (**nuevo, F4**) | EXPLICADO_COMPLETO | §5.2b |
| `cola/ColaDurable.java` | 98 | METODO | `Clasificador.clasificar(Path, Sobre)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §5.2b |
| `cola/ColaDurable.java` | 122 | CONSTRUCTOR | `ColaDurable(Path, Limites, SistemaArchivos, Clasificador, FileChannel, FileLock)` privado (**firma nueva en F4**; antes sin `Clasificador`, línea 89) | EXPLICADO_COMPLETO | §5.3 (nota F4) |
| `cola/ColaDurable.java` | 143 | METODO | `abrir(Path, Limites, SistemaArchivos)` estático (**modificado en F4**: delega con `SIN_ANALISIS`) | EXPLICADO_COMPLETO | §5.4 (nota F4) |
| `cola/ColaDurable.java` | 148 | METODO | `abrir(Path, Limites, SistemaArchivos, Clasificador)` estático (**nuevo, F4**) | EXPLICADO_COMPLETO | §5.4a |
| `cola/ColaDurable.java` | 187 | METODO | `restringir(Path)` | EXPLICADO_COMPLETO (trivial) | §5.5 |
| `cola/ColaDurable.java` | 197 | METODO | `recuperar()` | EXPLICADO_COMPLETO | §5.6 |
| `cola/ColaDurable.java` | 258 | METODO | `verificar(String)` | EXPLICADO_COMPLETO | §5.7 |
| `cola/ColaDurable.java` | 277 | METODO | `apartar(String, Path)` | EXPLICADO_COMPLETO | §5.8 |
| `cola/ColaDurable.java` | 290 | METODO | `listar(Path)` | EXPLICADO_COMPLETO (trivial) | §5.9 |
| `cola/ColaDurable.java` | 299 | METODO | `idDe(Path, String)` | EXPLICADO_COMPLETO | §5.10 |
| `cola/ColaDurable.java` | 308 | METODO | `tamanoDe(Path)` | EXPLICADO_COMPLETO (trivial) | §5.11 |
| `cola/ColaDurable.java` | 318 | METODO | `sha256(Path)` | EXPLICADO_COMPLETO | §5.12 |
| `cola/ColaDurable.java` | 329 | METODO | `digest()` | EXPLICADO_COMPLETO (trivial) | §5.13 |
| `cola/ColaDurable.java` | 338 | METODO | `abrir(Sobre, String, String)` (`@Override`) | EXPLICADO_COMPLETO | §5.14 |
| `cola/ColaDurable.java` | 366 | METODO | `existe(String)` | EXPLICADO_COMPLETO | §5.15 |
| `cola/ColaDurable.java` | 377 | METODO | `liberar(String)` | EXPLICADO_COMPLETO (trivial) | §5.16 |
| `cola/ColaDurable.java` | 381 | METODO | `recuperacion()` | EXPLICADO_COMPLETO (trivial) | §5.17 |
| `cola/ColaDurable.java` | 385 | METODO | `aceptados()` | EXPLICADO_COMPLETO (trivial) | §5.18 |
| `cola/ColaDurable.java` | 389 | METODO | `octetos()` | EXPLICADO_COMPLETO (trivial) | §5.19 |
| `cola/ColaDurable.java` | 393 | METODO | `enCurso()` | EXPLICADO_COMPLETO (trivial) | §5.20 |
| `cola/ColaDurable.java` | 397 | METODO | `directorio()` | EXPLICADO_COMPLETO (trivial) | §5.21 |
| `cola/ColaDurable.java` | 403 | METODO | `close()` | EXPLICADO_COMPLETO | §5.22 |
| `cola/ColaDurable.java` | 417 | TIPO | `final class BorradorDurable implements Borrador` (interna) | EXPLICADO_COMPLETO | §6.0 |
| `cola/ColaDurable.java` | 433 | CONSTRUCTOR | `BorradorDurable(String, Sobre, String, String)` | EXPLICADO_COMPLETO | §6.1 |
| `cola/ColaDurable.java` | 447 | METODO | `BorradorDurable.salida()` | EXPLICADO_COMPLETO (trivial) | §6.2 |
| `cola/ColaDurable.java` | 452 | METODO | `BorradorDurable.confirmar(long, String)` (**modificado en F4**: clasificar antes del punto de aceptación) | EXPLICADO_COMPLETO | §6.3 (nota F4) |
| `cola/ColaDurable.java` | 500 | METODO | `BorradorDurable.deshacer()` | EXPLICADO_COMPLETO | §6.4 |
| `cola/ColaDurable.java` | 516 | METODO | `BorradorDurable.cerrarSilencioso()` | EXPLICADO_COMPLETO (trivial) | §6.5 |
| `cola/ColaDurable.java` | 524 | METODO | `BorradorDurable.borrar(Path)` | EXPLICADO_COMPLETO (trivial) | §6.6 |
| `cola/ColaDurable.java` | 532 | METODO | `BorradorDurable.sincronizarSilencioso(Path)` | EXPLICADO_COMPLETO (trivial) | §6.7 |
| `cola/ColaDurable.java` | 541 | METODO | `BorradorDurable.close()` | EXPLICADO_COMPLETO | §6.8 |
| `analisis/Indicador.java` | 9 | TIPO | `enum Indicador` (17 valores con peso) (**nuevo, F4**) | EXPLICADO_COMPLETO | `ARCHIVOS/08_ANALISIS.md` §1.0 |
| `analisis/Indicador.java` | 47 | CONSTRUCTOR | `Indicador(int)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §1.1 |
| `analisis/Indicador.java` | 51 | METODO | `peso()` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §1.2 |
| `analisis/Analisis.java` | 20 | TIPO | `record Analisis` (5 componentes) (**nuevo, F4**) | EXPLICADO_COMPLETO | `ARCHIVOS/08_ANALISIS.md` §2.0 |
| `analisis/Analisis.java` | 28 | TIPO | `record Adjunto` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.1 |
| `analisis/Analisis.java` | 31 | CONSTRUCTOR | `Analisis` (compacto) (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.2 |
| `analisis/Analisis.java` | 37 | METODO | `adjuntosSha256()` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.3 |
| `analisis/Analisis.java` | 42 | METODO | `comoAtributos()` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.4 |
| `analisis/AnalizadorMensaje.java` | 27 | TIPO | `final class AnalizadorMensaje` (**nuevo, F4**) | EXPLICADO_COMPLETO | `ARCHIVOS/08_ANALISIS.md` §3.0 |
| `analisis/AnalizadorMensaje.java` | 47 | TIPO | `record Cabecera` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.1 |
| `analisis/AnalizadorMensaje.java` | 51 | TIPO | `record Seccion` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.2 |
| `analisis/AnalizadorMensaje.java` | 52 | METODO | `Seccion.valor(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.2.1 |
| `analisis/AnalizadorMensaje.java` | 61 | METODO | `Seccion.cuantas(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.2.2 |
| `analisis/AnalizadorMensaje.java` | 67 | TIPO | `final class Acumulado` (privada, sin métodos) (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.3 |
| `analisis/AnalizadorMensaje.java` | 74 | CONSTRUCTOR | `AnalizadorMensaje()` privado (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.4 |
| `analisis/AnalizadorMensaje.java` | 81 | METODO | `analizar(byte[], String)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.5 |
| `analisis/AnalizadorMensaje.java` | 111 | METODO | `finDeLinea(byte[], int, int)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.6 |
| `analisis/AnalizadorMensaje.java` | 120 | METODO | `siguienteLinea(int, int)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.7 |
| `analisis/AnalizadorMensaje.java` | 128 | METODO | `separar(byte[], int, int, Acumulado)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.8 |
| `analisis/AnalizadorMensaje.java` | 163 | METODO | `agregar(List, String, StringBuilder, Acumulado)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.9 |
| `analisis/AnalizadorMensaje.java` | 172 | METODO | `parte(byte[], Seccion, int, Acumulado)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.10 |
| `analisis/AnalizadorMensaje.java` | 203 | METODO | `partesMultipart(byte[], int, int, String, Acumulado)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.11 |
| `analisis/AnalizadorMensaje.java` | 238 | METODO | `stripFinal(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.12 |
| `analisis/AnalizadorMensaje.java` | 246 | METODO | `hoja(byte[], Seccion, String, Map, Acumulado)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.13 |
| `analisis/AnalizadorMensaje.java` | 272 | METODO | `revisarExtensiones(String, Acumulado)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.14 |
| `analisis/AnalizadorMensaje.java` | 290 | METODO | `nombreArchivo(Map, Map)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.15 |
| `analisis/AnalizadorMensaje.java` | 302 | METODO | `porcentaje(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.16 |
| `analisis/AnalizadorMensaje.java` | 317 | METODO | `sanear(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.17 |
| `analisis/AnalizadorMensaje.java` | 326 | METODO | `tipo(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.18 |
| `analisis/AnalizadorMensaje.java` | 336 | METODO | `parametros(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.19 |
| `analisis/AnalizadorMensaje.java` | 376 | METODO | `decodificar(byte[], int, int, String, Acumulado)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.20 |
| `analisis/AnalizadorMensaje.java` | 406 | METODO | `quotedPrintable(byte[], Acumulado)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.21 |
| `analisis/AnalizadorMensaje.java` | 424 | METODO | `hex(char)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.22 |
| `analisis/AnalizadorMensaje.java` | 428 | METODO | `contarEnlaces(String, Acumulado)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.23 |
| `analisis/AnalizadorMensaje.java` | 441 | METODO | `dominio(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.24 |
| `analisis/AnalizadorMensaje.java` | 465 | METODO | `sha256(byte[])` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.25 |
| `politicas/Accion.java` | 9 | TIPO | `enum Accion` (5 valores) (**nuevo, F4**) | EXPLICADO_COMPLETO | `ARCHIVOS/09_POLITICAS.md` §1 |
| `politicas/Politica.java` | 41 | TIPO | `final class Politica` y `PREDETERMINADA` (**nuevo, F4**) | EXPLICADO_COMPLETO | `ARCHIVOS/09_POLITICAS.md` §2.0 |
| `politicas/Politica.java` | 63 | TIPO | `record Regla` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.1 |
| `politicas/Politica.java` | 66 | CONSTRUCTOR | `Regla` (compacto) (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.1.1 |
| `politicas/Politica.java` | 71 | METODO | `Regla.cumple(Analisis, Sobre)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.1.2 |
| `politicas/Politica.java` | 96 | METODO | `Regla.canonica()` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.1.3 |
| `politicas/Politica.java` | 114 | TIPO | `record Decision` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.2 |
| `politicas/Politica.java` | 116 | CONSTRUCTOR | `Decision` (compacto) (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.2.1 |
| `politicas/Politica.java` | 121 | METODO | `Decision.comoAtributos()` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.2.2 |
| `politicas/Politica.java` | 140 | CONSTRUCTOR | `Politica(int, Accion, List)` privado (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.3 |
| `politicas/Politica.java` | 148 | METODO | `cargar(Path)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.4 |
| `politicas/Politica.java` | 170 | METODO | `desde(Properties)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.5 |
| `politicas/Politica.java` | 228 | METODO | `entero(String, int, int, String)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.6 |
| `politicas/Politica.java` | 240 | METODO | `accion(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.7 |
| `politicas/Politica.java` | 248 | METODO | `puntuacion(String, int)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.8 |
| `politicas/Politica.java` | 261 | METODO | `lista(String, String, int)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.9 |
| `politicas/Politica.java` | 283 | METODO | `esIndicador(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.10 |
| `politicas/Politica.java` | 293 | METODO | `evaluar(Analisis, Sobre)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.11 |
| `politicas/Politica.java` | 306 | METODO | `conflictos()` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.12 |
| `politicas/Politica.java` | 318 | METODO | `canonica()` (**nuevo, F4**) | EXPLICADO_COMPLETO | §2.13 |
| `politicas/Politica.java` | 328 | METODO | `sha256(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.14 |
| `politicas/Politica.java` | 336 | METODO | `dominio(String)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.15 |
| `politicas/Politica.java` | 341 | METODO | `version()` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.16 |
| `politicas/Politica.java` | 345 | METODO | `predeterminada()` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.16 |
| `politicas/Politica.java` | 349 | METODO | `reglas()` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.16 |
| `politicas/Politica.java` | 354 | METODO | `huella()` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §2.16 |
| `politicas/ClasificadorPoliticas.java` | 33 | TIPO | `final class ClasificadorPoliticas implements ColaDurable.Clasificador` (**nuevo, F4**) | EXPLICADO_COMPLETO | `ARCHIVOS/09_POLITICAS.md` §3.0 |
| `politicas/ClasificadorPoliticas.java` | 42 | CONSTRUCTOR | `ClasificadorPoliticas(Politica)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.1 |
| `politicas/ClasificadorPoliticas.java` | 47 | CONSTRUCTOR | `ClasificadorPoliticas(Politica, BiFunction)` (**nuevo, F4**) | EXPLICADO_COMPLETO (trivial) | §3.2 |
| `politicas/ClasificadorPoliticas.java` | 53 | METODO | `clasificar(Path, Sobre)` (`@Override`) (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.3 |
| `politicas/ClasificadorPoliticas.java` | 78 | METODO | `politicaDe(Path)` (**nuevo, F4**) | EXPLICADO_COMPLETO | §3.4 |
| `analisis/AnalizadorMensaje.java` | 329 | METODO | `nombreArchivo(Map, Map, Acumulado)` (**nuevo, revisión `356406a`**) | EXPLICADO_COMPLETO | `ARCHIVOS/08_ANALISIS.md` §4.1 |
| `analisis/AnalizadorMensaje.java` | 349 | METODO | `continuaciones(Map, String)` (**nuevo, revisión**) | EXPLICADO_COMPLETO | §4.2 |
| `analisis/AnalizadorMensaje.java` | 377 | METODO | `palabrasCodificadas(String, Acumulado)` (**nuevo, revisión**) | EXPLICADO_COMPLETO | §4.3 |
| `analisis/AnalizadorMensaje.java` | 443 | METODO | `parametros(String, Acumulado)` (**nuevo, revisión**) | EXPLICADO_COMPLETO | §4.4 |
| `analisis/ExtractorContenido.java` | 20 | TIPO | `final class ExtractorContenido` (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/10_INTEGRACION.md` §7.0 |
| `analisis/ExtractorContenido.java` | 31 | TIPO | `record Adjunto` (**F5**) | EXPLICADO_COMPLETO | §7.1 |
| `analisis/ExtractorContenido.java` | 34 | TIPO | `record Contenido` (**F5**) | EXPLICADO_COMPLETO | §7.1 |
| `analisis/ExtractorContenido.java` | 38 | TIPO | `private static final class Estado` (**F5**) | EXPLICADO_COMPLETO | §7.2 |
| `analisis/ExtractorContenido.java` | 47 | CONSTRUCTOR | `ExtractorContenido()` privado (**F5**) | EXPLICADO_COMPLETO (trivial) | §7.3 |
| `analisis/ExtractorContenido.java` | 50 | METODO | `extraer(byte[])` (**F5**) | EXPLICADO_COMPLETO | §7.4 |
| `analisis/ExtractorContenido.java` | 70 | METODO | `recorrer(byte[], Seccion, int, Estado)` (**F5**) | EXPLICADO_COMPLETO | §7.5 |
| `analisis/ExtractorContenido.java` | 114 | METODO | `anexar(StringBuilder, String, int, Estado)` (**F5**) | EXPLICADO_COMPLETO | §7.6 |
| `analisis/ExtractorContenido.java` | 125 | METODO | `urls(String, Estado)` (**F5**) | EXPLICADO_COMPLETO | §7.6 |
| `analisis/ExtractorContenido.java` | 136 | METODO | `juego(String)` (**F5**) | EXPLICADO_COMPLETO | §7.6 |
| `arranque/Opciones.java` | 23 | TIPO | `record Opciones` (8 componentes) (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/01_ARRANQUE.md` §3.0 |
| `arranque/Opciones.java` | 28 | CONSTRUCTOR | `Opciones` (compacto) (**F5**) | EXPLICADO_COMPLETO | §3.1 |
| `arranque/Opciones.java` | 41 | METODO | `autenticacion()` (**F7**) | EXPLICADO_COMPLETO (trivial) | §3.2 |
| `arranque/Opciones.java` | 46 | METODO | `separar(String...)` (**F5**) | EXPLICADO_COMPLETO | §3.3 |
| `arranque/Opciones.java` | 55 | METODO | `desdeArgumentos(List)` (**F5**) | EXPLICADO_COMPLETO | §3.4 |
| `arranque/Opciones.java` | 86 | METODO | `uri(String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §3.5 |
| `arranque/Opciones.java` | 94 | METODO | `booleano(String, String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §3.5 |
| `arranque/Opciones.java` | 102 | METODO | `largo(String, String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §3.5 |
| `arranque/Opciones.java` | 110 | METODO | `ruta(String, String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §3.5 |
| `arranque/Opciones.java` | 121 | METODO | `rango(String, long, long, long)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §3.5 |
| `arranque/Principal.java` | 175 | METODO | `abrirCola(Configuracion, ClienteIncideSec, Autenticador, Logger)` (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/01_ARRANQUE.md` §4.3 |
| `autenticacion/Autenticador.java` | 22 | TIPO | `final class Autenticador` (**nuevo, F7**) | EXPLICADO_COMPLETO | `ARCHIVOS/12_AUTENTICACION.md` §5.0 |
| `autenticacion/Autenticador.java` | 28 | CONSTRUCTOR | `Autenticador(ResolutorDns, String, Supplier)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §5.1 |
| `autenticacion/Autenticador.java` | 35 | METODO | `evaluar(byte[], String, String, String)` (**F7**) | EXPLICADO_COMPLETO | §5.2 |
| `autenticacion/Autenticador.java` | 87 | METODO | `cabecera(Metadatos, String)` (**F7**) | EXPLICADO_COMPLETO (con H-DOC-F5F7-01) | §5.3 |
| `autenticacion/Autenticador.java` | 110 | METODO | `seguro(String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §5.4 |
| `autenticacion/Dkim.java` | 31 | TIPO | `final class Dkim` (**nuevo, F7**) | EXPLICADO_COMPLETO | `ARCHIVOS/12_AUTENTICACION.md` §3.0 |
| `autenticacion/Dkim.java` | 33 | TIPO | `enum Resultado` (6 valores) (**F7**) | EXPLICADO_COMPLETO | §3.1 |
| `autenticacion/Dkim.java` | 38 | TIPO | `record Firma` (**F7**) | EXPLICADO_COMPLETO | §3.1 |
| `autenticacion/Dkim.java` | 46 | TIPO | `record Cabecera` (**F7**) | EXPLICADO_COMPLETO | §3.1 |
| `autenticacion/Dkim.java` | 49 | CONSTRUCTOR | `Dkim()` privado (**F7**) | EXPLICADO_COMPLETO (trivial) | §3.2 |
| `autenticacion/Dkim.java` | 53 | METODO | `verificar(byte[], ResolutorDns, Instant)` (**F7**) | EXPLICADO_COMPLETO | §3.3 |
| `autenticacion/Dkim.java` | 70 | METODO | `resumen(List)` (**F7**) | EXPLICADO_COMPLETO | §3.4 |
| `autenticacion/Dkim.java` | 79 | METODO | `una(Cabecera, List, byte[], ResolutorDns, Instant)` (**F7**) | EXPLICADO_COMPLETO (con H-DOC-F5F7-01) | §3.5 |
| `autenticacion/Dkim.java` | 246 | METODO | `etiquetas(String)` (**F7**) | EXPLICADO_COMPLETO | §3.6 |
| `autenticacion/Dkim.java` | 267 | METODO | `canonica(Cabecera, String)` (**F7**) | EXPLICADO_COMPLETO | §3.7 |
| `autenticacion/Dkim.java` | 278 | METODO | `cuerpoSimple(byte[])` (**F7**) | EXPLICADO_COMPLETO | §3.8 |
| `autenticacion/Dkim.java` | 290 | METODO | `cuerpoRelajado(byte[])` (**F7**) | EXPLICADO_COMPLETO | §3.8 |
| `autenticacion/Dkim.java` | 312 | METODO | `finCabeceras(byte[])` (**F7**) | EXPLICADO_COMPLETO | §3.9 |
| `autenticacion/Dkim.java` | 321 | METODO | `cabeceras(byte[], int)` (**F7**) | EXPLICADO_COMPLETO | §3.9 |
| `autenticacion/Dkim.java` | 342 | METODO | `agregar(List, String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §3.9 |
| `autenticacion/Dkim.java` | 349 | METODO | `sha256(byte[])` (**F7**) | EXPLICADO_COMPLETO (trivial) | §3.9 |
| `autenticacion/Dmarc.java` | 20 | TIPO | `final class Dmarc` (**nuevo, F7**) | EXPLICADO_COMPLETO | `ARCHIVOS/12_AUTENTICACION.md` §4.0 |
| `autenticacion/Dmarc.java` | 22 | TIPO | `enum Resultado` (5 valores) (**F7**) | EXPLICADO_COMPLETO | §4.1 |
| `autenticacion/Dmarc.java` | 30 | TIPO | `record Evaluacion` (**F7**) | EXPLICADO_COMPLETO | §4.1 |
| `autenticacion/Dmarc.java` | 47 | TIPO | `private static final class Temporal extends Exception` (**F7**) | EXPLICADO_COMPLETO | §4.1 |
| `autenticacion/Dmarc.java` | 42 | CONSTRUCTOR | `Dmarc(ResolutorDns)` privado (**F7**) | EXPLICADO_COMPLETO (trivial) | §4.2 |
| `autenticacion/Dmarc.java` | 50 | CONSTRUCTOR | `Temporal()` (**F7**) | EXPLICADO_COMPLETO (trivial) | §4.1 |
| `autenticacion/Dmarc.java` | 60 | METODO | `evaluar(ResolutorDns, List, Spf.Evaluacion, List)` (**F7**) | EXPLICADO_COMPLETO | §4.3 |
| `autenticacion/Dmarc.java` | 84 | METODO | `evaluarAutor(String, Spf.Evaluacion, List)` (**F7**) | EXPLICADO_COMPLETO | §4.4 |
| `autenticacion/Dmarc.java` | 134 | METODO | `alineados(String, String, String, boolean)` (**F7**) | EXPLICADO_COMPLETO | §4.5 |
| `autenticacion/Dmarc.java` | 146 | METODO | `arbol(String)` (**F7**) | EXPLICADO_COMPLETO | §4.6 |
| `autenticacion/Dmarc.java` | 174 | METODO | `organizacional(String, List)` (**F7**) | EXPLICADO_COMPLETO | §4.6 |
| `autenticacion/Dmarc.java` | 201 | METODO | `unoDebajo(String, String)` (**F7**) | EXPLICADO_COMPLETO | §4.6 |
| `autenticacion/Dmarc.java` | 207 | METODO | `psd(List)` (**F7**) | EXPLICADO_COMPLETO | §4.6 |
| `autenticacion/Dmarc.java` | 216 | METODO | `existe(String)` (**F7**) | EXPLICADO_COMPLETO | §4.7 |
| `autenticacion/Dmarc.java` | 225 | METODO | `registro(String)` (**F7**) | EXPLICADO_COMPLETO | §4.7 |
| `autenticacion/Dmarc.java` | 248 | METODO | `etiquetas(String)` (**F7**) | EXPLICADO_COMPLETO | §4.7 |
| `autenticacion/ResolutorDns.java` | 29 | TIPO | `interface ResolutorDns` (**nuevo, F7**) | EXPLICADO_COMPLETO | `ARCHIVOS/12_AUTENTICACION.md` §1.0 |
| `autenticacion/ResolutorDns.java` | 32 | TIPO | `final class Temporal extends IOException` (**F7**) | EXPLICADO_COMPLETO | §1.1 |
| `autenticacion/ResolutorDns.java` | 60 | TIPO | `final class Zona` (**F7**) | EXPLICADO_COMPLETO | §1.4 |
| `autenticacion/ResolutorDns.java` | 178 | TIPO | `final class Jndi` (**F7**, NO VALIDADO) | EXPLICADO_COMPLETO | §1.5 |
| `autenticacion/ResolutorDns.java` | 35 | CONSTRUCTOR | `Temporal(String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.1 |
| `autenticacion/ResolutorDns.java` | 41 | METODO | `txt(String)` abstracto (**F7**) | EXPLICADO_COMPLETO | §1.2 |
| `autenticacion/ResolutorDns.java` | 44 | METODO | `direcciones(String)` abstracto (**F7**) | EXPLICADO_COMPLETO | §1.2 |
| `autenticacion/ResolutorDns.java` | 47 | METODO | `mx(String)` abstracto (**F7**) | EXPLICADO_COMPLETO | §1.2 |
| `autenticacion/ResolutorDns.java` | 50 | METODO | `ptr(InetAddress)` abstracto (**F7**) | EXPLICADO_COMPLETO | §1.2 |
| `autenticacion/ResolutorDns.java` | 53 | METODO | `existe(String)` abstracto (**F7**) | EXPLICADO_COMPLETO | §1.2 |
| `autenticacion/ResolutorDns.java` | 64 | METODO | `Zona.cargar(Path)` (**F7**) | EXPLICADO_COMPLETO | §1.4.1 |
| `autenticacion/ResolutorDns.java` | 71 | METODO | `Zona.desde(String)` (**F7**) | EXPLICADO_COMPLETO | §1.4.2 |
| `autenticacion/ResolutorDns.java` | 93 | METODO | `Zona.cadenas(String)` (**F7**) | EXPLICADO_COMPLETO | §1.4.3 |
| `autenticacion/ResolutorDns.java` | 110 | METODO | `Zona.nombre(String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.4.4 |
| `autenticacion/ResolutorDns.java` | 115 | METODO | `Zona.de(String, String)` (**F7**) | EXPLICADO_COMPLETO | §1.4.5 |
| `autenticacion/ResolutorDns.java` | 131 | METODO | `Zona.txt(String)` (`@Override`) (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.4.6 |
| `autenticacion/ResolutorDns.java` | 136 | METODO | `Zona.direcciones(String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.4.6 |
| `autenticacion/ResolutorDns.java` | 147 | METODO | `Zona.mx(String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.4.6 |
| `autenticacion/ResolutorDns.java` | 157 | METODO | `Zona.ptr(InetAddress)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.4.6 |
| `autenticacion/ResolutorDns.java` | 162 | METODO | `Zona.existe(String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.4.6 |
| `autenticacion/ResolutorDns.java` | 181 | CONSTRUCTOR | `Jndi(int)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.5.1 |
| `autenticacion/ResolutorDns.java` | 187 | METODO | `Jndi.consultar(String, String)` (**F7**) | EXPLICADO_COMPLETO | §1.5.2 |
| `autenticacion/ResolutorDns.java` | 212 | METODO | `Jndi.txt(String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.5.3 |
| `autenticacion/ResolutorDns.java` | 221 | METODO | `Jndi.direcciones(String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.5.3 |
| `autenticacion/ResolutorDns.java` | 232 | METODO | `Jndi.mx(String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.5.3 |
| `autenticacion/ResolutorDns.java` | 243 | METODO | `Jndi.ptr(InetAddress)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.5.3 |
| `autenticacion/ResolutorDns.java` | 250 | METODO | `Jndi.existe(String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.5.3 |
| `autenticacion/ResolutorDns.java` | 256 | METODO | `literal(String)` estático (**F7**) | EXPLICADO_COMPLETO | §1.3 |
| `autenticacion/ResolutorDns.java` | 268 | METODO | `inverso(InetAddress)` estático (**F7**) | EXPLICADO_COMPLETO | §1.3 |
| `autenticacion/Spf.java` | 21 | TIPO | `final class Spf` (**nuevo, F7**) | EXPLICADO_COMPLETO | `ARCHIVOS/12_AUTENTICACION.md` §2.0 |
| `autenticacion/Spf.java` | 23 | TIPO | `enum Resultado` (7 valores) (**F7**) | EXPLICADO_COMPLETO | §2.1 |
| `autenticacion/Spf.java` | 28 | TIPO | `record Evaluacion` (**F7**) | EXPLICADO_COMPLETO | §2.1 |
| `autenticacion/Spf.java` | 36 | TIPO | `private static final class Corte extends Exception` (**F7**) | EXPLICADO_COMPLETO | §2.2 |
| `autenticacion/Spf.java` | 40 | CONSTRUCTOR | `Corte(Resultado, String)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §2.2 |
| `autenticacion/Spf.java` | 51 | CONSTRUCTOR | `Spf(ResolutorDns, String)` privado (**F7**) | EXPLICADO_COMPLETO (trivial) | §2.3 |
| `autenticacion/Spf.java` | 62 | METODO | `evaluar(ResolutorDns, InetAddress, String, String, String)` (**F7**) | EXPLICADO_COMPLETO | §2.4 |
| `autenticacion/Spf.java` | 81 | METODO | `evaluarHelo(ResolutorDns, InetAddress, String, String)` (**F7**) | EXPLICADO_COMPLETO | §2.5 |
| `autenticacion/Spf.java` | 95 | METODO | `normalizar(InetAddress)` (**F7**) | EXPLICADO_COMPLETO | §2.6 |
| `autenticacion/Spf.java` | 113 | METODO | `dominioValido(String)` (**F7**) | EXPLICADO_COMPLETO | §2.6 |
| `autenticacion/Spf.java` | 125 | METODO | `checkHost(InetAddress, String, String, String, int)` (**F7**) | EXPLICADO_COMPLETO | §2.7 |
| `autenticacion/Spf.java` | 199 | METODO | `contar()` (**F7**) | EXPLICADO_COMPLETO (trivial) | §2.8 |
| `autenticacion/Spf.java` | 205 | METODO | `vacia(boolean)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §2.8 |
| `autenticacion/Spf.java` | 211 | METODO | `coincide(String, InetAddress, String, String, String, int)` (**F7**) | EXPLICADO_COMPLETO | §2.9 |
| `autenticacion/Spf.java` | 279 | METODO | `dominioYCidr(String, InetAddress, String, String, String)` (**F7**) | EXPLICADO_COMPLETO | §2.10 |
| `autenticacion/Spf.java` | 305 | METODO | `contiene(List, InetAddress, String[])` (**F7**) | EXPLICADO_COMPLETO | §2.11 |
| `autenticacion/Spf.java` | 315 | METODO | `red(String, InetAddress, boolean)` (**F7**) | EXPLICADO_COMPLETO | §2.11 |
| `autenticacion/Spf.java` | 342 | METODO | `prefijo(byte[], byte[], int)` (**F7**) | EXPLICADO_COMPLETO | §2.11 |
| `autenticacion/Spf.java` | 359 | METODO | `expandir(String, InetAddress, String, String, String)` (**F7**) | EXPLICADO_COMPLETO | §2.12 |
| `autenticacion/Spf.java` | 401 | METODO | `valor(Matcher, InetAddress, String, String, String)` (**F7**) | EXPLICADO_COMPLETO | §2.12 |
| `autenticacion/Spf.java` | 433 | METODO | `puntos(InetAddress)` (**F7**) | EXPLICADO_COMPLETO (trivial) | §2.13 |
| `cola/ColaDurable.java` | 101 | METODO | `Clasificador.clasificar(Path, Sobre, String)` (`default`) (**nuevo, F7**) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §7.4 |
| `cola/ColaDurable.java` | 294 | METODO | `apartarSilencioso(String, Path)` (**nuevo, revisión**) | EXPLICADO_COMPLETO | §7.5 |
| `cola/ColaDurable.java` | 430 | METODO | `sistemaArchivos()` (**nuevo, F5**) | EXPLICADO_COMPLETO (trivial) | §7.7 |
| `cola/ColaDurable.java` | 436 | TIPO | `interface ObservadorRechazos` (**nuevo, F5**) | EXPLICADO_COMPLETO | §7.6 |
| `cola/ColaDurable.java` | 437 | METODO | `ObservadorRechazos.rechazado(Sobre, String, String, String, Map)` abstracto (**F5**) | EXPLICADO_COMPLETO | §7.6 |
| `cola/ColaDurable.java` | 442 | METODO | `observarRechazos(ObservadorRechazos)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §7.6 |
| `cola/ColaDurable.java` | 447 | METODO | `identificadores()` (**F5**) | EXPLICADO_COMPLETO | §7.8 |
| `cola/ColaDurable.java` | 460 | METODO | `leer(String)` (**F5**) | EXPLICADO_COMPLETO | §7.9 |
| `cola/ColaDurable.java` | 475 | METODO | `contenido(String)` (**F5**) | EXPLICADO_COMPLETO | §7.10 |
| `cola/ColaDurable.java` | 490 | METODO | `cambiarEstado(String, Set, EstadoMensaje, Map)` (**F5**) | EXPLICADO_COMPLETO | §7.11 |
| `cola/Metadatos.java` | 167 | METODO | `entrega(int)` (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §7.3 |
| `cola/Metadatos.java` | 172 | METODO | `con(EstadoMensaje, Map)` (**nuevo, F5**) | EXPLICADO_COMPLETO | §7.3 |
| `cola/SistemaArchivos.java` | 36 | METODO | `reemplazar(Path, Path)` (`default`) (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/07_COLA.md` §7.2 |
| `entrega/EntregaMaildir.java` | 49 | TIPO | `final class EntregaMaildir` (**nuevo, F6**) | EXPLICADO_COMPLETO | `ARCHIVOS/11_ENTREGA.md` §1.0 |
| `entrega/EntregaMaildir.java` | 62 | TIPO | `interface CabecerasExtra` (**F6**) | EXPLICADO_COMPLETO | §1.1 |
| `entrega/EntregaMaildir.java` | 63 | METODO | `CabecerasExtra.para(Metadatos)` abstracto (**F6**) | EXPLICADO_COMPLETO | §1.1 |
| `entrega/EntregaMaildir.java` | 77 | CONSTRUCTOR | `EntregaMaildir(ColaDurable, Path, String, Set, CabecerasExtra, Supplier)` (**F6**) | EXPLICADO_COMPLETO | §1.2 |
| `entrega/EntregaMaildir.java` | 97 | METODO | `directorio(Path)` (**F6**) | EXPLICADO_COMPLETO | §1.3 |
| `entrega/EntregaMaildir.java` | 114 | METODO | `ejecutar()` (**F6**) | EXPLICADO_COMPLETO | §1.4 |
| `entrega/EntregaMaildir.java` | 129 | METODO | `toca(Metadatos)` (**F6**) | EXPLICADO_COMPLETO | §1.5 |
| `entrega/EntregaMaildir.java` | 139 | METODO | `entregar(Metadatos)` (**F6**) | EXPLICADO_COMPLETO | §1.6 |
| `entrega/EntregaMaildir.java` | 205 | METODO | `copia(Metadatos, byte[], String)` (**F6**; F7 `ESMTPS` y `neutralizar`) | EXPLICADO_COMPLETO | §1.7 |
| `entrega/EntregaMaildir.java` | 234 | METODO | `neutralizar(byte[], String)` (**F7**) | EXPLICADO_COMPLETO (con H-DOC-F5F7-02) | §1.8 |
| `entrega/EntregaMaildir.java` | 243 | METODO | `yaEntregado(Path, String)` (**F6**) | EXPLICADO_COMPLETO | §1.9 |
| `entrega/EntregaMaildir.java` | 253 | METODO | `publicar(Path, String, byte[])` (**F6**) | EXPLICADO_COMPLETO | §1.10 |
| `entrega/EntregaMaildir.java` | 267 | METODO | `sha256(byte[])` (**F6**) | EXPLICADO_COMPLETO (trivial) | §1.11 |
| `entrega/VisorBuzon.java` | 22 | TIPO | `final class VisorBuzon` (**nuevo, F6**) | EXPLICADO_COMPLETO | `ARCHIVOS/11_ENTREGA.md` §2.0 |
| `entrega/VisorBuzon.java` | 27 | CONSTRUCTOR | `VisorBuzon()` privado (**F6**) | EXPLICADO_COMPLETO (trivial) | §2.1 |
| `entrega/VisorBuzon.java` | 30 | METODO | `main(String[])` (**F6**) | EXPLICADO_COMPLETO | §2.2 |
| `entrega/VisorBuzon.java` | 34 | METODO | `listar(String[], PrintStream)` (**F6**) | EXPLICADO_COMPLETO | §2.3 |
| `entrega/VisorBuzon.java` | 61 | METODO | `archivos(Path)` (**F6**) | EXPLICADO_COMPLETO (trivial) | §2.4 |
| `integracion/ClienteIncideSec.java` | 31 | TIPO | `final class ClienteIncideSec` (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/10_INTEGRACION.md` §2.0 |
| `integracion/ClienteIncideSec.java` | 34 | TIPO | `enum Ambito` (3 valores) (**F5**) | EXPLICADO_COMPLETO | §2.1 |
| `integracion/ClienteIncideSec.java` | 39 | TIPO | `record Respuesta` (**F5**) | EXPLICADO_COMPLETO | §2.2 |
| `integracion/ClienteIncideSec.java` | 40 | METODO | `Respuesta.exito()` (**F5**) | EXPLICADO_COMPLETO (trivial) | §2.2 |
| `integracion/ClienteIncideSec.java` | 62 | CONSTRUCTOR | `ClienteIncideSec(URI, Map, Map, Duration)` (**F5**) | EXPLICADO_COMPLETO | §2.3 |
| `integracion/ClienteIncideSec.java` | 82 | METODO | `validarBase(URI)` (**F5**) | EXPLICADO_COMPLETO | §2.4 |
| `integracion/ClienteIncideSec.java` | 103 | METODO | `loopbackLiteral(String)` (**F5**) | EXPLICADO_COMPLETO | §2.5 |
| `integracion/ClienteIncideSec.java` | 115 | METODO | `tiene(Ambito)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §2.6 |
| `integracion/ClienteIncideSec.java` | 119 | METODO | `get(String, Ambito)` (**F5**) | EXPLICADO_COMPLETO | §2.7 |
| `integracion/ClienteIncideSec.java` | 123 | METODO | `post(String, Object, Ambito)` (**F5**) | EXPLICADO_COMPLETO | §2.7 |
| `integracion/ClienteIncideSec.java` | 130 | METODO | `peticion(String, Ambito)` (**F5**) | EXPLICADO_COMPLETO | §2.8 |
| `integracion/ClienteIncideSec.java` | 144 | METODO | `enviar(HttpRequest)` (**F5**) | EXPLICADO_COMPLETO (con H-DOC-F5F7-03) | §2.9 |
| `integracion/ClienteIncideSec.java` | 170 | METODO | `clavesDelEntorno(Map)` (**F5**) | EXPLICADO_COMPLETO | §2.10 |
| `integracion/ClienteIncideSec.java` | 182 | METODO | `accesoDelEntorno(Map)` (**F5**) | EXPLICADO_COMPLETO | §2.10 |
| `integracion/Integracion.java` | 36 | TIPO | `final class Integracion implements AutoCloseable` (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/10_INTEGRACION.md` §6.0 |
| `integracion/Integracion.java` | 43 | TIPO | `interface Paso` (**F5**) | EXPLICADO_COMPLETO | §6.1 |
| `integracion/Integracion.java` | 47 | TIPO | `enum Canal` (5 valores) (**F5**) | EXPLICADO_COMPLETO | §6.2 |
| `integracion/Integracion.java` | 109 | TIPO | `private interface Tarea` (**F5**) | EXPLICADO_COMPLETO | §6.3 |
| `integracion/Integracion.java` | 115 | TIPO | `static final class Fallo extends Exception` (**F5**) | EXPLICADO_COMPLETO | §6.4 |
| `integracion/Integracion.java` | 44 | METODO | `Paso.ejecutar()` abstracto (**F5**) | EXPLICADO_COMPLETO | §6.1 |
| `integracion/Integracion.java` | 111 | METODO | `Tarea.ejecutar()` abstracto (**F5**) | EXPLICADO_COMPLETO | §6.3 |
| `integracion/Integracion.java` | 119 | CONSTRUCTOR | `Fallo(String, Long)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §6.4 |
| `integracion/Integracion.java` | 63 | CONSTRUCTOR | `Integracion(ClienteIncideSec, ColaDurable, Outbox, PoliticasRemotas, Ordenes, Paso, long)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §6.5 |
| `integracion/Integracion.java` | 74 | METODO | `iniciar()` (**F5**) | EXPLICADO_COMPLETO | §6.6 |
| `integracion/Integracion.java` | 88 | METODO | `ciclo()` (**F5**; F6 añade ENTREGA) | EXPLICADO_COMPLETO | §6.7 |
| `integracion/Integracion.java` | 125 | METODO | `canal(Canal, Tarea)` (**F5**) | EXPLICADO_COMPLETO | §6.8 |
| `integracion/Integracion.java` | 151 | METODO | `fallo(Respuesta)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §6.9 |
| `integracion/Integracion.java` | 157 | METODO | `ordenes()` (**F5**) | EXPLICADO_COMPLETO | §6.10 |
| `integracion/Integracion.java` | 181 | METODO | `contenido()` (**F5**) | EXPLICADO_COMPLETO | §6.11 |
| `integracion/Integracion.java` | 203 | METODO | `contenidoDe(Map)` (**F5**) | EXPLICADO_COMPLETO | §6.12 |
| `integracion/Integracion.java` | 251 | METODO | `politicas()` (**F5**) | EXPLICADO_COMPLETO | §6.13 |
| `integracion/Integracion.java` | 281 | METODO | `ingesta()` (**F5**) | EXPLICADO_COMPLETO | §6.14 |
| `integracion/Integracion.java` | 290 | METODO | `enviarLote(List, boolean)` (**F5**) | EXPLICADO_COMPLETO | §6.14 |
| `integracion/Integracion.java` | 341 | METODO | `sha256(byte[])` (**F5**) | EXPLICADO_COMPLETO (trivial) | §6.15 |
| `integracion/Integracion.java` | 350 | METODO | `close()` (`@Override`) (**F5**) | EXPLICADO_COMPLETO | §6.15 |
| `integracion/Json.java` | 15 | TIPO | `final class Json` (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/10_INTEGRACION.md` §1.0 |
| `integracion/Json.java` | 23 | CONSTRUCTOR | `Json(String)` privado (**F5**) | EXPLICADO_COMPLETO (trivial) | §1.1 |
| `integracion/Json.java` | 28 | METODO | `leer(String)` (**F5**) | EXPLICADO_COMPLETO | §1.2 |
| `integracion/Json.java` | 39 | METODO | `valor(int)` (**F5**) | EXPLICADO_COMPLETO | §1.3 |
| `integracion/Json.java` | 58 | METODO | `objeto(int)` (**F5**) | EXPLICADO_COMPLETO | §1.4 |
| `integracion/Json.java` | 85 | METODO | `lista(int)` (**F5**) | EXPLICADO_COMPLETO | §1.5 |
| `integracion/Json.java` | 101 | METODO | `cadena()` (**F5**) | EXPLICADO_COMPLETO (con H-DOC-F5F7-04) | §1.6 |
| `integracion/Json.java` | 146 | METODO | `literal(String, Object)` (**F5**) | EXPLICADO_COMPLETO | §1.7 |
| `integracion/Json.java` | 154 | METODO | `numero()` (**F5**) | EXPLICADO_COMPLETO | §1.8 |
| `integracion/Json.java` | 167 | METODO | `blancos()` (**F5**) | EXPLICADO_COMPLETO (trivial) | §1.9 |
| `integracion/Json.java` | 173 | METODO | `consumir(char)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §1.9 |
| `integracion/Json.java` | 181 | METODO | `esperar(char)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §1.9 |
| `integracion/Json.java` | 190 | METODO | `escribir(Object)` público (**F5**) | EXPLICADO_COMPLETO | §1.10 |
| `integracion/Json.java` | 196 | METODO | `escribir(Object, StringBuilder)` privado (**F5**) | EXPLICADO_COMPLETO | §1.10 |
| `integracion/Json.java` | 235 | METODO | `cadena(String, StringBuilder)` (**F5**) | EXPLICADO_COMPLETO | §1.11 |
| `integracion/Json.java` | 261 | METODO | `objeto(Object, String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §1.12 |
| `integracion/Json.java` | 269 | METODO | `lista(Object, String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §1.12 |
| `integracion/Json.java` | 276 | METODO | `texto(Object, String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §1.12 |
| `integracion/Ordenes.java` | 39 | TIPO | `final class Ordenes` (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/10_INTEGRACION.md` §5.0 |
| `integracion/Ordenes.java` | 44 | TIPO | `record Resultado` (**F5**) | EXPLICADO_COMPLETO | §5.1 |
| `integracion/Ordenes.java` | 45 | METODO | `Resultado.comoJson()` (**F5**) | EXPLICADO_COMPLETO (trivial) | §5.1 |
| `integracion/Ordenes.java` | 54 | CONSTRUCTOR | `Ordenes(ColaDurable)` (**F5**) | EXPLICADO_COMPLETO | §5.2 |
| `integracion/Ordenes.java` | 70 | METODO | `tratar(Map)` (**F5**) | EXPLICADO_COMPLETO | §5.3 |
| `integracion/Ordenes.java` | 88 | METODO | `resolver(String, Map)` (**F5**) | EXPLICADO_COMPLETO | §5.4 |
| `integracion/Ordenes.java` | 129 | METODO | `fallida(String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §5.5 |
| `integracion/Ordenes.java` | 133 | METODO | `escribirDurable(Path, byte[])` (**F5**) | EXPLICADO_COMPLETO | §5.5 |
| `integracion/Outbox.java` | 44 | TIPO | `final class Outbox implements ColaDurable.ObservadorRechazos` (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/10_INTEGRACION.md` §3.0 |
| `integracion/Outbox.java` | 52 | TIPO | `record Pendiente` (**F5**) | EXPLICADO_COMPLETO | §3.1 |
| `integracion/Outbox.java` | 62 | CONSTRUCTOR | `Outbox(ColaDurable, String)` (**F5**) | EXPLICADO_COMPLETO | §3.2 |
| `integracion/Outbox.java` | 72 | METODO | `crear(Path)` (**F5**) | EXPLICADO_COMPLETO | §3.3 |
| `integracion/Outbox.java` | 91 | METODO | `rechazado(Sobre, String, String, String, Map)` (`@Override`) (**F5**) | EXPLICADO_COMPLETO | §3.4 |
| `integracion/Outbox.java` | 112 | METODO | `pendientes(int)` (**F5**; F6 añade ENTREGA) | EXPLICADO_COMPLETO | §3.5 |
| `integracion/Outbox.java` | 162 | METODO | `filtrado(Metadatos)` (**F5**) | EXPLICADO_COMPLETO | §3.6 |
| `integracion/Outbox.java` | 180 | METODO | `entrega(Metadatos)` (**F5/F6**) | EXPLICADO_COMPLETO | §3.7 |
| `integracion/Outbox.java` | 198 | METODO | `rechazo(Metadatos)` (**F5**) | EXPLICADO_COMPLETO | §3.8 |
| `integracion/Outbox.java` | 213 | METODO | `base(Metadatos, String, String, Instant)` (**F5**; F7 `resultado*`) | EXPLICADO_COMPLETO | §3.9 |
| `integracion/Outbox.java` | 234 | METODO | `motivo(Metadatos)` (**F5**) | EXPLICADO_COMPLETO | §3.10 |
| `integracion/Outbox.java` | 248 | METODO | `appendSi(StringBuilder, String, String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §3.11 |
| `integracion/Outbox.java` | 254 | METODO | `adjuntos(Metadatos)` (**F5**) | EXPLICADO_COMPLETO | §3.12 |
| `integracion/Outbox.java` | 273 | METODO | `instante(String, Instant)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §3.11 |
| `integracion/Outbox.java` | 284 | METODO | `confirmar(Pendiente)` (**F5**) | EXPLICADO_COMPLETO | §3.13 |
| `integracion/Outbox.java` | 294 | METODO | `descartar(Pendiente, String)` (**F5**) | EXPLICADO_COMPLETO | §3.13 |
| `integracion/Outbox.java` | 305 | METODO | `marcado(String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §3.14 |
| `integracion/Outbox.java` | 309 | METODO | `escribirDurable(Path, byte[])` (**F5**) | EXPLICADO_COMPLETO | §3.15 |
| `integracion/Outbox.java` | 327 | METODO | `listar(Path)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §3.16 |
| `integracion/Outbox.java` | 336 | METODO | `contar(Path)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §3.16 |
| `integracion/PoliticasRemotas.java` | 47 | TIPO | `final class PoliticasRemotas` (**nuevo, F5**) | EXPLICADO_COMPLETO | `ARCHIVOS/10_INTEGRACION.md` §4.0 |
| `integracion/PoliticasRemotas.java` | 59 | TIPO | `static final class Invalido extends Exception` (**F5**) | EXPLICADO_COMPLETO | §4.1 |
| `integracion/PoliticasRemotas.java` | 116 | TIPO | `record Resultado` (**F5**) | EXPLICADO_COMPLETO | §4.2 |
| `integracion/PoliticasRemotas.java` | 63 | CONSTRUCTOR | `Invalido(String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §4.1 |
| `integracion/PoliticasRemotas.java` | 117 | METODO | `Resultado.comoJson()` (**F5**) | EXPLICADO_COMPLETO (trivial) | §4.2 |
| `integracion/PoliticasRemotas.java` | 81 | CONSTRUCTOR | `PoliticasRemotas(Path, SistemaArchivos)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §4.3 |
| `integracion/PoliticasRemotas.java` | 86 | CONSTRUCTOR | `PoliticasRemotas(Path, SistemaArchivos, boolean)` (**F7**) | EXPLICADO_COMPLETO | §4.3 |
| `integracion/PoliticasRemotas.java` | 111 | METODO | `actual()` (**F5**) | EXPLICADO_COMPLETO (trivial) | §4.4 |
| `integracion/PoliticasRemotas.java` | 130 | METODO | `tratar(Map)` (**F5**) | EXPLICADO_COMPLETO | §4.5 |
| `integracion/PoliticasRemotas.java` | 150 | METODO | `aplicar(Map)` (**F5**) | EXPLICADO_COMPLETO | §4.6 |
| `integracion/PoliticasRemotas.java` | 189 | METODO | `construir(Map, boolean)` (**F5/F7**) | EXPLICADO_COMPLETO | §4.7 |
| `integracion/PoliticasRemotas.java` | 207 | METODO | `leerConfig(String)` (**F5**) | EXPLICADO_COMPLETO | §4.8 |
| `integracion/PoliticasRemotas.java` | 220 | METODO | `traducir(Map, int, Properties, boolean)` (**F5/F7**) | EXPLICADO_COMPLETO | §4.9 |
| `integracion/PoliticasRemotas.java` | 270 | METODO | `guardado(String)` (**F5**) | EXPLICADO_COMPLETO | §4.10 |
| `integracion/PoliticasRemotas.java` | 285 | METODO | `guardar(String, Resultado)` (**F5**) | EXPLICADO_COMPLETO | §4.10 |
| `integracion/PoliticasRemotas.java` | 290 | METODO | `escribirDurable(Path, byte[])` (**F5**) | EXPLICADO_COMPLETO | §4.11 |
| `integracion/PoliticasRemotas.java` | 304 | METODO | `crear(Path)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §4.11 |
| `integracion/PoliticasRemotas.java` | 317 | METODO | `listar(Path)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §4.11 |
| `integracion/PoliticasRemotas.java` | 325 | METODO | `sha256(String)` (**F5**) | EXPLICADO_COMPLETO (trivial) | §4.11 |
| `politicas/Politica.java` | 82 | METODO | `Regla.cumple(Analisis, Sobre, Map)` (**nuevo, F7**) | EXPLICADO_COMPLETO | `ARCHIVOS/09_POLITICAS.md` §4.1 |
| `politicas/Politica.java` | 171 | METODO | `cargar(Path, boolean)` (**nuevo, F7**) | EXPLICADO_COMPLETO | §4.2 |
| `politicas/Politica.java` | 198 | METODO | `desde(Properties, boolean)` (**nuevo, F7**) | EXPLICADO_COMPLETO | §4.3 |
| `politicas/Politica.java` | 257 | METODO | `evaluable(String)` (**nuevo, F5**) | EXPLICADO_COMPLETO (trivial) | §4.4 |
| `politicas/Politica.java` | 261 | METODO | `evaluable(String, boolean)` (**nuevo, F7**) | EXPLICADO_COMPLETO (trivial) | §4.4 |
| `politicas/Politica.java` | 336 | METODO | `evaluar(Analisis, Sobre, Map)` (**nuevo, F7**) | EXPLICADO_COMPLETO | §4.5 |
| `politicas/ClasificadorPoliticas.java` | 63 | CONSTRUCTOR | `ClasificadorPoliticas(Supplier, String, BiFunction)` (**nuevo, F5**) | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/09_POLITICAS.md` §4.6 |
| `politicas/ClasificadorPoliticas.java` | 68 | CONSTRUCTOR | `ClasificadorPoliticas(Supplier, String, BiFunction, Autenticador)` (**nuevo, F7**) | EXPLICADO_COMPLETO | §4.6 |
| `politicas/ClasificadorPoliticas.java` | 84 | METODO | `clasificar(Path, Sobre, String)` (`@Override`) (**nuevo, F7**) | EXPLICADO_COMPLETO | §4.7 |
| `politicas/ClasificadorPoliticas.java` | 137 | METODO | `politicaDe(Path, boolean)` (**nuevo, F7**) | EXPLICADO_COMPLETO (trivial) | §4.8 |
| `protocolo/LectorLineas.java` | 59 | METODO | `pendientes()` (**nuevo, F7**) | EXPLICADO_COMPLETO | `ARCHIVOS/13_TLS_Y_SESION_F7.md` §4 |
| `recepcion/Sobre.java` | 22 | CONSTRUCTOR | `Sobre(String, String, List)` (3 argumentos, **nuevo, F7**) | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/13_TLS_Y_SESION_F7.md` §5.3 |
| `red/ContextoTls.java` | 28 | TIPO | `final class ContextoTls` (**nuevo, F7**) | EXPLICADO_COMPLETO | `ARCHIVOS/13_TLS_Y_SESION_F7.md` §1.0 |
| `red/ContextoTls.java` | 32 | CONSTRUCTOR | `ContextoTls()` privado (**F7**) | EXPLICADO_COMPLETO (trivial) | §1.1 |
| `red/ContextoTls.java` | 35 | METODO | `cargar(Path, char[])` (**F7**) | EXPLICADO_COMPLETO | §1.2 |
| `red/ServidorSmtp.java` | 58 | CONSTRUCTOR | `ServidorSmtp(Configuracion, Aceptacion, SSLSocketFactory, boolean)` (**nuevo, F7**) | EXPLICADO_COMPLETO | `ARCHIVOS/13_TLS_Y_SESION_F7.md` §2.3 |
| `red/ServidorSmtp.java` | 166 | METODO | `pausa()` (**nuevo, revisión**) | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/02_RED.md` §1.5d |
| `sesion/SesionSmtp.java` | 67 | CONSTRUCTOR | `SesionSmtp(Socket, Configuracion, PoliticaDestinatarios, Aceptacion, String, SSLSocketFactory, boolean)` (**nuevo, F7**) | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/13_TLS_Y_SESION_F7.md` §3.3 |
| `sesion/SesionSmtp.java` | 328 | METODO | `starttls(Comando)` (**nuevo, F7**) | EXPLICADO_COMPLETO | §3.8 |
| `test/PruebasSmtp.java` | — | ARCHIVO | 13 métodos (ejecutor, `ejecutar`, aserciones y captura del registro); **14 desde F2** (constructor de `Omitida`) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/06_PRUEBAS.md` §2 |
| `test/ClientePrueba.java` | — | ARCHIVO | 8 métodos | EXPLICADO_COMPLETO (A–J común) | §2 |
| `test/PruebasUnitarias.java` | — | ARCHIVO | 4 métodos y 33 pruebas | EXPLICADO_COMPLETO (A–J común) | §2 y §3 |
| `test/PruebasIntegracion.java` | — | ARCHIVO | 10 métodos y 35 pruebas; **18 métodos y 37 pruebas desde F2** (`Captura.aceptar` eliminado; `Captura.abrir`, `Confirmacion.confirmar`, `confirmaCon` y 6 métodos de 2 `Borrador` anónimos) | EXPLICADO_COMPLETO (A–J común) | §2, §3 y §3b |
| `test/PruebasSmtpTest.java` | — | ARCHIVO | 1 método (`testSuiteCompletaF1`), nuevo el 2026-11-24 | EXPLICADO_COMPLETO (A–J común) | §1 y §2 |
| `test/PruebasCola.java` | — | ARCHIVO | 28 métodos y 29 pruebas (nuevo en F2; **F4:** `ejemplo` pasa `Map.of()` como atributos) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/06_PRUEBAS.md` §2 y `13_IMPLEMENTACION_F2_COLA_DURABLE.md` §14 |
| `test/PruebasAbuso.java` | — | ARCHIVO | 8 métodos y 12 pruebas (**nuevo, F3**) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/06_PRUEBAS.md` §2 y `14_IMPLEMENTACION_F3_ABUSO.md` §5 |
| `test/PruebasPoliticas.java` | — | ARCHIVO | 11 métodos y 21 pruebas (**nuevo, F4**); **13 métodos y 28 pruebas desde la revisión `356406a`** (`parteNombrada`, `registrarRevision` y 7 `REV-*`; F5 hace `CABECERAS_OK` de paquete y cambia el caso de 70 a 520 atributos) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/06_PRUEBAS.md` §2, `15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md` §10 y `ARCHIVOS/14_PRUEBAS_F5_F7.md` §1 |
| `test/PruebasF5.java` | — | ARCHIVO | 15 métodos (10 de la clase + 5 de `Simulado`), tipos `Peticion` y `Simulado`, 16 pruebas (**nuevo, F5**) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/14_PRUEBAS_F5_F7.md` §2 |
| `test/PruebasF6.java` | — | ARCHIVO | 14 métodos (8 de la clase + 6 de la anónima `PruebasF6$1`), 9 pruebas (**nuevo, F6**) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/14_PRUEBAS_F5_F7.md` §3 |
| `test/PruebasF7.java` | — | ARCHIVO | 15 métodos, 14 pruebas (**nuevo, F7**) | EXPLICADO_COMPLETO (A–J común) | `ARCHIVOS/14_PRUEBAS_F5_F7.md` §4 |
| `test/PruebasSmtp.java`, `PruebasCola.java` | — | ARCHIVO | `PruebasSmtp.main` registra `PruebasF5`, `PruebasF6` y `PruebasF7` (sin métodos nuevos); `PruebasCola` cambia el caso «estado inventado» (sin métodos nuevos) | EXPLICADO_COMPLETO | `ARCHIVOS/14_PRUEBAS_F5_F7.md` (cabecera) |
| `smtp/scripts/` | — | GUIONES | `validar-f5-f7-ubuntu.sh`, `escenarios_f5_f7.py`, `backend_simulado_f5.py`, `zona-laboratorio.txt`, `politica-f7.properties` (**nuevos, F7**) | EXPLICADO_COMPLETO (línea a línea) | `ARCHIVOS/15_GUIONES_F5_F7.md` |

**Elementos existentes MODIFICADOS por la revisión, F5, F6 y F7** (sus filas de arriba conservan el estado; el cambio está explicado en la sección indicada):

| Elemento | Commit | Cambio | Documento |
|---|---|---|---|
| `AnalizadorMensaje.separar` | `356406a` | sigue leyendo tras una cabecera malformada (NUEVO-01) | `ARCHIVOS/08_ANALISIS.md` §3.8 |
| `AnalizadorMensaje.parte` | `356406a` | cabeceras MIME repetidas, `message/rfc822` por dentro | §3.10 |
| `AnalizadorMensaje.hoja` | `356406a` | extensión revisada siempre (NUEVO-02) | §3.13 |
| `AnalizadorMensaje.revisarExtensiones` | `356406a` | punto final y flujo NTFS (H-F4-04) | §3.14 |
| `AnalizadorMensaje.nombreArchivo(Map, Map)`, `parametros(String)` | `356406a` | delegan en las versiones nuevas | §3.15, §3.19 |
| `AnalizadorMensaje.Acumulado`, `partesMultipart`, `decodificar` | `fc258fb` | visibilidad de paquete | §3.3, §3.11, §3.20 |
| `Politica.Decision.comoAtributos` | `356406a` | 20 códigos + `decision.coincidentes.total` (H-F4-07) | `ARCHIVOS/09_POLITICAS.md` §2.2.2 |
| `Politica.Regla.cumple(2)`, `cargar(1)`, `desde(1)`, `evaluar(2)`, `lista` | `a3fcdb7` | delegan / valores `spf,dkim,dmarc` | §2.1.2, §2.4, §2.5, §2.9, §2.11 |
| `ClasificadorPoliticas` (constructor de 2, `clasificar(2)`, `politicaDe(1)`) | `356406a`, `fc258fb`, `a3fcdb7` | suelo, proveedor y origen, autenticación; delegan | §3.2–§3.4 |
| `EstadoMensaje` | `fc258fb` | 8 valores | `ARCHIVOS/07_COLA.md` §2 y §7.1 |
| `Metadatos` (compacto, `serializar`, `leer`) | `fc258fb` | 256 KiB, 512 atributos, 5 espacios, `entrega.<n>.estado` | §4.1–§4.3 |
| `ColaDurable.recuperar`, `abrir(Sobre…)`, `BorradorDurable.confirmar`, `deshacer` | `356406a`, `fc258fb`, `a3fcdb7` | NUEVO-05/06/07, observador, IP, `autenticacion.tls` | §5.6, §5.14, §6.3, §6.4 |
| `ServidorSmtp` (constructor de 2, `aceptarConexiones`, `atender`) | `356406a`, `a3fcdb7` | delega; pausa; sin IP en el registro; TLS a la sesión | `ARCHIVOS/02_RED.md` §1.1, §1.3, §1.4 |
| `SesionSmtp` (constructor de 5, `atender`, `procesar`, `saludar`, `mail`, `data`) | `a3fcdb7` | STARTTLS, 530, `Sobre.tls` | `ARCHIVOS/04_SESION.md` §2.2–§2.8 y `13_TLS_Y_SESION_F7.md` §3 |
| `Sobre` (record y compacto) | `a3fcdb7` | componente `tls` | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` §3 y `13_TLS_Y_SESION_F7.md` §5 |
| `Principal.main` | `356406a`…`a3fcdb7` | reescrito; política inválida sale con 3 | `ARCHIVOS/01_ARRANQUE.md` §2.2 y §4.2 |

**Recuento de `main`:**
- 19 filas de tipo;
- 50 filas de método o constructor: 4 + 2 + 10 + 7 + 1 + 2 + 0 + 13 + 4 + 1 + 1 + 5 (desde el 2026-11-24; antes 45).

**Recuento de `main` desde F2 (`730c414`):** 31 filas de tipo y 112 filas de método o constructor sin `ELIMINADO` (contadas en la tabla de arriba el 2026-11-25), más 3 filas `ELIMINADO` (`Resultado`, `aceptar` y `tiene8Bits`). Desglose en §1.

**Recuento de `main` desde F4 (`c7b27fc`):** 45 filas de tipo y 175 filas de método o constructor (24 `CONSTRUCTOR` y 151 `METODO`) sin `ELIMINADO`, contadas con `awk` sobre la tabla de arriba el 2026-11-25 y coincidentes con `javap -p`; las 3 filas `ELIMINADO` siguen igual. F3 y F4 no eliminan ningún elemento; cambian de firma `ServidorSmtp.rechazar` (F3) y el constructor privado de `ColaDurable` (F4), anotados con «antes» en su fila.

**Recuento de `main` desde F7 (`a3fcdb7`):** **88 filas de tipo** y **394 filas de método o constructor** (51 `CONSTRUCTOR` y 343 `METODO`) sin `ELIMINADO`, contadas con `awk` sobre la tabla de arriba el 2026-11-25 y coincidentes con `javap -p` (ver §1, «Totales desde F7»). La revisión, F5, F6 y F7 añaden 43 tipos y 219 métodos/constructores y **no eliminan** ninguno.

## 3. Registro de cambios

| Fecha | Cambio |
|---|---|
| 2026-11-20 | Creación con la implementación F1 (sin confirmar en Git): 12 archivos, 18 tipos y 45 métodos `EXPLICADO_COMPLETO` |
| 2026-11-24 | `6a1b793` (H-F1-01, 03, 05, 06 y 07): 1 tipo y 5 métodos nuevos (`Espera`, `Espera.fijar`, constructor de 3 parámetros, `tiene8Bits`, `buzonCanonico` y `clave`); 7 modificados (`Configuracion`, `llenar`, `atender`, `rcpt`, `data`, `LectorDatos.leer` y el constructor de `PoliticaDestinatarios`); `PruebasSmtpTest` nuevo; 68 pruebas. Líneas reverificadas en los archivos modificados |
| 2026-11-25 | `730c414` (F2, cola durable): 5 archivos nuevos en `cola/` (9 tipos y 48 métodos); en `Aceptacion`, 4 tipos y 8 métodos nuevos, y `Resultado` y `aceptar` **ELIMINADOS**; en `LectorDatos`, 3 métodos nuevos (`leer` de 3 parámetros, `octetoInvalido` y `digest`) y `tiene8Bits` **ELIMINADO**; en `Configuracion`, 4 nuevos (constructor de 9 argumentos, `conCola`, `largo` y `ruta`); en `SesionSmtp`, `rechazo` nuevo y `confiar` con firma nueva; modificados `Configuracion` (compacto), `desdeArgumentos`, `Principal.main`, `atender`, `data`, `LectorDatos.leer(LectorLineas, int)` y `sha256`. `PruebasCola` nuevo; 99 pruebas (98 ejecutadas y correctas en Windows, 1 OMITIDA). Totales: 17 archivos, 31 tipos y 112 métodos. Recuento a mano sobre `git show 730c414`; `javap` **POR_VERIFICAR** |
| 2026-11-25 | `2081c45` (F3, controles de abuso): en `ServidorSmtp`, 4 métodos nuevos (`entrarIp`, `salirIp`, `conexionesDe`, `direccionesActivas`), `rechazar` con firma nueva y `aceptarConexiones` y `atender` modificados; en `SesionSmtp`, `atender`, `mail` y `data` modificados; en `Configuracion`, `conLimitesAbuso` nuevo y el compacto, el de 9 argumentos, `conCola` y `desdeArgumentos` modificados. `PruebasAbuso` nuevo; 111 pruebas (110 correctas en Windows, 1 OMITIDA). Totales: 17 archivos, 31 tipos y 117 métodos |
| 2026-11-25 | `c7b27fc` (F4, análisis y políticas): 6 archivos nuevos en `analisis/` y `politicas/` (12 tipos y 55 métodos); en `ColaDurable`, 2 tipos y 3 métodos nuevos (`Clasificacion` y su compacto, `Clasificador.clasificar` y `abrir` de 4 parámetros), constructor privado con firma nueva y `abrir` de 3 parámetros y `confirmar` modificados; `EstadoMensaje` con 3 valores; `Metadatos` con `atributos` (compacto, `serializar` y `leer` modificados); `Configuracion` con `politicas`; `Principal.main` modificado. `PruebasPoliticas` nuevo; 132 pruebas (131 correctas en Windows, 1 OMITIDA). Totales: 23 archivos, 45 tipos y 175 métodos, **verificados con `javap -p`**; el recuento de F2 queda reverificado. Líneas de los archivos modificados actualizadas a `c7b27fc` |
| 2026-11-25 | Revisión `356406a`, F5 `fc258fb`, F6 `7baa204` y F7 `a3fcdb7` (documentación A–J escrita sobre `a3fcdb7`): 16 archivos nuevos de `main` (42 tipos y 186 métodos) y, en archivos existentes, 1 tipo y 33 métodos nuevos (`ColaDurable.ObservadorRechazos` y los listados en §1); modificados `separar`, `parte`, `hoja`, `revisarExtensiones`, `comoAtributos`, `clasificar(2)`, `recuperar`, `abrir(Sobre…)`, `confirmar`, `deshacer`, `aceptarConexiones`, `atender` (red y sesión), `procesar`, `saludar`, `mail`, `data`, `Sobre`, `Metadatos`, `EstadoMensaje` y `Principal.main` (tabla «Elementos existentes modificados»). `PruebasF5`, `PruebasF6`, `PruebasF7` nuevos y `PruebasPoliticas.registrarRevision`; 178 pruebas (177 correctas en Windows según el coordinador, 1 OMITIDA). 5 guiones nuevos. Totales: 39 archivos, 88 tipos y 394 métodos, **verificados con `javap -p`**. Ningún elemento eliminado. Hallazgos nuevos H-DOC-F5F7-01 a 14 en `04_PROTOCOLOS_Y_SEGURIDAD.md` §6 |
