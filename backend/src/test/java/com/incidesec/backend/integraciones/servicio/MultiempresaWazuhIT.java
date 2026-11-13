package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.incidesec.backend.agentes.repositorio.AgenteRepositorio;
import com.incidesec.backend.agentes.servicio.AgenteService;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.AgenteResponse;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.SolicitarRequest;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.JsonNode;

/**
 * A1 (2026-11-13): dos organizaciones sobre UN Wazuh compartido (SIMULADO, no es Wazuh real). Laboratorio: BRIANPC = agente 001 de la
 * organizacion A; BRIAN = agente 002 de la organizacion B. Ninguna se apropia del agente de la otra, ni por solicitud, ni por aprobacion,
 * ni por ids manipulados en HTTP, ni por un registro aprobado heredado, ni cambiando la URL; el sondeo de cada fuente solo importa su
 * agente; las senales ajenas son 404. Incluye carreras de aprobacion (bloqueo transaccional).
 */
class MultiempresaWazuhIT extends IntegracionBase {

    private static final String SIM2 = "wazuh-sim2.lab"; // otra instalacion Wazuh (solo identidad; no se conecta)

    @TempDir
    Path dir;
    @Autowired FuenteRepositorio fuentes;
    @Autowired IngestaRepositorio ingestaRepo;
    @Autowired IngestaService ingesta;
    @Autowired AgenteRepositorio agentesRepo;
    @Autowired AuditoriaService auditoria;
    @Autowired PoliticaAutenticacionService politicas;

    private record Doc(long ms, String id, String agente, String json) {
    }

    private final List<Doc> alertas = java.util.Collections.synchronizedList(new ArrayList<>());
    private volatile boolean ignorarFiltroAgentes;
    private final Map<String, String> entorno = new HashMap<>();
    private SimuladorWazuh sim;
    private OrgPrueba orgA, orgB;
    private UsuarioPrueba adminA, adminB;
    private UUID fuenteA, fuenteB;
    private AsignacionesWazuh asignaciones;
    private AgenteService agentes;

    private static final String[] PERMISOS = {"AGENTES_LEER", "AGENTES_SOLICITAR", "AGENTES_APROBAR", "FUENTES_LEER", "FUENTES_GESTIONAR",
            "SENALES_LEER", "SENALES_LEER_CONTENIDO"};

    private UUID fuente(OrgPrueba org, String host, String ref) {
        return jdbc.queryForObject("""
                INSERT INTO fuentes_integracion (organizacion_id, tipo, clave, nombre, modo, endpoint_publico, configuracion_no_secreta, referencia_secreto,
                       activa, intervalo_segundos)
                VALUES (?, 'WAZUH', ?, 'Wazuh compartido', 'PULL', ?, '{}'::jsonb, ?, true, 300) RETURNING id
                """, UUID.class, org.id(), "wz-" + aleatorio(), "https://" + host + ":9200", ref);
    }

    private void alerta(String id, String agente, Instant t) {
        alertas.add(new Doc(t.toEpochMilli(), id, agente, """
                {"timestamp":"%s","id":"%s","rule":{"level":3,"description":"Windows Defender: Antimalware scan started (SINTETICO)","id":"62107"},
                 "agent":{"id":"%s","name":"%s"}}""".formatted(t, id, agente, agente.equals("001") ? "BRIANPC" : "BRIAN")));
    }

