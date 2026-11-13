package com.incidesec.backend.integraciones.repositorio;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Acceso JDBC a fuentes_integracion. Toda consulta lleva organizacion_id y excluye las fuentes con deleted_at. */
@Repository
public class FuenteRepositorio {

    public record Fila(UUID id, String tipo, String clave, String nombre, String modo, String endpointPublico,
            String configuracion, String referenciaSecreto, boolean activa, Integer intervaloSegundos,
            Instant creadaAt, Instant updatedAt) {
    }

    private static final String SELECT = """
            SELECT id, tipo, clave, nombre, modo, endpoint_publico, configuracion_no_secreta::text AS cfg, referencia_secreto,
                   activa, intervalo_segundos, creada_at, updated_at
              FROM fuentes_integracion
            """;

    private static final RowMapper<Fila> MAPA = (rs, n) -> new Fila(rs.getObject("id", UUID.class), rs.getString("tipo"),
            rs.getString("clave"), rs.getString("nombre"), rs.getString("modo"), rs.getString("endpoint_publico"),
            rs.getString("cfg"), rs.getString("referencia_secreto"), rs.getBoolean("activa"),
            (Integer) rs.getObject("intervalo_segundos"), rs.getObject("creada_at", OffsetDateTime.class).toInstant(),
            rs.getObject("updated_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    public FuenteRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Fila> listar(UUID org, String tipo, Boolean activa) {
        return jdbc.query(SELECT + """
                 WHERE organizacion_id = ? AND deleted_at IS NULL AND (?::text IS NULL OR tipo = ?)
                   AND (?::boolean IS NULL OR activa = ?)
                 ORDER BY tipo, lower(clave)
                """, MAPA, org, tipo, tipo, activa, activa);
    }

    public Optional<Fila> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL", MAPA, org, id).stream().findFirst();
    }

    /** Bloquea la fila para serializar activaciones y actualizaciones concurrentes. */
    public Optional<Fila> bloquear(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL FOR UPDATE", MAPA, org, id)
                .stream().findFirst();
    }

    /** Lectura con FOR SHARE: una desactivacion (FOR UPDATE) concurrente espera al commit de la ingesta en curso. */
    public Optional<Fila> compartir(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL FOR SHARE", MAPA, org, id)
                .stream().findFirst();
    }

    /** La fuente nace inactiva; activarla exige validacion completa. */
    public UUID insertar(UUID org, String tipo, String clave, String nombre, String modo, String endpoint, String cfgJson,
            String referenciaSecreto, Integer intervalo) {
        return jdbc.queryForObject("""
                INSERT INTO fuentes_integracion (organizacion_id, tipo, clave, nombre, modo, endpoint_publico,
                       configuracion_no_secreta, referencia_secreto, activa, intervalo_segundos)
                VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, FALSE, ?) RETURNING id
                """, UUID.class, org, tipo, clave, nombre, modo, endpoint, cfgJson, referenciaSecreto, intervalo);
    }

    public void actualizar(UUID org, UUID id, String nombre, String modo, String endpoint, String cfgJson,
            String referenciaSecreto, Integer intervalo) {
        jdbc.update("""
                UPDATE fuentes_integracion SET nombre = ?, modo = ?, endpoint_publico = ?, configuracion_no_secreta = ?::jsonb,
                       referencia_secreto = ?, intervalo_segundos = ?, updated_at = now()
                 WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL
                """, nombre, modo, endpoint, cfgJson, referenciaSecreto, intervalo, org, id);
    }

    /**
     * Fuentes WAZUH (de cualquier organizacion y modalidad, activas o no) con prueba de acceso o confirmacion: lo que el SUPERADMIN necesita
     * para decidir la propiedad de cada instancia. Solo metadatos tecnicos, sin contenido de las empresas.
     */
    public record Dedicada(UUID fuenteId, UUID organizacionId, String organizacion, String fuente, String modalidad, boolean activa, String instancia,
            String clusterUuid, String verificadaAt, boolean confirmada) {
    }

