package com.incidesec.backend.seguridad.mfa;

/** Base32 RFC 4648 (alfabeto A-Z2-7) sin relleno: formato que esperan las aplicaciones autenticadoras. */
public final class Base32 {

    private static final String ALFABETO = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private Base32() {
    }

    public static String codificar(byte[] datos) {
        StringBuilder sb = new StringBuilder((datos.length * 8 + 4) / 5);
        int buffer = 0, bits = 0;
        for (byte b : datos) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                sb.append(ALFABETO.charAt((buffer >> (bits - 5)) & 31));
                bits -= 5;
            }
            buffer &= (1 << bits) - 1;
        }
        if (bits > 0) sb.append(ALFABETO.charAt((buffer << (5 - bits)) & 31));
        return sb.toString();
    }

    public static byte[] decodificar(String texto) {
        String t = texto.trim().replace("=", "").toUpperCase(java.util.Locale.ROOT);
        byte[] salida = new byte[t.length() * 5 / 8];
        int buffer = 0, bits = 0, n = 0;
        for (char c : t.toCharArray()) {
            int v = ALFABETO.indexOf(c);
            if (v < 0) throw new IllegalArgumentException("Base32 no valido");
            buffer = (buffer << 5) | v;
            bits += 5;
            if (bits >= 8) {
                salida[n++] = (byte) ((buffer >> (bits - 8)) & 0xff);
                bits -= 8;
                buffer &= (1 << bits) - 1;
            }
        }
        return salida;
    }
}
