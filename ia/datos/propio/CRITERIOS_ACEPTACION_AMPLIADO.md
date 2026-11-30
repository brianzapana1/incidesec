# Criterios de aceptación — corpus ampliado de correo (fijados 2026-11-30, ANTES de abrir el test)

Alcance: modelo `ampliado-multiclase-1` (TF-IDF + LinearSVC, LEGITIMO/SPAM/PHISHING) entrenado con `preparar_corpus_ampliado.py`. No se modifican tras ver el test.

1. **Estado.** Las etiquetas son de las fuentes públicas, no de dos revisores independientes (sin kappa). Por tanto el modelo permanece `BORRADOR` aunque cumpla todo lo siguiente; `VALIDADO` exige etiquetado humano independiente (`unir_etiquetas_humanas.py`).
2. **Test abierto una sola vez** (`experimento abrir-test`), al final, con el umbral de abstención ya fijado en validación.
3. **Aceptación técnica** (en test, con IC bootstrap 95 %): F1 macro ≥ 0,85 y límite inferior del IC ≥ 0,80; exhaustividad por clase ≥ 0,80; cobertura (no abstención) ≥ 0,70.
4. **Errores peligrosos** (SPAM o PHISHING decidido como LEGITIMO): ≤ 2 % de los SPAM/PHISHING del test. Es el criterio `riesgo_max = 0,02` ya usado para fijar el umbral.
5. **Por idioma**: los criterios 3 y 4 se informan por `es` y `en`; una clase sin ejemplos en un idioma se declara «sin cobertura» (hoy: SPAM en español) y no se promedia.
6. **Evaluación externa en dominio** (informativa, no de aceptación): las particiones train+val del dataset asistido de 143 mensajes (sin su test sellado), reportando abstención y errores peligrosos.
7. **Sensibilidad a la fuente**: se informa el resultado dejando una fuente fuera (leave-one-source-out). Una caída mayor de 0,15 de F1 macro respecto al criterio 3 se declara como posible aprendizaje de la fuente.
8. **Comparación cascada/multiclase**: ambas arquitecturas entrenadas con el mismo train y evaluadas en el mismo val/test; sin atribuir superioridad arquitectónica si el IC de la diferencia incluye 0.
