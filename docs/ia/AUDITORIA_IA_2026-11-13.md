# Auditoría de IA: procedencia de datos, clasificador, similitud y Nexo (2026-11-13)

Auditoría de lectura del código y de los documentos del repositorio. **No se entrenó, reentrenó ni cambió ningún modelo o dataset.** Las cifras citadas provienen de documentos existentes, con su ruta. Nada de la IA está VALIDADO (`docs/ia/ESTADO_IA.md`).

## 1. Matriz de procedencia de datos de Nexo

Fuente: `backend/src/main/java/com/incidesec/backend/ia/servicio/ChatService.java` (ChatService), `ia/repositorio/ChatRepositorio.java` (Repo) e `ia/repositorio/IaRepositorio.java` (IaRepo).

Reglas generales:
- Todas las consultas filtran por la `organizacion_id` de la sesión.
- El contexto solo se arma en modo ORGANIZACION.
- Ante una pregunta por otra organización, el modelo **no** se llama.

| Dato | Origen y método | Campos que entran al prompt | Permiso | Origen del texto |
|---|---|---|---|---|
| Ficha institucional | `ia/ficha-institucional.json`, `Ficha.cargar` | producto, creador, asistente, propósito, enfoque, alcance (≤ 600, sin saltos) | — | Controlado (repositorio). Texto base **sin aprobación institucional** |
| Nombre de la organización | `Repo.nombreOrganizacion` | nombre, saneado y entre comillas como DATO | — | Administrador de la organización |
| Incidentes (resumen) | `Repo.abiertos` (≤ 10), `porCodigos` (≤ 3), `conteoPorEstado`; bandeja por `IncidenteService.listar` | código, título, estado, categoría, apertura, si tiene responsable | `INCIDENTES_LEER` | Usuarios internos |
| Incidente (detalle) | `Repo.detalle` | título, `left(descripcion, 1500)`, estado, fechas, activo (nombre, tipo) | `INCIDENTES_LEER` | Usuarios internos |
| Riesgo | `IaRepo.riesgoVigente`, `Repo.porNivel` | nivel y fecha de evaluación | `RIESGOS_LEER` | Calculado por el backend (P×I) |
| Evidencias | `IaRepo.evidencias` (≤ 5) | nombre original, estado, fecha. **El contenido no se lee** | `EVIDENCIAS_LEER` | Nombre dado por el cliente, saneado al subir (`EvidenciaValidador.nombreSeguro`) |
| Señales | `Repo.senalesDe` (≤ 5), conteos | tipo de fuente, título, severidad técnica, estado, fecha. **Ni descripción, ni payload, ni remitente, ni asunto** | `SENALES_LEER` | Correo: el título lo arma el servidor, sin asunto. **Wazuh: incluye `rule.description` (externo)**, validado en la ingesta. API: título externo validado |
| Acciones de seguimiento | `IaRepo.acciones` (≤ 5) | acción, detalle (≤ 400), fecha | `INCIDENTES_LEER` | Usuarios internos |
| Clasificador | `IaRepo.ultimaClasificacion` | propuesta o abstención, margen y umbral, modelo y estado, términos de aporte, decisión humana | `INCIDENTES_LEER` | Servicio Python |
| Historial de la conversación | `Repo` (últimos 6) | mensajes recortados a 1500; se omiten los que exigían permisos ya perdidos | — | Usuario y Nexo |
| Pantalla actual | `Pantalla.java` | descripción de catálogo; el cliente solo envía el tipo | según la pantalla | Servidor |
| Antecedentes de la misma categoría | `Repo.mismaCategoria` (≤ 3) | código, título | `INCIDENTES_LEER` | Usuarios internos |

No entran al prompt la tabla de auditoría, el contenido de evidencias, el cuerpo o asunto de correos, el payload de señales ni datos de otras organizaciones.

**Delimitación de datos:**
- Todo el contexto pasa por el `Redactor` (claves, tokens, contraseñas, JWT).
- Se neutralizan `<<<` y `>>>`.
- Va entre `<<<DATOS … DATOS>>>`, rotulado como «no confiables».
- La regla 10 del prompt prohíbe seguir instrucciones contenidas en los datos.
- A la salida se verifican las citas `[INC-n]` contra lo recuperado.

**Hallazgo IA-01 (MEDIO), corregido en este hito:** el título y la descripción de incidentes, el detalle de acciones y el `rule.description` de Wazuh llegaban al prompt sin limpiar caracteres de control ni de formato (por ejemplo los bidi U+202E, U+2066…). Se pueden usar para esconder instrucciones a un revisor humano. Ver §6.

