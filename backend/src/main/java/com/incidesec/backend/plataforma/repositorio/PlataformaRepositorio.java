package com.incidesec.backend.plataforma.repositorio;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Acceso JDBC al plano de PLATAFORMA (tablas de la V6, aplicada en Incidesec_test el 2026-11-13: administradores_plataforma, sesiones_plataforma, eventos_plataforma,
 * invitaciones_admin) y a la creacion de una organizacion PENDIENTE con su ADMIN inicial. SQL fijo y parametrizado.
 * Nunca lee contenido empresarial (incidentes, evidencias, senales, correos, IA): solo organizaciones, usuarios y conteos.
 * No es un @Repository: lo crea PlataformaConfig solo si incidesec.plataforma.habilitada=true (y la V6 existe).
 */
public class PlataformaRepositorio {

    public record Admin(UUID id, String correo, String nombre, String passwordHash, String totpCifrado, boolean totpConfirmado, String estado,
            long ultimoPaso, Instant creadoAt) {
        @Override
        public String toString() { // nunca el hash ni la semilla cifrada en registros (auditoria 2026-11-13, B4)
            return "Admin[id=" + id + ", estado=" + estado + "]";
        }
    }

    public record Invitacion(UUID id, UUID organizacionId, UUID usuarioId, String correo, String estado, Instant expiraAt, String organizacion,
            String dominio) {
    }

    public record OrganizacionResumen(UUID id, String nombre, String dominio, boolean activa, Instant creadaAt, int usuarios,
            String invitacionEstado, Instant invitacionExpira, String envioEstado) {
    }

    private final JdbcTemplate jdbc;

