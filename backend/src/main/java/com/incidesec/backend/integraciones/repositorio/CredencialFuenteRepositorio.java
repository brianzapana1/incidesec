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
 * Acceso JDBC a credenciales_fuente (V4). Solo guarda la huella SHA-256 del secreto; ninguna consulta de lectura la devuelve salvo
 * {@link #buscarVigente}, que la usa unicamente para la comparacion en tiempo constante del autenticador.
 */
@Repository
public class CredencialFuenteRepositorio {

    /** Vista administrativa: nunca incluye el secreto ni su huella. */
    public record Fila(UUID id, UUID fuenteId, String identificadorPublico, String estado, Instant creadaAt, UUID creadaPor, Instant expiraAt,
            Instant revocadaAt, UUID revocadaPor, Instant ultimoUsoAt, String ambito) {
    }

    /** Resultado de la consulta de autenticacion (ya filtrada por vigencia y fuente activa). ambito: INGESTA, POLITICAS u ORDENES (V8, H-14). */
    public record Vigente(UUID id, UUID organizacionId, UUID fuenteId, String secretoHash, String ambito) {
    }

    private static final String SELECT = """
            SELECT id, fuente_id, identificador_publico, estado, creada_at, creada_por, expira_at, revocada_at, revocada_por, ultimo_uso_at, ambito
              FROM credenciales_fuente
            """;

    private static final RowMapper<Fila> MAPA = (rs, n) -> new Fila(rs.getObject("id", UUID.class), rs.getObject("fuente_id", UUID.class),
            rs.getString("identificador_publico"), rs.getString("estado"), instante(rs.getObject("creada_at", OffsetDateTime.class)),
            rs.getObject("creada_por", UUID.class), instante(rs.getObject("expira_at", OffsetDateTime.class)),
            instante(rs.getObject("revocada_at", OffsetDateTime.class)), rs.getObject("revocada_por", UUID.class),
            instante(rs.getObject("ultimo_uso_at", OffsetDateTime.class)), rs.getString("ambito"));

    private static Instant instante(OffsetDateTime t) {
        return t == null ? null : t.toInstant();
    }

    private final JdbcTemplate jdbc;

    public CredencialFuenteRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID insertar(UUID org, UUID fuenteId, String identificadorPublico, String secretoHash, UUID creadaPor, Instant expiraAt) {
        return insertar(org, fuenteId, identificadorPublico, secretoHash, creadaPor, expiraAt, "INGESTA");
    }

    public UUID insertar(UUID org, UUID fuenteId, String identificadorPublico, String secretoHash, UUID creadaPor, Instant expiraAt, String ambito) {
        return jdbc.queryForObject("""
                INSERT INTO credenciales_fuente (organizacion_id, fuente_id, identificador_publico, secreto_hash, creada_por, expira_at, ambito)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, UUID.class, org, fuenteId, identificadorPublico, secretoHash, creadaPor,
                expiraAt == null ? null : OffsetDateTime.ofInstant(expiraAt, java.time.ZoneOffset.UTC), ambito);
    }

    /** Vigentes de un ambito (H-14: el limite y la regla de un gateway por fuente se aplican por funcion). */
    public int contarVigentes(UUID org, UUID fuenteId, String ambito) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM credenciales_fuente
                 WHERE organizacion_id = ? AND fuente_id = ? AND ambito = ? AND estado = 'ACTIVA' AND (expira_at IS NULL OR expira_at > now())
                """, Integer.class, org, fuenteId, ambito);
    }

    /** Ultimo uso autenticado de cualquier credencial ACTIVA de la fuente (latido del gateway: el SMTP consulta politicas y ordenes con su clave); null si nunca se uso. */
    public Instant ultimoUsoAutenticado(UUID org, UUID fuenteId) {
        return jdbc.queryForObject("""
                SELECT max(ultimo_uso_at) FROM credenciales_fuente WHERE organizacion_id = ? AND fuente_id = ? AND estado = 'ACTIVA'
                """, (rs, n) -> { var t = rs.getObject(1, OffsetDateTime.class); return t == null ? null : t.toInstant(); }, org, fuenteId);
    }

    public List<Fila> listar(UUID org, UUID fuenteId) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND fuente_id = ? ORDER BY creada_at DESC", MAPA, org, fuenteId);
    }

    /** Bloquea la fila para serializar rotaciones/revocaciones concurrentes de la misma credencial. */
    public Optional<Fila> bloquear(UUID org, UUID fuenteId, UUID id) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND fuente_id = ? AND id = ? FOR UPDATE", MAPA, org, fuenteId, id).stream().findFirst();
    }

    /** Credenciales ACTIVAS y no vencidas de la fuente (para el limite de solapamiento). */
    public int contarVigentes(UUID org, UUID fuenteId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM credenciales_fuente
                 WHERE organizacion_id = ? AND fuente_id = ? AND estado = 'ACTIVA' AND (expira_at IS NULL OR expira_at > now())
                """, Integer.class, org, fuenteId);
    }

    public void revocar(UUID org, UUID id, UUID usuario) {
        jdbc.update("UPDATE credenciales_fuente SET estado = 'REVOCADA', revocada_at = now(), revocada_por = ? WHERE organizacion_id = ? AND id = ? AND estado = 'ACTIVA'",
                usuario, org, id);
    }

    /** Solapamiento de rotacion: la credencial anterior deja de valer en {@code expiraAt}; nunca se alarga una expiracion ya menor. */
    public void acotarExpiracion(UUID org, UUID id, Instant expiraAt) {
        jdbc.update("""
                UPDATE credenciales_fuente SET expira_at = ?
                 WHERE organizacion_id = ? AND id = ? AND estado = 'ACTIVA' AND (expira_at IS NULL OR expira_at > ?)
                """, OffsetDateTime.ofInstant(expiraAt, java.time.ZoneOffset.UTC), org, id, OffsetDateTime.ofInstant(expiraAt, java.time.ZoneOffset.UTC));
    }

    /**
     * Consulta de autenticacion (D-C2-01 §4.3): ACTIVA, no vencida, fuente activa y no borrada. Cualquier otro caso devuelve vacio,
     * igual que una credencial inexistente. Usa el reloj de la BD.
     */
    public Optional<Vigente> buscarVigente(String identificadorPublico) {
        return jdbc.query("""
                SELECT c.id, c.organizacion_id, c.fuente_id, c.secreto_hash, c.ambito
                  FROM credenciales_fuente c
                  JOIN fuentes_integracion f ON f.organizacion_id = c.organizacion_id AND f.id = c.fuente_id
                  JOIN organizaciones o ON o.id = c.organizacion_id AND o.activa AND o.deleted_at IS NULL
                 WHERE c.identificador_publico = ? AND c.estado = 'ACTIVA' AND (c.expira_at IS NULL OR c.expira_at > now())
                   AND f.activa AND f.deleted_at IS NULL
                """, (rs, n) -> new Vigente(rs.getObject("id", UUID.class), rs.getObject("organizacion_id", UUID.class),
                rs.getObject("fuente_id", UUID.class), rs.getString("secreto_hash"), rs.getString("ambito")), identificadorPublico).stream().findFirst();
    }

    /** Identifica una credencial por su identificador publico aunque no sea vigente (solo para auditar un intento fallido). */
    public Optional<UUID[]> organizacionYId(String identificadorPublico) {
        return jdbc.query("SELECT organizacion_id, id FROM credenciales_fuente WHERE identificador_publico = ?",
                (rs, n) -> new UUID[] { rs.getObject("organizacion_id", UUID.class), rs.getObject("id", UUID.class) }, identificadorPublico).stream().findFirst();
    }

    /** Marca de ultimo uso, como maximo una vez por minuto por credencial (evita una escritura por peticion). */
    public void marcarUso(UUID id) {
        jdbc.update("UPDATE credenciales_fuente SET ultimo_uso_at = now() WHERE id = ? AND (ultimo_uso_at IS NULL OR ultimo_uso_at < now() - interval '1 minute')", id);
    }
}
