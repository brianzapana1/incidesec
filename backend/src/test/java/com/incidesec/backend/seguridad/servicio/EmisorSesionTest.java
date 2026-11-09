package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Sesion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;

/** Regresion: la ventana de inactividad no se recorta por el truncado a segundos de emitidoAt. */
class EmisorSesionTest {

    @Test
    void laExpiracionInicialSeMideDesdeElInstanteRealYNoDesdeElTruncado() {
        TokenService tokens = mock(TokenService.class);
        SesionRepository repo = mock(SesionRepository.class);
        SesionService sesionService = new SesionService(repo, PropsTest.props(null, 480, 15, 100, 2)); // inactividad = 2 s
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        EmisorSesion emisor = new EmisorSesion(tokens, repo, sesionService, mock(AuditoriaService.class), usuarios);

        Instant truncado = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        when(tokens.emitir(any(), any(), any())).thenReturn(
                new TokenService.TokenEmitido("t.o.k", truncado, truncado.plus(8, ChronoUnit.HOURS)));
        when(tokens.ttlSegundos()).thenReturn(28800L);
        Organizacion org = mock(Organizacion.class);
        Usuario u = mock(Usuario.class);
        when(org.getId()).thenReturn(UUID.randomUUID());
        when(u.getId()).thenReturn(UUID.randomUUID());
        when(u.estaVigente()).thenReturn(true);
        when(u.getPasswordHash()).thenReturn("hash");
        when(usuarios.bloquear(any(), any())).thenReturn(java.util.Optional.of(u)); // misma fila: hash sin cambios

        Instant antes = Instant.now();
        emisor.emitir(org, u);

        ArgumentCaptor<Sesion> guardada = ArgumentCaptor.forClass(Sesion.class);
        verify(repo).save(guardada.capture());
        assertFalse(guardada.getValue().getExpiraAt().isBefore(antes.plusSeconds(2)),
                "expira_at debe ser >= instante real + inactividad (con el truncado seria hasta 1 s menor)");
    }
}
