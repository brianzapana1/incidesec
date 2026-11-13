package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.incidesec.backend.integraciones.servicio.ClienteHttpsFijado.Fallo;
import com.incidesec.backend.integraciones.servicio.DestinoSaliente.Validado;

/** Transporte saliente contra un simulador HTTPS local (no es Wazuh real). Sin base de datos. */
class ClienteHttpsFijadoTest {

    @TempDir
    Path dir;
    private SimuladorWazuh sim;

    @AfterEach
    void cerrar() {
        if (sim != null) sim.close();
    }

    private static Validado destino() {
        return SimuladorWazuh.destinos().validar("https://" + SimuladorWazuh.HOST + ":9200");
    }

    private String fallo(ClienteHttpsFijado c, Map<String, String> cabeceras) {
        return assertThrows(Fallo.class, () -> c.enviar(destino(), "GET", "/x", cabeceras, null)).codigo();
    }

    @Test
    void conectaALaIpFijadaVerificaElNombreYLeeChunked() throws Exception {
        sim = new SimuladorWazuh(dir, SimuladorWazuh.HOST);
        sim.ruta("/x", (ex, cuerpo) -> {
            ex.sendResponseHeaders(200, 0); // 0 = chunked
            ex.getResponseBody().write("{\"ok\":true}".getBytes(StandardCharsets.UTF_8));
            ex.close();
        });
        var r = sim.cliente().enviar(destino(), "GET", "/x", Map.of(), null);
        assertEquals(200, r.estado());
        assertEquals("{\"ok\":true}", r.texto());
        assertArrayEquals(SimuladorWazuh.IP_FIJADA, sim.ultimaDireccionPedida.get().getAddress().getAddress(), "sin volver a resolver (DNS rebinding)");
        assertEquals(SimuladorWazuh.HOST + ":9200", sim.recibidas.get(0).host());
    }

    @Test
    void certificadoDeOtroNombreOAutofirmadoNoConfiableSeRechaza() throws Exception {
        sim = new SimuladorWazuh(dir, "otro-nombre.lab");
        sim.ruta("/x", (ex, c) -> SimuladorWazuh.json(ex, 200, "{}"));
        assertEquals("TLS_NOMBRE_NO_COINCIDE", fallo(sim.cliente(), Map.of()), "el certificado no es de " + SimuladorWazuh.HOST);
        sim.close();
        sim = new SimuladorWazuh(dir, SimuladorWazuh.HOST);
        sim.ruta("/x", (ex, c) -> SimuladorWazuh.json(ex, 200, "{}"));
        var ajeno = SimuladorWazuh.certificado(dir, SimuladorWazuh.HOST); // mismo nombre, otra clave: no esta en la confianza
        assertEquals("TLS_CA_NO_CONFIABLE", fallo(sim.cliente(ajeno, 1024, 5_000), Map.of()));
    }

