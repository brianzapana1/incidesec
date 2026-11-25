# 06_RIESGOS — Mapa del módulo

> **Estado documental (2026-11-25):** bloque creado sobre el código de `main` en `356406a`. El paquete Java no cambia desde `4a21a7e` (2026-11-08); los scripts desde `8cca4cc` (2026-11-08); el frontend desde `5728ce7` (2026-11-09).
> - El inventario se verificó con `javap -p` (JDK 21, `C:\Program Files\Java\jdk-21\bin\javap.exe`) sobre `backend/target/classes`, compilado el 2026-11-17 20:48, **después** de la última modificación de las fuentes (2026-11-08 19:27). Ver `06_INDICE_METODOS_Y_COBERTURA.md` §0.
> - **Estado del código:** IMPLEMENTADO. Hay pruebas automatizadas (`ARCHIVOS/07_PRUEBAS.md`); **en esta tarea no se ejecutó ninguna**.
> - **Modelo de riesgo:** **no cargado y no aprobado** (R01–R06 preparados, no ejecutados; `docs/academico/PROPUESTA_MODELO_RIESGO.md` es una propuesta). Sin él, el módulo responde `409 MODELO_NO_CONFIGURADO`.
> - **No VALIDADO** con HTTP real, navegador ni Postman.

## 1. Qué es el paquete `riesgos` (y qué no es)

El paquete `com.incidesec.backend.riesgos` implementa la **evaluación de riesgo de incidentes** (RF-07) y la **matriz 5×5** (RF-08). Un usuario autorizado indica para un incidente una **probabilidad** (1–5), un **impacto** (1–5) y una justificación; el sistema guarda una evaluación nueva con el **nivel** (BAJO, MEDIO, ALTO o CRITICO) que dice la celda `(P, I)` del **modelo vigente** de la organización.

Regla del proyecto: **el riesgo oficial lo calcula el backend**, y **los modelos no aprobados no se presentan como aprobados**. Aquí se cumple así: Java no tiene umbrales (D33), el nivel lo exige la base con una FK de cinco columnas, y la interfaz siempre muestra la nota de aprobación pendiente (D85).

| Tema | Dónde vive realmente | Documentación |
|---|---|---|
| Incidentes (tabla `incidentes`, estado, borrado lógico) | Módulo `incidentes` | `03_INCIDENTES` (pendiente) |
| Sesión, permisos `PERM_*`, `ApiException`, `GlobalExceptionHandler`, auditoría | `seguridad` | `../01_SEGURIDAD/ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md`, `10_ERRORES_Y_AUDITORIA.md` |
| `configuracion_organizacion` (incluye `modelo_riesgo_predeterminado_id`, sin uso) | `organizaciones` | `../02_ORGANIZACIONES/01_INVENTARIO_Y_RESPONSABILIDADES.md` |
| Lectura de riesgos por el asistente | `ia/repositorio/ChatRepositorio`, `IaRepositorio` | `10_IA_BACKEND` (pendiente); resumen en `03_FLUJOS_COMPLETOS.md` R-10 |

**Lo que el módulo NO hace:**
- no crea, edita ni activa modelos (scripts manuales, D34 y D41);
- no modifica ni borra evaluaciones (historial solo de inserción);
- no comprueba el estado del incidente ni genera acciones de seguimiento o notificaciones (H-RIE-10);
- no usa `modelo_riesgo_predeterminado_id` (H-RIE-07).

## 2. Arquitectura del módulo

