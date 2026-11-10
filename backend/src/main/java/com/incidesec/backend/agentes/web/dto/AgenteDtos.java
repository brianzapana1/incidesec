package com.incidesec.backend.agentes.web.dto;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** DTO de agentes Wazuh. Ninguno lleva organizacion (sale de la sesion) ni claves de inscripcion o secretos. */
public final class AgenteDtos {

    private static final String TEXTO = "[^\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]*";

    private AgenteDtos() {
    }

    /** wazuhAgentId puede ir vacio hasta que el agente se inscribe; es el id tecnico DENTRO de la fuente (no hostname, IP ni grupo). */
    public record SolicitarRequest(@NotNull UUID fuenteId, @NotBlank @Size(max = 200) @Pattern(regexp = TEXTO) String nombreEquipo,
            @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]*") String wazuhAgentId, UUID activoId) {
    }

    /** passwordActual: reautenticacion de quien aprueba (no se guarda ni se registra). */
    public record AprobarRequest(@NotBlank @Size(max = 128) String passwordActual, @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]*") String wazuhAgentId) {
    }

    public record RechazarRequest(@NotBlank @Size(max = 1000) @Pattern(regexp = TEXTO) String motivo) {
    }

    public record RevocarRequest(@NotBlank @Size(max = 128) String passwordActual, @NotBlank @Size(max = 1000) @Pattern(regexp = TEXTO) String motivo) {
    }

    public record ActivoRequest(UUID activoId) {
    }

    public record AgenteResponse(UUID id, UUID fuenteId, UUID activoId, String wazuhAgentId, String nombreEquipo, String estadoVinculacion,
            String estadoConexion, UUID solicitadoPor, Instant solicitadoAt, UUID aprobadoPor, Instant aprobadoAt, Instant ultimaConexionAt,
            UUID revocadoPor, Instant revocadoAt, String motivoRevocacion, int version) {
    }
}
