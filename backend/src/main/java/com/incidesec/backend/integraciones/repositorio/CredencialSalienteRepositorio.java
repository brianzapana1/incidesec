package com.incidesec.backend.integraciones.repositorio;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * credenciales_salientes_fuente (V7, aplicada en Incidesec_test el 2026-11-13): identidades de servicio con las que IncideSec consulta Wazuh. Solo guarda el secreto
 * CIFRADO (CifradoCredenciales); las lecturas de metadatos nunca devuelven el cifrado. Si la tabla no existe (V7 sin aplicar),
 * disponible() = false y el servicio responde 503.
 */
@Repository
public class CredencialSalienteRepositorio {

    public record Metadatos(UUID id, String proposito, String usuario, String estado, Instant creadaAt, Instant ultimoUsoAt, Instant revocadaAt) {
    }

    /** Fila ACTIVA con el cifrado (solo para uso interno del servidor; nunca sale por la API). */
    public record Activa(UUID id, String usuario, byte[] cifrado, String version) {
        @Override
        public String toString() {
            return "Activa[" + id + "]";
        }
    }

    /** Fila activa de cualquier organizacion con el destino actual de su fuente, para re-cifrar al rotar la clave maestra. */
    public record PorRecifrar(UUID id, UUID organizacionId, UUID fuenteId, String proposito, String endpoint, String configuracion, byte[] cifrado,
            String version) {
        @Override
        public String toString() {
            return "PorRecifrar[" + id + "]";
        }
    }

    private final JdbcTemplate jdbc;

    public CredencialSalienteRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean disponible() {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.credenciales_salientes_fuente') IS NOT NULL", Boolean.class));
    }

    private static Instant i(OffsetDateTime t) {
        return t == null ? null : t.toInstant();
    }

    public List<Metadatos> listar(UUID org, UUID fuenteId) {
        return jdbc.query("""
                SELECT id, proposito, usuario, estado, creada_at, ultimo_uso_at, revocada_at FROM credenciales_salientes_fuente
                 WHERE organizacion_id = ? AND fuente_id = ? ORDER BY creada_at DESC, id LIMIT 50
                """, (rs, n) -> new Metadatos(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                i(rs.getObject(5, OffsetDateTime.class)), i(rs.getObject(6, OffsetDateTime.class)), i(rs.getObject(7, OffsetDateTime.class))), org, fuenteId);
    }

    public Optional<Activa> activa(UUID org, UUID fuenteId, String proposito) {
        return jdbc.query("""
                SELECT id, usuario, secreto_cifrado, clave_version FROM credenciales_salientes_fuente
                 WHERE organizacion_id = ? AND fuente_id = ? AND proposito = ? AND estado = 'ACTIVA'
                """, (rs, n) -> new Activa(rs.getObject(1, UUID.class), rs.getString(2), rs.getBytes(3), rs.getString(4)), org, fuenteId, proposito)
                .stream().findFirst();
    }

    public boolean existe(UUID org, UUID fuenteId, String proposito) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM credenciales_salientes_fuente WHERE organizacion_id = ? AND fuente_id = ? AND proposito = ?)", Boolean.class,
                org, fuenteId, proposito));
    }

    public UUID insertar(UUID org, UUID fuenteId, String proposito, String usuario, byte[] cifrado, String version, UUID creadaPor) {
        return jdbc.queryForObject("""
                INSERT INTO credenciales_salientes_fuente (organizacion_id, fuente_id, proposito, usuario, secreto_cifrado, clave_version, creada_por)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, UUID.class, org, fuenteId, proposito, usuario, cifrado, version, creadaPor);
    }

    /** Revoca la ACTIVA de ese proposito (rotar = revocar + insertar en la misma transaccion). Devuelve las filas revocadas (0 o 1). */
    public int revocarActiva(UUID org, UUID fuenteId, String proposito, UUID usuario) {
        return jdbc.update("""
                UPDATE credenciales_salientes_fuente SET estado = 'REVOCADA', revocada_at = now(), revocada_por = ?
                 WHERE organizacion_id = ? AND fuente_id = ? AND proposito = ? AND estado = 'ACTIVA'
                """, usuario, org, fuenteId, proposito);
    }

    public int revocarTodas(UUID org, UUID fuenteId, UUID usuario) {
        return jdbc.update("""
                UPDATE credenciales_salientes_fuente SET estado = 'REVOCADA', revocada_at = now(), revocada_por = ?
                 WHERE organizacion_id = ? AND fuente_id = ? AND estado = 'ACTIVA'
                """, usuario, org, fuenteId);
    }

    public void marcarUso(UUID id) {
        jdbc.update("UPDATE credenciales_salientes_fuente SET ultimo_uso_at = now() WHERE id = ? AND estado = 'ACTIVA'", id);
    }

    public List<PorRecifrar> porRecifrar(String versionActual, int limite) {
        return jdbc.query("""
                SELECT c.id, c.organizacion_id, c.fuente_id, c.proposito, f.endpoint_publico, f.configuracion_no_secreta::text, c.secreto_cifrado, c.clave_version
                  FROM credenciales_salientes_fuente c JOIN fuentes_integracion f ON f.organizacion_id = c.organizacion_id AND f.id = c.fuente_id
                 WHERE c.estado = 'ACTIVA' AND c.clave_version <> ? AND f.deleted_at IS NULL ORDER BY c.id LIMIT ? FOR UPDATE OF c
                """, (rs, n) -> new PorRecifrar(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4),
                rs.getString(5), rs.getString(6), rs.getBytes(7), rs.getString(8)), versionActual, limite);
    }

    public void recifrar(UUID id, byte[] cifrado, String version) {
        jdbc.update("UPDATE credenciales_salientes_fuente SET secreto_cifrado = ?, clave_version = ? WHERE id = ? AND estado = 'ACTIVA'", cifrado, version, id);
    }
}
