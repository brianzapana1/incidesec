# Informe de decisión para el estudiante: taxonomía v2 antes de etiquetar

Fecha: 2026-11-10. Estado: **DISEÑADO — NO aprobado.** Este informe no aprueba nada: lista lo que usted debe decidir y qué evidencia respalda cada opción. No existen etiquetas humanas, modelo entrenado ni métricas. Responde a la observación 5 de la relatora (secciones 3.4, 3.8 y 3.6 del documento académico; **los números de sección están POR VERIFICAR** contra el Word vigente, que no se modificó).

## 1. Categorías propuestas (eje A) y qué evidencia permite asignarlas
Detalle y ejemplos de capacitación C1–C9 en `TAXONOMIA_RECOMENDADA_V2.md`. Regla común: **se etiqueta solo con el texto del caso**; no se busca el incidente en internet ni se usa la referencia VERIS.

| Categoría | Se asigna cuando el texto… | NO se asigna cuando… |
|---|---|---|
| `PHISHING` | describe un mensaje (correo, enlace, adjunto) que suplanta una identidad para obtener credenciales, pagos o datos | solo dice "hubo una brecha" sin decir cómo; o es spam sin engaño |
| `MALWARE` | menciona detección o ejecución de código malicioso (ransomware, troyano, spyware, macro) | solo hay un correo sospechoso sin que se diga que se ejecutó o detectó código |
| `ACCESO_NO_AUTORIZADO` | menciona acceso o intento indebido (fuerza bruta, credenciales robadas usadas, escalada de privilegios) | el acceso es de una persona legítima que hace mal uso de datos (`USO_INDEBIDO_DE_DATOS`) |
| `USO_INDEBIDO_DE_DATOS` | muestra a una persona o proceso legítimo enviando, publicando o usando datos de forma indebida (error o intención) | no hay un actor legítimo identificable |
| `VULNERABILIDAD_CONFIGURACION` | describe una debilidad o configuración insegura **sin** evidencia de explotación | el texto dice que fue explotada (pasa a la categoría del daño observado) |
| `EVENTO_BENIGNO` | documenta que se revisó y no hay riesgo (falso positivo verificado) | simplemente "no se encontró nada" sin revisión documentada |

## 2. Varias técnicas o varios incidentes en un texto
Una sola etiqueta por caso (regla vigente de `GUIA_ETIQUETADO.md`): la del **vector de entrada que el texto menciona primero en la cadena** (p. ej. correo → descarga → ransomware se etiqueta `PHISHING` si el texto enfatiza el correo, `MALWARE` si enfatiza el código). La cadena y la otra etiqueta plausible se escriben en `comentario` (obligatorio) y el caso se registra en `registro_ambiguos`. En el piloto hay 24 de 200 casos del estrato `Multiple` más otras combinaciones: **es la principal fuente de desacuerdo esperada**. Un texto con dos incidentes independientes no se parte: se etiqueta el primero mencionado y se registra como ambiguo (decisión pendiente: ¿aceptar multietiqueta en una versión posterior? Requeriría otra métrica).

## 3. Cuatro conceptos que no deben mezclarse
| Concepto | Quién lo asigna | Qué significa | Cómo se usa |
|---|---|---|---|
| **Categoría** (`CATEGORIA_CONOCIDA` + código) | humano o modelo | el texto sustenta una categoría del eje A | clasificación (precisión, recall, F1 por clase) |
| **Información insuficiente** (`EVIDENCIA_INSUFICIENTE`) | humano | el texto es ambiguo, está cortado o empata; otra persona con más datos podría decidir | mide con qué frecuencia el corpus no alcanza; es la referencia para evaluar la abstención del modelo |
| **Fuera de alcance** (`FUERA_DE_ALCANCE`) | humano | incidente real pero ajeno al sistema (robo físico, incendio) | se cuenta aparte; no entra al entrenamiento del clasificador |
| **Abstención** (`ABSTENCION`) | **solo el modelo** | el margen entre las dos mejores clases está bajo el umbral | cobertura y riesgo por umbral; **nunca se anota a mano**; no equivale a error |

`DESCONOCIDA` (v1) mezclaba los tres últimos; en v2 deja de ser etiqueta de entrenamiento. En el piloto VCDB, `action.physical` (24 casos) y `action.environmental` (5) son candidatos naturales a `FUERA_DE_ALCANCE`; los resúmenes de noticia sin método, a `EVIDENCIA_INSUFICIENTE` (`COMPARACION_VERIS_INCIDESEC.md`).

## 4. Mapeo con `categorias_incidente` por organización
Hechos del esquema real: `categorias_incidente(id, organizacion_id, codigo ≤ 60, nombre ≤ 120, deleted_at)`, única por organización y `lower(codigo)` vigente; **ninguna migración inserta filas** (no hay catálogo global). Propuesta (no implementada): cada organización crea categorías cuyo `codigo` coincide con el código canónico; Spring Boot resuelve el código **en la organización de la sesión** y, si no existe, devuelve la sugerencia sin categoría aplicable (nunca crea una ni usa la de otra organización). Alternativa con nombres propios: tabla de mapeo por organización (DDL, propuesta aparte, sin aplicar). El eje B no se guarda como categoría. Integración y límites: `METODOLOGIA_OBSERVACION_5.md`.

## 5. Límites de aplicar estas categorías a cada corpus
- **VCDB (corpus A):** resúmenes de incidentes públicos en inglés, 72 % de EE. UU., sesgo de divulgación; la tarea (clasificar un incidente ya analizado) no es la de IncideSec (alertas y correos al inicio). `EVENTO_BENIGNO` no existe aquí. Sirve como **piloto de procedimiento**, no como evidencia de utilidad en MYPES bolivianas.
- **Correos (corpus B):** SpaPhish cubre solo phishing frente a legítimo; sin remitente real (anonimizado). Las demás categorías no tienen soporte en correo.
- **Wazuh (corpus E, laboratorio; antes «C»):** alertas sintéticas de un autor único; apoyan `ACCESO_NO_AUTORIZADO`, `VULNERABILIDAD_CONFIGURACION` y `EVENTO_BENIGNO`, pero describen el laboratorio, no una organización real.
- Etiquetas VERIS, de SpaPhish y de Wazuh **no son equivalentes**: se mantienen corpus y tareas separados salvo decisión humana registrada (`FUENTES_Y_CORPUS.md`).

## 6. Decisiones que usted debe tomar (recomendación entre paréntesis)
1. ¿Aprueba las 6 categorías del eje A y los 3 estados humanos del eje B? (Sí, y fijar la versión como `v2`; si cambia después, nueva `version_dataset`.)
2. ¿`FUERA_DE_ALCANCE` como estado y no como categoría? (Sí.)
3. Regla de múltiples técnicas: vector de entrada + comentario. (Mantener; revisar con el kappa de la calibración.)
4. Segundo evaluador B: ¿quién? **No se simuló.** (Una persona distinta, con la guía leída; idealmente alguien del tutor/laboratorio.)
5. Tamaño de la muestra doble anotada: la ficha cubre los 200 casos del piloto (20 de calibración, 152 principales, 28 sellados de test). (Anotar al menos calibración + 60 principales antes de decidir si se completa.)
6. Fecha de congelamiento de `version_dataset` y confirmación de licencias (ver `FUENTES_Y_CORPUS.md`).

Hasta que se aprueben 1 y 4, el entrenamiento definitivo está **bloqueado** y no se publica ningún modelo.
