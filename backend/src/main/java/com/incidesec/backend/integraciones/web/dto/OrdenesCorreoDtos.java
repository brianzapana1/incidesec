package com.incidesec.backend.integraciones.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.incidesec.backend.senales.web.dto.SenalDtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Ordenes de retencion y liberacion de correo (H-13). Ningun DTO lleva organizacion ni ordenes de shell: solo el tipo y el mensaje. */
public final class OrdenesCorreoDtos {

    private OrdenesCorreoDtos() {
    }

    /** Liberar: {@code delegar=true} pide la liberacion a otra persona aunque quien la pide pueda liberar directo. */
    public record LiberarRequest(@NotBlank @Size(max = 1000) @Pattern(regexp = SenalDtos.TEXTO) String motivo, Boolean delegar) {
    }

    public record MotivoOrdenRequest(@NotBlank @Size(max = 1000) @Pattern(regexp = SenalDtos.TEXTO) String motivo) {
    }

    /** resultado: lo que la persona comprobo en el gateway; no ordena ninguna accion a Postfix. */
    public record ReconciliarRequest(@NotBlank @Pattern(regexp = "EJECUTADA|FALLIDA") String resultado,
            @NotBlank @Size(max = 1000) @Pattern(regexp = SenalDtos.TEXTO) String motivo) {
    }

    public record DecisionRequest(@Size(max = 1000) @Pattern(regexp = SenalDtos.TEXTO) String motivo) {
    }

    /**
     * estado: SOLICITADA, APROBADA, EN_PROCESO (entregada al gateway), EJECUTADA (Postfix acepto la orden), FALLIDA, RECHAZADA.
     * entregaConfirmada: el gateway informo despues una entrega real (status=sent); EJECUTADA sola NO significa entregado.
     * atascada: EN_PROCESO que el gateway tomo hace mas de 30 min y no confirma (se reconcilia a mano; nunca se cancela sola).
     * entrega: ENTREGADO (status=sent), DIFERIDO (status=deferred: Postfix reintenta) o FALLIDO (rebotado/expirado), solo de una LIBERAR EJECUTADA y
     * segun el ULTIMO evento de entrega del registro de Postfix; null = aun no informado. Liberar de HOLD (EJECUTADA) nunca implica entrega.
     * aprobacion: DOBLE (la aprobo otra persona) o DIRECTA (la autorizo quien la pidio, por politica de la organizacion; V9).
     * gatewayRetrasado: APROBADA que el gateway aun no tomo pasado un minuto (gateway desconectado o servicio de ordenes inactivo): NO se ha liberado nada.
     * Vencida = CANCELADA con resultadoCodigo EXPIRADA (no existe un estado EXPIRADA).
     */
    public record OrdenResponse(UUID id, UUID senalId, UUID fuenteId, String tipo, String smtpQueueId, String estado, String motivo, UUID solicitadaPor,
            Instant solicitadaAt, UUID decididaPor, Instant decididaAt, String motivoDecision, Instant tomadaAt, String resultadoCodigo,
            Instant finalizadaAt, boolean entregaConfirmada, boolean atascada, String entrega, String aprobacion, boolean gatewayRetrasado) {
    }

    /** liberacionDirecta: para ESTA persona, la liberacion de ese mensaje no necesita segunda aprobacion (modo DIRECTA, permiso CORREO_LIBERAR_DIRECTO, bajo el tope).
     * remitente, destinatario y asunto solo con SENALES_LEER_CONTENIDO.
     * evaluacionVeredicto: veredicto de la evaluacion preentrega (F8) o null si no hay o aun no se decide. liberable: false si la evaluacion (o su ausencia en una fuente
     * con evaluacionObligatoria) impide liberar el correo; la misma regla que impone el servidor al solicitar, aprobar o liberar de forma directa. */
    public record RetenidoResponse(UUID senalId, UUID fuenteId, String smtpQueueId, Instant fechaEvento, BigDecimal puntuacionRspamd, String accionRspamd,
            String remitente, String destinatario, String asunto, UUID ordenId, String ordenTipo, String ordenEstado, boolean entregaConfirmada,
            String fuenteNombre, String motivoTecnico, String politica, boolean liberacionDirecta, String evaluacionVeredicto, boolean liberable,
            String evaluacionCategoria, java.util.List<String> evaluacionMotivos, String evaluacionClasificacionIa,
            Instant retencionDesde, Instant liberableHasta, boolean plazoVencido) {
    }

    /** modo DOBLE o DIRECTA; maxPuntuacion: por encima de ese puntaje de Rspamd siempre se exige segunda aprobacion (null = sin tope). */
    public record PoliticaLiberacionResponse(String modo, BigDecimal maxPuntuacion) {
    }

    /** DIRECTA exige decidir el tope: o maxPuntuacion o sinTope = true (un campo ausente NUNCA borra el tope). En DOBLE, un tope ausente conserva el actual. */
    public record PoliticaLiberacionRequest(@NotBlank @Pattern(regexp = "DOBLE|DIRECTA") String modo,
            @jakarta.validation.constraints.DecimalMin("0") @jakarta.validation.constraints.Digits(integer = 4, fraction = 2) BigDecimal maxPuntuacion, Boolean sinTope) {
    }

    /** Lo que recibe el gateway: solo tipo, cola y destinatario esperado. El adaptador comprueba la cola real antes de ejecutar. */
    public record OrdenGateway(UUID id, String tipo, String smtpQueueId, String destinatario, boolean evaluacionIncierta) {
    }

    public record PendientesOrdenes(List<OrdenGateway> ordenes) {
    }

    /** codigo: motivo fijo del adaptador (p. ej. LIBERADA, NO_EN_HOLD, MENSAJE_DISTINTO, FALLO_POSTSUPER). */
    public record ResultadoOrdenRequest(@NotBlank @Pattern(regexp = "EJECUTADA|FALLIDA") String estado,
            @NotBlank @Size(max = 60) @Pattern(regexp = "[A-Za-z0-9_.:/ -]+") String codigo) {
    }
}
