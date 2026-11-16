package com.incidesec.backend.ia.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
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

    /**
     * Pantalla en la que esta el usuario (la informa la interfaz). NO autoriza nada: el servidor solo la usa para elegir que consultar
     * con la organizacion y los permisos de la sesion. filtro: estado de la bandeja de incidentes o nivel de la pantalla de riesgos.
     * filtros: los de la URL de la bandeja de senales (q, origen, estado, desde, hasta, sevMin, sevMax); el servidor valida cada valor e
     * ignora los que no reconoce.
     */
    public record PaginaContexto(@Pattern(regexp = "[A-Z_]{2,30}") String tipo, UUID id, @Pattern(regexp = "[A-Z_]{0,30}") String filtro,
            @jakarta.validation.constraints.Min(0) @jakarta.validation.constraints.Max(100000) Integer pagina,
            @Size(max = 8) Map<@Pattern(regexp = "[A-Za-z]{1,20}") String, @Size(max = 100) String> filtros) {
        public PaginaContexto(String tipo, UUID id, String filtro, Integer pagina) {
            this(tipo, id, filtro, pagina, null);
        }
    }

    public record PreguntaRequest(@NotBlank @Size(max = 2000) String pregunta, @Pattern(regexp = "es|en") String idioma, @jakarta.validation.Valid PaginaContexto pagina) {
        public PreguntaRequest(String pregunta, String idioma) {
            this(pregunta, idioma, null);
        }
    }

    /** generado=true solo si el texto lo produjo el modelo indicado; false = respuesta fija del sistema (sin datos autorizados). */
    public record Respuesta(Mensaje pregunta, Mensaje respuesta, boolean generado, String modelo, List<String> advertencias) {
    }
}
