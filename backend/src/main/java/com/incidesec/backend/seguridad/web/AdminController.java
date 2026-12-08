package com.incidesec.backend.seguridad.web;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaConsultaService;
import com.incidesec.backend.seguridad.servicio.RolAdminService;
import com.incidesec.backend.seguridad.servicio.UsuarioAdminService;
import com.incidesec.backend.seguridad.web.dto.Dtos.ActualizarRolRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.AuditoriaResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.CrearRolRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.PermisoResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.PermisosRolRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.AsignarRolesRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.CrearUsuarioRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.EstadoRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.ReautenticacionRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.RolResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.UsuarioResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final UsuarioAdminService servicio;
    private final RolAdminService rolesServicio;
    private final AuditoriaConsultaService auditoria;

    public AdminController(UsuarioAdminService servicio, RolAdminService rolesServicio, AuditoriaConsultaService auditoria) {
        this.servicio = servicio;
        this.rolesServicio = rolesServicio;
        this.auditoria = auditoria;
    }

    @GetMapping("/usuarios")
    @PreAuthorize("hasAuthority('PERM_USUARIOS_LEER')")
    public List<UsuarioResponse> listar(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.listar(actor);
    }

    @PostMapping("/usuarios")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_USUARIOS_CREAR')")
    public UsuarioResponse crear(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody CrearUsuarioRequest req) {
        return servicio.crear(actor, req);
    }

    @PatchMapping("/usuarios/{id}/estado")
    @PreAuthorize("hasAuthority('PERM_USUARIOS_EDITAR')")
    public UsuarioResponse estado(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody EstadoRequest req) {
        return servicio.cambiarEstado(actor, id, req.activo());
    }

    /** Exige el cambio de contrasena de otra cuenta (no fija ni revela ninguna): USUARIOS_EDITAR + SEGURIDAD_CONFIGURAR + reautenticacion. */
    @PostMapping("/usuarios/{id}/exigir-cambio-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('PERM_USUARIOS_EDITAR') and hasAuthority('PERM_SEGURIDAD_CONFIGURAR')")
    public void exigirCambioPassword(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody ReautenticacionRequest req) {
        servicio.exigirCambioPassword(actor, id, req.passwordActual());
    }

    /** Restablece el segundo factor de otra cuenta (no administradores): USUARIOS_EDITAR + SEGURIDAD_CONFIGURAR + reautenticacion. */
    @PostMapping("/usuarios/{id}/restablecer-mfa")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('PERM_USUARIOS_EDITAR') and hasAuthority('PERM_SEGURIDAD_CONFIGURAR')")
    public void restablecerMfa(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody ReautenticacionRequest req) {
        servicio.restablecerMfa(actor, id, req.passwordActual());
    }

    @PutMapping("/usuarios/{id}/roles")
    @PreAuthorize("hasAuthority('PERM_ROLES_ASIGNAR')")
    public UsuarioResponse roles(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody AsignarRolesRequest req) {
        return servicio.asignarRoles(actor, id, req.rolIds());
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('PERM_ROLES_LEER')")
    public List<RolResponse> roles(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.listarRoles(actor);
    }

    @GetMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('PERM_ROLES_LEER')")
    public RolResponse rol(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return rolesServicio.obtener(actor, id);
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_ROLES_GESTIONAR')")
    public RolResponse crearRol(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody CrearRolRequest req) {
        return rolesServicio.crear(actor, req);
    }

    @PutMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('PERM_ROLES_GESTIONAR')")
    public RolResponse renombrarRol(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody ActualizarRolRequest req) {
        return rolesServicio.renombrar(actor, id, req.nombre());
    }

    @PutMapping("/roles/{id}/permisos")
    @PreAuthorize("hasAuthority('PERM_ROLES_GESTIONAR')")
    public RolResponse permisosDelRol(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody PermisosRolRequest req) {
        return rolesServicio.reemplazarPermisos(actor, id, req.permisos());
    }

    /** Catalogo global de solo lectura: no existe endpoint para modificarlo. */
    @GetMapping("/permisos")
    @PreAuthorize("hasAuthority('PERM_ROLES_LEER')")
    public List<PermisoResponse> permisos() {
        return rolesServicio.catalogo();
    }

    @GetMapping("/auditoria")
    @PreAuthorize("hasAuthority('PERM_AUDITORIA_LEER')")
    public PaginaResponse<AuditoriaResponse> auditoria(@AuthenticationPrincipal UsuarioAutenticado actor,
            @RequestParam(required = false) Integer pagina, @RequestParam(required = false) Integer tamano,
            @RequestParam(required = false) String accion, @RequestParam(required = false) String entidad,
            @RequestParam(required = false) UUID actorId, @RequestParam(required = false) UUID entidadId,
            @RequestParam(required = false) String desde, @RequestParam(required = false) String hasta, @RequestParam(required = false) String q) {
        return auditoria.consultar(actor, pagina, tamano, accion, entidad, actorId, entidadId, desde, hasta, q);
    }
}
