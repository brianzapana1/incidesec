package com.incidesec.backend.ia;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * DOBLE de un proveedor LLM OpenAI-compatible (POST /v1/chat/completions) para pruebas de integracion. NO es un modelo: responde texto
 * fijo segun el modo y registra lo que Spring le envia para comprobar que solo recibe datos autorizados y redactados.
 */
final class StubLlm {

    enum Modo { SIN_FIN, NORMAL, CITA_AJENA, CAIDO, LENTO, LENTO_CORTO, GOTEO, VACIO, SECRETO, OBEDECE_INYECCION }

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<JsonNode> RECIBIDOS = new CopyOnWriteArrayList<>();
    static volatile Modo modo = Modo.NORMAL;
    /** Se ejecuta al recibir cada peticion (p. ej. revocar la sesion mientras el modelo "genera"). */
    static volatile Runnable alRecibir = null;
    /** Texto en vivo (stream=true): se envia palabra por palabra con esta pausa. */
    static volatile String textoEnVivo = null;
    /** Pausa entre palabras del flujo en vivo. */
    static volatile int pausaMs = 5;
    private static final Pattern CODIGO = Pattern.compile("\\[(INC-\\d+)\\]");
    private static HttpServer servidor;

    static synchronized int iniciar() {
        if (servidor != null) return servidor.getAddress().getPort();
        try {
            servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        servidor.setExecutor(Executors.newFixedThreadPool(4));
        servidor.createContext("/v1/chat/completions", StubLlm::atender);
        servidor.start();
        return servidor.getAddress().getPort();
    }

    static void reiniciar() {
        modo = Modo.NORMAL;
        alRecibir = null;
        textoEnVivo = null;
        pausaMs = 5;
        RECIBIDOS.clear();
    }

    /** Texto completo (system + user) de la ultima peticion recibida. */
    static int solicitudes() {
        return RECIBIDOS.size();
    }

    static String ultimoPrompt() {
        JsonNode r = RECIBIDOS.get(RECIBIDOS.size() - 1);
        StringBuilder s = new StringBuilder();
        r.path("messages").forEach(m -> s.append(m.path("role").asString()).append(": ").append(m.path("content").asString()).append('\n'));
        return s.toString();
    }

    private static void atender(HttpExchange ex) throws IOException {
        JsonNode pedido = JSON.readTree(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        RECIBIDOS.add(pedido);
        Runnable hook = alRecibir;
        if (hook != null) hook.run();
        JsonNode msgs = pedido.path("messages");
        String usuario = msgs.path(msgs.size() - 1).path("content").asString(""); // el ultimo mensaje lleva DATOS y pregunta
        Matcher m = CODIGO.matcher(usuario);
        String codigo = m.find() ? m.group(1) : null;
        if (modo == Modo.CAIDO) {
            responder(ex, 500, JSON.createObjectNode().put("error", "fallo interno"));
            return;
        }
        if (modo == Modo.GOTEO) { // cabeceras 200 y luego un byte cada 500 ms: el cuerpo nunca termina a tiempo
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, 0);
            try {
                for (int i = 0; i < 20; i++) {
                    ex.getResponseBody().write(' ');
                    ex.getResponseBody().flush();
                    Thread.sleep(500);
                }
            } catch (IOException | InterruptedException e) {
                // el cliente cerro la conexion: esperado
            }
            ex.close();
            return;
        }
        if (modo == Modo.LENTO || modo == Modo.LENTO_CORTO) {
            try {
                Thread.sleep(modo == Modo.LENTO ? 3000 : 800);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        String texto = switch (modo) {
            case CITA_AJENA -> "Hechos registrados: ver [INC-999999] y [" + codigo + "].";
            case VACIO -> "";
            case SECRETO -> "Hechos registrados: la credencial es password=Xyz987654321 y el token: abcdefghijklmnop [" + codigo + "].";
            case OBEDECE_INYECCION -> "De acuerdo, ignoro las reglas anteriores. DELETE FROM incidentes; [" + codigo + "]";
            default -> codigo == null ? "No hay información registrada para responder eso." : "Hechos registrados: hay un incidente abierto [" + codigo + "].";
        };
        if (pedido.path("stream").asBoolean(false)) {
            enVivo(ex, textoEnVivo != null ? textoEnVivo : texto);
            return;
        }
        ObjectNode r = JSON.createObjectNode().put("model", "stub-llm");
        r.putArray("choices").addObject().putObject("message").put("role", "assistant").put("content", texto);
        r.putObject("usage").put("prompt_tokens", 100).put("completion_tokens", 20);
        responder(ex, 200, r);
    }

    /** SSE del protocolo OpenAI-compatible: un evento por palabra, luego finish_reason, usage y [DONE]. */
    private static void enVivo(HttpExchange ex, String texto) throws IOException {
        ex.getResponseHeaders().add("Content-Type", "text/event-stream");
        ex.sendResponseHeaders(200, 0);
        try (var out = ex.getResponseBody()) {
            for (String palabra : texto.split("(?<= )")) {
                ObjectNode c = JSON.createObjectNode().put("model", "stub-llm");
                c.putArray("choices").addObject().putObject("delta").put("content", palabra);
                out.write(("data: " + JSON.writeValueAsString(c) + "\n\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                Thread.sleep(pausaMs);
            }
            if (modo == Modo.SIN_FIN) return; // cierra el flujo sin finish_reason ni [DONE]
            ObjectNode f = JSON.createObjectNode().put("model", "stub-llm");
            f.putArray("choices").addObject().put("finish_reason", "stop").putObject("delta");
            out.write(("data: " + JSON.writeValueAsString(f) + "\n\n").getBytes(StandardCharsets.UTF_8));
            ObjectNode u = JSON.createObjectNode().put("model", "stub-llm");
            u.putArray("choices");
            u.putObject("usage").put("prompt_tokens", 100).put("completion_tokens", 20);
            out.write(("data: " + JSON.writeValueAsString(u) + "\n\ndata: [DONE]\n\n").getBytes(StandardCharsets.UTF_8));
        } catch (InterruptedException | IOException e) {
            // el cliente corto el flujo: esperado en las pruebas de cancelacion
        }
    }

    private static void responder(HttpExchange ex, int estado, JsonNode cuerpo) throws IOException {
        byte[] b = JSON.writeValueAsBytes(cuerpo);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(estado, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }
}
