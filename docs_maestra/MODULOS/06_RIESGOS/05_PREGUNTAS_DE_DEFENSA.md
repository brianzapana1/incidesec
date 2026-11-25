# 06_RIESGOS — Preguntas de defensa

> Respuestas verificadas contra el código el 2026-11-25 (`356406a`). Las referencias apuntan a `ARCHIVOS/`, `03_FLUJOS_COMPLETOS.md` y `04_HALLAZGOS.md`. Ninguna afirma que una prueba se ejecutara en esta tarea.

**P1. ¿Qué hace el módulo `riesgos`?**
Registra evaluaciones de riesgo de incidentes (RF-07) con probabilidad, impacto y justificación, y ofrece la matriz 5×5 del modelo vigente y la lista de incidentes por nivel (RF-08). No crea ni activa modelos (`00_MAPA_DEL_MODULO.md` §1).

**P2. ¿Quién calcula el nivel de riesgo?**
El backend, y no con un umbral en Java: lo copia de la celda `(P, I)` del modelo vigente en `matriz_riesgo_celdas`. Java solo calcula P × I para comprobar la celda (`MODELO_INCOHERENTE`). Lo prueba `RiesgosIT.elNivelSaleDeLaBDNoDeJava` (`ARCHIVOS/02_SERVICIO.md` §4).

**P3. ¿El cliente puede imponer el nivel?**
No. `EvaluarRequest` no tiene campo de nivel y la FK `(modelo_id, probabilidad, impacto, valor, nivel) → matriz_riesgo_celdas` impide guardar otro (`ARCHIVOS/01_REPOSITORIO.md` §9).

**P4. ¿El modelo 5×5 está aprobado?**
No. Es una propuesta (`docs/academico/PROPUESTA_MODELO_RIESGO.md`), los scripts R01–R06 no se ejecutaron y en el laboratorio el módulo responde `409 MODELO_NO_CONFIGURADO`. La interfaz muestra siempre «ningún modelo se presenta aquí como aprobado» (`ARCHIVOS/06_FRONTEND.md` §6).

**P5. ¿Cómo se aísla una organización de otra?**
- La organización sale de `UsuarioAutenticado`; ningún endpoint la recibe.
- Las consultas filtran por `organizacion_id`, salvo `celdas`, cuyo `modeloId` siempre viene del modelo vigente de la sesión (H-RIE-01).
- Un incidente ajeno da `404`.
- En la base, FK compuestas por organización.
- Prueba: `RiesgosIT.incidenteInexistenteOAjenoDa404` y `consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones`.

**P6. ¿Qué es la evaluación vigente?**
La de mayor `evaluada_at` del incidente (desempate por `id` ascendente). No hay columna «vigente»: el historial solo crece (`ARCHIVOS/01` §11).

**P7. ¿Qué pasa si dos personas evalúan el mismo incidente a la vez?**
`bloquearIncidente` hace `SELECT … FOR UPDATE`: la segunda espera; `clock_timestamp()` le da una hora posterior y queda como vigente (D36). No hay prueba de concurrencia automatizada (H-RIE-13).

**P8. ¿Se puede modificar una evaluación?**
No por la API (no hay `UPDATE`); por SQL, el trigger `trg_proteger_evaluaciones` lo impide (`RiesgosIT.elHistorialNoSePuedeModificarNiBorrar`). `TRUNCATE` no está cubierto (R06 propuesto, H-RIE-09).

**P9. ¿Por qué `409 MODELO_AMBIGUO` si el esquema ya tiene un índice único?**
El índice `ux_modelos_riesgo_vigente` es por `(organizacion_id, codigo)`: admite dos vigentes de códigos distintos. La regla «uno solo» es de negocio (D37).

**P10. ¿Por qué la lista por nivel exige `INCIDENTES_LEER`?**
Porque devuelve código, título y estado de incidentes (D35). Vigente e historial no lo exigen (H-RIE-06).

**P11. ¿Qué validaciones tiene la evaluación?**
Zod en el navegador; `@NotNull @Min(1) @Max(5)` y `@NotBlank @Size(max = 4000) @Pattern` sin NUL en el DTO; `trim()` en el servicio; `CHECK (btrim(justificacion) <> '')` en la base; un decimal da `400` por `accept-float-as-int=false` (D39).

**P12. ¿Por qué JDBC y no JPA?**
D32: JSONB, `LATERAL`, `FOR UPDATE` y claves compuestas. Coste: `ddl-auto=validate` no revisa estas tablas.

**P13. ¿La evaluación queda auditada?**
Sí, `RIESGO_EVALUADO` con `NIVEL:…,P:…,I:…` por `registrarAtomico`, en la misma transacción (`RiesgosIT.evaluarGuarda…`). No aparece en el seguimiento del incidente (H-RIE-10).

**P14. ¿Qué pasa con las evaluaciones viejas si se activa la versión 2 del modelo?**
Conservan su `modelo_id` y su versión (`EvaluacionResponse.versionModelo`); R02 no toca celdas ni evaluaciones.

**P15. ¿El asistente de IA ve los riesgos?**
Sí, con `RIESGOS_LEER`, pero leyendo la tabla con su propio SQL (`ChatRepositorio`, `IaRepositorio`), con otro desempate (H-RIE-02, H-RIE-05).

**P16. ¿Qué se validó de verdad?**
Nada con datos reales: hay pruebas automatizadas (con *fixture*) y de interfaz con API simulada; ninguna se ejecutó en esta tarea; Postman `8d` no se ejecutó. Estado: IMPLEMENTADO, PROBADO (según `ESTADO_ACTUAL.md`), no VALIDADO.

## Cierre para la defensa

**Explicación oral (~1 minuto).** «Si me preguntan por riesgos, lo central es esto: el nivel oficial lo pone la base, no Java ni la interfaz; cada evaluación es una fila nueva con la versión del modelo que la produjo; y todo se filtra por la organización de la sesión. Las debilidades están documentadas: una consulta de celdas sin filtro propio de organización, una asimetría de permisos y un modelo que todavía no está aprobado ni cargado.»

**Preguntas difíciles.**
1. *Si mañana cambian los umbrales, ¿hay que recompilar?* No: se carga una versión nueva por SQL y se activa con R02.
2. *¿Un incidente eliminado conserva su riesgo?* Las filas quedan, pero las lecturas responden `404` y no aparece por nivel.
3. *¿Qué validaría el módulo?* Aprobar los umbrales, ejecutar R01–R03–R02 en `Incidesec_test`, ejecutar Postman `8d` y una prueba en navegador.

**Errores conceptuales a evitar.**
- Decir «el modelo aprobado» o «los umbrales oficiales».
- Decir que la interfaz decide el nivel.
- Presentar las cifras de pruebas como ejecutadas hoy.
