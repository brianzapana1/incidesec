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
 * Cliente del servicio auxiliar de IA en Python (contrato v1, docs/ia/INTEGRACION_SPRING_PYTHON.md). Solo habla con 127.0.0.1 (o, en el despliegue cloud con
 * incidesec.ia.remoto-https=true, con SU servicio de IA por HTTPS y token tecnico): el servicio recibe texto de incidentes. Limites: tiempo de conexion y de respuesta, tamano maximo de la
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

    public ClienteIa(boolean habilitada, String url, int timeoutMs, String token, int maxConcurrentes, long esperaCupoMs) {
        this(habilitada, url, timeoutMs, token, maxConcurrentes, esperaCupoMs, false);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ClienteIa(@Value("${incidesec.ia.habilitada:false}") boolean habilitada, @Value("${incidesec.ia.url:http://127.0.0.1:8090}") String url,
            @Value("${incidesec.ia.timeout-ms:5000}") int timeoutMs, @Value("${incidesec.ia.token:}") String token,
            @Value("${incidesec.ia.max-concurrentes:4}") int maxConcurrentes, @Value("${incidesec.ia.espera-cupo-ms:2000}") long esperaCupoMs,
            @Value("${incidesec.ia.remoto-https:false}") boolean remotoHttps) {
        this.habilitada = habilitada;
        this.token = token == null ? "" : token;
        this.cupos = new Semaphore(Math.max(1, maxConcurrentes), true);
        this.esperaCupoMs = esperaCupoMs;
        URI u = URI.create(url);
        // Despliegue cloud: el servicio de IA propio (Render) se admite SOLO por HTTPS y con la bandera explicita; lo demas sigue siendo loopback.
        boolean remotoPermitido = remotoHttps && "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null && u.getUserInfo() == null;
        if (habilitada && !esLoopback(u.getHost()) && !remotoPermitido) {
            throw new IllegalStateException("incidesec.ia.url debe apuntar a 127.0.0.1/localhost (o a https:// con incidesec.ia.remoto-https=true): el servicio de IA recibe texto de incidentes");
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

    static final java.util.Set<String> CATEGORIAS_CORREO = java.util.Set.of("LEGITIMO", "SPAM", "PHISHING");

    /**
     * Clasifica un correo con TF-IDF + LinearSVC (F8, doc 22 sec. 5.4). Valida la respuesta de forma estricta: lo que no cumple el esquema es
     * SALIDA_INVALIDA (se reintenta, nunca se interpreta). Sin servicio, sin modelos (503) o con error: IA_NO_DISPONIBLE. Nunca registra el texto.
     */
    public ClasificacionCorreo clasificarCorreo(String asunto, String texto, java.util.List<String> urls) {
        Respuesta r;
        try {
            r = post("/v1/clasificar-correo", java.util.Map.of("asunto", asunto == null ? "" : asunto, "texto", texto == null ? "" : texto,
                    "urls", urls == null ? java.util.List.<String>of() : urls));
        } catch (ApiException e) {
            throw new ErrorEvaluacionIa(ErrorEvaluacionIa.NO_DISPONIBLE);
        }
        if (r.estado() != 200) throw new ErrorEvaluacionIa(ErrorEvaluacionIa.NO_DISPONIBLE);
        return validarClasificacionCorreo(r.cuerpo());
    }

    static ClasificacionCorreo validarClasificacionCorreo(JsonNode b) {
        if (b == null || !b.isObject()) throw new ErrorEvaluacionIa(ErrorEvaluacionIa.SALIDA_INVALIDA);
        JsonNode abst = b.path("abstencion"), cat = b.path("categoria");
        boolean ok = abst.isBoolean() && b.path("margenes").isObject() && b.path("umbrales").isObject() && b.path("modelos").isArray()
                && b.path("modelos").size() > 0 && b.path("modelos").size() <= 5 && b.path("version_cascada").isString()
                && (cat.isString() ? CATEGORIAS_CORREO.contains(cat.asString()) : (cat.isNull() || cat.isMissingNode()) && abst.asBoolean());
        java.util.List<ClasificacionCorreo.Modelo> modelos = new java.util.ArrayList<>();
        if (ok) {
            for (JsonNode m : b.path("modelos")) {
                if (!m.isObject() || !m.path("version_modelo").isString() || !m.path("sha256_modelo").isString() || !m.path("estado").isString()
                        || !m.path("version_taxonomia").isString()) {
                    ok = false;
                    break;
                }
                modelos.add(new ClasificacionCorreo.Modelo(m.path("version_modelo").asString(), m.path("sha256_modelo").asString(),
                        m.path("estado").asString(), m.path("version_taxonomia").asString()));
            }
        }
        if (!ok) throw new ErrorEvaluacionIa(ErrorEvaluacionIa.SALIDA_INVALIDA);
        return new ClasificacionCorreo(cat.isString() ? cat.asString() : null, abst.asBoolean(), b.path("margenes"), b.path("umbrales"),
                java.util.List.copyOf(modelos), b.path("version_cascada").asString(), resumenSombra(b.path("sombra")));
    }

    /**
     * Modo sombra: solo escalares ya validados (modelo, version, hash, categoria, abstencion, margen, latencia). Una sombra ilegible se descarta: nunca afecta la decision
     * ni hace fallar la evaluacion. No se conserva texto ni puntajes por clase.
     */
    static JsonNode resumenSombra(JsonNode s) {
        if (s == null || !s.isObject()) return null;
        JsonNode cat = s.path("categoria"), abst = s.path("abstencion"), m0 = s.path("modelos").path(0);
        if (!abst.isBoolean() || !m0.path("sha256_modelo").isString() || !s.path("version").isString()
                || !(cat.isString() ? CATEGORIAS_CORREO.contains(cat.asString()) : cat.isNull() && abst.asBoolean())) return null;
        var o = JSON.createObjectNode();
        o.put("version", s.path("version").asString()).put("sha256Modelo", m0.path("sha256_modelo").asString()).put("estado", m0.path("estado").asString(""));
        if (cat.isString()) o.put("categoria", cat.asString());
        o.put("abstencion", abst.asBoolean());
        if (s.path("margenes").path("top1_top2").isNumber()) o.put("margen", s.path("margenes").path("top1_top2").asDouble());
        if (s.path("latencia_ms").isNumber()) o.put("latenciaMs", s.path("latencia_ms").asDouble());
        return o;
    }
}
