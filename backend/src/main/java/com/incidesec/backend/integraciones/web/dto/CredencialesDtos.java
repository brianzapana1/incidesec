package com.incidesec.backend.integraciones.web.dto;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Credenciales de colector (D-C2-01). Ningun DTO de lectura lleva el secreto ni su huella; {@code claveApi} solo viaja al crear o rotar. */
public final class CredencialesDtos {

    private CredencialesDtos() {
    }

    /** passwordActual: reautenticacion de quien crea la credencial (no se guarda ni se registra). expiraEnDias: opcional, 1 a 365. */
    /** ambito (H-14): INGESTA (por defecto), POLITICAS u ORDENES; los dos ultimos solo en fuentes CORREO. */
    public record CrearCredencialRequest(@NotBlank @Size(max = 128) String passwordActual, @Min(1) @Max(365) Integer expiraEnDias,
            @jakarta.validation.constraints.Pattern(regexp = "INGESTA|POLITICAS|ORDENES") String ambito) {
    }

    /** solapamientoHoras: tiempo durante el cual la credencial anterior sigue valiendo (0 = se revoca de inmediato; maximo 168). */
    public record RotarCredencialRequest(@NotBlank @Size(max = 128) String passwordActual, @Min(0) @Max(168) Integer solapamientoHoras,
            @Min(1) @Max(365) Integer expiraEnDias) {
    }

    public record RevocarCredencialRequest(@NotBlank @Size(max = 128) String passwordActual) {
    }

    /** Respuesta de crear/rotar: {@code claveApi} se muestra UNA sola vez y no puede recuperarse despues. */
    public record CredencialCreada(UUID id, UUID fuenteId, String identificadorPublico, String claveApi, Instant expiraAt, String aviso, String ambito) {
        @Override
        public String toString() {
            return "CredencialCreada[id=" + id + ", claveApi=***]";
        }
    }

    public record CredencialResponse(UUID id, UUID fuenteId, String identificadorPublico, String estado, boolean vigente, Instant creadaAt,
            UUID creadaPor, Instant expiraAt, Instant revocadaAt, UUID revocadaPor, Instant ultimoUsoAt, String ambito) {
    }
}
