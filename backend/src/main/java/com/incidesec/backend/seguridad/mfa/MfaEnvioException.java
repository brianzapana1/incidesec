package com.incidesec.backend.seguridad.mfa;

/** Fallo al entregar el correo al servidor SMTP. El mensaje nunca contiene el codigo ni el destinatario. */
public class MfaEnvioException extends RuntimeException {
    public MfaEnvioException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
