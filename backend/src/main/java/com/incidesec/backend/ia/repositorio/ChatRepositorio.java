package com.incidesec.backend.ia.repositorio;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Conversaciones del asistente (tablas existentes conversaciones_ia y mensajes_ia) y recuperacion ESTRUCTURADA para RAG.
 * Toda consulta es fija, parametrizada y filtrada por organizacion_id de la sesion; las conversaciones, ademas, por usuario_id (cada
 * conversacion es privada de su autor). El texto de la pregunta nunca se convierte en SQL: solo se extraen codigos INC-n como parametros.
 */
@Repository
public class ChatRepositorio {

    public record Conversacion(UUID id, UUID incidenteId, String titulo, String estado, Instant creadaAt, Instant actualizadaAt) {
    }

    public record Mensaje(UUID id, String rol, String contenido, String referencias, String permisosContexto, Integer tokens, Instant creadaAt) {
    }

    public record IncidenteBreve(UUID id, String codigo, String titulo, String estado, String categoria, Instant abiertoAt, boolean responsableEsUsted,
            boolean conResponsable, String nivelRiesgo) {
    }

    public record Detalle(UUID id, String codigo, String titulo, String descripcion, String estado, String categoria, UUID categoriaId, Instant abiertoAt,
            Instant cerradoAt, boolean conResponsable, String activoNombre, String activoTipo) {
    }

    public record SenalBreve(String fuenteTipo, String titulo, Integer severidad, String estado, Instant recibidaAt) {
    }

    private final JdbcTemplate jdbc;

