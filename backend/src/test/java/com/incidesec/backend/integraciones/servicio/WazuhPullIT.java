package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;

import com.incidesec.backend.agentes.repositorio.AgenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.JsonNode;

/**
 * Cliente PULL de Wazuh de extremo a extremo contra Incidesec_test y un SIMULADOR HTTPS local (no es Wazuh real ni lo instala):
 * paginacion, incremental, deduplicacion, agente no aprobado, estado de agentes, aislamiento, credencial ligada, SSRF y que nunca
 * crea incidentes ni evaluaciones de riesgo.
 */
class WazuhPullIT extends IntegracionBase {

    @TempDir
    Path dir;
    @Autowired FuenteRepositorio fuentes;
    @Autowired IngestaRepositorio ingestaRepo;
    @Autowired IngestaService ingesta;
    @Autowired AgenteRepositorio agentes;
    @Autowired AuditoriaService auditoria;

    private SimuladorWazuh sim;
    private OrgPrueba org;
    private UsuarioPrueba admin;
    private UUID fuenteId;
    private final Map<String, String> entorno = new HashMap<>();
    /** Alerta del simulador: clave de orden (timestamp ms, id) como en el Indexer. */
    private record Doc(long ms, String id, String agente, String json) {
    }

    private final List<Doc> alertas = java.util.Collections.synchronizedList(new ArrayList<>());
    private volatile int estadoIndexer = 200;
    /** Simula un Indexer que NO respeta el filtro agent.id (defensa en profundidad: el servicio debe rechazar igual). */
    private volatile boolean ignorarFiltroAgentes;
    private volatile java.util.concurrent.CountDownLatch retener;
    private final java.util.concurrent.CountDownLatch dentro = new java.util.concurrent.CountDownLatch(1);

    private void agregar(String id, String agente, Instant t) {
        alertas.add(new Doc(t.toEpochMilli(), id, agente, alerta(id, agente, t)));
    }

    private static int comparar(long ms, String id, long ms2, String id2) {
        return ms != ms2 ? Long.compare(ms, ms2) : id.compareTo(id2);
    }

    private static String basic(String u, String p) {
        return "Basic " + Base64.getEncoder().encodeToString((u + ":" + p).getBytes(StandardCharsets.UTF_8));
    }

    private static String alerta(String id, String agente, Instant t) {
        return """
                {"timestamp":"%s","id":"%s","rule":{"level":7,"description":"Inicio de sesion fallido (SINTETICO)","id":"60122"},
                 "agent":{"id":"%s","name":"PC-%s"},"full_log":"NO DEBE GUARDARSE"}""".formatted(t, id, agente, agente);
    }

