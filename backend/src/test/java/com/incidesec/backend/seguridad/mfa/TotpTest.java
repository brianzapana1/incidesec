package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.Test;

class TotpTest {

    /** Secreto de los vectores de prueba de RFC 6238 (SHA-1): ASCII "12345678901234567890". */
    private static final byte[] RFC = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void vectoresRfc6238Sha1() {
        // RFC 6238 apendice B (8 digitos) -> los 6 ultimos digitos son el codigo de 6.
        assertEquals("94287082", Totp.generar(RFC, Totp.paso(Instant.ofEpochSecond(59)), 8));
        assertEquals("287082", Totp.generar(RFC, Totp.paso(Instant.ofEpochSecond(59))));
        assertEquals("07081804", Totp.generar(RFC, Totp.paso(Instant.ofEpochSecond(1111111109L)), 8));
        assertEquals("14050471", Totp.generar(RFC, Totp.paso(Instant.ofEpochSecond(1111111111L)), 8));
        assertEquals("89005924", Totp.generar(RFC, Totp.paso(Instant.ofEpochSecond(1234567890L)), 8));
        assertEquals("69279037", Totp.generar(RFC, Totp.paso(Instant.ofEpochSecond(2000000000L)), 8));
        assertEquals("65353130", Totp.generar(RFC, Totp.paso(Instant.ofEpochSecond(20000000000L)), 8));
    }

    @Test
    void laVentanaAceptaMasMenosUnPasoYNoMas() {
        Instant ahora = Instant.ofEpochSecond(1_700_000_010L);
        long p = Totp.paso(ahora);
        assertEquals(p, Totp.verificar(RFC, Totp.generar(RFC, p), ahora, -1));
        assertEquals(p - 1, Totp.verificar(RFC, Totp.generar(RFC, p - 1), ahora, -1));
        assertEquals(p + 1, Totp.verificar(RFC, Totp.generar(RFC, p + 1), ahora, -1));
        assertEquals(-1, Totp.verificar(RFC, Totp.generar(RFC, p - 2), ahora, -1));
        assertEquals(-1, Totp.verificar(RFC, Totp.generar(RFC, p + 2), ahora, -1));
        assertEquals(-1, Totp.verificar(RFC, "000000".equals(Totp.generar(RFC, p)) ? "111111" : "000000", ahora, -1));
    }

    @Test
    void unPasoYaUsadoNoSeAceptaDeNuevoSoloUnoEstrictamenteMayor() {
        Instant ahora = Instant.ofEpochSecond(1_700_000_010L);
        long p = Totp.paso(ahora);
        String cp = Totp.generar(RFC, p);
        assertEquals(p, Totp.verificar(RFC, cp, ahora, -1));
        assertEquals(-1, Totp.verificar(RFC, cp, ahora, p), "el mismo paso no puede reutilizarse");
        assertEquals(-1, Totp.verificar(RFC, Totp.generar(RFC, p - 1), ahora, p), "un paso anterior al ultimo usado tampoco");
        assertEquals(p + 1, Totp.verificar(RFC, Totp.generar(RFC, p + 1), ahora, p));
    }

    @Test
    void secretoDe20BytesAleatoriosYUriOtpauth() {
        byte[] a = Totp.nuevoSecreto(), b = Totp.nuevoSecreto();
        assertEquals(20, a.length);
        assertNotEquals(Base32.codificar(a), Base32.codificar(b));
        String uri = Totp.uri("ana@empresa.example", RFC);
        assertEquals("otpauth://totp/IncideSec:ana%40empresa.example?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&issuer=IncideSec&digits=6&period=30", uri);
        assertTrue(Base32.codificar(a).matches("[A-Z2-7]{32}"), "20 bytes = 32 caracteres base32 sin relleno");
    }

    @Test
    void base32IdaYVueltaYVectoresRfc4648() {
        assertEquals("MZXW6YQ", Base32.codificar("foob".getBytes(StandardCharsets.US_ASCII)));
        assertEquals("MZXW6YTB", Base32.codificar("fooba".getBytes(StandardCharsets.US_ASCII)));
        assertEquals("MZXW6YTBOI", Base32.codificar("foobar".getBytes(StandardCharsets.US_ASCII)));
        assertArrayEquals("foobar".getBytes(StandardCharsets.US_ASCII), Base32.decodificar("mzxw6ytboi"));
        assertArrayEquals("foob".getBytes(StandardCharsets.US_ASCII), Base32.decodificar("MZXW6YQ======"));
        byte[] s = Totp.nuevoSecreto();
        assertArrayEquals(s, Base32.decodificar(Base32.codificar(s)));
        assertThrows(IllegalArgumentException.class, () -> Base32.decodificar("AB1!"));
    }
}
