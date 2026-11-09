package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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

    private static com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion estricta() {
        var p = com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion.porDefecto(java.util.UUID.randomUUID());
        p.setLongitudMinima(16);
        p.setExigirMayusculas(true);
        p.setExigirMinusculas(true);
        p.setExigirNumeros(true);
        p.setExigirSimbolos(true);
        return p;
    }

    @Test
    void motivosDevuelveCodigosPorCadaIncumplimientoSinEcoDeLaClave() {
        var m = PoliticaPassword.motivos("abcdefghijklmnop", null, estricta());
        assertEquals(java.util.List.of("MAYUSCULA", "NUMERO", "SIMBOLO"), m);
        var corta = PoliticaPassword.motivos("abc", null, estricta());
        assertTrue(corta.contains("LONGITUD"));
        assertFalse(corta.toString().contains("abc"));
        assertEquals(java.util.List.of(), PoliticaPassword.motivos("Abcdefghijk-1234", null, estricta()));
    }

    @Test
    void elMinimoDelSistemaEs15YNoLoBajaUnaFilaAntiguaConValor12() {
        var antigua = com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion.porDefecto(java.util.UUID.randomUUID());
        antigua.setLongitudMinima(12); // fila guardada antes del minimo de 15
        assertEquals(15, antigua.getLongitudMinima());
        assertTrue(PoliticaPassword.motivos("Abcdefghijk-12", null, antigua).contains("LONGITUD")); // 14 caracteres
        assertFalse(PoliticaPassword.motivos("Abcdefghijk-123", null, antigua).contains("LONGITUD")); // 15 caracteres
        assertThrows(IllegalArgumentException.class, () -> PoliticaPassword.validar("Abcdefghijk-12", null));
    }

    @Test
    void losMinimosFijosNoSeRelajanConUnaPoliticaPermisiva() {
        var permisiva = com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion.porDefecto(java.util.UUID.randomUUID());
        permisiva.setLongitudMinima(12);
        assertTrue(PoliticaPassword.motivos("Corta-1", null, permisiva).contains("LONGITUD"));
        assertTrue(PoliticaPassword.motivos("aaaaaaaaaaaaaaaa", null, permisiva).contains("PREDECIBLE"));
        assertTrue(PoliticaPassword.motivos("xx-ana@mail.example-xx", "ana@mail.example", permisiva).contains("PREDECIBLE"));
    }

    @Test
    void masDe72BytesUtf8SeRechazaAunqueTengaMenosDe72Caracteres() {
        String multibyte = "ñ".repeat(40); // 40 caracteres, 80 bytes
        assertTrue(PoliticaPassword.motivos(multibyte + "Aa1-", null, estricta()).contains("BYTES"));
        assertFalse(PoliticaPassword.motivos("Abcdefghijk-1234", null, estricta()).contains("BYTES"));
    }
}
