package com.incidesec.backend.integraciones.servicio;

import java.net.URI;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Asignacion ADMINISTRATIVA de agentes Wazuh a organizaciones (A1, 2026-11-13). La decide el OPERADOR de la plataforma (variable
 * INCIDESEC_WAZUH_ASIGNACIONES), nunca un ADMIN de una organizacion: escribir el id de un agente ajeno no basta para apropiarselo.
 *
 * Identidad de un agente = (instancia Wazuh, id del agente). Instancia = host:puerto del Indexer al que apunta la fuente (minusculas,
 * sin punto final, 443 por defecto): dos instalaciones distintas pueden repetir "001" sin confundirse. Un mismo agente de una misma
 * instancia solo puede asignarse a UNA organizacion: si la configuracion lo contradice, el arranque falla.
 *
 * Formato: entradas separadas por coma "uuid-org@host:puerto=001|002". Vacio = ningun agente asignado (nada se aprueba ni se importa
 * desde fuentes con endpoint). "uuid-org@host:puerto=*" = el operador CONFIRMA que la instancia es DEDICADA a esa organizacion: no
 * admite agentes de esa instancia asignados a otra ni una segunda confirmacion (el arranque falla). Sustituye provisionalmente a la tabla de asignaciones del SUPERADMIN (V6, no autorizada).
 */
public final class AsignacionesWazuh {

    private static final String ID = "[A-Za-z0-9._-]{1,100}"; // mismo alfabeto que el CHECK de agentes_wazuh.wazuh_agent_id

    /** instancia + "#" + agente -> organizacion */
    private final Map<String, UUID> duenos = new HashMap<>();
    /** instancia -> organizacion que el operador confirmo como duena (instancia DEDICADA, ver VinculacionWazuh) */
    private final Map<String, UUID> dedicadas = new HashMap<>();

    public AsignacionesWazuh(String config) {
        if (config == null || config.isBlank()) return;
        for (String entrada : config.split(",")) {
            String e = entrada.strip();
            if (e.isEmpty()) continue;
            int arroba = e.indexOf('@'), igual = e.lastIndexOf('=');
            if (arroba <= 0 || igual <= arroba) throw invalida(e);
            UUID org;
            try {
                org = UUID.fromString(e.substring(0, arroba).strip());
            } catch (IllegalArgumentException x) {
                throw invalida(e);
            }
            String inst = instancia("https://" + e.substring(arroba + 1, igual).strip());
            if (inst == null) throw invalida(e);
            if (e.substring(igual + 1).strip().equals("*")) {
                UUID previa = dedicadas.putIfAbsent(inst, org);
                if (previa != null && !previa.equals(org)) {
                    throw new IllegalStateException("INCIDESEC_WAZUH_ASIGNACIONES: la instancia " + inst + " esta confirmada como dedicada a dos organizaciones");
                }
                continue;
            }
            for (String agente : e.substring(igual + 1).split("\\|")) {
                String a = agente.strip();
                if (!a.matches(ID)) throw invalida(e);
                UUID previo = duenos.putIfAbsent(inst + "#" + a, org);
                if (previo != null && !previo.equals(org)) {
                    throw new IllegalStateException("INCIDESEC_WAZUH_ASIGNACIONES: el agente " + a + " de " + inst + " esta asignado a dos organizaciones");
                }
            }
        }
        for (Map.Entry<String, UUID> d : dedicadas.entrySet()) {
            if (asignadaAOtra(d.getValue(), d.getKey())) {
                throw new IllegalStateException("INCIDESEC_WAZUH_ASIGNACIONES: la instancia " + d.getKey() + " es dedicada y tiene agentes asignados a otra organizacion");
            }
        }
    }

    /** true si el operador confirmo esa instancia como DEDICADA a esa organizacion (entrada "uuid-org@host:puerto=*"). */
    public boolean dedicada(UUID org, String instancia) {
        return instancia != null && org.equals(dedicadas.get(instancia));
    }

    private static IllegalStateException invalida(String e) {
        return new IllegalStateException("INCIDESEC_WAZUH_ASIGNACIONES: entrada invalida (se espera uuid-org@host:puerto=001|002): " + e);
    }

    /** host:puerto normalizado de una URL https; null si no se puede determinar. */
    public static String instancia(String url) {
        if (url == null) return null;
        try {
            URI u = URI.create(url.strip());
            if (u.getHost() == null) return null;
            String h = u.getHost().toLowerCase(Locale.ROOT);
            if (h.endsWith(".")) h = h.substring(0, h.length() - 1);
            return h + ":" + (u.getPort() == -1 ? 443 : u.getPort());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** true solo si el operador asigno ese agente de esa instancia a esa organizacion. */
    public boolean asignado(UUID org, String instancia, String agenteId) {
        return instancia != null && agenteId != null && org.equals(duenos.get(instancia + "#" + agenteId));
    }

    /** true si el operador asigno algun agente de esa instancia a OTRA organizacion (la instancia es compartida). */
    public boolean asignadaAOtra(UUID org, String instancia) {
        if (instancia == null) return false;
        String prefijo = instancia + "#";
        return duenos.entrySet().stream().anyMatch(e -> e.getKey().startsWith(prefijo) && !e.getValue().equals(org))
                || (dedicadas.containsKey(instancia) && !dedicadas.get(instancia).equals(org));
    }

    /** Filtra un conjunto de ids aprobados a los asignados (lo que no esta asignado no se consulta ni se importa). */
    public Set<String> asignados(UUID org, String instancia, Set<String> ids) {
        Set<String> r = new java.util.TreeSet<>();
        for (String id : ids) if (asignado(org, instancia, id)) r.add(id);
        return r;
    }
}
