package com.incidesec.backend.seguridad.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.config.SeguridadProperties.Login;

/** B10: valores no positivos fallan al arrancar con un mensaje claro; A1: topes por IP de rociado masivo. */
class SeguridadPropertiesTest {

    @Test
    void topesDeLoginMenoresDeUnoFallan() {
        for (int[] v : new int[][] { { 0, 100, 30 }, { 5, 0, 30 }, { 5, 100, -1 } }) {
            var e = assertThrows(IllegalStateException.class, () -> new Login(v[0], v[1], 15, 10000, v[2], 100));
            assertTrue(e.getMessage().contains("max-intentos"), e.getMessage());
        }
        assertEquals(100, new Login(5, 100, 15, 10000, 30, 100).maxIntentosIp());
    }
}
