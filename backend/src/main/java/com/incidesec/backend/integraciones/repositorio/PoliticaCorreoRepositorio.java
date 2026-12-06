package com.incidesec.backend.integraciones.repositorio;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Acceso JDBC a politicas_correo y despliegues_politica_correo (V1, sin cambio de esquema). Toda consulta lleva organizacion_id y la
 * fuente: una politica de otra organizacion o de otra fuente no existe para el llamador.
 */
@Repository
public class PoliticaCorreoRepositorio {

    public record Politica(UUID id, UUID fuenteId, String codigo, String nombre, String descripcion, int prioridad, String condiciones,
            String accion, boolean activaDeseada, String estado, int version, String hash, Instant aplicadaConfirmadaAt, Integer versionVigente,
            Instant updatedAt) {
    }

    public record Despliegue(UUID id, UUID politicaId, String tipo, String estado, String config, String hashNueva, String hashAnterior,
            UUID solicitadoPor, Instant solicitadaAt, Instant finalizadaAt, String error) {
    }

    /** versionVigente: version del ultimo despliegue CONFIRMADO si fue una publicacion (lo que de verdad aplica el gateway). */
    private static final String SELECT = """
            SELECT p.id, p.fuente_id, p.codigo, p.nombre, p.descripcion, p.prioridad, p.condiciones::text AS cond, p.accion_deseada,
                   p.activa_deseada, p.estado_aplicacion, p.version_politica, btrim(p.hash_configuracion) AS hash, p.aplicada_confirmada_at,
                   (SELECT CASE WHEN d.tipo = 'PUBLICAR' THEN (d.config_solicitada->>'version')::int END FROM despliegues_politica_correo d
                     WHERE d.organizacion_id = p.organizacion_id AND d.politica_id = p.id AND d.estado = 'CONFIRMADO'
                     ORDER BY d.finalizada_at DESC, d.solicitada_at DESC LIMIT 1) AS vigente,
                   p.updated_at
              FROM politicas_correo p
            """;

    private static final RowMapper<Politica> MAPA = (rs, n) -> new Politica(rs.getObject("id", UUID.class), rs.getObject("fuente_id", UUID.class),
            rs.getString("codigo"), rs.getString("nombre"), rs.getString("descripcion"), rs.getInt("prioridad"), rs.getString("cond"),
            rs.getString("accion_deseada"), rs.getBoolean("activa_deseada"), rs.getString("estado_aplicacion"), rs.getInt("version_politica"),
            rs.getString("hash"), instante(rs, "aplicada_confirmada_at"), (Integer) rs.getObject("vigente"), instante(rs, "updated_at"));

    private static final String SELECT_D = """
            SELECT id, politica_id, tipo, estado, config_solicitada::text AS cfg, btrim(hash_config_nueva) AS nueva, btrim(hash_config_anterior) AS anterior,
                   solicitado_por, solicitada_at, finalizada_at, error_redactado
              FROM despliegues_politica_correo
            """;

    private static final RowMapper<Despliegue> MAPA_D = (rs, n) -> new Despliegue(rs.getObject("id", UUID.class), rs.getObject("politica_id", UUID.class),
            rs.getString("tipo"), rs.getString("estado"), rs.getString("cfg"), rs.getString("nueva"), rs.getString("anterior"),
            rs.getObject("solicitado_por", UUID.class), instante(rs, "solicitada_at"), instante(rs, "finalizada_at"), rs.getString("error_redactado"));

    private final JdbcTemplate jdbc;

