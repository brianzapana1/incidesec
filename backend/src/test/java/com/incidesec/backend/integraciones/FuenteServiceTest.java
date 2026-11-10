package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.integraciones.servicio.FuenteService;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.CrearFuenteRequest;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

/** Reglas de FuenteService con repositorio y auditoria simulados (prueba unitaria, sin BD). */
class FuenteServiceTest {

    private final FuenteRepositorio repo = mock(FuenteRepositorio.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final FuenteService servicio = new FuenteService(repo, auditoria);
    private final UsuarioAutenticado actor = mock(UsuarioAutenticado.class);
    private final UUID org = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();

    FuenteServiceTest() {
        when(actor.organizacionId()).thenReturn(org);
        when(actor.usuarioId()).thenReturn(UUID.randomUUID());
    }

    private Fila fila(boolean activa, String modo, String endpoint, String ref, Integer intervalo) {
        return new Fila(id, "WAZUH", "w1", "n", modo, endpoint, "{}", ref, activa, intervalo, Instant.now(), Instant.now());
    }

    @Test
    void activarSinReferenciaDa409IncompletaYNoCambiaNiAudita() {
        when(repo.bloquear(org, id)).thenReturn(Optional.of(fila(false, "PULL", null, null, null)));
        ApiException e = assertThrows(ApiException.class, () -> servicio.activar(actor, id));
        assertEquals("FUENTE_INCOMPLETA", e.getCodigo());
        assertEquals(3, e.getMotivos().size());
        verify(repo, never()).fijarActiva(any(), any(), anyBoolean());
        verify(auditoria, never()).registrarAtomico(any(), any(), anyString(), anyString(), any(), anyString());
    }

    @Test
    void activarCompletaAuditaUnaVezYReactivarNoDuplicaAuditoria() {
        Fila inactiva = fila(false, "PULL", "https://x.example", "vault:r", 60);
        when(repo.bloquear(org, id)).thenReturn(Optional.of(inactiva));
        when(repo.porId(org, id)).thenReturn(Optional.of(fila(true, "PULL", "https://x.example", "vault:r", 60)));
        servicio.activar(actor, id);
        verify(repo).fijarActiva(org, id, true);
        verify(auditoria).registrarAtomico(eq(org), any(), eq("FUENTE_ACTIVADA"), eq("fuente_integracion"), eq(id), anyString());
        when(repo.bloquear(org, id)).thenReturn(Optional.of(fila(true, "PULL", "https://x.example", "vault:r", 60)));
        servicio.activar(actor, id); // ya activa: idempotente
        verify(repo).fijarActiva(org, id, true); // sigue siendo una sola llamada
    }

    @Test
    void actualizarUnaFuenteActivaDa409YUnaAjenaDa404() {
        when(repo.bloquear(org, id)).thenReturn(Optional.of(fila(true, "PULL", "https://x.example", "r", 60)));
        var req = new com.incidesec.backend.integraciones.web.dto.FuentesDtos.ActualizarFuenteRequest("n", "PULL", null,
                tools.jackson.databind.json.JsonMapper.builder().build().createObjectNode(), null, 60);
        assertEquals("FUENTE_ACTIVA", assertThrows(ApiException.class, () -> servicio.actualizar(actor, id, req)).getCodigo());
        when(repo.bloquear(org, id)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(ApiException.class, () -> servicio.actualizar(actor, id, req)).getEstado().value());
    }

    @Test
    void crearConClaveDuplicadaDa409YNoAudita() {
        when(repo.insertar(any(), anyString(), anyString(), anyString(), anyString(), any(), anyString(), any(), any()))
                .thenThrow(new DuplicateKeyException("dup"));
        var req = new CrearFuenteRequest("CORREO", "c1", "Correo", "PUSH", null, null, null, null);
        assertEquals("FUENTE_DUPLICADA", assertThrows(ApiException.class, () -> servicio.crear(actor, req)).getCodigo());
        verify(auditoria, never()).registrarAtomico(any(), any(), anyString(), anyString(), any(), anyString());
    }

    @Test
    void validacionFallidaNoLlegaAlRepositorio() {
        var req = new CrearFuenteRequest("CORREO", "c1", "Correo", "PULL", null, null, null, null); // modo invalido para CORREO
        assertEquals("FUENTE_INVALIDA", assertThrows(ApiException.class, () -> servicio.crear(actor, req)).getCodigo());
        verify(repo, never()).insertar(any(), any(), any(), any(), any(), any(), any(), any(), any());
    }
}
