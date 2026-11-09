package com.incidesec.backend.organizaciones;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.organizaciones.servicio.LogoAlmacen;

class LogoAlmacenTest {

    @Test
    void rechazaDirectorioRelativoPeroNoElVacio() {
        assertThrows(IllegalStateException.class, () -> new LogoAlmacen("logos"));
        assertThrows(IllegalStateException.class, () -> new LogoAlmacen("../logos"));
        org.junit.jupiter.api.Assertions.assertFalse(new LogoAlmacen("").configurado()); // vacio = subida deshabilitada
    }
}
