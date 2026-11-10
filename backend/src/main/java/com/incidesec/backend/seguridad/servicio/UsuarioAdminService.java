package com.incidesec.backend.seguridad.servicio;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.seguridad.entidad.Rol;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.mfa.DesafioRepositorio;
import com.incidesec.backend.seguridad.mfa.FactorMfaRepositorio;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.RolRepository;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.CrearUsuarioRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.RolResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.UsuarioResponse;

/**
 * Toda consulta recibe la organizacion del principal; un recurso de otra organizacion se informa como inexistente (404).
 *
 * Politica de privilegios:
 *  1. Solo un administrador (rol ADMIN vigente y usuario activo de la misma organizacion) puede asignar el rol ADMIN
 *     o modificar a un administrador.
 *  2. Un no administrador no puede modificar sus propios roles ni conceder permisos que el no posee.
 *  3. Una organizacion nunca puede quedarse sin administrador activo (se serializa con un bloqueo sobre la organizacion).
 */
@Service
public class UsuarioAdminService {

    static final String ROL_ADMIN = "ADMIN";

    private final UsuarioRepository usuarios;
    private final RolRepository roles;
    private final SesionRepository sesiones;
    private final OrganizacionRepository organizaciones;
    private final PasswordEncoder encoder;
    private final AuditoriaService auditoria;
    private final PoliticaAutenticacionService politicas;
    private final FactorMfaRepositorio factoresMfa;
    private final DesafioRepositorio desafiosMfa;

    public UsuarioAdminService(UsuarioRepository usuarios, RolRepository roles, SesionRepository sesiones,
            OrganizacionRepository organizaciones, PasswordEncoder encoder, AuditoriaService auditoria,
            PoliticaAutenticacionService politicas, FactorMfaRepositorio factoresMfa, DesafioRepositorio desafiosMfa) {
        this.factoresMfa = factoresMfa;
        this.desafiosMfa = desafiosMfa;
        this.politicas = politicas;
        this.usuarios = usuarios;
        this.roles = roles;
        this.sesiones = sesiones;
        this.organizaciones = organizaciones;
        this.encoder = encoder;
        this.auditoria = auditoria;
    }

    @Transactional(readOnly = true)
    public List<UsuarioResponse> listar(UsuarioAutenticado actor) {
        Map<UUID, List<String>> rolesPorUsuario = usuarios.rolesDeOrganizacion(actor.organizacionId()).stream()
                .collect(Collectors.groupingBy(f -> (UUID) f[0], Collectors.mapping(f -> (String) f[1], Collectors.toList())));
        return usuarios.findByOrganizacionIdAndDeletedAtIsNullOrderByCorreo(actor.organizacionId()).stream()
                .map(u -> respuesta(u, rolesPorUsuario.getOrDefault(u.getId(), List.of()))).toList();
    }

