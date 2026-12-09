package com.incidesec.backend.integraciones.servicio;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.notificaciones.servicio.EventosNotificacion;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.OrdenCorreoRepositorio;
import com.incidesec.backend.integraciones.repositorio.OrdenCorreoRepositorio.Mensaje;
import com.incidesec.backend.integraciones.repositorio.OrdenCorreoRepositorio.Orden;
import com.incidesec.backend.integraciones.repositorio.OrdenCorreoRepositorio.Politica;
import com.incidesec.backend.integraciones.repositorio.OrdenCorreoRepositorio.Retenido;
import com.incidesec.backend.integraciones.servicio.AutenticadorColector.ContextoColector;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.OrdenGateway;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.OrdenResponse;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.PendientesOrdenes;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.PoliticaLiberacionResponse;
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
 * Liberacion DIRECTA (V9, D-F8-PERM-04): si la persona tiene CORREO_LIBERAR_DIRECTO y no pidio delegar (y, solo en modo DIRECTA con tope, el puntaje no lo supera), la orden nace
 * APROBADA, decidida por quien la pide y marcada aprobacion = 'DIRECTA'; en cualquier otro caso rige el flujo DOBLE de arriba sin cambios.
 * Doble orden: una orden abierta por mensaje y tipo (indice unico); doble liberacion: una liberacion EJECUTADA no se repite.
 * Organizacion de la sesion o de la clave; una senal u orden ajena es 404. Cada paso queda en la auditoria de la senal (historial).
 */
@Service
public class OrdenCorreoService {
    private EventosNotificacion eventos;

    /** Opcional: sin el bean (pruebas unitarias) no se emiten avisos. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEventos(EventosNotificacion eventos) {
        this.eventos = eventos;
    }


    /** Plazo maximo (horas) para liberar un correo retenido, contado desde la retencion efectiva (S107.15). <= 0 = sin plazo. */
    @org.springframework.beans.factory.annotation.Value("${incidesec.correo.liberacion.plazo-horas:24}")
    private int plazoLiberacionHoras = 24;
    private java.time.Clock reloj = java.time.Clock.systemUTC();

    /** Solo pruebas: reloj controlado (no cambia el reloj del sistema). */
    public void setReloj(java.time.Clock reloj) {
        this.reloj = reloj;
    }

    private Instant limite(Instant desde) {
        return desde == null || plazoLiberacionHoras <= 0 ? null : desde.plus(java.time.Duration.ofHours(plazoLiberacionHoras));
    }

    private boolean vencido(Instant limite) {
        return limite != null && !reloj.instant().isBefore(limite); // en el instante exacto del limite ya esta vencido
    }

    /** 409 PLAZO_LIBERACION_VENCIDO si pasaron las horas del plazo desde la retencion. Sin marca temporal persistida no se inventa un plazo. */
    private void exigirPlazo(UUID org, UUID fuenteId, String cola, UUID senalId) {
        if (vencido(limite(repo.retencionDesde(org, fuenteId, cola, senalId).orElse(null)))) {
            throw conflicto("PLAZO_LIBERACION_VENCIDO", "Plazo de liberacion vencido: el correo permanece retenido y ya no se puede liberar.");
        }
    }

    private static final String ENTIDAD = "senal";
    private static final java.util.regex.Pattern COLA = java.util.regex.Pattern.compile("[0-9A-Za-z]{6,20}");

    private final OrdenCorreoRepositorio repo;
    private final FuenteRepositorio fuentes;
    private final AuditoriaService auditoria;
    private final EvaluacionCorreoService evaluaciones;
    private final int horasSolicitada;
    private final int minutosAprobada;
    private final int minutosAtascada;

