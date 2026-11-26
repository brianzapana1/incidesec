package com.incidesec.backend.integraciones.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.integraciones.servicio.AutenticadorColector.ContextoColector;
import com.incidesec.backend.integraciones.servicio.CorreoIngestaService;
import com.incidesec.backend.integraciones.servicio.EvaluacionCorreoService;
import com.incidesec.backend.integraciones.servicio.IngestaService;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.LoteCorreoRequest;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EvaluacionAceptada;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EvaluacionRequest;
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
    private final EvaluacionCorreoService evaluaciones;

    public IngestaController(IngestaService ingesta, CorreoIngestaService correo, EvaluacionCorreoService evaluaciones) {
        this.ingesta = ingesta;
        this.correo = correo;
        this.evaluaciones = evaluaciones;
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

    /**
     * Entrada minima de la evaluacion preentrega (F8, doc 22 sec. 5.1): 202 si es nueva, 200 si es la repeticion idempotente (mismo sha256), 409
     * CONFLICTO_IDENTIDAD con otro sha256. El cuerpo se valida a mano (400 ENTRADA_INVALIDA).
     */
    @PostMapping("/correo/evaluaciones")
    public ResponseEntity<EvaluacionAceptada> evaluacion(@AuthenticationPrincipal ContextoColector colector, @RequestBody EvaluacionRequest req) {
        var r = evaluaciones.recibir(colector, req);
        return ResponseEntity.status(r.creada() ? HttpStatus.ACCEPTED : HttpStatus.OK).body(r.evaluacion());
    }
}
