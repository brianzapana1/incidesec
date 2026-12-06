package com.incidesec.backend.incidentes.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import com.incidesec.backend.incidentes.entidad.AccionSeguimiento;
import com.incidesec.backend.incidentes.entidad.Incidente;
import com.incidesec.backend.incidentes.repositorio.AccionSeguimientoRepository;
import com.incidesec.backend.incidentes.repositorio.IncidenteRepository;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.ActualizarIncidenteRequest;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.CrearIncidenteRequest;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.IncidenteResponse;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.RegistrarAccionRequest;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

class IncidenteServiceTest {

    IncidenteRepository incidentes = mock(IncidenteRepository.class);
    AccionSeguimientoRepository acciones = mock(AccionSeguimientoRepository.class);
    UsuarioRepository usuarios = mock(UsuarioRepository.class);
    OrganizacionRepository organizaciones = mock(OrganizacionRepository.class);
    AuditoriaService auditoria = mock(AuditoriaService.class);
    IncidenteService servicio = new IncidenteService(incidentes, acciones, usuarios, organizaciones, auditoria);

    UUID orgId = UUID.randomUUID();
    UsuarioAutenticado actor = new UsuarioAutenticado(UUID.randomUUID(), orgId, UUID.randomUUID(), "a@x.example", "A");
    Incidente inc;

    @BeforeEach
    void preparar() {
        inc = new Incidente(orgId, "INC-000001", "Titulo", "Descripcion", null, null, actor.usuarioId());
        ReflectionTestUtils.setField(inc, "id", UUID.randomUUID());
        when(incidentes.findByIdAndOrganizacionIdAndDeletedAtIsNull(inc.getId(), orgId)).thenReturn(Optional.of(inc));
        when(incidentes.saveAndFlush(any(Incidente.class))).thenAnswer(a -> {
            Incidente i = a.getArgument(0);
            if (i.getId() == null) ReflectionTestUtils.setField(i, "id", UUID.randomUUID());
            return i;
        });
        when(acciones.save(any(AccionSeguimiento.class))).thenAnswer(a -> a.getArgument(0));
    }

    private static int codigo(ApiException e) {
        return e.getEstado().value();
    }

    @Test
    void crearGeneraCodigoCorrelativoEstadoNuevoHistorialYAuditoria() {
        when(incidentes.contarTodos(orgId)).thenReturn(4L);
        IncidenteResponse r = servicio.crear(actor, new CrearIncidenteRequest("  Phishing  ", " Correo sospechoso ", null, null));
        assertEquals("INC-000005", r.codigo());
        assertEquals("NUEVO", r.estado());
        assertEquals("Phishing", r.titulo());
        assertEquals(actor.usuarioId(), r.creadoPor());
        verify(organizaciones).bloquear(orgId);
        ArgumentCaptor<AccionSeguimiento> a = ArgumentCaptor.forClass(AccionSeguimiento.class);
        verify(acciones).save(a.capture());
        assertEquals("CREACION", a.getValue().getAccion());
        assertEquals("NUEVO", a.getValue().getEstadoNuevo());
        verify(auditoria).registrarAtomico(eq(orgId), eq(actor.usuarioId()), eq("INCIDENTE_CREADO"), eq("incidente"), any(), any());
    }

    @Test
    void crearConCategoriaOActivoDeOtraOrganizacionDa404SinGuardar() {
        UUID ajena = UUID.randomUUID();
        when(incidentes.contarCategoria(orgId, ajena)).thenReturn(0L);
        when(incidentes.contarActivo(orgId, ajena)).thenReturn(0L);
        assertEquals(404, codigo(assertThrows(ApiException.class, () -> servicio.crear(actor, new CrearIncidenteRequest("t", "d", ajena, null)))));
        assertEquals(404, codigo(assertThrows(ApiException.class, () -> servicio.crear(actor, new CrearIncidenteRequest("t", "d", null, ajena)))));
        verify(incidentes, never()).saveAndFlush(any());
    }

