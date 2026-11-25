package com.incidesec.smtp.cola;

/**
 * Estado de un mensaje ya aceptado (con {@code 250}). Ningún estado significa «entregado»: la entrega es F6.
 * Un mensaje aceptado nunca se borra por cambiar de estado.
 */
public enum EstadoMensaje {
    /** F2: aceptado de forma durable y todavía sin decisión de política. */
    ACEPTADO
}
