# Resultado: puerta de idioma simétrica de la cascada, solo validación (2026-11-27)

Medición real y de solo lectura (sin entrenar, sin tocar artefactos ni el código de la candidata). Script y datos: `docs/ia/casos/evaluar_puerta_idioma_validacion.py` y `resultado_puerta_idioma_validacion_2026-11-27.json`. Particiones de **validación** (MeAJOR 8 408; SpaPhish 188), **nunca test**. Los umbrales se eligieron en esa misma partición: las cifras son optimistas y **no** son una evaluación independiente. Etiquetas de la fuente (no humanas). Modelos en BORRADOR.

**Variante evaluada:** si el texto se detecta como inglés, decide solo el modelo de spam (SPAM si `ss ≥ 0,00066`; LEGITIMO si `ss ≤ −0,0062`; si no, abstención); español e indeterminado como hoy. El phishing en inglés queda **sin cobertura** (no hay datos de phishing en inglés).

## MeAJOR (spam TREC frente a legítimo), validación, texto detectado como inglés (n = 7 407; legítimos 4 623, spam 2 784)
| Real | Salida | Regla actual | Variante simétrica |
|---|---|---|---|
| legítimo | LEGITIMO | 28 (0,6 %) | **4 579 (99,0 %)** |
| legítimo | abstención | 4 366 (94,4 %) | 0 |
| legítimo | PHISHING (falso positivo) | 185 (4,0 %) | 0 |
| legítimo | SPAM (falso positivo) | 44 (1,0 %) | 44 (1,0 %) |
| spam | SPAM | 2 602 (93,5 %) | **2 735 (98,2 %)** |
| spam | LEGITIMO (**falso LEGITIMO**) | 0 | **49 (1,8 %)** |
| spam | PHISHING | 135 (4,9 %) | 0 |
| spam | abstención | 47 (1,7 %) | 0 |
Texto no inglés o indeterminado (1 001 de 8 408): sin cambio entre reglas.

## SpaPhish (español), validación (n = 188)
Sin cambio en los textos detectados como español (74 legítimos LEGITIMO, 19 abstenciones, 1 PHISHING; 55 phishing PHISHING, 23 abstenciones, 1 LEGITIMO). Los 3 textos detectados como inglés cambian de salida (el phishing detectado como inglés pasa de PHISHING a SPAM).

## Lectura honesta
- **La variante resuelve la abstención de legítimos en inglés** (0,6 % → 99,0 % de LEGITIMO) y elimina los 185 falsos PHISHING del modelo español sobre inglés.
- **A cambio introduce 49 falsos LEGITIMO sobre spam en inglés (1,8 %) en la misma validación** y deja sin cobertura el phishing en inglés (hoy aparece como PHISHING solo por casualidad del modelo español: 135 de 2 784 son spam, no phishing). Son los errores más peligrosos.
- **El riesgo real es mayor fuera de la validación:** el informe de calibración mostró que en el test de otro año el modelo de spam clasifica como «legítimo seguro» el 12 % del spam (2 691 de 22 229): no se usa para elegir la regla, pero advierte que 1,8 % es una cota optimista.
- La decisión operativa seguiría protegida por el motor determinista, que exige que **Nexo coincida** (un LEGITIMO de IA 1 no entrega por sí solo).
- **Estado:** NO implementada. Cambiar `decidir` en `ia/incidesec_ia/correo.py` altera el componente FastAPI de la candidata F8 y exige una nueva calibración y prueba; se hará **después** de la primera corrida F8 y con aprobación. Falta: conjunto independiente con spam y phishing en inglés rotulado por personas, medir falsos LEGITIMO fuera de validación, y definir el criterio de aceptación.
