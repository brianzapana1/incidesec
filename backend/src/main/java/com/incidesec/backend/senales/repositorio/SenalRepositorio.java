package com.incidesec.backend.senales.repositorio;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.incidesec.backend.senales.web.dto.SenalDtos.AdjuntoMeta;
import com.incidesec.backend.senales.web.dto.SenalDtos.Asociacion;
import com.incidesec.backend.senales.web.dto.SenalDtos.EventoHistorial;
import com.incidesec.backend.senales.web.dto.SenalDtos.SenalResumen;

/**
 * Acceso JDBC a senales, incidente_senal y su extension tecnica. Toda consulta lleva organizacion_id y excluye senales con deleted_at.
 * Los filtros se arman con parametros (nunca se concatena un valor del cliente); el texto de busqueda se escapa para LIKE.
 */
@Repository
public class SenalRepositorio {

    /** Criterios de la bandeja; los nulos no filtran. texto ya viene escapado para LIKE ... ESCAPE '\'. */
    public record Filtro(String fuenteTipo, String fuenteClave, String estado, Instant desde, Instant hasta, Integer severidadMin,
            Integer severidadMax, String texto, boolean soloTitulo, boolean soloRelevantes, String sospecha) {
    }

    public record Fila(UUID id, String estado) {
    }

    public record Cabecera(UUID id, String fuenteTipo, String fuenteClave, String identificadorExterno, String titulo, String descripcion,
            Instant fechaEvento, Instant recibidaAt, Integer severidadTecnica, String estado, String hashOrigen, String payload) {
    }

    private static final String RESUMEN = """
            SELECT s.id, s.fuente_tipo, s.fuente_clave, s.titulo, s.fecha_evento, s.recibida_at, s.severidad_tecnica, s.estado,
                   (SELECT count(*) FROM incidente_senal i JOIN incidentes inc ON inc.organizacion_id = i.organizacion_id AND inc.id = i.incidente_id AND inc.deleted_at IS NULL WHERE i.organizacion_id = s.organizacion_id AND i.senal_id = s.id) AS asociaciones,
                   """ + RelevanciaSql.visible("s") + " AS relevante, " + RelevanciaSql.nivel("s") + " AS sospecha, " + """
                   ec.veredicto AS c_veredicto, ec.categoria AS c_categoria, ec.gateway_estado AS c_gateway, ec.ia AS c_ia, ec.motivos AS c_motivos
              FROM senales s
              LEFT JOIN LATERAL (SELECT ev.veredicto, ev.categoria, ev.gateway_estado,
                                        CASE WHEN ev.resultado_clasificador IS NULL THEN NULL WHEN jsonb_exists(ev.resultado_clasificador, 'categoria') THEN ev.resultado_clasificador->>'categoria' ELSE 'ABSTIENE' END AS ia,
                                        ARRAY(SELECT jsonb_array_elements_text(ev.motivos) LIMIT 10) AS motivos
                                   FROM senales_correo sc JOIN evaluaciones_correo ev ON ev.organizacion_id = sc.organizacion_id AND ev.fuente_id = sc.fuente_id
                                    AND ev.smtp_queue_id = sc.smtp_queue_id AND ev.estado = 'DECIDIDA'
                                  WHERE s.fuente_tipo = 'CORREO' AND sc.organizacion_id = s.organizacion_id AND sc.senal_id = s.id
                                  ORDER BY ev.creada_at DESC LIMIT 1) ec ON true """;

    private static final RowMapper<SenalResumen> MAPA_RESUMEN = (rs, n) -> new SenalResumen(rs.getObject("id", UUID.class), rs.getString("fuente_tipo"),
            rs.getString("fuente_clave"), rs.getString("titulo"), instante(rs, "fecha_evento"), instante(rs, "recibida_at"),
            (Integer) rs.getObject("severidad_tecnica"), rs.getString("estado"), rs.getInt("asociaciones"), rs.getBoolean("relevante"), rs.getString("sospecha"),
            rs.getString("c_veredicto"), rs.getString("c_categoria"), rs.getString("c_gateway"), rs.getString("c_ia"), motivos(rs));

    private static List<String> motivos(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.sql.Array a = rs.getArray("c_motivos");
        return a == null ? List.of() : List.of((String[]) a.getArray());
    }

    private final JdbcTemplate jdbc;

    public SenalRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant instante(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        return rs.getObject(col, OffsetDateTime.class).toInstant();
    }

