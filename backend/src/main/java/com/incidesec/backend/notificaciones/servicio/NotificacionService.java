package com.incidesec.backend.notificaciones.servicio;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.notificaciones.repositorio.NotificacionRepositorio;
import com.incidesec.backend.notificaciones.web.dto.NotificacionDtos.Conteo;
import com.incidesec.backend.notificaciones.web.dto.NotificacionDtos.Notificacion;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Notificaciones internas (campana de la interfaz). Cada usuario ve SOLO las suyas, de su organizacion (ambas de la sesion); la de otro
 * usuario u otra organizacion es 404. Una notificacion nunca crea ni confirma un incidente: avisa de algo que una persona debe revisar.
 *
 * Unica regla generadora en esta version, determinista (sin IA: el clasificador no esta validado): SENAL_RELEVANTE, senales Wazuh
 * PENDIENTES con nivel de regla >= incidesec.notificaciones.wazuh-nivel-minimo, agrupadas por regla, agente y hora para que una
 * alerta repetida no produzca cientos de avisos. Destinatarios: usuarios activos de la MISMA organizacion con SENALES_REVISAR y SENALES_LEER.
 */
@Service
public class NotificacionService {

    static final int TAMANO_MAXIMO = 50;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final NotificacionRepositorio repo;
    private final AuditoriaService auditoria;
    private final int nivelMinimo;
    private final int horas;

    public NotificacionService(NotificacionRepositorio repo, AuditoriaService auditoria,
            @Value("${incidesec.notificaciones.wazuh-nivel-minimo:10}") int nivelMinimo, @Value("${incidesec.notificaciones.ventana-horas:24}") int horas) {
        if (nivelMinimo < 1 || nivelMinimo > 15) throw new IllegalStateException("incidesec.notificaciones.wazuh-nivel-minimo debe estar entre 1 y 15 (niveles de regla de Wazuh).");
        this.repo = repo;
        this.auditoria = auditoria;
        this.nivelMinimo = nivelMinimo;
        this.horas = Math.max(1, Math.min(horas, 168));
    }

    @Transactional(readOnly = true)
    public PaginaResponse<Notificacion> listar(UsuarioAutenticado actor, Set<String> permisos, boolean soloNoLeidas, Integer pagina, Integer tamano) {
        int pag = pagina == null ? 0 : pagina, tam = tamano == null ? 20 : tamano;
        if (pag < 0 || pag > 1000 || tam < 1 || tam > TAMANO_MAXIMO) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO", "Pagina o tamano fuera de rango (tamano maximo " + TAMANO_MAXIMO + ").");
        }
        UUID org = actor.organizacionId(), yo = actor.usuarioId();
        List<Notificacion> filas = repo.listar(org, yo, permisos, soloNoLeidas, tam, (long) pag * tam).stream().map(NotificacionService::dto).toList();
        return new PaginaResponse<>(filas, pag, tam, repo.contar(org, yo, permisos, soloNoLeidas));
    }

    @Transactional(readOnly = true)
    public Conteo conteo(UsuarioAutenticado actor, Set<String> permisos) {
        return new Conteo(repo.contar(actor.organizacionId(), actor.usuarioId(), permisos, true));
    }

    /** Idempotente: marcar una ya leida no falla. La de otro usuario, otra organizacion o inexistente: 404. */
    @Transactional
    public void leer(UsuarioAutenticado actor, Set<String> permisos, UUID id) {
        UUID org = actor.organizacionId(), yo = actor.usuarioId();
        if (repo.marcarLeidas(org, yo, permisos, id) == 0 && !repo.existe(org, yo, permisos, id)) throw ApiException.noEncontrado("Notificacion");
    }

    /** Marca todas las propias y devuelve las que quedan sin leer (0 salvo que llegue una nueva en ese instante). */
    @Transactional
    public Conteo leerTodas(UsuarioAutenticado actor, Set<String> permisos) {
        repo.marcarLeidas(actor.organizacionId(), actor.usuarioId(), permisos, null);
        return new Conteo(repo.contar(actor.organizacionId(), actor.usuarioId(), permisos, true));
    }

    /** Ejecuta la regla SENAL_RELEVANTE (la llama el planificador). Audita, por organizacion, cuantas notificaciones se crearon. */
    @Transactional
    public int generarSenalesRelevantes() {
        String regla = "WAZUH_NIVEL_MINIMO=" + nivelMinimo + ";v1";
        Map<UUID, Long> porOrganizacion = repo.generarSenalesRelevantes(nivelMinimo, horas, regla).stream()
                .collect(Collectors.groupingBy(o -> o, Collectors.counting()));
        porOrganizacion.forEach((org, n) -> auditoria.registrarDetalle(org, null, "NOTIFICACIONES_GENERADAS", "notificacion", null,
                Map.of("subtipo", "SENAL_RELEVANTE", "cantidad", String.valueOf(n), "regla", regla)));
        return porOrganizacion.values().stream().mapToInt(Long::intValue).sum();
    }

    private static Notificacion dto(NotificacionRepositorio.Fila f) {
        JsonNode c = JSON.readTree(f.contenido());
        Map<String, String> datos = new java.util.LinkedHashMap<>();
        JsonNode d = c.path("datos");
        for (String k : DATOS_PERMITIDOS) { // lista cerrada: nada mas sale por la API aunque la fila tuviera otras claves
            if (d.path(k).isString() || d.path(k).isBoolean() || d.path(k).isNumber()) datos.put(k, d.path(k).asString());
        }
        return new Notificacion(f.id(), f.tipo(), c.path("subtipo").asString(null), c.path("prioridad").asString(null), c.path("titulo").asString(null),
                c.path("equipo").asString(null), c.path("enlace").asString(null), f.leida(), f.creadaAt(), f.leidaAt(), Map.copyOf(datos));
    }

    private static final List<String> DATOS_PERMITIDOS = List.of("codigo", "equipo", "motivo", "categoria", "amenaza", "clasificacion", "aprobada");
}
