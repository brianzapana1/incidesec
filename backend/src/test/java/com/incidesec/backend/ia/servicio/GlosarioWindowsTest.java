package com.incidesec.backend.ia.servicio;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GlosarioWindowsTest {

    @Test
    void explicaLosEventosConocidosSinAfirmarMasDeLoQueProueban() {
        assertTrue(GlosarioWindows.evento("1001").contains("no demuestra por si solo malware"));
        assertTrue(GlosarioWindows.evento("4625").contains("FALLIDO"));
        assertTrue(GlosarioWindows.evento("1117").contains("no es un segundo incidente"));
        assertNotNull(GlosarioWindows.evento(" 4624 "));
    }

    @Test
    void unEventoDesconocidoNoSeInventa() {
        assertNull(GlosarioWindows.evento("99999"));
        assertNull(GlosarioWindows.evento(null));
    }
}
