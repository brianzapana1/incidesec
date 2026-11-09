package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.mfa.MfaService;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin.Cupo;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceTest {

    @Mock OrganizacionRepository organizaciones;
    @Mock UsuarioRepository usuarios;
    @Mock SesionService sesiones;
    @Mock PasswordEncoder encoder;
    @Mock EmisorSesion emisor;
    @Mock AuditoriaService auditoria;
    @Mock LimitadorLogin limitador;
    @Mock PoliticaAutenticacionService politicas;
    @Mock MfaService mfa;

    AuthService servicio;
    Organizacion org;
    Usuario usuario;
    UUID orgId = UUID.randomUUID();
    UUID usuarioId = UUID.randomUUID();

    @BeforeEach
    void preparar() {
        when(encoder.encode(anyString())).thenReturn("hash-ficticio");
        servicio = crear();
        org = new Organizacion("Org", "empresa.example");
        ReflectionTestUtils.setField(org, "id", orgId);
        usuario = new Usuario(orgId, "ana@empresa.example", "Ana", "hash-real");
        ReflectionTestUtils.setField(usuario, "id", usuarioId);
        when(organizaciones.buscarPorDominio("empresa.example")).thenReturn(Optional.of(org));
        when(organizaciones.findByIdAndDeletedAtIsNull(orgId)).thenReturn(Optional.of(org));
        when(usuarios.buscarPorCorreo(orgId, "ana@empresa.example")).thenReturn(Optional.of(usuario));
        when(encoder.matches("clave-ok", "hash-real")).thenReturn(true);
        when(emisor.emitir(any(), any())).thenReturn(new ResultadoLogin(LoginResponse.completo(null, 1800), "tok-opaco", 1800));
    }

    private AuthService crear() {
        return new AuthService(organizaciones, usuarios, sesiones, encoder, emisor, auditoria, limitador, mfa, PropsTest.props(), politicas);
    }

    private LoginRequest req(String correo, String clave) {
        return new LoginRequest("Empresa.Example ", null, correo, clave);
    }

    private ApiException falla(LoginRequest r) {
        return assertThrows(ApiException.class, () -> servicio.login(r, "10.0.0.1"));
    }

    @Test
    void loginCorrectoEmiteLaSesionYReiniciaLosContadores() {
        ResultadoLogin res = servicio.login(req(" ANA@empresa.example ", "clave-ok"), "10.0.0.1");

        assertEquals("tok-opaco", res.token());
        assertNull(res.respuesta().accessToken(), "el cuerpo no lleva el token");
        assertFalse(res.respuesta().mfaRequerido());
        verify(emisor).emitir(org, usuario);
        verify(limitador, times(2)).reiniciar(anyString());
        verify(limitador).liberar(anyString());
    }

    @Test
    void reservaTresCuposAntesDeComprobarLaClave() {
        servicio.login(req("ana@empresa.example", "clave-ok"), "10.0.0.1");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Cupo>> cupos = ArgumentCaptor.forClass(List.class);
        verify(limitador).reservarTodos(cupos.capture());
        assertEquals(3, cupos.getValue().size());
        assertEquals(100, cupos.getValue().get(0).maximo()); // IP + organizacion
        assertEquals(5, cupos.getValue().get(1).maximo());  // cuenta + IP
        assertEquals(30, cupos.getValue().get(2).maximo()); // cuenta global
    }

    @Test
    void dominioYUuidDeLaMismaOrganizacionComparteContadores() {
        servicio.login(new LoginRequest("empresa.example", null, "ana@empresa.example", "clave-ok"), "10.0.0.1");
        servicio.login(new LoginRequest(null, orgId, "ana@empresa.example", "clave-ok"), "10.0.0.1");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Cupo>> cupos = ArgumentCaptor.forClass(List.class);
        verify(limitador, times(2)).reservarTodos(cupos.capture());
        assertEquals(cupos.getAllValues().get(0), cupos.getAllValues().get(1));
    }

    @Test
    void unaIpCompartidaConVeinteFallosDeOtrasCuentasNoImpideEntrarAOtraCuentaConClaveCorrecta() {
        // Limitador REAL con los topes por defecto (5 por cuenta+IP, 100 por IP, 30 por cuenta): 4 cuentas x 5 fallos = 20 desde la misma IP.
        var real = new LimitadorLogin(PropsTest.props());
        AuthService s = new AuthService(organizaciones, usuarios, sesiones, encoder, emisor, auditoria, real, mfa, PropsTest.props(), politicas);
        String ip = "10.9.9.9";
        for (int c = 0; c < 4; c++) {
            String correo = "otro" + c + "@empresa.example";
            when(usuarios.buscarPorCorreo(orgId, correo)).thenReturn(Optional.empty());
            for (int i = 0; i < 5; i++) {
                ApiException e = assertThrows(ApiException.class, () -> s.login(req(correo, "mala"), ip));
                assertEquals(HttpStatus.UNAUTHORIZED, e.getEstado());
            }
            // el tope por cuenta+IP sigue bloqueando a esa cuenta
            assertEquals(HttpStatus.TOO_MANY_REQUESTS, assertThrows(ApiException.class, () -> s.login(req(correo, "mala"), ip)).getEstado());
        }
        ResultadoLogin ok = s.login(req("ana@empresa.example", "clave-ok"), ip);
        assertEquals("tok-opaco", ok.token());
    }

    @Test
    void claveIncorrectaDa401GenericoYAudita() {
        ApiException e = falla(req("ana@empresa.example", "mala"));
        assertEquals(HttpStatus.UNAUTHORIZED, e.getEstado());
        assertEquals("CREDENCIALES_INVALIDAS", e.getCodigo());
        verify(auditoria).registrar(eq(orgId), eq(usuarioId), eq("LOGIN_FALLIDO"), eq("usuario"), eq(usuarioId), eq("CLAVE_INCORRECTA"));
        verify(emisor, never()).emitir(any(), any());
        verify(limitador, never()).reiniciar(anyString());
    }

    @Test
    void usuarioInexistenteHaceIgualLaComparacionBcryptConHashFicticio() {
        ApiException e = falla(req("nadie@empresa.example", "cualquiera"));
        assertEquals("CREDENCIALES_INVALIDAS", e.getCodigo());
        verify(encoder).matches("cualquiera", "hash-ficticio");
        verify(auditoria).registrar(eq(orgId), isNull(), eq("LOGIN_FALLIDO"), eq("usuario"), isNull(), eq("USUARIO_INEXISTENTE"));
    }

    @Test
    void organizacionInexistenteNoTocaAuditoriaEnBdPeroResponde401Igual() {
        when(organizaciones.buscarPorDominio("empresa.example")).thenReturn(Optional.empty());
        ApiException e = falla(req("ana@empresa.example", "clave-ok"));
        assertEquals("CREDENCIALES_INVALIDAS", e.getCodigo());
        assertEquals("Credenciales invalidas.", e.getMessage());
        verify(encoder).matches("clave-ok", "hash-ficticio");
        verifyNoInteractions(auditoria);
        verifyNoInteractions(usuarios);
    }

    @Test
    void usuarioInactivoOEliminadoOrganizacionInactivaDan401() {
        usuario.setActivo(false);
        assertEquals("CREDENCIALES_INVALIDAS", falla(req("ana@empresa.example", "clave-ok")).getCodigo());
        verify(auditoria).registrar(any(), any(), eq("LOGIN_FALLIDO"), anyString(), any(), eq("USUARIO_INACTIVO"));

        usuario.setActivo(true);
        ReflectionTestUtils.setField(usuario, "deletedAt", Instant.now());
        assertEquals("CREDENCIALES_INVALIDAS", falla(req("ana@empresa.example", "clave-ok")).getCodigo());

        ReflectionTestUtils.setField(usuario, "deletedAt", null);
        org.setActiva(false);
        assertEquals("CREDENCIALES_INVALIDAS", falla(req("ana@empresa.example", "clave-ok")).getCodigo());
        verify(auditoria).registrar(any(), any(), eq("LOGIN_FALLIDO"), anyString(), any(), eq("ORG_NO_DISPONIBLE"));
        verify(emisor, never()).emitir(any(), any());
    }

    @Test
    void cupoAgotadoDa429ConRetryAfterSinComprobarLaClave() {
        when(limitador.reservarTodos(anyList())).thenReturn(42L);
        ApiException e = falla(req("ana@empresa.example", "clave-ok"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, e.getEstado());
        assertEquals(42L, e.getReintentarEnSegundos());
        verifyNoInteractions(usuarios, emisor, auditoria);
        verify(encoder, never()).matches(anyString(), anyString());
    }

    @Test
    void passwordDemasiadoLargaParaBcryptSeTrataComoCredencialInvalida() {
        when(encoder.matches(anyString(), eq("hash-real"))).thenThrow(new IllegalArgumentException("72 bytes"));
        assertEquals("CREDENCIALES_INVALIDAS", falla(req("ana@empresa.example", "x".repeat(100))).getCodigo());
    }

    @Test
    void auditoriaDeFallosTieneTopePorOrganizacionYEscribeUnResumen() {
        // Cupo de auditoria agotado: no se escribe la fila individual; se escribe UN resumen por ventana.
        when(limitador.reservar(eq("aud:" + orgId), anyInt())).thenReturn(30L);
        when(limitador.reservar(eq("audres:" + orgId), anyInt())).thenReturn(0L, 30L);

        falla(req("ana@empresa.example", "mala"));
        falla(req("ana@empresa.example", "mala"));

        verify(auditoria, never()).registrar(any(), any(), eq("LOGIN_FALLIDO"), anyString(), any(), anyString());
        verify(auditoria, times(1)).registrar(eq(orgId), isNull(), eq("LOGIN_FALLIDO_LIMITADO"), eq("organizacion"), eq(orgId), anyString());
    }

    @Test
    void conSegundoFactorRequeridoNoSeEmiteTokenYSeDevuelveElDesafio() {
        
        UUID desafio = UUID.randomUUID();
        
        when(mfa.iniciarLogin(org, usuario)).thenReturn(Optional.of(LoginResponse.requiereMfa(desafio, "TOTP")));

        ResultadoLogin res = servicio.login(req("ana@empresa.example", "clave-ok"), "10.0.0.1");
        LoginResponse r = res.respuesta();

        assertNull(res.token(), "antes de verificar el segundo factor no existe token de sesion");
        assertTrue(r.mfaRequerido());
        assertNull(r.accessToken());
        assertEquals(desafio, r.desafioId());
        verify(emisor, never()).emitir(any(), any());
    }

    @Test
    void conClaveIncorrectaNuncaSeIniciaElSegundoFactor() {
        
        
        falla(req("ana@empresa.example", "mala"));
        verify(mfa, never()).iniciarLogin(any(), any());
    }

    @Test
    void logoutRevocaPrimeroYAuditaDespuesSinDependerDeLaAuditoria() {
        var p = new UsuarioAutenticado(usuarioId, orgId, UUID.randomUUID(), "a", "n");
        var orden = inOrder(sesiones, auditoria);
        servicio.logout(p);
        orden.verify(sesiones).revocar(eq(p.sesionId()), eq(orgId), any());
        orden.verify(auditoria).registrar(eq(orgId), eq(usuarioId), eq("LOGOUT"), eq("sesion"), eq(p.sesionId()), isNull());
    }
}
