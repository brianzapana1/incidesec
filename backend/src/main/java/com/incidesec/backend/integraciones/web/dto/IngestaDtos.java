package com.incidesec.backend.integraciones.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/**
 * Contrato de ingesta de senales. NO lleva organizacion, dominio ni fuente: la identidad sale de la credencial validada.
 * Los eventos NO se validan con Bean Validation: cada uno se normaliza y se acepta o rechaza por separado (ingesta parcial).
 */
public final class IngestaDtos {

    public static final int MAX_EVENTOS = 100;

    private IngestaDtos() {
    }

    public record EventoEntrada(String identificadorExterno, String titulo, String descripcion, Instant fechaEvento,
            Integer severidadTecnica, JsonNode metadatos) {
    }

    public record LoteRequest(@Size(max = 180) String idempotenciaClave, @NotEmpty @Size(max = MAX_EVENTOS) List<EventoEntrada> eventos) {
    }

    /** resultado: REGISTRADA, DUPLICADA o RECHAZADA; motivo solo en RECHAZADA (codigo fijo, nunca el dato recibido). */
    public record ResultadoEvento(int indice, String resultado, String motivo) {
    }

    public record IngestaResponse(UUID ejecucionId, UUID correlacionId, String estado, boolean repetida, int recibidos,
            int registrados, int duplicados, int fallidos, List<ResultadoEvento> resultados) {
    }
}
