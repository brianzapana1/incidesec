package com.incidesec.backend.riesgos.servicio;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.riesgos.repositorio.RegistroRiesgoRepositorio;
import com.incidesec.backend.riesgos.repositorio.RiesgoRepositorio;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ControlEstadoRequest;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ControlRequest;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ControlResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ControlInforme;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.CrearRequest;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.EventoHistorial;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.EvidenciaResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.IncidenteResumen;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.InformeResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ResponsableResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.DetalleResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.RiesgoResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ValorRequest;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.CeldaResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

/**
 * Registro persistente de riesgos (V13). Reglas (ademas de las que impone la BD con CHECK, claves compuestas y un disparador):
 * el valor y el nivel salen SIEMPRE de la matriz del modelo vigente (el cliente solo da probabilidad e impacto); quien aprueba un riesgo no es quien lo propuso; el riesgo
 * RESIDUAL solo existe en un riesgo APROBADO con al menos un control VERIFICADO (un control recomendado o implementado NO reduce el riesgo); un control VERIFICADO exige evidencia y
 * una persona distinta del responsable; residual y objetivo nunca superan al inherente. Nexo puede PROPONER (origen NEXO), pero nada se aprueba sin una persona.
 */
@Service
public class RegistroRiesgoService {

    private final RegistroRiesgoRepositorio repo;
    private final RiesgoRepositorio matriz;
    private final PerfilOrganizacionalService perfiles;
    private final AuditoriaService auditoria;

    public RegistroRiesgoService(RegistroRiesgoRepositorio repo, RiesgoRepositorio matriz, PerfilOrganizacionalService perfiles, AuditoriaService auditoria) {
        this.repo = repo;
        this.matriz = matriz;
        this.perfiles = perfiles;
        this.auditoria = auditoria;
    }

    private void exigirDisponible() {
        if (!repo.disponible()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "REGISTRO_RIESGOS_NO_DISPONIBLE", "El registro de riesgos requiere la migracion V13 en esta base de datos.");
    }

