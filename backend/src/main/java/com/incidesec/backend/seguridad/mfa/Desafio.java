package com.incidesec.backend.seguridad.mfa;

import java.time.Instant;
import java.util.UUID;

/** Desafio de verificacion por correo (tabla desafios_verificacion). Solo guarda el HMAC del codigo, nunca el codigo. */
public record Desafio(UUID id, UUID organizacionId, UUID usuarioId, String codigoHash, Instant creadoAt, Instant enviadoAt,
        Instant expiraAt, int intentos, int maxIntentos, int reenvios, Instant consumidoAt, Instant invalidadoAt) {

    public boolean activo(Instant ahora) {
        return consumidoAt == null && invalidadoAt == null && expiraAt.isAfter(ahora);
    }

    @Override
    public String toString() {
        return "Desafio[id=" + id + ", organizacionId=" + organizacionId + ", intentos=" + intentos + "]";
    }
}
