# Estado del componente de IA

Fecha de corte: 2026-11-12 (noche tardía: commit `93a919c` sobre `0be27ac`; ver «Hito asistente empresarial (2026-11-12, noche tardía)». Anterior: último commit de IA `5ce0908`, primera inferencia real con Ollama, asistente flotante y pantalla de agentes; ver «Hito estabilización 2026-11-12»; antes, 2026-11-11, último commit de IA `e871c21`, asistente conversacional LLM+RAG; ver «Hito asistente conversacional»; antes, hito IA-DATA: commit `746d18f`, sin push; ver «Hito IA-DATA»). Anterior, 2026-11-10 (hito IA integral: commits `539b4d9` y `1a3c593`, sin push; anteriores `e74a7b8`, `e4258fc` y `3a40d6e`). Python 3.12.10 (64 bits) instalado y venv en `%LOCALAPPDATA%\IncideSec\venv-ia`. **PROBADO** significa "pruebas de LOGICA e INTEGRACION sobre datos sinteticos/inventados y registros de `Incidesec_test`, `78 passed` (2026-11-10; antes `45 passed`, superado)" (`ENTORNO_Y_RESULTADOS_PRUEBAS.md`). No es evaluacion cientifica; no existe modelo entrenado ni metricas; nada esta VALIDADO.

**Nota 2026-11-13 (IA-01 corregido, commit `7083a4e`):** los datos que llegan a Nexo (títulos, descripciones, detalle de acciones y `rule.description` de Wazuh) ya no conservan caracteres de control ni de formato (`ChatService.limpiarControl`). Pruebas tras el cambio: `ChatUnitariasTest` 23/23 y `ChatIT` 32/32; la suite completa no se repitió. La auditoría completa (procedencia de datos, dataset, similitud y Nexo) está en `docs/ia/AUDITORIA_IA_2026-11-13.md`. Nada de la IA pasa a VALIDADO: la evaluación humana de Nexo, la batería de inyección y los juicios de similares siguen PENDIENTES.

| Capacidad | DISENADO | IMPLEMENTADO | PROBADO (logica) | VALIDADO |
|---|---|---|---|---|
| Esquema/importacion de dataset | SI | SI (`esquema.py`, `importar.py`; `REPORTE_PUBLICO` y `permitir_sin_etiqueta` nuevos) | SI | NO |
| Limpieza, deduplicacion, grupos | SI | SI (`limpieza.py`) | SI | NO |
| Particion por grupos sin fuga | SI | SI (`particion.py`) | SI | NO |
| Clasificacion TF-IDF + LinearSVC + baselines | SI | SI (`entrenar.py`) | SI (tuberia, datos de prueba) | NO |
| Evaluacion y abstencion | SI | SI (`evaluar.py`) | SI (1 prueba corregida: defecto de la prueba) | NO |
| Recuperacion de similares (top-k, MRR) | SI | SI (`recuperar.py`) | SI | NO |
| Resumen extractivo trazable | SI | SI (`resumir.py`) | SI | NO |
| Asistente consultivo por reglas | SI | SI (`asistente.py`) | SI | NO |
| Sugerencia (propuesta inmutable + decision) | SI | SI en Python (`sugerencia.py`, en memoria) y en Spring (`IaService`, tabla `resultados_ia`) | SI (`sugerencia.py`; `IaIT`, `IaServiceTest`) | NO |
| Servicio FastAPI auxiliar, loopback, contrato v1 (`ia/servicio/app.py`) | SI (E-08 pendiente de aprobacion) | SI | SI (`test_servicio.py` con `TestClient`; `IaPythonRealIT` 5/5 con uvicorn real) | NO |
| Piloto VCDB (200 casos publicos, ingles, sin etiquetas) | SI | SI (`vcdb_piloto.py`) | SI (filtros y reproducibilidad con datos en linea; construccion real reproducida: mismo SHA-256 en 2 corridas) | NO |
| Acuerdo entre evaluadores (kappa, desacuerdos) | SI | SI (`acuerdo.py`) | SI (valores conocidos) | NO |
| Etiquetado humano / doble anotacion | SI (`GUIA_ETIQUETADO.md`, `PROTOCOLO_DESACUERDOS.md`) | SI en codigo (fichas A/B con fases, vacias; `anotacion.py`, `3a40d6e`). Sin etiquetas humanas | NO | NO |
| Integracion Spring Boot <-> IA (`com.incidesec.backend.ia`) | SI (D-IA-12) | SI (`IaService`, `ClienteIa`, `IaController`) | SI (`IaIT` 13/13 con doble; `IaPythonRealIT` 5/5 con Python real; `IaServiceTest` 3/3) | NO |
| Abstencion en BD (sin DDL: `resultados_ia.salida`, `decision = NO_APLICA`; E-12) | SI | SI (`IaService.clasificar`) | SI (`IaIT.clasificacionExigeModeloValidadoYRegistraAbstencion`) | NO |
| Clasificador solo con modelo VALIDADO y activo (D-IA-14) | SI | SI | SI (`IaIT.modeloValidadoPeroNoActivoNoSeUsa`) | NO: no hay modelo validado |
| Redaccion de lo guardado segun permisos del lector (D-IA-15) | SI | SI (`permisosContexto`) | SI (`IaIT.lectorConMenosPermisosNoVeLoQueVioQuienPidio`) | NO |
| Permisos `IA_USAR` / `IA_DECIDIR` (D-IA-13) | SI (E-09 pendiente) | SI (`Permisos.java`, `IaController`) | SI (`IaIT.rbacPorFuncion`, `PermisosCatalogoTest`, `SeguridadPoliticaIT`); concesion en BD NO EJECUTADA | NO |
| Experimento con test sellado (`experimento ejecutar` / `abrir-test`, D-IA-16) | SI | SI (`experimento.py`) | SI solo con ensayo `SINTETICO_PRUEBA` (`test_experimento.py`; cifras sin validez) | NO |
| Panel web de IA (`frontend/src/features/ia`) | SI | SI (`IaPanel` en el detalle del incidente) | SI (`ia.test.tsx` 9; API simulada) | NO (sin navegador) |