    public ChatRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant t(ResultSet rs, String col) throws SQLException {
        OffsetDateTime v = rs.getObject(col, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    /** Nombre de la organizacion de la SESION (nunca de la pregunta); null si no esta vigente. */
    public String nombreOrganizacion(UUID org) {
        return jdbc.query("SELECT nombre FROM organizaciones WHERE id = ? AND deleted_at IS NULL", (rs, n) -> rs.getString(1), org).stream().findFirst().orElse(null);
    }

    // ------------------------------------------------------------------------------------------------- conversaciones

    private static final RowMapper<Conversacion> CONV = (rs, n) -> new Conversacion(rs.getObject("id", UUID.class),
            rs.getString("incidente_id") == null ? null : UUID.fromString(rs.getString("incidente_id")), rs.getString("titulo"), rs.getString("estado"),
            t(rs, "created_at"), t(rs, "updated_at"));
    private static final String SELECT_CONV = "SELECT id, contexto_autorizado->>'incidenteId' AS incidente_id, titulo, estado, created_at, updated_at FROM conversaciones_ia";

    public Conversacion crear(UUID org, UUID usuario, String titulo, UUID incidenteId) {
        UUID id = jdbc.queryForObject("""
                INSERT INTO conversaciones_ia (organizacion_id, usuario_id, titulo, contexto_autorizado)
                VALUES (?, ?, ?, jsonb_strip_nulls(jsonb_build_object('incidenteId', ?::text))) RETURNING id
                """, UUID.class, org, usuario, titulo, incidenteId == null ? null : incidenteId.toString());
        return conversacion(org, usuario, id).orElseThrow();
    }

    /** Solo la conversacion del propio usuario en su organizacion; cualquier otra (ajena, de otra empresa o borrada) no existe. */
    public Optional<Conversacion> conversacion(UUID org, UUID usuario, UUID id) {
        return jdbc.query(SELECT_CONV + " WHERE organizacion_id = ? AND usuario_id = ? AND id = ? AND deleted_at IS NULL", CONV, org, usuario, id)
                .stream().findFirst();
    }

    /** Bloquea la conversacion propia para escribir; vacio si ya no existe. El llamador comprueba que siga ACTIVA (carrera con cerrar). */
    public Optional<Conversacion> bloquear(UUID org, UUID usuario, UUID id) {
        return jdbc.query(SELECT_CONV + " WHERE organizacion_id = ? AND usuario_id = ? AND id = ? AND deleted_at IS NULL FOR UPDATE", CONV, org, usuario, id)
                .stream().findFirst();
    }

    public List<Conversacion> conversaciones(UUID org, UUID usuario, int retencionDias, int limite) {
        return jdbc.query(SELECT_CONV + """
                 WHERE organizacion_id = ? AND usuario_id = ? AND deleted_at IS NULL AND updated_at > now() - make_interval(days => ?)
                   -- una conversacion sin mensajes (primera pregunta abortada o fallida) deja de listarse a los 10 minutos
                   AND (created_at > now() - interval '10 minutes'
                        OR EXISTS (SELECT 1 FROM mensajes_ia m WHERE m.organizacion_id = conversaciones_ia.organizacion_id AND m.conversacion_id = conversaciones_ia.id))
                 ORDER BY updated_at DESC, id DESC LIMIT ?
                """, CONV, org, usuario, retencionDias, limite);
    }

    public int cerrar(UUID org, UUID usuario, UUID id) {
        return jdbc.update("""
                UPDATE conversaciones_ia SET estado = 'CERRADA', cerrada_at = now()
                 WHERE organizacion_id = ? AND usuario_id = ? AND id = ? AND estado = 'ACTIVA' AND deleted_at IS NULL
                """, org, usuario, id);
    }

    /** Marca actividad (el trigger renueva updated_at) y, si no tenia titulo, usa el inicio de la primera pregunta. */
    public void tocar(UUID org, UUID id, String tituloSiFalta) {
        jdbc.update("UPDATE conversaciones_ia SET titulo = coalesce(titulo, ?) WHERE organizacion_id = ? AND id = ?", tituloSiFalta, org, id);
    }

    /** clock_timestamp(): pregunta y respuesta se insertan en la misma transaccion y deben quedar en ese orden. */
    public UUID agregarMensaje(UUID org, UUID conversacion, UUID resultadoId, String rol, String contenido, String referenciasJson, Integer tokens) {
        return jdbc.queryForObject("""
                INSERT INTO mensajes_ia (organizacion_id, conversacion_id, resultado_ia_id, rol, contenido, referencias, tokens_estimados, creada_at)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, clock_timestamp()) RETURNING id
                """, UUID.class, org, conversacion, resultadoId, rol, contenido, referenciasJson, tokens);
    }

    /** Mensajes visibles (no ocultos y dentro de la retencion), con los permisos que exigia el contexto de cada respuesta. */
    public List<Mensaje> mensajes(UUID org, UUID conversacion, int retencionDias, int limite) {
        return jdbc.query("""
                SELECT * FROM (
                  SELECT m.id, m.rol, m.contenido, m.referencias::text AS referencias, (r.salida->'permisosContexto')::text AS permisos, m.tokens_estimados,
                         m.creada_at
                    FROM mensajes_ia m
                    LEFT JOIN resultados_ia r ON r.organizacion_id = m.organizacion_id AND r.id = m.resultado_ia_id
                   WHERE m.organizacion_id = ? AND m.conversacion_id = ? AND m.oculta_at IS NULL AND m.creada_at > now() - make_interval(days => ?)
                   ORDER BY m.creada_at DESC, m.id DESC LIMIT ?) x
                 ORDER BY creada_at, id
                """, (rs, n) -> new Mensaje(rs.getObject("id", UUID.class), rs.getString("rol"), rs.getString("contenido"), rs.getString("referencias"),
                rs.getString("permisos"), (Integer) rs.getObject("tokens_estimados"), t(rs, "creada_at")), org, conversacion, retencionDias, limite);
    }

    // ------------------------------------------------------------------------------------------ recuperacion (RAG)

    private static final String BREVE = """
            SELECT i.id, i.codigo, i.titulo, i.estado, c.nombre AS categoria, i.abierto_at, i.responsable_id = ? AS es_usted,
                   i.responsable_id IS NOT NULL AS con_resp,
                   (SELECT e.nivel FROM evaluaciones_riesgo e WHERE e.organizacion_id = i.organizacion_id AND e.incidente_id = i.id
                     ORDER BY e.evaluada_at DESC, e.id DESC LIMIT 1) AS nivel
              FROM incidentes i
              LEFT JOIN categorias_incidente c ON c.organizacion_id = i.organizacion_id AND c.id = i.categoria_id AND c.deleted_at IS NULL
            """;

    private static RowMapper<IncidenteBreve> breve(boolean conRiesgo) {
        return (rs, n) -> new IncidenteBreve(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"), rs.getString("estado"),
                rs.getString("categoria"), t(rs, "abierto_at"), rs.getBoolean("es_usted"), rs.getBoolean("con_resp"), conRiesgo ? rs.getString("nivel") : null);
    }

    public record Conteo(String estado, int total) {
    }

    public List<Conteo> conteoPorEstado(UUID org) {
        return jdbc.query("SELECT estado, count(*) AS n FROM incidentes WHERE organizacion_id = ? AND deleted_at IS NULL GROUP BY estado ORDER BY estado",
                (rs, n) -> new Conteo(rs.getString("estado"), rs.getInt("n")), org);
    }

    public List<IncidenteBreve> abiertos(UUID org, UUID usuario, boolean conRiesgo, int limite) {
        return jdbc.query(BREVE + """
                 WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.estado NOT IN ('CERRADO', 'FALSO_POSITIVO')
                 ORDER BY (i.responsable_id = ?) DESC NULLS LAST, i.abierto_at DESC, i.id DESC LIMIT ?
                """, breve(conRiesgo), usuario, org, usuario, limite);
    }

    public List<IncidenteBreve> porNivel(UUID org, UUID usuario, List<String> niveles, int limite) {
        return jdbc.query("SELECT * FROM (" + BREVE + " WHERE i.organizacion_id = ? AND i.deleted_at IS NULL) x WHERE x.nivel = ANY (?) "
                + "ORDER BY x.abierto_at DESC, x.id DESC LIMIT ?", breve(true), usuario, org, niveles.toArray(String[]::new), limite);
    }

    public List<IncidenteBreve> porCodigos(UUID org, UUID usuario, boolean conRiesgo, List<String> codigos) {
        if (codigos.isEmpty()) return List.of();
        return jdbc.query(BREVE + " WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND upper(i.codigo) = ANY (?)", breve(conRiesgo), usuario, org,
                codigos.stream().map(String::toUpperCase).toArray(String[]::new));
    }

    public List<IncidenteBreve> mismaCategoria(UUID org, UUID usuario, UUID categoriaId, UUID excluir, boolean conRiesgo, int limite) {
        return jdbc.query(BREVE + " WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.categoria_id = ? AND i.id <> ? ORDER BY i.abierto_at DESC, i.id DESC LIMIT ?",
                breve(conRiesgo), usuario, org, categoriaId, excluir, limite);
    }

    public Optional<Detalle> detalle(UUID org, UUID id) {
        return jdbc.query("""
                SELECT i.id, i.codigo, i.titulo, left(i.descripcion, 1500) AS descripcion, i.estado, c.nombre AS categoria, i.categoria_id, i.abierto_at,
                       i.cerrado_at, i.responsable_id IS NOT NULL AS con_resp, a.nombre AS activo, a.tipo AS activo_tipo
                  FROM incidentes i
                  LEFT JOIN categorias_incidente c ON c.organizacion_id = i.organizacion_id AND c.id = i.categoria_id AND c.deleted_at IS NULL
                  LEFT JOIN activos a ON a.organizacion_id = i.organizacion_id AND a.id = i.activo_principal_id AND a.deleted_at IS NULL
                 WHERE i.organizacion_id = ? AND i.id = ? AND i.deleted_at IS NULL
                """, (rs, n) -> new Detalle(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"), rs.getString("descripcion"),
                rs.getString("estado"), rs.getString("categoria"), rs.getObject("categoria_id", UUID.class), t(rs, "abierto_at"), t(rs, "cerrado_at"),
                rs.getBoolean("con_resp"), rs.getString("activo"), rs.getString("activo_tipo")), org, id).stream().findFirst();
    }

    /** Senales de la organizacion por estado (pantalla de senales; sin contenido). */
    public List<Conteo> senalesPorEstado(UUID org) {
        return jdbc.query("SELECT estado, count(*) AS total FROM senales WHERE organizacion_id = ? AND deleted_at IS NULL GROUP BY estado ORDER BY estado",
                (rs, n) -> new Conteo(rs.getString("estado"), rs.getInt("total")), org);
    }

    public List<SenalBreve> senalesDe(UUID org, UUID incidenteId, int limite) {
        return jdbc.query("""
                SELECT s.fuente_tipo, s.titulo, s.severidad_tecnica, s.estado, s.recibida_at
                  FROM incidente_senal x JOIN senales s ON s.organizacion_id = x.organizacion_id AND s.id = x.senal_id AND s.deleted_at IS NULL
                 WHERE x.organizacion_id = ? AND x.incidente_id = ? ORDER BY s.recibida_at DESC, s.id DESC LIMIT ?
                """, (rs, n) -> new SenalBreve(rs.getString("fuente_tipo"), rs.getString("titulo"), (Integer) rs.getObject("severidad_tecnica"),
                rs.getString("estado"), t(rs, "recibida_at")), org, incidenteId, limite);
    }
}
