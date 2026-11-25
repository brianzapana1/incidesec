# 06_RIESGOS — Índice de métodos y cobertura documental

> Creado el 2026-11-25 sobre `main` en `356406a`.
>
> **Criterio:** `EXPLICADO_COMPLETO` significa que el elemento tiene una sección con la plantilla A–J. Los triviales tienen un A–J condensado, y cada uno tiene su fila. Criterio de recuento: `01_INVENTARIO_Y_RESPONSABILIDADES.md` §1.

## 0. Cómo se verificó el inventario

1. **Fechas:** las 11 clases de `backend/target/classes/com/incidesec/backend/riesgos/**` tienen fecha 2026-11-17 20:48; las 4 fuentes, entre 2026-11-08 18:59 y 19:27. El último commit que toca el paquete es `4a21a7e` (2026-11-08 19:46). Como las clases son **más recientes** que las fuentes, `javap` es una fuente válida.
2. **`javap -p`** (`C:\Program Files\Java\jdk-21\bin\javap.exe`) sobre los 11 `.class`: `RiesgoRepositorio`, `RiesgoRepositorio$ModeloFila`, `RiesgoService`, `RiesgoController`, `RiesgoDtos` y `RiesgoDtos$EvaluarRequest`, `$ModeloResponse`, `$CeldaResponse`, `$MatrizResponse`, `$EvaluacionResponse` y `$IncidenteRiesgoResumen`.
3. **Comparación** nombre a nombre con el código fuente (`cat -n`). Diferencias esperadas, **no** contadas como explícitas:
   - 7 constructores canónicos, 45 accesores y 21 `toString`/`hashCode`/`equals` implícitos de los records;
   - 8 lambdas sintéticas: `RiesgoRepositorio.lambda$static$0`, `lambda$modeloVigente$1`, `lambda$celdas$2`, `lambda$celda$3` y `lambda$porNivel$4`; `RiesgoService.lambda$evaluar$0`, `lambda$vigente$1` y `lambda$modeloVigenteDe$2`;
   - los bloques `static {}` de `RiesgoRepositorio` y `RiesgoService`.
4. **Resultado:** ningún método explícito de `javap` falta en este índice, y ninguna fila del índice falta en `javap`.

## 1. Totales

| Medida | Total | Explicado completo | Cobertura documental |
|---|---:|---:|---:|
| Archivos de producción (Java) | 4 | 4 | 100 % |
| Tipos (clases y records) | 11 | 11 | 100 % |
| Métodos y constructores explícitos | 36 | 36 | 100 % |
| Lambdas sintéticas (explicadas dentro de su método) | 8 | 8 | 100 % |
| Tablas de V1 del módulo | 3 (+ 1 columna ajena) | 3 | 100 % |
| Scripts `backend/sql/riesgos/` | 7 (R01–R06 y README) | 7 | 100 % |
| Archivos de frontend del módulo | 9 (+ ruta, navegación y panel) | 9 | 100 % |
| Archivos de prueba | 4 | 4 | 100 % |
| Casos de prueba | 51 (13 + 19 + 5 + 14) | 51 (descritos uno por uno) | 100 % |
| Flujos de punta a punta | 11 (R-00 a R-10) | 11 | 100 % |

**Fórmula:** cobertura = elementos completamente documentados / elementos totales × 100 = 36 / 36 × 100 = **100 %** de métodos y constructores.

**Lo que esta cifra NO significa:**
- **No** es cobertura de pruebas: no se midió con ninguna herramienta.
- **No** certifica una ejecución: las pruebas no se ejecutaron en esta tarea.
- **Exactitud técnica:** los puntos no comprobables están marcados `POR_VERIFICAR`:
  - el orden observable entre `@Valid` (`400`) y `@PreAuthorize` (`403`) (`03_FLUJOS_COMPLETOS.md` R-00);
  - el efecto de `readOnly = true` con `JdbcTemplate` (`ARCHIVOS/02` §2);
  - si Jackson ignora o rechaza propiedades desconocidas en `EvaluarRequest` (`ARCHIVOS/03` §5);
  - la versión del *driver* de PostgreSQL (`ARCHIVOS/01` §2);
  - si evaluar incidentes cerrados es aceptable según los requisitos (H-RIE-10);
  - el comportamiento real de R01–R06 contra PostgreSQL (H-RIE-11) y de un `UPDATE` sobre celdas referenciadas (H-RIE-09, PLAUSIBLE).

## 2. Tipos (11)

