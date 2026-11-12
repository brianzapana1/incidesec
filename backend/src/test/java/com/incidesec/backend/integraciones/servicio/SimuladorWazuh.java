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

    SimuladorWazuh(Path dir, String nombreCertificado) throws Exception {
        almacen = certificado(dir, nombreCertificado);
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(almacen, "cambio".toCharArray());
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(kmf.getKeyManagers(), null, null);
        servidor = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        servidor.setHttpsConfigurator(new HttpsConfigurator(ctx));
        servidor.start();
    }

    static KeyStore certificado(Path dir, String nombre) throws Exception {
        Path f = dir.resolve(nombre + "-" + System.nanoTime() + ".p12");
        String keytool = Path.of(System.getProperty("java.home"), "bin", System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool").toString();
        Process p = new ProcessBuilder(keytool, "-genkeypair", "-alias", "sim", "-keyalg", "EC", "-groupname", "secp256r1", "-dname", "CN=" + nombre,
                "-ext", "SAN=dns:" + nombre, "-validity", "2", "-storetype", "PKCS12", "-keystore", f.toString(), "-storepass", "cambio", "-keypass",
                "cambio").redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        if (p.waitFor() != 0) throw new IllegalStateException("keytool fallo");
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(f)) {
            ks.load(in, "cambio".toCharArray());
        }
        return ks;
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
        return cliente(almacen, 2 * 1024 * 1024, 10_000);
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
