package com.incidesec.backend.seguridad;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** Prueba de inactividad en tiempo real con una ventana de 2 s (contexto propio). */
@TestPropertySource(properties = "incidesec.sesion.inactividad-segundos=2")
class InactividadRealIT extends IntegracionBase {

    private String bearer(String t) {
        return "Bearer " + t;
    }

    @Test
    void sinUsoLaSesionVenceYConUsoSeMantieneViva() throws Exception {
        UsuarioPrueba inactivo = crearUsuario(crearOrg());
        String tokenInactivo = token(inactivo);
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(tokenInactivo))).andExpect(status().isOk());
        Thread.sleep(2600); // supera la ventana de 2 s sin usar la sesion
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(tokenInactivo))).andExpect(status().isUnauthorized());

        UsuarioPrueba activo = crearUsuario(crearOrg());
        String tokenActivo = token(activo);
        Thread.sleep(1300); // queda < 1 s: el siguiente uso desliza la ventana
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(tokenActivo))).andExpect(status().isOk());
        Thread.sleep(1300); // 2,6 s desde el login: sin renovacion ya habria vencido
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(tokenActivo))).andExpect(status().isOk());
    }
}
