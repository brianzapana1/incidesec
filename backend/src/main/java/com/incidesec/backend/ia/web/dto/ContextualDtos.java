package com.incidesec.backend.ia.web.dto;

import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Nexo contextual: UNA explicacion de una seccion, sin conversacion. Ningun campo autoriza nada: la organizacion, el usuario y los permisos salen de la sesion y
 * los datos del recurso se releen en el servidor. formulario solo trae la seleccion PROVISIONAL de un formulario aun no guardado (claves y valores acotados).
 */
public final class ContextualDtos {

    private ContextualDtos() {
    }

    public record ExplicarRequest(@Pattern(regexp = "[A-Za-z]{2,30}") String tema, @Pattern(regexp = "SENAL|INCIDENTE") String tipoRecurso, UUID recursoId,
            @Pattern(regexp = "es|en") String idioma,
            @Size(max = 12) Map<@Pattern(regexp = "[A-Za-z]{1,30}") String, @Size(max = 160) String> formulario) {
    }
}