    /** Plazos configurables (D-GW-08): SOLICITADA 24 h; APROBADA sin tomar 60 min; EN_PROCESO se considera atascada a los 30 min (solo alerta). */
    public OrdenCorreoService(OrdenCorreoRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria, EvaluacionCorreoService evaluaciones,
            @org.springframework.beans.factory.annotation.Value("${incidesec.correo.ordenes.horas-solicitada:24}") int horasSolicitada,
            @org.springframework.beans.factory.annotation.Value("${incidesec.correo.ordenes.minutos-aprobada:60}") int minutosAprobada,
            @org.springframework.beans.factory.annotation.Value("${incidesec.correo.ordenes.minutos-atascada:30}") int minutosAtascada) {
        if (horasSolicitada < 1 || minutosAprobada < 1 || minutosAtascada < 1) throw new IllegalArgumentException("Plazos de ordenes de correo no validos");
        this.repo = repo;
        this.fuentes = fuentes;
        this.auditoria = auditoria;
        this.evaluaciones = evaluaciones;
        this.horasSolicitada = horasSolicitada;
        this.minutosAprobada = minutosAprobada;
        this.minutosAtascada = minutosAtascada;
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

    /** Cancela las ordenes vencidas (no se ejecuta una aprobacion vieja). EN_PROCESO no expira. {@code actorId} null = el sistema (barrido o gateway). */
    private int expirar(UUID org, UUID fuenteId, UUID senalId, UUID actorId) {
        var l = repo.expirar(org, fuenteId, senalId, horasSolicitada, minutosAprobada);
        for (var e : l) {
            auditoria.registrarDetalle(e.organizacionId(), actorId, "CORREO_ORDEN_EXPIRADA", ENTIDAD, e.senalId(), Map.of("orden", e.id().toString(), "tipo", e.tipo()));
        }
        // plazo maximo desde la retencion: una orden LIBERAR aun no tomada que lo supera se cancela (no se entrega fuera de plazo); una EN_PROCESO ya fue tomada antes del limite
        var v = plazoLiberacionHoras > 0 ? repo.vencerPorPlazo(org, fuenteId, senalId, reloj.instant(), plazoLiberacionHoras) : java.util.List.<OrdenCorreoRepositorio.Expirada>of();
        for (var e : v) {
            auditoria.registrarDetalle(e.organizacionId(), actorId, "CORREO_ORDEN_PLAZO_VENCIDO", ENTIDAD, e.senalId(), Map.of("orden", e.id().toString(), "tipo", e.tipo(), "plazoHoras", String.valueOf(plazoLiberacionHoras)));
        }
        return l.size() + v.size();
    }

    /**
     * Barrido periodico (OrdenesCorreoProgramado): cancela las vencidas de TODAS las organizaciones y deja UNA alerta de auditoria
     * (CORREO_ORDEN_ATASCADA) por cada EN_PROCESO que el gateway no confirma. Una atascada nunca se cancela ni se vuelve a ejecutar.
     */
    @Transactional
    public int[] barrer() {
        int vencidas = expirar(null, null, null, null);
        var atascadas = repo.atascadasSinAlerta(minutosAtascada);
        for (var e : atascadas) {
            auditoria.registrarDetalle(e.organizacionId(), null, "CORREO_ORDEN_ATASCADA", ENTIDAD, e.senalId(),
                    Map.of("orden", e.id().toString(), "tipo", e.tipo(), "minutos", String.valueOf(minutosAtascada)));
        }
        return new int[] { vencidas, atascadas.size() };
    }

    /**
     * Reconciliacion manual de una EN_PROCESO atascada: la persona comprueba en el gateway (`postqueue -j`) que ocurrio con el mensaje y registra el
     * resultado observado. NO ejecuta ni reintenta nada en Postfix. Exige CORREO_LIBERAR_APROBAR y que la orden lleve mas de minutos-atascada sin confirmar.
     */
    @Transactional
    public OrdenResponse reconciliar(UsuarioAutenticado actor, UUID ordenId, String resultado, String motivo) {
        UUID org = actor.organizacionId();
        Orden o = repo.bloquear(org, ordenId).orElseThrow(() -> ApiException.noEncontrado("Orden"));
        if (!atascada(o)) throw conflicto("ORDEN_NO_ATASCADA", "Solo se reconcilia una orden en proceso sin confirmar del gateway.");
        if (repo.reconciliar(org, ordenId, resultado) != 1) throw conflicto("ORDEN_NO_ATASCADA", "La orden cambio de estado.");
        auditoria.registrarDetalle(org, actor.usuarioId(), "CORREO_ORDEN_RECONCILIADA", ENTIDAD, o.senalId(),
                Map.of("orden", ordenId.toString(), "tipo", o.tipo(), "resultado", resultado, "motivo", motivo.strip()));
        return respuesta(org, repo.bloquear(org, ordenId).orElseThrow());
    }

    private boolean atascada(Orden o) {
        return "EN_PROCESO".equals(o.estado()) && o.tomadaAt() != null && o.tomadaAt().isBefore(java.time.Instant.now().minusSeconds(minutosAtascada * 60L));
    }

    /** Cancela una orden que aun no tomo el gateway. Solicitar, retener o aprobar basta; una EN_PROCESO ya puede estar ejecutandose. */
    @Transactional
    public OrdenResponse cancelar(UsuarioAutenticado actor, Set<String> permisos, UUID ordenId, String motivo) {
        UUID org = actor.organizacionId();
        Orden o = repo.bloquear(org, ordenId).orElseThrow(() -> ApiException.noEncontrado("Orden"));
        // separacion de funciones: quien solo puede pedir una liberacion no deshace una retencion, y viceversa
        boolean autorizado = o.tipo().equals("RETENER") ? permisos.contains("PERM_CORREO_RETENER")
                : permisos.contains("PERM_CORREO_LIBERAR_SOLICITAR") || permisos.contains("PERM_CORREO_LIBERAR_APROBAR")
                        || permisos.contains("PERM_CORREO_LIBERAR_DIRECTO");
        if (!autorizado) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Su rol no puede cancelar este tipo de orden.");
        if (!Set.of("SOLICITADA", "APROBADA").contains(o.estado())) throw conflicto("ORDEN_NO_CANCELABLE", "La orden ya no se puede cancelar.");
        if (repo.cancelar(org, ordenId) != 1) throw conflicto("ORDEN_NO_CANCELABLE", "La orden ya no se puede cancelar.");
        auditoria.registrarDetalle(org, actor.usuarioId(), "CORREO_ORDEN_CANCELADA", ENTIDAD, o.senalId(),
                Map.of("orden", ordenId.toString(), "tipo", o.tipo(), "motivo", motivo.strip()));
        return respuesta(org, repo.bloquear(org, ordenId).orElseThrow());
    }

    /** Quien tiene el permiso y la politica lo permite libera de inmediato (DIRECTA); en otro caso se pide la aprobacion de otra persona (DOBLE). */
    @Transactional
    public OrdenResponse solicitarLiberacion(UsuarioAutenticado actor, Set<String> permisos, UUID senalId, String motivo, boolean delegar) {
        // D-F8-PERM-04: delegar = pedir la liberacion a otra persona aunque se pueda liberar directo; exige poder solicitarla.
        if (delegar && !permisos.contains("PERM_CORREO_LIBERAR_SOLICITAR")) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Para delegar la liberacion se necesita el permiso de solicitarla.");
        }
        UUID org = actor.organizacionId();
        Mensaje m = mensaje(org, senalId);
        expirar(org, null, senalId, actor.usuarioId());
        // retencion EFECTIVA: el gateway informo RETENER, la evaluacion quedo incierta, o el motor decidio RETENER_* y el gateway ya lo aplico (aunque la decision tecnica inicial fuera ENTREGAR)
        if (!"RETENER".equals(m.accionSmtp()) && !evaluaciones.esIncertidumbreRevisable(org, m.fuenteId(), m.smtpQueueId())
                && !evaluaciones.retencionEfectivaAplicada(org, m.fuenteId(), m.smtpQueueId())) {
            throw conflicto("MENSAJE_NO_RETENIDO", "Solo se libera un correo que el gateway informo como retenido o cuya evaluacion quedo incierta.");
        }
        evaluaciones.exigirLiberable(org, m.fuenteId(), m.smtpQueueId()); // F8: cubre tambien la via DIRECTA (nace en este metodo)
        if (repo.liberacionEjecutada(org, senalId)) throw conflicto("YA_LIBERADO", "Este correo ya fue liberado.");
        if (repo.entregado(org, m.fuenteId(), m.smtpQueueId(), m.destinatario(), m.fechaEvento())) throw conflicto("YA_ENTREGADO", "El gateway ya informo la entrega.");
        exigirPlazo(org, m.fuenteId(), m.smtpQueueId(), senalId);
        Politica politica = repo.politica(org);
        java.math.BigDecimal puntuacion = repo.puntuacion(org, senalId);
        if (!delegar && directa(politica, permisos, puntuacion)) {
            return crear(actor, m, "LIBERAR", "APROBADA", motivo, "CORREO_LIBERACION_DIRECTA", true,
                    Map.of("politica", "DIRECTA", "tope", politica.maxPuntuacion() == null ? "sin tope" : politica.maxPuntuacion().toPlainString(),
                            "puntuacion", puntuacion == null ? "desconocida" : puntuacion.toPlainString(), "cola", m.smtpQueueId()));
        }
        OrdenResponse solicitada = crear(actor, m, "LIBERAR", "SOLICITADA", motivo, "CORREO_LIBERACION_SOLICITADA", false, Map.of());
        if (eventos != null) eventos.solicitudLiberacion(org, solicitada.id(), actor.usuarioId());
        return solicitada;
    }

