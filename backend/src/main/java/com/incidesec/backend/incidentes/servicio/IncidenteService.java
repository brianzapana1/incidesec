package com.incidesec.backend.incidentes.servicio;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.notificaciones.servicio.EventosNotificacion;
import com.incidesec.backend.incidentes.entidad.AccionSeguimiento;
import com.incidesec.backend.incidentes.entidad.Incidente;
import com.incidesec.backend.incidentes.repositorio.AccionSeguimientoRepository;
import com.incidesec.backend.incidentes.repositorio.IncidenteRepository;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.AccionResponse;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.ActualizarIncidenteRequest;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.CrearIncidenteRequest;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.IncidenteResponse;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.IncidenteResumen;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.RegistrarAccionRequest;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

/**
 * Registro y seguimiento de incidentes. La organizacion SIEMPRE sale del principal; un incidente de otra organizacion
 * se informa como inexistente (404). Cada cambio escribe una fila en acciones_seguimiento (historial append-only) y un
 * evento en eventos_auditoria, ambos en la misma transaccion que el cambio.
 */
@Service
public class IncidenteService {
    private EventosNotificacion eventos;

    /** Opcional: sin el bean (pruebas unitarias) no se emiten avisos. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEventos(EventosNotificacion eventos) {
        this.eventos = eventos;
    }


    static final int TAMANO_MAXIMO = 100;
    /** Tipos que solo puede escribir el sistema: un usuario no puede falsificar entradas del historial. */
    static final Set<String> TIPOS_RESERVADOS = Set.of("CREACION", "ACTUALIZACION", "CAMBIO_ESTADO", "ASIGNACION",
            "EVIDENCIA_REGISTRADA", "EVIDENCIA_ESTADO");

    private final IncidenteRepository incidentes;
    private final AccionSeguimientoRepository acciones;
    private final UsuarioRepository usuarios;
    private final OrganizacionRepository organizaciones;
    private final AuditoriaService auditoria;

    public IncidenteService(IncidenteRepository incidentes, AccionSeguimientoRepository acciones, UsuarioRepository usuarios,
            OrganizacionRepository organizaciones, AuditoriaService auditoria) {
        this.incidentes = incidentes;
        this.acciones = acciones;
        this.usuarios = usuarios;
        this.organizaciones = organizaciones;
        this.auditoria = auditoria;
    }

    @Transactional
    public IncidenteResponse crear(UsuarioAutenticado actor, CrearIncidenteRequest req) {
        UUID org = actor.organizacionId();
        exigirCategoria(org, req.categoriaId());
        exigirActivo(org, req.activoPrincipalId());
        organizaciones.bloquear(org); // serializa la generacion del codigo correlativo
        String codigo = String.format("INC-%06d", incidentes.contarTodos(org) + 1);
        Incidente i = incidentes.saveAndFlush(new Incidente(org, codigo, req.titulo().trim(), req.descripcion().trim(),
                req.categoriaId(), req.activoPrincipalId(), actor.usuarioId()));
        historial(actor, i, "CREACION", "Incidente registrado: " + codigo, null, i.getEstado());
        auditoria.registrarAtomico(org, actor.usuarioId(), "INCIDENTE_CREADO", "incidente", i.getId(), null);
        return respuesta(i);
    }

    @Transactional(readOnly = true)
    public PaginaResponse<IncidenteResumen> listar(UsuarioAutenticado actor, String estado, String q, Integer pagina, Integer tamano) {
        Pageable p = pagina(pagina, tamano);
        UUID org = actor.organizacionId();
        String est = "";
        if (estado != null && !estado.isBlank()) {
            est = EstadoIncidente.de(estado)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO", "Filtro invalido: estado.")).name();
        }
        String termino = q == null ? "" : q.strip();
        if (termino.length() > 100) throw new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO", "Filtro invalido: busqueda.");
        String patron = "%" + termino.toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        Page<Incidente> r = incidentes.buscar(org, est, patron, p);
        return new PaginaResponse<>(r.getContent().stream().map(i -> new IncidenteResumen(i.getId(), i.getCodigo(),
                i.getTitulo(), i.getEstado(), i.getResponsableId(), i.getAbiertoAt())).toList(),
                p.getPageNumber(), p.getPageSize(), r.getTotalElements());
    }

    @Transactional(readOnly = true)
    public IncidenteResponse obtener(UsuarioAutenticado actor, UUID id) {
        return respuesta(buscar(actor, id));
    }

