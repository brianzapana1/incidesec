package com.incidesec.backend.evidencias.web.dto;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Nunca incluyen ruta_privada ni organizacionId. */
public final class EvidenciaDtos {

    private EvidenciaDtos() {
    }

    public record EvidenciaResponse(UUID id, UUID incidenteId, String nombreOriginal, String mime, long tamanoBytes, String sha256,
            String estado, UUID subidaPor, String subidaPorNombre, Instant creadaAt, Instant retencionHasta) {
    }

    /** retencionHasta solo con RETENIDA (opcional) y debe ser futura. */
    public record CambiarEstadoRequest(@NotNull @Pattern(regexp = "^(VIGENTE|RETENIDA|ARCHIVADA)$") String estado, Instant retencionHasta) {
    }
}
