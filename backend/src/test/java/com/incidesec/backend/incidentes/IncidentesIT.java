package com.incidesec.backend.incidentes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

import tools.jackson.databind.JsonNode;

/** Modulo de incidentes: aislamiento por organizacion, permisos por operacion, estados e historial. Solo Incidesec_test. */
class IncidentesIT extends IntegracionBase {

    private static final String[] TODOS = { Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR, Permisos.INCIDENTES_EDITAR,
            Permisos.INCIDENTES_CAMBIAR_ESTADO, Permisos.INCIDENTES_ASIGNAR, Permisos.INCIDENTES_SEGUIMIENTO };

    private record Gestor(OrgPrueba org, UsuarioPrueba usuario, String token) {
    }

    private Gestor gestor(OrgPrueba org, String... permisos) throws Exception {
        Rol rol = crearRol(org, "GESTOR", permisos);
        UsuarioPrueba u = crearUsuario(org, rol);
        return new Gestor(org, u, token(u));
    }

    private Gestor gestorCompleto() throws Exception {
        return gestor(crearOrg(), TODOS);
    }

    private ResultActions enviar(MockHttpServletRequestBuilder req, String token, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder b = req.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private String crearIncidente(Gestor g) throws Exception {
        String r = enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "Phishing " + aleatorio(), "descripcion", "Correo sospechoso"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    private void estado(Gestor g, String id, String estado, String detalle) throws Exception {
        enviar(patch("/api/incidentes/" + id + "/estado"), g.token(), Map.of("estado", estado, "detalle", detalle))
                .andExpect(status().isOk());
    }

    @Test
    void sinTokenDa401() throws Exception {
        mvc.perform(get("/api/incidentes")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/incidentes")).andExpect(status().isUnauthorized());
    }

    @Test
    void registrarIncidenteDevuelveCodigoEstadoNuevoYGeneraHistorialYAuditoria() throws Exception {
        Gestor g = gestorCompleto();
        String r = enviar(post("/api/incidentes"), g.token(),
                Map.of("titulo", "  Ransomware en servidor  ", "descripcion", "Archivos cifrados")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("NUEVO")).andExpect(jsonPath("$.titulo").value("Ransomware en servidor"))
                .andExpect(jsonPath("$.creadoPor").value(g.usuario().id().toString())).andReturn().getResponse().getContentAsString();
        JsonNode n = JSON.readTree(r);
        assertTrue(n.get("codigo").asString().matches("INC-\\d{6}"));
        UUID id = UUID.fromString(n.get("id").asString());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM acciones_seguimiento WHERE incidente_id = ? AND accion = 'CREACION'",
                Integer.class, id));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'INCIDENTE_CREADO' AND entidad_id = ?",
                Integer.class, g.org().id(), id));
    }

    @Test
    void loscodigosSonCorrelativosPorOrganizacion() throws Exception {
        Gestor g = gestorCompleto();
        String a = JSON.readTree(enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "A", "descripcion", "d"))
                .andReturn().getResponse().getContentAsString()).get("codigo").asString();
        String b = JSON.readTree(enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "B", "descripcion", "d"))
                .andReturn().getResponse().getContentAsString()).get("codigo").asString();
        assertEquals("INC-000001", a);
        assertEquals("INC-000002", b);
    }

    @Test
    void laBusquedaRecorreTodosLosIncidentesDeLaOrganizacionSinAmpliarAOtras() throws Exception {
        Gestor g = gestorCompleto();
        Gestor otra = gestorCompleto();
        for (int n = 0; n < 9; n++) enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "Relleno " + n, "descripcion", "d"));
        enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "Fuga de 100% datos_prod", "descripcion", "d"));
        enviar(post("/api/incidentes"), otra.token(), Map.of("titulo", "Fuga de datos de otra empresa", "descripcion", "d"));
        // la coincidencia esta mas alla de la primera pagina de 7: la busqueda es del servidor, no del cliente
        String r = mvc.perform(get("/api/incidentes").param("q", "FUGA").param("tamano", "7").header("Authorization", "Bearer " + g.token()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(1, JSON.readTree(r).get("total").asInt());
        // los comodines de LIKE se buscan como texto literal
        r = mvc.perform(get("/api/incidentes").param("q", "100%").header("Authorization", "Bearer " + g.token())).andReturn().getResponse().getContentAsString();
        assertEquals(1, JSON.readTree(r).get("total").asInt());
        r = mvc.perform(get("/api/incidentes").param("q", "%").header("Authorization", "Bearer " + g.token())).andReturn().getResponse().getContentAsString();
        assertEquals(1, JSON.readTree(r).get("total").asInt());
        r = mvc.perform(get("/api/incidentes").param("q", "inc-000010").header("Authorization", "Bearer " + g.token())).andReturn().getResponse().getContentAsString();
        assertEquals(1, JSON.readTree(r).get("total").asInt());
        r = mvc.perform(get("/api/incidentes").param("tamano", "7").header("Authorization", "Bearer " + g.token())).andReturn().getResponse().getContentAsString();
        assertEquals(10, JSON.readTree(r).get("total").asInt());
        mvc.perform(get("/api/incidentes").param("q", "x".repeat(101)).header("Authorization", "Bearer " + g.token())).andExpect(status().isBadRequest());
    }

    @Test
    void datosObligatoriosAusentesOInvalidosDan400() throws Exception {
        Gestor g = gestorCompleto();
        enviar(post("/api/incidentes"), g.token(), Map.of("descripcion", "d")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("VALIDACION_FALLIDA"));
        enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "  ", "descripcion", "d")).andExpect(status().isBadRequest());
        enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "t", "descripcion", "d\u0000x")).andExpect(status().isBadRequest());
        enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "x".repeat(251), "descripcion", "d")).andExpect(status().isBadRequest());
    }

    @Test
    void categoriaOActivoInexistentesDan404() throws Exception {
        Gestor g = gestorCompleto();
        enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "t", "descripcion", "d", "categoriaId", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
        enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "t", "descripcion", "d", "activoPrincipalId", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void listarYConsultarSoloMuestranLaPropiaOrganizacion() throws Exception {
        Gestor a = gestorCompleto();
        Gestor b = gestorCompleto();
        String idA = crearIncidente(a);
        String idB = crearIncidente(b);
        String lista = enviar(get("/api/incidentes"), a.token(), null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(lista.contains(idA));
        assertFalse(lista.contains(idB));
        enviar(get("/api/incidentes/" + idA), a.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(idA));
        enviar(get("/api/incidentes?estado=NUEVO"), a.token(), null).andExpect(status().isOk());
        enviar(get("/api/incidentes?estado=INVENTADO"), a.token(), null).andExpect(status().isBadRequest());
        enviar(get("/api/incidentes?tamano=1000"), a.token(), null).andExpect(status().isBadRequest());
    }

    @Test
    void incidenteInexistenteODeOtraOrganizacionDa404EnTodasLasOperaciones() throws Exception {
        Gestor a = gestorCompleto();
        Gestor b = gestorCompleto();
        String idB = crearIncidente(b);
        for (String id : new String[] { idB, UUID.randomUUID().toString() }) {
            String base = "/api/incidentes/" + id;
            enviar(get(base), a.token(), null).andExpect(status().isNotFound());
            enviar(patch(base), a.token(), Map.of("titulo", "hack")).andExpect(status().isNotFound());
            enviar(patch(base + "/estado"), a.token(), Map.of("estado", "EN_REVISION")).andExpect(status().isNotFound());
            enviar(put(base + "/responsable"), a.token(), Map.of("responsableId", a.usuario().id().toString())).andExpect(status().isNotFound());
            enviar(post(base + "/acciones"), a.token(), Map.of("detalle", "nota")).andExpect(status().isNotFound());
            enviar(get(base + "/acciones"), a.token(), null).andExpect(status().isNotFound());
        }
        enviar(get("/api/incidentes/" + idB), b.token(), null).andExpect(status().isOk()); // B no fue alterado
    }

    @Test
    void identificadorNoUuidDa400() throws Exception {
        Gestor g = gestorCompleto();
        enviar(get("/api/incidentes/no-es-uuid"), g.token(), null).andExpect(status().isBadRequest());
    }

    @Test
    void actualizarCamposPermitidosRegistraHistorialYNoPermiteTocarEstadoNiResponsable() throws Exception {
        Gestor g = gestorCompleto();
        String id = crearIncidente(g);
        enviar(patch("/api/incidentes/" + id), g.token(), Map.of("titulo", "Titulo corregido", "descripcion", "Nueva descripcion"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.titulo").value("Titulo corregido"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM acciones_seguimiento WHERE incidente_id = ? AND accion = 'ACTUALIZACION'",
                Integer.class, UUID.fromString(id)));
        // estado/responsable enviados por este endpoint se ignoran: no son campos del DTO
        enviar(patch("/api/incidentes/" + id), g.token(), Map.of("titulo", "Otro", "estado", "CERRADO", "responsableId", UUID.randomUUID().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("NUEVO")).andExpect(jsonPath("$.responsableId").doesNotExist());
        enviar(patch("/api/incidentes/" + id), g.token(), Map.of()).andExpect(status().isBadRequest());
    }

    @Test
    void cambiosDeEstadoValidosEInvalidosConHistorialCoherente() throws Exception {
        Gestor g = gestorCompleto();
        String id = crearIncidente(g);
        enviar(patch("/api/incidentes/" + id + "/estado"), g.token(), Map.of("estado", "CERRADO", "detalle", "x"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        enviar(patch("/api/incidentes/" + id + "/estado"), g.token(), Map.of("estado", "INVENTADO")).andExpect(status().isBadRequest());
        estado(g, id, "EN_REVISION", "Triage");
        estado(g, id, "EN_TRATAMIENTO", "Contencion");
        enviar(patch("/api/incidentes/" + id + "/estado"), g.token(), Map.of("estado", "CERRADO"))
                .andExpect(status().isBadRequest()); // cerrar exige motivo
        estado(g, id, "CERRADO", "Resuelto");
        enviar(get("/api/incidentes/" + id), g.token(), null).andExpect(jsonPath("$.estado").value("CERRADO"))
                .andExpect(jsonPath("$.cerradoAt").isNotEmpty());
        // cerrado: no se edita ni se reasigna, pero se puede reabrir
        enviar(patch("/api/incidentes/" + id), g.token(), Map.of("titulo", "x")).andExpect(status().isConflict());
        estado(g, id, "EN_REVISION", "Reabierto");
        enviar(get("/api/incidentes/" + id), g.token(), null).andExpect(jsonPath("$.cerradoAt").doesNotExist());

        int cambios = jdbc.queryForObject("SELECT count(*) FROM acciones_seguimiento WHERE incidente_id = ? AND accion = 'CAMBIO_ESTADO'",
                Integer.class, UUID.fromString(id));
        assertEquals(4, cambios);
        // la cadena estado_anterior -> estado_nuevo es continua
        assertEquals("NUEVO,EN_REVISION,EN_TRATAMIENTO,CERRADO", String.join(",", jdbc.queryForList(
                "SELECT estado_anterior FROM acciones_seguimiento WHERE incidente_id = ? AND accion = 'CAMBIO_ESTADO' ORDER BY creada_at",
                String.class, UUID.fromString(id))));
        assertEquals(4, jdbc.queryForObject(
                "SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'INCIDENTE_ESTADO_CAMBIADO'", Integer.class,
                g.org().id()));
    }

    @Test
    void asignarResponsableValidaOrganizacionYAccesoYAuditaSinConcederPermisos() throws Exception {
        Gestor g = gestorCompleto();
        String id = crearIncidente(g);
        Gestor lector = gestor(g.org(), Permisos.INCIDENTES_LEER);
        Rol sinAcceso = crearRol(g.org(), "OTRO", Permisos.USUARIOS_LEER);
        UsuarioPrueba noLector = crearUsuario(g.org(), sinAcceso);
        UsuarioPrueba ajeno = crearUsuario(crearOrg());

        enviar(put("/api/incidentes/" + id + "/responsable"), g.token(), Map.of("responsableId", lector.usuario().id().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.responsableId").value(lector.usuario().id().toString()));
        enviar(put("/api/incidentes/" + id + "/responsable"), g.token(), Map.of("responsableId", noLector.id().toString()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RESPONSABLE_SIN_ACCESO"));
        enviar(put("/api/incidentes/" + id + "/responsable"), g.token(), Map.of("responsableId", ajeno.id().toString()))
                .andExpect(status().isNotFound());
        enviar(put("/api/incidentes/" + id + "/responsable"), g.token(), Map.of()).andExpect(status().isBadRequest());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM acciones_seguimiento WHERE incidente_id = ? AND accion = 'ASIGNACION'",
                Integer.class, UUID.fromString(id)));
        // el responsable ve el incidente que le asignaron pero no obtiene permisos de edicion
        enviar(get("/api/incidentes/" + id), lector.token(), null).andExpect(status().isOk());
        enviar(patch("/api/incidentes/" + id), lector.token(), Map.of("titulo", "x")).andExpect(status().isForbidden());
    }

    @Test
    void accionesDeSeguimientoSeRegistranYSeConsultanJuntoAlHistorial() throws Exception {
        Gestor g = gestorCompleto();
        String id = crearIncidente(g);
        enviar(post("/api/incidentes/" + id + "/acciones"), g.token(), Map.of("tipo", "CONTENCION", "detalle", "Se aislo el equipo"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.accion").value("CONTENCION"));
        enviar(post("/api/incidentes/" + id + "/acciones"), g.token(), Map.of("detalle", "Nota libre"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.accion").value("SEGUIMIENTO"));
        enviar(post("/api/incidentes/" + id + "/acciones"), g.token(), Map.of("tipo", "CAMBIO_ESTADO", "detalle", "falsificado"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("TIPO_RESERVADO"));
        enviar(post("/api/incidentes/" + id + "/acciones"), g.token(), Map.of("tipo", "minuscula", "detalle", "x")).andExpect(status().isBadRequest());
        enviar(post("/api/incidentes/" + id + "/acciones"), g.token(), Map.of("detalle", " ")).andExpect(status().isBadRequest());
        String historial = enviar(get("/api/incidentes/" + id + "/acciones"), g.token(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3)).andReturn().getResponse().getContentAsString();
        assertTrue(historial.contains("CREACION") && historial.contains("CONTENCION") && historial.contains("SEGUIMIENTO"));
    }

    @Test
    void elHistorialDeAccionesNoSePuedeModificarNiEliminar() throws Exception {
        Gestor g = gestorCompleto();
        UUID id = UUID.fromString(crearIncidente(g));
        UUID accion = jdbc.queryForObject("SELECT id FROM acciones_seguimiento WHERE incidente_id = ?", UUID.class, id);
        assertThrowsSql("UPDATE acciones_seguimiento SET detalle = 'x' WHERE id = '" + accion + "'");
        assertThrowsSql("DELETE FROM acciones_seguimiento WHERE id = '" + accion + "'");
    }

    private void assertThrowsSql(String sql) {
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataAccessException.class, () -> jdbc.update(sql));
    }

    @Test
    void cadaOperacionExigeSuPermisoEspecificoYSinPermisosDa403() throws Exception {
        Gestor completo = gestorCompleto();
        String id = crearIncidente(completo);
        UsuarioPrueba sinRoles = crearUsuario(completo.org());
        String t = token(sinRoles);
        enviar(get("/api/incidentes"), t, null).andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ACCESO_DENEGADO"));
        enviar(post("/api/incidentes"), t, Map.of("titulo", "t", "descripcion", "d")).andExpect(status().isForbidden());

        Gestor soloLeer = gestor(completo.org(), Permisos.INCIDENTES_LEER);
        enviar(get("/api/incidentes/" + id), soloLeer.token(), null).andExpect(status().isOk());
        enviar(get("/api/incidentes/" + id + "/acciones"), soloLeer.token(), null).andExpect(status().isOk());
        enviar(post("/api/incidentes"), soloLeer.token(), Map.of("titulo", "t", "descripcion", "d")).andExpect(status().isForbidden());
        enviar(patch("/api/incidentes/" + id), soloLeer.token(), Map.of("titulo", "x")).andExpect(status().isForbidden());
        enviar(patch("/api/incidentes/" + id + "/estado"), soloLeer.token(), Map.of("estado", "EN_REVISION")).andExpect(status().isForbidden());
        enviar(put("/api/incidentes/" + id + "/responsable"), soloLeer.token(), Map.of("responsableId", soloLeer.usuario().id().toString()))
                .andExpect(status().isForbidden());
        enviar(post("/api/incidentes/" + id + "/acciones"), soloLeer.token(), Map.of("detalle", "x")).andExpect(status().isForbidden());

        // permisos separados: quien edita no cambia estado y viceversa (sin escalada por un endpoint vecino)
        Gestor editor = gestor(completo.org(), Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_EDITAR);
        enviar(patch("/api/incidentes/" + id), editor.token(), Map.of("titulo", "ok")).andExpect(status().isOk());
        enviar(patch("/api/incidentes/" + id + "/estado"), editor.token(), Map.of("estado", "EN_REVISION")).andExpect(status().isForbidden());
    }

    @Test
    void cambiarPermisosDelRolSurteEfectoInmediatoEnIncidentes() throws Exception {
        Gestor g = gestor(crearOrg(), Permisos.INCIDENTES_LEER);
        enviar(get("/api/incidentes"), g.token(), null).andExpect(status().isOk());
        jdbc.update("DELETE FROM rol_permisos WHERE organizacion_id = ?", g.org().id());
        enviar(get("/api/incidentes"), g.token(), null).andExpect(status().isForbidden());
    }

    @Test
    void regresionDeAutenticacionLoginPerfilYLogoutSiguenFuncionando() throws Exception {
        Gestor g = gestorCompleto();
        enviar(get("/api/auth/me"), g.token(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.permisos[?(@ == 'INCIDENTES_LEER')]").exists());
        enviar(post("/api/auth/logout"), g.token(), null).andExpect(status().isNoContent());
        enviar(get("/api/incidentes"), g.token(), null).andExpect(status().isUnauthorized());
    }
}
