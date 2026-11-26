package com.incidesec.smtp.autenticacion;

import com.incidesec.smtp.cola.Metadatos;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Autenticación del remitente (F7): SPF de MAIL FROM (y de HELO, informativo), DKIM sobre el contenido original y DMARC
 * con ambos. Se ejecuta ANTES de la decisión de política (dentro de {@code ClasificadorPoliticas}), con la IP real del
 * socket. Los resultados son PROPIOS y se guardan en {@code autenticacion.*}; nunca se lee ni se confía en
 * {@code Authentication-Results} que traiga el mensaje (RFC 8601 §5). Un error temporal es TEMPERROR, nunca PASS.
 */
public final class Autenticador {

    /** Presupuesto DNS por mensaje (H-DOC-F5F7-10): holgado para SPF (≤ 10 + MX/A) + DKIM + DMARC (≤ 8). */
    static final long PLAZO_DNS_MS = 15_000;
    static final int MAX_CONSULTAS_DNS = 150;

    private final ResolutorDns dns;
    private final String servidor;
    private final Supplier<Instant> reloj;

    public Autenticador(ResolutorDns dns, String servidor, Supplier<Instant> reloj) {
        this.dns = dns;
        this.servidor = servidor;
        this.reloj = reloj;
    }

    /** Atributos {@code autenticacion.*} para el estado; valores ASCII imprimibles. */
    public Map<String, String> evaluar(byte[] mensaje, String ipCliente, String mailFrom, String helo) {
        Map<String, String> a = new LinkedHashMap<>();
        ResolutorDns dns = ResolutorDns.conPresupuesto(this.dns, PLAZO_DNS_MS, MAX_CONSULTAS_DNS);
        InetAddress ip;
        try {
            ip = InetAddress.getByName(ipCliente); // literal del socket: sin DNS
        } catch (UnknownHostException e) {
            a.put("autenticacion.motivo", "IP_INVALIDA");
            return a;
        }
        Spf.Evaluacion spf = Spf.evaluar(dns, ip, mailFrom, helo, servidor);
        Spf.Evaluacion spfHelo = Spf.evaluarHelo(dns, ip, helo, servidor);
        List<Dkim.Firma> firmas = Dkim.verificar(mensaje, dns, reloj.get());
        List<String> froms = new ArrayList<>();
        for (Dkim.Cabecera c : Dkim.cabeceras(mensaje, Dkim.finCabeceras(mensaje))) {
            if (c.nombre().equalsIgnoreCase("from")) {
                froms.add(c.bruta().substring(c.bruta().indexOf(':') + 1));
            }
        }
        List<String> dkimPass = firmas.stream().filter(f -> f.resultado() == Dkim.Resultado.PASS).map(Dkim.Firma::dominio).toList();
        // §4.4.2 de RFC 9989: DMARC solo usa la identidad MAIL FROM (con MAIL FROM vacío no hay identificador SPF).
        Dmarc.Evaluacion dmarc = Dmarc.evaluar(dns, froms, mailFrom == null || mailFrom.isEmpty() ? null : spf, dkimPass);
        a.put("autenticacion.spf", spf.resultado().name());
        a.put("autenticacion.spf.dominio", spf.dominio());
        if (!spf.motivo().isEmpty()) {
            a.put("autenticacion.spf.motivo", spf.motivo());
        }
        a.put("autenticacion.spf.helo", spfHelo.resultado().name());
        a.put("autenticacion.dkim", Dkim.resumen(firmas).name());
        if (!firmas.isEmpty()) {
            a.put("autenticacion.dkim.firmas", firmas.stream()
                    .map(f -> "d=" + ficha(f.dominio()) + " s=" + ficha(f.selector()) + " " + f.resultado() + (f.motivo().isEmpty() ? "" : " " + f.motivo()))
                    .collect(Collectors.joining(",")));
        }
        a.put("autenticacion.dmarc", dmarc.resultado().name());
        a.put("autenticacion.dmarc.dominio", dmarc.dominio());
        if (!dmarc.organizacional().isEmpty()) {
            a.put("autenticacion.dmarc.organizacional", dmarc.organizacional());
        }
        if (!dmarc.politica().isEmpty()) {
            a.put("autenticacion.dmarc.politica", dmarc.politica());
            a.put("autenticacion.dmarc.disposicion", dmarc.disposicion());
        }
        a.put("autenticacion.dmarc.motivo", dmarc.motivo());
        a.put("autenticacion.instante", reloj.get().toString());
        a.replaceAll((k, v) -> v.replaceAll("[^\\x20-\\x7E]", "?")); // el estado solo admite ASCII imprimible
        return a;
    }

    /**
     * Cabecera {@code Authentication-Results} (RFC 8601 §2.2) para la copia entregada, con este servidor como
     * authserv-id; vacía si el mensaje no se autenticó.
     */
    public static List<String> cabecera(Metadatos md, String servidor) {
        Map<String, String> a = md.atributos();
        if (!a.containsKey("autenticacion.spf")) {
            return List.of();
        }
        StringBuilder s = new StringBuilder("Authentication-Results: ").append(servidor);
        s.append("; spf=").append(a.get("autenticacion.spf").toLowerCase(Locale.ROOT))
                .append(" smtp.mailfrom=").append(seguro(a.getOrDefault("autenticacion.spf.dominio", "")));
        String firmas = a.get("autenticacion.dkim.firmas");
        if (firmas == null) {
            s.append("; dkim=none");
        } else {
            for (String f : firmas.split(",")) {
                // Forma estricta (H-DOC-F5F7-01): d= y s= ya saneados por ficha(); una entrada con otra forma se omite.
                java.util.regex.Matcher m = FICHA.matcher(f);
                if (m.matches()) {
                    s.append("; dkim=").append(m.group(3).toLowerCase(Locale.ROOT)).append(" header.d=").append(seguro(m.group(1)))
                            .append(" header.s=").append(seguro(m.group(2)));
                }
            }
        }
        s.append("; dmarc=").append(a.getOrDefault("autenticacion.dmarc", "none").toLowerCase(Locale.ROOT))
                .append(" header.from=").append(seguro(a.getOrDefault("autenticacion.dmarc.dominio", "")));
        return List.of(s.toString()); // una sola línea (< 998 octetos): EntregaMaildir no admite saltos en cabeceras extra
    }

    private static final java.util.regex.Pattern FICHA = java.util.regex.Pattern.compile(
            "d=([A-Za-z0-9._?-]+) s=([A-Za-z0-9._?-]+) (PASS|FAIL|NEUTRAL|TEMPERROR|PERMERROR|NONE)( [A-Z0-9_]+)?");

    /**
     * H-DOC-F5F7-01: {@code d=} y {@code s=} de una firma INVÁLIDA llegan del remitente sin validar; sin sanear, un
     * {@code s=x pass} o un {@code d=a,b} alteraban el resultado mostrado o rompían la entrega.
     */
    static String ficha(String v) {
        String s = v.replaceAll("[^A-Za-z0-9._-]", "?");
        return s.isEmpty() ? "?" : s.length() > 100 ? s.substring(0, 100) : s;
    }

    private static String seguro(String v) {
        String s = v.replaceAll("[^A-Za-z0-9._-]", "");
        return s.isEmpty() ? "unknown" : s;
    }
}
