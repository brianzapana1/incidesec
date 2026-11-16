package com.incidesec.backend.integraciones.servicio;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.OrdenCorreoRepositorio;
import com.incidesec.backend.integraciones.repositorio.OrdenCorreoRepositorio.Mensaje;
import com.incidesec.backend.integraciones.repositorio.OrdenCorreoRepositorio.Orden;
import com.incidesec.backend.integraciones.servicio.AutenticadorColector.ContextoColector;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.OrdenGateway;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.OrdenResponse;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.PendientesOrdenes;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.ResultadoOrdenRequest;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.RetenidoResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Retencion y liberacion de UN correo desde IncideSec (H-13, V8). IncideSec autoriza; el gateway ejecuta.
 *
 * LIBERAR: SOLICITADA (CORREO_LIBERAR_SOLICITAR) -> APROBADA por OTRA persona (CORREO_LIBERAR_APROBAR) o RECHAZADA -> EN_PROCESO (la toma
 * el gateway de la fuente con su clave ORDENES) -> EJECUTADA o FALLIDA. RETENER (CORREO_RETENER) nace APROBADA: retener nunca entrega nada.
 * EJECUTADA solo dice que Postfix acepto `postsuper`; la entrega se demuestra con el evento ENTREGA posterior (entregaConfirmada).
 * Doble orden: una orden abierta por mensaje y tipo (indice unico); doble liberacion: una liberacion EJECUTADA no se repite.
 * Organizacion de la sesion o de la clave; una senal u orden ajena es 404. Cada paso queda en la auditoria de la senal (historial).
 */
@Service
public class OrdenCorreoService {

    private static final String ENTIDAD = "senal";
    private static final java.util.regex.Pattern COLA = java.util.regex.Pattern.compile("[0-9A-Za-z]{6,20}");

    private final OrdenCorreoRepositorio repo;
    private final FuenteRepositorio fuentes;
    private final AuditoriaService auditoria;

    public OrdenCorreoService(OrdenCorreoRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria) {
        this.repo = repo;
        this.fuentes = fuentes;
        this.auditoria = auditoria;
    }

    private static ApiException conflicto(String codigo, String mensaje) {
        return new ApiException(HttpStatus.CONFLICT, codigo, mensaje);
    }

    private Mensaje mensaje(UUID org, UUID senalId) {
        Mensaje m = repo.mensaje(org, senalId).orElseThrow(() -> ApiException.noEncontrado("Senal"));
        if (m.smtpQueueId() == null || !COLA.matcher(m.smtpQueueId()).matches() || m.fuenteId() == null) {
            throw conflicto("MENSAJE_SIN_COLA", "El gateway no informo un identificador de cola valido para este mensaje.");
        }
        return m;
    }

    /** Ordenes sin cerrar que superan el plazo: SOLICITADA 24 h; APROBADA sin tomar, 60 min (no se ejecuta una aprobacion vieja). EN_PROCESO no expira. */
    private static final int HORAS = 24;
    private static final int MINUTOS_APROBADA = 60;

    private void expirar(UUID org, UUID fuenteId, UUID senalId) {
        for (var e : repo.expirar(org, fuenteId, senalId, HORAS, MINUTOS_APROBADA)) {
            auditoria.registrarDetalle(org, null, "CORREO_ORDEN_EXPIRADA", ENTIDAD, e.senalId(), Map.of("orden", e.id().toString(), "tipo", e.tipo()));
        }
    }

    /** Cancela una orden que aun no tomo el gateway. Solicitar, retener o aprobar basta; una EN_PROCESO ya puede estar ejecutandose. */
    @Transactional
    public OrdenResponse cancelar(UsuarioAutenticado actor, Set<String> permisos, UUID ordenId, String motivo) {
        UUID org = actor.organizacionId();
        Orden o = repo.bloquear(org, ordenId).orElseThrow(() -> ApiException.noEncontrado("Orden"));
        // separacion de funciones: quien solo puede pedir una liberacion no deshace una retencion, y viceversa
        boolean autorizado = o.tipo().equals("RETENER") ? permisos.contains("PERM_CORREO_RETENER")
                : permisos.contains("PERM_CORREO_LIBERAR_SOLICITAR") || permisos.contains("PERM_CORREO_LIBERAR_APROBAR");
        if (!autorizado) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Su rol no puede cancelar este tipo de orden.");
        if (!Set.of("SOLICITADA", "APROBADA").contains(o.estado())) throw conflicto("ORDEN_NO_CANCELABLE", "La orden ya no se puede cancelar.");
        repo.cancelar(org, ordenId);
        auditoria.registrarDetalle(org, actor.usuarioId(), "CORREO_ORDEN_CANCELADA", ENTIDAD, o.senalId(),
                Map.of("orden", ordenId.toString(), "tipo", o.tipo(), "motivo", motivo.strip()));
        return respuesta(org, repo.bloquear(org, ordenId).orElseThrow());
    }

