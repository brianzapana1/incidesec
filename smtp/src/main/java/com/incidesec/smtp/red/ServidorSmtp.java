package com.incidesec.smtp.red;

import com.incidesec.smtp.arranque.Configuracion;
import com.incidesec.smtp.destinatarios.PoliticaDestinatarios;
import com.incidesec.smtp.recepcion.Aceptacion;
import com.incidesec.smtp.sesion.SesionSmtp;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * Escucha TCP en 127.0.0.1, aplica el límite global de conexiones y entrega cada conexión aceptada
 * a una {@link SesionSmtp} en un hilo virtual propio.
 */
public final class ServidorSmtp implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ServidorSmtp.class.getName());
    private static final byte[] DEMASIADAS_CONEXIONES =
            "421 4.7.0 Too many connections, try again later\r\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] DEMASIADAS_POR_IP =
            "421 4.7.0 Too many connections from your address, try again later\r\n".getBytes(StandardCharsets.US_ASCII);

    private final Configuracion config;
    private final Aceptacion aceptacion;
    private final PoliticaDestinatarios politica;
    private final Semaphore cupos;
    private final Set<Socket> activos = ConcurrentHashMap.newKeySet();
    /**
     * Conexiones abiertas por dirección (F3). Una entrada se elimina al llegar a 0, así que el mapa nunca tiene más
     * entradas que conexiones activas (como mucho {@code maxConexiones}): no crece sin límite.
     */
    private final ConcurrentHashMap<InetAddress, Integer> porIp = new ConcurrentHashMap<>();
    private final ExecutorService hilos = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicLong contador = new AtomicLong();
    private ServerSocket escucha;

    private final javax.net.ssl.SSLSocketFactory tls;
    private final boolean tlsObligatorio;

    public ServidorSmtp(Configuracion config, Aceptacion aceptacion) {
        this(config, aceptacion, null, false);
    }

    /** F7: con STARTTLS ({@code tls} no nulo) y, si {@code tlsObligatorio}, exigiéndolo antes de MAIL. */
    public ServidorSmtp(Configuracion config, Aceptacion aceptacion, javax.net.ssl.SSLSocketFactory tls, boolean tlsObligatorio) {
        this.tls = tls;
        this.tlsObligatorio = tlsObligatorio;
        this.config = config;
        this.aceptacion = aceptacion;
        this.politica = new PoliticaDestinatarios(config.destinatarios());
        this.cupos = new Semaphore(config.maxConexiones());
    }

    /** Abre el puerto en 127.0.0.1 (o en la IP explícita del perfil público F9) y arranca el hilo que acepta conexiones. */
    public synchronized void iniciar() throws IOException {
        if (escucha != null) {
            throw new IllegalStateException("el servidor ya se inicio");
        }
        escucha = new ServerSocket(config.puerto(), 50, config.escucha() == null ? loopback() : config.escucha());
        Thread.ofPlatform().name("smtp-aceptador").start(this::aceptarConexiones);
        LOG.info("escuchando en " + escucha.getLocalSocketAddress());
    }

    /** Puerto real (útil cuando se configuró 0, puerto efímero). */
    public int puerto() {
        return escucha.getLocalPort();
    }

    /** Dirección en la que escucha: 127.0.0.1 salvo el perfil público F9. */
    public InetAddress direccion() {
        return escucha.getInetAddress();
    }

    private void aceptarConexiones() {
        while (!escucha.isClosed()) {
            Socket socket;
            try {
                socket = escucha.accept();
            } catch (IOException e) {
                if (!escucha.isClosed()) {
                    LOG.warning("fallo al aceptar una conexion: " + e.getClass().getSimpleName());
                    pausa(); // NUEVO-09: sin pausa, un fallo persistente (EMFILE) gira en bucle llenando el registro
                }
                continue;
            }
            if (!cupos.tryAcquire()) {
                rechazar(socket, DEMASIADAS_CONEXIONES, "limite de conexiones alcanzado");
                continue;
            }
            InetAddress ip = socket.getInetAddress();
            if (!entrarIp(ip)) {
                cupos.release();
                rechazar(socket, DEMASIADAS_POR_IP, "limite de conexiones por direccion alcanzado");
                continue;
            }
            String id = "c" + contador.incrementAndGet();
            activos.add(socket);
            try {
                hilos.execute(() -> atender(socket, id));
            } catch (RejectedExecutionException e) {
                activos.remove(socket);
                salirIp(ip);
                cupos.release();
                cerrarSilencioso(socket);
            }
        }
    }

    private void atender(Socket socket, String id) {
        // NUEVO-08: el registro no lleva la dirección del cliente (dato personal); queda en el estado de la cola (0600).
        LOG.info(id + " conexion abierta");
        try (socket) {
            new SesionSmtp(socket, config, politica, aceptacion, id, tls, tlsObligatorio).atender();
        } catch (IOException e) {
            LOG.fine(id + " error al cerrar el socket: " + e.getClass().getSimpleName());
        } finally {
            activos.remove(socket);
            salirIp(socket.getInetAddress());
            cupos.release();
            LOG.info(id + " conexion cerrada");
        }
    }

    /** Suma una conexión de {@code ip} si no supera el límite; operación atómica sobre la entrada del mapa. */
    private boolean entrarIp(InetAddress ip) {
        boolean[] admitida = {false};
        porIp.compute(ip, (k, n) -> {
            int actual = n == null ? 0 : n;
            if (actual >= config.maxConexionesPorIp()) {
                return n; // sin cambios (null sigue siendo «sin entrada»)
            }
            admitida[0] = true;
            return actual + 1;
        });
        return admitida[0];
    }

    /** Resta una conexión de {@code ip}; al llegar a 0 la entrada desaparece. */
    private void salirIp(InetAddress ip) {
        porIp.computeIfPresent(ip, (k, n) -> n <= 1 ? null : n - 1);
    }

    /** Conexiones abiertas ahora mismo desde {@code ip} (para pruebas y diagnóstico). */
    public int conexionesDe(InetAddress ip) {
        return porIp.getOrDefault(ip, 0);
    }

    /** Direcciones distintas con alguna conexión abierta: nunca más que {@code maxConexiones}. */
    public int direccionesActivas() {
        return porIp.size();
    }

    private static void pausa() {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void rechazar(Socket socket, byte[] respuesta, String motivo) {
        LOG.warning("conexion rechazada: " + motivo);
        try (socket) {
            socket.getOutputStream().write(respuesta);
        } catch (IOException e) {
            LOG.fine("no se pudo avisar el rechazo: " + e.getClass().getSimpleName());
        }
    }

    /** Deja de aceptar, cierra las conexiones activas y espera a que terminen sus hilos. */
    @Override
    public synchronized void close() {
        if (escucha != null) {
            cerrarSilencioso(escucha);
        }
        activos.forEach(ServidorSmtp::cerrarSilencioso);
        hilos.shutdown();
        try {
            if (!hilos.awaitTermination(5, TimeUnit.SECONDS)) {
                LOG.warning("quedaron sesiones sin terminar tras 5 s");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        LOG.info("servidor detenido");
    }

    private static void cerrarSilencioso(AutoCloseable recurso) {
        try {
            recurso.close();
        } catch (Exception e) {
            LOG.fine("error al cerrar: " + e.getClass().getSimpleName());
        }
    }

    private static InetAddress loopback() {
        try {
            return InetAddress.getByAddress("localhost", new byte[] {127, 0, 0, 1});
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }
}