    /**
     * Liberacion directa (D-F8-PERM-04): basta el permiso CORREO_LIBERAR_DIRECTO, sin cambiar antes el modo global. El tope historico de puntuacion solo rige si la
     * organizacion conserva el modo DIRECTA (puntaje conocido y no superior al tope; sin puntaje y con tope, NO: falla cerrado). Es la unica rama que omite la segunda persona.
     */
    private static boolean directa(Politica p, Set<String> permisos, java.math.BigDecimal puntuacion) {
        if (!permisos.contains("PERM_CORREO_LIBERAR_DIRECTO")) return false;
        if (!"DIRECTA".equals(p.modo())) return true;
        return p.maxPuntuacion() == null || (puntuacion != null && puntuacion.compareTo(p.maxPuntuacion()) <= 0);
    }

    @Transactional(readOnly = true)
    public PoliticaLiberacionResponse politicaLiberacion(UsuarioAutenticado actor) {
        Politica p = repo.politica(actor.organizacionId());
        return new PoliticaLiberacionResponse(p.modo(), p.maxPuntuacion());
    }

    /** Cambia el modo de liberacion de la organizacion. Quien lo cambia y el antes/despues quedan en la auditoria. DOBLE vuelve al control por defecto. */
    @Transactional
    public PoliticaLiberacionResponse fijarPolitica(UsuarioAutenticado actor, String modo, java.math.BigDecimal max, boolean sinTope) {
        UUID org = actor.organizacionId();
        Politica antes = repo.politica(org);
        // un tope ausente NUNCA se interpreta como «sin tope»: DIRECTA exige decidirlo; en DOBLE se conserva el que habia
        if (sinTope && max != null) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDACION_FALLIDA", "Solicitud invalida. Campos: maxPuntuacion, sinTope.");
        if ("DIRECTA".equals(modo) && max == null && !sinTope) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDACION_FALLIDA", "Solicitud invalida. Campos: maxPuntuacion, sinTope.");
        if ("DOBLE".equals(modo) && max == null) max = antes.maxPuntuacion();
        repo.fijarPolitica(org, modo, max, actor.usuarioId());
        auditoria.registrarDetalle(org, actor.usuarioId(), "CORREO_LIBERACION_POLITICA_CAMBIADA", "configuracion_organizacion", org,
                Map.of("antes", antes.modo() + (antes.maxPuntuacion() == null ? "" : " tope " + antes.maxPuntuacion().toPlainString()),
                        "despues", modo + (max == null ? "" : " tope " + max.toPlainString())));
        return new PoliticaLiberacionResponse(modo, max);
    }

