package com.incidesec.backend.ia.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/** DTO del asistente conversacional (LLM + RAG). Ningun DTO recibe organizacionId ni usuarioId: salen de la sesion. */
public final class ChatDtos {

    private ChatDtos() {
    }

    /** habilitado: hay un proveedor configurado; local: el modelo corre en esta maquina (127.0.0.1). */
    public record EstadoChat(boolean habilitado, String modelo, boolean local, int maxCaracteresPregunta, int retencionDias) {
    }

    public record CrearConversacionRequest(@Size(max = 160) String titulo, UUID incidenteId) {
    }

    public record Conversacion(UUID id, String titulo, String estado, UUID incidenteId, Instant creadaAt, Instant actualizadaAt) {
    }

    /** oculto=true: la respuesta uso datos que exigen permisos que el lector ya no tiene; el contenido no se entrega. */
    public record Mensaje(UUID id, String rol, String contenido, JsonNode referencias, boolean oculto, Instant creadaAt) {
    }

    public record PreguntaRequest(@NotBlank @Size(max = 2000) String pregunta, @Pattern(regexp = "es|en") String idioma) {
    }

    /** generado=true solo si el texto lo produjo el modelo indicado; false = respuesta fija del sistema (sin datos autorizados). */
    public record Respuesta(Mensaje pregunta, Mensaje respuesta, boolean generado, String modelo, List<String> advertencias) {
    }
}