    @Test
    void incidenteDeOtraOrganizacionOInexistenteEsNoEncontradoEnTodasLasOperaciones() {
        UUID ajeno = UUID.randomUUID();
        when(incidentes.findByIdAndOrganizacionIdAndDeletedAtIsNull(ajeno, orgId)).thenReturn(Optional.empty());
        assertEquals(404, codigo(assertThrows(ApiException.class, () -> servicio.obtener(actor, ajeno))));
        assertEquals(404, codigo(assertThrows(ApiException.class, () -> servicio.actualizar(actor, ajeno, new ActualizarIncidenteRequest("x", null, null, null)))));
        assertEquals(404, codigo(assertThrows(ApiException.class, () -> servicio.cambiarEstado(actor, ajeno, "EN_REVISION", null))));
        assertEquals(404, codigo(assertThrows(ApiException.class, () -> servicio.asignarResponsable(actor, ajeno, UUID.randomUUID()))));
        assertEquals(404, codigo(assertThrows(ApiException.class, () -> servicio.registrarAccion(actor, ajeno, new RegistrarAccionRequest(null, "nota")))));
        assertEquals(404, codigo(assertThrows(ApiException.class, () -> servicio.listarAcciones(actor, ajeno, null, null))));
    }

    @Test
    void actualizarRegistraEnElHistorialSoloLoQueCambio() {
        servicio.actualizar(actor, inc.getId(), new ActualizarIncidenteRequest("Nuevo titulo", "Descripcion", null, null));
        assertEquals("Nuevo titulo", inc.getTitulo());
        ArgumentCaptor<AccionSeguimiento> a = ArgumentCaptor.forClass(AccionSeguimiento.class);
        verify(acciones).save(a.capture());
        assertEquals("ACTUALIZACION", a.getValue().getAccion());
        assertTrue(a.getValue().getDetalle().contains("'Titulo' -> 'Nuevo titulo'"));
        assertFalse(a.getValue().getDetalle().contains("descripcion"));
    }

    @Test
    void actualizarSinCambiosRealesNoEscribeHistorialNiAuditoria() {
        servicio.actualizar(actor, inc.getId(), new ActualizarIncidenteRequest("Titulo", null, null, null));
        verify(acciones, never()).save(any());
        verify(auditoria, never()).registrarAtomico(any(), any(), any(), any(), any(), any());
    }

    @Test
    void actualizarExigeAlMenosUnCampoYNoPermiteVaciarTituloODescripcion() {
        assertEquals(400, codigo(assertThrows(ApiException.class, () -> servicio.actualizar(actor, inc.getId(), new ActualizarIncidenteRequest(null, null, null, null)))));
        assertEquals(400, codigo(assertThrows(ApiException.class, () -> servicio.actualizar(actor, inc.getId(), new ActualizarIncidenteRequest("  ", null, null, null)))));
    }

    @Test
    void cambioDeEstadoValidoActualizaRegistraHistorialConEstadosYAuditoria() {
        servicio.cambiarEstado(actor, inc.getId(), "EN_REVISION", null);
        assertEquals("EN_REVISION", inc.getEstado());
        assertNull(inc.getCerradoAt());
        ArgumentCaptor<AccionSeguimiento> a = ArgumentCaptor.forClass(AccionSeguimiento.class);
        verify(acciones).save(a.capture());
        assertEquals("CAMBIO_ESTADO", a.getValue().getAccion());
        assertEquals("NUEVO", a.getValue().getEstadoAnterior());
        assertEquals("EN_REVISION", a.getValue().getEstadoNuevo());
        verify(auditoria).registrarAtomico(eq(orgId), eq(actor.usuarioId()), eq("INCIDENTE_ESTADO_CAMBIADO"), eq("incidente"),
                eq(inc.getId()), eq("DE:NUEVO,A:EN_REVISION"));
    }

    @Test
    void transicionInvalidaDa409YNoCambiaNada() {
        ApiException e = assertThrows(ApiException.class, () -> servicio.cambiarEstado(actor, inc.getId(), "CERRADO", "x"));
        assertEquals(HttpStatus.CONFLICT, e.getEstado());
        assertEquals("TRANSICION_INVALIDA", e.getCodigo());
        assertEquals("NUEVO", inc.getEstado());
        verify(acciones, never()).save(any());
        assertEquals("ESTADO_INVALIDO", assertThrows(ApiException.class, () -> servicio.cambiarEstado(actor, inc.getId(), "INVENTADO", null)).getCodigo());
    }

    @Test
    void cerrarExigeMotivoYFijaCerradoAtYReabrirLoLimpia() {
        inc.setEstado("EN_TRATAMIENTO");
        assertEquals(400, codigo(assertThrows(ApiException.class, () -> servicio.cambiarEstado(actor, inc.getId(), "CERRADO", " "))));
        servicio.cambiarEstado(actor, inc.getId(), "CERRADO", "Resuelto");
        assertEquals("CERRADO", inc.getEstado());
        assertNotNull(inc.getCerradoAt());
        servicio.cambiarEstado(actor, inc.getId(), "EN_REVISION", "Reabierto");
        assertNull(inc.getCerradoAt());
    }