    private static void condiciones(Filtro f, StringBuilder sql, List<Object> p) {
        if (f.soloRelevantes()) sql.append(" AND ").append(RelevanciaSql.visible("s"));
        if (f.sospecha() != null) { sql.append(" AND (").append(RelevanciaSql.nivel("s")).append(") = ?"); p.add(f.sospecha()); }
        if (f.fuenteTipo() != null) { sql.append(" AND s.fuente_tipo = ?"); p.add(f.fuenteTipo()); }
        if (f.fuenteClave() != null) { sql.append(" AND s.fuente_clave = ?"); p.add(f.fuenteClave()); }
        if (f.estado() != null) { sql.append(" AND s.estado = ?"); p.add(f.estado()); }
        if (f.desde() != null) { sql.append(" AND s.fecha_evento >= ?"); p.add(Timestamp.from(f.desde())); }
        if (f.hasta() != null) { sql.append(" AND s.fecha_evento <= ?"); p.add(Timestamp.from(f.hasta())); }
        if (f.severidadMin() != null) { sql.append(" AND s.severidad_tecnica >= ?"); p.add(f.severidadMin()); }
        if (f.severidadMax() != null) { sql.append(" AND s.severidad_tecnica <= ?"); p.add(f.severidadMax()); }
        if (f.texto() != null) {
            // sin SENALES_LEER_CONTENIDO la busqueda solo mira el titulo y el identificador de cola (tecnico): buscar en la descripcion, el asunto o el remitente seria un oraculo del contenido
            String cola = " OR EXISTS (SELECT 1 FROM senales_correo bc WHERE bc.organizacion_id = s.organizacion_id AND bc.senal_id = s.id AND bc.smtp_queue_id ILIKE ? ESCAPE '\\')";
            if (f.soloTitulo()) {
                sql.append(" AND (s.titulo ILIKE ? ESCAPE '\\'").append(cola).append(")");
                p.add("%" + f.texto() + "%");
                p.add("%" + f.texto() + "%");
            } else {
                sql.append(" AND (s.titulo ILIKE ? ESCAPE '\\' OR s.descripcion ILIKE ? ESCAPE '\\'").append(cola)
                        .append(" OR EXISTS (SELECT 1 FROM senales_correo bd WHERE bd.organizacion_id = s.organizacion_id AND bd.senal_id = s.id AND (bd.asunto ILIKE ? ESCAPE '\\'"
                                + " OR bd.remitente ILIKE ? ESCAPE '\\' OR bd.destinatario ILIKE ? ESCAPE '\\' OR bd.message_id ILIKE ? ESCAPE '\\')))");
                for (int k = 0; k < 7; k++) p.add("%" + f.texto() + "%");
            }
        }
    }

    public long contar(UUID org, Filtro f) {
        StringBuilder sql = new StringBuilder("SELECT count(*) FROM senales s WHERE s.organizacion_id = ? AND s.deleted_at IS NULL");
        List<Object> p = new ArrayList<>(List.of(org));
        condiciones(f, sql, p);
        return jdbc.queryForObject(sql.toString(), Long.class, p.toArray());
    }

    public List<SenalResumen> buscar(UUID org, Filtro f, int pagina, int tamano) {
        StringBuilder sql = new StringBuilder(RESUMEN).append(" WHERE s.organizacion_id = ? AND s.deleted_at IS NULL");
        List<Object> p = new ArrayList<>(List.of(org));
        condiciones(f, sql, p);
        sql.append(" ORDER BY s.fecha_evento DESC, s.id LIMIT ? OFFSET ?");
        p.add(tamano);
        p.add((long) pagina * tamano);
        return jdbc.query(sql.toString(), MAPA_RESUMEN, p.toArray());
    }

    /** Criterio relevancia-senales-v1 de una senal (la rutinaria solo la ve quien tiene SENALES_LEER_CONTENIDO). */
    public boolean esRelevante(UUID org, UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT " + RelevanciaSql.visible("s") + " FROM senales s WHERE s.organizacion_id = ? AND s.id = ? AND s.deleted_at IS NULL", Boolean.class, org, id));
    }

    public Optional<SenalResumen> resumen(UUID org, UUID id) {
        return jdbc.query(RESUMEN + " WHERE s.organizacion_id = ? AND s.id = ? AND s.deleted_at IS NULL", MAPA_RESUMEN, org, id).stream().findFirst();
    }

    /** Bloquea la senal para serializar cambios de estado y asociaciones concurrentes. */
    public Optional<Fila> bloquear(UUID org, UUID id) {
        return jdbc.query("SELECT id, estado FROM senales WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL FOR UPDATE",
                (rs, n) -> new Fila(rs.getObject(1, UUID.class), rs.getString(2)), org, id).stream().findFirst();
    }

