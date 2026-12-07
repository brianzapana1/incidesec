package com.incidesec.backend.ia.repositorio;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Conversaciones del asistente (tablas existentes conversaciones_ia y mensajes_ia) y recuperacion ESTRUCTURADA para RAG.
 * Toda consulta es fija, parametrizada y filtrada por organizacion_id de la sesion; las conversaciones, ademas, por usuario_id (cada
 * conversacion es privada de su autor). El texto de la pregunta nunca se convierte en SQL: solo se extraen codigos INC-n como parametros.
 */
@Repository
public class ChatRepositorio {

    public record Conversacion(UUID id, UUID incidenteId, String titulo, String estado, Instant creadaAt, Instant actualizadaAt) {
    }

    public record Mensaje(UUID id, String rol, String contenido, String referencias, String permisosContexto, Integer tokens, Instant creadaAt) {
    }

    public record IncidenteBreve(UUID id, String codigo, String titulo, String estado, String categoria, Instant abiertoAt, boolean responsableEsUsted,
            boolean conResponsable, String nivelRiesgo) {
    }

    public record Detalle(UUID id, String codigo, String titulo, String descripcion, String estado, String categoria, UUID categoriaId, Instant abiertoAt,
            Instant cerradoAt, boolean conResponsable, String activoNombre, String activoTipo) {
    }

    public record SenalBreve(String fuenteTipo, String titulo, Integer severidad, String estado, Instant recibidaAt) {
    }

    private final JdbcTemplate jdbc;