    @BeforeEach
    void preparar() throws Exception {
        org = crearOrg();
        admin = crearUsuario(org);
        fuenteId = jdbc.queryForObject("""
                INSERT INTO fuentes_integracion (organizacion_id, tipo, clave, nombre, modo, endpoint_publico, configuracion_no_secreta, referencia_secreto,
                       activa, intervalo_segundos)
                VALUES (?, 'WAZUH', ?, 'Wazuh simulado', 'PULL', 'https://wazuh-sim.lab:9200', ?::jsonb, 'env:INCIDESEC_WAZUH_CRED_IDX', true, 300) RETURNING id
                """, UUID.class, org.id(), "wazuh-sim-" + aleatorio(),
                "{\"managerUrl\":\"https://wazuh-sim.lab:55000\",\"managerReferencia\":\"env:INCIDESEC_WAZUH_CRED_MGR\"}");
        jdbc.update("""
                INSERT INTO agentes_wazuh (organizacion_id, fuente_id, wazuh_agent_id, nombre_equipo, estado_vinculacion, solicitado_por, aprobado_por, aprobado_at)
                VALUES (?, ?, '001', 'PC-001', 'APROBADO', ?, ?, now())
                """, org.id(), fuenteId, admin.id(), admin.id());
        jdbc.update("INSERT INTO agentes_wazuh (organizacion_id, fuente_id, wazuh_agent_id, nombre_equipo, solicitado_por) VALUES (?, ?, '002', 'PC-002', ?)",
                org.id(), fuenteId, admin.id());
        entorno.put("INCIDESEC_WAZUH_CRED_IDX", "{\"organizacion\":\"%s\",\"destino\":\"wazuh-sim.lab:9200\",\"usuario\":\"lector\",\"password\":\"pw-idx-sintetica\"}".formatted(org.id()));
        entorno.put("INCIDESEC_WAZUH_CRED_MGR", "{\"organizacion\":\"%s\",\"destino\":\"wazuh-sim.lab:55000\",\"usuario\":\"api-ro\",\"password\":\"pw-mgr-sintetica\"}".formatted(org.id()));

        Instant base = Instant.now().minusSeconds(3600);
        for (int i = 0; i < 125; i++) {
            String agente = i == 5 ? "099" : i == 7 ? "002" : "001"; // 099 no existe; 002 solo SOLICITADO
            // 95..104 comparten timestamp: el borde de pagina (100) cae dentro de un empate y se desempata por id
            agregar("a-%03d".formatted(i), agente, base.plusSeconds(i >= 95 && i <= 104 ? 95 : i));
        }
        alertas.add(alertas.get(50)); // re-entrega identica de a-050 (mismo timestamp e id)

        sim = new SimuladorWazuh(dir, SimuladorWazuh.HOST);
        sim.ruta("/wazuh-alerts-*/_search", (ex, cuerpo) -> {
            if (estadoIndexer != 200) { SimuladorWazuh.json(ex, estadoIndexer, "{}"); return; }
            if (!basic("lector", "pw-idx-sintetica").equals(ex.getRequestHeaders().getFirst("Authorization"))) { SimuladorWazuh.json(ex, 401, "{}"); return; }
            JsonNode q = JSON.readTree(cuerpo);
            if (retener != null) { dentro.countDown(); try { retener.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
            List<Doc> orden;
            synchronized (alertas) { orden = new ArrayList<>(alertas); }
            orden.sort((x, y) -> comparar(x.ms(), x.id(), y.ms(), y.id()));
            JsonNode sa = q.path("search_after");
            // Contrato del servicio: bool.filter con terms agent.id y range timestamp en epoch_millis; bool.must_not con terms id.
            java.util.Set<String> agentesQ = new java.util.HashSet<>();
            java.util.Set<String> excluidos = new java.util.HashSet<>();
            long[] rango = {Long.MIN_VALUE, Long.MAX_VALUE};
            for (JsonNode fl : q.path("query").path("bool").path("filter")) {
                fl.path("terms").path("agent.id").forEach(x -> agentesQ.add(x.asString()));
                JsonNode r = fl.path("range").path("timestamp");
                if (!r.isMissingNode()) {
                    assertEquals("epoch_millis", r.path("format").asString(), "rango en epoch_millis");
                    if (r.has("gte")) rango[0] = r.get("gte").asLong();
                    if (r.has("lte")) rango[1] = r.get("lte").asLong();
                }
            }
            q.path("query").path("bool").path("must_not").forEach(m -> m.path("terms").path("id").forEach(x -> excluidos.add(x.asString())));
            StringBuilder hits = new StringBuilder();
            int n = 0;
            for (Doc d : orden) {
                if (d.ms() < rango[0] || d.ms() > rango[1] || excluidos.contains(d.id()) || (!ignorarFiltroAgentes && !agentesQ.contains(d.agente()))
                        || (sa.isArray() && comparar(d.ms(), d.id(), sa.get(0).asLong(), sa.get(1).asString()) <= 0)) continue;
                if (n++ == q.get("size").asInt()) break;
                if (hits.length() > 0) hits.append(',');
                hits.append("{\"_id\":\"doc-").append(d.id()).append("\",\"_source\":").append(d.json()).append(",\"sort\":[").append(d.ms())
                        .append(",\"").append(d.id()).append("\"]}");
            }
            SimuladorWazuh.json(ex, 200, "{\"hits\":{\"hits\":[" + hits + "]}}");
        });
        sim.ruta("/security/user/authenticate", (ex, c) -> SimuladorWazuh.json(ex, basic("api-ro", "pw-mgr-sintetica").equals(ex.getRequestHeaders().getFirst("Authorization"))
                ? 200 : 401, "{\"data\":{\"token\":\"tok.sintetico.123456\"}}"));
        sim.ruta("/agents", (ex, c) -> SimuladorWazuh.json(ex, "Bearer tok.sintetico.123456".equals(ex.getRequestHeaders().getFirst("Authorization")) ? 200 : 401, """
                {"data":{"affected_items":[{"id":"001","status":"active","lastKeepAlive":"2026-11-12T10:00:00+00:00"},
                 {"id":"002","status":"active","lastKeepAlive":"2026-11-12T10:00:00+00:00"},{"id":"099","status":"disconnected"}]}}"""));
    }

    @AfterEach
    void cerrar() {
        if (sim != null) sim.close();
    }

    private WazuhPullService servicio(boolean habilitado) throws Exception {
        return new WazuhPullService(habilitado, fuentes, ingestaRepo, ingesta, agentes, auditoria, SimuladorWazuh.destinos(), sim.cliente(), entorno::get,
                Clock.systemUTC(), new VinculacionWazuh(fuentes, new AsignacionesWazuh(org.id() + "@" + SimuladorWazuh.HOST + ":9200=001|002")), WazuhPullService.AlmacenCredenciales.NINGUNO);
    }

    private UsuarioAutenticado actor(UsuarioPrueba u) {
        return new UsuarioAutenticado(u.id(), u.orgId(), UUID.randomUUID(), u.correo(), "Admin");
    }

    private String codigo(org.junit.jupiter.api.function.Executable e) {
        return assertThrows(ApiException.class, e).getCodigo();
    }

    private int contar(String sql) {
        return jdbc.queryForObject(sql, Integer.class, org.id());
    }

    @Test
    void sondeoPaginadoIncrementalDeduplicadoSoloDeAgentesAprobadosYSinIncidentes() throws Exception {
        WazuhPullService s = servicio(true);
        int incidentesAntes = contar("SELECT count(*) FROM incidentes WHERE organizacion_id = ?");
        var r = s.sondear(actor(admin), fuenteId);
        assertEquals(2, r.paginas());
        assertEquals(124, r.recibidas(), "099 y 002 (no aprobado) ni se descargan: la consulta filtra por agentes aprobados");
        assertEquals(0, r.rechazadas());
        assertEquals(1, r.duplicadas(), "a-050 re-entregada");
        assertEquals(123, r.registradas());
        assertFalse(r.hayMas());
        assertEquals("ACTUALIZADO", r.agentes());
        assertEquals(1, r.agentesActualizados(), "solo el agente aprobado");

        assertEquals(123, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_tipo = 'WAZUH'"));
        assertEquals(123, contar("SELECT count(*) FROM senales_wazuh WHERE organizacion_id = ? AND wazuh_agent_id = '001'"));
        assertEquals(0, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_tipo = 'WAZUH' AND payload_original::text LIKE '%NO DEBE GUARDARSE%'"));
        assertEquals(incidentesAntes, contar("SELECT count(*) FROM incidentes WHERE organizacion_id = ?"), "una alerta nunca crea incidentes");
        assertEquals(0, contar("SELECT count(*) FROM incidente_senal WHERE organizacion_id = ?"));
        assertEquals("CONECTADO", jdbc.queryForObject("SELECT estado_conexion FROM agentes_wazuh WHERE organizacion_id = ? AND wazuh_agent_id = '001'", String.class, org.id()));
        assertEquals("DESCONOCIDO", jdbc.queryForObject("SELECT estado_conexion FROM agentes_wazuh WHERE organizacion_id = ? AND wazuh_agent_id = '002'", String.class, org.id()));
        String eventos = jdbc.queryForObject("SELECT string_agg(coalesce(despues::text,''), ' ') FROM eventos_auditoria WHERE organizacion_id = ?",
                String.class, org.id());
        assertTrue(eventos.contains("PAGINAS:2"));
        assertTrue(eventos.contains("APROBADOS:1") && eventos.contains("HAY_MAS:NO"));
        assertTrue(sim.recibidas.stream().filter(x -> x.ruta().endsWith("/_search")).allMatch(x -> x.cuerpo().contains("\"agent.id\":[\"001\"]")),
                "al Indexer solo se piden alertas de agentes aprobados");
        assertFalse(eventos.contains("pw-idx") || eventos.contains("pw-mgr") || eventos.contains("tok.sintetico"), "sin secretos en auditoria");

        // Incremental: el solape de 10 min excluye lo ya registrado, asi que el segundo sondeo no descarga ni registra nada.
        var r2 = s.sondear(actor(admin), fuenteId);
        assertEquals(0, r2.registradas());
        assertEquals(0, r2.recibidas(), "solape con exclusion de ids ya vistos");
        // Auditoria A1: alerta indexada TARDE con timestamp ya superado por el cursor (dentro del solape) y una nueva: entran ambas.
        Instant cursorTs = Instant.ofEpochMilli(alertas.stream().mapToLong(Doc::ms).max().orElseThrow());
        agregar("a-tardia", "001", cursorTs.minusSeconds(120));
        agregar("a-200", "001", Instant.now().minusSeconds(60));
        var r3 = s.sondear(actor(admin), fuenteId);
        assertEquals(2, r3.registradas());
        assertEquals(1, r3.recuperadas(), "la tardia entra por el barrido de solape");
        assertEquals(125, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_tipo = 'WAZUH'"));
        assertEquals(1, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND identificador_externo = 'a-100'"), "empate en el borde: ni perdida ni doble");
        assertTrue(sim.recibidas.stream().filter(x -> x.ruta().startsWith("/agents")).allMatch(x -> x.ruta().endsWith("agents_list=001")),
                "al Manager solo se piden los agentes aprobados");
    }

    @Test
    void aislamientoCredencialLigadaYDestinosNoPermitidos() throws Exception {
        WazuhPullService s = servicio(true);
        OrgPrueba otra = crearOrg();
        assertEquals("NO_ENCONTRADO", codigo(() -> s.sondear(actor(crearUsuario(otra)), fuenteId)), "fuente de otra organizacion: 404");

        entorno.put("INCIDESEC_WAZUH_CRED_IDX", entorno.get("INCIDESEC_WAZUH_CRED_IDX").replace(org.id().toString(), otra.id().toString()));
        assertEquals("CREDENCIAL_NO_DISPONIBLE", codigo(() -> s.sondear(actor(admin), fuenteId)), "credencial de otra empresa");
        entorno.put("INCIDESEC_WAZUH_CRED_IDX", entorno.get("INCIDESEC_WAZUH_CRED_IDX").replace(otra.id().toString(), org.id().toString()));
        jdbc.update("UPDATE fuentes_integracion SET referencia_secreto = 'env:INCIDESEC_DB_PASSWORD' WHERE id = ?", fuenteId);
        assertEquals("CREDENCIAL_NO_DISPONIBLE", codigo(() -> s.sondear(actor(admin), fuenteId)), "solo variables INCIDESEC_WAZUH_CRED_*");
        jdbc.update("UPDATE fuentes_integracion SET referencia_secreto = 'env:INCIDESEC_WAZUH_CRED_IDX', endpoint_publico = 'https://wazuh-sim.lab:55000' WHERE id = ?", fuenteId);
        assertEquals("CREDENCIAL_NO_DISPONIBLE", codigo(() -> s.sondear(actor(admin), fuenteId)), "la credencial esta ligada a :9200");
        for (String url : new String[] { "https://127.0.0.1:9200", "http://wazuh-sim.lab:9200", "https://169.254.169.254:443", "https://wazuh-sim.lab:22" }) {
            jdbc.update("UPDATE fuentes_integracion SET endpoint_publico = ? WHERE id = ?", url, fuenteId);
            assertEquals("DESTINO_NO_PERMITIDO", codigo(() -> s.sondear(actor(admin), fuenteId)), url);
        }
        assertTrue(sim.recibidas.isEmpty(), "ningun intento llego a conectarse");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion IN "
                + "('WAZUH_DESTINO_RECHAZADO','WAZUH_CREDENCIAL_RECHAZADA') AND actor_id IS DISTINCT FROM ?", Integer.class, org.id(), admin.id()),
                "cada rechazo de destino o credencial registra que ADMIN lo intento");
        assertEquals(0, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_tipo = 'WAZUH'"));
    }

    /** Hueco de la matriz SSRF 2026-12-02: el destino del MANAGER (configuracion.managerUrl) pasa por el mismo control que el Indexer. */
    @Test
    void managerUrlInternaOConEsquemaNoPermitidoSeRechazaSinConectarYSeAudita() throws Exception {
        WazuhPullService s = servicio(true);
        String[] malas = { "https://127.0.0.1:55000", "https://169.254.169.254:443", "https://[::1]:55000", "http://wazuh-sim.lab:55000", "https://wazuh-sim.lab:22" };
        for (String url : malas) {
            jdbc.update("UPDATE fuentes_integracion SET configuracion_no_secreta = ?::jsonb WHERE id = ?",
                    "{\"managerUrl\":\"" + url + "\",\"managerReferencia\":\"env:INCIDESEC_WAZUH_CRED_MGR\"}", fuenteId);
            int antes = contar("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND to_jsonb(eventos_auditoria)::text LIKE '%MANAGER:DESTINO_NO_PERMITIDO%'");
            s.sondear(actor(admin), fuenteId);
            int despues = contar("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND to_jsonb(eventos_auditoria)::text LIKE '%MANAGER:DESTINO_NO_PERMITIDO%'");
            assertEquals(antes + 1, despues, "manager " + url + ": rechazado y auditado");
        }
        assertTrue(sim.recibidas.stream().noneMatch(x -> x.ruta().contains("authenticate")), "ninguna autenticacion de Manager llego a conectarse");
    }

    @Test
    void sondeoAutomaticoRespetaIntervaloNoDuplicaYEsperaTrasFallos() throws Exception {
        // El historial es la auditoria (hora real de la BD); el reloj del servicio se adelanta para simular el paso del tiempo.
        java.util.function.IntFunction<WazuhPullService> en = seg -> {
            try {
                return new WazuhPullService(true, fuentes, ingestaRepo, ingesta, agentes, auditoria, SimuladorWazuh.destinos(), sim.cliente(), entorno::get,
                        Clock.offset(Clock.systemUTC(), java.time.Duration.ofSeconds(seg)),
                        new VinculacionWazuh(fuentes, new AsignacionesWazuh(org.id() + "@" + SimuladorWazuh.HOST + ":9200=001|002")),
                        WazuhPullService.AlmacenCredenciales.NINGUNO);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
        String exitos = "SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'WAZUH_SONDEO' AND actor_id IS NULL";
        String fallos = "SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'WAZUH_SONDEO_FALLIDO' AND actor_id IS NULL";

        en.apply(0).sondearProgramadas(); // nunca sondeada: vence de inmediato
        assertEquals(123, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_tipo = 'WAZUH'"));
        assertEquals(1, contar(exitos), "auditado como sistema (actor NULL)");
        en.apply(60).sondearProgramadas();
        assertEquals(1, contar(exitos), "intervalo de 300 s no vencido: no se repite");
        en.apply(301).sondearProgramadas();
        assertEquals(2, contar(exitos));
        assertEquals(123, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_tipo = 'WAZUH'"), "sin duplicados");

        estadoIndexer = 500;
        en.apply(301).sondearProgramadas();
        assertEquals(1, contar(fallos), "el fallo se audita y no lanza hacia el planificador");
        assertFalse(fuentes.ultimoSondeo(org.id(), fuenteId).orElseThrow().ok(), "la ultima consulta visible en la interfaz es la fallida");
        en.apply(301).sondearProgramadas();
        assertEquals(1, contar(fallos), "tras 1 fallo la espera se duplica (600 s): no se reintenta aun");
        estadoIndexer = 200;
        agregar("a-auto", "001", Instant.now().minusSeconds(30));
        en.apply(601).sondearProgramadas();
        assertEquals(3, contar(exitos), "recuperado tras la espera");
        assertTrue(fuentes.ultimoSondeo(org.id(), fuenteId).orElseThrow().ok());
        assertEquals(124, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_tipo = 'WAZUH'"));

        jdbc.update("UPDATE organizaciones SET activa = false WHERE id = ?", org.id());
        en.apply(3600).sondearProgramadas();
        assertEquals(3, contar(exitos), "una organizacion suspendida no se sondea");
        jdbc.update("UPDATE organizaciones SET activa = true WHERE id = ?", org.id());

        jdbc.update("UPDATE fuentes_integracion SET activa = false WHERE id = ?", fuenteId);
        en.apply(3600).sondearProgramadas();
        assertEquals(3, contar(exitos), "una fuente inactiva no se sondea");
        assertEquals(0, servicio(false).sondearProgramadas(), "cliente PULL apagado: nada");
    }

    @Test
    void dosSondeosSimultaneosDeLaMismaFuenteNoSeSolapan() throws Exception {
        WazuhPullService s = servicio(true);
        retener = new java.util.concurrent.CountDownLatch(1);
        var primero = java.util.concurrent.CompletableFuture.supplyAsync(() -> s.sondear(actor(admin), fuenteId));
        assertTrue(dentro.await(10, java.util.concurrent.TimeUnit.SECONDS));
        assertEquals("SONDEO_EN_CURSO", codigo(() -> s.sondear(actor(admin), fuenteId)));
        retener.countDown();
        assertEquals(123, primero.get(30, java.util.concurrent.TimeUnit.SECONDS).registradas());
    }

    @Test
    void wazuhCaidoDa502AuditadoYApagadoDa503PorHttp() throws Exception {
        estadoIndexer = 500;
        assertEquals("WAZUH_NO_DISPONIBLE", codigo(() -> servicio(true).sondear(actor(admin), fuenteId)));
        assertEquals(1, contar("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'WAZUH_SONDEO_FALLIDO'"));
        // Por HTTP con el bean real (configuracion por defecto: apagado)
        var gestor = crearUsuario(org, crearRol(org, "GESTOR", "FUENTES_GESTIONAR"));
        mvc.perform(post("/api/integraciones/fuentes/" + fuenteId + "/sondear").header("Authorization", "Bearer " + token(gestor)))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("WAZUH_PULL_DESHABILITADO"));
        mvc.perform(post("/api/integraciones/fuentes/" + fuenteId + "/sondear?recuperarHoras=6").header("Authorization", "Bearer " + token(gestor)))
                .andExpect(status().isServiceUnavailable());
        var lector = crearUsuario(org, crearRol(org, "LECTOR", "FUENTES_LEER"));
        mvc.perform(post("/api/integraciones/fuentes/" + fuenteId + "/sondear").header("Authorization", "Bearer " + token(lector)))
                .andExpect(status().isForbidden());
        // Capacidades: la interfaz solo ofrece el sondeo si el servidor lo tiene habilitado (aqui, apagado por defecto).
        mvc.perform(get("/api/integraciones/fuentes/capacidades").header("Authorization", "Bearer " + token(lector)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.wazuhPullHabilitado").value(false));
        var sinPermiso = crearUsuario(org, crearRol(org, "NADA", "INCIDENTES_LEER"));
        mvc.perform(get("/api/integraciones/fuentes/capacidades").header("Authorization", "Bearer " + token(sinPermiso)))
                .andExpect(status().isForbidden());
    }

    // ----------------------------------------------------------------- hito Wazuh real: A2, paginacion y defensa en profundidad

    @Test
    void unIndexerQueIgnoraElFiltroNoColaAlertasDeAgentesNoAprobados() throws Exception {
        ignorarFiltroAgentes = true;
        var r = servicio(true).sondear(actor(admin), fuenteId);
        assertEquals(2, r.rechazadas(), "099 y 002 llegan igual y se rechazan por el registro de agentes");
        assertEquals(123, r.registradas());
        assertEquals(0, contar("SELECT count(*) FROM senales_wazuh WHERE organizacion_id = ? AND wazuh_agent_id <> '001'"));
    }

    @Test
    void unAgenteAprobadoDespuesRecuperaSusAlertasConElSolapeORecuperarHoras() throws Exception {
        WazuhPullService s = servicio(true);
        Instant base = Instant.ofEpochMilli(alertas.get(0).ms());
        agregar("a-antigua-002", "002", base.minusSeconds(2 * 3600)); // dentro de las 24 h iniciales, fuera del solape
        assertEquals(123, s.sondear(actor(admin), fuenteId).registradas(), "002 aun SOLICITADO: nada suyo");
        jdbc.update("UPDATE agentes_wazuh SET estado_vinculacion = 'APROBADO', aprobado_por = ?, aprobado_at = now() WHERE organizacion_id = ? AND wazuh_agent_id = '002'",
                admin.id(), org.id());
        var r = s.sondear(actor(admin), fuenteId);
        assertEquals(1, r.recuperadas(), "a-007 (002) esta dentro del solape de 10 min");
        assertEquals(0, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND identificador_externo = 'a-antigua-002'"));
        var rec = s.sondear(actor(admin), fuenteId, 3);
        assertEquals(1, rec.recuperadas(), "recuperarHoras=3 alcanza la alerta de hace 2 h");
        assertEquals(1, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND identificador_externo = 'a-antigua-002'"));
        assertEquals(0, s.sondear(actor(admin), fuenteId, 3).registradas(), "repetir la recuperacion no duplica");
        assertEquals("PARAMETRO_INVALIDO", codigo(() -> s.sondear(actor(admin), fuenteId, 0)));
        assertEquals("PARAMETRO_INVALIDO", codigo(() -> s.sondear(actor(admin), fuenteId, 73)));
    }

    @Test
    void masDeMilAlertasPendientesAvanzanSinEstancarseNiPerderNada() throws Exception {
        WazuhPullService s = servicio(true);
        s.sondear(actor(admin), fuenteId);
        Instant tras = Instant.ofEpochMilli(alertas.stream().mapToLong(Doc::ms).max().orElseThrow()).plusSeconds(30);
        for (int i = 0; i < 1050; i++) agregar("b-%04d".formatted(i), "001", tras.plusMillis(i % 3 == 0 ? 0 : i)); // con empates de timestamp
        var r = s.sondear(actor(admin), fuenteId);
        assertEquals(1000, r.registradas());
        assertTrue(r.hayMas(), "quedan alertas: el sondeo no se presenta como completo");
        var r2 = s.sondear(actor(admin), fuenteId);
        assertEquals(50, r2.registradas(), "el cursor avanzo: no relee las 1000 ni se estanca en el solape");
        assertFalse(r2.hayMas());
        assertEquals(1173, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_tipo = 'WAZUH'"));
        assertTrue(jdbc.queryForObject("SELECT string_agg(coalesce(despues::text,''), ' ') FROM eventos_auditoria WHERE organizacion_id = ?",
                String.class, org.id()).contains("HAY_MAS:SI"));
    }

    @Test
    void sinAgentesAprobadosNoSeDescargaNingunaAlerta() throws Exception {
        jdbc.update("UPDATE agentes_wazuh SET estado_vinculacion = 'REVOCADO', revocado_por = ?, revocado_at = now(), motivo_revocacion = 'prueba' WHERE organizacion_id = ? AND wazuh_agent_id = '001'",
                admin.id(), org.id());
        var r = servicio(true).sondear(actor(admin), fuenteId);
        assertEquals(0, r.paginas());
        assertEquals("SIN_AGENTES", r.agentes());
        assertTrue(sim.recibidas.stream().noneMatch(x -> x.ruta().endsWith("/_search")), "minimizacion: ni una consulta al Indexer");
    }
}
