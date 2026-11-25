package com.incidesec.smtp.integracion;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON mínimo y estricto (RFC 8259) para hablar con la API de IncideSec sin dependencias (F5). Lee a
 * {@code Map<String,Object>}, {@code List<Object>}, {@code String}, {@code BigDecimal}, {@code Boolean} o {@code null}.
 * Rechaza claves repetidas, texto sobrante, anidamiento excesivo y caracteres de control sin escapar: la respuesta del
 * servidor es una frontera de confianza. Escribe con los escapes obligatorios.
 */
public final class Json {

    /** Anidamiento máximo aceptado al leer (las respuestas de IncideSec usan 3 o 4 niveles). */
    static final int MAX_PROFUNDIDAD = 32;

    private final String texto;
    private int pos;

    private Json(String texto) {
        this.texto = texto;
    }

    /** @throws IllegalArgumentException si el texto no es exactamente un valor JSON válido */
    public static Object leer(String texto) {
        Json j = new Json(texto);
        j.blancos();
        Object v = j.valor(0);
        j.blancos();
        if (j.pos != texto.length()) {
            throw new IllegalArgumentException("texto sobrante tras el JSON");
        }
        return v;
    }

    private Object valor(int profundidad) {
        if (profundidad > MAX_PROFUNDIDAD) {
            throw new IllegalArgumentException("JSON demasiado anidado");
        }
        if (pos >= texto.length()) {
            throw new IllegalArgumentException("JSON incompleto");
        }
        char c = texto.charAt(pos);
        return switch (c) {
            case '{' -> objeto(profundidad);
            case '[' -> lista(profundidad);
            case '"' -> cadena();
            case 't' -> literal("true", Boolean.TRUE);
            case 'f' -> literal("false", Boolean.FALSE);
            case 'n' -> literal("null", null);
            default -> numero();
        };
    }

    private Map<String, Object> objeto(int profundidad) {
        Map<String, Object> m = new LinkedHashMap<>();
        pos++;
        blancos();
        if (consumir('}')) {
            return m;
        }
        do {
            blancos();
            if (pos >= texto.length() || texto.charAt(pos) != '"') {
                throw new IllegalArgumentException("se esperaba una clave");
            }
            String clave = cadena();
            blancos();
            esperar(':');
            blancos();
            Object v = valor(profundidad + 1);
            if (m.containsKey(clave)) {
                throw new IllegalArgumentException("clave repetida");
            }
            m.put(clave, v);
            blancos();
        } while (consumir(','));
        esperar('}');
        return m;
    }

    private List<Object> lista(int profundidad) {
        List<Object> l = new ArrayList<>();
        pos++;
        blancos();
        if (consumir(']')) {
            return l;
        }
        do {
            blancos();
            l.add(valor(profundidad + 1));
            blancos();
        } while (consumir(','));
        esperar(']');
        return l;
    }

    private String cadena() {
        pos++; // comilla de apertura
        StringBuilder s = new StringBuilder();
        while (true) {
            if (pos >= texto.length()) {
                throw new IllegalArgumentException("cadena sin cerrar");
            }
            char c = texto.charAt(pos++);
            if (c == '"') {
                return s.toString();
            }
            if (c < 0x20) {
                throw new IllegalArgumentException("caracter de control sin escapar");
            }
            if (c != '\\') {
                s.append(c);
                continue;
            }
            if (pos >= texto.length()) {
                throw new IllegalArgumentException("escape incompleto");
            }
            char e = texto.charAt(pos++);
            switch (e) {
                case '"', '\\', '/' -> s.append(e);
                case 'b' -> s.append('\b');
                case 'f' -> s.append('\f');
                case 'n' -> s.append('\n');
                case 'r' -> s.append('\r');
                case 't' -> s.append('\t');
                case 'u' -> {
                    if (pos + 4 > texto.length() || !texto.substring(pos, pos + 4).matches("[0-9A-Fa-f]{4}")) { // H-04: sin signo
                        throw new IllegalArgumentException("escape \\u incompleto");
                    }
                    try {
                        s.append((char) Integer.parseInt(texto.substring(pos, pos + 4), 16));
                    } catch (NumberFormatException ex) {
                        throw new IllegalArgumentException("escape \\u invalido");
                    }
                    pos += 4;
                }
                default -> throw new IllegalArgumentException("escape desconocido");
            }
        }
    }