    @Test
    void noSigueRedireccionesNiAceptaRespuestasGrandesNiLentas() throws Exception {
        sim = new SimuladorWazuh(dir, SimuladorWazuh.HOST);
        sim.ruta("/redir", (ex, c) -> {
            ex.getResponseHeaders().set("Location", "https://169.254.169.254/latest/meta-data/");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        sim.ruta("/grande", (ex, c) -> SimuladorWazuh.json(ex, 200, "x".repeat(5000)));
        sim.ruta("/goteo", (ex, c) -> {
            ex.sendResponseHeaders(200, 40);
            try {
                for (int i = 0; i < 40; i++) {
                    ex.getResponseBody().write('x');
                    ex.getResponseBody().flush();
                    Thread.sleep(100);
                }
            } catch (InterruptedException | java.io.IOException e) {
                // el cliente corto la conexion: esperado
            }
            ex.close();
        });
        ClienteHttpsFijado c = sim.cliente(sim.almacen, 1024, 1_500);
        assertEquals("REDIRECCION_NO_PERMITIDA", assertThrows(Fallo.class, () -> c.enviar(destino(), "GET", "/redir", Map.of(), null)).codigo());
        assertEquals("RESPUESTA_DEMASIADO_GRANDE", assertThrows(Fallo.class, () -> c.enviar(destino(), "GET", "/grande", Map.of(), null)).codigo());
        assertEquals("TIEMPO_AGOTADO", assertThrows(Fallo.class, () -> c.enviar(destino(), "GET", "/goteo", Map.of(), null)).codigo());
    }

    @Test
    void elPlazoTotalCortaUnHandshakeQueNuncaTermina() throws Exception {
        // Servidor TCP que acepta y no responde: sin el vigia, el cliente esperaria el plazo de lectura (3 s) en cada intento.
        try (var mudo = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            var aceptado = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return mudo.accept();
                } catch (java.io.IOException e) {
                    return null;
                }
            });
            ClienteHttpsFijado c = new ClienteHttpsFijado(javax.net.ssl.SSLContext.getDefault().getSocketFactory(), 1024, 2_000, 30_000, 800,
                    a -> new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), mudo.getLocalPort()));
            long t0 = System.currentTimeMillis();
            assertEquals("TIEMPO_AGOTADO", fallo(c, Map.of()));
            long ms = System.currentTimeMillis() - t0;
            org.junit.jupiter.api.Assertions.assertTrue(ms < 5_000, "cortado por el plazo total (" + ms + " ms), no por el de lectura (30 s)");
            var s = aceptado.getNow(null);
            if (s != null) s.close();
        }
    }

    @Test
    void cabecerasYRutasConSaltosDeLineaSeRechazan() throws Exception {
        sim = new SimuladorWazuh(dir, SimuladorWazuh.HOST);
        sim.ruta("/x", (ex, c) -> SimuladorWazuh.json(ex, 200, "{}"));
        ClienteHttpsFijado c = sim.cliente();
        assertEquals("SOLICITUD_INVALIDA", fallo(c, Map.of("Authorization", "Basic x\r\nX-Inyectada: 1")));
        assertEquals("SOLICITUD_INVALIDA", assertThrows(Fallo.class, () -> c.enviar(destino(), "GET", "/x\r\nHost: otro", Map.of(), null)).codigo());
        assertEquals("SOLICITUD_INVALIDA", assertThrows(Fallo.class, () -> c.enviar(destino(), "DELETE", "/x", Map.of(), null)).codigo());
    }

    @Test
    void certificadoVencidoYPuertoCerradoDanCodigosDeDiagnosticoSinDatos() throws Exception {
        // Como Wazuh: certificado de nodo firmado por una CA propia y el cliente confia SOLO en la CA (root-ca.pem en el truststore).
        sim = new SimuladorWazuh(dir, SimuladorWazuh.HOST, null, true);
        sim.ruta("/x", (ex, c) -> SimuladorWazuh.json(ex, 200, "{}"));
        assertEquals(200, sim.cliente().enviar(destino(), "GET", "/x", Map.of(), null).estado(), "hoja valida firmada por la CA de confianza");
        sim.close();
        sim = new SimuladorWazuh(dir, SimuladorWazuh.HOST, "-10d", true); // hoja emitida hace 10 dias con 2 de validez: vencida
        sim.ruta("/x", (ex, c) -> SimuladorWazuh.json(ex, 200, "{}"));
        assertEquals("TLS_CERTIFICADO_VENCIDO", fallo(sim.cliente(), Map.of()));
        int libre;
        try (java.net.ServerSocket s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            libre = s.getLocalPort();
        }
        var cerrado = new ClienteHttpsFijado(javax.net.ssl.SSLContext.getDefault().getSocketFactory(), 1024, 2_000, 2_000, 5_000,
                a -> new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), libre));
        assertEquals("CONEXION_RECHAZADA", fallo(cerrado, Map.of()), "Indexer escuchando solo en loopback del servidor: puerto cerrado");
    }
}
