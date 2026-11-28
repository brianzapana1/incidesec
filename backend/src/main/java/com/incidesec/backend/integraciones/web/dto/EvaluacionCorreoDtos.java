package com.incidesec.backend.integraciones.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Evaluacion preentrega del correo con las dos IA (F8, doc 22 sec. 5). Ningun DTO lleva organizacion ni fuente (salen de la credencial o de la sesion).
 * La validacion del cuerpo de entrada es manual (EvaluacionCorreoValidador) para responder 400 ENTRADA_INVALIDA. Ninguna respuesta lleva el texto del correo.
 */
public final class EvaluacionCorreoDtos {

    private EvaluacionCorreoDtos() {
    }

    public record AdjuntoEvaluacion(String nombre, String tipo, Long tamano, String sha256) {
    }

    public record AutenticacionEvaluacion(String spf, String dkim, String dmarc) {
    }

    /** Sec. 5.1. Los URL llegan como TEXTO: nunca se abren. */
    public record EvaluacionRequest(String smtpQueueId, String sha256, String remitente, List<String> destinatarios, String asunto, String texto,
            List<String> urls, List<AdjuntoEvaluacion> adjuntos, AutenticacionEvaluacion autenticacion, List<String> indicadores, String accionPolitica,
            String versionPolitica, Boolean truncado, Instant fechaAceptacion) {
    }

    public record EvaluacionAceptada(UUID id, String estado) {
    }

    /** Sec. 5.2: lo que recibe el gateway; solo identidad, veredicto, categoria y motivos. */
    public record VeredictoGateway(UUID id, String smtpQueueId, String sha256, String veredicto, String categoria, List<String> motivos, String versionMotor) {
    }

    public record PendientesVeredictos(List<VeredictoGateway> veredictos) {
    }

    /** Estado terminal o no de las evaluaciones de las colas pedidas (clave ORDENES). SIN_EVALUACION = la cola no existe para esta fuente. */
    public record EstadoEvaluacion(String cola, String estado, String veredicto) {
    }

    public record EstadosEvaluacion(List<EstadoEvaluacion> evaluaciones) {
    }

    /** Sec. 5.3. codigo: motivo fijo del adaptador. */
    public record ResultadoVeredictoRequest(@NotBlank @Pattern(regexp = "APLICADO|FALLIDO") String estado,
            @NotBlank @Size(max = 60) @Pattern(regexp = "APLICADO|NO_EN_COLA|HASH_DISTINTO|ESTADO_NO_EVALUABLE|VEREDICTO_INVALIDO") String codigo) {
    }

    public record ResultadoVeredictoResponse(UUID id, String estado, String codigo) {
    }

    /** categoria del clasificador; margen = margen de LinearSVC de la etapa que decidio (PHISHING o SPAM; null en LEGITIMO o abstencion). NO es una probabilidad. */
    public record ResumenClasificador(String categoria, boolean abstencion, List<String> versionesModelo, String versionCascada, boolean modeloValidado, Double margen) {
    }

    public record IndicadorLlm(String tipo, String cita) {
    }

    /** motor-correo-v1: categoria e indicadores de IA 2. motor-correo-v2: solo explicacion de Nexo (categoria null); explicacionEstado = PENDIENTE|GENERADA|VENCIDA. */
    public record ResumenLlm(String categoria, List<IndicadorLlm> indicadores, String explicacion, String modelo, String explicacionEstado, List<String> recomendaciones) {
    }

    /** Sec. 9 item 9: nunca incluye el texto del correo. */
    public record EvaluacionResponse(UUID id, String estado, String categoria, String veredicto, List<String> motivos, String versionMotor,
            Boolean modeloValidado, String gatewayEstado, UUID incidenteId, String incidenteMotivo, Instant decididaAt, ResumenClasificador clasificador,
            ResumenLlm llm) {
    }
}