    public List<Dedicada> dedicadasVerificadas(int limite) {
        return jdbc.query("""
                SELECT f.id, f.organizacion_id, o.nombre, f.nombre, coalesce(f.configuracion_no_secreta->>'modalidad', 'COMPARTIDA'), f.activa,
                       coalesce(f.configuracion_no_secreta->'verificacion'->>'instancia', f.configuracion_no_secreta->'confirmacion'->>'instancia'),
                       coalesce(f.configuracion_no_secreta->'verificacion'->>'clusterUuid', f.configuracion_no_secreta->'confirmacion'->>'clusterUuid'),
                       f.configuracion_no_secreta->'verificacion'->>'verificadaAt',
                       (f.configuracion_no_secreta -> 'confirmacion') IS NOT NULL
                  FROM fuentes_integracion f JOIN organizaciones o ON o.id = f.organizacion_id
                 WHERE f.tipo = 'WAZUH' AND f.deleted_at IS NULL
                   AND ((f.configuracion_no_secreta -> 'verificacion') IS NOT NULL OR (f.configuracion_no_secreta -> 'confirmacion') IS NOT NULL)
                 ORDER BY (f.configuracion_no_secreta -> 'confirmacion') IS NOT NULL, f.updated_at DESC LIMIT ?
                """, (rs, n) -> new Dedicada(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getBoolean(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getBoolean(10)), limite);
    }

    /** Fila de CUALQUIER organizacion, bloqueada (solo para el plano de plataforma). Devuelve [organizacion, fila]. */
    public Optional<Map.Entry<UUID, Fila>> bloquearGlobal(UUID id) {
        return jdbc.query(SELECT.replace("SELECT id,", "SELECT organizacion_id, id,") + " WHERE id = ? AND deleted_at IS NULL FOR UPDATE",
                (rs, n) -> Map.entry(rs.getObject("organizacion_id", UUID.class), MAPA.mapRow(rs, n)), id).stream().findFirst();
    }

    /** Organizaciones con una confirmacion de propiedad vigente sobre esa instancia o ese cluster_uuid. */
    public java.util.Set<UUID> organizacionesConfirmadas(String instancia, String clusterUuid) {
        return new java.util.HashSet<>(jdbc.queryForList("""
                SELECT DISTINCT organizacion_id FROM fuentes_integracion
                 WHERE tipo = 'WAZUH' AND deleted_at IS NULL
                   AND (configuracion_no_secreta->'confirmacion'->>'instancia' = ? OR configuracion_no_secreta->'confirmacion'->>'clusterUuid' = ?)
                """, UUID.class, instancia, clusterUuid));
    }

    /** Solo el servidor escribe la configuracion completa (p. ej. el resultado de una verificacion). */
    public void fijarConfiguracion(UUID org, UUID id, String cfgJson) {
        jdbc.update("UPDATE fuentes_integracion SET configuracion_no_secreta = ?::jsonb, updated_at = now() WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL",
                cfgJson, org, id);
    }

    /** Serializa las verificaciones de una misma instancia Wazuh (de cualquier organizacion) hasta el fin de la transaccion. */
    public void bloquearInstancia(String instancia) {
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))::text", String.class, "instancia-wazuh:" + instancia);
    }

    /**
     * Organizaciones (todas, no solo la de la sesion) con una fuente WAZUH vigente que demostro acceso a la instancia: misma host:puerto
     * o mismo cluster_uuid del Indexer. Solo devuelve ids de organizacion, nunca datos de la otra.
     */
    public java.util.Set<UUID> organizacionesVerificadas(String instancia, String clusterUuid) {
        return new java.util.HashSet<>(jdbc.queryForList("""
                SELECT DISTINCT organizacion_id FROM fuentes_integracion
                 WHERE tipo = 'WAZUH' AND deleted_at IS NULL
                   AND (configuracion_no_secreta->'verificacion'->>'instancia' = ?
                        OR (?::text IS NOT NULL AND configuracion_no_secreta->'verificacion'->>'clusterUuid' = ?))
                """, UUID.class, instancia, clusterUuid, clusterUuid));
    }

    public void fijarActiva(UUID org, UUID id, boolean activa) {
        jdbc.update("UPDATE fuentes_integracion SET activa = ?, updated_at = now() WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL",
                activa, org, id);
    }
}
