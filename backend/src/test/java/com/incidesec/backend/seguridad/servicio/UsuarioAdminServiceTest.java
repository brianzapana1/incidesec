package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.incidesec.backend.seguridad.entidad.Rol;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.RolRepository;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.CrearUsuarioRequest;

class UsuarioAdminServiceTest {

    UsuarioRepository usuarios = mock(UsuarioRepository.class);
    RolRepository roles = mock(RolRepository.class);
    SesionRepository sesiones = mock(SesionRepository.class);
    PasswordEncoder encoder = mock(PasswordEncoder.class);
    AuditoriaService auditoria = mock(AuditoriaService.class);
    OrganizacionRepository organizaciones = mock(OrganizacionRepository.class);
    PoliticaAutenticacionService politicas = mock(PoliticaAutenticacionService.class);
    UsuarioAdminService servicio = new UsuarioAdminService(usuarios, roles, sesiones, organizaciones, encoder, auditoria, politicas,
            mock(com.incidesec.backend.seguridad.mfa.FactorMfaRepositorio.class), mock(com.incidesec.backend.seguridad.mfa.DesafioRepositorio.class));

    UUID orgId = UUID.randomUUID();
    UsuarioAutenticado actor = new UsuarioAutenticado(UUID.randomUUID(), orgId, UUID.randomUUID(), "admin@x.example", "Admin");
    Usuario objetivo;

