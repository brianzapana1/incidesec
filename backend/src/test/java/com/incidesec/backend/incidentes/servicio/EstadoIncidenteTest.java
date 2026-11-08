package com.incidesec.backend.incidentes.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

class EstadoIncidenteTest {

    @Test
    void transicionesPermitidas() {
        assertEquals(Set.of(EstadoIncidente.EN_REVISION, EstadoIncidente.FALSO_POSITIVO), EstadoIncidente.NUEVO.siguientes());
        assertTrue(EstadoIncidente.EN_REVISION.puedePasarA(EstadoIncidente.EN_TRATAMIENTO));
        assertTrue(EstadoIncidente.EN_TRATAMIENTO.puedePasarA(EstadoIncidente.CERRADO));
        assertTrue(EstadoIncidente.CERRADO.puedePasarA(EstadoIncidente.EN_REVISION));
        assertTrue(EstadoIncidente.FALSO_POSITIVO.puedePasarA(EstadoIncidente.EN_REVISION));
    }

    @Test
    void transicionesProhibidasYNingunEstadoPasaASiMismo() {
        assertFalse(EstadoIncidente.NUEVO.puedePasarA(EstadoIncidente.CERRADO));
        assertFalse(EstadoIncidente.NUEVO.puedePasarA(EstadoIncidente.EN_TRATAMIENTO));
        assertFalse(EstadoIncidente.CERRADO.puedePasarA(EstadoIncidente.NUEVO));
        for (EstadoIncidente e : EstadoIncidente.values()) assertFalse(e.puedePasarA(e));
    }

    @Test
    void soloCerradoYFalsoPositivoSonFinalesYElParseoEsEstricto() {
        assertTrue(EstadoIncidente.CERRADO.esFinal());
        assertTrue(EstadoIncidente.FALSO_POSITIVO.esFinal());
        assertFalse(EstadoIncidente.EN_REVISION.esFinal());
        assertTrue(EstadoIncidente.de("EN_REVISION").isPresent());
        assertFalse(EstadoIncidente.de("en_revision").isPresent());
        assertFalse(EstadoIncidente.de(null).isPresent());
    }
}
