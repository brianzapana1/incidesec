package com.incidesec.backend.seguridad.mfa;

import java.time.Duration;

/** Adaptador de correo SALIENTE (SMTP). Independiente del gateway Postfix/Rspamd de correo entrante. */
public interface MfaMailer {
    void enviar(String correoDestino, String codigo, Duration vigencia) throws MfaEnvioException;

    /**
     * Mensaje de texto del propio backend (p. ej. invitacion del SUPERADMIN) por la MISMA ruta que el OTP: dominios de entrega privada por el SMTP propio (con referencia de un solo uso),
     * el resto por el proveedor real; un dominio reservado sin ruta privada nunca sale. Un mensaje puede llevar un enlace de activacion: no usar para contenido que deba ir a la IA.
     */
    default void enviarTexto(String correoDestino, String asunto, String texto) throws MfaEnvioException {
        throw new MfaEnvioException("SMTP_NO_SOPORTADO", "Este adaptador de correo no envia mensajes de texto", null);
    }

    /** true si el SMTP es una captura local de laboratorio (Mailpit): el mensaje no sale de la maquina. */
    default boolean capturaLocal() {
        return false;
    }
}
