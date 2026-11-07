package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PoliticaPasswordTest {

    @Test
    void aceptaUnaClaveLargaYDistinta() {
        assertDoesNotThrow(() -> PoliticaPassword.validar("Una-Clave-Larga-1", "a@b.example"));
    }

    @Test
    void rechazaCortaNulaRepetidaObviaYConElCorreo() {
        assertThrows(IllegalArgumentException.class, () -> PoliticaPassword.validar("corta", null));
        assertThrows(IllegalArgumentException.class, () -> PoliticaPassword.validar(null, null));
        assertThrows(IllegalArgumentException.class, () -> PoliticaPassword.validar("aaaaaaaaaaaaaaaa", null));
        assertThrows(IllegalArgumentException.class, () -> PoliticaPassword.validar("Password1234", null));
        assertThrows(IllegalArgumentException.class, () -> PoliticaPassword.validar("xx-ana@mail.example-xx", "ana@mail.example"));
    }

    @Test
    void rechazaMasDe72BytesPorqueBcryptLosTruncaria() {
        assertThrows(IllegalArgumentException.class, () -> PoliticaPassword.validar("Ab1-".repeat(19), null));
    }

    @Test
    void elMensajeNoIncluyeLaContrasena() {
        try {
            PoliticaPassword.validar("corta", null);
        } catch (IllegalArgumentException e) {
            assertFalse(e.getMessage().contains("corta"));
        }
    }
}
