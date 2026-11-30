package com.incidesec.backend.riesgos.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.riesgos.servicio.PerfilRiesgoService;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.RecorridoResponse;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.ResumenResponse;

import jakarta.validation.Valid;

/**
 * Asistente temporal del perfil de riesgo (D-DB-58: sin persistencia). POST porque el cuerpo lleva respuestas que no deben viajar en la URL ni en
 * registros de acceso. Exige RIESGOS_EVALUAR: orienta una evaluacion, no redefine criterios ni modelos.
 */
@RestController
@RequestMapping("/api/riesgos/perfil")
public class PerfilRiesgoController {

    private final PerfilRiesgoService servicio;

    public PerfilRiesgoController(PerfilRiesgoService servicio) {
        this.servicio = servicio;
    }

    @PostMapping("/recorrido")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public RecorridoResponse recorrido(@Valid @RequestBody PerfilRequest req) {
        return servicio.recorrido(req);
    }

    @PostMapping("/resumen")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public ResumenResponse resumen(@Valid @RequestBody PerfilRequest req) {
        return servicio.resumen(req);
    }
}
