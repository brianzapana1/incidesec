package com.incidesec.backend.seguridad.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.test.util.ReflectionTestUtils;

import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Sesion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService.EstadoPassword;
import com.incidesec.backend.seguridad.servicio.SesionService;
import com.incidesec.backend.seguridad.servicio.TokenService;

class SesionJwtConverterTest {

    static final String TOKEN = "cabecera.cuerpo.firma";

    SesionRepository sesiones = mock(SesionRepository.class);
    UsuarioRepository usuarios = mock(UsuarioRepository.class);
    OrganizacionRepository organizaciones = mock(OrganizacionRepository.class);
    SesionService sesionService = mock(SesionService.class);
    PoliticaAutenticacionService politicas = mock(PoliticaAutenticacionService.class);
    com.incidesec.backend.seguridad.mfa.MfaService mfa = mock(com.incidesec.backend.seguridad.mfa.MfaService.class);
    SesionJwtConverter conv = new SesionJwtConverter(sesiones, usuarios, organizaciones, sesionService, politicas, mfa);

    UUID orgId = UUID.randomUUID(), usuarioId = UUID.randomUUID(), sesionId = UUID.randomUUID();
    Usuario usuario;
    Organizacion org;

    @BeforeEach
    void preparar() {
        usuario = new Usuario(orgId, "ana@x.example", "Ana", "h");
        ReflectionTestUtils.setField(usuario, "id", usuarioId);
        org = new Organizacion("Org", "x.example");
        ReflectionTestUtils.setField(org, "id", orgId);
        activa(Instant.now().plusSeconds(600), null);
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(usuarioId, orgId)).thenReturn(Optional.of(usuario));
        when(organizaciones.findByIdAndDeletedAtIsNull(orgId)).thenReturn(Optional.of(org));
        when(usuarios.permisosDe(orgId, usuarioId)).thenReturn(List.of("USUARIOS_LEER"));
        when(politicas.estadoPassword(any(), any())).thenReturn(new EstadoPassword(false, null));
    }

    private void activa(Instant expira, Instant revocada) {
        Sesion s = new Sesion(sesionId, orgId, usuarioId, TokenService.hash(TOKEN), Instant.now().minusSeconds(5), expira);
        ReflectionTestUtils.setField(s, "revocadaAt", revocada);
        when(sesiones.buscar(sesionId, orgId, usuarioId)).thenReturn(Optional.of(s));
    }

    private Jwt jwt(String token) {
        return Jwt.withTokenValue(token).header("alg", "HS256").subject(usuarioId.toString())
                .claim("org", orgId.toString()).jti(sesionId.toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(600)).build();
    }

    @Test
    void sesionValidaProduceAutenticacionConPermisosDeBd() {
        AbstractAuthenticationToken a = conv.convert(jwt(TOKEN));
        UsuarioAutenticado p = (UsuarioAutenticado) a.getPrincipal();
        assertEquals(orgId, p.organizacionId());
        assertEquals(sesionId, p.sesionId());
        assertTrue(a.getAuthorities().stream().anyMatch(x -> x.getAuthority().equals("PERM_USUARIOS_LEER")));
    }

    @Test
    void rechazaTokenCuyoHashNoCoincideConLaSesion() {
        assertThrows(InvalidBearerTokenException.class, () -> conv.convert(jwt("otro.token.distinto")));
    }

    @Test
    void rechazaSesionRevocada() {
        activa(Instant.now().plusSeconds(600), Instant.now());
        assertThrows(InvalidBearerTokenException.class, () -> conv.convert(jwt(TOKEN)));
    }

    @Test
    void rechazaSesionExpiradaEnBd() {
        activa(Instant.now().minusSeconds(1), null);
        assertThrows(InvalidBearerTokenException.class, () -> conv.convert(jwt(TOKEN)));
    }

    @Test
    void rechazaSesionInexistenteOEnOtraOrganizacion() {
        when(sesiones.buscar(sesionId, orgId, usuarioId)).thenReturn(Optional.empty());
        assertThrows(InvalidBearerTokenException.class, () -> conv.convert(jwt(TOKEN)));
    }

    @Test
    void rechazaUsuarioInactivoEliminadoOOrganizacionInactiva() {
        usuario.setActivo(false);
        assertThrows(InvalidBearerTokenException.class, () -> conv.convert(jwt(TOKEN)));
        usuario.setActivo(true);
        org.setActiva(false);
        assertThrows(InvalidBearerTokenException.class, () -> conv.convert(jwt(TOKEN)));
        org.setActiva(true);
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(usuarioId, orgId)).thenReturn(Optional.empty());
        assertThrows(InvalidBearerTokenException.class, () -> conv.convert(jwt(TOKEN)));
    }

    @Test
    void rechazaClaimsMalformados() {
        Jwt sinOrg = Jwt.withTokenValue(TOKEN).header("alg", "HS256").subject(usuarioId.toString())
                .jti(sesionId.toString()).claim("x", "y").build();
        assertThrows(InvalidBearerTokenException.class, () -> conv.convert(sinOrg));
        Jwt subjectNoUuid = Jwt.withTokenValue(TOKEN).header("alg", "HS256").subject("no-uuid")
                .claim("org", orgId.toString()).jti(sesionId.toString()).build();
        assertThrows(InvalidBearerTokenException.class, () -> conv.convert(subjectNoUuid));
    }
}
