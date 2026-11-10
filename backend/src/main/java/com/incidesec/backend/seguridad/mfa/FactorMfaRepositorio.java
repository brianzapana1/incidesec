package com.incidesec.backend.seguridad.mfa;

import static com.incidesec.backend.seguridad.mfa.JdbcDesafioRepositorio.inst;
import static com.incidesec.backend.seguridad.mfa.JdbcDesafioRepositorio.ts;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * JDBC sobre factores_mfa y codigos_recuperacion_mfa (V36). TODA consulta lleva organizacion y usuario: un factor de otro
 * usuario u organizacion simplemente no existe para quien consulta. El indice unico parcial garantiza un factor vigente
 * (PENDIENTE o ACTIVO) por usuario y tipo.
 */
@Repository
public class FactorMfaRepositorio {

    private static final String COLS = "id, organizacion_id, usuario_id, tipo, secreto_cifrado, clave_cifrado_version, estado, creado_at, "
            + "confirmado_at, revocado_at, ultimo_uso_at";

    private static final RowMapper<FactorMfa> MAPPER = (rs, n) -> new FactorMfa(rs.getObject("id", UUID.class),
            rs.getObject("organizacion_id", UUID.class), rs.getObject("usuario_id", UUID.class), rs.getString("tipo"),
            rs.getBytes("secreto_cifrado"), rs.getString("clave_cifrado_version"), rs.getString("estado"),
            inst(rs.getTimestamp("creado_at")), inst(rs.getTimestamp("confirmado_at")), inst(rs.getTimestamp("revocado_at")),
            inst(rs.getTimestamp("ultimo_uso_at")));

    private final JdbcTemplate jdbc;

    public FactorMfaRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<FactorMfa> buscar(UUID org, UUID usuario, UUID id) {
        return jdbc.query("SELECT " + COLS + " FROM factores_mfa WHERE organizacion_id = ? AND usuario_id = ? AND id = ?", MAPPER,
                org, usuario, id).stream().findFirst();
    }

    /** Factores no revocados (PENDIENTE y ACTIVO) del usuario. */
    public List<FactorMfa> vigentes(UUID org, UUID usuario) {
        return jdbc.query("SELECT " + COLS + " FROM factores_mfa WHERE organizacion_id = ? AND usuario_id = ? AND estado <> 'REVOCADO' ORDER BY creado_at",
                MAPPER, org, usuario);
    }

    public Optional<FactorMfa> vigentePorTipo(UUID org, UUID usuario, String tipo) {
        return jdbc.query("SELECT " + COLS + " FROM factores_mfa WHERE organizacion_id = ? AND usuario_id = ? AND tipo = ? AND estado <> 'REVOCADO'",
                MAPPER, org, usuario, tipo).stream().findFirst();
    }

    /** Revoca el pendiente del tipo (si lo hay): libera el indice unico para inscribir uno nuevo. */
    public int revocarPendientes(UUID org, UUID usuario, String tipo, Instant ahora) {
        return jdbc.update("UPDATE factores_mfa SET estado = 'REVOCADO', revocado_at = ?, version = version + 1 "
                + "WHERE organizacion_id = ? AND usuario_id = ? AND tipo = ? AND estado = 'PENDIENTE'", ts(ahora), org, usuario, tipo);
    }

    public void crearPendiente(UUID id, UUID org, UUID usuario, String tipo, byte[] secretoCifrado, Instant ahora) {
        jdbc.update("INSERT INTO factores_mfa (id, organizacion_id, usuario_id, tipo, secreto_cifrado, clave_cifrado_version, estado, creado_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, 'PENDIENTE', ?)", id, org, usuario, tipo, secretoCifrado,
                secretoCifrado == null ? null : MfaCripto.versionActual(), ts(ahora));
    }

    /** PENDIENTE -> ACTIVO. true solo si seguia pendiente (una sola llamada gana). */
    public boolean activar(UUID org, UUID usuario, UUID id, Instant ahora) {
        return jdbc.update("UPDATE factores_mfa SET estado = 'ACTIVO', confirmado_at = ?, version = version + 1 "
                + "WHERE organizacion_id = ? AND usuario_id = ? AND id = ? AND estado = 'PENDIENTE'", ts(ahora), org, usuario, id) == 1;
    }

