# 06_RIESGOS — Flujos completos

> **Único documento de flujos del módulo.** Todas las llamadas se verificaron contra el código de `main` en `356406a` el 2026-11-25.
> - Los DTO aparecen como **datos transportados**, nunca como ejecutores.
> - La validación `@Valid` la ejecuta Spring MVC; la autorización `@PreAuthorize`, el proxy de seguridad por métodos de Spring.
> - Las transacciones las abre el proxy de `@Transactional` alrededor de cada método público de `RiesgoService`.
>
> Estado: **IMPLEMENTADO**, con pruebas automatizadas existentes (`ARCHIVOS/07_PRUEBAS.md`), **no ejecutadas en esta tarea**. **No VALIDADO**: sin modelo real cargado, sin HTTP real ni Postman ejecutada.

## 0. Tipos de comunicación

| Marca | Significado |
|---|---|
| [HTTP] | Petición REST del navegador (`peticion` de `frontend/src/shared/api/http.ts`) con la cookie de sesión HttpOnly y, en el `POST`, la cabecera `X-XSRF-TOKEN` |
| [JAVA] | Llamada a un método dentro del monolito |
| [SQL] | Sentencia contra PostgreSQL por `JdbcTemplate` |
| [TRIGGER/FK] | Comprobación que PostgreSQL hace sola en la misma sentencia |
| [PSQL] | Script ejecutado a mano con `psql` (fuera de la aplicación) |

## R-00. Recorrido común de una petición (antes del controlador)

```mermaid
sequenceDiagram
  participant B as Navegador (riesgosApi vía shared/api/http.ts)
  participant F as Cadena de filtros (SesionCookieFilter)
  participant MVC as DispatcherServlet
  participant P as Proxy de @PreAuthorize
  participant C as RiesgoController
  participant T as Proxy de @Transactional
  participant S as RiesgoService
  B->>F: [HTTP] cookie de sesión + X-XSRF-TOKEN (solo en el POST)
  F->>F: CSRF y sesión opaca validada en la BD (401 sin sesión)
  F->>MVC: UsuarioAutenticado + autoridades PERM_* (leídas de la BD en cada petición)
  MVC->>MVC: convierte {id} a UUID y pagina/tamano a Integer (400 SOLICITUD_INVALIDA)
  MVC->>MVC: deserializa EvaluarRequest (400 SOLICITUD_INVALIDA si el JSON es ilegible o 2.5) y @Valid (400 VALIDACION_FALLIDA)
  MVC->>P: invoca el handler
  P->>P: hasAuthority('PERM_RIESGOS_…') (403 ACCESO_DENEGADO)
  P->>C: método con @AuthenticationPrincipal actor
  C->>T: [JAVA] servicio.<operación>(actor, …)
  T->>S: abre la transacción (readOnly salvo evaluar; REPEATABLE_READ en historial y porNivel)
```

Detalle de la cadena en `../01_SEGURIDAD/03_FLUJOS_COMPLETOS.md`. **POR_VERIFICAR:** el orden observable entre `@Valid` (`400`) y `@PreAuthorize` (`403`); las pruebas de `403` envían cuerpos válidos.

## R-01. Consultar el modelo vigente (`GET /api/riesgos/modelo`)

```mermaid
sequenceDiagram
  participant UI as RiesgosPage / FormEvaluar → useModelo → riesgosApi.modelo
  participant C as RiesgoController.modelo
  participant S as RiesgoService
  participant R as RiesgoRepositorio
  participant DB as PostgreSQL
  UI->>C: [HTTP] GET /api/riesgos/modelo
  C->>S: [JAVA] modeloVigente(actor)
  S->>S: modeloVigenteDe(org)
  S->>R: [JAVA] contarModelosVigentes(org)
  R->>DB: [SQL] SELECT count(*) FROM modelos_riesgo WHERE organizacion_id = ? AND vigente
  alt más de 1
    S-->>C: 409 MODELO_AMBIGUO
  end
  S->>R: [JAVA] modeloVigente(org)
  R->>DB: [SQL] SELECT id, codigo, version_modelo, …, criterios_*::text … WHERE organizacion_id = ? AND vigente ORDER BY vigente_desde DESC, id LIMIT 1
  alt ninguno
    S-->>C: 409 MODELO_NO_CONFIGURADO
  end
  R-->>S: ModeloFila (criterios como texto)
  S->>S: aModelo: JSON.readTree(criterios) → ModeloResponse
  S-->>UI: 200 ModeloResponse
```

1. **Quién inicia:** `RiesgosPage` al montar y `RiesgoPanel.FormEvaluar` (para las etiquetas de las opciones).
2. **Datos que viajan:** ninguno de entrada; sale `ModeloResponse` (sin `organizacion_id`).
3. **Estado actual del laboratorio:** `409 MODELO_NO_CONFIGURADO` (modelo sin cargar); la página muestra el estado vacío.

