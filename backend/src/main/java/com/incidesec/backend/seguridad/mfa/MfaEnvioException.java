package com.incidesec.backend.seguridad.mfa;

/** Fallo al entregar el correo al servidor SMTP. El mensaje nunca contiene el codigo ni el destinatario. */
public class MfaEnvioException extends RuntimeException {
    private final String codigo;

    public MfaEnvioException(String mensaje, Throwable causa) {
        this("SMTP_ERROR", mensaje, causa);
    }

    /** codigo: SMTP_AUTENTICACION, SMTP_TLS, SMTP_CONEXION, SMTP_DESTINATARIO, SMTP_RECHAZADO, SMTP_TIEMPO_AGOTADO, SMTP_NO_CONFIGURADO, SMTP_DESTINO_RESERVADO o SMTP_ERROR. */
    public MfaEnvioException(String codigo, String mensaje, Throwable causa) {
        super(mensaje, causa);
        this.codigo = codigo;
    }

    public String codigo() {
        return codigo;
    }
}
