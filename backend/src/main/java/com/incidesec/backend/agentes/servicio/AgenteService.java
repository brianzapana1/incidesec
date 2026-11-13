package com.incidesec.backend.agentes.servicio;

import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.agentes.repositorio.AgenteRepositorio;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.AgenteResponse;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.SolicitarRequest;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

/**
 * Agentes Wazuh por organizacion (V5, propuesta). La identidad confiable es (fuente, id tecnico del agente) con vinculacion APROBADA por
 * un usuario de la organizacion; nombre, hostname, IP o grupo son informativos. Un solo administrador puede aprobar (no hay doble control
 * obligatorio: queda como politica opcional futura) pero aprobar y revocar exigen reautenticacion y quedan auditados con responsable.
 * Si la tabla aun no existe (V5 sin aplicar) toda operacion responde 503 AGENTES_NO_DISPONIBLE: nunca un exito simulado.
 * Ciclo: SOLICITADO -> APROBADO | RECHAZADO; APROBADO -> REVOCADO. La organizacion sale siempre de la sesion; ajeno = 404.
 */
@Service
public class AgenteService {

    static final int TAMANO_MAXIMO = 100;
    private static final String ENTIDAD = "agente_wazuh";

    private final AgenteRepositorio repo;
    private final FuenteRepositorio fuentes;
    private final AuditoriaService auditoria;
    private final PoliticaAutenticacionService politicas;
    private final com.incidesec.backend.integraciones.servicio.VinculacionWazuh vinculacion;

    public AgenteService(AgenteRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria, PoliticaAutenticacionService politicas,
            com.incidesec.backend.integraciones.servicio.VinculacionWazuh vinculacion) {
        this.vinculacion = vinculacion;
        this.repo = repo;
        this.fuentes = fuentes;
        this.auditoria = auditoria;
        this.politicas = politicas;
    }

