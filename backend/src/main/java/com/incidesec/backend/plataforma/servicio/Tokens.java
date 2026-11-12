package com.incidesec.backend.plataforma.servicio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** Tokens opacos de 256 bits (base64url sin relleno, 43 caracteres). En la base solo se guarda su SHA-256. */
final class Tokens {

    static final Pattern FORMATO = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    private static final SecureRandom RNG = new SecureRandom();

    private Tokens() {
    }

    static String nuevo() {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
