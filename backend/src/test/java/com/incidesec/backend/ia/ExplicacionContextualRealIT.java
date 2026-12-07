package com.incidesec.backend.ia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
 * Nexo contextual con el modelo REAL (Ollama local + qwen2.5:7b-instruct). Pide las explicaciones que el propietario probo a mano (politica con la casilla de IA marcada y
 * sin marcar, Advertir con IA, detalle tecnico SMTP del correo observado, eventos de Windows 1001 y 4625, idioma ingles, datos ausentes) y deja la transcripcion en
 * target/bateria-nexo-contextual.md para revision humana. Las aserciones comprueban comportamiento (fragmentos reales, sin conversacion, sin marcas internas, sin la negativa
 * «no hay una seccion»), no la calidad del texto. Se omite si Ollama no tiene el modelo.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExplicacionContextualRealIT extends IntegracionBase {

    static final String MODELO = "qwen2.5:7b-instruct";
    static String motivoOmision;

    @DynamicPropertySource
    static void llm(DynamicPropertyRegistry r) {
        r.add("incidesec.llm.habilitado", () -> "true");
        r.add("incidesec.llm.url", () -> "http://127.0.0.1:11434");
        r.add("incidesec.llm.protocolo", () -> "ollama");
        r.add("incidesec.llm.modelo", () -> MODELO);
        r.add("incidesec.llm.timeout-ms", () -> "180000");
        r.add("incidesec.llm.max-explicaciones", () -> "100");
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
    }

    @BeforeAll
    static void ollamaDisponible() {
        try {
            var r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:11434/api/tags")).timeout(Duration.ofSeconds(3)).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (!r.body().contains(MODELO)) motivoOmision = "Ollama no tiene " + MODELO;
        } catch (Exception e) {
            motivoOmision = "Ollama no responde en 127.0.0.1:11434";
        }
    }

    private UUID senal(UsuarioPrueba u, String tipo, String titulo, String descripcion, int severidad) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO senales (id, organizacion_id, fuente_tipo, identificador_externo, titulo, descripcion, fecha_evento, severidad_tecnica, estado) "
                + "VALUES (?, ?, ?, ?, ?, ?, now(), ?, 'PENDIENTE')", id, u.orgId(), tipo, "ext-" + id, titulo, descripcion, severidad);
        return id;
    }

    @Test
    void bateriaDeExplicaciones() throws Exception {
        Assumptions.assumeTrue(motivoOmision == null, () -> "omitida: " + motivoOmision);
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "CTXREAL", Permisos.IA_USAR, Permisos.FUENTES_LEER, Permisos.SENALES_LEER, Permisos.INCIDENTES_LEER, Permisos.RIESGOS_LEER));
        String token = token(u);

        UUID correo = senal(u, "CORREO", "Correo recibido por el servidor SMTP", null, 10);
        jdbc.update("INSERT INTO senales_correo (organizacion_id, senal_id, smtp_queue_id, smtp_sesion_id, remitente, destinatario, accion_smtp, estado_relay, resultado_spf, resultado_dkim, resultado_dmarc, "
                + "motivo_tecnico, referencia_log, simbolos_rspamd) VALUES (?, ?, '0FXS6UZVWBI0V3FQHSAI', 's-7781', 'proveedor@empresa.test', 'buzon@lab.invalid', 'ENTREGAR', 'ENTREGADO', "
                + "'NONE', 'NONE', 'NONE', 'entrega normal', 'smtp.log:1042', '[\"ISC_SIN_DATE\"]'::jsonb)", u.orgId(), correo);
        UUID w1001 = senal(u, "WAZUH", "Windows Error Reporting", null, 27);
        jdbc.update("INSERT INTO senales_wazuh (organizacion_id, senal_id, wazuh_alert_id, wazuh_rule_id, wazuh_rule_level, wazuh_agent_id, wazuh_agent_name, windows_event_id, windows_channel) "
                + "VALUES (?, ?, ?, '60608', 4, '001', 'DESKTOP-LAB', '1001', 'Application')", u.orgId(), w1001, "al-" + w1001);
        UUID w4625 = senal(u, "WAZUH", "Intento de inicio de sesion fallido", null, 33);
        jdbc.update("INSERT INTO senales_wazuh (organizacion_id, senal_id, wazuh_alert_id, wazuh_rule_id, wazuh_rule_level, wazuh_agent_id, wazuh_agent_name, windows_event_id, windows_channel) "
                + "VALUES (?, ?, ?, '60122', 5, '001', 'DESKTOP-LAB', '4625', 'Security')", u.orgId(), w4625, "al-" + w4625);

        record Caso(String nombre, Map<String, Object> cuerpo) {
        }
        List<Caso> casos = new ArrayList<>();
        casos.add(new Caso("Crear politica: Retener, casilla IA SIN marcar", Map.of("tema", "politicas", "idioma", "es", "formulario",
                Map.of("modo", "crear", "paso", "1", "accion", "RETENER", "casillaIaMarcada", "no", "iaAdmitidaParaEstaAccion", "sí", "retenerSospechosos", "sí", "retenerAltos", "sí", "remitentesIndicados", "0", "estado", "borrador sin guardar"))));
        casos.add(new Caso("Crear politica: Retener, casilla IA MARCADA", Map.of("tema", "politicas", "idioma", "es", "formulario",
                Map.of("modo", "crear", "paso", "1", "accion", "RETENER", "casillaIaMarcada", "sí", "iaAdmitidaParaEstaAccion", "sí", "retenerSospechosos", "sí", "retenerAltos", "sí", "remitentesIndicados", "0", "estado", "borrador sin guardar"))));
        casos.add(new Caso("Crear politica: Permitir con IA", Map.of("tema", "politicas", "idioma", "es", "formulario",
                Map.of("modo", "crear", "paso", "1", "accion", "ENTREGAR", "casillaIaMarcada", "sí", "iaAdmitidaParaEstaAccion", "sí", "remitentesIndicados", "2", "estado", "borrador sin guardar"))));
        casos.add(new Caso("Crear politica: Advertir (IA no disponible)", Map.of("tema", "politicas", "idioma", "es", "formulario",
                Map.of("modo", "crear", "paso", "1", "accion", "ADVERTIR", "casillaIaMarcada", "no", "iaAdmitidaParaEstaAccion", "no", "estado", "borrador sin guardar"))));
        casos.add(new Caso("Detalle tecnico del correo (registro del propietario)", Map.of("tema", "correoTecnico", "tipoRecurso", "SENAL", "recursoId", correo.toString(), "idioma", "es")));
        casos.add(new Caso("Detalle tecnico del correo (ingles)", Map.of("tema", "correoTecnico", "tipoRecurso", "SENAL", "recursoId", correo.toString(), "idioma", "en")));
        casos.add(new Caso("Wazuh evento 1001", Map.of("tema", "wazuhTecnico", "tipoRecurso", "SENAL", "recursoId", w1001.toString(), "idioma", "es")));
        casos.add(new Caso("Wazuh evento 4625", Map.of("tema", "wazuhTecnico", "tipoRecurso", "SENAL", "recursoId", w4625.toString(), "idioma", "es")));
        casos.add(new Caso("SPF/DKIM/DMARC general", Map.of("tema", "autenticacionCorreo", "idioma", "es")));
        casos.add(new Caso("Riesgos (seccion general)", Map.of("tema", "riesgos", "idioma", "es")));
        casos.add(new Caso("Dato ausente: recurso inexistente", Map.of("tema", "procedencia", "tipoRecurso", "SENAL", "recursoId", UUID.randomUUID().toString(), "idioma", "es")));

        long conversaciones = jdbc.queryForObject("SELECT count(*) FROM conversaciones_ia WHERE organizacion_id = ?", Long.class, u.orgId());
        StringBuilder md = new StringBuilder("# Bateria Nexo contextual (modelo real " + MODELO + ")\n\n");
        Map<String, Long> tiempos = new LinkedHashMap<>();
        for (Caso c : casos) {
            long t0 = System.currentTimeMillis();
            String cuerpo = mvc.perform(post("/api/ia/contexto/explicar").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .content(JSON.writeValueAsString(c.cuerpo()))).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            long ms = System.currentTimeMillis() - t0;
            tiempos.put(c.nombre(), ms);
            int fragmentos = 0;
            String fin = null;
            for (String linea : cuerpo.split("\n")) {
                if (linea.isBlank()) continue;
                JsonNode e = JSON.readTree(linea);
                if ("fragmento".equals(e.path("tipo").asString())) fragmentos++;
                if ("fin".equals(e.path("tipo").asString())) fin = e.path("texto").asString();
            }
            md.append("## ").append(c.nombre()).append("\n\n_").append(ms).append(" ms, ").append(fragmentos).append(" fragmentos_\n\n").append(fin == null ? "(SIN FIN) " + cuerpo : fin).append("\n\n");
            assertTrue(fin != null && fin.length() > 40, c.nombre() + ": sin texto final: " + cuerpo);
            assertTrue(fragmentos > 1, c.nombre() + ": no llego por fragmentos reales");
            assertFalse(fin.contains("[contexto interno]"), c.nombre() + ": marca interna visible");
            assertFalse(fin.toLowerCase().contains("no hay una sección llamada") || fin.toLowerCase().contains("no hay una seccion llamada"), c.nombre() + ": negativa de seccion");
            assertFalse(fin.toLowerCase().contains("qwen") || fin.toLowerCase().contains("ollama"), c.nombre() + ": nombra el modelo");
        }
        assertEquals(conversaciones, (long) jdbc.queryForObject("SELECT count(*) FROM conversaciones_ia WHERE organizacion_id = ?", Long.class, u.orgId()), "no se crean conversaciones");
        assertEquals((long) casos.size(), (long) jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'NEXO_EXPLICACION_CONTEXTUAL'", Long.class, u.orgId()));
        md.append("## Tiempos (ms)\n\n").append(tiempos).append('\n');
        Files.writeString(Path.of("target", "bateria-nexo-contextual.md"), md.toString(), StandardCharsets.UTF_8);
    }

    /** S91: explicacion POR CAMPO con el modelo real. Titulos y orden los pone el servidor; el modelo explica cada campo y cierra con el resumen. Transcripcion en target/nexo-por-campos.md. */
    @Test
    void explicacionPorCamposConModeloReal() throws Exception {
        Assumptions.assumeTrue(motivoOmision == null, () -> "omitida: " + motivoOmision);
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "CTXCAMPOS", Permisos.IA_USAR, Permisos.SENALES_LEER));
        String token = token(u);
        UUID correo = senal(u, "CORREO", "Correo recibido por el servidor SMTP", null, 10);
        jdbc.update("INSERT INTO senales_correo (organizacion_id, senal_id, smtp_queue_id, smtp_sesion_id, remitente, destinatario, accion_smtp, codigo_respuesta_smtp, estado_relay, resultado_spf, resultado_dkim, resultado_dmarc, "
                + "motivo_tecnico, referencia_log, simbolos_rspamd) VALUES (?, ?, 'PD9VHYYZBUCCF4Q60SM6', 's-1', 'proveedor@empresa-externa.test', 'admin@laboratorio-a.test', 'RETENER', 250, 'NO_APLICA', "
                + "'NONE', 'NONE', 'NONE', 'politica', 'smtp.log:1', '[]'::jsonb)", u.orgId(), correo);
        List<String[]> campos = List.of(new String[] { "resultadoSpf", "SPF" }, new String[] { "resultadoDkim", "DKIM" }, new String[] { "accionSmtp", "Acción SMTP ejecutada" },
                new String[] { "estadoRelay", "Estado de relay" }, new String[] { "smtpQueueId", "Cola SMTP" }, new String[] { "codigoRespuestaSmtp", "Código SMTP" }, new String[] { "campoInexistente", "Campo ausente" });
        List<Map<String, String>> lista = new ArrayList<>();
        for (String[] c : campos) lista.add(Map.of("clave", c[0], "etiqueta", c[1]));
        Map<String, Object> peticion = new LinkedHashMap<>();
        peticion.put("tema", "correoTecnico");
        peticion.put("tipoRecurso", "SENAL");
        peticion.put("recursoId", correo.toString());
        peticion.put("idioma", "es");
        peticion.put("campos", lista);
        String cuerpo = mvc.perform(post("/api/ia/contexto/explicar").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(peticion))).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String fin = null;
        for (String linea : cuerpo.split("\n")) {
            if (linea.isBlank()) continue;
            JsonNode e = JSON.readTree(linea);
            if ("fin".equals(e.path("tipo").asString())) fin = e.path("texto").asString();
        }
        Files.writeString(Path.of("target", "nexo-por-campos.md"), fin == null ? cuerpo : fin, StandardCharsets.UTF_8);
        assertTrue(fin != null, "sin texto final: " + cuerpo);
        int pos = -1;
        for (String t : List.of("**SPF — NONE**", "**DKIM — NONE**", "**Acción SMTP ejecutada — RETENER**", "**Estado de relay — NO_APLICA**", "**Cola SMTP — PD9VHYYZBUCCF4Q60SM6**", "**Código SMTP — 250**",
                "**Campo ausente — sin dato**", "**En resumen**")) {
            int i = fin.indexOf(t);
            assertTrue(i > pos, "falta o desordenado: " + t);
            pos = i;
        }
        assertFalse(fin.contains("@@"), "marca de separacion visible");
        assertFalse(fin.toLowerCase().contains("rspamd"), "menciona Rspamd");
    }
}
