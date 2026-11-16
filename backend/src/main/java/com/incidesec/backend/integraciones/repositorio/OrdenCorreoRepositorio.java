package com.incidesec.backend.integraciones.repositorio;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Acceso JDBC a ordenes_correo (V8, H-13) y a los hechos de senales_correo que las justifican. Toda consulta lleva organizacion_id. */
@Repository
public class OrdenCorreoRepositorio {

    public record Orden(UUID id, UUID fuenteId, UUID senalId, String tipo, String smtpQueueId, String destinatario, String estado, String motivo,
            UUID solicitadaPor, Instant solicitadaAt, UUID decididaPor, Instant decididaAt, String motivoDecision, UUID tomadaPorCredencial,
            Instant tomadaAt, String resultadoCodigo, Instant finalizadaAt) {
    }

    /** Mensaje de correo tal como lo registro el gateway (extension de la senal). */
    public record Mensaje(UUID senalId, UUID fuenteId, String smtpQueueId, String destinatario, String accionSmtp, String fase, Instant fechaEvento) {
    }

    /** Retenido: ultimo FILTRADO con RETENER de una cola y destinatario, con la orden mas reciente y si hay entrega confirmada posterior. */
    public record Retenido(UUID senalId, UUID fuenteId, String smtpQueueId, Instant fechaEvento, java.math.BigDecimal puntuacionRspamd, String accionRspamd,
            String remitente, String destinatario, String asunto, UUID ordenId, String ordenTipo, String ordenEstado, boolean entregaConfirmada) {
    }

    private static final String SELECT = """
            SELECT id, fuente_id, senal_id, tipo, smtp_queue_id, destinatario, estado, motivo, solicitada_por, solicitada_at, decidida_por, decidida_at,
                   motivo_decision, tomada_por_credencial, tomada_at, resultado_codigo, finalizada_at
              FROM ordenes_correo
            """;

    private static final RowMapper<Orden> MAPA = (rs, n) -> new Orden(rs.getObject("id", UUID.class), rs.getObject("fuente_id", UUID.class),
            rs.getObject("senal_id", UUID.class), rs.getString("tipo"), rs.getString("smtp_queue_id"), rs.getString("destinatario"), rs.getString("estado"),
            rs.getString("motivo"), rs.getObject("solicitada_por", UUID.class), t(rs, "solicitada_at"), rs.getObject("decidida_por", UUID.class),
            t(rs, "decidida_at"), rs.getString("motivo_decision"), rs.getObject("tomada_por_credencial", UUID.class), t(rs, "tomada_at"),
            rs.getString("resultado_codigo"), t(rs, "finalizada_at"));

    private final JdbcTemplate jdbc;

