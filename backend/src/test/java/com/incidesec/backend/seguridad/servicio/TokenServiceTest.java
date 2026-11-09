package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class TokenServiceTest {

    @Test
    void generaBase64UrlDe32BytesSinPuntosYUnico() {
        Set<String> vistos = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String t = TokenService.generar();
            assertEquals(43, t.length());
            assertFalse(t.contains(".") || t.contains("=") || t.contains("+") || t.contains("/"));
            assertEquals(32, Base64.getUrlDecoder().decode(t).length);
            assertTrue(TokenService.formaValida(t));
            assertTrue(vistos.add(t), "repetido");
        }
    }

    @Test
    void rechazaCualquierValorQueNoSeaUnTokenOpaco() {
        String ok = TokenService.generar();
        assertFalse(TokenService.formaValida(null));
        assertFalse(TokenService.formaValida(""));
        assertFalse(TokenService.formaValida("aaa.bbb.ccc"), "forma de JWT");
        assertFalse(TokenService.formaValida(ok.substring(0, 20) + "." + ok.substring(21)));
        assertFalse(TokenService.formaValida(ok + "A"));
        assertFalse(TokenService.formaValida(ok.substring(0, 42)));
        assertFalse(TokenService.formaValida(ok.substring(0, 42) + "+"));
        assertFalse(TokenService.formaValida(ok.substring(0, 42) + "\n"));
    }

    @Test
    void elHashEsSha256HexDeterministaYNoEsElToken() {
        String t = TokenService.generar();
        String h = TokenService.hash(t);
        assertEquals(64, h.length());
        assertNotEquals(t, h);
        assertEquals(h, TokenService.hash(t));
        assertNotEquals(h, TokenService.hash(TokenService.generar()));
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", TokenService.hash("abc"));
    }
}
