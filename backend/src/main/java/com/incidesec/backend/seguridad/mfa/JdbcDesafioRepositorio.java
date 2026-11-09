package com.incidesec.backend.seguridad.mfa;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC directo sobre desafios_verificacion (V36), sin entidad JPA. Sin columna enviado_at: ver {@link DesafioRepositorio}. */
@Repository
public class JdbcDesafioRepositorio implements DesafioRepositorio {

    private final JdbcTemplate jdbc;

    public JdbcDesafioRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    static Instant inst(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    @Override
    public void crear(Desafio d) {
        jdbc.update("""
                INSERT INTO desafios_verificacion (id, organizacion_id, usuario_id, factor_id, finalidad, codigo_hash, expira_at,
                    intentos, max_intentos, reenvios, max_reenvios, creado_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, 0, ?, ?)
                """, d.id(), d.organizacionId(), d.usuarioId(), d.factorId(), d.finalidad(), d.codigoHash(), ts(d.expiraAt()),
                d.maxIntentos(), d.maxReenvios(), ts(d.creadoAt()));
    }

    @Override
    public Optional<Desafio> buscar(UUID id) {
        return jdbc.query("""
                SELECT id, organizacion_id, usuario_id, factor_id, finalidad, codigo_hash, creado_at, expira_at, intentos,
                       max_intentos, reenvios, max_reenvios, consumido_at, invalidado_at
                  FROM desafios_verificacion WHERE id = ?
                """, (rs, n) -> new Desafio(rs.getObject("id", UUID.class), rs.getObject("organizacion_id", UUID.class),
                rs.getObject("usuario_id", UUID.class), rs.getObject("factor_id", UUID.class), rs.getString("finalidad"),
                rs.getString("codigo_hash"), inst(rs.getTimestamp("creado_at")), inst(rs.getTimestamp("expira_at")),
                rs.getInt("intentos"), rs.getInt("max_intentos"), rs.getInt("reenvios"), rs.getInt("max_reenvios"),
                inst(rs.getTimestamp("consumido_at")), inst(rs.getTimestamp("invalidado_at"))), id).stream().findFirst();
    }

    @Override
    public void invalidarPendientes(UUID organizacionId, UUID usuarioId, String finalidad, Instant ahora) {
        jdbc.update("""
                UPDATE desafios_verificacion SET invalidado_at = ?
                 WHERE organizacion_id = ? AND usuario_id = ? AND finalidad = ? AND consumido_at IS NULL AND invalidado_at IS NULL
                """, ts(ahora), organizacionId, usuarioId, finalidad);
    }

    @Override
    public void invalidarTodos(UUID organizacionId, UUID usuarioId, Instant ahora) {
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
    public boolean reemplazarCodigo(UUID id, String nuevoHash, Instant nuevaExpiracion, Instant ahora, Instant enviadoAntesDe,
            Duration vigencia) {
        return jdbc.update("""
                UPDATE desafios_verificacion
                   SET codigo_hash = ?, expira_at = ?, reenvios = reenvios + 1
                 WHERE id = ? AND consumido_at IS NULL AND invalidado_at IS NULL AND expira_at > ?
                   AND reenvios < max_reenvios AND expira_at <= ?
                """, nuevoHash, ts(nuevaExpiracion), id, ts(ahora), ts(enviadoAntesDe.plus(vigencia))) == 1;
    }
}
