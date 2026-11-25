# 06_RIESGOS — Inventario y responsabilidades

> Verificado el 2026-11-25 con el código fuente de `main` (`356406a`) y con `javap -p` sobre `backend/target/classes` (clases del 2026-11-17 20:48, más recientes que las fuentes, cuya última modificación es del 2026-11-08 19:27; último commit del paquete: `4a21a7e`). Líneas contadas con `wc -l` y `cat -n`.

## 1. Archivos de producción (4 archivos, 406 líneas)

| # | Archivo (`backend/src/main/java/com/incidesec/backend/riesgos/`) | Líneas | Tipos | Métodos y constructores explícitos | Capa | Responsabilidad | Documento |
|---|---|---:|---|---:|---|---|---|
| 1 | `repositorio/RiesgoRepositorio.java` | 139 | clase `@Repository` y record `ModeloFila` | 15 | repositorio | SQL a mano con `JdbcTemplate` sobre `modelos_riesgo`, `matriz_riesgo_celdas` y `evaluaciones_riesgo`; lectura y bloqueo de `incidentes` | `ARCHIVOS/01_REPOSITORIO.md` |
| 2 | `servicio/RiesgoService.java` | 144 | clase `@Service` | 13 | servicio | Reglas: modelo único vigente, 25 celdas, P × I, nivel de la celda, aislamiento, paginación, auditoría atómica | `ARCHIVOS/02_SERVICIO.md` |
| 3 | `web/RiesgoController.java` | 79 | clase `@RestController` | 7 | web | 6 endpoints `/api/riesgos`, `@PreAuthorize` y `@Valid` | `ARCHIVOS/03_CONTROLADOR.md` |
| 4 | `web/dto/RiesgoDtos.java` | 44 | clase contenedora `final` y 6 records | 1 | web/dto | Contrato JSON con Bean Validation | `ARCHIVOS/04_DTOS.md` |
| | **Total** | **406** | **11 tipos** | **36** | | | |

**Criterio de recuento** (el mismo que `../08_AGENTES/01_INVENTARIO_Y_RESPONSABILIDADES.md` y `../02_ORGANIZACIONES/01_INVENTARIO_Y_RESPONSABILIDADES.md`):
- **cuentan** los constructores y métodos escritos en el código (públicos y privados, estáticos o no);
- **no cuentan**, pero se explican dentro del método o tipo que los contiene:
  - los **miembros implícitos** de los 7 records: 7 constructores canónicos, 45 accesores (7 de `ModeloFila` y 38 de los DTO) y 21 métodos `toString`, `hashCode` y `equals`;
  - las **8 lambdas sintéticas**: `lambda$static$0`, `lambda$modeloVigente$1`, `lambda$celdas$2`, `lambda$celda$3` y `lambda$porNivel$4` en el repositorio; `lambda$evaluar$0`, `lambda$vigente$1` y `lambda$modeloVigenteDe$2` en el servicio;
  - los 2 inicializadores **`static {}`** (repositorio: `EVAL`; servicio: `NIVELES` y `JSON`).

**11 tipos:**
1. `RiesgoRepositorio`;
2. `RiesgoRepositorio.ModeloFila`;
3. `RiesgoService`;
4. `RiesgoController`;
5. `RiesgoDtos`;
6. `RiesgoDtos.EvaluarRequest`;
7. `RiesgoDtos.ModeloResponse`;
8. `RiesgoDtos.CeldaResponse`;
9. `RiesgoDtos.MatrizResponse`;
10. `RiesgoDtos.EvaluacionResponse`;
11. `RiesgoDtos.IncidenteRiesgoResumen`.

## 2. Responsabilidades por capa

| Capa | Hace | No hace |
|---|---|---|
| `RiesgoController` | Rutas, permisos, `@Valid`, principal de la sesión, `201` del `POST` | Lógica de negocio, SQL |
| `RiesgoService` | Validación del recorte, bloqueo del incidente, modelo único, celdas, P × I, auditoría, paginación | Calcular el nivel; leer `organizacionId` del cliente |
| `RiesgoRepositorio` | Todo el SQL; mapeo de filas | Reglas de negocio (salvo el orden que define «vigente») |
| `RiesgoDtos` | Contrato JSON y restricciones declarativas | Ejecutar lógica |
| PostgreSQL | FK compuestas, FK de cinco columnas a la celda, `CHECK`, índice parcial, trigger del historial | Garantizar 25 celdas ni la monotonía |

## 3. Tablas

