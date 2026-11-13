package com.incidesec.backend.integraciones.servicio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

import com.incidesec.backend.integraciones.servicio.DestinoSaliente.Validado;

/**
 * Cliente HTTPS minimo para PETICIONES SALIENTES a un destino ya validado por {@link DestinoSaliente}. Conecta a la DIRECCION FIJADA
 * en la validacion (no vuelve a resolver el nombre: sin DNS rebinding) y verifica el certificado contra el NOMBRE original (SNI +
 * identificacion de endpoint HTTPS del JDK, nunca trust-all). No sigue redirecciones, limita cabeceras, cuerpo y tiempo total, y solo
 * habla TLS 1.2/1.3. HTTP/1.1 con Connection: close (cuerpo por Content-Length, chunked o fin de conexion).
 * Los codigos de {@link Fallo} son para auditoria; hacia el usuario se devuelve un error generico.
 */
public final class ClienteHttpsFijado {

    public record Respuesta(int estado, byte[] cuerpo) {
        public String texto() {
            return new String(cuerpo, StandardCharsets.UTF_8);
        }
    }

    public static final class Fallo extends RuntimeException {
        private final String codigo;

        public Fallo(String codigo) {
            super(codigo, null, false, false);
            this.codigo = codigo;
        }

        public String codigo() {
            return codigo;
        }
    }

    static final int MAX_CABECERAS = 16 * 1024;

    private final SSLSocketFactory tls;
    private final int maxCuerpo;
    private final int msConexion;
    private final int msLectura;
    private final long msTotal;
    /** Identidad en produccion. Las pruebas lo usan para llevar la direccion fijada a un simulador en loopback. */
    private final UnaryOperator<InetSocketAddress> direccionReal;

    public ClienteHttpsFijado(SSLSocketFactory tls, int maxCuerpo, int msConexion, int msLectura, long msTotal) {
        this(tls, maxCuerpo, msConexion, msLectura, msTotal, UnaryOperator.identity());
    }

    ClienteHttpsFijado(SSLSocketFactory tls, int maxCuerpo, int msConexion, int msLectura, long msTotal, UnaryOperator<InetSocketAddress> direccionReal) {
        this.tls = tls;
        this.maxCuerpo = maxCuerpo;
        this.msConexion = msConexion;
        this.msLectura = msLectura;
        this.msTotal = msTotal;
        this.direccionReal = direccionReal;
    }

    public Respuesta enviar(Validado destino, String metodo, String ruta, Map<String, String> cabeceras, byte[] cuerpo) {
        String host = destino.uri().getHost();
        if (host.startsWith("[")) host = host.substring(1, host.length() - 1);
        if (!ruta.startsWith("/") || prohibido(ruta) || !metodo.matches("GET|POST")) throw new Fallo("SOLICITUD_INVALIDA");
        long limite = System.currentTimeMillis() + msTotal;
        Socket base = new Socket();
        // Vigia del plazo TOTAL: cierra el socket aunque el servidor gotee bytes durante el handshake o entre lecturas.
        java.util.concurrent.ScheduledFuture<?> vigia = VIGIA.schedule(() -> cerrar(base), msTotal, java.util.concurrent.TimeUnit.MILLISECONDS);
        try (base) {
            base.connect(direccionReal.apply(new InetSocketAddress(destino.direccion(), destino.puerto())), msConexion);
            base.setSoTimeout(msLectura);
            try (SSLSocket s = (SSLSocket) tls.createSocket(base, host, destino.puerto(), true)) {
                SSLParameters p = s.getSSLParameters();
                p.setEndpointIdentificationAlgorithm("HTTPS"); // nombre del certificado = host original, no la IP fijada
                if (!host.matches("[0-9.]+|.*:.*")) p.setServerNames(List.of(new SNIHostName(host)));
                p.setProtocols(new String[] {"TLSv1.3", "TLSv1.2"});
                s.setSSLParameters(p);
                s.startHandshake();
                escribir(s.getOutputStream(), metodo, ruta, host, destino.puerto(), cabeceras, cuerpo == null ? new byte[0] : cuerpo);
                return leer(s.getInputStream(), limite);
            }
        } catch (Fallo f) {
            throw f;
        } catch (IOException e) {
            if (e instanceof java.net.SocketTimeoutException || System.currentTimeMillis() >= limite) throw new Fallo("TIEMPO_AGOTADO");
            throw new Fallo(codigo(e));
        } finally {
            vigia.cancel(false);
        }
    }

