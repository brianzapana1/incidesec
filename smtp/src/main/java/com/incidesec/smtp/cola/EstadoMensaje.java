package com.incidesec.smtp.cola;

/**
 * Estado de un mensaje ya aceptado (con {@code 250}). Ningún estado significa «entregado»: la entrega es F6.
 * Un mensaje aceptado nunca se borra por cambiar de estado.
 */
public enum EstadoMensaje {
    /** F2: aceptado de forma durable sin decisión de política (cola abierta sin clasificador, o mensaje de F2). */
    ACEPTADO,
    /** F4: la política decidió ENTREGAR o ADVERTIR; se conserva hasta que exista la entrega de F6. */
    PENDIENTE_ENTREGA,
    /** F4: la política decidió RETENER, o el análisis falló (fallo cerrado); espera una orden de liberación (F5). */
    RETENIDO
}