    @Transactional
    public UsuarioResponse crear(UsuarioAutenticado actor, CrearUsuarioRequest req) {
        String correo = req.correo().trim().toLowerCase(Locale.ROOT);
        try {
            PoliticaPassword.validar(req.password(), correo);
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_NO_VALIDA", e.getMessage());
        }
        // Ademas de los minimos fijos, la politica de la organizacion (longitud y clases). Sin politica no cambia nada.
        if (!PoliticaPassword.motivos(req.password(), correo, politicas.efectiva(actor.organizacionId())).isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_NO_VALIDA", "La contrasena no cumple la politica de la organizacion.");
        }
        if (usuarios.buscarPorCorreo(actor.organizacionId(), correo).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "CORREO_DUPLICADO", "Ya existe un usuario con ese correo.");
        }
        List<Rol> rolesPedidos = rolesDeLaOrganizacion(actor.organizacionId(), req.rolIds());
        exigirPuedeAsignar(actor, null, rolesPedidos);
        Usuario aAlta = new Usuario(actor.organizacionId(), correo, req.nombre().trim(), encoder.encode(req.password()));
        aAlta.setPasswordCambiadaAt(Instant.now());
        aAlta.setCambioPasswordObligatorio(true); // M8: la clave la eligio el operador; la persona debe cambiarla al primer acceso
        Usuario nuevo = usuarios.saveAndFlush(aAlta);
        rolesPedidos.forEach(r -> usuarios.asignarRol(actor.organizacionId(), nuevo.getId(), r.getId()));
        auditoria.registrarCambio(actor.organizacionId(), actor.usuarioId(), "USUARIO_CREADO", "usuario", nuevo.getId(), "alta",
                rolesPedidos.stream().map(Rol::getCodigo).toList(), List.of());
        return respuesta(nuevo, rolesPedidos.stream().map(Rol::getCodigo).sorted().toList());
    }

    @Transactional
    public UsuarioResponse cambiarEstado(UsuarioAutenticado actor, UUID usuarioId, boolean activo) {
        UUID org = actor.organizacionId();
        organizaciones.bloquear(org);
        Usuario u = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(usuarioId, org)
                .orElseThrow(() -> ApiException.noEncontrado("Usuario"));
        if (!activo && u.getId().equals(actor.usuarioId())) {
            throw new ApiException(HttpStatus.CONFLICT, "AUTODESACTIVACION", "No puede desactivar su propia cuenta.");
        }
        if (esAdmin(org, u.getId())) {
            if (!esAdmin(org, actor.usuarioId())) throw prohibido(actor, "Solo un administrador puede modificar a otro administrador.");
            if (!activo && u.isActivo()) exigirOtroAdminActivo(org, u.getId());
        }
        // Mismo techo que al asignar roles: no se (des)activa a quien tiene mas permisos que el operador.
        exigirPuedeAsignar(actor, u.getId(), List.of());
        u.setActivo(activo);
        usuarios.saveAndFlush(u);
        int revocadas = activo ? 0 : sesiones.revocarTodasDe(u.getId(), org, Instant.now());
        auditoria.registrarAtomico(org, actor.usuarioId(), activo ? "USUARIO_ACTIVADO" : "USUARIO_DESACTIVADO",
                "usuario", u.getId(), "SESIONES_REVOCADAS:" + revocadas);
        return respuesta(u, usuarios.rolesDe(org, u.getId()));
    }

    /**
     * Marca la cuenta como pendiente de cambio obligatorio y revoca sus sesiones. NO establece ni revela ninguna contrasena.
     * Requiere reautenticacion reciente del operador. Protegidos: uno mismo y cualquier administrador (su recuperacion es un
     * procedimiento de mayor garantia, no esta operacion); un operador no administrador solo alcanza a quien no supere sus permisos.
     */
    @Transactional
    public void exigirCambioPassword(UsuarioAutenticado actor, UUID usuarioId, String passwordActual) {
        politicas.reautenticar(actor, passwordActual, "EXIGIR_CAMBIO_PASSWORD");
        UUID org = actor.organizacionId();
        organizaciones.bloquear(org);
        Usuario u = usuarios.bloquear(usuarioId, org).orElseThrow(() -> ApiException.noEncontrado("Usuario"));
        if (u.getId().equals(actor.usuarioId())) {
            throw new ApiException(HttpStatus.CONFLICT, "AUTO_OPERACION", "No puede exigirse el cambio a su propia cuenta.");
        }
        if (esAdmin(org, u.getId())) {
            throw prohibido(actor, "Un administrador no puede ser objeto de esta operacion.");
        }
        exigirPuedeAsignar(actor, u.getId(), List.of());
        u.setCambioPasswordObligatorio(true);
        usuarios.saveAndFlush(u);
        int revocadas = sesiones.revocarTodasDe(u.getId(), org, Instant.now());
        auditoria.registrarAtomico(org, actor.usuarioId(), "CAMBIO_PASSWORD_EXIGIDO", "usuario", u.getId(), "SESIONES_REVOCADAS:" + revocadas);
    }

    /**
     * Restablece el segundo factor de OTRA cuenta (perdio el dispositivo y los codigos): revoca sus factores, codigos de
     * recuperacion y desafios y cierra sus sesiones. No establece ni revela nada. Mismas protecciones que exigirCambioPassword:
     * reautenticacion reciente, no a uno mismo, no a administradores (su restablecimiento es un procedimiento de mayor garantia
     * FUERA de la API) y techo de permisos. Si la politica exige MFA, el objetivo deberá inscribir uno nuevo al volver a entrar.
     */
    @Transactional
    public void restablecerMfa(UsuarioAutenticado actor, UUID usuarioId, String passwordActual) {
        politicas.reautenticar(actor, passwordActual, "RESTABLECER_MFA");
        UUID org = actor.organizacionId();
        organizaciones.bloquear(org);
        Usuario u = usuarios.bloquear(usuarioId, org).orElseThrow(() -> ApiException.noEncontrado("Usuario"));
        if (u.getId().equals(actor.usuarioId())) {
            throw new ApiException(HttpStatus.CONFLICT, "AUTO_OPERACION", "No puede restablecerse el segundo factor de su propia cuenta.");
        }
        if (esAdmin(org, u.getId())) {
            throw prohibido(actor, "Un administrador no puede ser objeto de esta operacion.");
        }
        exigirPuedeAsignar(actor, u.getId(), List.of());
        Instant ahora = Instant.now();
        int factores = factoresMfa.revocarTodos(org, u.getId(), ahora);
        factoresMfa.revocarCodigos(org, u.getId(), ahora);
        desafiosMfa.invalidarTodos(org, u.getId(), ahora);
        int revocadas = sesiones.revocarTodasDe(u.getId(), org, ahora);
        auditoria.registrarAtomico(org, actor.usuarioId(), "MFA_RESTABLECIDO_POR_ADMIN", "usuario", u.getId(),
                "FACTORES_REVOCADOS:" + factores + ",SESIONES_REVOCADAS:" + revocadas);
    }

    @Transactional
    public UsuarioResponse asignarRoles(UsuarioAutenticado actor, UUID usuarioId, List<UUID> rolIds) {
        UUID org = actor.organizacionId();
        organizaciones.bloquear(org);
        Usuario u = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(usuarioId, org)
                .orElseThrow(() -> ApiException.noEncontrado("Usuario"));
        List<Rol> nuevos = rolesDeLaOrganizacion(org, rolIds);
        exigirPuedeAsignar(actor, u.getId(), nuevos);
        boolean eraAdmin = esAdmin(org, u.getId());
        boolean seraAdmin = nuevos.stream().anyMatch(UsuarioAdminService::esRolAdmin);
        if (eraAdmin && !seraAdmin && u.isActivo()) exigirOtroAdminActivo(org, u.getId());
        List<String> rolesAntes = usuarios.rolesDe(org, u.getId());
        usuarios.quitarRoles(org, u.getId());
        nuevos.forEach(r -> usuarios.asignarRol(org, u.getId(), r.getId()));
        List<String> rolesDespues = nuevos.stream().map(Rol::getCodigo).toList();
        Set<String> agregados = new HashSet<>(rolesDespues);
        agregados.removeAll(rolesAntes);
        Set<String> retirados = new HashSet<>(rolesAntes);
        retirados.removeAll(rolesDespues);
        auditoria.registrarCambio(org, actor.usuarioId(), "ROLES_ASIGNADOS", "usuario", u.getId(), "asignacion", agregados, retirados);
        return respuesta(u, nuevos.stream().map(Rol::getCodigo).sorted().toList());
    }

    @Transactional(readOnly = true)
    public List<RolResponse> listarRoles(UsuarioAutenticado actor) {
        Map<UUID, List<String>> permisos = permisosPorRol(actor.organizacionId());
        return roles.findByOrganizacionIdAndDeletedAtIsNullOrderByCodigo(actor.organizacionId()).stream()
                .map(r -> new RolResponse(r.getId(), r.getCodigo(), r.getNombre(), permisos.getOrDefault(r.getId(), List.of())))
                .toList();
    }

    /**
     * Impide la escalada de privilegios. objetivoId es null al crear un usuario.
     * Un administrador queda exento (sigue limitado a roles de su propia organizacion por rolesDeLaOrganizacion).
     */
    private void exigirPuedeAsignar(UsuarioAutenticado actor, UUID objetivoId, List<Rol> nuevos) {
        UUID org = actor.organizacionId();
        if (esAdmin(org, actor.usuarioId())) return;
        if (actor.usuarioId().equals(objetivoId)) throw prohibido(actor, "No puede modificar sus propios roles.");
        if (nuevos.stream().anyMatch(UsuarioAdminService::esRolAdmin) || (objetivoId != null && esAdmin(org, objetivoId))) {
            throw prohibido(actor, "Solo un administrador puede asignar o quitar el rol ADMIN.");
        }
        Set<String> requeridos = new HashSet<>();
        Map<UUID, List<String>> porRol = permisosPorRol(org);
        nuevos.forEach(r -> requeridos.addAll(porRol.getOrDefault(r.getId(), List.of())));
        if (objetivoId != null) requeridos.addAll(usuarios.permisosDe(org, objetivoId));
        if (!new HashSet<>(usuarios.permisosDe(org, actor.usuarioId())).containsAll(requeridos)) {
            throw prohibido(actor, "No puede conceder ni retirar permisos que usted no posee.");
        }
    }

    private boolean esAdmin(UUID org, UUID usuarioId) {
        return usuarios.rolesDe(org, usuarioId).stream().anyMatch(ROL_ADMIN::equalsIgnoreCase);
    }

    private static boolean esRolAdmin(Rol r) {
        return ROL_ADMIN.equalsIgnoreCase(r.getCodigo());
    }

    private void exigirOtroAdminActivo(UUID org, UUID excluir) {
        if (usuarios.contarAdminsActivos(org, excluir) == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "ULTIMO_ADMIN",
                    "La organizacion debe conservar al menos un administrador activo.");
        }
    }

    private ApiException prohibido(UsuarioAutenticado actor, String mensaje) {
        // Intento de escalada: se registra en transaccion propia (sobrevive al rollback de la peticion)
        auditoria.registrar(actor.organizacionId(), actor.usuarioId(), "ESCALADA_DENEGADA", "usuario", null, "ELEVACION_NO_PERMITIDA");
        return new ApiException(HttpStatus.FORBIDDEN, "ELEVACION_NO_PERMITIDA", mensaje);
    }

    private Map<UUID, List<String>> permisosPorRol(UUID org) {
        return roles.permisosDeOrganizacion(org).stream()
                .collect(Collectors.groupingBy(f -> (UUID) f[0], Collectors.mapping(f -> (String) f[1], Collectors.toList())));
    }

    /** Todos los ids deben ser roles vigentes de la misma organizacion; si no, 404 sin revelar roles ajenos. */
    private List<Rol> rolesDeLaOrganizacion(UUID organizacionId, List<UUID> ids) {
        if (ids == null || ids.isEmpty()) return new ArrayList<>();
        Set<UUID> distintos = new HashSet<>(ids);
        List<Rol> encontrados = roles.findByOrganizacionIdAndIdInAndDeletedAtIsNull(organizacionId, distintos);
        if (encontrados.size() != distintos.size()) {
            throw ApiException.noEncontrado("Rol");
        }
        return encontrados;
    }

    private static UsuarioResponse respuesta(Usuario u, List<String> codigosRol) {
        return new UsuarioResponse(u.getId(), u.getCorreo(), u.getNombre(), u.isActivo(), codigosRol);
    }
}