    public PoliticaCorreoRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant instante(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        OffsetDateTime t = rs.getObject(col, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }

    public List<Politica> listar(UUID org, UUID fuenteId) {
        return jdbc.query(SELECT + " WHERE p.organizacion_id = ? AND p.fuente_id = ? AND p.deleted_at IS NULL ORDER BY p.prioridad, lower(p.codigo)",
                MAPA, org, fuenteId);
    }

    public Optional<Politica> porId(UUID org, UUID fuenteId, UUID id) {
        return jdbc.query(SELECT + " WHERE p.organizacion_id = ? AND p.fuente_id = ? AND p.id = ? AND p.deleted_at IS NULL", MAPA, org, fuenteId, id)
                .stream().findFirst();
    }

    /** Serializa ediciones, publicaciones y confirmaciones de una misma politica. */
    public void bloquear(UUID org, UUID id) {
        jdbc.query("SELECT 1 FROM politicas_correo WHERE organizacion_id = ? AND id = ? FOR UPDATE", (rs, n) -> 1, org, id);
    }

    public UUID insertar(UUID org, UUID fuenteId, String codigo, String nombre, String descripcion, int prioridad, String condiciones, String accion,
            UUID creadaPor) {
        return jdbc.queryForObject("""
                INSERT INTO politicas_correo (organizacion_id, fuente_id, codigo, nombre, descripcion, prioridad, condiciones, accion_deseada, creada_por)
                VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?) RETURNING id
                """, UUID.class, org, fuenteId, codigo, nombre, descripcion, prioridad, condiciones, accion, creadaPor);
    }

    /** Toda edicion crea una version nueva en BORRADOR: lo publicado sigue vigente en el gateway hasta la proxima publicacion confirmada. */
    public void actualizar(UUID org, UUID id, String nombre, String descripcion, int prioridad, String condiciones, String accion) {
        jdbc.update("""
                UPDATE politicas_correo SET nombre = ?, descripcion = ?, prioridad = ?, condiciones = ?::jsonb, accion_deseada = ?,
                       version_politica = version_politica + 1, estado_aplicacion = 'BORRADOR', updated_at = now()
                 WHERE organizacion_id = ? AND id = ?
                """, nombre, descripcion, prioridad, condiciones, accion, org, id);
    }

    public void fijarEstado(UUID org, UUID id, String estado, boolean activaDeseada, String hash, boolean confirmada) {
        jdbc.update("""
                UPDATE politicas_correo SET estado_aplicacion = ?, activa_deseada = ?, hash_configuracion = coalesce(?, hash_configuracion),
                       aplicada_confirmada_at = CASE WHEN ? THEN now() ELSE aplicada_confirmada_at END, updated_at = now()
                 WHERE organizacion_id = ? AND id = ?
                """, estado, activaDeseada, hash, confirmada, org, id);
    }

    public int contarActivas(UUID org, UUID fuenteId) {
        return jdbc.queryForObject("SELECT count(*) FROM politicas_correo WHERE organizacion_id = ? AND fuente_id = ? AND activa_deseada AND deleted_at IS NULL",
                Integer.class, org, fuenteId);
    }

    public boolean hayEnCurso(UUID org, UUID politicaId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM despliegues_politica_correo WHERE organizacion_id = ? AND politica_id = ? AND estado IN ('SOLICITADO', 'EN_PROCESO'))
                """, Boolean.class, org, politicaId));
    }

    public UUID solicitar(UUID org, UUID politicaId, UUID usuario, String tipo, String config, String hashAnterior, String hashNueva) {
        return jdbc.queryForObject("""
                INSERT INTO despliegues_politica_correo (organizacion_id, politica_id, solicitado_por, tipo, config_solicitada, hash_config_anterior, hash_config_nueva)
                VALUES (?, ?, ?, ?, ?::jsonb, ?, ?) RETURNING id
                """, UUID.class, org, politicaId, usuario, tipo, config, hashAnterior, hashNueva);
    }

    /** Ultimo despliegue CONFIRMADO de cada politica de la fuente (lo que el gateway tuvo aplicado). El llamador conserva solo los de tipo PUBLICAR. */
    public List<Despliegue> ultimosConfirmados(UUID org, UUID fuenteId) {
        return jdbc.query("""
                SELECT DISTINCT ON (d.politica_id) d.id, d.politica_id, d.tipo, d.estado, d.config_solicitada::text AS cfg, btrim(d.hash_config_nueva) AS nueva,
                       btrim(d.hash_config_anterior) AS anterior, d.solicitado_por, d.solicitada_at, d.finalizada_at, d.error_redactado
                  FROM despliegues_politica_correo d JOIN politicas_correo p ON p.organizacion_id = d.organizacion_id AND p.id = d.politica_id
                 WHERE d.organizacion_id = ? AND p.fuente_id = ? AND p.deleted_at IS NULL AND d.estado = 'CONFIRMADO'
                 ORDER BY d.politica_id, d.finalizada_at DESC, d.solicitada_at DESC
                """, MAPA_D, org, fuenteId);
    }

    /** Se pega en el codigo del despliegue de resincronizacion (anterior = nueva): distingue la re-aplicacion de una publicacion nueva. */
    public List<Despliegue> despliegues(UUID org, UUID politicaId) {
        return jdbc.query(SELECT_D + " WHERE organizacion_id = ? AND politica_id = ? ORDER BY solicitada_at DESC, id LIMIT 100", MAPA_D, org, politicaId);
    }

    /** Despliegues por aplicar en el gateway de esa fuente, en orden de solicitud; los SOLICITADO pasan a EN_PROCESO al entregarse. */
    public List<Despliegue> pendientesDeFuente(UUID org, UUID fuenteId) {
        List<Despliegue> l = jdbc.query(SELECT_D + """
                 WHERE organizacion_id = ? AND estado IN ('SOLICITADO', 'EN_PROCESO')
                   AND politica_id IN (SELECT id FROM politicas_correo WHERE organizacion_id = ? AND fuente_id = ?)
                 ORDER BY solicitada_at, id LIMIT 100 FOR UPDATE
                """, MAPA_D, org, org, fuenteId);
        l.stream().filter(d -> d.estado().equals("SOLICITADO"))
                .forEach(d -> jdbc.update("UPDATE despliegues_politica_correo SET estado = 'EN_PROCESO' WHERE organizacion_id = ? AND id = ?", org, d.id()));
        return l;
    }

    /** Despliegue de una politica de ESA fuente, bloqueado. */
    public Optional<Despliegue> despliegueDeFuente(UUID org, UUID fuenteId, UUID id) {
        return jdbc.query(SELECT_D + """
                 WHERE organizacion_id = ? AND id = ? AND politica_id IN (SELECT id FROM politicas_correo WHERE organizacion_id = ? AND fuente_id = ?) FOR UPDATE
                """, MAPA_D, org, id, org, fuenteId).stream().findFirst();
    }

    public void finalizar(UUID org, UUID id, String estado, String respuestaJson, String referencia, String error) {
        jdbc.update("""
                UPDATE despliegues_politica_correo SET estado = ?, respuesta_gateway = ?::jsonb, referencia_gateway = ?, error_redactado = ?, finalizada_at = now()
                 WHERE organizacion_id = ? AND id = ?
                """, estado, respuestaJson, referencia, error, org, id);
    }
}