    /**
     * A1: solo se solicita o aprueba un agente que el OPERADOR asigno a esta organizacion en la instancia Wazuh de la fuente (o de una
     * instancia DEDICADA verificada de la organizacion, ver VinculacionWazuh), y una
     * misma identidad (instancia + agente) no queda vigente en dos fuentes. Sin endpoint no hay instancia: se permite registrar, pero el
     * sondeo no importara nada hasta que la asignacion coincida (la comprobacion definitiva esta en WazuhPullService). El error es
     * generico: no revela si el agente existe ni a quien esta asignado.
     */
    private void exigirAsignado(UsuarioAutenticado actor, UUID fuenteId, UUID agenteRegistro, String agenteId) {
        UUID org = actor.organizacionId();
        var f = fuentes.porId(org, fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        String inst = com.incidesec.backend.integraciones.servicio.AsignacionesWazuh.instancia(f.endpointPublico());
        if (inst == null) return;
        repo.bloquearIdentidad(inst, agenteId);
        fuentes.bloquearInstancia(inst); // una verificacion concurrente (que puede volver CONFLICTO la instancia) espera o se espera (auditoria M-5)
        boolean duplicado = repo.endpointsVigentes(org, agenteId, agenteRegistro).stream()
                .anyMatch(e -> inst.equals(com.incidesec.backend.integraciones.servicio.AsignacionesWazuh.instancia(e)));
        if (!vinculacion.autorizado(org, f, agenteId) || duplicado) {
            // transaccion propia: el rechazo queda auditado aunque la operacion se revierta
            auditoria.registrar(org, actor.usuarioId(), "AGENTE_NO_ASIGNADO_RECHAZADO", ENTIDAD, agenteRegistro, duplicado ? "DUPLICADO_EN_INSTANCIA" : "SIN_ASIGNACION");
            throw new ApiException(HttpStatus.CONFLICT, "AGENTE_NO_ASIGNADO",
                    "Ese agente no esta asignado a su organizacion en esta instancia de Wazuh. Solicite la asignacion al operador de la plataforma.");
        }
    }

    private void exigirDisponible() {
        if (!repo.disponible()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AGENTES_NO_DISPONIBLE", "La gestion de agentes Wazuh no esta disponible en este despliegue.");
        }
    }

    @Transactional(readOnly = true)
    public PaginaResponse<AgenteResponse> listar(UsuarioAutenticado actor, String estado, UUID fuenteId, Integer pagina, Integer tamano) {
        exigirDisponible();
        String est = estado == null || estado.isBlank() ? null : estado.trim().toUpperCase(java.util.Locale.ROOT);
        if (est != null && !java.util.Set.of("SOLICITADO", "APROBADO", "RECHAZADO", "REVOCADO").contains(est)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO", "Estado no valido.");
        }
        int pag = pagina == null ? 0 : pagina;
        int tam = tamano == null ? 20 : tamano;
        if (pag < 0 || pag > 1000 || tam < 1 || tam > TAMANO_MAXIMO) throw new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO", "Pagina o tamano fuera de rango.");
        UUID org = actor.organizacionId();
        return new PaginaResponse<>(repo.listar(org, est, fuenteId, pag, tam), pag, tam, repo.contar(org, est, fuenteId));
    }

    @Transactional(readOnly = true)
    public AgenteResponse obtener(UsuarioAutenticado actor, UUID id) {
        exigirDisponible();
        return repo.porId(actor.organizacionId(), id).orElseThrow(() -> ApiException.noEncontrado("Agente"));
    }

    @Transactional
    public AgenteResponse solicitar(UsuarioAutenticado actor, SolicitarRequest req) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        var fuente = fuentes.porId(org, req.fuenteId()).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (!"WAZUH".equals(fuente.tipo())) throw new ApiException(HttpStatus.BAD_REQUEST, "FUENTE_NO_WAZUH", "La fuente debe ser de tipo WAZUH.");
        if (req.activoId() != null && !repo.existeActivo(org, req.activoId())) throw ApiException.noEncontrado("Activo");
        String agenteId = req.wazuhAgentId() == null || req.wazuhAgentId().isBlank() ? null : req.wazuhAgentId().trim();
        if (agenteId != null) exigirAsignado(actor, fuente.id(), null, agenteId);
        UUID id;
        try {
            id = repo.insertar(org, fuente.id(), req.activoId(), agenteId, req.nombreEquipo().strip(), actor.usuarioId());
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "AGENTE_DUPLICADO", "Ya existe una solicitud o vinculacion vigente de ese agente en la fuente.");
        }
        auditoria.registrarDetalle(org, actor.usuarioId(), "AGENTE_SOLICITADO", ENTIDAD, id, Map.of("fuenteId", fuente.id().toString()));
        return repo.porId(org, id).orElseThrow();
    }

    /** Aprobar exige reautenticacion y un id tecnico de agente (el de la solicitud o el indicado ahora). Un solo administrador basta. */
    @Transactional
    public AgenteResponse aprobar(UsuarioAutenticado actor, UUID id, String passwordActual, String wazuhAgentId) {
        exigirDisponible();
        politicas.reautenticar(actor, passwordActual, "APROBAR_AGENTE_WAZUH");
        UUID org = actor.organizacionId();
        AgenteResponse a = repo.bloquear(org, id).orElseThrow(() -> ApiException.noEncontrado("Agente"));
        if (!"SOLICITADO".equals(a.estadoVinculacion())) throw new ApiException(HttpStatus.CONFLICT, "ESTADO_INVALIDO", "Solo se aprueba una solicitud pendiente.");
        String agenteId = wazuhAgentId != null && !wazuhAgentId.isBlank() ? wazuhAgentId.trim() : a.wazuhAgentId();
        if (agenteId == null) throw new ApiException(HttpStatus.CONFLICT, "AGENTE_SIN_ID", "Indique el id tecnico del agente para aprobar.");
        exigirAsignado(actor, a.fuenteId(), id, agenteId);
        try {
            repo.aprobar(org, id, agenteId, actor.usuarioId());
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "AGENTE_DUPLICADO", "Ya existe una solicitud o vinculacion vigente de ese agente en la fuente.");
        }
        auditoria.registrarDetalle(org, actor.usuarioId(), "AGENTE_APROBADO", ENTIDAD, id, Map.of("fuenteId", a.fuenteId().toString(), "wazuhAgentId", agenteId));
        return repo.porId(org, id).orElseThrow();
    }

    @Transactional
    public AgenteResponse rechazar(UsuarioAutenticado actor, UUID id, String motivo) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        AgenteResponse a = repo.bloquear(org, id).orElseThrow(() -> ApiException.noEncontrado("Agente"));
        if (!"SOLICITADO".equals(a.estadoVinculacion())) throw new ApiException(HttpStatus.CONFLICT, "ESTADO_INVALIDO", "Solo se rechaza una solicitud pendiente.");
        String m = motivo.strip();
        repo.rechazar(org, id, actor.usuarioId(), m);
        auditoria.registrarDetalle(org, actor.usuarioId(), "AGENTE_RECHAZADO", ENTIDAD, id, Map.of("motivo", m));
        return repo.porId(org, id).orElseThrow();
    }

    @Transactional
    public AgenteResponse revocar(UsuarioAutenticado actor, UUID id, String passwordActual, String motivo) {
        exigirDisponible();
        politicas.reautenticar(actor, passwordActual, "REVOCAR_AGENTE_WAZUH");
        UUID org = actor.organizacionId();
        AgenteResponse a = repo.bloquear(org, id).orElseThrow(() -> ApiException.noEncontrado("Agente"));
        if (!"APROBADO".equals(a.estadoVinculacion())) throw new ApiException(HttpStatus.CONFLICT, "ESTADO_INVALIDO", "Solo se revoca una vinculacion aprobada.");
        String m = motivo.strip();
        repo.revocar(org, id, actor.usuarioId(), m);
        auditoria.registrarDetalle(org, actor.usuarioId(), "AGENTE_REVOCADO", ENTIDAD, id, Map.of("motivo", m));
        return repo.porId(org, id).orElseThrow();
    }

    /** Asocia (o desasocia con null) un activo del inventario; no cambia la identidad del agente. No aplica a estados terminales. */
    @Transactional
    public AgenteResponse fijarActivo(UsuarioAutenticado actor, UUID id, UUID activoId) {
        exigirDisponible();
        UUID org = actor.organizacionId();
        AgenteResponse a = repo.bloquear(org, id).orElseThrow(() -> ApiException.noEncontrado("Agente"));
        if ("RECHAZADO".equals(a.estadoVinculacion()) || "REVOCADO".equals(a.estadoVinculacion())) {
            throw new ApiException(HttpStatus.CONFLICT, "ESTADO_INVALIDO", "Un agente rechazado o revocado no se modifica.");
        }
        if (activoId != null && !repo.existeActivo(org, activoId)) throw ApiException.noEncontrado("Activo");
        repo.fijarActivo(org, id, activoId);
        auditoria.registrarDetalle(org, actor.usuarioId(), "AGENTE_ACTIVO_ASOCIADO", ENTIDAD, id, Map.of("activoId", activoId == null ? "ninguno" : activoId.toString()));
        return repo.porId(org, id).orElseThrow();
    }
}
