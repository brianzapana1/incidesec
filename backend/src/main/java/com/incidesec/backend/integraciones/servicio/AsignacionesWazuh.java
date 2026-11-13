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
 * desde fuentes con endpoint). Sustituye provisionalmente a la tabla de asignaciones del SUPERADMIN (V6, no autorizada).
 */
public final class AsignacionesWazuh {

    private static final String ID = "[A-Za-z0-9._-]{1,100}"; // mismo alfabeto que el CHECK de agentes_wazuh.wazuh_agent_id

    /** instancia + "#" + agente -> organizacion */
    private final Map<String, UUID> duenos = new HashMap<>();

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
            for (String agente : e.substring(igual + 1).split("\\|")) {
                String a = agente.strip();
                if (!a.matches(ID)) throw invalida(e);
                UUID previo = duenos.putIfAbsent(inst + "#" + a, org);
                if (previo != null && !previo.equals(org)) {
                    throw new IllegalStateException("INCIDESEC_WAZUH_ASIGNACIONES: el agente " + a + " de " + inst + " esta asignado a dos organizaciones");
                }
            }
        }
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

    /** Filtra un conjunto de ids aprobados a los asignados (lo que no esta asignado no se consulta ni se importa). */
    public Set<String> asignados(UUID org, String instancia, Set<String> ids) {
        Set<String> r = new java.util.TreeSet<>();
        for (String id : ids) if (asignado(org, instancia, id)) r.add(id);
        return r;
    }
}
