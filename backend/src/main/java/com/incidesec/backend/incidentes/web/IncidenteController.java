package com.incidesec.backend.incidentes.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.notificaciones.servicio.EventosNotificacion;
import com.incidesec.backend.incidentes.servicio.IncidenteService;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.AccionResponse;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.ActualizarIncidenteRequest;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.AsignarResponsableRequest;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.CambiarEstadoRequest;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.CrearIncidenteRequest;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.IncidenteResponse;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.IncidenteResumen;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.RegistrarAccionRequest;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/incidentes")
public class IncidenteController {

    private final IncidenteService servicio;
    private EventosNotificacion eventos;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEventos(EventosNotificacion eventos) {
        this.eventos = eventos;
    }

    public IncidenteController(IncidenteService servicio) {
        this.servicio = servicio;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_INCIDENTES_CREAR')")
    public IncidenteResponse crear(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody CrearIncidenteRequest req) {
        IncidenteResponse creado = servicio.crear(actor, req);
        if (eventos != null) eventos.incidenteRegistrado(actor.organizacionId(), creado.id(), actor.usuarioId());
        return creado;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_INCIDENTES_LEER')")
    public PaginaResponse<IncidenteResumen> listar(@AuthenticationPrincipal UsuarioAutenticado actor,
            @RequestParam(required = false) String estado, @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer pagina, @RequestParam(required = false) Integer tamano) {
        return servicio.listar(actor, estado, q, pagina, tamano);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_INCIDENTES_LEER')")
    public IncidenteResponse obtener(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.obtener(actor, id);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_INCIDENTES_EDITAR')")
    public IncidenteResponse actualizar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody ActualizarIncidenteRequest req) {
        return servicio.actualizar(actor, id, req);
    }

    @PatchMapping("/{id}/estado")
    @PreAuthorize("hasAuthority('PERM_INCIDENTES_CAMBIAR_ESTADO')")
    public IncidenteResponse cambiarEstado(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody CambiarEstadoRequest req) {
        return servicio.cambiarEstado(actor, id, req.estado(), req.detalle());
    }

    @PutMapping("/{id}/responsable")
    @PreAuthorize("hasAuthority('PERM_INCIDENTES_ASIGNAR')")
    public IncidenteResponse asignar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody AsignarResponsableRequest req) {
        return servicio.asignarResponsable(actor, id, req.responsableId());
    }

    @PostMapping("/{id}/acciones")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_INCIDENTES_SEGUIMIENTO')")
    public AccionResponse registrarAccion(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody RegistrarAccionRequest req) {
        return servicio.registrarAccion(actor, id, req);
    }

    @GetMapping("/{id}/acciones")
    @PreAuthorize("hasAuthority('PERM_INCIDENTES_LEER')")
    public PaginaResponse<AccionResponse> acciones(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @RequestParam(required = false) Integer pagina, @RequestParam(required = false) Integer tamano) {
        return servicio.listarAcciones(actor, id, pagina, tamano);
    }
}
