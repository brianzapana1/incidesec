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
import com.incidesec.backend.integraciones.servicio.PoliticaCorreoService;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.DespliegueResponse;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.PendientesGateway;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.ResultadoGatewayRequest;

import jakarta.validation.Valid;

/**
 * Canal del adaptador del gateway (cadena de seguridad del colector, clave de API de la fuente CORREO). El gateway tira las politicas
 * pendientes y confirma el resultado real; organizacion y fuente salen de la clave, nunca del cuerpo. Ningun endpoint recibe ordenes de
 * shell ni parametros libres que el gateway vaya a ejecutar.
 */
@RestController
@RequestMapping("/api/ingesta/correo/politicas")
public class GatewayPoliticasController {

    private final PoliticaCorreoService servicio;

    public GatewayPoliticasController(PoliticaCorreoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public PendientesGateway pendientes(@AuthenticationPrincipal ContextoColector colector) {
        return servicio.pendientes(colector.contexto());
    }

    /** El gateway con la cache vacia pide que se le vuelva a enviar lo que tuvo confirmado (no crea politicas ni cambia su estado). */
    @PostMapping("/resincronizar")
    public java.util.Map<String, Integer> resincronizar(@AuthenticationPrincipal ContextoColector colector) {
        return java.util.Map.of("solicitadas", servicio.resincronizar(colector.contexto()));
    }

    @PostMapping(value = "/{id}/resultado", consumes = MediaType.APPLICATION_JSON_VALUE)
    public DespliegueResponse resultado(@AuthenticationPrincipal ContextoColector colector, @PathVariable UUID id,
            @Valid @RequestBody ResultadoGatewayRequest req) {
        return servicio.resultado(colector.contexto(), id, req);
    }
}
