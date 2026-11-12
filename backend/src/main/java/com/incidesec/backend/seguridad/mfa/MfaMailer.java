package com.incidesec.backend.seguridad.mfa;

import java.time.Duration;

/** Adaptador de correo SALIENTE (SMTP). Independiente del gateway Postfix/Rspamd de correo entrante. */
public interface MfaMailer {
    void enviar(String correoDestino, String codigo, Duration vigencia) throws MfaEnvioException;

    /** true si el SMTP es una captura local de laboratorio (Mailpit): el mensaje no sale de la maquina. */
    default boolean capturaLocal() {
        return false;
    }
}