## Hito Nexo (2026-11-13, commit `cadafb2`): identidad, contexto de pantalla, títulos y revocación

Cambios sin commit sobre `77d8d64` (código base `93a919c`). Detalle del chat: `docs/ia/CHAT_LLM_RAG.md` §11. Decisiones D-IA-37 a D-IA-40. Estado por parte, pruebas y cifras: `docs/estado/ESTADO_ACTUAL.md` §0.0000000000.

- **Probado:** regresión final en `docs/pruebas/2026-11-12/REGRESION_HITO_NEXO.md` (unitarias 336/336; integración 383/383; pytest 105/105; Vitest 310/310; Playwright 23 passed, 8 skipped, 0 failed). Batería con Qwen real en `docs/pruebas/2026-11-12/BATERIA_NEXO.md` (N1 a N4).
- **No validado:** evaluación humana de las respuestas PENDIENTE; la ficha institucional (`backend/src/main/resources/ia/ficha-institucional.json`) es texto base sin aprobación; el clasificador multiclase sigue sin validar.
- **Pendiente de IA:** auditoría abierta de Nexo (MEDIO-2, B1, B5, B6, B8, B9); nueva corrida de la batería tras los cambios de redacción.

## Hito asistente empresarial (2026-11-12, noche tardía): explicación del clasificador y respuesta en vivo

Código y pruebas en el commit `93a919c`. Detalle del chat: `docs/ia/CHAT_LLM_RAG.md` §10. Decisiones D-IA-33 a D-IA-36. Estado por parte, pruebas y cifras: `docs/estado/ESTADO_ACTUAL.md` §0.000000000.

