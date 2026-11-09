package com.incidesec.backend.seguridad.servicio;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.seguridad.entidad.Permiso;
import com.incidesec.backend.seguridad.entidad.Rol;
import com.incidesec.backend.seguridad.repositorio.PermisoRepository;
import com.incidesec.backend.seguridad.repositorio.RolRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.CrearRolRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.PermisoResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.RolResponse;

/**
 * Roles por organizacion. Reglas:
 *  - Solo roles de la propia organizacion (otro -> 404). El catalogo global de permisos es de solo lectura.
 *  - El rol ADMIN es inmutable por la API: asi nadie puede dejar a la organizacion sin capacidad de administrar.
 *  - Techo de privilegios: un operador solo puede dar a un rol permisos que el mismo posee; y para cambiar los
 *    permisos de un rol existente, los permisos actuales del rol tambien deben estar dentro de los suyos.
 */
@Service
public class RolAdminService {

    private final RolRepository roles;
    private final PermisoRepository permisos;
    private final UsuarioRepository usuarios;
    private final AuditoriaService auditoria;

    public RolAdminService(RolRepository roles, PermisoRepository permisos, UsuarioRepository usuarios, AuditoriaService auditoria) {
        this.roles = roles;
        this.permisos = permisos;
        this.usuarios = usuarios;
        this.auditoria = auditoria;
    }

    @Transactional(readOnly = true)
    public List<PermisoResponse> catalogo() {
        return permisos.findAll().stream().map(p -> new PermisoResponse(p.getCodigo(), p.getDescripcion()))
                .sorted(java.util.Comparator.comparing(PermisoResponse::codigo)).toList();
    }

    @Transactional(readOnly = true)
    public RolResponse obtener(UsuarioAutenticado actor, UUID rolId) {
        Rol r = rolDe(actor, rolId);
        return respuesta(r, roles.permisosDeRol(actor.organizacionId(), r.getId()));
    }

    @Transactional
    public RolResponse crear(UsuarioAutenticado actor, CrearRolRequest req) {
        UUID org = actor.organizacionId();
        String codigo = req.codigo().trim().toUpperCase(Locale.ROOT);
        if (UsuarioAdminService.ROL_ADMIN.equals(codigo)) {
            throw new ApiException(HttpStatus.CONFLICT, "ROL_PROTEGIDO", "El codigo ADMIN esta reservado.");
        }
        if (roles.buscarPorCodigo(org, codigo.toLowerCase(Locale.ROOT)).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "ROL_DUPLICADO", "Ya existe un rol con ese codigo.");
        }
        List<Permiso> pedidos = permisosExistentes(req.permisos());
        exigirTecho(actor, codigosDe(pedidos), Set.of());
        Rol nuevo = roles.saveAndFlush(new Rol(org, codigo, req.nombre().trim()));
        pedidos.forEach(p -> roles.asignarPermiso(org, nuevo.getId(), p.getId()));
        auditoria.registrarCambio(org, actor.usuarioId(), "ROL_CREADO", "rol", nuevo.getId(), codigo, codigosDe(pedidos), Set.of());
        return respuesta(nuevo, codigosDe(pedidos).stream().sorted().toList());
    }

    @Transactional
    public RolResponse renombrar(UsuarioAutenticado actor, UUID rolId, String nombre) {
        Rol r = rolDe(actor, rolId);
        exigirNoProtegido(r);
        r.setNombre(nombre.trim());
        roles.saveAndFlush(r);
        auditoria.registrarCambio(actor.organizacionId(), actor.usuarioId(), "ROL_RENOMBRADO", "rol", r.getId(), r.getCodigo(), Set.of(), Set.of());
        return respuesta(r, roles.permisosDeRol(actor.organizacionId(), r.getId()));
    }

    @Transactional
    public RolResponse reemplazarPermisos(UsuarioAutenticado actor, UUID rolId, List<String> codigos) {
        UUID org = actor.organizacionId();
        Rol r = rolDe(actor, rolId);
        exigirNoProtegido(r);
        List<Permiso> nuevos = permisosExistentes(codigos);
        Set<String> antes = new HashSet<>(roles.permisosDeRol(org, r.getId()));
        exigirTecho(actor, codigosDe(nuevos), antes);
        roles.quitarPermisos(org, r.getId());
        nuevos.forEach(p -> roles.asignarPermiso(org, r.getId(), p.getId()));
        Set<String> despues = codigosDe(nuevos);
        Set<String> agregados = new HashSet<>(despues);
        agregados.removeAll(antes);
        Set<String> retirados = new HashSet<>(antes);
        retirados.removeAll(despues);
        auditoria.registrarCambio(org, actor.usuarioId(), "ROL_PERMISOS_ACTUALIZADOS", "rol", r.getId(), r.getCodigo(), agregados, retirados);
        return respuesta(r, codigosDe(nuevos).stream().sorted().toList());
    }

    private Rol rolDe(UsuarioAutenticado actor, UUID rolId) {
        return roles.findByIdAndOrganizacionIdAndDeletedAtIsNull(rolId, actor.organizacionId())
                .orElseThrow(() -> ApiException.noEncontrado("Rol"));
    }

    private static void exigirNoProtegido(Rol r) {
        if (UsuarioAdminService.ROL_ADMIN.equalsIgnoreCase(r.getCodigo())) {
            throw new ApiException(HttpStatus.CONFLICT, "ROL_PROTEGIDO", "El rol ADMIN no puede modificarse por la API.");
        }
    }

    /** Los codigos deben existir en el catalogo global; desconocidos -> 404 sin crear nada. */
    private List<Permiso> permisosExistentes(List<String> codigos) {
        if (codigos == null || codigos.isEmpty()) return List.of();
        Set<String> pedidos = codigos.stream().map(String::trim).collect(Collectors.toSet());
        List<Permiso> encontrados = permisos.findByCodigoIn(pedidos);
        if (encontrados.size() != pedidos.size()) {
            throw ApiException.noEncontrado("Permiso");
        }
        return encontrados;
    }

    private void exigirTecho(UsuarioAutenticado actor, Set<String> nuevos, Set<String> actuales) {
        Set<String> requeridos = new HashSet<>(nuevos);
        requeridos.addAll(actuales);
        Set<String> propios = new HashSet<>(usuarios.permisosDe(actor.organizacionId(), actor.usuarioId()));
        if (!propios.containsAll(requeridos)) {
            // Intento de escalada: se registra en transaccion propia (sobrevive al rollback de la peticion)
            auditoria.registrar(actor.organizacionId(), actor.usuarioId(), "ESCALADA_DENEGADA", "rol", null, "ELEVACION_NO_PERMITIDA");
            throw new ApiException(HttpStatus.FORBIDDEN, "ELEVACION_NO_PERMITIDA",
                    "No puede conceder ni retirar permisos que usted no posee.");
        }
    }

    private static Set<String> codigosDe(List<Permiso> ps) {
        return ps.stream().map(Permiso::getCodigo).collect(Collectors.toSet());
    }

    private static RolResponse respuesta(Rol r, List<String> permisosDelRol) {
        return new RolResponse(r.getId(), r.getCodigo(), r.getNombre(), permisosDelRol);
    }
}
