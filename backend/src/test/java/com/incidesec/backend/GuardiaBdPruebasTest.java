package com.incidesec.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Unitaria: no abre conexiones. Los casos que fallan lo hacen antes de conectar. */
class GuardiaBdPruebasTest {

    @Test
    void extraeNombreDeBd() {
        assertEquals("Incidesec_test", GuardiaBdPruebas.nombreBdDeUrl("jdbc:postgresql://localhost:5432/Incidesec_test"));
        assertEquals("Incidesec_test", GuardiaBdPruebas.nombreBdDeUrl("jdbc:postgresql://h:5432/Incidesec_test?ssl=false"));
        assertEquals("incidesec_dev", GuardiaBdPruebas.nombreBdDeUrl("jdbc:postgresql://localhost/incidesec_dev"));
    }

    @Test
    void urlNoReconocibleDevuelveNull() {
        assertNull(GuardiaBdPruebas.nombreBdDeUrl(null));
        assertNull(GuardiaBdPruebas.nombreBdDeUrl("jdbc:h2:mem:test"));
        assertNull(GuardiaBdPruebas.nombreBdDeUrl("jdbc:postgresql://localhost:5432/"));
    }

    @Test
    void sinCredencialesFalla() {
        assertThrows(IllegalStateException.class, () -> GuardiaBdPruebas.verificar(null, "u", "p"));
        assertThrows(IllegalStateException.class,
                () -> GuardiaBdPruebas.verificar("jdbc:postgresql://localhost/Incidesec_test", " ", "p"));
        assertThrows(IllegalStateException.class,
                () -> GuardiaBdPruebas.verificar("jdbc:postgresql://localhost/Incidesec_test", "u", ""));
    }

    @Test
    void baseDeDesarrolloAborta() {
        assertThrows(IllegalStateException.class,
                () -> GuardiaBdPruebas.verificar("jdbc:postgresql://localhost:5432/incidesec_dev", "u", "p"));
    }

    @Test
    void nombreEnganosoAborta() {
        assertThrows(IllegalStateException.class,
                () -> GuardiaBdPruebas.verificar("jdbc:postgresql://localhost/Incidesec_test_dev", "u", "p"));
        assertThrows(IllegalStateException.class,
                () -> GuardiaBdPruebas.verificar("jdbc:postgresql://localhost/incidesec_dev?x=Incidesec_test", "u", "p"));
        // distingue mayusculas: el nombre en minusculas es otra base
        assertThrows(IllegalStateException.class,
                () -> GuardiaBdPruebas.verificar("jdbc:postgresql://localhost/incidesec_test", "u", "p"));
    }
}
