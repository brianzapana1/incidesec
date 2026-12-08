package com.incidesec.backend.seguridad.servicio;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.AuditoriaResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

/**
 * Consulta de solo lectura. La organizacion SIEMPRE sale del principal. Los filtros se validan con listas blancas y
 * viajan como parametros enlazados (nunca concatenados al SQL).
 */
@Service
public class AuditoriaConsultaService {

    static final int TAMANO_MAXIMO = 100;
    private static final Pattern ACCION = Pattern.compile("[A-Z][A-Z0-9_]{0,99}");
    private static final Pattern ENTIDAD = Pattern.compile("[a-z][a-z0-9_]{0,79}");

    private final NamedParameterJdbcTemplate jdbc;

    public AuditoriaConsultaService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public PaginaResponse<AuditoriaResponse> consultar(UsuarioAutenticado actor, Integer pagina, Integer tamano, String accion,
            String entidad, UUID actorId, UUID entidadId, String desde, String hasta, String q) {
        int pag = pagina == null ? 0 : pagina;
        int tam = tamano == null ? 20 : tamano;
        if (pag < 0 || pag > 100_000 || tam < 1 || tam > TAMANO_MAXIMO) {
            throw invalido("pagina o tamano fuera de rango (tamano maximo " + TAMANO_MAXIMO + ")");
        }
        if (accion != null && !ACCION.matcher(accion).matches()) throw invalido("accion");
        if (entidad != null && !ENTIDAD.matcher(entidad).matches()) throw invalido("entidad");
        Instant d = instante(desde, "desde");
        Instant h = instante(hasta, "hasta");
        if (d != null && h != null && d.isAfter(h)) throw invalido("desde posterior a hasta");
        String texto = q == null ? null : q.strip();
        if (texto != null && texto.length() > 100) throw invalido("busqueda demasiado larga (maximo 100 caracteres)");
        if (texto != null && texto.codePoints().anyMatch(Character::isISOControl)) throw invalido("busqueda con caracteres de control");

        MapSqlParameterSource p = new MapSqlParameterSource("org", actor.organizacionId());
        StringBuilder where = new StringBuilder(" WHERE e.organizacion_id = :org");
        if (accion != null) { where.append(" AND e.accion = :accion"); p.addValue("accion", accion); }
        if (entidad != null) { where.append(" AND e.entidad = :entidad"); p.addValue("entidad", entidad); }
        if (actorId != null) { where.append(" AND e.actor_id = :actorId"); p.addValue("actorId", actorId); }
        if (entidadId != null) { where.append(" AND e.entidad_id = :entidadId"); p.addValue("entidadId", entidadId); }
        if (texto != null && !texto.isEmpty()) {
            // Busqueda parcial en el servidor (PostgreSQL), parametrizada y acotada a la organizacion del principal. El comodin del cliente se escapa: «%» o «_» se buscan literalmente.
            p.addValue("q", "%" + texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
            where.append(" AND (e.accion ILIKE :q OR e.entidad ILIKE :q OR e.entidad_id::text ILIKE :q OR e.correlacion_id::text ILIKE :q OR e.actor_id::text ILIKE :q"
                    + " OR e.despues::text ILIKE :q OR EXISTS (SELECT 1 FROM usuarios ua WHERE ua.organizacion_id = e.organizacion_id AND ua.id = e.actor_id AND (ua.nombre ILIKE :q OR ua.correo ILIKE :q)))");
        }
        if (d != null) { where.append(" AND e.creado_at >= :desde"); p.addValue("desde", java.sql.Timestamp.from(d)); }
        if (h != null) { where.append(" AND e.creado_at <= :hasta"); p.addValue("hasta", java.sql.Timestamp.from(h)); }

        Long total = jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria e" + where, p, Long.class);
        p.addValue("lim", tam);
        p.addValue("off", (long) pag * tam);
        // Un solo JOIN (sin N+1) por la clave compuesta (organizacion_id, actor_id): nunca resuelve identidades de otra organizacion.
        List<AuditoriaResponse> filas = new ArrayList<>(jdbc.query(
                "SELECT e.id, e.actor_id, e.accion, e.entidad, e.entidad_id, e.despues::text AS detalle, e.creado_at, e.correlacion_id,"
                        + " u.nombre AS u_nombre, u.correo AS u_correo, u.activo AS u_activo, u.deleted_at AS u_eliminado"
                        + " FROM eventos_auditoria e LEFT JOIN usuarios u ON u.organizacion_id = e.organizacion_id AND u.id = e.actor_id"
                        + where + " ORDER BY e.creado_at DESC, e.id LIMIT :lim OFFSET :off",
                p, (rs, n) -> fila(rs)));
        return new PaginaResponse<>(filas, pag, tam, total == null ? 0 : total);
    }

    private static AuditoriaResponse fila(java.sql.ResultSet rs) throws java.sql.SQLException {
        UUID actorId = rs.getObject("actor_id", UUID.class);
        String accion = rs.getString("accion");
        String tipo;
        String estado = null;
        String nombre = null;
        String correo = null;
        if (actorId == null) {
            tipo = accion.startsWith("INGESTA_") ? "INTEGRACION" : "SISTEMA";
        } else {
            tipo = "USUARIO";
            nombre = rs.getString("u_nombre");
            correo = rs.getString("u_correo");
            if (nombre == null) estado = "NO_DISPONIBLE"; // identidad no resoluble: no se inventa nada
            else if (rs.getTimestamp("u_eliminado") != null) estado = "ELIMINADO";
            else estado = rs.getBoolean("u_activo") ? "ACTIVO" : "INACTIVO";
        }
        return new AuditoriaResponse(rs.getObject("id", UUID.class), actorId, accion, rs.getString("entidad"),
                rs.getObject("entidad_id", UUID.class), rs.getString("detalle"), rs.getTimestamp("creado_at").toInstant(),
                rs.getObject("correlacion_id", UUID.class), tipo, nombre, correo, estado);
    }

    private static Instant instante(String valor, String campo) {
        if (valor == null || valor.isBlank()) return null;
        try {
            return Instant.parse(valor.trim());
        } catch (DateTimeParseException e) {
            throw invalido(campo + " debe ser un instante ISO-8601 (ej. 2026-11-07T00:00:00Z)");
        }
    }

    private static ApiException invalido(String detalle) {
        return new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO", "Filtro invalido: " + detalle + ".");
    }
}