    @Transactional
    public OrdenResponse retener(UsuarioAutenticado actor, UUID senalId, String motivo) {
        UUID org = actor.organizacionId();
        Mensaje m = mensaje(org, senalId);
        expirar(org, null, senalId, actor.usuarioId());
        if (Set.of("RECHAZAR", "DESCARTAR", "RETENER").contains(m.accionSmtp())) {
            throw conflicto("MENSAJE_NO_RETENIBLE", "El correo ya fue rechazado, descartado o retenido.");
        }
        if (repo.entregado(org, m.fuenteId(), m.smtpQueueId(), m.destinatario(), m.fechaEvento())) throw conflicto("YA_ENTREGADO", "El gateway ya informo la entrega.");
        return crear(actor, m, "RETENER", "APROBADA", motivo, "CORREO_RETENCION_ORDENADA", false, Map.of());
    }

    private OrdenResponse crear(UsuarioAutenticado actor, Mensaje m, String tipo, String estado, String motivo, String accion, boolean directa, Map<String, String> extra) {
        UUID org = actor.organizacionId();
        fuentes.porId(org, m.fuenteId()).filter(f -> f.tipo().equals("CORREO")).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        UUID id;
        try {
            id = directa ? repo.insertarDirecta(org, m.fuenteId(), m.senalId(), m.smtpQueueId(), m.destinatario(), motivo.strip(), actor.usuarioId())
                    : repo.insertar(org, m.fuenteId(), m.senalId(), tipo, m.smtpQueueId(), m.destinatario(), estado, motivo.strip(), actor.usuarioId());
        } catch (DuplicateKeyException e) {
            throw conflicto("ORDEN_EN_CURSO", "Ya hay una orden abierta de ese tipo para este correo.");
        }
        Map<String, String> detalle = new java.util.LinkedHashMap<>(Map.of("orden", id.toString(), "tipo", tipo, "motivo", motivo.strip()));
        if (directa) detalle.put("aprobacion", "DIRECTA");
        detalle.putAll(extra);
        auditoria.registrarDetalle(org, actor.usuarioId(), accion, ENTIDAD, m.senalId(), detalle);
        return respuesta(org, repo.bloquear(org, id).orElseThrow());
    }

