package com.incidesec.backend.integraciones.repositorio;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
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

    public void fijarActiva(UUID org, UUID id, boolean activa) {
        jdbc.update("UPDATE fuentes_integracion SET activa = ?, updated_at = now() WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL",
                activa, org, id);
    }
}