    @BeforeEach
    void preparar() throws Exception {
        orgA = crearOrg();
        orgB = crearOrg();
        adminA = crearUsuario(orgA, crearRol(orgA, "ADMIN", PERMISOS));
        adminB = crearUsuario(orgB, crearRol(orgB, "ADMIN", PERMISOS));
        fuenteA = fuente(orgA, SimuladorWazuh.HOST, "env:INCIDESEC_WAZUH_CRED_A");
        fuenteB = fuente(orgB, SimuladorWazuh.HOST, "env:INCIDESEC_WAZUH_CRED_B");
        for (var p : List.of(Map.entry("A", orgA), Map.entry("B", orgB))) {
            entorno.put("INCIDESEC_WAZUH_CRED_" + p.getKey(), "{\"organizacion\":\"%s\",\"destino\":\"%s:9200\",\"usuario\":\"lector\",\"password\":\"pw-sintetica\"}"
                    .formatted(p.getValue().id(), SimuladorWazuh.HOST));
        }
        // Asignacion del OPERADOR: 001 (BRIANPC) a A y 002 (BRIAN) a B en la instancia compartida; en OTRA instancia, 001 es de B.
        asignaciones = new AsignacionesWazuh(orgA.id() + "@" + SimuladorWazuh.HOST + ":9200=001, " + orgB.id() + "@" + SimuladorWazuh.HOST + ":9200=002,"
                + orgB.id() + "@" + SIM2 + ":9200=001");
        agentes = new AgenteService(agentesRepo, fuentes, auditoria, politicas, new VinculacionWazuh(fuentes, asignaciones));
        Instant base = Instant.now().minusSeconds(1800);
        for (int i = 0; i < 6; i++) alerta("brianpc-" + i, "001", base.plusSeconds(i));
        for (int i = 0; i < 4; i++) alerta("brian-" + i, "002", base.plusSeconds(10 + i));

        sim = new SimuladorWazuh(dir, SimuladorWazuh.HOST);
        String basic = "Basic " + Base64.getEncoder().encodeToString("lector:pw-sintetica".getBytes(StandardCharsets.UTF_8));
        sim.ruta("/wazuh-alerts-*/_search", (ex, cuerpo) -> {
            if (!basic.equals(ex.getRequestHeaders().getFirst("Authorization"))) { SimuladorWazuh.json(ex, 401, "{}"); return; }
            JsonNode q = JSON.readTree(cuerpo);
            Set<String> ags = new HashSet<>(), excl = new HashSet<>();
            long[] r = {Long.MIN_VALUE, Long.MAX_VALUE};
            for (JsonNode f : q.path("query").path("bool").path("filter")) {
                f.path("terms").path("agent.id").forEach(x -> ags.add(x.asString()));
                JsonNode t = f.path("range").path("timestamp");
                if (t.has("gte")) r[0] = t.get("gte").asLong();
                if (t.has("lte")) r[1] = t.get("lte").asLong();
            }
            q.path("query").path("bool").path("must_not").forEach(m -> m.path("terms").path("id").forEach(x -> excl.add(x.asString())));
            JsonNode sa = q.path("search_after");
            List<Doc> orden;
            synchronized (alertas) { orden = new ArrayList<>(alertas); }
            orden.sort((x, y) -> x.ms() != y.ms() ? Long.compare(x.ms(), y.ms()) : x.id().compareTo(y.id()));
            StringBuilder hits = new StringBuilder();
            int n = 0;
            for (Doc d : orden) {
                if (d.ms() < r[0] || d.ms() > r[1] || excl.contains(d.id()) || (!ignorarFiltroAgentes && !ags.contains(d.agente()))) continue;
                if (sa.isArray() && (d.ms() < sa.get(0).asLong() || (d.ms() == sa.get(0).asLong() && d.id().compareTo(sa.get(1).asString()) <= 0))) continue;
                if (n++ == q.get("size").asInt()) break;
                if (hits.length() > 0) hits.append(',');
                hits.append("{\"_id\":\"doc-").append(d.id()).append("\",\"_source\":").append(d.json()).append(",\"sort\":[").append(d.ms()).append(",\"")
                        .append(d.id()).append("\"]}");
            }
            SimuladorWazuh.json(ex, 200, "{\"hits\":{\"hits\":[" + hits + "]}}");
        });
    }

    @AfterEach
    void cerrar() {
        if (sim != null) sim.close();
    }

    private WazuhPullService pull() throws Exception {
        return new WazuhPullService(true, fuentes, ingestaRepo, ingesta, agentesRepo, auditoria, SimuladorWazuh.destinos(), sim.cliente(), entorno::get,
                Clock.systemUTC(), new VinculacionWazuh(fuentes, asignaciones), WazuhPullService.AlmacenCredenciales.NINGUNO);
    }

    private static UsuarioAutenticado actor(UsuarioPrueba u) {
        return new UsuarioAutenticado(u.id(), u.orgId(), UUID.randomUUID(), u.correo(), "Admin");
    }

    private static String codigo(org.junit.jupiter.api.function.Executable e) {
        return assertThrows(ApiException.class, e).getCodigo();
    }

    private AgenteResponse solicitar(UsuarioPrueba u, UUID fuente, String equipo, String id) {
        return tx(() -> agentes.solicitar(actor(u), new SolicitarRequest(fuente, equipo, id, null)));
    }

