package com.incidesec.backend.seguridad.mfa;

import java.time.Instant;
import java.util.UUID;

/** Factor inscrito (tabla factores_mfa, V36). El secreto cifrado nunca se imprime ni sale por la API. */
public record FactorMfa(UUID id, UUID organizacionId, UUID usuarioId, String tipo, byte[] secretoCifrado, String claveVersion,
        String estado, Instant creadoAt, Instant confirmadoAt, Instant revocadoAt, Instant ultimoUsoAt) {

    public static final String TOTP = "TOTP";
    public static final String CORREO = "CORREO";
    public static final String PENDIENTE = "PENDIENTE";
    public static final String ACTIVO = "ACTIVO";
    public static final String REVOCADO = "REVOCADO";

    public boolean activo() {
        return ACTIVO.equals(estado);
    }

    @Override
    public String toString() {
        return "FactorMfa[id=" + id + ", tipo=" + tipo + ", estado=" + estado + ", secreto=***]";
    }
}
