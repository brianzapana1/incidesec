package com.incidesec.backend.integraciones.servicio;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.OrdenCorreoRepositorio;
import com.incidesec.backend.integraciones.servicio.AutenticadorColector.ContextoColector;
import com.incidesec.backend.integraciones.web.dto.ContenidoCorreoDtos.ContenidoMensaje;
import com.incidesec.backend.integraciones.web.dto.ContenidoCorreoDtos.PendienteContenido;
import com.incidesec.backend.integraciones.web.dto.ContenidoCorreoDtos.PendientesContenido;
import com.incidesec.backend.integraciones.web.dto.ContenidoCorreoDtos.ResultadoContenidoRequest;
import com.incidesec.backend.integraciones.web.dto.ContenidoCorreoDtos.SolicitudContenidoResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Consulta bajo demanda del contenido de UN correo retenido (D). Mecanismo de minimo privilegio: nada se copia a PostgreSQL ni se lee de logs.
 *
 * Flujo: la persona (permiso SENALES_LEER_CONTENIDO) pide el contenido de un mensaje de SU organizacion -> el gateway de la fuente, con su clave
 * ORDENES, tira la solicitud (cola validada) -> lee la cola con el envoltorio de root incidesec-postcat (solo lectura) -> devuelve cabeceras
 * elegidas, texto, HTML, URLs y metadatos de adjuntos con tamanos acotados -> la persona lo consulta. Auditoria en cada paso, SIN el contenido.
 *
 * El contenido es NO CONFIABLE y solo vive en memoria: PENDIENTE/EN_PROCESO expiran a los 90 s; LISTO se descarta a los 5 min. Solo la persona que
 * lo pidio lo lee (otra persona, aunque tenga el permiso, recibe 404). Limite conocido (shortcut): memoria de UNA instancia del backend; si se
 * reinicia o hay varias instancias, la solicitud se pierde y se vuelve a pedir. No necesita esquema nuevo.
 */
@Service
public class ContenidoCorreoService {

    private static final String ENTIDAD = "senal";
    private static final Pattern COLA = Pattern.compile("[0-9A-Za-z]{6,20}");
    private static final Duration VIGENCIA_PEDIDO = Duration.ofSeconds(90);
    private static final Duration VIGENCIA_LISTO = Duration.ofMinutes(5);
    private static final int MAX_ABIERTAS = 200;

    private static final class Solicitud {
        final UUID id = UUID.randomUUID();
        UUID org;
        UUID fuenteId;
        UUID senalId;
        UUID solicitante;
        String cola;
        String destinatario;
        String estado = "PENDIENTE";
        String codigo;
        ContenidoMensaje contenido;
        Instant expira;
        boolean consultado;
    }

    private final OrdenCorreoRepositorio repo;
    private final FuenteRepositorio fuentes;
    private final AuditoriaService auditoria;
    private final Clock reloj;
    private final Map<UUID, Solicitud> abiertas = new LinkedHashMap<>();

    @Autowired
    public ContenidoCorreoService(OrdenCorreoRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria) {
        this(repo, fuentes, auditoria, Clock.systemUTC());
    }

