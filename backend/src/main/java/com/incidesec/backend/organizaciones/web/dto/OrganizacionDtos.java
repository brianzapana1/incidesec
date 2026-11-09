package com.incidesec.backend.organizaciones.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** DTO de configuracion de organizacion. Nunca incluye organizacionId ni la ruta privada del logotipo. */
public final class OrganizacionDtos {

    private OrganizacionDtos() {
    }

    /**
     * nombreVisible: nombre mostrado (el de la organizacion si no hay uno propio). personalizada=false indica que no hay
     * fila de configuracion y que los demas valores son los de la plataforma. logoVersion = SHA-256 del logotipo (sirve para cache).
     */
    public record ConfiguracionResponse(String nombreVisible, String colorPrimario, String colorSecundario, String modoInterfaz,
            String idioma, String zonaHoraria, boolean tieneLogo, String logoVersion, boolean personalizada) {
    }

    /** Sustitucion completa de los campos editables. Los colores son #RRGGBB: no existe ningun campo de CSS libre. */
    public record ActualizarConfiguracionRequest(
            @Size(max = 160) String nombreVisible,
            @NotNull @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String colorPrimario,
            @NotNull @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String colorSecundario,
            @NotNull @Pattern(regexp = "^(CLARO|OSCURO|SISTEMA)$") String modoInterfaz,
            @NotBlank @Size(max = 15) @Pattern(regexp = "^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})?$") String idioma,
            @NotBlank @Size(max = 80) String zonaHoraria) {
    }
}
