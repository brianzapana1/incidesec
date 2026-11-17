# Diseño: clasificador TF-IDF + LinearSVC de phishing y enlaces engañosos en el gateway SMTP

Estado: **DISEÑO para aprobación. Nada implementado, nada instalado, ningún modelo añadido.** Fecha: 2026-11-17.

## 1. Restricciones (fijadas por el usuario)
- Solo el clasificador TF-IDF + LinearSVC ya previsto. Nexo (Ollama/Qwen) **nunca** en el camino SMTP síncrono.
- Reutilizar módulos de Rspamd; sin herramientas ni modelos nuevos.
- Ninguna decisión autónoma basada en IA hasta aprobar este diseño y sus pruebas. El correo no debe esperar a la IA, y un fallo de la IA no debe bloquear ni perder correo.

## 2. Hecho que condiciona el diseño
El servicio del clasificador corre hoy en el equipo del desarrollador (127.0.0.1:8090 de Windows). El gateway está en Azure. **El camino SMTP no puede llamar a ese servicio**: una dependencia síncrona hacia un portátil, a través de Cloudflare, añadiría latencia y puntos de fallo a cada mensaje. Hay dos caminos posibles; se recomienda el primero.

## 3. Propuesta por fases (de menor a mayor riesgo)
**Fase 0: evaluación sin tocar el correo.** Medir el modelo con el conjunto de evaluación sobre correo de laboratorio: precisión y exhaustividad de phishing, tasa de falsos positivos con correo legítimo en español, enlaces acortados y homógrafos. Criterio de paso acordado de antemano (p. ej. precisión ≥ X al umbral elegido). Resultado: informe, sin despliegue.

**Fase 1: asesor asíncrono (recomendada para la demostración).** Es la ruta que ya existe: el evento llega a IncideSec, el clasificador sugiere («Posible phishing»), la persona acepta o rechaza y de ahí nace el incidente con la matriz 5×5. No se necesita nada nuevo en Ubuntu. El correo ya fue decidido por las políticas; la IA solo etiqueta lo ocurrido. Límite: no puede impedir la entrega.

**Fase 2: señales en Rspamd en modo sombra (solo tras aprobar).** Un símbolo de Rspamd (`INCIDESEC_IA_PHISHING_*`, peso 0) calculado localmente en el gateway, sin efecto sobre la entrega. Requiere que el modelo ya entrenado (archivo de scikit-learn) viva en el gateway: es **mover un artefacto existente**, no añadir un modelo, pero necesita su aprobación expresa. Se registra la sugerencia como evidencia en IncideSec y se compara con la decisión humana durante un periodo fijado.

**Fase 3: la política decide, no la IA.** Si las métricas de la fase 2 lo justifican y usted lo aprueba, el símbolo se usa como **condición** de una política de correo creada en React (el motor ya acepta `simbolos` y `puntuacionMinima`), p. ej. «retener si `INCIDESEC_IA_PHISHING_ALTO`». La retención sigue siendo reversible (HOLD, liberación con aprobación de otra persona). No se rechaza ni se borra por IA.

## 4. Reutilización de Rspamd (sin módulos nuevos)
- Rspamd ya extrae URLs de cada mensaje y expone los símbolos de sus módulos (`phishing`, reputación de URL, SPF/DKIM/DMARC). El clasificador debe **consumir** esos símbolos y las URLs normalizadas como rasgos adicionales; no se reimplementa extracción de enlaces.
- Integración local futura: un símbolo Lua (como `incidesec_politicas.lua`) con tiempo límite estricto (decenas de milisegundos), **fail-open** (si falla o tarda, no hay símbolo y el correo sigue) y desactivable con una sola variable.
- Qué datos ve la IA: solo lo que ya sale del gateway (asunto, remitente, URLs, símbolos). El **cuerpo del mensaje no se envía** a IncideSec hoy. Si el modelo necesita texto del cuerpo, es una decisión de privacidad que debe aprobar usted y la organización (opt-in), no un detalle técnico.

## 5. Cadena de confianza y trazabilidad
Cada sugerencia guarda: modelo y versión (huella), umbral, rasgos relevantes, decisión humana y el identificador del mensaje (`smtpQueueId`). Se distingue siempre «propuesta de Rspamd», «sugerencia del clasificador», «acción real de Postfix» y «decisión de la persona»: son cuatro hechos distintos.

## 6. Pruebas necesarias antes de implementar
1. **Calidad offline:** matriz de confusión, precisión/exhaustividad por clase, curva PR y umbral; partición fija y semilla; correo legítimo en español (facturas, notificaciones bancarias reales) para falsos positivos.
2. **Adversariales:** URLs con homógrafos (`rnicrosoft`, cirílico), acortadores, texto en imagen, enlaces con texto que difiere del destino, mensajes muy cortos o vacíos.
3. **Latencia y degradación:** p95 del símbolo, tiempo límite respetado, correo entregado igual con el servicio caído (prueba de fail-open), sin acumulación de cola.
4. **Seguridad:** el clasificador no ejecuta ni descarga contenido de enlaces; entrada con tamaño limitado; autenticación entre componentes; sin PII en registros.
5. **Modo sombra:** acuerdo con la decisión humana durante N días; ninguna acción automática; interruptor de apagado probado.
6. **Regresión del gateway:** las políticas existentes siguen decidiendo igual con y sin el símbolo; paridad Java/Lua intacta.

## 7. Decisiones que necesito de usted
1. ¿La demostración se queda en la **fase 1** (ya disponible) y las fases 2–3 quedan como trabajo futuro?
2. Para la fase 2: ¿aprueba mover el artefacto del modelo ya entrenado al gateway, o prefiere que la IA permanezca fuera de Azure?
3. ¿Se permite enviar a IncideSec el **texto del cuerpo** (o solo asunto y URLs)?
4. Criterio de aceptación numérico (precisión mínima y falsos positivos máximos) para pasar de sombra a condición de política.
