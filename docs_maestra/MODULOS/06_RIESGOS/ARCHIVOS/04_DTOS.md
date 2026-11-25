# 06_RIESGOS — `RiesgoDtos`

> Código: `backend/src/main/java/com/incidesec/backend/riesgos/web/dto/RiesgoDtos.java` (44 líneas). Verificado el 2026-11-25 en `main` (`356406a`) y con `javap -p` sobre las 7 clases (`RiesgoDtos` y `RiesgoDtos$EvaluarRequest`, `$ModeloResponse`, `$CeldaResponse`, `$MatrizResponse`, `$EvaluacionResponse` y `$IncidenteRiesgoResumen`).
>
> Plantilla A–J como en `01_REPOSITORIO.md`. Conceptos en negrita: `../07_CONCEPTOS_CLAVE.md`.

## 0. El archivo

- **Dónde vive:** `com.incidesec.backend.riesgos.web.dto`.
- **Por qué:** los DTO de la API van en `web/dto` y son **records** (`CLAUDE.md`: «DTO (records)», «las entidades nunca salen por la API»). Javadoc de la clase (línea 15): «DTO de la API de riesgos. Nunca se exponen entidades ni filas de BD.»
- **Responsabilidad:** definir el contrato JSON: 1 record de entrada (`EvaluarRequest`) y 5 de salida.
- **Quién los usa:** `RiesgoController` (tipos de parámetro y retorno), `RiesgoService` (lee `EvaluarRequest`, construye `ModeloResponse` y `MatrizResponse`), `RiesgoRepositorio` (construye `CeldaResponse`, `EvaluacionResponse` e `IncidenteRiesgoResumen`; H-RIE-03), las pruebas y, como espejo en TypeScript, `frontend/src/features/riesgos/types.ts`.
- **A quién llaman:** a nadie. Los records **no ejecutan lógica**: las anotaciones de **Bean Validation** las evalúa Spring MVC por `@Valid`.
- **Controles de seguridad:** ningún record de salida contiene `organizacion_id`; el de entrada no tiene campos para el nivel, el valor, la organización ni el evaluador (no se pueden inyectar desde el cliente).

### 0.1 Imports (líneas 3–13)

| Línea | Elemento | Uso |
|---:|---|---|
| 3 | `java.time.Instant` | Fechas de salida |
| 4 | `java.util.List` | `MatrizResponse.celdas` |
| 5 | `java.util.UUID` | Identificadores |
| 7–12 | `@Max`, `@Min`, `@NotBlank`, `@NotNull`, `@Pattern`, `@Size` | Restricciones de `EvaluarRequest` |
| 13 | `tools.jackson.databind.JsonNode` | Criterios JSON libres en `ModeloResponse` |

### 0.2 Miembros implícitos de los 6 records

Según `javap -p`, cada record tiene sus campos `private final`, **un constructor canónico**, `toString`, `hashCode` y `equals` (`final`) y un **accesor** por componente. **Ninguno está escrito**: son miembros implícitos y no se cuentan (`01_INVENTARIO_Y_RESPONSABILIDADES.md` §1).

| Record | Componentes (= accesores) | Constructor canónico |
|---|---:|---|
| `EvaluarRequest` | 3 | `(Integer, Integer, String)` |
| `ModeloResponse` | 7 | `(UUID, String, int, String, JsonNode, JsonNode, Instant)` |
| `CeldaResponse` | 5 | `(int, int, int, String, int)` |
| `MatrizResponse` | 2 | `(ModeloResponse, List<CeldaResponse>)` |
| `EvaluacionResponse` | 12 | `(UUID, UUID, UUID, String, int, UUID, int, int, int, String, String, Instant)` |
| `IncidenteRiesgoResumen` | 9 | `(UUID, String, String, String, int, int, int, String, Instant)` |
| **Total** | **38 accesores** | **6 constructores**; más 18 `toString`/`hashCode`/`equals` |

El `toString` implícito de `EvaluarRequest` incluye la justificación (texto libre del usuario). No se encontró ningún log que lo imprima (`grep -rn "log\." backend/src/main/java/com/incidesec/backend/riesgos` no devuelve resultados); no contiene secretos.

## 1. `public final class RiesgoDtos` y `private RiesgoDtos()` (líneas 16–19)

- **A.** Clase contenedora `final` con constructor **privado** vacío (el único miembro explícito del archivo).
- **B.** Agrupar los records del módulo en un solo archivo e impedir instancias.
- **C.** Ninguna. **D.** Cuerpo vacío. **E.** Nadie lo llama. **F.** No aplica. **G.** No aplica.
- **H.** Patrón de clase de utilidad: los tipos se usan como `RiesgoDtos.EvaluarRequest`.
- **I.** No aplica.
- **J.** «¿Por qué no un archivo por record?» Convención del proyecto (`AgenteDtos`, `Dtos` de seguridad).

