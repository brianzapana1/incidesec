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
 * Acceso JDBC para la asistencia de IA sobre las tablas existentes (V1): modelos_ia, resultados_ia y lecturas de contexto. Toda
 * consulta lleva organizacion_id (la de la sesion) y excluye registros borrados. Nunca lee rutas privadas de archivos.
 */
@Repository
public class IaRepositorio {

    public record Incidente(UUID id, String codigo, String titulo, String descripcion, String estado, String categoriaCodigo, String categoriaNombre,
            boolean responsableAsignado, Instant abiertoAt, Instant cerradoAt) {
    }

    public record Accion(String accion, String detalle, Instant creadaAt) {
    }

    public record Evidencia(UUID id, String nombre, String estado, Instant creadaAt) {
    }

    public record Riesgo(String nivel, Instant evaluadaAt) {
    }

    public record SenalesIncidente(int total, int pendientes) {
    }

    public record SenalPendiente(UUID id, String fuenteTipo, Integer severidad, Instant recibidaAt) {
    }

    public record Candidato(UUID id, String codigo, String titulo, String descripcion, String categoria, String estado) {
    }

    public record Categoria(UUID id, String codigo, String nombre) {
    }

    public record Modelo(UUID id, String sha256, String estado, boolean activo) {
    }

    public record Resultado(UUID id, UUID modeloId, String modeloCodigo, String versionModelo, String estadoModelo, UUID incidenteId, UUID solicitadoPor,
            String tipo, String salida, String referencias, String decision, UUID decisionPor, Instant decisionAt, String justificacion,
            String salidaModificada, Instant creadaAt) {
    }

    private final JdbcTemplate jdbc;

