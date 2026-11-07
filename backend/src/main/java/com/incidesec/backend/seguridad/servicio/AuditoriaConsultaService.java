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
            String entidad, UUID actorId, UUID entidadId, String desde, String hasta) {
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

        MapSqlParameterSource p = new MapSqlParameterSource("org", actor.organizacionId());
        StringBuilder where = new StringBuilder(" WHERE organizacion_id = :org");
        if (accion != null) { where.append(" AND accion = :accion"); p.addValue("accion", accion); }
        if (entidad != null) { where.append(" AND entidad = :entidad"); p.addValue("entidad", entidad); }
        if (actorId != null) { where.append(" AND actor_id = :actorId"); p.addValue("actorId", actorId); }
        if (entidadId != null) { where.append(" AND entidad_id = :entidadId"); p.addValue("entidadId", entidadId); }
        if (d != null) { where.append(" AND creado_at >= :desde"); p.addValue("desde", java.sql.Timestamp.from(d)); }
        if (h != null) { where.append(" AND creado_at <= :hasta"); p.addValue("hasta", java.sql.Timestamp.from(h)); }

        Long total = jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria" + where, p, Long.class);
        p.addValue("lim", tam);
        p.addValue("off", (long) pag * tam);
        List<AuditoriaResponse> filas = new ArrayList<>(jdbc.query(
                "SELECT id, actor_id, accion, entidad, entidad_id, despues::text AS detalle, creado_at, correlacion_id"
                        + " FROM eventos_auditoria" + where + " ORDER BY creado_at DESC, id LIMIT :lim OFFSET :off",
                p, (rs, n) -> new AuditoriaResponse(rs.getObject("id", UUID.class), rs.getObject("actor_id", UUID.class),
                        rs.getString("accion"), rs.getString("entidad"), rs.getObject("entidad_id", UUID.class),
                        rs.getString("detalle"), rs.getTimestamp("creado_at").toInstant(),
                        rs.getObject("correlacion_id", UUID.class))));
        return new PaginaResponse<>(filas, pag, tam, total == null ? 0 : total);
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
