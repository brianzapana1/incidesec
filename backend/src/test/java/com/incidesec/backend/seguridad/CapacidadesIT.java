package com.incidesec.backend.seguridad;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.entidad.Rol;

/** /api/capacidades: exige sesion y no revela configuracion sensible (solo codigos de estado). Solo Incidesec_test. */
class CapacidadesIT extends IntegracionBase {

    @Test
    void sinSesion_401() throws Exception {
        mvc.perform(get("/api/capacidades")).andExpect(status().isUnauthorized());
    }

    @Test
    void conSesion_lista_las_ocho_capacidades_sin_urls_ni_secretos() throws Exception {
        OrgPrueba o = crearOrg();
        Rol rol = crearRol(o, "R" + aleatorio(), Permisos.INCIDENTES_LEER);
        String cuerpo = mvc.perform(get("/api/capacidades").header("Authorization", "Bearer " + token(crearUsuario(o, rol)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.capacidades.length()").value(8)).andExpect(jsonPath("$.entorno").value("LABORATORIO")).andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertFalse(cuerpo.contains("http") || cuerpo.contains("password") || cuerpo.contains("token"));
    }
}
