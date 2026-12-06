package com.incidesec.backend.senales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.senales.repositorio.RelevanciaSql;

class RelevanciaSqlTest {

    @Test
    void expresionBalanceadaYSinParametros() {
        String e = RelevanciaSql.expresion("s");
        assertEquals(e.chars().filter(c -> c == '(').count(), e.chars().filter(c -> c == ')').count());
        assertTrue(!e.contains("?"), "sin parametros: se compone dentro de otras consultas");
        assertTrue(e.contains("19[0-9]{3}") && e.contains("4625") && e.contains("INCIERTA") && e.contains("defender_amenaza"));
    }

    @Test
    void sinSalidaDeOrganizacionYCambiaConElAlias() {
        assertTrue(RelevanciaSql.expresion("x").contains("x.organizacion_id"));
        assertTrue(!RelevanciaSql.expresion("x").contains(" s.estado"));
    }
}
