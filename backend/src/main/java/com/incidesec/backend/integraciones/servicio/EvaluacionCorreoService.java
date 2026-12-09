package com.incidesec.backend.integraciones.servicio;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio;
import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio.Detalle;
import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio.EstadoCola;
import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio.Resumen;
import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio.VeredictoFila;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.AutenticadorColector.ContextoColector;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EstadoEvaluacion;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EstadosEvaluacion;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EvaluacionAceptada;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EvaluacionRequest;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EvaluacionResponse;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.IndicadorLlm;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.PendientesVeredictos;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.ResultadoVeredictoRequest;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.ResultadoVeredictoResponse;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.ResumenClasificador;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.ResumenLlm;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.VeredictoGateway;
import com.incidesec.backend.seguridad.mfa.InternoAutenticacion;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Canal de la evaluacion preentrega del correo (F8, doc 22 sec. 5.1 a 5.3 y 8). Recibe la entrada minima del gateway (INGESTA), entrega los veredictos al
 * gateway y recoge su resultado (ORDENES, mismo esquema de toma y confirmacion que las ordenes de liberacion), y muestra la evaluacion a las personas
 * (SENALES_LEER). Tambien contiene el guardia de liberacion que usa OrdenCorreoService. La organizacion y la fuente salen de la credencial o la sesion;
 * un recurso ajeno es 404. Nada de lo que devuelve lleva el texto del correo.
 */
@Service
public class EvaluacionCorreoService {

    private static final String ENTIDAD = "evaluacion_correo";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** creada: 202 (nueva) o 200 (repeticion idempotente con el mismo sha256). */
    public record Aceptacion(EvaluacionAceptada evaluacion, boolean creada) {
    }

    private final EvaluacionCorreoRepositorio repo;
    private final FuenteRepositorio fuentes;
    private final AuditoriaService auditoria;
    private final InternoAutenticacion internos;

    public EvaluacionCorreoService(EvaluacionCorreoRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria,
            org.springframework.beans.factory.ObjectProvider<InternoAutenticacion> internos) {
        this.repo = repo;
        this.fuentes = fuentes;
        this.auditoria = auditoria;
        this.internos = internos.getIfAvailable();
    }

    private static ApiException conflicto(String codigo, String mensaje) {
        return new ApiException(HttpStatus.CONFLICT, codigo, mensaje);
    }

