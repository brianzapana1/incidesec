# 08_AGENTES — Índice de métodos y cobertura documental

> Creado el 2026-11-25 sobre `main` en `b4b71e8`.
>
> **Criterio:** `EXPLICADO_COMPLETO` significa que el elemento tiene una sección con la plantilla A–J. Los triviales comparten una sección o tienen un A–J condensado, y cada uno tiene su fila. Criterio de recuento: `01_INVENTARIO_Y_RESPONSABILIDADES.md` §1.

## 0. Cómo se verificó el inventario

1. **Fechas:** las 10 clases de `backend/target/classes/com/incidesec/backend/agentes/**` tienen fecha 2026-11-17 20:48; las 4 fuentes, entre 2026-11-10 03:10 y 2026-11-13 15:32. El último commit que toca el paquete es `d38d8f0` (2026-11-13 15:49). Como las clases son **más recientes** que las fuentes, `javap` es una fuente válida.
2. **`javap -p`** (`C:\Program Files\Java\jdk-21\bin\javap.exe`) sobre los 10 `.class`: `AgenteRepositorio`, `AgenteService`, `AgenteController`, `AgenteDtos` y `AgenteDtos$SolicitarRequest`, `$AprobarRequest`, `$RechazarRequest`, `$RevocarRequest`, `$ActivoRequest` y `$AgenteResponse`.
3. **Comparación** nombre a nombre con el código fuente (`cat -n`). Diferencias esperadas, **no** contadas como explícitas:
   - 6 constructores canónicos, 26 accesores y 18 `toString`/`hashCode`/`equals` implícitos de los records;
   - 10 lambdas sintéticas: `AgenteRepositorio.lambda$static$0` y `lambda$endpointsVigentes$1`; `AgenteService.lambda$exigirAsignado$0`, `lambda$exigirAsignado$1`, `lambda$obtener$2`, `lambda$solicitar$3`, `lambda$aprobar$4`, `lambda$rechazar$5`, `lambda$revocar$6` y `lambda$fijarActivo$7`;
   - el bloque `static {}` de `AgenteRepositorio`.
4. **Resultado:** ningún método explícito de `javap` falta en este índice, y ninguna fila del índice falta en `javap`.

## 1. Totales

| Medida | Total | Explicado completo | Cobertura documental |
|---|---:|---:|---:|
| Archivos de producción (Java) | 4 | 4 | 100 % |
| Tipos (clases y records) | 10 | 10 | 100 % |
| Métodos y constructores explícitos | 36 | 36 | 100 % |
| Lambdas sintéticas (explicadas dentro de su método) | 10 | 10 | 100 % |
| Archivos SQL (V5 y rollback) | 2 | 2 | 100 % |
| Archivos de frontend del módulo | 3 (+ ruta y navegación) | 3 | 100 % |
| Archivos de prueba del módulo | 4 | 4 (A–J común por archivo) | 100 % |
| Casos de prueba del módulo | 27 (9 + 6 + 8 + 4) | 27 (descritos uno por uno) | 100 % |
| Flujos de punta a punta | 9 (A-01 a A-09) | 9 | 100 % |

**Fórmula:** cobertura = elementos completamente documentados / elementos totales × 100 = 36 / 36 × 100 = **100 %** de métodos y constructores.

**Lo que esta cifra NO significa:**
- **No** es cobertura de pruebas: no se midió con ninguna herramienta (`ARCHIVOS/07_PRUEBAS.md` §6).
- **No** certifica una ejecución: las pruebas no se ejecutaron en esta tarea.
- **Exactitud técnica:** los puntos no comprobables están marcados `POR_VERIFICAR`:
  - el orden observable entre `@Valid` (`400`) y `@PreAuthorize` (`403`) (`03_FLUJOS_COMPLETOS.md` §1);
  - el SQLSTATE y la respuesta HTTP de un `RAISE EXCEPTION` de trigger (H-AGE-11);
  - el efecto concreto de `readOnly = true` con `JdbcTemplate` (`ARCHIVOS/02` §4);
  - la duración del *advisory lock* fuera de transacción (`ARCHIVOS/01` §3);
  - la identidad carácter a carácter de V5 con los dos volcados de `docs/sql/` (`ARCHIVOS/05` §0);
  - la motivación de JDBC en lugar de JPA (`05_PREGUNTAS_DE_DEFENSA.md` P12);
  - el formato exacto de las fechas en el JSON (`ARCHIVOS/04` §8);
  - la versión del *driver* de PostgreSQL (`ARCHIVOS/01` §2).

## 2. Tipos (10)

