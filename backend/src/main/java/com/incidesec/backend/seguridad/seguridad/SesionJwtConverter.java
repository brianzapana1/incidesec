package com.incidesec.backend.seguridad.seguridad;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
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
 * Corre DESPUES de que Spring validó firma, algoritmo y exp. Aqui se comprueba el estado real en BD:
 * sesion (hash, revocacion, expiracion), usuario y organizacion activos, y se cargan los permisos vigentes.
 */
@Component
public class SesionJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final SesionRepository sesiones;
    private final UsuarioRepository usuarios;
    private final OrganizacionRepository organizaciones;
    private final SesionService sesionService;
    private final PoliticaAutenticacionService politicas;
    private final MfaService mfa;

    /** Autoridad unica de una sesion cuya contrasena esta vencida o debe cambiarse. */
    public static final String CAMBIO_PASSWORD_PENDIENTE = "CAMBIO_PASSWORD_PENDIENTE";

    /** Autoridad unica de una sesion de un usuario que debe inscribir un segundo factor (politica mfaObligatorio). */
    public static final String MFA_INSCRIPCION_PENDIENTE = "MFA_INSCRIPCION_PENDIENTE";

    public SesionJwtConverter(SesionRepository sesiones, UsuarioRepository usuarios, OrganizacionRepository organizaciones,
            SesionService sesionService, PoliticaAutenticacionService politicas, MfaService mfa) {
        this.mfa = mfa;
        this.politicas = politicas;
        this.sesiones = sesiones;
        this.usuarios = usuarios;
        this.organizaciones = organizaciones;
        this.sesionService = sesionService;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UUID sesionId;
        UUID usuarioId;
        UUID orgId;
        try {
            sesionId = UUID.fromString(jwt.getId());
            usuarioId = UUID.fromString(jwt.getSubject());
            orgId = UUID.fromString(jwt.getClaimAsString("org"));
        } catch (RuntimeException e) {
            throw invalido();
        }
        Sesion sesion = sesiones.buscar(sesionId, orgId, usuarioId).orElseThrow(SesionJwtConverter::invalido);
        boolean mismoToken = MessageDigest.isEqual(
                TokenService.hash(jwt.getTokenValue()).getBytes(StandardCharsets.UTF_8),
                sesion.getTokenHash().getBytes(StandardCharsets.UTF_8));
        if (!mismoToken || !sesion.estaActiva(Instant.now())) {
            throw invalido();
        }
        Usuario usuario = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(usuarioId, orgId)
                .filter(Usuario::estaVigente).orElseThrow(SesionJwtConverter::invalido);
        organizaciones.findByIdAndDeletedAtIsNull(orgId).filter(Organizacion::estaVigente)
                .orElseThrow(SesionJwtConverter::invalido);
        // Sesion valida y usada: desliza la ventana de inactividad (sin superar el exp absoluto del JWT).
        sesionService.renovarSiHaceFalta(sesion, orgId, jwt.getExpiresAt(), Instant.now());
        // Se calcula en CADA peticion: un token antiguo no elude el vencimiento ni el cambio obligatorio. Con la clave
        // pendiente solo existe la autoridad restringida (sin PERM_*): todo @PreAuthorize responde 403.
        // MFA obligatorio sin factor usable: autoridad restringida analoga (solo /me, /logout e inscripcion de MFA).
        List<SimpleGrantedAuthority> autoridades = politicas.estadoPassword(usuario, Instant.now()).cambioRequerido()
                ? List.of(new SimpleGrantedAuthority(CAMBIO_PASSWORD_PENDIENTE))
                : mfa.inscripcionRequerida(usuario)
                ? List.of(new SimpleGrantedAuthority(MFA_INSCRIPCION_PENDIENTE))
                : usuarios.permisosDe(orgId, usuarioId).stream().map(p -> new SimpleGrantedAuthority("PERM_" + p)).toList();
        return new SesionAuthentication(
                new UsuarioAutenticado(usuarioId, orgId, sesionId, usuario.getCorreo(), usuario.getNombre()), autoridades);
    }

    private static InvalidBearerTokenException invalido() {
        return new InvalidBearerTokenException("Token invalido");
    }
}