    public boolean revocar(UUID org, UUID usuario, UUID id, Instant ahora) {
        return jdbc.update("UPDATE factores_mfa SET estado = 'REVOCADO', revocado_at = ?, version = version + 1 "
                + "WHERE organizacion_id = ? AND usuario_id = ? AND id = ? AND estado <> 'REVOCADO'", ts(ahora), org, usuario, id) == 1;
    }

    public int revocarTodos(UUID org, UUID usuario, Instant ahora) {
        return jdbc.update("UPDATE factores_mfa SET estado = 'REVOCADO', revocado_at = ?, version = version + 1 "
                + "WHERE organizacion_id = ? AND usuario_id = ? AND estado <> 'REVOCADO'", ts(ahora), org, usuario);
    }

    /**
     * Anti-reutilizacion TOTP: guarda el inicio del paso aceptado SOLO si es posterior al ultimo registrado. Una sentencia
     * condicional atomica: de dos peticiones con el mismo codigo, solo una devuelve true.
     */
    public boolean registrarUsoTotp(UUID org, UUID usuario, UUID id, Instant inicioPaso) {
        return jdbc.update("UPDATE factores_mfa SET ultimo_uso_at = ? WHERE organizacion_id = ? AND usuario_id = ? AND id = ? "
                + "AND estado <> 'REVOCADO' AND (ultimo_uso_at IS NULL OR ultimo_uso_at < ?)", ts(inicioPaso), org, usuario, id,
                ts(inicioPaso)) == 1;
    }

    // ---- codigos de recuperacion ----

    /**
     * Revoca los codigos vigentes del usuario y guarda los nuevos (solo hashes). Llamar dentro de una transaccion: el bloqueo de la
     * fila del factor (FOR UPDATE) serializa dos regeneraciones simultaneas, de modo que queda exactamente UN juego vigente.
     */
    public void reemplazarCodigos(UUID org, UUID usuario, UUID factorId, List<String> hashes, Instant ahora) {
        jdbc.query("SELECT id FROM factores_mfa WHERE organizacion_id = ? AND usuario_id = ? AND id = ? FOR UPDATE", (rs, n) -> 1, org, usuario, factorId);
        revocarCodigos(org, usuario, ahora);
        for (String h : hashes) {
            jdbc.update("INSERT INTO codigos_recuperacion_mfa (organizacion_id, usuario_id, factor_id, codigo_hash, creado_at) VALUES (?, ?, ?, ?, ?)",
                    org, usuario, factorId, h, ts(ahora));
        }
    }

    public int revocarCodigos(UUID org, UUID usuario, Instant ahora) {
        return jdbc.update("UPDATE codigos_recuperacion_mfa SET revocado_at = ? WHERE organizacion_id = ? AND usuario_id = ? "
                + "AND usado_at IS NULL AND revocado_at IS NULL", ts(ahora), org, usuario);
    }

    /** Marca como usado el codigo con ese hash. true para UNA sola llamada, aunque haya concurrencia. */
    public boolean consumirCodigo(UUID org, UUID usuario, String hash, Instant ahora) {
        return jdbc.update("UPDATE codigos_recuperacion_mfa SET usado_at = ? WHERE organizacion_id = ? AND usuario_id = ? "
                + "AND codigo_hash = ? AND usado_at IS NULL AND revocado_at IS NULL", ts(ahora), org, usuario, hash) == 1;
    }

    /** Factores ACTIVO de un tipo en toda la organizacion (solo conteo, aislado por organizacion). */
    public int contarActivosPorTipo(UUID org, String tipo) {
        return jdbc.queryForObject("SELECT count(*) FROM factores_mfa WHERE organizacion_id = ? AND tipo = ? AND estado = 'ACTIVO'", Integer.class, org, tipo);
    }

    public int contarCodigosDisponibles(UUID org, UUID usuario) {
        return jdbc.queryForObject("SELECT count(*) FROM codigos_recuperacion_mfa WHERE organizacion_id = ? AND usuario_id = ? "
                + "AND usado_at IS NULL AND revocado_at IS NULL", Integer.class, org, usuario);
    }
}
