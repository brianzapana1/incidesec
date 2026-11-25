package com.incidesec.smtp.autenticacion;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Verificación DKIM (RFC 6376, con RFC 8301 y RFC 8463) sobre el contenido ORIGINAL guardado en la cola. Solo verifica;
 * no firma. Algoritmos aceptados: {@code rsa-sha256} (clave ≥ 1024 bits, RFC 8301 §3.2) y {@code ed25519-sha256}
 * (RFC 8463). {@code rsa-sha1} se rechaza (RFC 8301 §3.1: no debe considerarse válida). Primitivas del JDK
 * ({@link Signature}, {@link KeyFactory}, {@link MessageDigest}); ningún algoritmo propio.
 * <p>
 * Política local más estricta que la norma: una firma con {@code l=} (cuerpo parcial) no se acepta como PASS, porque
 * permite añadir contenido no firmado al final (RFC 6376 §8.2). Se evalúan como mucho {@link #MAX_FIRMAS} firmas.
 */
public final class Dkim {

    public enum Resultado {
        NONE, PASS, FAIL, NEUTRAL, TEMPERROR, PERMERROR
    }

    /** Resultado de una firma: dominio firmante {@code d=}, selector y motivo. */
    public record Firma(Resultado resultado, String dominio, String selector, String motivo) {
    }

    static final int MAX_FIRMAS = 5;
    private static final byte[] PREFIJO_ED25519 = {0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00};
    private static final Pattern WSP = Pattern.compile("[ \\t]+");

    /** Cabecera con su texto EXACTO (nombre, dos puntos, valor y plegados, sin el CR LF final). */
    record Cabecera(String nombre, String bruta) {
    }

    private Dkim() {
    }

    /** Verifica todas las firmas del mensaje (como mucho {@link #MAX_FIRMAS}). Lista vacía = sin firmas (NONE). */
    public static List<Firma> verificar(byte[] mensaje, ResolutorDns dns, Instant ahora) {
        int finCabeceras = finCabeceras(mensaje);
        List<Cabecera> cabeceras = cabeceras(mensaje, finCabeceras);
        byte[] cuerpo = java.util.Arrays.copyOfRange(mensaje, Math.min(mensaje.length, finCabeceras), mensaje.length);
        List<Firma> r = new ArrayList<>();
        for (Cabecera c : cabeceras) {
            if (c.nombre().equalsIgnoreCase("dkim-signature")) {
                if (r.size() >= MAX_FIRMAS) {
                    break;
                }
                r.add(una(c, cabeceras, cuerpo, dns, ahora));
            }
        }
        return r;
    }

    /** Resumen para la política: PASS si alguna pasa; si no, FAIL, TEMPERROR o PERMERROR por ese orden; NONE sin firmas. */
    public static Resultado resumen(List<Firma> firmas) {
        for (Resultado r : List.of(Resultado.PASS, Resultado.FAIL, Resultado.TEMPERROR, Resultado.PERMERROR, Resultado.NEUTRAL)) {
            if (firmas.stream().anyMatch(f -> f.resultado() == r)) {
                return r;
            }
        }
        return Resultado.NONE;
    }

    private static Firma una(Cabecera firma, List<Cabecera> todas, byte[] cuerpo, ResolutorDns dns, Instant ahora) {
        Map<String, String> t;
        try {
            t = etiquetas(firma.bruta().substring(firma.bruta().indexOf(':') + 1));
        } catch (IllegalArgumentException e) {
            return new Firma(Resultado.PERMERROR, "", "", "SINTAXIS");
        }
        String d = t.getOrDefault("d", "").toLowerCase(Locale.ROOT);
        String s = t.getOrDefault("s", "").toLowerCase(Locale.ROOT);
        for (String req : List.of("v", "a", "b", "bh", "d", "h", "s")) {
            if (!t.containsKey(req)) {
                return new Firma(Resultado.PERMERROR, d, s, "FALTA_" + req.toUpperCase(Locale.ROOT)); // §6.1.1
            }
        }
        if (!t.get("v").equals("1")) {
            return new Firma(Resultado.PERMERROR, d, s, "VERSION");
        }
        String a = t.get("a").toLowerCase(Locale.ROOT);
        if (!a.equals("rsa-sha256") && !a.equals("ed25519-sha256")) {
            return new Firma(Resultado.PERMERROR, d, s, "ALGORITMO_NO_ACEPTADO"); // rsa-sha1 incluido (RFC 8301)
        }
        List<String> h = new ArrayList<>();
        for (String x : t.get("h").split(":")) {
            h.add(x.strip().toLowerCase(Locale.ROOT));
        }
        if (!h.contains("from")) {
            return new Firma(Resultado.PERMERROR, d, s, "FROM_NO_FIRMADO"); // §5.4
        }
        if (t.containsKey("i")) {
            String i = t.get("i").toLowerCase(Locale.ROOT);
            String di = i.substring(i.lastIndexOf('@') + 1);
            if (!di.equals(d) && !di.endsWith("." + d)) {
                return new Firma(Resultado.PERMERROR, d, s, "I_FUERA_DE_D"); // §3.5
            }
        }
        if (t.containsKey("l")) {
            return new Firma(Resultado.PERMERROR, d, s, "L_NO_ADMITIDO"); // política local, ver Javadoc
        }
        if (t.containsKey("x")) {
            try {
                if (Long.parseLong(t.get("x")) < ahora.getEpochSecond()) {
                    return new Firma(Resultado.PERMERROR, d, s, "CADUCADA"); // §3.5
                }
            } catch (NumberFormatException e) {
                return new Firma(Resultado.PERMERROR, d, s, "SINTAXIS");
            }
        }
        String[] c = t.getOrDefault("c", "simple/simple").toLowerCase(Locale.ROOT).split("/", -1);
        String ch = c[0];
        String cb = c.length > 1 ? c[1] : "simple";
        if (c.length > 2 || !List.of("simple", "relaxed").contains(ch) || !List.of("simple", "relaxed").contains(cb)) {
            return new Firma(Resultado.PERMERROR, d, s, "CANONICALIZACION");
        }
        if (!Spf.dominioValido(d) || !s.matches("[a-z0-9_-]+(\\.[a-z0-9_-]+)*")) {
            return new Firma(Resultado.PERMERROR, d, s, "D_O_S_INVALIDO");
        }
        // Clave pública (§3.6.2): s._domainkey.d TXT
        List<String> txt;
        try {
            txt = dns.txt(s + "._domainkey." + d);
        } catch (ResolutorDns.Temporal e) {
            return new Firma(Resultado.TEMPERROR, d, s, "DNS");
        }
        if (txt.size() != 1) {
            return new Firma(Resultado.PERMERROR, d, s, txt.isEmpty() ? "SIN_CLAVE" : "VARIAS_CLAVES");
        }
        Map<String, String> k;
        try {
            k = etiquetas(txt.get(0));
        } catch (IllegalArgumentException e) {
            return new Firma(Resultado.PERMERROR, d, s, "CLAVE_SINTAXIS");
        }
        if (k.containsKey("v") && !k.get("v").equals("DKIM1")) {
            return new Firma(Resultado.PERMERROR, d, s, "CLAVE_VERSION");
        }
        String kt = k.getOrDefault("k", "rsa").toLowerCase(Locale.ROOT);
        if (!(a.startsWith("rsa") ? kt.equals("rsa") : kt.equals("ed25519"))) {
            return new Firma(Resultado.PERMERROR, d, s, "CLAVE_TIPO");
        }
        if (k.containsKey("h") && !List.of(k.get("h").toLowerCase(Locale.ROOT).replace(" ", "").split(":")).contains("sha256")) {
            return new Firma(Resultado.PERMERROR, d, s, "CLAVE_HASH");
        }
        String p = k.getOrDefault("p", "");
        if (p.isEmpty()) {
            return new Firma(Resultado.PERMERROR, d, s, "CLAVE_REVOCADA"); // §3.6.1
        }
        if (k.getOrDefault("t", "").contains("s") && t.containsKey("i")) {
            String i = t.get("i").toLowerCase(Locale.ROOT);
            if (!i.substring(i.lastIndexOf('@') + 1).equals(d)) {
                return new Firma(Resultado.PERMERROR, d, s, "T_S_ESTRICTO");
            }
        }
        PublicKey clave;
        try {
            byte[] der = Base64.getDecoder().decode(WSP.matcher(p).replaceAll(""));
            if (kt.equals("rsa")) {
                clave = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
                if (((RSAPublicKey) clave).getModulus().bitLength() < 1024) {
                    return new Firma(Resultado.PERMERROR, d, s, "CLAVE_CORTA"); // RFC 8301 §3.2
                }
            } else {
                if (der.length != 32) {
                    return new Firma(Resultado.PERMERROR, d, s, "CLAVE_ED25519");
                }
                byte[] spki = new byte[PREFIJO_ED25519.length + 32];
                System.arraycopy(PREFIJO_ED25519, 0, spki, 0, PREFIJO_ED25519.length);
                System.arraycopy(der, 0, spki, PREFIJO_ED25519.length, 32);
                clave = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(spki));
            }
        } catch (IllegalArgumentException | GeneralSecurityException | ClassCastException e) {
            return new Firma(Resultado.PERMERROR, d, s, "CLAVE_INVALIDA");
        }
        // Cuerpo (§3.7): bh = base64(SHA-256(cuerpo canonicalizado))
        byte[] bh;
        try {
            bh = Base64.getDecoder().decode(WSP.matcher(t.get("bh")).replaceAll(""));
        } catch (IllegalArgumentException e) {
            return new Firma(Resultado.PERMERROR, d, s, "BH_SINTAXIS");
        }
        if (!MessageDigest.isEqual(bh, sha256(cb.equals("simple") ? cuerpoSimple(cuerpo) : cuerpoRelajado(cuerpo)))) {
            return new Firma(Resultado.FAIL, d, s, "CUERPO_ALTERADO");
        }
        // Cabeceras (§5.4.2): cada nombre de h= toma la instancia no usada más BAJA; sin instancia no aporta nada.
        ByteArrayOutputStream datos = new ByteArrayOutputStream();
        Map<String, Integer> usadas = new HashMap<>();
        for (String nombre : h) {
            int vistas = usadas.merge(nombre, 1, Integer::sum);
            Cabecera elegida = null;
            int n = 0;
            for (int i = todas.size() - 1; i >= 0; i--) {
                if (todas.get(i).nombre().equalsIgnoreCase(nombre) && ++n == vistas) {
                    elegida = todas.get(i);
                    break;
                }
            }
            if (elegida != null) {
                datos.writeBytes(canonica(elegida, ch).getBytes(StandardCharsets.ISO_8859_1));
                datos.writeBytes(new byte[] {'\r', '\n'});
            }
        }
        // La propia firma con b= vacío y sin CR LF final (§3.7).
        String sinB = firma.bruta().replaceAll("([:;][ \\t\\r\\n]*b[ \\t\\r\\n]*=)[^;]*", "$1");
        datos.writeBytes(canonica(new Cabecera(firma.nombre(), sinB), ch).getBytes(StandardCharsets.ISO_8859_1));
        byte[] b;
        try {
            b = Base64.getDecoder().decode(WSP.matcher(t.get("b").replaceAll("\\s", "")).replaceAll(""));
        } catch (IllegalArgumentException e) {
            return new Firma(Resultado.PERMERROR, d, s, "B_SINTAXIS");
        }
        try {
            Signature v;
            if (kt.equals("rsa")) {
                v = Signature.getInstance("SHA256withRSA");
                v.initVerify(clave);
                v.update(datos.toByteArray());
            } else {
                v = Signature.getInstance("Ed25519"); // RFC 8463 §3: PureEdDSA sobre el SHA-256 de los datos
                v.initVerify(clave);
                v.update(sha256(datos.toByteArray()));
            }
            return v.verify(b) ? new Firma(Resultado.PASS, d, s, "") : new Firma(Resultado.FAIL, d, s, "FIRMA_NO_VALIDA");
        } catch (GeneralSecurityException e) {
            return new Firma(Resultado.FAIL, d, s, "FIRMA_NO_VALIDA");
        }
    }

    /** Lista de etiquetas {@code a=b; c=d} (§3.2); nombre repetido = error. */
    static Map<String, String> etiquetas(String texto) {
        Map<String, String> r = new LinkedHashMap<>();
        for (String par : texto.split(";")) {
            String p = par.strip();
            if (p.isEmpty()) {
                continue;
            }
            int igual = p.indexOf('=');
            if (igual <= 0) {
                throw new IllegalArgumentException("etiqueta sin =");
            }
            String n = p.substring(0, igual).strip();
            String v = p.substring(igual + 1).replaceAll("[ \\t]*\\r\\n[ \\t]+", " ").strip();
            if (r.put(n, v) != null) {
                throw new IllegalArgumentException("etiqueta repetida");
            }
        }
        return r;
    }

    /** §3.4.1 simple: tal cual. §3.4.2 relaxed: nombre en minúsculas, sin plegados, blancos reducidos y sin los finales. */
    static String canonica(Cabecera c, String modo) {
        if (modo.equals("simple")) {
            return c.bruta();
        }
        int dp = c.bruta().indexOf(':');
        String valor = c.bruta().substring(dp + 1).replace("\r\n", "");
        valor = WSP.matcher(valor).replaceAll(" ").strip();
        return c.bruta().substring(0, dp).strip().toLowerCase(Locale.ROOT) + ":" + valor;
    }

    /** §3.4.3: se quitan las líneas vacías del final; un cuerpo vacío es CR LF. */
    static byte[] cuerpoSimple(byte[] b) {
        String s = new String(b, StandardCharsets.ISO_8859_1);
        while (s.endsWith("\r\n\r\n")) {
            s = s.substring(0, s.length() - 2);
        }
        if (s.isEmpty() || !s.endsWith("\r\n")) {
            s = s + "\r\n";
        }
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }

    /** §3.4.4: blancos reducidos, sin blancos al final de línea ni líneas vacías al final; vacío queda vacío. */
    static byte[] cuerpoRelajado(byte[] b) {
        String s = new String(b, StandardCharsets.ISO_8859_1);
        StringBuilder r = new StringBuilder();
        String[] lineas = s.split("\r\n", -1);
        int n = lineas.length;
        if (n > 0 && lineas[n - 1].isEmpty()) {
            n--; // el último CR LF no abre otra línea
        }
        for (int i = 0; i < n; i++) {
            r.append(WSP.matcher(lineas[i]).replaceAll(" ").replaceAll(" $", "")).append("\r\n");
        }
        String t = r.toString();
        while (t.endsWith("\r\n\r\n")) {
            t = t.substring(0, t.length() - 2);
        }
        if (t.equals("\r\n")) {
            t = "";
        }
        return t.getBytes(StandardCharsets.ISO_8859_1);
    }

    /** Índice del primer octeto del cuerpo (tras la línea vacía), o la longitud si no hay. */
    static int finCabeceras(byte[] m) {
        for (int i = 0; i + 1 < m.length; i++) {
            if (m[i] == '\r' && m[i + 1] == '\n' && (i == 0 || (i >= 2 && m[i - 2] == '\r' && m[i - 1] == '\n'))) {
                return i + 2;
            }
        }
        return m.length;
    }

    static List<Cabecera> cabeceras(byte[] m, int fin) {
        List<Cabecera> r = new ArrayList<>();
        int lim = fin >= 2 && fin <= m.length && m[fin - 2] == '\r' ? fin - 2 : Math.min(fin, m.length); // sin la línea vacía
        String s = new String(m, 0, lim, StandardCharsets.ISO_8859_1);
        StringBuilder actual = null;
        for (String l : s.split("\r\n", -1)) {
            if ((l.startsWith(" ") || l.startsWith("\t")) && actual != null) {
                actual.append("\r\n").append(l);
                continue;
            }
            if (actual != null) {
                agregar(r, actual.toString());
            }
            actual = l.isEmpty() ? null : new StringBuilder(l);
        }
        if (actual != null) {
            agregar(r, actual.toString());
        }
        return r;
    }

    private static void agregar(List<Cabecera> r, String bruta) {
        int dp = bruta.indexOf(':');
        if (dp > 0 && r.size() < 1000) {
            r.add(new Cabecera(bruta.substring(0, dp).strip(), bruta));
        }
    }

    static byte[] sha256(byte[] b) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(b);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
