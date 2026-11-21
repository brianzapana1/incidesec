package com.incidesec.backend.integraciones.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.integraciones.servicio.AutenticadorColector.ContextoColector;
import com.incidesec.backend.integraciones.servicio.ContenidoCorreoService;
import com.incidesec.backend.integraciones.web.dto.ContenidoCorreoDtos.PendientesContenido;
import com.incidesec.backend.integraciones.web.dto.ContenidoCorreoDtos.ResultadoContenidoRequest;
import com.incidesec.backend.integraciones.web.dto.ContenidoCorreoDtos.SolicitudContenidoResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Contenido bajo demanda de un correo retenido (D). Sesion web: SENALES_LEER_CONTENIDO (pedir y leer, solo quien pidio). Gateway: clave ORDENES
 * (ColectorSecurityConfig ya limita /api/ingesta/correo/ordenes/** a ese ambito). Nunca se registra ni se guarda el contenido.
 */
@RestController
public class ContenidoCorreoController {

    private final ContenidoCorreoService servicio;

    public ContenidoCorreoController(ContenidoCorreoService servicio) {
        this.servicio = servicio;
    }

    @PostMapping("/api/correo/senales/{senalId}/contenido")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasAuthority('PERM_SENALES_LEER_CONTENIDO')")
    public SolicitudContenidoResponse solicitar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID senalId) {
        return servicio.solicitar(actor, senalId);
    }

    @GetMapping("/api/correo/contenido/{id}")
    @PreAuthorize("hasAuthority('PERM_SENALES_LEER_CONTENIDO')")
    public SolicitudContenidoResponse consultar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.consultar(actor, id);
    }

    @GetMapping("/api/ingesta/correo/ordenes/contenido")
    public PendientesContenido pendientes(@AuthenticationPrincipal ContextoColector colector) {
        return servicio.pendientes(colector);
    }

    @PostMapping(value = "/api/ingesta/correo/ordenes/contenido/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public void resultado(@AuthenticationPrincipal ContextoColector colector, @PathVariable UUID id, @Valid @RequestBody ResultadoContenidoRequest req) {
        servicio.resultado(colector, id, req);
    }
}
