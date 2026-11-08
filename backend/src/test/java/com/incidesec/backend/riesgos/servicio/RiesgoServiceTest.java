package com.incidesec.backend.riesgos.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.incidesec.backend.riesgos.repositorio.RiesgoRepositorio;
import com.incidesec.backend.riesgos.repositorio.RiesgoRepositorio.ModeloFila;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.CeldaResponse;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.EvaluacionResponse;
import com.incidesec.backend.riesgos.web.dto.RiesgoDtos.EvaluarRequest;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

class RiesgoServiceTest {

    RiesgoRepositorio repo = mock(RiesgoRepositorio.class);
    AuditoriaService auditoria = mock(AuditoriaService.class);
    RiesgoService servicio = new RiesgoService(repo, auditoria);

    UUID org = UUID.randomUUID();
    UUID inc = UUID.randomUUID();
    UUID modeloId = UUID.randomUUID();
    UsuarioAutenticado actor = new UsuarioAutenticado(UUID.randomUUID(), org, UUID.randomUUID(), "a@x.example", "A");

    @BeforeEach
    void preparar() {
        when(repo.modeloVigente(org)).thenReturn(Optional.of(new ModeloFila(modeloId, "M", 1, "d", "{}", "{}", Instant.now())));
        when(repo.incidenteExiste(org, inc)).thenReturn(true);
        when(repo.bloquearIncidente(org, inc)).thenReturn(true);
        // Celdas de FIXTURE: el nivel es un dato cualquiera de la "BD"; el servicio no debe recalcularlo.
        List<CeldaResponse> celdas = new ArrayList<>();
        for (int p = 1; p <= 5; p++) for (int i = 1; i <= 5; i++) celdas.add(new CeldaResponse(p, i, p * i, "CRITICO", 2));
        when(repo.celdas(modeloId)).thenReturn(celdas);
        for (CeldaResponse c : celdas) when(repo.celda(modeloId, c.probabilidad(), c.impacto())).thenReturn(Optional.of(c));
        UUID evId = UUID.randomUUID();
        when(repo.insertar(any(), any(), any(), any(), anyInt(), anyInt(), anyInt(), anyString(), anyString())).thenReturn(evId);
        when(repo.porId(org, evId)).thenReturn(Optional.of(new EvaluacionResponse(evId, inc, modeloId, "M", 1, actor.usuarioId(), 0, 0, 0, "CRITICO", "j", Instant.now())));
    }

    private static int http(ApiException e) {
        return e.getEstado().value();
    }

    @Test
    void usaPuntuacionPxIYElNivelDeLaCeldaDelModelo() {
        servicio.evaluar(actor, inc, new EvaluarRequest(4, 5, "  Justificacion  "));
        verify(repo).insertar(org, inc, modeloId, actor.usuarioId(), 4, 5, 20, "CRITICO", "Justificacion");
        verify(auditoria).registrarAtomico(eq(org), eq(actor.usuarioId()), eq("RIESGO_EVALUADO"), eq("evaluacion_riesgo"), any(),
                eq("NIVEL:CRITICO,P:4,I:5"));
    }

    @Test
    void limitesUnoYCincoSonValidos() {
        servicio.evaluar(actor, inc, new EvaluarRequest(1, 1, "j"));
        servicio.evaluar(actor, inc, new EvaluarRequest(5, 5, "j"));
        verify(repo).insertar(any(), any(), any(), any(), eq(1), eq(1), eq(1), anyString(), anyString());
        verify(repo).insertar(any(), any(), any(), any(), eq(5), eq(5), eq(25), anyString(), anyString());
    }

    @Test
    void incidenteInexistenteOAjenoDa404SinEscribir() {
        ApiException e = assertThrows(ApiException.class, () -> servicio.evaluar(actor, UUID.randomUUID(), new EvaluarRequest(2, 2, "j")));
        assertEquals(404, http(e));
        verify(repo, never()).insertar(any(), any(), any(), any(), anyInt(), anyInt(), anyInt(), anyString(), anyString());
    }

