package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

/** La version de clave identifica la clave AES sin revelarla: sirve para detectar un cambio de clave entre arranques. */
class MfaCriptoVersionTest {

    private static SecretKeySpec clave() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return new SecretKeySpec(b, "AES");
    }

    @Test
    void esEstablePorClaveDistintaEntreClavesYNoContieneLaClave() {
        SecretKeySpec a = clave();
        assertEquals(MfaCripto.versionDe(a), MfaCripto.versionDe(new SecretKeySpec(a.getEncoded(), "AES")));
        assertNotEquals(MfaCripto.versionDe(a), MfaCripto.versionDe(clave()));
        String v = MfaCripto.versionDe(a);
        assertTrue(v.matches("v1:[0-9a-f]{12}"), v);
        assertFalse(v.contains(java.util.HexFormat.of().formatHex(a.getEncoded()).substring(0, 12)));
    }
}
