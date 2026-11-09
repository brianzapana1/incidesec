package com.incidesec.backend.seguridad.mfa;

import java.time.Instant;
import java.util.UUID;

/**
 * Desafio de verificacion (tabla desafios_verificacion, V36). Solo guarda el HMAC del codigo, nunca el codigo.
 * V36 no tiene enviado_at: el instante del ultimo envio se deriva como expiraAt - vigencia.
 */
public record Desafio(UUID id, UUID organizacionId, UUID usuarioId, UUID factorId, String finalidad, String codigoHash,
        Instant creadoAt, Instant expiraAt, int intentos, int maxIntentos, int reenvios, int maxReenvios,
        Instant consumidoAt, Instant invalidadoAt) {

    public static final String MFA_LOGIN = "MFA_LOGIN";
    public static final String MFA_ALTA = "MFA_ALTA";

    public boolean activo(Instant ahora) {
        return consumidoAt == null && invalidadoAt == null && expiraAt.isAfter(ahora);
    }

    @Override
    public String toString() {
        return "Desafio[id=" + id + ", organizacionId=" + organizacionId + ", finalidad=" + finalidad + ", intentos=" + intentos + "]";
    }
}
