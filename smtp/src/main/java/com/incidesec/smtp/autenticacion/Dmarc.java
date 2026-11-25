package com.incidesec.smtp.autenticacion;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Evaluación DMARC del receptor según RFC 9989 (mayo de 2026; sustituye a RFC 7489 y RFC 9091). El dominio
 * organizacional se obtiene con el <b>DNS Tree Walk</b> (§4.10), no con una lista de sufijos ni «las dos últimas
 * etiquetas». Solo da el resultado (pass, fail, none, temperror, permerror), la política publicada y la disposición
 * solicitada; la ACCIÓN local la decide la política de IncideSec. No genera informes (RFC 9990 y 9991 fuera de alcance).
 */
public final class Dmarc {

    public enum Resultado {
        NONE, PASS, FAIL, TEMPERROR, PERMERROR
    }

    /**
     * @param politica    política del dueño del dominio que aplica (none, quarantine, reject) o vacío si no hay
     * @param disposicion la solicitada tras {@code t=y} (reject→quarantine, quarantine→none) si el resultado es fail
     */
    public record Evaluacion(Resultado resultado, String dominio, String organizacional, String politica, String disposicion,
                             String motivo) {
    }

    static final int MAX_CONSULTAS_ARBOL = 8;
    private static final Pattern DIRECCION = Pattern.compile("[^\\s<>\",;()]+@([A-Za-z0-9.-]+)");
    private static final Set<String> POLITICAS = Set.of("none", "quarantine", "reject");

    private final ResolutorDns dns;
    private final Map<String, Map<String, String>> registros = new HashMap<>(); // caché de una evaluación
    private final Map<String, String> organizacionales = new HashMap<>();

    private Dmarc(ResolutorDns dns) {
        this.dns = dns;
    }

    /** Fallo transitorio del DNS durante la evaluación. */
    private static final class Temporal extends Exception {
        private static final long serialVersionUID = 1L;

        Temporal() {
            super(null, null, false, false);
        }
    }

    /**
     * @param froms       valores de TODAS las cabeceras From del mensaje
     * @param spf         resultado SPF de MAIL FROM y su dominio ({@code null} si MAIL FROM estaba vacío: §4.4.2)
     * @param dkimPass    dominios {@code d=} de las firmas DKIM con resultado PASS
     */
    public static Evaluacion evaluar(ResolutorDns dns, List<String> froms, Spf.Evaluacion spf, List<String> dkimPass) {
        Set<String> dominios = new LinkedHashSet<>();
        for (String f : froms) {
            Matcher m = DIRECCION.matcher(f);
            while (m.find()) {
                dominios.add(m.group(1).toLowerCase(Locale.ROOT));
            }
        }
        if (froms.size() != 1 || dominios.size() != 1) {
            // §5.3.1 y §4.4: cero o varios dominios, o From ausente o repetido: no hay validación DMARC fiable.
            return new Evaluacion(Resultado.PERMERROR, "", "", "", "", "FROM_NO_EVALUABLE");
        }
        String autor = dominios.iterator().next();
        if (!Spf.dominioValido(autor)) {
            return new Evaluacion(Resultado.PERMERROR, autor, "", "", "", "FROM_NO_EVALUABLE");
        }
        Dmarc d = new Dmarc(dns);
        try {
            return d.evaluarAutor(autor, spf, dkimPass);
        } catch (Temporal e) {
            return new Evaluacion(Resultado.TEMPERROR, autor, "", "", "", "DNS"); // §5.3.6: ni pass ni fail
        }
    }

    private Evaluacion evaluarAutor(String autor, Spf.Evaluacion spf, List<String> dkimPass) throws Temporal {
        List<String> encontrados = arbol(autor);
        if (encontrados.isEmpty()) {
            return new Evaluacion(Resultado.NONE, autor, autor, "", "", "SIN_REGISTRO"); // §4.10.1: no se aplica DMARC
        }
        String org = organizacional(autor, encontrados);
        Map<String, String> registro;
        String tag;
        if (registros.get(autor) != null) {
            registro = registros.get(autor);
            tag = "p";
        } else {
            String origen = registros.get(org) != null ? org : psd(encontrados);
            if (origen == null) {
                return new Evaluacion(Resultado.NONE, autor, org, "", "", "SIN_REGISTRO");
            }
            registro = registros.get(origen);
            tag = registro.containsKey("np") && !existe(autor) ? "np" : registro.containsKey("sp") ? "sp" : "p";
        }
        String politica = registro.getOrDefault(tag, "none").toLowerCase(Locale.ROOT);
        boolean invalida = !POLITICAS.contains(registro.getOrDefault("p", "none").toLowerCase(Locale.ROOT)) || !POLITICAS.contains(politica);
        if (invalida) {
            // §4.10.1: con un rua válido se actúa como p=none; si no, no se aplica DMARC.
            if (!registro.getOrDefault("rua", "").contains(":")) {
                return new Evaluacion(Resultado.NONE, autor, org, "", "", "POLITICA_INVALIDA");
            }
            politica = "none";
        }
        boolean estrictoSpf = "s".equalsIgnoreCase(registro.get("aspf"));
        boolean estrictoDkim = "s".equalsIgnoreCase(registro.get("adkim"));
        boolean alineado = false;
        String motivo = "SIN_ALINEACION";
        if (spf != null && spf.resultado() == Spf.Resultado.PASS && alineados(spf.dominio(), autor, org, estrictoSpf)) {
            alineado = true;
            motivo = "SPF_ALINEADO";
        }
        for (String d : dkimPass) {
            if (!alineado && alineados(d, autor, org, estrictoDkim)) {
                alineado = true;
                motivo = "DKIM_ALINEADO";
            }
        }
        String disposicion = alineado ? "none" : politica;
        if (!alineado && "y".equalsIgnoreCase(registro.get("t"))) { // §4.7: modo de prueba
            disposicion = politica.equals("reject") ? "quarantine" : "none";
        }
        return new Evaluacion(alineado ? Resultado.PASS : Resultado.FAIL, autor, org, politica, disposicion, motivo);
    }

