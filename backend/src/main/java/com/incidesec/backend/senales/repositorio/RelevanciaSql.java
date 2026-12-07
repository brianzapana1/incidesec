package com.incidesec.backend.senales.repositorio;

/**
 * Criterio {@value #VERSION} de RELEVANCIA de una senal (minimizacion de datos: IncideSec no es una herramienta de vigilancia indiscriminada). Una senal RELEVANTE
 * merece atencion del personal de seguridad; el resto es trafico rutinario que solo queda como trazabilidad tecnica restringida (se lista unicamente con
 * SENALES_LEER_CONTENIDO) y sigue contando en los agregados exactos del dashboard. Una senal relevante NO es un incidente.
 *
 * <p>2026-12-06 (decision del propietario): este filtro de trafico rutinario es SOLO del correo. Toda alerta de Wazuh de un agente autorizado es visible ({@link #visible});
 * la clausula de Wazuh de abajo ya no oculta nada: define el nivel SOSPECHOSA ({@link #wazuhSospechosa}) y {@link #wazuhAlta} el de ALTA sospecha.
 *
 * <p>Determinista y explicable; se evalua en la base para no traer ruido a memoria. Relevante si cumple CUALQUIERA:
 * <ul>
 *   <li>Una persona ya la trato (estado distinto de PENDIENTE), esta asociada a un incidente o es manual/API (nunca se oculta lo que alguien registro).</li>
 *   <li>CORREO: el gateway la retuvo, rechazo, difirio o advirtio; tiene ordenes de retencion/liberacion; o su evaluacion termino INCIERTA o con veredicto distinto de ENTREGAR.
 *       Un correo legitimo entregado normalmente no es relevante (aunque tenga un indicador tecnico de poco peso, como un Date ausente).</li>
 *   <li>WAZUH (salvo SCA/CIS, ids 19000-19999, que son cumplimiento y se gestionan en Riesgos): nivel de regla >= {@value #NIVEL_ALTO}; deteccion de Windows Defender con nombre de amenaza;
 *       evento sensible de cuentas o auditoria (ver {@link #EVENTOS_SENSIBLES}); o fallos de inicio de sesion (4625) del MISMO agente: {@value #FALLOS_RELEVANTES} o mas en una
 *       ventana de {@value #VENTANA_MIN} minutos. Un inicio de sesion exitoso, un escaneo de Defender o un cambio de registro aislado NO lo son.</li>
 * </ul>
 */
public final class RelevanciaSql {

    public static final String VERSION = "relevancia-senales-v1";
    public static final int NIVEL_ALTO = 10;
    /** Nivel 10 de Wazuh escalado a 0-100 (round(10*100/15)): para una senal sin extension tecnica. */
    public static final int SEVERIDAD_ALTA = 67;
    public static final int FALLOS_RELEVANTES = 3;
    public static final int VENTANA_MIN = 10;
    /** 1102 registro de auditoria borrado, 4719 politica de auditoria, 4720 cuenta creada, 4726 cuenta eliminada, 4728/4732/4756 miembro de grupo privilegiado, 4740 cuenta bloqueada. */
    public static final String EVENTOS_SENSIBLES = "'1102','4719','4720','4726','4728','4732','4740','4756'";
    /** Fallo de inicio de sesion de Windows: evento 4625 o la regla Wazuh 60122 que lo representa. */
    public static final String FALLO_AUTH = "(%s.windows_event_id = '4625' OR %s.wazuh_rule_id = '60122')";

    /**
     * Criterio de «mismo intento» de autenticacion entre w (la senal) y w2 (la candidata), sin esquema nuevo: mismo agente Y misma cuenta (huella) cuando la alerta la trae;
     * sin cuenta, mismo origen (ip_origen) cuando lo trae; sin ninguno de los dos, solo el agente (limitacion declarada: puede mezclar cuentas u origenes distintos).
     */
    public static final String MISMA_FUENTE_DE_FALLOS = " AND w2.wazuh_agent_id IS NOT DISTINCT FROM w.wazuh_agent_id"
            + " AND w2.detalle_tecnico->>'cuentaHash' IS NOT DISTINCT FROM w.detalle_tecnico->>'cuentaHash'"
            + " AND (w.detalle_tecnico->>'cuentaHash' IS NOT NULL OR w2.ip_origen IS NOT DISTINCT FROM w.ip_origen)";

    private RelevanciaSql() {
    }

    /** Severidad normalizada (round(nivel*100/15)) desde la que una alerta Wazuh es de ALTA sospecha: nivel 11 = 73; el nivel 10 = 67 queda SOSPECHOSA. Es tambien el umbral por defecto del incidente automatico. */
    public static final int SEVERIDAD_ALTA_SOSPECHA = 70;

    /** Fallos de autenticacion del mismo agente y cuenta/origen en la ventana: la condicion «hay al menos {@code minimo}» para la alerta {@code w} de la senal {@code s}. */
    private static String fallos(String s, String w, int minimo) {
        String w2 = "w2";
        return "(" + FALLO_AUTH.formatted(w, w) + " AND (SELECT count(*) FROM senales_wazuh " + w2 + " JOIN senales s2 ON s2.organizacion_id = " + w2 + ".organizacion_id AND s2.id = " + w2 + ".senal_id"
                + " WHERE " + w2 + ".organizacion_id = " + w + ".organizacion_id AND " + w2 + ".wazuh_agent_id IS NOT DISTINCT FROM " + w + ".wazuh_agent_id AND " + FALLO_AUTH.formatted(w2, w2) + MISMA_FUENTE_DE_FALLOS
                + " AND s2.deleted_at IS NULL AND s2.fecha_evento BETWEEN " + s + ".fecha_evento - interval '" + VENTANA_MIN + " minutes' AND " + s + ".fecha_evento + interval '" + VENTANA_MIN + " minutes') >= " + minimo + ")";
    }