## R-02. Consultar la matriz 5×5 (`GET /api/riesgos/matriz`)

```mermaid
sequenceDiagram
  participant UI as RiesgosPage → useMatriz → riesgosApi.matriz
  participant S as RiesgoService.matriz
  participant R as RiesgoRepositorio
  participant DB as PostgreSQL
  UI->>S: [HTTP→JAVA] GET /api/riesgos/matriz → matriz(actor)
  S->>S: modeloVigenteDe(org) (como R-01: 409 AMBIGUO o NO_CONFIGURADO)
  S->>R: [JAVA] celdas(m.id())
  R->>DB: [SQL] SELECT probabilidad, impacto, valor, nivel, prioridad FROM matriz_riesgo_celdas WHERE modelo_id = ? ORDER BY probabilidad, impacto
  Note over R,DB: sin filtro de organización: el modelo ya es de la sesión (H-RIE-01)
  alt size != 25
    S-->>UI: 409 MODELO_INCOMPLETO
  end
  S-->>UI: 200 MatrizResponse(aModelo(m), 25 celdas)
  UI->>UI: MatrizRiesgo dibuja la tabla (P=5 arriba) con NivelBadge (texto + icono)
```

## R-03. Evaluar un incidente (`POST /api/riesgos/incidentes/{id}/evaluaciones`)

```mermaid
sequenceDiagram
  participant UI as FormEvaluar.enviar → useEvaluar.mutateAsync → riesgosApi.evaluar
  participant C as RiesgoController.evaluar
  participant S as RiesgoService.evaluar (@Transactional)
  participant R as RiesgoRepositorio
  participant A as AuditoriaService
  participant DB as PostgreSQL
  UI->>UI: evaluacionSchema (Zod): P e I "1".."5", justificación 1..4000 sin NUL
  UI->>C: [HTTP] POST {probabilidad, impacto, justificacion} + X-XSRF-TOKEN
  C->>C: @Valid EvaluarRequest; PERM_RIESGOS_EVALUAR
  C->>S: [JAVA] evaluar(actor, id, req)
  S->>S: justificacion.trim(); vacía → 400 VALIDACION_FALLIDA
  S->>R: [JAVA] bloquearIncidente(org, id)
  R->>DB: [SQL] SELECT 1 FROM incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL FOR UPDATE
  alt sin fila
    S-->>C: 404 NO_ENCONTRADO
  end
  S->>S: modeloVigenteDe(org) (409 AMBIGUO / NO_CONFIGURADO)
  S->>R: [JAVA] celda(m.id(), p, i) → celdas(m.id()) + filtro en memoria
  alt sin celda
    S-->>C: 409 MODELO_INCOMPLETO
  end
  S->>S: celda.valor() != p*i → 409 MODELO_INCOHERENTE
  S->>R: [JAVA] insertar(org, id, m.id(), usuario, p, i, celda.valor(), celda.nivel(), justificacion)
  R->>DB: [SQL] INSERT INTO evaluaciones_riesgo (…, evaluada_at) VALUES (…, clock_timestamp()) RETURNING id
  DB->>DB: [TRIGGER/FK] 3 FK compuestas por organización + FK (modelo_id, P, I, valor, nivel) → celda + CHECK btrim
  S->>A: [JAVA] registrarAtomico(org, usuario, "RIESGO_EVALUADO", "evaluacion_riesgo", id, "NIVEL:…,P:…,I:…")
  A->>DB: [SQL] INSERT eventos_auditoria (misma transacción)
  S->>R: [JAVA] porId(org, id)
  R->>DB: [SQL] EVAL_SELECT WHERE e.organizacion_id = ? AND e.id = ?
  S-->>C: EvaluacionResponse
  C-->>UI: 201
  UI->>UI: invalidateQueries(['riesgos']) y (['incidentes','acciones',id]); reset; «Evaluación registrada.»
```

**Paso a paso resumido:** 1) el navegador valida con Zod; 2) Spring valida y autoriza; 3) el servicio recorta y comprueba la justificación; 4) bloquea el incidente (o `404`); 5) exige un único modelo vigente; 6) obtiene la celda (o `409`); 7) comprueba P × I; 8) inserta con el nivel **de la celda**; 9) audita en la misma transacción; 10) relee y responde `201`; 11) el frontend invalida la caché y relee la vigente y el historial.