    public IaRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant t(ResultSet rs, String col) throws SQLException {
        OffsetDateTime v = rs.getObject(col, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    public Optional<Incidente> incidente(UUID org, UUID id) {
        return jdbc.query("""
                SELECT i.id, i.codigo, i.titulo, i.descripcion, i.estado, c.codigo AS cat_codigo, c.nombre AS cat_nombre,
                       i.responsable_id IS NOT NULL AS con_responsable, i.abierto_at, i.cerrado_at
                  FROM incidentes i
                  LEFT JOIN categorias_incidente c ON c.organizacion_id = i.organizacion_id AND c.id = i.categoria_id AND c.deleted_at IS NULL
                 WHERE i.organizacion_id = ? AND i.id = ? AND i.deleted_at IS NULL
                """, (rs, n) -> new Incidente(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"), rs.getString("descripcion"),
                rs.getString("estado"), rs.getString("cat_codigo"), rs.getString("cat_nombre"), rs.getBoolean("con_responsable"), t(rs, "abierto_at"),
                t(rs, "cerrado_at")), org, id).stream().findFirst();
    }

    public List<Accion> acciones(UUID org, UUID incidenteId, int limite) {
        return jdbc.query("""
                SELECT accion, detalle, creada_at FROM acciones_seguimiento
                 WHERE organizacion_id = ? AND incidente_id = ? ORDER BY creada_at DESC, id DESC LIMIT ?
                """, (rs, n) -> new Accion(rs.getString("accion"), rs.getString("detalle"), t(rs, "creada_at")), org, incidenteId, limite);
    }

    public List<Evidencia> evidencias(UUID org, UUID incidenteId, int limite) {
        return jdbc.query("""
                SELECT id, nombre_original, estado, creada_at FROM evidencias
                 WHERE organizacion_id = ? AND incidente_id = ? ORDER BY creada_at DESC, id DESC LIMIT ?
                """, (rs, n) -> new Evidencia(rs.getObject("id", UUID.class), rs.getString("nombre_original"), rs.getString("estado"), t(rs, "creada_at")),
                org, incidenteId, limite);
    }

    public Optional<Riesgo> riesgoVigente(UUID org, UUID incidenteId) {
        return jdbc.query("""
                SELECT nivel, evaluada_at FROM evaluaciones_riesgo WHERE organizacion_id = ? AND incidente_id = ?
                 ORDER BY evaluada_at DESC, id DESC LIMIT 1
                """, (rs, n) -> new Riesgo(rs.getString("nivel"), t(rs, "evaluada_at")), org, incidenteId).stream().findFirst();
    }

    public SenalesIncidente senalesIncidente(UUID org, UUID incidenteId) {
        return jdbc.queryForObject("""
                SELECT count(*) AS total, count(*) FILTER (WHERE s.estado = 'PENDIENTE') AS pendientes
                  FROM incidente_senal x JOIN senales s ON s.organizacion_id = x.organizacion_id AND s.id = x.senal_id AND s.deleted_at IS NULL
                 WHERE x.organizacion_id = ? AND x.incidente_id = ?
                """, (rs, n) -> new SenalesIncidente(rs.getInt("total"), rs.getInt("pendientes")), org, incidenteId);
    }

    public List<SenalPendiente> senalesPendientes(UUID org, int limite) {
        return jdbc.query("""
                SELECT s.id, s.fuente_tipo, s.severidad_tecnica, s.recibida_at FROM senales s
                 WHERE s.organizacion_id = ? AND s.estado = 'PENDIENTE' AND s.deleted_at IS NULL AND """ + com.incidesec.backend.senales.repositorio.RelevanciaSql.expresion("s") + " ORDER BY s.recibida_at DESC, s.id DESC LIMIT ?", (rs, n) -> new SenalPendiente(rs.getObject("id", UUID.class), rs.getString("fuente_tipo"), (Integer) rs.getObject("severidad_tecnica"),
                t(rs, "recibida_at")), org, limite);
    }

    /** Antecedentes de la MISMA organizacion (los mas recientes), excluyendo el incidente consultado. Descripcion acotada. */
    public List<Candidato> candidatos(UUID org, UUID excluir, int limite) {
        return jdbc.query("""
                SELECT i.id, i.codigo, i.titulo, left(i.descripcion, 4000) AS descripcion, c.codigo AS categoria, i.estado
                  FROM incidentes i
                  LEFT JOIN categorias_incidente c ON c.organizacion_id = i.organizacion_id AND c.id = i.categoria_id AND c.deleted_at IS NULL
                 WHERE i.organizacion_id = ? AND i.id <> ? AND i.deleted_at IS NULL ORDER BY i.abierto_at DESC, i.id DESC LIMIT ?
                """, (rs, n) -> new Candidato(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"), rs.getString("descripcion"),
                rs.getString("categoria"), rs.getString("estado")), org, excluir, limite);
    }

    public Optional<Categoria> categoriaPorCodigo(UUID org, String codigo) {
        return jdbc.query("""
                SELECT id, codigo, nombre FROM categorias_incidente
                 WHERE organizacion_id = ? AND lower(codigo) = lower(?) AND deleted_at IS NULL
                """, (rs, n) -> new Categoria(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("nombre")), org, codigo).stream().findFirst();
    }

    /** Registra (si falta) el modelo o mecanismo versionado de la organizacion; nunca lo marca VALIDADO ni activo. */
    public Modelo asegurarModelo(UUID org, String codigo, String version, String tipo, String algoritmo, String parametrosJson, String sha256) {
        jdbc.update("""
                INSERT INTO modelos_ia (organizacion_id, codigo, version_modelo, tipo, algoritmo, parametros, sha256)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?) ON CONFLICT (organizacion_id, codigo, version_modelo) DO NOTHING
                """, org, codigo, version, tipo, algoritmo, parametrosJson, sha256);
        return jdbc.queryForObject("SELECT id, sha256, estado, activo FROM modelos_ia WHERE organizacion_id = ? AND codigo = ? AND version_modelo = ?",
                (rs, n) -> new Modelo(rs.getObject("id", UUID.class), rs.getString("sha256"), rs.getString("estado"), rs.getBoolean("activo")), org, codigo,
                version);
    }

    public Resultado insertarResultado(UUID org, UUID modeloId, UUID incidenteId, UUID solicitadoPor, String tipo, String salidaJson, String referenciasJson,
            String hashContexto, String decision) {
        UUID id = jdbc.queryForObject("""
                INSERT INTO resultados_ia (organizacion_id, modelo_id, incidente_id, solicitado_por, tipo, salida, referencias, hash_contexto, decision)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?) RETURNING id
                """, UUID.class, org, modeloId, incidenteId, solicitadoPor, tipo, salidaJson, referenciasJson, hashContexto, decision);
        return resultado(org, id, false).orElseThrow();
    }

    private static final String SELECT_RESULTADO = """
            SELECT r.id, r.modelo_id, m.codigo AS modelo_codigo, m.version_modelo, m.estado AS estado_modelo, r.incidente_id, r.solicitado_por, r.tipo,
                   r.salida::text AS salida, r.referencias::text AS referencias, r.decision, r.decision_por, r.decision_at, r.justificacion_decision,
                   r.salida_modificada::text AS salida_modificada, r.creada_at
              FROM resultados_ia r JOIN modelos_ia m ON m.organizacion_id = r.organizacion_id AND m.id = r.modelo_id
            """;

    private static final RowMapper<Resultado> MAPA = (rs, n) -> new Resultado(rs.getObject("id", UUID.class), rs.getObject("modelo_id", UUID.class),
            rs.getString("modelo_codigo"), rs.getString("version_modelo"), rs.getString("estado_modelo"), rs.getObject("incidente_id", UUID.class),
            rs.getObject("solicitado_por", UUID.class), rs.getString("tipo"), rs.getString("salida"), rs.getString("referencias"), rs.getString("decision"),
            rs.getObject("decision_por", UUID.class), t(rs, "decision_at"), rs.getString("justificacion_decision"), rs.getString("salida_modificada"),
            t(rs, "creada_at"));

    /** bloquear: FOR UPDATE de la fila de resultados_ia (serializa decisiones concurrentes). */
    public Optional<Resultado> resultado(UUID org, UUID id, boolean bloquear) {
        return jdbc.query(SELECT_RESULTADO + " WHERE r.organizacion_id = ? AND r.id = ?" + (bloquear ? " FOR UPDATE OF r" : ""), MAPA, org, id).stream().findFirst();
    }

    /** Sugerencias del incidente. Las respuestas de chat (RESPUESTA_CHAT) son privadas de quien pregunto: nunca se listan aqui. */
    public List<Resultado> deIncidente(UUID org, UUID incidenteId, int limite) {
        return jdbc.query(SELECT_RESULTADO + " WHERE r.organizacion_id = ? AND r.incidente_id = ? AND r.tipo <> 'RESPUESTA_CHAT' ORDER BY r.creada_at DESC, r.id DESC LIMIT ?",
                MAPA, org, incidenteId, limite);
    }

    /** Ultima clasificacion automatica del incidente (para que el asistente la explique con sus datos reales). */
    public Optional<Resultado> ultimaClasificacion(UUID org, UUID incidenteId) {
        return jdbc.query(SELECT_RESULTADO + " WHERE r.organizacion_id = ? AND r.incidente_id = ? AND r.tipo = 'CLASIFICACION' ORDER BY r.creada_at DESC, r.id DESC LIMIT 1",
                MAPA, org, incidenteId).stream().findFirst();
    }

    /** Unica transicion permitida: PENDIENTE -> decision definitiva (el trigger de V1 impide cualquier otro cambio). */
    public int decidir(UUID org, UUID id, String decision, UUID usuario, String justificacion, String salidaModificadaJson) {
        return jdbc.update("""
                UPDATE resultados_ia SET decision = ?, decision_por = ?, decision_at = greatest(now(), creada_at), justificacion_decision = ?,
                       salida_modificada = ?::jsonb
                 WHERE organizacion_id = ? AND id = ? AND decision = 'PENDIENTE'
                """, decision, usuario, justificacion, salidaModificadaJson, org, id);
    }
}
