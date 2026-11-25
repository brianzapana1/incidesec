package com.incidesec.smtp.cola;

/**
 * Estado de un mensaje ya aceptado (con {@code 250}). Un mensaje aceptado nunca se borra por cambiar de estado.
 * Transiciones permitidas (las aplica {@link ColaDurable#cambiarEstado}):
 * <pre>
 *   RETENIDO ──LIBERAR (F5)──► LIBERADO ──entrega (F6)──► ENTREGADO | ENTREGA_FALLIDA
 *   PENDIENTE_ENTREGA ──entrega (F6)──► ENTREGADO | ENTREGA_FALLIDA
 *   PENDIENTE_ENTREGA | LIBERADO ──RETENER (F5)──► RETENIDO
 * </pre>
 * {@code RECHAZADO} y {@code DIFERIDO} nunca están en {@code estado/}: solo describen eventos de {@code outbox/rechazos/}
 * de mensajes que NO se aceptaron.
 */
public enum EstadoMensaje {
    /** F2: aceptado de forma durable sin decisión de política (cola abierta sin clasificador, o mensaje de F2). */
    ACEPTADO,
    /** F4: la política decidió ENTREGAR o ADVERTIR; espera la entrega de F6. */
    PENDIENTE_ENTREGA,
    /** F4: la política decidió RETENER, o el análisis quedó incompleto (fallo cerrado); espera una orden LIBERAR (F5). */
    RETENIDO,
    /** F5: una orden LIBERAR autorizada por IncideSec lo sacó de la retención. Liberado NO es entregado. */
    LIBERADO,
    /** F6: hay una copia publicada en el buzón de CADA destinatario. */
    ENTREGADO,
    /** F6: al menos un destinatario falló de forma permanente; los entregados constan por destinatario. */
    ENTREGA_FALLIDA,
    /** Solo en {@code outbox/rechazos/}: respondido con 5xx por la política; no se guardó el contenido. */
    RECHAZADO,
    /** Solo en {@code outbox/rechazos/}: respondido con 4xx por la política; el cliente puede reintentar. */
    DIFERIDO
}
