package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.entidad.Sesion;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;

class SesionServiceTest {

    SesionRepository repo = mock(SesionRepository.class);
    // inactividad = 600 s (10 min)
    SesionService servicio = new SesionService(repo, PropsTest.props(null, 480, 15, 100, 600));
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
    void nuncaSuperaElTechoAbsolutoDelJwt() {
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
    void limpiarEliminaSoloLoMasViejoQueLaRetencion() {
        when(repo.eliminarVencidasAntesDe(any())).thenReturn(3);
        assertEquals(3, servicio.limpiarVencidas(ahora));
        verify(repo).eliminarVencidasAntesDe(ahora.minus(Duration.ofDays(30)));
    }
}