| Capacidad | DISEÑADO | IMPLEMENTADO | PROBADO | VALIDADO |
|---|---|---|---|---|
| Explicación del clasificador por términos del propio texto, sin pesos (`evaluar.aportes`, campo `aportes` de la API; margen exacto) | SI | SI | SI: `ia/tests/test_modelo.py`, `test_servicio.py`; pytest 105/105 en la corrida final | NO |
| Línea «clasificacion automatica» en el detalle del incidente (propuesta o abstención, margen y umbral, estado NO validado, decisión humana) | SI | SI (`ChatService.clasificacion`) | SI: `ChatIT` con doble | NO |
| Modelo multiclase TF-IDF + LinearSVC activo | SI | SI (sin cambio de estado) | NO: sin etiquetas humanas | NO: 0 etiquetas humanas; taxonomía v2 no aprobada |
| Respuesta en vivo del asistente (NDJSON; Qwen real) | SI | SI | SI: `ChatIT` (`enVivo*`); `ChatEnVivoRealIT` 1/1 con Qwen real (`REGRESION_HITO_ASISTENTE_EMPRESARIAL.md`) | NO |
| Asistente empresarial: modos, ficha del producto, divulgación por el servidor | SI | SI | SI: `ChatUnitariasTest`, `ChatIT`, `ChatCalidadRealIT` 1/1 con Qwen real | NO: batería humana PENDIENTE |

- **Lo que NO debe afirmarse:** que el clasificador multiclase está validado; que la explicación por términos prueba la causa de la clasificación; que el valor de margen es probabilidad o confianza; que las respuestas del asistente son fieles.
- **Clasificador en la API:** la explicación no devuelve pesos ni valores numéricos (auditoría MEDIO-3), y se omite cuando el modelo se abstiene.

## Hito asistente conversacional LLM+RAG (2026-11-11): commit `e871c21`

Detalle y controles: `docs/ia/CHAT_LLM_RAG.md`. Informe: `docs/pruebas/2026-11-12/INFORME_HITO_CHAT_LLM_RAG.md`. Decisión: D-IA-20.

| Capacidad | DISEÑADO | IMPLEMENTADO | PROBADO | VALIDADO |
|---|---|---|---|---|
| Asistente conversacional con RAG estructurado (`ChatService`, `ChatRepositorio`, `Redactor`, `ProveedorLlm`, `ChatController`; pantalla `/asistente`) | SI (`DISENO_LLM_RAG.md`) | SI (`e871c21`) | SI **solo con doble** de proveedor (`StubLlm`): `ChatIT` 16/16, `ChatUnitariasTest` 5/5, `chat.test.tsx` 5/5 | NO |
| Modelo generativo real (Ollama + `qwen2.5:7b-instruct`, recomendado en `CHAT_LLM_RAG.md` §5) | SI | SI (2026-11-12, Ollama 0.40.16 y `qwen2.5:7b-instruct` solo en `127.0.0.1:11434`; [SUPERADO: el texto de 2026-11-11 decía «no instalado»]) | SI: `ChatOllamaRealIT` 2/2 en 5 corridas (1 aislada + 4 en la suite completa) y conversación real de 1,4 s (`INFORME_HITO_MFA_PERMISOS_LLM.md` §3) | NO |
| Calidad y fidelidad de las respuestas (lista cerrada, dos revisores, inyección, latencia) | SI (`DISENO_LLM_RAG.md` §5) | NO | NO | NO |
| Retención física de mensajes y respuestas | NO (decisión pendiente) | NO (la retención de 90 días solo oculta) | NO | NO |

- **Persistencia:** `conversaciones_ia`, `mensajes_ia` y `resultados_ia` (tipo `RESPUESTA_CHAT`, `decision = NO_APLICA`); sin DDL nuevo en este hito.
- **Auditoría (`auditor-incidesec`):** sin críticos; 1 ALTO, 3 MEDIO y 3 BAJO corregidos con prueba.
- **Regresión comunicada (2026-11-11, `e871c21`; el documentador no la reejecutó):** unitarias 300/300, integración 352/352, Vitest 288/288, `tsc`, `lint` y `build` sin errores, arranque VERIFICADO. pytest 101/101 (sin cambios de Python).
- **NO EJECUTADO:** [SUPERADO el 2026-11-12 en lo relativo al modelo real; ver «Hito estabilización 2026-11-12»] E2E del chat en navegador; Newman de `8l`.
- **Lo que NO debe afirmarse:** que el asistente es un chatbot operativo con LLM; que sus respuestas son fieles.

## Hito estabilización (2026-11-12): inferencia real del asistente y asistente flotante

Commit `5ce0908` (primera inferencia real, `ProveedorLlm` con 504, asistente flotante, `HiloChat`, pantalla de agentes). Decisiones: D-IA-21 (LLM local en laboratorio solo en loopback) y D-IA-22 (asistente flotante). Informe: `docs/pruebas/2026-11-12/INFORME_HITO_MFA_PERMISOS_LLM.md` §3 y §4.

