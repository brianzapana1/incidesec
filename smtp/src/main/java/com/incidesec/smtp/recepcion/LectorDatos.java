package com.incidesec.smtp.recepcion;

import com.incidesec.smtp.protocolo.LectorLineas;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Lee el contenido de DATA hasta la única terminación válida, CR LF . CR LF (RFC 5321 §4.1.1.4),
 * quita el dot-stuffing (§4.5.2) y aplica el tamaño máximo. Ante cualquier defecto sigue leyendo
 * hasta la terminación, sin guardar más, para que la sesión quede sincronizada con el cliente.
 */
public final class LectorDatos {

    public enum Defecto { NINGUNO, TAMANO_EXCEDIDO, FIN_DE_LINEA_INVALIDO, LINEA_DEMASIADO_LARGA }

    /**
     * @param contenido mensaje sin dot-stuffing; {@code null} si hubo defecto
     * @param octetos   tamaño contado (sin dot-stuffing, con CR LF); en las líneas largas cuenta solo lo leído
     * @param sha256    huella hexadecimal del contenido; {@code null} si hubo defecto
     * @param defecto   primer defecto encontrado
     */
    public record Mensaje(byte[] contenido, long octetos, String sha256, Defecto defecto) {
    }

    /** Límite de una línea de texto, CR LF incluido (RFC 5321 §4.5.3.1.6). */
    public static final int MAX_LINEA = 1000;

    private LectorDatos() {
    }

    /**
     * @throws EOFException si la conexión se cierra antes de la terminación
     */
    public static Mensaje leer(LectorLineas lector, int maxOctetos) throws IOException {
        // shortcut: el mensaje queda en memoria (máx. maxOctetos por sesión); F2 debe escribirlo en disco por streaming.
        ByteArrayOutputStream contenido = new ByteArrayOutputStream();
        long octetos = 0;
        Defecto defecto = Defecto.NINGUNO;
        while (true) {
            LectorLineas.Linea linea = lector.leer(MAX_LINEA);
            if (linea == null) {
                throw new EOFException("conexion cerrada durante DATA");
            }
            byte[] b = linea.contenido();
            if (!linea.finInvalido() && !linea.excedida() && b.length == 1 && b[0] == '.') {
                break;
            }
            if (defecto == Defecto.NINGUNO && linea.finInvalido()) {
                defecto = Defecto.FIN_DE_LINEA_INVALIDO;
            } else if (defecto == Defecto.NINGUNO && linea.excedida()) {
                defecto = Defecto.LINEA_DEMASIADO_LARGA;
            }
            int desde = b.length > 0 && b[0] == '.' ? 1 : 0;
            octetos += b.length - desde + 2;
            if (defecto == Defecto.NINGUNO && octetos > maxOctetos) {
                defecto = Defecto.TAMANO_EXCEDIDO;
            }
            if (defecto == Defecto.NINGUNO) {
                contenido.write(b, desde, b.length - desde);
                contenido.write('\r');
                contenido.write('\n');
            }
        }
        if (defecto != Defecto.NINGUNO) {
            return new Mensaje(null, octetos, null, defecto);
        }
        byte[] datos = contenido.toByteArray();
        return new Mensaje(datos, octetos, sha256(datos), defecto);
    }

    static String sha256(byte[] datos) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("el JDK no ofrece SHA-256", e);
        }
    }
}
