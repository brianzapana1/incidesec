package com.incidesec.backend.seguridad.servicio;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Bootstrap;
import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Permiso;
import com.incidesec.backend.seguridad.entidad.Rol;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.PermisoRepository;
import com.incidesec.backend.seguridad.repositorio.RolRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;

/**
 * Reconciliacion idempotente en UNA transaccion (si algo falla, rollback total): crea solo lo que falta.
 * Un administrador que ya existe no se modifica (ni contrasena ni estado). Sin credenciales por defecto.
 */
@Service
public class BootstrapService {

    private static final Logger log = LoggerFactory.getLogger(BootstrapService.class);

    public record Resultado(UUID organizacionId, UUID adminId, boolean organizacionCreada, boolean adminCreado) {
    }

    private final OrganizacionRepository organizaciones;
    private final PermisoRepository permisos;
    private final RolRepository roles;
    private final UsuarioRepository usuarios;
    private final PasswordEncoder encoder;
    private final AuditoriaService auditoria;

    public BootstrapService(OrganizacionRepository organizaciones, PermisoRepository permisos, RolRepository roles,
            UsuarioRepository usuarios, PasswordEncoder encoder, AuditoriaService auditoria) {
        this.organizaciones = organizaciones;
        this.permisos = permisos;
        this.roles = roles;
        this.usuarios = usuarios;
        this.encoder = encoder;
        this.auditoria = auditoria;
    }

    @Transactional
    public Resultado ejecutar(Bootstrap p) {
        String correo = p.adminCorreo() == null ? "" : p.adminCorreo().trim().toLowerCase(Locale.ROOT);
        if (correo.isEmpty() || !correo.contains("@")) {
            throw new IllegalStateException("Bootstrap: falta INCIDESEC_BOOTSTRAP_ADMIN_CORREO valido.");
        }
        try {
            PoliticaPassword.validar(p.adminPassword(), correo);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Bootstrap: INCIDESEC_BOOTSTRAP_ADMIN_PASSWORD no es valida. " + e.getMessage());
        }

        // 1) Organizacion: por UUID, por dominio, o nueva.
        boolean orgCreada = false;
        Organizacion org;
        if (hay(p.orgId())) {
            org = organizaciones.findByIdAndDeletedAtIsNull(UUID.fromString(p.orgId().trim()))
                    .orElseThrow(() -> new IllegalStateException("Bootstrap: la organizacion indicada no existe."));
        } else {
            String dominio = hay(p.orgDominio()) ? p.orgDominio().trim().toLowerCase(Locale.ROOT) : null;
            org = dominio == null ? null : organizaciones.buscarPorDominio(dominio).orElse(null);
            if (org == null) {
                if (!hay(p.orgNombre())) {
                    throw new IllegalStateException("Bootstrap: falta INCIDESEC_BOOTSTRAP_ORG_NOMBRE para crear la organizacion.");
                }
                org = organizaciones.saveAndFlush(new Organizacion(p.orgNombre().trim(), dominio));
                orgCreada = true;
            }
        }
        if (!org.estaVigente()) {
            throw new IllegalStateException("Bootstrap: la organizacion esta inactiva.");
        }
        UUID orgId = org.getId();
        if (orgCreada) {
            auditoria.registrarAtomico(orgId, null, "BOOTSTRAP", "organizacion", orgId, "ORGANIZACION_CREADA");
        }

        // 2) Catalogo global de permisos (solo faltantes).
        Set<String> existentes = new HashSet<>();
        permisos.findAll().forEach(x -> existentes.add(x.getCodigo()));
        Permisos.CATALOGO.forEach((codigo, descripcion) -> {
            if (!existentes.contains(codigo)) permisos.save(new Permiso(codigo, descripcion));
        });
        permisos.flush();

        // 3) Rol ADMIN con todos los permisos.
        Rol admin = roles.buscarPorCodigo(orgId, "admin").orElse(null);
        if (admin == null) {
            admin = roles.saveAndFlush(new Rol(orgId, "ADMIN", "Administrador"));
            auditoria.registrarAtomico(orgId, null, "BOOTSTRAP", "rol", admin.getId(), "ROL_CREADO");
        }
        for (Permiso permiso : permisos.findAll()) {
            roles.asignarPermiso(orgId, admin.getId(), permiso.getId());
        }

        // 4) Usuario administrador: si existe no se toca; solo se asegura su rol.
        Usuario usuario = usuarios.buscarPorCorreo(orgId, correo).orElse(null);
        boolean adminCreado = false;
        if (usuario == null) {
            String nombre = hay(p.adminNombre()) ? p.adminNombre().trim() : "Administrador";
            Usuario nuevoAdmin = new Usuario(orgId, correo, nombre, encoder.encode(p.adminPassword()));
            nuevoAdmin.setPasswordCambiadaAt(java.time.Instant.now());
            usuario = usuarios.saveAndFlush(nuevoAdmin);
            adminCreado = true;
            auditoria.registrarAtomico(orgId, null, "BOOTSTRAP", "usuario", usuario.getId(), "ADMIN_CREADO");
        }
        // Un administrador existente solo recupera el rol si la organizacion se quedo sin ningun admin activo:
        // asi un reinicio con el bootstrap aun encendido no deshace una degradacion deliberada.
        if (adminCreado || usuarios.contarAdminsActivos(orgId, usuario.getId()) == 0) {
            usuarios.asignarRol(orgId, usuario.getId(), admin.getId());
        }

        log.info("Bootstrap completado: organizacion={} (creada={}) admin creado={}", orgId, orgCreada, adminCreado);
        return new Resultado(orgId, usuario.getId(), orgCreada, adminCreado);
    }

    private static boolean hay(String s) {
        return s != null && !s.isBlank();
    }
}
