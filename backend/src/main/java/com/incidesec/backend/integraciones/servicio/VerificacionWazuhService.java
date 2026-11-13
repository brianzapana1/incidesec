package com.incidesec.backend.integraciones.servicio;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.integraciones.servicio.WazuhPullService.Inspeccion;
import com.incidesec.backend.integraciones.servicio.WazuhPullService.Paso;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Asistente "Integraciones > Wazuh > Conectar servidor", paso de vinculacion. 1) Inspeccion remota de solo lectura (fuera de
 * transaccion: no retiene conexiones de BD durante la red). 2) Si el Indexer autentico y devolvio su cluster_uuid, el servidor registra
 * la prueba en configuracion.verificacion (el cliente nunca puede escribir esa clave) bajo un bloqueo por instancia, y calcula la
 * vinculacion (VinculacionWazuh). Todo queda auditado con codigos cerrados.
 */
@Service
public class VerificacionWazuhService {

    public record AgenteVerificado(String id, String nombre, String sistemaOperativo, String estado, boolean incorporable) {
    }

    public record Resultado(List<Paso> pasos, String instancia, String versionIndexer, String versionManager, String modalidad,
            String vinculacion, List<AgenteVerificado> agentes, int agentesNoAutorizados) {
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final WazuhPullService wazuh;
    private final FuenteRepositorio fuentes;
    private final VinculacionWazuh vinculacion;
    private final AuditoriaService auditoria;
    private final TransactionTemplate tx;
    private final Clock reloj = Clock.systemUTC();

    public VerificacionWazuhService(WazuhPullService wazuh, FuenteRepositorio fuentes, VinculacionWazuh vinculacion, AuditoriaService auditoria,
            PlatformTransactionManager tm) {
        this.wazuh = wazuh;
        this.fuentes = fuentes;
        this.vinculacion = vinculacion;
        this.auditoria = auditoria;
        this.tx = new TransactionTemplate(tm);
    }

    public Resultado verificar(UsuarioAutenticado actor, UUID fuenteId) {
        Inspeccion i = wazuh.inspeccionar(actor, fuenteId);
        UUID org = actor.organizacionId();
        Fila f = tx.execute(s -> registrar(actor, fuenteId, i));
        String estado = vinculacion.estado(org, f);
        // Solo se muestran los agentes que ESTA organizacion puede incorporar: con la credencial de un Wazuh compartido se verian los
        // equipos de otras empresas (auditoria A-2). Del resto, solo el numero.
        List<AgenteVerificado> agentes = i.agentes().stream().filter(a -> vinculacion.autorizado(org, f, a.id()))
                .map(a -> new AgenteVerificado(a.id(), a.nombre(), a.sistemaOperativo(), a.estado(), true)).toList();
        // CONFLICTO revelaria que otra organizacion usa la misma instancia (auditoria M-2): hacia el cliente se informa como pendiente de
        // confirmacion del operador; la auditoria conserva el estado real.
        String visible = estado.equals("CONFLICTO") ? "DEDICADA_SIN_CONFIRMAR" : estado;
        return new Resultado(i.pasos(), i.instancia(), i.versionIndexer(), i.versionManager(), VinculacionWazuh.modalidad(f.configuracion()), visible,
                agentes, i.agentes().size() - agentes.size());
    }

    private Fila registrar(UsuarioAutenticado actor, UUID fuenteId, Inspeccion i) {
        UUID org = actor.organizacionId();
        // Orden de bloqueo: instancia (advisory) y despues la fila, el mismo que solicitar/aprobar (identidad, instancia y luego la FK a
        // la fuente): sin ciclo de espera.
        if (i.instancia() != null) fuentes.bloquearInstancia(i.instancia());
        Fila f = fuentes.bloquear(org, fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        String inst = AsignacionesWazuh.instancia(f.endpointPublico());
        // El endpoint pudo cambiar durante la inspeccion: solo se registra la prueba de la instancia que se inspecciono. Sin permiso de
        // lectura de alertas no hay prueba util (auditoria M-1).
        boolean lectura = i.pasos().stream().anyMatch(p -> p.paso().equals("INDEXER_LECTURA") && p.estado().equals("OK"));
        boolean probada = i.clusterUuid() != null && lectura && inst != null && inst.equals(i.instancia());
        if (probada) {
            ObjectNode cfg = (ObjectNode) VinculacionWazuh.leer(f.configuracion());
            ObjectNode v = cfg.putObject("verificacion");
            v.put("instancia", inst);
            v.put("clusterUuid", i.clusterUuid());
            if (i.versionIndexer() != null) v.put("versionIndexer", i.versionIndexer());
            if (i.versionManager() != null) v.put("versionManager", i.versionManager());
            v.put("modalidad", VinculacionWazuh.modalidad(f.configuracion()));
            v.put("verificadaAt", Instant.now(reloj).toString());
            v.put("verificadaPor", actor.usuarioId().toString());
            fuentes.fijarConfiguracion(org, fuenteId, JSON.writeValueAsString(cfg));
            f = fuentes.porId(org, fuenteId).orElseThrow();
        }
        // El motivo de auditoria solo admite [A-Za-z0-9_,:. -]{1,300}: se registran los pasos no OK como PASO.ESTADO.CODIGO.
        String noOk = i.pasos().stream().filter(p -> !p.estado().equals("OK"))
                .map(p -> p.paso() + "." + p.estado() + (p.codigo() == null ? "" : "." + p.codigo())).collect(Collectors.joining(" "));
        String motivo = (probada ? "PRUEBA_REGISTRADA" : "SIN_PRUEBA") + ",VINCULACION:" + vinculacion.estado(org, f) + ",AGENTES_VISIBLES:"
                + i.agentes().size() + ",NO_OK:" + (noOk.isEmpty() ? "NINGUNO" : noOk);
        auditoria.registrarAtomico(org, actor.usuarioId(), "WAZUH_VERIFICACION", "fuente_integracion", fuenteId,
                motivo.length() > 300 ? motivo.substring(0, 300) : motivo);
        return f;
    }
}
