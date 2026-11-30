package com.incidesec.backend.riesgos.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.riesgos.servicio.PerfilNexoService;
import com.incidesec.backend.riesgos.servicio.PerfilRiesgoService;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.ExplicacionRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.ExplicacionResponse;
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
    private final PerfilNexoService nexo;

    public PerfilRiesgoController(PerfilRiesgoService servicio, PerfilNexoService nexo) {
        this.servicio = servicio;
        this.nexo = nexo;
    }

    @PostMapping("/recorrido")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public RecorridoResponse recorrido(@Valid @RequestBody PerfilRequest req) {
        return servicio.recorrido(req);
    }

    /** Nexo explica el resumen (autorizacion expresa en el cuerpo; sin persistencia). Exige ademas IA_USAR: el asistente es una capacidad de IA. */
    @PostMapping("/explicacion")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR') and hasAuthority('PERM_IA_USAR')")
    public ExplicacionResponse explicacion(@Valid @RequestBody ExplicacionRequest req) {
        return nexo.explicar(req);
    }

    @PostMapping("/resumen")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public ResumenResponse resumen(@Valid @RequestBody PerfilRequest req) {
        return servicio.resumen(req);
    }
}