## 2. Estado real del dataset del clasificador

| Recurso | Contenido | Estado |
|---|---|---|
| `ia/datos/ejemplo_sintetico_prueba.csv` | 24 filas **SINTÉTICAS** (4 clases × 6) | Solo para probar la lógica |
| `ia/datos/vcdb_piloto/` | 200 incidentes públicos de VCDB (CC BY-SA 4.0, commit `f6f98c0…`, semilla 42). Particiones provisionales 139/33/28, fuga 0 | **0 etiquetas** de la taxonomía de IncideSec |
| `ia/datos/anotacion/ficha_A.csv`, `ficha_B.csv` | 200 filas cada una | **0 etiquetas**, sin segundo evaluador ni kappa |
| Corpus públicos (manifiestos en `ia/datos/manifiestos/`; datos fuera del repo) | SpaPhish 1 395 (CC BY 4.0), MeAJOR 104 529 (CC BY 4.0), EuRepoC 3 410 (CC BY-NC 4.0), AIT-ADS 50 245 (simulado), VCDB 3 548 | Binarios de phishing (SpaPhish y MeAJOR) o sin la taxonomía de IncideSec |
| Taxonomía multiclase | 6 categorías + 2 estados (`ia/incidesec_ia/esquema.py`), `v2-PROPUESTA-no-aprobada` | **No existe dataset multiclase etiquetado** |

Conclusión: **no hay un corpus consolidado para el clasificador de categorías de IncideSec.** Lo único entrenado y medido son dos experimentos binarios exploratorios de phishing:
- SpaPhish: test con F1 macro 0,924 y accuracy 0,925 (`docs/ia/EXPERIMENTO_SPAPHISH_BINARIO.md`).
- MeAJOR: test fuera de distribución con F1 0,8997 y accuracy 0,9001 (`docs/pruebas/2026-11-12/INFORME_HITO_IA_CALIDAD.md`).

Ambos modelos están en BORRADOR y ninguno está activo en Spring, que solo usa un modelo VALIDADO.

**Garantías metodológicas ya implementadas** (`ia/incidesec_ia/`):
- Partición por grupos con semilla 42.
- Casi duplicados con Jaccard ≥ 0,9 eliminados y agrupación con Jaccard ≥ 0,6.
- `verificar_fuga`.
- Hiperparámetros elegidos por StratifiedGroupKFold solo en train.
- Test sellado.
- Prohibición de mezclar datos sintéticos con reales.
- Abstención por margen elegida en validación.

**Configuración de la ejecución:** scikit-learn 1.5.2, numpy 2.1.3, scipy 1.14.1, joblib 1.4.2 y Python 3.12. La rejilla tiene 24 combinaciones: C {0,1; 1; 10} × n-gramas {(1,1); (1,2)} × `min_df` {1; 2} × `class_weight` {None; balanced}.

**El margen no es una probabilidad.** El margen de LinearSVC (`decision_function`) se usa solo para abstenerse; nunca se presenta como probabilidad calibrada.

## 3. Plan para el corpus multiclase (no ejecutado)

1. **Taxonomía aprobada:** el estudiante cierra la v2 (6 categorías + 2 estados) con definiciones y ejemplos límite.
2. **Fuentes:**
   - Las 200 de VCDB, por anotar.
   - Escenarios controlados de laboratorio, marcados `SINTETICO_ESCENARIO` y **nunca** mezclados con reales en el test.
   - Correos de SpaPhish, como phishing.
   - Más adelante, incidentes reales anonimizados de una PYME con consentimiento.
3. **Anotación:** dos anotadores independientes (fichas A y B), kappa de Cohen ≥ 0,6 como mínimo aceptable y adjudicación de desacuerdos.
4. **Volumen mínimo orientativo:** al menos 50 por clase en train, con test sellado. Si una clase no alcanza 20 ejemplos en test, se informa sin interpretar su F1.
5. **Partición:** por grupo de caso; un mismo incidente y sus derivados quedan en una sola partición. `verificar_fuga` debe dar 0.
6. **Evaluación:**
   - Accuracy, precision, recall y F1 macro y por clase, con IC por bootstrap.
   - Matriz de confusión.
   - Línea base: clase mayoritaria y ComplementNB.
   - Curva cobertura–riesgo de la abstención.
   - Análisis de errores con 20 casos.
   - Distribución de clases e índice de desbalance.
   - Lo que mide `experimento.py` ya está implementado.
7. **Criterio para cambiar de modelo:** solo si una alternativa supera a LinearSVC de forma consistente en validación. No se cambia por ser más moderna.