    public void cambiarEstado(UUID org, UUID id, String estado) {
        jdbc.update("UPDATE senales SET estado = ? WHERE organizacion_id = ? AND id = ?", estado, org, id);
    }

    public Optional<Cabecera> cabecera(UUID org, UUID id) {
        return jdbc.query("""
                SELECT id, fuente_tipo, fuente_clave, identificador_externo, titulo, descripcion, fecha_evento, recibida_at, severidad_tecnica,
                       estado, btrim(hash_origen) AS hash_origen, payload_original::text AS payload
                  FROM senales WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL
                """, (rs, n) -> new Cabecera(rs.getObject("id", UUID.class), rs.getString("fuente_tipo"), rs.getString("fuente_clave"),
                rs.getString("identificador_externo"), rs.getString("titulo"), rs.getString("descripcion"), instante(rs, "fecha_evento"),
                instante(rs, "recibida_at"), (Integer) rs.getObject("severidad_tecnica"), rs.getString("estado"), rs.getString("hash_origen"),
                rs.getString("payload")), org, id).stream().findFirst();
    }

    /**
     * Extension de correo como JSON con proyeccion EXPLICITA (no to_jsonb: una columna nueva no debe filtrarse sola a la API).
     * Sin contenido: solo hechos tecnicos. Con contenido (SENALES_LEER_CONTENIDO): ademas remitente, destinatario, asunto, message-id,
     * sesion SMTP, motivo tecnico y referencia de log. null si la senal no es de correo.
     */
    public String extensionCorreo(UUID org, UUID id, boolean contenido) {
        return jdbc.query("""
                SELECT (jsonb_build_object('smtpQueueId', c.smtp_queue_id, 'accionSmtp', c.accion_smtp, 'accionRspamd', c.accion_rspamd,
                        'codigoRespuestaSmtp', c.codigo_respuesta_smtp, 'estadoRelay', c.estado_relay, 'resultadoSpf', c.resultado_spf,
                        'resultadoDkim', c.resultado_dkim, 'resultadoDmarc', c.resultado_dmarc, 'puntuacionRspamd', c.puntuacion_rspamd,
                        'simbolosRspamd', c.simbolos_rspamd, 'procesadaAt', c.procesada_at, 'registradaAt', c.registrada_at)
                    || CASE WHEN ?::boolean THEN jsonb_build_object('smtpSesionId', c.smtp_sesion_id, 'messageId', c.message_id, 'remitente', c.remitente,
                        'destinatario', c.destinatario, 'asunto', c.asunto, 'motivoTecnico', c.motivo_tecnico, 'referenciaLog', c.referencia_log)
                       ELSE '{}'::jsonb END)::text
                  FROM senales_correo c WHERE c.organizacion_id = ? AND c.senal_id = ?
                """, (rs, n) -> rs.getString(1), contenido, org, id).stream().findFirst().orElse(null);
    }

    /** Extension Wazuh con proyeccion explicita; ip de origen, id de documento del Indexer y detalle tecnico solo con contenido. */
    public String extensionWazuh(UUID org, UUID id, boolean contenido) {
        return jdbc.query("""
                SELECT (jsonb_build_object('wazuhAlertId', w.wazuh_alert_id, 'reglaId', w.wazuh_rule_id, 'reglaNivel', w.wazuh_rule_level,
                        'agenteId', w.wazuh_agent_id, 'agenteNombre', w.wazuh_agent_name, 'eventoWindowsId', w.windows_event_id,
                        'canalWindows', w.windows_channel, 'amenazaDefender', w.defender_amenaza, 'indexadaAt', w.indexada_at, 'registradaAt', w.registrada_at)
                    || CASE WHEN ?::boolean THEN jsonb_build_object('ipOrigen', host(w.ip_origen), 'indexerDocumentoId', w.indexer_documento_id,
                        'detalleTecnico', w.detalle_tecnico) ELSE '{}'::jsonb END)::text
                  FROM senales_wazuh w WHERE w.organizacion_id = ? AND w.senal_id = ?
                """, (rs, n) -> rs.getString(1), contenido, org, id).stream().findFirst().orElse(null);
    }

    /** Sin contenido, los nombres de archivo (pueden revelar datos del mensaje) se omiten; mime, tamano y huella se conservan. */
    public List<AdjuntoMeta> adjuntos(UUID org, UUID id, boolean contenido) {
        return jdbc.query("""
                SELECT CASE WHEN ?::boolean THEN nombre_original END, CASE WHEN ?::boolean THEN nombre_normalizado END, mime, tamano_bytes, btrim(sha256)
                  FROM adjuntos_correo WHERE organizacion_id = ? AND senal_id = ? ORDER BY detectado_at, id
                """, (rs, n) -> new AdjuntoMeta(rs.getString(1), rs.getString(2), rs.getString(3), (Long) rs.getObject(4), rs.getString(5)), contenido, contenido, org, id);
    }