**Errores y respuestas:** `400` (Zod en el cliente, `SOLICITUD_INVALIDA` o `VALIDACION_FALLIDA` en el servidor), `401`, `403` (permiso o CSRF), `404 NO_ENCONTRADO`, `409 MODELO_AMBIGUO`, `MODELO_NO_CONFIGURADO`, `MODELO_INCOMPLETO`, `MODELO_INCOHERENTE`. Si dos usuarios evalúan a la vez, el segundo **espera** en el `FOR UPDATE` y su `evaluada_at` es posterior.

**Lo que no ocurre:** no se crea una acción de seguimiento ni una notificación; no se comprueba el estado del incidente (H-RIE-10).

## R-04. Evaluación vigente (`GET …/{id}/evaluacion-vigente`)

```mermaid
sequenceDiagram
  participant UI as RiesgoPanel → useEvaluacionVigente → riesgosApi.vigente
  participant S as RiesgoService.vigente
  participant R as RiesgoRepositorio
  participant DB as PostgreSQL
  UI->>S: [HTTP→JAVA] GET …/evaluacion-vigente → vigente(actor, id)
  S->>R: [JAVA] incidenteExiste(org, id)
  R->>DB: [SQL] SELECT EXISTS (… incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL)
  alt false
    S-->>UI: 404 NO_ENCONTRADO
  end
  S->>R: [JAVA] vigenteDe(org, id)
  R->>DB: [SQL] EVAL_SELECT WHERE … ORDER BY e.evaluada_at DESC, e.id LIMIT 1
  alt vacío
    S-->>UI: 404 NO_EVALUADO → «Sin evaluación todavía»
  end
  S-->>UI: 200 EvaluacionResponse → Detalle (NivelBadge, P×I, modelo vN, evaluador, fecha)
```

## R-05. Historial (`GET …/{id}/evaluaciones?pagina=&tamano=`)

```mermaid
sequenceDiagram
  participant UI as RiesgoPanel → useHistorialRiesgo(id, pagina) → riesgosApi.historial(id, pagina, 5)
  participant S as RiesgoService.historial (REPEATABLE_READ)
  participant R as RiesgoRepositorio
  UI->>S: [HTTP→JAVA] historial(actor, id, pagina, 5)
  S->>R: [JAVA] incidenteExiste (404)
  S->>S: pagina(pagina, tamano) (400 FILTRO_INVALIDO)
  S->>R: [JAVA] historial(org, id, tam, pag*tam) → SQL … ORDER BY e.evaluada_at DESC, e.id LIMIT ? OFFSET ?
  S->>R: [JAVA] contarHistorial(org, id) → SQL count(*) (misma instantánea)
  S-->>UI: 200 PaginaResponse(contenido, pagina, tamano, total)
```

## R-06. Incidentes por nivel (`GET /api/riesgos/incidentes?nivel=`)

```mermaid
sequenceDiagram
  participant UI as RiesgosPage → useRiesgosPorNivel(nivel, pagina, habilitado) → riesgosApi.porNivel(nivel, pagina, 20)
  participant C as RiesgoController.porNivel
  participant S as RiesgoService.porNivel (REPEATABLE_READ)
  participant R as RiesgoRepositorio
  participant DB as PostgreSQL
  Note over UI: habilitado = INCIDENTES_LEER && modelo configurado && (modelo o matriz cargados)
  UI->>C: [HTTP] GET ?nivel=CRITICO&pagina=0&tamano=20
  C->>C: PERM_RIESGOS_LEER y PERM_INCIDENTES_LEER (403)
  C->>S: [JAVA] porNivel(actor, nivel, pagina, tamano)
  S->>S: NIVELES.contains(nivel) (400 FILTRO_INVALIDO; distingue mayúsculas)
  S->>S: pagina(...) (400)
  S->>R: [JAVA] porNivel(org, nivel, tam, pag*tam)
  R->>DB: [SQL] SELECT i.…, v.… FROM incidentes i JOIN LATERAL (última evaluación) v ON TRUE WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND v.nivel = ? ORDER BY v.valor DESC, v.evaluada_at DESC, i.id LIMIT ? OFFSET ?
  S->>R: [JAVA] contarPorNivel(org, nivel) (mismo POR_NIVEL)
  S-->>UI: 200 PaginaResponse<IncidenteRiesgoResumen> → tabla con enlace /incidentes/{id}
```

## R-07. Carga y activación del modelo (procedimiento manual; NO EJECUTADO)

```mermaid
flowchart TD
  A["Aprobación explícita de criterios y umbrales<br>(PENDIENTE: PROPUESTA_MODELO_RIESGO.md)"] --> B["Respaldo verificable de Incidesec_test"]
  B --> C["[PSQL] R01 -v org_id: INSERT modelo RIESGO_5X5 v1 (vigente = FALSE) + 25 celdas; verifica 25 y no activo"]
  C --> D["[PSQL] R03 -v org_id: 7 comprobaciones de solo lectura (25 celdas, P×I, 8/7/7/3, monotonía, vigentes)"]
  D -- correcto --> E["[PSQL] R02 -v org_id -v version=1: desactiva otras versiones del código y activa la v1"]
  E --> F["R03 de nuevo + GET /api/riesgos/matriz (25 celdas)"]
  F --> G["Registrar en ESTADO_ACTUAL.md"]
  D -- incorrecto --> H["[PSQL] R04: retira la versión si no es vigente, ni predeterminada, ni tiene evaluaciones"]
```

