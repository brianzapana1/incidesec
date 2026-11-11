package com.incidesec.backend.ia.servicio;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cliente del servicio auxiliar de IA en Python (contrato v1, docs/ia/INTEGRACION_SPRING_PYTHON.md). Solo habla con 127.0.0.1: el
 * servicio recibe texto de incidentes y no debe salir de la maquina. Limites: tiempo de conexion y de respuesta, tamano maximo de la
 * respuesta, numero maximo de llamadas simultaneas. Nunca registra cuerpos (pueden contener texto de incidentes), solo rutas y estados.
 */
@Component
public class ClienteIa {

    public static final String CABECERA_TOKEN = "X-Incidesec-Ia-Token";
    static final int MAX_RESPUESTA_BYTES = 2 * 1024 * 1024;
    private static final Logger log = LoggerFactory.getLogger(ClienteIa.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Respuesta cruda ya leida y acotada. */
    public record Respuesta(int estado, JsonNode cuerpo) {
    }

    private final boolean habilitada;
    private final RestClient http;
    private final String token;
    private final Semaphore cupos;
    private final long esperaCupoMs;

    public ClienteIa(@Value("${incidesec.ia.habilitada:false}") boolean habilitada, @Value("${incidesec.ia.url:http://127.0.0.1:8090}") String url,
            @Value("${incidesec.ia.timeout-ms:5000}") int timeoutMs, @Value("${incidesec.ia.token:}") String token,
            @Value("${incidesec.ia.max-concurrentes:4}") int maxConcurrentes, @Value("${incidesec.ia.espera-cupo-ms:2000}") long esperaCupoMs) {
        this.habilitada = habilitada;
        this.token = token == null ? "" : token;
        this.cupos = new Semaphore(Math.max(1, maxConcurrentes), true);
        this.esperaCupoMs = esperaCupoMs;
        URI u = URI.create(url);
        if (habilitada && !esLoopback(u.getHost())) {
            throw new IllegalStateException("incidesec.ia.url debe apuntar a 127.0.0.1/localhost: el servicio de IA recibe texto de incidentes");
        }
        if (habilitada && this.token.isBlank()) { // fail-closed: sin token cualquier proceso local podria usar el servicio
            throw new IllegalStateException("incidesec.ia.token (INCIDESEC_IA_TOKEN) es obligatorio cuando la IA esta habilitada.");
        }
        HttpClient cliente = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).followRedirects(HttpClient.Redirect.NEVER).build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(cliente);
        fabrica.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.http = RestClient.builder().baseUrl(url).requestFactory(fabrica).build();
    }

    static boolean esLoopback(String host) {
        if (host == null) return false;
        try {
            return InetAddress.getByName(host).isLoopbackAddress();
        } catch (IOException e) {
            return false;
        }
    }

    private void cabeceras(org.springframework.http.HttpHeaders h) {
        if (!token.isEmpty()) h.set(CABECERA_TOKEN, token);
    }

    public boolean habilitada() {
        return habilitada;
    }

    public Respuesta get(String ruta) {
        return llamar(ruta, null);
    }

    public Respuesta post(String ruta, Object cuerpo) {
        return llamar(ruta, JSON.writeValueAsBytes(cuerpo));
    }

    private Respuesta llamar(String ruta, byte[] cuerpo) {
        if (!habilitada) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "IA_DESHABILITADA", "La asistencia de IA no esta habilitada en este despliegue.");
        boolean conCupo;
        try {
            conCupo = cupos.tryAcquire(esperaCupoMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            conCupo = false;
        }
        if (!conCupo) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "IA_OCUPADA", "El servicio de IA esta ocupado; intente de nuevo.", 5L);
        try {
            RestClient.RequestHeadersSpec<?> spec = cuerpo == null ? http.get().uri(ruta).headers(this::cabeceras)
                    : http.post().uri(ruta).headers(this::cabeceras).contentType(MediaType.APPLICATION_JSON).body(cuerpo);
            return spec.exchange((pedido, respuesta) -> {
                byte[] datos = respuesta.getBody().readNBytes(MAX_RESPUESTA_BYTES + 1);
                if (datos.length > MAX_RESPUESTA_BYTES) throw new IOException("respuesta de IA demasiado grande");
                JsonNode n = datos.length == 0 ? JSON.createObjectNode() : JSON.readTree(new String(datos, StandardCharsets.UTF_8));
                return new Respuesta(respuesta.getStatusCode().value(), n);
            });
        } catch (RestClientException | JacksonException e) {
            log.warn("servicio de IA no disponible en {}: {}", ruta, e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "IA_NO_DISPONIBLE", "El servicio de IA no esta disponible.");
        } finally {
            cupos.release();
        }
    }
}
