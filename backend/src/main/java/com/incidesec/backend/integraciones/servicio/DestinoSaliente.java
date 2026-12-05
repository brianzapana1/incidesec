package com.incidesec.backend.integraciones.servicio;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/**
 * Validacion de destinos para PETICIONES SALIENTES (SSRF). Todavia no hay cliente HTTP: esta clase es el requisito previo de C4.
 * Reglas: solo https; sin credenciales, consulta ni fragmento en la URL; puerto dentro de una lista permitida; el nombre se resuelve y
 * TODAS las direcciones resueltas deben ser publicas (se rechazan loopback, privadas RFC1918/ULA, link-local incluido 169.254.169.254,
 * CGNAT 100.64/10, multicast, "any", reservadas y IPv4 mapeadas en IPv6). Los destinos internos del laboratorio solo se admiten si el
 * par exacto host:puerto figura en la lista de recursos confiables ADMINISTRADOS (configuracion del operador, nunca de un usuario);
 * ese permiso SOLO relaja "direccion privada" (RFC1918/ULA): loopback, any, link-local/metadatos, multicast, reservadas y formas
 * enganosas se siguen rechazando, y https y la lista de puertos se mantienen. Los codigos de rechazo son para auditoria: hacia el
 * usuario debe devolverse un unico error generico (si no, serian un oraculo de DNS y puertos internos). El llamador debe conectar a la direccion devuelta (fijada) y no volver a resolver, no
 * seguir redirecciones (Redirect.NEVER), y validar TLS con verificacion de identidad (nunca trust-all).
 */
public final class DestinoSaliente {

    /**
     * Recurso confiable administrado. {@code fijada} (opcional) es la direccion EXACTA del servicio fijada por el operador
     * ("host:puerto=ip"): entonces no se consulta DNS (inmune a rebinding y sin depender de MagicDNS) y el nombre solo sirve para
     * verificar TLS. Una IP literal como host equivale a fijarla. Solo una direccion fijada puede ser CGNAT 100.64/10 (Tailscale del
     * laboratorio, D-WZ-01): nunca el rango entero ni un nombre que resuelva ahi.
     */
    public record Confiable(String host, int puerto, InetAddress fijada) {
        public Confiable {
            host = host.toLowerCase(Locale.ROOT);
            if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        }

        public Confiable(String host, int puerto) {
            this(host, puerto, null);
        }

        /** "host:puerto" o "host:puerto=ip" (la ip solo como literal; nunca se resuelve un nombre aqui). */
        public static Confiable de(String texto) {
            String t = texto.trim();
            int igual = t.indexOf('=');
            String hp = igual < 0 ? t : t.substring(0, igual).trim();
            int i = hp.lastIndexOf(':');
            if (i <= 0) throw new IllegalStateException("incidesec.integraciones.salientes.confiables espera host:puerto[=ip]");
            InetAddress ip = igual < 0 ? null : literal(t.substring(igual + 1).trim());
            if (igual >= 0 && ip == null) throw new IllegalStateException("incidesec.integraciones.salientes.confiables: la ip fijada debe ser un literal IPv4/IPv6");
            return new Confiable(hp.substring(0, i).trim(), Integer.parseInt(hp.substring(i + 1).trim()), ip);
        }

        String clave() {
            return host + ":" + puerto;
        }
    }

    /** Literal IPv4 canonico o IPv6 (con o sin corchetes) sin consulta DNS; null si no es un literal. */
    static InetAddress literal(String s) {
        String h = s.startsWith("[") && s.endsWith("]") ? s.substring(1, s.length() - 1) : s;
        boolean v4 = h.matches("(0|[1-9][0-9]{0,2})(\\.(0|[1-9][0-9]{0,2})){3}") && !numericoNoCanonico(h);
        if (!v4 && !(h.contains(":") && h.matches("[0-9A-Fa-f:.]{2,45}"))) return null;
        try {
            return InetAddress.getByName(h); // un literal no provoca consulta DNS
        } catch (UnknownHostException e) {
            return null;
        }
    }

    /** Destino validado: URL original y direccion ya resuelta a la que debe conectarse el cliente. */
    public record Validado(URI uri, InetAddress direccion, int puerto, boolean confiableAdministrado) {
    }

    public static final class Rechazado extends RuntimeException {
        private final String codigo;

        Rechazado(String codigo) {
            super(codigo, null, false, false);
            this.codigo = codigo;
        }

        public String codigo() {
            return codigo;
        }
    }

    private final Set<Integer> puertosPermitidos;
    private final java.util.Map<String, Confiable> confiables = new java.util.HashMap<>();
    private final Function<String, List<InetAddress>> resolutor;

    /** Destinos internos del OPERADOR que viven en el loopback de ESTE equipo (p. ej. un tunel SSH hacia el Indexer): claves "nombre:puerto". */
    private final Set<String> loopbackAdministrado;
    private static final InetAddress LOOPBACK_V4 = literal("127.0.0.1");

    public DestinoSaliente(Set<Integer> puertosPermitidos, Set<Confiable> confiables, Function<String, List<InetAddress>> resolutor) {
        this(puertosPermitidos, confiables, resolutor, Set.of());
    }

