package com.incidesec.backend.integraciones.servicio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clave de API de un colector (D-C2-01): {@code isc_<identificador>.<secreto>}.
 * Identificador publico: 24 caracteres alfanumericos (localiza la fila, no es secreto). Secreto: 32 bytes de SecureRandom (256 bits)
 * en Base64 URL sin relleno (43 caracteres). En la base solo se guarda SHA-256(secreto) en hexadecimal: con 256 bits de entropia no
 * hace falta una funcion lenta (BCrypt anadiria coste por peticion sin ganancia); decision de diseno que debe defenderse, no revisada
 * por un experto externo. La comparacion usa {@link MessageDigest#isEqual} (tiempo constante).
 */
public final class ClaveApi {

    public static final String PREFIJO = "isc_";
    public static final String CABECERA = "X-Incidesec-Api-Key";
    private static final String ALFABETO = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final int LONGITUD_IDENTIFICADOR = 24;
    private static final Pattern FORMA = Pattern.compile("^isc_([A-Za-z0-9]{16,32})\\.([A-Za-z0-9_-]{43})$");
    private static final SecureRandom ALEATORIO = new SecureRandom();

    /** Una clave recien generada: {@code completa} se muestra una sola vez; en la base solo va {@code huella}. */
    public record Generada(String identificadorPublico, String secreto, String huella) {
        @Override
        public String toString() {
            return "Generada[identificadorPublico=" + identificadorPublico + ", secreto=***]";
        }

        public String completa() {
            return PREFIJO + identificadorPublico + "." + secreto;
        }
    }

    /** Partes de una clave recibida. */
    public record Presentada(String identificadorPublico, String secreto) {
        @Override
        public String toString() {
            return "Presentada[identificadorPublico=" + identificadorPublico + ", secreto=***]";
        }

    }

    private ClaveApi() {
    }

    public static Generada generar() {
        StringBuilder id = new StringBuilder(LONGITUD_IDENTIFICADOR);
        for (int i = 0; i < LONGITUD_IDENTIFICADOR; i++) id.append(ALFABETO.charAt(ALEATORIO.nextInt(ALFABETO.length())));
        byte[] bytes = new byte[32];
        ALEATORIO.nextBytes(bytes);
        String secreto = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new Generada(id.toString(), secreto, huella(secreto));
    }

    /** Devuelve vacio si el texto no tiene exactamente la forma esperada (no se distingue el motivo ante el cliente). */
    public static Optional<Presentada> analizar(String cabecera) {
        if (cabecera == null || cabecera.length() > 128) return Optional.empty();
        Matcher m = FORMA.matcher(cabecera);
        return m.matches() ? Optional.of(new Presentada(m.group(1), m.group(2))) : Optional.empty();
    }

    public static String huella(String secreto) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(secreto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }

    /** Comparacion de huellas en tiempo constante. */
    public static boolean coincide(String huellaEsperada, String secretoPresentado) {
        return MessageDigest.isEqual(huellaEsperada.getBytes(StandardCharsets.US_ASCII), huella(secretoPresentado).getBytes(StandardCharsets.US_ASCII));
    }
}
