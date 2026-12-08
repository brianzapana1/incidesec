package com.incidesec.backend.notificaciones.repositorio;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Notificaciones internas sobre la tabla existente notificaciones (sin cambios de esquema). Para el canal IN_APP el estado se lee asi:
 * PENDIENTE = sin leer; ENVIADA = leida por su destinatario (enviada_at = cuando la leyo). Toda consulta de lectura lleva organizacion_id
 * y usuario_destino_id de la sesion. contenido->>'permiso' es el permiso que exige ver la entidad enlazada: quien ya no lo tiene deja de
 * ver la notificacion.
 * shortcut: "leida" reutiliza estado/enviada_at; si se aprueba H-06 (columna leida_at) cambian solo estas consultas.
 */
@Repository
public class NotificacionRepositorio {

    public record Fila(UUID id, String tipo, String contenido, boolean leida, Instant creadaAt, Instant leidaAt) {
    }

    /**
     * Lista blanca: sin la clave permiso, o con un permiso que el usuario no tiene, la fila no se ve (NULL = ANY no es verdadero).
     * Un aviso sobre una senal solo cuenta mientras esa senal siga PENDIENTE y vigente: revisarla, descartarla o asociarla lo retira
     * (auditoria 2026-11-14, hallazgo 2); reabrirla lo devuelve.
     */
    private static final String PROPIAS = " FROM notificaciones n WHERE n.organizacion_id = ? AND n.usuario_destino_id = ? AND n.canal = 'IN_APP' "
            + "AND n.estado IN ('PENDIENTE', 'ENVIADA') AND n.contenido->>'permiso' = ANY (?) "
            + "AND (n.contenido->>'senalId' IS NULL OR n.estado = 'ENVIADA' OR EXISTS (SELECT 1 FROM senales s WHERE s.organizacion_id = n.organizacion_id "
            + "AND s.id = (n.contenido->>'senalId')::uuid AND s.estado = 'PENDIENTE' AND s.deleted_at IS NULL))";

    private final JdbcTemplate jdbc;