    private void fuenteGateway(ContextoColector c) {
        fuentes.compartir(c.contexto().organizacionId(), c.contexto().fuenteId()).filter(f -> f.activa() && f.tipo().equals("CORREO"))
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "FUENTE_NO_AUTORIZADA", "Fuente no autorizada."));
    }

    // ------------------------------------------------------------------------------------------------ 5.1 ingesta (INGESTA)

    @Transactional
    public Aceptacion recibir(ContextoColector c, EvaluacionRequest req) {
        var entrada = EvaluacionCorreoValidador.entrada(req); // 400 ENTRADA_INVALIDA antes de tocar la base
        // Mensaje INTERNO de autenticacion (OTP) emitido por este backend: referencia de un solo uso, no el remitente. No se guarda el texto (lleva el codigo) ni se envia a IA 1.
        if (internos != null && internos.consumir(req.asunto(), req.destinatarios())) {
            entrada.put("internoAuth", true);
            entrada.put("asunto", InternoAutenticacion.asuntoSinReferencia(req.asunto()));
            entrada.put("texto", "[mensaje interno de autenticacion: contenido no conservado]");
            entrada.putArray("urls");
        }
        // Presentado como interno pero NO verificable (referencia vencida, inexistente, manipulada, reutilizada, de otro destinatario o perdida por reinicio): no se analiza ni se conserva su
        // contenido (puede llevar un codigo o un enlace) y no se envia a la IA; queda retenido sin entrega (INTERNO_NO_VERIFICABLE). No es un bypass: no hay veredicto ni entrega.
        else if (InternoAutenticacion.declaraReferencia(req.asunto())) {
            entrada.put("internoNoVerificable", true);
            entrada.put("asunto", InternoAutenticacion.asuntoSinReferencia(req.asunto()));
            entrada.put("texto", "[mensaje presentado como interno de autenticacion: referencia no verificable; contenido no conservado]");
            entrada.putArray("urls");
        }
        fuenteGateway(c);
        UUID org = c.contexto().organizacionId(), fuente = c.contexto().fuenteId();
        var nueva = repo.insertar(org, fuente, req.smtpQueueId(), req.sha256(), req.versionPolitica(), entrada.toString());
        if (nueva.isPresent()) {
            auditoria.registrarDetalle(org, null, "CORREO_EVALUACION_RECIBIDA", ENTIDAD, nueva.get(),
                    Map.of("cola", req.smtpQueueId(), "sha256", req.sha256(), "credencial", c.credencialId().toString()));
            return new Aceptacion(new EvaluacionAceptada(nueva.get(), "PENDIENTE"), true);
        }
        Resumen existente = repo.porCola(org, fuente, req.smtpQueueId()).orElseThrow(() -> conflicto("EVALUACION_NO_DISPONIBLE", "Intente de nuevo."));
        if (!existente.sha256().equals(req.sha256())) {
            auditoria.registrarDetalle(org, null, "CORREO_EVALUACION_CONFLICTO", ENTIDAD, existente.id(), Map.of("cola", req.smtpQueueId()));
            throw conflicto("CONFLICTO_IDENTIDAD", "Ya existe una evaluacion de esa cola con otro contenido.");
        }
        return new Aceptacion(new EvaluacionAceptada(existente.id(), existente.estado()), false);
    }

    // ------------------------------------------------------------------------------------------ 5.2 y 5.3 gateway (ORDENES)

    @Transactional
    public PendientesVeredictos pendientes(ContextoColector c) {
        fuenteGateway(c);
        return new PendientesVeredictos(repo.tomar(c.contexto().organizacionId(), c.contexto().fuenteId(), c.credencialId()).stream()
                .map(v -> new VeredictoGateway(v.id(), v.smtpQueueId(), v.sha256(), v.veredicto(), v.categoria(), motivos(v.motivos()), v.versionMotor())).toList());
    }

    /**
     * Estado de las evaluaciones de hasta 50 colas de la fuente de la clave (solo lectura, sin texto): permite distinguir INCIERTA (terminal, no se entrega) de
     * PENDIENTE/EN_PROCESO (aun sin terminar). Mismo ambito ORDENES que los veredictos: no amplia permisos.
     */
    // NO readOnly: fuenteGateway() lee la fuente con FOR SHARE y PostgreSQL rechaza ese bloqueo en una transaccion de solo lectura (HTTP 500, 2026-11-28)
    @Transactional
    public EstadosEvaluacion estados(ContextoColector c, List<String> colas) {
        fuenteGateway(c);
        if (colas == null || colas.isEmpty() || colas.size() > 50 || colas.stream().anyMatch(q -> q == null || !q.matches("[0-9A-Z]{20}"))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "Indique de 1 a 50 identificadores de cola validos.");
        }
        Map<String, EstadoCola> hay = new HashMap<>();
        repo.estadosPorCola(c.contexto().organizacionId(), c.contexto().fuenteId(), colas).forEach(e -> hay.put(e.smtpQueueId(), e));
        return new EstadosEvaluacion(colas.stream().distinct().map(q -> hay.containsKey(q) ? new EstadoEvaluacion(q, hay.get(q).estado(), hay.get(q).veredicto())
                : new EstadoEvaluacion(q, "SIN_EVALUACION", null)).toList());
    }

    /** Solo la credencial que tomo el veredicto lo cierra (otra: 409 GATEWAY_DISTINTO). Repetir el mismo resultado es idempotente; otro distinto, 409. */
    @Transactional
    public ResultadoVeredictoResponse resultado(ContextoColector c, UUID id, ResultadoVeredictoRequest req) {
        fuenteGateway(c);
        UUID org = c.contexto().organizacionId();
        VeredictoFila v = repo.deFuente(org, c.contexto().fuenteId(), id).orElseThrow(() -> ApiException.noEncontrado("Veredicto"));
        if (v.tomadaPorCredencial() == null || !v.tomadaPorCredencial().equals(c.credencialId())) {
            throw conflicto("GATEWAY_DISTINTO", "El veredicto no fue entregado a esta credencial.");
        }
        if (!v.gatewayEstado().equals("EN_PROCESO")) {
            if (v.gatewayEstado().equals(req.estado()) && req.codigo().equals(v.gatewayCodigo())) return new ResultadoVeredictoResponse(id, req.estado(), req.codigo());
            throw conflicto("VEREDICTO_CERRADO", "El veredicto ya tiene un resultado distinto.");
        }
        if (repo.finalizarGateway(org, id, req.estado(), req.codigo()) != 1) throw conflicto("VEREDICTO_CERRADO", "El veredicto ya tiene un resultado distinto.");
        auditoria.registrarDetalle(org, null, req.estado().equals("APLICADO") ? "CORREO_VEREDICTO_APLICADO" : "CORREO_VEREDICTO_FALLIDO", ENTIDAD, id,
                Map.of("cola", v.smtpQueueId(), "veredicto", v.veredicto(), "codigo", req.codigo(), "credencial", c.credencialId().toString()));
        return new ResultadoVeredictoResponse(id, req.estado(), req.codigo());
    }

    // ------------------------------------------------------------------------------------------------------- persona (SENALES_LEER)

    /** Evaluacion del mensaje de una senal de la organizacion de la sesion. Sin evaluacion o senal ajena: 404. Nunca incluye el texto. */
    @Transactional(readOnly = true)
    public EvaluacionResponse deSenal(UsuarioAutenticado actor, UUID senalId) {
        Detalle d = repo.detalle(actor.organizacionId(), senalId).orElseThrow(() -> ApiException.noEncontrado("Evaluacion"));
        return new EvaluacionResponse(d.id(), d.estado(), d.categoria(), d.veredicto(), motivos(d.motivos()), d.versionMotor(), d.modeloValidado(), d.gatewayEstado(),
                d.incidenteId(), d.incidenteMotivo(), d.decididaAt(), clasificador(d.resultadoClasificador()), llm(d.resultadoLlm()));
    }

    private static List<String> motivos(String json) {
        try {
            JsonNode n = JSON.readTree(json == null ? "[]" : json);
            List<String> l = new java.util.ArrayList<>();
            n.forEach(x -> l.add(x.asString("")));
            return l;
        } catch (JacksonException e) {
            return List.of();
        }
    }

    private static ResumenClasificador clasificador(String json) {
        if (json == null) return null;
        try {
            JsonNode n = JSON.readTree(json);
            List<String> versiones = new java.util.ArrayList<>();
            n.path("modelos").forEach(m -> versiones.add(m.path("versionModelo").asString("")));
            String cat = n.path("categoria").asString(null);
            JsonNode m = cat == null ? null : n.path("margenes").path(cat.toLowerCase(java.util.Locale.ROOT)); // etapa phishing o spam; LEGITIMO no tiene margen propio
            return new ResumenClasificador(cat, n.path("abstencion").asBoolean(false), versiones, n.path("versionCascada").asString(null),
                    n.path("modeloValidado").asBoolean(false), m != null && m.isNumber() && !"LEGITIMO".equals(cat) ? m.asDouble() : null);
        } catch (JacksonException e) {
            return null;
        }
    }

    private static ResumenLlm llm(String json) {
        if (json == null) return null;
        try {
            JsonNode n = JSON.readTree(json);
            List<IndicadorLlm> ind = new java.util.ArrayList<>();
            n.path("indicadores").forEach(i -> ind.add(new IndicadorLlm(i.path("tipo").asString(""), i.path("cita").asString(""))));
            List<String> rec = new java.util.ArrayList<>();
            n.path("recomendaciones").forEach(r -> rec.add(r.asString("")));
            return new ResumenLlm(n.path("categoria").asString(null), ind, n.path("explicacion").asString(null), n.path("modelo").asString(null),
                    n.path("explicacion_estado").asString(null), rec);
        } catch (JacksonException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------------------------- guardia de liberacion (doc 22 sec. 8, item 2)

    /** La fuente exige evaluacion (configuracion_no_secreta.evaluacionObligatoria = true). */
    public boolean obligatoria(UUID org, UUID fuenteId) {
        return fuentes.porId(org, fuenteId).map(f -> {
            try {
                return f.configuracion() != null && JSON.readTree(f.configuracion()).path("evaluacionObligatoria").asBoolean(false);
            } catch (JacksonException e) {
                return false;
            }
        }).orElse(false);
    }

    /**
     * null = liberable. Con {@code evaluacionObligatoria} o una evaluacion existente solo se libera RETENER_LIBERABLE: sin decidir, EVALUACION_PENDIENTE; con
     * cualquier otro desenlace (BLOQUEAR, RETENER_NO_LIBERABLE o INCIERTA), NO_LIBERABLE. Sin evaluacion y sin la exigencia, no cambia nada.
     */
    public static String bloqueo(boolean obligatoria, Resumen e) {
        if (e == null) return obligatoria ? "EVALUACION_PENDIENTE" : null;
        if ("RETENER_LIBERABLE".equals(e.veredicto()) || incertidumbreRevisable(e)) return null;
        if (e.veredicto() == null && ("PENDIENTE".equals(e.estado()) || "EN_PROCESO".equals(e.estado()))) return "EVALUACION_PENDIENTE";
        return "NO_LIBERABLE";
    }

    /** Motivos de una evaluacion INCIERTA que una persona autorizada puede resolver (sin evidencia tecnica de ataque; ENTRADA_INCOMPLETA queda fuera). */
    static final java.util.Set<String> MOTIVOS_REVISABLES = java.util.Set.of("ABSTENCION", "POLITICA_RETENER", "IA_NO_DISPONIBLE", "SALIDA_INVALIDA", "SENAL_AUSENTE", "MODELO_NO_VALIDADO",
            "SOSPECHA_SOSPECHOSO", "SOSPECHA_ALTA", "IA1_PHISHING_PILOTO", "IA1_SPAM_PILOTO");

    /**
     * INCIERTA solo por falta de certeza (IA 1 se abstuvo, no estuvo disponible o el modelo no esta validado): no hay veredicto automatico, pero la persona con
     * permiso puede liberar el correo por la misma cadena de solicitud, aprobacion por otra persona o liberacion directa. Nunca convierte la incertidumbre en
     * entrega automatica ni en ataque.
     */
    public static boolean incertidumbreRevisable(Resumen e) {
        if (e == null || !"INCIERTA".equals(e.estado()) || e.veredicto() != null) return false;
        List<String> m = motivos(e);
        return !m.isEmpty() && MOTIVOS_REVISABLES.containsAll(m);
    }

    /** true si el motor decidio RETENER_* y el gateway ya lo aplico: retencion efectiva, aunque la decision tecnica inicial fuera ENTREGAR. */
    public boolean retencionEfectivaAplicada(UUID org, UUID fuenteId, String cola) {
        return repo.retencionAplicada(org, fuenteId, cola);
    }

    /** true si el correo de la cola tiene una evaluacion INCIERTA revisable (para la lista de retenidos, la solicitud y la orden al gateway). */
    public boolean esIncertidumbreRevisable(UUID org, UUID fuenteId, String cola) {
        return incertidumbreRevisable(repo.porCola(org, fuenteId, cola).orElse(null));
    }

    /** 409 EVALUACION_PENDIENTE o NO_LIBERABLE si el correo no se puede liberar. Se aplica al solicitar, en la via DIRECTA y al aprobar. */
    public void exigirLiberable(UUID org, UUID fuenteId, String cola) {
        String b = bloqueo(obligatoria(org, fuenteId), repo.porCola(org, fuenteId, cola).orElse(null));
        if (b != null) {
            throw conflicto(b, b.equals("EVALUACION_PENDIENTE") ? "El correo aun no tiene un veredicto de evaluacion; no se puede liberar."
                    : "La evaluacion del correo no permite su liberacion.");
        }
    }

    /** Para la lista de retenidos: (fuente|cola) -> bloqueo y veredicto, con una sola consulta de evaluaciones y una por fuente. */
    public Map<String, Evaluado> evaluados(UUID org, List<UUID> fuenteIds, List<String> colas) {
        Map<String, Resumen> porClave = new HashMap<>();
        repo.porColas(org, colas.stream().distinct().toList()).forEach(r -> porClave.put(r.fuenteId() + "|" + r.smtpQueueId(), r));
        Map<UUID, Boolean> obligatorias = new HashMap<>();
        Map<String, Evaluado> salida = new HashMap<>();
        for (int i = 0; i < fuenteIds.size(); i++) {
            UUID f = fuenteIds.get(i);
            String clave = f + "|" + colas.get(i);
            Resumen r = porClave.get(clave);
            boolean obl = f != null && obligatorias.computeIfAbsent(f, x -> obligatoria(org, x));
            salida.put(clave, new Evaluado(r == null ? null : r.veredicto(), bloqueo(obl, r) == null, r == null ? null : r.categoria(), motivos(r), r == null ? null : r.clasificacionIa()));
        }
        return salida;
    }

    /** Codigos de motivo que registro el motor (lista de textos); cualquier otra forma se ignora en vez de interpretarse. */
    private static List<String> motivos(Resumen r) {
        if (r == null || r.motivos() == null) return List.of();
        try {
            JsonNode n = JSON.readTree(r.motivos());
            List<String> l = new java.util.ArrayList<>();
            if (n.isArray()) n.forEach(x -> { if (x.isString() && l.size() < 10) l.add(x.asString()); });
            return List.copyOf(l);
        } catch (JacksonException e) {
            return List.of();
        }
    }

    /** clasificacionIa: lo que IA 1 PREDIJO (PHISHING, SPAM, LEGITIMO) o ABSTIENE; null si no hubo clasificacion. No es la categoria persistida ni una amenaza confirmada. */
    public record Evaluado(String veredicto, boolean liberable, String categoria, List<String> motivos, String clasificacionIa) {
    }
}
