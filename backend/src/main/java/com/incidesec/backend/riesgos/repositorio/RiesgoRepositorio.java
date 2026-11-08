package com.incidesec.backend.riesgos.repositorio;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.CeldaResponse;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.EvaluacionResponse;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.IncidenteRiesgoResumen;

/**
 * Acceso JDBC a modelos_riesgo, matriz_riesgo_celdas y evaluaciones_riesgo (claves compuestas y JSONB; la tabla de
 * evaluaciones es append-only por trigger, asi que solo hay INSERT). Toda consulta lleva organizacion_id.
 */
@Repository
public class RiesgoRepositorio {

    /** Fila de modelos_riesgo; los criterios viajan como texto JSON. */
    public record ModeloFila(UUID id, String codigo, int version, String descripcion, String criteriosProbabilidad,
            String criteriosImpacto, Instant vigenteDesde) {
    }

    private static final RowMapper<EvaluacionResponse> EVAL = (rs, n) -> new EvaluacionResponse(rs.getObject("id", UUID.class),
            rs.getObject("incidente_id", UUID.class), rs.getObject("modelo_id", UUID.class), rs.getString("codigo"),
            rs.getInt("version_modelo"), rs.getObject("evaluador_id", UUID.class), rs.getInt("probabilidad"), rs.getInt("impacto"),
            rs.getInt("valor"), rs.getString("nivel"), rs.getString("justificacion"), instante(rs, "evaluada_at"));

    private static final String EVAL_SELECT = """
            SELECT e.id, e.incidente_id, e.modelo_id, m.codigo, m.version_modelo, e.evaluador_id, e.probabilidad, e.impacto,
                   e.valor, e.nivel, e.justificacion, e.evaluada_at
              FROM evaluaciones_riesgo e
              JOIN modelos_riesgo m ON m.organizacion_id = e.organizacion_id AND m.id = e.modelo_id
            """;

    private final JdbcTemplate jdbc;

    public RiesgoRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant instante(ResultSet rs, String col) throws SQLException {
        return rs.getObject(col, java.time.OffsetDateTime.class).toInstant();
    }

    /** Modelo vigente (el servicio rechaza antes el caso de varios codigos vigentes). */
    public Optional<ModeloFila> modeloVigente(UUID org) {
        return jdbc.query("""
                SELECT id, codigo, version_modelo, descripcion, criterios_probabilidad::text AS cp, criterios_impacto::text AS ci,
                       vigente_desde
                  FROM modelos_riesgo WHERE organizacion_id = ? AND vigente
                 ORDER BY vigente_desde DESC, id LIMIT 1
                """, (rs, n) -> new ModeloFila(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getInt("version_modelo"),
                rs.getString("descripcion"), rs.getString("cp"), rs.getString("ci"), instante(rs, "vigente_desde")), org)
                .stream().findFirst();
    }

    public List<CeldaResponse> celdas(UUID modeloId) {
        return jdbc.query("""
                SELECT probabilidad, impacto, valor, nivel, prioridad FROM matriz_riesgo_celdas
                 WHERE modelo_id = ? ORDER BY probabilidad, impacto
                """, (rs, n) -> new CeldaResponse(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getString(4), rs.getInt(5)), modeloId);
    }

    public Optional<CeldaResponse> celda(UUID modeloId, int p, int i) {
        return celdas(modeloId).stream().filter(c -> c.probabilidad() == p && c.impacto() == i).findFirst();
    }

    public boolean incidenteExiste(UUID org, UUID incidenteId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL)", Boolean.class,
                org, incidenteId));
    }

    /** Bloquea la fila del incidente: serializa evaluaciones concurrentes y evaluada_at (clock_timestamp) sigue el orden de commit. */
    public boolean bloquearIncidente(UUID org, UUID incidenteId) {
        return !jdbc.queryForList("SELECT 1 FROM incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL FOR UPDATE",
                org, incidenteId).isEmpty();
    }

    public long contarModelosVigentes(UUID org) {
        return jdbc.queryForObject("SELECT count(*) FROM modelos_riesgo WHERE organizacion_id = ? AND vigente", Long.class, org);
    }

    public UUID insertar(UUID org, UUID incidenteId, UUID modeloId, UUID evaluador, int p, int i, int valor, String nivel,
            String justificacion) {
        return jdbc.queryForObject("""
                INSERT INTO evaluaciones_riesgo (organizacion_id, incidente_id, modelo_id, evaluador_id, probabilidad, impacto,
                                                 valor, nivel, justificacion, evaluada_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp()) RETURNING id
                """, UUID.class, org, incidenteId, modeloId, evaluador, p, i, valor, nivel, justificacion);
    }

    public Optional<EvaluacionResponse> porId(UUID org, UUID id) {
        return jdbc.query(EVAL_SELECT + " WHERE e.organizacion_id = ? AND e.id = ?", EVAL, org, id).stream().findFirst();
    }

    public Optional<EvaluacionResponse> vigenteDe(UUID org, UUID incidenteId) {
        return jdbc.query(EVAL_SELECT + " WHERE e.organizacion_id = ? AND e.incidente_id = ? ORDER BY e.evaluada_at DESC, e.id LIMIT 1",
                EVAL, org, incidenteId).stream().findFirst();
    }

    public List<EvaluacionResponse> historial(UUID org, UUID incidenteId, int limite, long desde) {
        return jdbc.query(EVAL_SELECT + " WHERE e.organizacion_id = ? AND e.incidente_id = ? ORDER BY e.evaluada_at DESC, e.id LIMIT ? OFFSET ?",
                EVAL, org, incidenteId, limite, desde);
    }

    public long contarHistorial(UUID org, UUID incidenteId) {
        return jdbc.queryForObject("SELECT count(*) FROM evaluaciones_riesgo WHERE organizacion_id = ? AND incidente_id = ?",
                Long.class, org, incidenteId);
    }

    private static final String POR_NIVEL = """
              FROM incidentes i
              JOIN LATERAL (SELECT * FROM evaluaciones_riesgo e WHERE e.organizacion_id = i.organizacion_id AND e.incidente_id = i.id
                             ORDER BY e.evaluada_at DESC, e.id LIMIT 1) v ON TRUE
             WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND v.nivel = ?
            """;

    /** Incidentes cuya evaluacion VIGENTE (la mas reciente) tiene el nivel pedido. */
    public List<IncidenteRiesgoResumen> porNivel(UUID org, String nivel, int limite, long desde) {
        return jdbc.query("SELECT i.id, i.codigo, i.titulo, i.estado, v.probabilidad, v.impacto, v.valor, v.nivel, v.evaluada_at"
                + POR_NIVEL + " ORDER BY v.valor DESC, v.evaluada_at DESC, i.id LIMIT ? OFFSET ?",
                (rs, n) -> new IncidenteRiesgoResumen(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"),
                        rs.getString("estado"), rs.getInt("probabilidad"), rs.getInt("impacto"), rs.getInt("valor"),
                        rs.getString("nivel"), instante(rs, "evaluada_at")),
                org, nivel, limite, desde);
    }

    public long contarPorNivel(UUID org, String nivel) {
        return jdbc.queryForObject("SELECT count(*)" + POR_NIVEL, Long.class, org, nivel);
    }
}