    private AgenteResponse aprobar(UsuarioPrueba u, UUID agente, String id) {
        return tx(() -> agentes.aprobar(actor(u), agente, u.password(), id));
    }

    private int contar(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private AgenteResponse[] incorporarAmbos() {
        AgenteResponse a = aprobar(adminA, solicitar(adminA, fuenteA, "BRIANPC", "001").id(), null);
        AgenteResponse b = aprobar(adminB, solicitar(adminB, fuenteB, "BRIAN", "002").id(), null);
        return new AgenteResponse[] {a, b};
    }

    @Test
    void cadaOrganizacionSoloIncorporaSuAgenteYNingunaSeApropiaDelAjeno() throws Exception {
        AgenteResponse[] ab = incorporarAmbos();
        assertEquals("APROBADO", ab[0].estadoVinculacion());
        assertEquals("APROBADO", ab[1].estadoVinculacion());

        // Escribir el id del agente ajeno no basta: ni al solicitar ni al aprobar (con el id indicado en la aprobacion).
        assertEquals("AGENTE_NO_ASIGNADO", codigo(() -> solicitar(adminA, fuenteA, "BRIAN", "002")));
        assertEquals("AGENTE_NO_ASIGNADO", codigo(() -> solicitar(adminB, fuenteB, "BRIANPC", "001")));
        AgenteResponse sinId = solicitar(adminA, fuenteA, "BRIAN", null);
        assertEquals("AGENTE_NO_ASIGNADO", codigo(() -> aprobar(adminA, sinId.id(), "002")));
        assertEquals("SOLICITADO", jdbc.queryForObject("SELECT estado_vinculacion FROM agentes_wazuh WHERE id = ?", String.class, sinId.id()));
        assertEquals(1, contar("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND actor_id = ? AND accion = 'AGENTE_NO_ASIGNADO_RECHAZADO' "
                + "AND entidad_id = ?", orgA.id(), adminA.id(), sinId.id()), "el rechazo queda auditado con responsable aunque la operacion se revierta");

        // La identidad no se falsifica cambiando la forma de la URL: mismo host:puerto = misma instancia (mayusculas, punto final, ruta).
        jdbc.update("UPDATE fuentes_integracion SET endpoint_publico = 'https://WAZUH-SIM.lab.:9200/otra/ruta' WHERE id = ?", fuenteB);
        assertEquals("AGENTE_NO_ASIGNADO", codigo(() -> solicitar(adminB, fuenteB, "BRIANPC", "001")));

        // Por HTTP: el agente ajeno es 404 (no revela que existe) en lectura y en operaciones, aunque se manipule el id en la URL.
        String ta = token(adminA), tb = token(adminB);
        mvc.perform(get("/api/integraciones/agentes-wazuh/" + ab[1].id()).header("Authorization", "Bearer " + ta)).andExpect(status().isNotFound());
        mvc.perform(get("/api/integraciones/agentes-wazuh/" + ab[0].id()).header("Authorization", "Bearer " + tb)).andExpect(status().isNotFound());
        mvc.perform(post("/api/integraciones/agentes-wazuh/" + ab[0].id() + "/revocar").header("Authorization", "Bearer " + tb)
                .contentType(MediaType.APPLICATION_JSON).content("{\"passwordActual\":\"" + adminB.password() + "\",\"motivo\":\"apropiacion\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/integraciones/agentes-wazuh/" + ab[0].id()).header("Authorization", "Bearer " + ta)).andExpect(status().isOk());
        String listaA = mvc.perform(get("/api/integraciones/agentes-wazuh").header("Authorization", "Bearer " + ta)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertFalse(listaA.contains(ab[1].id().toString()) || listaA.contains("\"002\""), "A no lista el agente de B");
        // Un organizacionId inyectado en el cuerpo no cambia la organizacion: la solicitud queda (o se rechaza) siempre en la sesion.
        mvc.perform(post("/api/integraciones/agentes-wazuh").header("Authorization", "Bearer " + ta).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fuenteId\":\"" + fuenteB + "\",\"nombreEquipo\":\"BRIAN\",\"organizacionId\":\"" + orgB.id() + "\"}"))
                .andExpect(status().isNotFound()); // fuente de otra organizacion
        assertEquals(1, contar("SELECT count(*) FROM agentes_wazuh WHERE organizacion_id = ?", orgB.id()), "nada se creo en B");
        // Con el bean real (sin asignaciones del operador) ningun ADMIN puede aprobar un agente en una fuente con endpoint.
        AgenteResponse pendiente = solicitar(adminA, fuenteA, "OTRO", null);
        mvc.perform(post("/api/integraciones/agentes-wazuh/" + pendiente.id() + "/aprobar").header("Authorization", "Bearer " + ta)
                .contentType(MediaType.APPLICATION_JSON).content("{\"passwordActual\":\"" + adminA.password() + "\",\"wazuhAgentId\":\"001\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void elSondeoDeCadaOrganizacionSoloImportaSuAgenteNiConRegistrosHeredadosNiConUnIndexerQueIgnoraElFiltro() throws Exception {
        incorporarAmbos();
        WazuhPullService s = pull();
        assertEquals(6, s.sondear(actor(adminA), fuenteA).registradas());
        assertEquals(4, s.sondear(actor(adminB), fuenteB).registradas());
        assertEquals(6, contar("SELECT count(*) FROM senales_wazuh WHERE organizacion_id = ? AND wazuh_agent_id = '001'", orgA.id()));
        assertEquals(0, contar("SELECT count(*) FROM senales_wazuh WHERE organizacion_id = ? AND wazuh_agent_id <> '001'", orgA.id()));
        assertEquals(4, contar("SELECT count(*) FROM senales_wazuh WHERE organizacion_id = ? AND wazuh_agent_id = '002'", orgB.id()));
        assertEquals(0, contar("SELECT count(*) FROM senales_wazuh WHERE organizacion_id = ? AND wazuh_agent_id <> '002'", orgB.id()));
        assertEquals(0, s.sondear(actor(adminA), fuenteA).registradas(), "repetir no duplica");

        // Registro APROBADO heredado (anterior a A1, insertado por SQL): B "aprueba" 001 en su fuente. El sondeo de B no lo importa igual.
        jdbc.update("""
                INSERT INTO agentes_wazuh (organizacion_id, fuente_id, wazuh_agent_id, nombre_equipo, estado_vinculacion, solicitado_por, aprobado_por, aprobado_at)
                VALUES (?, ?, '001', 'BRIANPC', 'APROBADO', ?, ?, now())""", orgB.id(), fuenteB, adminB.id(), adminB.id());
        ignorarFiltroAgentes = true; // y ademas el Indexer devuelve todo
        alerta("brianpc-nueva", "001", Instant.now().minusSeconds(5));
        var rb = s.sondear(actor(adminB), fuenteB);
        assertEquals(0, rb.registradas());
        assertEquals(0, contar("SELECT count(*) FROM senales_wazuh WHERE organizacion_id = ? AND wazuh_agent_id = '001'", orgB.id()),
                "ni el registro heredado ni el Indexer sin filtro hacen llegar a B las alertas de BRIANPC");
        assertTrue(jdbc.queryForObject("SELECT string_agg(coalesce(despues::text,''), ' ') FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'WAZUH_SONDEO'",
                String.class, orgB.id()).contains("SIN_ASIGNAR:1"));
        assertEquals(1, s.sondear(actor(adminA), fuenteA).registradas(), "la alerta nueva de BRIANPC va solo a A");

        // Senales ajenas: 404 por HTTP con el id real.
        UUID senalA = jdbc.queryForObject("SELECT senal_id FROM senales_wazuh WHERE organizacion_id = ? LIMIT 1", UUID.class, orgA.id());
        mvc.perform(get("/api/senales/" + senalA).header("Authorization", "Bearer " + token(adminB))).andExpect(status().isNotFound());
        mvc.perform(get("/api/senales/" + senalA).header("Authorization", "Bearer " + token(adminA))).andExpect(status().isOk());

        // La fuente de B no puede usarse por A (404) y una fuente inactiva no se sondea.
        assertEquals("NO_ENCONTRADO", codigo(() -> s.sondear(actor(adminA), fuenteB)));
        jdbc.update("UPDATE fuentes_integracion SET activa = false WHERE id = ?", fuenteA);
        assertEquals("FUENTE_NO_SONDEABLE", codigo(() -> s.sondear(actor(adminA), fuenteA)));
    }

    @Test
    void unAgenteRevocadoDejaDeImportarseParaLaOrganizacionQuePerdioLaAutorizacion() throws Exception {
        AgenteResponse a = incorporarAmbos()[0];
        WazuhPullService s = pull();
        assertEquals(6, s.sondear(actor(adminA), fuenteA).registradas());
        tx(() -> agentes.revocar(actor(adminA), a.id(), adminA.password(), "equipo dado de baja"));
        alerta("brianpc-tras-revocar", "001", Instant.now().minusSeconds(2));
        var r = s.sondear(actor(adminA), fuenteA);
        assertEquals(0, r.registradas());
        assertEquals(0, contar("SELECT count(*) FROM senales WHERE organizacion_id = ? AND identificador_externo = 'brianpc-tras-revocar'", orgA.id()));
    }

    @Test
    void dosInstalacionesWazuhPuedenRepetirElIdDeAgenteSinConfundirse() {
        incorporarAmbos();
        UUID fuenteB2 = fuente(orgB, SIM2, "env:INCIDESEC_WAZUH_CRED_B2");
        assertEquals("APROBADO", aprobar(adminB, solicitar(adminB, fuenteB2, "PC-OTRA-SEDE", "001").id(), null).estadoVinculacion(),
                "el 001 de la otra instalacion es de B");
        UUID fuenteA2 = fuente(orgA, SIM2, "env:INCIDESEC_WAZUH_CRED_A2");
        assertEquals("AGENTE_NO_ASIGNADO", codigo(() -> solicitar(adminA, fuenteA2, "BRIANPC", "001")), "el 001 de A es solo el de la instancia compartida");
        assertEquals(1, contar("SELECT count(*) FROM agentes_wazuh WHERE organizacion_id = ? AND wazuh_agent_id = '001' AND estado_vinculacion = 'APROBADO'", orgA.id()));
    }

    @Test
    void aprobacionesSimultaneasDeLaMismaIdentidadSoloDejanUnaVigente() throws Exception {
        UUID fuenteA2 = fuente(orgA, SimuladorWazuh.HOST, "env:INCIDESEC_WAZUH_CRED_A"); // segunda fuente hacia la MISMA instancia
        AgenteResponse s1 = solicitar(adminA, fuenteA, "BRIANPC", null);
        AgenteResponse s2 = solicitar(adminA, fuenteA2, "BRIANPC", null);
        UsuarioPrueba otroAdmin = crearUsuario(orgA, crearRol(orgA, "ADMIN2", PERMISOS)); // dos administradores a la vez (limite de reautenticacion propio)
        CountDownLatch salida = new CountDownLatch(1);
        var f1 = CompletableFuture.supplyAsync(() -> intentar(salida, adminA, s1.id()));
        var f2 = CompletableFuture.supplyAsync(() -> intentar(salida, otroAdmin, s2.id()));
        salida.countDown();
        List<String> res = List.of(f1.get(), f2.get());
        assertEquals(1, res.stream().filter("APROBADO"::equals).count(), res.toString());
        assertEquals(1, res.stream().filter("AGENTE_NO_ASIGNADO"::equals).count(), res.toString());
        assertEquals(1, contar("SELECT count(*) FROM agentes_wazuh WHERE organizacion_id = ? AND wazuh_agent_id = '001' AND estado_vinculacion = 'APROBADO'", orgA.id()));
        // Misma solicitud aprobada dos veces a la vez: una gana y la otra ve el estado nuevo.
        AgenteResponse b = solicitar(adminB, fuenteB, "BRIAN", "002");
        UsuarioPrueba otroB = crearUsuario(orgB, crearRol(orgB, "ADMIN2", PERMISOS));
        CountDownLatch salida2 = new CountDownLatch(1);
        var g1 = CompletableFuture.supplyAsync(() -> intentar(salida2, adminB, b.id()));
        var g2 = CompletableFuture.supplyAsync(() -> intentar(salida2, otroB, b.id()));
        salida2.countDown();
        List<String> res2 = List.of(g1.get(), g2.get());
        assertEquals(1, res2.stream().filter("APROBADO"::equals).count(), res2.toString());
        assertEquals(1, res2.stream().filter("ESTADO_INVALIDO"::equals).count(), res2.toString());
    }

    private String intentar(CountDownLatch salida, UsuarioPrueba u, UUID agente) {
        try {
            salida.await();
            return aprobar(u, agente, "001".equals(jdbc.queryForObject("SELECT coalesce(wazuh_agent_id, '001') FROM agentes_wazuh WHERE id = ?", String.class, agente))
                    ? "001" : null).estadoVinculacion();
        } catch (ApiException e) {
            return e.getCodigo();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "INTERRUMPIDO";
        }
    }
}