```mermaid
flowchart LR
  FE["Frontend features/riesgos<br>(riesgosApi, useRiesgos, RiesgosPage, RiesgoPanel)"] -- "HTTPS + cookie de sesión<br>+ X-XSRF-TOKEN en el POST" --> C
  subgraph RIE["Paquete riesgos (4 archivos)"]
    C["web/RiesgoController<br>/api/riesgos"]
    D["web/dto/RiesgoDtos<br>(6 records: solo datos)"]
    S["servicio/RiesgoService<br>@Transactional"]
    R["repositorio/RiesgoRepositorio<br>(JdbcTemplate, SQL a mano)"]
  end
  C --> S
  C -.usa tipos.-> D
  S --> R
  R -.construye.-> D
  S -- "AuditoriaService.registrarAtomico<br>ApiException, PaginaResponse" --> SEG["seguridad"]
  R -- "JDBC" --> DB[("PostgreSQL<br>modelos_riesgo, matriz_riesgo_celdas,<br>evaluaciones_riesgo (V1)<br>+ lectura y FOR UPDATE de incidentes")]
  IA["ia (SQL propio)"] -.-> DB
  SQL["backend/sql/riesgos R01–R06<br>(psql manual, no ejecutados)"] -.-> DB
```

## 3. Endpoints

Base: **`/api/riesgos`**.

| Método y ruta | Autorización | Servicio | Respuesta correcta | Errores propios |
|---|---|---|---|---|
| `GET /modelo` | `PERM_RIESGOS_LEER` | `modeloVigente` | `200 ModeloResponse` | `409 MODELO_AMBIGUO`, `409 MODELO_NO_CONFIGURADO` |
| `GET /matriz` | `PERM_RIESGOS_LEER` | `matriz` | `200 MatrizResponse` (25 celdas) | Los anteriores y `409 MODELO_INCOMPLETO` |
| `GET /incidentes?nivel=&pagina=&tamano=` | `PERM_RIESGOS_LEER` y `PERM_INCIDENTES_LEER` | `porNivel` | `200 PaginaResponse<IncidenteRiesgoResumen>` | `400 FILTRO_INVALIDO` |
| `POST /incidentes/{id}/evaluaciones` | `PERM_RIESGOS_EVALUAR` | `evaluar` | `201 EvaluacionResponse` | `400 VALIDACION_FALLIDA`, `400 SOLICITUD_INVALIDA`, `404 NO_ENCONTRADO`, `409 MODELO_AMBIGUO`, `MODELO_NO_CONFIGURADO`, `MODELO_INCOMPLETO`, `MODELO_INCOHERENTE` |
| `GET /incidentes/{id}/evaluacion-vigente` | `PERM_RIESGOS_LEER` | `vigente` | `200 EvaluacionResponse` | `404 NO_ENCONTRADO`, `404 NO_EVALUADO` |
| `GET /incidentes/{id}/evaluaciones?pagina=&tamano=` | `PERM_RIESGOS_LEER` | `historial` | `200 PaginaResponse<EvaluacionResponse>` | `400 FILTRO_INVALIDO`, `404 NO_ENCONTRADO` |

Comunes (los pone `seguridad`): `401` sin sesión, `403 ACCESO_DENEGADO` sin el permiso, `403` por CSRF en el `POST`, `400 SOLICITUD_INVALIDA` si `{id}` no es UUID. **Ningún endpoint recibe un `organizacionId`.**

## 4. Ciclo de una evaluación

```mermaid
stateDiagram-v2
  [*] --> SinEvaluar: incidente creado (vigente → 404 NO_EVALUADO)
  SinEvaluar --> Evaluado: RiesgoService.evaluar<br>(INSERT, nivel de la celda)
  Evaluado --> Evaluado: reevaluar (INSERT nueva;<br>la anterior queda en el historial)
  Evaluado --> Oculto: incidente con deleted_at<br>(lecturas → 404; filas conservadas)
```

- Las evaluaciones no tienen estados: la **vigente** es la más reciente (`ORDER BY evaluada_at DESC, id`).
- El modelo tiene su propio eje: una versión está `vigente` o no (R02), y cada evaluación conserva la suya.

## 5. Documentos del bloque

