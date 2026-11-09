package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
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
import org.springframework.test.util.ReflectionTestUtils;

import com.incidesec.backend.seguridad.entidad.Permiso;
import com.incidesec.backend.seguridad.entidad.Rol;
import com.incidesec.backend.seguridad.repositorio.PermisoRepository;
import com.incidesec.backend.seguridad.repositorio.RolRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.CrearRolRequest;

class RolAdminServiceTest {

    RolRepository roles = mock(RolRepository.class);
    PermisoRepository permisos = mock(PermisoRepository.class);
    UsuarioRepository usuarios = mock(UsuarioRepository.class);
    AuditoriaService auditoria = mock(AuditoriaService.class);
    RolAdminService servicio = new RolAdminService(roles, permisos, usuarios, auditoria);

    UUID orgId = UUID.randomUUID();
    UsuarioAutenticado actor = new UsuarioAutenticado(UUID.randomUUID(), orgId, UUID.randomUUID(), "a@x.example", "A");
    Permiso leer, crear;

    @BeforeEach
    void preparar() {
        leer = new Permiso("USUARIOS_LEER", "d");
        crear = new Permiso("USUARIOS_CREAR", "d");
        ReflectionTestUtils.setField(leer, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(crear, "id", UUID.randomUUID());
        when(permisos.findByCodigoIn(anyCollection())).thenAnswer(inv -> {
            java.util.Collection<String> pedidos = inv.getArgument(0);
            return List.of(leer, crear).stream().filter(p -> pedidos.contains(p.getCodigo())).toList();
        });
        when(usuarios.permisosDe(orgId, actor.usuarioId())).thenReturn(List.of("USUARIOS_LEER", "ROLES_GESTIONAR"));
        when(roles.saveAndFlush(any(Rol.class))).thenAnswer(inv -> {
            Rol r = inv.getArgument(0);
            ReflectionTestUtils.setField(r, "id", UUID.randomUUID());
            return r;
        });
    }

    private Rol rol(String codigo) {
        Rol r = new Rol(orgId, codigo, codigo);
        ReflectionTestUtils.setField(r, "id", UUID.randomUUID());
        when(roles.findByIdAndOrganizacionIdAndDeletedAtIsNull(r.getId(), orgId)).thenReturn(Optional.of(r));
        return r;
    }

    private static String codigo(Runnable r) {
        return assertThrows(ApiException.class, r::run).getCodigo();
    }

    @Test
    void creaUnRolConPermisosDentroDelTecho() {
        var r = servicio.crear(actor, new CrearRolRequest("lector", "Lector", List.of("USUARIOS_LEER")));
        assertEquals("LECTOR", r.codigo());
        assertEquals(List.of("USUARIOS_LEER"), r.permisos());
        verify(roles).asignarPermiso(orgId, r.id(), leer.getId());
        verify(auditoria).registrarCambio(eq(orgId), eq(actor.usuarioId()), eq("ROL_CREADO"), eq("rol"), eq(r.id()), anyString(), anyCollection(), anyCollection());
    }

    @Test
    void noPuedeCrearUnRolConPermisosQueNoPosee() {
        assertEquals("ELEVACION_NO_PERMITIDA", codigo(() -> servicio.crear(actor, new CrearRolRequest("potente", "P", List.of("USUARIOS_CREAR")))));
        verify(roles, never()).saveAndFlush(any());
    }

    @Test
    void elCodigoAdminEstaReservadoSinImportarMayusculas() {
        assertEquals("ROL_PROTEGIDO", codigo(() -> servicio.crear(actor, new CrearRolRequest("Admin", "x", List.of()))));
        assertEquals("ROL_PROTEGIDO", codigo(() -> servicio.crear(actor, new CrearRolRequest("ADMIN", "x", List.of()))));
    }

    @Test
    void rechazaCodigoDuplicadoYPermisoDesconocido() {
        Rol existente = rol("LECTOR");
        when(roles.buscarPorCodigo(orgId, "lector")).thenReturn(Optional.of(existente));
        assertEquals("ROL_DUPLICADO", codigo(() -> servicio.crear(actor, new CrearRolRequest("lector", "x", List.of()))));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class,
                () -> servicio.crear(actor, new CrearRolRequest("otro", "x", List.of("NO_EXISTE")))).getEstado());
    }

    @Test
    void elRolAdminNoSePuedeRenombrarNiCambiarSusPermisos() {
        Rol admin = rol("ADMIN");
        assertEquals("ROL_PROTEGIDO", codigo(() -> servicio.renombrar(actor, admin.getId(), "Otro")));
        assertEquals("ROL_PROTEGIDO", codigo(() -> servicio.reemplazarPermisos(actor, admin.getId(), List.of())));
        verify(roles, never()).quitarPermisos(any(), any());
    }

    @Test
    void unRolDeOtraOrganizacionEsNoEncontrado() {
        UUID ajeno = UUID.randomUUID();
        when(roles.findByIdAndOrganizacionIdAndDeletedAtIsNull(ajeno, orgId)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> servicio.obtener(actor, ajeno)).getEstado());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> servicio.renombrar(actor, ajeno, "x")).getEstado());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> servicio.reemplazarPermisos(actor, ajeno, List.of())).getEstado());
    }

    @Test
    void reemplazarPermisosExigeQueLosActualesTambienEstenDentroDelTecho() {
        Rol potente = rol("POTENTE");
        when(roles.permisosDeRol(orgId, potente.getId())).thenReturn(List.of("USUARIOS_CREAR")); // el actor no lo tiene
        assertEquals("ELEVACION_NO_PERMITIDA", codigo(() -> servicio.reemplazarPermisos(actor, potente.getId(), List.of("USUARIOS_LEER"))));
        verify(roles, never()).quitarPermisos(any(), any());
    }

    @Test
    void reemplazarPermisosDentroDelTechoSustituyeElConjunto() {
        Rol lector = rol("LECTOR");
        when(roles.permisosDeRol(orgId, lector.getId())).thenReturn(List.of());
        var r = servicio.reemplazarPermisos(actor, lector.getId(), List.of("USUARIOS_LEER"));
        verify(roles).quitarPermisos(orgId, lector.getId());
        verify(roles).asignarPermiso(orgId, lector.getId(), leer.getId());
        assertEquals(List.of("USUARIOS_LEER"), r.permisos());
    }
}
