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
    private static final Pattern URL_CON_CREDENCIALES = Pattern.compile("(?is).*://[^/\\s]*@.*"); // cualquier userinfo, con o sin ':'
    private static final Pattern CONTROL = Pattern.compile(".*[\\p{Cntrl}\\p{Cf}\\p{Zl}\\p{Zp}].*", Pattern.DOTALL);
    /** Valores que parecen "clave=valor" de un secreto, o parametros de URL (pueden transportar secretos). */
    private static final Pattern PAR_SECRETO = Pattern.compile("(?is).*(passw|pwd|secret|token|key|credential|bearer|auth)[a-z0-9_.-]*\\s*[=:].*");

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

    private enum Tipo { TEXTO, BOOLEANO }

    private static final Map<String, Tipo> CONFIG_COMUN = Map.of("etiqueta", Tipo.TEXTO);
    /** Esquema de configuracion NO secreta permitido por tipo de fuente (ademas de la comun). Todo lo demas se rechaza. */
    private static final Map<String, Map<String, Tipo>> CONFIG_POR_TIPO = Map.of(
            // verificarTls se conserva por compatibilidad pero NO tiene efecto: el cliente PULL siempre verifica TLS.
            // managerUrl/managerReferencia: Wazuh Manager API (estado de agentes); el destino se valida como el endpoint.
            // modalidad: DEDICADA (instalacion propia, verificable) o COMPARTIDA (operador confiable; por defecto). Ver VinculacionWazuh.
            "WAZUH", Map.of("indice", Tipo.TEXTO, "verificarTls", Tipo.BOOLEANO, "managerUrl", Tipo.TEXTO, "managerReferencia", Tipo.TEXTO,
                    "modalidad", Tipo.TEXTO, "incidentesAutomaticos", Tipo.BOOLEANO, "incidentesCreadoPor", Tipo.TEXTO, "incidentesSeveridadMinima", Tipo.TEXTO),
            // dominio: dominio corporativo que recibe el correo; gatewayHost: nombre del gateway que debe figurar en sus registros MX.
            // F8 (doc 22): evaluacionObligatoria exige veredicto para liberar; incidentesAutomaticos + incidentesCreadoPor (usuario ACTIVO de la organizacion, UUID)
            // + incidentesCategoriaPhishing/Malware (UUID de categorias_incidente de la organizacion). Que el usuario y las categorias existan se comprueba al usarlos.
            "CORREO", Map.of("gateway", Tipo.TEXTO, "dominio", Tipo.TEXTO, "gatewayHost", Tipo.TEXTO, "perfil", Tipo.TEXTO, "evaluacionObligatoria", Tipo.BOOLEANO,
                    "incidentesAutomaticos", Tipo.BOOLEANO, "incidentesCreadoPor", Tipo.TEXTO, "incidentesCategoriaPhishing", Tipo.TEXTO,
                    "incidentesCategoriaMalware", Tipo.TEXTO),
            "API", Map.of("version", Tipo.TEXTO));
    private static final int MAX_VALOR_CONFIG = 200;

    /**
     * Configuracion NO secreta: solo claves del esquema del tipo, con valores escalares (texto corto o booleano), sin anidar.
     * Una clave desconocida se rechaza; si ademas parece secreto el mensaje lo indica. Los valores de texto no pueden llevar
     * URL con credenciales ni prefijos Bearer/Basic. Null equivale a {}. Los secretos viven fuera, en referenciaSecreto.
     */
    public static void configuracion(String tipo, JsonNode n, String serializado) {
        if (n == null || n.isNull()) return;
        if (!n.isObject()) throw invalido("La configuracion debe ser un objeto JSON.");
        if (serializado.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_CONFIG_BYTES) throw invalido("Configuracion demasiado grande.");
        Map<String, Tipo> permitidas = new java.util.HashMap<>(CONFIG_COMUN);
        permitidas.putAll(CONFIG_POR_TIPO.getOrDefault(tipo, Map.of()));
        for (Map.Entry<String, JsonNode> e : n.properties()) {
            String k = e.getKey();
            Tipo esperado = permitidas.get(k);
            if (esperado == null) {
                throw invalido(ClavesSecretas.parece(k) ? "La configuracion no puede contener secretos; use referenciaSecreto."
                        : "Campo de configuracion no permitido para el tipo " + tipo + ".");
            }
            JsonNode v = e.getValue();
            if (esperado == Tipo.BOOLEANO ? !v.isBoolean() : !v.isString()) throw invalido("Valor de configuracion con tipo incorrecto.");
            if (v.isString()) {
                String s = v.asString();
                if (s.length() > MAX_VALOR_CONFIG || CONTROL.matcher(s).matches()) throw invalido("Valor de configuracion invalido.");
                if (URL_CON_CREDENCIALES.matcher(s).matches() || s.matches("(?is)\\s*(bearer|basic)\\s+\\S.*") || PAR_SECRETO.matcher(s).matches()
                        || s.matches("(?is).*\\?\\S*=.*")) {
                    throw invalido("La configuracion no puede contener credenciales.");
                }
            }
        }
        valores(tipo, n);
    }

    /** Nombre DNS en minusculas (sin punto final), al menos dos etiquetas. */
    private static final Pattern UUID_TEXTO = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    public static final Pattern DOMINIO = Pattern.compile("[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+");

    private static void valores(String tipo, JsonNode n) {
        String modalidad = n.path("modalidad").asString(null);
        if (tipo.equals("WAZUH") && modalidad != null && !Set.of("DEDICADA", "COMPARTIDA").contains(modalidad)) {
            throw invalido("La modalidad debe ser DEDICADA o COMPARTIDA.");
        }
        String indice = tipo.equals("WAZUH") ? n.path("indice").asString(null) : null;
        if (indice != null && !indice.matches(OperacionesWazuh.INDICE)) throw invalido("El indice debe ser de alertas de Wazuh (wazuh-alerts-...).");
        for (String k : List.of("incidentesCreadoPor", "incidentesCategoriaPhishing", "incidentesCategoriaMalware")) {
            String v = tipo.equals("CORREO") || (tipo.equals("WAZUH") && k.equals("incidentesCreadoPor")) ? n.path(k).asString(null) : null;
            if (v != null && !UUID_TEXTO.matcher(v).matches()) throw invalido("El campo " + k + " debe ser un UUID.");
        }
        String minima = tipo.equals("WAZUH") ? n.path("incidentesSeveridadMinima").asString(null) : null;
        if (minima != null && !minima.matches("[0-9]{1,3}")) throw invalido("incidentesSeveridadMinima debe ser un entero de 0 a 100.");
        String perfil = tipo.equals("CORREO") ? n.path("perfil").asString(null) : null; // PRIVADO: laboratorio sin MX publico; PUBLICO (por defecto): exige MX real
        if (perfil != null && !Set.of("PRIVADO", "PUBLICO").contains(perfil)) throw invalido("El perfil debe ser PRIVADO o PUBLICO.");
        for (String k : List.of("dominio", "gatewayHost")) {
            String v = tipo.equals("CORREO") ? n.path(k).asString(null) : null;
            if (v != null && (v.length() > 253 || !DOMINIO.matcher(v).matches())) throw invalido("El campo " + k + " debe ser un nombre DNS en minusculas.");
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