    ContenidoCorreoService(OrdenCorreoRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria, Clock reloj) {
        this.repo = repo;
        this.fuentes = fuentes;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    private static ApiException conflicto(String codigo, String mensaje) {
        return new ApiException(HttpStatus.CONFLICT, codigo, mensaje);
    }

    /** Descarta lo vencido y devuelve la solicitud (o null). Llamar con el candado tomado. */
    private void purgar() {
        Instant ahora = reloj.instant();
        abiertas.values().removeIf(s -> !s.expira.isAfter(ahora));
    }

    // ---------------------------------------------------------------- sesion web (SENALES_LEER_CONTENIDO)

    @Transactional
    public SolicitudContenidoResponse solicitar(UsuarioAutenticado actor, UUID senalId) {
        UUID org = actor.organizacionId();
        var m = repo.mensaje(org, senalId).orElseThrow(() -> ApiException.noEncontrado("Senal"));
        if (m.smtpQueueId() == null || !COLA.matcher(m.smtpQueueId()).matches() || m.fuenteId() == null) {
            throw conflicto("MENSAJE_SIN_COLA", "El gateway no informo un identificador de cola valido para este mensaje.");
        }
        fuentes.compartir(org, m.fuenteId()).filter(f -> f.activa() && f.tipo().equals("CORREO"))
                .orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        synchronized (abiertas) {
            purgar();
            for (Solicitud s : abiertas.values()) { // una sola solicitud viva por persona y mensaje: pulsar dos veces no duplica la lectura
                if (s.org.equals(org) && s.senalId.equals(senalId) && s.solicitante.equals(actor.usuarioId()) && !s.estado.equals("ERROR")) return vista(s);
            }
            if (abiertas.size() >= MAX_ABIERTAS) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADAS_SOLICITUDES", "Hay demasiadas consultas en curso; reintente en un minuto.");
            Solicitud s = new Solicitud();
            s.org = org;
            s.fuenteId = m.fuenteId();
            s.senalId = senalId;
            s.solicitante = actor.usuarioId();
            s.cola = m.smtpQueueId();
            s.destinatario = m.destinatario();
            s.expira = reloj.instant().plus(VIGENCIA_PEDIDO);
            abiertas.put(s.id, s);
            auditoria.registrarDetalle(org, actor.usuarioId(), "CORREO_CONTENIDO_SOLICITADO", ENTIDAD, senalId, Map.of("solicitud", s.id.toString(), "cola", s.cola));
            return vista(s);
        }
    }

    /** Solo quien la pidio, en su organizacion. LISTO se audita UNA vez (CORREO_CONTENIDO_CONSULTADO): la lectura del contenido es el hecho sensible. */
    @Transactional
    public SolicitudContenidoResponse consultar(UsuarioAutenticado actor, UUID id) {
        synchronized (abiertas) {
            purgar();
            Solicitud s = abiertas.get(id);
            if (s == null || !s.org.equals(actor.organizacionId()) || !s.solicitante.equals(actor.usuarioId())) {
                throw new ApiException(HttpStatus.NOT_FOUND, "SOLICITUD_NO_ENCONTRADA", "La consulta no existe o ya vencio; vuelva a pedirla.");
            }
            if (s.estado.equals("LISTO") && !s.consultado) {
                s.consultado = true;
                auditoria.registrarDetalle(s.org, actor.usuarioId(), "CORREO_CONTENIDO_CONSULTADO", ENTIDAD, s.senalId, Map.of("solicitud", s.id.toString(), "cola", s.cola));
            }
            return vista(s);
        }
    }

    private SolicitudContenidoResponse vista(Solicitud s) {
        return new SolicitudContenidoResponse(s.id, s.senalId, s.estado, s.codigo, s.expira, s.estado.equals("LISTO") ? s.contenido : null);
    }

    // ---------------------------------------------------------------- gateway (clave ORDENES de la fuente)

    private void fuenteGateway(ContextoColector c) {
        fuentes.compartir(c.contexto().organizacionId(), c.contexto().fuenteId()).filter(f -> f.activa() && f.tipo().equals("CORREO"))
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "FUENTE_NO_AUTORIZADA", "Fuente no autorizada."));
    }

    /** Entrega al gateway SOLO las solicitudes de su organizacion y su fuente, una sola vez (pasan a EN_PROCESO). */
    @Transactional
    public PendientesContenido pendientes(ContextoColector c) {
        fuenteGateway(c);
        var lista = new ArrayList<PendienteContenido>();
        synchronized (abiertas) {
            purgar();
            for (Solicitud s : abiertas.values()) {
                if (s.estado.equals("PENDIENTE") && s.org.equals(c.contexto().organizacionId()) && s.fuenteId.equals(c.contexto().fuenteId())) {
                    s.estado = "EN_PROCESO";
                    lista.add(new PendienteContenido(s.id, s.cola, s.destinatario));
                }
            }
        }
        return new PendientesContenido(lista);
    }

    /** Solo el gateway de la fuente de la solicitud la cierra, una vez; repetir el cierre es un 409 y no sobrescribe el contenido. */
    @Transactional
    public void resultado(ContextoColector c, UUID id, ResultadoContenidoRequest req) {
        fuenteGateway(c);
        if (req.estado().equals("LISTO") && req.contenido() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CONTENIDO_REQUERIDO", "Un resultado LISTO lleva contenido.");
        }
        synchronized (abiertas) {
            purgar();
            Solicitud s = abiertas.get(id);
            if (s == null || !s.org.equals(c.contexto().organizacionId()) || !s.fuenteId.equals(c.contexto().fuenteId())) {
                throw new ApiException(HttpStatus.NOT_FOUND, "SOLICITUD_NO_ENCONTRADA", "La solicitud no existe o ya vencio.");
            }
            if (!s.estado.equals("EN_PROCESO")) throw conflicto("SOLICITUD_CERRADA", "La solicitud ya tiene un resultado.");
            boolean ok = req.estado().equals("LISTO");
            s.estado = ok ? "LISTO" : "ERROR";
            s.codigo = req.codigo();
            s.contenido = ok ? req.contenido() : null;
            s.expira = reloj.instant().plus(ok ? VIGENCIA_LISTO : VIGENCIA_PEDIDO);
            auditoria.registrarDetalle(s.org, null, ok ? "CORREO_CONTENIDO_ENTREGADO" : "CORREO_CONTENIDO_FALLIDO", ENTIDAD, s.senalId,
                    Map.of("solicitud", s.id.toString(), "codigo", req.codigo(), "credencial", c.credencialId().toString()));
        }
    }
}
