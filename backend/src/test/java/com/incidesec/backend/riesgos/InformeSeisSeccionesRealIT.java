package com.incidesec.backend.riesgos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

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
 * Borrador completo del informe con Qwen REAL: las seis secciones que genera la interfaz para UN incidente (antecedentes, alcance, objetivos, parrafo, solucion, recomendaciones), una a la vez
 * como hace el cliente, midiendo cada una. No guarda nada. Se omite sin Ollama. Imprime los tiempos (S114).
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InformeSeisSeccionesRealIT extends IntegracionBase {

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
    void lasSeisSeccionesSeGeneranConQwenRealYSeMideCadaUna() throws Exception {
        Assumptions.assumeTrue(motivoOmision == null, () -> "omitida: " + motivoOmision);
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "RINF6", Permisos.RIESGOS_LEER, Permisos.IA_USAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR));
        String token = token(u);
        JsonNode inc = JSON.readTree(mvc.perform(post("/api/incidentes").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("titulo", "Alerta Wazuh: Windows Defender detecto una amenaza (EICAR de prueba)",
                        "descripcion", "Incidente creado automaticamente a partir de evidencia tecnica de Wazuh. Windows Defender informo la amenaza Virus:DOS/EICAR_Test_File en el agente windows-escritorio; "
                                + "el antivirus aplico cuarentena. EICAR es un archivo de prueba inofensivo; el incidente esta pendiente de revision humana.")))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        long total0 = System.nanoTime();
        StringBuilder resumen = new StringBuilder();
        int completadas = 0;
        for (String seccion : List.of("antecedentes", "alcance", "objetivos", "parrafo", "solucion", "recomendaciones")) {
            long t0 = System.nanoTime();
            var res = mvc.perform(post("/api/riesgos/registro/redaccion-nexo").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .content(JSON.writeValueAsString(Map.of("incidenteIds", List.of(inc.get("id").asString()), "seccion", seccion, "autorizo", true, "idioma", "es")))).andReturn().getResponse();
            double seg = (System.nanoTime() - t0) / 1e9;
            assertEquals(200, res.getStatus(), seccion + ": " + res.getContentAsString());
            JsonNode r = JSON.readTree(res.getContentAsString());
            String texto = r.get("texto").asString();
            assertTrue(texto.length() >= 60, seccion + " demasiado corto");
            completadas++;
            resumen.append(String.format("%s=%.1fs(%d car., %s) ", seccion, seg, texto.length(), r.get("modelo").asString()));
            System.out.println("SECCION " + seccion + ": " + texto.replaceAll("\\s+", " "));
        }
        System.out.printf("SEIS-SECCIONES-REAL: completadas=%d/6 total=%.1fs %s%n", completadas, (System.nanoTime() - total0) / 1e9, resumen);
        assertEquals(6, completadas);
    }
}
