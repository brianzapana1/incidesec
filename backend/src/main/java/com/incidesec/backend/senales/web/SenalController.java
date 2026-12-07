package com.incidesec.backend.senales.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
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

import com.incidesec.backend.senales.servicio.SenalService;
import com.incidesec.backend.senales.web.dto.SenalDtos.AsociarRequest;
import com.incidesec.backend.senales.web.dto.SenalDtos.Asociacion;
import com.incidesec.backend.senales.web.dto.SenalDtos.MotivoRequest;
import com.incidesec.backend.senales.web.dto.SenalDtos.RevisarRequest;
import com.incidesec.backend.senales.web.dto.SenalDtos.SenalDeIncidente;
import com.incidesec.backend.senales.web.dto.SenalDtos.SenalDetalle;
import com.incidesec.backend.senales.web.dto.SenalDtos.SenalResumen;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

import jakarta.validation.Valid;

/**
 * Bandeja de senales. Lectura: SENALES_LEER; revision: SENALES_REVISAR; asociacion: SENALES_ASOCIAR (y INCIDENTES_LEER para ver el
 * incidente destino). Ningun endpoint recibe organizacionId: sale de la sesion.
 */
@RestController
@RequestMapping("/api")
public class SenalController {

    private final SenalService servicio;

    public SenalController(SenalService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/senales")
    @PreAuthorize("hasAuthority('PERM_SENALES_LEER')")
    public PaginaResponse<SenalResumen> listar(@AuthenticationPrincipal UsuarioAutenticado actor, @RequestParam(required = false) String fuenteTipo,
            @RequestParam(required = false) String fuenteClave, @RequestParam(required = false) String estado,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant hasta,
            @RequestParam(required = false) Integer severidadMin, @RequestParam(required = false) Integer severidadMax,
            @RequestParam(required = false) String q, @RequestParam(required = false) Integer pagina, @RequestParam(required = false) Integer tamano,
            @RequestParam(required = false) String relevancia, @RequestParam(required = false) String motivo, @RequestParam(required = false) String sospecha, org.springframework.security.core.Authentication auth) {
        return servicio.listar(actor, fuenteTipo, fuenteClave, estado, desde, hasta, severidadMin, severidadMax, q, pagina, tamano, tiene(auth, "PERM_SENALES_LEER_CONTENIDO"), relevancia, motivo, sospecha);
    }

    @GetMapping("/senales/{id}")
    @PreAuthorize("hasAuthority('PERM_SENALES_LEER')")
    public SenalDetalle detalle(@AuthenticationPrincipal UsuarioAutenticado actor, org.springframework.security.core.Authentication auth, @PathVariable UUID id) {
        return servicio.detalle(actor, id, puedeVerIncidentes(auth), tiene(auth, "PERM_SENALES_LEER_CONTENIDO"));
    }

    private static boolean tiene(org.springframework.security.core.Authentication auth, String permiso) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(permiso));
    }

    @PostMapping("/senales/{id}/asociaciones/{incidenteId}/desasociar")
    @PreAuthorize("hasAuthority('PERM_SENALES_ASOCIAR') and hasAuthority('PERM_INCIDENTES_LEER') and hasAuthority('PERM_INCIDENTES_SEGUIMIENTO')")
    public SenalResumen desasociar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @PathVariable UUID incidenteId,
            @Valid @RequestBody MotivoRequest req) {
        return servicio.desasociar(actor, id, incidenteId, req.motivo());
    }

    /** Sin INCIDENTES_LEER no se muestran codigo, titulo ni estado del incidente asociado. */
    private static boolean puedeVerIncidentes(org.springframework.security.core.Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("PERM_INCIDENTES_LEER"));
    }

    @GetMapping("/senales/{id}/asociaciones")
    @PreAuthorize("hasAuthority('PERM_SENALES_LEER')")
    public List<Asociacion> asociaciones(@AuthenticationPrincipal UsuarioAutenticado actor, org.springframework.security.core.Authentication auth, @PathVariable UUID id) {
        return servicio.asociaciones(actor, id, puedeVerIncidentes(auth));
    }

    @PostMapping("/senales/{id}/revisar")
    @PreAuthorize("hasAuthority('PERM_SENALES_REVISAR')")
    public SenalResumen revisar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody(required = false) RevisarRequest req) {
        return servicio.revisar(actor, id, req == null ? null : req.nota());
    }

    @PostMapping("/senales/{id}/descartar")
    @PreAuthorize("hasAuthority('PERM_SENALES_REVISAR')")
    public SenalResumen descartar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody MotivoRequest req) {
        return servicio.descartar(actor, id, req.motivo());
    }

    @PostMapping("/senales/{id}/falso-positivo")
    @PreAuthorize("hasAuthority('PERM_SENALES_REVISAR')")
    public SenalResumen falsoPositivo(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody MotivoRequest req) {
        return servicio.marcarFalsoPositivo(actor, id, req.motivo());
    }

    @PostMapping("/senales/{id}/reabrir")
    @PreAuthorize("hasAuthority('PERM_SENALES_REVISAR')")
    public SenalResumen reabrir(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody MotivoRequest req) {
        return servicio.reabrir(actor, id, req.motivo());
    }

    @PostMapping("/senales/{id}/asociaciones")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_SENALES_ASOCIAR') and hasAuthority('PERM_INCIDENTES_LEER') and hasAuthority('PERM_INCIDENTES_SEGUIMIENTO')")
    public SenalResumen asociar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody AsociarRequest req) {
        return servicio.asociar(actor, id, req.incidenteId(), req.motivo());
    }

    @GetMapping("/incidentes/{incidenteId}/senales")
    @PreAuthorize("hasAuthority('PERM_SENALES_LEER') and hasAuthority('PERM_INCIDENTES_LEER')")
    public PaginaResponse<SenalDeIncidente> deIncidente(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID incidenteId,
            @RequestParam(required = false) Integer pagina, @RequestParam(required = false) Integer tamano) {
        return servicio.deIncidente(actor, incidenteId, pagina, tamano);
    }
}
