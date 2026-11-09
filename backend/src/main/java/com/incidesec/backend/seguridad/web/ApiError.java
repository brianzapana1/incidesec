package com.incidesec.backend.seguridad.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/** motivos solo aparece en PASSWORD_DEBIL (codigos, nunca la clave). */
public record ApiError(String codigo, String mensaje, Instant timestamp, UUID correlacion,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<String> motivos) {

    public static ApiError de(String codigo, String mensaje) {
        return new ApiError(codigo, mensaje, Instant.now(), UUID.randomUUID(), null);
    }

    public static ApiError de(String codigo, String mensaje, List<String> motivos) {
        return new ApiError(codigo, mensaje, Instant.now(), UUID.randomUUID(), motivos);
    }
}
