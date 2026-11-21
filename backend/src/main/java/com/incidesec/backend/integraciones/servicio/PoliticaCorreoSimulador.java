package com.incidesec.backend.integraciones.servicio;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import tools.jackson.databind.JsonNode;

/**
 * Simulador y revisor de conflictos de politicas de correo (sin BD). Es la MISMA semantica que evalua el gateway en
 * {@code gateway/rspamd/incidesec_politicas.lua} (funcion {@code cumple}): todas las claves presentes deben cumplirse (Y), dentro de una lista
 * basta un valor (O), gana la primera politica por prioridad ascendente y, en empate, por codigo. Una SIMULACION nunca prueba que la politica
 * este aplicada en Postfix/Rspamd: eso lo confirma solo el gateway. La paridad se vigila con los casos de
 * {@code src/test/resources/politicas/casos-paridad.json} (hoy solo los ejecuta la prueba Java; el Lua se ejecuta contra ellos a mano en Ubuntu).
 */
public final class PoliticaCorreoSimulador {

    private PoliticaCorreoSimulador() {
    }

    /** Mensaje de ejemplo. Los resultados SPF/DKIM/DMARC y los simbolos se escriben tal cual (el Lua los deduce de los simbolos de Rspamd). */
    public record Mensaje(List<String> destinatarios, String remitente, List<String> simbolos, BigDecimal puntuacion, String spf, String dkim,
            String dmarc, List<String> adjuntosSha256) {
    }

    public record Regla(String codigo, int prioridad, String accion, JsonNode condiciones) {
    }

    /** tipo: SOMBREADA (otra regla anterior ya decide todo lo que esta decidiria, con otra accion), REDUNDANTE (igual, misma accion) o PRIORIDAD_IGUAL. */
    public record Conflicto(String tipo, String codigo, String conOtra) {
    }

    private static List<String> lista(JsonNode c, String clave) {
        List<String> r = new ArrayList<>();
        c.path(clave).forEach(x -> r.add(x.asString()));
        return r;
    }

    private static boolean igual(String resultado, List<String> permitidos) {
        return resultado != null && permitidos.contains(resultado.toUpperCase(Locale.ROOT));
    }

    private static String dominio(String direccion) {
        int i = direccion.lastIndexOf('@');
        return i < 0 ? null : direccion.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    /** Equivale a {@code cumple(task, c)} del Lua. */
    public static boolean cumple(JsonNode c, Mensaje m) {
        if (c.has("puntuacionMinima")) {
            BigDecimal s = m.puntuacion() == null ? BigDecimal.ZERO : m.puntuacion();
            if (s.compareTo(c.get("puntuacionMinima").decimalValue()) < 0) return false;
        }
        if (c.has("spf") && !igual(m.spf(), lista(c, "spf"))) return false;
        if (c.has("dkim") && !igual(m.dkim(), lista(c, "dkim"))) return false;
        if (c.has("dmarc") && !igual(m.dmarc(), lista(c, "dmarc"))) return false;
        if (c.has("simbolos")) {
            var pedidos = lista(c, "simbolos");
            if (m.simbolos() == null || m.simbolos().stream().map(s -> s.toUpperCase(Locale.ROOT)).noneMatch(pedidos::contains)) return false;
        }
        if (c.has("dominiosDestino")) {
            var pedidos = lista(c, "dominiosDestino");
            if (m.destinatarios() == null || m.destinatarios().stream().map(PoliticaCorreoSimulador::dominio).noneMatch(d -> d != null && pedidos.contains(d))) return false;
        }
        if (c.has("remitentes")) {
            var pedidos = lista(c, "remitentes");
            String addr = m.remitente() == null ? null : m.remitente().toLowerCase(Locale.ROOT);
            String dom = addr == null || dominio(addr) == null ? null : "@" + dominio(addr);
            if (!(addr != null && pedidos.contains(addr)) && !(dom != null && pedidos.contains(dom))) return false;
        }
        if (c.has("adjuntosSha256")) {
            var pedidos = lista(c, "adjuntosSha256");
            if (m.adjuntosSha256() == null || m.adjuntosSha256().stream().map(h -> h.toLowerCase(Locale.ROOT)).noneMatch(pedidos::contains)) return false;
        }
        return true;
    }

    private static List<Regla> ordenadas(List<Regla> reglas) {
        return reglas.stream().sorted(Comparator.comparingInt(Regla::prioridad).thenComparing(Regla::codigo)).toList();
    }

    /** Todas las que coinciden, en el orden en que las evalua el gateway; la primera es la que se aplica. */
    public static List<Regla> coincidentes(List<Regla> reglas, Mensaje m) {
        return ordenadas(reglas).stream().filter(r -> cumple(r.condiciones(), m)).toList();
    }

    public static Optional<Regla> primera(List<Regla> reglas, Mensaje m) {
        return coincidentes(reglas, m).stream().findFirst();
    }

    /** true si todo mensaje que cumple {@code b} cumple tambien {@code a}. Conservador: ante la duda, false (no inventa conflictos). */
    static boolean implica(JsonNode b, JsonNode a) {
        for (var e : a.properties()) {
            String k = e.getKey();
            if (!b.has(k)) return false;
            if (k.equals("puntuacionMinima")) {
                if (b.get(k).decimalValue().compareTo(e.getValue().decimalValue()) < 0) return false;
                continue;
            }
            var permitidosA = lista(a, k);
            for (String v : lista(b, k)) {
                boolean cubierto = permitidosA.contains(v) || (k.equals("remitentes") && dominio(v) != null && permitidosA.contains("@" + dominio(v)));
                if (!cubierto) return false;
            }
        }
        return true;
    }

    /** false solo si alguna clave comun tiene listas sin valor en comun: ningun mensaje cumple ambas. Ante la duda, true. */
    static boolean puedenCoincidir(JsonNode a, JsonNode b) {
        for (var e : a.properties()) {
            String k = e.getKey();
            if (k.equals("puntuacionMinima") || !b.has(k)) continue;
            var lb = lista(b, k);
            boolean comun = lista(a, k).stream().anyMatch(x -> lb.contains(x)
                    || (k.equals("remitentes") && (lb.contains("@" + dominio(x)) || (x.startsWith("@") && lb.stream().anyMatch(y -> x.equals("@" + dominio(y)))))));
            if (!comun) return false;
        }
        return true;
    }

    public static List<Conflicto> conflictos(List<Regla> reglas) {
        var o = ordenadas(reglas);
        List<Conflicto> r = new ArrayList<>();
        for (int j = 1; j < o.size(); j++) {
            for (int i = 0; i < j; i++) {
                Regla a = o.get(i), b = o.get(j);
                if (implica(b.condiciones(), a.condiciones())) {
                    r.add(new Conflicto(a.accion().equals(b.accion()) ? "REDUNDANTE" : "SOMBREADA", b.codigo(), a.codigo()));
                    break; // basta la primera que la tapa
                }
                if (a.prioridad() == b.prioridad() && !a.accion().equals(b.accion()) && puedenCoincidir(a.condiciones(), b.condiciones())) r.add(new Conflicto("PRIORIDAD_IGUAL", b.codigo(), a.codigo()));
            }
        }
        return r;
    }
}