    /**
     * {@code loopbackAdministrado}: unica forma de admitir 127.0.0.1, y solo para pares EXACTOS "host:puerto" declarados por el operador. El host es la identidad con la que se
     * verifica el certificado TLS (SAN): la IPv4 canonica 127.0.0.1 (certificados con SAN IP), "localhost" o un nombre DNS con al menos una letra (nunca "*.localhost", otra IP
     * ni IPv6). La direccion de conexion es siempre 127.0.0.1 (no se resuelve el nombre) y no relaja nada mas: cada par se admite SOLO con su puerto, y cualquier otro host,
     * puerto o forma del loopback (127.0.0.2, 127.1, ::1, 0.0.0.0) sigue rechazado, igual que cualquier URL escrita por una organizacion.
     */
    public DestinoSaliente(Set<Integer> puertosPermitidos, Set<Confiable> confiables, Function<String, List<InetAddress>> resolutor, Set<String> loopbackAdministrado) {
        this.puertosPermitidos = Set.copyOf(puertosPermitidos);
        java.util.Set<String> lb = new java.util.HashSet<>();
        for (String par : loopbackAdministrado) {
            String t = par.trim().toLowerCase(Locale.ROOT);
            int i = t.lastIndexOf(':');
            String h = i > 0 ? t.substring(0, i) : "";
            boolean hostValido = h.equals("127.0.0.1") || h.equals("localhost")
                    || (h.matches("[a-z0-9]([a-z0-9.-]{0,251}[a-z0-9])?") && h.matches(".*[a-z].*") && !h.endsWith(".localhost"));
            if (i <= 0 || !hostValido || !t.substring(i + 1).matches("[0-9]{1,5}") || !this.puertosPermitidos.contains(Integer.parseInt(t.substring(i + 1)))) {
                throw new IllegalStateException("incidesec.integraciones.salientes.loopback-administrado espera host:puerto (127.0.0.1, localhost o un nombre DNS; puerto permitido)");
            }
            if (!lb.add(t)) throw new IllegalStateException("Loopback administrado duplicado: " + t);
        }
        this.loopbackAdministrado = Set.copyOf(lb);
        for (Confiable c : confiables) {
            if (this.confiables.put(c.clave(), c) != null) throw new IllegalStateException("Recurso confiable duplicado: " + c.clave());
            if (this.loopbackAdministrado.contains(c.clave())) throw new IllegalStateException("Un par no puede ser confiable y loopback administrado a la vez: " + c.clave());
        }
        this.resolutor = resolutor;
    }

    private static final int TIMEOUT_DNS_SEGUNDOS = 3;

