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

    /** fin: motivo de terminacion del proveedor ("stop", "length", ...); ms: latencia de la llamada. */
    public record Generacion(String texto, String modelo, Integer tokensEntrada, Integer tokensSalida, String fin, long ms) {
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
    /** "openai" (POST {url}/chat/completions) u "ollama" (POST {url}/api/chat con options.num_ctx). */
    private final boolean nativoOllama;
    private final int contextoTokens;
    private final HttpClient http;
    private final Semaphore cupos;

    public ProveedorLlm(boolean habilitado, String url, String modelo, String apiKey, int timeoutMs, int maxTokens, double temperatura,
            int maxConcurrentes, boolean permitirRemoto) {
        this(habilitado, url, modelo, apiKey, timeoutMs, maxTokens, temperatura, maxConcurrentes, permitirRemoto, "openai", 8192);
    }

    /**
     * Con Ollama, el endpoint OpenAI-compatible usa la ventana por defecto del servidor y TRUNCA el prompt sin avisar (medido el 2026-11-12:
     * 2050 tokens de 4536; se perdian las instrucciones del sistema). Por eso el laboratorio usa protocolo "ollama", que fija num_ctx.
     */
    @org.springframework.beans.factory.annotation.Autowired
    public ProveedorLlm(@Value("${incidesec.llm.habilitado:false}") boolean habilitado,
            @Value("${incidesec.llm.url:http://127.0.0.1:11434/v1}") String url, @Value("${incidesec.llm.modelo:}") String modelo,
            @Value("${incidesec.llm.api-key:}") String apiKey, @Value("${incidesec.llm.timeout-ms:120000}") int timeoutMs,
            @Value("${incidesec.llm.max-tokens:1200}") int maxTokens, @Value("${incidesec.llm.temperatura:0.3}") double temperatura,
            @Value("${incidesec.llm.max-concurrentes:2}") int maxConcurrentes, @Value("${incidesec.llm.permitir-remoto:false}") boolean permitirRemoto,
            @Value("${incidesec.llm.protocolo:openai}") String protocolo, @Value("${incidesec.llm.contexto-tokens:8192}") int contextoTokens) {
        this.habilitado = habilitado;
        this.modelo = modelo == null ? "" : modelo.trim();
        this.apiKey = apiKey == null ? "" : apiKey;
        this.maxTokens = Math.max(64, Math.min(maxTokens, 4000));
        this.temperatura = temperatura;
        this.timeoutMs = Math.max(1000, timeoutMs);
        this.cupos = new Semaphore(Math.max(1, maxConcurrentes), true);
        if (!"openai".equals(protocolo) && !"ollama".equals(protocolo)) throw new IllegalStateException("incidesec.llm.protocolo debe ser openai u ollama.");
        this.nativoOllama = "ollama".equals(protocolo);
        this.contextoTokens = Math.max(2048, Math.min(contextoTokens, 32768));
        String base = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        if (nativoOllama && base.endsWith("/v1")) base = base.substring(0, base.length() - 3); // /v1 es solo del protocolo OpenAI-compatible
        URI u;
        try {
            u = URI.create(nativoOllama ? base + "/api/chat" : base + "/chat/completions");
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

    /** Ollama descarga el modelo a los 5 min sin uso por defecto: la primera consulta pagaba ~3 s de carga (medido). */
    static final String KEEP_ALIVE = "30m";

    /**
     * Precarga controlada al arrancar (solo Ollama local nativo): una peticion sin mensajes carga el modelo en GPU sin generar nada.
     * Asincrona y sin efecto si falla: el chat sigue funcionando y la primera consulta carga el modelo.
     */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void precargar() {
        if (!habilitado || !nativoOllama || !local) return;
        try {
            ObjectNode c = JSON.createObjectNode().put("model", modelo).put("keep_alive", KEEP_ALIVE);
            c.putArray("messages");
            c.putObject("options").put("num_ctx", contextoTokens); // mismo num_ctx que las consultas: si difiere, Ollama recarga el modelo
            byte[] cuerpo = JSON.writeValueAsBytes(c);
            http.sendAsync(HttpRequest.newBuilder(destino).timeout(Duration.ofSeconds(60)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(cuerpo)).build(), HttpResponse.BodyHandlers.discarding())
                    .whenComplete((r, e) -> log.info("proveedor LLM: precarga del modelo {}", e == null && r.statusCode() / 100 == 2 ? "completada" : "no realizada"));
        } catch (JacksonException e) {
            log.warn("proveedor LLM: precarga no realizada");
        }
    }

    public Generacion generar(List<Mensaje> mensajes) {
        return generar(mensajes, temperatura);
    }

    /** Igual que {@link #generar(List)} (sin streaming) con otra temperatura: el evaluador de correo (F8) usa una baja para respuestas estables. */
    public Generacion generar(List<Mensaje> mensajes, double temperaturaLlamada) {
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
            long t0 = System.currentTimeMillis();
            ObjectNode cuerpo = JSON.createObjectNode().put("model", modelo).put("stream", false);
            if (nativoOllama) {
                cuerpo.put("keep_alive", KEEP_ALIVE);
                cuerpo.putObject("options").put("num_ctx", contextoTokens).put("num_predict", maxTokens).put("temperature", temperaturaLlamada);
            } else {
                cuerpo.put("temperature", temperaturaLlamada).put("max_tokens", maxTokens);
            }
            var arr = cuerpo.putArray("messages");
            mensajes.forEach(m -> arr.addObject().put("role", m.rol()).put("content", m.contenido()));
            HttpRequest.Builder req = HttpRequest.newBuilder(destino).timeout(Duration.ofMillis(timeoutMs)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(cuerpo)));
            if (!apiKey.isBlank()) req.header("Authorization", "Bearer " + apiKey);
            // Plazo total: la respuesta (cabeceras + cuerpo acotado) debe completarse dentro de timeoutMs o se cancela.
            llamada = http.sendAsync(req.build(), HttpResponse.BodyHandlers.ofInputStream()).thenApply(resp -> leer(resp, flujo));
            byte[] datos = llamada.get(timeoutMs, TimeUnit.MILLISECONDS);
            JsonNode r = JSON.readTree(new String(datos, StandardCharsets.UTF_8));
            JsonNode texto = nativoOllama ? r.path("message").path("content") : r.path("choices").path(0).path("message").path("content");
            if (!texto.isString() || texto.asString().isBlank()) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_RESPUESTA_INVALIDA", "El modelo devolvio una respuesta vacia o con formato inesperado.");
            }
            long ms = System.currentTimeMillis() - t0;
            Integer entrada, salida;
            String fin;
            if (nativoOllama) {
                entrada = entero(r, "prompt_eval_count");
                salida = entero(r, "eval_count");
                fin = r.path("done_reason").asString("?");
            } else {
                entrada = entero(r.path("usage"), "prompt_tokens");
                salida = entero(r.path("usage"), "completion_tokens");
                fin = r.path("choices").path(0).path("finish_reason").asString("?");
            }
            // Medido 2026-11-12 (rendimiento_llm.py): con num_ctx 8192 un prompt de 6346 tokens se procesa entero; el riesgo real es que
            // prompt + salida maxima no quepan en la ventana.
            if (entrada != null && entrada + maxTokens > contextoTokens) log.warn("proveedor LLM: el prompt y la salida pueden no caber en la ventana (tokensEntrada={} maxSalida={} ventana={})", entrada, maxTokens, contextoTokens);
            return new Generacion(texto.asString(), r.path("model").asString(modelo), entrada, salida, fin, ms);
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

    /**
     * Generacion en vivo (D-IA-33): pide stream=true y entrega cada fragmento de texto en cuanto llega (NDJSON de Ollama o SSE del protocolo
     * OpenAI-compatible). Mismas garantias que generar: cupos, plazo TOTAL (un temporizador cierra el flujo al vencer), tamano acotado y
     * nada registrado. Si alFragmento lanza una excepcion (el cliente se desconecto, la sesion cambio) se propaga tal cual y se cierra la
     * conexion con el proveedor, que deja de generar. Devuelve el texto completo y las metricas, como generar.
     */
    public Generacion generar(List<Mensaje> mensajes, java.util.function.Consumer<String> alFragmento) {
        if (!habilitado) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LLM_DESHABILITADO", "El asistente conversacional no esta habilitado en este servidor.");
        boolean conCupo;
        try {
            conCupo = cupos.tryAcquire(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            conCupo = false;
        }
        if (!conCupo) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LLM_OCUPADO", "El modelo esta atendiendo otras consultas; intente de nuevo.", 10L);
        long t0 = System.currentTimeMillis(), limite = t0 + timeoutMs;
        java.util.concurrent.atomic.AtomicReference<InputStream> flujo = new java.util.concurrent.atomic.AtomicReference<>();
        CompletableFuture<HttpResponse<InputStream>> llamada = null;
        java.util.concurrent.ScheduledFuture<?> vencimiento = null;
        try {
            ObjectNode cuerpo = JSON.createObjectNode().put("model", modelo).put("stream", true);
            if (nativoOllama) {
                cuerpo.put("keep_alive", KEEP_ALIVE);
                cuerpo.putObject("options").put("num_ctx", contextoTokens).put("num_predict", maxTokens).put("temperature", temperatura);
            } else {
                cuerpo.put("temperature", temperatura).put("max_tokens", maxTokens);
                cuerpo.putObject("stream_options").put("include_usage", true);
            }
            var arr = cuerpo.putArray("messages");
            mensajes.forEach(m -> arr.addObject().put("role", m.rol()).put("content", m.contenido()));
            HttpRequest.Builder req = HttpRequest.newBuilder(destino).timeout(Duration.ofMillis(timeoutMs)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(cuerpo)));
            if (!apiKey.isBlank()) req.header("Authorization", "Bearer " + apiKey);
            llamada = http.sendAsync(req.build(), HttpResponse.BodyHandlers.ofInputStream());
            HttpResponse<InputStream> resp = llamada.get(timeoutMs, TimeUnit.MILLISECONDS);
            flujo.set(resp.body());
            if (resp.statusCode() / 100 != 2) {
                log.warn("el proveedor LLM respondio {}", resp.statusCode());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_ERROR", "El modelo no pudo responder; no se guardo ninguna respuesta.");
            }
            // plazo total: al vencer se cierra el flujo y la lectura bloqueada termina (un proveedor que gotea no retiene el cupo)
            vencimiento = PLAZOS.schedule(() -> cerrar(flujo), Math.max(1, limite - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            var lector = new java.io.BufferedReader(new java.io.InputStreamReader(resp.body(), StandardCharsets.UTF_8));
            StringBuilder texto = new StringBuilder();
            long leidos = 0, primero = -1;
            Integer entrada = null, salida = null;
            String fin = "?", modeloResp = modelo;
            boolean terminado = false; // EOF sin done/[DONE]/finish_reason = respuesta cortada: nunca se guarda como completa (auditoria ALTO-2)
            for (String linea; (linea = linea(lector)) != null;) {
                leidos += linea.length() + 1;
                if (leidos > MAX_RESPUESTA_BYTES) throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_RESPUESTA_INVALIDA", "La respuesta del modelo supera el tamano permitido.");
                if (!nativoOllama) {
                    if (!linea.startsWith("data:")) continue;
                    linea = linea.substring(5).strip();
                    if ("[DONE]".equals(linea)) {
                        terminado = true;
                        break;
                    }
                }
                if (linea.isBlank()) continue;
                JsonNode r = JSON.readTree(linea);
                if (r.has("error")) throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_ERROR", "El modelo no pudo responder; no se guardo ninguna respuesta.");
                modeloResp = r.path("model").asString(modeloResp);
                JsonNode eleccion = r.path("choices").path(0);
                String d = nativoOllama ? r.path("message").path("content").asString("") : eleccion.path("delta").path("content").asString("");
                if (!d.isEmpty()) {
                    if (primero < 0) primero = System.currentTimeMillis() - t0;
                    texto.append(d);
                    alFragmento.accept(d);
                }
                if (nativoOllama && r.path("done").asBoolean(false)) {
                    terminado = true;
                    entrada = entero(r, "prompt_eval_count");
                    salida = entero(r, "eval_count");
                    fin = r.path("done_reason").asString("?");
                    break;
                }
                if (!nativoOllama) {
                    if (eleccion.path("finish_reason").isString()) {
                        fin = eleccion.path("finish_reason").asString();
                        terminado = true;
                    }
                    if (r.path("usage").isObject()) {
                        entrada = entero(r.path("usage"), "prompt_tokens");
                        salida = entero(r.path("usage"), "completion_tokens");
                    }
                }
            }
            if (System.currentTimeMillis() >= limite) throw tiempoAgotado();
            if (!terminado) {
                log.warn("proveedor LLM: el flujo termino sin marca de fin");
                throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_RESPUESTA_INCOMPLETA", "La respuesta del modelo llego incompleta; no se guardo nada.");
            }
            if (texto.isEmpty() || texto.toString().isBlank()) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_RESPUESTA_INVALIDA", "El modelo devolvio una respuesta vacia o con formato inesperado.");
            }
            long ms = System.currentTimeMillis() - t0;
            log.info("proveedor LLM: en vivo primerFragmentoMs={} totalMs={}", primero, ms); // sin textos
            if (entrada != null && entrada + maxTokens > contextoTokens) log.warn("proveedor LLM: el prompt y la salida pueden no caber en la ventana (tokensEntrada={} maxSalida={} ventana={})", entrada, maxTokens, contextoTokens);
            return new Generacion(texto.toString(), modeloResp, entrada, salida, fin, ms);
        } catch (TimeoutException e) {
            throw tiempoAgotado();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof java.net.http.HttpTimeoutException) throw tiempoAgotado();
            log.warn("proveedor LLM no disponible: {}", e.getCause() == null ? "?" : e.getCause().getClass().getSimpleName());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LLM_NO_DISPONIBLE", "El modelo generativo no esta disponible.");
        } catch (IOException e) { // flujo cerrado por el plazo total o conexion perdida con el proveedor
            if (System.currentTimeMillis() >= limite) throw tiempoAgotado();
            log.warn("proveedor LLM: flujo interrumpido ({})", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LLM_NO_DISPONIBLE", "El modelo generativo no esta disponible.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LLM_NO_DISPONIBLE", "El modelo generativo no esta disponible.");
        } catch (JacksonException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_RESPUESTA_INVALIDA", "El modelo devolvio una respuesta con formato inesperado.");
        } finally {
            if (vencimiento != null) vencimiento.cancel(false);
            // cabeceras que llegan despues del plazo: se cierran al llegar para que el proveedor deje de generar (auditoria MEDIO-2)
            if (llamada != null) llamada.thenAccept(r -> cerrarSilencioso(r.body()));
            cerrar(flujo); // corta la conexion: el proveedor deja de generar (cancelacion, error o fin)
            cupos.release();
        }
    }

    /** Un hilo daemon para los plazos totales de las respuestas en vivo (se cancelan al terminar). */
    private static final java.util.concurrent.ScheduledExecutorService PLAZOS = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "llm-plazos");
        t.setDaemon(true);
        return t;
    });
    static final int MAX_LINEA = 64 * 1024;

    /** readLine acotado: una linea de mas de MAX_LINEA caracteres es una respuesta invalida (sin acumular memoria sin limite). */
    private static String linea(java.io.BufferedReader in) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int c; (c = in.read()) != -1;) {
            if (c == '\n') return sb.toString();
            if (sb.length() >= MAX_LINEA) throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_RESPUESTA_INVALIDA", "La respuesta del modelo supera el tamano permitido.");
            if (c != '\r') sb.append((char) c);
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    private static void cerrarSilencioso(InputStream in) {
        try {
            in.close();
        } catch (IOException ignorada) {
            // ya cerrado
        }
    }

    private static ApiException tiempoAgotado() {
        log.warn("proveedor LLM: tiempo agotado");
        return new ApiException(HttpStatus.GATEWAY_TIMEOUT, "LLM_TIEMPO_AGOTADO", "El modelo tardo demasiado en responder.");
    }

    private static void cerrar(java.util.concurrent.atomic.AtomicReference<InputStream> flujo) {
        InputStream in = flujo.get();
        if (in == null) return;
        try {
            in.close();
        } catch (IOException ignorada) {
            // ya cerrado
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