- Todos los scripts que escriben abortan si `current_database()` no es `Incidesec_test` (`ARCHIVOS/05_SQL_TABLAS_Y_SCRIPTS.md` §5). La aplicación **no** participa: no siembra modelos (D34, D41).
- Permisos: R05 (solo lectura) y el *bootstrap* (`README.md` §B). R06 (trigger contra `TRUNCATE`) es independiente y también requiere aprobación.

## R-08. Pantalla `/riesgos` (composición en el navegador)

```mermaid
flowchart TD
  N["Menú (permisos.ts: RIESGOS_LEER)"] --> RT["routes.tsx: RequirePermission RIESGOS_LEER"]
  RT --> P["RiesgosPage"]
  P --> M["useModelo (R-01)"] & X["useMatriz (R-02)"]
  M & X --> D{"¿MODELO_NO_CONFIGURADO?"}
  D -- sí --> V["Estado vacío risk.noModel (sin alerta; no pide la lista)"]
  D -- no, otro error --> E["Alert con mensajeRiesgo + Reintentar"]
  D -- datos --> I["InfoModelo + MatrizRiesgo + nota risk.officialNote<br>(ningún modelo se presenta como aprobado)"]
  I --> L{"¿INCIDENTES_LEER?"}
  L -- no --> T["risk.list.needIncidents"]
  L -- sí --> Q["useRiesgosPorNivel (R-06), nivel y página en la URL"]
```

## R-09. Panel de riesgo en el detalle del incidente

`IncidentDetailPage` (línea 91) monta `RiesgoPanel` solo con `RIESGOS_LEER`. El panel hace R-04 y R-05 al montar; con `RIESGOS_EVALUAR` añade `FormEvaluar`, que hace R-01 (criterios) y R-03 al enviar.

## R-10. Lectura de riesgos desde el módulo `ia` (fuera de este paquete)

```mermaid
flowchart LR
  CS["ia/servicio/ChatService (con RIESGOS_LEER, línea 725)"] --> CR["ChatRepositorio.BREVE (subconsulta nivel, línea 133)<br>ChatRepositorio.riesgo (línea 258)"]
  IS["ia/servicio/IaService (RIESGOS_LEER, líneas 265, 288, 433)"] --> IR["IaRepositorio.riesgoVigente (línea 93)"]
  CR & IR -- "[SQL] … FROM evaluaciones_riesgo … ORDER BY evaluada_at DESC, id DESC LIMIT 1" --> DB[(evaluaciones_riesgo)]
```

No pasa por `RiesgoRepositorio` ni `RiesgoService` y usa otro desempate (H-RIE-02, H-RIE-05). Detalle cuando se documente `10_IA_BACKEND`.

## Cierre para la defensa

**Explicación oral (~1 minuto).** «Todos los flujos empiezan igual: la cookie de sesión se valida en la base, Spring comprueba el permiso y el servicio toma la organización del usuario. Leer el modelo y la matriz exige un único modelo vigente; la matriz además exige 25 celdas. Evaluar es el flujo central: valida, bloquea la fila del incidente, busca la celda de la probabilidad y el impacto, inserta la evaluación con el nivel de esa celda y la audita en la misma transacción. Las lecturas de vigente e historial comprueban antes que el incidente sea propio. La carga del modelo es un procedimiento manual con scripts que aún no se ejecutó porque los umbrales no están aprobados.»

**Preguntas difíciles.**
1. *¿Dónde se decide el nivel?* En la fila de `matriz_riesgo_celdas`; el `INSERT` lo copia y la FK de cinco columnas lo comprueba.
2. *¿Qué pasa con dos evaluaciones simultáneas?* Se serializan en el `FOR UPDATE`; la segunda obtiene una hora posterior y queda como vigente.
3. *¿Por qué la pantalla no pide la lista sin modelo?* Porque no tendría sentido y evitaría ruido; además, sin `INCIDENTES_LEER` el backend respondería `403`.
4. *¿El asistente de IA usa este servicio?* No: lee la tabla directamente (R-10).

**Errores conceptuales a evitar.**
- Decir que el frontend calcula el nivel o que lo envía.
- Decir que la carga del modelo forma parte del arranque de la aplicación.
- Presentar R-07 como ejecutado.
