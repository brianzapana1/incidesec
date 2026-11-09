package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

class MfaCriptoTest {

    private static SecretKey clave() {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        return new SecretKeySpec(k, "AES");
    }

    @Test
    void cifradoAesGcmIdaYVueltaConNonceDistintoPorCifrado() {
        SecretKey k = clave();
        byte[] secreto = Totp.nuevoSecreto();
        UUID f = UUID.randomUUID(), u = UUID.randomUUID();
        byte[] c1 = MfaCripto.cifrar(k, secreto, f, u), c2 = MfaCripto.cifrar(k, secreto, f, u);
        assertEquals(12 + 20 + 16, c1.length, "nonce(12) + cifrado(20) + tag(16)");
        assertNotEquals(java.util.Arrays.toString(c1), java.util.Arrays.toString(c2), "nonce aleatorio por cifrado");
        assertArrayEquals(secreto, MfaCripto.descifrar(k, c1, f, u));
        assertArrayEquals(secreto, MfaCripto.descifrar(k, c2, f, u));
    }

    @Test
    void manipulacionAadDistintoOClaveAjenaFallan() {
        SecretKey k = clave();
        UUID f = UUID.randomUUID(), u = UUID.randomUUID();
        byte[] c = MfaCripto.cifrar(k, Totp.nuevoSecreto(), f, u);
        byte[] manipulado = c.clone();
        manipulado[20] ^= 1;
        assertThrows(IllegalStateException.class, () -> MfaCripto.descifrar(k, manipulado, f, u));
        assertThrows(IllegalStateException.class, () -> MfaCripto.descifrar(k, c, UUID.randomUUID(), u), "otro factor");
        assertThrows(IllegalStateException.class, () -> MfaCripto.descifrar(k, c, f, UUID.randomUUID()), "otro usuario");
        assertThrows(IllegalStateException.class, () -> MfaCripto.descifrar(clave(), c, f, u), "otra clave");
        assertThrows(IllegalStateException.class, () -> MfaCripto.descifrar(k, new byte[5], f, u));
    }

    @Test
    void codigosDeRecuperacionSonDiezUnicosConFormatoYNormalizacion() {
        List<String> codigos = MfaCripto.generarCodigosRecuperacion();
        assertEquals(10, codigos.size());
        assertEquals(10, new HashSet<>(codigos).size());
        for (String c : codigos) {
            assertTrue(c.matches("[A-Z2-7]{5}-[A-Z2-7]{5}"), c);
            assertEquals(c.replace("-", ""), MfaCripto.normalizarRecuperacion(c.toLowerCase()));
            assertEquals(c.replace("-", ""), MfaCripto.normalizarRecuperacion(c.replace("-", " ")));
        }
    }

    @Test
    void codigoDeCorreoDeSeisDigitos() {
        for (int i = 0; i < 200; i++) assertTrue(MfaCripto.codigoCorreo().matches("\\d{6}"));
        assertTrue(MfaCripto.esCodigoNumerico("012345"));
        assertFalse(MfaCripto.esCodigoNumerico("12345"));
        assertFalse(MfaCripto.esCodigoNumerico("ABCDE-FGHIJ"));
    }
}