    @Transactional
    public OrdenResponse solicitarLiberacion(UsuarioAutenticado actor, UUID senalId, String motivo) {
        UUID org = actor.organizacionId();
        Mensaje m = mensaje(org, senalId);
        expirar(org, null, senalId);
        if (!"RETENER".equals(m.accionSmtp())) throw conflicto("MENSAJE_NO_RETENIDO", "Solo se libera un correo que el gateway informo como retenido.");
        if (repo.liberacionEjecutada(org, senalId)) throw conflicto("YA_LIBERADO", "Este correo ya fue liberado.");
        if (repo.entregado(org, m.fuenteId(), m.smtpQueueId(), m.destinatario(), m.fechaEvento())) throw conflicto("YA_ENTREGADO", "El gateway ya informo la entrega.");
        return crear(actor, m, "LIBERAR", "SOLICITADA", motivo, "CORREO_LIBERACION_SOLICITADA");
    }

    @Transactional
    public OrdenResponse retener(UsuarioAutenticado actor, UUID senalId, String motivo) {
        UUID org = actor.organizacionId();
        Mensaje m = mensaje(org, senalId);
        expirar(org, null, senalId);
        if (Set.of("RECHAZAR", "DESCARTAR", "RETENER").contains(m.accionSmtp())) {
            throw conflicto("MENSAJE_NO_RETENIBLE", "El correo ya fue rechazado, descartado o retenido.");
        }
        if (repo.entregado(org, m.fuenteId(), m.smtpQueueId(), m.destinatario(), m.fechaEvento())) throw conflicto("YA_ENTREGADO", "El gateway ya informo la entrega.");
        return crear(actor, m, "RETENER", "APROBADA", motivo, "CORREO_RETENCION_ORDENADA");
    }

    private OrdenResponse crear(UsuarioAutenticado actor, Mensaje m, String tipo, String estado, String motivo, String accion) {
        UUID org = actor.organizacionId();
        fuentes.porId(org, m.fuenteId()).filter(f -> f.tipo().equals("CORREO")).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        UUID id;
        try {
            id = repo.insertar(org, m.fuenteId(), m.senalId(), tipo, m.smtpQueueId(), m.destinatario(), estado, motivo.strip(), actor.usuarioId());
        } catch (DuplicateKeyException e) {
            throw conflicto("ORDEN_EN_CURSO", "Ya hay una orden abierta de ese tipo para este correo.");
        }
        auditoria.registrarDetalle(org, actor.usuarioId(), accion, ENTIDAD, m.senalId(), Map.of("orden", id.toString(), "tipo", tipo, "motivo", motivo.strip()));
        return respuesta(org, repo.bloquear(org, id).orElseThrow());
    }

    /** Aprobar o rechazar una liberacion: solo otra persona (la base tambien lo impone) y solo si sigue SOLICITADA. */
    @Transactional
    public OrdenResponse decidir(UsuarioAutenticado actor, UUID ordenId, boolean aprobar, String motivo) {
        UUID org = actor.organizacionId();
        Orden o = repo.bloquear(org, ordenId).orElseThrow(() -> ApiException.noEncontrado("Orden"));
        expirar(org, null, o.senalId());
        o = repo.bloquear(org, ordenId).orElseThrow();
        if (!o.tipo().equals("LIBERAR") || !o.estado().equals("SOLICITADA")) throw conflicto("ORDEN_NO_PENDIENTE", "La orden ya no espera aprobacion.");
        if (o.solicitadaPor().equals(actor.usuarioId())) throw conflicto("MISMO_SOLICITANTE", "La liberacion la aprueba una persona distinta de quien la pidio.");
        if (aprobar && repo.entregado(org, o.fuenteId(), o.smtpQueueId(), o.destinatario(), o.solicitadaAt().minusSeconds(120))) {
            throw conflicto("YA_ENTREGADO", "El gateway ya informo la entrega.");
        }
        if (!aprobar && (motivo == null || motivo.isBlank())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MOTIVO_REQUERIDO", "Indique el motivo del rechazo.");
        }
        String m = motivo == null || motivo.isBlank() ? null : motivo.strip();
        repo.decidir(org, ordenId, aprobar ? "APROBADA" : "RECHAZADA", actor.usuarioId(), m);
        auditoria.registrarDetalle(org, actor.usuarioId(), aprobar ? "CORREO_LIBERACION_APROBADA" : "CORREO_LIBERACION_RECHAZADA", ENTIDAD, o.senalId(),
                m == null ? Map.of("orden", ordenId.toString()) : Map.of("orden", ordenId.toString(), "motivo", m));
        return respuesta(org, repo.bloquear(org, ordenId).orElseThrow());
    }

