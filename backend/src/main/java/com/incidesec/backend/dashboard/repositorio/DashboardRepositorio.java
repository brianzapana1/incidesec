package com.incidesec.backend.dashboard.repositorio;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Agregados del dashboard. SOLO lectura y SIEMPRE filtrados por organizacion_id; devuelven conteos, nunca filas completas (salvo los 5 incidentes graves). Sin tablas ni columnas nuevas.
 * Los instantes de periodo se pasan como Timestamp UTC y los cubos (hora/dia) se calculan en la zona de la organizacion con AT TIME ZONE.
 * Un mensaje de correo se identifica por (fuente_id, smtp_queue_id): cada consulta de «unicos» agrupa por esa pareja antes de contar.
 */
@Repository
public class DashboardRepositorio {

    private static final String ABIERTO = "('CERRADO', 'FALSO_POSITIVO')";
    private final JdbcTemplate jdbc;

    public DashboardRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Timestamp ts(Instant i) {
        return Timestamp.from(i);
    }

    public String zonaHoraria(UUID org) {
        var l = jdbc.queryForList("SELECT zona_horaria FROM configuracion_organizacion WHERE organizacion_id = ?", String.class, org);
        return l.isEmpty() || l.get(0) == null || l.get(0).isBlank() ? "UTC" : l.get(0);
    }

    private long n(String sql, Object... p) {
        Long v = jdbc.queryForObject(sql, Long.class, p);
        return v == null ? 0 : v;
    }

