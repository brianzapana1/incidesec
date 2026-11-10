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

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.incidesec.backend.seguridad.entidad.Rol;

/** RF-02 / RNF-01: administracion de usuarios y roles, permisos por recurso y aislamiento entre organizaciones. */
class AdminIT extends IntegracionBase {

    /** Organizacion con un administrador completo y su token. */
    private record Admin(OrgPrueba org, Rol rolAdmin, UsuarioPrueba usuario, String token) {
    }

    private Admin crearAdmin() throws Exception {
        OrgPrueba org = crearOrg();
        Rol rol = crearRol(org, "ADMIN", Permisos.CATALOGO.keySet().toArray(String[]::new));
        UsuarioPrueba u = crearUsuario(org, rol);
        return new Admin(org, rol, u, token(u));
    }

    private static String bearer(String t) {
        return "Bearer " + t;
    }

    private ResultActions json(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String token,
            Object cuerpo) throws Exception {
        return mvc.perform(req.header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(cuerpo)));
    }

    private String crearUsuarioApi(Admin a, String correo, String password, List<UUID> rolIds) throws Exception {
        String r = json(post("/api/admin/usuarios"), a.token(),
                Map.of("correo", correo, "nombre", "Nuevo", "password", password, "rolIds", rolIds))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    @Test
    void endpointsAdminExigenAutenticacion() throws Exception {
        mvc.perform(get("/api/admin/usuarios")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/roles")).andExpect(status().isUnauthorized());
    }

    @Test
    void permisoFaltanteDa403YPermisoPresenteDa200() throws Exception {
        OrgPrueba org = crearOrg();
        Rol soloLeer = crearRol(org, "LECTOR", Permisos.USUARIOS_LEER);
        String token = token(crearUsuario(org, soloLeer));
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(token))).andExpect(status().isOk());
        mvc.perform(get("/api/admin/roles").header("Authorization", bearer(token))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("ACCESO_DENEGADO"));
        json(post("/api/admin/usuarios"), token,
                Map.of("correo", "x@" + org.dominio(), "nombre", "X", "password", "Una-Clave-Larga-1"))
                .andExpect(status().isForbidden());
    }

    @Test
    void usuarioSinRolesNoTienePermisosAdministrativos() throws Exception {
        OrgPrueba org = crearOrg();
        String token = token(crearUsuario(org));
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(token))).andExpect(status().isForbidden());
    }

    @Test
    void dosUsuariosDeLaMismaOrganizacionConPermisosDistintos() throws Exception {
        OrgPrueba org = crearOrg();
        String lector = token(crearUsuario(org, crearRol(org, "LECTOR", Permisos.USUARIOS_LEER)));
        String editor = token(crearUsuario(org, crearRol(org, "EDITOR", Permisos.USUARIOS_LEER, Permisos.ROLES_LEER)));
        mvc.perform(get("/api/admin/roles").header("Authorization", bearer(lector))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/roles").header("Authorization", bearer(editor))).andExpect(status().isOk());
    }

    @Test
    void listadoDeUsuariosSoloMuestraLaPropiaOrganizacion() throws Exception {
        Admin a = crearAdmin();
        Admin b = crearAdmin();
        String cuerpo = mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(a.token())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(cuerpo.contains(a.usuario().correo()));
        assertFalse(cuerpo.contains(b.usuario().correo()));
        assertFalse(cuerpo.toLowerCase().contains("password"));
    }

    @Test
    void crearUsuarioFuncionaYElNuevoPuedeIniciarSesion() throws Exception {
        Admin a = crearAdmin();
        String correo = "nuevo" + aleatorio() + "@" + a.org().dominio();
        String clave = "Pw-" + UUID.randomUUID();
        crearUsuarioApi(a, correo, clave, List.of(a.rolAdmin().getId()));
        login(a.org().dominio(), correo, clave, ipAleatoria()).andExpect(status().isOk());
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'USUARIO_CREADO'", Integer.class,
                a.org().id()));
    }

    @Test
    void crearUsuarioValidaEntradas() throws Exception {
        Admin a = crearAdmin();
        String correo = "v" + aleatorio() + "@" + a.org().dominio();
        // contrasena corta
        json(post("/api/admin/usuarios"), a.token(), Map.of("correo", correo, "nombre", "V", "password", "corta"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("PASSWORD_NO_VALIDA"));
        // correo mal formado
        json(post("/api/admin/usuarios"), a.token(), Map.of("correo", "no-es-correo", "nombre", "V", "password", "Una-Clave-Larga-1"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("VALIDACION_FALLIDA"));
        // la respuesta de validacion no devuelve el valor rechazado
        String r = json(post("/api/admin/usuarios"), a.token(), Map.of("correo", "no-es-correo", "nombre", "V", "password", "Una-Clave-Larga-1"))
                .andReturn().getResponse().getContentAsString();
        assertFalse(r.contains("Una-Clave-Larga-1"));
        // duplicado (sin distinguir mayusculas)
        String clave = "Pw-" + UUID.randomUUID();
        crearUsuarioApi(a, correo, clave, List.of());
        json(post("/api/admin/usuarios"), a.token(), Map.of("correo", correo.toUpperCase(), "nombre", "V", "password", clave))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("CORREO_DUPLICADO"));
    }

    @Test
    void elMismoCorreoPuedeExistirEnOtraOrganizacion() throws Exception {
        Admin a = crearAdmin();
        Admin b = crearAdmin();
        String correo = "comun" + aleatorio() + "@mail.example";
        crearUsuarioApi(a, correo, "Pw-" + UUID.randomUUID(), List.of());
        crearUsuarioApi(b, correo, "Pw-" + UUID.randomUUID(), List.of());
    }

    @Test
    void nadiePuedeTocarUsuariosNiRolesDeOtraOrganizacion() throws Exception {
        Admin a = crearAdmin();
        Admin b = crearAdmin();
        // usuario de B visto desde A -> 404 (no se filtra su existencia)
        json(patch("/api/admin/usuarios/" + b.usuario().id() + "/estado"), a.token(), Map.of("activo", false))
                .andExpect(status().isNotFound());
        json(put("/api/admin/usuarios/" + b.usuario().id() + "/roles"), a.token(), Map.of("rolIds", List.of()))
                .andExpect(status().isNotFound());
        // asignar a un usuario de A un rol de B -> 404
        String propio = crearUsuarioApi(a, "p" + aleatorio() + "@" + a.org().dominio(), "Pw-" + UUID.randomUUID(), List.of());
        json(put("/api/admin/usuarios/" + propio + "/roles"), a.token(), Map.of("rolIds", List.of(b.rolAdmin().getId())))
                .andExpect(status().isNotFound());
        // crear usuario con rol de B -> 404
        json(post("/api/admin/usuarios"), a.token(), Map.of("correo", "q" + aleatorio() + "@x.example", "nombre", "Q",
                "password", "Pw-" + UUID.randomUUID(), "rolIds", List.of(b.rolAdmin().getId())))
                .andExpect(status().isNotFound());
        // el usuario de B sigue activo
        assertEquals(true, jdbc.queryForObject("SELECT activo FROM usuarios WHERE id = ?", Boolean.class, b.usuario().id()));
        // listado de roles solo con los de A
        String roles = mvc.perform(get("/api/admin/roles").header("Authorization", bearer(a.token())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(roles.contains(a.rolAdmin().getId().toString()));
        assertFalse(roles.contains(b.rolAdmin().getId().toString()));
    }

    @Test
    void desactivarUsuarioRevocaSusSesionesYBloqueaNuevosLogins() throws Exception {
        Admin a = crearAdmin();
        String correo = "d" + aleatorio() + "@" + a.org().dominio();
        String clave = "Pw-" + UUID.randomUUID();
        String id = crearUsuarioApi(a, correo, clave, List.of());
        String tokenObjetivo = JSON.readTree(login(a.org().dominio(), correo, clave, ipAleatoria()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asString();
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(tokenObjetivo))).andExpect(status().isOk());

        json(patch("/api/admin/usuarios/" + id + "/estado"), a.token(), Map.of("activo", false))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activo").value(false));

        mvc.perform(get("/api/auth/me").header("Authorization", bearer(tokenObjetivo))).andExpect(status().isUnauthorized());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM sesiones WHERE usuario_id = ?::uuid AND revocada_at IS NULL",
                Integer.class, id));
        login(a.org().dominio(), correo, clave, ipAleatoria()).andExpect(status().isUnauthorized());

        json(patch("/api/admin/usuarios/" + id + "/estado"), a.token(), Map.of("activo", true)).andExpect(status().isOk());
        login(a.org().dominio(), correo, clave, ipAleatoria()).andExpect(status().isOk());
    }

    @Test
    void nadiePuedeDesactivarSuPropiaCuenta() throws Exception {
        Admin a = crearAdmin();
        json(patch("/api/admin/usuarios/" + a.usuario().id() + "/estado"), a.token(), Map.of("activo", false))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("AUTODESACTIVACION"));
    }

    @Test
    void cambiarRolesSurteEfectoInmediatoEnLosPermisos() throws Exception {
        Admin a = crearAdmin();
        Rol lector = crearRol(a.org(), "LECTOR", Permisos.USUARIOS_LEER);
        String correo = "r" + aleatorio() + "@" + a.org().dominio();
        String clave = "Pw-" + UUID.randomUUID();
        String id = crearUsuarioApi(a, correo, clave, List.of());
        jdbc.update("UPDATE usuarios SET cambio_password_obligatorio = false WHERE id = ?", UUID.fromString(id)); // primer cambio ya hecho (M8 se prueba aparte)
        String tokenObjetivo = JSON.readTree(login(a.org().dominio(), correo, clave, ipAleatoria()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asString();
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(tokenObjetivo))).andExpect(status().isForbidden());

        json(put("/api/admin/usuarios/" + id + "/roles"), a.token(), Map.of("rolIds", List.of(lector.getId())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.roles.length()").value(1));
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(tokenObjetivo))).andExpect(status().isOk());

        json(put("/api/admin/usuarios/" + id + "/roles"), a.token(), Map.of("rolIds", List.of())).andExpect(status().isOk());
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(tokenObjetivo))).andExpect(status().isForbidden());
    }

    /** M8: el usuario creado por un administrador debe cambiar la clave en su primer acceso; las cuentas existentes no se alteran. */
    @Test
    void usuarioNuevoQuedaPendienteDeCambioYSoloUsaLaApiTrasCambiarla() throws Exception {
        Admin a = crearAdmin();
        Rol lector = crearRol(a.org(), "LECTOR", Permisos.USUARIOS_LEER);
        String correo = "m8" + aleatorio() + "@" + a.org().dominio();
        String clave = "Pw-" + UUID.randomUUID();
        String id = crearUsuarioApi(a, correo, clave, List.of(lector.getId()));
        assertTrue(jdbc.queryForObject("SELECT cambio_password_obligatorio FROM usuarios WHERE id = ?", Boolean.class, UUID.fromString(id)));
        // El administrador que lo creo NO queda marcado (cuentas existentes intactas)
        assertFalse(jdbc.queryForObject("SELECT cambio_password_obligatorio FROM usuarios WHERE id = ?", Boolean.class, a.usuario().id()));

        String t1 = JSON.readTree(login(a.org().dominio(), correo, clave, ipAleatoria()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asString();
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(t1))).andExpect(status().isOk())
                .andExpect(jsonPath("$.cambioPasswordRequerido").value(true)).andExpect(jsonPath("$.permisos.length()").value(0));
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(t1))).andExpect(status().isForbidden());

        String nueva = "Nueva-" + UUID.randomUUID();
        json(post("/api/auth/password"), t1, Map.of("passwordActual", clave, "passwordNueva", nueva)).andExpect(status().isNoContent());
        assertFalse(jdbc.queryForObject("SELECT cambio_password_obligatorio FROM usuarios WHERE id = ?", Boolean.class, UUID.fromString(id)));
        String t2 = JSON.readTree(login(a.org().dominio(), correo, nueva, ipAleatoria()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asString();
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(t2))).andExpect(status().isOk());
    }

    @Test
    void listarRolesIncluyeSusPermisos() throws Exception {
        Admin a = crearAdmin();
        mvc.perform(get("/api/admin/roles").header("Authorization", bearer(a.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].permisos.length()").value(Permisos.CATALOGO.size()));
    }

    @Test
    void unaOrganizacionDeshabilitadaPierdeLaAdministracion() throws Exception {
        Admin a = crearAdmin();
        jdbc.update("UPDATE organizaciones SET activa = false WHERE id = ?", a.org().id());
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(a.token()))).andExpect(status().isUnauthorized());
    }

    @Test
    void identificadorNoUuidEnLaRutaDa400() throws Exception {
        Admin a = crearAdmin();
        json(patch("/api/admin/usuarios/no-es-uuid/estado"), a.token(), Map.of("activo", true)).andExpect(status().isBadRequest());
    }

    @Test
    void operacionesAdministrativasQuedanAuditadas() throws Exception {
        Admin a = crearAdmin();
        String id = crearUsuarioApi(a, "au" + aleatorio() + "@" + a.org().dominio(), "Pw-" + UUID.randomUUID(), List.of());
        json(patch("/api/admin/usuarios/" + id + "/estado"), a.token(), Map.of("activo", false)).andExpect(status().isOk());
        json(put("/api/admin/usuarios/" + id + "/roles"), a.token(), Map.of("rolIds", List.of(a.rolAdmin().getId())))
                .andExpect(status().isOk());
        List<String> acciones = jdbc.queryForList(
                "SELECT accion FROM eventos_auditoria WHERE organizacion_id = ? AND actor_id = ? ORDER BY creado_at",
                String.class, a.org().id(), a.usuario().id());
        assertTrue(acciones.containsAll(List.of("USUARIO_CREADO", "USUARIO_DESACTIVADO", "ROLES_ASIGNADOS")), acciones.toString());
    }
}