    private CeldaResponse celda(UUID org, UUID[] modeloOut, int p, int i) {
        var m = matriz.modeloVigente(org).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "MODELO_NO_CONFIGURADO", "La organizacion no tiene un modelo de riesgo vigente."));
        if (modeloOut != null) modeloOut[0] = m.id();
        CeldaResponse c = matriz.celda(m.id(), p, i).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "MODELO_INCOMPLETO", "El modelo vigente no tiene la celda pedida."));
        if (c.valor() != p * i) throw new ApiException(HttpStatus.CONFLICT, "MODELO_INCOHERENTE", "La celda del modelo no cumple valor = P x I.");
        return c;
    }

    private RiesgoResponse existente(UUID org, UUID id) {
        return repo.porId(org, id).orElseThrow(() -> ApiException.noEncontrado("Riesgo"));
    }

    @Transactional
    public RiesgoResponse crear(UsuarioAutenticado actor, CrearRequest req) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        perfiles.exigirFinalizado(org); // reutiliza la precondicion del cuestionario organizacional (igual que la evaluacion de incidentes)
        UUID[] modelo = new UUID[1];
        CeldaResponse c = celda(org, modelo, req.probabilidad(), req.impacto());
        String codigo = repo.siguienteCodigo(org);
        UUID id;
        try {
            id = repo.insertar(org, codigo, req.titulo().strip(), req.amenaza().strip(), req.vulnerabilidad().strip(), req.consecuencia().strip(), req.categoriaId(), modelo[0], req.probabilidad(),
                    req.impacto(), c.valor(), c.nivel(), Boolean.TRUE.equals(req.sugeridoPorNexo()) ? "NEXO" : "MANUAL", req.justificacion() == null || req.justificacion().isBlank() ? null : req.justificacion().strip(), actor.usuarioId());
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "RIESGO_INVALIDO", "No se pudo registrar el riesgo (codigo repetido, categoria ajena o datos incoherentes).");
        }
        auditoria.registrarAtomico(org, actor.usuarioId(), "RIESGO_REGISTRADO", "riesgo_registro", id, "NIVEL:" + c.nivel() + ",P:" + req.probabilidad() + ",I:" + req.impacto());
        return existente(org, id);
    }

    @Transactional(readOnly = true)
    public PaginaResponse<RiesgoResponse> listar(UsuarioAutenticado actor, String estado, Integer pagina, Integer tamano) {
        exigirDisponible();
        if (estado != null && !Set.of("PROPUESTO", "APROBADO", "RECHAZADO", "OBSOLETO").contains(estado)) throw new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO", "Estado no valido.");
        int t = tamano == null ? 7 : Math.min(50, Math.max(1, tamano));
        int p = pagina == null ? 0 : Math.max(0, Math.min(pagina, 100_000));
        UUID org = actor.organizacionId();
        return new PaginaResponse<>(repo.pagina(org, estado, t, (long) p * t), p, t, repo.contar(org, estado));
    }

    @Transactional(readOnly = true)
    public DetalleResponse detalle(UsuarioAutenticado actor, UUID id) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        return new DetalleResponse(existente(org, id), repo.controles(org, id), repo.incidentes(org, id));
    }

    @Transactional
    public RiesgoResponse decidir(UsuarioAutenticado actor, UUID id, boolean aprobar, String motivo) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        RiesgoResponse r = existente(org, id);
        if (!"PROPUESTO".equals(r.estado())) throw new ApiException(HttpStatus.CONFLICT, "ESTADO_NO_PERMITIDO", "Solo un riesgo PROPUESTO puede aprobarse o rechazarse.");
        if (aprobar && r.creadoPor().equals(actor.usuarioId())) {
            throw new ApiException(HttpStatus.CONFLICT, "MISMO_USUARIO", "Quien propuso el riesgo no puede aprobarlo: debe hacerlo otra persona autorizada.");
        }
        if (repo.decidir(org, id, aprobar ? "APROBADO" : "RECHAZADO", actor.usuarioId()) != 1) throw new ApiException(HttpStatus.CONFLICT, "ESTADO_NO_PERMITIDO", "El riesgo cambio de estado.");
        // el motivo es texto libre acotado (500): va por registrarDetalle (JSON serializado), no por registrarAtomico, que solo admite literales internos y rechaza vacio o acentos (causa del 500 hallado en el E2E de navegador)
        var detalle = new java.util.LinkedHashMap<String, String>();
        if (motivo != null && !motivo.isBlank()) detalle.put("motivo", motivo.strip());
        auditoria.registrarDetalle(org, actor.usuarioId(), aprobar ? "RIESGO_APROBADO" : "RIESGO_RECHAZADO", "riesgo_registro", id, detalle);
        return existente(org, id);
    }

    @Transactional
    public RiesgoResponse fijarValoracion(UsuarioAutenticado actor, UUID id, boolean residual, ValorRequest req) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        perfiles.exigirFinalizado(org); // valoraciones residual y objetivo nuevas tambien exigen el cuestionario organizacional finalizado
        repo.bloquearRiesgo(org, id); // evita fijar un residual mientras otro cambio retira la verificacion de su ultimo control
        RiesgoResponse r = existente(org, id);
        if (!"APROBADO".equals(r.estado())) throw new ApiException(HttpStatus.CONFLICT, "RIESGO_NO_APROBADO", "El riesgo residual y el objetivo solo se fijan en un riesgo APROBADO.");
        if (residual && r.controlesVerificados() < 1) {
            throw new ApiException(HttpStatus.CONFLICT, "RESIDUAL_SIN_CONTROL_VERIFICADO", "El riesgo residual exige al menos un control VERIFICADO con evidencia: un control recomendado o implementado no reduce el riesgo.");
        }
        CeldaResponse c = celda(org, null, req.probabilidad(), req.impacto());
        if (c.valor() > r.inherente().valor()) {
            throw new ApiException(HttpStatus.CONFLICT, residual ? "RESIDUAL_MAYOR_QUE_INHERENTE" : "OBJETIVO_MAYOR_QUE_INHERENTE", "La valoracion no puede superar al riesgo inherente (" + r.inherente().valor() + ").");
        }
        try {
            if ((residual ? repo.fijarResidual(org, id, req.probabilidad(), req.impacto(), c.valor(), c.nivel(), actor.usuarioId())
                    : repo.fijarObjetivo(org, id, req.probabilidad(), req.impacto(), c.valor(), c.nivel(), actor.usuarioId())) != 1) throw ApiException.noEncontrado("Riesgo");
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, residual ? "RESIDUAL_SIN_CONTROL_VERIFICADO" : "OBJETIVO_INVALIDO", "La base de datos rechazo la valoracion (control verificado o limite del riesgo inherente).");
        }
        auditoria.registrarAtomico(org, actor.usuarioId(), residual ? "RIESGO_RESIDUAL_FIJADO" : "RIESGO_OBJETIVO_FIJADO", "riesgo_registro", id, "NIVEL:" + c.nivel() + ",P:" + req.probabilidad() + ",I:" + req.impacto());
        return existente(org, id);
    }

    private void exigirAbierto(RiesgoResponse r) {
        if (!Set.of("PROPUESTO", "APROBADO").contains(r.estado())) throw new ApiException(HttpStatus.CONFLICT, "RIESGO_CERRADO", "El riesgo esta " + r.estado() + ": ya no admite controles.");
    }

    @Transactional
    public ControlResponse crearControl(UsuarioAutenticado actor, UUID riesgoId, ControlRequest req) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        exigirAbierto(existente(org, riesgoId));
        if (req.responsableId() != null && !repo.usuarioActivo(org, req.responsableId())) throw new ApiException(HttpStatus.BAD_REQUEST, "RESPONSABLE_INVALIDO", "El responsable no es una persona activa de la organizacion.");
        String estado = req.responsableId() != null && req.fechaObjetivo() != null ? "PLANIFICADO" : "RECOMENDADO";
        UUID id;
        try {
            id = repo.insertarControl(org, riesgoId, repo.siguienteCodigoControl(org, riesgoId), req.descripcion().strip(), req.tipo(), estado, req.responsableId(), req.fechaObjetivo(), actor.usuarioId());
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "CONTROL_INVALIDO", "No se pudo registrar el control.");
        }
        auditoria.registrarAtomico(org, actor.usuarioId(), "CONTROL_RIESGO_REGISTRADO", "control_riesgo", id, "ESTADO:" + estado);
        return repo.control(org, riesgoId, id).orElseThrow();
    }

    @Transactional
    public ControlResponse cambiarEstadoControl(UsuarioAutenticado actor, UUID riesgoId, UUID controlId, ControlEstadoRequest req) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        exigirAbierto(existente(org, riesgoId));
        repo.bloquearRiesgo(org, riesgoId); // serializa con fijarValoracion y con otros cambios de controles del mismo riesgo
        ControlResponse c = repo.control(org, riesgoId, controlId).orElseThrow(() -> ApiException.noEncontrado("Control"));
        String e = req.estado();
        UUID responsable = req.responsableId() != null ? req.responsableId() : c.responsableId();
        var fecha = req.fechaObjetivo() != null ? req.fechaObjetivo() : c.fechaObjetivo();
        UUID evidencia = req.evidenciaId() != null ? req.evidenciaId() : c.evidenciaId();
        if (req.responsableId() != null && !repo.usuarioActivo(org, req.responsableId())) throw new ApiException(HttpStatus.BAD_REQUEST, "RESPONSABLE_INVALIDO", "El responsable no es una persona activa de la organizacion.");
        if (req.evidenciaId() != null && !repo.evidenciaDelRiesgo(org, riesgoId, req.evidenciaId())) throw new ApiException(HttpStatus.BAD_REQUEST, "EVIDENCIA_INVALIDA", "La evidencia debe ser VIGENTE o RETENIDA y de un incidente vinculado a este riesgo.");
        if (Set.of("PLANIFICADO", "EN_CURSO", "IMPLEMENTADO", "VERIFICADO").contains(e) && (responsable == null || fecha == null)) {
            throw new ApiException(HttpStatus.CONFLICT, "PLAN_INCOMPLETO", "Un control planificado, en curso, implementado o verificado exige responsable y fecha objetivo.");
        }
        if (Set.of("IMPLEMENTADO", "VERIFICADO").contains(e) && evidencia == null) throw new ApiException(HttpStatus.CONFLICT, "EVIDENCIA_REQUERIDA", "Un control implementado o verificado exige una evidencia.");
        if ("VERIFICADO".equals(e)) {
            if (!"IMPLEMENTADO".equals(c.estado()) && !"VERIFICADO".equals(c.estado())) throw new ApiException(HttpStatus.CONFLICT, "CONTROL_NO_IMPLEMENTADO", "Solo un control IMPLEMENTADO puede verificarse.");
            if (actor.usuarioId().equals(responsable)) throw new ApiException(HttpStatus.CONFLICT, "SEPARACION_DE_FUNCIONES", "Quien es responsable del control no puede verificarlo: lo verifica otra persona.");
        }
        try {
            repo.actualizarControl(org, riesgoId, controlId, e, req.responsableId(), req.fechaObjetivo(), req.evidenciaId(), actor.usuarioId());
        } catch (DataIntegrityViolationException ex) {
            throw new ApiException(HttpStatus.CONFLICT, "CONTROL_INVALIDO", "La base de datos rechazo el cambio de estado del control.");
        }
        auditoria.registrarAtomico(org, actor.usuarioId(), "CONTROL_RIESGO_ESTADO", "control_riesgo", controlId, "DE:" + c.estado() + ",A:" + e);
        if ("VERIFICADO".equals(c.estado()) && !"VERIFICADO".equals(e)) {
            // el residual solo existe con un control verificado: si ya no queda ninguno, pierde su sustento y se retira (queda pendiente de reevaluacion; lo que valia queda en la auditoria)
            repo.invalidarResidualSinSustento(org, riesgoId, actor.usuarioId()).ifPresent(previo ->
                    auditoria.registrarDetalle(org, actor.usuarioId(), "RIESGO_RESIDUAL_INVALIDADO", "riesgo_registro", riesgoId, java.util.Map.of("previo", previo, "motivo", "CONTROL_SIN_VERIFICACION")));
        }
        return repo.control(org, riesgoId, controlId).orElseThrow();
    }

    @Transactional
    public List<UUID> vincularIncidente(UsuarioAutenticado actor, UUID riesgoId, UUID incidenteId) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        existente(org, riesgoId);
        if (!repo.incidenteExiste(org, incidenteId)) throw ApiException.noEncontrado("Incidente"); // un incidente de otra organizacion no existe para quien consulta
        if (repo.vincular(org, riesgoId, incidenteId, actor.usuarioId()) == 1) {
            auditoria.registrarAtomico(org, actor.usuarioId(), "RIESGO_INCIDENTE_VINCULADO", "riesgo_registro", riesgoId, "INCIDENTE:" + incidenteId);
        }
        return repo.incidentes(org, riesgoId);
    }

    @Transactional(readOnly = true)
    public List<ResponsableResponse> responsables(UsuarioAutenticado actor, String q) {
        exigirDisponible();
        return repo.responsables(actor.organizacionId(), q, 15).stream().map(r -> new ResponsableResponse(r.id(), r.nombre(), r.correo())).toList();
    }

    @Transactional(readOnly = true)
    public List<EvidenciaResponse> evidencias(UsuarioAutenticado actor, UUID riesgoId) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        existente(org, riesgoId);
        return repo.evidenciasDelRiesgo(org, riesgoId).stream().map(e -> new EvidenciaResponse(e.id(), e.nombre(), e.estado(), e.creadaAt(), e.incidenteId(), e.incidenteCodigo())).toList();
    }

    /** Informe consolidado de UN riesgo (solo lectura): reutiliza el detalle y agrega nombres, evidencias e historial de auditoria. */
    @Transactional(readOnly = true)
    public InformeResponse informe(UsuarioAutenticado actor, UUID riesgoId) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        RiesgoResponse r = existente(org, riesgoId);
        var controles = repo.controles(org, riesgoId).stream().map(c -> new ControlInforme(c, repo.nombreUsuario(org, c.responsableId()), repo.nombreUsuario(org, c.verificadoPor()),
                repo.nombreEvidencia(org, c.evidenciaId()))).toList();
        var incidentes = repo.incidentesDetalle(org, riesgoId).stream().map(i -> new IncidenteResumen(i.id(), i.codigo(), i.titulo(), i.estado())).toList();
        var evidencias = repo.evidenciasDelRiesgo(org, riesgoId).stream().map(e -> new EvidenciaResponse(e.id(), e.nombre(), e.estado(), e.creadaAt(), e.incidenteId(), e.incidenteCodigo())).toList();
        var historial = repo.historial(org, riesgoId).stream().map(e -> new EventoHistorial(e.at(), e.accion(), e.actor(), e.detalle())).toList();
        return new InformeResponse(r, repo.nombreUsuario(org, r.creadoPor()), repo.nombreUsuario(org, r.aprobadoPor()), incidentes, controles, evidencias, historial, java.time.Instant.now());
    }
}
