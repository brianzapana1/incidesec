package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.entidad.Rol;

import tools.jackson.databind.JsonNode;

/** Administracion de roles/permisos y consulta de auditoria: autorizacion, techo de privilegios y aislamiento. */
class RolesAuditoriaIT extends IntegracionBase {

    private record Esc(OrgPrueba org, Rol rolAdmin, UsuarioPrueba admin, String tokenAdmin) {
    }

    private Esc escenario() throws Exception {
        OrgPrueba org = crearOrg();
        Rol rolAdmin = crearRol(org, "ADMIN", Permisos.CATALOGO.keySet().toArray(String[]::new));
        UsuarioPrueba admin = crearUsuario(org, rolAdmin);
        return new Esc(org, rolAdmin, admin, token(admin));
    }

    private static String bearer(String t) {
        return "Bearer " + t;
    }

    private ResultActions enviar(MockHttpServletRequestBuilder req, String token, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder r = req.header("Authorization", bearer(token));
        if (cuerpo != null) r = r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(r);
    }

    private UUID crearRolApi(String token, String codigo, String... permisos) throws Exception {
        String r = enviar(post("/api/admin/roles"), token, Map.of("codigo", codigo, "nombre", "Rol " + codigo, "permisos", List.of(permisos)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JSON.readTree(r).get("id").asString());
    }

    // ---------- Roles ----------

    @Test
    void adminCreaConsultaYEditaUnRolDeSuOrganizacion() throws Exception {
        Esc e = escenario();
        UUID id = crearRolApi(e.tokenAdmin(), "analista", Permisos.USUARIOS_LEER, Permisos.ROLES_LEER);

        enviar(get("/api/admin/roles/" + id), e.tokenAdmin(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.codigo").value("ANALISTA"))
                .andExpect(jsonPath("$.permisos.length()").value(2));
        enviar(put("/api/admin/roles/" + id), e.tokenAdmin(), Map.of("nombre", "Analista senior")).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Analista senior"));
        enviar(put("/api/admin/roles/" + id + "/permisos"), e.tokenAdmin(), Map.of("permisos", List.of(Permisos.USUARIOS_LEER)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permisos.length()").value(1));

        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM rol_permisos WHERE rol_id = ?", Integer.class, id));
        List<String> acciones = jdbc.queryForList(
                "SELECT accion FROM eventos_auditoria WHERE organizacion_id = ? AND entidad_id = ?", String.class, e.org().id(), id);
        assertTrue(acciones.containsAll(List.of("ROL_CREADO", "ROL_RENOMBRADO", "ROL_PERMISOS_ACTUALIZADOS")), acciones.toString());
    }

    @Test
    void validaCodigoFormatoDuplicadoReservadoYPermisoDesconocido() throws Exception {
        Esc e = escenario();
        crearRolApi(e.tokenAdmin(), "UNICO");
        enviar(post("/api/admin/roles"), e.tokenAdmin(), Map.of("codigo", "unico", "nombre", "x")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ROL_DUPLICADO"));
        enviar(post("/api/admin/roles"), e.tokenAdmin(), Map.of("codigo", "admin", "nombre", "x")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ROL_PROTEGIDO"));
        enviar(post("/api/admin/roles"), e.tokenAdmin(), Map.of("codigo", "mal codigo!", "nombre", "x")).andExpect(status().isBadRequest());
        enviar(post("/api/admin/roles"), e.tokenAdmin(), Map.of("codigo", "OTRO", "nombre", "x", "permisos", List.of("NO_EXISTE")))
                .andExpect(status().isNotFound());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM roles WHERE organizacion_id = ? AND codigo = 'OTRO'", Integer.class, e.org().id()));
    }

    @Test
    void elRolAdminEsInmutableParaLaApi() throws Exception {
        Esc e = escenario();
        int antes = jdbc.queryForObject("SELECT count(*) FROM rol_permisos WHERE rol_id = ?", Integer.class, e.rolAdmin().getId());
        enviar(put("/api/admin/roles/" + e.rolAdmin().getId() + "/permisos"), e.tokenAdmin(), Map.of("permisos", List.of()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ROL_PROTEGIDO"));
        enviar(put("/api/admin/roles/" + e.rolAdmin().getId()), e.tokenAdmin(), Map.of("nombre", "Otro")).andExpect(status().isConflict());
        assertEquals(antes, jdbc.queryForObject("SELECT count(*) FROM rol_permisos WHERE rol_id = ?", Integer.class, e.rolAdmin().getId()));
    }

    @Test
    void unOperadorNoPuedeDarAUnRolPermisosQueNoPosee() throws Exception {
        Esc e = escenario();
        Rol gestor = crearRol(e.org(), "GESTOR", Permisos.ROLES_GESTIONAR, Permisos.ROLES_LEER, Permisos.USUARIOS_LEER);
        String tokenGestor = token(crearUsuario(e.org(), gestor));

        enviar(post("/api/admin/roles"), tokenGestor, Map.of("codigo", "PODEROSO", "nombre", "x", "permisos", List.of(Permisos.USUARIOS_CREAR)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ELEVACION_NO_PERMITIDA"));
        UUID ok = crearRolApi(tokenGestor, "SOLOLEER", Permisos.USUARIOS_LEER);

        // Editar un rol que ya tiene permisos superiores a los del operador tambien se rechaza.
        UUID fuerte = crearRolApi(e.tokenAdmin(), "FUERTE", Permisos.AUDITORIA_LEER);
        enviar(put("/api/admin/roles/" + fuerte + "/permisos"), tokenGestor, Map.of("permisos", List.of(Permisos.USUARIOS_LEER)))
                .andExpect(status().isForbidden());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM rol_permisos WHERE rol_id = ?", Integer.class, fuerte));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM rol_permisos WHERE rol_id = ?", Integer.class, ok));
    }

    @Test
    void sinPermisoRolesGestionarNadiePuedeCrearNiEditar() throws Exception {
        Esc e = escenario();
        Rol lector = crearRol(e.org(), "LECTOR", Permisos.ROLES_LEER, Permisos.ROLES_ASIGNAR);
        String token = token(crearUsuario(e.org(), lector));
        enviar(get("/api/admin/roles"), token, null).andExpect(status().isOk());
        enviar(post("/api/admin/roles"), token, Map.of("codigo", "CODIGOX", "nombre", "x")).andExpect(status().isForbidden());
        enviar(put("/api/admin/roles/" + lector.getId()), token, Map.of("nombre", "y")).andExpect(status().isForbidden());
        enviar(put("/api/admin/roles/" + lector.getId() + "/permisos"), token, Map.of("permisos", List.of())).andExpect(status().isForbidden());
    }

    @Test
    void nadiePuedeVerNiEditarRolesDeOtraOrganizacion() throws Exception {
        Esc a = escenario();
        Esc b = escenario();
        UUID rolB = crearRolApi(b.tokenAdmin(), "DEB", Permisos.USUARIOS_LEER);
        enviar(get("/api/admin/roles/" + rolB), a.tokenAdmin(), null).andExpect(status().isNotFound());
        enviar(put("/api/admin/roles/" + rolB), a.tokenAdmin(), Map.of("nombre", "hack")).andExpect(status().isNotFound());
        enviar(put("/api/admin/roles/" + rolB + "/permisos"), a.tokenAdmin(), Map.of("permisos", List.of())).andExpect(status().isNotFound());
        assertEquals("Rol DEB", jdbc.queryForObject("SELECT nombre FROM roles WHERE id = ?", String.class, rolB));
        String lista = enviar(get("/api/admin/roles"), a.tokenAdmin(), null).andReturn().getResponse().getContentAsString();
        assertFalse(lista.contains(rolB.toString()));
    }

    @Test
    void cambiarLosPermisosDeUnRolSurteEfectoInmediatoEnSusUsuarios() throws Exception {
        Esc e = escenario();
        UUID rol = crearRolApi(e.tokenAdmin(), "TEMPORAL", Permisos.USUARIOS_LEER);
        UsuarioPrueba u = crearUsuario(e.org());
        enviar(put("/api/admin/usuarios/" + u.id() + "/roles"), e.tokenAdmin(), Map.of("rolIds", List.of(rol))).andExpect(status().isOk());
        String token = token(u);
        enviar(get("/api/admin/usuarios"), token, null).andExpect(status().isOk());
        enviar(put("/api/admin/roles/" + rol + "/permisos"), e.tokenAdmin(), Map.of("permisos", List.of(Permisos.ROLES_LEER))).andExpect(status().isOk());
        enviar(get("/api/admin/usuarios"), token, null).andExpect(status().isForbidden());
        enviar(get("/api/admin/roles"), token, null).andExpect(status().isOk());
    }

    @Test
    void elCatalogoDePermisosEsDeSoloLecturaPorLaApi() throws Exception {
        Esc e = escenario();
        String cuerpo = enviar(get("/api/admin/permisos"), e.tokenAdmin(), null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(cuerpo.contains("ROLES_GESTIONAR"));
        int antes = jdbc.queryForObject("SELECT count(*) FROM permisos", Integer.class);
        enviar(post("/api/admin/permisos"), e.tokenAdmin(), Map.of("codigo", "HACK", "descripcion", "x")).andExpect(status().isMethodNotAllowed());
        enviar(put("/api/admin/permisos"), e.tokenAdmin(), Map.of("codigo", "HACK")).andExpect(status().isMethodNotAllowed());
        enviar(delete("/api/admin/permisos"), e.tokenAdmin(), null).andExpect(status().isMethodNotAllowed());
        assertEquals(antes, jdbc.queryForObject("SELECT count(*) FROM permisos", Integer.class));
    }

    // ---------- Auditoria ----------

    @Test
    void auditoriaExigeElPermisoAuditoriaLeer() throws Exception {
        Esc e = escenario();
        Rol sinAuditoria = crearRol(e.org(), "SIN_AUD", Permisos.USUARIOS_LEER, Permisos.ROLES_LEER);
        String token = token(crearUsuario(e.org(), sinAuditoria));
        enviar(get("/api/admin/auditoria"), token, null).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/auditoria")).andExpect(status().isUnauthorized());
    }

    @Test
    void auditoriaSoloMuestraEventosDeLaPropiaOrganizacionConPaginacionYFiltros() throws Exception {
        Esc a = escenario();
        Esc b = escenario();
        enviar(get("/api/admin/usuarios"), a.tokenAdmin(), null);
        crearRolApi(a.tokenAdmin(), "CONAUD", Permisos.USUARIOS_LEER);

        String cuerpo = enviar(get("/api/admin/auditoria?tamano=100"), a.tokenAdmin(), null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode pagina = JSON.readTree(cuerpo);
        long enBd = jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ?", Long.class, a.org().id());
        assertEquals(enBd, pagina.get("total").asLong());
        assertFalse(cuerpo.contains(b.admin().id().toString()), "aparece un actor de otra organizacion");
        assertFalse(cuerpo.contains(b.org().id().toString()));
        assertFalse(cuerpo.toLowerCase().contains("password"));
        assertFalse(cuerpo.contains(a.tokenAdmin()));

        // filtro por accion
        JsonNode soloRol = JSON.readTree(enviar(get("/api/admin/auditoria?accion=ROL_CREADO"), a.tokenAdmin(), null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertEquals(1, soloRol.get("total").asLong());
        assertEquals("ROL_CREADO", soloRol.get("contenido").get(0).get("accion").asString());

        // paginacion
        JsonNode p0 = JSON.readTree(enviar(get("/api/admin/auditoria?tamano=1&pagina=0"), a.tokenAdmin(), null).andReturn().getResponse().getContentAsString());
        JsonNode p1 = JSON.readTree(enviar(get("/api/admin/auditoria?tamano=1&pagina=1"), a.tokenAdmin(), null).andReturn().getResponse().getContentAsString());
        assertEquals(1, p0.get("contenido").size());
        assertEquals(1, p1.get("contenido").size());
        assertTrue(!p0.get("contenido").get(0).get("id").equals(p1.get("contenido").get(0).get("id")));

        // filtro por actor y entidad
        enviar(get("/api/admin/auditoria?actorId=" + a.admin().id() + "&entidad=rol"), a.tokenAdmin(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
        // un actor de OTRA organizacion no devuelve nada (el filtro no cruza organizaciones)
        enviar(get("/api/admin/auditoria?actorId=" + b.admin().id()), a.tokenAdmin(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));

        // S105 busqueda libre parcial en el servidor: por accion (parcial, sin distinguir mayusculas), por correo del actor, y SIN cruzar organizaciones
        enviar(get("/api/admin/auditoria?q=rol_crea"), a.tokenAdmin(), null).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
        String correoA = jdbc.queryForObject("SELECT correo FROM usuarios WHERE id = ?", String.class, a.admin().id());
        enviar(get("/api/admin/auditoria?q=" + java.net.URLEncoder.encode(correoA.substring(0, 6), java.nio.charset.StandardCharsets.UTF_8)), a.tokenAdmin(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(org.hamcrest.Matchers.greaterThan(0)));
        String correoB = jdbc.queryForObject("SELECT correo FROM usuarios WHERE id = ?", String.class, b.admin().id());
        enviar(get("/api/admin/auditoria?q=" + java.net.URLEncoder.encode(correoB, java.nio.charset.StandardCharsets.UTF_8)), a.tokenAdmin(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0)); // el correo de un actor de otra organizacion no aparece
        // el comodin del cliente se busca literalmente (no devuelve todo) y la consulta es parametrizada
        enviar(get("/api/admin/auditoria?q=%25"), a.tokenAdmin(), null).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        enviar(get("/api/admin/auditoria?q=" + java.net.URLEncoder.encode("x' OR '1'='1", java.nio.charset.StandardCharsets.UTF_8)), a.tokenAdmin(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        enviar(get("/api/admin/auditoria?q=" + "a".repeat(101)), a.tokenAdmin(), null).andExpect(status().isBadRequest());
    }

    @Test
    void auditoriaResuelveIdentidadLegibleDelActorSinCruzarOrganizacionesNiInventarDatos() throws Exception {
        Esc a = escenario();
        Esc b = escenario();
        UsuarioPrueba inactivo = crearUsuario(a.org());
        UsuarioPrueba eliminado = crearUsuario(a.org());
        jdbc.update("UPDATE usuarios SET activo = false WHERE id = ?", inactivo.id());
        jdbc.update("UPDATE usuarios SET deleted_at = now() WHERE id = ?", eliminado.id());
        String sql = "INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad) VALUES (?, ?, ?, 'prueba_identidad')";
        jdbc.update(sql, a.org().id(), a.admin().id(), "PRUEBA_ID_ACTIVO");
        jdbc.update(sql, a.org().id(), inactivo.id(), "PRUEBA_ID_INACTIVO");
        jdbc.update(sql, a.org().id(), eliminado.id(), "PRUEBA_ID_ELIMINADO");
        jdbc.update(sql, a.org().id(), null, "PRUEBA_ID_SISTEMA");
        jdbc.update(sql, a.org().id(), null, "INGESTA_PRUEBA");
        jdbc.update(sql, b.org().id(), b.admin().id(), "PRUEBA_ID_OTRA_ORG");

        String cuerpo = enviar(get("/api/admin/auditoria?entidad=prueba_identidad&tamano=100"), a.tokenAdmin(), null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode filas = JSON.readTree(cuerpo).get("contenido");
        assertEquals(5, filas.size());
        java.util.Map<String, JsonNode> porAccion = new java.util.HashMap<>();
        filas.forEach(f -> porAccion.put(f.get("accion").asString(), f));

        JsonNode activo = porAccion.get("PRUEBA_ID_ACTIVO");
        assertEquals("USUARIO", activo.get("actorTipo").asString());
        assertEquals(a.admin().correo(), activo.get("actorCorreo").asString());
        assertFalse(activo.get("actorNombre").asString().isBlank());
        assertEquals("ACTIVO", activo.get("actorEstado").asString());
        assertEquals(a.admin().id().toString(), activo.get("actorId").asString()); // el id tecnico original se conserva
        assertEquals("INACTIVO", porAccion.get("PRUEBA_ID_INACTIVO").get("actorEstado").asString());
        assertEquals("ELIMINADO", porAccion.get("PRUEBA_ID_ELIMINADO").get("actorEstado").asString());
        JsonNode sistema = porAccion.get("PRUEBA_ID_SISTEMA");
        assertEquals("SISTEMA", sistema.get("actorTipo").asString());
        assertTrue(sistema.get("actorNombre").isNull() && sistema.get("actorCorreo").isNull() && sistema.get("actorEstado").isNull());
        assertEquals("INTEGRACION", porAccion.get("INGESTA_PRUEBA").get("actorTipo").asString());
        assertFalse(porAccion.containsKey("PRUEBA_ID_OTRA_ORG"));
        assertFalse(cuerpo.contains(b.admin().correo()), "se resolvio una identidad de otra organizacion");
    }

    @Test
    void auditoriaRechazaFiltrosInvalidosEInyeccion() throws Exception {
        Esc e = escenario();
        for (String q : List.of("tamano=101", "tamano=0", "pagina=-1", "accion=x%27%20OR%201%3D1--", "accion=login_fallido",
                "entidad=usuario%3BDROP", "desde=ayer", "hasta=2026-13-45", "desde=2026-11-08T00:00:00Z&hasta=2026-11-01T00:00:00Z",
                "actorId=no-es-uuid")) {
            enviar(get("/api/admin/auditoria?" + q), e.tokenAdmin(), null).andExpect(status().isBadRequest());
        }
        // tras los intentos, la tabla sigue intacta
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ?", Integer.class, e.org().id()) > 0);
    }

    @Test
    void auditoriaAceptaRangoDeFechasValido() throws Exception {
        Esc e = escenario();
        enviar(get("/api/admin/auditoria?desde=2020-01-01T00:00:00Z&hasta=2099-01-01T00:00:00Z"), e.tokenAdmin(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").isNumber());
        enviar(get("/api/admin/auditoria?desde=2099-01-01T00:00:00Z"), e.tokenAdmin(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
    }
}
