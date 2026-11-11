package com.incidesec.backend.integraciones.web;

import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.integraciones.servicio.AutenticadorColector.ContextoColector;
import com.incidesec.backend.integraciones.servicio.CorreoIngestaService;
import com.incidesec.backend.integraciones.servicio.IngestaService;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.LoteCorreoRequest;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.IngestaResponse;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.LoteRequest;

import jakarta.validation.Valid;

/**
 * Ingesta maquina a maquina (D-C2/C3). Se autentica con la clave de API de la fuente (cadena de seguridad propia, ver
 * ColectorSecurityConfig); la organizacion y la fuente salen de la credencial validada, nunca del cuerpo. Ningun DTO las lleva.
 * Wazuh no tiene endpoint de entrada: es PULL (IncideSec consulta al Indexer; el cliente aun no existe).
 */
@RestController
@RequestMapping(value = "/api/ingesta", consumes = MediaType.APPLICATION_JSON_VALUE)
public class IngestaController {

    private final IngestaService ingesta;
    private final CorreoIngestaService correo;

    public IngestaController(IngestaService ingesta, CorreoIngestaService correo) {
        this.ingesta = ingesta;
        this.correo = correo;
    }

    /** Eventos genericos: solo para una fuente de tipo API. */
    @PostMapping("/eventos")
    public IngestaResponse eventos(@AuthenticationPrincipal ContextoColector colector, @Valid @RequestBody LoteRequest lote) {
        return ingesta.ingerir(colector.contexto(), lote);
    }

    /** Senales del gateway de correo: solo para una fuente de tipo CORREO. */
    @PostMapping("/correo")
    public IngestaResponse correo(@AuthenticationPrincipal ContextoColector colector, @Valid @RequestBody LoteCorreoRequest lote) {
        return correo.ingerir(colector.contexto(), lote);
    }
}
