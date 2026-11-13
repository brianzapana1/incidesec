package com.incidesec.backend.plataforma.servicio;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Dedicada;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.integraciones.servicio.AsignacionesWazuh;
import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio;
import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio.Admin;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Confirmacion de propiedad de instalaciones Wazuh DEDICADAS por el SUPERADMIN (6A, 2026-11-13): reemplaza, con V6, la edicion de
 * INCIDESEC_WAZUH_ASIGNACIONES "=*" por cada empresa. El SUPERADMIN solo ve metadatos tecnicos de la fuente (organizacion, instancia,
 * cluster_uuid y fecha de verificacion): nunca incidentes, senales, credenciales ni secretos.
 * Reglas: se confirma exactamente la instancia y el cluster_uuid que el SUPERADMIN vio (si la prueba cambio, 409); ninguna otra organizacion
 * puede haber demostrado acceso a esa instancia ni tenerla confirmada (no hay transferencias silenciosas: primero se retira la otra).
 * Todo queda en eventos_plataforma.
 */
public class PlataformaWazuhService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final FuenteRepositorio fuentes;
    private final PlataformaRepositorio repo;
    private final TransactionTemplate tx;

    public PlataformaWazuhService(FuenteRepositorio fuentes, PlataformaRepositorio repo, TransactionTemplate tx) {
        this.fuentes = fuentes;
        this.repo = repo;
        this.tx = tx;
    }

    public List<Dedicada> dedicadas() {
        return fuentes.dedicadasVerificadas(200);
    }

    public void confirmar(Admin actor, UUID fuenteId, String instancia, String clusterUuid) {
        tx.executeWithoutResult(s -> {
            if (instancia == null || clusterUuid == null) throw new ApiException(HttpStatus.BAD_REQUEST, "PARAMETRO_INVALIDO", "Falta la instancia o el cluster.");
            fuentes.bloquearInstancia(instancia); // advisory de instancia y despues la fila (verificar: igual; aprobar: identidad e instancia, sin fila)
            Map.Entry<UUID, Fila> e = fuentes.bloquearGlobal(fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
            UUID org = e.getKey();
            Fila f = e.getValue();
            ObjectNode cfg = cfg(f);
            JsonNode v = cfg.path("verificacion");
            if (!f.tipo().equals("WAZUH") || !"DEDICADA".equals(cfg.path("modalidad").asString("")) || !instancia.equals(v.path("instancia").asString(""))
                    || !clusterUuid.equals(v.path("clusterUuid").asString("")) || !instancia.equals(AsignacionesWazuh.instancia(f.endpointPublico()))) {
                throw new ApiException(HttpStatus.CONFLICT, "PRUEBA_CAMBIADA", "La fuente ya no tiene esa prueba de acceso vigente; actualice la lista.");
            }
            Set<UUID> otras = fuentes.organizacionesVerificadas(instancia, clusterUuid);
            otras.addAll(fuentes.organizacionesConfirmadas(instancia, clusterUuid));
            otras.remove(org);
            if (!otras.isEmpty()) {
                throw new ApiException(HttpStatus.CONFLICT, "INSTANCIA_COMPARTIDA",
                        "Otra organizacion demostro acceso a esta instalacion o la tiene confirmada: no se puede confirmar como dedicada.");
            }
            ObjectNode c = cfg.putObject("confirmacion");
            c.put("instancia", instancia);
            c.put("clusterUuid", clusterUuid);
            c.put("confirmadaPor", actor.id().toString());
            c.put("confirmadaAt", Instant.now().toString());
            fuentes.fijarConfiguracion(org, fuenteId, JSON.writeValueAsString(cfg));
            repo.evento(actor.id(), "WAZUH_DEDICADA_CONFIRMADA", org, detalle(fuenteId, instancia, clusterUuid));
        });
    }

    public void retirar(Admin actor, UUID fuenteId) {
        tx.executeWithoutResult(s -> {
            Map.Entry<UUID, Fila> e = fuentes.bloquearGlobal(fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
            ObjectNode cfg = cfg(e.getValue());
            JsonNode c = cfg.remove("confirmacion");
            if (c == null) throw ApiException.noEncontrado("Confirmacion");
            fuentes.fijarConfiguracion(e.getKey(), fuenteId, JSON.writeValueAsString(cfg));
            repo.evento(actor.id(), "WAZUH_DEDICADA_RETIRADA", e.getKey(), detalle(fuenteId, c.path("instancia").asString(""), c.path("clusterUuid").asString("")));
        });
    }

    /**
     * 6B: descarta la prueba de acceso de una fuente INACTIVA (por ejemplo, la organizacion ya no tiene credenciales de esa instancia). Es la
     * unica forma de que deje de contar: desactivar no la borra. Si la organizacion vuelve a demostrar acceso, la instancia vuelve a ser
     * compartida. Auditado en eventos_plataforma.
     */
    public void descartarAcceso(Admin actor, UUID fuenteId) {
        tx.executeWithoutResult(s -> {
            Map.Entry<UUID, Fila> e = fuentes.bloquearGlobal(fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
            if (e.getValue().activa()) throw new ApiException(HttpStatus.CONFLICT, "FUENTE_ACTIVA", "La organizacion debe desactivar la fuente antes.");
            ObjectNode cfg = cfg(e.getValue());
            JsonNode v = cfg.remove("verificacion");
            if (v == null) throw ApiException.noEncontrado("Prueba de acceso");
            fuentes.fijarConfiguracion(e.getKey(), fuenteId, JSON.writeValueAsString(cfg));
            repo.evento(actor.id(), "WAZUH_ACCESO_DESCARTADO", e.getKey(), detalle(fuenteId, v.path("instancia").asString(""), v.path("clusterUuid").asString("")));
        });
    }

    private static ObjectNode cfg(Fila f) {
        JsonNode n = JSON.readTree(f.configuracion() == null ? "{}" : f.configuracion());
        return n instanceof ObjectNode o ? o : JSON.createObjectNode();
    }

    private static String detalle(UUID fuente, String instancia, String cluster) {
        ObjectNode d = JSON.createObjectNode();
        d.put("fuenteId", fuente.toString());
        d.put("instancia", instancia);
        d.put("clusterUuid", cluster);
        return JSON.writeValueAsString(d);
    }
}