| # | Tipo | Archivo | Línea | Estado | Documento |
|---:|---|---|---:|---|---|
| 1 | `class AgenteRepositorio` (`@Repository`, con bloque `static`) | `repositorio/AgenteRepositorio.java` | 20 | EXPLICADO_COMPLETO | `ARCHIVOS/01_REPOSITORIO.md` §0 |
| 2 | `class AgenteService` (`@Service`) | `servicio/AgenteService.java` | 29 | EXPLICADO_COMPLETO | `ARCHIVOS/02_SERVICIO.md` §0 |
| 3 | `class AgenteController` (`@RestController`) | `web/AgenteController.java` | 33 | EXPLICADO_COMPLETO | `ARCHIVOS/03_CONTROLADOR.md` §0 |
| 4 | `final class AgenteDtos` | `web/dto/AgenteDtos.java` | 12 | EXPLICADO_COMPLETO | `ARCHIVOS/04_DTOS.md` §1 |
| 5 | `record AgenteDtos.SolicitarRequest` | ídem | 20 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §3 |
| 6 | `record AgenteDtos.AprobarRequest` | ídem | 25 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §4 |
| 7 | `record AgenteDtos.RechazarRequest` | ídem | 28 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §5 |
| 8 | `record AgenteDtos.RevocarRequest` | ídem | 31 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §6 |
| 9 | `record AgenteDtos.ActivoRequest` | ídem | 34 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §7 |
| 10 | `record AgenteDtos.AgenteResponse` | ídem | 37 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §8 |

## 3. Métodos y constructores (36)

### 3.1 `AgenteRepositorio` (17)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 1 | 36 | CONSTRUCTOR | `AgenteRepositorio(JdbcTemplate)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/01` §1 |
| 2 | 40 | METODO | `private static inst(ResultSet, String)` | EXPLICADO_COMPLETO | §2 |
| 3 | 49 | METODO | `bloquearIdentidad(String, String)` | EXPLICADO_COMPLETO | §3 |
| 4 | 54 | METODO | `endpointsVigentes(UUID, String, UUID)` | EXPLICADO_COMPLETO | §4 |
| 5 | 63 | METODO | `disponible()` | EXPLICADO_COMPLETO | §5 |
| 6 | 71 | METODO | `agenteAprobado(UUID, UUID, String)` | EXPLICADO_COMPLETO | §6 |
| 7 | 78 | METODO | `insertar(UUID, UUID, UUID, String, String, UUID)` | EXPLICADO_COMPLETO | §7 |
| 8 | 85 | METODO | `porId(UUID, UUID)` | EXPLICADO_COMPLETO | §8 |
| 9 | 90 | METODO | `bloquear(UUID, UUID)` | EXPLICADO_COMPLETO | §9 |
| 10 | 94 | METODO | `listar(UUID, String, UUID, int, int)` | EXPLICADO_COMPLETO | §10 |
| 11 | 105 | METODO | `contar(UUID, String, UUID)` | EXPLICADO_COMPLETO | §11 |
| 12 | 113 | METODO | `aprobar(UUID, UUID, String, UUID)` | EXPLICADO_COMPLETO | §12 |
| 13 | 119 | METODO | `rechazar(UUID, UUID, UUID, String)` | EXPLICADO_COMPLETO | §13 |
| 14 | 124 | METODO | `revocar(UUID, UUID, UUID, String)` | EXPLICADO_COMPLETO | §14 |
| 15 | 129 | METODO | `fijarActivo(UUID, UUID, UUID)` | EXPLICADO_COMPLETO | §15 |
| 16 | 133 | METODO | `existeActivo(UUID, UUID)` | EXPLICADO_COMPLETO | §16 |
| 17 | 141 | METODO | `registrarConexion(UUID, UUID, String, Instant)` | EXPLICADO_COMPLETO | §17 |

Lambdas: `lambda$static$0` (`MAPA`, §0.2) y `lambda$endpointsVigentes$1` (§4). Bloque `static {}`: §0.2.

### 3.2 `AgenteService` (10)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 18 | 40 | CONSTRUCTOR | `AgenteService(AgenteRepositorio, FuenteRepositorio, AuditoriaService, PoliticaAutenticacionService, VinculacionWazuh)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/02` §1 |
| 19 | 56 | METODO | `private exigirAsignado(UsuarioAutenticado, UUID, UUID, String)` | EXPLICADO_COMPLETO | §2 |
| 20 | 73 | METODO | `private exigirDisponible()` | EXPLICADO_COMPLETO | §3 |
| 21 | 80 | METODO | `listar(UsuarioAutenticado, String, UUID, Integer, Integer)` | EXPLICADO_COMPLETO | §4 |
| 22 | 94 | METODO | `obtener(UsuarioAutenticado, UUID)` | EXPLICADO_COMPLETO | §5 |
| 23 | 100 | METODO | `solicitar(UsuarioAutenticado, SolicitarRequest)` | EXPLICADO_COMPLETO | §6 |
| 24 | 120 | METODO | `aprobar(UsuarioAutenticado, UUID, String, String)` | EXPLICADO_COMPLETO | §7 |
| 25 | 139 | METODO | `rechazar(UsuarioAutenticado, UUID, String)` | EXPLICADO_COMPLETO | §8 |
| 26 | 151 | METODO | `revocar(UsuarioAutenticado, UUID, String, String)` | EXPLICADO_COMPLETO | §9 |
| 27 | 165 | METODO | `fijarActivo(UsuarioAutenticado, UUID, UUID)` | EXPLICADO_COMPLETO | §10 |

