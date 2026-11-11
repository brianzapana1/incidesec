package com.incidesec.backend.ia.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import tools.jackson.databind.JsonNode;

/** DTO de la asistencia de IA. Ninguno recibe organizacionId: sale de la sesion. La salida original de la IA viaja tal cual se guardo. */
public final class IaDtos {

    private IaDtos() {
    }

    /** Estado operativo: si el clasificador no esta disponible, la interfaz lo muestra como NO DISPONIBLE (nunca inventa una prediccion). */
    public record EstadoIa(boolean habilitada, boolean servicioDisponible, boolean clasificadorDisponible, String motivoClasificador, String versionModelo,
            String versionTaxonomia, boolean datosEnsayo, boolean permitirNoValidado, Map<String, String> mecanismos) {
    }

    /** Sugerencia persistida en resultados_ia: propuesta original inmutable + decision humana (si existe). */
    public record Sugerencia(UUID id, String tipo, UUID incidenteId, String modeloCodigo, String versionModelo, String estadoModelo, JsonNode salida,
            JsonNode referencias, String decision, UUID solicitadoPor, Instant creadaAt, UUID decisionPor, Instant decisionAt, String justificacion,
            JsonNode salidaModificada) {
    }

    /** decision: ACEPTADA | MODIFICADA (exige salidaModificada y motivo) | RECHAZADA (exige motivo). */
    public record DecisionRequest(@NotBlank @Pattern(regexp = "ACEPTADA|MODIFICADA|RECHAZADA") String decision, @Size(max = 1000) String motivo,
            Map<String, Object> salidaModificada) {
    }

    public record AsistenteRequest(@NotBlank @Size(max = 2000) String consulta, UUID incidenteId) {
    }

    public record AsistenteRespuesta(UUID resultadoId, String intencion, String texto, boolean hayDatos, boolean rechazada, List<String> referencias,
            List<String> advertencias, String versionMecanismo) {
    }
}
