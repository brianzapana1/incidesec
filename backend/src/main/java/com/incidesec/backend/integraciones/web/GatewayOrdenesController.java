package com.incidesec.backend.integraciones.web;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.integraciones.servicio.AutenticadorColector.ContextoColector;
import com.incidesec.backend.integraciones.servicio.OrdenCorreoService;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.OrdenResponse;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.PendientesOrdenes;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.ResultadoOrdenRequest;

import jakarta.validation.Valid;

/** Canal de ordenes del gateway: solo una clave de ambito ORDENES (ColectorSecurityConfig). Organizacion y fuente salen de la clave. */
@RestController
@RequestMapping("/api/ingesta/correo/ordenes")
public class GatewayOrdenesController {

    private final OrdenCorreoService servicio;

    public GatewayOrdenesController(OrdenCorreoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public PendientesOrdenes pendientes(@AuthenticationPrincipal ContextoColector colector) {
        return servicio.pendientes(colector);
    }

    @PostMapping(value = "/{id}/resultado", consumes = MediaType.APPLICATION_JSON_VALUE)
    public OrdenResponse resultado(@AuthenticationPrincipal ContextoColector colector, @PathVariable UUID id, @Valid @RequestBody ResultadoOrdenRequest req) {
        return servicio.resultado(colector, id, req);
    }
}
