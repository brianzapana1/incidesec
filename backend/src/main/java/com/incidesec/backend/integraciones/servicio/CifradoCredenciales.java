package com.incidesec.backend.integraciones.servicio;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Cifrado de credenciales SALIENTES (V7, D-SEC-V7): AES-256-GCM de la JCA, sin criptografia propia.
 * - Nonce de 96 bits aleatorio (SecureRandom) por cada cifrado; formato almacenado: nonce(12) || cifrado || etiqueta(16).
 *   shortcut: nonce aleatorio, seguro hasta ~2^32 cifrados con una misma clave (NIST SP 800-38D); con ese volumen, rotar la clave.
 * - Datos asociados (AAD) = organizacion|fuente|proposito|instancia de destino|version de clave: copiar el cifrado a otra fila, otra
 *   organizacion, otro proposito o cambiar el destino de la fuente lo vuelve indescifrable (la credencial nunca se envia a otro servidor).
 * - Clave maestra FUERA de la base y del repositorio: variable INCIDESEC_CREDENCIALES_CLAVE o archivo INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO
 *   (Linux: systemd credentials o Docker secrets; laboratorio Windows: el lanzador la guarda con DPAPI). 32 bytes en base64.
 * - Version = "v1:" + 12 hex de SHA-256 de la clave (no reversible). Claves anteriores (solo para descifrar) en
 *   INCIDESEC_CREDENCIALES_CLAVES_ANTERIORES: permiten rotar la clave maestra re-cifrando.
 * Los errores nunca incluyen el secreto ni la clave.
 */
public final class CifradoCredenciales {

    public record Cifrado(byte[] datos, String version) {
        @Override
        public String toString() {
            return "Cifrado[" + version + "]";
        }
    }

    /** El cifrado no se pudo verificar (alterado, otra clave, otro destino u otra fila). Nunca revela cual. */
    public static final class Ilegible extends RuntimeException {
        Ilegible() {
            super("CREDENCIAL_ILEGIBLE");
        }
    }

    private static final int NONCE = 12;
    private static final int ETIQUETA_BITS = 128;
    private static final SecureRandom RNG = new SecureRandom();

    private final String versionActual;
    private final Map<String, SecretKey> claves = new LinkedHashMap<>();

    /** actual: base64 de 32 bytes (null o vacio = cifrado no disponible). anteriores: base64 separadas por coma (opcional). */
    public CifradoCredenciales(String actual, String anteriores) {
        if (actual == null || actual.isBlank()) {
            versionActual = null;
            return;
        }
        SecretKey k = clave(actual);
        versionActual = version(k);
        claves.put(versionActual, k);
        if (anteriores != null) {
            for (String a : anteriores.split(",")) {
                if (a.isBlank()) continue;
                SecretKey p = clave(a);
                claves.putIfAbsent(version(p), p);
            }
        }
    }

    private static SecretKey clave(String base64) {
        byte[] b;
        try {
            b = Base64.getDecoder().decode(base64.strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Clave de credenciales salientes: no es base64 valido");
        }
        if (b.length != 32) throw new IllegalStateException("Clave de credenciales salientes: debe tener 32 bytes (AES-256)");
        return new SecretKeySpec(b, "AES");
    }

    static String version(SecretKey k) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(k.getEncoded());
            return "v1:" + HexFormat.of().formatHex(h, 0, 6);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean disponible() {
        return versionActual != null;
    }

    public String versionActual() {
        return versionActual;
    }

    static byte[] aad(UUID org, UUID fuente, String proposito, String instancia, String version) {
        return (org + "|" + fuente + "|" + proposito + "|" + instancia + "|" + version).getBytes(StandardCharsets.UTF_8);
    }

    public Cifrado cifrar(UUID org, UUID fuente, String proposito, String instancia, byte[] secreto) {
        if (!disponible()) throw new IllegalStateException("Cifrado de credenciales no disponible");
        try {
            byte[] nonce = new byte[NONCE];
            RNG.nextBytes(nonce);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, claves.get(versionActual), new GCMParameterSpec(ETIQUETA_BITS, nonce));
            c.updateAAD(aad(org, fuente, proposito, instancia, versionActual));
            byte[] ct = c.doFinal(secreto);
            return new Cifrado(ByteBuffer.allocate(NONCE + ct.length).put(nonce).put(ct).array(), versionActual);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo cifrar la credencial");
        }
    }

    public byte[] descifrar(UUID org, UUID fuente, String proposito, String instancia, byte[] datos, String version) {
        SecretKey k = version == null ? null : claves.get(version);
        if (k == null || datos == null || datos.length < NONCE + ETIQUETA_BITS / 8) throw new Ilegible();
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(ETIQUETA_BITS, datos, 0, NONCE));
            c.updateAAD(aad(org, fuente, proposito, instancia, version));
            return c.doFinal(datos, NONCE, datos.length - NONCE);
        } catch (GeneralSecurityException e) {
            throw new Ilegible();
        }
    }
}