    /**
     * Codigo fijo de diagnostico para auditoria (B12): nunca la URL, la IP ni el texto de la excepcion. Distingue lo que el operador
     * corrige de forma distinta: CA no confiable, nombre del certificado, certificado vencido, puerto cerrado o sin ruta.
     */
    static String codigo(IOException e) {
        if (e instanceof java.net.ConnectException) return "CONEXION_RECHAZADA";
        if (e instanceof java.net.NoRouteToHostException) return "SIN_RUTA";
        if (!(e instanceof SSLException)) return "SIN_CONEXION";
        for (Throwable t = e; t != null; t = t.getCause()) { // primero: el JDK envuelve el vencimiento en CertPathValidatorException
            if (t instanceof java.security.cert.CertificateExpiredException || t instanceof java.security.cert.CertificateNotYetValidException) {
                return "TLS_CERTIFICADO_VENCIDO";
            }
        }
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof java.security.cert.CertPathBuilderException || t instanceof java.security.cert.CertPathValidatorException) return "TLS_CA_NO_CONFIABLE";
            // sun.security.util.HostnameChecker lanza CertificateException("No subject alternative ... matching ...")
            if (t instanceof java.security.cert.CertificateException && t.getMessage() != null && t.getMessage().contains("No subject alternative")) {
                return "TLS_NOMBRE_NO_COINCIDE";
            }
            if (t instanceof java.security.cert.CertificateException && t.getMessage() != null && t.getMessage().startsWith("No name matching")) {
                return "TLS_NOMBRE_NO_COINCIDE";
            }
        }
        return "TLS_NO_VERIFICADO";
    }

    private static final java.util.concurrent.ScheduledExecutorService VIGIA = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "incidesec-vigia-saliente");
        t.setDaemon(true);
        return t;
    });

    private static void cerrar(Socket s) {
        try {
            s.close();
        } catch (IOException e) {
            // ya cerrado
        }
    }

    private static boolean prohibido(String v) {
        return v.chars().anyMatch(c -> c < 0x20 || c == 0x7f);
    }

    private static void escribir(OutputStream o, String metodo, String ruta, String host, int puerto, Map<String, String> cabeceras, byte[] cuerpo)
            throws IOException {
        StringBuilder sb = new StringBuilder(metodo).append(' ').append(ruta).append(" HTTP/1.1\r\n");
        sb.append("Host: ").append(host.contains(":") ? "[" + host + "]" : host).append(puerto == 443 ? "" : ":" + puerto).append("\r\n");
        sb.append("Connection: close\r\nAccept: application/json\r\nUser-Agent: IncideSec-colector\r\n");
        for (var c : cabeceras.entrySet()) {
            if (!c.getKey().matches("[A-Za-z0-9-]{1,64}") || prohibido(c.getValue())) throw new Fallo("SOLICITUD_INVALIDA"); // sin inyeccion de cabeceras
            sb.append(c.getKey()).append(": ").append(c.getValue()).append("\r\n");
        }
        if (cuerpo.length > 0) sb.append("Content-Type: application/json\r\n");
        sb.append("Content-Length: ").append(cuerpo.length).append("\r\n\r\n");
        o.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        o.write(cuerpo);
        o.flush();
    }

    private Respuesta leer(InputStream in, long limite) throws IOException {
        String estado = linea(in, limite);
        String[] partes = estado.split(" ", 3);
        if (partes.length < 2 || !partes[0].startsWith("HTTP/1.") || !partes[1].matches("\\d{3}")) throw new Fallo("RESPUESTA_INVALIDA");
        int codigo = Integer.parseInt(partes[1]);
        long largo = -1;
        boolean chunked = false;
        int total = estado.length();
        for (String h = linea(in, limite); !h.isEmpty(); h = linea(in, limite)) {
            total += h.length();
            if (total > MAX_CABECERAS) throw new Fallo("RESPUESTA_DEMASIADO_GRANDE");
            int i = h.indexOf(':');
            if (i <= 0) continue;
            String nombre = h.substring(0, i).trim().toLowerCase(Locale.ROOT);
            String valor = h.substring(i + 1).trim();
            if (nombre.equals("content-length")) {
                try {
                    largo = Long.parseLong(valor);
                } catch (NumberFormatException e) {
                    throw new Fallo("RESPUESTA_INVALIDA");
                }
            }
            if (nombre.equals("transfer-encoding") && valor.toLowerCase(Locale.ROOT).contains("chunked")) chunked = true;
        }
        if (codigo >= 300 && codigo < 400) throw new Fallo("REDIRECCION_NO_PERMITIDA"); // una redireccion seria un destino sin validar
        if (largo > maxCuerpo) throw new Fallo("RESPUESTA_DEMASIADO_GRANDE");
        ByteArrayOutputStream cuerpo = new ByteArrayOutputStream();
        if (chunked) {
            for (long n = trozo(linea(in, limite)); n > 0; n = trozo(linea(in, limite))) {
                copiar(in, cuerpo, n, limite);
                linea(in, limite);
            }
        } else if (largo >= 0) {
            copiar(in, cuerpo, largo, limite);
        } else {
            copiar(in, cuerpo, Long.MAX_VALUE, limite);
        }
        return new Respuesta(codigo, cuerpo.toByteArray());
    }

    private static long trozo(String l) {
        try {
            int i = l.indexOf(';');
            long n = Long.parseLong((i < 0 ? l : l.substring(0, i)).trim(), 16);
            if (n < 0) throw new Fallo("RESPUESTA_INVALIDA");
            return n;
        } catch (NumberFormatException e) {
            throw new Fallo("RESPUESTA_INVALIDA");
        }
    }

    private void copiar(InputStream in, ByteArrayOutputStream out, long n, long limite) throws IOException {
        byte[] b = new byte[8192];
        while (n > 0) {
            if (System.currentTimeMillis() > limite) throw new Fallo("TIEMPO_AGOTADO"); // servidor que gotea bytes bajo el plazo de lectura
            int r = in.read(b, 0, (int) Math.min(b.length, n));
            if (r < 0) {
                if (n == Long.MAX_VALUE) return;
                throw new Fallo("RESPUESTA_INVALIDA");
            }
            if (out.size() + r > maxCuerpo) throw new Fallo("RESPUESTA_DEMASIADO_GRANDE");
            out.write(b, 0, r);
            if (n != Long.MAX_VALUE) n -= r;
        }
    }

    private static String linea(InputStream in, long limite) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int c = in.read(); c != '\n'; c = in.read()) {
            if (c < 0) throw new Fallo("RESPUESTA_INVALIDA");
            if (sb.length() > MAX_CABECERAS) throw new Fallo("RESPUESTA_DEMASIADO_GRANDE");
            if (System.currentTimeMillis() > limite) throw new Fallo("TIEMPO_AGOTADO");
            if (c != '\r') sb.append((char) c);
        }
        return sb.toString();
    }
}
