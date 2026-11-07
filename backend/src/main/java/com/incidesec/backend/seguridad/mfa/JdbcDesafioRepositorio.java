package com.incidesec.backend.seguridad.mfa;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * JDBC directo (sin entidad JPA) para no romper ddl-auto=validate mientras la tabla desafios_verificacion no exista.
 * Solo se crea con incidesec.mfa.enabled=true. El SQL de la tabla esta en backend/sql/ (NO se aplica automaticamente).
 * ESTADO: mfaHabilitado() usa una tabla existente; el resto NO se ha ejecutado contra PostgreSQL (tabla pendiente).
 */
@Repository
@ConditionalOnProperty(prefix = "incidesec.mfa", name = "enabled", havingValue = "true")
public class JdbcDesafioRepositorio implements DesafioRepositorio {

    private final JdbcTemplate jdbc;

    public JdbcDesafioRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    private static Instant inst(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    @Override
    public boolean mfaHabilitado(UUID organizacionId) {
        List<String> r = jdbc.queryForList(
                "SELECT preferencias->>'mfa_correo' FROM configuracion_organizacion WHERE organizacion_id = ?",
                String.class, organizacionId);
        return !r.isEmpty() && "true".equals(r.get(0));
    }

    @Override
    public void crear(Desafio d) {
        jdbc.update("""
                INSERT INTO desafios_verificacion (id, organizacion_id, usuario_id, codigo_hash, creado_at, enviado_at,
                    expira_at, intentos, max_intentos, reenvios)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, 0)
                """, d.id(), d.organizacionId(), d.usuarioId(), d.codigoHash(), ts(d.creadoAt()), ts(d.enviadoAt()),
                ts(d.expiraAt()), d.maxIntentos());
    }

    @Override
    public Optional<Desafio> buscar(UUID id) {
        return jdbc.query("""
                SELECT id, organizacion_id, usuario_id, codigo_hash, creado_at, enviado_at, expira_at, intentos,
                       max_intentos, reenvios, consumido_at, invalidado_at
                  FROM desafios_verificacion WHERE id = ?
                """, (rs, n) -> new Desafio(rs.getObject("id", UUID.class), rs.getObject("organizacion_id", UUID.class),
                rs.getObject("usuario_id", UUID.class), rs.getString("codigo_hash"), inst(rs.getTimestamp("creado_at")),
                inst(rs.getTimestamp("enviado_at")), inst(rs.getTimestamp("expira_at")), rs.getInt("intentos"),
                rs.getInt("max_intentos"), rs.getInt("reenvios"), inst(rs.getTimestamp("consumido_at")),
                inst(rs.getTimestamp("invalidado_at"))), id).stream().findFirst();
    }

    @Override
    public void invalidarPendientes(UUID organizacionId, UUID usuarioId, Instant ahora) {
        jdbc.update("""
                UPDATE desafios_verificacion SET invalidado_at = ?
                 WHERE organizacion_id = ? AND usuario_id = ? AND consumido_at IS NULL AND invalidado_at IS NULL
                """, ts(ahora), organizacionId, usuarioId);
    }

    @Override
    public void invalidar(UUID id, Instant ahora) {
        jdbc.update("UPDATE desafios_verificacion SET invalidado_at = ? WHERE id = ? AND consumido_at IS NULL AND invalidado_at IS NULL",
                ts(ahora), id);
    }

    @Override
    public int registrarIntento(UUID id, Instant ahora) {
        List<Integer> r = jdbc.queryForList("""
                UPDATE desafios_verificacion SET intentos = intentos + 1
                 WHERE id = ? AND consumido_at IS NULL AND invalidado_at IS NULL AND expira_at > ? AND intentos < max_intentos
                RETURNING intentos
                """, Integer.class, id, ts(ahora));
        return r.isEmpty() ? -1 : r.get(0);
    }

    @Override
    public boolean consumir(UUID id, Instant ahora) {
        return jdbc.update("""
                UPDATE desafios_verificacion SET consumido_at = ?
                 WHERE id = ? AND consumido_at IS NULL AND invalidado_at IS NULL AND expira_at > ?
                """, ts(ahora), id, ts(ahora)) == 1;
    }

    @Override
    public boolean reemplazarCodigo(UUID id, String nuevoHash, Instant nuevaExpiracion, Instant ahora, int maxReenvios,
            Instant enviadoAntesDe) {
        return jdbc.update("""
                UPDATE desafios_verificacion
                   SET codigo_hash = ?, expira_at = ?, enviado_at = ?, reenvios = reenvios + 1
                 WHERE id = ? AND consumido_at IS NULL AND invalidado_at IS NULL AND expira_at > ?
                   AND reenvios < ? AND enviado_at <= ?
                """, nuevoHash, ts(nuevaExpiracion), ts(ahora), id, ts(ahora), maxReenvios, ts(enviadoAntesDe)) == 1;
    }
}
