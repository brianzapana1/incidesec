package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.entidad.Rol;

/** Politica de privilegios: sin escalada, sin acceso horizontal y siempre al menos un administrador activo. */
class PoliticaPrivilegiosIT extends IntegracionBase {

    private record Escenario(OrgPrueba org, Rol rolAdmin, UsuarioPrueba admin, String tokenAdmin,
            UsuarioPrueba gestor, String tokenGestor, UsuarioPrueba victima) {
    }

    /** Admin completo, un "gestor" con permisos administrativos PARCIALES (sin rol ADMIN) y un usuario comun. */
    private Escenario escenario() throws Exception {
        OrgPrueba org = crearOrg();
        Rol rolAdmin = crearRol(org, "ADMIN", Permisos.CATALOGO.keySet().toArray(String[]::new));
        Rol rolGestor = crearRol(org, "GESTOR", Permisos.USUARIOS_LEER, Permisos.USUARIOS_CREAR, Permisos.USUARIOS_EDITAR,
                Permisos.ROLES_LEER, Permisos.ROLES_ASIGNAR);
        UsuarioPrueba admin = crearUsuario(org, rolAdmin);
        UsuarioPrueba gestor = crearUsuario(org, rolGestor);
        UsuarioPrueba victima = crearUsuario(org);
        return new Escenario(org, rolAdmin, admin, token(admin), gestor, token(gestor), victima);
    }

    private static String bearer(String t) {
        return "Bearer " + t;
    }

