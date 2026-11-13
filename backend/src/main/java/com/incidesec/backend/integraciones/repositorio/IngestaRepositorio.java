package com.incidesec.backend.integraciones.repositorio;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Acceso JDBC a senales y ejecuciones_ingesta. Toda consulta lleva organizacion_id. La deduplicacion la hace el indice unico de la BD. */
@Repository
public class IngestaRepositorio {

    public record Ejecucion(UUID id, UUID correlacionId, String estado, int recibidos, int registrados, int duplicados, int fallidos) {
    }

    private final JdbcTemplate jdbc;

    public IngestaRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Crea la ejecucion. Con clave de idempotencia ya usada por la misma fuente devuelve vacio (el conflicto espera al commit
     * de la transaccion concurrente, de modo que despues {@link #porIdempotencia} ya ve su resultado final).
     */
    public Optional<Ejecucion> iniciar(UUID org, UUID fuenteId, String idempotenciaClave) {
        return jdbc.query("""
                INSERT INTO ejecuciones_ingesta (organizacion_id, fuente_id, idempotencia_clave) VALUES (?, ?, ?)
                ON CONFLICT (organizacion_id, fuente_id, idempotencia_clave) WHERE idempotencia_clave IS NOT NULL DO NOTHING
                RETURNING id, correlacion_id
                """, (rs, n) -> new Ejecucion(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), "INICIADA", 0, 0, 0, 0),
                org, fuenteId, idempotenciaClave).stream().findFirst();
    }

    public Optional<Ejecucion> porIdempotencia(UUID org, UUID fuenteId, String idempotenciaClave) {
        return jdbc.query("""
                SELECT id, correlacion_id, estado, recibidos, registrados, duplicados, fallidos FROM ejecuciones_ingesta
                 WHERE organizacion_id = ? AND fuente_id = ? AND idempotencia_clave = ?
                """, (rs, n) -> new Ejecucion(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4),
                rs.getInt(5), rs.getInt(6), rs.getInt(7)), org, fuenteId, idempotenciaClave).stream().findFirst();
    }

    public void finalizar(UUID org, UUID ejecucionId, String estado, int recibidos, int registrados, int duplicados, int fallidos) {
        jdbc.update("""
                UPDATE ejecuciones_ingesta SET estado = ?, recibidos = ?, registrados = ?, duplicados = ?, fallidos = ?, finalizada_at = now()
                 WHERE organizacion_id = ? AND id = ?
                """, estado, recibidos, registrados, duplicados, fallidos, org, ejecucionId);
    }

    /** Actividad de una fuente: fecha de la ultima ejecucion con eventos recibidos y eventos recibidos desde `desde`. */
    public record Actividad(Instant ultimoEvento, long recientes) {
    }

    public Actividad actividad(UUID org, UUID fuenteId, Instant desde) {
        return jdbc.queryForObject("""
                SELECT max(iniciada_at) FILTER (WHERE recibidos > 0) AS ultima,
                       coalesce(sum(recibidos) FILTER (WHERE iniciada_at >= ?), 0) AS recientes
                  FROM ejecuciones_ingesta
                 WHERE organizacion_id = ? AND fuente_id = ? AND estado IN ('COMPLETADA', 'PARCIAL')
                """, (rs, n) -> new Actividad(rs.getObject("ultima", java.time.OffsetDateTime.class) == null ? null
                        : rs.getObject("ultima", java.time.OffsetDateTime.class).toInstant(), rs.getLong("recientes")),
                java.sql.Timestamp.from(desde), org, fuenteId);
    }

    /** Cursor de la ultima pagina PULL guardada de la fuente (cursor_final de la ejecucion mas reciente que lo tenga). */
    public Optional<String> ultimoCursor(UUID org, UUID fuenteId) {
        return jdbc.query("""
                SELECT cursor_final FROM ejecuciones_ingesta WHERE organizacion_id = ? AND fuente_id = ? AND cursor_final IS NOT NULL
                 ORDER BY iniciada_at DESC, id DESC LIMIT 1
                """, (rs, n) -> rs.getString(1), org, fuenteId).stream().findFirst();
    }

