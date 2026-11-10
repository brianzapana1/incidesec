package com.incidesec.backend.integraciones.repositorio;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Acceso JDBC a senales_correo y adjuntos_correo (extension 1:1 de senales). Toda fila lleva organizacion_id. */
@Repository
public class CorreoRepositorio {

    private final JdbcTemplate jdbc;

    public CorreoRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insertarExtension(UUID org, UUID senalId, UUID fuenteId, String queueId, String sesionId, String messageId, String remitente,
            String destinatario, String asunto, String spf, String dkim, String dmarc, BigDecimal puntuacion, String simbolosJson,
            String accionRspamd, String accionSmtp, Integer codigo, String estadoRelay, String motivo, String referenciaLog, Instant procesadaAt) {
        jdbc.update("""
                INSERT INTO senales_correo (organizacion_id, senal_id, fuente_id, smtp_queue_id, smtp_sesion_id, message_id, remitente,
                       destinatario, asunto, resultado_spf, resultado_dkim, resultado_dmarc, puntuacion_rspamd, simbolos_rspamd,
                       accion_rspamd, accion_smtp, codigo_respuesta_smtp, estado_relay, motivo_tecnico, referencia_log, procesada_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?)
                """, org, senalId, fuenteId, queueId, sesionId, messageId, remitente, destinatario, asunto, spf, dkim, dmarc, puntuacion,
                simbolosJson, accionRspamd, accionSmtp, codigo, estadoRelay, motivo, referenciaLog, Timestamp.from(procesadaAt));
    }

    /**
     * Acciones SMTP de los eventos FILTRADO ya registrados para una cola y destinatario de una fuente. El prefijo es el de la identidad
     * (cola|huella|FILTRADO|); se usa starts_with porque '_' seria comodin en LIKE.
     */
    public java.util.List<String> accionesFiltrado(UUID org, String fuenteClave, String prefijoIdentidad) {
        return jdbc.queryForList("""
                SELECT sc.accion_smtp FROM senales s JOIN senales_correo sc ON sc.organizacion_id = s.organizacion_id AND sc.senal_id = s.id
                 WHERE s.organizacion_id = ? AND s.fuente_tipo = 'CORREO' AND s.fuente_clave = ? AND starts_with(s.identificador_externo, ?)
                """, String.class, org, fuenteClave, prefijoIdentidad);
    }

    /** Solo metadatos: ruta_privada queda NULL porque C3 no preserva contenido de adjuntos. */
    public void insertarAdjunto(UUID org, UUID senalId, String nombreOriginal, String mime, Long tamano, String sha256, String nombreNormalizado) {
        jdbc.update("""
                INSERT INTO adjuntos_correo (organizacion_id, senal_id, nombre_original, mime, tamano_bytes, sha256, nombre_normalizado)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, org, senalId, nombreOriginal, mime, tamano, sha256, nombreNormalizado);
    }
}