    /** Aprobar o rechazar una liberacion: solo otra persona (la base tambien lo impone) y solo si sigue SOLICITADA. */
    @Transactional
    public OrdenResponse decidir(UsuarioAutenticado actor, UUID ordenId, boolean aprobar, String motivo) {
        UUID org = actor.organizacionId();
        Orden o = repo.bloquear(org, ordenId).orElseThrow(() -> ApiException.noEncontrado("Orden"));
        if (aprobar && o.tipo().equals("LIBERAR") && o.estado().equals("SOLICITADA")) exigirPlazo(org, o.fuenteId(), o.smtpQueueId(), o.senalId()); // aprobar fuera de plazo: 409, antes de cancelarla
        expirar(org, null, o.senalId(), actor.usuarioId());
        o = repo.bloquear(org, ordenId).orElseThrow();
        if (!o.tipo().equals("LIBERAR") || !o.estado().equals("SOLICITADA")) throw conflicto("ORDEN_NO_PENDIENTE", "La orden ya no espera aprobacion.");
        if (o.solicitadaPor().equals(actor.usuarioId())) throw conflicto("MISMO_SOLICITANTE", "La liberacion la aprueba una persona distinta de quien la pidio.");
        if (aprobar) evaluaciones.exigirLiberable(org, o.fuenteId(), o.smtpQueueId()); // F8: la evaluacion pudo cambiar tras la solicitud
        if (aprobar && repo.entregado(org, o.fuenteId(), o.smtpQueueId(), o.destinatario(), o.solicitadaAt().minusSeconds(120))) {
            throw conflicto("YA_ENTREGADO", "El gateway ya informo la entrega.");
        }
        if (!aprobar && (motivo == null || motivo.isBlank())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MOTIVO_REQUERIDO", "Indique el motivo del rechazo.");
        }
        String m = motivo == null || motivo.isBlank() ? null : motivo.strip();
        if (repo.decidir(org, ordenId, aprobar ? "APROBADA" : "RECHAZADA", actor.usuarioId(), m) != 1) throw conflicto("ORDEN_NO_PENDIENTE", "La orden ya no espera aprobacion.");
        auditoria.registrarDetalle(org, actor.usuarioId(), aprobar ? "CORREO_LIBERACION_APROBADA" : "CORREO_LIBERACION_RECHAZADA", ENTIDAD, o.senalId(),
                m == null ? Map.of("orden", ordenId.toString()) : Map.of("orden", ordenId.toString(), "motivo", m));
        if (eventos != null) eventos.liberacionDecidida(org, ordenId, o.solicitadaPor(), actor.usuarioId(), aprobar);
        return respuesta(org, repo.bloquear(org, ordenId).orElseThrow());
    }

    @Transactional(readOnly = true)
    public List<OrdenResponse> deSenal(UsuarioAutenticado actor, UUID senalId) {
        UUID org = actor.organizacionId();
        if (!repo.existeMensaje(org, senalId)) throw ApiException.noEncontrado("Senal");
        return repo.deSenal(org, senalId).stream().map(o -> respuesta(org, o)).toList();
    }