    @BeforeEach
    void preparar() {
        when(politicas.efectiva(any())).thenAnswer(i -> com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion.porDefecto(i.getArgument(0)));
        objetivo = new Usuario(orgId, "otro@x.example", "Otro", "h");
        ReflectionTestUtils.setField(objetivo, "id", UUID.randomUUID());
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(objetivo.getId(), orgId)).thenReturn(Optional.of(objetivo));
    }

    @Test
    void desactivarRevocaTodasLasSesionesDelUsuarioDeEsaOrganizacion() {
        servicio.cambiarEstado(actor, objetivo.getId(), false);
        verify(sesiones).revocarTodasDe(eq(objetivo.getId()), eq(orgId), any());
        verify(auditoria).registrarAtomico(eq(orgId), eq(actor.usuarioId()), eq("USUARIO_DESACTIVADO"), eq("usuario"),
                eq(objetivo.getId()), anyString());
        assertEquals(false, objetivo.isActivo());
    }

    @Test
    void activarNoRevocaSesiones() {
        objetivo.setActivo(false);
        servicio.cambiarEstado(actor, objetivo.getId(), true);
        verify(sesiones, never()).revocarTodasDe(any(), any(), any());
    }

    @Test
    void usuarioDeOtraOrganizacionEsNoEncontrado() {
        UUID ajeno = UUID.randomUUID();
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(ajeno, orgId)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> servicio.cambiarEstado(actor, ajeno, false)).getEstado());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> servicio.asignarRoles(actor, ajeno, List.of())).getEstado());
    }

    @Test
    void nadieSeDesactivaASiMismo() {
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(actor.usuarioId(), orgId)).thenReturn(Optional.of(objetivo));
        ReflectionTestUtils.setField(objetivo, "id", actor.usuarioId());
        ApiException e = assertThrows(ApiException.class, () -> servicio.cambiarEstado(actor, actor.usuarioId(), false));
        assertEquals(HttpStatus.CONFLICT, e.getEstado());
        verify(sesiones, never()).revocarTodasDe(any(), any(), any());
    }

    @Test
    void asignarRolesDeOtraOrganizacionDa404YNoCambiaNada() {
        UUID rolAjeno = UUID.randomUUID();
        when(roles.findByOrganizacionIdAndIdInAndDeletedAtIsNull(eq(orgId), any())).thenReturn(List.of());
        ApiException e = assertThrows(ApiException.class, () -> servicio.asignarRoles(actor, objetivo.getId(), List.of(rolAjeno)));
        assertEquals(HttpStatus.NOT_FOUND, e.getEstado());
        verify(usuarios, never()).quitarRoles(any(), any());
    }

    @Test
    void asignarRolesReemplazaLosAnteriores() {
        Rol r = new Rol(orgId, "LECTOR", "Lector");
        ReflectionTestUtils.setField(r, "id", UUID.randomUUID());
        when(roles.findByOrganizacionIdAndIdInAndDeletedAtIsNull(eq(orgId), any())).thenReturn(List.of(r));
        servicio.asignarRoles(actor, objetivo.getId(), List.of(r.getId(), r.getId()));
        verify(usuarios).quitarRoles(orgId, objetivo.getId());
        verify(usuarios).asignarRol(orgId, objetivo.getId(), r.getId());
    }

    @Test
    void crearConClaveDebilODuplicadoFallaSinGuardar() {
        var debil = new CrearUsuarioRequest("n@x.example", "N", "corta", null);
        assertEquals("PASSWORD_NO_VALIDA", assertThrows(ApiException.class, () -> servicio.crear(actor, debil)).getCodigo());

        when(usuarios.buscarPorCorreo(orgId, "n@x.example")).thenReturn(Optional.of(objetivo));
        var duplicado = new CrearUsuarioRequest(" N@X.example ", "N", "Una-Clave-Larga-1", null);
        assertEquals("CORREO_DUPLICADO", assertThrows(ApiException.class, () -> servicio.crear(actor, duplicado)).getCodigo());
        verify(usuarios, never()).saveAndFlush(any());
    }

    // ---------- Politica de privilegios ----------

    private Rol rol(String codigo) {
        Rol r = new Rol(orgId, codigo, codigo);
        ReflectionTestUtils.setField(r, "id", UUID.randomUUID());
        return r;
    }

    private void actorEsAdmin() {
        when(usuarios.rolesDe(orgId, actor.usuarioId())).thenReturn(List.of("ADMIN"));
    }

    private void permisosDeRol(Rol r, String... codigos) {
        List<Object[]> filas = new java.util.ArrayList<>();
        for (String c : codigos) filas.add(new Object[] { r.getId(), c });
        when(roles.permisosDeOrganizacion(orgId)).thenReturn(filas);
    }

    private void rolesPedidos(Rol... rs) {
        when(roles.findByOrganizacionIdAndIdInAndDeletedAtIsNull(eq(orgId), any())).thenReturn(List.of(rs));
    }

    private static String codigo(Runnable r) {
        return assertThrows(ApiException.class, r::run).getCodigo();
    }

    @Test
    void noAdminNoPuedeAsignarElRolAdminAOtroNiASiMismo() {
        Rol admin = rol("ADMIN");
        rolesPedidos(admin);
        assertEquals("ELEVACION_NO_PERMITIDA", codigo(() -> servicio.asignarRoles(actor, objetivo.getId(), List.of(admin.getId()))));

        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(actor.usuarioId(), orgId)).thenReturn(Optional.of(objetivo));
        ReflectionTestUtils.setField(objetivo, "id", actor.usuarioId());
        assertEquals("ELEVACION_NO_PERMITIDA", codigo(() -> servicio.asignarRoles(actor, actor.usuarioId(), List.of(admin.getId()))));
        verify(usuarios, never()).asignarRol(any(), any(), any());
    }

    @Test
    void noAdminNoPuedeCrearUnUsuarioAdmin() {
        Rol admin = rol("admin");
        rolesPedidos(admin);
        var req = new CrearUsuarioRequest("n@x.example", "N", "Una-Clave-Larga-1", List.of(admin.getId()));
        assertEquals("ELEVACION_NO_PERMITIDA", codigo(() -> servicio.crear(actor, req)));
        verify(usuarios, never()).saveAndFlush(any());
    }

    @Test
    void noAdminNoPuedeModificarLosRolesNiElEstadoDeUnAdministrador() {
        when(usuarios.rolesDe(orgId, objetivo.getId())).thenReturn(List.of("ADMIN"));
        assertEquals("ELEVACION_NO_PERMITIDA", codigo(() -> servicio.asignarRoles(actor, objetivo.getId(), List.of())));
        assertEquals("ELEVACION_NO_PERMITIDA", codigo(() -> servicio.cambiarEstado(actor, objetivo.getId(), false)));
        assertEquals(true, objetivo.isActivo());
    }

    @Test
    void noAdminNoPuedeConcederPermisosQueNoPosee() {
        Rol potente = rol("GESTOR");
        rolesPedidos(potente);
        permisosDeRol(potente, "USUARIOS_CREAR", "USUARIOS_LEER");
        when(usuarios.permisosDe(orgId, actor.usuarioId())).thenReturn(List.of("USUARIOS_LEER", "ROLES_ASIGNAR"));
        assertEquals("ELEVACION_NO_PERMITIDA", codigo(() -> servicio.asignarRoles(actor, objetivo.getId(), List.of(potente.getId()))));
    }

    @Test
    void noAdminSiPuedeConcederUnSubconjuntoDeSusPermisos() {
        Rol lector = rol("LECTOR");
        rolesPedidos(lector);
        permisosDeRol(lector, "USUARIOS_LEER");
        when(usuarios.permisosDe(orgId, actor.usuarioId())).thenReturn(List.of("USUARIOS_LEER", "ROLES_ASIGNAR"));
        servicio.asignarRoles(actor, objetivo.getId(), List.of(lector.getId()));
        verify(usuarios).asignarRol(orgId, objetivo.getId(), lector.getId());
    }

    @Test
    void unAdminSiPuedeAsignarElRolAdmin() {
        actorEsAdmin();
        Rol admin = rol("ADMIN");
        rolesPedidos(admin);
        servicio.asignarRoles(actor, objetivo.getId(), List.of(admin.getId()));
        verify(usuarios).asignarRol(orgId, objetivo.getId(), admin.getId());
    }

    @Test
    void noSePuedeDesactivarNiQuitarElRolAlUltimoAdministradorActivo() {
        actorEsAdmin();
        when(usuarios.rolesDe(orgId, objetivo.getId())).thenReturn(List.of("ADMIN"));
        when(usuarios.contarAdminsActivos(orgId, objetivo.getId())).thenReturn(0L);

        assertEquals("ULTIMO_ADMIN", codigo(() -> servicio.cambiarEstado(actor, objetivo.getId(), false)));
        assertEquals("ULTIMO_ADMIN", codigo(() -> servicio.asignarRoles(actor, objetivo.getId(), List.of())));
        verify(usuarios, never()).quitarRoles(any(), any());
        verify(sesiones, never()).revocarTodasDe(any(), any(), any());
        assertEquals(true, objetivo.isActivo());
    }

    @Test
    void conOtroAdminActivoSiSePuedeDesactivarAUnAdministrador() {
        actorEsAdmin();
        when(usuarios.rolesDe(orgId, objetivo.getId())).thenReturn(List.of("ADMIN"));
        when(usuarios.contarAdminsActivos(orgId, objetivo.getId())).thenReturn(1L);
        servicio.cambiarEstado(actor, objetivo.getId(), false);
        verify(sesiones).revocarTodasDe(eq(objetivo.getId()), eq(orgId), any());
    }

    @Test
    void unNoAdminNoPuedeDesactivarNiReactivarAQuienTieneMasPermisosQueEl() {
        when(usuarios.permisosDe(orgId, actor.usuarioId())).thenReturn(List.of("USUARIOS_EDITAR"));
        when(usuarios.permisosDe(orgId, objetivo.getId())).thenReturn(List.of("USUARIOS_EDITAR", "ROLES_ASIGNAR"));
        assertEquals("ELEVACION_NO_PERMITIDA", codigo(() -> servicio.cambiarEstado(actor, objetivo.getId(), false)));
        objetivo.setActivo(false);
        assertEquals("ELEVACION_NO_PERMITIDA", codigo(() -> servicio.cambiarEstado(actor, objetivo.getId(), true)));
        assertEquals(false, objetivo.isActivo());
        verify(sesiones, never()).revocarTodasDe(any(), any(), any());
    }

    @Test
    void unNoAdminSiPuedeCambiarElEstadoDeQuienTienePermisosDentroDeLosSuyos() {
        when(usuarios.permisosDe(orgId, actor.usuarioId())).thenReturn(List.of("USUARIOS_EDITAR", "USUARIOS_LEER"));
        when(usuarios.permisosDe(orgId, objetivo.getId())).thenReturn(List.of("USUARIOS_LEER"));
        servicio.cambiarEstado(actor, objetivo.getId(), false);
        assertEquals(false, objetivo.isActivo());
    }

    @Test
    void lasOperacionesQueCambianAdminsBloqueanLaOrganizacion() {
        servicio.cambiarEstado(actor, objetivo.getId(), true);
        servicio.asignarRoles(actor, objetivo.getId(), List.of());
        verify(organizaciones, org.mockito.Mockito.times(2)).bloquear(orgId);
    }
}
