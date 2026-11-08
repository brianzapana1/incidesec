package com.incidesec.backend.riesgos.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/** DTO de la API de riesgos. Nunca se exponen entidades ni filas de BD. */
public final class RiesgoDtos {

    private RiesgoDtos() {
    }

    public record EvaluarRequest(
            @NotNull @Min(1) @Max(5) Integer probabilidad,
            @NotNull @Min(1) @Max(5) Integer impacto,
            @NotBlank @Size(max = 4000) @Pattern(regexp = "[^\u0000]*") String justificacion) {
    }

    public record ModeloResponse(UUID id, String codigo, int version, String descripcion, JsonNode criteriosProbabilidad,
            JsonNode criteriosImpacto, Instant vigenteDesde) {
    }

    public record CeldaResponse(int probabilidad, int impacto, int valor, String nivel, int prioridad) {
    }

    public record MatrizResponse(ModeloResponse modelo, List<CeldaResponse> celdas) {
    }

    public record EvaluacionResponse(UUID id, UUID incidenteId, UUID modeloId, String modeloCodigo, int versionModelo,
            UUID evaluadorId, int probabilidad, int impacto, int valor, String nivel, String justificacion, Instant evaluadaAt) {
    }

    public record IncidenteRiesgoResumen(UUID incidenteId, String codigo, String titulo, String estado, int probabilidad,
            int impacto, int valor, String nivel, Instant evaluadaAt) {
    }
}
