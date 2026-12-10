package com.incidesec.backend.riesgos.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import com.incidesec.backend.integraciones.servicio.CifradoCredenciales;
import com.incidesec.backend.plataforma.web.PlataformaSesionFilter;
import com.incidesec.backend.riesgos.repositorio.PerfilOrganizacionalRepositorio;
import com.incidesec.backend.riesgos.repositorio.PerfilOrganizacionalRepositorio.Meta;
import com.incidesec.backend.riesgos.web.PerfilOrganizacionalController;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

/** Logica del cuestionario organizacional sin base de datos: precondicion, clave de cifrado y quien puede llegar a las respuestas. */
class PerfilOrganizacionalServiceTest {

    private final PerfilOrganizacionalRepositorio repo = mock(PerfilOrganizacionalRepositorio.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final UUID org = UUID.randomUUID();

    {
        when(usuarios.rolesDe(any(), any())).thenReturn(java.util.List.of("ADMIN"));
    }

    private PerfilOrganizacionalService servicio(boolean exigir, CifradoCredenciales cifrado) {
        return new PerfilOrganizacionalService(repo, new PerfilRiesgoService(), cifrado, auditoria, usuarios, exigir);
    }

    private static Meta vigente(UUID org) {
        return new Meta(UUID.randomUUID(), org, 1, "banco", "FINALIZADO", "c", Instant.now(), UUID.randomUUID(), "v", true, Instant.now(), UUID.randomUUID(), Instant.now(), UUID.randomUUID(),
                Instant.now(), UUID.randomUUID(), null);
    }

    @Test
    void sinTablaNoSeOmiteElRequisitoEnSilencio_sinoQueSeRechazaConUnErrorDeDisponibilidad() {
        when(repo.existeTabla()).thenReturn(false);
        var e = assertThrows(com.incidesec.backend.seguridad.web.ApiException.class, () -> servicio(true, new CifradoCredenciales("", "")).exigirFinalizado(org)); // S113: ya no se omite
        assertEquals("PERFIL_ORGANIZACIONAL_NO_DISPONIBLE", e.getCodigo());
        assertEquals(false, servicio(true, new CifradoCredenciales("", "")).estado(actor()).disponible());
        verify(repo, never()).vigente(any());
    }

    @Test
    void conLaExigenciaApagadaExplicitamenteNoSeBloquea() {
        servicio(false, new CifradoCredenciales("", "")).exigirFinalizado(org); // solo por configuracion expresa (incidesec.riesgos.perfil-organizacional.exigir=false)
        verify(repo, never()).vigente(any());
    }

    @Test
    void conTablaSinPerfilFinalizadoSeBloquea_yConPerfilVigenteNo() {
        when(repo.existeTabla()).thenReturn(true);
        when(repo.vigente(org)).thenReturn(Optional.empty());
        ApiException e = assertThrows(ApiException.class, () -> servicio(true, new CifradoCredenciales("", "")).exigirFinalizado(org));
        assertEquals("PERFIL_ORGANIZACIONAL_REQUERIDO", e.getCodigo());
        assertTrue(e.getMessage().contains("Complete el cuestionario organizacional"));
        when(repo.vigente(org)).thenReturn(Optional.of(vigente(org)));
        servicio(true, new CifradoCredenciales("", "")).exigirFinalizado(org); // no lanza
        servicio(false, new CifradoCredenciales("", "")).exigirFinalizado(UUID.randomUUID()); // apagado expresamente: no consulta
    }

    @Test
    void sinClaveDeCifradoNoSeIniciaNiSeGuardaNada() {
        when(repo.existeTabla()).thenReturn(true);
        var s = servicio(true, new CifradoCredenciales("", ""));
        ApiException e = assertThrows(ApiException.class, () -> s.iniciar(actor(), true, PerfilOrganizacionalService.VERSION_CONSENTIMIENTO));
        assertEquals("CIFRADO_NO_DISPONIBLE", e.getCodigo());
        verify(repo, never()).crearBorrador(any(), anyInt(), any(), any(), any());
        assertThrows(ApiException.class, () -> s.guardarBorrador(actor(), new com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest(java.util.Map.of())));
        verify(repo, never()).guardarBorrador(any(), any(), any(), any(), any(), any());
    }

    @Test
    void soloElAdministradorDeLaOrganizacionLlegaALasRespuestas_nadaDeLaPlataforma() {
        Set<String> sensibles = Set.of("iniciar", "borrador", "guardar", "finalizar", "vigente", "historial");
        int vistos = 0;
        for (Method m : PerfilOrganizacionalController.class.getDeclaredMethods()) {
            PreAuthorize p = m.getAnnotation(PreAuthorize.class);
            if (p == null) continue;
            vistos++;
            assertFalse(p.value().contains(PlataformaSesionFilter.AUTORIDAD), m.getName() + " no puede abrirse a la plataforma");
            if (sensibles.contains(m.getName())) {
                assertEquals("hasAuthority('PERM_ORGANIZACION_CONFIGURAR')", p.value(), m.getName() + " exige solo el permiso administrativo de la organizacion");
            } else {
                assertEquals("estado", m.getName());
                assertTrue(p.value().contains("PERM_RIESGOS_LEER") && p.value().contains("PERM_ORGANIZACION_CONFIGURAR"));
            }
        }
        assertEquals(7, vistos); // estado, iniciar, borrador x2 (GET y PUT), finalizar, vigente, historial: ningun endpoint sin autorizacion
        // el catalogo de permisos de organizacion no contiene ninguna autoridad de plataforma: un SUPERADMIN no puede cumplirlo
        assertFalse(Permisos.CATALOGO.containsKey(PlataformaSesionFilter.AUTORIDAD));
        assertTrue(Permisos.CATALOGO.containsKey(Permisos.ORGANIZACION_CONFIGURAR));
    }

    @Test
    void unRolPersonalizadoConElPermisoPeroSinRolAdminNoLlegaALasRespuestas() {
        when(repo.existeTabla()).thenReturn(true);
        when(usuarios.rolesDe(any(), any())).thenReturn(java.util.List.of("CONFIGURADOR_x"));
        var s = servicio(true, new CifradoCredenciales("", ""));
        for (var llamada : java.util.List.<Runnable>of(() -> s.leerVigente(actor()), () -> s.leerBorrador(actor()), () -> s.historial(actor()),
                () -> s.iniciar(actor(), true, PerfilOrganizacionalService.VERSION_CONSENTIMIENTO),
                () -> s.guardarBorrador(actor(), new com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest(java.util.Map.of())),
                () -> s.finalizar(actor(), new com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest(java.util.Map.of())))) {
            assertEquals("SOLO_ADMINISTRADOR", assertThrows(ApiException.class, llamada::run).getCodigo());
        }
        verify(repo, never()).contenido(any(), any());
        verify(repo, never()).crearBorrador(any(), anyInt(), any(), any(), any());
    }

    private UsuarioAutenticado actor() {
        UsuarioAutenticado a = mock(UsuarioAutenticado.class);
        when(a.organizacionId()).thenReturn(org);
        when(a.usuarioId()).thenReturn(UUID.randomUUID());
        return a;
    }
}