    public void fijarCursor(UUID org, UUID ejecucionId, String inicio, String fin) {
        jdbc.update("UPDATE ejecuciones_ingesta SET cursor_inicio = ?, cursor_final = ? WHERE organizacion_id = ? AND id = ?", inicio, fin, org, ejecucionId);
    }

    /** Extension tecnica de una senal Wazuh recien creada (mismo organizacion_id y senal_id; FK compuestas). */
    public void insertarWazuh(UUID org, UUID senalId, UUID fuenteId, String alertaId, String reglaId, Integer nivel, String agenteId,
            String agenteNombre, String eventoWindows, String canalWindows, String amenaza, String ipOrigen, String documentoId, String detalleJson) {
        jdbc.update("""
                INSERT INTO senales_wazuh (organizacion_id, senal_id, fuente_id, wazuh_alert_id, wazuh_rule_id, wazuh_rule_level, wazuh_agent_id,
                       wazuh_agent_name, windows_event_id, windows_channel, defender_amenaza, ip_origen, indexer_documento_id, detalle_tecnico)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::inet, ?, ?::jsonb)
                """, org, senalId, fuenteId, alertaId, reglaId, nivel, agenteId, agenteNombre, eventoWindows, canalWindows, amenaza, ipOrigen,
                documentoId, detalleJson);
    }

    /**
     * Identificadores externos ya registrados de una fuente con fecha_evento en [desde, hasta] (barrido de solape del PULL). Devuelve
     * como maximo max + 1 filas: si llega a max + 1 el llamador sabe que la lista esta incompleta.
     */
    public java.util.List<String> identificadoresEnVentana(UUID org, String fuenteTipo, String fuenteClave, Instant desde, Instant hasta, int max) {
        return jdbc.query("""
                SELECT identificador_externo FROM senales
                 WHERE organizacion_id = ? AND fuente_tipo = ? AND fuente_clave = ? AND identificador_externo IS NOT NULL
                   AND fecha_evento BETWEEN ? AND ?
                 LIMIT ?
                """, (rs, n) -> rs.getString(1), org, fuenteTipo, fuenteClave, java.sql.Timestamp.from(desde), java.sql.Timestamp.from(hasta), max + 1);
    }

    /** Huella guardada de una senal existente; permite distinguir un reenvio identico de un evento distinto con la misma identidad. */
    public Optional<String> hashExistente(UUID org, String fuenteTipo, String fuenteClave, String identificador) {
        return jdbc.query("""
                SELECT btrim(hash_origen) FROM senales
                 WHERE organizacion_id = ? AND fuente_tipo = ? AND fuente_clave = ? AND identificador_externo = ?
                """, (rs, n) -> rs.getString(1), org, fuenteTipo, fuenteClave, identificador).stream().findFirst();
    }

    /** Id de la senal si es nueva; vacio si ya existia (misma organizacion, tipo, clave de fuente e identificador). Atomico ante concurrencia. */
    public Optional<UUID> insertarSiNueva(UUID org, String fuenteTipo, String fuenteClave, String identificador, String titulo, String descripcion,
            Instant fechaEvento, Integer severidad, String hashOrigen, String payloadJson) {
        return jdbc.query("""
                INSERT INTO senales (organizacion_id, fuente_tipo, fuente_clave, identificador_externo, titulo, descripcion,
                       fecha_evento, severidad_tecnica, hash_origen, payload_original)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                ON CONFLICT (organizacion_id, fuente_tipo, fuente_clave, identificador_externo) WHERE identificador_externo IS NOT NULL DO NOTHING
                RETURNING id
                """, (rs, n) -> rs.getObject(1, UUID.class), org, fuenteTipo, fuenteClave, identificador, titulo, descripcion,
                java.sql.Timestamp.from(fechaEvento), severidad, hashOrigen, payloadJson).stream().findFirst();
    }
}
