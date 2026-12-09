package com.incidesec.backend.senales.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/** DTO de la bandeja de senales. Nunca se exponen entidades ni se recibe una organizacion: sale de la sesion. */
public final class SenalDtos {

    /** Texto libre de usuario: sin caracteres de control salvo saltos de linea. */
    public static final String TEXTO = "[^\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]*";

    private SenalDtos() {
    }

    public record MotivoRequest(@NotBlank @Size(max = 1000) @Pattern(regexp = TEXTO) String motivo) {
    }

    public record RevisarRequest(@Size(max = 1000) @Pattern(regexp = TEXTO) String nota) {
    }

    public record AsociarRequest(@NotNull UUID incidenteId, @NotBlank @Size(max = 1000) @Pattern(regexp = TEXTO) String motivo) {
    }

    public record SenalResumen(UUID id, String fuenteTipo, String fuenteClave, String titulo, Instant fechaEvento, Instant recibidaAt,
            Integer severidadTecnica, String estado, int asociaciones, boolean relevante, String sospecha,
            String correoVeredicto, String correoCategoria, String correoGateway, String correoClasificacionIa, java.util.List<String> correoMotivos) {
        /** Senal sin evaluacion de correo (cualquier otro origen). Los campos correo* son lo que el motor decidio DESPUES de la decision tecnica inicial; el estado de revision de la senal no cambia. */
        public SenalResumen(UUID id, String fuenteTipo, String fuenteClave, String titulo, Instant fechaEvento, Instant recibidaAt,
                Integer severidadTecnica, String estado, int asociaciones, boolean relevante, String sospecha) {
            this(id, fuenteTipo, fuenteClave, titulo, fechaEvento, recibidaAt, severidadTecnica, estado, asociaciones, relevante, sospecha, null, null, null, null, java.util.List.of());
        }
    }

    public record Asociacion(UUID incidenteId, String incidenteCodigo, String incidenteTitulo, String incidenteEstado, UUID vinculadaPor,
            Instant vinculadaAt, String motivo) {
    }

    /** Una asociacion vista desde un incidente: la senal enlazada. */
    public record SenalDeIncidente(SenalResumen senal, UUID vinculadaPor, Instant vinculadaAt, String motivo) {
    }

    public record AdjuntoMeta(String nombreOriginal, String nombreNormalizado, String mime, Long tamanoBytes, String sha256) {
    }

    public record EventoHistorial(String accion, UUID actorId, Instant fecha, String motivo) {
    }

    /** correo / wazuh: extension tecnica tal como se registro (null si la senal no es de ese origen). */
    public record SenalDetalle(UUID id, String fuenteTipo, String fuenteClave, String identificadorExterno, String titulo, String descripcion,
            Instant fechaEvento, Instant recibidaAt, Integer severidadTecnica, String estado, String hashOrigen, JsonNode payloadOriginal,
            JsonNode correo, JsonNode wazuh, List<AdjuntoMeta> adjuntos, List<Asociacion> asociaciones, List<EventoHistorial> historial) {
    }
}
