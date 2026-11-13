package com.incidesec.backend.integraciones.servicio;

import java.util.Set;
import java.util.UUID;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Quien puede incorporar agentes de una instancia Wazuh (A1 ampliado, D-WZ-11). Dos modalidades, elegidas en la configuracion de la fuente:
 *
 * - COMPARTIDA (por defecto): instalacion administrada por un operador confiable para varias organizaciones. Cada agente debe estar
 *   asignado por el operador (AsignacionesWazuh). Es el comportamiento de A1.
 * - DEDICADA: instalacion propia de la organizacion. Sus agentes se incorporan sin asignacion POR AGENTE solo si se cumplen TRES cosas:
 *   1) la organizacion la declaro DEDICADA (configuracion.modalidad);
 *   2) la fuente supero la verificacion de solo lectura: credencial valida, permiso de lectura de alertas y cluster_uuid del Indexer de
 *      ESA instancia, registrados por el servidor en configuracion.verificacion;
 *   3) el operador de la plataforma CONFIRMO la instancia como dedicada a esa organizacion: desde la interfaz del SUPERADMIN (V6,
 *      configuracion.confirmacion + eventos_plataforma) o, sin V6, con AsignacionesWazuh "org@host:puerto=*".
 *   Y ninguna otra organizacion demostro acceso a la misma instancia (mismo host:puerto o cluster_uuid) ni tiene agentes de ella asignados.
 *
 * Por que hace falta la confirmacion (auditoria 2026-11-13, A-1 y A-3): poseer una credencial valida NO prueba la propiedad. Una credencial
 * de un Wazuh compartido ve todos sus agentes, y un proxy propio puede reescribir host y cluster_uuid. La verificacion prueba el acceso; la
 * propiedad la decide el operador. Si dos organizaciones demuestran acceso, la instancia ES compartida: CONFLICTO, falla cerrada.
 */
public class VinculacionWazuh {

    public static final String COMPARTIDA = "COMPARTIDA";
    public static final String DEDICADA = "DEDICADA";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final FuenteRepositorio fuentes;
    private final AsignacionesWazuh asignaciones;

    public VinculacionWazuh(FuenteRepositorio fuentes, AsignacionesWazuh asignaciones) {
        this.fuentes = fuentes;
        this.asignaciones = asignaciones;
    }

    public static String modalidad(String configuracion) {
        return DEDICADA.equals(leer(configuracion).path("modalidad").asString("")) ? DEDICADA : COMPARTIDA;
    }

    /** SIN_ENDPOINT, COMPARTIDA, DEDICADA_SIN_VERIFICAR, CONFLICTO, DEDICADA_SIN_CONFIRMAR o DEDICADA_VERIFICADA. */
    public String estado(UUID org, Fila f) {
        String inst = AsignacionesWazuh.instancia(f.endpointPublico());
        if (inst == null) return "SIN_ENDPOINT";
        if (!DEDICADA.equals(modalidad(f.configuracion()))) return COMPARTIDA;
        JsonNode v = leer(f.configuracion()).path("verificacion");
        String cluster = v.path("clusterUuid").asString(null);
        if (!inst.equals(v.path("instancia").asString("")) || cluster == null) return "DEDICADA_SIN_VERIFICAR";
        Set<UUID> conAcceso = fuentes.organizacionesVerificadas(inst, cluster);
        if (asignaciones.asignadaAOtra(org, inst) || conAcceso.stream().anyMatch(o -> !o.equals(org))) return "CONFLICTO";
        return asignaciones.dedicada(org, inst) || confirmada(f, inst, cluster) ? "DEDICADA_VERIFICADA" : "DEDICADA_SIN_CONFIRMAR";
    }

    /**
     * Confirmacion de propiedad escrita por el SUPERADMIN (configuracion.confirmacion, nunca por el cliente): vale solo para la misma
     * instancia y el mismo cluster_uuid de la prueba vigente. Si la instalacion cambia (otro endpoint o cluster), hay que confirmar de nuevo.
     */
    static boolean confirmada(Fila f, String instancia, String cluster) {
        JsonNode c = leer(f.configuracion()).path("confirmacion");
        return instancia.equals(c.path("instancia").asString("")) && cluster.equals(c.path("clusterUuid").asString(""));
    }

    public boolean autorizado(UUID org, Fila f, String agenteId) {
        String inst = AsignacionesWazuh.instancia(f.endpointPublico());
        return asignaciones.asignado(org, inst, agenteId) || (agenteId != null && "DEDICADA_VERIFICADA".equals(estado(org, f)));
    }

    /** Subconjunto de ids que esta organizacion puede importar desde esta fuente. */
    public Set<String> autorizados(UUID org, Fila f, Set<String> ids) {
        if (!ids.isEmpty() && "DEDICADA_VERIFICADA".equals(estado(org, f))) return new java.util.TreeSet<>(ids);
        return asignaciones.asignados(org, AsignacionesWazuh.instancia(f.endpointPublico()), ids);
    }

    static JsonNode leer(String json) {
        try {
            JsonNode n = JSON.readTree(json == null ? "{}" : json);
            return n.isObject() ? n : JSON.createObjectNode();
        } catch (RuntimeException e) {
            return JSON.createObjectNode();
        }
    }
}
