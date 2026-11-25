package com.incidesec.smtp.politicas;

/**
 * Las cinco acciones de política de IncideSec, con los mismos nombres que {@code PoliticaCorreoValidador.ACCIONES} del
 * backend. Se deciden al final de DATA, antes del {@code 250}, igual que el gateway (milter de Rspamd).
 * En F4 ninguna acción entrega nada: ENTREGAR y ADVERTIR dejan el mensaje pendiente de la entrega de F6, y RETENER lo
 * deja retenido hasta una orden de liberación (F5).
 */
public enum Accion {
    /** Aceptar (250) y dejarlo pendiente de entrega. */
    ENTREGAR,
    /** Aceptar (250), pendiente de entrega, con aviso que se añadirá al entregar (F6); el contenido no se modifica. */
    ADVERTIR,
    /** Aceptar (250) y retener: no se entregará sin una orden de liberación válida. */
    RETENER,
    /** Rechazo permanente en SMTP ({@code 550 5.7.1}); nada se guarda porque nada se aceptó. */
    RECHAZAR,
    /** Rechazo temporal en SMTP ({@code 451 4.7.1}); el cliente reintentará. */
    DIFERIR
}