| # | Tipo | Archivo | Línea | Estado | Documento |
|---:|---|---|---:|---|---|
| 1 | `class RiesgoRepositorio` (`@Repository`, con `static {}`) | `repositorio/RiesgoRepositorio.java` | 23 | EXPLICADO_COMPLETO | `ARCHIVOS/01_REPOSITORIO.md` §0 |
| 2 | `record RiesgoRepositorio.ModeloFila` | ídem | 26 | EXPLICADO_COMPLETO | `ARCHIVOS/01` §0.3 |
| 3 | `class RiesgoService` (`@Service`, con `static {}`) | `servicio/RiesgoService.java` | 33 | EXPLICADO_COMPLETO | `ARCHIVOS/02_SERVICIO.md` §0 |
| 4 | `class RiesgoController` (`@RestController`) | `web/RiesgoController.java` | 30 | EXPLICADO_COMPLETO | `ARCHIVOS/03_CONTROLADOR.md` §0 |
| 5 | `final class RiesgoDtos` | `web/dto/RiesgoDtos.java` | 16 | EXPLICADO_COMPLETO | `ARCHIVOS/04_DTOS.md` §1 |
| 6 | `record RiesgoDtos.EvaluarRequest` | ídem | 21 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §2 |
| 7 | `record RiesgoDtos.ModeloResponse` | ídem | 27 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §3 |
| 8 | `record RiesgoDtos.CeldaResponse` | ídem | 31 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §4 |
| 9 | `record RiesgoDtos.MatrizResponse` | ídem | 34 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §5 |
| 10 | `record RiesgoDtos.EvaluacionResponse` | ídem | 37 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §6 |
| 11 | `record RiesgoDtos.IncidenteRiesgoResumen` | ídem | 41 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §7 |

## 3. Métodos y constructores (36)

### 3.1 `RiesgoRepositorio` (15)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 1 | 44 | CONSTRUCTOR | `RiesgoRepositorio(JdbcTemplate)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/01` §1 |
| 2 | 48 | METODO | `private static instante(ResultSet, String)` | EXPLICADO_COMPLETO | §2 |
| 3 | 53 | METODO | `modeloVigente(UUID)` | EXPLICADO_COMPLETO | §3 |
| 4 | 64 | METODO | `celdas(UUID)` | EXPLICADO_COMPLETO | §4 |
| 5 | 71 | METODO | `celda(UUID, int, int)` | EXPLICADO_COMPLETO | §5 |
| 6 | 75 | METODO | `incidenteExiste(UUID, UUID)` | EXPLICADO_COMPLETO | §6 |
| 7 | 82 | METODO | `bloquearIncidente(UUID, UUID)` | EXPLICADO_COMPLETO | §7 |
| 8 | 87 | METODO | `contarModelosVigentes(UUID)` | EXPLICADO_COMPLETO | §8 |
| 9 | 91 | METODO | `insertar(UUID, UUID, UUID, UUID, int, int, int, String, String)` | EXPLICADO_COMPLETO | §9 |
| 10 | 100 | METODO | `porId(UUID, UUID)` | EXPLICADO_COMPLETO | §10 |
| 11 | 104 | METODO | `vigenteDe(UUID, UUID)` | EXPLICADO_COMPLETO | §11 |
| 12 | 109 | METODO | `historial(UUID, UUID, int, long)` | EXPLICADO_COMPLETO | §12 |
| 13 | 114 | METODO | `contarHistorial(UUID, UUID)` | EXPLICADO_COMPLETO | §13 |
| 14 | 127 | METODO | `porNivel(UUID, String, int, long)` | EXPLICADO_COMPLETO | §14 |
| 15 | 136 | METODO | `contarPorNivel(UUID, String)` | EXPLICADO_COMPLETO | §15 |

Lambdas: `lambda$static$0` (`EVAL`, §0.2), `lambda$modeloVigente$1` (§3), `lambda$celdas$2` (§4), `lambda$celda$3` (§5) y `lambda$porNivel$4` (§14). `static {}`: §0.3.

### 3.2 `RiesgoService` (13)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 16 | 44 | CONSTRUCTOR | `RiesgoService(RiesgoRepositorio, AuditoriaService)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/02` §1 |
| 17 | 50 | METODO | `modeloVigente(UsuarioAutenticado)` | EXPLICADO_COMPLETO | §2 |
| 18 | 56 | METODO | `matriz(UsuarioAutenticado)` | EXPLICADO_COMPLETO | §3 |
| 19 | 62 | METODO | `evaluar(UsuarioAutenticado, UUID, EvaluarRequest)` | EXPLICADO_COMPLETO | §4 |
| 20 | 83 | METODO | `vigente(UsuarioAutenticado, UUID)` | EXPLICADO_COMPLETO | §5 |
| 21 | 90 | METODO | `historial(UsuarioAutenticado, UUID, Integer, Integer)` | EXPLICADO_COMPLETO | §6 |
| 22 | 99 | METODO | `porNivel(UsuarioAutenticado, String, Integer, Integer)` | EXPLICADO_COMPLETO | §7 |
| 23 | 108 | METODO | `private exigirIncidente(UsuarioAutenticado, UUID)` | EXPLICADO_COMPLETO | §8 |
| 24 | 112 | METODO | `private modeloVigenteDe(UUID)` | EXPLICADO_COMPLETO | §9 |
| 25 | 120 | METODO | `private celdasCompletas(ModeloFila)` | EXPLICADO_COMPLETO | §10 |
| 26 | 126 | METODO | `private static modeloIncompleto()` | EXPLICADO_COMPLETO (trivial) | §11 |
| 27 | 130 | METODO | `private static aModelo(ModeloFila)` | EXPLICADO_COMPLETO | §12 |
| 28 | 135 | METODO | `private static pagina(Integer, Integer)` | EXPLICADO_COMPLETO | §13 |

