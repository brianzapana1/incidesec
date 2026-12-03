package com.incidesec.backend.riesgos.servicio;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.riesgos.repositorio.RiesgoRepositorio;
import com.incidesec.backend.riesgos.repositorio.RiesgoRepositorio.ModeloFila;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.CeldaResponse;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.EvaluacionResponse;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.EvaluarRequest;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.IncidenteRiesgoResumen;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.MatrizResponse;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.ModeloResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

import tools.jackson.databind.json.JsonMapper;

/**
 * Evaluacion de riesgo (RF-07) y matriz 5x5 (RF-08). El NIVEL nunca se calcula en Java: sale de
 * matriz_riesgo_celdas del modelo vigente (versionado en PostgreSQL). Java solo calcula R = P x I y lo contrasta con la celda.
 * La organizacion sale siempre del principal; un incidente ajeno es 404. Las evaluaciones solo se insertan (append-only).
 */
@Service
public class RiesgoService {

    static final int TAMANO_MAXIMO = 100;
    static final int CELDAS_ESPERADAS = 25;
    /** Valores permitidos por el CHECK de la BD (no son umbrales). */
    static final Set<String> NIVELES = Set.of("BAJO", "MEDIO", "ALTO", "CRITICO");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RiesgoRepositorio repo;
    private final AuditoriaService auditoria;
    /** Precondicion: cuestionario organizacional finalizado. null = sin precondicion (solo pruebas unitarias de la logica de la matriz). */
    private final PerfilOrganizacionalService perfiles;

    @org.springframework.beans.factory.annotation.Autowired
    public RiesgoService(RiesgoRepositorio repo, AuditoriaService auditoria, PerfilOrganizacionalService perfiles) {
        this.repo = repo;
        this.auditoria = auditoria;
        this.perfiles = perfiles;
    }

    RiesgoService(RiesgoRepositorio repo, AuditoriaService auditoria) {
        this(repo, auditoria, null);
    }

    @Transactional(readOnly = true)
    public ModeloResponse modeloVigente(UsuarioAutenticado actor) {
        return aModelo(modeloVigenteDe(actor.organizacionId()));
    }

    /** Las 25 celdas del modelo vigente; un modelo con otro numero de celdas se rechaza (no se completa ni se inventa). */
    @Transactional(readOnly = true)
    public MatrizResponse matriz(UsuarioAutenticado actor) {
        ModeloFila m = modeloVigenteDe(actor.organizacionId());
        return new MatrizResponse(aModelo(m), celdasCompletas(m));
    }

    @Transactional
    public EvaluacionResponse evaluar(UsuarioAutenticado actor, UUID incidenteId, EvaluarRequest req) {
        UUID org = actor.organizacionId();
        String justificacion = req.justificacion().trim();
        if (justificacion.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDACION_FALLIDA", "La justificacion es obligatoria.");
        }
        if (!repo.bloquearIncidente(org, incidenteId)) throw ApiException.noEncontrado("Incidente");
        // precondicion en el servidor (no solo en la interfaz): sin cuestionario organizacional finalizado no se registra ninguna evaluacion nueva
        if (perfiles != null) perfiles.exigirFinalizado(org);
        Integer versionPerfil = perfiles == null ? null : perfiles.versionVigente(org);
        ModeloFila m = modeloVigenteDe(org);
        int p = req.probabilidad();
        int i = req.impacto();
        CeldaResponse celda = repo.celda(m.id(), p, i).orElseThrow(() -> modeloIncompleto());
        if (celda.valor() != p * i) { // la BD lo impide con CHECK; defensa ante datos corruptos
            throw new ApiException(HttpStatus.CONFLICT, "MODELO_INCOHERENTE", "La celda del modelo no cumple valor = P x I.");
        }
        UUID id = repo.insertar(org, incidenteId, m.id(), actor.usuarioId(), p, i, celda.valor(), celda.nivel(), justificacion);
        auditoria.registrarAtomico(org, actor.usuarioId(), "RIESGO_EVALUADO", "evaluacion_riesgo", id,
                "NIVEL:" + celda.nivel() + ",P:" + p + ",I:" + i + (versionPerfil == null ? "" : ",PERFIL:" + versionPerfil));
        return repo.porId(org, id).orElseThrow();
    }

    @Transactional(readOnly = true)
    public EvaluacionResponse vigente(UsuarioAutenticado actor, UUID incidenteId) {
        exigirIncidente(actor, incidenteId);
        return repo.vigenteDe(actor.organizacionId(), incidenteId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NO_EVALUADO", "El incidente aun no tiene evaluacion de riesgo."));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ) // lista y total desde la misma instantanea
    public PaginaResponse<EvaluacionResponse> historial(UsuarioAutenticado actor, UUID incidenteId, Integer pagina, Integer tamano) {
        exigirIncidente(actor, incidenteId);
        int[] pt = pagina(pagina, tamano);
        UUID org = actor.organizacionId();
        return new PaginaResponse<>(repo.historial(org, incidenteId, pt[1], (long) pt[0] * pt[1]), pt[0], pt[1],
                repo.contarHistorial(org, incidenteId));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PaginaResponse<IncidenteRiesgoResumen> porNivel(UsuarioAutenticado actor, String nivel, Integer pagina, Integer tamano) {
        if (nivel == null || !NIVELES.contains(nivel)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO", "Filtro invalido: nivel (BAJO, MEDIO, ALTO o CRITICO).");
        }
        int[] pt = pagina(pagina, tamano);
        UUID org = actor.organizacionId();
        return new PaginaResponse<>(repo.porNivel(org, nivel, pt[1], (long) pt[0] * pt[1]), pt[0], pt[1], repo.contarPorNivel(org, nivel));
    }

    private void exigirIncidente(UsuarioAutenticado actor, UUID id) {
        if (!repo.incidenteExiste(actor.organizacionId(), id)) throw ApiException.noEncontrado("Incidente");
    }

    private ModeloFila modeloVigenteDe(UUID org) {
        if (repo.contarModelosVigentes(org) > 1) {
            throw new ApiException(HttpStatus.CONFLICT, "MODELO_AMBIGUO", "La organizacion tiene mas de un modelo de riesgo vigente.");
        }
        return repo.modeloVigente(org).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "MODELO_NO_CONFIGURADO",
                "La organizacion no tiene un modelo de riesgo vigente."));
    }

    private List<CeldaResponse> celdasCompletas(ModeloFila m) {
        List<CeldaResponse> celdas = repo.celdas(m.id());
        if (celdas.size() != CELDAS_ESPERADAS) throw modeloIncompleto();
        return celdas;
    }

    private static ApiException modeloIncompleto() {
        return new ApiException(HttpStatus.CONFLICT, "MODELO_INCOMPLETO", "El modelo de riesgo vigente no define las 25 combinaciones.");
    }

    private static ModeloResponse aModelo(ModeloFila m) {
        return new ModeloResponse(m.id(), m.codigo(), m.version(), m.descripcion(), JSON.readTree(m.criteriosProbabilidad()),
                JSON.readTree(m.criteriosImpacto()), m.vigenteDesde());
    }

    private static int[] pagina(Integer pagina, Integer tamano) {
        int pag = pagina == null ? 0 : pagina;
        int tam = tamano == null ? 20 : tamano;
        if (pag < 0 || pag > 100_000 || tam < 1 || tam > TAMANO_MAXIMO) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO",
                    "Filtro invalido: pagina o tamano fuera de rango (tamano maximo " + TAMANO_MAXIMO + ").");
        }
        return new int[] { pag, tam };
    }
}
