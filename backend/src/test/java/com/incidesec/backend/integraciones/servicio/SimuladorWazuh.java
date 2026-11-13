package com.incidesec.backend.integraciones.servicio;

import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

/**
 * Servidor HTTPS SIMULADO en loopback que responde como Wazuh Indexer/Manager (no es Wazuh). Certificado autofirmado generado con el
 * keytool del JDK para un nombre ficticio. El cliente lo alcanza porque las pruebas redirigen la direccion FIJADA (10.20.30.40) al puerto
 * local; el nombre verificado en TLS sigue siendo el original. Registra cada peticion para que las pruebas comprueben cabeceras y rutas.
 */
final class SimuladorWazuh implements AutoCloseable {

    static final String HOST = "wazuh-sim.lab";
    static final byte[] IP_FIJADA = {10, 20, 30, 40};

    record Recibida(String metodo, String ruta, String host, String autorizacion, String cuerpo) {
    }

    final List<Recibida> recibidas = Collections.synchronizedList(new ArrayList<>());
    final AtomicReference<InetSocketAddress> ultimaDireccionPedida = new AtomicReference<>();
    private final HttpsServer servidor;
    final KeyStore almacen;
    /** Confianza del cliente: el propio certificado (autofirmado) o, con CA, SOLO la CA (como el root-ca.pem de Wazuh). */
    final KeyStore confianza;

    SimuladorWazuh(Path dir, String nombreCertificado) throws Exception {
        this(dir, nombreCertificado, null);
    }

    /** inicio: fecha de emision relativa de keytool (p. ej. "-10d" con 2 dias de validez = certificado vencido). */
    SimuladorWazuh(Path dir, String nombreCertificado, String inicio) throws Exception {
        this(dir, nombreCertificado, inicio, false);
    }