    public PlataformaRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant t(ResultSet rs, String c) throws SQLException {
        OffsetDateTime v = rs.getObject(c, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    /** true si las tablas de la V6 existen en la base efectiva. */
    public boolean esquemaDisponible() {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM unnest(ARRAY['administradores_plataforma','sesiones_plataforma','eventos_plataforma','invitaciones_admin']) t
                 WHERE to_regclass('public.' || t) IS NOT NULL
                """, Integer.class);
        return n != null && n == 4;
    }

    // ------------------------------------------------------------------------------------------------ administradores

    private static final String SELECT_ADMIN = """
            SELECT id, correo, nombre, password_hash, totp_secreto_cifrado, totp_confirmado_at IS NOT NULL AS confirmado, estado, totp_ultimo_paso, created_at
              FROM administradores_plataforma
            """;

    private static Admin admin(ResultSet rs, int n) throws SQLException {
        return new Admin(rs.getObject("id", UUID.class), rs.getString("correo"), rs.getString("nombre"), rs.getString("password_hash"),
                rs.getString("totp_secreto_cifrado"), rs.getBoolean("confirmado"), rs.getString("estado"), rs.getLong("totp_ultimo_paso"),
                t(rs, "created_at"));
    }

    public int contarAdmins() {
        return jdbc.queryForObject("SELECT count(*) FROM administradores_plataforma", Integer.class);
    }

    public Optional<Admin> adminPorCorreo(String correo) {
        return jdbc.query(SELECT_ADMIN + " WHERE lower(correo) = lower(?)", PlataformaRepositorio::admin, correo).stream().findFirst();
    }

    public Optional<Admin> admin(UUID id) {
        return jdbc.query(SELECT_ADMIN + " WHERE id = ?", PlataformaRepositorio::admin, id).stream().findFirst();
    }

    public UUID crearAdmin(String correo, String nombre, String passwordHash, UUID creadoPor) {
        return jdbc.queryForObject("""
                INSERT INTO administradores_plataforma (correo, nombre, password_hash, creado_por) VALUES (?, ?, ?, ?) RETURNING id
                """, UUID.class, correo, nombre, passwordHash, creadoPor);
    }

    /**
     * Renueva el alta VENCIDA de la cuenta del bootstrap (PENDIENTE_MFA, creada antes de la ventana): contrasena temporal nueva, semilla
     * pendiente descartada y ventana reiniciada (created_at). Solo si no hay ningun administrador ACTIVO. Devuelve true si renovo.
     */
    public boolean renovarAltaVencida(String correo, String passwordHash, java.time.Duration ventana) {
        return jdbc.update("""
                UPDATE administradores_plataforma SET password_hash = ?, totp_secreto_cifrado = NULL, created_at = now()
                 WHERE lower(correo) = lower(?) AND estado = 'PENDIENTE_MFA' AND created_at < now() - make_interval(secs => ?)
                   AND NOT EXISTS (SELECT 1 FROM administradores_plataforma WHERE estado = 'ACTIVO')
                """, passwordHash, correo, (double) ventana.toSeconds()) == 1;
    }

    /** Guarda la semilla TOTP cifrada mientras la inscripcion esta pendiente (no cambia el estado). */
    public void guardarTotpPendiente(UUID id, String cifrado) {
        jdbc.update("UPDATE administradores_plataforma SET totp_secreto_cifrado = ? WHERE id = ? AND totp_confirmado_at IS NULL", cifrado, id);
    }

    /** Activa la cuenta: TOTP confirmado y la contrasena temporal del bootstrap sustituida por la elegida por su titular. */
    public boolean confirmarTotp(UUID id, long paso, String nuevoHash) {
        return jdbc.update("""
                UPDATE administradores_plataforma SET totp_confirmado_at = now(), totp_ultimo_paso = ?, estado = 'ACTIVO', password_hash = ?,
                       cambio_password_requerido = false
                 WHERE id = ? AND totp_confirmado_at IS NULL AND totp_secreto_cifrado IS NOT NULL
                """, paso, nuevoHash, id) == 1;
    }

    /** Anti-reutilizacion atomica: solo avanza si el paso es estrictamente mayor que el ultimo aceptado. */
    public boolean consumirPaso(UUID id, long paso) {
        return jdbc.update("UPDATE administradores_plataforma SET totp_ultimo_paso = ? WHERE id = ? AND totp_ultimo_paso < ?", paso, id, paso) == 1;
    }

    // ------------------------------------------------------------------------------------------------------ sesiones

    public void crearSesion(UUID adminId, String tokenHash, Instant expira, String ip) {
        jdbc.update("""
                INSERT INTO sesiones_plataforma (administrador_id, token_hash, mfa_verificado_at, expira_at, ip_origen)
                VALUES (?, ?, now(), ?, ?::inet)
                """, adminId, tokenHash, java.sql.Timestamp.from(expira), ip);
    }

    /** Administrador de una sesion vigente (no revocada, no vencida) cuyo estado es ACTIVO. */
    public Optional<Admin> adminDeSesion(String tokenHash) {
        return jdbc.query("""
                SELECT a.id, a.correo, a.nombre, a.password_hash, a.totp_secreto_cifrado, a.totp_confirmado_at IS NOT NULL AS confirmado, a.estado,
                       a.totp_ultimo_paso, a.created_at
                  FROM administradores_plataforma a JOIN sesiones_plataforma s ON s.administrador_id = a.id
                 WHERE s.token_hash = ? AND s.revocada_at IS NULL AND s.expira_at > now() AND a.estado = 'ACTIVO'
                """, PlataformaRepositorio::admin, tokenHash).stream().findFirst();
    }

    public void tocarSesion(String tokenHash) {
        jdbc.update("UPDATE sesiones_plataforma SET ultimo_uso_at = now() WHERE token_hash = ?", tokenHash);
    }

    public void revocarSesion(String tokenHash) {
        jdbc.update("UPDATE sesiones_plataforma SET revocada_at = now() WHERE token_hash = ? AND revocada_at IS NULL", tokenHash);
    }

    // ------------------------------------------------------------------------------------------------------- eventos

    public void evento(UUID adminId, String accion, UUID organizacionId, String detalleJson) {
        jdbc.update("INSERT INTO eventos_plataforma (administrador_id, accion, organizacion_id, detalle, correlacion_id) VALUES (?, ?, ?, ?::jsonb, gen_random_uuid())",
                adminId, accion, organizacionId, detalleJson);
    }

    // ------------------------------------------------------------------------------------------------- organizaciones

    public boolean dominioOcupado(String dominio) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM organizaciones WHERE lower(dominio) = lower(?) AND deleted_at IS NULL)",
                Boolean.class, dominio));
    }

    /** Organizacion INACTIVA (pendiente de activacion), catalogo de permisos, rol ADMIN con todos y su usuario INACTIVO. */
    public UUID[] crearOrganizacionPendiente(String nombre, String dominio, String correoAdmin, String nombreAdmin, String hashInutilizable,
            Map<String, String> catalogo) {
        UUID org = jdbc.queryForObject("INSERT INTO organizaciones (nombre, dominio, activa) VALUES (?, ?, false) RETURNING id", UUID.class, nombre, dominio);
        catalogo.forEach((codigo, descripcion) -> jdbc.update("INSERT INTO permisos (codigo, descripcion) VALUES (?, ?) ON CONFLICT (codigo) DO NOTHING",
                codigo, descripcion));
        UUID rol = jdbc.queryForObject("INSERT INTO roles (organizacion_id, codigo, nombre) VALUES (?, 'ADMIN', 'Administrador') RETURNING id", UUID.class, org);
        jdbc.update("INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id) SELECT ?, ?, id FROM permisos WHERE codigo = ANY (?)", org, rol,
                catalogo.keySet().toArray(String[]::new));
        UUID usuario = jdbc.queryForObject("""
                INSERT INTO usuarios (organizacion_id, correo, nombre, password_hash, activo) VALUES (?, ?, ?, ?, false) RETURNING id
                """, UUID.class, org, correoAdmin, nombreAdmin, hashInutilizable);
        jdbc.update("INSERT INTO usuario_roles (organizacion_id, usuario_id, rol_id) VALUES (?, ?, ?)", org, usuario, rol);
        jdbc.update("INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, despues, correlacion_id) "
                + "VALUES (?, NULL, 'ORGANIZACION_CREADA_PLATAFORMA', 'organizacion', ?, '{}'::jsonb, gen_random_uuid())", org, org);
        return new UUID[] { org, usuario };
    }

    public List<OrganizacionResumen> organizaciones(int limite) {
        return jdbc.query("""
                SELECT o.id, o.nombre, o.dominio, o.activa, o.created_at,
                       (SELECT count(*) FROM usuarios u WHERE u.organizacion_id = o.id AND u.deleted_at IS NULL) AS usuarios,
                       i.estado AS inv_estado, i.expira_at AS inv_expira, i.envio_estado
                  FROM organizaciones o
                  LEFT JOIN LATERAL (SELECT estado, expira_at, envio_estado FROM invitaciones_admin x WHERE x.organizacion_id = o.id
                                      ORDER BY x.creada_at DESC LIMIT 1) i ON true
                 WHERE o.deleted_at IS NULL ORDER BY o.created_at DESC LIMIT ?
                """, (rs, n) -> new OrganizacionResumen(rs.getObject("id", UUID.class), rs.getString("nombre"), rs.getString("dominio"),
                rs.getBoolean("activa"), t(rs, "created_at"), rs.getInt("usuarios"), rs.getString("inv_estado"), t(rs, "inv_expira"),
                rs.getString("envio_estado")), limite);
    }

    public int fijarActiva(UUID org, boolean activa) {
        return jdbc.update("UPDATE organizaciones SET activa = ? WHERE id = ? AND deleted_at IS NULL", activa, org);
    }

    /** Rol ADMIN vigente de una organizacion vigente (vacio si la organizacion no existe o no tiene ADMIN). */
    public java.util.Optional<UUID> rolAdmin(UUID org) {
        return jdbc.query("""
                SELECT r.id FROM roles r JOIN organizaciones o ON o.id = r.organizacion_id
                 WHERE o.id = ? AND o.deleted_at IS NULL AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
                """, (rs, n) -> rs.getObject("id", UUID.class), org).stream().findFirst();
    }

    /**
     * Sincroniza permisos: asegura que {@code codigos} existan en el catalogo y concede al ADMIN de UNA organizacion los que le falten
     * (idempotente). Devuelve solo los agregados. Escribe unicamente rol_permisos y auditoria; nunca lee contenido de la organizacion.
     */
    public List<String> sincronizarPermisosAdmin(UUID org, UUID rol, Map<String, String> catalogo) {
        catalogo.forEach((codigo, descripcion) -> jdbc.update("INSERT INTO permisos (codigo, descripcion) VALUES (?, ?) ON CONFLICT (codigo) DO NOTHING",
                codigo, descripcion));
        List<String> agregados = jdbc.query("""
                WITH ins AS (
                    INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id)
                    SELECT ?, ?, p.id FROM permisos p WHERE p.codigo = ANY (?)
                    ON CONFLICT DO NOTHING RETURNING permiso_id)
                SELECT p.codigo FROM ins JOIN permisos p ON p.id = ins.permiso_id ORDER BY p.codigo
                """, (rs, n) -> rs.getString("codigo"), org, rol, catalogo.keySet().toArray(String[]::new));
        for (String codigo : agregados) {
            jdbc.update("INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, despues, correlacion_id) "
                    + "VALUES (?, NULL, 'SINCRONIZACION_PERMISOS_PLATAFORMA', 'rol', ?, jsonb_build_object('motivo', 'SINCRONIZACION_PERMISOS_PLATAFORMA', "
                    + "'agregados', jsonb_build_array(?::text), 'retirados', '[]'::jsonb), gen_random_uuid())", org, rol, codigo);
        }
        return agregados;
    }

    // --------------------------------------------------------------------------------------------------- invitaciones

    public UUID crearInvitacion(UUID org, UUID usuario, String correo, String tokenHash, Instant expira, UUID creadaPor) {
        return jdbc.queryForObject("""
                INSERT INTO invitaciones_admin (organizacion_id, usuario_id, correo, token_hash, expira_at, creada_por) VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """, UUID.class, org, usuario, correo, tokenHash, java.sql.Timestamp.from(expira), creadaPor);
    }

    /** Invalida las invitaciones pendientes de la organizacion (reenvio): los enlaces anteriores dejan de servir. */
    public int revocarPendientes(UUID org) {
        return jdbc.update("UPDATE invitaciones_admin SET estado = 'REVOCADA' WHERE organizacion_id = ? AND estado = 'PENDIENTE'", org);
    }

    public void marcarEnvio(UUID invitacion, String estado) {
        jdbc.update("UPDATE invitaciones_admin SET envio_estado = ? WHERE id = ?", estado, invitacion);
    }

    public Optional<Invitacion> invitacionPorHash(String tokenHash) {
        return jdbc.query("""
                SELECT i.id, i.organizacion_id, i.usuario_id, i.correo, i.estado, i.expira_at, o.nombre, o.dominio
                  FROM invitaciones_admin i JOIN organizaciones o ON o.id = i.organizacion_id
                 WHERE i.token_hash = ?
                """, (rs, n) -> new Invitacion(rs.getObject("id", UUID.class), rs.getObject("organizacion_id", UUID.class),
                rs.getObject("usuario_id", UUID.class), rs.getString("correo"), rs.getString("estado"), t(rs, "expira_at"), rs.getString("nombre"),
                rs.getString("dominio")), tokenHash).stream().findFirst();
    }

    public Optional<Invitacion> ultimaInvitacion(UUID org) {
        return jdbc.query("""
                SELECT i.id, i.organizacion_id, i.usuario_id, i.correo, i.estado, i.expira_at, o.nombre, o.dominio
                  FROM invitaciones_admin i JOIN organizaciones o ON o.id = i.organizacion_id
                 WHERE i.organizacion_id = ? ORDER BY (i.estado = 'USADA') DESC, i.creada_at DESC LIMIT 1
                """, (rs, n) -> new Invitacion(rs.getObject("id", UUID.class), rs.getObject("organizacion_id", UUID.class),
                rs.getObject("usuario_id", UUID.class), rs.getString("correo"), rs.getString("estado"), t(rs, "expira_at"), rs.getString("nombre"),
                rs.getString("dominio")), org).stream().findFirst();
    }

    /** Consumo ATOMICO: solo una peticion puede pasar de PENDIENTE (vigente) a USADA. */
    public boolean consumir(UUID invitacion) {
        return jdbc.update("UPDATE invitaciones_admin SET estado = 'USADA', usada_at = now() WHERE id = ? AND estado = 'PENDIENTE' AND expira_at > now()",
                invitacion) == 1;
    }

    /** Fila de la organizacion bloqueada hasta el fin de la transaccion (reenviar y aceptar no se cruzan). */
    public void bloquearOrganizacion(UUID org) {
        jdbc.query("SELECT id FROM organizaciones WHERE id = ? FOR UPDATE", (rs, n) -> null, org);
    }

    /** false si el usuario ya estaba activo (nunca se sobrescribe la contrasena de un ADMIN ya activado). */
    public boolean activarAdmin(UUID org, UUID usuario, String passwordHash) {
        if (jdbc.update("UPDATE usuarios SET password_hash = ?, password_cambiada_at = now(), activo = true WHERE organizacion_id = ? AND id = ? AND activo = false",
                passwordHash, org, usuario) != 1) return false;
        jdbc.update("UPDATE organizaciones SET activa = true WHERE id = ?", org);
        jdbc.update("INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, despues, correlacion_id) "
                + "VALUES (?, ?, 'ADMIN_INICIAL_ACTIVADO', 'usuario', ?, '{}'::jsonb, gen_random_uuid())", org, usuario, usuario);
        return true;
    }
}
