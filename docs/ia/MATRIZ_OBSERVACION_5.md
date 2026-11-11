# Matriz de respuesta a la observación 5 (relatora), apartados a–e

Fecha de corte: 2026-11-10. Commits del hito IA:
- `539b4d9`: pipeline Python v2, experimento con test sellado, similares, resumen y contrato v1.
- `{{COMMIT_INTEGRACION}}`: integración con Spring Boot, panel web, permisos, Postman y pruebas.

**Aviso.** El texto literal de los apartados a–e **no está en el repositorio**; la observación se conoce solo de forma resumida. La columna "Interpretación" es una **propuesta** que el estudiante debe contrastar con el acta de la relatora y corregir si no coincide. Ninguna fila contiene resultados científicos: con datos reales no se entrenó ni se evaluó ningún modelo.

Leyenda: D = diseñado · I = implementado · P = probado (lógica o integración, con el tipo de dato indicado) · V = validado (evaluación científica o por terceros).

| Apartado | Interpretación (POR CONFIRMAR) | Qué existe (evidencia reproducible) | Estado | Qué falta (y quién) | Sección del documento |
|---|---|---|---|---|---|
| **a** | Diseño del componente de IA: tareas, algoritmos, arquitectura y justificación | `DISENO_COMPONENTE_IA.md`; taxonomía v2 de dos ejes (`TAXONOMIA_RECOMENDADA_V2.md`); auditoría científica (`AUDITORIA_CIENTIFICA_IA.md`); integración Spring ↔ Python y su justificación (`INTEGRACION_SPRING_PYTHON.md`); evolución LLM+RAG (`DISENO_LLM_RAG.md`) | D sí · I sí · P sí (lógica e integración) · V no | Estudiante: aprobar la taxonomía (E-01), el servicio auxiliar (E-08) y los permisos (E-09) | 3.4 |
| **b** | Dataset: procedencia, licencia, calidad, etiquetado y sesgos | Piloto VCDB de 200 casos con manifiesto y SHA-256 (`MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md`); licencias verificadas (`FUENTES_Y_CORPUS.md` §5); fichas A/B independientes y protocolo (`PROTOCOLO_ANOTACION_PILOTO.md`); cálculo de acuerdo (`anotacion.py acuerdo`); límites del corpus (auditoría §2) | D sí · I sí · P sí (herramientas) · V **no**: no hay etiquetas humanas | Estudiante y evaluador B: anotar calibración y principal, resolver desacuerdos, informar kappa (E-07). Decidir E-02, E-04 y E-13 | 3.8 |
| **c** | Entrenamiento e implementación reproducibles | `experimento.py`: SHA-256 del dataset, partición sin fuga, rejilla con `StratifiedGroupKFold` en train, umbral elegido en validación, manifiesto con commit y `pip freeze`, sello de test. Integración operativa `com.incidesec.backend.ia` + servicio v1. Demostración con datos **sintéticos de ensayo** (§ evidencia) | D sí · I sí · P sí (ensayo sintético e integración real) · V no | Entrenar con el dataset v2 aprobado: comando en `GUIA_PRIMER_EXPERIMENTO.md` | 3.8 |
| **d** | Evaluación: métricas, baselines, matrices de confusión e interpretación | Métricas por clase, macro y weighted; matriz cruda y normalizada; bootstrap del 95 %; baselines (mayoritario, azar, ComplementNB, palabras clave); clasificación selectiva (cobertura/riesgo); abstención frente a `EVIDENCIA_INSUFICIENTE`; análisis de errores; resultados por corpus; SVG. Similares: P@k, MRR, recall@k con juicios completos. Resumen: fidelidad | D sí · I sí · P sí (lógica y ensayo sintético) · V **no** | Ejecutar con etiquetas aprobadas, abrir test una vez e interpretar. Juicios de relevancia y rúbrica de resumen con dos revisores | 3.6 |
| **e** | Supervisión humana, seguridad y limitaciones | Propuesta inmutable y decisión humana con motivo en `resultados_ia`; aceptar no cambia el incidente; modelo no validado = NO DISPONIBLE; aislamiento y RBAC probados (`IaIT` 9/9, `IaPythonRealIT` 5/5); resistencia a inyección; auditoría sin textos; limitaciones explícitas (auditoría §2, §16) | D sí · I sí · P sí (integración en Incidesec_test) · V no | Pruebas de usabilidad con personas; E2E en navegador (Playwright) con cuenta de laboratorio | 3.6 y 3.4 |

## Evidencia citable (comando, fecha, commit, datos)

| Evidencia | Comando | Fecha | Commit | Tipo de datos |
|---|---|---|---|---|
| 76 pruebas de lógica Python | `& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q` (desde `ia/`) | 2026-11-10 | `539b4d9` | inventados y sintéticos de prueba |
| Ensayo del pipeline completo | `python -m incidesec_ia.ensayo_sintetico …` y `python -m incidesec_ia.experimento ejecutar … --permitir-prueba`, luego `abrir-test` (`ia/README.md`) | 2026-11-10 | `539b4d9` | **SINTÉTICO_PRUEBA** (176 filas, dataset SHA-256 `f7298101…c462`); sus cifras **no son resultados** |
| Integración con el doble de Python | `mvn -B -ntp verify -Pintegracion -Dit.test=IaIT` | 2026-11-10 | `{{COMMIT_INTEGRACION}}` | registros de prueba en `Incidesec_test` |
| Integración con Python real | `mvn -B -ntp verify -Pintegracion -Dit.test=IaPythonRealIT` | 2026-11-10 | `{{COMMIT_INTEGRACION}}` | modelo de ensayo sintético + registros de prueba |
| Panel web | `pnpm exec vitest run src/features/ia` | 2026-11-10 | `{{COMMIT_INTEGRACION}}` | respuestas simuladas del contrato |

Redacción segura para el documento: *"Se diseñó, implementó y probó el componente de IA y su integración con el sistema. Las pruebas verifican la lógica y la integración con datos sintéticos de ensayo y con registros de laboratorio. La evaluación científica del clasificador queda sujeta a etiquetas humanas aprobadas por dos evaluadores, pendiente a la fecha de corte."*
