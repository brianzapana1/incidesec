package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import tools.jackson.databind.JsonNode;

/**
 * Modo laboratorio (perfil test: incidesec.sesion.bearer-habilitado=true). El token solo sale en el cuerpo con la cabecera
 * X-Incidesec-Token-Mode: body, y solo entonces se acepta Authorization: Bearer (exento de Origin/CSRF). Solo Incidesec_test.
 */
class SesionLaboratorioIT extends IntegracionBase {

    private String cuerpo(UsuarioPrueba u) throws Exception {
        return JSON.writeValueAsString(Map.of("dominio", u.dominio(), "correo", u.correo(), "password", u.password()));
    }

    @Test
    void conLaCabeceraDeModoElLoginDevuelveElTokenOpacoYBearerFunciona() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        MvcResult r = login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer")).andReturn();
        String token = JSON.readTree(r.getResponse().getContentAsString()).get("accessToken").asString();
        assertEquals(43, token.length());
        assertTrue(!token.contains("."));
        assertTrue(r.getResponse().getHeaders("Set-Cookie").size() == 2, "la cookie tambien se emite");
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        // Bearer exento de Origin/CSRF
        mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    void sinLaCabeceraDeModoElTokenNuncaSaleEnElCuerpoYElLoginExigeOrigen() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(cuerpo(u)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ORIGEN_NO_PERMITIDO"));
        MvcResult r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).header("Origin", "http://localhost:5173")
                .content(cuerpo(u))).andExpect(status().isOk()).andReturn();
        JsonNode n = JSON.readTree(r.getResponse().getContentAsString());
        assertTrue(n.path("accessToken").isNull() || n.path("accessToken").isMissingNode());
    }

    @Test
    void unTokenOpacoAjenoOUnJwtComoBearerEs401() throws Exception {
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + "a".repeat(43))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.firma"))
                .andExpect(status().isUnauthorized());
    }
}
