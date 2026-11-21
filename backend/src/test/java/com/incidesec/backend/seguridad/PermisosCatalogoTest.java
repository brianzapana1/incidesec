package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** El bootstrap concede al ADMIN todo el CATALOGO: los permisos de riesgos y de seguridad deben estar en el. */
class PermisosCatalogoTest {

    @Test
    void elCatalogoIncluyeLosPermisosDeRiesgos() {
        assertTrue(Permisos.CATALOGO.containsKey(Permisos.RIESGOS_LEER));
        assertTrue(Permisos.CATALOGO.containsKey(Permisos.RIESGOS_EVALUAR));
    }

    @Test
    void elCatalogoTiene37PermisosEIncluyeLosDeSeguridad() {
        assertEquals(37, Permisos.CATALOGO.size()); // 36 + CORREO_LIBERAR_DIRECTO (V9)
        assertTrue(Permisos.CATALOGO.containsKey(Permisos.SEGURIDAD_LEER));
        assertTrue(Permisos.CATALOGO.containsKey(Permisos.SEGURIDAD_CONFIGURAR));
    }
}
