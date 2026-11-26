package com.incidesec.smtp.autenticacion;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.naming.NameNotFoundException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.InitialDirContext;

/**
 * Consultas DNS que necesitan SPF, DKIM y DMARC (F7). Un nombre que no existe o no tiene registros de ese tipo
 * devuelve una lista vacía; un fallo transitorio (servidor caído, tiempo agotado, SERVFAIL) lanza {@link Temporal}.
 * Esa diferencia es la que separa {@code none} de {@code temperror} en las tres normas.
 */
public interface ResolutorDns {

    /** Error DNS transitorio: el resultado será TEMPERROR, nunca PASS. */
    final class Temporal extends IOException {
        private static final long serialVersionUID = 1L;

        public Temporal(String motivo) {
            super(motivo);
        }
    }

    /** Registros TXT; cada uno ya con sus cadenas concatenadas (RFC 7208 §3.3, RFC 6376 §3.6.2.2, RFC 9989 §4.5). */
    List<String> txt(String nombre) throws Temporal;

    /** Direcciones A y AAAA. */
    List<InetAddress> direcciones(String nombre) throws Temporal;

    /** Intercambiadores MX (solo los nombres, en el orden devuelto). */
    List<String> mx(String nombre) throws Temporal;

    /** Nombres PTR de una dirección. */
    List<String> ptr(InetAddress ip) throws Temporal;

    /** {@code true} si el nombre existe (tiene algún registro), para el {@code np=} de DMARC. */
    boolean existe(String nombre) throws Temporal;

    /**
     * Zona de laboratorio en un archivo de texto: una línea {@code nombre TIPO valor} (TXT entre comillas, que se
     * concatenan), con {@code #} para comentarios. {@code nombre TEMPFAIL} simula un fallo transitorio de ese nombre.
     * Sustituye al DNS real en pruebas y en la validación de Ubuntu: no consulta a terceros ni modifica DNS reales.
     */
    final class Zona implements ResolutorDns {
        private final Map<String, List<String[]>> registros = new LinkedHashMap<>();
        public final AtomicInteger consultas = new AtomicInteger();

        public static Zona cargar(Path archivo) throws IOException {
            if (!Files.isRegularFile(archivo, LinkOption.NOFOLLOW_LINKS) || Files.size(archivo) > 1024 * 1024) {
                throw new IOException("zona DNS ausente, enlazada o demasiado grande");
            }
            return desde(Files.readString(archivo, StandardCharsets.UTF_8));
        }

        public static Zona desde(String texto) {
            Zona z = new Zona();
            for (String bruta : texto.split("\n")) {
                String l = bruta.strip();
                if (l.isEmpty() || l.startsWith("#")) {
                    continue;
                }
                String[] p = l.split("\\s+", 3);
                if (p.length < 2) {
                    throw new IllegalArgumentException("linea de zona invalida");
                }
                String tipo = p[1].toUpperCase(Locale.ROOT);
                String valor = p.length > 2 ? p[2] : "";
                if (tipo.equals("TXT")) {
                    valor = cadenas(valor);
                }
                z.registros.computeIfAbsent(nombre(p[0]), k -> new ArrayList<>()).add(new String[] {tipo, valor});
            }
            return z;
        }

        /** {@code "a" "b"} → {@code ab}. */
        private static String cadenas(String v) {
            StringBuilder r = new StringBuilder();
            boolean dentro = false;
            for (int i = 0; i < v.length(); i++) {
                char c = v.charAt(i);
                if (c == '"') {
                    dentro = !dentro;
                } else if (dentro) {
                    if (c == '\\' && i + 1 < v.length()) {
                        c = v.charAt(++i);
                    }
                    r.append(c);
                }
            }
            return r.toString();
        }

        private static String nombre(String n) {
            String s = n.toLowerCase(Locale.ROOT);
            return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
        }

        private List<String> de(String nombre, String tipo) throws Temporal {
            consultas.incrementAndGet();
            List<String[]> r = registros.getOrDefault(nombre(nombre), List.of());
            List<String> v = new ArrayList<>();
            for (String[] x : r) {
                if (x[0].equals("TEMPFAIL")) {
                    throw new Temporal("fallo transitorio simulado");
                }
                if (x[0].equals(tipo)) {
                    v.add(x[1]);
                }
            }
            return v;
        }

        @Override
        public List<String> txt(String nombre) throws Temporal {
            return de(nombre, "TXT");
        }

        @Override
        public List<InetAddress> direcciones(String nombre) throws Temporal {
            List<InetAddress> r = new ArrayList<>();
            for (String tipo : List.of("A", "AAAA")) {
                for (String v : de(nombre, tipo)) {
                    r.add(literal(v));
                }
            }
            return r;
        }

        @Override
        public List<String> mx(String nombre) throws Temporal {
            List<String> r = new ArrayList<>();
            for (String v : de(nombre, "MX")) {
                String[] p = v.split("\\s+");
                r.add(nombre(p[p.length - 1]));
            }
            return r;
        }

        @Override
        public List<String> ptr(InetAddress ip) throws Temporal {
            return de(inverso(ip), "PTR").stream().map(Zona::nombre).toList();
        }

        @Override
        public boolean existe(String nombre) throws Temporal {
            consultas.incrementAndGet();
            List<String[]> r = registros.getOrDefault(nombre(nombre), List.of());
            for (String[] x : r) {
                if (x[0].equals("TEMPFAIL")) {
                    throw new Temporal("fallo transitorio simulado");
                }
            }
            return !r.isEmpty();
        }
    }

