package com.incidesec.smtp;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/** Cliente SMTP de bytes crudos para las pruebas: no corrige nada de lo que envía. */
final class ClientePrueba implements AutoCloseable {

    private final Socket socket;
    private final InputStream entrada;
    private final OutputStream salida;

    ClientePrueba(int puerto) throws IOException {
        socket = new Socket("127.0.0.1", puerto);
        socket.setSoTimeout(5000);
        entrada = socket.getInputStream();
        salida = socket.getOutputStream();
    }

    /** Lee una respuesta completa (varias líneas si el cuarto carácter es '-'); las une con '\n'. */
    String respuesta() throws IOException {
        StringBuilder todo = new StringBuilder();
        while (true) {
            String linea = linea();
            if (linea == null) {
                return todo.isEmpty() ? null : todo.toString();
            }
            if (!todo.isEmpty()) {
                todo.append('\n');
            }
            todo.append(linea);
            if (linea.length() < 4 || linea.charAt(3) != '-') {
                return todo.toString();
            }
        }
    }

    /** Envía una línea con CR LF y devuelve la respuesta. */
    String enviar(String linea) throws IOException {
        bruto(linea + "\r\n");
        return respuesta();
    }

    /** Envía los octetos tal cual (ISO-8859-1: un carácter, un octeto). */
    void bruto(String datos) throws IOException {
        salida.write(datos.getBytes(StandardCharsets.ISO_8859_1));
        salida.flush();
    }

    /** {@code true} si ya hay octetos del servidor esperando lectura. */
    boolean hayDatos() throws IOException {
        return entrada.available() > 0;
    }

    /** {@code true} si el servidor cerró la conexión (lectura devuelve fin de flujo o error de conexión). */
    boolean cerradoPorServidor() throws IOException {
        try {
            return entrada.read() < 0;
        } catch (SocketTimeoutException e) {
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    private String linea() throws IOException {
        StringBuilder sb = new StringBuilder();
        int anterior = -1;
        while (true) {
            int b;
            try {
                b = entrada.read();
            } catch (SocketTimeoutException e) {
                throw e;
            } catch (IOException e) {
                b = -1;
            }
            if (b < 0) {
                return sb.isEmpty() ? null : sb.toString();
            }
            if (anterior == '\r' && b == '\n') {
                sb.setLength(sb.length() - 1);
                return sb.toString();
            }
            sb.append((char) b);
            anterior = b;
        }
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