    @Transactional
    public IncidenteResponse actualizar(UsuarioAutenticado actor, UUID id, ActualizarIncidenteRequest req) {
        UUID org = actor.organizacionId();
        if (req.titulo() == null && req.descripcion() == null && req.categoriaId() == null && req.activoPrincipalId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "Indique al menos un campo a modificar.");
        }
        if ((req.titulo() != null && req.titulo().isBlank()) || (req.descripcion() != null && req.descripcion().isBlank())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "El titulo y la descripcion no pueden quedar vacios.");
        }
        Incidente i = buscar(actor, id);
        exigirAbierto(i);
        exigirCategoria(org, req.categoriaId());
        exigirActivo(org, req.activoPrincipalId());
        List<String> cambios = new ArrayList<>();
        if (req.titulo() != null && !req.titulo().trim().equals(i.getTitulo())) {
            cambios.add("titulo: '" + i.getTitulo() + "' -> '" + req.titulo().trim() + "'");
            i.setTitulo(req.titulo().trim());
        }
        if (req.descripcion() != null && !req.descripcion().trim().equals(i.getDescripcion())) {
            cambios.add("descripcion modificada");
            i.setDescripcion(req.descripcion().trim());
        }
        if (req.categoriaId() != null && !req.categoriaId().equals(i.getCategoriaId())) {
            cambios.add("categoria: " + i.getCategoriaId() + " -> " + req.categoriaId());
            i.setCategoriaId(req.categoriaId());
        }
        if (req.activoPrincipalId() != null && !req.activoPrincipalId().equals(i.getActivoPrincipalId())) {
            cambios.add("activo principal: " + i.getActivoPrincipalId() + " -> " + req.activoPrincipalId());
            i.setActivoPrincipalId(req.activoPrincipalId());
        }
        if (!cambios.isEmpty()) {
            incidentes.saveAndFlush(i);
            historial(actor, i, "ACTUALIZACION", String.join("; ", cambios), null, null);
            auditoria.registrarAtomico(org, actor.usuarioId(), "INCIDENTE_ACTUALIZADO", "incidente", i.getId(),
                    "CAMPOS:" + cambios.size());
        }
        return respuesta(i);
    }

    @Transactional
    public IncidenteResponse cambiarEstado(UsuarioAutenticado actor, UUID id, String estadoPedido, String detalle) {
        Incidente i = buscar(actor, id);
        EstadoIncidente destino = EstadoIncidente.de(estadoPedido)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "ESTADO_INVALIDO", "Estado desconocido."));
        EstadoIncidente origen = EstadoIncidente.de(i.getEstado()).orElseThrow();
        if (!origen.puedePasarA(destino)) {
            throw new ApiException(HttpStatus.CONFLICT, "TRANSICION_INVALIDA",
                    "No se puede pasar de " + origen + " a " + destino + ".");
        }
        if (destino.esFinal() && (detalle == null || detalle.isBlank())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "Indique el motivo para cerrar el incidente.");
        }
        i.setEstado(destino.name());
        i.setCerradoAt(destino.esFinal() ? Instant.now() : null);
        incidentes.saveAndFlush(i);
        historial(actor, i, "CAMBIO_ESTADO", detalle == null || detalle.isBlank() ? null : detalle.trim(), origen.name(),
                destino.name());
        auditoria.registrarAtomico(actor.organizacionId(), actor.usuarioId(), "INCIDENTE_ESTADO_CAMBIADO", "incidente",
                i.getId(), "DE:" + origen + ",A:" + destino);
        return respuesta(i);
    }

    @Transactional
    public IncidenteResponse asignarResponsable(UsuarioAutenticado actor, UUID id, UUID responsableId) {
        UUID org = actor.organizacionId();
        Incidente i = buscar(actor, id);
        exigirAbierto(i);
        usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(responsableId, org).filter(u -> u.estaVigente())
                .orElseThrow(() -> ApiException.noEncontrado("Usuario"));
        // Asignar no concede acceso: el responsable debe poder ver el incidente por sus propios permisos.
        if (!usuarios.permisosDe(org, responsableId).contains(Permisos.INCIDENTES_LEER)) {
            throw new ApiException(HttpStatus.CONFLICT, "RESPONSABLE_SIN_ACCESO",
                    "El usuario no tiene permiso para ver incidentes; asignar no concede permisos.");
        }
        if (Objects.equals(responsableId, i.getResponsableId())) {
            return respuesta(i);
        }
        UUID anterior = i.getResponsableId();
        i.setResponsableId(responsableId);
        incidentes.saveAndFlush(i);
        historial(actor, i, "ASIGNACION", "responsable: " + anterior + " -> " + responsableId, null, null);
        auditoria.registrarAtomico(org, actor.usuarioId(), "INCIDENTE_ASIGNADO", "incidente", i.getId(), null);
        if (eventos != null) eventos.incidenteAsignado(org, i.getId(), responsableId, actor.usuarioId());
        return respuesta(i);
    }

    @Transactional
    public AccionResponse registrarAccion(UsuarioAutenticado actor, UUID id, RegistrarAccionRequest req) {
        Incidente i = buscar(actor, id);
        String tipo = req.tipo() == null ? "SEGUIMIENTO" : req.tipo();
        if (TIPOS_RESERVADOS.contains(tipo)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TIPO_RESERVADO", "Ese tipo de accion lo registra solo el sistema.");
        }
        AccionSeguimiento a = historial(actor, i, tipo, req.detalle().trim(), null, null);
        auditoria.registrarAtomico(actor.organizacionId(), actor.usuarioId(), "INCIDENTE_ACCION_REGISTRADA", "incidente",
                i.getId(), null);
        return accion(a);
    }

    @Transactional(readOnly = true)
    public PaginaResponse<AccionResponse> listarAcciones(UsuarioAutenticado actor, UUID id, Integer pagina, Integer tamano) {
        buscar(actor, id);
        Pageable p = pagina(pagina, tamano);
        Page<AccionSeguimiento> r = acciones.findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc(actor.organizacionId(), id, p);
        return new PaginaResponse<>(r.getContent().stream().map(IncidenteService::accion).toList(), p.getPageNumber(),
                p.getPageSize(), r.getTotalElements());
    }

    private Incidente buscar(UsuarioAutenticado actor, UUID id) {
        return incidentes.findByIdAndOrganizacionIdAndDeletedAtIsNull(id, actor.organizacionId())
                .orElseThrow(() -> ApiException.noEncontrado("Incidente"));
    }

    private static void exigirAbierto(Incidente i) {
        if (EstadoIncidente.de(i.getEstado()).map(EstadoIncidente::esFinal).orElse(false)) {
            throw new ApiException(HttpStatus.CONFLICT, "INCIDENTE_CERRADO", "El incidente esta cerrado: reabralo para modificarlo.");
        }
    }

    private void exigirCategoria(UUID org, UUID categoriaId) {
        if (categoriaId != null && incidentes.contarCategoria(org, categoriaId) == 0) throw ApiException.noEncontrado("Categoria");
    }

    private void exigirActivo(UUID org, UUID activoId) {
        if (activoId != null && incidentes.contarActivo(org, activoId) == 0) throw ApiException.noEncontrado("Activo");
    }

    private AccionSeguimiento historial(UsuarioAutenticado actor, Incidente i, String accion, String detalle, String anterior,
            String nuevo) {
        return acciones.save(new AccionSeguimiento(actor.organizacionId(), i.getId(), actor.usuarioId(), accion, detalle, anterior,
                nuevo));
    }

    private static Pageable pagina(Integer pagina, Integer tamano) {
        int pag = pagina == null ? 0 : pagina;
        int tam = tamano == null ? 20 : tamano;
        if (pag < 0 || pag > 100_000 || tam < 1 || tam > TAMANO_MAXIMO) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FILTRO_INVALIDO",
                    "Filtro invalido: pagina o tamano fuera de rango (tamano maximo " + TAMANO_MAXIMO + ").");
        }
        return PageRequest.of(pag, tam);
    }

    private static IncidenteResponse respuesta(Incidente i) {
        return new IncidenteResponse(i.getId(), i.getCodigo(), i.getTitulo(), i.getDescripcion(), i.getCategoriaId(),
                i.getActivoPrincipalId(), i.getResponsableId(), i.getCreadoPor(), i.getEstado(), i.getAbiertoAt(), i.getCerradoAt());
    }

    private static AccionResponse accion(AccionSeguimiento a) {
        return new AccionResponse(a.getId(), a.getActorId(), a.getAccion(), a.getDetalle(), a.getEstadoAnterior(),
                a.getEstadoNuevo(), a.getCreadaAt());
    }
}
