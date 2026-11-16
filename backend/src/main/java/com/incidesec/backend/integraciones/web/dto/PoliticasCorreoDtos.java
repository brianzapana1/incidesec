package com.incidesec.backend.integraciones.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/** Politicas de correo de una fuente CORREO y su publicacion al gateway. Ningun DTO lleva organizacion: sale de la sesion o de la clave del colector. */
public final class PoliticasCorreoDtos {

    private PoliticasCorreoDtos() {
    }

    public record CrearPoliticaRequest(@NotBlank @Size(max = 80) String codigo, @NotBlank @Size(max = 160) String nombre,
            @Size(max = 2000) String descripcion, @NotNull Integer prioridad, @NotNull JsonNode condiciones, @NotBlank String accion) {
    }

    /** El codigo no cambia: identifica la regla en el gateway y en la auditoria. */
    public record ActualizarPoliticaRequest(@NotBlank @Size(max = 160) String nombre, @Size(max = 2000) String descripcion,
            @NotNull Integer prioridad, @NotNull JsonNode condiciones, @NotBlank String accion) {
    }

    /**
     * estado: BORRADOR, PENDIENTE (publicacion o desactivacion solicitada), APLICADA (el gateway confirmo), ERROR (el gateway fallo) o
     * INACTIVA. versionVigente: la version que el gateway confirmo y sigue aplicando (null si ninguna).
     */
    public record PoliticaResponse(UUID id, UUID fuenteId, String codigo, String nombre, String descripcion, int prioridad, JsonNode condiciones,
            String accion, boolean activaDeseada, String estado, int version, String hashConfiguracion, Instant aplicadaConfirmadaAt,
            Integer versionVigente, Instant updatedAt) {
    }

    public record DespliegueResponse(UUID id, String tipo, String estado, Integer version, String hashNueva, String hashAnterior,
            UUID solicitadoPor, Instant solicitadaAt, Instant finalizadaAt, String error) {
    }

    /** Lo que recibe el gateway: config es el texto exacto sobre el que se calculo hash (SHA-256). */
    public record DespliegueGateway(UUID id, String tipo, UUID politicaId, String config, String hash) {
    }

    public record PendientesGateway(List<DespliegueGateway> despliegues) {
    }

    /** Resultado REAL de la instalacion en el gateway; sin el, nada figura como aplicado. */
    public record ResultadoGatewayRequest(@NotBlank @Pattern(regexp = "CONFIRMADO|FALLIDO") String estado,
            @Pattern(regexp = "[0-9a-f]{64}") String hashAplicado, @Size(max = 255) @Pattern(regexp = "[A-Za-z0-9_.:/ -]*") String referencia,
            @Size(max = 500) @Pattern(regexp = "[A-Za-z0-9_.:/ -]*") String error) { // solo codigos de motivo: lo leen usuarios con FUENTES_LEER
    }
}
