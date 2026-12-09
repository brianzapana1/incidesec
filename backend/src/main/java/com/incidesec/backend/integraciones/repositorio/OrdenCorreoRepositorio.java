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
            Instant tomadaAt, String resultadoCodigo, Instant finalizadaAt, String aprobacion) {
    }

    /** Politica de liberacion de la organizacion (V9): DOBLE por defecto; maxPuntuacion null = sin tope para la liberacion directa. */
    public record Politica(String modo, java.math.BigDecimal maxPuntuacion) {
    }

    /** Mensaje de correo tal como lo registro el gateway (extension de la senal). */
    public record Mensaje(UUID senalId, UUID fuenteId, String smtpQueueId, String destinatario, String accionSmtp, String fase, Instant fechaEvento) {
    }

    /** Retenido: ultimo FILTRADO con RETENER de una cola y destinatario, con la orden mas reciente y si hay entrega confirmada posterior. */
    public record Retenido(UUID senalId, UUID fuenteId, String smtpQueueId, Instant fechaEvento, java.math.BigDecimal puntuacionRspamd, String accionRspamd,
            String remitente, String destinatario, String asunto, UUID ordenId, String ordenTipo, String ordenEstado, boolean entregaConfirmada,
            String fuenteNombre, String motivoTecnico, String politica, Instant retencionDesde) {
    }

    private static final String SELECT = """
            SELECT id, fuente_id, senal_id, tipo, smtp_queue_id, destinatario, estado, motivo, solicitada_por, solicitada_at, decidida_por, decidida_at,
                   motivo_decision, tomada_por_credencial, tomada_at, resultado_codigo, finalizada_at, aprobacion
              FROM ordenes_correo
            """;

    private static final RowMapper<Orden> MAPA = (rs, n) -> new Orden(rs.getObject("id", UUID.class), rs.getObject("fuente_id", UUID.class),
            rs.getObject("senal_id", UUID.class), rs.getString("tipo"), rs.getString("smtp_queue_id"), rs.getString("destinatario"), rs.getString("estado"),
            rs.getString("motivo"), rs.getObject("solicitada_por", UUID.class), t(rs, "solicitada_at"), rs.getObject("decidida_por", UUID.class),
            t(rs, "decidida_at"), rs.getString("motivo_decision"), rs.getObject("tomada_por_credencial", UUID.class), t(rs, "tomada_at"),
            rs.getString("resultado_codigo"), t(rs, "finalizada_at"), rs.getString("aprobacion"));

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

    /**
     * Ultimo resultado de ENTREGA que el gateway informo para esa cola y destinatario desde {@code desde}: ENTREGADO (status=sent), DIFERIDO
     * (status=deferred, Postfix reintenta) o FALLIDO (bounced o expired). null = aun no informo ninguno. Es evidencia del registro de Postfix, no de la orden.
     */
    public String entregaDespues(UUID org, UUID fuenteId, String cola, String destinatario, Instant desde) {
        return jdbc.query("""
                SELECT c.estado_relay FROM senales_correo c JOIN senales s ON s.organizacion_id = c.organizacion_id AND s.id = c.senal_id
                 WHERE c.organizacion_id = ? AND c.fuente_id = ? AND c.smtp_queue_id = ? AND c.destinatario IS NOT DISTINCT FROM ?
                   AND c.estado_relay IN ('ENTREGADO', 'PENDIENTE', 'FALLIDO') AND s.fecha_evento >= ?
                 ORDER BY s.fecha_evento DESC, s.id DESC LIMIT 1
                """, (rs, i) -> switch (rs.getString(1)) { case "ENTREGADO" -> "ENTREGADO"; case "PENDIENTE" -> "DIFERIDO"; default -> "FALLIDO"; },
                org, fuenteId, cola, destinatario, java.sql.Timestamp.from(desde)).stream().findFirst().orElse(null);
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

    /** Liberacion DIRECTA (V9): nace APROBADA, decidida por quien la pide; la base solo lo admite con aprobacion = 'DIRECTA'. */
    public UUID insertarDirecta(UUID org, UUID fuenteId, UUID senalId, String cola, String destinatario, String motivo, UUID usuario) {
        return jdbc.queryForObject("""
                INSERT INTO ordenes_correo (organizacion_id, fuente_id, senal_id, tipo, smtp_queue_id, destinatario, estado, motivo, solicitada_por,
                                            decidida_por, decidida_at, aprobacion)
                VALUES (?, ?, ?, 'LIBERAR', ?, ?, 'APROBADA', ?, ?, ?, now(), 'DIRECTA') RETURNING id
                """, UUID.class, org, fuenteId, senalId, cola, destinatario, motivo, usuario, usuario);
    }

    /** Sin fila de configuracion = DOBLE (el valor por defecto): nunca se asume la liberacion directa. */
    public Politica politica(UUID org) {
        return jdbc.query("SELECT liberacion_correo, liberacion_directa_max_puntuacion FROM configuracion_organizacion WHERE organizacion_id = ?",
                (rs, n) -> new Politica(rs.getString(1), rs.getBigDecimal(2)), org).stream().findFirst().orElse(new Politica("DOBLE", null));
    }

    /** Crea la fila de configuracion si no existia (los demas valores toman su defecto) o cambia solo la politica de liberacion. */
    public void fijarPolitica(UUID org, String modo, java.math.BigDecimal max, UUID usuario) {
        jdbc.update("""
                INSERT INTO configuracion_organizacion (organizacion_id, liberacion_correo, liberacion_directa_max_puntuacion, actualizada_por)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (organizacion_id) DO UPDATE SET liberacion_correo = EXCLUDED.liberacion_correo,
                       liberacion_directa_max_puntuacion = EXCLUDED.liberacion_directa_max_puntuacion, actualizada_por = EXCLUDED.actualizada_por
                """, org, modo, max, usuario);
    }

    /**
     * Puntuacion de Rspamd de ESTA senal retenida (la misma regla que la lista de retenidos): la propia, o la del evento de Rspamd de la misma cola y
     * destinatario dentro de 1 hora de la retencion (Postfix reutiliza identificadores de cola: un evento antiguo no vale). null = desconocida (el tope falla cerrado).
     */
    public java.math.BigDecimal puntuacion(UUID org, UUID senalId) {
        java.util.List<java.math.BigDecimal> l = jdbc.query("""
                SELECT COALESCE(c.puntuacion_rspamd, (SELECT p.puntuacion_rspamd FROM senales_correo p
                         JOIN senales sp ON sp.organizacion_id = p.organizacion_id AND sp.id = p.senal_id
                        WHERE p.organizacion_id = c.organizacion_id AND p.fuente_id = c.fuente_id AND p.smtp_queue_id = c.smtp_queue_id
                          AND p.destinatario IS NOT DISTINCT FROM c.destinatario AND p.senal_id <> c.senal_id AND p.accion_rspamd IS NOT NULL
                          AND sp.fecha_evento BETWEEN s.fecha_evento - interval '1 hour' AND s.fecha_evento + interval '1 hour'
                        ORDER BY sp.fecha_evento DESC LIMIT 1))
                  FROM senales_correo c JOIN senales s ON s.organizacion_id = c.organizacion_id AND s.id = c.senal_id
                 WHERE c.organizacion_id = ? AND c.senal_id = ?
                """, (rs, n) -> rs.getBigDecimal(1), org, senalId);
        return l.isEmpty() ? null : l.get(0); // la lista admite null: Stream.findFirst lanzaria NullPointerException
    }

    public Optional<Orden> bloquear(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND id = ? FOR UPDATE", MAPA, org, id).stream().findFirst();
    }

    public Optional<Orden> deFuente(UUID org, UUID fuenteId, UUID id) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND fuente_id = ? AND id = ? FOR UPDATE", MAPA, org, fuenteId, id).stream().findFirst();
    }

    /** Solo desde SOLICITADA (defensa en profundidad: el servicio ya bloqueo la fila). 0 = otro actor cambio el estado antes. */
    public int decidir(UUID org, UUID id, String estado, UUID usuario, String motivo) {
        return jdbc.update("""
                UPDATE ordenes_correo SET estado = ?, decidida_por = ?, decidida_at = now(), motivo_decision = ?,
                       finalizada_at = CASE WHEN ? = 'RECHAZADA' THEN now() END
                 WHERE organizacion_id = ? AND id = ? AND estado = 'SOLICITADA'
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
                "UPDATE ordenes_correo SET estado = 'EN_PROCESO', tomada_por_credencial = ?, tomada_at = now() WHERE organizacion_id = ? AND id = ? AND estado = 'APROBADA'",
                credencial, org, o.id()));
        return l;
    }

    /** Solo desde EN_PROCESO. 0 = ya no lo estaba. */
    public int finalizar(UUID org, UUID id, String estado, String codigo) {
        return jdbc.update("UPDATE ordenes_correo SET estado = ?, resultado_codigo = ?, finalizada_at = now() WHERE organizacion_id = ? AND id = ? AND estado = 'EN_PROCESO'",
                estado, codigo, org, id);
    }

    public record Expirada(UUID organizacionId, UUID id, UUID senalId, String tipo) {
    }

    /**
     * Cancela (CANCELADA, codigo EXPIRADA) las ordenes abiertas que nadie cerro, para que no bloqueen ux_ordenes_correo_abierta ni se ejecute
     * una aprobacion vieja: SOLICITADA tras {@code horas}; APROBADA (aun no tomada por el gateway) tras {@code minutosAprobada}. EN_PROCESO
     * nunca expira: el gateway puede haber ejecutado postsuper y su resultado debe poder registrarse. {@code org}, {@code fuenteId} y
     * {@code senalId} son filtros opcionales (null = barrido de todas las organizaciones). SKIP LOCKED: nunca espera una fila que otro
     * esta tomando, cancelando o aprobando (sin riesgo de interbloqueo); esa fila se evalua en el siguiente barrido.
     * No existe un estado EXPIRADA en SQL: es CANCELADA con resultado_codigo = 'EXPIRADA'.
     */
    public List<Expirada> expirar(UUID org, UUID fuenteId, UUID senalId, int horas, int minutosAprobada) {
        return jdbc.query("""
                UPDATE ordenes_correo SET estado = 'CANCELADA', resultado_codigo = 'EXPIRADA', finalizada_at = now()
                 WHERE id IN (SELECT id FROM ordenes_correo
                               WHERE (?::uuid IS NULL OR organizacion_id = ?::uuid) AND (?::uuid IS NULL OR fuente_id = ?::uuid)
                                 AND (?::uuid IS NULL OR senal_id = ?::uuid)
                                 AND ((estado = 'SOLICITADA' AND solicitada_at < now() - ? * interval '1 hour')
                                   OR (estado = 'APROBADA' AND COALESCE(decidida_at, solicitada_at) < now() - ? * interval '1 minute'))
                               FOR UPDATE SKIP LOCKED)
                RETURNING organizacion_id, id, senal_id, tipo
                """, (rs, n) -> new Expirada(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4)),
                org, org, fuenteId, fuenteId, senalId, senalId, horas, minutosAprobada);
    }

    /**
     * EN_PROCESO que el gateway tomo hace mas de {@code minutos} y aun no confirmo, y que no se han señalado antes (una sola alerta por orden).
     * No se cancelan ni se re-ejecutan: solo se detectan para alertar y para la reconciliacion manual.
     */
    public List<Expirada> atascadasSinAlerta(int minutos) {
        return jdbc.query("""
                SELECT o.organizacion_id, o.id, o.senal_id, o.tipo FROM ordenes_correo o
                 WHERE o.estado = 'EN_PROCESO' AND o.tomada_at < now() - ? * interval '1 minute'
                   AND NOT EXISTS (SELECT 1 FROM eventos_auditoria a WHERE a.organizacion_id = o.organizacion_id
                                    AND a.accion = 'CORREO_ORDEN_ATASCADA' AND a.despues->>'orden' = o.id::text)
                 ORDER BY o.tomada_at LIMIT 100
                """, (rs, n) -> new Expirada(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4)), minutos);
    }

    /** Cierre manual de una EN_PROCESO atascada con lo que una persona comprobo en el gateway. No ejecuta nada. 0 = ya no estaba EN_PROCESO. */
    public int reconciliar(UUID org, UUID id, String estado) {
        return jdbc.update("UPDATE ordenes_correo SET estado = ?, resultado_codigo = 'RECONCILIADA_MANUAL', finalizada_at = now() "
                + "WHERE organizacion_id = ? AND id = ? AND estado = 'EN_PROCESO'", estado, org, id);
    }

    /** Cancelacion manual de una orden que aun no tomo el gateway (SOLICITADA o APROBADA); no toca decidida_por (cuatro ojos). */
    public int cancelar(UUID org, UUID id) { // el motivo queda solo en la auditoria (motivo_decision es de la aprobacion o rechazo)
        return jdbc.update("UPDATE ordenes_correo SET estado = 'CANCELADA', resultado_codigo = 'CANCELADA', finalizada_at = now() "
                + "WHERE organizacion_id = ? AND id = ? AND estado IN ('SOLICITADA', 'APROBADA')", org, id);
    }

    public List<Orden> deSenal(UUID org, UUID senalId) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND senal_id = ? ORDER BY solicitada_at DESC, id LIMIT 50", MAPA, org, senalId);
    }

    /** Pagina de ordenes, mas recientes primero; el desempate por id hace el orden ESTABLE aunque dos ordenes tengan la misma fecha. */
    public List<Orden> pagina(UUID org, int limite, long desplazamiento) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? ORDER BY solicitada_at DESC, id LIMIT ? OFFSET ?", MAPA, org, limite, desplazamiento);
    }

    public long contar(UUID org) {
        return jdbc.queryForObject("SELECT count(*) FROM ordenes_correo WHERE organizacion_id = ?", Long.class, org);
    }

    /** Posicion (desde 0) de una orden en el orden de la lista; -1 si no existe en ESA organizacion (una orden ajena no se revela). */
    public long posicion(UUID org, UUID id) {
        return jdbc.queryForObject("""
                SELECT CASE WHEN o.id IS NULL THEN -1 ELSE (SELECT count(*) FROM ordenes_correo x WHERE x.organizacion_id = ?
                          AND (x.solicitada_at > o.solicitada_at OR (x.solicitada_at = o.solicitada_at AND x.id < o.id))) END
                  FROM (SELECT 1) d LEFT JOIN ordenes_correo o ON o.organizacion_id = ? AND o.id = ?
                """, Long.class, org, org, id);
    }

    public List<Orden> listar(UUID org, String estado, int limite) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND (?::text IS NULL OR estado = ?) ORDER BY solicitada_at DESC, id LIMIT ?",
                MAPA, org, estado, estado, limite);
    }

    /**
     * Instante UTC desde el que el correo esta retenido, SOLO con evidencia persistida (nunca inventado): el mas antiguo entre la aplicacion efectiva del veredicto
     * RETENER_* por el gateway (evaluaciones_correo.aplicada_at), la recepcion del hecho RETENER del gateway (senales.recibida_at) y la decision INCIERTA
     * (decidida_at). null = sin marca fiable. No cambia con solicitudes, reintentos ni recargas. Los argumentos son alias SQL de organizacion, fuente, cola y senal.
     */
    static String retencionDesdeSql(String org, String fuente, String cola, String senal) {
        String ev = "FROM evaluaciones_correo ev WHERE ev.organizacion_id = " + org + " AND ev.fuente_id = " + fuente + " AND ev.smtp_queue_id = " + cola;
        return "LEAST((SELECT ev.aplicada_at " + ev + " AND ev.estado = 'DECIDIDA' AND ev.veredicto IN ('RETENER_LIBERABLE', 'RETENER_NO_LIBERABLE') AND ev.gateway_estado = 'APLICADO'),"
                + " (SELECT rs.recibida_at FROM senales_correo rc JOIN senales rs ON rs.organizacion_id = rc.organizacion_id AND rs.id = rc.senal_id"
                + " WHERE rc.organizacion_id = " + org + " AND rc.senal_id = " + senal + " AND rc.accion_smtp = 'RETENER'),"
                + " (SELECT ev.decidida_at " + ev + " AND ev.estado = 'INCIERTA'))";
    }

    public Optional<Instant> retencionDesde(UUID org, UUID fuenteId, String cola, UUID senalId) {
        return jdbc.query("SELECT " + retencionDesdeSql("p.o", "p.f", "p.q", "p.s") + " AS desde FROM (SELECT ?::uuid AS o, ?::uuid AS f, ?::text AS q, ?::uuid AS s) p",
                (rs, n) -> t(rs, "desde"), org, fuenteId, cola, senalId)
                .stream().filter(java.util.Objects::nonNull).findFirst();
    }

    /**
     * Cancela las LIBERAR aun NO tomadas (SOLICITADA, APROBADA) cuyo plazo desde la retencion ya vencio en {@code ahora}. EN_PROCESO no se toca (el gateway ya la tomo
     * antes del limite). No hay estado EXPIRADA: CANCELADA con resultado_codigo = 'PLAZO_VENCIDO'. Sin marca temporal fiable no se cancela nada.
     */
    public List<Expirada> vencerPorPlazo(UUID org, UUID fuenteId, UUID senalId, Instant ahora, int horas) {
        return jdbc.query("""
                UPDATE ordenes_correo SET estado = 'CANCELADA', resultado_codigo = 'PLAZO_VENCIDO', finalizada_at = now()
                 WHERE id IN (SELECT x.id FROM ordenes_correo x
                               WHERE x.tipo = 'LIBERAR' AND x.estado IN ('SOLICITADA', 'APROBADA')
                                 AND (?::uuid IS NULL OR x.organizacion_id = ?::uuid) AND (?::uuid IS NULL OR x.fuente_id = ?::uuid) AND (?::uuid IS NULL OR x.senal_id = ?::uuid)
                                 AND @@RETENCION@@ + ? * interval '1 hour' <= ?
                               FOR UPDATE SKIP LOCKED)
                RETURNING organizacion_id, id, senal_id, tipo
                """.replace("@@RETENCION@@", retencionDesdeSql("x.organizacion_id", "x.fuente_id", "x.smtp_queue_id", "x.senal_id")), (rs, n) -> new Expirada(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4)),
                org, org, fuenteId, fuenteId, senalId, senalId, horas, java.sql.Timestamp.from(ahora));
    }

    /** Mensajes cuyo ultimo hecho registrado por el gateway es una retencion (RETENER), con su orden mas reciente. */
    public List<Retenido> retenidos(UUID org, boolean contenido, int limite) {
        // La RETENCION la informa Postfix (milter-hold); la PROPUESTA de Rspamd (accion, puntuacion, asunto, politica aplicada) es otro evento FILTRADO del
        // mismo mensaje y destinatario: se une aqui sin mezclarlos. Nada se inventa: si no llego, queda nulo.
        return jdbc.query("""
                SELECT c.senal_id, c.fuente_id, c.smtp_queue_id, s.fecha_evento, COALESCE(c.puntuacion_rspamd, r.puntuacion_rspamd), COALESCE(c.accion_rspamd, r.accion_rspamd),
                       CASE WHEN ? THEN c.remitente END, CASE WHEN ? THEN c.destinatario END, CASE WHEN ? THEN COALESCE(c.asunto, r.asunto) END,
                       o.id, o.tipo, o.estado,
                       EXISTS (SELECT 1 FROM senales_correo e JOIN senales se ON se.organizacion_id = e.organizacion_id AND se.id = e.senal_id
                                WHERE e.organizacion_id = c.organizacion_id AND e.fuente_id = c.fuente_id AND e.smtp_queue_id = c.smtp_queue_id
                                  AND e.destinatario IS NOT DISTINCT FROM c.destinatario AND e.estado_relay = 'ENTREGADO' AND se.fecha_evento >= s.fecha_evento),
                       f.nombre, c.motivo_tecnico, CASE WHEN r.motivo_tecnico LIKE 'POLITICA %' THEN r.motivo_tecnico END,
                       @@RETENCION@@ AS retencion_desde
                  FROM senales_correo c
                  JOIN senales s ON s.organizacion_id = c.organizacion_id AND s.id = c.senal_id AND s.deleted_at IS NULL
                  LEFT JOIN fuentes_integracion f ON f.organizacion_id = c.organizacion_id AND f.id = c.fuente_id
                  LEFT JOIN LATERAL (SELECT p.accion_rspamd, p.puntuacion_rspamd, p.asunto, p.motivo_tecnico
                                       FROM senales_correo p JOIN senales sp ON sp.organizacion_id = p.organizacion_id AND sp.id = p.senal_id
                                      WHERE p.organizacion_id = c.organizacion_id AND p.fuente_id = c.fuente_id AND p.smtp_queue_id = c.smtp_queue_id
                                        AND p.destinatario IS NOT DISTINCT FROM c.destinatario AND p.senal_id <> c.senal_id AND p.accion_rspamd IS NOT NULL
                                        AND sp.fecha_evento BETWEEN s.fecha_evento - interval '1 hour' AND s.fecha_evento + interval '1 hour'
                                      ORDER BY sp.fecha_evento DESC LIMIT 1) r ON true
                  LEFT JOIN LATERAL (SELECT id, tipo, estado FROM ordenes_correo x WHERE x.organizacion_id = c.organizacion_id AND x.senal_id = c.senal_id
                                      ORDER BY x.solicitada_at DESC LIMIT 1) o ON true
                 WHERE c.organizacion_id = ? AND c.smtp_queue_id IS NOT NULL
                   AND (c.accion_smtp = 'RETENER'
                        OR (s.payload_original->>'fase' = 'FILTRADO' AND EXISTS (SELECT 1 FROM evaluaciones_correo ev
                             WHERE ev.organizacion_id = c.organizacion_id AND ev.fuente_id = c.fuente_id AND ev.smtp_queue_id = c.smtp_queue_id AND ev.estado = 'INCIERTA'))
                        -- S107.14: retencion EFECTIVA decidida despues de la decision tecnica inicial ENTREGAR (retencion preventiva por IA 1, por politica o por evidencia):
                        -- el motor veredicto RETENER_* y el gateway ya lo APLICO. Un veredicto aun PENDIENTE de aplicar no es una retencion fisica y no se lista.
                        OR (s.payload_original->>'fase' = 'FILTRADO' AND EXISTS (SELECT 1 FROM evaluaciones_correo ev
                             WHERE ev.organizacion_id = c.organizacion_id AND ev.fuente_id = c.fuente_id AND ev.smtp_queue_id = c.smtp_queue_id
                               AND ev.estado = 'DECIDIDA' AND ev.veredicto IN ('RETENER_LIBERABLE', 'RETENER_NO_LIBERABLE') AND ev.gateway_estado = 'APLICADO')))
                 ORDER BY s.fecha_evento DESC LIMIT ?
                """.replace("@@RETENCION@@", retencionDesdeSql("c.organizacion_id", "c.fuente_id", "c.smtp_queue_id", "c.senal_id")), (rs, n) -> new Retenido(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), t(rs, "fecha_evento"),
                rs.getBigDecimal(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getObject(10, UUID.class), rs.getString(11),
                rs.getString(12), rs.getBoolean(13), rs.getString(14), rs.getString(15), rs.getString(16), t(rs, "retencion_desde")), contenido, contenido, contenido, org, limite);
    }
}
