package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Sesion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;

/** El emisor guarda solo el hash del token opaco, no lo pone en el cuerpo y mide la inactividad desde el instante real. */
class EmisorSesionTest {

    @Test
    void emiteTokenOpacoGuardaSoloSuHashYNoLoPoneEnElCuerpo() {
        SesionRepository repo = mock(SesionRepository.class);
        SesionService sesionService = new SesionService(repo, PropsTest.props(480, 15, 100, 2)); // inactividad = 2 s
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        EmisorSesion emisor = new EmisorSesion(repo, sesionService, mock(AuditoriaService.class), usuarios);

        Organizacion org = mock(Organizacion.class);
        Usuario u = mock(Usuario.class);
        when(org.getId()).thenReturn(UUID.randomUUID());
        when(u.getId()).thenReturn(UUID.randomUUID());
        when(u.estaVigente()).thenReturn(true);
        when(u.getPasswordHash()).thenReturn("hash");
        when(usuarios.bloquear(any(), any())).thenReturn(java.util.Optional.of(u)); // misma fila: hash sin cambios

        Instant antes = Instant.now();
        ResultadoLogin r = emisor.emitir(org, u);

        assertTrue(TokenService.formaValida(r.token()));
        assertFalse(r.token().contains("."));
        assertNull(r.respuesta().accessToken());
        assertEquals(480 * 60, r.maxAgeSegundos());
        ArgumentCaptor<Sesion> guardada = ArgumentCaptor.forClass(Sesion.class);
        verify(repo).save(guardada.capture());
        assertEquals(TokenService.hash(r.token()), guardada.getValue().getTokenHash());
        assertFalse(guardada.getValue().getTokenHash().equals(r.token()));
        assertFalse(guardada.getValue().getExpiraAt().isBefore(antes.plusSeconds(2)),
                "expira_at debe ser >= instante real + inactividad");
    }
}
