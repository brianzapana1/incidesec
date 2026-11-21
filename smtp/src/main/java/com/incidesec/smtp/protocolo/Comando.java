package com.incidesec.smtp.protocolo;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Línea de comando SMTP separada en verbo (en mayúsculas) y argumento (texto tras el primer espacio).
 *
 * @param verbo     verbo en mayúsculas, o cadena vacía si la línea estaba vacía
 * @param argumento resto de la línea, o cadena vacía
 */
public record Comando(String verbo, String argumento) {

    /**
     * @param linea octetos de la línea sin CR LF
     * @return el comando, o {@code null} si la línea contiene octetos fuera del ASCII imprimible (0x20-0x7E)
     */
    public static Comando analizar(byte[] linea) {
        for (byte b : linea) {
            if (b < 0x20 || b > 0x7E) {
                return null;
            }
        }
        String texto = new String(linea, StandardCharsets.US_ASCII);
        int espacio = texto.indexOf(' ');
        String verbo = (espacio < 0 ? texto : texto.substring(0, espacio)).toUpperCase(Locale.ROOT);
        String argumento = espacio < 0 ? "" : texto.substring(espacio + 1);
        return new Comando(verbo, argumento);
    }
}
