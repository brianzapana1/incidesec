package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import com.incidesec.backend.seguridad.entidad.Rol;

import tools.jackson.databind.JsonNode;

/**
 * RBAC de los modulos nuevos (riesgos, evidencias, organizacion): el catalogo, la delegacion con techo, la revocacion
 * inmediata (los permisos se leen de la BD en cada peticion) y la denegacion por defecto. Solo Incidesec_test.
 */
class RbacModulosNuevosIT extends IntegracionBase {

    private static final List<String> NUEVOS = List.of(Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR, Permisos.EVIDENCIAS_LEER,
            Permisos.EVIDENCIAS_GESTIONAR, Permisos.ORGANIZACION_CONFIGURAR);
    private static final String[] GESTION = { Permisos.ROLES_LEER, Permisos.ROLES_GESTIONAR, Permisos.ROLES_ASIGNAR, Permisos.USUARIOS_LEER };

    private ResultActions con(String token, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b, Object cuerpo) throws Exception {
        b = b.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private JsonNode me(String token) throws Exception {
        return JSON.readTree(con(token, get("/api/auth/me"), null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private List<String> permisosDe(String token) throws Exception {
        return me(token).get("permisos").valueStream().map(JsonNode::asString).toList();
    }

    private static Map<String, Object> configuracion() {
        return Map.of("nombreVisible", "Mi Empresa", "colorPrimario", "#096B4E", "colorSecundario", "#3B5BDB", "modoInterfaz", "CLARO",
                "idioma", "es-BO", "zonaHoraria", "America/La_Paz");
    }

    @Test
    void elCatalogoOfreceLosPermisosNuevosAQuienPuedeLeerRoles() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "LECTOR", Permisos.ROLES_LEER));
        String r = con(token(u), get("/api/admin/permisos"), null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        for (String p : NUEVOS) assertTrue(r.contains("\"" + p + "\""), p);
        assertEquals(Permisos.CATALOGO.size(), JSON.readTree(r).size());
    }

    @Test
    void nuevoPermisoSeAsignaPorRolSeReflejaEnMeYSeRevocaDeInmediatoSinNuevoLogin() throws Exception {
        OrgPrueba org = crearOrg();
        // El gestor posee los permisos nuevos (techo de delegacion) y puede administrar roles y asignarlos.
        Rol rolGestor = crearRol(org, "GESTOR", concat(GESTION, NUEVOS.toArray(String[]::new)));
        UsuarioPrueba gestor = crearUsuario(org, rolGestor);
        UsuarioPrueba operador = crearUsuario(org);
        String tg = token(gestor), to = token(operador);
        assertTrue(permisosDe(to).isEmpty());
        con(to, put("/api/organizacion/configuracion"), configuracion()).andExpect(status().isForbidden()); // denegacion por defecto

        String rolId = JSON.readTree(con(tg, post("/api/admin/roles"), Map.of("codigo", "OPERADOR_ORG", "nombre", "Operador de organizacion",
                "permisos", List.of(Permisos.ORGANIZACION_CONFIGURAR, Permisos.EVIDENCIAS_LEER))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asString();
        con(tg, put("/api/admin/usuarios/" + operador.id() + "/roles"), Map.of("rolIds", List.of(rolId))).andExpect(status().isOk());

        // Mismo token, sin nuevo login: el permiso aparece en /me y habilita el endpoint
        assertEquals(List.of(Permisos.EVIDENCIAS_LEER, Permisos.ORGANIZACION_CONFIGURAR), permisosDe(to));
        con(to, put("/api/organizacion/configuracion"), configuracion()).andExpect(status().isOk());
        con(to, get("/api/riesgos/modelo"), null).andExpect(status().isForbidden()); // solo tiene lo asignado

        // Revocacion: se reemplazan los permisos del rol y el efecto es inmediato
        con(tg, put("/api/admin/roles/" + rolId + "/permisos"), Map.of("permisos", List.of(Permisos.EVIDENCIAS_LEER))).andExpect(status().isOk());
        assertEquals(List.of(Permisos.EVIDENCIAS_LEER), permisosDe(to));
        con(to, put("/api/organizacion/configuracion"), configuracion()).andExpect(status().isForbidden());
        // Retirar el rol al usuario deja sin permisos efectivos
        con(tg, put("/api/admin/usuarios/" + operador.id() + "/roles"), Map.of("rolIds", List.of())).andExpect(status().isOk());
        assertTrue(permisosDe(to).isEmpty());

        // La auditoria registra QUE cambio (codigos), no solo cuantos
        String creado = jdbc.queryForObject("SELECT despues::text FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'ROL_CREADO' AND entidad_id = ?", String.class, org.id(), UUID.fromString(rolId));
        JsonNode c = JSON.readTree(creado);
        assertEquals("OPERADOR_ORG", c.get("ref").asString());
        assertEquals(List.of(Permisos.EVIDENCIAS_LEER, Permisos.ORGANIZACION_CONFIGURAR), c.get("agregados").valueStream().map(JsonNode::asString).toList());
        JsonNode r = JSON.readTree(jdbc.queryForObject("SELECT despues::text FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'ROL_PERMISOS_ACTUALIZADOS' AND entidad_id = ?", String.class, org.id(), UUID.fromString(rolId)));
        assertEquals(List.of(Permisos.ORGANIZACION_CONFIGURAR), r.get("retirados").valueStream().map(JsonNode::asString).toList());
        assertTrue(r.get("agregados").isEmpty());
        // Asignacion y retiro del rol al usuario: roles agregados / retirados
        List<String> evUsuario = jdbc.queryForList("SELECT despues::text FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'ROLES_ASIGNADOS' AND entidad_id = ? ORDER BY creado_at", String.class, org.id(), operador.id());
        assertEquals(2, evUsuario.size());
        assertTrue(evUsuario.get(0).contains("OPERADOR_ORG") && JSON.readTree(evUsuario.get(0)).get("retirados").isEmpty());
        assertTrue(JSON.readTree(evUsuario.get(1)).get("agregados").isEmpty() && evUsuario.get(1).contains("OPERADOR_ORG"));
    }

    @Test
    void nadieConcedeLosPermisosNuevosQueNoPosee() throws Exception {
        OrgPrueba org = crearOrg();
        // Puede gestionar roles pero NO posee ninguno de los permisos nuevos
        UsuarioPrueba gestor = crearUsuario(org, crearRol(org, "GESTOR", GESTION));
        String tg = token(gestor);
        for (String p : NUEVOS) {
            con(tg, post("/api/admin/roles"), Map.of("codigo", "R_" + p.substring(0, 6) + aleatorio().substring(0, 4), "nombre", "x", "permisos", List.of(p)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ELEVACION_NO_PERMITIDA"));
        }
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'ESCALADA_DENEGADA' AND actor_id = ?", Integer.class, org.id(), gestor.id()) >= NUEVOS.size(),
                "los intentos de escalada quedan auditados aunque la peticion falle");
        // Con solo uno de ellos, puede delegar ese y ningun otro
        UsuarioPrueba parcial = crearUsuario(org, crearRol(org, "PARCIAL", concat(GESTION, new String[] { Permisos.EVIDENCIAS_LEER })));
        String tp = token(parcial);
        con(tp, post("/api/admin/roles"), Map.of("codigo", "SOLO_EV" + aleatorio().substring(0, 4), "nombre", "x", "permisos", List.of(Permisos.EVIDENCIAS_LEER)))
                .andExpect(status().isCreated());
        con(tp, post("/api/admin/roles"), Map.of("codigo", "NO_EV" + aleatorio().substring(0, 4), "nombre", "x", "permisos", List.of(Permisos.EVIDENCIAS_GESTIONAR)))
                .andExpect(status().isForbidden());
    }

    @Test
    void sinPermisoLosEndpointsDeLosModulosNuevosDan403YSinTokenDan401() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba nadie = crearUsuario(org);
        String t = token(nadie);
        UUID id = UUID.randomUUID();
        con(t, get("/api/riesgos/modelo"), null).andExpect(status().isForbidden());
        con(t, get("/api/riesgos/matriz"), null).andExpect(status().isForbidden());
        con(t, post("/api/riesgos/incidentes/" + id + "/evaluaciones"), Map.of("probabilidad", 3, "impacto", 3, "justificacion", "x")).andExpect(status().isForbidden());
        con(t, get("/api/incidentes/" + id + "/evidencias"), null).andExpect(status().isForbidden());
        mvc.perform(multipart("/api/incidentes/" + id + "/evidencias").file(new MockMultipartFile("archivo", "a.txt", "text/plain", "x".getBytes()))
                .header("Authorization", "Bearer " + t)).andExpect(status().isForbidden());
        con(t, put("/api/organizacion/configuracion"), configuracion()).andExpect(status().isForbidden());
        con(t, get("/api/organizacion/configuracion"), null).andExpect(status().isOk()); // lectura de la propia organizacion: abierta a autenticados
        mvc.perform(get("/api/riesgos/modelo")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/incidentes/" + id + "/evidencias")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/organizacion/configuracion")).andExpect(status().isUnauthorized());
        assertFalse(permisosDe(t).contains(Permisos.ORGANIZACION_CONFIGURAR));
    }

    @Test
    void elRolAdminSigueProtegidoAunqueQuienLoIntenteTengaTodoElCatalogo() throws Exception {
        OrgPrueba org = crearOrg();
        Rol admin = crearRol(org, "ADMIN", Permisos.CATALOGO.keySet().toArray(String[]::new));
        UsuarioPrueba u = crearUsuario(org, admin);
        con(token(u), put("/api/admin/roles/" + admin.getId() + "/permisos"), Map.of("permisos", List.of(Permisos.ROLES_LEER)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ROL_PROTEGIDO"));
        assertEquals(Permisos.CATALOGO.size(), permisosDe(token(u)).size()); // nada cambio
    }

    private static String[] concat(String[] a, String[] b) {
        String[] r = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }
}
