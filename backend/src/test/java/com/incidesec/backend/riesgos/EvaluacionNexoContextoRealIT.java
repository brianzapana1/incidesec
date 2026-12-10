package com.incidesec.backend.riesgos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.incidesec.backend.riesgos.repositorio.RegistroRiesgoRepositorio;
import com.incidesec.backend.riesgos.servicio.PerfilOrganizacionalService;
import com.incidesec.backend.riesgos.servicio.PerfilRiesgoService;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.RespuestaRequest;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * Valoracion preliminar de Nexo (Qwen REAL) con el contexto REAL que recibe: cuestionario organizacional finalizado (cifrado de verdad), criterios ordinales del documento academico, hechos
 * agregados del incidente (Wazuh estructurado, recurrencia, evaluaciones, acciones). Casos A-F de S116. Imprime el contexto, la propuesta y el tiempo; no fabrica datos del propietario: todo ocurre
 * en organizaciones desechables. Se omite sin Ollama.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class EvaluacionNexoContextoRealIT extends IntegracionBase {

    static final String MODELO = "qwen2.5:7b-instruct";
    static String motivoOmision;
    private static final String CLAVE = clave();
    private static final PerfilRiesgoService BANCO = new PerfilRiesgoService();
    private static final String CRIT_P = "{\"1\":\"Muy baja: evento excepcional o exposicion limitada\",\"2\":\"Baja: exposicion sin recurrencia relevante documentada\",\"3\":\"Media: exposicion observable o antecedentes ocasionales\","
            + "\"4\":\"Alta: indicadores repetidos o exposicion frecuente\",\"5\":\"Muy alta: exposicion persistente y multiples observaciones verificables\"}";
    private static final String CRIT_I = "{\"1\":\"Insignificante: sin efecto en activos ni procesos\",\"2\":\"Menor: afecta un activo no critico, recuperable de inmediato\",\"3\":\"Moderado: interrumpe un proceso o expone informacion interna\","
            + "\"4\":\"Mayor: afecta procesos criticos o informacion sensible\",\"5\":\"Critico: compromete la continuidad del negocio o informacion muy sensible\"}";

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry r) {
        r.add("incidesec.llm.habilitado", () -> "true");
        r.add("incidesec.llm.url", () -> "http://127.0.0.1:11434");
        r.add("incidesec.llm.protocolo", () -> "ollama");
        r.add("incidesec.llm.modelo", () -> MODELO);
        r.add("incidesec.llm.timeout-ms", () -> "180000");
        r.add("incidesec.integraciones.credenciales.clave", () -> CLAVE);
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
    }

    private static String clave() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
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

    @Autowired RegistroRiesgoRepositorio repo;
    @Autowired PerfilOrganizacionalService perfiles;

    private record Entorno(OrgPrueba org, UsuarioPrueba evaluador, String token, UUID categoria) {
    }

    private PerfilRequest completo() {
        Map<String, RespuestaRequest> m = new HashMap<>();
        for (int i = 0; i < 25; i++) {
            var r = BANCO.recorrido(new PerfilRequest(m));
            if (r.completo()) return new PerfilRequest(m);
            var it = r.items().stream().filter(x -> x.posicion().equals(r.siguiente())).findFirst().orElseThrow();
            m.put(it.posicion(), it.tipo().equals("TEXTO") ? new RespuestaRequest(it.varianteId(), List.of(), null) : new RespuestaRequest(it.varianteId(), List.of(it.opciones().get(Math.min(1, it.opciones().size() - 1))), null));
        }
        throw new AssertionError("recorrido sin terminar");
    }

    private Entorno entorno(boolean conCuestionario) throws Exception {
        OrgPrueba org = crearOrg();
        UUID modelo = UUID.randomUUID();
        jdbc.update("INSERT INTO modelos_riesgo (id, organizacion_id, codigo, version_modelo, descripcion, criterios_probabilidad, criterios_impacto, vigente) VALUES (?, ?, 'ACAD_5X5', 1, 'fixture', ?::jsonb, ?::jsonb, true)",
                modelo, org.id(), CRIT_P, CRIT_I);
        for (int p = 1; p <= 5; p++) {
            for (int i = 1; i <= 5; i++) {
                int v = p * i;
                jdbc.update("INSERT INTO matriz_riesgo_celdas VALUES (?, ?, ?, ?, ?, ?)", modelo, p, i, v, v <= 4 ? "BAJO" : v <= 9 ? "MEDIO" : v <= 16 ? "ALTO" : "CRITICO", 1);
            }
        }
        jdbc.update("INSERT INTO categorias_incidente (organizacion_id, codigo, nombre) VALUES (?, 'ACCESO_NO_AUTORIZADO', 'Acceso no autorizado')", org.id());
        jdbc.update("INSERT INTO categorias_incidente (organizacion_id, codigo, nombre) VALUES (?, 'MALWARE', 'Malware')", org.id());
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "EVN", Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR, Permisos.IA_USAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR));
        String token = token(u);
        if (conCuestionario) {
            UsuarioPrueba adm = crearUsuario(org, crearRol(org, "ADMIN", Permisos.ORGANIZACION_CONFIGURAR));
            String ta = token(adm);
            mvc.perform(post("/api/riesgos/perfil-organizacional/iniciar").header("Authorization", "Bearer " + ta).contentType(MediaType.APPLICATION_JSON)
                    .content(JSON.writeValueAsString(Map.of("acepto", true, "versionConsentimiento", PerfilOrganizacionalService.VERSION_CONSENTIMIENTO)))).andExpect(status().isOk());
            mvc.perform(post("/api/riesgos/perfil-organizacional/finalizar").header("Authorization", "Bearer " + ta).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(completo())))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("FINALIZADO"));
        }
        UUID cat = jdbc.queryForObject("SELECT id FROM categorias_incidente WHERE organizacion_id = ? AND codigo = 'ACCESO_NO_AUTORIZADO'", UUID.class, org.id());
        return new Entorno(org, u, token, cat);
    }

    private UUID incidente(Entorno e, String titulo, String descripcion, UUID categoria) throws Exception {
        Map<String, Object> cuerpo = new HashMap<>(Map.of("titulo", titulo, "descripcion", descripcion));
        if (categoria != null) cuerpo.put("categoriaId", categoria.toString());
        JsonNode j = JSON.readTree(mvc.perform(post("/api/incidentes").header("Authorization", "Bearer " + e.token()).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        return UUID.fromString(j.get("id").asString());
    }

    /** Senal Wazuh asociada al incidente, minutos antes de ahora (campos estructurados reales). */
    private void senal(Entorno e, UUID inc, int hace, String evento, String regla, int nivel, String agente, String cuenta, String amenaza) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO senales (id, organizacion_id, fuente_tipo, identificador_externo, titulo, descripcion, fecha_evento, severidad_tecnica, estado) VALUES (?, ?, 'WAZUH', ?, ?, 'x', now() - make_interval(mins => ?), ?, 'ASOCIADA')",
                id, e.org().id(), "ext-" + id, "Wazuh regla " + regla, hace, nivel * 100 / 15);
        jdbc.update("INSERT INTO senales_wazuh (organizacion_id, senal_id, fuente_id, wazuh_alert_id, wazuh_rule_id, wazuh_rule_level, wazuh_agent_id, wazuh_agent_name, windows_event_id, defender_amenaza, detalle_tecnico)"
                + " VALUES (?, ?, NULL, ?, ?, ?, '001', ?, ?, ?, " + (cuenta == null ? "'{}'::jsonb" : "jsonb_build_object('cuentaHash', ?::text, 'tipoLogon', '2')") + ")",
                cuenta == null ? new Object[] { e.org().id(), id, "al-" + id, regla, nivel, agente, evento, amenaza } : new Object[] { e.org().id(), id, "al-" + id, regla, nivel, agente, evento, amenaza, cuenta });
        jdbc.update("INSERT INTO incidente_senal (organizacion_id, incidente_id, senal_id, vinculada_por, vinculada_at, motivo) VALUES (?, ?, ?, ?, now(), 'prueba')", e.org().id(), inc, id, e.evaluador().id());
    }

    private void previos(Entorno e, int n) throws Exception {
        for (int k = 1; k <= n; k++) {
            UUID p = incidente(e, "Intentos fallidos de autenticacion (episodio previo " + k + ")", "Episodio anterior independiente del mismo equipo.", e.categoria());
            for (int s = 0; s < 5; s++) senal(e, p, 60 * 24 * 10 * k + s, "4625", "60122", 5, "windows-escritorio", "aaaaaaaaaaaaaaaa", null);
            jdbc.update("UPDATE incidentes SET abierto_at = now() - make_interval(days => ?), estado = 'CERRADO', cerrado_at = now() - make_interval(days => ? - 1) WHERE id = ?", 10 * k, 10 * k, p);
        }
    }

    private String caso(String nombre, Entorno e, UUID inc, boolean esperarOk) throws Exception {
        System.out.println("\n=========== CASO " + nombre + " ===========");
        System.out.println("-- HECHOS DEL INCIDENTE QUE RECIBE NEXO:\n" + repo.contextoHechos(e.org().id(), inc));
        String perfil = perfiles.contextoVigente(e.org().id()).orElse("(sin cuestionario legible)");
        System.out.println("-- CUESTIONARIO (resumen que recibe, " + perfil.length() + " caracteres): " + perfil.replace('\n', ' ').substring(0, Math.min(600, perfil.length())) + " ...");
        long t0 = System.nanoTime();
        var res = mvc.perform(post("/api/riesgos/registro/evaluacion-nexo").header("Authorization", "Bearer " + e.token()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("incidenteId", inc.toString(), "autorizo", true, "idioma", "es")))).andReturn().getResponse();
        double s = (System.nanoTime() - t0) / 1e9;
        System.out.printf("-- RESPUESTA %d en %.1f s: %s%n", res.getStatus(), s, res.getContentAsString().replace('\n', ' '));
        if (esperarOk) assertEquals(200, res.getStatus(), res.getContentAsString());
        return res.getContentAsString();
    }

    @Test
    void valoracionPreliminarConContextoRealEnLosCasosAaF() throws Exception {
        Assumptions.assumeTrue(motivoOmision == null, () -> "omitida: " + motivoOmision);
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.perfiles_riesgo') IS NOT NULL", Boolean.class)), "V12 no aplicada");
        // A: fallos de autenticacion relacionados (un solo episodio), cuestionario finalizado
        Entorno a = entorno(true);
        UUID ia = incidente(a, "Alerta Wazuh: Wazuh regla 60122: Logon Failure - Unknown user or bad password", "Incidente creado AUTOMATICAMENTE a partir de evidencia tecnica de Wazuh. Criterio FALLOS_AUTENTICACION_REPETIDOS: 6 fallos de inicio de sesion (evento 4625) del agente windows-escritorio en 10 minutos.", a.categoria());
        for (int k = 0; k < 6; k++) senal(a, ia, 9 - k, "4625", "60122", 5, "windows-escritorio", "bbbbbbbbbbbbbbbb", null);
        JsonNode ra = JSON.readTree(caso("A (autenticacion, un episodio)", a, ia, true));
        // B: equivalente con antecedentes recurrentes documentados (3 episodios previos del mismo equipo)
        Entorno b = entorno(true);
        UUID ib = incidente(b, "Alerta Wazuh: Wazuh regla 60122: Logon Failure - Unknown user or bad password", "Incidente creado AUTOMATICAMENTE a partir de evidencia tecnica de Wazuh. Criterio FALLOS_AUTENTICACION_REPETIDOS: 6 fallos de inicio de sesion (evento 4625) del agente windows-escritorio en 10 minutos.", b.categoria());
        previos(b, 3);
        for (int k = 0; k < 6; k++) senal(b, ib, 9 - k, "4625", "60122", 5, "windows-escritorio", "bbbbbbbbbbbbbbbb", null);
        JsonNode rb = JSON.readTree(caso("B (autenticacion con antecedentes recurrentes)", b, ib, true));
        // C: EICAR (deteccion 1116 + cuarentena 1117)
        Entorno c = entorno(true);
        UUID mal = jdbc.queryForObject("SELECT id FROM categorias_incidente WHERE organizacion_id = ? AND codigo = 'MALWARE'", UUID.class, c.org().id());
        UUID ic = incidente(c, "Alerta Wazuh: Windows Defender detecto una amenaza", "Incidente creado AUTOMATICAMENTE por evidencia tecnica de Wazuh: Windows Defender informo la amenaza Virus:DOS/EICAR_Test_File en el agente windows-escritorio y aplico cuarentena. EICAR es un archivo de prueba inofensivo.", mal);
        senal(c, ic, 3, "1116", "62123", 12, "windows-escritorio", null, "Virus:DOS/EICAR_Test_File");
        senal(c, ic, 2, "1117", "62124", 3, "windows-escritorio", null, "Virus:DOS/EICAR_Test_File");
        JsonNode rc = JSON.readTree(caso("C (EICAR 1116 + cuarentena 1117)", c, ic, true));
        // D: incidente manual con informacion suficiente
        Entorno d = entorno(true);
        UUID id = incidente(d, "Correo fraudulento abierto por contabilidad", "La contadora abrio un correo que simulaba ser del banco y escribio la clave de la banca en linea en una pagina falsa. Se cambio la clave ese mismo dia y el banco no reporto movimientos extranos. El equipo no tiene copias de respaldo recientes del sistema contable.", d.categoria());
        JsonNode rd = JSON.readTree(caso("D (manual con informacion suficiente)", d, id, true));
        // E: informacion verdaderamente insuficiente
        Entorno e = entorno(true);
        UUID ie = incidente(e, "Revisar", "Algo raro.", null);
        JsonNode re = JSON.readTree(caso("E (informacion insuficiente)", e, ie, true));
        // F: organizacion sin cuestionario finalizado: bloqueo del servidor, sin llamar a Nexo
        Entorno f = entorno(false);
        UUID iff = incidente(f, "Intentos fallidos", "Seis fallos.", f.categoria());
        long t0 = System.nanoTime();
        var rf = mvc.perform(post("/api/riesgos/registro/evaluacion-nexo").header("Authorization", "Bearer " + f.token()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("incidenteId", iff.toString(), "autorizo", true, "idioma", "es")))).andReturn().getResponse();
        System.out.printf("%n=========== CASO F (sin cuestionario) ===========%nRESPUESTA %d en %.1f s: %s%n", rf.getStatus(), (System.nanoTime() - t0) / 1e9, rf.getContentAsString());
        assertEquals(409, rf.getStatus());
        // resumen
        for (var r : List.of(Map.entry("A", ra), Map.entry("B", rb), Map.entry("C", rc), Map.entry("D", rd), Map.entry("E", re))) {
            System.out.println("RESUMEN " + r.getKey() + ": P=" + r.getValue().path("probabilidad") + " I=" + r.getValue().path("impacto") + " faltantes=" + r.getValue().path("faltantes").size());
        }
        assertNotNull(ra.get("justificacion"));
        assertTrue(!ra.path("probabilidad").isNull() && !ra.path("impacto").isNull(), "A: debe valorar ambas dimensiones con fundamento razonable");
        assertTrue(!rb.path("probabilidad").isNull() && !rb.path("impacto").isNull(), "B: debe valorar ambas dimensiones");
        assertTrue(!rd.path("probabilidad").isNull() && !rd.path("impacto").isNull(), "D: debe valorar ambas dimensiones");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_riesgo WHERE organizacion_id = ?", Long.class, a.org().id()), "la sugerencia no registra nada");
    }
}
