package com.incidesec.backend.integraciones.web;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.integraciones.servicio.PoliticaCorreoService;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.ActualizarPoliticaRequest;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.ConflictoPolitica;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.CrearPoliticaRequest;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.DespliegueResponse;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.PoliticaResponse;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.SimulacionResponse;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.SimularRequest;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/** Politicas de correo de una fuente CORREO (sesion web). Lectura: FUENTES_LEER; borradores: CORREO_POLITICAS_GESTIONAR; publicar y desactivar: CORREO_POLITICAS_PUBLICAR. */
@RestController
@RequestMapping("/api/integraciones/fuentes/{fuenteId}/politicas-correo")
public class PoliticaCorreoController {

    private final PoliticaCorreoService servicio;

    public PoliticaCorreoController(PoliticaCorreoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")
    public List<PoliticaResponse> listar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId) {
        return servicio.listar(actor, fuenteId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_CORREO_POLITICAS_GESTIONAR')")
    public PoliticaResponse crear(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId, @Valid @RequestBody CrearPoliticaRequest req) {
        return servicio.crear(actor, fuenteId, req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_CORREO_POLITICAS_GESTIONAR')")
    public PoliticaResponse actualizar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId, @PathVariable UUID id,
            @Valid @RequestBody ActualizarPoliticaRequest req) {
        return servicio.actualizar(actor, fuenteId, id, req);
    }

    @PostMapping("/{id}/publicar")
    @PreAuthorize("hasAuthority('PERM_CORREO_POLITICAS_PUBLICAR')")
    public PoliticaResponse publicar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId, @PathVariable UUID id) {
        return servicio.publicar(actor, fuenteId, id);
    }

    @PostMapping("/{id}/desactivar")
    @PreAuthorize("hasAuthority('PERM_CORREO_POLITICAS_PUBLICAR')")
    public PoliticaResponse desactivar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId, @PathVariable UUID id) {
        return servicio.desactivar(actor, fuenteId, id);
    }

    /** SIMULACION: no aplica nada en el gateway. Usa el permiso de gestionar borradores. */
    @PostMapping("/simular")
    @PreAuthorize("hasAuthority('PERM_CORREO_POLITICAS_GESTIONAR')")
    public SimulacionResponse simular(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId, @Valid @RequestBody SimularRequest req) {
        return servicio.simular(actor, fuenteId, req);
    }

    @GetMapping("/conflictos")
    @PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")
    public List<ConflictoPolitica> conflictos(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId) {
        return servicio.conflictos(actor, fuenteId);
    }

    @GetMapping("/{id}/despliegues")
    @PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")
    public List<DespliegueResponse> despliegues(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID fuenteId, @PathVariable UUID id) {
        return servicio.despliegues(actor, fuenteId, id);
    }
}