    @Test
    void sinModeloVigenteDa409() {
        when(repo.modeloVigente(org)).thenReturn(Optional.empty());
        ApiException e = assertThrows(ApiException.class, () -> servicio.evaluar(actor, inc, new EvaluarRequest(2, 2, "j")));
        assertEquals(409, http(e));
        assertEquals("MODELO_NO_CONFIGURADO", e.getCodigo());
        assertEquals(409, http(assertThrows(ApiException.class, () -> servicio.matriz(actor))));
    }

    @Test
    void celdaFaltanteDa409ModeloIncompleto() {
        when(repo.celda(modeloId, 3, 3)).thenReturn(Optional.empty());
        ApiException e = assertThrows(ApiException.class, () -> servicio.evaluar(actor, inc, new EvaluarRequest(3, 3, "j")));
        assertEquals("MODELO_INCOMPLETO", e.getCodigo());
    }

    @Test
    void matrizConMenosDe25CeldasDa409() {
        when(repo.celdas(modeloId)).thenReturn(List.of(new CeldaResponse(1, 1, 1, "BAJO", 1)));
        assertEquals("MODELO_INCOMPLETO", assertThrows(ApiException.class, () -> servicio.matriz(actor)).getCodigo());
    }

    @Test
    void masDeUnModeloVigenteDa409Ambiguo() {
        when(repo.contarModelosVigentes(org)).thenReturn(2L);
        assertEquals("MODELO_AMBIGUO", assertThrows(ApiException.class, () -> servicio.matriz(actor)).getCodigo());
    }

    @Test
    void justificacionSoloConControlesDa400SinEscribir() {
        assertEquals(400, http(assertThrows(ApiException.class, () -> servicio.evaluar(actor, inc, new EvaluarRequest(2, 2, "\u0001")))));
        verify(repo, never()).insertar(any(), any(), any(), any(), anyInt(), anyInt(), anyInt(), anyString(), anyString());
    }

    @Test
    void matrizCompletaDevuelve25Celdas() {
        assertEquals(25, servicio.matriz(actor).celdas().size());
    }

    @Test
    void celdaConValorIncoherenteSeRechaza() {
        when(repo.celda(modeloId, 2, 3)).thenReturn(Optional.of(new CeldaResponse(2, 3, 7, "ALTO", 2)));
        assertEquals("MODELO_INCOHERENTE", assertThrows(ApiException.class, () -> servicio.evaluar(actor, inc, new EvaluarRequest(2, 3, "j"))).getCodigo());
    }

    @Test
    void historialYVigenteExigenIncidenteDeLaOrganizacion() {
        UUID otro = UUID.randomUUID();
        assertEquals(404, http(assertThrows(ApiException.class, () -> servicio.historial(actor, otro, 0, 10))));
        assertEquals(404, http(assertThrows(ApiException.class, () -> servicio.vigente(actor, otro))));
    }

    @Test
    void vigenteSinEvaluacionDa404NoEvaluado() {
        when(repo.vigenteDe(org, inc)).thenReturn(Optional.empty());
        assertEquals("NO_EVALUADO", assertThrows(ApiException.class, () -> servicio.vigente(actor, inc)).getCodigo());
    }

    @Test
    void filtroDeNivelYPaginacionInvalidosDan400() {
        assertEquals(400, http(assertThrows(ApiException.class, () -> servicio.porNivel(actor, "EXTREMO", 0, 10))));
        assertEquals(400, http(assertThrows(ApiException.class, () -> servicio.porNivel(actor, null, 0, 10))));
        assertEquals(400, http(assertThrows(ApiException.class, () -> servicio.porNivel(actor, "ALTO", 0, 101))));
        assertEquals(400, http(assertThrows(ApiException.class, () -> servicio.historial(actor, inc, -1, 10))));
    }
}
