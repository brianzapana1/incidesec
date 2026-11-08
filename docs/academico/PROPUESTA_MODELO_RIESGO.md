# PROPUESTA DE MODELO DE RIESGO 5×5 — IncideSec

> **ESTADO: PROPUESTA PARA REVISIÓN. NO ES UNA DECISIÓN APROBADA NI UN MODELO VALIDADO.**
> Ningún umbral ni criterio de este documento está cargado en la base de datos ni activo. Los scripts asociados (`backend/sql/riesgos/`) están preparados y **no se ejecutaron**. Este documento no modifica `REFERENCIA_ACADEMICA_INCIDESEC.md`.
> Las cifras (umbrales, plazos orientativos) son **juicios de diseño** de esta propuesta; según la lectura de principios hecha para esta propuesta, ISO 31000 e ISO/IEC 27035 no establecen umbrales numéricos para una matriz 5×5 (pendiente de contrastar con el texto de las normas).

## 1. Objetivo del modelo
Que cada incidente tenga una valoración de riesgo **comparable, justificada y trazable**, que ordene la atención (RF-07) y se represente en una matriz de 25 combinaciones con su versión (RF-08). Es una ayuda a la **decisión humana**: el evaluador elige P e I y justifica; el sistema calcula R y el nivel según la matriz versionada. La IA, cuando exista, solo sugiere.

Relación con requisitos:
- **RF-07**: probabilidad + impacto → clasificación, justificación, evaluador, fecha, reevaluaciones históricas (§9, §11).
- **RF-08**: las 25 combinaciones, niveles y versión del modelo usada (§5, §11).
- **Escenario E07**: referido por el usuario; su contenido **no está en el repositorio** y no se asume aquí. *Por confirmar con el documento académico* (qué escenario representa y qué valores esperaría).

## 2. Definiciones
- **Probabilidad (P)**: grado de certeza, en una escala 1–5, de que el evento evaluado **produzca (o siga produciendo) el efecto descrito**, considerando los controles existentes. En un incidente ya ocurrido, P valora que las consecuencias se materialicen o se repitan/propaguen; no es "si ocurrió".
- **Impacto (I)**: gravedad de las consecuencias **si ocurren** sobre confidencialidad, integridad, disponibilidad, operación, aspecto económico y obligaciones legales o reputacionales de la organización, en escala 1–5.
- **Riesgo (R)** = **P × I** (entero de 1 a 25).
- **No confundir** con la severidad técnica de una alerta (`senales.severidad_tecnica`, 0–100): esa es un dato de origen; el riesgo es una valoración del incidente.

## 3. Niveles de probabilidad (propuesta)
| P | Nombre | Descripción |
|---|---|---|
| 1 | Muy baja | Excepcional: exige condiciones poco comunes; sin antecedentes en la organización. |
| 2 | Baja | Poco probable: puede ocurrir de forma aislada; los controles normalmente lo impiden. |
| 3 | Media | Posible: ha ocurrido o podría ocurrir en la organización o en similares; los controles lo reducen sin eliminarlo. |
| 4 | Alta | Probable: ha ocurrido en la organización y las condiciones que lo permitieron persisten. |
| 5 | Muy alta | Casi seguro o en curso: se materializa o se repite sin controles efectivos. |

Se evitaron frecuencias numéricas ("una vez al año") porque una MYPE no tiene históricos fiables que las respalden; se usan antecedentes y controles, que el evaluador puede observar.

## 4. Niveles de impacto (propuesta)
| I | Nombre | Descripción |
|---|---|---|
| 1 | Insignificante | Sin efecto en operación ni información; rutina. |
| 2 | Menor | Una persona o equipo; operación casi normal; información no sensible o sin pérdida. |
| 3 | Moderado | Un área o servicio no crítico; interrupción acotada; posible exposición limitada de información interna. |
| 4 | Mayor | Servicio crítico o varias áreas; exposición de información confidencial o de clientes; recuperación con esfuerzo significativo. |
| 5 | Severo | Detiene operaciones esenciales o compromete información crítica/datos personales a gran escala; consecuencias legales, económicas o reputacionales graves. |

Se mantiene **una sola escala de impacto** (la dimensión peor valorada manda) para no multiplicar criterios; es una limitación (§13).

## 5. Matriz completa (R = P × I) y nivel propuesto
Filas: probabilidad; columnas: impacto. Entre paréntesis, el nivel: **B**=BAJO, **M**=MEDIO, **A**=ALTO, **C**=CRÍTICO.

| P \ I | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|
| **1** | 1 (B) | 2 (B) | 3 (B) | 4 (B) | 5 (M) |
| **2** | 2 (B) | 4 (B) | 6 (M) | 8 (M) | 10 (A) |
| **3** | 3 (B) | 6 (M) | 9 (M) | 12 (A) | 15 (A) |
| **4** | 4 (B) | 8 (M) | 12 (A) | 16 (A) | 20 (C) |
| **5** | 5 (M) | 10 (A) | 15 (A) | 20 (C) | 25 (C) |

