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

    private final Configuracion config;
    private final Aceptacion aceptacion;
    private final PoliticaDestinatarios politica;
    private final Semaphore cupos;
    private final Set<Socket> activos = ConcurrentHashMap.newKeySet();
    private final ExecutorService hilos = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicLong contador = new AtomicLong();
    private ServerSocket escucha;

    public ServidorSmtp(Configuracion config, Aceptacion aceptacion) {
        this.config = config;
        this.aceptacion = aceptacion;
        this.politica = new PoliticaDestinatarios(config.destinatarios());
        this.cupos = new Semaphore(config.maxConexiones());
    }

    /** Abre el puerto en 127.0.0.1 y arranca el hilo que acepta conexiones. */
    public synchronized void iniciar() throws IOException {
        if (escucha != null) {
            throw new IllegalStateException("el servidor ya se inicio");
        }
        escucha = new ServerSocket(config.puerto(), 50, loopback());
        Thread.ofPlatform().name("smtp-aceptador").start(this::aceptarConexiones);
        LOG.info("escuchando en " + escucha.getLocalSocketAddress());
    }

    /** Puerto real (útil cuando se configuró 0, puerto efímero). */
    public int puerto() {
        return escucha.getLocalPort();
    }

    /** Dirección en la que escucha; siempre 127.0.0.1. */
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
                }
                continue;
            }
            if (!cupos.tryAcquire()) {
                rechazar(socket);
                continue;
            }
            String id = "c" + contador.incrementAndGet();
            activos.add(socket);
            try {
                hilos.execute(() -> atender(socket, id));
            } catch (RejectedExecutionException e) {
                activos.remove(socket);
                cupos.release();
                cerrarSilencioso(socket);
            }
        }
    }

    private void atender(Socket socket, String id) {
        LOG.info(id + " conexion abierta desde " + socket.getRemoteSocketAddress());
        try (socket) {
            new SesionSmtp(socket, config, politica, aceptacion, id).atender();
        } catch (IOException e) {
            LOG.fine(id + " error al cerrar el socket: " + e.getClass().getSimpleName());
        } finally {
            activos.remove(socket);
            cupos.release();
            LOG.info(id + " conexion cerrada");
        }
    }

    private static void rechazar(Socket socket) {
        LOG.warning("conexion rechazada: limite de conexiones alcanzado");
        try (socket) {
            socket.getOutputStream().write(DEMASIADAS_CONEXIONES);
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
