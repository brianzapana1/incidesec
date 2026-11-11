# Protocolo de evaluación: incidentes similares y resúmenes (fases IA-5 e IA-6)

Fecha: 2026-11-10. Estado: **DISEÑADO**. El código de medición está implementado y probado con datos de prueba; **no hay juicios humanos ni resultados**.

## 1. Incidentes similares (recuperación)

**Qué se compara.** Se usa el título, la descripción (hasta 4 000 caracteres) y el código de categoría del incidente. Pasan por `componer()`, que admite pesos por campo; el valor por defecto es 1 para cada campo. Después se normalizan a minúsculas sin acentos.
- El vocabulario TF-IDF se ajusta con los candidatos más la consulta, para que una sola palabra común no infle la similitud (defecto corregido, `AUDITORIA_CIENTIFICA_IA.md` C-14).
- Los candidatos son, como máximo, los 200 incidentes más recientes **de la misma organización**, sin el consultado. Los elige Spring.

**Qué significa un resultado.** Es un candidato a antecedente, no una equivalencia. La interfaz lo dice expresamente.

**Juicios humanos (pendiente):**
1. Muestra de consultas:
   - Laboratorio: incidentes de prueba de `Incidesec_test`, redactados en español para la evaluación (corpus E; antes «C»).
   - Piloto: casos VCDB, en inglés, solo para el procedimiento.
2. Para cada consulta, una persona marca todos los candidatos relevantes, o ninguno.
   - Relevante significa que sirve como antecedente para tratar este incidente: misma técnica, mismo activo o misma respuesta útil.
   - Compartir palabras no basta.
3. Una segunda persona revisa el 20 % de los juicios. Se informa el acuerdo y el kappa.
4. Las consultas se dividen en **desarrollo** (para ajustar el umbral con `elegir_umbral_relevancia`) y **evaluación** (se informan una vez).

**Métricas** (`evaluar_recuperacion`):
- MRR y precisión@k (k = 5).
- Recall@k **solo si los juicios son completos**. Si no, la función devuelve `null` con una nota.
- Tasa de acierto en consultas sin antecedentes: lo correcto es no devolver nada.

Siempre se excluyen la consulta y todo su grupo de escenario.

**Análisis cualitativo.** Para 10 consultas se registra qué antecedente fue útil y cuál fue un falso amigo, es decir, uno con muchas palabras comunes pero que no sirve.

**Retroalimentación en el sistema.** Aceptar o rechazar una sugerencia de similares queda guardado en `resultados_ia` con su motivo. Puede usarse como juicio adicional, señalado como juicio *en uso* y no como juicio de evaluación ciega.

## 2. Resúmenes verificables

**Qué produce** (`resumir_incidente`, versión `resumen-estructurado-1`, determinista y **no generativo**):
- estado actual;
- hechos: fragmentos literales con su campo de origen;
- evidencias consultadas: nombre y estado, nunca la ruta privada;
- acciones registradas: las últimas 10;
- incertidumbres, producidas por reglas con nombre: `SIN_CATEGORIA`, `SIN_RESPONSABLE`, `SIN_EVALUACION_RIESGO`, `SIN_EVIDENCIAS`, `SENALES_PENDIENTES` y `ACCIONES_TRUNCADAS`;
- datos desconocidos, incluido "no consultado por falta de permiso";
- advertencias de texto con forma de instrucción.

**Métricas:**
- **Fidelidad factual** (`verificar_resumen`): proporción de afirmaciones que aparecen literalmente en su fuente, más la lista de afirmaciones sin respaldo. Al ser extractivo debería ser 1,0; la medida detecta errores de implementación.
- **Cobertura**: de los campos presentes en el incidente, cuántos aparecen (`cobertura_campos` para el formato plano).
- **Omisiones relevantes**: una persona lista, para cada incidente de la muestra, los datos que esperaría ver y se cuenta cuántos faltan.
- **Utilidad**: rúbrica de 1 a 5 aplicada por dos revisores, con acuerdo informado. **No** se usan ROUGE ni BLEU como evidencia de utilidad.

**Lo que no se debe afirmar**: que el resumen "entiende" o "redacta". Es un procedimiento extractivo con reglas fijas.

## 3. Estado de cada pieza
| Pieza | Estado |
|---|---|
| Cálculo de métricas de recuperación y de fidelidad | IMPLEMENTADO y PROBADO con datos de prueba |
| Ajuste del umbral con juicios | IMPLEMENTADO (`elegir_umbral_relevancia`). Sin juicios, el umbral 0,10 es **provisional** |
| Juicios humanos, rúbrica y segunda persona | **PENDIENTE** |
| Resultados | **Ninguno** |
