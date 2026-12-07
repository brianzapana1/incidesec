package com.incidesec.backend.integraciones.servicio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;

import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Reglas de una politica de correo (sin BD). Esquema CERRADO de condiciones: lo que el gateway no sabe evaluar no se acepta.
 * Semantica: todas las claves presentes deben cumplirse (Y); dentro de una lista basta un valor (O). Todas se evaluan en Rspamd al final
 * de DATA (milter), por lo que las cinco acciones son ejecutables en esa fase. Las condiciones se devuelven en forma canonica (claves y
 * listas ordenadas, sin duplicados) para que la huella de la configuracion publicada sea estable.
 */
public final class PoliticaCorreoValidador {

    public static final Set<String> ACCIONES = Set.of("ENTREGAR", "ADVERTIR", "RETENER", "RECHAZAR", "DIFERIR");
    static final int MAX_LISTA = 50;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern CODIGO = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,79}");
    private static final Pattern CONTROL = Pattern.compile(".*[\\p{Cntrl}\\p{Cf}\\p{Zl}\\p{Zp}].*", Pattern.DOTALL);
    private static final String ETIQUETA = "[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?";
    /** direccion completa (usuario@dominio) o todo un dominio (@dominio), en minusculas. */
    private static final Pattern REMITENTE = Pattern.compile("[^\\s<>@\\p{Cntrl}\\p{Cf}\\p{Z}]{0,64}@" + ETIQUETA + "(\\." + ETIQUETA + ")+");
    private static final Pattern SIMBOLO = Pattern.compile("[A-Z0-9_]{1,100}");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final Set<String> RESULTADOS = CorreoNormalizador.RESULTADOS;

    /** Condicion de IA (la evalua IncideSec despues de IA 1, NO el gateway): niveles de sospecha. */
    public static final String SOSPECHA_IA = "sospechaIa";
    private static final Set<String> NIVELES_IA = Set.of("NORMAL", "SOSPECHOSO", "ALTA");
    /** Lo unico que IncideSec puede comprobar por si mismo junto a la sospecha: una politica de IA con otra condicion se rechazaria (no se aplicaria a medias). */
    private static final Set<String> CLAVES_IA = Set.of(SOSPECHA_IA, "remitentes", "dmarc");

    private static final Map<String, UnaryOperator<String>> LISTAS = Map.of(
            "dominiosDestino", v -> valida(v.toLowerCase(Locale.ROOT), FuenteValidador.DOMINIO, 253),
            "remitentes", v -> valida(v.toLowerCase(Locale.ROOT), REMITENTE, 320),
            "simbolos", v -> valida(v.toUpperCase(Locale.ROOT), SIMBOLO, 100),
            "spf", v -> resultado(v), "dkim", v -> resultado(v), "dmarc", v -> resultado(v),
            "adjuntosSha256", v -> valida(v.toLowerCase(Locale.ROOT), SHA256, 64),
            SOSPECHA_IA, v -> {
                String n = v.toUpperCase(Locale.ROOT);
                if (!NIVELES_IA.contains(n)) throw invalida("Nivel de sospecha no valido (NORMAL, SOSPECHOSO o ALTA).");
                return n;
            });

    private PoliticaCorreoValidador() {
    }

    static ApiException invalida(String mensaje) {
        return new ApiException(HttpStatus.BAD_REQUEST, "POLITICA_CORREO_INVALIDA", mensaje);
    }

    private static String valida(String v, Pattern p, int tope) {
        if (v.length() > tope || !p.matcher(v).matches()) throw invalida("Valor de condicion no valido.");
        return v;
    }

    private static String resultado(String v) {
        String r = v.toUpperCase(Locale.ROOT);
        if (!RESULTADOS.contains(r)) throw invalida("Resultado SPF/DKIM/DMARC no valido.");
        return r;
    }

    public static String codigo(String v) {
        String c = v == null ? "" : v.trim();
        if (!CODIGO.matcher(c).matches()) throw invalida("El codigo admite letras, numeros, punto, guion y guion bajo (1 a 80).");
        return c;
    }

    public static String nombre(String v) {
        String n = v == null ? "" : v.trim();
        if (n.isEmpty() || n.length() > 160 || CONTROL.matcher(n).matches()) throw invalida("Nombre no valido.");
        return n;
    }

    /** Texto libre de una linea o varias; sin caracteres de control salvo salto de linea. */
    public static String descripcion(String v) {
        if (v == null || v.isBlank()) return null;
        String d = v.strip();
        if (d.length() > 2000 || d.chars().anyMatch(c -> c != '\n' && Character.isISOControl(c))) throw invalida("Descripcion no valida.");
        return d;
    }

    public static int prioridad(Integer v) {
        if (v == null || v < 1 || v > 100000) throw invalida("La prioridad debe estar entre 1 y 100000.");
        return v;
    }

    public static String accion(String v) {
        String a = v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
        if (!ACCIONES.contains(a)) throw invalida("Accion no valida (ENTREGAR, ADVERTIR, RETENER, RECHAZAR o DIFERIR).");
        return a;
    }

    /** Condiciones canonicas. Exige al menos una: una politica sin condiciones afectaria a todo el correo de la organizacion. */
    public static ObjectNode condiciones(JsonNode n) {
        if (n == null || !n.isObject()) throw invalida("Las condiciones deben ser un objeto JSON.");
        java.util.TreeMap<String, Object> salida = new java.util.TreeMap<>();
        for (Map.Entry<String, JsonNode> e : n.properties()) {
            String k = e.getKey();
            JsonNode v = e.getValue();
            if (k.equals("puntuacionMinima")) {
                if (!v.isNumber()) throw invalida("puntuacionMinima debe ser numerica.");
                BigDecimal p = v.decimalValue();
                if (p.abs().compareTo(BigDecimal.valueOf(1000)) > 0) throw invalida("puntuacionMinima fuera de rango.");
                salida.put(k, p.setScale(3, RoundingMode.HALF_UP));
                continue;
            }
            UnaryOperator<String> regla = LISTAS.get(k);
            if (regla == null) throw invalida("Condicion no permitida: " + (k.length() > 40 || CONTROL.matcher(k).matches() ? "?" : k));
            if (!v.isArray() || v.isEmpty() || v.size() > MAX_LISTA) throw invalida("Cada condicion es una lista de 1 a " + MAX_LISTA + " valores.");
            TreeSet<String> valores = new TreeSet<>();
            for (JsonNode x : v) {
                if (!x.isString()) throw invalida("Valor de condicion no valido.");
                valores.add(regla.apply(x.asString().trim()));
            }
            salida.put(k, valores);
        }
        if (salida.isEmpty()) throw invalida("La politica necesita al menos una condicion.");
        if (salida.containsKey("puntuacionMinima") && ((BigDecimal) salida.get("puntuacionMinima")).signum() <= 0 && salida.size() == 1) {
            throw invalida("Una puntuacion minima de 0 o menos, sola, abarcaria todo el correo."); // auditoria: {"puntuacionMinima":-1000} + RECHAZAR
        }
        ObjectNode o = JSON.createObjectNode();
        salida.forEach((k, v) -> {
            if (v instanceof BigDecimal b) o.put(k, b);
            else {
                var a = o.putArray(k);
                ((TreeSet<?>) v).forEach(x -> a.add((String) x));
            }
        });
        return o;
    }

    /**
     * ENTREGAR fuerza "no action" y salta el filtro: el remitente del sobre SMTP lo elige quien envia, asi que una lista blanca por
     * remitente exige ademas DMARC PASS (auditoria 2026-11-16, ALTO-4).
     */
    public static boolean usaIa(JsonNode condiciones) {
        return condiciones != null && condiciones.has(SOSPECHA_IA);
    }

    public static void coherente(String accion, JsonNode condiciones) {
        if (usaIa(condiciones)) coherenteIa(accion, condiciones);
        if (accion.equals("ENTREGAR") && condiciones.has("remitentes")) {
            JsonNode d = condiciones.path("dmarc");
            if (d.size() != 1 || !d.get(0).asString().equals("PASS")) throw invalida("Entregar por remitente exige DMARC PASS.");
        }
    }

    /**
     * Politica asistida por IA: solo RETENER (sospecha SOSPECHOSO o ALTA) o ENTREGAR (solo NORMAL, acotada a remitentes concretos con DMARC PASS: entrega de
     * un mensaje que IA 1 no pudo clasificar). Nunca endurece una condicion a medias ni afecta a todo el correo: NORMAL + RETENER retendria todo.
     * No puede suavizar un BLOQUEAR ni una clase SPAM/PHISHING: el motor solo la aplica a mensajes LEGITIMO o en abstencion.
     */
    private static void coherenteIa(String accion, JsonNode condiciones) {
        for (Map.Entry<String, JsonNode> e : condiciones.properties()) {
            if (!CLAVES_IA.contains(e.getKey())) throw invalida("Una politica asistida por IA solo admite las condiciones sospechaIa, remitentes y dmarc.");
        }
        Set<String> niveles = new TreeSet<>();
        condiciones.path(SOSPECHA_IA).forEach(x -> niveles.add(x.asString()));
        if (accion.equals("RETENER")) {
            if (niveles.contains("NORMAL")) throw invalida("Retener por sospecha exige niveles SOSPECHOSO o ALTA: NORMAL retendria todo el correo.");
        } else if (accion.equals("ENTREGAR")) {
            JsonNode d = condiciones.path("dmarc");
            if (!niveles.equals(Set.of("NORMAL")) || !condiciones.has("remitentes") || d.size() != 1 || !d.get(0).asString().equals("PASS")) {
                throw invalida("Entregar con IA exige sospecha NORMAL, remitentes concretos y DMARC PASS.");
            }
        } else {
            throw invalida("Una politica asistida por IA solo puede retener o entregar.");
        }
    }

    /** Lectura de condiciones guardadas (JSONB) conservando los decimales exactos. */
    public static JsonNode leer(String json) {
        return EXACTO.readTree(json);
    }

    /**
     * Configuracion que viaja al gateway, con claves en orden fijo: la huella SHA-256 se calcula sobre este texto exacto y el adaptador la
     * comprueba antes de instalar. Solo lo que el gateway necesita para evaluar la regla.
     */
    public static String configuracion(java.util.UUID politicaId, String codigo, int version, int prioridad, String accion, boolean activa,
            JsonNode condiciones) {
        ObjectNode o = JSON.createObjectNode();
        o.put("accion", accion).put("activa", activa).put("codigo", codigo);
        o.set("condiciones", condiciones);
        o.put("politicaId", politicaId.toString()).put("prioridad", prioridad).put("version", version);
        return canonica(o.toString());
    }

    /**
     * Texto canonico de un JSON: claves ordenadas en todos los niveles, sin espacios y con los decimales tal cual (BigDecimal). PostgreSQL
     * reordena las claves de un JSONB: la configuracion guardada se reescribe asi antes de enviarla, para que coincida con su huella.
     */
    public static String canonica(String json) {
        return ordenar(EXACTO.readTree(json)).toString();
    }

    private static final JsonMapper EXACTO = JsonMapper.builder().enable(tools.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

    private static JsonNode ordenar(JsonNode n) {
        if (n.isObject()) {
            ObjectNode o = EXACTO.createObjectNode();
            new java.util.TreeMap<String, JsonNode>(n.properties().stream().collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)))
                    .forEach((k, v) -> o.set(k, ordenar(v)));
            return o;
        }
        if (n.isArray()) {
            var a = EXACTO.createArrayNode();
            n.forEach(x -> a.add(ordenar(x)));
            return a;
        }
        return n;
    }
}