## 6. Umbrales propuestos, prioridad y tratamiento orientativo
| Nivel | R | Celdas | Prioridad (`prioridad` en BD) | Atención orientativa* | Tratamiento orientativo |
|---|---|---|---|---|---|
| BAJO | 1–4 | 8 | 4 | Planificada, dentro de la gestión normal | Aceptar o vigilar; registrar; corregir cuando convenga. |
| MEDIO | 5–9 | 7 | 3 | Dentro de la jornada o del siguiente día hábil | Asignar responsable; aplicar controles correctivos; seguimiento. |
| ALTO | 10–16 | 7 | 2 | Prioritaria, el mismo día | Responsable designado, plan de tratamiento, revisión por la dirección/encargado de seguridad. |
| CRÍTICO | 17–25 | 3 | 1 | Inmediata | Activar respuesta, escalar a dirección, contener y preservar evidencias, comunicar según obligaciones. |

\* Los plazos son **ilustrativos**, deben calibrarse con la capacidad real de la MYPE y no son resultados del estándar ni de datos recolectados.

### 6.1 Por qué estos umbrales
1. **Valores alcanzables**: P×I solo toma 14 valores distintos (1, 2, 3, 4, 5, 6, 8, 9, 10, 12, 15, 16, 20, 25). Los cortes se colocaron en **huecos naturales** (4|5, 9|10, 16|20) para que ningún corte parta un grupo de combinaciones equivalentes.
2. **BAJO ≤ 4**: abarca todo lo que tiene una dimensión mínima con la otra ≤ 4 y los pares (2,2); un evento de impacto o probabilidad insignificante no debe disputar recursos.
3. **MEDIO 5–9**: incluye la frontera de baja probabilidad–impacto máximo (1×5=5) y la posibilidad media con impacto moderado (3×3=9): merece responsable y seguimiento, no urgencia.
4. **ALTO 10–16**: probable y de impacto mayor (4×4=16) o posible y severo (3×5=15) son situaciones que exigen decisión el mismo día.
5. **CRÍTICO ≥ 17 (solo 20 y 25)**: se reserva a "alta/muy alta probabilidad con impacto severo", o muy alta con impacto mayor. Se eligió restrictivo (3 de 25 celdas) para que "crítico" conserve valor de alarma y no se sature la atención de una organización pequeña.
6. **Distribución 8/7/7/3**: evita una matriz dominada por un solo nivel.

**Alternativa a evaluar (B)**: CRÍTICO ≥ 15 (celdas 15, 16, 20, 25 → 6 celdas; ALTO quedaría en 10 y 12 → 4 celdas). Es más conservadora: eleva a crítico "posible y severo" (3×5) y "probable y mayor" (4×4). Se recomienda decidirla con casos reales (§12).

### 6.2 Limitaciones de los umbrales
- No están validados con datos reales ni con expertos; son un punto de partida razonado.
- El producto trata P e I como intercambiables: 1×5 (raro pero catastrófico) = 5 (MEDIO), igual que 5×1. Si la organización considera inaceptable un impacto 5 aunque sea improbable, se puede definir un modelo v2 con una **regla por celda** (la BD guarda el nivel por celda, no una fórmula): p. ej. impacto 5 ⇒ mínimo ALTO.
- Las escalas ordinales no son aditivas ni proporcionales; R es un orden, no una magnitud monetaria.
- La subjetividad del evaluador sigue siendo la fuente principal de variación (§8).
- Los plazos de atención son orientativos.

## 7. Ejemplos aplicados (ilustrativos, no casos reales)
| Escenario | P | I | R | Nivel | Justificación breve |
|---|---|---|---|---|---|
| Phishing: correo bloqueado por el filtro, nadie hizo clic | 3 | 1 | 3 | BAJO | La campaña existe, pero no hubo efecto. |
| Phishing: una persona de contabilidad entregó su contraseña | 4 | 4 | 16 | ALTO | Acceso a correo y sistema contable; la contraseña pudo usarse. |
| Phishing con credencial de administrador ya usada para entrar | 5 | 5 | 25 | CRÍTICO | Compromiso en curso con acceso privilegiado. |
| Malware: adware en un equipo de oficina | 3 | 2 | 6 | MEDIO | Un equipo, sin datos sensibles. |
| Ransomware en el servidor de archivos, sin respaldo reciente | 4 | 5 | 20 | CRÍTICO | Detiene operaciones y compromete información crítica. |
| Accesos no autorizados: intentos de fuerza bruta bloqueados por el sistema | 5 | 1 | 5 | MEDIO | Muy frecuentes, sin efecto; requiere vigilancia. |
| Acceso no autorizado a carpeta con datos de clientes | 4 | 4 | 16 | ALTO | Exposición de información confidencial. |
| Disponibilidad: caída de 2 h del sistema de facturación en horario normal | 3 | 3 | 9 | MEDIO | Servicio relevante, interrupción acotada. |
| Disponibilidad: caída de 2 días del sistema de facturación | 3 | 5 | 15 | ALTO | Detiene una operación esencial, probabilidad media de repetición. |