    /** Pagina REAL de ordenes (7 por defecto, maximo 50). Con {@code contiene} devuelve la pagina donde esta esa orden (para una notificacion); si no existe en la organizacion, la pagina pedida. */
    @Transactional(readOnly = true)
    public PaginaResponse<OrdenResponse> pagina(UsuarioAutenticado actor, Integer pagina, Integer tamano, UUID contiene) {
        UUID org = actor.organizacionId();
        int t = tamano == null ? 7 : Math.min(50, Math.max(1, tamano));
        int p = pagina == null ? 0 : Math.max(0, Math.min(pagina, 100_000));
        if (contiene != null) {
            long pos = repo.posicion(org, contiene);
            if (pos >= 0) p = (int) (pos / t);
        }
        return new PaginaResponse<>(repo.pagina(org, t, (long) p * t).stream().map(o -> respuesta(org, o)).toList(), p, t, repo.contar(org));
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
    public List<RetenidoResponse> retenidos(UsuarioAutenticado actor, Set<String> permisos) {
        Politica p = repo.politica(actor.organizacionId());
        boolean contenido = permisos.contains("PERM_SENALES_LEER_CONTENIDO");
        var lista = repo.retenidos(actor.organizacionId(), contenido, 100);
        var eval = evaluaciones.evaluados(actor.organizacionId(), lista.stream().map(Retenido::fuenteId).toList(), lista.stream().map(Retenido::smtpQueueId).toList());
        return lista.stream().map(r -> {
            var e = eval.get(r.fuenteId() + "|" + r.smtpQueueId());
            Instant hasta = limite(r.retencionDesde());
            return new RetenidoResponse(r.senalId(), r.fuenteId(), r.smtpQueueId(),
                    r.fechaEvento(), r.puntuacionRspamd(), r.accionRspamd(), r.remitente(), r.destinatario(), r.asunto(), r.ordenId(), r.ordenTipo(),
                    r.ordenEstado(), r.entregaConfirmada(), r.fuenteNombre(), r.motivoTecnico(), r.politica(), directa(p, permisos, r.puntuacionRspamd()),
                    e == null ? null : e.veredicto(), e == null || e.liberable(), e == null ? null : e.categoria(), e == null ? java.util.List.of() : e.motivos(), e == null ? null : e.clasificacionIa(),
                    r.retencionDesde(), hasta, vencido(hasta));
        }).toList();
    }

    // ---------------------------------------------------------------- gateway (clave ORDENES de la fuente)

    private void fuenteGateway(ContextoColector c) {
        fuentes.compartir(c.contexto().organizacionId(), c.contexto().fuenteId()).filter(f -> f.activa() && f.tipo().equals("CORREO"))
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "FUENTE_NO_AUTORIZADA", "Fuente no autorizada."));
    }

    @Transactional
    public PendientesOrdenes pendientes(ContextoColector c) {
        fuenteGateway(c);
        expirar(c.contexto().organizacionId(), c.contexto().fuenteId(), null, null);
        return new PendientesOrdenes(repo.tomar(c.contexto().organizacionId(), c.contexto().fuenteId(), c.credencialId()).stream()
                .map(o -> new OrdenGateway(o.id(), o.tipo(), o.smtpQueueId(), o.destinatario(),
                        "LIBERAR".equals(o.tipo()) && evaluaciones.esIncertidumbreRevisable(c.contexto().organizacionId(), o.fuenteId(), o.smtpQueueId()))).toList());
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
        if (repo.finalizar(org, ordenId, req.estado(), req.codigo()) != 1) throw conflicto("ORDEN_CERRADA", "La orden ya tiene un resultado distinto.");
        auditoria.registrarDetalle(org, null, req.estado().equals("EJECUTADA") ? "CORREO_ORDEN_EJECUTADA" : "CORREO_ORDEN_FALLIDA", ENTIDAD, o.senalId(),
                Map.of("orden", ordenId.toString(), "tipo", o.tipo(), "codigo", req.codigo(), "credencial", c.credencialId().toString()));
        return respuesta(org, repo.bloquear(org, ordenId).orElseThrow());
    }

    /** APROBADA que el gateway no tomo en un minuto: con el servicio de ordenes activo se toma en segundos, asi que algo no responde. */
    private static boolean gatewayRetrasado(Orden o) {
        java.time.Instant base = o.decididaAt() != null ? o.decididaAt() : o.solicitadaAt();
        return "APROBADA".equals(o.estado()) && base != null && base.isBefore(java.time.Instant.now().minusSeconds(60));
    }

    private OrdenResponse respuesta(UUID org, Orden o) {
        String entrega = o.tipo().equals("LIBERAR") && o.estado().equals("EJECUTADA") && o.finalizadaAt() != null
                ? repo.entregaDespues(org, o.fuenteId(), o.smtpQueueId(), o.destinatario(), o.finalizadaAt().minusSeconds(120)) : null;
        return new OrdenResponse(o.id(), o.senalId(), o.fuenteId(), o.tipo(), o.smtpQueueId(), o.estado(), o.motivo(), o.solicitadaPor(), o.solicitadaAt(),
                o.decididaPor(), o.decididaAt(), o.motivoDecision(), o.tomadaAt(), o.resultadoCodigo(), o.finalizadaAt(), "ENTREGADO".equals(entrega), atascada(o), entrega, o.aprobacion(), gatewayRetrasado(o));
    }
}