| Tabla (V1) | Líneas | Operaciones del módulo | Documento |
|---|---|---|---|
| `modelos_riesgo` | 248–265 | `SELECT` (vigente y conteo) | `ARCHIVOS/05_SQL_TABLAS_Y_SCRIPTS.md` §1 |
| `matriz_riesgo_celdas` | 267–280 | `SELECT` | §2 |
| `evaluaciones_riesgo` | 282–306 (+ trigger 381–383) | `INSERT`, `SELECT` | §3 |
| `incidentes` | (módulo `incidentes`) | `SELECT`, `SELECT … FOR UPDATE` | §0 de `ARCHIVOS/01` |
| `eventos_auditoria` | (módulo `seguridad`) | `INSERT` vía `AuditoriaService` | `../01_SEGURIDAD/ARCHIVOS/10_ERRORES_Y_AUDITORIA.md` |
| `configuracion_organizacion.modelo_riesgo_predeterminado_id` | 968, 983–984 | Ninguna | §4 (H-RIE-07) |

## 4. Permisos

| Permiso (`seguridad/Permisos.java`) | Descripción del catálogo (líneas 91–92) | Endpoints |
|---|---|---|
| `RIESGOS_LEER` | «Consultar modelo, matriz y evaluaciones de riesgo» | `GET /modelo`, `/matriz`, `/incidentes` (con `INCIDENTES_LEER`), `…/evaluacion-vigente`, `…/evaluaciones` |
| `RIESGOS_EVALUAR` | «Registrar evaluaciones de riesgo de incidentes» | `POST …/evaluaciones` |
| `INCIDENTES_LEER` (módulo `incidentes`) | — | Además, en `GET /incidentes` (D35) |

El *bootstrap* asigna los dos al rol `ADMIN` (D34); según `docs/estado/ESTADO_ACTUAL.md` (línea 1085) ya están concedidos a los ADMIN de las organizaciones A y B de laboratorio.

## 5. SQL fuera de la aplicación

`backend/sql/riesgos/`: `README.md` (45 líneas), R01 (81), R02 (51), R03 (38), R04 (35), R05 (25) y R06 (26). Preparados, **no ejecutados** (`ARCHIVOS/05_SQL_TABLAS_Y_SCRIPTS.md` §5).

## 6. Frontend

`frontend/src/features/riesgos/`: 9 archivos de producción (`api/riesgosApi.ts` 16, `types.ts` 67, `schemas/riesgoSchema.ts` 12, `utils/riesgo.ts` 35, `hooks/useRiesgos.ts` 45, `components/NivelBadge.tsx` 22, `components/MatrizRiesgo.tsx` 44, `components/RiesgoPanel.tsx` 153, `pages/RiesgosPage.tsx` 163; total 557 líneas) y 1 de prueba (`riesgos.test.tsx`, 232). Detalle: `ARCHIVOS/06_FRONTEND.md`.

## 7. Pruebas

| Archivo | Casos | Documento |
|---|---:|---|
| `RiesgoServiceTest` | 13 | `ARCHIVOS/07_PRUEBAS.md` §1 |
| `RiesgosIT` | 19 | §2 |
| `RbacModulosNuevosIT` | 5 (3 de riesgos) | §3 |
| `riesgos.test.tsx` | 11 declaraciones, 14 casos | §4 |

Ninguna se ejecutó en esta tarea.

## 8. Cierre para la defensa

**Explicación oral (~1 minuto).** «El paquete `riesgos` tiene cuatro archivos y 406 líneas: un repositorio con todo el SQL, un servicio con las reglas, un controlador con seis endpoints y un archivo de DTO. Hay once tipos y treinta y seis métodos y constructores escritos, contrastados con `javap`. Usa tres tablas propias de V1 y lee la de incidentes. Los permisos son dos, leer y evaluar. Los scripts para cargar el modelo existen, pero no se ejecutaron, y el frontend tiene una pantalla y un panel en el detalle del incidente.»

**Preguntas difíciles.**
1. *¿Por qué 11 tipos si hay 4 archivos?* Por los records anidados: 1 en el repositorio y 6 en `RiesgoDtos`.
2. *¿Por qué no se cuentan los accesores?* Los genera el compilador; contarlos inflaría la cifra.
3. *¿El módulo tiene entidades JPA?* No: JDBC (D32).

**Errores conceptuales a evitar.**
- Contar las 8 lambdas como métodos.
- Decir que el módulo crea o activa modelos.
