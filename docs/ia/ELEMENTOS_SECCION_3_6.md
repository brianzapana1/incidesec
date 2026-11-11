# Elementos para la sección 3.6 (evaluación de la IA)

Fecha: 2026-11-11. Cada fila dice qué evidencia **existe** y de qué tipo es, y qué tabla queda **vacía** hasta tener datos aprobados. No se modificó el Word.

| Componente | Evidencia existente (tipo de dato) | Tabla o figura disponible | Pendiente |
|---|---|---|---|
| Clasificación multiclase (taxonomía v2) | Pipeline completo; ensayo **sintético** sin validez | Formato del informe (`informe_*.md`, SVG) | Etiquetas humanas (piloto + L1), experimento y test una vez |
| Clasificación binaria de phishing (SpaPhish) | **Experimento exploratorio ejecutado** con etiquetas de los autores (`EXPERIMENTO_SPAPHISH_BINARIO.md`) | Comparación con baselines, métricas por clase, matriz de confusión, IC bootstrap, curva de cobertura y riesgo | Análisis de rasgos y de errores a mano; decidir si entra como experimento complementario |
| Similares | Métricas implementadas (MRR, P@k, recall@k con juicios completos, sin antecedentes) y probadas con datos de prueba | Tabla P@5 / MRR (vacía) | Juicios de relevancia humanos (corpus A o D) |
| Resúmenes | Verificación de fidelidad implementada y probada | Fidelidad, cobertura, rúbrica 1–5 (vacía) | Rúbrica con dos revisores |
| Asistente | Lista de casos probada en integración (inyección, sin datos, permisos) | Tabla de casos esperado / real (parcial, en `IaIT` e `IaPythonRealIT`) | Ampliar los casos y revisarlos con usuarios |
| Supervisión humana | Propuesta inmutable, decisión con motivo, redacción por permisos; probado en `Incidesec_test` | Diagrama del flujo y casos de prueba | Pruebas de usabilidad con personas |
| Normalización de alertas Wazuh (AIT-ADS) | Muestra de 50 245 alertas **simuladas** importada con etiquetas por ventana | Distribución por escenario y ventana (`ait_ads.json`) | Definir una tarea compatible; prueba de lotes contra el normalizador Java (no ejecutada) |

Regla de redacción: cada cifra lleva el corpus, si es real o simulado, quién puso la etiqueta, el comando, la fecha y el commit. Los resultados de corpus distintos no se suman ni se promedian.