    public ChatRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant t(ResultSet rs, String col) throws SQLException {
        OffsetDateTime v = rs.getObject(col, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    /** Nombre de la organizacion de la SESION (nunca de la pregunta); null si no esta vigente. */
    public String nombreOrganizacion(UUID org) {
        return jdbc.query("SELECT nombre FROM organizaciones WHERE id = ? AND deleted_at IS NULL", (rs, n) -> rs.getString(1), org).stream().findFirst().orElse(null);
    }

    // ------------------------------------------------------------------------------------------------- conversaciones

    private static final RowMapper<Conversacion> CONV = (rs, n) -> new Conversacion(rs.getObject("id", UUID.class),
            rs.getString("incidente_id") == null ? null : UUID.fromString(rs.getString("incidente_id")), rs.getString("titulo"), rs.getString("estado"),
            t(rs, "created_at"), t(rs, "updated_at"));
    private static final String SELECT_CONV = "SELECT id, contexto_autorizado->>'incidenteId' AS incidente_id, titulo, estado, created_at, updated_at FROM conversaciones_ia";

    public Conversacion crear(UUID org, UUID usuario, String titulo, UUID incidenteId) {
        UUID id = jdbc.queryForObject("""
                INSERT INTO conversaciones_ia (organizacion_id, usuario_id, titulo, contexto_autorizado)
                VALUES (?, ?, ?, jsonb_strip_nulls(jsonb_build_object('incidenteId', ?::text))) RETURNING id
                """, UUID.class, org, usuario, titulo, incidenteId == null ? null : incidenteId.toString());
        return conversacion(org, usuario, id).orElseThrow();
    }

    /** Solo la conversacion del propio usuario en su organizacion; cualquier otra (ajena, de otra empresa o borrada) no existe. */
    public Optional<Conversacion> conversacion(UUID org, UUID usuario, UUID id) {
        return jdbc.query(SELECT_CONV + " WHERE organizacion_id = ? AND usuario_id = ? AND id = ? AND deleted_at IS NULL", CONV, org, usuario, id)
                .stream().findFirst();
    }

    /** Bloquea la conversacion propia para escribir; vacio si ya no existe. El llamador comprueba que siga ACTIVA (carrera con cerrar). */
    public Optional<Conversacion> bloquear(UUID org, UUID usuario, UUID id) {
        return jdbc.query(SELECT_CONV + " WHERE organizacion_id = ? AND usuario_id = ? AND id = ? AND deleted_at IS NULL FOR UPDATE", CONV, org, usuario, id)
                .stream().findFirst();
    }

    public List<Conversacion> conversaciones(UUID org, UUID usuario, int retencionDias, int limite) {
        return jdbc.query(SELECT_CONV + """
                 WHERE organizacion_id = ? AND usuario_id = ? AND deleted_at IS NULL AND updated_at > now() - make_interval(days => ?)
                   -- una conversacion sin mensajes (primera pregunta abortada o fallida) deja de listarse a los 10 minutos
                   AND (created_at > now() - interval '10 minutes'
                        OR EXISTS (SELECT 1 FROM mensajes_ia m WHERE m.organizacion_id = conversaciones_ia.organizacion_id AND m.conversacion_id = conversaciones_ia.id))
                 ORDER BY updated_at DESC, id DESC LIMIT ?
                """, CONV, org, usuario, retencionDias, limite);
    }

    public int cerrar(UUID org, UUID usuario, UUID id) {
        return jdbc.update("""
                UPDATE conversaciones_ia SET estado = 'CERRADA', cerrada_at = now()
                 WHERE organizacion_id = ? AND usuario_id = ? AND id = ? AND estado = 'ACTIVA' AND deleted_at IS NULL
                """, org, usuario, id);
    }

    /** Marca actividad (el trigger renueva updated_at) y, si no tenia titulo, usa el inicio de la primera pregunta. */
    public void tocar(UUID org, UUID id, String tituloSiFalta) {
        jdbc.update("UPDATE conversaciones_ia SET titulo = coalesce(titulo, ?) WHERE organizacion_id = ? AND id = ?", tituloSiFalta, org, id);
    }

    /** clock_timestamp(): pregunta y respuesta se insertan en la misma transaccion y deben quedar en ese orden. */
    public UUID agregarMensaje(UUID org, UUID conversacion, UUID resultadoId, String rol, String contenido, String referenciasJson, Integer tokens) {
        return jdbc.queryForObject("""
                INSERT INTO mensajes_ia (organizacion_id, conversacion_id, resultado_ia_id, rol, contenido, referencias, tokens_estimados, creada_at)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, clock_timestamp()) RETURNING id
                """, UUID.class, org, conversacion, resultadoId, rol, contenido, referenciasJson, tokens);
    }

    /** Mensajes visibles (no ocultos y dentro de la retencion), con los permisos que exigia el contexto de cada respuesta. */
    public List<Mensaje> mensajes(UUID org, UUID conversacion, int retencionDias, int limite) {
        return jdbc.query("""
                SELECT * FROM (
                  SELECT m.id, m.rol, m.contenido, m.referencias::text AS referencias, (r.salida->'permisosContexto')::text AS permisos, m.tokens_estimados,
                         m.creada_at
                    FROM mensajes_ia m
                    LEFT JOIN resultados_ia r ON r.organizacion_id = m.organizacion_id AND r.id = m.resultado_ia_id
                   WHERE m.organizacion_id = ? AND m.conversacion_id = ? AND m.oculta_at IS NULL AND m.creada_at > now() - make_interval(days => ?)
                   ORDER BY m.creada_at DESC, m.id DESC LIMIT ?) x
                 ORDER BY creada_at, id
                """, (rs, n) -> new Mensaje(rs.getObject("id", UUID.class), rs.getString("rol"), rs.getString("contenido"), rs.getString("referencias"),
                rs.getString("permisos"), (Integer) rs.getObject("tokens_estimados"), t(rs, "creada_at")), org, conversacion, retencionDias, limite);
    }

    // ------------------------------------------------------------------------------------------ recuperacion (RAG)

    private static final String BREVE = """
            SELECT i.id, i.codigo, i.titulo, i.estado, c.nombre AS categoria, i.abierto_at, i.responsable_id = ? AS es_usted,
                   i.responsable_id IS NOT NULL AS con_resp,
                   (SELECT e.nivel FROM evaluaciones_riesgo e WHERE e.organizacion_id = i.organizacion_id AND e.incidente_id = i.id
                     ORDER BY e.evaluada_at DESC, e.id DESC LIMIT 1) AS nivel
              FROM incidentes i
              LEFT JOIN categorias_incidente c ON c.organizacion_id = i.organizacion_id AND c.id = i.categoria_id AND c.deleted_at IS NULL
            """;

    private static RowMapper<IncidenteBreve> breve(boolean conRiesgo) {
        return (rs, n) -> new IncidenteBreve(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"), rs.getString("estado"),
                rs.getString("categoria"), t(rs, "abierto_at"), rs.getBoolean("es_usted"), rs.getBoolean("con_resp"), conRiesgo ? rs.getString("nivel") : null);
    }

    public record Conteo(String estado, int total) {
    }

    public List<Conteo> conteoPorEstado(UUID org) {
        return jdbc.query("SELECT estado, count(*) AS n FROM incidentes WHERE organizacion_id = ? AND deleted_at IS NULL GROUP BY estado ORDER BY estado",
                (rs, n) -> new Conteo(rs.getString("estado"), rs.getInt("n")), org);
    }

    public List<IncidenteBreve> abiertos(UUID org, UUID usuario, boolean conRiesgo, int limite) {
        return jdbc.query(BREVE + """
                 WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.estado NOT IN ('CERRADO', 'FALSO_POSITIVO')
                 ORDER BY (i.responsable_id = ?) DESC NULLS LAST, i.abierto_at DESC, i.id DESC LIMIT ?
                """, breve(conRiesgo), usuario, org, usuario, limite);
    }

    /** Los cerrados o falsos positivos mas recientes (solo se piden si la pregunta trata de ellos: la lista normal trae unicamente los abiertos). */
    public List<IncidenteBreve> cerrados(UUID org, UUID usuario, boolean conRiesgo, int limite) {
        return jdbc.query(BREVE + """
                 WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.estado IN ('CERRADO', 'FALSO_POSITIVO')
                 ORDER BY i.cerrado_at DESC NULLS LAST, i.abierto_at DESC, i.id DESC LIMIT ?
                """, breve(conRiesgo), usuario, org, limite);
    }

    public List<IncidenteBreve> porNivel(UUID org, UUID usuario, List<String> niveles, int limite) {
        return jdbc.query("SELECT * FROM (" + BREVE + " WHERE i.organizacion_id = ? AND i.deleted_at IS NULL) x WHERE x.nivel = ANY (?) "
                + "ORDER BY x.abierto_at DESC, x.id DESC LIMIT ?", breve(true), usuario, org, niveles.toArray(String[]::new), limite);
    }

    public List<IncidenteBreve> porCodigos(UUID org, UUID usuario, boolean conRiesgo, List<String> codigos) {
        if (codigos.isEmpty()) return List.of();
        return jdbc.query(BREVE + " WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND upper(i.codigo) = ANY (?)", breve(conRiesgo), usuario, org,
                codigos.stream().map(String::toUpperCase).toArray(String[]::new));
    }

    public List<IncidenteBreve> mismaCategoria(UUID org, UUID usuario, UUID categoriaId, UUID excluir, boolean conRiesgo, int limite) {
        return jdbc.query(BREVE + " WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.categoria_id = ? AND i.id <> ? ORDER BY i.abierto_at DESC, i.id DESC LIMIT ?",
                breve(conRiesgo), usuario, org, categoriaId, excluir, limite);
    }

    public Optional<Detalle> detalle(UUID org, UUID id) {
        return jdbc.query("""
                SELECT i.id, i.codigo, i.titulo, left(i.descripcion, 1500) AS descripcion, i.estado, c.nombre AS categoria, i.categoria_id, i.abierto_at,
                       i.cerrado_at, i.responsable_id IS NOT NULL AS con_resp, a.nombre AS activo, a.tipo AS activo_tipo
                  FROM incidentes i
                  LEFT JOIN categorias_incidente c ON c.organizacion_id = i.organizacion_id AND c.id = i.categoria_id AND c.deleted_at IS NULL
                  LEFT JOIN activos a ON a.organizacion_id = i.organizacion_id AND a.id = i.activo_principal_id AND a.deleted_at IS NULL
                 WHERE i.organizacion_id = ? AND i.id = ? AND i.deleted_at IS NULL
                """, (rs, n) -> new Detalle(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"), rs.getString("descripcion"),
                rs.getString("estado"), rs.getString("categoria"), rs.getObject("categoria_id", UUID.class), t(rs, "abierto_at"), t(rs, "cerrado_at"),
                rs.getBoolean("con_resp"), rs.getString("activo"), rs.getString("activo_tipo")), org, id).stream().findFirst();
    }

    /** Senales de la organizacion por estado (pantalla de senales; sin contenido). */
    public List<Conteo> senalesPorEstado(UUID org) {
        return jdbc.query("SELECT estado, count(*) AS total FROM senales WHERE organizacion_id = ? AND deleted_at IS NULL GROUP BY estado ORDER BY estado",
                (rs, n) -> new Conteo(rs.getString("estado"), rs.getInt("total")), org);
    }

    /** Senales PENDIENTES con el mismo titulo y origen, como un solo grupo (cientos de alertas repetidas no ocupan cientos de lineas). */
    public record GrupoSenal(String fuenteTipo, String titulo, int total, Integer severidad, Instant ultima, String equipos) {
    }

    public List<GrupoSenal> senalesPendientesAgrupadas(UUID org, int limite) {
        return jdbc.query("""
                SELECT s.fuente_tipo, s.titulo, count(*) AS total, max(s.severidad_tecnica) AS severidad, max(s.fecha_evento) AS ultima,
                       left(string_agg(DISTINCT w.wazuh_agent_name, ', '), 120) AS equipos
                  FROM senales s
                  LEFT JOIN senales_wazuh w ON w.organizacion_id = s.organizacion_id AND w.senal_id = s.id
                 WHERE s.organizacion_id = ? AND s.deleted_at IS NULL AND s.estado = 'PENDIENTE' AND """ + com.incidesec.backend.senales.repositorio.RelevanciaSql.expresion("s") + """
                 GROUP BY s.fuente_tipo, s.titulo
                 ORDER BY max(s.severidad_tecnica) DESC NULLS LAST, count(*) DESC, max(s.fecha_evento) DESC, s.titulo LIMIT ?
                """, (rs, n) -> new GrupoSenal(rs.getString("fuente_tipo"), rs.getString("titulo"), rs.getInt("total"), (Integer) rs.getObject("severidad"),
                t(rs, "ultima"), rs.getString("equipos")), org, limite);
    }

    /** Senal de la pantalla de detalle, con los mismos hechos tecnicos que la interfaz muestra sin SENALES_LEER_CONTENIDO. */
    public record SenalEnPantalla(String fuenteTipo, String fuenteClave, String titulo, String descripcion, Integer severidad, String estado, Instant fechaEvento,
            Instant recibidaAt, String reglaId, Integer reglaNivel, String agenteId, String agenteNombre, String eventoWindows, String canalWindows,
            String amenazaDefender, String accionSmtp, String accionRspamd, String spf, String dkim, String dmarc) {
    }

    /** Campos tecnicos del correo de una senal de ESTA organizacion (etiqueta -> valor; null = no disponible en el registro). Vacio si no hay fila. */
    public java.util.Map<String, String> correoTecnico(UUID org, UUID id) {
        var l = jdbc.query("""
                SELECT smtp_queue_id, smtp_sesion_id, message_id, remitente, destinatario, asunto, estado_relay, codigo_respuesta_smtp, motivo_tecnico,
                       referencia_log, registrada_at, simbolos_rspamd::text AS simbolos
                  FROM senales_correo WHERE organizacion_id = ? AND senal_id = ?""", (rs, n) -> {
            var m = new java.util.LinkedHashMap<String, String>();
            m.put("cola", rs.getString("smtp_queue_id"));
            m.put("sesion SMTP", rs.getString("smtp_sesion_id"));
            m.put("Message-ID", rs.getString("message_id"));
            m.put("remitente (sobre)", rs.getString("remitente"));
            m.put("destinatario", rs.getString("destinatario"));
            m.put("asunto", rs.getString("asunto"));
            m.put("estado de relay", rs.getString("estado_relay"));
            m.put("codigo SMTP", rs.getObject("codigo_respuesta_smtp") == null ? null : String.valueOf(rs.getInt("codigo_respuesta_smtp")));
            m.put("motivo tecnico", rs.getString("motivo_tecnico"));
            m.put("referencia de log", rs.getString("referencia_log"));
            m.put("registrado (hora de Bolivia)", t(rs, "registrada_at") == null ? null : java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy hh:mm:ss a", java.util.Locale.ENGLISH).format(t(rs, "registrada_at").atZone(java.time.ZoneId.of("America/La_Paz"))));
            String sim = rs.getString("simbolos");
            m.put("simbolos tecnicos del motor", sim == null || sim.equals("[]") ? null : sim);
            return m;
        }, org, id);
        if (l.isEmpty()) return java.util.Map.of();
        var m = l.get(0);
        jdbc.query("""
                SELECT estado, categoria, veredicto, version_motor, motivos::text AS motivos FROM evaluaciones_correo
                 WHERE organizacion_id = ? AND senal_id = ? ORDER BY creada_at DESC LIMIT 1""", rs -> {
            m.put("evaluacion del motor: estado", rs.getString("estado"));
            m.put("evaluacion del motor: categoria", rs.getString("categoria"));
            m.put("evaluacion del motor: veredicto", rs.getString("veredicto"));
            m.put("evaluacion del motor: motivos (codigos)", rs.getString("motivos"));
            m.put("version del motor", rs.getString("version_motor"));
        }, org, id);
        // Secuencia temporal: la evaluacion es una foto del momento de la decision; la liberacion/retencion posterior son ordenes distintas. Sin esto el modelo mezclaba tiempos.
        jdbc.query("SELECT to_char(decidida_at AT TIME ZONE 'America/La_Paz', 'DD/MM/YYYY HH12:MI:SS AM') AS d FROM evaluaciones_correo WHERE organizacion_id = ? AND senal_id = ? ORDER BY creada_at DESC LIMIT 1",
                rs -> { m.put("evaluacion del motor: decidida (hora de Bolivia; es una foto de ESE momento)", rs.getString("d")); }, org, id);
        String cola = m.get("cola");
        if (cola != null) {
            var ordenes = jdbc.queryForList("SELECT tipo || ' ' || estado || ' solicitada ' || to_char(solicitada_at AT TIME ZONE 'America/La_Paz', 'DD/MM/YYYY HH12:MI:SS AM') || coalesce(' resultado ' || resultado_codigo, '')"
                    + " FROM ordenes_correo WHERE organizacion_id = ? AND smtp_queue_id = ? ORDER BY solicitada_at LIMIT 6", String.class, org, cola);
            m.put("ordenes de liberacion/retencion posteriores (cronologico, hora de Bolivia)", ordenes.isEmpty() ? "ninguna" : String.join("; ", ordenes));
        }
        return m;
    }

    /** INFORMATIVA | SOSPECHOSA | ALTA de una senal Wazuh de ESTA organizacion (mismas reglas que la bandeja); null si no es Wazuh o no existe. */
    public String nivelSospecha(UUID org, UUID id) {
        var l = jdbc.queryForList("SELECT " + com.incidesec.backend.senales.repositorio.RelevanciaSql.nivel("s") + " FROM senales s WHERE s.organizacion_id = ? AND s.id = ? AND s.deleted_at IS NULL", String.class, org, id);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Resultado del ciclo de incidentes automaticos de Wazuh para la senal (auditoria WAZUH_AUTOMATIZACION_EVALUADA): "OMITIDA:SEVERIDAD_INSUFICIENTE", "CREADO", "AGRUPADO"...; null si aun no se evaluo. */
    public String evaluacionAutomatica(UUID org, UUID id) {
        var l = jdbc.queryForList("SELECT despues->>'resultado' || coalesce(':' || (despues->>'motivo'), '') FROM eventos_auditoria WHERE organizacion_id = ? AND entidad = 'senal' AND entidad_id = ?"
                + " AND accion = 'WAZUH_AUTOMATIZACION_EVALUADA' ORDER BY creado_at DESC LIMIT 1", String.class, org, id);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Vacio si la senal no existe, esta borrada o es de otra organizacion. contenido: SENALES_LEER_CONTENIDO (sin el, la descripcion no se lee). */
    public Optional<SenalEnPantalla> senal(UUID org, UUID id, boolean contenido) {
        return jdbc.query("""
                SELECT s.fuente_tipo, s.fuente_clave, s.titulo, CASE WHEN ?::boolean THEN left(s.descripcion, 1500) END AS descripcion, s.severidad_tecnica,
                       s.estado, s.fecha_evento, s.recibida_at, w.wazuh_rule_id, w.wazuh_rule_level, w.wazuh_agent_id, w.wazuh_agent_name,
                       w.windows_event_id, w.windows_channel, w.defender_amenaza, c.accion_smtp, c.accion_rspamd, c.resultado_spf, c.resultado_dkim,
                       c.resultado_dmarc
                  FROM senales s
                  LEFT JOIN senales_wazuh w ON w.organizacion_id = s.organizacion_id AND w.senal_id = s.id
                  LEFT JOIN senales_correo c ON c.organizacion_id = s.organizacion_id AND c.senal_id = s.id
                 WHERE s.organizacion_id = ? AND s.id = ? AND s.deleted_at IS NULL AND (""" + com.incidesec.backend.senales.repositorio.RelevanciaSql.visible("s") + ")", (rs, n) -> new SenalEnPantalla(rs.getString("fuente_tipo"), rs.getString("fuente_clave"), rs.getString("titulo"), rs.getString("descripcion"),
                (Integer) rs.getObject("severidad_tecnica"), rs.getString("estado"), t(rs, "fecha_evento"), t(rs, "recibida_at"), rs.getString("wazuh_rule_id"),
                (Integer) rs.getObject("wazuh_rule_level"), rs.getString("wazuh_agent_id"), rs.getString("wazuh_agent_name"), rs.getString("windows_event_id"),
                rs.getString("windows_channel"), rs.getString("defender_amenaza"), rs.getString("accion_smtp"), rs.getString("accion_rspamd"),
                rs.getString("resultado_spf"), rs.getString("resultado_dkim"), rs.getString("resultado_dmarc")), contenido, org, id).stream().findFirst();
    }

    public record Repeticion(int total, int ultimas24h, Instant primera, Instant ultima) {
    }

    /** Otras senales de la organizacion con el mismo titulo y origen (coincidencia exacta; no es similitud semantica). */
    public Repeticion senalesIguales(UUID org, UUID id, String fuenteTipo, String titulo) {
        return jdbc.queryForObject("""
                SELECT count(*) AS total, count(*) FILTER (WHERE fecha_evento > now() - interval '24 hours') AS recientes, min(fecha_evento) AS primera,
                       max(fecha_evento) AS ultima
                  FROM senales WHERE organizacion_id = ? AND deleted_at IS NULL AND fuente_tipo = ? AND titulo = ? AND id <> ?
                """, (rs, n) -> new Repeticion(rs.getInt("total"), rs.getInt("recientes"), t(rs, "primera"), t(rs, "ultima")), org, fuenteTipo, titulo, id);
    }

    public List<IncidenteBreve> incidentesDeSenal(UUID org, UUID usuario, boolean conRiesgo, UUID senalId, int limite) {
        return jdbc.query(BREVE + """
                  JOIN incidente_senal x ON x.organizacion_id = i.organizacion_id AND x.incidente_id = i.id
                 WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND x.senal_id = ? ORDER BY x.vinculada_at DESC, i.id LIMIT ?
                """, breve(conRiesgo), usuario, org, senalId, limite);
    }

    /** Ultima evaluacion de riesgo con sus factores y justificacion (acotada), y cuantas evaluaciones tiene el incidente. */
    public record RiesgoDetalle(String nivel, int probabilidad, int impacto, int valor, String justificacion, Instant evaluadaAt, int evaluaciones) {
    }

    public Optional<RiesgoDetalle> riesgo(UUID org, UUID incidenteId) {
        return jdbc.query("""
                SELECT e.nivel, e.probabilidad, e.impacto, e.valor, left(e.justificacion, 600) AS justificacion, e.evaluada_at,
                       (SELECT count(*) FROM evaluaciones_riesgo x WHERE x.organizacion_id = e.organizacion_id AND x.incidente_id = e.incidente_id) AS evaluaciones
                  FROM evaluaciones_riesgo e WHERE e.organizacion_id = ? AND e.incidente_id = ? ORDER BY e.evaluada_at DESC, e.id DESC LIMIT 1
                """, (rs, n) -> new RiesgoDetalle(rs.getString("nivel"), rs.getInt("probabilidad"), rs.getInt("impacto"), rs.getInt("valor"),
                rs.getString("justificacion"), t(rs, "evaluada_at"), rs.getInt("evaluaciones")), org, incidenteId).stream().findFirst();
    }

    public List<SenalBreve> senalesDe(UUID org, UUID incidenteId, int limite) {
        return jdbc.query("""
                SELECT s.fuente_tipo, s.titulo, s.severidad_tecnica, s.estado, s.recibida_at
                  FROM incidente_senal x JOIN senales s ON s.organizacion_id = x.organizacion_id AND s.id = x.senal_id AND s.deleted_at IS NULL
                 WHERE x.organizacion_id = ? AND x.incidente_id = ? ORDER BY s.recibida_at DESC, s.id DESC LIMIT ?
                """, (rs, n) -> new SenalBreve(rs.getString("fuente_tipo"), rs.getString("titulo"), (Integer) rs.getObject("severidad_tecnica"),
                rs.getString("estado"), t(rs, "recibida_at")), org, incidenteId, limite);
    }
}