## 8. Criterios para reducir diferencias entre evaluadores
1. Descriptores anclados (§3–§4) visibles en la pantalla de evaluación (el endpoint `GET /api/riesgos/modelo` ya los entrega).
2. **Justificación obligatoria** (ya exigida) citando hechos: qué se vio, qué controles había, qué se afectó.
3. Valorar **sobre evidencia observada**, no sobre el peor caso imaginable; anotar los controles considerados.
4. Ante duda entre dos niveles de una escala, documentar el motivo y preferir el valor que la evidencia soporte; no promediar.
5. Para ALTO y CRÍTICO, **revisión de un segundo evaluador** (procedimiento organizacional; el sistema aún no lo impone).
6. **Sesión de calibración**: evaluar juntos los mismos casos de ejemplo y comparar resultados antes de operar.
7. Reevaluar al cambiar los hechos (nunca editar la evaluación anterior).

## 9. Procedimiento para revisar y validar el modelo
1. **Revisión de contenido** por el responsable del proyecto y el tutor: escalas, descriptores, umbrales y la alternativa B.
2. **Calibración con casos**: aplicar el modelo a un conjunto de escenarios representativos (fuente: escenarios del documento académico, entre ellos E07, por confirmar) por al menos dos evaluadores independientes.
3. **Medir concordancia** entre evaluadores (por ejemplo, porcentaje de coincidencia por nivel; opcionalmente un coeficiente de concordancia). El **criterio de aceptación lo define el usuario**; este documento no inventa una cifra.
4. **Ajustar** y repetir si el acuerdo es insuficiente, creando una **nueva versión** (§10); no editar la versión usada.
5. **Aprobación explícita** registrada (fecha, quién) antes de ejecutar R01 y R02.
6. Documentar los resultados reales en `docs/pruebas/<fecha>/` (sin inventar métricas) y recién entonces considerar el modelo validado.

## 10. Versionado por organización
- La tabla `modelos_riesgo` tiene `organizacion_id`: **cada organización tiene su(s) propio(s) modelo(s)**; `UNIQUE (organizacion_id, codigo, version_modelo)` y un índice único parcial garantiza **un solo vigente por código y organización**.
- El código propuesto es `RIESGO_5X5`, versión 1. Una versión 2 se crea con un nuevo script, se verifica y se activa (R02): la anterior pasa a no vigente **sin borrarse**.
- Un modelo con evaluaciones **no se edita ni se elimina** (FK `RESTRICT`); un cambio de criterios siempre es una versión nueva. *Limitación:* la BD no impide un `UPDATE` de las celdas de un modelo ya usado; es una regla de procedimiento (se recomienda un trigger en una migración futura, que requeriría aprobación).
- Para MYPES, el modelo propuesto se carga igual en cada organización (misma versión); cada una puede evolucionar después de forma independiente.

## 11. Conservación del modelo en el historial
Cada fila de `evaluaciones_riesgo` guarda `modelo_id` y los valores `probabilidad`, `impacto`, `valor` y `nivel`; una **clave foránea compuesta** a `matriz_riesgo_celdas(modelo_id, probabilidad, impacto, valor, nivel)` impide que el nivel guardado discrepe de la celda de ese modelo. Un trigger impide `UPDATE` y `DELETE`. Por eso, cambiar a la versión 2 **no reinterpreta** evaluaciones anteriores: la API devuelve `modeloCodigo` y `versionModelo` en cada una (RF-08).

## 12. Referencias de principios (sin atribuir umbrales)
- **ISO 31000** (gestión del riesgo): propone definir **criterios de riesgo** consistentes, y valorar identificando, analizando y evaluando, con registro y revisión periódica. Según esa lectura (no contrastada con el texto de la norma), no prescribe una matriz 5×5 ni umbrales numéricos: los criterios los define cada organización según su contexto.
- **ISO/IEC 27035** (gestión de incidentes de seguridad de la información): contempla evaluar y decidir sobre los eventos para clasificarlos y priorizar la respuesta, y aprender de ellos. Según esa misma lectura, no fija umbrales numéricos de nivel.
- Estas referencias se citan por **principios generales**; no se transcribieron cláusulas ni se verificó el texto de las normas en esta sesión.

## 13. Limitaciones generales y decisiones pendientes
1. Umbrales y descriptores **sin validar**; falta la sesión de calibración y la aprobación explícita.
2. Escala de impacto única; no se separa por dimensión.
3. Sin regla de piso por impacto máximo (variante v2 posible).
4. Contenido de E07 y redacción exacta de RF-07/RF-08 por contrastar con el documento académico.
5. Decidir entre umbral CRÍTICO ≥ 17 (propuesta principal) y ≥ 15 (alternativa B).
6. Procedimiento de segunda revisión para ALTO/CRÍTICO (organizacional o técnico).

## 14. Material preparado (no ejecutado)
`backend/sql/riesgos/` — R01 (carga sin activar), R02 (activación), R03 (verificación de solo lectura), R04 (retiro de versión no usada, `R04_retirar_modelo_no_usado.sql`), R05 (verificación de permisos), R06 (propuesta anti-`TRUNCATE`) y su `README.md` con el procedimiento. Las pruebas automatizadas del código usan un **fixture propio** que coincide numéricamente con esta propuesta por conveniencia; eso no la aprueba ni la valida.
