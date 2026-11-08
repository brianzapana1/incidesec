package com.incidesec.backend.incidentes.web.dto;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** DTO de la API de incidentes. Nunca se exponen entidades JPA. */
public final class IncidenteDtos {

    /** PostgreSQL no admite U+0000 en texto: se rechaza con 400. */
    static final String SIN_NUL = "[^\u0000]*";

    private IncidenteDtos() {
    }

    public record CrearIncidenteRequest(
            @NotBlank @Size(max = 250) @Pattern(regexp = SIN_NUL) String titulo,
            @NotBlank @Size(max = 10000) @Pattern(regexp = SIN_NUL) String descripcion,
            UUID categoriaId,
            UUID activoPrincipalId) {
    }

    /** Solo campos editables; el estado y el responsable tienen endpoints y permisos propios. Al menos uno debe venir. */
    public record ActualizarIncidenteRequest(
            @Size(max = 250) @Pattern(regexp = SIN_NUL) String titulo,
            @Size(max = 10000) @Pattern(regexp = SIN_NUL) String descripcion,
            UUID categoriaId,
            UUID activoPrincipalId) {
    }

    public record CambiarEstadoRequest(
            @NotBlank @Pattern(regexp = "[A-Z_]{3,30}") String estado,
            @Size(max = 4000) @Pattern(regexp = SIN_NUL) String detalle) {
    }

    public record AsignarResponsableRequest(@NotNull UUID responsableId) {
    }

    public record RegistrarAccionRequest(
            @Pattern(regexp = "[A-Z][A-Z_]{2,39}") String tipo,
            @NotBlank @Size(max = 4000) @Pattern(regexp = SIN_NUL) String detalle) {
    }

    public record IncidenteResponse(UUID id, String codigo, String titulo, String descripcion, UUID categoriaId,
            UUID activoPrincipalId, UUID responsableId, UUID creadoPor, String estado, Instant abiertoAt, Instant cerradoAt) {
    }

    public record IncidenteResumen(UUID id, String codigo, String titulo, String estado, UUID responsableId, Instant abiertoAt) {
    }

    public record AccionResponse(UUID id, UUID actorId, String accion, String detalle, String estadoAnterior,
            String estadoNuevo, Instant creadaAt) {
    }
}
