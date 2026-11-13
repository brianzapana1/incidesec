package com.incidesec.backend.integraciones.servicio;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Lista CERRADA de operaciones que IncideSec puede pedir a Wazuh (D-WZ-10): solo lectura. La unica escritura HTTP es el POST de
 * autenticacion del Manager (emite un JWT, no modifica recursos) y el POST _search del Indexer (consulta). Cualquier otra combinacion
 * de metodo y ruta (borrar agentes, cambiar grupos, reglas, Active Response, reinicios, escribir o borrar indices) se rechaza antes de
 * salir del servidor, aunque la credencial tuviera privilegios. Las rutas son relativas a la base del endpoint configurado.
 */
public final class OperacionesWazuh {

    record Operacion(String metodo, Pattern ruta) {
    }

    /** Indices consultables: solo los de alertas de Wazuh (un comodin "*" no amplia la consulta a otros indices; auditoria M-6). */
    public static final String INDICE = "wazuh-alerts-[a-z0-9*_.-]{0,80}";
    private static final String ID = "[A-Za-z0-9._-]{1,100}"; // mismo alfabeto que agentes_wazuh.wazuh_agent_id

    private static final List<Operacion> PERMITIDAS = List.of(
            new Operacion("POST", Pattern.compile("/security/user/authenticate")),                       // Manager: obtener JWT
            new Operacion("GET", Pattern.compile("/")),                                                  // Manager e Indexer: identificacion
            // Manager: consultar agentes, solo con los parametros que usa IncideSec (select, limit y hasta 100 ids)
            new Operacion("GET", Pattern.compile("/agents\\?select=[A-Za-z.,]{1,100}&limit=\\d{1,4}(&agents_list=" + ID + "(," + ID + "){0,99})?")),
            new Operacion("POST", Pattern.compile("/" + INDICE + "/_search")));                          // Indexer: buscar alertas

    private OperacionesWazuh() {
    }

    public static boolean permitida(String metodo, String ruta) {
        if (metodo == null || ruta == null) return false;
        return PERMITIDAS.stream().anyMatch(o -> o.metodo().equals(metodo) && o.ruta().matcher(ruta).matches());
    }

    /** Otra operacion nunca se envia; falla como un error remoto controlado (codigo cerrado), no como un 500. */
    static void exigir(String metodo, String ruta) {
        if (!permitida(metodo, ruta)) throw new ClienteHttpsFijado.Fallo("OPERACION_NO_PERMITIDA");
    }
}
