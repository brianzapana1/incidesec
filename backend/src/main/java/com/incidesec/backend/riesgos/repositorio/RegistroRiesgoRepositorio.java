package com.incidesec.backend.riesgos.repositorio;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ControlResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.RiesgoResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.Valor;

/** SQL del registro persistente de riesgos (V13). TODA consulta lleva organizacion_id: una fila de otra organizacion no existe para quien consulta. */
@Repository
public class RegistroRiesgoRepositorio {

    private static Instant t(ResultSet rs, String c) throws SQLException {
        OffsetDateTime v = rs.getObject(c, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    private static Valor valor(ResultSet rs, String sufijo) throws SQLException {
        Integer p = (Integer) rs.getObject("probabilidad_" + sufijo);
        return p == null ? null : new Valor(p, rs.getInt("impacto_" + sufijo), rs.getInt("valor_" + sufijo), rs.getString("nivel_" + sufijo));
    }

    private static final String SELECT = """
            SELECT r.id, r.codigo, r.titulo, r.amenaza, r.vulnerabilidad, r.consecuencia, r.categoria_id, r.modelo_riesgo_id,
                   r.probabilidad_inherente, r.impacto_inherente, r.valor_inherente, r.nivel_inherente,
                   r.probabilidad_residual, r.impacto_residual, r.valor_residual, r.nivel_residual,
                   r.probabilidad_objetivo, r.impacto_objetivo, r.valor_objetivo, r.nivel_objetivo,
                   r.origen, r.estado, r.justificacion, r.creado_at, r.creado_por, r.aprobado_at, r.aprobado_por,
                   (SELECT count(*) FROM controles_riesgo c WHERE c.organizacion_id = r.organizacion_id AND c.riesgo_id = r.id AND c.deleted_at IS NULL) AS controles,
                   (SELECT count(*) FROM controles_riesgo c WHERE c.organizacion_id = r.organizacion_id AND c.riesgo_id = r.id AND c.deleted_at IS NULL AND c.estado = 'VERIFICADO') AS verificados
              FROM riesgos_registro r
            """;

    private static final RowMapper<RiesgoResponse> RIESGO = (rs, n) -> new RiesgoResponse(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"),
            rs.getString("amenaza"), rs.getString("vulnerabilidad"), rs.getString("consecuencia"), rs.getObject("categoria_id", UUID.class), rs.getObject("modelo_riesgo_id", UUID.class),
            valor(rs, "inherente"), valor(rs, "residual"), valor(rs, "objetivo"), rs.getString("origen"), rs.getString("estado"), rs.getString("justificacion"), t(rs, "creado_at"),
            rs.getObject("creado_por", UUID.class), t(rs, "aprobado_at"), rs.getObject("aprobado_por", UUID.class), rs.getInt("controles"), rs.getInt("verificados"));

    private static final String SELECT_CONTROL = """
            SELECT id, codigo, descripcion, tipo, estado, responsable_id, fecha_objetivo, implementado_at, verificado_at, verificado_por, evidencia_id, origen, creado_at
              FROM controles_riesgo
            """;

    private static final RowMapper<ControlResponse> CONTROL = (rs, n) -> new ControlResponse(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("descripcion"),
            rs.getString("tipo"), rs.getString("estado"), rs.getObject("responsable_id", UUID.class), rs.getObject("fecha_objetivo", LocalDate.class), t(rs, "implementado_at"),
            t(rs, "verificado_at"), rs.getObject("verificado_por", UUID.class), rs.getObject("evidencia_id", UUID.class), rs.getString("origen"), t(rs, "creado_at"));

    private final JdbcTemplate jdbc;

    public RegistroRiesgoRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** true si la base tiene V13 (el modulo responde 503 claro y no un error SQL si no). */
    public boolean disponible() {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.riesgos_registro') IS NOT NULL AND to_regclass('public.controles_riesgo') IS NOT NULL", Boolean.class));
    }

    /**
     * Bloqueo de ASESOR transaccional (se libera al terminar la transaccion del servicio) por organizacion: serializa la lectura de max()+1 y el INSERT de dos altas simultaneas de la
     * misma organizacion (antes la segunda recibia 409 por colision de codigo) sin bloquear a otras organizaciones. Debe llamarse dentro de la transaccion que inserta.
     */
    private void bloquear(String clave) {
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))::text", String.class, clave);
    }

