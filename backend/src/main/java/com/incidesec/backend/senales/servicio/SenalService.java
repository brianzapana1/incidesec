package com.incidesec.backend.senales.servicio;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.incidentes.servicio.EstadoIncidente;
import com.incidesec.backend.senales.repositorio.SenalRepositorio;
import com.incidesec.backend.senales.repositorio.SenalRepositorio.Cabecera;
import com.incidesec.backend.senales.repositorio.SenalRepositorio.Filtro;
import com.incidesec.backend.senales.web.dto.SenalDtos.Asociacion;
import com.incidesec.backend.senales.web.dto.SenalDtos.SenalDeIncidente;
import com.incidesec.backend.senales.web.dto.SenalDtos.SenalDetalle;
import com.incidesec.backend.senales.web.dto.SenalDtos.SenalResumen;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bandeja de senales (C5). Una senal es un hecho tecnico recibido de una fuente: NO es un incidente y nunca se convierte en uno
 * automaticamente. La asociacion con un incidente es una accion humana, con motivo, que queda en incidente_senal y en auditoria.
 * La organizacion sale siempre del principal; una senal o un incidente ajeno es 404 (mismo que inexistente).
 *
 * Estados: PENDIENTE -> REVISADA | DESCARTADA | FALSO_POSITIVO; REVISADA -> DESCARTADA | FALSO_POSITIVO; DESCARTADA y FALSO_POSITIVO
 * solo se reabren (-> PENDIENTE, con motivo); ASOCIADA lo fija la asociacion y no se descarta mientras siga asociada. Actor, fecha y
 * motivo de cada cambio quedan en eventos_auditoria (append-only), sin columnas nuevas en el esquema.
 */
@Service
public class SenalService {

    static final int TAMANO_MAXIMO = 100;
    public static final Set<String> TIPOS = Set.of("CORREO", "WAZUH", "MANUAL", "API");
    public static final Set<String> ESTADOS = Set.of("PENDIENTE", "REVISADA", "DESCARTADA", "FALSO_POSITIVO", "ASOCIADA");
    private static final String ENTIDAD = "senal";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final SenalRepositorio repo;
    private final AuditoriaService auditoria;

    public SenalService(SenalRepositorio repo, AuditoriaService auditoria) {
        this.repo = repo;
        this.auditoria = auditoria;
    }

    private static ApiException filtroInvalido(String mensaje) {
        return new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO", mensaje);
    }

    private static int[] pagina(Integer pagina, Integer tamano) {
        int pag = pagina == null ? 0 : pagina;
        int tam = tamano == null ? 20 : tamano;
        if (pag < 0 || pag > 1000 || tam < 1 || tam > TAMANO_MAXIMO) throw filtroInvalido("Pagina o tamano fuera de rango (tamano maximo " + TAMANO_MAXIMO + ").");
        return new int[] {pag, tam};
    }

