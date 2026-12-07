package com.incidesec.backend.riesgos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * Propuesta de Nexo para un riesgo con el modelo REAL (Ollama local + qwen2.5:7b-instruct): el servidor devuelve enteros 1 a 5, nunca valor ni nivel, no guarda nada y,
 * al registrar la sugerencia, el servidor calcula el valor con la matriz. Se omite si Ollama no tiene el modelo o la base no tiene V13.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PropuestaRiesgoNexoRealIT extends IntegracionBase {

    static final String MODELO = "qwen2.5:7b-instruct";
    static String motivoOmision;

    @DynamicPropertySource
    static void llm(DynamicPropertyRegistry r) {
        r.add("incidesec.llm.habilitado", () -> "true");
        r.add("incidesec.llm.url", () -> "http://127.0.0.1:11434");
        r.add("incidesec.llm.protocolo", () -> "ollama");
        r.add("incidesec.llm.modelo", () -> MODELO);
        r.add("incidesec.llm.timeout-ms", () -> "180000");
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
    }

    @BeforeAll
    static void ollamaDisponible() {
        try {
            var r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:11434/api/tags")).timeout(Duration.ofSeconds(3)).build(), HttpResponse.BodyHandlers.ofString());
            if (!r.body().contains(MODELO)) motivoOmision = "Ollama no tiene " + MODELO;
        } catch (Exception e) {
            motivoOmision = "Ollama no responde en 127.0.0.1:11434";
        }
    }

    @Test
    void laSugerenciaEsEfimeraConEnterosDe1a5YElServidorCalculaElValor() throws Exception {
        Assumptions.assumeTrue(motivoOmision == null, () -> "omitida: " + motivoOmision);
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.riesgos_registro') IS NOT NULL", Boolean.class)), "V13 no esta aplicada en esta base");
        OrgPrueba org = crearOrg();
        UUID modelo = UUID.randomUUID();
        jdbc.update("INSERT INTO modelos_riesgo (id, organizacion_id, codigo, version_modelo, descripcion, criterios_probabilidad, criterios_impacto, vigente) VALUES (?, ?, 'FIXTURE_RR', 1, 'fixture', "
                + "'{\"1\":\"casi imposible\",\"3\":\"puede ocurrir en un ano\",\"5\":\"ocurre varias veces al mes\"}'::jsonb, '{\"1\":\"sin efecto\",\"3\":\"un dia sin trabajar\",\"5\":\"cierre del negocio\"}'::jsonb, true)", modelo, org.id());
        for (int p = 1; p <= 5; p++) {
            for (int i = 1; i <= 5; i++) {
                int v = p * i;
                jdbc.update("INSERT INTO matriz_riesgo_celdas VALUES (?, ?, ?, ?, ?, ?)", modelo, p, i, v, v <= 4 ? "BAJO" : v <= 9 ? "MEDIO" : v <= 16 ? "ALTO" : "CRITICO", 1);
            }
        }
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "RRNEXO", Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR, Permisos.IA_USAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR));
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.perfiles_riesgo') IS NOT NULL", Boolean.class))) {
            jdbc.update("INSERT INTO perfiles_riesgo (organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at, consentimiento_por, respuestas_cifradas,"
                    + " clave_version, creado_por, actualizado_por, finalizado_at, finalizado_por) VALUES (?, 1, 'fixture', 'FINALIZADO', 'fixture', now(), ?, ?, 'fixture', ?, ?, now(), ?)"
                    + " ON CONFLICT DO NOTHING", org.id(), u.id(), new byte[40], u.id(), u.id(), u.id());
        }
        String token = token(u);
        JsonNode inc = JSON.readTree(mvc.perform(post("/api/incidentes").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("titulo", "Servidor de archivos cifrado", "descripcion", "Desde las 08:00 los archivos de contabilidad aparecen con extension .locked y hay una nota de rescate en el escritorio. "
                        + "No hay copias de seguridad fuera de la oficina."))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        long antes = jdbc.queryForObject("SELECT count(*) FROM riesgos_registro WHERE organizacion_id = ?", Long.class, org.id());
        var res = mvc.perform(post("/api/riesgos/registro/propuesta-nexo").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("incidenteId", inc.get("id").asString(), "autorizo", true, "idioma", "es")))).andReturn().getResponse();
        assertEquals(200, res.getStatus(), res.getContentAsString());
        JsonNode r = JSON.readTree(res.getContentAsString());
        int p = r.get("probabilidad").asInt(), i = r.get("impacto").asInt();
        assertTrue(p >= 1 && p <= 5 && i >= 1 && i <= 5, "P e I deben ser enteros de 1 a 5");
        assertTrue(!r.has("valor") && !r.has("nivel"), "Nexo no calcula valor ni nivel");
        assertTrue(r.get("controles").size() <= 3);
        assertEquals(antes, jdbc.queryForObject("SELECT count(*) FROM riesgos_registro WHERE organizacion_id = ?", Long.class, org.id()), "la sugerencia no guarda ningun riesgo");
        // registrada por una persona: origen NEXO y el valor lo calcula el servidor (aunque el cliente envie otro)
        var reg = mvc.perform(post("/api/riesgos/registro").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of(
                "titulo", r.get("titulo").asString(), "amenaza", r.get("amenaza").asString(), "vulnerabilidad", r.get("vulnerabilidad").asString(), "consecuencia", r.get("consecuencia").asString(),
                "probabilidad", p, "impacto", i, "justificacion", r.get("justificacion").asString(), "sugeridoPorNexo", true, "valor", 1)))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        JsonNode creado = JSON.readTree(reg);
        assertEquals("NEXO", creado.get("origen").asString());
        assertEquals(p * i, creado.get("inherente").get("valor").asInt());
        assertEquals("PROPUESTO", creado.get("estado").asString());
        mvc.perform(get("/api/riesgos/registro/" + creado.get("id").asString()).header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        System.out.println("PROPUESTA-NEXO-REAL P=" + p + " I=" + i + " modelo=" + r.get("modelo").asString());
    }
}