    /** conCa: certificado hoja firmado por una CA propia (inicio aplica a la hoja); el cliente confia solo en la CA. */
    SimuladorWazuh(Path dir, String nombreCertificado, String inicio, boolean conCa) throws Exception {
        if (conCa) {
            KeyStore[] par = conCa(dir, nombreCertificado, inicio);
            almacen = par[0];
            confianza = par[1];
        } else {
            almacen = certificado(dir, nombreCertificado, inicio);
            confianza = almacen;
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(almacen, "cambio".toCharArray());
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(kmf.getKeyManagers(), null, null);
        servidor = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        servidor.setHttpsConfigurator(new HttpsConfigurator(ctx));
        servidor.start();
    }

    static KeyStore certificado(Path dir, String nombre) throws Exception {
        return certificado(dir, nombre, null);
    }

    static KeyStore certificado(Path dir, String nombre, String inicio) throws Exception {
        Path f = dir.resolve(nombre + "-" + System.nanoTime() + ".p12");
        String keytool = Path.of(System.getProperty("java.home"), "bin", System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool").toString();
        List<String> args = new ArrayList<>(List.of(keytool, "-genkeypair", "-alias", "sim", "-keyalg", "EC", "-groupname", "secp256r1", "-dname", "CN=" + nombre,
                "-ext", "SAN=dns:" + nombre, "-validity", "2", "-storetype", "PKCS12", "-keystore", f.toString(), "-storepass", "cambio", "-keypass",
                "cambio"));
        if (inicio != null) args.addAll(List.of("-startdate", inicio));
        Process p = new ProcessBuilder(args).redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        if (p.waitFor() != 0) throw new IllegalStateException("keytool fallo");
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(f)) {
            ks.load(in, "cambio".toCharArray());
        }
        return ks;
    }

    private static String keytool() {
        return Path.of(System.getProperty("java.home"), "bin", System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool").toString();
    }

    private static void ejecutar(String... args) throws Exception {
        List<String> l = new ArrayList<>(List.of(keytool()));
        l.addAll(List.of(args));
        Process p = new ProcessBuilder(l).redirectErrorStream(true).start();
        String salida = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (p.waitFor() != 0) throw new IllegalStateException("keytool fallo: " + salida);
    }

    /** [almacen del servidor con la cadena hoja+CA, almacen de confianza con solo la CA]. */
    static KeyStore[] conCa(Path dir, String nombre, String inicio) throws Exception {
        String n = Long.toString(System.nanoTime());
        String ca = dir.resolve("ca-" + n + ".p12").toString(), srv = dir.resolve("srv-" + n + ".p12").toString();
        String csr = dir.resolve("srv-" + n + ".csr").toString(), crt = dir.resolve("srv-" + n + ".crt").toString(), cacrt = dir.resolve("ca-" + n + ".crt").toString();
        String[] pass = {"-storetype", "PKCS12", "-storepass", "cambio", "-keypass", "cambio"};
        ejecutar(concat(new String[] {"-genkeypair", "-alias", "ca", "-keyalg", "EC", "-groupname", "secp256r1", "-dname", "CN=CA-laboratorio-sim", "-ext",
                "bc:c", "-validity", "30", "-keystore", ca}, pass));
        ejecutar(concat(new String[] {"-genkeypair", "-alias", "sim", "-keyalg", "EC", "-groupname", "secp256r1", "-dname", "CN=" + nombre, "-validity",
                "30", "-keystore", srv}, pass));
        ejecutar(concat(new String[] {"-certreq", "-alias", "sim", "-keystore", srv, "-file", csr}, pass));
        List<String> gen = new ArrayList<>(List.of("-gencert", "-alias", "ca", "-keystore", ca, "-infile", csr, "-outfile", crt, "-ext", "SAN=dns:" + nombre,
                "-validity", "2"));
        if (inicio != null) gen.addAll(List.of("-startdate", inicio));
        gen.addAll(List.of(pass));
        ejecutar(gen.toArray(String[]::new));
        ejecutar(concat(new String[] {"-exportcert", "-alias", "ca", "-keystore", ca, "-file", cacrt}, pass));
        ejecutar(concat(new String[] {"-importcert", "-noprompt", "-alias", "ca", "-keystore", srv, "-file", cacrt}, pass));
        ejecutar(concat(new String[] {"-importcert", "-noprompt", "-alias", "sim", "-keystore", srv, "-file", crt}, pass));
        KeyStore servidor = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(Path.of(srv))) {
            servidor.load(in, "cambio".toCharArray());
        }
        servidor.deleteEntry("ca"); // solo la clave del servidor con su cadena
        KeyStore soloCa = KeyStore.getInstance("PKCS12");
        soloCa.load(null, null);
        try (InputStream in = Files.newInputStream(Path.of(cacrt))) {
            soloCa.setCertificateEntry("ca", java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(in));
        }
        return new KeyStore[] {servidor, soloCa};
    }

    private static String[] concat(String[] a, String[] b) {
        String[] r = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    @FunctionalInterface
    interface Manejador {
        void manejar(HttpExchange ex, String cuerpo) throws java.io.IOException;
    }

    void ruta(String prefijo, Manejador h) {
        servidor.createContext(prefijo, ex -> {
            String cuerpo = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            recibidas.add(new Recibida(ex.getRequestMethod(), ex.getRequestURI().toString(), ex.getRequestHeaders().getFirst("Host"),
                    ex.getRequestHeaders().getFirst("Authorization"), cuerpo));
            h.manejar(ex, cuerpo);
        });
    }

    static void json(HttpExchange ex, int estado, String json) throws java.io.IOException {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(estado, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    /** Cliente que confia en `confianza` y lleva la direccion fijada al simulador local (registrandola para comprobar el fijado). */
    ClienteHttpsFijado cliente(KeyStore confianza, int maxCuerpo, long msTotal) throws Exception {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(confianza);
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, tmf.getTrustManagers(), null);
        int puerto = servidor.getAddress().getPort();
        return new ClienteHttpsFijado(ctx.getSocketFactory(), maxCuerpo, 2_000, 3_000, msTotal, a -> {
            ultimaDireccionPedida.set(a);
            return new InetSocketAddress(InetAddress.getLoopbackAddress(), puerto);
        });
    }

    ClienteHttpsFijado cliente() throws Exception {
        return cliente(confianza, 2 * 1024 * 1024, 10_000);
    }

    /** Destinos permitidos de las pruebas: el nombre ficticio resuelve a una IP privada declarada como recurso confiable. */
    static DestinoSaliente destinos() {
        return new DestinoSaliente(Set.of(9200, 55000), Set.of(new DestinoSaliente.Confiable(HOST, 9200), new DestinoSaliente.Confiable(HOST, 55000)), h -> {
            try {
                return h.equals(HOST) ? List.of(InetAddress.getByAddress(HOST, IP_FIJADA)) : List.of(InetAddress.getAllByName(h));
            } catch (java.net.UnknownHostException e) {
                return List.of();
            }
        });
    }

    @Override
    public void close() {
        servidor.stop(0);
    }
}
