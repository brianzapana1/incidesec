package com.incidesec.smtp.protocolo;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;

/**
 * Divide el flujo TCP en líneas SMTP. Solo la secuencia CR LF termina una línea (RFC 5321 §2.3.8).
 * Un CR o un LF sueltos NO terminan la línea: se conservan en el contenido y se marcan con
 * {@code finInvalido}, para que la sesión rechace la línea o el mensaje (control contra el SMTP smuggling).
 */
public final class LectorLineas {

    /**
     * @param contenido   octetos de la línea sin el CR LF final (como máximo el límite menos 2)
     * @param excedida    la línea superó el límite; el resto se descartó hasta el CR LF
     * @param finInvalido la línea contenía un CR o un LF suelto
     */
    public record Linea(byte[] contenido, boolean excedida, boolean finInvalido) {
    }

    private final InputStream entrada;
    private final long limiteNanos;
    private final byte[] buffer = new byte[8192];
    private int pos;
    private int fin;

    /**
     * @param entrada     flujo del socket (su tiempo de espera de lectura lo fija la sesión)
     * @param limiteNanos instante {@link System#nanoTime()} a partir del cual no se lee más
     */
    public LectorLineas(InputStream entrada, long limiteNanos) {
        this.entrada = entrada;
        this.limiteNanos = limiteNanos;
    }

    /**
     * Lee una línea.
     *
     * @param maxOctetos límite de la línea, CR LF incluido (512 para comandos, 1000 para DATA)
     * @return la línea, o {@code null} si la conexión se cerró limpiamente antes de empezarla
     * @throws EOFException           si la conexión se cierra a mitad de línea
     * @throws SocketTimeoutException si vence el tiempo de lectura o la duración máxima de la sesión
     */
    public Linea leer(int maxOctetos) throws IOException {
        int maxContenido = maxOctetos - 2;
        ByteArrayOutputStream contenido = new ByteArrayOutputStream(Math.min(maxContenido, 1024));
        boolean excedida = false;
        boolean finInvalido = false;
        boolean vacia = true;
        while (true) {
            int b = siguiente();
            if (b < 0) {
                if (vacia) {
                    return null;
                }
                throw new EOFException("conexion cerrada a mitad de linea");
            }
            vacia = false;
            if (b == '\r') {
                int s = espiar();
                if (s == '\n') {
                    pos++;
                    return new Linea(contenido.toByteArray(), excedida, finInvalido);
                }
                if (s < 0) {
                    throw new EOFException("conexion cerrada a mitad de linea");
                }
                finInvalido = true;
            } else if (b == '\n') {
                finInvalido = true;
            }
            if (contenido.size() < maxContenido) {
                contenido.write(b);
            } else {
                excedida = true;
            }
        }
    }

    private int siguiente() throws IOException {
        if (pos == fin && !llenar()) {
            return -1;
        }
        return buffer[pos++] & 0xFF;
    }

    private int espiar() throws IOException {
        if (pos == fin && !llenar()) {
            return -1;
        }
        return buffer[pos] & 0xFF;
    }

    private boolean llenar() throws IOException {
        if (System.nanoTime() - limiteNanos > 0) {
            throw new SocketTimeoutException("duracion maxima de sesion superada");
        }
        int n = entrada.read(buffer, 0, buffer.length);
        if (n <= 0) {
            return false;
        }
        pos = 0;
        fin = n;
        return true;
    }
}