    /** Escapa los comodines de LIKE para que el texto buscado se compare literalmente. */
    static String escaparLike(String t) {
        return t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    @Transactional
    public PaginaResponse<SenalResumen> listar(UsuarioAutenticado actor, String fuenteTipo, String fuenteClave, String estado, Instant desde,
            Instant hasta, Integer severidadMin, Integer severidadMax, String q, Integer pagina, Integer tamano, boolean verContenido, String relevancia, String motivo, String sospecha) {
        String tipo = fuenteTipo == null || fuenteTipo.isBlank() ? null : fuenteTipo.trim().toUpperCase(java.util.Locale.ROOT);
        if (tipo != null && !TIPOS.contains(tipo)) throw filtroInvalido("Tipo de fuente no valido.");
        String est = estado == null || estado.isBlank() ? null : estado.trim().toUpperCase(java.util.Locale.ROOT);
        if (est != null && !ESTADOS.contains(est)) throw filtroInvalido("Estado no valido.");
        String clave = fuenteClave == null || fuenteClave.isBlank() ? null : fuenteClave.trim();
        if (clave != null && clave.length() > 100) throw filtroInvalido("Clave de fuente demasiado larga.");
        if (desde != null && hasta != null && desde.isAfter(hasta)) throw filtroInvalido("El rango de fechas es incoherente.");
        if ((severidadMin != null && (severidadMin < 0 || severidadMin > 100)) || (severidadMax != null && (severidadMax < 0 || severidadMax > 100))
                || (severidadMin != null && severidadMax != null && severidadMin > severidadMax)) {
            throw filtroInvalido("La severidad tecnica debe estar entre 0 y 100 y el rango ser coherente.");
        }
        String texto = q == null || q.isBlank() ? null : q.strip();
        if (texto != null && (texto.length() > 100 || texto.chars().anyMatch(Character::isISOControl))) throw filtroInvalido("Texto de busqueda invalido (maximo 100 caracteres).");
        int[] pt = pagina(pagina, tamano);
        String rel = relevancia == null || relevancia.isBlank() ? "RELEVANTES" : relevancia.trim().toUpperCase(java.util.Locale.ROOT);
        if (!Set.of("RELEVANTES", "TODAS").contains(rel)) throw filtroInvalido("Relevancia no valida (RELEVANTES o TODAS).");
        // el trafico rutinario es trazabilidad tecnica restringida: solo con SENALES_LEER_CONTENIDO (minimizacion de datos, backend; no es un filtro de la interfaz)
        if (rel.equals("TODAS") && !verContenido) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Ver las senales rutinarias exige el permiso de lectura de contenido.");
        // Ver contenido NO es una licencia general: consultar el trafico rutinario exige declarar la finalidad operativa y queda auditado (quien, cuando, para que y con que filtros).
        String finalidad = motivo == null ? "" : motivo.strip();
        if (rel.equals("TODAS") && (finalidad.length() < 10 || finalidad.length() > 300 || finalidad.chars().anyMatch(Character::isISOControl))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MOTIVO_REQUERIDO", "Indique la finalidad operativa (10 a 300 caracteres) para consultar el trafico rutinario.");
        }
        String sosp = sospecha == null || sospecha.isBlank() ? null : sospecha.trim().toUpperCase(java.util.Locale.ROOT);
        if (sosp != null && !Set.of("INFORMATIVA", "SOSPECHOSA", "ALTA").contains(sosp)) throw filtroInvalido("Nivel de sospecha no valido (INFORMATIVA, SOSPECHOSA o ALTA).");
        Filtro f = new Filtro(tipo, clave, est, desde, hasta, severidadMin, severidadMax, texto == null ? null : escaparLike(texto), !verContenido, rel.equals("RELEVANTES"), sosp);
        UUID org = actor.organizacionId();
        long total = repo.contar(org, f);
        if (rel.equals("TODAS")) {
            Map<String, String> det = new java.util.LinkedHashMap<>();
            det.put("finalidad", finalidad);
            det.put("criterio", com.incidesec.backend.senales.repositorio.RelevanciaSql.VERSION);
            det.put("resultados", Long.toString(total));
            if (tipo != null) det.put("origen", tipo);
            if (est != null) det.put("estado", est);
            if (texto != null) det.put("busqueda", "si"); // el texto buscado no se copia a la auditoria
            auditoria.registrarDetalle(org, actor.usuarioId(), "SENALES_RUTINA_CONSULTADA", "organizacion", org, det);
        }
        return new PaginaResponse<>(repo.buscar(org, f, pt[0], pt[1]), pt[0], pt[1], total);
    }

    @Transactional
    public SenalDetalle detalle(UsuarioAutenticado actor, UUID id, boolean verIncidentes, boolean verContenido) {
        UUID org = actor.organizacionId();
        Cabecera c = repo.cabecera(org, id).orElseThrow(() -> ApiException.noEncontrado("Senal"));
        if (!repo.esRelevante(org, id)) { // rutinaria: sin contenido, el mismo 404 que una inexistente; con contenido, se permite y QUEDA AUDITADO
            if (!verContenido) throw ApiException.noEncontrado("Senal");
            auditoria.registrarDetalle(org, actor.usuarioId(), "SENAL_RUTINA_LEIDA", ENTIDAD, id, Map.of("criterio", com.incidesec.backend.senales.repositorio.RelevanciaSql.VERSION));
        }
        return new SenalDetalle(c.id(), c.fuenteTipo(), c.fuenteClave(), verContenido ? c.identificadorExterno() : null, c.titulo(), verContenido ? c.descripcion() : null, c.fechaEvento(), c.recibidaAt(),
                c.severidadTecnica(), c.estado(), c.hashOrigen(), verContenido ? json(c.payload()) : null, json(repo.extensionCorreo(org, id, verContenido)), json(repo.extensionWazuh(org, id, verContenido)),
                repo.adjuntos(org, id, verContenido), limitar(repo.asociaciones(org, id), verIncidentes), repo.historial(org, id));
    }

    /** Sin INCIDENTES_LEER la asociacion solo muestra el id del incidente, no su codigo, titulo ni estado. */
    private static java.util.List<Asociacion> limitar(java.util.List<Asociacion> l, boolean verIncidentes) {
        return verIncidentes ? l : l.stream().map(a -> new Asociacion(a.incidenteId(), null, null, null, a.vinculadaPor(), a.vinculadaAt(), a.motivo())).toList();
    }

    private static JsonNode json(String s) {
        return s == null ? null : JSON.readTree(s);
    }

    @Transactional(readOnly = true)
    public java.util.List<Asociacion> asociaciones(UsuarioAutenticado actor, UUID id, boolean verIncidentes) {
        UUID org = actor.organizacionId();
        repo.cabecera(org, id).orElseThrow(() -> ApiException.noEncontrado("Senal"));
        return limitar(repo.asociaciones(org, id), verIncidentes);
    }

    @Transactional(readOnly = true)
    public PaginaResponse<SenalDeIncidente> deIncidente(UsuarioAutenticado actor, UUID incidenteId, Integer pagina, Integer tamano) {
        UUID org = actor.organizacionId();
        int[] pt = pagina(pagina, tamano);
        // el incidente debe existir en la organizacion (sin bloqueo: solo lectura)
        if (!repo.existeIncidente(org, incidenteId)) throw ApiException.noEncontrado("Incidente");
        return new PaginaResponse<>(repo.deIncidente(org, incidenteId, pt[0], pt[1]), pt[0], pt[1], repo.contarDeIncidente(org, incidenteId));
    }

    @Transactional
    public SenalResumen revisar(UsuarioAutenticado actor, UUID id, String nota) {
        return transicion(actor, id, Set.of("PENDIENTE"), "REVISADA", "SENAL_REVISADA", nota);
    }

    @Transactional
    public SenalResumen descartar(UsuarioAutenticado actor, UUID id, String motivo) {
        return transicion(actor, id, Set.of("PENDIENTE", "REVISADA"), "DESCARTADA", "SENAL_DESCARTADA", motivo);
    }

    @Transactional
    public SenalResumen marcarFalsoPositivo(UsuarioAutenticado actor, UUID id, String motivo) {
        return transicion(actor, id, Set.of("PENDIENTE", "REVISADA"), "FALSO_POSITIVO", "SENAL_FALSO_POSITIVO", motivo);
    }

    @Transactional
    public SenalResumen reabrir(UsuarioAutenticado actor, UUID id, String motivo) {
        return transicion(actor, id, Set.of("DESCARTADA", "FALSO_POSITIVO"), "PENDIENTE", "SENAL_REABIERTA", motivo);
    }

    private SenalResumen transicion(UsuarioAutenticado actor, UUID id, Set<String> desde, String destino, String accion, String motivo) {
        UUID org = actor.organizacionId();
        var fila = repo.bloquear(org, id).orElseThrow(() -> ApiException.noEncontrado("Senal"));
        if (fila.estado().equals("ASOCIADA")) {
            throw new ApiException(HttpStatus.CONFLICT, "SENAL_ASOCIADA", "La senal esta asociada a un incidente y no cambia de estado por esta via.");
        }
        if (!desde.contains(fila.estado())) {
            throw new ApiException(HttpStatus.CONFLICT, "ESTADO_INVALIDO", "La senal no admite esa transicion desde su estado actual.");
        }
        String m = motivo == null || motivo.isBlank() ? null : motivo.strip();
        repo.cambiarEstado(org, id, destino);
        auditoria.registrarDetalle(org, actor.usuarioId(), accion, ENTIDAD, id, m == null ? Map.of("estado", destino) : Map.of("estado", destino, "motivo", m));
        return repo.resumen(org, id).orElseThrow(); // solo cabecera: las mutaciones no devuelven contenido a quien no tiene SENALES_LEER
    }

    /**
     * Retira la asociacion de una senal con un incidente, con motivo. La fila de incidente_senal se elimina pero el historial se conserva
     * (eventos_auditoria es append-only: SENAL_DESASOCIADA en la senal y en el incidente). Si no quedan asociaciones la senal vuelve a PENDIENTE (requiere nueva revision humana; el cambio queda en el detalle de la auditoria).
     * No se desasocia de un incidente en estado final (no admite ediciones: reabralo antes).
     */
    @Transactional
    public SenalResumen desasociar(UsuarioAutenticado actor, UUID senalId, UUID incidenteId, String motivo) {
        UUID org = actor.organizacionId();
        repo.bloquear(org, senalId).orElseThrow(() -> ApiException.noEncontrado("Senal"));
        var inc = repo.incidente(org, incidenteId).orElseThrow(() -> ApiException.noEncontrado("Incidente"));
        if (EstadoIncidente.de(inc.estado()).map(EstadoIncidente::esFinal).orElse(true)) {
            throw new ApiException(HttpStatus.CONFLICT, "INCIDENTE_FINAL", "El incidente esta en un estado final: reabralo antes de modificar sus senales.");
        }
        if (!repo.desasociar(org, incidenteId, senalId)) throw ApiException.noEncontrado("Asociacion");
        boolean sinAsociaciones = repo.contarAsociaciones(org, senalId) == 0;
        if (sinAsociaciones) repo.cambiarEstado(org, senalId, "PENDIENTE");
        String m = motivo.strip();
        auditoria.registrarDetalle(org, actor.usuarioId(), "SENAL_DESASOCIADA", ENTIDAD, senalId,
                Map.of("incidenteId", incidenteId.toString(), "motivo", m, "estado", sinAsociaciones ? "PENDIENTE" : "ASOCIADA"));
        auditoria.registrarDetalle(org, actor.usuarioId(), "SENAL_DESASOCIADA", "incidente", incidenteId, Map.of("senalId", senalId.toString(), "motivo", m));
        return repo.resumen(org, senalId).orElseThrow();
    }

    /**
     * Asocia la senal a un incidente vigente de la misma organizacion. Requiere motivo. El incidente no puede estar en un estado final
     * (CERRADO o FALSO_POSITIVO: no admite ediciones). Una senal puede asociarse a varios incidentes; repetir la asociacion es un 409.
     * Una senal DESCARTADA o FALSO_POSITIVO no se asocia sin reabrirla antes.
     */
    @Transactional
    public SenalResumen asociar(UsuarioAutenticado actor, UUID senalId, UUID incidenteId, String motivo) {
        UUID org = actor.organizacionId();
        var fila = repo.bloquear(org, senalId).orElseThrow(() -> ApiException.noEncontrado("Senal"));
        var inc = repo.incidente(org, incidenteId).orElseThrow(() -> ApiException.noEncontrado("Incidente"));
        if (fila.estado().equals("DESCARTADA") || fila.estado().equals("FALSO_POSITIVO")) {
            throw new ApiException(HttpStatus.CONFLICT, "ESTADO_INVALIDO", "Una senal descartada o falso positivo debe reabrirse antes de asociarse.");
        }
        if (EstadoIncidente.de(inc.estado()).map(EstadoIncidente::esFinal).orElse(true)) {
            throw new ApiException(HttpStatus.CONFLICT, "INCIDENTE_FINAL", "El incidente esta en un estado final: reabralo antes de asociarle senales.");
        }
        String m = motivo.strip();
        if (!repo.asociar(org, incidenteId, senalId, actor.usuarioId(), m)) {
            throw new ApiException(HttpStatus.CONFLICT, "SENAL_YA_ASOCIADA", "La senal ya esta asociada a ese incidente.");
        }
        repo.cambiarEstado(org, senalId, "ASOCIADA");
        auditoria.registrarDetalle(org, actor.usuarioId(), "SENAL_ASOCIADA", ENTIDAD, senalId, Map.of("incidenteId", incidenteId.toString(), "motivo", m));
        auditoria.registrarDetalle(org, actor.usuarioId(), "SENAL_ASOCIADA", "incidente", incidenteId, Map.of("senalId", senalId.toString(), "motivo", m));
        return repo.resumen(org, senalId).orElseThrow();
    }
}
