package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.JsonNode;

/** M4: exigir el cambio de contrasena de otra cuenta. Solo Incidesec_test. */
class ExigirCambioPasswordIT extends IntegracionBase {

    private static final String[] OPERADOR = { Permisos.USUARIOS_EDITAR, Permisos.SEGURIDAD_CONFIGURAR };

    private UsuarioPrueba usuario(OrgPrueba org, String codigoRol, String... permisos) {
        return crearUsuario(org, crearRol(org, codigoRol, permisos));
    }

    private ResultActions exigir(String token, UUID objetivo, String passwordActual) throws Exception {
        var b = post("/api/admin/usuarios/" + objetivo + "/exigir-cambio-password");
        if (token != null) b = b.header("Authorization", "Bearer " + token);
        if (passwordActual != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("passwordActual", passwordActual)));
        return mvc.perform(b);
    }

    private boolean pendiente(UUID usuario) {
        return jdbc.queryForObject("SELECT cambio_password_obligatorio FROM usuarios WHERE id = ?", Boolean.class, usuario);
    }

    private int auditoria(UUID org, String accion) {
        return jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = ?", Integer.class, org, accion);
    }

    @Test
    void operadorAutorizadoExigeElCambioRevocaSesionesYElObjetivoDebeCambiarAntesDeUsarLaApi() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba op = usuario(org, "OPER", Permisos.USUARIOS_EDITAR, Permisos.SEGURIDAD_CONFIGURAR, Permisos.INCIDENTES_LEER); // el techo exige poseer lo del objetivo
        UsuarioPrueba objetivo = usuario(org, "OBJ", Permisos.INCIDENTES_LEER);
        String tokenObjetivo = token(objetivo);
        exigir(token(op), objetivo.id(), op.password()).andExpect(status().isNoContent());
        assertTrue(pendiente(objetivo.id()));
        assertEquals(1, auditoria(org.id(), "CAMBIO_PASSWORD_EXIGIDO"));
        // Sesion anterior revocada
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenObjetivo)).andExpect(status().isUnauthorized());
        // Siguiente acceso: sesion restringida (sin permisos normales) hasta cambiar la contrasena
        String nuevoToken = token(objetivo);
        JsonNode me = JSON.readTree(mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + nuevoToken)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertTrue(me.get("cambioPasswordRequerido").asBoolean());
        assertEquals(0, me.get("permisos").size());
        mvc.perform(get("/api/incidentes").header("Authorization", "Bearer " + nuevoToken)).andExpect(status().isForbidden());
        // Cambia la contrasena por el flujo seguro y recupera el acceso
        mvc.perform(post("/api/auth/password").header("Authorization", "Bearer " + nuevoToken).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("passwordActual", objetivo.password(), "passwordNueva", "Clave-" + UUID.randomUUID()))))
                .andExpect(status().isNoContent());
        assertFalse(pendiente(objetivo.id()));
    }

    @Test
    void exigeAmbosPermisosYToken() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba objetivo = usuario(org, "OBJ");
        UsuarioPrueba soloUsuarios = usuario(org, "U", Permisos.USUARIOS_EDITAR);
        UsuarioPrueba soloSeguridad = usuario(org, "S", Permisos.SEGURIDAD_CONFIGURAR);
        exigir(null, objetivo.id(), "x").andExpect(status().isUnauthorized());
        exigir(token(soloUsuarios), objetivo.id(), soloUsuarios.password()).andExpect(status().isForbidden());
        exigir(token(soloSeguridad), objetivo.id(), soloSeguridad.password()).andExpect(status().isForbidden());
        assertFalse(pendiente(objetivo.id()));
        assertEquals(0, auditoria(org.id(), "CAMBIO_PASSWORD_EXIGIDO"));
    }

    @Test
    void reautenticacionIncorrectaOAusenteNoCambiaNada() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba op = usuario(org, "OPER", OPERADOR);
        UsuarioPrueba objetivo = usuario(org, "OBJ");
        String t = token(op);
        exigir(t, objetivo.id(), "no-es-la-clave-1").andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("REAUTENTICACION_REQUERIDA"));
        exigir(t, objetivo.id(), null).andExpect(status().isBadRequest());
        assertFalse(pendiente(objetivo.id()));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + t)).andExpect(status().isOk()); // 403, no 401: la sesion sigue
    }

    @Test
    void otraOrganizacionDa404() throws Exception {
        UsuarioPrueba op = usuario(crearOrg(), "OPER", OPERADOR);
        UsuarioPrueba ajeno = usuario(crearOrg(), "OBJ");
        exigir(token(op), ajeno.id(), op.password()).andExpect(status().isNotFound());
        assertFalse(pendiente(ajeno.id()));
        exigir(token(op), UUID.randomUUID(), op.password()).andExpect(status().isNotFound());
    }

    @Test
    void noPuedeAplicarseASiMismoNiAAdministradoresNiSuperarElTecho() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba op = usuario(org, "OPER", OPERADOR);
        String t = token(op);
        exigir(t, op.id(), op.password()).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("AUTO_OPERACION"));
        var rolAdmin = crearRol(org, "ADMIN", OPERADOR);
        UsuarioPrueba admin = crearUsuario(org, rolAdmin);
        exigir(t, admin.id(), op.password()).andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ELEVACION_NO_PERMITIDA"));
        UsuarioPrueba conMas = usuario(org, "MAS", Permisos.INCIDENTES_LEER); // permiso que el operador no posee
        exigir(t, conMas.id(), op.password()).andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ELEVACION_NO_PERMITIDA"));
        assertFalse(pendiente(admin.id()));
        assertFalse(pendiente(conMas.id()));
        assertFalse(pendiente(op.id()));
        // Un administrador tampoco puede aplicarla a otro administrador
        UsuarioPrueba opAdmin = crearUsuario(org, rolAdmin);
        exigir(token(opAdmin), admin.id(), opAdmin.password()).andExpect(status().isForbidden());
        assertTrue(auditoria(org.id(), "ESCALADA_DENEGADA") >= 3);
    }
}