    private Object literal(String palabra, Object valor) {
        if (!texto.startsWith(palabra, pos)) {
            throw new IllegalArgumentException("literal invalido");
        }
        pos += palabra.length();
        return valor;
    }

    private BigDecimal numero() {
        int inicio = pos;
        while (pos < texto.length() && "+-0123456789.eE".indexOf(texto.charAt(pos)) >= 0) {
            pos++;
        }
        String n = texto.substring(inicio, pos);
        // Gramática de RFC 8259 §6 (sin ceros a la izquierda, sin '+' inicial); BigDecimal solo convierte.
        if (pos - inicio > 64 || !n.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) {
            throw new IllegalArgumentException("numero invalido");
        }
        return new BigDecimal(n);
    }

    private void blancos() {
        while (pos < texto.length() && " \t\r\n".indexOf(texto.charAt(pos)) >= 0) {
            pos++;
        }
    }

    private boolean consumir(char c) {
        if (pos < texto.length() && texto.charAt(pos) == c) {
            pos++;
            return true;
        }
        return false;
    }

    private void esperar(char c) {
        if (!consumir(c)) {
            throw new IllegalArgumentException("se esperaba '" + c + "'");
        }
    }

    // ------------------------------------------------------------------ escritura

    /** Escribe mapas, listas, cadenas, números, booleanos y {@code null}; los {@code null} de un mapa se omiten. */
    public static String escribir(Object v) {
        StringBuilder s = new StringBuilder();
        escribir(v, s);
        return s.toString();
    }

    private static void escribir(Object v, StringBuilder s) {
        if (v == null) {
            s.append("null");
        } else if (v instanceof String t) {
            cadena(t, s);
        } else if (v instanceof Boolean || v instanceof Integer || v instanceof Long) {
            s.append(v);
        } else if (v instanceof BigDecimal b) {
            s.append(b.toPlainString());
        } else if (v instanceof Map<?, ?> m) {
            s.append('{');
            boolean primero = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (e.getValue() == null) {
                    continue;
                }
                if (!primero) {
                    s.append(',');
                }
                primero = false;
                cadena(e.getKey().toString(), s);
                s.append(':');
                escribir(e.getValue(), s);
            }
            s.append('}');
        } else if (v instanceof List<?> l) {
            s.append('[');
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) {
                    s.append(',');
                }
                escribir(l.get(i), s);
            }
            s.append(']');
        } else {
            throw new IllegalArgumentException("tipo no serializable: " + v.getClass().getSimpleName());
        }
    }

    private static void cadena(String t, StringBuilder s) {
        s.append('"');
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            switch (c) {
                case '"' -> s.append("\\\"");
                case '\\' -> s.append("\\\\");
                case '\n' -> s.append("\\n");
                case '\r' -> s.append("\\r");
                case '\t' -> s.append("\\t");
                default -> {
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) {
                        s.append(String.format("\\u%04x", (int) c));
                    } else {
                        s.append(c);
                    }
                }
            }
        }
        s.append('"');
    }

    // ------------------------------------------------------------------ lectura tipada

    /** El objeto o una excepción (para recorrer respuestas sin {@code instanceof} repetidos). */
    @SuppressWarnings("unchecked")
    static Map<String, Object> objeto(Object v, String que) {
        if (v instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        throw new IllegalArgumentException(que + ": se esperaba un objeto");
    }

    @SuppressWarnings("unchecked")
    static List<Object> lista(Object v, String que) {
        if (v instanceof List<?> l) {
            return (List<Object>) l;
        }
        throw new IllegalArgumentException(que + ": se esperaba una lista");
    }

    static String texto(Object v, String que) {
        if (v instanceof String s) {
            return s;
        }
        throw new IllegalArgumentException(que + ": se esperaba texto");
    }
}
