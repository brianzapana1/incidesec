package com.incidesec.smtp.integracion;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Cliente de la API del colector de IncideSec (F5) sobre {@link HttpClient} del JDK 21.
 * <ul>
 *   <li>Destino fijo indicado por el operador ({@code --incidesec-url}); nunca derivado de un correo.</li>
 *   <li>HTTPS con la validación de certificado y de nombre del JDK (sin «confiar en todo»). HTTP solo hacia una
 *       dirección de loopback literal, para el backend de laboratorio en la misma máquina: la clave no sale del equipo.</li>
 *   <li>Sin redirecciones: una redirección podría llevar la clave a otro servidor.</li>
 *   <li>Una clave por ámbito (INGESTA, POLITICAS, ORDENES; H-14 del backend), leída del entorno y nunca registrada.</li>
 *   <li>Respuestas acotadas a {@link #MAX_RESPUESTA} octetos; tiempo máximo por petición.</li>
 * </ul>
 */
public final class ClienteIncideSec {

    /** Ámbitos de las credenciales técnicas de una fuente CORREO (backend {@code ColectorSecurityConfig}). */
    public enum Ambito {
        INGESTA, POLITICAS, ORDENES
    }

    /** Respuesta HTTP ya leída. {@code cuerpo} es {@code null} si estaba vacía. */
    public record Respuesta(int estado, Object cuerpo, Optional<Long> reintentarTrasSegundos) {
        public boolean exito() {
            return estado >= 200 && estado < 300;
        }
    }

    static final int MAX_RESPUESTA = 1024 * 1024;
    /** Forma de la clave que emite el backend ({@code ClaveApi}): {@code isc_<identificador>.<secreto>}. */
    static final Pattern CLAVE = Pattern.compile("isc_[A-Za-z0-9]{16,32}\\.[A-Za-z0-9_-]{43}");
    private static final Pattern VALOR_CABECERA = Pattern.compile("[\\x21-\\x7E]{1,200}");
    public static final String AGENTE = "IncideSec-SMTP"; // la versión viaja en motivoTecnico (H-12)

    private final URI base;
    private final Map<Ambito, String> claves;
    private final Map<String, String> acceso;
    private final HttpClient http;
    private final Duration timeout;

    /**
     * @param base    URL de {@code /api/ingesta/correo} (sin barra final)
     * @param claves  clave por ámbito; un ámbito sin clave no se usa
     * @param acceso  cabeceras opcionales de Cloudflare Access (ambas o ninguna)
     */
    public ClienteIncideSec(URI base, Map<Ambito, String> claves, Map<String, String> acceso, Duration timeout) {
        this.base = validarBase(base);
        for (Map.Entry<Ambito, String> e : claves.entrySet()) {
            if (e.getValue() == null || !CLAVE.matcher(e.getValue()).matches()) {
                throw new IllegalArgumentException("clave de " + e.getKey() + " con forma invalida"); // sin el valor
            }
        }
        for (Map.Entry<String, String> e : acceso.entrySet()) {
            if (!VALOR_CABECERA.matcher(e.getValue()).matches()) {
                throw new IllegalArgumentException("cabecera de acceso invalida: " + e.getKey());
            }
        }
        this.claves = Map.copyOf(claves);
        this.acceso = Map.copyOf(acceso);
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(timeout)
                .version(HttpClient.Version.HTTP_1_1).build();
    }

    /** HTTPS siempre; HTTP solo con una IP de loopback literal; sin usuario, consulta ni fragmento. */
    public static URI validarBase(URI u) {
        String esquema = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        if (u.getUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null || u.getHost() == null) {
            throw new IllegalArgumentException("incidesec-url: sin usuario, consulta ni fragmento, y con anfitrion");
        }
        if (esquema.equals("http")) {
            if (!loopbackLiteral(u.getHost())) {
                throw new IllegalArgumentException("incidesec-url: HTTP solo se admite hacia 127.0.0.1 o [::1]; use HTTPS");
            }
        } else if (!esquema.equals("https")) {
            throw new IllegalArgumentException("incidesec-url: esquema no admitido");
        }
        String ruta = u.getRawPath() == null ? "" : u.getRawPath();
        try {
            return new URI(esquema, null, u.getHost(), u.getPort(), ruta.endsWith("/") ? ruta.substring(0, ruta.length() - 1) : ruta,
                    null, null);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("incidesec-url invalida");
        }
    }

    private static boolean loopbackLiteral(String host) {
        String h = host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
        if (!h.matches("[0-9.]+|[0-9A-Fa-f:]+")) {
            return false; // un nombre (incluido «localhost») depende del resolutor: no se acepta para HTTP
        }
        try {
            return InetAddress.getByName(h).isLoopbackAddress(); // literal: no hay consulta DNS
        } catch (UnknownHostException e) {
            return false;
        }
    }

    public boolean tiene(Ambito ambito) {
        return claves.containsKey(ambito);
    }

    public Respuesta get(String ruta, Ambito ambito) throws IOException, InterruptedException {
        return enviar(peticion(ruta, ambito).GET().build());
    }

    public Respuesta post(String ruta, Object cuerpo, Ambito ambito) throws IOException, InterruptedException {
        byte[] json = Json.escribir(cuerpo).getBytes(StandardCharsets.UTF_8);
        // ofByteArray fija Content-Length (el backend responde 411 sin él).
        return enviar(peticion(ruta, ambito).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json)).build());
    }

    private HttpRequest.Builder peticion(String ruta, Ambito ambito) {
        String clave = claves.get(ambito);
        if (clave == null) {
            throw new IllegalStateException("sin clave para " + ambito);
        }
        if (!ruta.matches("(/[A-Za-z0-9-]+)*")) {
            throw new IllegalArgumentException("ruta invalida"); // las rutas las compone este programa con ids validados
        }
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + ruta)).timeout(timeout)
                .header("X-Incidesec-Api-Key", clave).header("User-Agent", AGENTE).header("Accept", "application/json");
        acceso.forEach(b::header);
        return b;
    }

    private Respuesta enviar(HttpRequest req) throws IOException, InterruptedException {
        // H-03: el timeout de HttpRequest solo cubre hasta las cabeceras; un servidor que «gotea» el cuerpo bloquearía
        // el hilo único de integración. Se acota el TOTAL (cabeceras + cuerpo) y, si vence, se cierra el flujo.
        java.util.concurrent.atomic.AtomicReference<InputStream> flujo = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.CompletableFuture<Object[]> f = http.sendAsync(req, HttpResponse.BodyHandlers.ofInputStream())
                .thenApply(resp -> {
                    flujo.set(resp.body());
                    try (InputStream in = resp.body()) {
                        return new Object[] {resp, in.readNBytes(MAX_RESPUESTA + 1)};
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
        Object[] res;
        try {
            res = f.get(timeout.toMillis() * 2, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            f.cancel(true);
            InputStream in = flujo.get();
            if (in != null) {
                in.close();
            }
            throw new java.net.http.HttpTimeoutException("respuesta incompleta en el tiempo maximo");
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable c = e.getCause() instanceof java.io.UncheckedIOException u ? u.getCause() : e.getCause();
            throw c instanceof IOException io ? io : new IOException(c == null ? "fallo HTTP" : c.getClass().getSimpleName());
        }
        @SuppressWarnings("unchecked")
        HttpResponse<InputStream> r = (HttpResponse<InputStream>) res[0];
        byte[] datos = (byte[]) res[1];
        if (datos.length > MAX_RESPUESTA) {
            throw new IOException("respuesta demasiado grande");
        }
        Object cuerpo = null;
        String texto = new String(datos, StandardCharsets.UTF_8);
        if (!texto.isBlank() && r.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT).contains("json")) {
            try {
                cuerpo = Json.leer(texto);
            } catch (IllegalArgumentException e) {
                throw new IOException("respuesta JSON invalida");
            }
        }
        Optional<Long> reintento = r.headers().firstValue("Retry-After").filter(v -> v.matches("[0-9]{1,6}")).map(Long::parseLong);
        return new Respuesta(r.statusCode(), cuerpo, reintento);
    }

    /**
     * Claves del entorno: {@code INCIDESEC_SMTP_CLAVE_INGESTA}, {@code _POLITICAS} y {@code _ORDENES}. Un ámbito sin
     * variable queda desactivado.
     */
    public static Map<Ambito, String> clavesDelEntorno(Map<String, String> entorno) {
        Map<Ambito, String> r = new EnumMap<>(Ambito.class);
        for (Ambito a : Ambito.values()) {
            String v = entorno.get("INCIDESEC_SMTP_CLAVE_" + a.name());
            if (v != null && !v.isEmpty()) {
                r.put(a, v);
            }
        }
        return r;
    }

    /** Service Token de Cloudflare Access, opcional y del entorno (mismas variables que el adaptador Python). */
    public static Map<String, String> accesoDelEntorno(Map<String, String> entorno) {
        String id = entorno.getOrDefault("INCIDESEC_CF_ACCESS_CLIENT_ID", "");
        String secreto = entorno.getOrDefault("INCIDESEC_CF_ACCESS_CLIENT_SECRET", "");
        if (id.isEmpty() && secreto.isEmpty()) {
            return Map.of();
        }
        if (id.isEmpty() || secreto.isEmpty()) {
            throw new IllegalArgumentException("INCIDESEC_CF_ACCESS_CLIENT_ID e INCIDESEC_CF_ACCESS_CLIENT_SECRET van juntas");
        }
        return Map.of("CF-Access-Client-Id", id, "CF-Access-Client-Secret", secreto);
    }
}
