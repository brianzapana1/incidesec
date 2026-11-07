package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class AuditoriaServiceTest {

    @Test
    void construyeJsonSoloConLiteralesPermitidos() {
        assertEquals("{\"motivo\":\"CLAVE_INCORRECTA\"}", AuditoriaService.json("CLAVE_INCORRECTA"));
        assertEquals("{\"motivo\":\"SESIONES_REVOCADAS:3\"}", AuditoriaService.json("SESIONES_REVOCADAS:3"));
        assertNull(AuditoriaService.json(null));
    }

    @Test
    void rechazaCualquierCosaQuePermitaInyectarJson() {
        assertThrows(IllegalArgumentException.class, () -> AuditoriaService.json("x\",\"y\":\"z"));
        assertThrows(IllegalArgumentException.class, () -> AuditoriaService.json("a{b}"));
        assertThrows(IllegalArgumentException.class, () -> AuditoriaService.json(""));
        assertThrows(IllegalArgumentException.class, () -> AuditoriaService.json("a".repeat(301)));
    }
}