    public String siguienteCodigo(UUID org) {
        bloquear("riesgos_registro:" + org);
        return jdbc.queryForObject("SELECT 'RR-' || lpad((coalesce(max(substring(codigo from 4)::int), 0) + 1)::text, 6, '0') FROM riesgos_registro WHERE organizacion_id = ? AND codigo ~ '^RR-[0-9]+$'",
                String.class, org);
    }

    public UUID insertar(UUID org, String codigo, String titulo, String amenaza, String vulnerabilidad, String consecuencia, UUID categoria, UUID modelo, int p, int i, int valor, String nivel,
            String origen, String justificacion, UUID usuario) {
        return jdbc.queryForObject("""
                INSERT INTO riesgos_registro (organizacion_id, codigo, titulo, amenaza, vulnerabilidad, consecuencia, categoria_id, modelo_riesgo_id, probabilidad_inherente, impacto_inherente,
                       valor_inherente, nivel_inherente, origen, estado, justificacion, creado_por, actualizado_por)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PROPUESTO', ?, ?, ?) RETURNING id
                """, UUID.class, org, codigo, titulo, amenaza, vulnerabilidad, consecuencia, categoria, modelo, p, i, valor, nivel, origen, justificacion, usuario, usuario);
    }

    public Optional<RiesgoResponse> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE r.organizacion_id = ? AND r.id = ? AND r.deleted_at IS NULL", RIESGO, org, id).stream().findFirst();
    }

    public List<RiesgoResponse> pagina(UUID org, String estado, int limite, long desplazamiento) {
        return jdbc.query(SELECT + " WHERE r.organizacion_id = ? AND r.deleted_at IS NULL AND (?::text IS NULL OR r.estado = ?) ORDER BY r.valor_inherente DESC, r.creado_at DESC, r.id LIMIT ? OFFSET ?",
                RIESGO, org, estado, estado, limite, desplazamiento);
    }

    public long contar(UUID org, String estado) {
        return jdbc.queryForObject("SELECT count(*) FROM riesgos_registro WHERE organizacion_id = ? AND deleted_at IS NULL AND (?::text IS NULL OR estado = ?)", Long.class, org, estado, estado);
    }

    public int decidir(UUID org, UUID id, String nuevoEstado, UUID usuario) {
        return jdbc.update("UPDATE riesgos_registro SET estado = ?, aprobado_at = CASE WHEN ? = 'APROBADO' THEN now() END, aprobado_por = CASE WHEN ? = 'APROBADO' THEN ?::uuid END,"
                + " actualizado_at = now(), actualizado_por = ? WHERE organizacion_id = ? AND id = ? AND estado = 'PROPUESTO' AND deleted_at IS NULL", nuevoEstado, nuevoEstado, nuevoEstado, usuario, usuario, org, id);
    }

    public int fijarResidual(UUID org, UUID id, int p, int i, int valor, String nivel, UUID usuario) {
        return jdbc.update("UPDATE riesgos_registro SET probabilidad_residual = ?, impacto_residual = ?, valor_residual = ?, nivel_residual = ?, actualizado_at = now(), actualizado_por = ?"
                + " WHERE organizacion_id = ? AND id = ? AND estado = 'APROBADO' AND deleted_at IS NULL", p, i, valor, nivel, usuario, org, id);
    }

    /** Serializa los cambios de valoracion residual y de estado de controles de UN riesgo (la fila se bloquea hasta el fin de la transaccion). */
    public void bloquearRiesgo(UUID org, UUID id) {
        jdbc.query("SELECT 1 FROM riesgos_registro WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL FOR UPDATE", (rs, n) -> 1, org, id);
    }

    /**
     * Si el riesgo tiene residual pero YA NO tiene ningun control VERIFICADO (uno perdio la verificacion), la valoracion residual pierde su sustento: se retira de la fila (queda pendiente de
     * reevaluacion) y se devuelve lo que valia para dejarlo en la auditoria (el historico no se pierde ni se falsea). Vacio si no habia nada que invalidar.
     */
    public java.util.Optional<String> invalidarResidualSinSustento(UUID org, UUID id, UUID usuario) {
        return jdbc.query("""
                WITH previo AS (SELECT id, probabilidad_residual p, impacto_residual i, valor_residual v, nivel_residual n FROM riesgos_registro
                                 WHERE organizacion_id = ? AND id = ? AND valor_residual IS NOT NULL AND deleted_at IS NULL
                                   AND NOT EXISTS (SELECT 1 FROM controles_riesgo c WHERE c.organizacion_id = ? AND c.riesgo_id = ? AND c.deleted_at IS NULL AND c.estado = 'VERIFICADO'))
                UPDATE riesgos_registro r SET probabilidad_residual = NULL, impacto_residual = NULL, valor_residual = NULL, nivel_residual = NULL, actualizado_at = now(), actualizado_por = ?
                  FROM previo WHERE r.id = previo.id RETURNING previo.p, previo.i, previo.v, previo.n
                """, (rs, k) -> "P" + rs.getInt(1) + " I" + rs.getInt(2) + " V" + rs.getInt(3) + " " + rs.getString(4), org, id, org, id, usuario).stream().findFirst();
    }

    public int fijarObjetivo(UUID org, UUID id, int p, int i, int valor, String nivel, UUID usuario) {
        return jdbc.update("UPDATE riesgos_registro SET probabilidad_objetivo = ?, impacto_objetivo = ?, valor_objetivo = ?, nivel_objetivo = ?, actualizado_at = now(), actualizado_por = ?"
                + " WHERE organizacion_id = ? AND id = ? AND estado = 'APROBADO' AND deleted_at IS NULL", p, i, valor, nivel, usuario, org, id);
    }

    // ------------------------------------------------------------------------------------------------------------------------ controles
    public List<ControlResponse> controles(UUID org, UUID riesgo) {
        return jdbc.query(SELECT_CONTROL + " WHERE organizacion_id = ? AND riesgo_id = ? AND deleted_at IS NULL ORDER BY codigo", CONTROL, org, riesgo);
    }

    public Optional<ControlResponse> control(UUID org, UUID riesgo, UUID id) {
        return jdbc.query(SELECT_CONTROL + " WHERE organizacion_id = ? AND riesgo_id = ? AND id = ? AND deleted_at IS NULL", CONTROL, org, riesgo, id).stream().findFirst();
    }

    public String siguienteCodigoControl(UUID org, UUID riesgo) {
        bloquear("controles_riesgo:" + org + ":" + riesgo);
        return jdbc.queryForObject("SELECT 'C-' || lpad((coalesce(max(substring(codigo from 3)::int), 0) + 1)::text, 2, '0') FROM controles_riesgo WHERE organizacion_id = ? AND riesgo_id = ? AND codigo ~ '^C-[0-9]+$'",
                String.class, org, riesgo);
    }

    public UUID insertarControl(UUID org, UUID riesgo, String codigo, String descripcion, String tipo, String estado, UUID responsable, LocalDate fecha, UUID usuario) {
        return jdbc.queryForObject("""
                INSERT INTO controles_riesgo (organizacion_id, riesgo_id, codigo, descripcion, tipo, estado, responsable_id, fecha_objetivo, origen, creado_por, actualizado_por)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'MANUAL', ?, ?) RETURNING id
                """, UUID.class, org, riesgo, codigo, descripcion, tipo, estado, responsable, fecha, usuario, usuario);
    }

    /** Los CHECK de la BD son la ultima palabra (plan, evidencia, separacion de funciones): una violacion se traduce en el servicio. */
    public int actualizarControl(UUID org, UUID riesgo, UUID id, String estado, UUID responsable, LocalDate fecha, UUID evidencia, UUID usuario) {
        return jdbc.update("""
                UPDATE controles_riesgo SET estado = ?, responsable_id = coalesce(?::uuid, responsable_id), fecha_objetivo = coalesce(?::date, fecha_objetivo), evidencia_id = coalesce(?::uuid, evidencia_id),
                       implementado_at = CASE WHEN ? = 'IMPLEMENTADO' THEN now() WHEN ? = 'VERIFICADO' THEN implementado_at ELSE implementado_at END,
                       verificado_at = CASE WHEN ? = 'VERIFICADO' THEN now() ELSE NULL END, verificado_por = CASE WHEN ? = 'VERIFICADO' THEN ?::uuid ELSE NULL END,
                       actualizado_at = now(), actualizado_por = ?
                 WHERE organizacion_id = ? AND riesgo_id = ? AND id = ? AND deleted_at IS NULL
                """, estado, responsable, fecha, evidencia, estado, estado, estado, estado, usuario, usuario, org, riesgo, id);
    }

    // ------------------------------------------------------------------------------------------------------------------------ incidentes
    public int vincular(UUID org, UUID riesgo, UUID incidente, UUID usuario) {
        return jdbc.update("INSERT INTO riesgo_incidente (organizacion_id, riesgo_id, incidente_id, vinculado_por) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING", org, riesgo, incidente, usuario);
    }

    public List<UUID> incidentes(UUID org, UUID riesgo) {
        return jdbc.queryForList("SELECT incidente_id FROM riesgo_incidente WHERE organizacion_id = ? AND riesgo_id = ? ORDER BY vinculado_at DESC", UUID.class, org, riesgo);
    }

    public boolean incidenteExiste(UUID org, UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL)", Boolean.class, org, id));
    }

    public boolean usuarioActivo(UUID org, UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM usuarios WHERE organizacion_id = ? AND id = ? AND activo AND deleted_at IS NULL)", Boolean.class, org, id));
    }

    public boolean evidenciaExiste(UUID org, UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM evidencias WHERE organizacion_id = ? AND id = ?)", Boolean.class, org, id));
    }

    // ---- S98: selectores, informe consolidado e historial. Todo con organizacion_id; el cliente nunca envia un ID para "buscar": elige entre lo que el servidor le ofrece. ----

    public record Responsable(UUID id, String nombre, String correo) {
    }

    public record EvidenciaRef(UUID id, String nombre, String estado, Instant creadaAt, UUID incidenteId, String incidenteCodigo) {
    }

    public record IncidenteRef(UUID id, String codigo, String titulo, String estado, String descripcion) {
    }

    public record Evento(Instant at, String accion, String entidad, UUID actorId, String actor, String detalle) {
    }

    /** Personas ACTIVAS de la organizacion de la sesion; busqueda por nombre o correo (sin comodines del cliente: se escapan). */
    public List<Responsable> responsables(UUID org, String q, int limite) {
        String patron = "%" + (q == null ? "" : q.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")) + "%";
        return jdbc.query("""
                SELECT id, nombre, correo FROM usuarios
                 WHERE organizacion_id = ? AND activo AND deleted_at IS NULL AND (nombre ILIKE ? OR correo ILIKE ?)
                 ORDER BY nombre LIMIT ?
                """, (rs, n) -> new Responsable(rs.getObject("id", UUID.class), rs.getString("nombre"), rs.getString("correo")), org, patron, patron, limite);
    }

    /** Evidencias VIGENTES o RETENIDAS de los incidentes vinculados al riesgo: son las unicas que pueden respaldar un control de ese riesgo. */
    public List<EvidenciaRef> evidenciasDelRiesgo(UUID org, UUID riesgo) {
        return jdbc.query("""
                SELECT e.id, e.nombre_original, e.estado, e.creada_at, e.incidente_id, i.codigo
                  FROM riesgo_incidente ri
                  JOIN evidencias e ON e.organizacion_id = ri.organizacion_id AND e.incidente_id = ri.incidente_id
                  JOIN incidentes i ON i.organizacion_id = e.organizacion_id AND i.id = e.incidente_id
                 WHERE ri.organizacion_id = ? AND ri.riesgo_id = ? AND e.estado IN ('VIGENTE', 'RETENIDA')
                 ORDER BY e.creada_at DESC
                """, (rs, n) -> new EvidenciaRef(rs.getObject("id", UUID.class), rs.getString("nombre_original"), rs.getString("estado"), t(rs, "creada_at"),
                rs.getObject("incidente_id", UUID.class), rs.getString("codigo")), org, riesgo);
    }

    /** Incidentes CERRADOS de la misma organizacion y categoria que `incidente` (antecedentes documentados); nunca de otra organizacion. */
    public List<IncidenteRef> cerradosRelacionados(UUID org, UUID incidente, int max) {
        return jdbc.query("""
                SELECT o.id, o.codigo, o.titulo, o.estado, o.descripcion FROM incidentes i
                  JOIN incidentes o ON o.organizacion_id = i.organizacion_id AND o.categoria_id = i.categoria_id AND o.id <> i.id AND o.estado = 'CERRADO' AND o.deleted_at IS NULL
                 WHERE i.organizacion_id = ? AND i.id = ? AND i.categoria_id IS NOT NULL ORDER BY o.cerrado_at DESC NULLS LAST LIMIT ?
                """, (rs, n) -> new IncidenteRef(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"), rs.getString("estado"), rs.getString("descripcion")), org, incidente, max);
    }

    /**
     * Texto con los riesgos APROBADOS vinculados al incidente y sus controles (valoraciones oficiales calculadas por el backend, controles con estado/fecha): contexto para Nexo. El
     * residual solo aparece si existe y el objetivo se rotula META. Vacio si no hay registro (o V13 ausente).
     */
    public String contextoRiesgos(UUID org, UUID incidente) {
        if (!disponible()) return "";
        StringBuilder s = new StringBuilder();
        for (var r : jdbc.queryForList("""
                SELECT r.id, r.codigo, r.titulo, r.amenaza, r.vulnerabilidad, r.consecuencia, r.valor_inherente vi, r.nivel_inherente ni, r.valor_residual vr, r.nivel_residual nr, r.valor_objetivo vo, r.nivel_objetivo no
                  FROM riesgo_incidente ri JOIN riesgos_registro r ON r.organizacion_id = ri.organizacion_id AND r.id = ri.riesgo_id AND r.estado = 'APROBADO' AND r.deleted_at IS NULL
                 WHERE ri.organizacion_id = ? AND ri.incidente_id = ? ORDER BY r.codigo LIMIT 5
                """, org, incidente)) {
            s.append("Riesgo ").append(r.get("codigo")).append(": ").append(r.get("titulo")).append(". Amenaza: ").append(r.get("amenaza")).append(". Vulnerabilidad: ").append(r.get("vulnerabilidad"))
                    .append(". Consecuencia: ").append(r.get("consecuencia")).append(". Inherente ").append(r.get("vi")).append(" ").append(r.get("ni"))
                    .append(r.get("vr") == null ? ". Residual: no valorado" : ". Residual " + r.get("vr") + " " + r.get("nr"))
                    .append(r.get("vo") == null ? "" : ". Objetivo (META, no alcanzado) " + r.get("vo") + " " + r.get("no")).append(".\n");
            for (var c : jdbc.queryForList("SELECT codigo, descripcion, tipo, estado, fecha_objetivo FROM controles_riesgo WHERE organizacion_id = ? AND riesgo_id = ? AND deleted_at IS NULL ORDER BY codigo LIMIT 6",
                    org, r.get("id"))) {
                s.append("  Control ").append(c.get("codigo")).append(" (").append(c.get("tipo")).append(", estado ").append(c.get("estado")).append(c.get("fecha_objetivo") == null ? "" : ", fecha " + c.get("fecha_objetivo"))
                        .append("): ").append(c.get("descripcion")).append("\n");
            }
        }
        return s.toString();
    }

    public boolean evidenciaDelRiesgo(UUID org, UUID riesgo, UUID evidencia) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM riesgo_incidente ri JOIN evidencias e ON e.organizacion_id = ri.organizacion_id AND e.incidente_id = ri.incidente_id
                                WHERE ri.organizacion_id = ? AND ri.riesgo_id = ? AND e.id = ? AND e.estado IN ('VIGENTE', 'RETENIDA'))
                """, Boolean.class, org, riesgo, evidencia));
    }

    public List<IncidenteRef> incidentesDetalle(UUID org, UUID riesgo) {
        return jdbc.query("""
                SELECT i.id, i.codigo, i.titulo, i.estado, i.descripcion FROM riesgo_incidente ri
                  JOIN incidentes i ON i.organizacion_id = ri.organizacion_id AND i.id = ri.incidente_id
                 WHERE ri.organizacion_id = ? AND ri.riesgo_id = ? AND i.deleted_at IS NULL ORDER BY ri.vinculado_at DESC
                """, (rs, n) -> new IncidenteRef(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"), rs.getString("estado"), rs.getString("descripcion")), org, riesgo);
    }

    /**
     * Hechos documentados del incidente para Nexo (solo lectura, misma organizacion, AGREGADOS: no se envian historiales completos, direcciones IP, nombres de cuenta ni contenido de evidencias).
     * Incluye estado, categoria y activo; senales y campos estructurados de Wazuh (equipo, eventos y reglas con su frecuencia, ventana temporal, cuentas y origenes distintos, inicios de sesion
     * exitosos del mismo equipo, amenaza de Defender); recurrencia (incidentes del mismo equipo y de la misma categoria en 90 dias, con su estado); evaluaciones previas, acciones y evidencias.
     * Cada dato dice si NO consta; lo que no se registra no se inventa. Sin hechos devuelve cadena vacia.
     */
    public String contextoHechos(UUID org, UUID incidente) {
        StringBuilder t = new StringBuilder();
        jdbc.query("""
                SELECT i.estado, to_char(i.abierto_at AT TIME ZONE 'UTC', 'YYYY-MM-DD HH24:MI'), c.nombre, a.nombre, a.tipo FROM incidentes i
                  LEFT JOIN categorias_incidente c ON c.organizacion_id = i.organizacion_id AND c.id = i.categoria_id
                  LEFT JOIN activos a ON a.organizacion_id = i.organizacion_id AND a.id = i.activo_principal_id AND a.deleted_at IS NULL
                 WHERE i.organizacion_id = ? AND i.id = ?
                """, (rs, n) -> {
            t.append("Estado del incidente: ").append(rs.getString(1)).append(" (NUEVO = pendiente de revision humana; FALSO_POSITIVO = descartado por una persona); abierto ").append(rs.getString(2)).append(" UTC\n");
            if (rs.getString(3) != null) t.append("Categoria: ").append(rs.getString(3)).append('\n');
            t.append(rs.getString(4) != null ? "Activo principal registrado: " + rs.getString(4) + " (" + rs.getString(5) + ")\n" : "Activo principal: no registrado en el incidente\n");
            return null;
        }, org, incidente);
        jdbc.query("""
                SELECT count(*), to_char(min(s.fecha_evento) AT TIME ZONE 'UTC', 'YYYY-MM-DD HH24:MI:SS'), to_char(max(s.fecha_evento) AT TIME ZONE 'UTC', 'YYYY-MM-DD HH24:MI:SS'),
                       round(extract(epoch FROM (max(s.fecha_evento) - min(s.fecha_evento))) / 60.0, 1) FROM incidente_senal x
                  JOIN senales s ON s.organizacion_id = x.organizacion_id AND s.id = x.senal_id
                 WHERE x.organizacion_id = ? AND x.incidente_id = ? AND s.deleted_at IS NULL
                """, (rs, n) -> {
            if (rs.getLong(1) > 0) t.append("Senales asociadas: ").append(rs.getLong(1)).append("; primera ").append(rs.getString(2)).append(", ultima ").append(rs.getString(3)).append(" UTC (ventana de ")
                    .append(rs.getString(4)).append(" min). La severidad tecnica de Wazuh NO es el riesgo organizacional.\n");
            return null;
        }, org, incidente);
        jdbc.query("""
                SELECT string_agg(DISTINCT w.wazuh_agent_name, ', '), count(DISTINCT w.detalle_tecnico->>'cuentaHash'), count(DISTINCT host(w.ip_origen)), string_agg(DISTINCT w.detalle_tecnico->>'tipoLogon', ', '),
                       string_agg(DISTINCT w.defender_amenaza, ', '), string_agg(DISTINCT w.detalle_tecnico->>'defenderSeveridad', ', ') FROM incidente_senal x
                  JOIN senales_wazuh w ON w.organizacion_id = x.organizacion_id AND w.senal_id = x.senal_id
                 WHERE x.organizacion_id = ? AND x.incidente_id = ?
                """, (rs, n) -> {
            if (rs.getString(1) != null) {
                t.append("Equipo (agente Wazuh): ").append(rs.getString(1)).append(". Cuentas distintas implicadas: ").append(rs.getLong(2)).append(" (se compara por huella, sin nombre); origenes de red distintos registrados: ")
                        .append(rs.getLong(3)).append(rs.getLong(3) == 0 ? " (el origen NO consta)" : "").append(rs.getString(4) != null ? "; tipos de inicio de sesion: " + rs.getString(4) : "").append('\n');
            }
            if (rs.getString(5) != null) t.append("Defender informo la amenaza ").append(rs.getString(5)).append(rs.getString(6) != null ? " (gravedad " + rs.getString(6) + ")" : "").append(". Una deteccion no prueba que la amenaza se ejecutara.\n");
            return null;
        }, org, incidente);
        var eventos = jdbc.query("""
                SELECT coalesce('evento Windows ' || w.windows_event_id, 'sin evento Windows') || ' / regla Wazuh ' || w.wazuh_rule_id || ' (nivel ' || max(w.wazuh_rule_level) || '): ' || count(*) || ' senales' FROM incidente_senal x
                  JOIN senales_wazuh w ON w.organizacion_id = x.organizacion_id AND w.senal_id = x.senal_id
                 WHERE x.organizacion_id = ? AND x.incidente_id = ? GROUP BY w.windows_event_id, w.wazuh_rule_id ORDER BY count(*) DESC LIMIT 6
                """, (rs, n) -> "- " + rs.getString(1), org, incidente);
        if (!eventos.isEmpty()) t.append("Eventos tecnicos del incidente (campos estructurados):\n").append(String.join("\n", eventos)).append('\n');
        Long exitosos = jdbc.queryForObject("""
                SELECT count(*) FROM senales_wazuh w JOIN senales s ON s.organizacion_id = w.organizacion_id AND s.id = w.senal_id
                 WHERE w.organizacion_id = ? AND w.windows_event_id = '4624' AND s.deleted_at IS NULL
                   AND w.wazuh_agent_id IN (SELECT w2.wazuh_agent_id FROM incidente_senal x2 JOIN senales_wazuh w2 ON w2.organizacion_id = x2.organizacion_id AND w2.senal_id = x2.senal_id
                                             WHERE x2.organizacion_id = ? AND x2.incidente_id = ?)
                   AND s.fecha_evento >= (SELECT min(s3.fecha_evento) FROM incidente_senal x3 JOIN senales s3 ON s3.organizacion_id = x3.organizacion_id AND s3.id = x3.senal_id
                                           WHERE x3.organizacion_id = ? AND x3.incidente_id = ?)
                """, Long.class, org, org, incidente, org, incidente);
        boolean hayEquipo = Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM incidente_senal x JOIN senales_wazuh w ON w.organizacion_id = x.organizacion_id AND w.senal_id = x.senal_id WHERE x.organizacion_id = ? AND x.incidente_id = ?)",
                Boolean.class, org, incidente));
        if (hayEquipo) t.append("Inicios de sesion exitosos (4624) importados de ese equipo desde el primer evento: ").append(exitosos == null ? 0 : exitosos)
                .append(" (solo cuentan los eventos que Wazuh envio a IncideSec; si es 0 no consta un acceso exitoso, no esta descartado).\n");
        jdbc.query("""
                SELECT count(DISTINCT o.id), count(DISTINCT o.id) FILTER (WHERE o.estado = 'FALSO_POSITIVO'), count(DISTINCT o.id) FILTER (WHERE o.estado = 'CERRADO'),
                       to_char(max(o.abierto_at) AT TIME ZONE 'UTC', 'YYYY-MM-DD') FROM incidentes o
                  JOIN incidente_senal x ON x.organizacion_id = o.organizacion_id AND x.incidente_id = o.id
                  JOIN senales_wazuh w ON w.organizacion_id = x.organizacion_id AND w.senal_id = x.senal_id
                 WHERE o.organizacion_id = ? AND o.id <> ? AND o.deleted_at IS NULL AND o.abierto_at > now() - interval '90 days'
                   AND w.wazuh_agent_id IN (SELECT w2.wazuh_agent_id FROM incidente_senal x2 JOIN senales_wazuh w2 ON w2.organizacion_id = x2.organizacion_id AND w2.senal_id = x2.senal_id
                                             WHERE x2.organizacion_id = ? AND x2.incidente_id = ?)
                """, (rs, n) -> {
            if (hayEquipo) t.append("Recurrencia en el mismo equipo (ultimos 90 dias): ").append(rs.getLong(1) == 0 ? "ningun otro incidente documentado" : rs.getLong(1) + " incidentes previos (" + rs.getLong(2) + " falsos positivos, "
                    + rs.getLong(3) + " cerrados; el mas reciente " + rs.getString(4) + "). Cada uno es un episodio independiente, no una senal mas").append('\n');
            return null;
        }, org, incidente, org, incidente);
        jdbc.query("""
                SELECT count(*), count(*) FILTER (WHERE o.estado = 'FALSO_POSITIVO'), count(*) FILTER (WHERE o.estado = 'CERRADO'), to_char(max(o.abierto_at) AT TIME ZONE 'UTC', 'YYYY-MM-DD') FROM incidentes o
                  JOIN incidentes i ON i.organizacion_id = o.organizacion_id AND i.categoria_id = o.categoria_id AND i.id <> o.id
                 WHERE i.organizacion_id = ? AND i.id = ? AND o.deleted_at IS NULL AND o.abierto_at > now() - interval '90 days'
                """, (rs, n) -> {
            t.append("Recurrencia en la organizacion (misma categoria, ultimos 90 dias): ").append(rs.getLong(1) == 0 ? "ningun otro incidente documentado" : rs.getLong(1) + " incidentes (" + rs.getLong(2) + " falsos positivos, "
                    + rs.getLong(3) + " cerrados; el mas reciente " + rs.getString(4) + ")").append('\n');
            return null;
        }, org, incidente);
        jdbc.query("""
                SELECT (SELECT count(*) FROM evaluaciones_riesgo e WHERE e.organizacion_id = ? AND e.incidente_id = ?),
                       (SELECT count(*) FROM acciones_seguimiento a WHERE a.organizacion_id = ? AND a.incidente_id = ?),
                       (SELECT count(*) FROM evidencias v WHERE v.organizacion_id = ? AND v.incidente_id = ?)
                """, (rs, n) -> {
            t.append("Evaluaciones de riesgo previas de este incidente: ").append(rs.getLong(1)).append("; acciones de seguimiento registradas: ").append(rs.getLong(2)).append(" (incluye el alta del incidente; no implica contencion); evidencias adjuntas: ").append(rs.getLong(3)).append(".\n");
            return null;
        }, org, incidente, org, incidente, org, incidente);
        var senales = jdbc.query("""
                SELECT s.fuente_tipo, s.titulo, s.severidad_tecnica, to_char(s.fecha_evento AT TIME ZONE 'UTC', 'YYYY-MM-DD HH24:MI') FROM incidente_senal x
                  JOIN senales s ON s.organizacion_id = x.organizacion_id AND s.id = x.senal_id
                 WHERE x.organizacion_id = ? AND x.incidente_id = ? AND s.deleted_at IS NULL ORDER BY s.fecha_evento DESC LIMIT 5
                """, (rs, n) -> "- " + rs.getString(1) + " " + rs.getString(4) + " (severidad tecnica " + rs.getObject(3) + "): " + rs.getString(2), org, incidente);
        if (!senales.isEmpty()) t.append("Ultimas senales:\n").append(String.join("\n", senales)).append('\n');
        return t.toString();
    }

    public Optional<IncidenteRef> incidenteBasico(UUID org, UUID id) {
        return jdbc.query("SELECT id, codigo, titulo, estado, descripcion FROM incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL",
                (rs, n) -> new IncidenteRef(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("titulo"), rs.getString("estado"), rs.getString("descripcion")), org, id).stream().findFirst();
    }

    public String nombreUsuario(UUID org, UUID id) {
        if (id == null) return null;
        return jdbc.query("SELECT nombre FROM usuarios WHERE organizacion_id = ? AND id = ?", (rs, n) -> rs.getString(1), org, id).stream().findFirst().orElse(null);
    }

    public String nombreEvidencia(UUID org, UUID id) {
        if (id == null) return null;
        return jdbc.query("SELECT nombre_original FROM evidencias WHERE organizacion_id = ? AND id = ?", (rs, n) -> rs.getString(1), org, id).stream().findFirst().orElse(null);
    }

    /** Historial de auditoria del riesgo y de sus controles (mas reciente primero). El detalle es el JSON ya auditado (valores controlados). */
    public List<Evento> historial(UUID org, UUID riesgo) {
        return jdbc.query("""
                SELECT a.creado_at, a.accion, a.entidad, a.actor_id, u.nombre AS actor, a.despues::text AS detalle
                  FROM eventos_auditoria a LEFT JOIN usuarios u ON u.organizacion_id = a.organizacion_id AND u.id = a.actor_id
                 WHERE a.organizacion_id = ? AND ((a.entidad = 'riesgo_registro' AND a.entidad_id = ?)
                    OR (a.entidad = 'control_riesgo' AND a.entidad_id IN (SELECT c.id FROM controles_riesgo c WHERE c.organizacion_id = ? AND c.riesgo_id = ?)))
                 ORDER BY a.creado_at DESC LIMIT 200
                """, (rs, n) -> new Evento(t(rs, "creado_at"), rs.getString("accion"), rs.getString("entidad"), rs.getObject("actor_id", UUID.class), rs.getString("actor"), rs.getString("detalle")),
                org, riesgo, org, riesgo);
    }
}
