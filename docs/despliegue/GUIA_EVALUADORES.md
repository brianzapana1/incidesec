# Guía de prueba para la relatora, el tutor y el panelista

Esta guía se usa cuando el estudiante envíe el enlace privado. Hasta la fecha (2026-11-11) **no existe un enlace**. Los datos del entorno de demostración son ficticios y llevan el prefijo `[DEMO]`.

## Antes de empezar
- Recibirá un enlace `https://…` y, por un canal separado, su dominio de organización, su correo y una contraseña temporal. El sistema le pedirá cambiarla en el primer acceso.
- Use un navegador actualizado (Chrome, Edge o Firefox). Funciona también en el teléfono.
- No cargue información real ni personal.

## Recorrido sugerido (15–20 minutos)
| # | Qué hacer | Qué debería ver |
|---|---|---|
| 1 | Inicie sesión y recargue la página | La sesión se conserva; arriba, su nombre y su organización |
| 2 | Cambie el idioma (ES/EN) y el tema (claro/oscuro) | Cambian sin recargar |
| 3 | Abra **Incidentes** y luego `[DEMO] Correo que suplanta al banco…` | Detalle, historial de acciones, evidencias con su huella SHA-256 y la evaluación de riesgo 5×5 |
| 4 | (Solo el tutor) Registre un incidente `[DEMO]` y agregue una acción | Código `INC-…`, la acción en el historial y la auditoría |
| 5 | Abra **Riesgos** | La matriz 5×5, si el estudiante cargó un modelo. Si no, el mensaje de modelo no configurado |
| 6 | Abra **Señales** | Vacía mientras no exista el laboratorio Wazuh/Postfix (así lo declara el proyecto) |
| 7 | En un incidente, panel **Asistencia de IA** | «No disponible» o «sin modelo validado»: el sistema **no** inventa predicciones |
| 8 | Abra **Auditoría** (si su rol lo permite) | Eventos con el nombre y el correo de quien actuó |
| 9 | Escriba en la barra una dirección inexistente, p. ej. `/xyz` | Página de «no encontrado» |
| 10 | Cierre la sesión y pulse «atrás» en el navegador | Le pide iniciar sesión de nuevo |

## Qué no se demuestra en este entorno
- Correo entrante real (Postfix/Rspamd) y alertas reales de Wazuh: están en preparación.
- Un modelo de IA validado: no hay etiquetas humanas aprobadas.
- MFA TOTP: el proyecto solo lo habilita en el laboratorio.

## Cuestionario de usabilidad (al terminar el recorrido)
Se usa la escala **SUS** (System Usability Scale, Brooke 1996): diez afirmaciones con valores de 1 (muy en desacuerdo) a 5 (muy de acuerdo).
1. Creo que usaría este sistema con frecuencia.
2. El sistema me pareció innecesariamente complejo.
3. El sistema me pareció fácil de usar.
4. Creo que necesitaría ayuda técnica para usarlo.
5. Las funciones están bien integradas.
6. Hay demasiadas inconsistencias.
7. La mayoría de las personas aprendería a usarlo rápido.
8. Me resultó engorroso de usar.
9. Me sentí seguro usándolo.
10. Tuve que aprender mucho antes de poder usarlo.

**Puntaje:** para los ítems impares se suma (valor − 1) y para los pares (5 − valor). La suma se multiplica por 2,5, lo que da una escala de 0 a 100. Además se anotan:
- el tiempo de cada tarea del recorrido;
- si la tarea se completó sin ayuda;
- un comentario libre.

Los resultados solo existen cuando una persona real responde. **Hasta la fecha no hay respuestas registradas.**

## Cómo reportar observaciones
Anote la fecha y hora, la pantalla, lo que hizo y lo que esperaba. Si aparece una «referencia» en un mensaje de error, cópiela: permite localizar el evento sin revelar datos.
