package com.incidesec.backend.seguridad;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * Despliegue cloud: frontend y API en el mismo origen. Con incidesec.web.spa.habilitada=true se sirve index.html (recurso de prueba) para rutas de la SPA,
 * y /api/** conserva su autorizacion y sus errores JSON. Solo Incidesec_test (arranca el contexto completo).
 */
@TestPropertySource(properties = "incidesec.web.spa.habilitada=true")
class SpaWebIT extends IntegracionBase {

    @Test
    void salud_publica_y_minima() throws Exception {
        mvc.perform(get("/api/salud")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("UP")).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void rutaDeLaSpa_sinSesion_devuelveIndexHtml_ConCabecerasDeSeguridad() throws Exception {
        for (String ruta : new String[] { "/riesgos/perfil", "/incidentes/123e4567-e89b-12d3-a456-426614174000" }) {
            mvc.perform(get(ruta)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("INCIDESEC-SPA-PRUEBA")))
                    .andExpect(header().string("Content-Security-Policy", org.hamcrest.Matchers.containsString("default-src 'self'")))
                    .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-cache")));
        }
    }

    @Test
    void raiz_se_reenvia_a_index_html() throws Exception {
        // MockMvc no ejecuta el forward del WelcomePageHandlerMapping de Boot: se comprueba el destino (el contenedor real lo sigue).
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl("index.html"));
        mvc.perform(get("/index.html")).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("INCIDESEC-SPA-PRUEBA")));
    }

    @Test
    void archivoEstaticoInexistente_es404_noHtml() throws Exception {
        mvc.perform(get("/assets/no-existe.js")).andExpect(status().isNotFound());
        mvc.perform(get("/no-existe.png")).andExpect(status().isNotFound());
    }

    @Test
    void api_sinSesion_sigue_siendo401_en_json_no_html() throws Exception {
        mvc.perform(get("/api/incidentes")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("NO_AUTENTICADO"));
    }

    @Test
    void api_inexistente_sin_sesion_no_cae_en_la_spa() throws Exception {
        mvc.perform(get("/api/no-existe")).andExpect(status().isUnauthorized());
    }
}
