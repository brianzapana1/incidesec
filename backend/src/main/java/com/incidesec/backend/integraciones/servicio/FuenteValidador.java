package com.incidesec.backend.integraciones.servicio;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;

import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.JsonNode;

/**
 * Reglas de configuracion de fuentes (sin BD, probables en unitarias). Decision: CORREO solo PUSH (el colector empuja),
 * WAZUH solo PULL (IncideSec consulta), API admite ambos; PULL exige intervalo de 30 a 86400 s y PUSH no lleva intervalo.
 * La configuracion es NO secreta: se rechazan claves con apariencia de secreto y URL con credenciales.
 */
public final class FuenteValidador {

    public static final Map<String, Set<String>> MODOS_POR_TIPO = Map.of(
            "CORREO", Set.of("PUSH"), "WAZUH", Set.of("PULL"), "API", Set.of("PUSH", "PULL"));
    static final int MAX_CONFIG_BYTES = 8192;
    static final int PROFUNDIDAD_MAXIMA = 5;
    private static final Pattern CLAVE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,99}");
    private static final Pattern REFERENCIA = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_./:-]{0,249}");
    private static final Pattern CLAVE_SECRETA = Pattern.compile(
            "(?is).*(passw|pwd|secret|token|apikey|api_key|api-key|credential|privatekey|private_key|authorization|bearer|contrasena|clave|llave|cookie|sesion).*");
    private static final Pattern URL_CON_CREDENCIALES = Pattern.compile("(?is).*://[^/\\s]*:[^/\\s]*@.*");
    private static final Pattern CONTROL = Pattern.compile(".*\\p{Cntrl}.*", Pattern.DOTALL);

    private FuenteValidador() {
    }

    private static ApiException invalido(String mensaje) {
        return new ApiException(HttpStatus.BAD_REQUEST, "FUENTE_INVALIDA", mensaje);
    }

    public static String tipo(String v) {
        String t = v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
        if (!MODOS_POR_TIPO.containsKey(t)) throw invalido("Tipo de fuente no permitido (CORREO, WAZUH o API).");
        return t;
    }

    public static String clave(String v) {
        String c = v == null ? "" : v.trim();
        if (!CLAVE.matcher(c).matches()) throw invalido("La clave admite letras, numeros, punto, guion y guion bajo (1 a 100).");
        return c;
    }

    public static String nombre(String v) {
        String n = v == null ? "" : v.trim();
        if (n.isEmpty() || n.length() > 160 || CONTROL.matcher(n).matches()) throw invalido("Nombre invalido.");
        return n;
    }

    public static String modo(String tipo, String v) {
        String m = v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
        if (!MODOS_POR_TIPO.get(tipo).contains(m)) throw invalido("El modo no es valido para el tipo " + tipo + ".");
        return m;
    }

    public static Integer intervalo(String modo, Integer v) {
        if (modo.equals("PUSH")) {
            if (v != null) throw invalido("Una fuente PUSH no lleva intervalo.");
            return null;
        }
        if (v == null || v < 30 || v > 86400) throw invalido("Una fuente PULL exige un intervalo entre 30 y 86400 segundos.");
        return v;
    }

    /** Solo http/https, sin credenciales, consulta ni fragmento (pueden transportar secretos). */
    public static String endpoint(String v) {
        if (v == null || v.isBlank()) return null;
        String e = v.trim();
        try {
            URI u = URI.create(e);
            String esquema = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if (!(esquema.equals("https") || esquema.equals("http")) || u.getHost() == null || u.getUserInfo() != null
                    || u.getRawQuery() != null || u.getRawFragment() != null || CONTROL.matcher(e).matches()) {
                throw invalido("El endpoint debe ser una URL http(s) sin credenciales, consulta ni fragmento.");
            }
        } catch (IllegalArgumentException ex) {
            throw invalido("El endpoint no es una URL valida.");
        }
        return e;
    }

    /** Identificador en el gestor de secretos, nunca el secreto. Vacio equivale a ausente. */
    public static String referenciaSecreto(String v) {
        if (v == null || v.isBlank()) return null;
        String r = v.trim();
        if (!REFERENCIA.matcher(r).matches()) {
            throw invalido("La referencia al secreto solo admite un identificador (letras, numeros, . _ / : -).");
        }
        return r;
    }

    /** Objeto JSON acotado; cualquier clave con apariencia de secreto, a cualquier profundidad, se rechaza. Null = {}. */
    public static void configuracion(JsonNode n, String serializado) {
        if (n == null || n.isNull()) return;
        if (!n.isObject()) throw invalido("La configuracion debe ser un objeto JSON.");
        if (serializado.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_CONFIG_BYTES) throw invalido("Configuracion demasiado grande.");
        revisar(n, 1);
    }

    private static void revisar(JsonNode n, int nivel) {
        if (nivel > PROFUNDIDAD_MAXIMA) throw invalido("Configuracion demasiado anidada.");
        if (n.isObject()) {
            for (Map.Entry<String, JsonNode> e : n.properties()) {
                if (CLAVE_SECRETA.matcher(e.getKey()).matches()) {
                    throw invalido("La configuracion no puede contener secretos; use referenciaSecreto.");
                }
                revisar(e.getValue(), nivel + 1);
            }
        } else if (n.isArray()) {
            n.forEach(x -> revisar(x, nivel + 1));
        } else if (n.isString() && URL_CON_CREDENCIALES.matcher(n.asString()).matches()) {
            throw invalido("La configuracion no puede contener URL con credenciales.");
        }
    }

    /** Requisitos para activar: referencia de secreto (frontera de autenticacion de la ingesta) y, si PULL, endpoint e intervalo. */
    public static List<String> faltantesParaActivar(String modo, String endpoint, String referenciaSecreto, Integer intervalo) {
        List<String> f = new ArrayList<>();
        if (referenciaSecreto == null) f.add("referenciaSecreto");
        if (modo.equals("PULL")) {
            if (endpoint == null) f.add("endpointPublico");
            if (intervalo == null) f.add("intervaloSegundos");
        }
        return f;
    }
}