    @Transactional(readOnly = true)
    public List<OrdenResponse> deSenal(UsuarioAutenticado actor, UUID senalId) {
        UUID org = actor.organizacionId();
        if (!repo.existeMensaje(org, senalId)) throw ApiException.noEncontrado("Senal");
        return repo.deSenal(org, senalId).stream().map(o -> respuesta(org, o)).toList();
    }

    @Transactional(readOnly = true)
    public List<OrdenResponse> listar(UsuarioAutenticado actor, String estado) {
        if (estado != null && !Set.of("SOLICITADA", "APROBADA", "EN_PROCESO", "EJECUTADA", "FALLIDA", "RECHAZADA", "CANCELADA").contains(estado)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO", "Estado no valido.");
        }
        UUID org = actor.organizacionId();
        return repo.listar(org, estado, 100).stream().map(o -> respuesta(org, o)).toList();
    }

    @Transactional(readOnly = true)
    public List<RetenidoResponse> retenidos(UsuarioAutenticado actor, boolean contenido) {
        return repo.retenidos(actor.organizacionId(), contenido, 100).stream().map(r -> new RetenidoResponse(r.senalId(), r.fuenteId(), r.smtpQueueId(),
                r.fechaEvento(), r.puntuacionRspamd(), r.accionRspamd(), r.remitente(), r.destinatario(), r.asunto(), r.ordenId(), r.ordenTipo(),
                r.ordenEstado(), r.entregaConfirmada())).toList();
    }

    // ---------------------------------------------------------------- gateway (clave ORDENES de la fuente)

    private void fuenteGateway(ContextoColector c) {
        fuentes.compartir(c.contexto().organizacionId(), c.contexto().fuenteId()).filter(f -> f.activa() && f.tipo().equals("CORREO"))
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "FUENTE_NO_AUTORIZADA", "Fuente no autorizada."));
    }

    @Transactional
    public PendientesOrdenes pendientes(ContextoColector c) {
        fuenteGateway(c);
        expirar(c.contexto().organizacionId(), c.contexto().fuenteId(), null);
        return new PendientesOrdenes(repo.tomar(c.contexto().organizacionId(), c.contexto().fuenteId(), c.credencialId()).stream()
                .map(o -> new OrdenGateway(o.id(), o.tipo(), o.smtpQueueId(), o.destinatario())).toList());
    }

    /** Solo la credencial que tomo la orden la cierra (otro gateway: 409). Repetir el mismo resultado es idempotente; otro distinto, 409. */
    @Transactional
    public OrdenResponse resultado(ContextoColector c, UUID ordenId, ResultadoOrdenRequest req) {
        fuenteGateway(c);
        UUID org = c.contexto().organizacionId();
        Orden o = repo.deFuente(org, c.contexto().fuenteId(), ordenId).orElseThrow(() -> ApiException.noEncontrado("Orden"));
        if (o.tomadaPorCredencial() == null || !o.tomadaPorCredencial().equals(c.credencialId())) {
            throw conflicto("GATEWAY_DISTINTO", "La orden no fue entregada a esta credencial.");
        }
        if (!o.estado().equals("EN_PROCESO")) {
            if (o.estado().equals(req.estado()) && req.codigo().equals(o.resultadoCodigo())) return respuesta(org, o);
            throw conflicto("ORDEN_CERRADA", "La orden ya tiene un resultado distinto.");
        }
        repo.finalizar(org, ordenId, req.estado(), req.codigo());
        auditoria.registrarDetalle(org, null, req.estado().equals("EJECUTADA") ? "CORREO_ORDEN_EJECUTADA" : "CORREO_ORDEN_FALLIDA", ENTIDAD, o.senalId(),
                Map.of("orden", ordenId.toString(), "tipo", o.tipo(), "codigo", req.codigo(), "credencial", c.credencialId().toString()));
        return respuesta(org, repo.bloquear(org, ordenId).orElseThrow());
    }

    private OrdenResponse respuesta(UUID org, Orden o) {
        boolean entregado = o.tipo().equals("LIBERAR") && o.estado().equals("EJECUTADA") && o.finalizadaAt() != null
                && repo.entregado(org, o.fuenteId(), o.smtpQueueId(), o.destinatario(), o.finalizadaAt().minusSeconds(120));
        return new OrdenResponse(o.id(), o.senalId(), o.fuenteId(), o.tipo(), o.smtpQueueId(), o.estado(), o.motivo(), o.solicitadaPor(), o.solicitadaAt(),
                o.decididaPor(), o.decididaAt(), o.motivoDecision(), o.tomadaAt(), o.resultadoCodigo(), o.finalizadaAt(), entregado);
    }
}
