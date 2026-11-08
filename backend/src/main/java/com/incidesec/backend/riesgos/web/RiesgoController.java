package com.incidesec.backend.riesgos.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.riesgos.servicio.RiesgoService;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.EvaluacionResponse;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.EvaluarRequest;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.IncidenteRiesgoResumen;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.MatrizResponse;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.ModeloResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/riesgos")
public class RiesgoController {

    private final RiesgoService servicio;

    public RiesgoController(RiesgoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/modelo")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')")
    public ModeloResponse modelo(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.modeloVigente(actor);
    }

    @GetMapping("/matriz")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')")
    public MatrizResponse matriz(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.matriz(actor);
    }

    @GetMapping("/incidentes")
    // Devuelve codigo/titulo/estado de incidentes: exige tambien INCIDENTES_LEER para no saltarse ese permiso.
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER') and hasAuthority('PERM_INCIDENTES_LEER')")
    public PaginaResponse<IncidenteRiesgoResumen> porNivel(@AuthenticationPrincipal UsuarioAutenticado actor,
            @RequestParam(required = false) String nivel, @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano) {
        return servicio.porNivel(actor, nivel, pagina, tamano);
    }

    @PostMapping("/incidentes/{id}/evaluaciones")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public EvaluacionResponse evaluar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody EvaluarRequest req) {
        return servicio.evaluar(actor, id, req);
    }

    @GetMapping("/incidentes/{id}/evaluacion-vigente")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')")
    public EvaluacionResponse vigente(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.vigente(actor, id);
    }

    @GetMapping("/incidentes/{id}/evaluaciones")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')")
    public PaginaResponse<EvaluacionResponse> historial(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @RequestParam(required = false) Integer pagina, @RequestParam(required = false) Integer tamano) {
        return servicio.historial(actor, id, pagina, tamano);
    }
}