    /** §4.4: estricta = idéntico; relajada = mismo dominio organizacional. Sin distinguir mayúsculas. */
    private boolean alineados(String identificador, String autor, String orgAutor, boolean estricto) throws Temporal {
        String id = identificador.toLowerCase(Locale.ROOT);
        if (id.equals(autor)) {
            return true;
        }
        if (estricto || !Spf.dominioValido(id)) {
            return false;
        }
        return organizacional(id, arbol(id)).equals(orgAutor);
    }

    /** §4.10: dominios con registro DMARC válido, del más largo al más corto, con el atajo de 8 consultas. */
    private List<String> arbol(String dominio) throws Temporal {
        List<String> r = new ArrayList<>();
        List<String> etiquetas = new ArrayList<>(List.of(dominio.split("\\.")));
        boolean primero = true;
        int consultas = 0;
        while (!etiquetas.isEmpty() && consultas < MAX_CONSULTAS_ARBOL) {
            String objetivo = String.join(".", etiquetas);
            consultas++;
            Map<String, String> reg = registro(objetivo);
            if (reg != null) {
                r.add(objetivo);
                String psd = reg.getOrDefault("psd", "u").toLowerCase(Locale.ROOT);
                if (psd.equals("n") || psd.equals("y")) {
                    break; // pasos 2 y 6
                }
            }
            int x = etiquetas.size();
            if (primero && x > 8) {
                etiquetas = new ArrayList<>(etiquetas.subList(x - 7, x)); // paso 4: recortar hasta 7 etiquetas
            } else {
                etiquetas.remove(0);
            }
            primero = false;
        }
        return r;
    }

    /** §4.10.2: selección del dominio organizacional entre los registros hallados. */
    private String organizacional(String inicio, List<String> encontrados) {
        String cache = organizacionales.get(inicio);
        if (cache != null) {
            return cache;
        }
        String org = null;
        for (String d : encontrados) {
            String psd = registros.get(d).getOrDefault("psd", "u").toLowerCase(Locale.ROOT);
            if (psd.equals("n")) {
                org = d;
                break;
            }
            if (psd.equals("y") && !d.equals(inicio)) {
                org = unoDebajo(inicio, d);
                break;
            }
        }
        if (org == null && !encontrados.isEmpty()) {
            org = encontrados.get(encontrados.size() - 1); // el de menos etiquetas
        }
        if (org == null) {
            org = inicio;
        }
        organizacionales.put(inicio, org);
        return org;
    }

    private static String unoDebajo(String inicio, String psd) {
        String resto = inicio.substring(0, inicio.length() - psd.length() - 1);
        int punto = resto.lastIndexOf('.');
        return (punto < 0 ? resto : resto.substring(punto + 1)) + "." + psd;
    }

    private String psd(List<String> encontrados) {
        for (String d : encontrados) {
            if ("y".equalsIgnoreCase(registros.get(d).get("psd"))) {
                return d;
            }
        }
        return null;
    }

    private boolean existe(String dominio) throws Temporal {
        try {
            return dns.existe(dominio);
        } catch (ResolutorDns.Temporal e) {
            throw new Temporal();
        }
    }

    /** Registro válido de {@code _dmarc.<dominio>}, o {@code null}. §4.5, §4.7, §4.8 y §4.10 pasos 2 y 6. */
    private Map<String, String> registro(String dominio) throws Temporal {
        if (registros.containsKey(dominio)) {
            return registros.get(dominio);
        }
        List<String> txt;
        try {
            txt = dns.txt("_dmarc." + dominio);
        } catch (ResolutorDns.Temporal e) {
            throw new Temporal();
        }
        List<Map<String, String>> validos = new ArrayList<>();
        for (String t : txt) {
            Map<String, String> m = etiquetas(t);
            if (m != null) {
                validos.add(m);
            }
        }
        Map<String, String> r = validos.size() == 1 ? validos.get(0) : null; // varios: todos se descartan
        registros.put(dominio, r);
        return r;
    }

    /** {@code v=DMARC1} debe ser la PRIMERA etiqueta, exacta y con mayúsculas; si no, el registro se ignora. */
    static Map<String, String> etiquetas(String txt) {
        Map<String, String> r = new LinkedHashMap<>();
        boolean primera = true;
        for (String par : txt.split(";")) {
            String p = par.strip();
            if (p.isEmpty()) {
                continue;
            }
            int igual = p.indexOf('=');
            if (igual <= 0) {
                if (primera) {
                    return null;
                }
                continue; // errores de sintaxis en el resto: se ignoran (§4.8)
            }
            String n = p.substring(0, igual).strip().toLowerCase(Locale.ROOT);
            String v = p.substring(igual + 1).strip();
            if (primera && !(n.equals("v") && v.equals("DMARC1"))) {
                return null;
            }
            primera = false;
            r.putIfAbsent(n, v); // las etiquetas desconocidas quedan pero no se usan
        }
        return primera ? null : r;
    }
}
