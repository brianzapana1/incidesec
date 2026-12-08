package com.incidesec.backend.notificaciones.web.dto;

import java.time.Instant;
import java.util.UUID;

/** DTO de notificaciones internas. Nunca se recibe organizacion ni destinatario: salen de la sesion. */
public final class NotificacionDtos {

    private NotificacionDtos() {
    }

    /**
     * subtipo: regla que la genero (SENAL_RELEVANTE). prioridad: MEDIA, ALTA o CRITICA (prioridad de REVISION derivada del nivel de la
     * fuente; no es riesgo del negocio ni una clasificacion de IA). enlace: ruta interna de la interfaz, escrita por el servidor.
     */
    public record Notificacion(UUID id, String tipo, String subtipo, String prioridad, String titulo, String equipo, String enlace, boolean leida,
            Instant creadaAt, Instant leidaAt, java.util.Map<String, String> datos) {
        /** Sin datos descriptivos (avisos anteriores): la interfaz usa el texto generico del subtipo. */
        public Notificacion(UUID id, String tipo, String subtipo, String prioridad, String titulo, String equipo, String enlace, boolean leida, Instant creadaAt, Instant leidaAt) {
            this(id, tipo, subtipo, prioridad, titulo, equipo, enlace, leida, creadaAt, leidaAt, java.util.Map.of());
        }
    }

    public record Conteo(long noLeidas) {
    }
}
