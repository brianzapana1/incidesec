package com.incidesec.backend.evidencias.servicio;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.incidesec.backend.evidencias.entidad.Evidencia;
import com.incidesec.backend.evidencias.repositorio.EvidenciaRepository;
import com.incidesec.backend.evidencias.web.dto.EvidenciaDtos.EvidenciaResponse;
import com.incidesec.backend.incidentes.entidad.AccionSeguimiento;
import com.incidesec.backend.incidentes.entidad.Incidente;
import com.incidesec.backend.incidentes.repositorio.AccionSeguimientoRepository;
import com.incidesec.backend.incidentes.repositorio.IncidenteRepository;
import com.incidesec.backend.incidentes.servicio.EstadoIncidente;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Evidencias de un incidente. La organizacion SIEMPRE sale del principal; incidente o evidencia de otra organizacion (o de
 * otro incidente) se informa como inexistente (404). El archivo se guarda sin modificar (cadena de custodia) con su SHA-256, que
 * se vuelve a verificar al descargar. Cada alta y cada cambio de estado escribe una fila en acciones_seguimiento (historial
 * del incidente) y un evento de auditoria, en la misma transaccion que el cambio.
 */
@Service
public class EvidenciaService {

    private static final Logger log = LoggerFactory.getLogger(EvidenciaService.class);

    public record Archivo(byte[] bytes, String nombre, String sha256) {
    }

    private final EvidenciaRepository evidencias;
    private final IncidenteRepository incidentes;
    private final AccionSeguimientoRepository acciones;
    private final UsuarioRepository usuarios;
    private final AuditoriaService auditoria;
    private final EvidenciaAlmacen almacen;

    public EvidenciaService(EvidenciaRepository evidencias, IncidenteRepository incidentes, AccionSeguimientoRepository acciones,
            UsuarioRepository usuarios, AuditoriaService auditoria, EvidenciaAlmacen almacen) {
        this.evidencias = evidencias;
        this.incidentes = incidentes;
        this.acciones = acciones;
        this.usuarios = usuarios;
        this.auditoria = auditoria;
        this.almacen = almacen;
    }

