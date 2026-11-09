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

    @Test
    void rechazaDirectoriosDentroDelRepositorioOBajoCarpetasPublicas() {
        String dentro = java.nio.file.Path.of("").toAbsolutePath().resolve("logos-prueba").toString(); // cwd = backend/, dentro del repo git
        assertThrows(IllegalStateException.class, () -> new LogoAlmacen(dentro));
        String publica = java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "public", "logos").toString();
        assertThrows(IllegalStateException.class, () -> new LogoAlmacen(publica));
        org.junit.jupiter.api.Assertions.assertTrue(new LogoAlmacen(System.getProperty("java.io.tmpdir") + "/incidesec-ok").configurado());
    }
}
