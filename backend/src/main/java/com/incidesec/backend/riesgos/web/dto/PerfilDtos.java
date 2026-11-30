package com.incidesec.backend.riesgos.web.dto;

import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Contrato del asistente TEMPORAL del perfil de riesgo. Sin persistencia: el servidor recibe las respuestas en cada llamada, calcula y responde;
 * no las guarda, no las registra en auditoria ni las devuelve. La respuesta solo lleva codigos e identificadores (los textos viven en la interfaz).
 */
public final class PerfilDtos {

    private PerfilDtos() {
    }

    public record RespuestaRequest(@NotNull @Size(min = 3, max = 6) String varianteId, @NotNull @Size(max = 8) List<@Size(min = 1, max = 40) String> codigos,
            @Size(max = 500) String texto) {
    }

    public record PerfilRequest(@NotNull @Size(max = 20) Map<@Size(min = 3, max = 3) String, RespuestaRequest> respuestas) {
    }

    public record ExplicacionRequest(@NotNull @jakarta.validation.Valid PerfilRequest perfil, @NotNull @jakarta.validation.constraints.Pattern(regexp = "es|en") String idioma, boolean autorizo) {
    }

    public record ExplicacionResponse(String explicacion, List<String> confirmar, String modelo, String versionBanco) {
    }

    public record ItemResponse(String posicion, String tipo, String varianteId, List<String> opciones, List<String> excluyentes, String estado) {
    }

    public record RecorridoResponse(String versionBanco, int total, List<ItemResponse> items, List<String> invalidadas, String siguiente, boolean completo) {
    }

    public record DimensionResponse(String dimension, boolean evaluable, Map<String, List<String>> declarado) {
    }

    public record ResumenResponse(String versionBanco, List<DimensionResponse> dimensiones, List<String> aConfirmar, List<String> orientaciones) {
    }
}