    /** Wazuh SOSPECHOSA (o peor): lo que antes definia la relevancia de una alerta de Wazuh. SCA/CIS (19000-19999) es cumplimiento y nunca. */
    public static String wazuhSospechosa(String s) {
        String w = "w";
        return "(" + s + ".fuente_tipo = 'WAZUH' AND NOT EXISTS (SELECT 1 FROM senales_wazuh x WHERE x.organizacion_id = " + s + ".organizacion_id AND x.senal_id = " + s + ".id) AND COALESCE(" + s + ".severidad_tecnica, 0) >= " + SEVERIDAD_ALTA + ")"
                + " OR (" + s + ".fuente_tipo = 'WAZUH' AND EXISTS (SELECT 1 FROM senales_wazuh " + w + " WHERE " + w + ".organizacion_id = " + s + ".organizacion_id AND " + w + ".senal_id = " + s + ".id"
                + " AND COALESCE(" + w + ".wazuh_rule_id, '') !~ '^19[0-9]{3}$'"
                + " AND (COALESCE(" + w + ".wazuh_rule_level, 0) >= " + NIVEL_ALTO + " OR COALESCE(" + s + ".severidad_tecnica, 0) >= " + SEVERIDAD_ALTA
                + " OR " + w + ".defender_amenaza IS NOT NULL"
                + " OR " + w + ".windows_event_id IN (" + EVENTOS_SENSIBLES + ")"
                + " OR " + fallos(s, w, FALLOS_RELEVANTES) + ")))";
    }

    /** Wazuh de ALTA sospecha: Defender con amenaza, regla de correlacion de fallos, severidad >= 70 (nivel >= 11) o cinco o mas fallos de autenticacion (mismos criterios tecnicos del incidente automatico). */
    public static String wazuhAlta(String s) {
        String w = "w";
        return "(" + s + ".fuente_tipo = 'WAZUH' AND EXISTS (SELECT 1 FROM senales_wazuh " + w + " WHERE " + w + ".organizacion_id = " + s + ".organizacion_id AND " + w + ".senal_id = " + s + ".id"
                + " AND COALESCE(" + w + ".wazuh_rule_id, '') !~ '^19[0-9]{3}$'"
                + " AND (" + w + ".defender_amenaza IS NOT NULL OR " + w + ".wazuh_rule_id = '60204' OR COALESCE(" + s + ".severidad_tecnica, 0) >= " + SEVERIDAD_ALTA_SOSPECHA
                + " OR " + fallos(s, w, 5) + ")))";
    }

    /** INFORMATIVA | SOSPECHOSA | ALTA para una senal de Wazuh; NULL para cualquier otro origen. Es una clasificacion explicable por reglas, no una probabilidad de ataque. */
    public static String nivel(String s) {
        return "CASE WHEN " + s + ".fuente_tipo <> 'WAZUH' THEN NULL WHEN " + wazuhAlta(s) + " THEN 'ALTA' WHEN " + wazuhSospechosa(s) + " THEN 'SOSPECHOSA' ELSE 'INFORMATIVA' END";
    }

    /**
     * Visible en la bandeja: TODA alerta de Wazuh de un agente autorizado (decision del propietario, 2026-12-06: el filtro de trafico rutinario es solo para el correo) mas lo
     * que {@link #expresion} considera relevante en los demas origenes. Visible NO es atencion pendiente ni incidente.
     */
    public static String visible(String s) {
        return "(" + s + ".fuente_tipo = 'WAZUH' OR " + expresion(s) + ")";
    }

    /** Expresion booleana SQL para la tabla {@code senales} con el alias dado (sin parametros): la senal MERECE ATENCION (no es trafico rutinario). */
    public static String expresion(String s) {
        return "(" + s + ".estado <> 'PENDIENTE'"
                + " OR " + s + ".fuente_tipo IN ('MANUAL','API')"
                + " OR EXISTS (SELECT 1 FROM incidente_senal i WHERE i.organizacion_id = " + s + ".organizacion_id AND i.senal_id = " + s + ".id)"
                + " OR (" + s + ".fuente_tipo = 'CORREO' AND EXISTS (SELECT 1 FROM senales_correo c WHERE c.organizacion_id = " + s + ".organizacion_id AND c.senal_id = " + s + ".id AND ("
                + "c.accion_smtp IN ('RETENER','RECHAZAR','DESCARTAR','DIFERIR','ADVERTIR')"
                + " OR EXISTS (SELECT 1 FROM ordenes_correo o WHERE o.organizacion_id = c.organizacion_id AND o.senal_id = c.senal_id)"
                + " OR EXISTS (SELECT 1 FROM evaluaciones_correo ev WHERE ev.organizacion_id = c.organizacion_id AND ev.fuente_id = c.fuente_id AND ev.smtp_queue_id = c.smtp_queue_id"
                + " AND (ev.estado = 'INCIERTA' OR ev.veredicto IN ('BLOQUEAR','RETENER_LIBERABLE','RETENER_NO_LIBERABLE'))))))"
                + " OR " + wazuhSospechosa(s)
                + ")";
    }
}
