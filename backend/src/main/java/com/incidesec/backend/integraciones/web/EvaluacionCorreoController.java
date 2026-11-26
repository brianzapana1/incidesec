package com.incidesec.backend.integraciones.web;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.integraciones.servicio.EvaluacionCorreoService;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EvaluacionResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

/** Evaluacion preentrega de un correo (F8) para las personas (sesion web). Solo lectura; nunca devuelve el texto del correo. */
@RestController
@RequestMapping("/api/correo")
public class EvaluacionCorreoController {

    private final EvaluacionCorreoService servicio;

    public EvaluacionCorreoController(EvaluacionCorreoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/senales/{id}/evaluacion")
    @PreAuthorize("hasAuthority('PERM_SENALES_LEER')")
    public EvaluacionResponse evaluacion(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.deSenal(actor, id);
    }
}
