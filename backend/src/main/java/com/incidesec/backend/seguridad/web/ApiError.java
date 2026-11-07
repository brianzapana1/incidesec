package com.incidesec.backend.seguridad.web;

import java.time.Instant;
import java.util.UUID;

public record ApiError(String codigo, String mensaje, Instant timestamp, UUID correlacion) {

    public static ApiError de(String codigo, String mensaje) {
        return new ApiError(codigo, mensaje, Instant.now(), UUID.randomUUID());
    }
}
