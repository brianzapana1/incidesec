package com.incidesec.backend.ia.servicio;

import com.incidesec.backend.ia.web.dto.IaDtos.DecisionRequest;

/** Acceso de pruebas a metodos de paquete del servicio de IA. */
public final class IaServiceAcceso {

    private IaServiceAcceso() {
    }

    public static String validarDecision(DecisionRequest req, String motivo, String tipo) {
        return IaService.validarDecision(req, motivo, tipo);
    }

    public static boolean esLoopback(String host) {
        return ClienteIa.esLoopback(host);
    }
}