    /** Resolutor del sistema (consulta DNS real) con plazo maximo; cualquier fallo o demora equivale a "no resuelve". */
    public static List<InetAddress> resolutorSistema(String host) {
        var tarea = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                return List.of(InetAddress.getAllByName(host));
            } catch (UnknownHostException | RuntimeException e) {
                return List.<InetAddress>of();
            }
        });
        try {
            return tarea.get(TIMEOUT_DNS_SEGUNDOS, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException e) {
            tarea.cancel(true);
            return List.of();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        }
    }

    public Validado validar(String url) {
        URI u;
        try {
            u = URI.create(url == null ? "" : url.trim());
        } catch (IllegalArgumentException e) {
            throw new Rechazado("DESTINO_INVALIDO");
        }
        if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null || u.getRawQuery() != null
                || u.getRawFragment() != null || (u.getRawAuthority() != null && u.getRawAuthority().endsWith(":"))) { // "host:" = puerto vacio
            throw new Rechazado("DESTINO_INVALIDO");
        }
        int puerto = u.getPort() == -1 ? 443 : u.getPort();
        if (!puertosPermitidos.contains(puerto)) throw new Rechazado("PUERTO_NO_PERMITIDO");
        String host = u.getHost().toLowerCase(Locale.ROOT);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1); // "host." es el mismo destino
        if (numericoNoCanonico(host)) throw new Rechazado("DESTINO_INVALIDO"); // 0177.0.0.1, 0x7f.1, 2130706433, 127.1: cada pila los lee distinto
        Confiable c = confiables.get(host + ":" + puerto);
        boolean loopback = loopbackAdministrado.contains(host + ":" + puerto);
        boolean confiable = c != null || loopback;
        InetAddress fija = loopback ? LOOPBACK_V4 : c == null ? null : c.fijada() != null ? c.fijada() : literal(host);
        List<InetAddress> direcciones = fija != null ? List.of(fija) : resolutor.apply(host);
        if (direcciones == null || direcciones.isEmpty()) throw new Rechazado("DESTINO_NO_RESUELVE");
        for (InetAddress a : direcciones) { // basta UNA direccion no admitida (DNS con respuestas mixtas)
            boolean ok = loopback ? a.equals(LOOPBACK_V4) : confiable ? admitidaParaConfiable(a) || (fija != null && cgnat(a)) : publica(a);
            if (!ok) throw new Rechazado("DESTINO_INTERNO");
        }
        return new Validado(u, direcciones.get(0), puerto, confiable);
    }

    /** Una redireccion es un destino nuevo: se valida igual que el original (lo recomendado es no seguirlas). */
    public Validado validarRedireccion(String ubicacion) {
        return validar(ubicacion);
    }

    /**
     * Un recurso confiable administrado puede ser privado (RFC1918, ULA) o publico, pero NUNCA loopback, "any", link-local (incluye
     * metadatos de nube 169.254.169.254), multicast, reservado ni una forma enganosa de ellos. La excepcion solo relaja "privado".
     */
    static boolean admitidaParaConfiable(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isMulticastAddress()) return false;
        byte[] b = a.getAddress();
        if (a instanceof Inet4Address) {
            return a.isSiteLocalAddress() || publicaIpv4(b); // RFC1918 (10/8, 172.16/12, 192.168/16) o publica; nunca CGNAT ni reservadas
        }
        if (a instanceof Inet6Address) {
            if (primeros12Ceros(b)) return false;
            if ((b[0] & 0xFE) == 0xFC) return true; // ULA fc00::/7 (privado del laboratorio)
            return publica(a);
        }
        return false;
    }

    /** 100.64.0.0/10 (CGNAT; Tailscale asigna sus IPv4 aqui). */
    static boolean cgnat(InetAddress a) {
        byte[] b = a.getAddress();
        return a instanceof Inet4Address && (b[0] & 0xFF) == 100 && (b[1] & 0xC0) == 64;
    }

    /** true si el host parece una IPv4 (todos sus componentes numericos o 0x...) pero no es un cuadrante canonico sin ceros a la izquierda. */
    static boolean numericoNoCanonico(String host) {
        String[] c = host.split("\\.", -1);
        boolean numerico = true;
        for (String s : c) if (!s.matches("[0-9]+|0[xX][0-9a-fA-F]*")) numerico = false;
        if (!numerico) return false;
        if (c.length != 4) return true;
        for (String s : c) if (!s.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(s) > 255) return true;
        return false;
    }

    private static boolean primeros12Ceros(byte[] b) {
        for (int i = 0; i < 12; i++) if (b[i] != 0) return false;
        return true;
    }

    static boolean publica(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) return false;
        byte[] b = a.getAddress();
        if (a instanceof Inet4Address) return publicaIpv4(b);
        if (a instanceof Inet6Address) {
            if (primeros12Ceros(b)) return false; // ::/96 (incluye ::, ::1 y las IPv4-compatibles ::a.b.c.d)
            boolean mapeada = true;
            for (int i = 0; i < 10; i++) if (b[i] != 0) mapeada = false;
            if (mapeada && b[10] == (byte) 0xFF && b[11] == (byte) 0xFF) return publicaIpv4(new byte[] {b[12], b[13], b[14], b[15]});
            if (b[0] == 0 && b[1] == 0x64 && (b[2] & 0xFF) == 0xFF && b[3] == (byte) 0x9B) { // 64:ff9b::/96 (NAT64) o 64:ff9b:1::/48 (uso local)
                boolean local = b[4] != 0 || b[5] != 0 || b[6] != 0 || b[7] != 0 || b[8] != 0 || b[9] != 0 || b[10] != 0 || b[11] != 0;
                return !local && publicaIpv4(new byte[] {b[12], b[13], b[14], b[15]});
            }
            if ((b[0] & 0xE0) != 0x20) return false; // solo unicast global 2000::/3 (descarta ULA, fec0::/10, 100::/64, etc.)
            int p1 = ((b[0] & 0xFF) << 8) | (b[1] & 0xFF);
            int p2 = ((b[2] & 0xFF) << 8) | (b[3] & 0xFF);
            if (p1 == 0x2001 && p2 == 0x0000) return false; // Teredo 2001::/32
            if (p1 == 0x2001 && p2 == 0x0DB8) return false; // documentacion 2001:db8::/32
            if (p1 == 0x2002) return false; // 6to4 2002::/16 (embebe una IPv4 arbitraria)
            return true;
        }
        return false;
    }

    private static boolean publicaIpv4(byte[] b) {
        int a = b[0] & 0xFF;
        int c = b[1] & 0xFF;
        if (a == 0 || a == 10 || a == 127 || a >= 224) return false;
        if (a == 100 && c >= 64 && c <= 127) return false; // CGNAT
        if (a == 169 && c == 254) return false;
        if (a == 172 && c >= 16 && c <= 31) return false;
        if (a == 192 && c == 168) return false;
        if (a == 192 && c == 0 && (b[2] & 0xFF) == 0) return false; // 192.0.0.0/24
        if (a == 192 && c == 0 && (b[2] & 0xFF) == 2) return false; // TEST-NET-1
        if (a == 192 && c == 88 && (b[2] & 0xFF) == 99) return false; // 6to4 relay (RFC 7526)
        if (a == 198 && (c == 18 || c == 19)) return false; // benchmarking
        if (a == 198 && c == 51 && (b[2] & 0xFF) == 100) return false;
        if (a == 203 && c == 0 && (b[2] & 0xFF) == 113) return false;
        return true;
    }
}
