package com.incidesec.backend.seguridad.mfa;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import org.springframework.stereotype.Component;

/**
 * Primitivas criptograficas del segundo factor (las claves nunca estan en Git ni en BD):
 *  - AES-256-GCM del secreto TOTP: nonce aleatorio de 12 bytes por cifrado, AAD = factorId:usuarioId, formato nonce || cifrado+tag.
 *  - HMAC-SHA256 con INCIDESEC_MFA_SECRET para codigos de correo y de recuperacion (se eligio HMAC y no BCrypt: los codigos son
 *    aleatorios de alta entropia, la verificacion debe ser barata y un volcado de la tabla no permite probarlos sin la clave).
 */
@Component
public class MfaCripto {

    static final String VERSION_CLAVE = "v1";
    private static final int NONCE = 12;
    private static final int TAG_BITS = 128;
    private static final String ALFABETO = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    static final int CODIGOS_RECUPERACION = 10;
    private static final SecureRandom RNG = new SecureRandom();

    private final MfaDisponibilidad disp;

    /** Version de la clave con la que se cifran los factores NUEVOS: "v1:" + huella corta (no reversible) de la clave AES vigente. */
    private static volatile String versionActual = VERSION_CLAVE;

    public MfaCripto(MfaDisponibilidad disp) {
        this.disp = disp;
        if (disp.claveTotp() != null) versionActual = versionDe(disp.claveTotp());
    }

    static String versionDe(SecretKey clave) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(clave.getEncoded());
            return VERSION_CLAVE + ":" + java.util.HexFormat.of().formatHex(h, 0, 6);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Valor de clave_cifrado_version para factores nuevos; permite detectar despues un cambio de clave entre arranques. */
    public static String versionActual() {
        return versionActual;
    }

    // ---- AES-GCM del secreto TOTP ----

    public byte[] cifrar(byte[] secreto, UUID factorId, UUID usuarioId) {
        return cifrar(disp.claveTotp(), secreto, factorId, usuarioId);
    }

    public byte[] descifrar(byte[] almacenado, UUID factorId, UUID usuarioId) {
        return descifrar(disp.claveTotp(), almacenado, factorId, usuarioId);
    }

    static byte[] cifrar(SecretKey clave, byte[] secreto, UUID factorId, UUID usuarioId) {
        try {
            byte[] nonce = new byte[NONCE];
            RNG.nextBytes(nonce);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, clave, new GCMParameterSpec(TAG_BITS, nonce));
            c.updateAAD(aad(factorId, usuarioId));
            byte[] ct = c.doFinal(secreto);
            byte[] salida = new byte[NONCE + ct.length];
            System.arraycopy(nonce, 0, salida, 0, NONCE);
            System.arraycopy(ct, 0, salida, NONCE, ct.length);
            return salida;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo cifrar el secreto TOTP.", e);
        }
    }

    /** Falla (IllegalStateException) si el dato fue manipulado, si cambia el AAD o si la clave no corresponde. */
    static byte[] descifrar(SecretKey clave, byte[] almacenado, UUID factorId, UUID usuarioId) {
        try {
            if (almacenado == null || almacenado.length <= NONCE) throw new IllegalStateException("Secreto TOTP ilegible.");
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, clave, new GCMParameterSpec(TAG_BITS, almacenado, 0, NONCE));
            c.updateAAD(aad(factorId, usuarioId));
            return c.doFinal(almacenado, NONCE, almacenado.length - NONCE);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Secreto TOTP ilegible.");
        }
    }

    private static byte[] aad(UUID factorId, UUID usuarioId) {
        return (factorId + ":" + usuarioId).getBytes(StandardCharsets.UTF_8);
    }

    // ---- HMAC ----

    /** HMAC del codigo de correo: ligado al desafio, no sirve en otro. */
    public String hashCodigoCorreo(UUID desafioId, String codigo) {
        return hmac("c:" + desafioId + ":" + codigo);
    }

    public String hashRecuperacion(String codigo) {
        return hmac("r:" + normalizarRecuperacion(codigo));
    }

    /** Relleno aleatorio para desafios TOTP (la verificacion usa el factor, no este valor; la columna es NOT NULL). */
    public String relleno() {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        return hmac("x:" + HexFormat.of().formatHex(b));
    }

    private String hmac(String texto) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(disp.claveHmac());
            return HexFormat.of().formatHex(mac.doFinal(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- codigos ----

    public static String codigoCorreo() {
        return String.format("%06d", RNG.nextInt(1_000_000));
    }

    /** 10 codigos de 10 caracteres base32 (50 bits) en 2 grupos: XXXXX-XXXXX. */
    public static List<String> generarCodigosRecuperacion() {
        List<String> lista = new ArrayList<>();
        for (int i = 0; i < CODIGOS_RECUPERACION; i++) {
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < 10; j++) {
                if (j == 5) sb.append('-');
                sb.append(ALFABETO.charAt(RNG.nextInt(32)));
            }
            lista.add(sb.toString());
        }
        return lista;
    }

    public static String normalizarRecuperacion(String codigo) {
        return codigo.replace("-", "").replace(" ", "").toUpperCase(Locale.ROOT);
    }

    public static boolean esCodigoNumerico(String codigo) {
        return codigo.length() == Totp.DIGITOS && codigo.chars().allMatch(ch -> ch >= '0' && ch <= '9');
    }
}
