package com.incidesec.backend.ia.servicio;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Adaptador del modelo generativo (LLM) por el protocolo "OpenAI-compatible" POST {url}/chat/completions, que exponen Ollama, llama.cpp
 * server, LM Studio y vLLM; el modelo se elige por configuracion (incidesec.llm.*). Apagado por defecto.
 * Seguridad: solo loopback salvo incidesec.llm.permitir-remoto=true (enviar datos de incidentes a un tercero exige autorizacion expresa
 * y https); sin redirecciones; plazo TOTAL (cabeceras y cuerpo: un proveedor que gotea bytes no retiene los cupos); respuesta acotada;
 * cupos simultaneos. Nunca registra mensajes, respuestas ni la URL/clave. El LLM no recibe credenciales de BD ni herramientas.
 */
@Component
public class ProveedorLlm {

    public record Mensaje(String rol, String contenido) {
    }

    public record Generacion(String texto, String modelo, Integer tokensEntrada, Integer tokensSalida) {
    }

    static final int MAX_RESPUESTA_BYTES = 512 * 1024;
    private static final Logger log = LoggerFactory.getLogger(ProveedorLlm.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final boolean habilitado;
    private final boolean local;
    private final String modelo;
    private final String apiKey;
    private final int maxTokens;
    private final double temperatura;
    private final long timeoutMs;
    private final URI destino;
    private final HttpClient http;
    private final Semaphore cupos;

    public ProveedorLlm(@Value("${incidesec.llm.habilitado:false}") boolean habilitado,
            @Value("${incidesec.llm.url:http://127.0.0.1:11434/v1}") String url, @Value("${incidesec.llm.modelo:}") String modelo,
            @Value("${incidesec.llm.api-key:}") String apiKey, @Value("${incidesec.llm.timeout-ms:120000}") int timeoutMs,
            @Value("${incidesec.llm.max-tokens:700}") int maxTokens, @Value("${incidesec.llm.temperatura:0.1}") double temperatura,
            @Value("${incidesec.llm.max-concurrentes:2}") int maxConcurrentes, @Value("${incidesec.llm.permitir-remoto:false}") boolean permitirRemoto) {
        this.habilitado = habilitado;
        this.modelo = modelo == null ? "" : modelo.trim();
        this.apiKey = apiKey == null ? "" : apiKey;
        this.maxTokens = Math.max(64, Math.min(maxTokens, 4000));
        this.temperatura = temperatura;
        this.timeoutMs = Math.max(1000, timeoutMs);
        this.cupos = new Semaphore(Math.max(1, maxConcurrentes), true);
        URI u;
        try {
            u = URI.create(url.endsWith("/") ? url + "chat/completions" : url + "/chat/completions");
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("incidesec.llm.url no es una URL valida."); // sin repetir la URL: podria llevar credenciales
        }
        this.destino = u;
        this.local = ClienteIa.esLoopback(u.getHost());
        if (habilitado) {
            if (this.modelo.isEmpty()) throw new IllegalStateException("incidesec.llm.modelo es obligatorio cuando el LLM esta habilitado.");
            if (!local && !permitirRemoto) {
                throw new IllegalStateException("incidesec.llm.url debe ser local (127.0.0.1/localhost): enviar incidentes a un proveedor externo exige "
                        + "incidesec.llm.permitir-remoto=true y autorizacion expresa.");
            }
            if (!local && !"https".equalsIgnoreCase(u.getScheme())) throw new IllegalStateException("Un proveedor LLM remoto exige https.");
        }
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    public boolean habilitado() {
        return habilitado;
    }

    /** true si el proveedor configurado es de esta maquina (loopback). */
    public boolean local() {
        return local;
    }

    public String modelo() {
        return modelo;
    }

    public Generacion generar(List<Mensaje> mensajes) {
        if (!habilitado) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LLM_DESHABILITADO", "El asistente conversacional no esta habilitado en este servidor.");
        boolean conCupo;
        try {
            conCupo = cupos.tryAcquire(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            conCupo = false;
        }
        if (!conCupo) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LLM_OCUPADO", "El modelo esta atendiendo otras consultas; intente de nuevo.", 10L);
        CompletableFuture<byte[]> llamada = null;
        java.util.concurrent.atomic.AtomicReference<InputStream> flujo = new java.util.concurrent.atomic.AtomicReference<>();
        try {
            ObjectNode cuerpo = JSON.createObjectNode().put("model", modelo).put("stream", false).put("temperature", temperatura).put("max_tokens", maxTokens);
            var arr = cuerpo.putArray("messages");
            mensajes.forEach(m -> arr.addObject().put("role", m.rol()).put("content", m.contenido()));
            HttpRequest.Builder req = HttpRequest.newBuilder(destino).timeout(Duration.ofMillis(timeoutMs)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(cuerpo)));
            if (!apiKey.isBlank()) req.header("Authorization", "Bearer " + apiKey);
            // Plazo total: la respuesta (cabeceras + cuerpo acotado) debe completarse dentro de timeoutMs o se cancela.
            llamada = http.sendAsync(req.build(), HttpResponse.BodyHandlers.ofInputStream()).thenApply(resp -> leer(resp, flujo));
            byte[] datos = llamada.get(timeoutMs, TimeUnit.MILLISECONDS);
            JsonNode r = JSON.readTree(new String(datos, StandardCharsets.UTF_8));
            JsonNode texto = r.path("choices").path(0).path("message").path("content");
            if (!texto.isString() || texto.asString().isBlank()) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_RESPUESTA_INVALIDA", "El modelo devolvio una respuesta vacia o con formato inesperado.");
            }
            JsonNode uso = r.path("usage");
            return new Generacion(texto.asString(), r.path("model").asString(modelo), entero(uso, "prompt_tokens"), entero(uso, "completion_tokens"));
        } catch (TimeoutException e) {
            log.warn("proveedor LLM: tiempo agotado");
            throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "LLM_TIEMPO_AGOTADO", "El modelo tardo demasiado en responder.");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof ApiException a) throw a;
            // el plazo del request (cabeceras) puede vencer antes que el plazo total: es el mismo caso, tiempo agotado (504)
            if (e.getCause() instanceof java.net.http.HttpTimeoutException) {
                log.warn("proveedor LLM: tiempo agotado");
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "LLM_TIEMPO_AGOTADO", "El modelo tardo demasiado en responder.");
            }
            log.warn("proveedor LLM no disponible: {}", e.getCause() == null ? "?" : e.getCause().getClass().getSimpleName());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LLM_NO_DISPONIBLE", "El modelo generativo no esta disponible.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LLM_NO_DISPONIBLE", "El modelo generativo no esta disponible.");
        } catch (JacksonException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_RESPUESTA_INVALIDA", "El modelo devolvio una respuesta con formato inesperado.");
        } finally {
            if (llamada != null) llamada.cancel(true);
            InputStream in = flujo.get();
            if (in != null) {
                try {
                    in.close(); // aborta una lectura bloqueada (proveedor que gotea bytes): el hilo no queda retenido
                } catch (IOException ignorada) {
                    // ya cerrado
                }
            }
            cupos.release();
        }
    }

    /** Lee el cuerpo acotado; un estado no 2xx es error del proveedor (su cuerpo no se registra). Cierra el flujo siempre. */
    private static byte[] leer(HttpResponse<InputStream> resp, java.util.concurrent.atomic.AtomicReference<InputStream> flujo) {
        flujo.set(resp.body());
        try (InputStream in = resp.body()) {
            if (resp.statusCode() / 100 != 2) {
                log.warn("el proveedor LLM respondio {}", resp.statusCode());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_ERROR", "El modelo no pudo responder; no se guardo ninguna respuesta.");
            }
            byte[] datos = in.readNBytes(MAX_RESPUESTA_BYTES + 1);
            if (datos.length > MAX_RESPUESTA_BYTES) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_RESPUESTA_INVALIDA", "La respuesta del modelo supera el tamano permitido.");
            }
            return datos;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static Integer entero(JsonNode n, String campo) {
        return n.path(campo).isInt() ? n.path(campo).asInt() : null;
    }
}
