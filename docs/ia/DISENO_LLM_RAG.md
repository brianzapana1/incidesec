# Diseño de evolución: asistente con LLM + RAG (fase IA-7, solo diseño)

Fecha: 2026-11-10. Estado: **DISEÑADO**, nada implementado, instalado ni contratado. Este diseño parte del asistente actual, que funciona por reglas e intenciones cerradas (`asistente.py`, `asistente-reglas-2`) y **no es generativo**.

## 1. Qué cambiaría y qué no
- **Cambia**: el usuario podría preguntar en lenguaje natural ("¿qué se hizo con los correos de facturas falsas este mes?"), y la respuesta se redactaría a partir de fragmentos recuperados.
- **No cambia**:
  - Spring Boot sigue siendo el único que autentica, toma la organización de la sesión, aplica los permisos, lee PostgreSQL y arma el contexto.
  - El LLM no tiene herramientas de escritura, no ve la BD y no ejecuta SQL. Tampoco recibe nada que el usuario no pueda ver.

## 2. Arquitectura propuesta
1. **Recuperación (R)** en Spring, con el mismo filtro de organización y permisos que hoy:
   - se eligen los candidatos (incidentes, acciones, evidencias por nombre, señales resumidas) con el recuperador TF-IDF actual;
   - más adelante, con un índice de *embeddings* local por organización, guardado aparte y nunca compartido entre organizaciones.
2. **Contexto**: cada fragmento lleva un id visible (`incidente:INC-000123`, `evidencia:<uuid>`), su fuente y su fecha. El contenido de correos y alertas va marcado como **dato no confiable**.
3. **Generación (G)**: instrucciones fijas del sistema, que obligan a citar solo ids presentes y a responder "no hay evidencia" si falta.
4. **Verificación posterior** en Spring:
   - toda referencia citada debe estar en el contexto enviado (regla ya implementada para el asistente actual);
   - las afirmaciones sin cita se marcan;
   - la respuesta se guarda como `resultados_ia` de tipo `RESPUESTA_CHAT`, con `hash_contexto`;
   - la conversación puede persistirse en `conversaciones_ia` / `mensajes_ia`, tablas que ya existen.

## 3. Modelo local o API externa
| Criterio | LLM local (p. ej. 7–8 B cuantizado con llama.cpp / Ollama) | API externa |
|---|---|---|
| Datos | No salen de la máquina | Salen datos de incidentes a un tercero: exige contrato, base legal y anonimización. **No se hará sin aprobación** |
| Hardware | ~6–8 GB de RAM o VRAM y CPU/GPU dedicados; latencia de segundos | Ninguno local |
| Coste | Sin coste por uso | Coste por token y dependencia del proveedor |
| Reproducibilidad | Versión fijada del modelo y sus pesos (hash) | El proveedor puede cambiar el modelo |
| Recomendación | Preferible para MYPES con datos sensibles, **tras un estudio de recursos** | Solo con datos sintéticos o anonimizados, para comparar |

No se instaló ningún modelo grande ni se envió información a APIs externas (regla del hito).

## 4. Amenazas específicas y controles
| Amenaza | Control |
|---|---|
| Inyección de instrucciones en correos o alertas | El contenido va delimitado como dato. Las instrucciones del sistema prohíben obedecerlo y no hay herramientas. La detección heurística actual se mantiene como alerta. |
| Fuga entre organizaciones | El índice y el contexto se filtran en Spring por la organización de la sesión. No hay caché compartida. Pruebas como las de `IaIT` (A no ve B). |
| Alucinación | Cita obligatoria de ids, verificación posterior y "no hay evidencia" cuando el contexto está vacío. |
| Exfiltración por la respuesta | Solo se cita lo enviado, sin enlaces externos, y la salida pasa por los mismos límites de tamaño. |

## 5. Evaluación necesaria antes de llamarlo "funcionalidad"
- Lista cerrada de casos (la del asistente actual ampliada) con resultado esperado.
- Fidelidad: % de afirmaciones respaldadas por un fragmento citado, revisado por dos personas.
- Cobertura de la respuesta y tasa de "no hay evidencia" correctas.
- Robustez ante 30 o más casos de inyección redactados para la prueba.
- Latencia y consumo de memoria en el hardware objetivo.
- Comparación con el asistente por reglas, que es el baseline.

Hasta tener esa evaluación se presenta como **propuesta de trabajo futuro**.
