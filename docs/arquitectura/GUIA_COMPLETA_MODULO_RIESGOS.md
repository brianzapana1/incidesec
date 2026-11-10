# Guía del módulo de riesgos

Fecha: 2026-11-08 · Commits del módulo: `57b96b0` (implementación) y `7dfb4be` (documentación); las correcciones del cierre de hoy están **sin commit** (árbol de trabajo) · Estado global: **implementado y probado (automatizado)**. **No validado**: la colección Postman de riesgos no se ha ejecutado, no hay HTTP real del módulo y los umbrales del modelo no están aprobados.

Todo lo que se afirma sale de los archivos del repositorio. Rutas relativas a `backend/src/main/java/com/incidesec/backend/riesgos/` salvo indicación. Las cifras de pruebas son las citadas en la sección 11 y en `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md`.

Abreviaturas: `org` = organización (empresa cliente); `PK` clave primaria; `FK` clave foránea; `P` probabilidad; `I` impacto; `R` riesgo (R = P × I); `DTO` objeto de transporte JSON.

---

## 1. Propósito y alcance

**Problema.** Una MYPE o PYME boliviana necesita saber qué tan grave es cada incidente de seguridad. Este módulo permite valorar un incidente con una probabilidad (1 a 5) y un impacto (1 a 5), obtener una clasificación (BAJO, MEDIO, ALTO, CRITICO), dejar una justificación y conservar cada reevaluación como historial.

**Incluye (implementado):**
- Consulta del modelo de riesgo vigente de la organización (`GET /api/riesgos/modelo`).
- Consulta de las 25 combinaciones P×I del modelo vigente (`GET /api/riesgos/matriz`), RF-08.
- Evaluación de un incidente: se guarda P, I, R, nivel, evaluador, justificación y fecha (`POST /api/riesgos/incidentes/{id}/evaluaciones`), RF-07.
- Evaluación vigente (la más reciente) y historial paginado de evaluaciones de un incidente.
- Listado de incidentes cuya evaluación vigente tiene un nivel dado (`GET /api/riesgos/incidentes?nivel=`).
- Auditoría de cada evaluación (`RIESGO_EVALUADO`).