    public NotificacionRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant t(ResultSet rs, String col) throws SQLException {
        OffsetDateTime v = rs.getObject(col, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    private static String[] arreglo(Set<String> permisos) {
        return permisos.toArray(String[]::new);
    }

    public List<Fila> listar(UUID org, UUID usuario, Set<String> permisos, boolean soloNoLeidas, int tamano, long desplazamiento) {
        return jdbc.query("SELECT n.id, n.tipo, n.contenido::text AS contenido, n.estado, n.created_at, n.enviada_at" + PROPIAS + (soloNoLeidas ? " AND n.estado = 'PENDIENTE'" : "")
                + " ORDER BY n.created_at DESC, n.id LIMIT ? OFFSET ?", (rs, n) -> new Fila(rs.getObject("id", UUID.class), rs.getString("tipo"), rs.getString("contenido"),
                        "ENVIADA".equals(rs.getString("estado")), t(rs, "created_at"), t(rs, "enviada_at")),
                org, usuario, arreglo(permisos), tamano, desplazamiento);
    }

    public long contar(UUID org, UUID usuario, Set<String> permisos, boolean soloNoLeidas) {
        return jdbc.queryForObject("SELECT count(*)" + PROPIAS + (soloNoLeidas ? " AND n.estado = 'PENDIENTE'" : ""), Long.class, org, usuario, arreglo(permisos));
    }

    /** id null: todas las propias sin leer. Devuelve cuantas cambiaron (0 si no es propia, no existe o ya estaba leida). */
    public int marcarLeidas(UUID org, UUID usuario, Set<String> permisos, UUID id) {
        // greatest: el CHECK exige enviada_at >= created_at y now() es el inicio de ESTA transaccion (puede ser anterior a una fila recien creada)
        return jdbc.update("UPDATE notificaciones SET estado = 'ENVIADA', enviada_at = greatest(now(), created_at) WHERE id IN (SELECT n.id" + PROPIAS
                + " AND n.estado = 'PENDIENTE' AND (?::uuid IS NULL OR n.id = ?::uuid))", org, usuario, arreglo(permisos), id, id);
    }

    public boolean existe(UUID org, UUID usuario, Set<String> permisos, UUID id) {
        return jdbc.queryForObject("SELECT EXISTS (SELECT 1" + PROPIAS + " AND n.id = ?)", Boolean.class, org, usuario, arreglo(permisos), id);
    }

    /**
     * Regla determinista SENAL_RELEVANTE: una notificacion por usuario con SENALES_REVISAR y SENALES_LEER, por grupo (regla Wazuh, agente, hora de
     * recepcion) de senales PENDIENTES con nivel Wazuh >= nivelMinimo recibidas en las ultimas `horas`. Una sola sentencia para todas las
     * organizaciones: cada fila nace con la organizacion de SU senal y solo se une a usuarios activos de esa misma organizacion activa.
     * Idempotente por (organizacion_id, idempotencia_clave): repetir la sentencia no duplica. Devuelve la organizacion de cada fila creada.
     */
    public List<UUID> generarSenalesRelevantes(int nivelMinimo, int horas, String regla) {
        return jdbc.query("""
                INSERT INTO notificaciones (organizacion_id, usuario_destino_id, tipo, canal, idempotencia_clave, contenido)
                SELECT DISTINCT ON (g.organizacion_id, g.clave, u.id)
                       g.organizacion_id, u.id, 'OTRA', 'IN_APP', 'SENAL:' || g.clave || ':' || u.id,
                       jsonb_build_object('subtipo', 'SENAL_RELEVANTE',
                           'prioridad', CASE WHEN g.nivel >= 15 THEN 'CRITICA' WHEN g.nivel >= 12 THEN 'ALTA' ELSE 'MEDIA' END,
                           'senalId', g.senal_id, 'titulo', g.titulo, 'equipo', g.equipo, 'nivelWazuh', g.nivel,
                           'enlace', '/senales/' || g.senal_id, 'permiso', 'SENALES_LEER', 'regla', ?::text)
                  FROM (SELECT s.organizacion_id, s.id AS senal_id, left(s.titulo, 160) AS titulo, w.wazuh_agent_name AS equipo, w.wazuh_rule_level AS nivel,
                               s.recibida_at,
                               md5(coalesce(w.wazuh_rule_id, '') || '|' || coalesce(w.wazuh_agent_id, '') || '|'
                                   || to_char(date_trunc('hour', s.recibida_at AT TIME ZONE 'UTC'), 'YYYYMMDDHH24')) AS clave
                          FROM senales s
                          JOIN senales_wazuh w ON w.organizacion_id = s.organizacion_id AND w.senal_id = s.id
                         WHERE s.deleted_at IS NULL AND s.estado = 'PENDIENTE' AND w.wazuh_rule_level >= ?
                           AND s.recibida_at > now() - make_interval(hours => ?)) g
                  JOIN organizaciones o ON o.id = g.organizacion_id AND o.activa AND o.deleted_at IS NULL
                  JOIN usuarios u ON u.organizacion_id = g.organizacion_id AND u.activo AND u.deleted_at IS NULL
                 -- destinatario: revisa senales (SENALES_REVISAR) y puede abrirlas (SENALES_LEER, el permiso de la lista blanca); sin ambos no nace la fila
                 WHERE (SELECT count(DISTINCT p.codigo) FROM usuario_roles ur
                                 JOIN roles r ON r.organizacion_id = ur.organizacion_id AND r.id = ur.rol_id AND r.deleted_at IS NULL
                                 JOIN rol_permisos rp ON rp.organizacion_id = ur.organizacion_id AND rp.rol_id = ur.rol_id
                                 JOIN permisos p ON p.id = rp.permiso_id AND p.codigo IN ('SENALES_REVISAR', 'SENALES_LEER')
                                WHERE ur.organizacion_id = u.organizacion_id AND ur.usuario_id = u.id) = 2
                 ORDER BY g.organizacion_id, g.clave, u.id, g.nivel DESC, g.recibida_at DESC
                ON CONFLICT (organizacion_id, idempotencia_clave) WHERE idempotencia_clave IS NOT NULL DO NOTHING
                RETURNING organizacion_id
                """, (rs, n) -> rs.getObject(1, UUID.class), regla, nivelMinimo, horas);
    }

    // ------------------------------------------------------------------------------------- correo (cola persistente sobre la misma tabla)
    // Las filas EMAIL son la cola de salida: PENDIENTE -> PROCESANDO -> ENVIADA | FALLIDA (reintento) | CANCELADA. Las consultas de la campana
    // filtran canal = 'IN_APP' y estas filtran canal = 'EMAIL': los dos significados de estado no se cruzan (auditoria 2026-11-14, B4).

    public record Correo(UUID id, UUID org, UUID usuario, String contenido, int intentos, int maxIntentos) {
    }

    public record Destinatario(String correo, String idioma) {
    }

    /**
     * Una fila EMAIL por cada aviso interno SENAL_RELEVANTE aun sin leer cuya prioridad este en `prioridades`. Idempotente: la clave deriva de la
     * del aviso interno, asi que repetir la sentencia no encola dos veces. Devuelve cuantas filas nacieron.
     */
    public int encolarCorreos(Set<String> prioridades, int horas) {
        return jdbc.update("""
                INSERT INTO notificaciones (organizacion_id, usuario_destino_id, tipo, canal, idempotencia_clave, contenido)
                SELECT n.organizacion_id, n.usuario_destino_id, n.tipo, 'EMAIL', 'EMAIL:' || n.idempotencia_clave, n.contenido
                  FROM notificaciones n
                 WHERE n.canal = 'IN_APP' AND n.estado = 'PENDIENTE' AND n.idempotencia_clave IS NOT NULL AND n.usuario_destino_id IS NOT NULL
                   AND n.contenido->>'subtipo' = 'SENAL_RELEVANTE' AND n.contenido->>'prioridad' = ANY (?)
                   AND n.created_at > now() - make_interval(hours => ?)
                ON CONFLICT (organizacion_id, idempotencia_clave) WHERE idempotencia_clave IS NOT NULL DO NOTHING
                """, arreglo(prioridades), horas);
    }

    /**
     * Toma un lote para ESTA instancia (SKIP LOCKED: dos instancias no toman la misma fila) y cuenta el intento. Tambien retoma lo que otra
     * instancia dejo en PROCESANDO hace mas de 10 minutos (caida a mitad de envio); si esa caida fue en su ultimo intento, la fila se cierra
     * como FALLIDA (SIN_CIERRE) para que no quede tomada para siempre.
     */
    public List<Correo> tomarCorreos(String instancia, int lote) {
        jdbc.update("UPDATE notificaciones SET estado = 'FALLIDA', ultimo_error_redactado = 'SIN_CIERRE', tomada_por = NULL, tomada_at = NULL "
                + "WHERE canal = 'EMAIL' AND estado = 'PROCESANDO' AND intentos >= max_intentos AND tomada_at < now() - interval '10 minutes'");
        return jdbc.query("""
                UPDATE notificaciones SET estado = 'PROCESANDO', tomada_por = ?, tomada_at = now(), intentos = intentos + 1
                 WHERE id IN (SELECT id FROM notificaciones
                               WHERE canal = 'EMAIL' AND intentos < max_intentos
                                 AND ((estado IN ('PENDIENTE', 'FALLIDA') AND coalesce(proximo_intento_at, programada_at) <= now())
                                      OR (estado = 'PROCESANDO' AND tomada_at < now() - interval '10 minutes'))
                               ORDER BY programada_at, id LIMIT ? FOR UPDATE SKIP LOCKED)
                RETURNING id, organizacion_id, usuario_destino_id, contenido::text AS contenido, intentos, max_intentos
                """, (rs, n) -> new Correo(rs.getObject("id", UUID.class), rs.getObject("organizacion_id", UUID.class), rs.getObject("usuario_destino_id", UUID.class),
                        rs.getString("contenido"), rs.getInt("intentos"), rs.getInt("max_intentos")), instancia, lote);
    }

    /**
     * Se comprueba de nuevo al enviar, no al encolar: usuario y organizacion activos, TODOS los permisos indicados siguen vigentes y la senal
     * sigue PENDIENTE. Vacio = el correo ya no corresponde (se cancela, no se reintenta).
     */
    public Optional<Destinatario> destinatario(UUID org, UUID usuario, Set<String> permisos, UUID senal) {
        return jdbc.query("""
                SELECT u.correo, coalesce(c.idioma, 'es') AS idioma
                  FROM usuarios u
                  JOIN organizaciones o ON o.id = u.organizacion_id AND o.activa AND o.deleted_at IS NULL
                  LEFT JOIN configuracion_organizacion c ON c.organizacion_id = u.organizacion_id
                 WHERE u.organizacion_id = ? AND u.id = ? AND u.activo AND u.deleted_at IS NULL
                   AND (SELECT count(DISTINCT p.codigo) FROM usuario_roles ur
                                 JOIN roles r ON r.organizacion_id = ur.organizacion_id AND r.id = ur.rol_id AND r.deleted_at IS NULL
                                 JOIN rol_permisos rp ON rp.organizacion_id = ur.organizacion_id AND rp.rol_id = ur.rol_id
                                 JOIN permisos p ON p.id = rp.permiso_id AND p.codigo = ANY (?)
                                WHERE ur.organizacion_id = u.organizacion_id AND ur.usuario_id = u.id) = ?
                   AND EXISTS (SELECT 1 FROM senales s WHERE s.organizacion_id = u.organizacion_id AND s.id = ? AND s.estado = 'PENDIENTE' AND s.deleted_at IS NULL)
                """, (rs, n) -> new Destinatario(rs.getString("correo"), rs.getString("idioma")), org, usuario, arreglo(permisos), permisos.size(), senal).stream().findFirst();
    }

    /** Cierra el intento de una fila que ESTA instancia tiene en PROCESANDO. estado: ENVIADA, FALLIDA (reintento en `minutos`) o CANCELADA. */
    public void cerrarCorreo(UUID id, String instancia, String estado, String error, int minutos) {
        jdbc.update("""
                UPDATE notificaciones SET estado = ?, ultimo_error_redactado = ?, tomada_por = NULL, tomada_at = NULL,
                       enviada_at = CASE WHEN ? = 'ENVIADA' THEN greatest(now(), created_at) END,
                       proximo_intento_at = CASE WHEN ? = 'FALLIDA' THEN now() + make_interval(mins => ?) END
                 WHERE id = ? AND canal = 'EMAIL' AND estado = 'PROCESANDO' AND tomada_por = ?
                """, estado, error, estado, estado, minutos, id, instancia);
    }

    // ------------------------------------------------------------------------------------- eventos operativos (correo retenido, incidentes, liberaciones)

    /**
     * Aviso interno de un evento (sin contenido del correo ni de la alerta: solo subtipo, prioridad y enlace interno). Destinatarios: usuarios activos de la MISMA
     * organizacion que tienen TODOS los permisos de `destino`; `soloUsuario` limita a una persona y `excluir` omite a quien origino el evento. Idempotente por
     * (clave, usuario): repetir el evento no duplica el aviso. Devuelve cuantos avisos nacieron.
     */
    public int emitirEvento(UUID org, String subtipo, String prioridad, String enlace, String permisoVer, Set<String> destino, String clave, UUID soloUsuario, UUID excluir) {
        return emitirEvento(org, subtipo, prioridad, enlace, permisoVer, destino, clave, soloUsuario, excluir, null);
    }

    /** datosJson: objeto JSON con datos NO sensibles que describen el evento (codigo del incidente, equipo, motivo...); null = aviso generico como antes. */
    public int emitirEvento(UUID org, String subtipo, String prioridad, String enlace, String permisoVer, Set<String> destino, String clave, UUID soloUsuario, UUID excluir, String datosJson) {
        return jdbc.update("""
                INSERT INTO notificaciones (organizacion_id, usuario_destino_id, tipo, canal, idempotencia_clave, contenido)
                SELECT u.organizacion_id, u.id, 'OTRA', 'IN_APP', 'EVT:' || ? || ':' || u.id,
                       jsonb_build_object('subtipo', ?::text, 'prioridad', ?::text, 'enlace', ?::text, 'permiso', ?::text)
                         || CASE WHEN ?::text IS NULL THEN '{}'::jsonb ELSE jsonb_build_object('datos', ?::jsonb) END
                  FROM usuarios u
                  JOIN organizaciones o ON o.id = u.organizacion_id AND o.activa AND o.deleted_at IS NULL
                 WHERE u.organizacion_id = ? AND u.activo AND u.deleted_at IS NULL
                   AND (?::uuid IS NULL OR u.id = ?::uuid) AND (?::uuid IS NULL OR u.id <> ?::uuid)
                   AND (SELECT count(DISTINCT p.codigo) FROM usuario_roles ur
                                 JOIN roles r ON r.organizacion_id = ur.organizacion_id AND r.id = ur.rol_id AND r.deleted_at IS NULL
                                 JOIN rol_permisos rp ON rp.organizacion_id = ur.organizacion_id AND rp.rol_id = ur.rol_id
                                 JOIN permisos p ON p.id = rp.permiso_id AND p.codigo = ANY (?)
                                WHERE ur.organizacion_id = u.organizacion_id AND ur.usuario_id = u.id) = ?
                ON CONFLICT (organizacion_id, idempotencia_clave) WHERE idempotencia_clave IS NOT NULL DO NOTHING
                """, clave, subtipo, prioridad, enlace, permisoVer, datosJson, datosJson, org, soloUsuario, soloUsuario, excluir, excluir, arreglo(destino), destino.size());
    }

    /** Codigo legible (INC-000017) de un incidente de la organizacion; null si no existe. */
    public String codigoIncidente(UUID org, UUID incidente) {
        return jdbc.queryForList("SELECT codigo FROM incidentes WHERE organizacion_id = ? AND id = ?", String.class, org, incidente).stream().findFirst().orElse(null);
    }

    /** Una fila EMAIL por cada aviso de evento (subtipos indicados) aun sin leer. Idempotente como encolarCorreos. */
    public int encolarCorreosEventos(Set<String> subtipos, int horas) {
        return jdbc.update("""
                INSERT INTO notificaciones (organizacion_id, usuario_destino_id, tipo, canal, idempotencia_clave, contenido)
                SELECT n.organizacion_id, n.usuario_destino_id, n.tipo, 'EMAIL', 'EMAIL:' || n.idempotencia_clave, n.contenido
                  FROM notificaciones n
                 WHERE n.canal = 'IN_APP' AND n.estado = 'PENDIENTE' AND n.idempotencia_clave LIKE 'EVT:%' AND n.usuario_destino_id IS NOT NULL
                   AND n.contenido->>'subtipo' = ANY (?) AND n.created_at > now() - make_interval(hours => ?)
                ON CONFLICT (organizacion_id, idempotencia_clave) WHERE idempotencia_clave IS NOT NULL DO NOTHING
                """, arreglo(subtipos), horas);
    }

    /** Destinatario de un aviso de evento: usuario y organizacion activos y TODOS los permisos vigentes (se comprueba al enviar). */
    public Optional<Destinatario> destinatarioEvento(UUID org, UUID usuario, Set<String> permisos) {
        return jdbc.query("""
                SELECT u.correo, coalesce(c.idioma, 'es') AS idioma
                  FROM usuarios u
                  JOIN organizaciones o ON o.id = u.organizacion_id AND o.activa AND o.deleted_at IS NULL
                  LEFT JOIN configuracion_organizacion c ON c.organizacion_id = u.organizacion_id
                 WHERE u.organizacion_id = ? AND u.id = ? AND u.activo AND u.deleted_at IS NULL
                   AND (SELECT count(DISTINCT p.codigo) FROM usuario_roles ur
                                 JOIN roles r ON r.organizacion_id = ur.organizacion_id AND r.id = ur.rol_id AND r.deleted_at IS NULL
                                 JOIN rol_permisos rp ON rp.organizacion_id = ur.organizacion_id AND rp.rol_id = ur.rol_id
                                 JOIN permisos p ON p.id = rp.permiso_id AND p.codigo = ANY (?)
                                WHERE ur.organizacion_id = u.organizacion_id AND ur.usuario_id = u.id) = ?
                """, (rs, n) -> new Destinatario(rs.getString("correo"), rs.getString("idioma")), org, usuario, arreglo(permisos), permisos.size()).stream().findFirst();
    }

    /** La regla generadora y el correo escriben por su cuenta: no arrancan contra la base de desarrollo, que no se escribe. */
    public void prohibirBaseDeDesarrollo() {
        if ("incidesec_dev".equals(jdbc.queryForObject("SELECT current_database()", String.class))) {
            throw new IllegalStateException("Las notificaciones automaticas (regla o correo) escriben en la base y no se habilitan contra incidesec_dev.");
        }
    }
}
