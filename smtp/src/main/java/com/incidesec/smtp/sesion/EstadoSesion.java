package com.incidesec.smtp.sesion;

/** Estados de la máquina SMTP de F1 (tabla de {@code 08_FASE_F0_Y_PRIMER_HITO.md} §5, más CERRADA). */
public enum EstadoSesion {
    /** Banner enviado; falta HELO o EHLO. */
    SALUDO,
    /** Cliente identificado; sin transacción. */
    LISTO,
    /** MAIL FROM aceptado; sin destinatarios. */
    TRANSACCION,
    /** Al menos un RCPT TO aceptado. */
    CON_DESTINATARIOS,
    /** Leyendo el contenido de DATA: las líneas no son comandos. */
    DATOS,
    /** La sesión terminó (QUIT, demasiados errores o tiempo de espera). */
    CERRADA
}
