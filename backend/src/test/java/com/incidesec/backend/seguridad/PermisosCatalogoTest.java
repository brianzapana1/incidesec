package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** El bootstrap concede al ADMIN todo el CATALOGO: los permisos de riesgos deben estar en el. */
class PermisosCatalogoTest {

    @Test
    void elCatalogoIncluyeLosPermisosDeRiesgos() {
        assertTrue(Permisos.CATALOGO.containsKey(Permisos.RIESGOS_LEER));
        assertTrue(Permisos.CATALOGO.containsKey(Permisos.RIESGOS_EVALUAR));
    }
}
