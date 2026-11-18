package com.incidesec.backend.integraciones.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Consulta bajo demanda del contenido de UN correo retenido (D). El contenido llega del gateway, es NO CONFIABLE y nunca se guarda en
 * PostgreSQL: vive en memoria unos minutos para la persona que lo pidio. Todos los tamanos estan acotados aqui (frontera de confianza).
 */
public final class ContenidoCorreoDtos {

    public static final int MAX_TEXTO = 200_000;
    public static final int MAX_HTML = 400_000;

    private ContenidoCorreoDtos() {
    }

    public record Adjunto(@NotBlank @Size(max = 255) String nombre, @Size(max = 120) String tipo, long tamano) {
    }

    /** cabeceras: lista blanca elegida por el adaptador (no todas). urls: solo texto, jamas se navegan. adjuntos: solo metadatos. */
    public record ContenidoMensaje(@NotNull @Size(max = 40) Map<@NotBlank @Size(max = 60) String, @Size(max = 2000) String> cabeceras,
            @Size(max = MAX_TEXTO) String texto, @Size(max = MAX_HTML) String html,
            @NotNull @Size(max = 200) List<@NotBlank @Size(max = 2000) String> urls,
            @NotNull @Size(max = 50) List<@Valid Adjunto> adjuntos, boolean truncado) {
    }

    /** estado: PENDIENTE (aun no la toma el gateway), EN_PROCESO, LISTO, ERROR, EXPIRADA. contenido solo con LISTO. */
    public record SolicitudContenidoResponse(UUID id, UUID senalId, String estado, String codigo, Instant expiraAt, ContenidoMensaje contenido) {
    }

    /** Lo que recibe el gateway: solicitud, cola y destinatario esperado; el adaptador valida la cola y que el destinatario figure (una cola reutilizada es OTRO mensaje). */
    public record PendienteContenido(UUID id, String smtpQueueId, String destinatario) {
    }

    public record PendientesContenido(List<PendienteContenido> solicitudes) {
    }

    /** codigo: motivo fijo del adaptador (p. ej. COLA_NO_ENCONTRADA, MENSAJE_DEMASIADO_GRANDE, FALLO_POSTCAT). */
    public record ResultadoContenidoRequest(@NotBlank @Pattern(regexp = "LISTO|ERROR") String estado,
            @NotBlank @Size(max = 60) @Pattern(regexp = "[A-Za-z0-9_.:/ -]+") String codigo, @Valid ContenidoMensaje contenido) {
    }
}