| Documento | Contenido |
|---|---|
| `01_INVENTARIO_Y_RESPONSABILIDADES.md` | Archivos, tipos, responsabilidades, tablas, permisos, frontend y pruebas |
| `02_MAPA_DE_DEPENDENCIAS.md` | Dependencias internas, salientes y entrantes, verificadas con `import` y `grep` |
| `03_FLUJOS_COMPLETOS.md` | **Documento central de conexiones:** R-00 a R-10 |
| `04_HALLAZGOS.md` | H-04 reverificado (H-RIE-03) y H-RIE-01 a H-RIE-13, sin corregir |
| `05_PREGUNTAS_DE_DEFENSA.md` | 16 preguntas con respuestas verificadas |
| `06_INDICE_METODOS_Y_COBERTURA.md` | Los 11 tipos y los 36 métodos y constructores explícitos |
| `07_CONCEPTOS_CLAVE.md` | 29 conceptos con los 10 puntos |
| `ARCHIVOS/01_REPOSITORIO.md` | `RiesgoRepositorio` (15, 5 lambdas, `ModeloFila`) |
| `ARCHIVOS/02_SERVICIO.md` | `RiesgoService` (13, 3 lambdas) |
| `ARCHIVOS/03_CONTROLADOR.md` | `RiesgoController` (7) |
| `ARCHIVOS/04_DTOS.md` | `RiesgoDtos` y sus 6 records |
| `ARCHIVOS/05_SQL_TABLAS_Y_SCRIPTS.md` | Tres tablas de V1, columna predeterminada y R01–R06 |
| `ARCHIVOS/06_FRONTEND.md` | 9 archivos de `features/riesgos`, ruta, navegación y panel |
| `ARCHIVOS/07_PRUEBAS.md` | `RiesgoServiceTest` (13), `RiesgosIT` (19), `RbacModulosNuevosIT` (5), `riesgos.test.tsx` (14) y Postman `8d` |

## 6. Regla de sincronización

Cualquier cambio en `backend/src/main/java/com/incidesec/backend/riesgos/**`, en `backend/sql/riesgos/**`, en las tablas de riesgo de V1 o en `frontend/src/features/riesgos/**` se refleja con `/doc-sync-incidesec` en la sección del método en `ARCHIVOS/`, su fila en `06_INDICE_METODOS_Y_COBERTURA.md` y el flujo afectado en `03_FLUJOS_COMPLETOS.md`. Si cambia `evaluaciones_riesgo` o la definición de «vigente», revisar también `ia/repositorio/ChatRepositorio` e `IaRepositorio` (H-RIE-02).

## 7. Cierre para la defensa

**Explicación oral (~1 minuto).** «El módulo `riesgos` registra evaluaciones de riesgo de incidentes con probabilidad, impacto y justificación, y muestra la matriz cinco por cinco. El nivel no lo decide Java ni la interfaz: sale de la celda del modelo vigente guardado en PostgreSQL, y una clave foránea impide guardar otro. Cada reevaluación es una fila nueva; la vigente es la más reciente y el historial no se puede modificar. Todo se filtra por la organización de la sesión. El modelo de umbrales es una propuesta todavía no aprobada ni cargada, por eso hoy responde 409 y la interfaz lo explica sin presentarlo como aprobado.»

**Preguntas difíciles.**
1. *¿Dónde están los umbrales?* En las filas de `matriz_riesgo_celdas` de cada versión del modelo; la propuesta está en R01, no ejecutado.
2. *¿Qué pasa con evaluaciones viejas al cambiar el modelo?* Conservan su versión.
3. *¿El módulo funciona hoy en el laboratorio?* El código sí; sin modelo cargado responde `409 MODELO_NO_CONFIGURADO`.
4. *¿Quién más lee estos datos?* El asistente de IA, con SQL propio.

**Errores conceptuales a evitar.**
- Decir que el modelo está aprobado o cargado.
- Decir que la interfaz calcula el nivel.
- Confundir «vigente» (dato) con «aprobado» (decisión académica).
