package com.incidesec.backend.agentes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;

import com.incidesec.backend.agentes.repositorio.AgenteRepositorio;
import com.incidesec.backend.agentes.servicio.AgenteService;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.AgenteResponse;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.SolicitarRequest;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.web.ApiException;

/** Reglas del servicio de agentes con repositorio simulado (la tabla agentes_wazuh depende de la migracion V5, aun no aplicada). */
class AgenteServiceTest {

    private final AgenteRepositorio repo = mock(AgenteRepositorio.class);
    private final FuenteRepositorio fuentes = mock(FuenteRepositorio.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final PoliticaAutenticacionService politicas = mock(PoliticaAutenticacionService.class);
    private final AgenteService servicio = new AgenteService(repo, fuentes, auditoria, politicas,
            new com.incidesec.backend.integraciones.servicio.VinculacionWazuh(fuentes, new com.incidesec.backend.integraciones.servicio.AsignacionesWazuh("")));
    private final UsuarioAutenticado actor = mock(UsuarioAutenticado.class);
    private final UUID org = UUID.randomUUID();
    private final UUID usuario = UUID.randomUUID();
    private final UUID fuenteId = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();

    AgenteServiceTest() {
        when(actor.organizacionId()).thenReturn(org);
        when(actor.usuarioId()).thenReturn(usuario);
        when(repo.disponible()).thenReturn(true);
        when(fuentes.porId(org, fuenteId)).thenReturn(java.util.Optional.of(fuente("WAZUH"))); // sin endpoint: sin instancia que asignar
    }

    private Fila fuente(String tipo) {
        return new Fila(fuenteId, tipo, "k", "n", "PULL", null, "{}", null, true, 60, Instant.now(), Instant.now());
    }

    private AgenteResponse agente(String estado, String agenteId) {
        return new AgenteResponse(id, fuenteId, null, agenteId, "equipo", estado, "DESCONOCIDO", usuario, Instant.now(), null, null, null, null, null, null, 0);
    }

    private static String codigo(Runnable r) {
        return assertThrows(ApiException.class, r::run).getCodigo();
    }

    @Test
    void sinLaTablaV5TodaOperacionDa503NuncaUnExitoSimulado() {
        when(repo.disponible()).thenReturn(false);
        ApiException e = assertThrows(ApiException.class, () -> servicio.listar(actor, null, null, null, null));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, e.getEstado());
        assertEquals("AGENTES_NO_DISPONIBLE", e.getCodigo());
        assertEquals("AGENTES_NO_DISPONIBLE", codigo(() -> servicio.solicitar(actor, new SolicitarRequest(fuenteId, "pc", null, null))));
        assertEquals("AGENTES_NO_DISPONIBLE", codigo(() -> servicio.aprobar(actor, id, "x", "001")));
        verify(repo, never()).insertar(any(), any(), any(), any(), any(), any());
        verify(politicas, never()).reautenticar(any(), any(), anyString());
    }

    @Test
    void solicitarExigeFuenteWazuhDeLaOrganizacionYActivoPropio() {
        when(fuentes.porId(org, fuenteId)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(ApiException.class, () -> servicio.solicitar(actor, new SolicitarRequest(fuenteId, "pc", null, null))).getEstado().value());
        when(fuentes.porId(org, fuenteId)).thenReturn(Optional.of(fuente("CORREO")));
        assertEquals("FUENTE_NO_WAZUH", codigo(() -> servicio.solicitar(actor, new SolicitarRequest(fuenteId, "pc", null, null))));
        when(fuentes.porId(org, fuenteId)).thenReturn(Optional.of(fuente("WAZUH")));
        UUID activo = UUID.randomUUID();
        when(repo.existeActivo(org, activo)).thenReturn(false);
        assertEquals(404, assertThrows(ApiException.class, () -> servicio.solicitar(actor, new SolicitarRequest(fuenteId, "pc", null, activo))).getEstado().value());
        verify(repo, never()).insertar(any(), any(), any(), any(), any(), any());
    }

    @Test
    void solicitarRegistraSolicitudPendienteSinIdTecnicoYAudita() {
        when(fuentes.porId(org, fuenteId)).thenReturn(Optional.of(fuente("WAZUH")));
        when(repo.insertar(org, fuenteId, null, null, "pc", usuario)).thenReturn(id);
        when(repo.porId(org, id)).thenReturn(Optional.of(agente("SOLICITADO", null)));
        AgenteResponse r = servicio.solicitar(actor, new SolicitarRequest(fuenteId, " pc ", "  ", null));
        assertEquals("SOLICITADO", r.estadoVinculacion());
        verify(auditoria).registrarDetalle(eq(org), eq(usuario), eq("AGENTE_SOLICITADO"), eq("agente_wazuh"), eq(id), any(Map.class));
    }

