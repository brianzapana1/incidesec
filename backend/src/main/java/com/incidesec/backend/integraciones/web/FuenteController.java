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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.integraciones.servicio.FuenteService;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.ActualizarFuenteRequest;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.CrearFuenteRequest;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.FuenteResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/** Fuentes de integracion. Lectura: FUENTES_LEER; escritura: FUENTES_GESTIONAR. Ningun endpoint recibe organizacionId. */
@RestController
@RequestMapping("/api/integraciones/fuentes")
public class FuenteController {

    private final FuenteService servicio;

    public FuenteController(FuenteService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")
    public List<FuenteResponse> listar(@AuthenticationPrincipal UsuarioAutenticado actor,
            @RequestParam(required = false) String tipo, @RequestParam(required = false) Boolean activa) {
        return servicio.listar(actor, tipo, activa);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")
    public FuenteResponse obtener(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.obtener(actor, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public FuenteResponse crear(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody CrearFuenteRequest req) {
        return servicio.crear(actor, req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public FuenteResponse actualizar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody ActualizarFuenteRequest req) {
        return servicio.actualizar(actor, id, req);
    }

    @PostMapping("/{id}/activar")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public FuenteResponse activar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.activar(actor, id);
    }

    @PostMapping("/{id}/desactivar")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public FuenteResponse desactivar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.desactivar(actor, id);
    }
}
