package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.entidad.Sesion;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;

class SesionServiceTest {

    SesionRepository repo = mock(SesionRepository.class);
    // inactividad = 600 s (10 min)
    SesionService servicio = new SesionService(repo, PropsTest.props(480, 15, 100, 600));
    UUID org = UUID.randomUUID();
    Instant ahora = Instant.parse("2026-11-07T12:00:00Z");

    private Sesion sesion(Instant expira) {
        return new Sesion(UUID.randomUUID(), org, UUID.randomUUID(), "h".repeat(64), ahora.minusSeconds(60), expira);
    }

    @Test
    void laExpiracionInicialEsAhoraMasInactividadSinPasarDelTecho() {
        assertEquals(ahora.plusSeconds(600), servicio.expiracionInicial(ahora, ahora.plus(Duration.ofHours(8))));
        assertEquals(ahora.plusSeconds(100), servicio.expiracionInicial(ahora, ahora.plusSeconds(100)));
    }

    @Test
    void noRenuevaSiTodaviaQuedaMasDeLaMitadDeLaVentana() {
        Sesion s = sesion(ahora.plusSeconds(400)); // > 300 s
        servicio.renovarSiHaceFalta(s, org, ahora.plus(Duration.ofHours(8)), ahora);
        verify(repo, never()).extender(any(), any(), any());
    }

    @Test
    void renuevaAAhoraMasInactividadCuandoQuedaMenosDeLaMitad() {
        Sesion s = sesion(ahora.plusSeconds(200));
        servicio.renovarSiHaceFalta(s, org, ahora.plus(Duration.ofHours(8)), ahora);
        verify(repo).extender(s.getId(), org, ahora.plusSeconds(600));
    }

    @Test
    void nuncaSuperaElTechoAbsolutoDeLaSesion() {
        Sesion s = sesion(ahora.plusSeconds(200));
        Instant techo = ahora.plusSeconds(250);
        servicio.renovarSiHaceFalta(s, org, techo, ahora);
        verify(repo).extender(s.getId(), org, techo);
    }

    @Test
    void siYaEstaEnElTechoNoEscribeDeNuevo() {
        Instant techo = ahora.plusSeconds(250);
        Sesion s = sesion(techo);
        servicio.renovarSiHaceFalta(s, org, techo, ahora);
        verify(repo, never()).extender(any(), any(), any());
    }

    @Test
    void rotarCambiaElHashDeLaMismaSesionYDevuelveElTokenNuevoConLaVidaRestante() {
        Sesion s = sesion(ahora.plusSeconds(500));
        when(repo.findById(s.getId())).thenReturn(java.util.Optional.of(s));
        when(repo.rotar(any(), any(), any(), any())).thenReturn(1);
        var t = servicio.rotar(s.getId(), org, ahora).orElseThrow();
        assertTrue(TokenService.formaValida(t.token()));
        verify(repo).rotar(s.getId(), org, s.getTokenHash(), TokenService.hash(t.token()));
        // creada hace 60 s con ttl de 480 min: quedan 480*60-60 s hasta el techo absoluto
        assertEquals(480 * 60 - 60, t.maxAgeSegundos());
    }

    @Test
    void rotarPierdeLaCarreraSiOtraPeticionYaRoto_noDevuelveTokenNuevo() {
        Sesion s = sesion(ahora.plusSeconds(500));
        when(repo.findById(s.getId())).thenReturn(java.util.Optional.of(s));
        when(repo.rotar(any(), any(), any(), any())).thenReturn(0); // el hash anterior ya no era el vigente
        assertTrue(servicio.rotar(s.getId(), org, ahora).isEmpty());
        verify(repo).rotar(eq(s.getId()), eq(org), eq(s.getTokenHash()), any());
    }

    @Test
    void rotarNoHaceNadaConSesionRevocadaOdeOtraOrganizacion() {
        Sesion revocada = sesion(ahora.plusSeconds(500));
        ReflectionTestUtils.setField(revocada, "revocadaAt", ahora);
        when(repo.findById(revocada.getId())).thenReturn(java.util.Optional.of(revocada));
        assertTrue(servicio.rotar(revocada.getId(), org, ahora).isEmpty());
        Sesion ajena = sesion(ahora.plusSeconds(500));
        when(repo.findById(ajena.getId())).thenReturn(java.util.Optional.of(ajena));
        assertTrue(servicio.rotar(ajena.getId(), UUID.randomUUID(), ahora).isEmpty());
        verify(repo, never()).rotar(any(), any(), any(), any());
    }

    @Test
    void limpiarEliminaSoloLoMasViejoQueLaRetencion() {
        when(repo.eliminarVencidasAntesDe(any())).thenReturn(3);
        assertEquals(3, servicio.limpiarVencidas(ahora));
        verify(repo).eliminarVencidasAntesDe(ahora.minus(Duration.ofDays(30)));
    }
}
