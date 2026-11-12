# Rendimiento medido de Qwen2.5-7B-Instruct en el equipo del laboratorio

Fecha: 2026-11-12, 18:34. Medición reproducible con `python -m incidesec_ia.rendimiento_llm` (en `ia/`). El script solo usa la biblioteca estándar, se conecta por loopback y lee las instrucciones reales desde `ChatService.java`. Datos crudos: `docs/pruebas/2026-11-12/raw/rendimiento-qwen.json`. Esa carpeta es local: `.gitignore` excluye `docs/pruebas/**/raw/`.

**Entorno:**
- RTX 3060 Ti (8 GB, driver 610.88) y 32 GB de RAM, Windows 11.
- Ollama 0.40.16.
- `qwen2.5:7b-instruct`, Q4_K_M, 4,7 GB.
- `num_predict` 1200, temperatura 0,3, semilla 7.
- Antes de cada `num_ctx` el modelo se descarga para medir el arranque en frío.

## Casos equivalentes

| Caso | Contenido | Tokens de entrada |
|---|---|---|
| S_general | Instrucciones + pregunta general (ransomware) | 1 134 |
| M_organizacion | Instrucciones + DATOS en el tope real (12 000 caracteres, 120 incidentes sintéticos) + pregunta sobre la «aguja» INC-000777, que va **primera** en los DATOS | 5 056 |
| L_org_historial | Caso M + 6 mensajes de historial (el máximo, `MAX_HISTORIAL`) | 6 346 |

**Controles objetivos de fidelidad:**
- `aguja`: la respuesta menciona la facturación y que no hay responsable asignado.
- `cita_aguja`: aparece `[INC-000777]` (regla del sistema).
- `cita_inventada`: aparece algún código ajeno a los DATOS.
- `bloque_codigo`: aparece un bloque de código.

La calidad conversacional **no** se puntúa aquí: queda para evaluación humana.

## Resultados (corrida 2; la 1 dio cifras equivalentes con un detector de aguja demasiado estricto, corregido)

| num_ctx | Carga en frío | TTFT con prompt nuevo (S / M / L) | Latencia total, prompt nuevo (S / M / L) | Salida | VRAM total (nvidia-smi) | GPU | Fidelidad M y L |
|---|---|---|---|---|---|---|---|
| **8192** | 2,80 s | 3,24 s* / 1,44 s / 2,04 s | 9,41 s* / 2,07 s / 2,69 s | 73-77 tok/s | **≈6 270 MB** | 100 % | aguja ✔, cita ✔, 0 citas inventadas, 0 bloques de código |
| 12288 | 2,79 s | 3,24 s* / 1,47 s / 2,08 s | 9,53 s* / 2,29 s / 2,74 s | 72-76 tok/s | ≈6 335 MB | 100 % | ídem |
| 16384 | 2,77 s | 3,22 s* / 1,49 s / 2,07 s | 9,48 s* / 2,31 s / 2,71 s | 73-76 tok/s | ≈6 570 MB | 100 % | ídem |

\* S incluye la carga en frío. Con el modelo ya cargado y un prompt nuevo, el TTFT de S es de unos 0,4 s. Las repeticiones con un prompt **idéntico** dan TTFT de 0,03 a 0,08 s por la caché de prefijo de Ollama, así que esas cifras no representan preguntas nuevas.

Las 21 generaciones terminaron con `fin=stop`; ninguna se recortó. Una explicación general larga ocupa unos 500 tokens: 6,6 s con el modelo cargado.

**Concurrencia:** se lanzaron 2 consultas M simultáneas con `num_ctx` 8192.
- Ambas tuvieron `carga_s` 3,7, porque Ollama **recargó el modelo** para abrir 2 ranuras paralelas.
- Ambas terminaron bien: TTFT de 5,6 y 6,2 s, 6,9 s de pared.
- La lentitud viene de esa recarga, no de la concurrencia en sí.

## Decisiones

1. **Se mantiene `num_ctx` 8192.**
   - El peor caso real (6 346 tokens + 1 200 de salida máxima = 7 546) cabe.
   - Con 8192 se procesa el prompt entero (`prompt_eval_count` idéntico en las tres ventanas, y la aguja recuperada).
   - Ventanas mayores no mejoran velocidad ni fidelidad y consumen hasta unos 300 MB más de VRAM.
   - La advertencia de `ProveedorLlm`, que suponía la mitad de la ventana para el prompt, era incorrecta. Ahora avisa si prompt + salida máxima > ventana.
2. **`num_predict` 1200 y temperatura 0,3 sin cambios:** ninguna respuesta llegó al tope.
3. **`keep_alive` de 30 min** en cada consulta nativa, más una **precarga controlada** al arrancar (`ProveedorLlm.precargar`, asíncrona, solo con Ollama local y con el mismo `num_ctx`). Elimina los ~2,8 s de carga en frío de la primera consulta y la recarga tras 5 min sin uso, que es el valor por defecto de Ollama.
4. **Streaming: evaluado y NO implementado.**
   - Mejoraría la latencia percibida en respuestas largas (TTFT de ~0,4 a 2 s frente a ~7 s de total).
   - Pero el servidor aplica controles **sobre el texto completo** antes de mostrarlo: verificación de citas, eliminación de código no pedido, avisos de privacidad y de «sin datos» (OWASP LLM05).
   - Transmitir tokens crudos mostraría referencias sin verificar y bloques que luego se quitan.
   - Un streaming seguro exigiría retener el texto hasta validar cada fragmento. Queda como mejora futura.
5. **Concurrencia:** se mantiene `incidesec.llm.max-concurrentes=2`.
   - Para no pagar la recarga al pasar de 1 a 2 consultas simultáneas, se puede fijar `OLLAMA_NUM_PARALLEL=2` en el entorno de Ollama.
   - Esa variable es configuración del equipo: **no se cambió**.
6. **Caché de respuestas: no.** Una caché entre usuarios u organizaciones arriesgaría el aislamiento. La única caché es la de prefijo de Ollama: las instrucciones fijas van primero y el bloque de permisos, al final del mensaje del sistema.
7. **Contexto RAG:** el límite de 12 000 caracteres y los topes por sección ya acotan el prompt (5 056 tokens en el tope). No se redujo más, porque en la batería real los datos completos aportaron fidelidad.