    @Test
    void unIncidenteCerradoNoSeEditaNiSeReasigna() {
        inc.setEstado("CERRADO");
        assertEquals("INCIDENTE_CERRADO", assertThrows(ApiException.class,
                () -> servicio.actualizar(actor, inc.getId(), new ActualizarIncidenteRequest("x", null, null, null))).getCodigo());
        assertEquals("INCIDENTE_CERRADO", assertThrows(ApiException.class,
                () -> servicio.asignarResponsable(actor, inc.getId(), UUID.randomUUID())).getCodigo());
    }

    private Usuario usuario(UUID id) {
        Usuario u = new Usuario(orgId, "r@x.example", "R", "h");
        ReflectionTestUtils.setField(u, "id", id);
        return u;
    }

    @Test
    void asignarResponsableValidaOrganizacionYAccesoYRegistraHistorial() {
        UUID resp = UUID.randomUUID();
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(resp, orgId)).thenReturn(Optional.of(usuario(resp)));
        when(usuarios.permisosDe(orgId, resp)).thenReturn(List.of(Permisos.INCIDENTES_LEER));
        IncidenteResponse r = servicio.asignarResponsable(actor, inc.getId(), resp);
        assertEquals(resp, r.responsableId());
        ArgumentCaptor<AccionSeguimiento> a = ArgumentCaptor.forClass(AccionSeguimiento.class);
        verify(acciones).save(a.capture());
        assertEquals("ASIGNACION", a.getValue().getAccion());
        verify(auditoria).registrarAtomico(eq(orgId), eq(actor.usuarioId()), eq("INCIDENTE_ASIGNADO"), eq("incidente"), eq(inc.getId()), any());
    }

    @Test
    void responsableDeOtraOrganizacionDa404() {
        UUID ajeno = UUID.randomUUID();
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(ajeno, orgId)).thenReturn(Optional.empty());
        assertEquals(404, codigo(assertThrows(ApiException.class, () -> servicio.asignarResponsable(actor, inc.getId(), ajeno))));
        assertNull(inc.getResponsableId());
    }

    @Test
    void responsableSinPermisoDeLecturaDa409PorqueAsignarNoConcedeAcceso() {
        UUID resp = UUID.randomUUID();
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(resp, orgId)).thenReturn(Optional.of(usuario(resp)));
        when(usuarios.permisosDe(orgId, resp)).thenReturn(List.of());
        ApiException e = assertThrows(ApiException.class, () -> servicio.asignarResponsable(actor, inc.getId(), resp));
        assertEquals("RESPONSABLE_SIN_ACCESO", e.getCodigo());
        assertNull(inc.getResponsableId());
    }

    @Test
    void responsableInactivoDa404() {
        UUID resp = UUID.randomUUID();
        Usuario u = usuario(resp);
        u.setActivo(false);
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(resp, orgId)).thenReturn(Optional.of(u));
        assertEquals(404, codigo(assertThrows(ApiException.class, () -> servicio.asignarResponsable(actor, inc.getId(), resp))));
    }

    @Test
    void registrarAccionUsaSeguimientoPorDefectoYRechazaTiposReservados() {
        var r = servicio.registrarAccion(actor, inc.getId(), new RegistrarAccionRequest(null, " Se aislo el equipo "));
        assertEquals("SEGUIMIENTO", r.accion());
        assertEquals("Se aislo el equipo", r.detalle());
        for (String reservado : List.of("CREACION", "ACTUALIZACION", "CAMBIO_ESTADO", "ASIGNACION")) {
            assertEquals("TIPO_RESERVADO", assertThrows(ApiException.class,
                    () -> servicio.registrarAccion(actor, inc.getId(), new RegistrarAccionRequest(reservado, "x"))).getCodigo());
        }
    }

    @Test
    void listarRechazaEstadoDesconocidoYTamanoExcesivo() {
        assertEquals("FILTRO_INVALIDO", assertThrows(ApiException.class, () -> servicio.listar(actor, "XYZ", null, null, null)).getCodigo());
        assertEquals("FILTRO_INVALIDO", assertThrows(ApiException.class, () -> servicio.listar(actor, null, null, 0, 1000)).getCodigo());
    }
}
