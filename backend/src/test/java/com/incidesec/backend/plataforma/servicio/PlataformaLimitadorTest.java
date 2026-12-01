package com.incidesec.backend.plataforma.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio;
import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio.Admin;
import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.mfa.MfaCripto;
import com.incidesec.backend.seguridad.mfa.Totp;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * H-PLA-04 y P-BD-9 con el limitador REAL (los repositorios y el cifrado son dobles): el SUPERADMIN legitimo no se bloquea solo,
 * los fallos siguen limitando, y cada fallo deja un evento de auditoria acotado y sin datos sensibles.
 */
class PlataformaLimitadorTest {

    private static final String CORREO = "super@incidesec.test";
    private static final String IP = "10.0.0.1";
    private static final byte[] SECRETO = Totp.nuevoSecreto();

    private PlataformaRepositorio repo;
    private PasswordEncoder encoder;
    private PlataformaService svc;
    private Admin admin;

    @BeforeEach
    void preparar() {
        repo = mock(PlataformaRepositorio.class);
        encoder = mock(PasswordEncoder.class);
        when(encoder.encode(anyString())).thenReturn("hash-ficticio");
        MfaCripto cripto = mock(MfaCripto.class);
        when(cripto.descifrar(any(), any(), any())).thenReturn(SECRETO);
        admin = new Admin(UUID.randomUUID(), CORREO, "Super", "hash", Base64.getEncoder().encodeToString(new byte[] { 1, 2, 3 }), true, "ACTIVO", 0L,
                Instant.now());
        when(repo.adminPorCorreo(CORREO)).thenReturn(Optional.of(admin));
        when(repo.consumirPaso(any(), org.mockito.ArgumentMatchers.anyLong())).thenReturn(true);
        LimitadorLogin limitador = new LimitadorLogin(PropsTest.props(15, 1000));
        svc = new PlataformaService(repo, encoder, cripto, limitador, mock(TransactionTemplate.class), mock(EnvioInvitacion.class),
                "https://demo.incidesec.invalid", Duration.ofHours(72), Duration.ofHours(8));
    }

    private static String codigoValido() {
        return Totp.generar(SECRETO, Totp.paso(Instant.now()));
    }

    @Test
    void masDeCincoInicioDeSesionCorrectosDesdeLaMismaIpNoBloquean() {
        when(encoder.matches(anyString(), eq("hash"))).thenReturn(true);
        for (int i = 0; i < PlataformaService.MAX_INTENTOS + 3; i++) {
            assertNotNull(svc.iniciarSesion(CORREO, "clave-correcta", codigoValido(), IP), "el intento " + (i + 1) + " debio entrar");
        }
    }

    @Test
    void losFallosSiguenLimitandoAunqueHayaHabidoExitos() {
        when(encoder.matches(anyString(), eq("hash"))).thenReturn(false);
        for (int i = 0; i < PlataformaService.MAX_INTENTOS; i++) {
            ApiException e = assertThrows(ApiException.class, () -> svc.iniciarSesion(CORREO, "mala", "000000", IP));
            assertEquals(HttpStatus.UNAUTHORIZED, e.getEstado());
        }
        ApiException bloqueado = assertThrows(ApiException.class, () -> svc.iniciarSesion(CORREO, "mala", "000000", IP));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, bloqueado.getEstado());
        // Un exito desde OTRA IP no reabre la IP bloqueada: el cupo ci es por correo+IP.
        when(encoder.matches(anyString(), eq("hash"))).thenReturn(true);
        assertEquals(HttpStatus.TOO_MANY_REQUESTS,
                assertThrows(ApiException.class, () -> svc.iniciarSesion(CORREO, "clave-correcta", codigoValido(), IP)).getEstado());
        assertNotNull(svc.iniciarSesion(CORREO, "clave-correcta", codigoValido(), "10.0.0.2"));
    }

    @Test
    void unTotpIncorrectoCuentaComoFalloYNoLiberaCupos() {
        when(encoder.matches(anyString(), eq("hash"))).thenReturn(true);
        for (int i = 0; i < PlataformaService.MAX_INTENTOS; i++) {
            assertThrows(ApiException.class, () -> svc.iniciarSesion(CORREO, "clave-correcta", "000000", IP));
        }
        assertEquals(HttpStatus.TOO_MANY_REQUESTS,
                assertThrows(ApiException.class, () -> svc.iniciarSesion(CORREO, "clave-correcta", "000000", IP)).getEstado());
    }

    @Test
    void elFalloSeAuditaSinRevelarSiLaCuentaExisteNiGuardarSecretos() {
        when(encoder.matches(anyString(), eq("hash"))).thenReturn(false);
        when(repo.adminPorCorreo("nadie@incidesec.test")).thenReturn(Optional.empty());
        ApiException existente = assertThrows(ApiException.class, () -> svc.iniciarSesion(CORREO, "SECRETO-123", "654321", IP));
        ApiException inexistente = assertThrows(ApiException.class, () -> svc.iniciarSesion("nadie@incidesec.test", "SECRETO-123", "654321", IP));
        assertEquals(existente.getEstado(), inexistente.getEstado());
        assertEquals(existente.getCodigo(), inexistente.getCodigo());
        assertEquals(existente.getMessage(), inexistente.getMessage());

        ArgumentCaptor<String> detalle = ArgumentCaptor.forClass(String.class);
        verify(repo).evento(eq(admin.id()), eq("SUPERADMIN_LOGIN_FALLIDO"), isNull(), detalle.capture());
        verify(repo).evento(isNull(), eq("SUPERADMIN_LOGIN_FALLIDO"), isNull(), anyString());
        String d = detalle.getValue();
        assertFalse(d.contains("SECRETO-123") || d.contains("654321") || d.contains(CORREO) || d.contains(IP), "el detalle no debe llevar secretos ni datos personales");
    }

    @Test
    void laAuditoriaDeFallosTieneTopeYSeResumeEnUnSoloEvento() {
        when(encoder.matches(anyString(), eq("hash"))).thenReturn(false);
        int intentos = PlataformaService.MAX_AUDITORIA_FALLOS + 15;
        for (int i = 0; i < intentos; i++) {
            final String ip = "172.16." + (i / 250) + "." + (i % 250); // IP distinta: ningun cupo de login se agota
            assertThrows(ApiException.class, () -> svc.iniciarSesion(CORREO, "mala", "000000", ip));
        }
        verify(repo, times(PlataformaService.MAX_AUDITORIA_FALLOS)).evento(any(), eq("SUPERADMIN_LOGIN_FALLIDO"), isNull(), anyString());
        verify(repo, times(1)).evento(isNull(), eq("SUPERADMIN_LOGIN_FALLIDO_LIMITADO"), isNull(), anyString());
    }

    @Test
    void elExitoNoGeneraEventoDeFallo() {
        when(encoder.matches(anyString(), eq("hash"))).thenReturn(true);
        assertNotNull(svc.iniciarSesion(CORREO, "clave-correcta", codigoValido(), IP));
        verify(repo, never()).evento(any(), eq("SUPERADMIN_LOGIN_FALLIDO"), any(), anyString());
        verify(repo, atLeastOnce()).evento(eq(admin.id()), eq("SUPERADMIN_SESION_INICIADA"), isNull(), anyString());
    }
}
