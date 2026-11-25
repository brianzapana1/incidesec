package com.incidesec.smtp.recepcion;

import java.util.List;

/**
 * Sobre SMTP de una transacción (RFC 5321 §2.3.1): lo que dijo el cliente fuera del contenido.
 *
 * @param helo          argumento de HELO o EHLO
 * @param remitente     ruta inversa de MAIL FROM; vacía para {@code <>}
 * @param destinatarios destinatarios aceptados por RCPT TO, en orden
 * @param tls           F7: protocolo y suite de la sesión cifrada (p. ej. {@code TLSv1.3 TLS_AES_128_GCM_SHA256});
 *                      vacío si la transacción fue en texto plano
 */
public record Sobre(String helo, String remitente, List<String> destinatarios, String tls) {

    public Sobre {
        destinatarios = List.copyOf(destinatarios);
        tls = tls == null ? "" : tls;
    }

    /** Transacción sin TLS (F1–F6). */
    public Sobre(String helo, String remitente, List<String> destinatarios) {
        this(helo, remitente, destinatarios, "");
    }
}
