package com.incidesec.smtp.recepcion;

import com.incidesec.smtp.protocolo.LectorLineas;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Lee el contenido de DATA hasta la única terminación válida, CR LF . CR LF (RFC 5321 §4.1.1.4),
 * quita el dot-stuffing (§4.5.2) y aplica el tamaño máximo. Ante cualquier defecto sigue leyendo
 * hasta la terminación, sin guardar más, para que la sesión quede sincronizada con el cliente.
 * Desde F2 escribe el contenido en un destino por streaming y calcula la SHA-256 a la vez.
 */
public final class LectorDatos {

    /**
     * <ul>
     *   <li>{@code OCTETO_8_BITS}: octeto ≥ 0x80. No se anuncia 8BITMIME (RFC 6152), así que un cliente conforme solo
     *       envía 7 bits (RFC 5321 §2.4); lo contrario se rechaza en vez de aceptarse a ciegas.</li>
     *   <li>{@code OCTETO_NUL} (F2): el octeto 0x00 no está permitido en un mensaje (RFC 5322 §3.5 y §4.1); se rechaza
     *       antes de que exista aceptación durable, porque muchos programas cortan las cadenas en NUL.</li>
     *   <li>{@code FALLO_DESTINO} (F2): el destino falló al escribir (por ejemplo, disco lleno); no es culpa del cliente.</li>
     * </ul>
     */
    public enum Defecto { NINGUNO, TAMANO_EXCEDIDO, FIN_DE_LINEA_INVALIDO, LINEA_DEMASIADO_LARGA, OCTETO_8_BITS, OCTETO_NUL,
        FALLO_DESTINO }

    /**
     * @param contenido mensaje sin dot-stuffing si se leyó en memoria con {@link #leer(LectorLineas, int)};
     *                  {@code null} si hubo defecto o si se escribió en un destino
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

    /** Lee en memoria (pruebas y herramientas): equivale a {@link #leer(LectorLineas, int, OutputStream)} con un búfer. */
    public static Mensaje leer(LectorLineas lector, int maxOctetos) throws IOException {
        ByteArrayOutputStream contenido = new ByteArrayOutputStream();
        Mensaje m = leer(lector, maxOctetos, contenido);
        return m.defecto() == Defecto.NINGUNO ? new Mensaje(contenido.toByteArray(), m.octetos(), m.sha256(), m.defecto()) : m;
    }

    /**
     * Lee DATA y escribe el contenido válido en {@code destino} a medida que llega. Tras el primer defecto deja de
     * escribir; el destino puede contener una parte del mensaje, que quien lo abrió debe descartar.
     *
     * @throws EOFException si la conexión se cierra antes de la terminación
     */
    public static Mensaje leer(LectorLineas lector, int maxOctetos, OutputStream destino) throws IOException {
        MessageDigest huella = digest();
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
            } else if (defecto == Defecto.NINGUNO) {
                defecto = octetoInvalido(b);
            }
            int desde = b.length > 0 && b[0] == '.' ? 1 : 0;
            octetos += b.length - desde + 2;
            if (defecto == Defecto.NINGUNO && octetos > maxOctetos) {
                defecto = Defecto.TAMANO_EXCEDIDO;
            }
            if (defecto == Defecto.NINGUNO) {
                huella.update(b, desde, b.length - desde);
                huella.update(CRLF);
                try {
                    destino.write(b, desde, b.length - desde);
                    destino.write(CRLF);
                } catch (IOException e) {
                    defecto = Defecto.FALLO_DESTINO; // se sigue leyendo hasta el punto final
                }
            }
        }
        if (defecto != Defecto.NINGUNO) {
            return new Mensaje(null, octetos, null, defecto);
        }
        return new Mensaje(null, octetos, HexFormat.of().formatHex(huella.digest()), defecto);
    }

    private static final byte[] CRLF = {'\r', '\n'};

    /** Primer octeto no admitido de la línea: 0x00 o ≥ 0x80 (byte con signo negativo). */
    private static Defecto octetoInvalido(byte[] linea) {
        for (byte b : linea) {
            if (b < 0) {
                return Defecto.OCTETO_8_BITS;
            }
            if (b == 0) {
                return Defecto.OCTETO_NUL;
            }
        }
        return Defecto.NINGUNO;
    }

    static String sha256(byte[] datos) {
        return HexFormat.of().formatHex(digest().digest(datos));
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("el JDK no ofrece SHA-256", e);
        }
    }
}