    public boolean desasociar(UUID org, UUID incidenteId, UUID senalId) {
        return jdbc.update("DELETE FROM incidente_senal WHERE organizacion_id = ? AND incidente_id = ? AND senal_id = ?", org, incidenteId, senalId) == 1;
    }

    public long contarAsociaciones(UUID org, UUID senalId) {
        return jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE organizacion_id = ? AND senal_id = ?", Long.class, org, senalId);
    }

    public List<Asociacion> asociaciones(UUID org, UUID senalId) {
        return jdbc.query("""
                SELECT i.id, i.codigo, i.titulo, i.estado, l.vinculada_por, l.vinculada_at, l.motivo
                  FROM incidente_senal l JOIN incidentes i ON i.organizacion_id = l.organizacion_id AND i.id = l.incidente_id AND i.deleted_at IS NULL
                 WHERE l.organizacion_id = ? AND l.senal_id = ? ORDER BY l.vinculada_at, i.id
                """, (rs, n) -> new Asociacion(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class),
                instante(rs, "vinculada_at"), rs.getString(7)), org, senalId);
    }

    /** Historial de cambios de la senal (auditoria append-only): accion, actor, fecha y motivo registrado. */
    public List<EventoHistorial> historial(UUID org, UUID senalId) {
        return jdbc.query("""
                SELECT accion, actor_id, creado_at, despues->>'motivo' FROM eventos_auditoria
                 WHERE organizacion_id = ? AND entidad = 'senal' AND entidad_id = ? ORDER BY creado_at, id
                """, (rs, n) -> new EventoHistorial(rs.getString(1), rs.getObject(2, UUID.class), instante(rs, "creado_at"), rs.getString(4)), org, senalId);
    }

    public record IncidenteFila(UUID id, String estado) {
    }

    /** Existencia sin bloqueo (apta para transacciones de solo lectura, donde FOR SHARE no esta permitido). */
    public boolean existeIncidente(UUID org, UUID id) {
        return jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL)", Boolean.class, org, id);
    }

    /** FOR SHARE: bloquea cualquier UPDATE de la fila del incidente (cambio de estado) hasta el commit de la asociacion. */
    public Optional<IncidenteFila> incidente(UUID org, UUID id) {
        return jdbc.query("SELECT id, estado FROM incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL FOR SHARE",
                (rs, n) -> new IncidenteFila(rs.getObject(1, UUID.class), rs.getString(2)), org, id).stream().findFirst();
    }

    public boolean asociar(UUID org, UUID incidenteId, UUID senalId, UUID usuarioId, String motivo) {
        return jdbc.update("""
                INSERT INTO incidente_senal (organizacion_id, incidente_id, senal_id, vinculada_por, motivo) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (organizacion_id, incidente_id, senal_id) DO NOTHING
                """, org, incidenteId, senalId, usuarioId, motivo) == 1;
    }

    public long contarDeIncidente(UUID org, UUID incidenteId) {
        return jdbc.queryForObject("SELECT count(*) FROM incidente_senal l JOIN senales s ON s.organizacion_id = l.organizacion_id AND s.id = l.senal_id "
                + "WHERE l.organizacion_id = ? AND l.incidente_id = ? AND s.deleted_at IS NULL", Long.class, org, incidenteId);
    }

    public List<com.incidesec.backend.senales.web.dto.SenalDtos.SenalDeIncidente> deIncidente(UUID org, UUID incidenteId, int pagina, int tamano) {
        return jdbc.query(RESUMEN.replace("FROM senales s", "FROM senales s JOIN incidente_senal l ON l.organizacion_id = s.organizacion_id AND l.senal_id = s.id")
                .replace("s.estado,", "s.estado, l.vinculada_por, l.vinculada_at, l.motivo,")
                + " WHERE s.organizacion_id = ? AND l.incidente_id = ? AND s.deleted_at IS NULL ORDER BY l.vinculada_at DESC, s.id LIMIT ? OFFSET ?",
                (rs, n) -> new com.incidesec.backend.senales.web.dto.SenalDtos.SenalDeIncidente(MAPA_RESUMEN.mapRow(rs, n),
                        rs.getObject("vinculada_por", UUID.class), instante(rs, "vinculada_at"), rs.getString("motivo")),
                org, incidenteId, tamano, (long) pagina * tamano);
    }
}
