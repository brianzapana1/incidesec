package com.incidesec.backend.seguridad.seguridad;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Sesion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.mfa.MfaService;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.servicio.SesionService;
import com.incidesec.backend.seguridad.servicio.TokenService;

/**
 * Convierte un token de sesion opaco en autenticacion comprobando el estado REAL en BD en cada peticion: sesion (hash,
 * revocacion, inactividad, techo absoluto), usuario y organizacion activos, y permisos vigentes. Sin sesion valida devuelve vacio
 * (la peticion queda anonima y el punto de entrada responde 401 NO_AUTENTICADO).
 */
@Component
public class SesionAutenticador {

    /** Autoridad unica de una sesion cuya contrasena esta vencida o debe cambiarse. */
    public static final String CAMBIO_PASSWORD_PENDIENTE = "CAMBIO_PASSWORD_PENDIENTE";

    /** Autoridad unica de una sesion de un usuario que debe inscribir un segundo factor (politica mfaObligatorio). */
    public static final String MFA_INSCRIPCION_PENDIENTE = "MFA_INSCRIPCION_PENDIENTE";

    private final SesionRepository sesiones;
    private final UsuarioRepository usuarios;
    private final OrganizacionRepository organizaciones;
    private final SesionService sesionService;
    private final PoliticaAutenticacionService politicas;
    private final MfaService mfa;

    public SesionAutenticador(SesionRepository sesiones, UsuarioRepository usuarios, OrganizacionRepository organizaciones,
            SesionService sesionService, PoliticaAutenticacionService politicas, MfaService mfa) {
        this.mfa = mfa;
        this.politicas = politicas;
        this.sesiones = sesiones;
        this.usuarios = usuarios;
        this.organizaciones = organizaciones;
        this.sesionService = sesionService;
    }

    public Optional<SesionAuthentication> autenticar(String token) {
        // Forma estricta: un JWT antiguo (con puntos) o cualquier valor ajeno se rechaza sin consultar la BD.
        if (!TokenService.formaValida(token)) return Optional.empty();
        Instant ahora = Instant.now();
        Sesion sesion = sesiones.findByTokenHash(TokenService.hash(token)).orElse(null);
        if (sesion == null) return Optional.empty();
        Instant techo = sesionService.techoAbsoluto(sesion.getCreadaAt());
        if (!sesion.estaActiva(ahora) || !techo.isAfter(ahora)) return Optional.empty();
        var orgId = sesion.getOrganizacionId();
        var usuarioId = sesion.getUsuarioId();
        Usuario usuario = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(usuarioId, orgId).filter(Usuario::estaVigente).orElse(null);
        if (usuario == null) return Optional.empty();
        if (organizaciones.findByIdAndDeletedAtIsNull(orgId).filter(Organizacion::estaVigente).isEmpty()) return Optional.empty();
        // Sesion valida y usada: desliza la ventana de inactividad (sin superar el techo absoluto).
        sesionService.renovarSiHaceFalta(sesion, orgId, techo, ahora);
        // Se calcula en CADA peticion: una cookie valida no elude el vencimiento ni el cambio obligatorio. Con la clave
        // pendiente solo existe la autoridad restringida (sin PERM_*): todo @PreAuthorize responde 403.
        // MFA obligatorio sin factor usable: autoridad restringida analoga (solo /me, /logout e inscripcion de MFA).
        List<SimpleGrantedAuthority> autoridades = politicas.estadoPassword(usuario, ahora).cambioRequerido()
                ? List.of(new SimpleGrantedAuthority(CAMBIO_PASSWORD_PENDIENTE))
                : mfa.inscripcionRequerida(usuario)
                ? List.of(new SimpleGrantedAuthority(MFA_INSCRIPCION_PENDIENTE))
                : usuarios.permisosDe(orgId, usuarioId).stream().map(p -> new SimpleGrantedAuthority("PERM_" + p)).toList();
        return Optional.of(new SesionAuthentication(
                new UsuarioAutenticado(usuarioId, orgId, sesion.getId(), usuario.getCorreo(), usuario.getNombre()), autoridades));
    }
}
