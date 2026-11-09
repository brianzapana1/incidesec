package com.incidesec.backend.seguridad.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Sesion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.mfa.MfaService;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService.EstadoPassword;
import com.incidesec.backend.seguridad.servicio.SesionService;
import com.incidesec.backend.seguridad.servicio.TokenService;

class SesionAutenticadorTest {

    static final String TOKEN = TokenService.generar();

    SesionRepository sesiones = mock(SesionRepository.class);
    UsuarioRepository usuarios = mock(UsuarioRepository.class);
    OrganizacionRepository organizaciones = mock(OrganizacionRepository.class);
    SesionService sesionService = mock(SesionService.class);
    PoliticaAutenticacionService politicas = mock(PoliticaAutenticacionService.class);
    MfaService mfa = mock(MfaService.class);
    SesionAutenticador aut = new SesionAutenticador(sesiones, usuarios, organizaciones, sesionService, politicas, mfa);

    UUID orgId = UUID.randomUUID(), usuarioId = UUID.randomUUID(), sesionId = UUID.randomUUID();
    Usuario usuario;
    Organizacion org;

    @BeforeEach
    void preparar() {
        usuario = new Usuario(orgId, "ana@x.example", "Ana", "h");
        ReflectionTestUtils.setField(usuario, "id", usuarioId);
        org = new Organizacion("Org", "x.example");
        ReflectionTestUtils.setField(org, "id", orgId);
        activa(Instant.now().plusSeconds(600), null, Instant.now().minusSeconds(5));
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(usuarioId, orgId)).thenReturn(Optional.of(usuario));
        when(organizaciones.findByIdAndDeletedAtIsNull(orgId)).thenReturn(Optional.of(org));
        when(usuarios.permisosDe(orgId, usuarioId)).thenReturn(List.of("USUARIOS_LEER"));
        when(politicas.estadoPassword(any(), any())).thenReturn(new EstadoPassword(false, null));
        when(sesionService.techoAbsoluto(any())).thenAnswer(i -> ((Instant) i.getArgument(0)).plusSeconds(8 * 3600));
    }

    private void activa(Instant expira, Instant revocada, Instant creada) {
        Sesion s = new Sesion(sesionId, orgId, usuarioId, TokenService.hash(TOKEN), creada, expira);
        ReflectionTestUtils.setField(s, "revocadaAt", revocada);
        when(sesiones.findByTokenHash(TokenService.hash(TOKEN))).thenReturn(Optional.of(s));
    }

    @Test
    void sesionValidaProduceAutenticacionConPermisosDeBd() {
        SesionAuthentication a = aut.autenticar(TOKEN).orElseThrow();
        UsuarioAutenticado p = (UsuarioAutenticado) a.getPrincipal();
        assertEquals(orgId, p.organizacionId());
        assertEquals(sesionId, p.sesionId());
        assertTrue(a.getAuthorities().stream().anyMatch(x -> x.getAuthority().equals("PERM_USUARIOS_LEER")));
        verify(sesionService).renovarSiHaceFalta(any(), any(), any(), any());
    }

    @Test
    void rechazaUnJwtAntiguoYFormasInvalidasSinConsultarLaBd() {
        for (String malo : new String[] { "cabecera.cuerpo.firma", "", " ", "corto", TOKEN + "x", TOKEN.substring(1) + "=", null }) {
            assertTrue(aut.autenticar(malo).isEmpty(), String.valueOf(malo));
        }
        verify(sesiones, never()).findByTokenHash(any());
    }

    @Test
    void rechazaTokenDesconocido() {
        assertTrue(aut.autenticar(TokenService.generar()).isEmpty());
    }

    @Test
    void rechazaSesionRevocadaExpiradaOSobreElTechoAbsoluto() {
        activa(Instant.now().plusSeconds(600), Instant.now(), Instant.now().minusSeconds(5));
        assertTrue(aut.autenticar(TOKEN).isEmpty());
        activa(Instant.now().minusSeconds(1), null, Instant.now().minusSeconds(5));
        assertTrue(aut.autenticar(TOKEN).isEmpty());
        // creada hace mas que el techo absoluto: aunque expira_at siga vigente, no sirve
        activa(Instant.now().plusSeconds(600), null, Instant.now().minusSeconds(9 * 3600));
        doReturn(Instant.now().minusSeconds(3600)).when(sesionService).techoAbsoluto(any());
        assertTrue(aut.autenticar(TOKEN).isEmpty());
    }

    @Test
    void rechazaUsuarioInactivoEliminadoOOrganizacionInactiva() {
        usuario.setActivo(false);
        assertTrue(aut.autenticar(TOKEN).isEmpty());
        usuario.setActivo(true);
        org.setActiva(false);
        assertTrue(aut.autenticar(TOKEN).isEmpty());
        org.setActiva(true);
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(usuarioId, orgId)).thenReturn(Optional.empty());
        assertTrue(aut.autenticar(TOKEN).isEmpty());
    }

    @Test
    void conLaClavePendienteSoloQuedaLaAutoridadRestringidaAunqueLaCookieSeaValida() {
        when(politicas.estadoPassword(any(), any())).thenReturn(new EstadoPassword(true, null));
        var a = aut.autenticar(TOKEN).orElseThrow();
        assertEquals(List.of(SesionAutenticador.CAMBIO_PASSWORD_PENDIENTE), a.getAuthorities().stream().map(x -> x.getAuthority()).toList());
    }

    @Test
    void conMfaObligatorioSinFactorSoloQuedaLaAutoridadDeInscripcion() {
        when(mfa.inscripcionRequerida(usuario)).thenReturn(true);
        var a = aut.autenticar(TOKEN).orElseThrow();
        assertEquals(List.of(SesionAutenticador.MFA_INSCRIPCION_PENDIENTE), a.getAuthorities().stream().map(x -> x.getAuthority()).toList());
    }
}
