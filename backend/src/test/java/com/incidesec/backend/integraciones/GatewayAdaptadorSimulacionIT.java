package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * SIMULACION adaptador <-> backend (Fase A, 2026-11-16). REAL: el backend (servidor HTTP en un puerto local) y el codigo Python del adaptador
 * (gateway/simulacion/ciclo_simulado.py lo importa tal cual). SIMULADO: Postfix y Rspamd (muestras sinteticas de registro y un estado JSON
 * que responde `postqueue -j` y el envoltorio `incidesec-postsuper`). Que esta prueba pase NO integra ni valida el gateway de Azure.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayAdaptadorSimulacionIT extends IntegracionBase {

    @LocalServerPort int puerto;
    @Autowired FuenteRepositorio fuentes;
    @TempDir Path tmp;

    private record Usuario(UsuarioPrueba u, String token) {
    }

    private Usuario usuario(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "SIM", permisos));
        return new Usuario(u, token(u));
    }

    private ResultActions web(MockHttpServletRequestBuilder r, Usuario a, Object cuerpo) throws Exception {
        r = r.header("Authorization", "Bearer " + a.token());
        if (cuerpo != null) r = r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(r);
    }

    private String clave(Usuario a, UUID fuente, String ambito) throws Exception {
        return JSON.readTree(web(post("/api/integraciones/fuentes/" + fuente + "/credenciales"), a, Map.of("passwordActual", a.u().password(), "ambito", ambito))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("claveApi").asString();
    }

    private static String python() {
        for (String p : List.of("python", "python3")) {
            try {
                Process pr = new ProcessBuilder(p, "--version").redirectErrorStream(true).start();
                if (pr.waitFor(10, TimeUnit.SECONDS) && pr.exitValue() == 0) return p;
            } catch (Exception e) {
                // siguiente candidato
            }
        }
        return null;
    }

    /** Ejecuta el ciclo simulado y devuelve su JSON. La clave va por el entorno del proceso hijo, nunca por argumentos. */
    private JsonNode ciclo(String python, String modo, String url, String clave, String... extra) throws Exception {
        Path script = Path.of("..", "gateway", "simulacion", "ciclo_simulado.py").toAbsolutePath().normalize();
        List<String> cmd = new java.util.ArrayList<>(List.of(python, script.toString(), modo, "--url", url, "--spool", tmp.resolve("spool").toString()));
        cmd.addAll(List.of(extra));
        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        pb.environment().put("INCIDESEC_CLAVE", clave);
        Process pr = pb.start();
        String salida = new String(pr.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(pr.waitFor(60, TimeUnit.SECONDS) && pr.exitValue() == 0, "ciclo " + modo + ": " + salida);
        return JSON.readTree(salida.lines().reduce((a, b) -> b).orElseThrow());
    }

    private Path archivo(String nombre, String contenido) throws Exception {
        return Files.writeString(tmp.resolve(nombre), contenido);
    }

    /** Muestras sinteticas de Rspamd (metadata_exporter) y de Postfix (hold por Milter) de un mensaje retenido. */
    private void retenido(String python, String url, String ingesta, String cola, String dest) throws Exception {
        String ahora = Instant.now().toString();
        Path rspamd = archivo("rspamd-" + cola + ".json", JSON.writeValueAsString(Map.of("qid", cola, "from", "a@lab.invalid", "rcpt", List.of(dest),
                "message_id", "<" + cola + "@lab.invalid>", "score", 15.2, "action", "quarantine", "symbols", Map.of("GTUBE", Map.of("score", 1000.0)))));
        Path log = archivo("postfix-" + cola + ".log", ahora + " gw postfix/cleanup[1]: " + cola + ": message-id=<" + cola + "@lab.invalid>\n"
                + ahora + " gw postfix/cleanup[1]: " + cola + ": milter-hold: END-OF-MESSAGE from localhost[127.0.0.1]: milter triggers HOLD action; from=<a@lab.invalid> to=<"
                + dest + "> proto=ESMTP helo=<lab>\n");
        JsonNode r = ciclo(python, "eventos", url, ingesta, "--rspamd", rspamd.toString(), "--postfix", log.toString());
        assertEquals(JSON.nullNode(), r.get("error") == null ? JSON.nullNode() : r.get("error"), r.toString());
        assertEquals(0, r.get("pendientes").asInt(), r.toString());
    }

    private UUID senalRetenida(OrgPrueba org, String cola) {
        return jdbc.queryForObject("SELECT senal_id FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ? AND accion_smtp = 'RETENER' LIMIT 1",
                UUID.class, org.id(), cola);
    }

    private static String cola() {
        return "S" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
    }

    @Test
    void cicloCompletoDelAdaptadorContraElBackendConPostfixSimulado() throws Exception {
        String py = python();
        Assumptions.assumeTrue(py != null, "sin Python en el PATH: simulacion NO EJECUTADA");
        String url = "http://localhost:" + puerto + "/api/ingesta/correo";

        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_POLITICAS_GESTIONAR,
                Permisos.CORREO_POLITICAS_PUBLICAR, Permisos.CORREO_LIBERAR_APROBAR);
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        UUID f = tx(() -> {
            UUID id = fuentes.insertar(org.id(), "CORREO", "gw-" + aleatorio(), "Gateway simulado", "PUSH", null, "{}", "vault:it/ref", null);
            fuentes.fijarActiva(org.id(), id, true);
            return id;
        });
        // identidad y credenciales separadas: tres claves, una por funcion
        String ingesta = clave(admin, f, "INGESTA"), politicas = clave(admin, f, "POLITICAS"), ordenes = clave(admin, f, "ORDENES");
        Path estadoPostfix = tmp.resolve("postfix.json");
        String cola = cola(), dest = "d@lab.invalid";

        // 1. ingesta: Rspamd (FILTRADO) + Postfix (milter-hold) -> senal RETENER, correlacionada por la cola
        retenido(py, url, ingesta, cola, dest);
        UUID senal = senalRetenida(org, cola);
        // clave de otra funcion: el backend la rechaza y el evento queda esperando (no se pierde)
        JsonNode mala = ciclo(py, "eventos", url, politicas, "--rspamd", archivo("x.json", JSON.writeValueAsString(Map.of("qid", cola(), "from", "a@lab.invalid", "rcpt", List.of(dest)))).toString());
        assertEquals("HTTP_403", mala.get("error").asString());
        assertEquals(1, mala.get("pendientes").asInt());
        tmp.resolve("spool").resolve("estado.json").toFile().delete(); // el adaptador espera tras un fallo (EN_ESPERA); aqui se simula que paso el tiempo

        // 2. politicas: publicar, el adaptador verifica la huella, instala y confirma; la clave de ingesta no sirve
        String base = "/api/integraciones/fuentes/" + f + "/politicas-correo";
        String pid = JSON.readTree(web(post(base), admin, Map.of("codigo", "retener-gtube", "nombre", "Retener GTUBE", "prioridad", 10, "accion", "RETENER",
                "condiciones", Map.of("simbolos", List.of("GTUBE")))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asString();
        web(post(base + "/" + pid + "/publicar"), admin, null).andExpect(status().isOk());
        Path archivoPoliticas = tmp.resolve("politicas.json");
        assertEquals("HTTP_403", ciclo(py, "politicas", url, ingesta, "--politicas", archivoPoliticas.toString()).get("error").asString());
        JsonNode pol = ciclo(py, "politicas", url, politicas, "--politicas", archivoPoliticas.toString());
        assertEquals(1, pol.get("confirmados").asInt(), pol.toString());
        assertTrue(Files.readString(archivoPoliticas).contains("retener-gtube"));
        web(get(base), admin, null).andExpect(jsonPath("$[0].estado").value("APLICADA"));
        assertEquals(0, ciclo(py, "politicas", url, politicas, "--politicas", archivoPoliticas.toString()).get("confirmados").asInt()); // nada nuevo

        // 3. orden de liberacion: cuatro ojos -> el adaptador comprueba la cola simulada y ejecuta postsuper UNA vez
        Files.writeString(estadoPostfix, JSON.writeValueAsString(Map.of("colas", Map.of(cola, Map.of("queue_name", "hold", "recipients", List.of(Map.of("address", dest)))), "postsuper", List.of())));
        String orden = JSON.readTree(web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "falso positivo")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asString();
        assertEquals(0, ciclo(py, "ordenes", url, ordenes, "--postfix-estado", estadoPostfix.toString()).get("ejecutadas").asInt()); // sin aprobar no hay orden
        web(post("/api/correo/ordenes/" + orden + "/aprobar"), admin, null).andExpect(status().isOk());
        assertEquals("HTTP_403", ciclo(py, "ordenes", url, politicas, "--postfix-estado", estadoPostfix.toString()).get("error").asString()); // la clave de politicas no tira ordenes
        JsonNode ej = ciclo(py, "ordenes", url, ordenes, "--postfix-estado", estadoPostfix.toString());
        assertEquals(1, ej.get("ejecutadas").asInt(), ej.toString());
        JsonNode est = JSON.readTree(Files.readString(estadoPostfix));
        assertEquals("active", est.get("colas").get(cola).get("queue_name").asString());
        assertEquals(1, est.get("postsuper").size());
        ciclo(py, "ordenes", url, ordenes, "--postfix-estado", estadoPostfix.toString()); // reintento: la orden ya esta cerrada
        assertEquals(1, JSON.readTree(Files.readString(estadoPostfix)).get("postsuper").size()); // postsuper no se repite
        web(get("/api/correo/ordenes?senalId=" + senal), solicita, null).andExpect(jsonPath("$[0].estado").value("EJECUTADA")).andExpect(jsonPath("$[0].entregaConfirmada").value(false));

        // 4. la entrega la demuestra Postfix (status=sent), no la orden
        Path sent = archivo("sent.log", Instant.now() + " gw postfix/smtp[2]: " + cola + ": to=<" + dest + ">, relay=local, delay=0.1, delays=0/0/0/0, dsn=2.0.0, status=sent (delivered)\n");
        JsonNode ent = ciclo(py, "eventos", url, ingesta, "--postfix", sent.toString());
        Path rech = tmp.resolve("spool").resolve("rechazados");
        assertEquals(null, ent.get("error").isNull() ? null : ent.get("error").asString(), ent.toString());
        assertEquals(0, ent.get("rechazados").asInt(), ent + " " + (Files.exists(rech) ? Files.list(rech).filter(x -> x.toString().endsWith(".motivo")).map(x -> { try { return Files.readString(x); } catch (Exception e) { return "?"; } }).toList() : ""));
        web(get("/api/correo/ordenes?senalId=" + senal), solicita, null).andExpect(jsonPath("$[0].entregaConfirmada").value(true));

        // 5. falla de comunicacion: backend inalcanzable; el evento queda en la cola en disco y se entrega al volver
        String cola2 = cola();
        Path rs2 = archivo("rs2.json", JSON.writeValueAsString(Map.of("qid", cola2, "from", "a@lab.invalid", "rcpt", List.of(dest), "action", "no action")));
        JsonNode caido = ciclo(py, "eventos", "http://localhost:1/api/ingesta/correo", ingesta, "--rspamd", rs2.toString());
        assertEquals(1, caido.get("pendientes").asInt());
        assertTrue(caido.get("error").asString().length() > 0);
        tmp.resolve("spool").resolve("estado.json").toFile().delete(); // la espera creciente es del adaptador; aqui se salta para reintentar ya
        JsonNode vuelve = ciclo(py, "eventos", url, ingesta);
        assertEquals(0, vuelve.get("pendientes").asInt(), vuelve.toString());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ?", Integer.class, org.id(), cola2));

        // 6. cancelacion antes de que el gateway la tome: el adaptador no recibe nada y postsuper no corre
        String cola3 = cola();
        retenido(py, url, ingesta, cola3, dest);
        UUID senal3 = senalRetenida(org, cola3);
        Files.writeString(estadoPostfix, JSON.writeValueAsString(Map.of("colas", Map.of(cola3, Map.of("queue_name", "hold", "recipients", List.of(Map.of("address", dest)))), "postsuper", List.of())));
        String o3 = JSON.readTree(web(post("/api/correo/senales/" + senal3 + "/liberar"), solicita, Map.of("motivo", "x")).andReturn().getResponse().getContentAsString()).get("id").asString();
        web(post("/api/correo/ordenes/" + o3 + "/aprobar"), admin, null).andExpect(status().isOk());
        web(post("/api/correo/ordenes/" + o3 + "/cancelar"), solicita, Map.of("motivo", "ya no")).andExpect(status().isOk());
        assertEquals(0, ciclo(py, "ordenes", url, ordenes, "--postfix-estado", estadoPostfix.toString()).get("ejecutadas").asInt());
        assertEquals(0, JSON.readTree(Files.readString(estadoPostfix)).get("postsuper").size());

        // 7. expiracion: una aprobacion de mas de 60 min no se ejecuta
        String cola4 = cola();
        retenido(py, url, ingesta, cola4, dest);
        UUID senal4 = senalRetenida(org, cola4);
        Files.writeString(estadoPostfix, JSON.writeValueAsString(Map.of("colas", Map.of(cola4, Map.of("queue_name", "hold", "recipients", List.of(Map.of("address", dest)))), "postsuper", List.of())));
        String o4 = JSON.readTree(web(post("/api/correo/senales/" + senal4 + "/liberar"), solicita, Map.of("motivo", "x")).andReturn().getResponse().getContentAsString()).get("id").asString();
        web(post("/api/correo/ordenes/" + o4 + "/aprobar"), admin, null).andExpect(status().isOk());
        jdbc.update("UPDATE ordenes_correo SET decidida_at = now() - interval '2 hours' WHERE id = ?::uuid", o4);
        assertEquals(0, ciclo(py, "ordenes", url, ordenes, "--postfix-estado", estadoPostfix.toString()).get("ejecutadas").asInt());
        assertEquals("CANCELADA", jdbc.queryForObject("SELECT estado FROM ordenes_correo WHERE id = ?::uuid", String.class, o4));
        assertEquals(0, JSON.readTree(Files.readString(estadoPostfix)).get("postsuper").size());

        // 8. cola reutilizada: la orden apunta a otro destinatario del mensaje real -> el adaptador la rechaza sin ejecutar
        String cola5 = cola();
        retenido(py, url, ingesta, cola5, dest);
        UUID senal5 = senalRetenida(org, cola5);
        Files.writeString(estadoPostfix, JSON.writeValueAsString(Map.of("colas", Map.of(cola5, Map.of("queue_name", "hold", "recipients", List.of(Map.of("address", "otro@lab.invalid")))), "postsuper", List.of())));
        String o5 = JSON.readTree(web(post("/api/correo/senales/" + senal5 + "/liberar"), solicita, Map.of("motivo", "x")).andReturn().getResponse().getContentAsString()).get("id").asString();
        web(post("/api/correo/ordenes/" + o5 + "/aprobar"), admin, null).andExpect(status().isOk());
        ciclo(py, "ordenes", url, ordenes, "--postfix-estado", estadoPostfix.toString());
        assertEquals("FALLIDA", jdbc.queryForObject("SELECT estado FROM ordenes_correo WHERE id = ?::uuid", String.class, o5));
        assertEquals("MENSAJE_DISTINTO", jdbc.queryForObject("SELECT resultado_codigo FROM ordenes_correo WHERE id = ?::uuid", String.class, o5));
        assertEquals(0, JSON.readTree(Files.readString(estadoPostfix)).get("postsuper").size());
    }
}
