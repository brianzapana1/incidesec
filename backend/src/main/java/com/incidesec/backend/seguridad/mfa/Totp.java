package com.incidesec.backend.seguridad.mfa;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** TOTP RFC 6238 (HMAC-SHA1, 6 digitos, paso de 30 s) sobre HOTP RFC 4226. Sin estado: la anti-reutilizacion vive en BD. */
public final class Totp {

    public static final int DIGITOS = 6;
    public static final int PASO_SEGUNDOS = 30;
    public static final int TAM_SECRETO = 20;
    /** Tolerancia de reloj: pasos -1, 0 y +1 respecto al actual. */
    public static final int VENTANA = 1;
    private static final SecureRandom RNG = new SecureRandom();

    private Totp() {
    }

    public static byte[] nuevoSecreto() {
        byte[] s = new byte[TAM_SECRETO];
        RNG.nextBytes(s);
        return s;
    }

    public static long paso(Instant t) {
        return Math.floorDiv(t.getEpochSecond(), PASO_SEGUNDOS);
    }

    public static Instant inicioDelPaso(long paso) {
        return Instant.ofEpochSecond(paso * PASO_SEGUNDOS);
    }

    /** Codigo de {@code digitos} cifras para un contador (paso) dado. */
    public static String generar(byte[] secreto, long paso, int digitos) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secreto, "HmacSHA1"));
            byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(paso).array());
            int o = h[h.length - 1] & 0x0f;
            int bin = ((h[o] & 0x7f) << 24) | ((h[o + 1] & 0xff) << 16) | ((h[o + 2] & 0xff) << 8) | (h[o + 3] & 0xff);
            long mod = 1;
            for (int i = 0; i < digitos; i++) mod *= 10;
            return String.format("%0" + digitos + "d", bin % mod);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String generar(byte[] secreto, long paso) {
        return generar(secreto, paso, DIGITOS);
    }

    /**
     * Paso aceptado para {@code codigo} en la ventana +-1 de {@code ahora}, o -1. Solo cuenta un paso ESTRICTAMENTE mayor que
     * {@code ultimoPasoUsado} (-1 si nunca se uso): un codigo ya aceptado no vale otra vez. Comparacion en tiempo constante y
     * sin salida anticipada (se evaluan siempre los tres pasos).
     */
    public static long verificar(byte[] secreto, String codigo, Instant ahora, long ultimoPasoUsado) {
        byte[] dado = codigo.getBytes(StandardCharsets.UTF_8);
        long actual = paso(ahora), aceptado = -1;
        for (int d = -VENTANA; d <= VENTANA; d++) {
            long p = actual + d;
            boolean igual = MessageDigest.isEqual(generar(secreto, p).getBytes(StandardCharsets.UTF_8), dado);
            if (igual && p > ultimoPasoUsado && p > aceptado) aceptado = p;
        }
        return aceptado;
    }

    public static String uri(String correo, byte[] secreto) {
        String etiqueta = java.net.URLEncoder.encode(correo, StandardCharsets.UTF_8).replace("+", "%20");
        return "otpauth://totp/IncideSec:" + etiqueta + "?secret=" + Base32.codificar(secreto)
                + "&issuer=IncideSec&digits=" + DIGITOS + "&period=" + PASO_SEGUNDOS;
    }
}