    @Transactional
    public EvidenciaResponse registrar(UsuarioAutenticado actor, UUID incidenteId, byte[] datos, String nombreCliente) {
        UUID org = actor.organizacionId();
        Incidente inc = incidente(org, incidenteId);
        if (EstadoIncidente.de(inc.getEstado()).map(EstadoIncidente::esFinal).orElse(false)) {
            throw new ApiException(HttpStatus.CONFLICT, "INCIDENTE_CERRADO", "El incidente esta cerrado: reabralo para agregar evidencias.");
        }
        if (!almacen.configurado()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ALMACENAMIENTO_NO_CONFIGURADO",
                    "El almacenamiento de evidencias no esta configurado.");
        }
        String nombre = EvidenciaValidador.nombreSeguro(nombreCliente);
        EvidenciaValidador.Tipo tipo = EvidenciaValidador.analizar(datos, nombre);
        String ruta = almacen.guardar(org, incidenteId, datos);
        alTerminar(confirmada -> {
            if (!confirmada) almacen.borrar(org, incidenteId, ruta); // rollback: no dejar archivo huerfano
        });
        String sha = sha256(datos);
        Evidencia e = evidencias.saveAndFlush(new Evidencia(org, incidenteId, actor.usuarioId(), nombre, ruta, tipo.mime(), datos.length, sha));
        historial(actor, incidenteId, "EVIDENCIA_REGISTRADA", nombre + " (" + datos.length + " bytes, sha256 " + sha.substring(0, 12) + ")");
        auditoria.registrarAtomico(org, actor.usuarioId(), "EVIDENCIA_REGISTRADA", "evidencia", e.getId(),
                "incidente:" + incidenteId + ",bytes:" + datos.length);
        return respuesta(e, actor);
    }

    @Transactional(readOnly = true)
    public List<EvidenciaResponse> listar(UsuarioAutenticado actor, UUID incidenteId) {
        UUID org = actor.organizacionId();
        incidente(org, incidenteId);
        return evidencias.findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc(org, incidenteId).stream().map(e -> respuesta(e, actor)).toList();
    }

    @Transactional(readOnly = true)
    public EvidenciaResponse obtener(UsuarioAutenticado actor, UUID incidenteId, UUID id) {
        return respuesta(evidencia(actor.organizacionId(), incidenteId, id), actor);
    }

    @Transactional(readOnly = true)
    public Archivo descargar(UsuarioAutenticado actor, UUID incidenteId, UUID id) {
        UUID org = actor.organizacionId();
        Evidencia e = evidencia(org, incidenteId, id);
        byte[] datos = almacen.leer(org, incidenteId, e.getRutaPrivada());
        if (datos == null) throw ApiException.noEncontrado("Archivo de la evidencia");
        if (!sha256(datos).equalsIgnoreCase(e.getSha256()) || datos.length != e.getTamanoBytes()) {
            log.error("EVIDENCIA_INTEGRIDAD_FALLIDA org={} evidencia={}", org, id);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "EVIDENCIA_NO_DISPONIBLE", "La evidencia no esta disponible.");
        }
        return new Archivo(datos, e.getNombreOriginal(), e.getSha256().toLowerCase());
    }

    @Transactional
    public EvidenciaResponse cambiarEstado(UsuarioAutenticado actor, UUID incidenteId, UUID id, String estado, Instant retencionHasta) {
        UUID org = actor.organizacionId();
        Evidencia e = evidencia(org, incidenteId, id);
        if (retencionHasta != null && !estado.equals("RETENIDA")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "La fecha de retencion solo aplica al estado RETENIDA.");
        }
        if (retencionHasta != null && !retencionHasta.isAfter(Instant.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "La fecha de retencion debe ser futura.");
        }
        Instant nueva = estado.equals("RETENIDA") ? retencionHasta : null;
        if (e.getEstado().equals(estado) && Objects.equals(e.getRetencionHasta(), nueva)) return respuesta(e, actor);
        String anterior = e.getEstado();
        e.setEstado(estado);
        e.setRetencionHasta(nueva);
        evidencias.saveAndFlush(e);
        historial(actor, incidenteId, "EVIDENCIA_ESTADO", e.getNombreOriginal() + ": " + anterior + " -> " + estado);
        auditoria.registrarAtomico(org, actor.usuarioId(), "EVIDENCIA_ESTADO_CAMBIADO", "evidencia", id, "DE:" + anterior + ",A:" + estado);
        return respuesta(e, actor);
    }

    private Incidente incidente(UUID org, UUID id) {
        return incidentes.findByIdAndOrganizacionIdAndDeletedAtIsNull(id, org).orElseThrow(() -> ApiException.noEncontrado("Incidente"));
    }

    private Evidencia evidencia(UUID org, UUID incidenteId, UUID id) {
        incidente(org, incidenteId);
        return evidencias.findByIdAndOrganizacionIdAndIncidenteId(id, org, incidenteId).orElseThrow(() -> ApiException.noEncontrado("Evidencia"));
    }

    private void historial(UsuarioAutenticado actor, UUID incidenteId, String accion, String detalle) {
        acciones.save(new AccionSeguimiento(actor.organizacionId(), incidenteId, actor.usuarioId(), accion, detalle, null, null));
    }

    private EvidenciaResponse respuesta(Evidencia e, UsuarioAutenticado actor) {
        String nombre = usuarios.findById(e.getSubidaPor()).filter(u -> u.getOrganizacionId().equals(actor.organizacionId()))
                .map(u -> u.getNombre()).orElse(null);
        return new EvidenciaResponse(e.getId(), e.getIncidenteId(), e.getNombreOriginal(), e.getMime(), e.getTamanoBytes(),
                e.getSha256().toLowerCase(), e.getEstado(), e.getSubidaPor(), nombre, e.getCreadaAt(), e.getRetencionHasta());
    }

    static String sha256(byte[] datos) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void alTerminar(java.util.function.Consumer<Boolean> accion) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int estado) {
                accion.accept(estado == STATUS_COMMITTED);
            }
        });
    }
}
