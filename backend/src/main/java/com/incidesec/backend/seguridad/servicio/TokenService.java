package com.incidesec.backend.seguridad.servicio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Token de sesion OPACO: 32 bytes de SecureRandom en base64url sin relleno (43 caracteres, nunca lleva '.'). No contiene datos:
 * solo vale si su SHA-256 existe en sesiones.token_hash. Un JWT antiguo (con puntos) no cumple la forma y se rechaza siempre.
 */
public final class TokenService {

    private static final SecureRandom ALEATORIO = new SecureRandom();
    private static final Pattern FORMA = Pattern.compile("[A-Za-z0-9_-]{43}");

    private TokenService() {
    }

    public static String generar() {
        byte[] b = new byte[32];
        ALEATORIO.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    public static boolean formaValida(String token) {
        return token != null && FORMA.matcher(token).matches();
    }

    /** SHA-256 en hex (64 caracteres): lo unico del token que se guarda en BD. */
    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
