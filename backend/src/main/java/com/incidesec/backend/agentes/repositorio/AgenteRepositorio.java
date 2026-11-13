package com.incidesec.backend.agentes.repositorio;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.incidesec.backend.agentes.web.dto.AgenteDtos.AgenteResponse;

/**
 * Acceso JDBC a agentes_wazuh (migracion V5, propuesta: puede NO existir en la base). Toda consulta lleva organizacion_id.
 * Las reglas de transicion tambien las impone la base (trigger fn_proteger_agente_wazuh); aqui se aplican antes para dar errores claros.
 */
@Repository
public class AgenteRepositorio {

    private static final String SELECT = """
            SELECT id, fuente_id, activo_id, wazuh_agent_id, nombre_equipo, estado_vinculacion, estado_conexion, solicitado_por, solicitado_at,
                   aprobado_por, aprobado_at, ultima_conexion_at, revocado_por, revocado_at, motivo_revocacion, version
              FROM agentes_wazuh
            """;

    private static final RowMapper<AgenteResponse> MAPA = (rs, n) -> new AgenteResponse(rs.getObject("id", UUID.class), rs.getObject("fuente_id", UUID.class),
            rs.getObject("activo_id", UUID.class), rs.getString("wazuh_agent_id"), rs.getString("nombre_equipo"), rs.getString("estado_vinculacion"),
            rs.getString("estado_conexion"), rs.getObject("solicitado_por", UUID.class), inst(rs, "solicitado_at"), rs.getObject("aprobado_por", UUID.class),
            inst(rs, "aprobado_at"), inst(rs, "ultima_conexion_at"), rs.getObject("revocado_por", UUID.class), inst(rs, "revocado_at"),
            rs.getString("motivo_revocacion"), rs.getInt("version"));

    private final JdbcTemplate jdbc;

    public AgenteRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static java.time.Instant inst(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        OffsetDateTime o = rs.getObject(col, OffsetDateTime.class);
        return o == null ? null : o.toInstant();
    }

