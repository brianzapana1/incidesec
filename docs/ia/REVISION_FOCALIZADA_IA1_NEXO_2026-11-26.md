# Revisión focalizada de IA 1 y Nexo antes de F8 real (2026-11-26)

> **Nota 2026-11-28 (D-IA-ARQ-01):** este documento describe el motor `motor-correo-v1`, donde IA 1 y Nexo debian coincidir. Desde `motor-correo-v2` IA 1 es la ÚNICA clasificación que decide y Nexo solo explica después; la abstención de IA 1 deja INCIERTA y Nexo no puede vetar ni provocar INCIERTA. Se conserva como historia de v1.

Alcance: solo lectura. No se modificó ningún modelo, umbral ni dato; no se descargó nada; no se usó subagente (cuota). Estado de los modelos: BORRADOR. No hay nada VALIDADO.

## 1. Qué se midió hoy (exploratorio, sintético, rotulado por el autor)
Batería de 24 mensajes inventados (16 en español, 8 en inglés) pasada **en proceso** por la cascada ya cargada (`correo-cascada-v1`, umbrales de `correo_cascada_v1`), sin servicio ni token. **No es validación**: las etiquetas las puso quien escribe los mensajes, el tamaño es mínimo y no hay muestra representativa. Sirve para anticipar F8, no para afirmar desempeño. Scripts (fuera del repositorio): `scratchpad/bateria_ia1.py`, `guion_ia1.py`, `legit_ia1.py`.

| Verdad | Idioma | Salida de IA 1 (n) |
|---|---|---|
| LEGITIMO | es (6) | LEGITIMO 3, abstiene 3 |
| LEGITIMO | en (3) | abstiene 3 |
| SPAM | es (6) | SPAM **0**, abstiene 4, PHISHING 2 |
| SPAM | en (3) | SPAM 1, abstiene 2 |
| PHISHING | es (4) | PHISHING 4 |
| PHISHING | en (2) | **SPAM 2** (el modelo de phishing es español; el de spam lo toma por spam) |

- Falsos LEGITIMO sobre spam o phishing: **0** de 15 (consistente con su diseño conservador).
- Spam en español: 0/6 detectado como SPAM. Confirma D-CORREO-IA-02: la IA 1 no detecta spam en español; 2 de 6 salieron PHISHING (clase equivocada, aunque igualmente no entregable).
- Un mensaje de dos caracteres (`re:` / `ok`) salió **PHISHING** (margen 0,213). Por diseño el motor exige C = L, así que esto solo bloquea si Nexo también dice PHISHING; si no, INCIERTA. Es un falso positivo de la IA 1 aislada.

## 2. Consecuencia directa para F8 (importante)
Con los mensajes del propio guion (`escenarios_f8.py`) la IA 1 **se abstiene en los dos legítimos** (`legitimo-es`: etapa de spam no aplicable por idioma, margen de phishing −0,401, abstiene; `legitimo-en`: etapa de spam aplicada, márgenes −0,145 y −0,673, abstiene; el umbral exacto que no se alcanza no se inspeccionó hoy). Sin LEGITIMO de IA 1 no hay consenso con Nexo, no hay veredicto `ENTREGAR` y **no habrá entrega real**. Por tanto, con la revisión candidata, el paso `6-veredictos-reales` del guion puede dar **FALLO («ninguna entrega real»)**: sería un resultado honesto del estado de los modelos, no un defecto del SMTP ni del backend.

Vías (sin tocar modelos), a decidir cuando termine la validación de la candidata:
1. **Casos legítimos adicionales** en el guion o en una prueba manual con un SMTP de larga duración: tres mensajes sintéticos en español que la cascada hoy acepta como LEGITIMO («Cambio de horario», «Consulta sobre el contrato», «Vacaciones»; texto en `bateria_ia1.py`). Se rotulan como casos de funcionalidad (no de representatividad) y se registra el resultado real de ambas IA; si Nexo no coincide, queda INCIERTA y así se informa.
2. No bajar umbrales ni forzar el veredicto para obtener una entrega.

## 3. Spam en español: estrategia mínima (sin ejecutar nada nuevo)
- **Dato disponible hoy:** SpaPhish (phishing/legítimo español) y MeAJOR/TREC (spam inglés). **No hay corpus de spam en español** en `%LOCALAPPDATA%\IncideSec\datos-ia` (ait_ads, eurepoc y vcdb son de incidentes, no de correo).
- **Necesidad:** un corpus de spam y de correo deseado en español, con etiquetas humanas, ideal de contexto boliviano. **Decisión del propietario:** fuente, licencia y costo (no se descarga ni se inventa).
- **Método si existe:** mismo algoritmo (TF-IDF + LinearSVC); separación train/validación/test por campaña y por duplicado antes de entrenar; semilla y hashes en el manifiesto; umbral elegido solo en validación; el test se abre una vez; métricas por clase e idioma (precision, recall, F1 macro y ponderado, matriz de confusión, tasa de abstención, FP/FN, latencia, memoria); no mezclar corpus donde el idioma prediga la clase (ya observado: por eso la cascada y la puerta de idioma).
- **Mientras tanto:** la señal de spam en español la cubre Nexo (y las reglas técnicas del SMTP); la IA 1 solo aporta en phishing en español y spam en inglés. Esto debe decirse así en la defensa.

## 4. Nexo (evaluador de correo con Ollama/Qwen)
- Estado: implementado (`EvaluadorCorreoLlm`: sin herramientas, correo como dato no confiable, JSON estricto, cita literal, abstención) y probado con dobles en `EvaluacionCorreoIT` 8/8 (IA simuladas). **Sin medición real contra casos etiquetados independientes**; la fidelidad, los 30 casos de inyección y la evaluación humana siguen pendientes en el PLAN.
- Lo que F8 real aportará: la primera lectura real de Nexo sobre los 6 mensajes sintéticos (categoría, motivo, latencia, versión, hash). Eso es un registro, no una métrica de validez.
- Para medir de verdad (pendiente, sin ejecutar): ≥100 correos etiquetados por al menos dos personas (kappa), 30 casos de inyección de instrucciones inocuos, repetibilidad (mismo caso ×5, temperatura 0,1), latencia p50/p95, FP/FN y desacuerdo con la IA 1. Sin evaluadores humanos no se declara validez científica.

## 5. Decisiones que necesito del propietario
1. ¿Se añaden los tres casos legítimos en español al guion tras validar la candidata `bf895da`?
2. Fuente, licencia y costo de un corpus de spam en español (o correos propios etiquetados).
3. ¿Quiénes etiquetan (dos personas) para la evaluación de Nexo y de la IA 1?