    private Map<String, Long> mapa(String sql, Object... p) {
        Map<String, Long> m = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            m.put(rs.getString(1) == null ? "SIN_DATO" : rs.getString(1).strip(), rs.getLong(2));
        }, p);
        return m;
    }

    /** Cubos: etiqueta -> cantidad. {@code expr} es una expresion timestamptz fija (nunca entrada del usuario). */
    private Map<String, Long> cubos(String from, String expr, String where, String unidad, String zona, Object... p) {
        String fmt = "hour".equals(unidad) ? "YYYY-MM-DD\"T\"HH24:00" : "YYYY-MM-DD";
        Object[] args = new Object[p.length + 1];
        args[0] = zona;
        System.arraycopy(p, 0, args, 1, p.length);
        return mapa("SELECT to_char(date_trunc('" + unidad + "', " + expr + " AT TIME ZONE ?), '" + fmt + "') AS c, count(*) " + from + " WHERE " + where + " GROUP BY 1 ORDER BY 1", args);
    }

    // ---------------------------------------------------------------------------------------------------------------- correo

    private static final String Q_MENSAJES = "(SELECT c.fuente_id, c.smtp_queue_id, min(s.fecha_evento) AS f FROM senales_correo c JOIN senales s ON s.organizacion_id = c.organizacion_id"
            + " AND s.id = c.senal_id AND s.deleted_at IS NULL WHERE c.organizacion_id = ? %s GROUP BY c.fuente_id, c.smtp_queue_id) q";

    private static String mensajes(String filtro) {
        return String.format(Q_MENSAJES, filtro);
    }

    public Map<String, Long> recibidosPorCubo(UUID org, Instant d, Instant h, String unidad, String zona) {
        return cubos("FROM " + mensajes(""), "q.f", "q.f >= ? AND q.f < ?", unidad, zona, org, ts(d), ts(h));
    }

    public Map<String, Long> retencionesPorCubo(UUID org, Instant d, Instant h, String unidad, String zona) {
        return cubos("FROM " + mensajes("AND c.accion_smtp = 'RETENER'"), "q.f", "q.f >= ? AND q.f < ?", unidad, zona, org, ts(d), ts(h));
    }

    public Map<String, Long> liberadosPorCubo(UUID org, Instant d, Instant h, String unidad, String zona) {
        return cubos("FROM (SELECT DISTINCT ON (o.fuente_id, o.smtp_queue_id) o.finalizada_at AS f FROM ordenes_correo o WHERE o.organizacion_id = ? AND o.tipo = 'LIBERAR' AND o.estado = 'EJECUTADA'"
                + " ORDER BY o.fuente_id, o.smtp_queue_id, o.finalizada_at) q", "q.f", "q.f >= ? AND q.f < ?", unidad, zona, org, ts(d), ts(h));
    }

    public Map<String, Long> bloqueadosPorCubo(UUID org, Instant d, Instant h, String unidad, String zona) {
        return cubos("FROM evaluaciones_correo e", "e.decidida_at", "e.organizacion_id = ? AND e.veredicto = 'BLOQUEAR' AND e.decidida_at >= ? AND e.decidida_at < ?", unidad, zona, org, ts(d), ts(h));
    }

    public long entregadosDirectos(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM " + mensajes("AND c.estado_relay = 'ENTREGADO'") + " WHERE q.f >= ? AND q.f < ? AND NOT EXISTS (SELECT 1 FROM ordenes_correo o WHERE o.organizacion_id = ?"
                + " AND o.fuente_id = q.fuente_id AND o.smtp_queue_id = q.smtp_queue_id AND o.tipo = 'LIBERAR' AND o.estado = 'EJECUTADA')", org, ts(d), ts(h), org);
    }

    public long advertencias(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM " + mensajes("AND c.accion_smtp = 'ADVERTIR'") + " WHERE q.f >= ? AND q.f < ?", org, ts(d), ts(h));
    }

    public long entregadosTrasLiberacion(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM (SELECT DISTINCT o.fuente_id, o.smtp_queue_id FROM ordenes_correo o WHERE o.organizacion_id = ? AND o.tipo = 'LIBERAR' AND o.estado = 'EJECUTADA'"
                + " AND o.finalizada_at >= ? AND o.finalizada_at < ? AND EXISTS (SELECT 1 FROM senales_correo c2 JOIN senales s2 ON s2.organizacion_id = c2.organizacion_id AND s2.id = c2.senal_id"
                + " WHERE c2.organizacion_id = o.organizacion_id AND c2.fuente_id = o.fuente_id AND c2.smtp_queue_id = o.smtp_queue_id AND c2.estado_relay = 'ENTREGADO'"
                + " AND s2.fecha_evento >= coalesce(o.tomada_at, o.decidida_at, o.solicitada_at) - interval '2 minutes')) x", org, ts(d), ts(h));
    }

    public long noLiberables(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM evaluaciones_correo WHERE organizacion_id = ? AND veredicto = 'RETENER_NO_LIBERABLE' AND decidida_at >= ? AND decidida_at < ?", org, ts(d), ts(h));
    }

    public long inciertos(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM evaluaciones_correo WHERE organizacion_id = ? AND estado = 'INCIERTA' AND creada_at >= ? AND creada_at < ?", org, ts(d), ts(h));
    }

    public long erroresDeLiberacion(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM ordenes_correo WHERE organizacion_id = ? AND estado = 'FALLIDA' AND coalesce(finalizada_at, solicitada_at) >= ? AND coalesce(finalizada_at, solicitada_at) < ?", org, ts(d), ts(h));
    }

    public Map<String, Long> tratamientos(UUID org, Instant d, Instant h) {
        return mapa("SELECT veredicto, count(*) FROM evaluaciones_correo WHERE organizacion_id = ? AND veredicto IS NOT NULL AND decidida_at >= ? AND decidida_at < ? GROUP BY 1 ORDER BY 2 DESC", org, ts(d), ts(h));
    }

    public Map<String, Long> categorias(UUID org, Instant d, Instant h) {
        return mapa("SELECT categoria, count(*) FROM evaluaciones_correo WHERE organizacion_id = ? AND categoria IS NOT NULL AND coalesce(decidida_at, creada_at) >= ? AND coalesce(decidida_at, creada_at) < ?"
                + " GROUP BY 1 ORDER BY 2 DESC", org, ts(d), ts(h));
    }

    public long pendientesEvaluacionAhora(UUID org) {
        return n("SELECT count(*) FROM evaluaciones_correo WHERE organizacion_id = ? AND estado IN ('PENDIENTE', 'EN_PROCESO')", org);
    }

    /** Retenidos que siguen sin liberar ni entregar (foto de AHORA, no del periodo). */
    public long retenidosAhora(UUID org) {
        return n("SELECT count(*) FROM " + mensajes("AND c.accion_smtp = 'RETENER'") + " WHERE NOT EXISTS (SELECT 1 FROM ordenes_correo o WHERE o.organizacion_id = ? AND o.fuente_id = q.fuente_id"
                + " AND o.smtp_queue_id = q.smtp_queue_id AND o.tipo = 'LIBERAR' AND o.estado = 'EJECUTADA') AND NOT EXISTS (SELECT 1 FROM senales_correo c3 WHERE c3.organizacion_id = ?"
                + " AND c3.fuente_id = q.fuente_id AND c3.smtp_queue_id = q.smtp_queue_id AND c3.estado_relay = 'ENTREGADO')", org, org, org);
    }

    public long solicitudesPorAprobar(UUID org, UUID yo) {
        return n("SELECT count(*) FROM ordenes_correo WHERE organizacion_id = ? AND tipo = 'LIBERAR' AND estado = 'SOLICITADA' AND solicitada_por <> ?", org, yo);
    }

    public long ordenesPendientesDeEjecucion(UUID org) {
        return n("SELECT count(*) FROM ordenes_correo WHERE organizacion_id = ? AND estado IN ('APROBADA', 'EN_PROCESO')", org);
    }

    public long ordenesFallidasRecientes(UUID org, Instant desde) {
        return n("SELECT count(*) FROM ordenes_correo WHERE organizacion_id = ? AND estado = 'FALLIDA' AND coalesce(finalizada_at, solicitada_at) >= ?", org, ts(desde));
    }

    // ------------------------------------------------------------------------------------------------------------- incidentes

    private static final String ULT_NIVEL = "coalesce((SELECT e.nivel FROM evaluaciones_riesgo e WHERE e.organizacion_id = i.organizacion_id AND e.incidente_id = i.id ORDER BY e.evaluada_at DESC LIMIT 1), 'SIN_EVALUAR')";

    public long incidentesAbiertos(UUID org) {
        return n("SELECT count(*) FROM incidentes i WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.estado NOT IN " + ABIERTO, org);
    }

    public long incidentesAbiertosPeriodo(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM incidentes WHERE organizacion_id = ? AND deleted_at IS NULL AND abierto_at >= ? AND abierto_at < ?", org, ts(d), ts(h));
    }

    public long incidentesCerradosPeriodo(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM incidentes WHERE organizacion_id = ? AND deleted_at IS NULL AND cerrado_at >= ? AND cerrado_at < ?", org, ts(d), ts(h));
    }

    public long incidentesSinResponsable(UUID org) {
        return n("SELECT count(*) FROM incidentes i WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.responsable_id IS NULL AND i.estado NOT IN " + ABIERTO, org);
    }

    public long incidentesCriticosAbiertos(UUID org) {
        return n("SELECT count(*) FROM incidentes i WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.estado NOT IN " + ABIERTO + " AND " + ULT_NIVEL + " = 'CRITICO'", org);
    }

    public long incidentesMios(UUID org, UUID yo) {
        return n("SELECT count(*) FROM incidentes i WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.responsable_id = ? AND i.estado NOT IN " + ABIERTO, org, yo);
    }

    public Map<String, Long> incidentesPorEstado(UUID org) {
        return mapa("SELECT estado, count(*) FROM incidentes WHERE organizacion_id = ? AND deleted_at IS NULL GROUP BY 1 ORDER BY 2 DESC", org);
    }

    public Map<String, Long> incidentesPorCriticidad(UUID org) {
        return mapa("SELECT " + ULT_NIVEL + " AS nivel, count(*) FROM incidentes i WHERE i.organizacion_id = ? AND i.deleted_at IS NULL GROUP BY 1 ORDER BY 2 DESC", org);
    }

    public Map<String, Long> incidentesPorCategoria(UUID org) {
        return mapa("SELECT coalesce(c.nombre, 'SIN_CATEGORIA'), count(*) FROM incidentes i LEFT JOIN categorias_incidente c ON c.organizacion_id = i.organizacion_id AND c.id = i.categoria_id"
                + " WHERE i.organizacion_id = ? AND i.deleted_at IS NULL GROUP BY 1 ORDER BY 2 DESC", org);
    }

    public Map<String, Long> incidentesPorProcedencia(UUID org) {
        return mapa("SELECT coalesce((SELECT min(s.fuente_tipo) FROM incidente_senal x JOIN senales s ON s.organizacion_id = x.organizacion_id AND s.id = x.senal_id WHERE x.organizacion_id = i.organizacion_id"
                + " AND x.incidente_id = i.id), 'MANUAL') AS origen, count(*) FROM incidentes i WHERE i.organizacion_id = ? AND i.deleted_at IS NULL GROUP BY 1 ORDER BY 2 DESC", org);
    }

    public Map<String, Long> incidentesAbiertosPorCubo(UUID org, Instant d, Instant h, String unidad, String zona) {
        return cubos("FROM incidentes", "abierto_at", "organizacion_id = ? AND deleted_at IS NULL AND abierto_at >= ? AND abierto_at < ?", unidad, zona, org, ts(d), ts(h));
    }

    public Map<String, Long> incidentesCerradosPorCubo(UUID org, Instant d, Instant h, String unidad, String zona) {
        return cubos("FROM incidentes", "cerrado_at", "organizacion_id = ? AND deleted_at IS NULL AND cerrado_at >= ? AND cerrado_at < ?", unidad, zona, org, ts(d), ts(h));
    }

    public record GraveFila(String id, String codigo, String titulo, String estado, String nivel, boolean sinResponsable) {
    }

    /** Abiertos de nivel CRITICO o ALTO, los mas criticos y mas antiguos primero (maximo 5). */
    public java.util.List<GraveFila> graves(UUID org) {
        return jdbc.query("SELECT i.id::text, i.codigo, i.titulo, i.estado, " + ULT_NIVEL + " AS nivel, i.responsable_id IS NULL FROM incidentes i WHERE i.organizacion_id = ? AND i.deleted_at IS NULL"
                + " AND i.estado NOT IN " + ABIERTO + " AND " + ULT_NIVEL + " IN ('CRITICO', 'ALTO') ORDER BY CASE " + ULT_NIVEL + " WHEN 'CRITICO' THEN 0 ELSE 1 END, i.abierto_at LIMIT 5",
                (rs, k) -> new GraveFila(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBoolean(6)), org);
    }

    // --------------------------------------------------------------------------------------------------------------- riesgos

    private static final String ULTIMAS = "WITH ult AS (SELECT DISTINCT ON (e.incidente_id) e.incidente_id, e.probabilidad, e.impacto, e.nivel FROM evaluaciones_riesgo e JOIN incidentes i"
            + " ON i.organizacion_id = e.organizacion_id AND i.id = e.incidente_id AND i.deleted_at IS NULL WHERE e.organizacion_id = ? ORDER BY e.incidente_id, e.evaluada_at DESC) ";

    public Map<String, Long> riesgosPorNivel(UUID org) {
        return mapa(ULTIMAS + "SELECT nivel, count(*) FROM ult GROUP BY 1 ORDER BY 2 DESC", org);
    }

    public record CeldaFila(int p, int i, String nivel, long cantidad) {
    }

    /** Conteos del registro persistente (V13). null si las tablas no existen (base anterior a V13): el panel lo muestra como «no disponible», no como cero inventado. */
    public com.incidesec.backend.dashboard.web.dto.DashboardDtos.Registro registroRiesgos(UUID org) {
        if (jdbc.queryForObject("SELECT to_regclass('public.riesgos_registro') IS NOT NULL AND to_regclass('public.controles_riesgo') IS NOT NULL", Boolean.class) != Boolean.TRUE) return null; // sin V13: sin error ni transaccion abortada
        {
            long propuestos = n("SELECT count(*) FROM riesgos_registro WHERE organizacion_id = ? AND estado = 'PROPUESTO' AND deleted_at IS NULL", org);
            long aprobados = n("SELECT count(*) FROM riesgos_registro WHERE organizacion_id = ? AND estado = 'APROBADO' AND deleted_at IS NULL", org);
            long conResidual = n("SELECT count(*) FROM riesgos_registro WHERE organizacion_id = ? AND estado = 'APROBADO' AND valor_residual IS NOT NULL AND deleted_at IS NULL", org);
            long conObjetivo = n("SELECT count(*) FROM riesgos_registro WHERE organizacion_id = ? AND estado = 'APROBADO' AND valor_objetivo IS NOT NULL AND deleted_at IS NULL", org);
            var inh = mapa("SELECT nivel_inherente, count(*) FROM riesgos_registro WHERE organizacion_id = ? AND estado = 'APROBADO' AND deleted_at IS NULL GROUP BY 1 ORDER BY 2 DESC", org);
            var res = mapa("SELECT nivel_residual, count(*) FROM riesgos_registro WHERE organizacion_id = ? AND estado = 'APROBADO' AND nivel_residual IS NOT NULL AND deleted_at IS NULL GROUP BY 1 ORDER BY 2 DESC", org);
            String c = "FROM controles_riesgo c JOIN riesgos_registro r ON r.organizacion_id = c.organizacion_id AND r.id = c.riesgo_id AND r.deleted_at IS NULL AND r.estado = 'APROBADO' "
                    + "WHERE c.organizacion_id = ? AND c.deleted_at IS NULL";
            long controles = n("SELECT count(*) " + c + " AND c.estado <> 'RECHAZADO'", org);
            long verificados = n("SELECT count(*) " + c + " AND c.estado = 'VERIFICADO'", org);
            long planes = n("SELECT count(*) " + c + " AND c.estado IN ('PLANIFICADO', 'EN_CURSO')", org);
            long vencidos = n("SELECT count(*) " + c + " AND c.estado IN ('PLANIFICADO', 'EN_CURSO') AND c.fecha_objetivo < current_date", org);
            long seguimiento = n("SELECT count(*) FROM riesgos_registro r WHERE r.organizacion_id = ? AND r.estado = 'APROBADO' AND r.deleted_at IS NULL AND (NOT EXISTS (SELECT 1 FROM controles_riesgo c "
                    + "WHERE c.organizacion_id = r.organizacion_id AND c.riesgo_id = r.id AND c.deleted_at IS NULL AND c.estado = 'VERIFICADO') OR EXISTS (SELECT 1 FROM controles_riesgo c "
                    + "WHERE c.organizacion_id = r.organizacion_id AND c.riesgo_id = r.id AND c.deleted_at IS NULL AND c.estado IN ('PLANIFICADO', 'EN_CURSO') AND c.fecha_objetivo < current_date))", org);
            return new com.incidesec.backend.dashboard.web.dto.DashboardDtos.Registro(propuestos, aprobados, conResidual, conObjetivo, inh, res, controles, verificados, planes, vencidos, seguimiento);
        }
    }

    public java.util.List<CeldaFila> riesgosCeldas(UUID org) {
        return jdbc.query(ULTIMAS + "SELECT probabilidad, impacto, nivel, count(*) FROM ult GROUP BY 1, 2, 3 ORDER BY 1 DESC, 2 DESC",
                (rs, k) -> new CeldaFila(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getLong(4)), org);
    }

    public long incidentesAbiertosSinEvaluar(UUID org) {
        return n("SELECT count(*) FROM incidentes i WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.estado NOT IN " + ABIERTO
                + " AND NOT EXISTS (SELECT 1 FROM evaluaciones_riesgo e WHERE e.organizacion_id = i.organizacion_id AND e.incidente_id = i.id)", org);
    }

    public long evaluacionesPeriodo(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM evaluaciones_riesgo WHERE organizacion_id = ? AND evaluada_at >= ? AND evaluada_at < ?", org, ts(d), ts(h));
    }

    public String modeloVigente(UUID org) {
        var l = jdbc.queryForList("SELECT codigo || ' v' || version_modelo FROM modelos_riesgo WHERE organizacion_id = ? AND vigente ORDER BY vigente_desde DESC LIMIT 1", String.class, org);
        return l.isEmpty() ? null : l.get(0);
    }

    // ---------------------------------------------------------------------------------------------------------------- wazuh

    public long wazuhAlertasPeriodo(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM senales WHERE organizacion_id = ? AND deleted_at IS NULL AND fuente_tipo = 'WAZUH' AND fecha_evento >= ? AND fecha_evento < ?", org, ts(d), ts(h));
    }

    public long wazuhPendientes(UUID org) {
        // una alerta informativa nueva no es una tarea: solo cuentan las SOSPECHOSA o ALTA que siguen PENDIENTES
        return n("SELECT count(*) FROM senales s WHERE s.organizacion_id = ? AND s.deleted_at IS NULL AND s.fuente_tipo = 'WAZUH' AND s.estado = 'PENDIENTE' AND (" + com.incidesec.backend.senales.repositorio.RelevanciaSql.nivel("s") + ") <> 'INFORMATIVA'", org);
    }

    public Instant wazuhUltimaSincronizacion(UUID org) {
        var l = jdbc.queryForList("SELECT max(recibida_at) FROM senales WHERE organizacion_id = ? AND fuente_tipo = 'WAZUH' AND deleted_at IS NULL", Timestamp.class, org);
        return l.isEmpty() || l.get(0) == null ? null : l.get(0).toInstant();
    }

    public Map<String, Long> wazuhPorSeveridad(UUID org, Instant d, Instant h) {
        return mapa("SELECT CASE WHEN severidad_tecnica IS NULL THEN 'SIN_DATO' WHEN severidad_tecnica < 40 THEN '0-39' WHEN severidad_tecnica < 70 THEN '40-69' ELSE '70-100' END AS tramo, count(*)"
                + " FROM senales WHERE organizacion_id = ? AND deleted_at IS NULL AND fuente_tipo = 'WAZUH' AND fecha_evento >= ? AND fecha_evento < ? GROUP BY 1 ORDER BY 1", org, ts(d), ts(h));
    }

    public Map<String, Long> wazuhPorSospecha(UUID org, Instant d, Instant h) {
        Map<String, Long> m = new LinkedHashMap<>(Map.of("INFORMATIVA", 0L, "SOSPECHOSA", 0L, "ALTA", 0L));
        m.putAll(mapa("SELECT " + com.incidesec.backend.senales.repositorio.RelevanciaSql.nivel("s") + " AS nivel, count(*) FROM senales s WHERE s.organizacion_id = ? AND s.deleted_at IS NULL AND s.fuente_tipo = 'WAZUH'"
                + " AND s.fecha_evento >= ? AND s.fecha_evento < ? GROUP BY 1", org, ts(d), ts(h)));
        return m;
    }

    public long wazuhIncidentesDerivados(UUID org, Instant d, Instant h) {
        return n("SELECT count(*) FROM incidentes i WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.abierto_at >= ? AND i.abierto_at < ? AND (SELECT min(s.fuente_tipo) FROM incidente_senal x JOIN senales s"
                + " ON s.organizacion_id = x.organizacion_id AND s.id = x.senal_id WHERE x.organizacion_id = i.organizacion_id AND x.incidente_id = i.id) = 'WAZUH'", org, ts(d), ts(h));
    }

    public Map<String, Long> wazuhPorCubo(UUID org, Instant d, Instant h, String unidad, String zona) {
        return cubos("FROM senales", "fecha_evento", "organizacion_id = ? AND deleted_at IS NULL AND fuente_tipo = 'WAZUH' AND fecha_evento >= ? AND fecha_evento < ?", unidad, zona, org, ts(d), ts(h));
    }

    /** Alertas Wazuh por cubo de tiempo y nivel de sospecha (INFORMATIVA / SOSPECHOSA / ALTA): cubo -> nivel -> cantidad. */
    public Map<String, Map<String, Long>> wazuhSospechaPorCubo(UUID org, Instant d, Instant h, String unidad, String zona) {
        String fmt = "hour".equals(unidad) ? "YYYY-MM-DD\"T\"HH24:00" : "YYYY-MM-DD";
        Map<String, Map<String, Long>> m = new LinkedHashMap<>();
        jdbc.query("SELECT to_char(date_trunc('" + unidad + "', s.fecha_evento AT TIME ZONE ?), '" + fmt + "') AS c, " + com.incidesec.backend.senales.repositorio.RelevanciaSql.nivel("s")
                + " AS n, count(*) FROM senales s WHERE s.organizacion_id = ? AND s.deleted_at IS NULL AND s.fuente_tipo = 'WAZUH' AND s.fecha_evento >= ? AND s.fecha_evento < ? GROUP BY 1, 2 ORDER BY 1",
                rs -> { m.computeIfAbsent(rs.getString(1), k -> new LinkedHashMap<>()).put(rs.getString(2), rs.getLong(3)); }, zona, org, ts(d), ts(h));
        return m;
    }

    /** Reglas Wazuh mas frecuentes del periodo (titulo de la senal con el id de la regla -> cantidad). */
    public Map<String, Long> wazuhReglas(UUID org, Instant d, Instant h, int limite) {
        return mapa("SELECT left(max(s.titulo), 90) AS t, count(*) FROM senales s JOIN senales_wazuh w ON w.organizacion_id = s.organizacion_id AND w.senal_id = s.id WHERE s.organizacion_id = ? AND s.deleted_at IS NULL"
                + " AND s.fecha_evento >= ? AND s.fecha_evento < ? GROUP BY w.wazuh_rule_id ORDER BY 2 DESC, 1 LIMIT " + Math.max(1, Math.min(limite, 20)), org, ts(d), ts(h));
    }

    /** Agentes por «vinculacion / conexion» tal como los registro el sistema (sin inferir). */
    public Map<String, Long> agentes(UUID org) {
        return mapa("SELECT estado_vinculacion || ' / ' || coalesce(estado_conexion, 'SIN_DATO'), count(*) FROM agentes_wazuh WHERE organizacion_id = ? GROUP BY 1 ORDER BY 2 DESC", org);
    }

    public long senalesPendientes(UUID org) {
        // solo las relevantes (relevancia-senales-v1): son las que la bandeja muestra; el trafico rutinario no es una tarea pendiente (sigue contado en los agregados por origen y estado)
        return n("SELECT count(*) FROM senales s WHERE s.organizacion_id = ? AND s.deleted_at IS NULL AND s.estado = 'PENDIENTE' AND " + com.incidesec.backend.senales.repositorio.RelevanciaSql.expresion("s"), org);
    }
}