    /**
     * Serializa, hasta el fin de la transaccion, toda alta o aprobacion de la misma identidad (instancia Wazuh + agente). Sin DDL:
     * pg_advisory_xact_lock. Evita que dos aprobaciones simultaneas en fuentes distintas de la misma instancia pasen ambas.
     */
    public void bloquearIdentidad(String instancia, String agenteId) {
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))::text", String.class, "agente-wazuh:" + instancia + "#" + agenteId);
    }

    /** Endpoints de las fuentes de la organizacion con una vinculacion VIGENTE de ese id de agente, salvo la indicada. */
    public List<String> endpointsVigentes(UUID org, String agenteId, UUID excluirAgente) {
        return jdbc.query("""
                SELECT f.endpoint_publico FROM agentes_wazuh a JOIN fuentes_integracion f ON f.organizacion_id = a.organizacion_id AND f.id = a.fuente_id
                 WHERE a.organizacion_id = ? AND a.wazuh_agent_id = ? AND a.estado_vinculacion IN ('SOLICITADO', 'APROBADO') AND a.id <> ?
                   AND f.endpoint_publico IS NOT NULL
                """, (rs, n) -> rs.getString(1), org, agenteId, excluirAgente == null ? new UUID(0, 0) : excluirAgente);
    }

    /** La tabla existe solo si V5 fue aplicada. */
    public boolean disponible() {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.agentes_wazuh') IS NOT NULL", Boolean.class));
    }

    /**
     * Mapeo autorizado de un agente: solo cuenta una vinculacion APROBADA de ESE id tecnico en ESA fuente y organizacion. Hostname, IP,
     * grupo o nombre del agente no atribuyen nada. Lo usara el cliente PULL de Wazuh (aun no existe) antes de aceptar una alerta.
     */
    public boolean agenteAprobado(UUID org, UUID fuenteId, String wazuhAgentId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM agentes_wazuh WHERE organizacion_id = ? AND fuente_id = ? AND wazuh_agent_id = ?
                                  AND estado_vinculacion = 'APROBADO')
                """, Boolean.class, org, fuenteId, wazuhAgentId));
    }

    public UUID insertar(UUID org, UUID fuenteId, UUID activoId, String agenteId, String nombre, UUID solicitadoPor) {
        return jdbc.queryForObject("""
                INSERT INTO agentes_wazuh (organizacion_id, fuente_id, activo_id, wazuh_agent_id, nombre_equipo, solicitado_por)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """, UUID.class, org, fuenteId, activoId, agenteId, nombre, solicitadoPor);
    }

    public Optional<AgenteResponse> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND id = ?", MAPA, org, id).stream().findFirst();
    }

    /** Bloquea la fila (serializa aprobaciones y revocaciones concurrentes). */
    public Optional<AgenteResponse> bloquear(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE organizacion_id = ? AND id = ? FOR UPDATE", MAPA, org, id).stream().findFirst();
    }

    public List<AgenteResponse> listar(UUID org, String estado, UUID fuenteId, int pagina, int tamano) {
        StringBuilder sql = new StringBuilder(SELECT).append(" WHERE organizacion_id = ?");
        List<Object> p = new ArrayList<>(List.of(org));
        if (estado != null) { sql.append(" AND estado_vinculacion = ?"); p.add(estado); }
        if (fuenteId != null) { sql.append(" AND fuente_id = ?"); p.add(fuenteId); }
        sql.append(" ORDER BY created_at DESC, id LIMIT ? OFFSET ?");
        p.add(tamano);
        p.add((long) pagina * tamano);
        return jdbc.query(sql.toString(), MAPA, p.toArray());
    }

    public long contar(UUID org, String estado, UUID fuenteId) {
        StringBuilder sql = new StringBuilder("SELECT count(*) FROM agentes_wazuh WHERE organizacion_id = ?");
        List<Object> p = new ArrayList<>(List.of(org));
        if (estado != null) { sql.append(" AND estado_vinculacion = ?"); p.add(estado); }
        if (fuenteId != null) { sql.append(" AND fuente_id = ?"); p.add(fuenteId); }
        return jdbc.queryForObject(sql.toString(), Long.class, p.toArray());
    }

    public void aprobar(UUID org, UUID id, String agenteId, UUID aprobador) {
        jdbc.update("UPDATE agentes_wazuh SET estado_vinculacion = 'APROBADO', wazuh_agent_id = ?, aprobado_por = ?, aprobado_at = now(), version = version + 1 "
                + "WHERE organizacion_id = ? AND id = ?", agenteId, aprobador, org, id);
    }

    /** Rechazo de una solicitud pendiente (usa las columnas de cierre revocado_*). */
    public void rechazar(UUID org, UUID id, UUID usuario, String motivo) {
        jdbc.update("UPDATE agentes_wazuh SET estado_vinculacion = 'RECHAZADO', revocado_por = ?, revocado_at = now(), motivo_revocacion = ?, version = version + 1 "
                + "WHERE organizacion_id = ? AND id = ?", usuario, motivo, org, id);
    }

    public void revocar(UUID org, UUID id, UUID usuario, String motivo) {
        jdbc.update("UPDATE agentes_wazuh SET estado_vinculacion = 'REVOCADO', revocado_por = ?, revocado_at = now(), motivo_revocacion = ?, version = version + 1 "
                + "WHERE organizacion_id = ? AND id = ?", usuario, motivo, org, id);
    }

    public void fijarActivo(UUID org, UUID id, UUID activoId) {
        jdbc.update("UPDATE agentes_wazuh SET activo_id = ?, version = version + 1 WHERE organizacion_id = ? AND id = ?", activoId, org, id);
    }

    public boolean existeActivo(UUID org, UUID activoId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM activos WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL)", Boolean.class, org, activoId));
    }

    /**
     * Estado de conexion CONOCIDO (lo informara el conector cuando exista; no hay endpoint publico). No se inventa: exige fecha para
     * CONECTADO y DESCONECTADO (CHECK de la base).
     */
    public void registrarConexion(UUID org, UUID id, String estado, java.time.Instant at) {
        jdbc.update("UPDATE agentes_wazuh SET estado_conexion = ?, ultima_conexion_at = ? WHERE organizacion_id = ? AND id = ?", estado,
                at == null ? null : java.sql.Timestamp.from(at), org, id);
    }
}