| Capacidad | DISEÑADO | IMPLEMENTADO | PROBADO | VALIDADO |
|---|---|---|---|---|
| Inferencia real del asistente (Ollama 0.40.16, `qwen2.5:7b-instruct`, Q4_K_M, 4,7 GB, Apache 2.0) | SI | SI (`iniciar.ps1` lo detecta; sin proveedor remoto) | SI: `ChatOllamaRealIT` 2/2 en 5 corridas (1 aislada + 4 en la suite completa) (1.ª respuesta 86,9 s por carga en GPU; después 1,7–2,1 s); conversación real por `iniciar.cmd lab` (1,4 s; referencia `INC-000001` verificada; solo datos de su organización) | NO |
| Fidelidad de las respuestas (dos revisores; afirmaciones respaldadas por un incidente citado) | SI | NO | NO | NO |
| Batería de 30 casos de inyección | SI (`DISENO_LLM_RAG.md` §5) | NO | NO: en las 5 corridas la inyección no fue obedecida, pero no es la batería | NO |
| Asistente flotante (`AsistenteFlotante`, `HiloChat`) | SI | SI | SI: Vitest (+4); sin E2E específico | NO (sin usuarios) |

- **Límites:** la inferencia real no es evaluación de calidad. En 2 de 5 corridas el modelo intentó citar código de otra organización y la cita quedó neutralizada (`REFERENCIAS_NO_VERIFICADAS`); en 3 de 5 mencionó el texto del canario al describir la evidencia. El modelo corre en la GPU local (RTX 3060 Ti, 8 GB; 6,1 GB usados).
- **Pruebas comunicadas (el documentador no reejecutó nada):** `ChatIT` 16/16 dentro de la suite de integración de 358/358; Vitest 296/296; pytest no reejecutado (101/101 anterior).
- **Lo que NO debe afirmarse:** que las respuestas son fieles o de calidad; que el chat está validado con usuarios; que el modelo se usa en staging o VPS.

## Hito IA-DATA (2026-11-11): corpus públicos, anotación a escala y experimento exploratorio

Commit local `746d18f` (sin push). Java no modificado: sin regresión Spring y sin cambio de esquema. Pruebas comunicadas por el agente principal (el documentador **no** las reejecutó): `pytest` **101 passed** (antes 78, superado). Cifras por corpus: `docs/ia/MANIFIESTOS_FUENTES.md` y `ia/datos/manifiestos/*.json` (conteos y hashes, sin textos).

| Capacidad | DISEÑADO | IMPLEMENTADO | PROBADO | VALIDADO |
|---|---|---|---|---|
| Importadores y manifiestos de corpus (`ia/incidesec_ia/corpus/`: VCDB ampliado, SpaPhish, MeAJOR, EuRepoC, AIT-ADS; `descarga`, `cruce`, `tarea`) | SI | SI | SI (lógica en `ia/tests/test_corpus.py`; importación real comunicada; auditoría de importadores aplicada) | NO |
| Descarga oficial con hash publicado (solo Zenodo y Mendeley) | SI | SI | SI (hash verificado en la descarga real, comunicado) | NO |
| Anotación a escala (`anotacion.py`: `lote`, `adjudicar`, `consolidar`) | SI (`PLAN_ANOTACION.md`) | SI | SI (lógica con datos sintéticos). Lote L1 preparado con fichas vacías | NO: sin etiquetas humanas ni kappa |
| Experimento binario exploratorio SpaPhish (etiquetas de los autores) | SI | SI (`experimento.py`, `corpus/tarea.py`) | **EJECUTADO** (corrida real; test abierto una vez). Exploratorio | NO: no valida la taxonomía IncideSec ni el clasificador multiclase |
| Tareas con etiquetas de la fuente (clave `categorias` en la configuración) | SI (D-IA-18) | SI | SI (lógica) | NO |
| AIT-ADS: muestra estratificada reproducible (simulado) | SI (D-IA-19) | SI | SI (lógica; muestra importada, comunicada). Sin tarea compatible definida | NO |

**Corpus (estado real; sin etiquetas IncideSec):**

