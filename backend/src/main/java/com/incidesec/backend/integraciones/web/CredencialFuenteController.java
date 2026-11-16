package com.incidesec.backend.integraciones.web;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.integraciones.servicio.CredencialFuenteService;
import com.incidesec.backend.integraciones.web.dto.CredencialesDtos.CredencialCreada;
import com.incidesec.backend.integraciones.web.dto.CredencialesDtos.CredencialResponse;
import com.incidesec.backend.integraciones.web.dto.CredencialesDtos.CrearCredencialRequest;
import com.incidesec.backend.integraciones.web.dto.CredencialesDtos.RevocarCredencialRequest;
import com.incidesec.backend.integraciones.web.dto.CredencialesDtos.RotarCredencialRequest;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Claves de API de los colectores de una fuente (sesion web). Lectura: FUENTES_LEER; crear, rotar y revocar: FUENTES_GESTIONAR con
 * reautenticacion. La clave completa solo aparece en la respuesta de crear y rotar. Ningun endpoint recibe organizacionId.
 */
@RestController
@RequestMapping("/api/integraciones/fuentes/{fuenteId}/credenciales")
public class CredencialFuenteController {

    private final CredencialFuenteService servicio;

    public CredencialFuenteController(CredencialFuenteService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")
    public List<CredencialResponse> listar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId) {
        return servicio.listar(actor, fuenteId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public CredencialCreada crear(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId,
            @Valid @RequestBody CrearCredencialRequest req, org.springframework.security.core.Authentication auth) {
        java.util.Set<String> autoridades = new java.util.HashSet<>();
        auth.getAuthorities().forEach(g -> autoridades.add(g.getAuthority()));
        return servicio.crear(actor, fuenteId, req.passwordActual(), req.expiraEnDias(), req.ambito(), autoridades);
    }

    @PostMapping("/{id}/rotar")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public CredencialCreada rotar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId, @PathVariable UUID id,
            @Valid @RequestBody RotarCredencialRequest req, org.springframework.security.core.Authentication auth) {
        java.util.Set<String> autoridades = new java.util.HashSet<>();
        auth.getAuthorities().forEach(g -> autoridades.add(g.getAuthority()));
        return servicio.rotar(actor, fuenteId, id, req.passwordActual(), req.solapamientoHoras(), req.expiraEnDias(), autoridades);
    }

    @PostMapping("/{id}/revocar")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public CredencialResponse revocar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId, @PathVariable UUID id,
            @Valid @RequestBody RevocarCredencialRequest req) {
        return servicio.revocar(actor, fuenteId, id, req.passwordActual());
    }
}