Lambdas: `lambda$evaluar$0` (§4), `lambda$vigente$1` (§5) y `lambda$modeloVigenteDe$2` (§9). `static {}`: §0.2.

### 3.3 `RiesgoController` (7)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 29 | 34 | CONSTRUCTOR | `RiesgoController(RiesgoService)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/03` §1 |
| 30 | 40 | METODO | `modelo(...)`: `GET /modelo` | EXPLICADO_COMPLETO | §2 |
| 31 | 46 | METODO | `matriz(...)`: `GET /matriz` | EXPLICADO_COMPLETO | §3 |
| 32 | 53 | METODO | `porNivel(...)`: `GET /incidentes` | EXPLICADO_COMPLETO | §4 |
| 33 | 62 | METODO | `evaluar(...)`: `POST /incidentes/{id}/evaluaciones` | EXPLICADO_COMPLETO | §5 |
| 34 | 69 | METODO | `vigente(...)`: `GET /incidentes/{id}/evaluacion-vigente` | EXPLICADO_COMPLETO | §6 |
| 35 | 75 | METODO | `historial(...)`: `GET /incidentes/{id}/evaluaciones` | EXPLICADO_COMPLETO | §7 |

### 3.4 `RiesgoDtos` (1)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 36 | 18 | CONSTRUCTOR | `private RiesgoDtos()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/04` §1 |

### 3.5 Records (0 explícitos)

Los 7 records solo tienen miembros implícitos (`ARCHIVOS/01` §0.3 y `ARCHIVOS/04` §0.2). No cuentan.

**Recuento:** 15 + 13 + 7 + 1 = **36**. Coincide con `javap -p`, una vez quitados los miembros implícitos de los records, las 8 lambdas y los 2 bloques `static {}`.

## 4. SQL, frontend y pruebas

| Elemento | Estado | Documento |
|---|---|---|
| `modelos_riesgo`, `matriz_riesgo_celdas`, `evaluaciones_riesgo` (columnas, 4 FK de evaluaciones, `CHECK`, índices, trigger) y la columna `modelo_riesgo_predeterminado_id` | EXPLICADO_COMPLETO | `ARCHIVOS/05` §1 a §4 |
| R01 a R06 y `README.md` | EXPLICADO_COMPLETO | `ARCHIVOS/05` §5 |
| 9 archivos de `features/riesgos` (funciones, *hooks*, componentes y funciones internas: `inc`, `sinNul`, `escala`, `aTexto`, `retry`, `celda`, `opcion`, `enviar`, `selector`, `cambiar`, `bloque`) | EXPLICADO_COMPLETO | `ARCHIVOS/06` §1 a §8 |
| Ruta, navegación, panel en el detalle e integración con la IA | EXPLICADO_COMPLETO | `ARCHIVOS/06` §0 |
| `RiesgoServiceTest` (13), `RiesgosIT` (19), `RbacModulosNuevosIT` (5), `riesgos.test.tsx` (14) y Postman `8d` (18 peticiones) | EXPLICADO_COMPLETO | `ARCHIVOS/07` §1 a §5 |

## 5. Registro de cambios

| Fecha | Cambio |
|---|---|
| 2026-11-25 | Creación del bloque completo: 4 archivos, 11 tipos y 36 métodos `EXPLICADO_COMPLETO`, verificados con `javap -p`; tablas de V1, R01–R06, frontend y 51 casos de prueba descritos (no ejecutados); 11 flujos; H-04 reverificado (H-RIE-03) y H-RIE-01 a H-RIE-13 sin corregir. Sin cambios de código |

## 6. Cierre para la defensa

**Explicación oral (~1 minuto).** «Este índice demuestra que no se dejó nada sin explicar: 4 archivos, 11 tipos y 36 métodos y constructores escritos, contrastados con lo que el compilador realmente generó, usando `javap` sobre clases más recientes que el código. Lo que el compilador añade por su cuenta, como los accesores de los records o las lambdas, se explica dentro del método que lo contiene pero no se cuenta. Cien por ciento aquí es cobertura de documentación, no de pruebas.»

**Preguntas difíciles.**
1. *¿Cómo sabes que `javap` describe el código actual?* Las clases son del 2026-11-17 y las fuentes no cambian desde el 2026-11-08.
2. *¿Por qué 51 casos y no 50?* 13 + 19 + 5 + 14; de los 5 de `RbacModulosNuevosIT`, solo 3 tocan riesgos, pero se describen todos.
3. *¿El 100 % significa que todo está probado?* No: hay huecos (H-RIE-13).

**Errores conceptuales a evitar.**
- Confundir cobertura documental con cobertura de pruebas.
- Contar las lambdas sintéticas como métodos.