## 2. `record EvaluarRequest(Integer probabilidad, Integer impacto, String justificacion)` (líneas 21–25)

- **A.** Record de entrada del `POST …/evaluaciones`.
- **B.** Transportar la evaluación que propone el usuario.
- **C.** Componentes y restricciones:
  - `@NotNull @Min(1) @Max(5) Integer probabilidad`: `Integer` (no `int`) para que la **ausencia** del campo sea `null` y la detecte `@NotNull`; con `int` llegaría un `0` silencioso;
  - `@NotNull @Min(1) @Max(5) Integer impacto`: igual;
  - `@NotBlank @Size(max = 4000) @Pattern(regexp = "[^\u0000]*") String justificacion`: no nula ni formada solo por espacios en blanco, como máximo 4000 caracteres, y sin el carácter NUL. En el código fuente, `\u0000` dentro del literal es un **escape Unicode** que el compilador convierte en el carácter NUL antes de compilar; la expresión regular resultante es «cualquier cantidad de caracteres distintos de NUL». PostgreSQL rechaza NUL en `TEXT`; aquí se responde `400` antes.
- **D.** Sin lógica.
- **E.** Lo deserializa Jackson a partir del JSON; lo valida Spring por `@Valid` en `RiesgoController.evaluar`; lo lee `RiesgoService.evaluar`.
- **F.** Si una restricción falla: `400 VALIDACION_FALLIDA` con los **nombres** de los campos (nunca los valores).
- **G.** `{"probabilidad": 3, "impacto": 3, "justificacion": "a\u0000b"}` → `400` (`RiesgosIT.limitesValidosEInvalidos`).
- **H.** Dos capas de validación: este record (forma) y el servicio (recorte con `trim()`, que también elimina caracteres de control que `@NotBlank` acepta; `02_SERVICIO.md` §4). La tercera capa es la base: `CHECK (btrim(justificacion) <> '')`.
- **I.** `RiesgosIT.limitesValidosEInvalidos` (`0`, `6`, `-1`, `"   "`, 4001 caracteres, NUL, sin `probabilidad`, sin `justificacion`) y `cuerposYParametrosMalformadosDan400`.
- **J.** «¿Por qué un decimal da 400?» Por `spring.jackson.deserialization.accept-float-as-int=false` (D39), no por este record.

## 3. `record ModeloResponse(UUID id, String codigo, int version, String descripcion, JsonNode criteriosProbabilidad, JsonNode criteriosImpacto, Instant vigenteDesde)` (líneas 27–29)

- **A.** Record de salida de `GET /modelo` y parte de `MatrizResponse`.
- **B.** Describir el modelo vigente.
- **C.** `id`, `codigo`, `version` (de `version_modelo`), `descripcion` (puede ser `null`), los dos criterios como **JSON libre** y `vigenteDesde`.
- **D.** Sin lógica. **E.** Lo construye `RiesgoService.aModelo`. **F.** JSON con los criterios anidados.
- **G.** `{"codigo":"RIESGO_5X5","version":1,"descripcion":"PROPUESTA v1 (pendiente de aprobacion)…", "criteriosProbabilidad":{"1":{"nombre":"Muy baja",…}}, …}` si se cargara R01.
- **H.** No incluye el campo `vigente` (siempre sería `true`) ni ningún indicador de «aprobado»: la base no guarda la aprobación académica.
- **I.** `RiesgosIT.modeloYMatrizDevuelven25CeldasConCriteriosYVersion`.
- **J.** «¿Cómo sabe la interfaz si el modelo está aprobado?» No lo sabe; por eso siempre muestra la advertencia (`06_FRONTEND.md` §5).

## 4. `record CeldaResponse(int probabilidad, int impacto, int valor, String nivel, int prioridad)` (líneas 31–32)

- **A.** Record de salida (una celda de la matriz) y transporte interno entre repositorio y servicio.
- **B.** Una combinación `(P, I)` con su valor, nivel y prioridad.
- **C.** Cinco componentes primitivos y el `nivel` como texto.
- **D.** Sin lógica. **E.** Lo crea `lambda$celdas$2` del repositorio; lo leen `RiesgoService.evaluar` y `celdasCompletas`, y `MatrizRiesgo.tsx`. **F.** JSON plano.
- **G.** `{"probabilidad":4,"impacto":5,"valor":20,"nivel":"CRITICO","prioridad":1}`.
- **H.** `prioridad` (1–4 por `CHECK`) se transporta pero **no lo usa** ni el backend ni la interfaz (`grep -rn "prioridad" frontend/src/features/riesgos` solo la encuentra en `types.ts` y en la prueba).
- **I.** `RiesgosIT.modeloYMatriz…` (25 celdas); `RiesgoServiceTest` la usa como dato de *fixture*.
- **J.** «¿Para qué sirve la prioridad?» Según el comentario de R01 (línea 9), ordenaría la atención (CRITICO = 1); hoy es un dato sin consumidor.

