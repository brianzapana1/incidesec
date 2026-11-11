package com.incidesec.backend.ia;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Doble del servicio Python (contrato v1) para pruebas de integracion: respuestas por ruta configurables (normal, caido, lento, malformado,
 * error 500, ids ajenos...). Registra los cuerpos recibidos para comprobar QUE envia Spring (organizacion, permisos). No es el modelo real.
 */
final class StubIa {

    enum Modo { NORMAL, ABSTENCION, SIN_MODELO, CAIDO, LENTO, MALFORMADO, ERROR_500, ID_AJENO, SHA_DISTINTO, GENERATIVO }

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final String SHA = "a".repeat(64);
    static final Map<String, Modo> MODOS = new ConcurrentHashMap<>();
    static final List<Map.Entry<String, JsonNode>> RECIBIDOS = new CopyOnWriteArrayList<>();
    static volatile String versionModelo = "stub-v1";
    private static HttpServer servidor;

    static synchronized int iniciar() {
        if (servidor != null) return servidor.getAddress().getPort();
        try {
            servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        servidor.setExecutor(Executors.newFixedThreadPool(8));
        servidor.createContext("/", StubIa::atender);
        servidor.start();
        return servidor.getAddress().getPort();
    }

    static void reiniciar() {
        MODOS.clear();
        RECIBIDOS.clear();
        versionModelo = "stub-v1";
    }

    static List<JsonNode> recibidos(String ruta) {
        return RECIBIDOS.stream().filter(e -> e.getKey().equals(ruta)).map(Map.Entry::getValue).toList();
    }

    private static void atender(HttpExchange ex) throws IOException {
        String ruta = ex.getRequestURI().getPath();
        byte[] entrada = ex.getRequestBody().readAllBytes();
        if (ex.getRequestHeaders().getFirst("Content-Length") == null && entrada.length > 0) {
            responder(ex, 411, "{\"codigo\":\"LONGITUD_REQUERIDA\"}");
            return;
        }
        JsonNode cuerpo = entrada.length == 0 ? JSON.createObjectNode() : JSON.readTree(new String(entrada, StandardCharsets.UTF_8));
        RECIBIDOS.add(Map.entry(ruta, cuerpo));
        Modo modo = MODOS.getOrDefault(ruta, Modo.NORMAL);
        switch (modo) {
            case CAIDO -> { ex.close(); return; }
            case LENTO -> { try { Thread.sleep(3000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
            case MALFORMADO -> { responder(ex, 200, "{no es json"); return; }
            case ERROR_500 -> { responder(ex, 500, "{\"codigo\":\"ERROR_INTERNO\"}"); return; }
            case SIN_MODELO -> { responder(ex, 503, "{\"codigo\":\"MODELO_NO_DISPONIBLE\",\"motivo\":\"SIN_MODELO\"}"); return; }
            default -> { }
        }
        responder(ex, 200, JSON.writeValueAsString(respuesta(ruta, cuerpo, modo)));
    }

    private static ObjectNode modelo(String sha) {
        return JSON.createObjectNode().put("version_modelo", versionModelo).put("sha256_modelo", sha).put("estado", "BORRADOR").put("datos_ensayo", true)
                .put("version_taxonomia", "v2-PROPUESTA-no-aprobada").put("sha256_dataset", "b".repeat(64));
    }

    private static JsonNode respuesta(String ruta, JsonNode c, Modo modo) {
        ObjectNode r = JSON.createObjectNode().put("version_contrato", "1");
        switch (ruta) {
            case "/v1/estado" -> {
                r.putObject("clasificador").put("disponible", true).put("version_modelo", versionModelo).put("version_taxonomia", "v2-PROPUESTA-no-aprobada")
                        .put("datos_ensayo", true);
                ObjectNode m = r.putObject("mecanismos");
                m.putObject("similares").put("version", "similares-coseno-1").put("umbral_por_defecto", 0.1);
                m.putObject("resumen").put("version", "resumen-estructurado-1");
                m.putObject("asistente").put("version", "asistente-reglas-2");
            }
            case "/v1/clasificar" -> {
                boolean abst = modo == Modo.ABSTENCION;
                r.put("categoria", abst ? null : "PHISHING").put("abstencion", abst).put("margen", abst ? 0.01 : 0.8).put("umbral", 0.05);
                r.set("modelo", modelo(modo == Modo.SHA_DISTINTO ? "c".repeat(64) : SHA));
            }
            case "/v1/similares" -> {
                ArrayNode res = r.put("version_mecanismo", "similares-coseno-1").put("umbral", 0.1).put("umbral_validado", false).putArray("resultados");
                if (modo == Modo.ID_AJENO) res.addObject().put("id", "00000000-0000-0000-0000-000000000001").put("similitud", 0.9);
                else c.path("documentos").valueStream().limit(2).forEach(d -> res.addObject().put("id", d.path("id").asString()).put("similitud", 0.5));
                r.put("sin_antecedentes", res.isEmpty());
            }
            case "/v1/resumen" -> {
                r.put("version_mecanismo", "resumen-estructurado-1").put("generativo", modo == Modo.GENERATIVO);
                r.putArray("hechos").addObject().put("etiqueta", "Titulo").put("texto", c.path("contexto").path("incidente").path("titulo").asString())
                        .put("fuente", "incidente.titulo");
                ArrayNode ev = r.putArray("evidencias_consultadas");
                if (modo == Modo.ID_AJENO) ev.addObject().put("id", "inventada");
                else c.path("contexto").path("evidencias").forEach(e -> ev.addObject().put("id", e.path("id").asString()).put("texto", e.path("nombre").asString()));
                r.putArray("acciones_registradas");
                r.putArray("incertidumbres");
                r.putArray("datos_desconocidos");
                r.putObject("estado_actual").put("texto", c.path("contexto").path("incidente").path("estado").asString()).put("fuente", "incidente.estado");
            }
            case "/v1/asistente" -> {
                ArrayNode refs = r.put("version_mecanismo", "asistente-reglas-2").put("intencion", "SENALES_PENDIENTES").put("texto", "Senales pendientes: 0.")
                        .put("hay_datos", true).put("rechazada", false).put("ejecuta_acciones", false).put("generativo", false).putArray("referencias");
                if (modo == Modo.ID_AJENO) refs.add("senal:00000000-0000-0000-0000-000000000001");
                r.putArray("advertencias");
            }
            default -> r.put("codigo", "NO_ENCONTRADO");
        }
        return r;
    }

    private static void responder(HttpExchange ex, int estado, String cuerpo) throws IOException {
        byte[] b = cuerpo.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(estado, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    private StubIa() {
    }
}
