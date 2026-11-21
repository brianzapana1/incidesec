package com.incidesec.smtp.recepcion;

/**
 * Punto donde un mensaje ya validado se confía (o no) a un almacenamiento durable.
 * La sesión solo responde {@code 250} si el resultado es {@link Resultado#DURABLE}.
 */
@FunctionalInterface
public interface Aceptacion {

    enum Resultado { DURABLE, NO_DURABLE }

    /**
     * @param sobre     remitente y destinatarios aceptados
     * @param contenido mensaje sin dot-stuffing, con CR LF en cada línea
     * @throws Exception cualquier fallo; la sesión responde {@code 451}
     */
    Resultado aceptar(Sobre sobre, byte[] contenido) throws Exception;

    /** F1: no hay cola durable aprobada; el mensaje validado se descarta y la sesión responde 451. */
    Aceptacion SIN_PERSISTENCIA_F1 = (sobre, contenido) -> Resultado.NO_DURABLE;
}
