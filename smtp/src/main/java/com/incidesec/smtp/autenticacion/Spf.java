package com.incidesec.smtp.autenticacion;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Evaluación SPF (RFC 7208) de la identidad MAIL FROM, o de HELO si MAIL FROM está vacío (§2.4). Implementa
 * {@code check_host()} (§4) con los mecanismos all, include, a, mx, ptr, ip4, ip6 y exists, los modificadores
 * redirect (exp se ignora: solo explica un fallo) y las macros (§7). Límites: 10 términos que consultan DNS (§4.6.4),
 * 2 búsquedas vacías (§4.6.4), 10 nombres MX y 10 PTR por mecanismo. Sin efectos: no aplica la política, solo da el
 * resultado; decide la política de IncideSec.
 */
public final class Spf {

    public enum Resultado {
        NONE, NEUTRAL, PASS, FAIL, SOFTFAIL, TEMPERROR, PERMERROR
    }

    /** Resultado con el dominio evaluado y un motivo corto (para auditoría; sin datos personales). */
    public record Evaluacion(Resultado resultado, String dominio, String motivo) {
    }

    static final int MAX_CONSULTAS = 10;
    static final int MAX_VACIAS = 2;
    private static final Pattern ETIQUETA = Pattern.compile("[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?");

    /** Error permanente o transitorio que corta la evaluación entera. */
    private static final class Corte extends Exception {
        private static final long serialVersionUID = 1L;
        final Resultado resultado;

        Corte(Resultado r, String motivo) {
            super(motivo, null, false, false);
            this.resultado = r;
        }
    }

    private final ResolutorDns dns;
    private final String receptor;
    private int consultas;
    private int vacias;

    private Spf(ResolutorDns dns, String receptor) {
        this.dns = dns;
        this.receptor = receptor;
    }

    /**
     * @param ip        dirección real del cliente SMTP (nunca una cabecera)
     * @param mailFrom  ruta inversa de MAIL FROM, vacía para {@code <>}
     * @param helo      argumento de HELO/EHLO
     * @param receptor  nombre de este servidor (macro {@code %{r}})
     */
    public static Evaluacion evaluar(ResolutorDns dns, InetAddress ip, String mailFrom, String helo, String receptor) {
        String remitente = mailFrom == null || mailFrom.isEmpty() ? "postmaster@" + helo : mailFrom;
        int arroba = remitente.lastIndexOf('@');
        String dominio = arroba < 0 ? "" : remitente.substring(arroba + 1).toLowerCase(Locale.ROOT);
        if (arroba == 0) {
            remitente = "postmaster" + remitente; // §4.3: local-part vacío
        }
        if (!dominioValido(dominio)) {
            return new Evaluacion(Resultado.NONE, dominio, "DOMINIO_NO_VALIDO"); // §4.3
        }
        Spf s = new Spf(dns, receptor);
        try {
            return new Evaluacion(s.checkHost(normalizar(ip), dominio, remitente, helo, 0), dominio, "");
        } catch (Corte c) {
            return new Evaluacion(c.resultado, dominio, c.getMessage());
        }
    }

    /** Identidad HELO por separado (§2.3); informativa: DMARC solo usa MAIL FROM (RFC 9989 §4.4.2). */
    public static Evaluacion evaluarHelo(ResolutorDns dns, InetAddress ip, String helo, String receptor) {
        String d = helo == null ? "" : helo.toLowerCase(Locale.ROOT);
        if (!dominioValido(d)) {
            return new Evaluacion(Resultado.NONE, d, "HELO_NO_ES_DOMINIO");
        }
        Spf s = new Spf(dns, receptor);
        try {
            return new Evaluacion(s.checkHost(normalizar(ip), d, "postmaster@" + d, helo, 0), d, "");
        } catch (Corte c) {
            return new Evaluacion(c.resultado, d, c.getMessage());
        }
    }