Lambdas: las 8 de §0.2, explicadas en §2 y §5 a §10.

### 3.3 `AgenteController` (8)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 28 | 37 | CONSTRUCTOR | `AgenteController(AgenteService)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/03` §1 |
| 29 | 43 | METODO | `listar(...)`: `GET /` | EXPLICADO_COMPLETO | §2 |
| 30 | 50 | METODO | `obtener(...)`: `GET /{id}` | EXPLICADO_COMPLETO | §3 |
| 31 | 57 | METODO | `solicitar(...)`: `POST /` | EXPLICADO_COMPLETO | §4 |
| 32 | 63 | METODO | `activo(...)`: `PUT /{id}/activo` | EXPLICADO_COMPLETO | §5 |
| 33 | 69 | METODO | `aprobar(...)`: `POST /{id}/aprobar` | EXPLICADO_COMPLETO | §6 |
| 34 | 75 | METODO | `rechazar(...)`: `POST /{id}/rechazar` | EXPLICADO_COMPLETO | §7 |
| 35 | 81 | METODO | `revocar(...)`: `POST /{id}/revocar` | EXPLICADO_COMPLETO | §8 |

### 3.4 `AgenteDtos` (1)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 36 | 16 | CONSTRUCTOR | `private AgenteDtos()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/04` §1 |

### 3.5 Records (0 explícitos)

Los 6 records solo tienen miembros implícitos (`ARCHIVOS/04` §2). No cuentan.

**Recuento:** 17 + 10 + 8 + 1 = **36**. Coincide con `javap -p`, una vez quitados los miembros implícitos de los records, las 10 lambdas y el bloque `static {}`.

## 4. SQL, frontend y pruebas

| Elemento | Estado | Documento |
|---|---|---|
| `V5__agentes_wazuh.sql`: tabla (19 columnas; 13 restricciones a nivel de tabla: 1 `UNIQUE`, 5 FK compuestas y 7 `CHECK`), 4 índices, 3 triggers, 2 funciones | EXPLICADO_COMPLETO | `ARCHIVOS/05` §1 a §3 |
| `V5__agentes_wazuh_ROLLBACK.sql` | EXPLICADO_COMPLETO | `ARCHIVOS/05` §4 |
| `agentesApi.ts` (4 tipos y 5 funciones), `useAgentes.ts` (2 *hooks*), `AgentesPage.tsx` (1 componente, 4 manejadores: `enviarSolicitud`, `abrir`, `confirmar` y `nombreFuente`) | EXPLICADO_COMPLETO | `ARCHIVOS/06` §1 a §3 |
| Ruta, navegación y enlaces | EXPLICADO_COMPLETO | `ARCHIVOS/06` §4 |
| `AgenteServiceTest` (9), `AgentesIT` (6), `AgentesWazuhMigracionIT` (8), `agentes.test.tsx` (4) | EXPLICADO_COMPLETO | `ARCHIVOS/07` §1 a §4 |
| Pruebas de `integraciones` que usan el módulo | Citadas (documentadas en el bloque 07) | `ARCHIVOS/07` §5 |

## 5. Registro de cambios

| Fecha | Cambio |
|---|---|
| 2026-11-25 | Creación del bloque completo: 4 archivos, 10 tipos y 36 métodos `EXPLICADO_COMPLETO`, verificados con `javap -p`; SQL de V5, frontend y 27 casos de prueba descritos (no ejecutados); 9 flujos; H-03 reverificado (H-AGE-01) y H-AGE-02 a H-AGE-12 sin corregir. Sin cambios de código |

## 6. Cierre para la defensa

**Explicación oral (~1 minuto).** «Este índice demuestra que no se dejó nada sin explicar: 4 archivos, 10 tipos y 36 métodos y constructores escritos, contrastados con lo que el compilador realmente generó, usando `javap` sobre clases más recientes que el código. Lo que el compilador añade por su cuenta, como los accesores de los records o las lambdas, se explica dentro del método que lo contiene pero no se cuenta. Cien por ciento aquí es cobertura de documentación, no de pruebas.»

**Preguntas difíciles.**
1. *¿Por qué no cuentan los accesores?* Porque no están escritos: los genera el compilador; contarlos inflaría la cifra.
2. *¿Cómo sabes que `javap` describe el código actual?* Las clases son del 2026-11-17 y las fuentes no cambian desde el 2026-11-13.
3. *¿El 100 % significa que todo está probado?* No: es documental. Hay huecos de prueba (`fijarActivo` con éxito, H-AGE-06).

**Errores conceptuales a evitar.**
- Confundir cobertura documental con cobertura de pruebas.
- Contar las lambdas sintéticas como métodos.
- Afirmar que `javap` se ejecutó sobre clases desactualizadas.