| Corpus | Letra | Real o simulado | Importado | Licencia (manifiesto) |
|---|---|---|---|---|
| VCDB ampliado | A | Real (incidentes públicos) | 3 548 de 10 596 (piloto de 200 intacto; test sellado de 28; 4 excluidos por vínculo con el sellado) | CC BY-SA 4.0 |
| EuRepoC 1.3.2 | A | Real (relevancia política) | 3 410 de 3 414 | CC BY-NC 4.0: solo uso no comercial |
| SpaPhish v5 | B | Real, anonimizado según los autores | 1 395 (731 phishing, 664 legítimo; etiquetas de los autores) | CC BY 4.0 |
| MeAJOR 2.0 | C | Real (TREC 2005–2007) | 104 529 de 108 685 (4 155 duplicados exactos; etiqueta agregada spam/fraude/phishing) | CC BY 4.0 |
| AIT-ADS | D | **Simulado** | Muestra de 50 245 de 2 600 263 líneas Wazuh | CC BY 4.0 |
| Laboratorio IncideSec | E | Propio | No existe | — |

Convención de letras desde IA-DATA: A = incidentes públicos; B = SpaPhish; C = MeAJOR; D = AIT-ADS; E = laboratorio propio. Antes, C era el laboratorio: esa lectura queda superada.

- **Cruces:** VCDB–EuRepoC, 0 textos idénticos y 6 pares con coseno TF-IDF ≥ 0,6 (pendiente de revisión a mano); SpaPhish–MeAJOR, 0.
- **Experimento binario exploratorio (SpaPhish; EJECUTADO; NO VALIDADO):** test F1 macro **0,924** (IC 95 % 0,887–0,957), accuracy 0,925, phishing recall 0,865 (77 de 89), baseline TF-IDF + ComplementNB 0,875; validación F1 macro 0,887. Tras quitar 149 casi duplicados: train 872, validación 188, test 186. Límites: test pequeño, etiquetas de los autores, no representa correos de MYPES bolivianas, sin análisis de rasgos. Detalle: `docs/ia/EXPERIMENTO_SPAPHISH_BINARIO.md`.
- **Anotación:** piloto de 200 (20 calibración, 152 principal, 28 sellado) y lote L1 de 300 principal + 60 sellado: fichas vacías. Sin etiquetas humanas, sin kappa, sin adjudicación. Procedimiento: `docs/ia/PLAN_ANOTACION.md`.
- **Discrepancias registradas (no corregidas):** SpaPhish: el README dice `;` y el CSV usa `,`. MeAJOR: solo trec5/6/7 (la descripción cita cinco fuentes) y una fila sin etiqueta ni texto. EuRepoC: 3 414 filas frente a 3 416 de la ficha. AIT-ADS: 2 600 263 líneas frente a 2 293 628 de la ficha (sin explicación).

**NO EJECUTADO:** anotación humana y evaluador B; kappa; adjudicación y consolidación con etiquetas reales; revisión de los 6 pares; prueba de lotes AIT-ADS contra el normalizador Java; experimento de la taxonomía v2. **Pendientes manuales:** V23 a V30 de `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §0.

## Hito IA integral (2026-11-10): documentos y pendientes

Resultados comunicados por el agente principal en `docs/pruebas/2026-11-10/INFORME_HITO_IA_INTEGRAL.md` (no reejecutados por el documentador): `pytest` 78 passed; backend unitarias 294/0; integracion 336/0 (0 omitidas); arranque real VERIFICADO; Vitest 283/283; `tsc`, `lint` y `build` OK. **NO EJECUTADOS:** Newman y Postman (256 solicitudes), Playwright, pruebas de carga, rendimiento y usabilidad.

Documentos del hito:
- `docs/pruebas/2026-11-10/INFORME_HITO_IA_INTEGRAL.md`: resultados, auditoria y correcciones.
- `docs/ia/AUDITORIA_CIENTIFICA_IA.md`: confirmados C-01 a C-16, riesgos R-01 a R-10 y decisiones del estudiante E-01 a E-13.
- `docs/ia/INTEGRACION_SPRING_PYTHON.md`: integracion, contrato v1, limites, permisos y persistencia sin DDL.
- `docs/ia/DISENO_LLM_RAG.md`: propuesta futura de asistente generativo (solo diseno).
- `docs/ia/PROTOCOLO_EVALUACION_SIMILARES_RESUMEN.md`: protocolo de similares y resumen.
- `docs/ia/MATRIZ_OBSERVACION_5.md`: respuesta a la observacion 5 (interpretacion POR CONFIRMAR).
- `docs/ia/GUIA_PRIMER_EXPERIMENTO.md`: pasos del primer experimento (no ejecutado).
- `docs/arquitectura/GUIA_COMPLETA_MODULO_IA.md`: guia didactica del modulo.
- `ia/README.md`: comandos del pipeline y del servicio.

Dependencias: sin etiquetas humanas de dos evaluadores (E-07) no hay entrenamiento con datos reales ni estado VALIDADO. Los pendientes operativos y academicos estan en `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §0 (V9, V13 y V17 a V22).

