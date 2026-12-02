package com.incidesec.backend.plataforma;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.IntegracionBase;

/**
 * Escenario dirigido (hueco de la matriz de cobertura IDOR/privilegios, 2026-12-02): con el plano de PLATAFORMA HABILITADO, una sesion de usuario de una
 * organizacion NO puede usar ninguna ruta /api/plataforma/** (ni siquiera con el id de su propia organizacion o de otra), y sin sesion tampoco. El resultado
 * debe ser 401/403/404 (nunca 2xx ni 5xx) y el estado de la organizacion no cambia. Complementa AuthIT (plataforma APAGADA = 404 con sesion de organizacion).
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PlataformaAislamientoIT extends IntegracionBase {

    @DynamicPropertySource
    static void plano(DynamicPropertyRegistry r) {
        r.add("incidesec.plataforma.habilitada", () -> "true");
        r.add("incidesec.plataforma.url-publica", () -> "https://demo.incidesec.invalid");
        r.add("incidesec.seguridad.mfa.totp-disponible", () -> "true");   // la plataforma exige TOTP para el SUPERADMIN
        r.add("incidesec.mfa.secret", () -> aleatoria());
        r.add("incidesec.mfa.totp-key", () -> aleatoria());
    }

    private static String aleatoria() {
        byte[] k = new byte[32];
        new java.security.SecureRandom().nextBytes(k);
        return java.util.Base64.getEncoder().encodeToString(k);
    }

    private static final Set<Integer> ADMITIDOS = Set.of(401, 403, 404);

    /** El cuerpo de error lleva marca de tiempo y correlacion distintas en cada respuesta; el resto debe coincidir. */
    private static String sinVolatiles(String json) {
        return json.replaceAll("\"timestamp\":\"[^\"]*\"|\"correlacion\":\"[^\"]*\"", "");
    }

    private List<MockHttpServletRequestBuilder> rutas(UUID id) {
        String o = "/api/plataforma/organizaciones/" + id;
        String w = "/api/plataforma/wazuh/fuentes/" + id;
        return List.of(get("/api/plataforma/organizaciones"), get("/api/plataforma/auth/yo"),
                post("/api/plataforma/organizaciones"), post(o + "/reenviar-invitacion"), post(o + "/sincronizar-permisos"), post(o + "/suspender"), post(o + "/reactivar"),
                post(w + "/confirmar"), post(w + "/descartar-acceso"), post(w + "/retirar"));
    }

    @Test
    void unaSesionDeOrganizacionNiUnaPeticionAnonimaPuedenUsarElPlanoDePlataforma() throws Exception {
        OrgPrueba org = crearOrg();
        OrgPrueba otra = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String bearer = "Bearer " + token(u);
        int comprobadas = 0;
        for (UUID id : List.of(org.id(), otra.id(), UUID.randomUUID())) {
            for (MockHttpServletRequestBuilder ruta : rutas(id)) {
                var conSesion = mvc.perform(ruta.header("Authorization", bearer).header("X-Incidesec-Plataforma", "1").contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse();
                assertTrue(ADMITIDOS.contains(conSesion.getStatus()), "sesion de organizacion: se esperaba 401/403/404 y fue " + conSesion.getStatus());
                var anonimo = mvc.perform(ruta.header("X-Incidesec-Plataforma", "1").contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse();
                assertTrue(ADMITIDOS.contains(anonimo.getStatus()), "anonimo: se esperaba 401/403/404 y fue " + anonimo.getStatus());
                // Un 404 tambien lo daria un SUPERADMIN autorizado ante un id inexistente: por eso se exige que la respuesta sea IDENTICA a la de una ruta inexistente
                // del mismo plano (la superficie no distingue "no existe" de "no autorizado"; no filtra que la ruta es real).
                String metodo = ruta.buildRequest(new MockServletContext()).getMethod();
                MockHttpServletRequestBuilder falsa = request(HttpMethod.valueOf(metodo), "/api/plataforma/zz-ruta-inexistente/" + id);
                var cualquiera = mvc.perform(falsa.header("Authorization", bearer).header("X-Incidesec-Plataforma", "1").contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse();
                assertEquals(cualquiera.getStatus(), conSesion.getStatus(), "misma respuesta que una ruta inexistente: " + metodo);
                assertEquals(sinVolatiles(cualquiera.getContentAsString()), sinVolatiles(conSesion.getContentAsString()), "mismo cuerpo que una ruta inexistente: " + metodo);
                comprobadas += 2;
            }
        }
        assertEquals(60, comprobadas, "10 rutas x 3 ids x 2 formas de acceso");
        // el estado de ninguna organizacion cambio (suspender/reactivar no se ejecuto)
        for (OrgPrueba o : List.of(org, otra)) {
            assertFalse(jdbc.queryForObject("SELECT NOT activa FROM organizaciones WHERE id = ?", Boolean.class, o.id()), "la organizacion sigue activa (no se suspendio)");
        }
    }
}
