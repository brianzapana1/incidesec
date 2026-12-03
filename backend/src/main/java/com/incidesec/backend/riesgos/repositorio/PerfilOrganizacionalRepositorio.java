package com.incidesec.backend.riesgos.repositorio;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Acceso a {@code perfiles_riesgo} (V12, unica excepcion autorizada a D-DB-58): el cuestionario organizacional PRIVADO. Toda consulta filtra por la organizacion de
 * la sesion. El contenido (respuestas, recorrido exacto y textos libres) llega y sale solo como bytes CIFRADOS: este repositorio nunca ve texto en claro y las
 * consultas de metadatos nunca seleccionan {@code respuestas_cifradas}. Si la tabla no existe (V12 sin aplicar), {@link #existeTabla()} es falso y el resto
 * de metodos no se invoca.
 */
@Repository
public class PerfilOrganizacionalRepositorio {

    /** Metadatos: sin el cifrado, para que ninguna lista, estado o registro lo pueda filtrar por descuido. */
    public record Meta(UUID id, UUID organizacionId, int versionPerfil, String versionBanco, String estado, String versionConsentimiento, Instant consentimientoAt,
            UUID consentimientoPor, String claveVersion, boolean conContenido, Instant creadoAt, UUID creadoPor, Instant actualizadoAt, UUID actualizadoPor,
            Instant finalizadoAt, UUID finalizadoPor, Instant reemplazadoAt) {
    }

    /** Contenido cifrado de UNA fila (solo lo leen los administradores autorizados de la organizacion propietaria, a traves del servicio). */
    public record Contenido(byte[] cifrado, String claveVersion) {
    }

    private static final String META = "id, organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at, consentimiento_por, clave_version,"
            + " respuestas_cifradas IS NOT NULL, creado_at, creado_por, actualizado_at, actualizado_por, finalizado_at, finalizado_por, reemplazado_at";

    private static final RowMapper<Meta> MAPEO = (rs, n) -> new Meta(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getString(4), rs.getString(5),
            rs.getString(6), instante(rs.getTimestamp(7)), rs.getObject(8, UUID.class), rs.getString(9), rs.getBoolean(10), instante(rs.getTimestamp(11)), rs.getObject(12, UUID.class),
            instante(rs.getTimestamp(13)), rs.getObject(14, UUID.class), instante(rs.getTimestamp(15)), rs.getObject(16, UUID.class), instante(rs.getTimestamp(17)));

    private static Instant instante(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private final JdbcTemplate jdbc;
    private final AtomicBoolean tablaConfirmada = new AtomicBoolean();

    public PerfilOrganizacionalRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Solo se memoriza el SI: una base sin V12 se vuelve a comprobar en cada llamada (barato). */
    public boolean existeTabla() {
        if (tablaConfirmada.get()) return true;
        boolean r = Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.perfiles_riesgo') IS NOT NULL", Boolean.class));
        if (r) tablaConfirmada.set(true);
        return r;
    }

    public Optional<Meta> vigente(UUID org) {
        return jdbc.query("SELECT " + META + " FROM perfiles_riesgo WHERE organizacion_id = ? AND estado = 'FINALIZADO'", MAPEO, org).stream().findFirst();
    }

    /** El borrador (EN_CURSO) de la organizacion; {@code bloquear} toma la fila para serializar guardados y finalizacion concurrentes. */
    public Optional<Meta> borrador(UUID org, boolean bloquear) {
        return jdbc.query("SELECT " + META + " FROM perfiles_riesgo WHERE organizacion_id = ? AND estado = 'EN_CURSO'" + (bloquear ? " FOR UPDATE" : ""), MAPEO, org).stream().findFirst();
    }

    /** Historico completo (vigente, borrador y reemplazados) SOLO con metadatos, del mas reciente al mas antiguo. */
    public List<Meta> historial(UUID org) {
        return jdbc.query("SELECT " + META + " FROM perfiles_riesgo WHERE organizacion_id = ? ORDER BY version_perfil DESC LIMIT 200", MAPEO, org);
    }

    public int siguienteVersion(UUID org) {
        Integer v = jdbc.queryForObject("SELECT COALESCE(MAX(version_perfil), 0) + 1 FROM perfiles_riesgo WHERE organizacion_id = ?", Integer.class, org);
        return v == null ? 1 : v;
    }

    /** Crea el borrador. El indice unico parcial impide dos borradores a la vez (DuplicateKeyException). */
    public UUID crearBorrador(UUID org, int version, String versionBanco, String versionConsentimiento, UUID actor) {
        return jdbc.queryForObject("""
                INSERT INTO perfiles_riesgo (organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at, consentimiento_por, creado_por, actualizado_por)
                VALUES (?, ?, ?, 'EN_CURSO', ?, now(), ?, ?, ?) RETURNING id
                """, UUID.class, org, version, versionBanco, versionConsentimiento, actor, actor, actor);
    }

    public Optional<Contenido> contenido(UUID org, UUID id) {
        return jdbc.query("SELECT respuestas_cifradas, clave_version FROM perfiles_riesgo WHERE organizacion_id = ? AND id = ? AND respuestas_cifradas IS NOT NULL",
                (rs, n) -> new Contenido(rs.getBytes(1), rs.getString(2)), org, id).stream().findFirst();
    }

    /** Solo un borrador se modifica; un perfil finalizado o reemplazado es inmutable desde la aplicacion. */
    public int guardarBorrador(UUID org, UUID id, byte[] cifrado, String claveVersion, String versionBanco, UUID actor) {
        return jdbc.update("UPDATE perfiles_riesgo SET respuestas_cifradas = ?, clave_version = ?, version_banco = ?, actualizado_at = now(), actualizado_por = ? "
                + "WHERE organizacion_id = ? AND id = ? AND estado = 'EN_CURSO'", cifrado, claveVersion, versionBanco, actor, org, id);
    }

    /** El perfil vigente pasa a REEMPLAZADO (primero: el indice unico solo admite un FINALIZADO). */
    public int reemplazarVigente(UUID org) {
        return jdbc.update("UPDATE perfiles_riesgo SET estado = 'REEMPLAZADO', reemplazado_at = now() WHERE organizacion_id = ? AND estado = 'FINALIZADO'", org);
    }

    public int finalizar(UUID org, UUID id, byte[] cifrado, String claveVersion, String versionBanco, UUID actor) {
        return jdbc.update("UPDATE perfiles_riesgo SET estado = 'FINALIZADO', respuestas_cifradas = ?, clave_version = ?, version_banco = ?, actualizado_at = now(), actualizado_por = ?,"
                + " finalizado_at = now(), finalizado_por = ? WHERE organizacion_id = ? AND id = ? AND estado = 'EN_CURSO'", cifrado, claveVersion, versionBanco, actor, actor, org, id);
    }
}
