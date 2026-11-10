package com.incidesec.backend.integraciones.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/**
 * Contrato del colector de correo (Postfix/Rspamd -> IncideSec). Cada evento describe UN hecho observado por el gateway:
 * lo que Rspamd PROPUSO (accionRspamd), lo que el servidor SMTP EJECUTO (accionSmtp, codigoRespuestaSmtp) y el resultado del
 * reenvio (estadoRelay) son campos distintos y nunca se infieren uno del otro. El contrato no lleva organizacion ni fuente.
 * fechaEvento es la hora del registro del MTA (resolucion de segundos): forma parte de la identidad del evento.
 * No se transporta el cuerpo del mensaje ni contenido de adjuntos: solo metadatos.
 */
public final class CorreoDtos {

    private CorreoDtos() {
    }

    /** nombre del simbolo de Rspamd y su puntuacion (opcional). */
    public record SimboloRspamd(String nombre, BigDecimal puntuacion) {
    }

    /** Solo metadatos de un adjunto detectado; sin ruta ni contenido. */
    public record AdjuntoCorreo(String nombreOriginal, String mime, Long tamanoBytes, String sha256) {
    }

    /**
     * fase: FILTRADO (decision del MTA/Rspamd al recibir) o ENTREGA (resultado del reenvio posterior).
     * resultadoSpf/Dkim/Dmarc: PASS, FAIL, SOFTFAIL, NEUTRAL, NONE, TEMPERROR, PERMERROR.
     * accionSmtp: ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR, DESCARTAR, DESCONOCIDA (ausente = DESCONOCIDA).
     * estadoRelay: NO_APLICA, PENDIENTE, ENTREGADO, FALLIDO (ausente = NO_APLICA).
     */
    public record EventoCorreo(String smtpQueueId, String smtpSesionId, String messageId, String remitente, String destinatario,
            String asunto, String fase, Instant fechaEvento, String resultadoSpf, String resultadoDkim, String resultadoDmarc,
            BigDecimal puntuacionRspamd, List<SimboloRspamd> simbolosRspamd, String accionRspamd, String accionSmtp,
            Integer codigoRespuestaSmtp, String estadoRelay, String motivoTecnico, String referenciaLog, Integer severidadTecnica,
            List<AdjuntoCorreo> adjuntos) {
    }

    public record LoteCorreoRequest(@Size(max = 180) String idempotenciaClave,
            @NotEmpty @Size(max = IngestaDtos.MAX_EVENTOS) List<EventoCorreo> eventos) {
    }
}
