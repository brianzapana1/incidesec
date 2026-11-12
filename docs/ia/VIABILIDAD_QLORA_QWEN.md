# Viabilidad de ajustar Qwen2.5-7B con LoRA/QLoRA

Fecha: 2026-11-12. Estado: **EVALUADO, NO EJECUTADO**. No se descargaron pesos, herramientas ni datos para esto, y no se entrenó nada.

## 1. Primero: ¿hay un objetivo que RAG y las instrucciones no resuelven?

En la conversación real del estudiante con `INC-000001` aparecieron cuatro defectos. Ninguno exige ajustar el modelo, y cada uno ya tiene un control en el servidor.

| Defecto observado | Causa | Control aplicado (hito 2026-11-12) | ¿Lo resolvería un ajuste fino? |
|---|---|---|---|
| Afirmó que el usuario era administrador y dueño | El modelo no recibía la identidad real y la dedujo del texto | Bloque USUARIO AUTENTICADO con los permisos efectivos de la sesión (Spring Security), regla 7 | No. Los permisos cambian por usuario y en tiempo real; un modelo ajustado no los conoce |
| Generó Python para asignar responsables y sugirió ejecutarlo | No conocía las funciones reales | Catálogo FUNCIONES DE INCIDESEC filtrado por permisos (regla 8). El servidor quita los bloques de código no pedidos (`depurarCodigo`, OWASP LLM05) | Solo en parte, y sin garantía. El filtro del servidor es determinista |
| Mencionó evidencias o alertas de procedencia dudosa | El contexto no decía qué se había consultado | Línea CONSULTADO en DATOS y regla 1 | No. Es información de cada consulta |
| Confundió señales e incidentes | Faltaba la distinción en el contexto | Etiqueta en DATOS y regla 4 | No |

Conclusión: los problemas venían de **anclaje e información**, no de capacidad ni de estilo del modelo. Se corrigen con controles verificables en Spring Boot. Un ajuste fino no puede garantizar autorización ni aislamiento, que deben seguir en el servidor (OWASP LLM06).

## 2. Opciones comparadas

| Opción | Costo | Riesgo | Utilidad esperada | Estado |
|---|---|---|---|---|
| A. Qwen actual + RAG estructurado + instrucciones | Ya existe | Bajo: autorización en el servidor | Alta: cubre los defectos de la §1 | **Implementado** |
| B. Mejores instrucciones y ejemplos (few-shot) | Bajo: tokens por consulta; las instrucciones van primero para aprovechar la caché de prefijo de Ollama | Bajo | Media: estilo y formato | Parcial: instrucciones revisadas |
| C. Recuperar documentación verificada de IncideSec (manual de uso, flujos y permisos) | Medio: hay que redactar y mantener el manual | Bajo, si el manual se versiona y se revisa | Alta para el «cómo hago X», sin inventar | **Recomendado como siguiente paso.** El catálogo de funciones es su versión mínima |
| D. QLoRA de estilo con datos de instrucción autorizados | Alto (§3) | Medio y alto: olvido, sesgo de estilo, mantenimiento, reproducibilidad | Baja mientras no exista un dataset de instrucciones aprobado | **No justificado ahora** |

## 3. Requisitos técnicos de un QLoRA (si en el futuro se justifica)

| Recurso | Necesidad estimada | Equipo del estudiante | Comentario |
|---|---|---|---|
| VRAM | QLoRA 4 bits de un 7B con `gradient checkpointing`, lote 1 y secuencia de 1024 a 2048 tokens: unos 7 a 10 GB según la herramienta (Unsloth declara menos) | RTX 3060 Ti, 8 GB. El escritorio ya usa unos 1,2 GB y Ollama con Qwen unos 5 GB más (medido: 6,27 GB en total con el modelo cargado) | **Marginal.** Exige descargar Ollama y probablemente secuencias cortas. POR VERIFICAR con una prueba real |
| Descargas | Pesos base en formato Hugging Face: unos 15 GB en fp16, o unos 5,5 GB ya cuantizados a 4 bits. PyTorch con CUDA: unos 2,5 GB. Más `transformers`, `peft`, `bitsandbytes` y `trl` | Sin descargar | El GGUF de Ollama **no sirve** para entrenar: se necesitan los pesos originales |
| Sistema | Linux o WSL2 recomendado. En Windows nativo, `bitsandbytes` y Unsloth son menos estables | Windows 11 | POR VERIFICAR |
| Despliegue | Fusionar el adaptador, convertirlo a GGUF (llama.cpp), cuantizarlo y crear un Modelfile; o un ADAPTER de Ollama si la arquitectura Qwen2 lo admite | — | Soporte de ADAPTER para Qwen2 en Ollama: POR VERIFICAR |
| Datos | Unos cientos a pocos miles de pares instrucción-respuesta **redactados y aprobados por personas**, sin datos de empresas ni conversaciones de usuarios | **No existen** | Bloqueante |
| Evaluación | Batería fija con expectativas humanas (`BATERIA_CALIDAD_CHAT_QWEN.md`) antes y después, con los mismos casos y la misma semilla. Nunca Qwen evaluando a Qwen | Batería disponible | Sin una mejora medida, no se adopta |

## 4. Riesgos

- **Datos:** prohibido entrenar con corpus públicos de forma indiscriminada, con datos privados de empresas o con conversaciones de usuarios (privacidad, consentimiento y fuga entre organizaciones por memorización; OWASP LLM02/LLM04).
- **Seguridad:** un modelo ajustado puede perder parte del alineamiento base. La resistencia a inyecciones de instrucciones debe volver a medirse.
- **Reproducibilidad:** hay que versionar el adaptador, la semilla, el dataset (hash), la herramienta y la versión de cada librería.
- **Mantenimiento:** cada cambio de funciones de IncideSec obligaría a reentrenar. El catálogo del servidor y RAG se actualizan sin entrenar.

## 5. Utilidad académica y decisión

Como trabajo académico, un QLoRA sería un experimento de estilo con una pregunta clara: «¿mejora la claridad medida por evaluadores humanos sin empeorar la fidelidad?». **Hoy no hay datos de instrucción autorizados**, y los defectos observados ya tienen controles deterministas. Decisión: **no realizar el ajuste fino en este hito**. Si el tutor lo solicita, el orden sería:

1. Redactar y aprobar un dataset de instrucciones.
2. Hacer una prueba de VRAM en WSL2 con secuencias de 1024 tokens.
3. Comparar contra la opción A con la batería humana.
