package com.incidesec.backend.seguridad.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.web.dto.Dtos.ActualizarPoliticaRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.PoliticaAutenticacionResponse;

import jakarta.validation.Valid;

/** Politica de autenticacion de la organizacion del usuario autenticado (nunca se recibe organizacionId). */
@RestController
@RequestMapping("/api/seguridad")
public class SeguridadController {

    private final PoliticaAutenticacionService politicas;

    public SeguridadController(PoliticaAutenticacionService politicas) {
        this.politicas = politicas;
    }

    @GetMapping("/politica")
    @PreAuthorize("hasAuthority('PERM_SEGURIDAD_LEER')")
    public PoliticaAutenticacionResponse obtener(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return politicas.obtener(actor);
    }

    @PutMapping("/politica")
    @PreAuthorize("hasAuthority('PERM_SEGURIDAD_CONFIGURAR')")
    public PoliticaAutenticacionResponse actualizar(@AuthenticationPrincipal UsuarioAutenticado actor,
            @Valid @RequestBody ActualizarPoliticaRequest req) {
        return politicas.actualizar(actor, req);
    }
}
