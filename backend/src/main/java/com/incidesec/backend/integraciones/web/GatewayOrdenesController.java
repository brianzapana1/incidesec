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
import com.incidesec.backend.integraciones.servicio.EvaluacionCorreoService;
import com.incidesec.backend.integraciones.servicio.OrdenCorreoService;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EstadosEvaluacion;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.PendientesVeredictos;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.ResultadoVeredictoRequest;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.ResultadoVeredictoResponse;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.OrdenResponse;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.PendientesOrdenes;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.ResultadoOrdenRequest;

import jakarta.validation.Valid;

/** Canal de ordenes del gateway: solo una clave de ambito ORDENES (ColectorSecurityConfig). Organizacion y fuente salen de la clave. */
@RestController
@RequestMapping("/api/ingesta/correo/ordenes")
public class GatewayOrdenesController {

    private final OrdenCorreoService servicio;
    private final EvaluacionCorreoService evaluaciones;

    public GatewayOrdenesController(OrdenCorreoService servicio, EvaluacionCorreoService evaluaciones) {
        this.servicio = servicio;
        this.evaluaciones = evaluaciones;
    }

    @GetMapping
    public PendientesOrdenes pendientes(@AuthenticationPrincipal ContextoColector colector) {
        return servicio.pendientes(colector);
    }

    @PostMapping(value = "/{id}/resultado", consumes = MediaType.APPLICATION_JSON_VALUE)
    public OrdenResponse resultado(@AuthenticationPrincipal ContextoColector colector, @PathVariable UUID id, @Valid @RequestBody ResultadoOrdenRequest req) {
        return servicio.resultado(colector, id, req);
    }

    /** Veredictos de la evaluacion preentrega (F8, doc 22 sec. 5.2): como mucho 50 de la fuente de la clave; los marca EN_PROCESO para esa clave. */
    @GetMapping("/veredictos")
    public PendientesVeredictos veredictos(@AuthenticationPrincipal ContextoColector colector) {
        return evaluaciones.pendientes(colector);
    }

    /** Estado de las evaluaciones de hasta 50 colas de la fuente de la clave (INCIERTA frente a pendiente); solo lectura, mismo ambito ORDENES. */
    @GetMapping("/evaluaciones/estado")
    public EstadosEvaluacion estados(@AuthenticationPrincipal ContextoColector colector, @org.springframework.web.bind.annotation.RequestParam(name = "cola", required = false) java.util.List<String> colas) {
        return evaluaciones.estados(colector, colas);
    }

    /** Resultado de aplicar un veredicto (sec. 5.3): solo la clave que lo tomo; repetir el mismo es idempotente, otro distinto 409. */
    @PostMapping(value = "/veredictos/{id}/resultado", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResultadoVeredictoResponse resultadoVeredicto(@AuthenticationPrincipal ContextoColector colector, @PathVariable UUID id,
            @Valid @RequestBody ResultadoVeredictoRequest req) {
        return evaluaciones.resultado(colector, id, req);
    }
}
