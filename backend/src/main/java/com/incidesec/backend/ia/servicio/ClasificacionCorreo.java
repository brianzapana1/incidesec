package com.incidesec.backend.ia.servicio;

import java.util.List;

import tools.jackson.databind.JsonNode;

/**
 * Respuesta ya validada de POST /v1/clasificar-correo. categoria puede ser null solo si el clasificador se abstiene. validado = TODOS los
 * modelos de la cascada vienen en estado VALIDADO (el margen de LinearSVC no es una probabilidad: se guarda tal cual, sin convertirlo).
 */
public record ClasificacionCorreo(String categoria, boolean abstencion, JsonNode margenes, JsonNode umbrales, List<Modelo> modelos, String versionCascada,
        JsonNode sombra) {

    /** Sin resultado de modo sombra. */
    public ClasificacionCorreo(String categoria, boolean abstencion, JsonNode margenes, JsonNode umbrales, List<Modelo> modelos, String versionCascada) {
        this(categoria, abstencion, margenes, umbrales, modelos, versionCascada, null);
    }

    public record Modelo(String versionModelo, String sha256Modelo, String estado, String versionTaxonomia) {
    }

    public boolean validado() {
        return !modelos.isEmpty() && modelos.stream().allMatch(m -> "VALIDADO".equals(m.estado()));
    }
}