    /** §5: una IPv4 representada como IPv6 (::ffff:a.b.c.d) se trata como IPv4. */
    static InetAddress normalizar(InetAddress ip) {
        byte[] b = ip.getAddress();
        if (b.length == 16) {
            boolean mapeada = true;
            for (int i = 0; i < 10; i++) {
                mapeada &= b[i] == 0;
            }
            if (mapeada && b[10] == (byte) 0xff && b[11] == (byte) 0xff) {
                try {
                    return InetAddress.getByAddress(new byte[] {b[12], b[13], b[14], b[15]});
                } catch (UnknownHostException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        return ip;
    }

    static boolean dominioValido(String d) {
        if (d.isEmpty() || d.length() > 253 || d.endsWith(".") || !d.contains(".")) {
            return false;
        }
        for (String e : d.split("\\.", -1)) {
            if (!ETIQUETA.matcher(e).matches()) {
                return false;
            }
        }
        return true;
    }

    private Resultado checkHost(InetAddress ip, String dominio, String remitente, String helo, int profundidad) throws Corte {
        if (profundidad > MAX_CONSULTAS) {
            throw new Corte(Resultado.PERMERROR, "RECURSION");
        }
        List<String> registros = new ArrayList<>();
        try {
            for (String t : dns.txt(dominio)) {
                String l = t.toLowerCase(Locale.ROOT);
                if (l.equals("v=spf1") || l.startsWith("v=spf1 ")) { // §4.5
                    registros.add(t);
                }
            }
        } catch (ResolutorDns.Temporal e) {
            throw new Corte(Resultado.TEMPERROR, "DNS_TXT");
        }
        if (registros.isEmpty()) {
            return Resultado.NONE;
        }
        if (registros.size() > 1) {
            throw new Corte(Resultado.PERMERROR, "VARIOS_REGISTROS"); // §4.5
        }
        String[] terminos = registros.get(0).substring(6).trim().split(" +");
        String redirect = null;
        boolean hayRedirect = false;
        boolean hayExp = false;
        for (String t : terminos) {
            if (t.isEmpty()) {
                continue;
            }
            Matcher mod = Pattern.compile("([A-Za-z][A-Za-z0-9_.-]*)=(.*)").matcher(t);
            if (mod.matches()) { // modificador (§6)
                String nombre = mod.group(1).toLowerCase(Locale.ROOT);
                if (nombre.equals("redirect")) {
                    if (hayRedirect) {
                        throw new Corte(Resultado.PERMERROR, "REDIRECT_DUPLICADO");
                    }
                    hayRedirect = true;
                    redirect = mod.group(2);
                } else if (nombre.equals("exp")) {
                    if (hayExp) {
                        throw new Corte(Resultado.PERMERROR, "EXP_DUPLICADO");
                    }
                    hayExp = true;
                }
                continue; // modificadores desconocidos se ignoran (§6)
            }
            char q = t.charAt(0);
            Resultado calificado = switch (q) {
                case '+' -> Resultado.PASS;
                case '-' -> Resultado.FAIL;
                case '~' -> Resultado.SOFTFAIL;
                case '?' -> Resultado.NEUTRAL;
                default -> null;
            };
            String mecanismo = calificado == null ? t : t.substring(1);
            if (calificado == null) {
                calificado = Resultado.PASS;
            }
            if (coincide(mecanismo, ip, dominio, remitente, helo, profundidad)) {
                return calificado;
            }
        }
        if (redirect != null) { // §6.1: solo si ningún mecanismo coincidió
            contar();
            String destino = expandir(redirect, ip, dominio, remitente, helo);
            Resultado r = checkHost(ip, destino, remitente, helo, profundidad + 1);
            if (r == Resultado.NONE) {
                throw new Corte(Resultado.PERMERROR, "REDIRECT_SIN_REGISTRO");
            }
            return r;
        }
        return Resultado.NEUTRAL; // §4.7
    }

    private void contar() throws Corte {
        if (++consultas > MAX_CONSULTAS) {
            throw new Corte(Resultado.PERMERROR, "DEMASIADAS_CONSULTAS");
        }
    }

    private void vacia(boolean esVacia) throws Corte {
        if (esVacia && ++vacias > MAX_VACIAS) {
            throw new Corte(Resultado.PERMERROR, "DEMASIADAS_BUSQUEDAS_VACIAS");
        }
    }

    private boolean coincide(String m, InetAddress ip, String dominio, String remitente, String helo, int prof) throws Corte {
        String lm = m.toLowerCase(Locale.ROOT);
        try {
            if (lm.equals("all")) {
                return true;
            }
            if (lm.startsWith("include:")) {
                contar();
                Resultado r = checkHost(ip, expandir(m.substring(8), ip, dominio, remitente, helo), remitente, helo, prof + 1);
                return switch (r) { // §5.2
                    case PASS -> true;
                    case FAIL, SOFTFAIL, NEUTRAL -> false;
                    case TEMPERROR -> throw new Corte(Resultado.TEMPERROR, "INCLUDE_TEMPERROR");
                    case PERMERROR, NONE -> throw new Corte(Resultado.PERMERROR, "INCLUDE_SIN_REGISTRO");
                };
            }
            if (lm.equals("a") || lm.startsWith("a:") || lm.startsWith("a/")) {
                contar();
                String[] dc = dominioYCidr(m.substring(1), ip, dominio, remitente, helo);
                List<InetAddress> r = dns.direcciones(dc[0]);
                vacia(r.isEmpty());
                return contiene(r, ip, dc);
            }
            if (lm.equals("mx") || lm.startsWith("mx:") || lm.startsWith("mx/")) {
                contar();
                String[] dc = dominioYCidr(m.substring(2), ip, dominio, remitente, helo);
                List<String> mx = dns.mx(dc[0]);
                vacia(mx.isEmpty());
                if (mx.size() > 10) {
                    throw new Corte(Resultado.PERMERROR, "DEMASIADOS_MX"); // §4.6.4
                }
                for (String h : mx) {
                    List<InetAddress> r = dns.direcciones(h);
                    vacia(r.isEmpty());
                    if (contiene(r, ip, dc)) {
                        return true;
                    }
                }
                return false;
            }
            if (lm.equals("ptr") || lm.startsWith("ptr:")) { // §5.5: desaconsejado, pero se evalúa
                contar();
                String objetivo = lm.equals("ptr") ? dominio : expandir(m.substring(4), ip, dominio, remitente, helo);
                List<String> nombres = dns.ptr(ip);
                vacia(nombres.isEmpty());
                for (String n : nombres.subList(0, Math.min(10, nombres.size()))) {
                    if ((n.equals(objetivo) || n.endsWith("." + objetivo)) && dns.direcciones(n).contains(ip)) {
                        return true;
                    }
                }
                return false;
            }
            if (lm.startsWith("ip4:") || lm.startsWith("ip6:")) {
                return red(m.substring(4), ip, lm.startsWith("ip4:"));
            }
            if (lm.startsWith("exists:")) {
                contar();
                List<InetAddress> r = dns.direcciones(expandir(m.substring(7), ip, dominio, remitente, helo));
                vacia(r.isEmpty());
                return r.stream().anyMatch(x -> x instanceof Inet4Address); // §5.7: consulta A
            }
        } catch (ResolutorDns.Temporal e) {
            throw new Corte(Resultado.TEMPERROR, "DNS");
        }
        throw new Corte(Resultado.PERMERROR, "MECANISMO_DESCONOCIDO"); // §4.6.1
    }

    /** {@code [:dominio][/cidr4][//cidr6]} → {dominio, cidr4, cidr6}. */
    private String[] dominioYCidr(String resto, InetAddress ip, String dominio, String remitente, String helo) throws Corte {
        String d = dominio;
        String c4 = "32";
        String c6 = "128";
        String r = resto;
        int doble = r.indexOf("//");
        if (doble >= 0) {
            c6 = r.substring(doble + 2);
            r = r.substring(0, doble);
        }
        int barra = r.indexOf('/');
        if (barra >= 0) {
            c4 = r.substring(barra + 1);
            r = r.substring(0, barra);
        }
        if (r.startsWith(":")) {
            d = expandir(r.substring(1), ip, dominio, remitente, helo);
        } else if (!r.isEmpty()) {
            throw new Corte(Resultado.PERMERROR, "SINTAXIS");
        }
        if (!c4.matches("[0-9]{1,2}") || Integer.parseInt(c4) > 32 || !c6.matches("[0-9]{1,3}") || Integer.parseInt(c6) > 128) {
            throw new Corte(Resultado.PERMERROR, "CIDR");
        }
        return new String[] {d, c4, c6};
    }

    private static boolean contiene(List<InetAddress> red, InetAddress ip, String[] dc) {
        for (InetAddress r : red) {
            int bits = r instanceof Inet4Address ? Integer.parseInt(dc[1]) : Integer.parseInt(dc[2]);
            if (r.getClass() == ip.getClass() && prefijo(r.getAddress(), ip.getAddress(), bits)) {
                return true;
            }
        }
        return false;
    }

    private static boolean red(String valor, InetAddress ip, boolean v4) throws Corte {
        String dir = valor;
        int bits = v4 ? 32 : 128;
        int barra = valor.indexOf('/');
        if (barra >= 0) {
            dir = valor.substring(0, barra);
            String c = valor.substring(barra + 1);
            if (!c.matches("[0-9]{1,3}") || Integer.parseInt(c) > bits) {
                throw new Corte(Resultado.PERMERROR, "CIDR");
            }
            bits = Integer.parseInt(c);
        }
        if (v4 ? !dir.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}") : !dir.matches("[0-9A-Fa-f:.]+") || !dir.contains(":")) {
            throw new Corte(Resultado.PERMERROR, "DIRECCION");
        }
        InetAddress red;
        try {
            red = InetAddress.getByName(dir); // literal: sin DNS
        } catch (UnknownHostException e) {
            throw new Corte(Resultado.PERMERROR, "DIRECCION");
        }
        if (v4 != (red instanceof Inet4Address) || red.getClass() != ip.getClass()) {
            return false; // ip4 nunca coincide con un cliente IPv6 y al revés
        }
        return prefijo(red.getAddress(), ip.getAddress(), bits);
    }

    static boolean prefijo(byte[] a, byte[] b, int bits) {
        if (a.length != b.length) {
            return false;
        }
        for (int i = 0; i < bits; i++) {
            int mascara = 0x80 >> (i % 8);
            if ((a[i / 8] & mascara) != (b[i / 8] & mascara)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ macros (§7)

    private static final Pattern MACRO = Pattern.compile("%\\{([slodiphcrtvSLODIPHCRTV])([0-9]*)(r?)([.+,/_=-]*)\\}");

    String expandir(String spec, InetAddress ip, String dominio, String remitente, String helo) throws Corte {
        StringBuilder r = new StringBuilder();
        int i = 0;
        while (i < spec.length()) {
            char c = spec.charAt(i);
            if (c != '%') {
                if (c < 0x21 || c > 0x7e) {
                    throw new Corte(Resultado.PERMERROR, "MACRO");
                }
                r.append(c);
                i++;
                continue;
            }
            if (i + 1 >= spec.length()) {
                throw new Corte(Resultado.PERMERROR, "MACRO");
            }
            char n = spec.charAt(i + 1);
            if (n == '%') {
                r.append('%');
                i += 2;
            } else if (n == '_') {
                r.append(' ');
                i += 2;
            } else if (n == '-') {
                r.append("%20");
                i += 2;
            } else {
                Matcher m = MACRO.matcher(spec);
                if (!m.find(i) || m.start() != i) {
                    throw new Corte(Resultado.PERMERROR, "MACRO");
                }
                r.append(valor(m, ip, dominio, remitente, helo));
                i = m.end();
            }
        }
        String d = r.toString();
        while (d.length() > 253 && d.indexOf('.') >= 0) { // §7.3: se recortan etiquetas por la izquierda
            d = d.substring(d.indexOf('.') + 1);
        }
        return d.toLowerCase(Locale.ROOT);
    }

    private String valor(Matcher m, InetAddress ip, String dominio, String remitente, String helo) throws Corte {
        char letra = Character.toLowerCase(m.group(1).charAt(0));
        int arroba = remitente.lastIndexOf('@');
        String v = switch (letra) {
            case 's' -> remitente;
            case 'l' -> remitente.substring(0, arroba);
            case 'o' -> remitente.substring(arroba + 1);
            case 'd' -> dominio;
            case 'i' -> puntos(ip);
            case 'p' -> "unknown"; // §7.3: 'p' está desaconsejada; no se hacen consultas por ella
            case 'v' -> ip instanceof Inet6Address ? "ip6" : "in-addr";
            case 'h' -> helo;
            case 'r' -> receptor; // solo en exp
            case 'c', 't' -> throw new Corte(Resultado.PERMERROR, "MACRO_SOLO_EXP");
            default -> throw new Corte(Resultado.PERMERROR, "MACRO");
        };
        String delim = m.group(4).isEmpty() ? "." : m.group(4);
        List<String> partes = new ArrayList<>(List.of(v.split("[" + Pattern.quote(delim) + "]", -1)));
        if (!m.group(3).isEmpty()) {
            Collections.reverse(partes);
        }
        if (!m.group(2).isEmpty()) {
            int k = Integer.parseInt(m.group(2));
            if (k == 0) {
                throw new Corte(Resultado.PERMERROR, "MACRO");
            }
            partes = partes.subList(Math.max(0, partes.size() - k), partes.size());
        }
        return String.join(".", partes);
    }

    /** %{i}: IPv4 con puntos; IPv6 en nibbles separados por puntos (§7.3). */
    static String puntos(InetAddress ip) {
        byte[] b = ip.getAddress();
        if (b.length == 4) {
            return (b[0] & 0xff) + "." + (b[1] & 0xff) + "." + (b[2] & 0xff) + "." + (b[3] & 0xff);
        }
        StringBuilder s = new StringBuilder();
        for (byte x : b) {
            if (!s.isEmpty()) {
                s.append('.');
            }
            s.append(Character.forDigit((x >> 4) & 0xf, 16)).append('.').append(Character.forDigit(x & 0xf, 16));
        }
        return s.toString();
    }
}