    /**
     * DNS del sistema mediante el proveedor JNDI del JDK ({@code jdk.naming.dns}), sin dependencias. Implementado pero
     * NO validado en este proyecto: las pruebas usan {@link Zona} para no consultar a terceros.
     */
    final class Jndi implements ResolutorDns {
        private final Hashtable<String, String> entorno = new Hashtable<>();

        public Jndi(int timeoutMs) {
            entorno.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
            entorno.put("com.sun.jndi.dns.timeout.initial", Integer.toString(timeoutMs));
            entorno.put("com.sun.jndi.dns.timeout.retries", "1");
        }

        private List<String> consultar(String nombre, String tipo) throws Temporal {
            try {
                InitialDirContext ctx = new InitialDirContext(entorno);
                try {
                    Attributes a = ctx.getAttributes("dns:/" + nombre, new String[] {tipo});
                    Attribute at = a.get(tipo);
                    List<String> r = new ArrayList<>();
                    if (at != null) {
                        NamingEnumeration<?> e = at.getAll();
                        while (e.hasMore()) {
                            r.add(String.valueOf(e.next()));
                        }
                    }
                    return r;
                } finally {
                    ctx.close();
                }
            } catch (NameNotFoundException e) {
                return List.of(); // NXDOMAIN
            } catch (NamingException e) {
                throw new Temporal("dns: " + e.getClass().getSimpleName());
            }
        }

        @Override
        public List<String> txt(String nombre) throws Temporal {
            List<String> r = new ArrayList<>();
            for (String v : consultar(nombre, "TXT")) {
                r.add(v.contains("\"") ? Zona.cadenas(v) : v); // JNDI devuelve las cadenas entre comillas si hay varias
            }
            return r;
        }

        @Override
        public List<InetAddress> direcciones(String nombre) throws Temporal {
            List<InetAddress> r = new ArrayList<>();
            for (String tipo : List.of("A", "AAAA")) {
                for (String v : consultar(nombre, tipo)) {
                    r.add(literal(v));
                }
            }
            return r;
        }

        @Override
        public List<String> mx(String nombre) throws Temporal {
            List<String> r = new ArrayList<>();
            for (String v : consultar(nombre, "MX")) {
                String[] p = v.split("\\s+");
                String h = p[p.length - 1].toLowerCase(Locale.ROOT);
                r.add(h.endsWith(".") ? h.substring(0, h.length() - 1) : h);
            }
            return r;
        }

        @Override
        public List<String> ptr(InetAddress ip) throws Temporal {
            return consultar(inverso(ip), "PTR").stream()
                    .map(s -> s.toLowerCase(Locale.ROOT).endsWith(".") ? s.toLowerCase(Locale.ROOT).substring(0, s.length() - 1) : s.toLowerCase(Locale.ROOT))
                    .toList();
        }

        @Override
        public boolean existe(String nombre) throws Temporal {
            return !consultar(nombre, "*").isEmpty();
        }
    }

    /**
     * H-DOC-F5F7-10: presupuesto TOTAL por mensaje (tiempo y número de consultas) sobre cualquier resolutor. Los límites
     * de cada norma (10 consultas SPF, 8 de DMARC) acotan por mecanismo, pero no la suma con DKIM ni el tiempo de
     * pared con un DNS lento. Agotado el presupuesto, cada consulta es {@link Temporal}: TEMPERROR, nunca PASS.
     * Una consulta ya iniciada puede rebasar el plazo como máximo en su propio timeout.
     */
    static ResolutorDns conPresupuesto(ResolutorDns base, long plazoMs, int maxConsultas) {
        long fin = System.nanoTime() + plazoMs * 1_000_000L;
        AtomicInteger usadas = new AtomicInteger();
        return new ResolutorDns() {
            private void gastar() throws Temporal {
                if (usadas.incrementAndGet() > maxConsultas || System.nanoTime() - fin > 0) {
                    throw new Temporal("presupuesto DNS agotado");
                }
            }

            @Override
            public List<String> txt(String nombre) throws Temporal {
                gastar();
                return base.txt(nombre);
            }

            @Override
            public List<InetAddress> direcciones(String nombre) throws Temporal {
                gastar();
                return base.direcciones(nombre);
            }

            @Override
            public List<String> mx(String nombre) throws Temporal {
                gastar();
                return base.mx(nombre);
            }

            @Override
            public List<String> ptr(InetAddress ip) throws Temporal {
                gastar();
                return base.ptr(ip);
            }

            @Override
            public boolean existe(String nombre) throws Temporal {
                gastar();
                return base.existe(nombre);
            }
        };
    }

    /** Convierte un literal IPv4/IPv6 sin consultar DNS. */
    static InetAddress literal(String v) throws Temporal {
        if (!v.matches("[0-9.]+|[0-9A-Fa-f:.]+")) {
            throw new Temporal("direccion no literal en la respuesta");
        }
        try {
            return InetAddress.getByName(v);
        } catch (UnknownHostException e) {
            throw new Temporal("direccion invalida");
        }
    }

    /** Nombre de búsqueda inversa: {@code 4.3.2.1.in-addr.arpa} o nibbles de {@code ip6.arpa}. */
    static String inverso(InetAddress ip) {
        byte[] b = ip.getAddress();
        StringBuilder s = new StringBuilder();
        if (b.length == 4) {
            for (int i = 3; i >= 0; i--) {
                s.append(b[i] & 0xff).append('.');
            }
            return s.append("in-addr.arpa").toString();
        }
        for (int i = b.length - 1; i >= 0; i--) {
            s.append(Character.forDigit(b[i] & 0xf, 16)).append('.').append(Character.forDigit((b[i] >> 4) & 0xf, 16)).append('.');
        }
        return s.append("ip6.arpa").toString();
    }
}