    @Test
    void duplicadoVigenteDa409() {
        when(fuentes.porId(org, fuenteId)).thenReturn(Optional.of(fuente("WAZUH")));
        when(repo.insertar(any(), any(), any(), any(), any(), any())).thenThrow(new DuplicateKeyException("dup"));
        assertEquals("AGENTE_DUPLICADO", codigo(() -> servicio.solicitar(actor, new SolicitarRequest(fuenteId, "pc", "001", null))));
        verify(auditoria, never()).registrarDetalle(any(), any(), anyString(), anyString(), any(), any());
    }

    @Test
    void aprobarExigeReautenticacionEstadoPendienteEIdTecnico() {
        doThrow(new ApiException(HttpStatus.FORBIDDEN, "REAUTENTICACION_REQUERIDA", "x")).when(politicas).reautenticar(actor, "mal", "APROBAR_AGENTE_WAZUH");
        assertEquals("REAUTENTICACION_REQUERIDA", codigo(() -> servicio.aprobar(actor, id, "mal", "001")));
        verify(repo, never()).bloquear(any(), any());

        when(repo.bloquear(org, id)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(ApiException.class, () -> servicio.aprobar(actor, id, "ok", "001")).getEstado().value());

        when(repo.bloquear(org, id)).thenReturn(Optional.of(agente("APROBADO", "001")));
        assertEquals("ESTADO_INVALIDO", codigo(() -> servicio.aprobar(actor, id, "ok", "001")));

        when(repo.bloquear(org, id)).thenReturn(Optional.of(agente("SOLICITADO", null)));
        assertEquals("AGENTE_SIN_ID", codigo(() -> servicio.aprobar(actor, id, "ok", null)));
        verify(repo, never()).aprobar(any(), any(), any(), any());
    }

    @Test
    void unSoloAdministradorPuedeSolicitarYAprobarSinDobleControlPeroQuedaAuditadoConResponsable() {
        when(repo.bloquear(org, id)).thenReturn(Optional.of(agente("SOLICITADO", "007"))); // solicitado_por == usuario == aprobador
        when(repo.porId(org, id)).thenReturn(Optional.of(agente("APROBADO", "007")));
        AgenteResponse r = servicio.aprobar(actor, id, "ok", null);
        assertEquals("APROBADO", r.estadoVinculacion());
        verify(repo).aprobar(org, id, "007", usuario);
        verify(auditoria).registrarDetalle(eq(org), eq(usuario), eq("AGENTE_APROBADO"), eq("agente_wazuh"), eq(id), any(Map.class));
    }

    @Test
    void rechazarSoloUnaSolicitudPendienteYRevocarSoloUnaAprobadaConReautenticacion() {
        when(repo.bloquear(org, id)).thenReturn(Optional.of(agente("APROBADO", "001")));
        assertEquals("ESTADO_INVALIDO", codigo(() -> servicio.rechazar(actor, id, "no")));
        when(repo.bloquear(org, id)).thenReturn(Optional.of(agente("SOLICITADO", null)));
        assertEquals("ESTADO_INVALIDO", codigo(() -> servicio.revocar(actor, id, "ok", "baja")));
        verify(repo, never()).revocar(any(), any(), any(), any());

        when(repo.bloquear(org, id)).thenReturn(Optional.of(agente("APROBADO", "001")));
        when(repo.porId(org, id)).thenReturn(Optional.of(agente("REVOCADO", "001")));
        servicio.revocar(actor, id, "ok", " equipo dado de baja ");
        verify(repo).revocar(org, id, usuario, "equipo dado de baja");
        // se reautentica ANTES de mirar el estado: tambien en el intento rechazado por ESTADO_INVALIDO (2 llamadas en total)
        verify(politicas, times(2)).reautenticar(actor, "ok", "REVOCAR_AGENTE_WAZUH");
    }

    @Test
    void unAgenteTerminalNoSeModificaYLaOrganizacionSaleSiempreDeLaSesion() {
        when(repo.bloquear(org, id)).thenReturn(Optional.of(agente("REVOCADO", "001")));
        assertEquals("ESTADO_INVALIDO", codigo(() -> servicio.fijarActivo(actor, id, null)));
        // un agente de otra organizacion no existe para esta sesion (el repositorio filtra por la organizacion del actor)
        UUID otraOrg = UUID.randomUUID();
        when(repo.porId(otraOrg, id)).thenReturn(Optional.of(agente("APROBADO", "001")));
        assertEquals(404, assertThrows(ApiException.class, () -> servicio.obtener(actor, id)).getEstado().value());
        verify(repo, never()).porId(eq(otraOrg), any());
    }

    @Test
    void filtrosInvalidosDan400() {
        assertEquals("FILTRO_INVALIDO", codigo(() -> servicio.listar(actor, "XX", null, null, null)));
        assertEquals("FILTRO_INVALIDO", codigo(() -> servicio.listar(actor, null, null, -1, null)));
        assertEquals("FILTRO_INVALIDO", codigo(() -> servicio.listar(actor, null, null, null, 101)));
    }
}