## 5. `record MatrizResponse(ModeloResponse modelo, List<CeldaResponse> celdas)` (líneas 34–35)

- **A.** Record de salida de `GET /matriz`. **B.** Modelo y sus 25 celdas en una sola respuesta. **C.** Dos componentes. **D.** Sin lógica. **E.** Lo construye `RiesgoService.matriz`; lo lee `RiesgosPage`. **F.** JSON anidado.
- **G.** `{"modelo":{…},"celdas":[…25…]}`.
- **H.** Repite el modelo para que la matriz se pueda mostrar sin pedir `/modelo`.
- **I.** `RiesgosIT.modeloYMatriz…` (`$.celdas.length() = 25`, `$.modelo.codigo`).
- **J.** Trivial.

## 6. `record EvaluacionResponse(UUID id, UUID incidenteId, UUID modeloId, String modeloCodigo, int versionModelo, UUID evaluadorId, int probabilidad, int impacto, int valor, String nivel, String justificacion, Instant evaluadaAt)` (líneas 37–39)

- **A.** Record de salida de `POST …/evaluaciones`, `GET …/evaluacion-vigente` y de cada elemento del historial.
- **B.** Una evaluación con la **versión del modelo** con la que se hizo.
- **C.** 12 componentes; `modeloCodigo` y `versionModelo` vienen del `JOIN` con `modelos_riesgo`.
- **D.** Sin lógica. **E.** Lo construye el `RowMapper` `EVAL`. **F.** JSON plano.
- **G.** `{"valor":20,"nivel":"CRITICO","modeloCodigo":"FIXTURE_IT","versionModelo":1,…}`.
- **H.** **Trazabilidad**: cada evaluación dice qué versión del modelo la produjo; si se activa una versión nueva, las anteriores conservan la suya.
- **I.** `RiesgosIT.evaluarGuarda…` (comprueba `valor`, `nivel`, `evaluadorId`, `justificacion`, `modeloId` y `versionModelo`).
- **J.** «¿Expone el correo del evaluador?» No: solo su UUID; la interfaz muestra los 8 primeros caracteres.

## 7. `record IncidenteRiesgoResumen(UUID incidenteId, String codigo, String titulo, String estado, int probabilidad, int impacto, int valor, String nivel, Instant evaluadaAt)` (líneas 41–43)

- **A.** Record de salida de `GET /incidentes`.
- **B.** Un incidente con los datos de su evaluación vigente.
- **C.** 9 componentes: 4 del incidente y 5 de la evaluación.
- **D.** Sin lógica. **E.** Lo construye `lambda$porNivel$4`. **F.** JSON plano.
- **G.** `{"incidenteId":"…","codigo":"INC-000007","titulo":"…","estado":"NUEVO","valor":20,"nivel":"CRITICO",…}`.
- **H.** Contiene `codigo`, `titulo` y `estado` del incidente: por eso el endpoint exige también `INCIDENTES_LEER` (D35).
- **I.** `RiesgosIT.consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones` (`$.contenido[0].incidenteId`).
- **J.** «¿Por qué no trae la justificación?» Para la lista basta el nivel y el valor; la justificación se ve en el detalle.

## 8. Cierre para la defensa

**Explicación oral (~1 minuto).** «`RiesgoDtos` define el contrato JSON del módulo: una entrada y cinco salidas, todas records sin lógica. La entrada solo admite probabilidad e impacto enteros de 1 a 5 y una justificación no vacía de hasta 4000 caracteres sin NUL; no tiene campos para el nivel ni la organización, así que el cliente no puede imponerlos. Las salidas nunca incluyen la organización, y cada evaluación lleva el código y la versión del modelo que la calculó.»

**Preguntas difíciles.**
1. *¿Por qué `Integer` y no `int` en la entrada?* Para distinguir «campo ausente» (`null` → `400`) de «cero».
2. *¿Dónde se valida?* En Spring MVC por `@Valid`, antes del servicio; los records solo declaran las reglas.
3. *¿Qué campo de salida no usa nadie?* `CeldaResponse.prioridad`.

**Errores conceptuales a evitar.**
- Decir que los DTO «validan» o «llaman» al servicio.
- Contar los accesores implícitos como métodos escritos.