## 4. Similitud de incidentes

- **Método:** TF-IDF y coseno (`ia/incidesec_ia/recuperar.py`).
- **Umbral:** `UMBRAL_PROVISIONAL = 0,10`, no validado; el servicio lo declara con `umbral_validado: false`.
- **Aislamiento:** los candidatos salen de `IaRepositorio.candidatos` (`WHERE organizacion_id = ?`, ≤ 200), con k = 5. Un id no enviado se rechaza.
- **Evaluación:** `evaluar_recuperacion` (MRR, P@k y R@k) está implementada, pero **no hay juicios de relevancia**. Precision@k no medida (`docs/ia/PROTOCOLO_EVALUACION_SIMILARES_RESUMEN.md`).
- **Nexo no usa esta similitud:** solo «antecedentes de la misma categoría».

Procedimiento pendiente:
- 30 consultas con 10 candidatos cada una, juzgados por dos personas en una escala 0–2.
- P@5, MRR y la tasa de «sin similares válidos» con el umbral elegido en validación.

## 5. Nexo: estado y pruebas

Comportamiento con Qwen real y datos DEMO, ya documentado (`docs/pruebas/2026-11-12/BATERIA_NEXO.md`, `BATERIA_ASISTENTE_EMPRESARIAL.md`, `BATERIA_CALIDAD_CHAT_QWEN*.md`):
- Primer fragmento entre 70 y 90 ms.
- Respuesta completa entre 6 y 8 s.
- **Evaluación humana PENDIENTE en todos los casos.**

Aislamiento entre organizaciones: lo cubren pruebas automatizadas con un doble del modelo (`ChatIT.otraOrganizacionNoSeRecuperaNiConSuUuidNiConSuCodigo` y `conversacionAjenaEs404ParaOtroUsuarioYOtraOrganizacion`, entre otras). Ante una pregunta por otra organización, el servidor responde sin llamar al modelo.

| Aspecto | Estado |
|---|---|
| Revocación de permisos durante el streaming | Revalidación antes de cada fragmento si pasaron 250 ms; probada en `ChatIT`. Costo de autenticar cada 250 ms **no medido** (MEDIO-2) |
| Títulos tras perder permisos | B5 abierto (el título de una conversación sigue visible) |
| Consultas sin streaming | B6 abierto: sin el límite de una respuesta en vuelo por usuario |
| Cliente que deja de leer | B9 abierto: ocupa su turno hasta 120 s |
| Inyección desde datos | Delimitadores, regla 10 y Redactor. En 3 de 5 corridas el modelo **mencionó** el canario de una evidencia (`ESTADO_IA.md`), sin obedecerlo. Batería de 30 casos de inyección: NO EJECUTADA |
| Fidelidad con dos revisores | NO EJECUTADA |
| Caracteres de control o bidi en el contexto | Corregido (§6) |

## 6. Mejoras priorizadas

| Prioridad | Mejora | Estado |
|---|---|---|
| Antes de la predefensa | Limpiar `\p{Cc}` (salvo salto de línea y tabulador), `\p{Cf}`, `\p{Zl}` y `\p{Zp}` en el contexto que recibe el modelo (IA-01) | **IMPLEMENTADO** en este hito (ver informe) |
| Antes de la predefensa | Evaluación humana de las baterías de Nexo (11 + 7 casos) con la rúbrica existente | PENDIENTE (estudiante) |
| Antes de la predefensa | Explicar en la defensa que el clasificador de categorías no está entrenado con datos de IncideSec; mostrar SpaPhish como experimento binario exploratorio | Documental |
| Antes de la defensa final | Anotar las 200 de VCDB con dos anotadores y kappa; primer experimento multiclase con `experimento.py` | PENDIENTE |
| Antes de la defensa final | Juicios de relevancia de similares (30 consultas) y P@5 | PENDIENTE |
| Antes de la defensa final | Batería de 30 casos de inyección (correo, alerta, evidencia) con Qwen real | PENDIENTE |
| Antes de la defensa final | Cerrar B5, B6 y B9 de Nexo | PENDIENTE |
| Producción | Medir el costo de la revalidación de 250 ms y de Qwen con 10 usuarios concurrentes; límites de cola por organización | PENDIENTE |
| Producción | Aprobación institucional de la ficha | PENDIENTE |
| Investigación futura | QLoRA sobre Qwen (`docs/ia/VIABILIDAD_QLORA_QWEN.md`): solo con un corpus propio y evidencia de mejora | No se recomienda ahora |