    public OrdenCorreoRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant t(java.sql.ResultSet rs, String c) throws java.sql.SQLException {
        OffsetDateTime v = rs.getObject(c, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    /** Extension de correo de una senal vigente de la organizacion (bloqueada: serializa ordenes concurrentes sobre el mismo mensaje). */
    public Optional<Mensaje> mensaje(UUID org, UUID senalId) {
        return jdbc.query("""
                SELECT c.senal_id, c.fuente_id, c.smtp_queue_id, c.destinatario, c.accion_smtp, s.payload_original->>'fase' AS fase, s.fecha_evento
                  FROM senales_correo c JOIN senales s ON s.organizacion_id = c.organizacion_id AND s.id = c.senal_id AND s.deleted_at IS NULL
                 WHERE c.organizacion_id = ? AND c.senal_id = ? FOR UPDATE OF s
                """, (rs, n) -> new Mensaje(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6), t(rs, "fecha_evento")), org, senalId).stream().findFirst();
    }

    /** Existencia sin bloqueo (apta para transacciones de solo lectura). */
    public boolean existeMensaje(UUID org, UUID senalId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM senales_correo c JOIN senales s ON s.organizacion_id = c.organizacion_id AND s.id = c.senal_id
                 WHERE c.organizacion_id = ? AND c.senal_id = ? AND s.deleted_at IS NULL)
                """, Boolean.class, org, senalId));
    }

    /** Hay una entrega confirmada (status=sent) de esa cola y destinatario posterior al hecho de la senal. */
    public boolean entregado(UUID org, UUID fuenteId, String cola, String destinatario, Instant desde) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM senales_correo c JOIN senales s ON s.organizacion_id = c.organizacion_id AND s.id = c.senal_id
                 WHERE c.organizacion_id = ? AND c.fuente_id = ? AND c.smtp_queue_id = ? AND c.destinatario IS NOT DISTINCT FROM ?
                   AND c.estado_relay = 'ENTREGADO' AND s.fecha_evento >= ?)
                """, Boolean.class, org, fuenteId, cola, destinatario, java.sql.Timestamp.from(desde)));
    }

    public boolean liberacionEjecutada(UUID org, UUID senalId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM ordenes_correo WHERE organizacion_id = ? AND senal_id = ? AND tipo = 'LIBERAR' AND estado = 'EJECUTADA')",
                Boolean.class, org, senalId));
    }

    public UUID insertar(UUID org, UUID fuenteId, UUID senalId, String tipo, String cola, String destinatario, String estado, String motivo, UUID usuario) {
        return jdbc.queryForObject("""
                INSERT INTO ordenes_correo (organizacion_id, fuente_id, senal_id, tipo, smtp_queue_id, destinatario, estado, motivo, solicitada_por)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, UUID.class, org, fuenteId, senalId, tipo, cola, destinatario, estado, motivo, usuario);
    }

    public Optional<Orden> bloquear(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND id = ? FOR UPDATE", MAPA, org, id).stream().findFirst();
    }

    public Optional<Orden> deFuente(UUID org, UUID fuenteId, UUID id) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND fuente_id = ? AND id = ? FOR UPDATE", MAPA, org, fuenteId, id).stream().findFirst();
    }

    public void decidir(UUID org, UUID id, String estado, UUID usuario, String motivo) {
        jdbc.update("""
                UPDATE ordenes_correo SET estado = ?, decidida_por = ?, decidida_at = now(), motivo_decision = ?,
                       finalizada_at = CASE WHEN ? = 'RECHAZADA' THEN now() END
                 WHERE organizacion_id = ? AND id = ?
                """, estado, usuario, motivo, estado, org, id);
    }

    /**
     * Ordenes que el gateway de ESA fuente debe ejecutar: las APROBADA (pasan a EN_PROCESO a nombre de esa credencial) y las EN_PROCESO que ya
     * tomo esa misma credencial (reintento tras una confirmacion perdida). Las tomadas por otra credencial no se entregan.
     */
    public List<Orden> tomar(UUID org, UUID fuenteId, UUID credencial) {
        List<Orden> l = jdbc.query(SELECT + """
                 WHERE organizacion_id = ? AND fuente_id = ?
                   AND (estado = 'APROBADA' OR (estado = 'EN_PROCESO' AND tomada_por_credencial = ?))
                 ORDER BY solicitada_at, id LIMIT 50 FOR UPDATE
                """, MAPA, org, fuenteId, credencial);
        l.stream().filter(o -> o.estado().equals("APROBADA")).forEach(o -> jdbc.update(
                "UPDATE ordenes_correo SET estado = 'EN_PROCESO', tomada_por_credencial = ?, tomada_at = now() WHERE organizacion_id = ? AND id = ?",
                credencial, org, o.id()));
        return l;
    }

    public void finalizar(UUID org, UUID id, String estado, String codigo) {
        jdbc.update("UPDATE ordenes_correo SET estado = ?, resultado_codigo = ?, finalizada_at = now() WHERE organizacion_id = ? AND id = ?",
                estado, codigo, org, id);
    }

    public record Expirada(UUID id, UUID senalId, String tipo) {
    }

    /**
     * Cancela (CANCELADA, codigo EXPIRADA) las ordenes abiertas que nadie cerro, para que no bloqueen ux_ordenes_correo_abierta ni se ejecute
     * una aprobacion vieja: SOLICITADA tras {@code horas}; APROBADA (aun no tomada por el gateway) tras {@code minutosAprobada}. EN_PROCESO
     * nunca expira: el gateway puede haber ejecutado postsuper y su resultado debe poder registrarse.
     * {@code fuenteId} y {@code senalId} son filtros opcionales.
     */
    public List<Expirada> expirar(UUID org, UUID fuenteId, UUID senalId, int horas, int minutosAprobada) {
        return jdbc.query("""
                UPDATE ordenes_correo SET estado = 'CANCELADA', resultado_codigo = 'EXPIRADA', finalizada_at = now()
                 WHERE organizacion_id = ? AND (?::uuid IS NULL OR fuente_id = ?::uuid) AND (?::uuid IS NULL OR senal_id = ?::uuid)
                   AND ((estado = 'SOLICITADA' AND solicitada_at < now() - ? * interval '1 hour')
                     OR (estado = 'APROBADA' AND COALESCE(decidida_at, solicitada_at) < now() - ? * interval '1 minute'))
                RETURNING id, senal_id, tipo
                """, (rs, n) -> new Expirada(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)),
                org, fuenteId, fuenteId, senalId, senalId, horas, minutosAprobada);
    }

    /** Cancelacion manual de una orden que aun no tomo el gateway (SOLICITADA o APROBADA); no toca decidida_por (cuatro ojos). */
    public void cancelar(UUID org, UUID id) { // el motivo queda solo en la auditoria (motivo_decision es de la aprobacion o rechazo)
        jdbc.update("UPDATE ordenes_correo SET estado = 'CANCELADA', resultado_codigo = 'CANCELADA', finalizada_at = now() "
                + "WHERE organizacion_id = ? AND id = ?", org, id);
    }

    public List<Orden> deSenal(UUID org, UUID senalId) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND senal_id = ? ORDER BY solicitada_at DESC, id LIMIT 50", MAPA, org, senalId);
    }

    public List<Orden> listar(UUID org, String estado, int limite) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND (?::text IS NULL OR estado = ?) ORDER BY solicitada_at DESC, id LIMIT ?",
                MAPA, org, estado, estado, limite);
    }

    /** Mensajes cuyo ultimo hecho registrado por el gateway es una retencion (RETENER), con su orden mas reciente. */
    public List<Retenido> retenidos(UUID org, boolean contenido, int limite) {
        return jdbc.query("""
                SELECT c.senal_id, c.fuente_id, c.smtp_queue_id, s.fecha_evento, c.puntuacion_rspamd, c.accion_rspamd,
                       CASE WHEN ? THEN c.remitente END, CASE WHEN ? THEN c.destinatario END, CASE WHEN ? THEN c.asunto END,
                       o.id, o.tipo, o.estado,
                       EXISTS (SELECT 1 FROM senales_correo e JOIN senales se ON se.organizacion_id = e.organizacion_id AND se.id = e.senal_id
                                WHERE e.organizacion_id = c.organizacion_id AND e.fuente_id = c.fuente_id AND e.smtp_queue_id = c.smtp_queue_id
                                  AND e.destinatario IS NOT DISTINCT FROM c.destinatario AND e.estado_relay = 'ENTREGADO' AND se.fecha_evento >= s.fecha_evento)
                  FROM senales_correo c
                  JOIN senales s ON s.organizacion_id = c.organizacion_id AND s.id = c.senal_id AND s.deleted_at IS NULL
                  LEFT JOIN LATERAL (SELECT id, tipo, estado FROM ordenes_correo x WHERE x.organizacion_id = c.organizacion_id AND x.senal_id = c.senal_id
                                      ORDER BY x.solicitada_at DESC LIMIT 1) o ON true
                 WHERE c.organizacion_id = ? AND c.accion_smtp = 'RETENER' AND c.smtp_queue_id IS NOT NULL
                 ORDER BY s.fecha_evento DESC LIMIT ?
                """, (rs, n) -> new Retenido(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), t(rs, "fecha_evento"),
                rs.getBigDecimal(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getObject(10, UUID.class), rs.getString(11),
                rs.getString(12), rs.getBoolean(13)), contenido, contenido, contenido, org, limite);
    }
}
