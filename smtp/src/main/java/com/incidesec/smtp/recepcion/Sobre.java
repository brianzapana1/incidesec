package com.incidesec.smtp.recepcion;

import java.util.List;

/**
 * Sobre SMTP de una transacción (RFC 5321 §2.3.1): lo que dijo el cliente fuera del contenido.
 *
 * @param helo          argumento de HELO o EHLO
 * @param remitente     ruta inversa de MAIL FROM; vacía para {@code <>}
 * @param destinatarios destinatarios aceptados por RCPT TO, en orden
 */
public record Sobre(String helo, String remitente, List<String> destinatarios) {

    public Sobre {
        destinatarios = List.copyOf(destinatarios);
    }
}