## Piloto VCDB (hechos)
Fuente `vz-risk/VCDB` commit `f6f98c00f66ab35f5b49977a5852ce94a5bb31d1`, descargado 2026-11-10 (licencia CC BY-SA 4.0 verificada), 10 596 JSON `validated`, 3 548 pasan los filtros, piloto de **200** (semilla 42). Etiquetas IncideSec **vacias**. Particion provisional por grupos: 139/33/28 sin fuga detectada. Datos crudos y piloto **no versionados** (fuera del repo / `ia/.gitignore`). Detalle y SHA-256: `MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md`; correspondencias candidatas: `COMPARACION_VERIS_INCIDESEC.md`; evaluacion: `DISENO_EVALUACION_IA.md`.

## Comando de pruebas (vigente: 101 passed el 2026-11-11, IA-DATA; el bloque siguiente es de 2026-11-10 e historial)
Desde `ia/`, en PowerShell: `& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q` → `78 passed` (2026-11-10, commit `539b4d9`; antes `45 passed, 1 warning`, superado). El aviso de starlette es ajeno al proyecto. SHA-256 de `vcdb_piloto.jsonl` (no versionado): `f038afa23e294d857415af1cbed23f27c865ab4f76c4891e0331c61efe35cce9` (`MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md`). Entorno y versiones: `ENTORNO_Y_RESULTADOS_PRUEBAS.md`.

## Que NO se hizo
[SUPERADO parcialmente el 2026-11-10: la integracion con Spring Boot, el panel web y los permisos IA_USAR / IA_DECIDIR si se implementaron (`1a3c593`). Sigue vigente lo que sigue.] No se entreno ningun modelo (ni con el piloto ni definitivo), no se calcularon metricas academicas, no se tradujo ningun texto, no se convirtieron etiquetas VERIS a IncideSec, no se toco backend/frontend, `docs/estado/*`, BD ni git (solo los commits `e74a7b8` y `e4258fc`).

## Que debe hacer el estudiante
1. Etiquetar el piloto con **dos evaluadores independientes** (`GUIA_ETIQUETADO.md`), ejecutar `python -m incidesec_ia.acuerdo` y resolver desacuerdos (`PROTOCOLO_DESACUERDOS.md`).
2. Decidir: clase `FUERA_DE_ALCANCE` o `DESCONOCIDA`+comentario; taxonomia definitiva y su mapeo con `categorias_incidente`; umbral de abstencion; representacion de la abstencion en BD (resuelta sin DDL en `salida`; E-12 pendiente de aceptacion); si el servicio FastAPI se justifica (E-08); seccion y RF del asistente (POR VERIFICAR en el PDF).
3. Decidir sobre la licencia CC BY-SA 4.0 si se quiere compartir el piloto o un modelo derivado (POR VERIFICAR con tutor/asesoria); por defecto no se versiona.
4. Conseguir datos representativos (sinteticos rotulados en espanol y/o `REAL_AUTORIZADO` con autorizacion escrita y anonimizacion) antes de cualquier afirmacion sobre MYPES/PYMES bolivianas.
5. Juicios de relevancia humanos para recuperacion y rubrica de resumen.
6. [SUPERADO] El modulo Java `ia` existe desde `1a3c593` (`docs/arquitectura/GUIA_COMPLETA_MODULO_IA.md`). Mantener `ESTADO_ACTUAL.md`, `MATRIZ_TRAZABILIDAD.md` y Postman al dia.