**No incluye (pendiente o fuera de este módulo):**
- Umbrales aprobados del nivel. El módulo **no decide** a qué nivel corresponde cada R; lee el nivel de la tabla `matriz_riesgo_celdas`. Los valores de prueba son un fixture de tests, no una decisión aprobada (ver sección 14).
- Alta, edición o siembra de modelos y de matrices. No hay endpoint de alta de modelos; los modelos se cargarían por SQL aprobado, que aún no existe.
- Reportes e indicadores agregados (RF de reportes, pendiente).
- Idempotencia de la evaluación: un doble envío crea dos evaluaciones (hallazgo #11 del auditor, aceptado).
- Decisión de producto sobre evaluar incidentes `CERRADO` o `FALSO_POSITIVO`: hoy **sí se permite** (hallazgo #12, pendiente).
- Inteligencia artificial, Wazuh y correo. (La pantalla de riesgos existe desde 2026-11-09; ver §8.5.)

---

## 2. Correspondencia con requisitos académicos

**Aviso:** los textos de RF-07 y RF-08 están resumidos en `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` §7, confirmados por el usuario. El documento académico (PDF de 418 páginas) **no está en el repositorio** y no se ha contrastado la redacción exacta.

| Requisito | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| RF-07 Evaluación de riesgo por probabilidad e impacto (valorar, clasificar, justificar, registrar evaluador y fecha, conservar reevaluaciones) | `RiesgoService.evaluar`, `vigente`, `historial`; `POST /api/riesgos/incidentes/{id}/evaluaciones`; `GET .../evaluacion-vigente`; `GET .../evaluaciones` | IMPLEMENTADO, PROBADO (automatizado). **NO VALIDADO** | `RiesgoServiceTest` (13), `RiesgosIT` (19), ejecutadas 2026-11-08 (cierre) |
| RF-08 Generación de matriz de riesgo (25 combinaciones, niveles, consulta, versión del modelo usada) | `RiesgoService.matriz`, `modeloVigente`; `GET /api/riesgos/modelo`, `GET /api/riesgos/matriz`, `GET /api/riesgos/incidentes?nivel=` | IMPLEMENTADO, PROBADO (automatizado). **NO VALIDADO** (umbrales no aprobados; sin modelo real cargado) | `RiesgoServiceTest`, `RiesgosIT` (`modeloYMatrizDevuelven25CeldasConCriteriosYVersion`, `consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones`) |
| Modelo versionado y configurable | `modelos_riesgo` (`version_modelo`, `vigente`); `ModeloResponse` expone código y versión | IMPLEMENTADO, PROBADO | `RiesgosIT.evaluarGuardaPuntuacionNivelEvaluadorJustificacionAuditoriaYVersion` |
| Trazabilidad de evaluaciones (historial inmutable) | `RiesgoRepositorio` solo hace INSERT; trigger `trg_proteger_evaluaciones` | IMPLEMENTADO, PROBADO | `RiesgosIT.elHistorialNoSePuedeModificarNiBorrar`, `reevaluarConservaElHistorialYLaVigenteEsLaUltima` |
| Umbrales definitivos de BAJO/MEDIO/ALTO/CRITICO | Dato de la BD (`matriz_riesgo_celdas.nivel`); no hay umbrales en Java | **PENDIENTE de aprobación** (no es requisito cumplido) | — |

"PROBADO" significa ejecución real citada en la sección 11. "VALIDADO" exige además Postman o HTTP real ejecutados, modelo aprobado y criterio académico confirmado; ninguno se cumple todavía.

---

## 3. Fundamentos necesarios

- **Matriz de riesgo 5×5.** Se combinan dos escalas de 1 a 5. El producto `R = P × I` da un valor entre 1 y 25. Cada combinación tiene una clasificación. En IncideSec esa clasificación vive en la tabla `matriz_riesgo_celdas` (una fila por combinación de un modelo), no en el código.
- **Dato de configuración frente a regla de código.** Si los umbrales estuvieran en Java, cambiar un criterio exigiría recompilar y desplegar. Al estar en la BD, cambiar el modelo es un dato versionado. Por eso `RiesgoService` no contiene ningún umbral: solo calcula `P × I` y lo contrasta con la celda (`celda.valor() != p * i` produce 409 `MODELO_INCOHERENTE`; la BD ya lo impide con un `CHECK`).
- **Modelo vigente.** Un modelo tiene `vigente = true`. Un índice único parcial (`ux_modelos_riesgo_vigente`) impide dos vigentes con el mismo `codigo` en una organización. El esquema **sí permite** dos vigentes con códigos distintos; por eso el servicio cuenta los vigentes de la organización y responde 409 `MODELO_AMBIGUO` si son más de uno (`RiesgoService.modeloVigenteDe`).
- **Evaluación vigente.** Es la evaluación más reciente de un incidente, ordenada por `evaluada_at DESC, id`. El historial completo no se sobrescribe.
- **Historial append-only.** `evaluaciones_riesgo` solo recibe `INSERT`. El trigger `trg_proteger_evaluaciones` (definido en `docs/IncideSec_Esquema_Completo_34_Tablas.sql`) impide `UPDATE` y `DELETE`. Limitación: el trigger no cubre `TRUNCATE` (hallazgo #5).
- **`clock_timestamp()` frente a `now()`.** `now()` devuelve la hora de inicio de la transacción. `clock_timestamp()` devuelve la hora real en el momento del `INSERT`. Combinado con el bloqueo de la fila del incidente (ver siguiente punto), la última evaluación en orden de `evaluada_at` coincide con la última en confirmarse (commit).
- **Bloqueo pesimista de la fila del incidente.** `RiesgoRepositorio.bloquearIncidente` ejecuta `SELECT ... FOR UPDATE` sobre `incidentes`. Dos evaluaciones simultáneas del mismo incidente se serializan. Las evaluaciones de incidentes distintos no se bloquean entre sí.
- **Claves compuestas.** Las FK `(organizacion_id, …)` impiden mezclar organizaciones a nivel de BD. La FK `(modelo_id, probabilidad, impacto, valor, nivel)` hacia `matriz_riesgo_celdas` impide guardar una evaluación con un nivel que no corresponde a la celda del modelo.
- **JDBC en lugar de JPA.** El módulo usa `JdbcTemplate` (`RiesgoRepositorio`) porque las consultas usan `JSONB` (`criterios_*::text`), un `LATERAL JOIN` para la evaluación vigente y claves compuestas. No hay entidades JPA en este módulo, por lo que `ddl-auto=validate` no comprueba sus tablas (ver sección 10).
- **Paginación.** `pagina` por defecto 0, `tamano` por defecto 20, máximo 100 (`RiesgoService.TAMANO_MAXIMO`). El historial y el listado por nivel leen lista y total en `REPEATABLE_READ` (una instantánea; decisión D40).

---

## 4. Arquitectura

### 4.1 Paquetes y responsabilidades

| Paquete (`riesgos/`) | Responsabilidad |
|---|---|
| `web/` | `RiesgoController`: recibe HTTP, aplica `@PreAuthorize`, delega. Sin reglas de negocio. |
| `web/dto/` | `RiesgoDtos`: `EvaluarRequest` (entrada) y `ModeloResponse`, `CeldaResponse`, `MatrizResponse`, `EvaluacionResponse`, `IncidenteRiesgoResumen` (salida). Nunca se expone una fila de BD. |
| `servicio/` | `RiesgoService`: reglas, transacción, errores de modelo, auditoría. |
| `repositorio/` | `RiesgoRepositorio`: JDBC sobre `modelos_riesgo`, `matriz_riesgo_celdas`, `evaluaciones_riesgo` y consultas de existencia y bloqueo sobre `incidentes`. |

Paquetes reutilizados del módulo de seguridad: `Permisos` (catálogo, con `RIESGOS_LEER` y `RIESGOS_EVALUAR`), `UsuarioAutenticado` (principal), `AuditoriaService`, `ApiException`, `PaginaResponse`.

Nota de capas (hallazgo #14 del auditor, pendiente): `RiesgoRepositorio` y `RiesgoService` importan los DTO de `web/dto`. Lo correcto según `CLAUDE.md` sería que el repositorio devolviera filas propias. Se registra; no se ha corregido.

### 4.2 Diagramas PlantUML

#### Componentes (dependencias reales en constructores e imports)

```plantuml
@startuml
skinparam componentStyle rectangle

package "riesgos.web" {
  class RiesgoController
  class RiesgoDtos
}
package "riesgos.servicio" {
  class RiesgoService
}
package "riesgos.repositorio" {
  class RiesgoRepositorio
}
package "seguridad" {
  class Permisos
  class UsuarioAutenticado
  class AuditoriaService
  class ApiException
  class PaginaResponse
}
database "PostgreSQL" {
  [modelos_riesgo]
  [matriz_riesgo_celdas]
  [evaluaciones_riesgo]
  [incidentes]
}

RiesgoController --> RiesgoService : constructor
RiesgoController ..> RiesgoDtos
RiesgoController ..> UsuarioAutenticado : @AuthenticationPrincipal
RiesgoController ..> PaginaResponse

RiesgoService --> RiesgoRepositorio : constructor
RiesgoService --> AuditoriaService : constructor
RiesgoService ..> RiesgoDtos
RiesgoService ..> ApiException
RiesgoService ..> PaginaResponse
RiesgoService ..> UsuarioAutenticado

RiesgoRepositorio ..> RiesgoDtos : filas mapeadas a DTO
RiesgoRepositorio --> [modelos_riesgo] : JdbcTemplate
RiesgoRepositorio --> [matriz_riesgo_celdas] : JdbcTemplate
RiesgoRepositorio --> [evaluaciones_riesgo] : JdbcTemplate (INSERT y SELECT)
RiesgoRepositorio --> [incidentes] : JdbcTemplate (existencia, FOR UPDATE, listado)

AuditoriaService --> [eventos_auditoria]
@enduml
```

Nota: `@PreAuthorize` usa cadenas `'PERM_RIESGOS_LEER'` y `'PERM_RIESGOS_EVALUAR'`; no hay dependencia Java hacia `Permisos` en el controlador. `Permisos.RIESGOS_*` solo se usa en las pruebas y en el catálogo del bootstrap.

#### Secuencia: evaluar un incidente (`POST /api/riesgos/incidentes/{id}/evaluaciones`)

```plantuml
@startuml
actor Cliente
participant "RiesgoController" as C
participant "RiesgoService" as S
participant "RiesgoRepositorio" as R
participant "AuditoriaService" as A
database "PostgreSQL" as DB

Cliente -> C : POST evaluaciones {probabilidad, impacto, justificacion}
C -> C : @PreAuthorize PERM_RIESGOS_EVALUAR
C -> C : @Valid EvaluarRequest (400 VALIDACION_FALLIDA)
C -> S : evaluar(actor, id, req)
note over S : @Transactional
S -> S : trim justificacion (vacia -> 400)
S -> R : bloquearIncidente(org, id)
R -> DB : SELECT 1 FROM incidentes ... FOR UPDATE
DB --> R : fila bloqueada
alt incidente inexistente, ajeno o eliminado
  S --> Cliente : 404 NO_ENCONTRADO
end
S -> R : contarModelosVigentes(org)
alt mas de 1
  S --> Cliente : 409 MODELO_AMBIGUO
end
S -> R : modeloVigente(org)
alt ninguno
  S --> Cliente : 409 MODELO_NO_CONFIGURADO
end
S -> R : celda(modeloId, p, i) (carga las celdas del modelo)
alt celda ausente o celdas != 25
  S --> Cliente : 409 MODELO_INCOMPLETO
end
S -> S : celda.valor == p * i ? (si no, 409 MODELO_INCOHERENTE)
S -> R : insertar(..., nivel de la celda, clock_timestamp())
R -> DB : INSERT evaluaciones_riesgo ... RETURNING id
DB --> R : id (FK compuesta valida celda)
S -> A : registrarAtomico(org, usuario, RIESGO_EVALUADO, evaluacion_riesgo, id, NIVEL:x,P:n,I:n)
A -> DB : INSERT eventos_auditoria
S -> R : porId(org, id)
R -> DB : SELECT ... JOIN modelos_riesgo
S --> C : EvaluacionResponse
C --> Cliente : 201 Created
@enduml
```

---

## 5. Inventario de archivos

| Ruta (`backend/src/...`) | Clase | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Por qué es necesario |
|---|---|---|---|---|---|---|---|
| `main/.../riesgos/web/RiesgoController.java` | `RiesgoController` | Endpoints `/api/riesgos` | `modelo`, `matriz`, `porNivel`, `evaluar`, `vigente`, `historial` | `RiesgoService`, `UsuarioAutenticado`, `PaginaResponse` | Spring MVC | — | Frontera HTTP con permisos por operación |
| `main/.../riesgos/servicio/RiesgoService.java` | `RiesgoService` | Reglas: modelo vigente, matriz completa, evaluación, errores de modelo, paginación | `modeloVigente`, `matriz`, `evaluar`, `vigente`, `historial`, `porNivel`; privados `exigirIncidente`, `modeloVigenteDe`, `celdasCompletas`, `aModelo`, `pagina`, `modeloIncompleto` | `RiesgoRepositorio`, `AuditoriaService`, `ApiException`, `JsonMapper` (Jackson 3) | `RiesgoController` | Escribe vía repositorio y auditoría | Única fuente de las reglas de riesgo |
| `main/.../riesgos/repositorio/RiesgoRepositorio.java` | `RiesgoRepositorio` | Acceso JDBC; toda consulta lleva `organizacion_id` | `modeloVigente`, `celdas`, `celda`, `incidenteExiste`, `bloquearIncidente`, `contarModelosVigentes`, `insertar`, `porId`, `vigenteDe`, `historial`, `contarHistorial`, `porNivel`, `contarPorNivel`; record `ModeloFila` | `JdbcTemplate`, `RiesgoDtos` | `RiesgoService` | `modelos_riesgo` (R), `matriz_riesgo_celdas` (R), `evaluaciones_riesgo` (R/W, solo INSERT), `incidentes` (R y bloqueo `FOR UPDATE`) | Consultas con JSONB, LATERAL y bloqueo que JPA no expresa cómodamente |
| `main/.../riesgos/web/dto/RiesgoDtos.java` | `RiesgoDtos` (contenedor de records) | DTO de entrada y salida con validaciones (`@NotNull`, `@Min(1)`, `@Max(5)`, `@NotBlank`, `@Size(max = 4000)`, `@Pattern` sin U+0000) | `EvaluarRequest`, `ModeloResponse`, `CeldaResponse`, `MatrizResponse`, `EvaluacionResponse`, `IncidenteRiesgoResumen` | `jakarta.validation`, `JsonNode` | Controlador, servicio, repositorio | — | Separa la API de las filas de BD |
| `main/.../seguridad/Permisos.java` (**modificado**) | `Permisos` | Catálogo de permisos | constantes `RIESGOS_LEER` y `RIESGOS_EVALUAR`; `CATALOGO` con 15 entradas en el hito de riesgos (7 de seguridad, 6 de incidentes, 2 de riesgos; hoy 22 con `SEGURIDAD_*` y `FUENTES_*`, C1; D75 citaba 18) | — | `BootstrapService` (recorre `Permisos.CATALOGO`), pruebas | `permisos` (W solo vía bootstrap) | Declarar los permisos nuevos |
| `test/.../riesgos/RiesgosIT.java` | `RiesgosIT` | Integración con MockMvc y PostgreSQL real (`Incidesec_test`); fixture de modelo en SQL de prueba | 19 `@Test` (sección 11) | `IntegracionBase` (`@Tag("integration")`), `Permisos` | Failsafe (`-Pintegracion`) | Escribe en `modelos_riesgo`, `matriz_riesgo_celdas`, `evaluaciones_riesgo`, `incidentes`, `eventos_auditoria` (solo datos de prueba) | Prueba API, permisos, aislamiento, trigger y `clock_timestamp` |
| `test/.../riesgos/servicio/RiesgoServiceTest.java` | `RiesgoServiceTest` | Unitaria con repositorio y auditoría simulados (Mockito) | 13 `@Test` | `RiesgoService` | Surefire (`mvn test`) | — (sin BD) | Reglas de negocio aisladas |
| `backend/postman/IncideSec.postman_collection.json` (**modificado**) | — | Carpeta `8d` (18 peticiones) | — | — | Postman | — | Escenarios de API para demostración (no ejecutados, sección 12) |
| `backend/README.md`, `backend/postman/README.md`, `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` (**modificados**) | — | Documentación de endpoints y Postman | — | — | Personas | — | Mantener la documentación sincronizada |

Por archivo de prueba, el número de `@Test` se contó en el código: `RiesgoServiceTest` 13, `RiesgosIT` 19.

---

## 6. Modelo de datos

Referencia: `docs/IncideSec_Esquema_Completo_34_Tablas.sql`, secciones **13** (`modelos_riesgo`), **14** (`matriz_riesgo_celdas`) y **15** (`evaluaciones_riesgo`), más el trigger `trg_proteger_evaluaciones` (sección de protección de historiales). No se copia el SQL aquí.

**`modelos_riesgo` (R).** Columnas usadas: `id`, `organizacion_id`, `codigo`, `version_modelo`, `descripcion`, `criterios_probabilidad` (JSONB, se lee como `::text`), `criterios_impacto` (JSONB), `vigente`, `vigente_desde`.
- `UNIQUE (organizacion_id, id)` (la usa la FK compuesta) y `UNIQUE (organizacion_id, codigo, version_modelo)`.
- Índice único parcial `ux_modelos_riesgo_vigente` sobre `(organizacion_id, codigo) WHERE vigente`.
- `CHECK` de que los criterios son objetos JSON.

**`matriz_riesgo_celdas` (R).** Columnas: `modelo_id`, `probabilidad`, `impacto` (1 a 5 cada una), `valor`, `nivel`, `prioridad` (1 a 4). `PRIMARY KEY (modelo_id, probabilidad, impacto)`, por lo que un modelo tiene como máximo 25 celdas.
- `CHECK (valor = probabilidad * impacto)`.
- `CHECK (nivel IN ('BAJO','MEDIO','ALTO','CRITICO'))`. Estos valores son los del `CHECK`, **no son umbrales**.
- `UNIQUE (modelo_id, probabilidad, impacto, valor, nivel)`, necesario para la FK de `evaluaciones_riesgo`.

**`evaluaciones_riesgo` (W, solo INSERT).** Columnas: `id`, `organizacion_id`, `incidente_id`, `modelo_id`, `evaluador_id`, `probabilidad`, `impacto`, `valor`, `nivel`, `justificacion` (`CHECK btrim(justificacion) <> ''`), `evaluada_at`.
- FK compuesta `(organizacion_id, incidente_id)` → `incidentes`.
- FK compuesta `(organizacion_id, modelo_id)` → `modelos_riesgo`.
- FK compuesta `(organizacion_id, evaluador_id)` → `usuarios`.
- FK compuesta `(modelo_id, probabilidad, impacto, valor, nivel)` → `matriz_riesgo_celdas`: garantiza que el nivel guardado es el de la celda.
- Índice `ix_evaluaciones_incidente_fecha` sobre `(organizacion_id, incidente_id, evaluada_at DESC)`.
- Trigger `trg_proteger_evaluaciones`: `BEFORE UPDATE OR DELETE` lanza excepción.

**`incidentes` (R, existente).** Columnas usadas: `id`, `organizacion_id`, `codigo`, `titulo`, `estado`, `deleted_at`. Se usa para comprobar existencia (`deleted_at IS NULL`), para bloquear la fila al evaluar y para el listado por nivel. El módulo no modifica `incidentes`.

**`eventos_auditoria` (W).** Vía `AuditoriaService.registrarAtomico`, acción `RIESGO_EVALUADO`, entidad `evaluacion_riesgo`, motivo `NIVEL:<nivel>,P:<n>,I:<n>`. El motivo solo contiene caracteres del literal que admite `AuditoriaService.json` (`[A-Za-z0-9_,:. -]`).

**`permisos` (W, solo vía bootstrap).** Las filas `RIESGOS_LEER` y `RIESGOS_EVALUAR` se insertan con `BootstrapService` al ejecutar el bootstrap. Estado de laboratorio (2026-11-09): el bootstrap no se ha ejecutado, pero el SQL controlado O02 concedió `RIESGOS_LEER` y `RIESGOS_EVALUAR` al rol ADMIN de `lab-brian-a.example` y `lab-brian-b.example` (D80). Otras organizaciones no los tienen salvo procedimiento aprobado (sección 13).

**Eliminación lógica.** `riesgos` no borra nada. Un incidente con `deleted_at` no se puede evaluar ni aparece en el listado por nivel.

**Cambios de esquema:** ninguno; no hay migración para riesgos. Existen scripts de carga preparados en `backend/sql/riesgos/` (R01 a R06, no ejecutados; ver sección 13 y su `README.md`). La carga real requiere aprobación (sección 14).

**Ambigüedad documentada del esquema.** La BD permite dos modelos vigentes con códigos distintos en la misma organización. El servicio lo trata como error (`MODELO_AMBIGUO`). Es una regla de la aplicación, no una restricción de la BD.

---

## 7. API

Prefijo `/api/riesgos`. Todas exigen sesión autenticada. Las respuestas de error tienen cuerpo `{ "codigo", "mensaje", "timestamp", "correlacion" }` (`seguridad/web/ApiError`).

| Método y ruta | Permiso (`PERM_`) | Controlador → Servicio → Repositorio | Tablas | Respuestas (códigos) |
|---|---|---|---|---|
| `GET /api/riesgos/modelo` | `RIESGOS_LEER` | `modelo` → `modeloVigente` → `modeloVigenteDe` → `RiesgoRepositorio.contarModelosVigentes`, `modeloVigente` | `modelos_riesgo` R | 200 `ModeloResponse`; 409 `MODELO_NO_CONFIGURADO`, `MODELO_AMBIGUO`; 401; 403 |
| `GET /api/riesgos/matriz` | `RIESGOS_LEER` | `matriz` → `matriz` → `celdas` | `modelos_riesgo` R, `matriz_riesgo_celdas` R | 200 `MatrizResponse` (25 celdas ordenadas por P e I); 409 `MODELO_NO_CONFIGURADO`, `MODELO_AMBIGUO`, `MODELO_INCOMPLETO` (≠ 25 celdas); 401; 403 |
| `POST /api/riesgos/incidentes/{id}/evaluaciones` | `RIESGOS_EVALUAR` | `evaluar` → `evaluar` → `bloquearIncidente`, `modeloVigente`, `celda`, `insertar`, `porId` (+ `AuditoriaService.registrarAtomico`) | `incidentes` R (bloqueo), `modelos_riesgo` R, `matriz_riesgo_celdas` R, `evaluaciones_riesgo` W, `eventos_auditoria` W | 201 `EvaluacionResponse`; 400 `VALIDACION_FALLIDA` (P o I fuera de 1..5 o nulos; un decimal como `2.5` en un campo entero da 400 por `accept-float-as-int=false` (código de error POR VERIFICAR: la prueba comprueba solo el estado HTTP); justificación vacía, solo controles, > 4000 o con U+0000); 400 `SOLICITUD_INVALIDA` (id no UUID); 404 `NO_ENCONTRADO` (incidente inexistente, ajeno o eliminado); 409 `MODELO_NO_CONFIGURADO`, `MODELO_AMBIGUO`, `MODELO_INCOMPLETO`, `MODELO_INCOHERENTE`; 401; 403 |
| `GET /api/riesgos/incidentes/{id}/evaluacion-vigente` | `RIESGOS_LEER` | `vigente` → `vigente` → `exigirIncidente`, `vigenteDe` | `incidentes` R, `evaluaciones_riesgo` R, `modelos_riesgo` R | 200 `EvaluacionResponse`; 404 `NO_ENCONTRADO` (incidente); 404 `NO_EVALUADO` (sin evaluaciones); 401; 403 |
| `GET /api/riesgos/incidentes/{id}/evaluaciones?pagina&tamano` | `RIESGOS_LEER` | `historial` → `historial` → `exigirIncidente`, `historial`, `contarHistorial` | `incidentes` R, `evaluaciones_riesgo` R, `modelos_riesgo` R | 200 `PaginaResponse<EvaluacionResponse>` (más reciente primero); 400 `FILTRO_INVALIDO`; 404 `NO_ENCONTRADO`; 401; 403 |
| `GET /api/riesgos/incidentes?nivel=&pagina&tamano` | `RIESGOS_LEER` **y** `INCIDENTES_LEER` | `porNivel` → `porNivel` → `porNivel`, `contarPorNivel` | `incidentes` R, `evaluaciones_riesgo` R | 200 `PaginaResponse<IncidenteRiesgoResumen>` (ordenado por R descendente); 400 `FILTRO_INVALIDO` (nivel ausente o fuera de BAJO/MEDIO/ALTO/CRITICO, o paginación fuera de rango); 401; 403 |

Transversales: sin sesión → 401; sesión sin el permiso → 403 `ACCESO_DENEGADO`; `pagina` por defecto 0 (máximo 100 000), `tamano` por defecto 20 (máximo 100). El nivel se compara en **mayúsculas** y exacto: `nivel=alto` da 400 (cubierto por `RiesgosIT.cuerposYParametrosMalformadosDan400`).

**Por qué `GET /incidentes` pide dos permisos.** Devuelve código, título y estado del incidente. Sin `INCIDENTES_LEER` un usuario con solo `RIESGOS_LEER` vería datos de incidentes. Es una corrección de auditoría (hallazgo #1 del auditor: permiso doble en `porNivel`).

---

## 8. Flujos extremo a extremo

### 8.1 Evaluar un incidente (`POST /api/riesgos/incidentes/{id}/evaluaciones`)

1. `RiesgoController.evaluar` verifica `@PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")` al invocar el método. Sin el permiso, 403 `ACCESO_DENEGADO`. Spring deserializa el cuerpo antes de esa comprobación; un cuerpo ilegible responde 400 aunque falte el permiso (orden de resolución de argumentos, no probado).
2. Spring valida `@Valid EvaluarRequest`: `probabilidad` y `impacto` entre 1 y 5, justificación no vacía de hasta 4000 caracteres sin U+0000. Un fallo produce 400 `VALIDACION_FALLIDA` (`GlobalExceptionHandler`).
3. `RiesgoService.evaluar` (`@Transactional`): hace `trim()` a la justificación. Si queda vacía (incluye el caso de solo caracteres de control, porque `String.trim()` elimina los que son ≤ U+0020), responde 400 `VALIDACION_FALLIDA` sin escribir.
4. `RiesgoRepositorio.bloquearIncidente(org, id)`: `SELECT 1 FROM incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL FOR UPDATE`. Si no devuelve filas, 404 `NO_ENCONTRADO`. El bloqueo dura hasta el commit de la transacción.
5. `modeloVigenteDe(org)`: `contarModelosVigentes` > 1 → 409 `MODELO_AMBIGUO`. Sin `modeloVigente` → 409 `MODELO_NO_CONFIGURADO`.
6. `RiesgoRepositorio.celda(modeloId, p, i)`: carga las celdas del modelo y filtra por P e I. Sin celda → 409 `MODELO_INCOMPLETO`.
7. Comprobación `celda.valor() == p * i`. Si no coincide → 409 `MODELO_INCOHERENTE` (defensa ante datos corruptos; la BD ya lo impide).
8. `RiesgoRepositorio.insertar`: `INSERT INTO evaluaciones_riesgo (...) VALUES (..., clock_timestamp()) RETURNING id`. El nivel que se guarda es `celda.nivel()` (sale de la BD). La FK compuesta a `matriz_riesgo_celdas` verifica la coherencia.
9. `AuditoriaService.registrarAtomico(org, usuario, "RIESGO_EVALUADO", "evaluacion_riesgo", id, "NIVEL:x,P:n,I:n")`, en la misma transacción.
10. `RiesgoRepositorio.porId` devuelve `EvaluacionResponse` con `modeloCodigo` y `versionModelo` (JOIN con `modelos_riesgo`). Respuesta 201.

Si cualquier paso falla, la transacción se revierte: no quedan evaluación ni auditoría.

```plantuml
@startuml
actor Cliente
participant "RiesgoController" as C
participant "RiesgoService" as S
participant "RiesgoRepositorio" as R
database "PostgreSQL" as DB
Cliente -> C : POST /api/riesgos/incidentes/{id}/evaluaciones
C -> S : evaluar(actor, id, req)
S -> R : bloquearIncidente
R -> DB : SELECT ... FROM incidentes FOR UPDATE
S -> R : contarModelosVigentes / modeloVigente / celda
R -> DB : SELECT ... modelos_riesgo / matriz_riesgo_celdas
S -> R : insertar (clock_timestamp)
R -> DB : INSERT evaluaciones_riesgo RETURNING id
S -> DB : INSERT eventos_auditoria (vía AuditoriaService)
S -> R : porId
R -> DB : SELECT ... JOIN modelos_riesgo
S --> C : EvaluacionResponse
C --> Cliente : 201
@enduml
```

### 8.2 Evaluación vigente e historial

1. `vigente` y `historial` llaman a `exigirIncidente`: `incidenteExiste` (`deleted_at IS NULL`, misma organización). Si no existe, 404 `NO_ENCONTRADO`.
2. `vigente`: `vigenteDe` ordena por `evaluada_at DESC, id` y toma una fila. Sin filas → 404 `NO_EVALUADO`.
3. `historial`: valida paginación (`pagina(...)`, 400 `FILTRO_INVALIDO`), luego `historial` con `LIMIT`/`OFFSET` y `contarHistorial` para el total. Ambas consultas llevan `organizacion_id`. Ambas consultas se ejecutan en una transacción `REPEATABLE_READ` (`RiesgoService.historial`, D40), así que lista y total salen de la misma instantánea (hallazgo #10 corregido; sin prueba de concurrencia).

### 8.3 Modelo y matriz

1. `modelo` → `modeloVigente` → `modeloVigenteDe`: mismo control de ambigüedad y ausencia que en 8.1. Devuelve `ModeloResponse` con `criteriosProbabilidad` y `criteriosImpacto` como JSON (`JsonNode`, parseados con `JsonMapper`).
2. `matriz` → `celdasCompletas`: si el modelo no tiene exactamente 25 celdas, 409 `MODELO_INCOMPLETO`. El servicio **no completa ni inventa** celdas.

### 8.4 Incidentes por nivel (`GET /api/riesgos/incidentes?nivel=`)

1. `porNivel` valida que `nivel` esté en `NIVELES` (BAJO, MEDIO, ALTO, CRITICO) y la paginación. Si no, 400 `FILTRO_INVALIDO`.
2. `RiesgoRepositorio.porNivel`: une `incidentes` (no eliminados) con la evaluación más reciente de cada incidente (`JOIN LATERAL ... ORDER BY evaluada_at DESC, id LIMIT 1`) y filtra por `v.nivel = ?`. Ordena por R descendente.
3. `contarPorNivel` aplica el mismo filtro para el total. Ambas se leen en `REPEATABLE_READ` (`RiesgoService.porNivel`, D40).

Un incidente cuya evaluación más reciente tiene otro nivel no aparece aunque tuviera un nivel anterior distinto. Es el comportamiento esperado de "vigente".

---

### 8.5 Pantalla de riesgos (frontend, 2026-11-09)

Archivos: `frontend/src/features/riesgos/` (`pages/RiesgosPage.tsx`, `components/MatrizRiesgo.tsx`, `components/RiesgoPanel.tsx` en el detalle del incidente, `components/NivelBadge.tsx`, `api/riesgosApi.ts`, `hooks/useRiesgos.ts`, `schemas/riesgoSchema.ts`, `utils/riesgo.ts`). Ruta `/riesgos` protegida con `RequirePermission RIESGOS_LEER`.

- **Modelo:** código, versión, descripción, vigencia y criterios, desde `GET /api/riesgos/modelo`.
- **Matriz 5×5 accesible:** nivel en texto y con icono, no solo en color (`GET /api/riesgos/matriz`).
- **Incidentes por nivel:** el backend exige el parámetro `nivel` (`BAJO`, `MEDIO`, `ALTO`, `CRITICO`); la pantalla usa `CRITICO` por defecto. Requiere `RIESGOS_LEER` y `INCIDENTES_LEER`.
- **Evaluación vigente:** un 404 `NO_EVALUADO` se muestra como «Sin evaluación todavía». Historial paginado.
- **Formulario de evaluación:** solo con `RIESGOS_EVALUAR`.
- **Modelo no configurado:** 409 `MODELO_NO_CONFIGURADO` se muestra como estado vacío («No hay un modelo de riesgo configurado para esta organización»). También hay textos en `i18n` (clave `risk`) para `MODELO_AMBIGUO`, `MODELO_INCOMPLETO` y `MODELO_INCOHERENTE`; no se han visto en navegador.
- **Nota fija:** el nivel oficial lo calcula el servidor; los criterios definitivos están sujetos a aprobación académica. La interfaz no presenta ningún modelo como aprobado.
- **Estado real en laboratorio:** el modelo 5×5 **no está cargado** (R01–R06 sin ejecutar), así que la pantalla muestra el estado vacío. No hay evaluaciones reales que validar.
- **Pruebas:** `riesgos.test.tsx` (14, Vitest con `fetch` simulado). Sin navegador. Recorrido manual R5 en `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md`.
- Decisión: D85. Permisos y relectura: `docs/arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md`.

---

## 9. Seguridad

- **Autenticación.** Sesión opaca en cookie HttpOnly del módulo de seguridad; cada petición revalida la sesión en BD (D6, con el mecanismo actualizado por D99).
- **Autorización.** `@PreAuthorize` por endpoint: `PERM_RIESGOS_LEER` (modelo, matriz, vigente, historial), `PERM_RIESGOS_EVALUAR` (evaluar), y `PERM_RIESGOS_LEER` **y** `PERM_INCIDENTES_LEER` (listado por nivel). Los permisos viven en `permisos` y `rol_permisos`; el bootstrap los asigna al rol ADMIN (decisión D34).
- **Aislamiento por organización.** La organización sale del principal (`UsuarioAutenticado.organizacionId()`), nunca de la petición. Un incidente de otra organización responde 404 `NO_ENCONTRADO` (igual que uno inexistente). Todas las consultas filtran por `organizacion_id`. Probado en `RiesgoServiceTest.incidenteInexistenteOAjenoDa404SinEscribir` y `RiesgosIT.incidenteInexistenteOAjenoDa404`.
- **Validación de entradas.** Bean Validation en `EvaluarRequest`; validación de rangos y paginación en el servicio; la justificación se recorta y se rechaza si queda vacía o solo con controles.
- **DTO separados.** Ningún endpoint devuelve una fila de BD ni una entidad JPA (no existen entidades en este módulo).
- **Inmutabilidad.** El historial no se puede modificar ni borrar desde la aplicación (solo INSERT) y el trigger lo protege en la BD para `UPDATE` y `DELETE`. `TRUNCATE` no está cubierto (hallazgo #5; mitigación prevista en `backend/sql/privilegios_minimos_aplicacion.sql`, sin aplicar).
- **Auditoría.** `RIESGO_EVALUADO` en cada evaluación, en la misma transacción. Las consultas no se auditan.
- **Datos sensibles.** La justificación es texto libre del analista; se guarda en `evaluaciones_riesgo.justificacion` y **no se escribe en la auditoría** (el motivo solo lleva nivel, P e I). Los criterios del modelo se devuelven por la API; no son secretos.
- **Secretos.** Ninguno en código, configuración ni colección Postman (`accessToken*` son variables de ejecución).
- **Errores.** Mensajes fijos en español; no se devuelven valores recibidos ni trazas (`GlobalExceptionHandler`).

---

## 10. Configuración

- **Propiedades:** el módulo no añade claves. Sí cambió una propiedad global, `spring.jackson.deserialization.accept-float-as-int=false` (`application.properties`, D39), que afecta a todos los endpoints con campos numéricos de entrada.
- **Variables de entorno nuevas:** ninguna.
- **Perfiles:** los de siempre. Las pruebas de integración usan `Incidesec_test`.
- **Requisitos en la base:** las tablas `modelos_riesgo`, `matriz_riesgo_celdas` y `evaluaciones_riesgo` deben existir (están en el esquema de 34 tablas, no requieren migración). Los permisos `RIESGOS_*` deben existir en `permisos` y estar asignados al rol de la organización (bootstrap, pendiente).
- **Qué falla si falta algo:**
  - Si faltan los permisos en la BD: 403 `ACCESO_DENEGADO` para ADMIN existentes (el catálogo en código ya los declara).
  - Si no hay modelo vigente: 409 `MODELO_NO_CONFIGURADO` en modelo, matriz y evaluación.
  - Si una tabla de riesgos no existiera: el arranque **no** falla, porque `ddl-auto=validate` solo comprueba entidades JPA y este módulo no tiene entidades. El error aparecería al primer uso como excepción de JDBC (POR VERIFICAR en un entorno sin esas tablas; el esquema oficial sí las define).

---

## 11. Pruebas

| Clase | Tipo | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `RiesgoServiceTest` | Unitaria (Mockito) | Cálculo P×I y nivel de la celda; límites 1 y 5; 404 incidente inexistente o ajeno sin escribir; 409 sin modelo, con modelo incompleto (celda faltante o matriz < 25), con modelo ambiguo; 400 justificación solo de controles; matriz de 25 celdas; celda incoherente; historial y vigente exigen incidente de la organización; 404 `NO_EVALUADO`; 400 filtro de nivel y paginación | 13 | 2026-11-08 (cierre): 13/13 pasan (dentro de 151 unitarias, 0 fallos) | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/surefire/com.incidesec.backend.riesgos.servicio.RiesgoServiceTest.txt` |
| `RiesgosIT` | Integración (MockMvc + PostgreSQL `Incidesec_test`) | 401 y 403; modelo y matriz con 25 celdas; modelo incompleto; listado por nivel exige ambos permisos; consulta por nivel usa la evaluación vigente y aísla organizaciones; límites válidos e inválidos; modelo no vigente no se usa; guarda puntuación, nivel, evaluador, justificación, auditoría y versión; el nivel sale de la BD; reevaluar conserva historial; el historial no se modifica ni borra (trigger); 404 incidente ajeno; cuerpos y parámetros malformados (400); incidente eliminado (404 y excluido de la consulta por nivel); paginación del historial; incidente sin evaluación fuera de la consulta por nivel | 19 | 2026-11-08 (cierre): 19/19 pasan en la suite completa (125/0). Antes de las correcciones: 15/15 | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/failsafe/com.incidesec.backend.riesgos.RiesgosIT.txt`; `reportes/riesgos/` (versión de 15) |
| `IncidentesIT` (regresión de incidentes) | Integración | Sigue pasando tras los cambios de `Permisos` | 16 | 2026-11-08: 16/16 | `reportes/com.incidesec.backend.incidentes.IncidentesIT.txt` |

**Totales (cierre, 2026-11-08).** Unitarias `mvn -B -ntp test`: **151** ejecutadas, 0 fallos, 0 errores, 0 omitidas. Integración `mvn -B -ntp verify -Pintegracion` contra `Incidesec_test`: **125** ejecutadas, 0 fallos, 0 errores, 0 omitidas (`RiesgosIT` 19). La corrección de `InactividadRealIT` (causa en `docs/pruebas/2026-11-08/INFORME_CIERRE_RIESGOS.md` §3) se verificó con `EmisorSesionTest` y con la suite. Detalle en ese informe.

**Comandos para reproducir** (desde `backend/`, PowerShell):

```powershell
mvn -B -ntp test                              # unitarias, sin base de datos (incluye RiesgoServiceTest)
# integración: primero definir INCIDESEC_TEST_DB_URL / INCIDESEC_TEST_DB_USER / INCIDESEC_TEST_DB_PASSWORD (ver backend/README.md §3; ya no hay INCIDESEC_JWT_SECRET)
mvn -B -ntp verify -Pintegracion              # suite de integración completa, solo Incidesec_test
mvn -B -ntp verify -Pintegracion -Dit.test=RiesgosIT   # sugerido, no ejecutado en esta redacción (POR VERIFICAR)
```

Nunca contra `incidesec_dev`: `RiesgosIT` hereda de `IntegracionBase`, que usa las guardas de base de pruebas.

**Qué NO se probó:**
- La colección Postman de riesgos (carpeta `8d`): no ejecutada.
- HTTP real con el servidor arrancado para este módulo.
- Concurrencia real con varios hilos (la serialización por `FOR UPDATE` está en el código, no hay prueba de carrera).
- Ya probados en el cierre (`RiesgosIT`, 19): tipos erróneos (`"abc"`, `2.5`), UUID mal formado, JSON mal formado, nivel en minúsculas, incidente eliminado.
- No probados: 26 celdas (imposible por la PK y los `CHECK` de 1 a 5, según el esquema), `TRUNCATE` (R06 no aplicado) y `ADMIN` tras bootstrap.
- Que `ADMIN` reciba `RIESGOS_*` tras el bootstrap (se lee en el código, `BootstrapService` asigna todo el catálogo; el bootstrap no se ejecutó). En laboratorio A y B, `RIESGOS_*` se concedieron por O02 (2026-11-09; verificado en solo lectura).
- Umbrales del nivel: no hay criterio aprobado que probar.

---

## 12. Postman

Carpeta **`8d. Riesgos - evaluacion y matriz 5x5`** en `backend/postman/IncideSec.postman_collection.json`: **18 peticiones** (contadas en el JSON), con `pm.test`. La colección pasa de 81 a **99** peticiones (conteo de la clave `"method"`) y de 11 a **12** carpetas.

Peticiones (orden de la carpeta):

1. Consultar modelo de riesgo vigente (`GET /api/riesgos/modelo`).
2. Consultar matriz 5x5 (`GET /api/riesgos/matriz`).
3. Evaluar incidente (P=4, I=4) (`POST .../evaluaciones`).
4. Evaluacion vigente del incidente (`GET .../evaluacion-vigente`).
5. Reevaluar incidente (P=2, I=2).
6. Historial de evaluaciones (2 o mas, la mas reciente primero).
7. Incidentes por nivel de riesgo (`GET /api/riesgos/incidentes?nivel=BAJO`).
8. Filtro de nivel invalido (400) (`nivel=EXTREMO`).
9. Probabilidad fuera de rango = 6 (400).
10. Impacto 0 (400).
11. Justificacion vacia (400).
12. Sin permiso RIESGOS_EVALUAR (403) (usa `accessTokenSinPermisos`).
13. Sin permiso RIESGOS_LEER: matriz (403).
14. Sin token (401).
15. Otra organizacion: evaluar incidente ajeno (404) (usa `accessTokenB`).
16. Otra organizacion: historial ajeno (404).
17. Otra organizacion: vigente ajena (404).
18. Probabilidad decimal 2.5 (400) (en la colección va después de «Impacto 0»; añadida en el cierre).

Variables: solo las ya existentes en la colección: `baseUrl`, `accessToken`, `accessTokenB`, `accessTokenSinPermisos` (las rellena el login, como en `8c`) e `incidenteId` (la fija `8b` al crear un incidente). No se añade ninguna variable nueva.

**Precondiciones bloqueantes:**
1. Permisos `RIESGOS_LEER` y `RIESGOS_EVALUAR`: concedidos al ADMIN de laboratorio A y B por O02 (2026-11-09). Otras organizaciones: procedimiento aprobado (no bootstrap masivo).
2. Un modelo vigente con 25 celdas cargado en la organización A por SQL aprobado (pendiente). Sin él, 1 a 6 y 7 dan 409 `MODELO_NO_CONFIGURADO`.
3. Ejecutar `8b` antes para fijar `incidenteId`.

**Orden recomendado:** Login → `8b` (crear incidente) → `8d` → `9` (logout). Las peticiones de `8d` usan `{{incidenteId}}`.

**Estado: NO EJECUTADA** en Postman ni en Newman. La estructura (JSON válido, 18 peticiones en `8d`, `pm.test` presentes) se comprobó leyendo el archivo. Recorrido manual sugerido (no ejecutado): Login → `8b` paso 1 (crear incidente) → `8d` (evaluar, vigente, reevaluar, historial, incidentes por nivel) → `9` (logout). Evidencia de ejecución: ninguna en `docs/pruebas/2026-11-08/postman/`.

---

## 13. Operación y laboratorio

1. Arranque de laboratorio (contra `Incidesec_test`, nunca `incidesec_dev` para pruebas que escriben):
   ```powershell
   cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend"
   .\scripts\iniciar.cmd lab                  # sin bootstrap
   .\scripts\iniciar.cmd lab -Bootstrap       # solo con autorización explícita: añade RIESGOS_* al ADMIN
   ```
   Ver `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`.
2. Carga del modelo: **pendiente de aprobación**. No hay endpoint ni seed en la aplicación. Hay scripts preparados en `backend/sql/riesgos/` (R01 a R06, **no ejecutados ni probados contra PostgreSQL**; procedimiento en su `README.md`, sección A). Requiere SQL aprobado que inserte un modelo `vigente = true` y sus 25 celdas en `modelos_riesgo` y `matriz_riesgo_celdas` para la organización de prueba. Los valores de los niveles deben aprobarse antes (sección 14).
3. Datos de prueba: los que cree la integración (incidentes, evaluaciones, modelos `FIXTURE_IT`) **no se borran** (decisión D24: auditoría y FK RESTRICT impiden borrar). Se identifican por sufijos aleatorios.
4. Verificación rápida sin escribir: `GET /api/riesgos/modelo` debe responder 409 `MODELO_NO_CONFIGURADO` en una organización sin modelo.

---

## 14. Limitaciones, riesgos y pendientes

**Decisiones pendientes**

| Tema | Situación | Qué hace falta |
|---|---|---|
| Umbrales y criterios del modelo | Los niveles BAJO/MEDIO/ALTO/CRITICO por celda **no están aprobados**. Los tests usan el fixture `≤4 BAJO, ≤9 MEDIO, ≤16 ALTO, resto CRITICO`, que **no es decisión aprobada**. Los criterios descriptivos de P e I tampoco están redactados. | Fundamentación metodológica (escala, matriz de referencia) y validación con el responsable del proyecto; texto de criterios. |
| Carga del modelo | No hay alta de modelos en la API. Scripts preparados en `backend/sql/riesgos/` (no ejecutados). | Aprobación de umbrales y del SQL, y respaldo; decidir si el modelo es común o por organización (REFERENCIA §9; el esquema permite ambas). |
| ¿Evaluar incidentes `CERRADO` o `FALSO_POSITIVO`? | Hoy se permite (hallazgo #12). | Decisión de producto. Si se prohíbe, `RiesgoRepositorio.bloquearIncidente` debe filtrar estado (cambio de código). |
| Bootstrap | Los ADMIN creados antes no tienen `RIESGOS_*` (hallazgo #4). Para laboratorio, resuelto por O02 (2026-11-09) en A y B. | Otras organizaciones: procedimiento aprobado. |
| Base permitida del bootstrap (H1, ALTO del auditor) | `BootstrapRunner` compara con `incidesec.bootstrap.bd-permitida`, configurable. No es de riesgos, pero afecta al procedimiento de permisos. | Decidir si queda constante (`Incidesec_test`) o configurable. |
| Privilegios mínimos y `TRUNCATE` | El trigger no cubre `TRUNCATE` (hallazgo #5). | Aprobar `backend/sql/privilegios_minimos_aplicacion.sql` con respaldo. |

**Hallazgos del auditor (auditor-incidesec, solo lectura) y su estado**

| # | Hallazgo | Estado |
|---|---|---|
| 1 | Permiso doble en `porNivel` | Corregido (`RIESGOS_LEER` y `INCIDENTES_LEER`) |
| 2 | Concurrencia en evaluaciones | Corregido (`FOR UPDATE` + `clock_timestamp`); sin prueba de carrera |
| 3 | Modelo ambiguo | Corregido (`MODELO_AMBIGUO`) |
| 4 | Bootstrap y permisos | Laboratorio A y B resuelto con O02 (2026-11-09). Otras organizaciones: pendiente de procedimiento |
| 5 | `TRUNCATE` sin cobertura | Pendiente: R06 preparado (`backend/sql/riesgos/R06_proteger_evaluaciones_truncate_PROPUESTA.sql`), no ejecutado; requiere aprobación. Privilegios mínimos sin aplicar |
| 6 | Sin alta de modelos | Aceptado (carga por SQL aprobado) |
| 8 | Justificación solo de controles | Corregido (`trim()` y 400) |
| 9 | Código `MODELO_INCOHERENTE` | Corregido |
| 10 | Lista y total en dos consultas | Corregido: `REPEATABLE_READ` (D40); sin prueba de concurrencia |
| 11 | Sin idempotencia (doble envío = 2 evaluaciones) | Aceptado; registrado |
| 12 | Se permite evaluar incidentes `CERRADO`/`FALSO_POSITIVO` | Pendiente (decisión de producto) |
| 13 | Entidad de auditoría `evaluacion_riesgo` y motivo sin modelo ni versión | Pendiente (nombre de entidad a decidir) |
| 14 | Repositorio y servicio importan DTO de `web` | Pendiente (violación de capas) |
| 16 | `JSON.readTree` sin captura | Pendiente: un criterio JSON corrupto daría 500 |

Hallazgo 7 y 15 no figuran en la lista del auditor entregada al redactar esta guía (POR VERIFICAR su numeración).

**Riesgos residuales**
- La evaluación no es idempotente; una doble pulsación crea dos evaluaciones (la vigente es la última).
- Lista y total se leen en `REPEATABLE_READ`, pero no hay prueba de concurrencia que lo demuestre.
- Sin prueba de carrera real: la serialización está en código, no demostrada con hilos.
- Sin HTTP real ni Postman: el módulo no está VALIDADO.
- Trabajo futuro: reportes e indicadores, alta de modelos con auditoría, evidencias vinculadas a riesgo, edición de la matriz desde la interfaz (hoy solo se lee).

---

## 15. Defensa académica

1. **¿Qué es el riesgo en este sistema?** Se calcula como R = P × I, con P e I de 1 a 5. El valor R se guarda junto con el nivel que la matriz asigna a esa combinación.
2. **¿Por qué el nivel no se calcula en Java?** Porque los umbrales aún no están aprobados. Si se fijaran en código, cambiar un criterio exigiría un nuevo despliegue. Con la matriz en BD, un cambio es un dato versionado.
3. **¿Qué pasa si la matriz no está completa?** El servicio responde 409 `MODELO_INCOMPLETO` y no inventa celdas.
4. **¿Qué pasa con dos modelos vigentes?** 409 `MODELO_AMBIGUO`. El esquema permite dos códigos vigentes; la aplicación lo trata como error.
5. **¿Cómo se conserva el historial?** `evaluaciones_riesgo` solo admite INSERT; un trigger rechaza `UPDATE` y `DELETE`. La vigente es la de `evaluada_at` más reciente.
6. **¿Por qué `clock_timestamp()`?** `now()` da la hora de inicio de la transacción. Con el bloqueo de la fila del incidente, el orden de `evaluada_at` coincide con el orden de confirmación.
7. **¿Dos evaluaciones simultáneas del mismo incidente?** `FOR UPDATE` las serializa. Es razonamiento de código; no hay prueba de carrera.
8. **¿Por qué `GET /incidentes?nivel=` pide dos permisos?** Devuelve datos de incidentes (código, título, estado). Sin `INCIDENTES_LEER` se filtraría información de otro módulo.
9. **¿Cómo se evita ver datos de otra organización?** La organización sale del principal de la sesión; un recurso ajeno responde 404, igual que uno inexistente.
10. **¿Por qué JDBC y no JPA?** Las consultas usan JSONB, un `LATERAL JOIN` y bloqueo explícito, que se expresan mejor en SQL. La decisión tiene el coste de que `ddl-auto=validate` no revisa estas tablas.
11. **¿Qué no garantiza el módulo?** Idempotencia, aprobación de umbrales, protección contra `TRUNCATE`, validación con usuarios reales.
12. **¿Qué significa "probado" aquí?** Hay 13 unitarias y 19 de integración de riesgos ejecutadas el 2026-11-08 (cierre) con resultado citado. No significa validado: falta Postman, HTTP real y criterio aprobado.
13. **¿Por qué la justificación no se guarda en la auditoría?** La auditoría solo admite literales; la justificación es texto libre, así que se queda en `evaluaciones_riesgo`.
14. **¿Qué pasa si falta el permiso `RIESGOS_EVALUAR`?** 403 `ACCESO_DENEGADO` antes de tocar la base.
15. **¿Hay un límite al tamaño de la paginación?** Sí: 100 elementos por página y 100 000 páginas como máximo.

---

## 16. Checklist de cierre del módulo

- [x] Guía completa (esta plantilla) en `docs/arquitectura/`
- [x] Pruebas unitarias e integración ejecutadas con reportes guardados en `docs/pruebas/2026-11-08/reportes/cierre-riesgos/` (cierre: unitarias 151/0, integración 125/0)
- [ ] Colección Postman actualizada (sí) y **ejecutada** (no)
- [x] Sin secretos en archivos, logs ni capturas
- [x] Esquema respetado (sin columnas ni relaciones inventadas; sin migraciones)
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado (hechos comprobados, pruebas, pendientes, siguiente paso; el hash del commit se registra al commitear)
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado (decisiones D32 a D41)
- [ ] Módulo VALIDADO (no: sin Postman ejecutada, sin HTTP real, sin umbrales aprobados)