    private ResultActions enviar(MockHttpServletRequestBuilder req, String token, Object cuerpo) throws Exception {
        return mvc.perform(req.header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(cuerpo)));
    }

    private ResultActions asignar(String token, UUID usuario, UUID... rolIds) throws Exception {
        return enviar(put("/api/admin/usuarios/" + usuario + "/roles"), token, Map.of("rolIds", List.of(rolIds)));
    }

    private ResultActions estado(String token, UUID usuario, boolean activo) throws Exception {
        return enviar(patch("/api/admin/usuarios/" + usuario + "/estado"), token, Map.of("activo", activo));
    }

    private boolean tieneRolAdmin(UUID usuario) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM usuario_roles ur JOIN roles r ON r.id = ur.rol_id
                 WHERE ur.usuario_id = ? AND lower(r.codigo) = 'admin'
                """, Integer.class, usuario) > 0;
    }

    private int adminsActivos(UUID org) {
        return jdbc.queryForObject("""
                SELECT count(DISTINCT u.id) FROM usuarios u
                  JOIN usuario_roles ur ON ur.usuario_id = u.id JOIN roles r ON r.id = ur.rol_id
                 WHERE u.organizacion_id = ? AND u.activo AND lower(r.codigo) = 'admin'
                """, Integer.class, org);
    }

    // ---------- Escalada de privilegios ----------

    @Test
    void gestorConPermisosParcialesNoPuedeAsignarseElRolAdmin() throws Exception {
        Escenario e = escenario();
        asignar(e.tokenGestor(), e.gestor().id(), e.rolAdmin().getId()).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("ELEVACION_NO_PERMITIDA"));
        assertFalse(tieneRolAdmin(e.gestor().id()));
    }

    @Test
    void gestorNoPuedeHacerAdminAOtroUsuario() throws Exception {
        Escenario e = escenario();
        asignar(e.tokenGestor(), e.victima().id(), e.rolAdmin().getId()).andExpect(status().isForbidden());
        assertFalse(tieneRolAdmin(e.victima().id()));
    }

    @Test
    void gestorNoPuedeCrearUnUsuarioConRolAdmin() throws Exception {
        Escenario e = escenario();
        enviar(post("/api/admin/usuarios"), e.tokenGestor(), Map.of("correo", "n" + aleatorio() + "@" + e.org().dominio(),
                "nombre", "N", "password", "Pw-" + UUID.randomUUID(), "rolIds", List.of(e.rolAdmin().getId())))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ELEVACION_NO_PERMITIDA"));
        // Siguen solo admin, gestor y victima: no se creo ningun usuario.
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM usuarios WHERE organizacion_id = ?", Integer.class, e.org().id()));
    }

    @Test
    void gestorNoPuedeModificarSusPropiosRoles() throws Exception {
        Escenario e = escenario();
        Rol lector = crearRol(e.org(), "LECTOR", Permisos.USUARIOS_LEER);
        asignar(e.tokenGestor(), e.gestor().id(), lector.getId()).andExpect(status().isForbidden());
        asignar(e.tokenGestor(), e.gestor().id()).andExpect(status().isForbidden());
    }

    @Test
    void gestorNoPuedeConcederPermisosQueNoPosee() throws Exception {
        Escenario e = escenario();
        Rol conAuditoria = crearRol(e.org(), "AUDITOR", Permisos.USUARIOS_LEER, Permisos.AUDITORIA_LEER);
        asignar(e.tokenGestor(), e.victima().id(), conAuditoria.getId()).andExpect(status().isForbidden());

        Rol lector = crearRol(e.org(), "LECTOR", Permisos.USUARIOS_LEER);
        asignar(e.tokenGestor(), e.victima().id(), lector.getId()).andExpect(status().isOk());
    }

    @Test
    void gestorNoPuedeAlterarNiDesactivarAUnAdministrador() throws Exception {
        Escenario e = escenario();
        asignar(e.tokenGestor(), e.admin().id()).andExpect(status().isForbidden());
        estado(e.tokenGestor(), e.admin().id(), false).andExpect(status().isForbidden());
        assertTrue(tieneRolAdmin(e.admin().id()));
        assertEquals(true, jdbc.queryForObject("SELECT activo FROM usuarios WHERE id = ?", Boolean.class, e.admin().id()));
    }

    @Test
    void gestorNoPuedeReactivarNiDesactivarACuentasConMasPermisosQueEl() throws Exception {
        Escenario e = escenario();
        Rol auditor = crearRol(e.org(), "AUDITOR", Permisos.AUDITORIA_LEER, Permisos.USUARIOS_LEER);
        UsuarioPrueba privilegiado = crearUsuario(e.org(), auditor);
        estado(e.tokenAdmin(), privilegiado.id(), false).andExpect(status().isOk());       // lo desactiva el admin
        estado(e.tokenGestor(), privilegiado.id(), true).andExpect(status().isForbidden()); // el gestor NO lo reactiva
        assertEquals(false, jdbc.queryForObject("SELECT activo FROM usuarios WHERE id = ?", Boolean.class, privilegiado.id()));
        estado(e.tokenAdmin(), privilegiado.id(), true).andExpect(status().isOk());         // el admin si
        estado(e.tokenGestor(), privilegiado.id(), false).andExpect(status().isForbidden());
    }

    @Test
    void soloUnAdministradorActivoPuedeAsignarElRolAdmin() throws Exception {
        Escenario e = escenario();
        asignar(e.tokenAdmin(), e.victima().id(), e.rolAdmin().getId()).andExpect(status().isOk());
        assertTrue(tieneRolAdmin(e.victima().id()));
        // El nuevo admin ya puede, a su vez, administrar.
        String tokenNuevo = token(e.victima());
        enviar(get("/api/admin/usuarios"), tokenNuevo, Map.of()).andExpect(status().isOk());
    }

    @Test
    void unAdminDeOtraOrganizacionNoPuedeUsarNuestroRolAdmin() throws Exception {
        Escenario a = escenario();
        Escenario b = escenario();
        // El admin de B intenta dar a un usuario de B el rol ADMIN de A -> 404 (rol ajeno), nunca se asigna.
        asignar(b.tokenAdmin(), b.victima().id(), a.rolAdmin().getId()).andExpect(status().isNotFound());
        assertFalse(tieneRolAdmin(b.victima().id()));
        // Tampoco puede tocar usuarios de A.
        asignar(b.tokenAdmin(), a.victima().id(), b.rolAdmin().getId()).andExpect(status().isNotFound());
        estado(b.tokenAdmin(), a.admin().id(), false).andExpect(status().isNotFound());
    }

    // ---------- Ultimo administrador ----------

    @Test
    void elUnicoAdministradorNoPuedeQuitarseElRolAdmin() throws Exception {
        Escenario e = escenario();
        asignar(e.tokenAdmin(), e.admin().id()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ULTIMO_ADMIN"));
        assertTrue(tieneRolAdmin(e.admin().id()));
    }

    @Test
    void conDosAdminsUnoPuedeDesactivarAlOtroPeroElQuedaNoPuedeDegradarse() throws Exception {
        Escenario e = escenario();
        asignar(e.tokenAdmin(), e.victima().id(), e.rolAdmin().getId()).andExpect(status().isOk());
        String tokenSegundo = token(e.victima());

        estado(e.tokenAdmin(), e.victima().id(), false).andExpect(status().isOk());
        assertEquals(1, adminsActivos(e.org().id()));
        // El segundo admin quedo inactivo: su sesion ya no sirve.
        enviar(get("/api/admin/usuarios"), tokenSegundo, Map.of()).andExpect(status().isUnauthorized());
        // El que queda no puede degradarse a si mismo.
        asignar(e.tokenAdmin(), e.admin().id()).andExpect(status().isConflict());
        assertEquals(1, adminsActivos(e.org().id()));
    }

    @Test
    void degradarAUnAdminPierdeLosPermisosDeInmediatoSinNuevoLogin() throws Exception {
        Escenario e = escenario();
        asignar(e.tokenAdmin(), e.victima().id(), e.rolAdmin().getId()).andExpect(status().isOk());
        String tokenSegundo = token(e.victima());
        enviar(get("/api/admin/usuarios"), tokenSegundo, Map.of()).andExpect(status().isOk());

        asignar(e.tokenAdmin(), e.victima().id()).andExpect(status().isOk()); // lo degrada (queda otro admin)
        enviar(get("/api/admin/usuarios"), tokenSegundo, Map.of()).andExpect(status().isForbidden());
    }

    @Test
    void dosAdminsQueSeDesactivanALaVezNuncaDejanLaOrganizacionSinAdmin() throws Exception {
        for (int ronda = 0; ronda < 3; ronda++) {
            Escenario e = escenario();
            asignar(e.tokenAdmin(), e.victima().id(), e.rolAdmin().getId()).andExpect(status().isOk());
            String tokenSegundo = token(e.victima());

            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Callable<Integer> a = () -> estado(e.tokenAdmin(), e.victima().id(), false).andReturn().getResponse().getStatus();
                Callable<Integer> b = () -> estado(tokenSegundo, e.admin().id(), false).andReturn().getResponse().getStatus();
                Future<Integer> fa = pool.submit(a);
                Future<Integer> fb = pool.submit(b);
                int codigoA = fa.get();
                int codigoB = fb.get();
                assertFalse(codigoA == 200 && codigoB == 200, "ambos tuvieron exito: " + codigoA + "/" + codigoB);
            } finally {
                pool.shutdownNow();
            }
            assertTrue(adminsActivos(e.org().id()) >= 1, "la organizacion se quedo sin administrador activo");
        }
    }
}
