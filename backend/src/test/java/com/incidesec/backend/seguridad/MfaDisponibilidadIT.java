package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.incidesec.backend.seguridad.mfa.DesafioRepositorio;
import com.incidesec.backend.seguridad.mfa.FactorMfaRepositorio;
import com.incidesec.backend.seguridad.mfa.MfaCripto;
import com.incidesec.backend.seguridad.mfa.MfaDisponibilidad;
import com.incidesec.backend.seguridad.mfa.MfaMailer;
import com.incidesec.backend.seguridad.mfa.MfaService;
import com.incidesec.backend.seguridad.web.MfaController;

/**
 * Configuracion POR DEFECTO (banderas totp-disponible y correo-disponible apagadas, sin claves MFA ni SMTP): los beans MFA
 * se cargan igual y las operaciones responden 409 MFA_NO_DISPONIBLE. El login normal no se ve afectado. Solo Incidesec_test.
 */
class MfaDisponibilidadIT extends IntegracionBase {

    @Autowired ApplicationContext ctx;

    private ResultActions pub(String ruta, Object cuerpo) throws Exception {
        return mvc.perform(post(ruta).header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo))
                .with(r -> { r.setRemoteAddr(ipAleatoria()); return r; }));
    }

    private ResultActions conToken(String token, String ruta, Object cuerpo) throws Exception {
        return mvc.perform(post(ruta).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(cuerpo)));
    }

    @Test
    void losBeansMfaSeCarganSiempreConLasBanderasApagadas() {
        for (Class<?> c : new Class<?>[] { MfaService.class, MfaDisponibilidad.class, MfaCripto.class, MfaMailer.class,
                DesafioRepositorio.class, FactorMfaRepositorio.class, MfaController.class }) {
            assertNotNull(ctx.getBean(c), c.getSimpleName());
        }
        MfaDisponibilidad d = ctx.getBean(MfaDisponibilidad.class);
        assertFalse(d.totp());
        assertFalse(d.correo());
    }

    @Test
    void elLoginNormalFuncionaYNoHaySegundoFactor() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequerido").value(false)).andExpect(jsonPath("$.accessToken").isString());
    }

    @Test
    void conUnFactorActivoYElMetodoApagado_elLoginFallaCerrado_noEntraSoloConContrasena() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        // Factor de correo ACTIVO inscrito cuando el metodo estaba disponible; ahora el despliegue lo tiene apagado (auditoria C1).
        jdbc.update("INSERT INTO factores_mfa (organizacion_id, usuario_id, tipo, estado, confirmado_at) VALUES (?, ?, 'CORREO', 'ACTIVO', now())",
                u.orgId(), u.id());
        String cuerpo = login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo").value("MFA_FACTOR_NO_DISPONIBLE")).andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertFalse(cuerpo.contains("accessToken"), "no se emite sesion");
    }

    @Test
    void lasOperacionesMfaRespondenConflictoMfaNoDisponible() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        String t = token(u);
        conToken(t, "/api/auth/mfa/totp/inscribir", Map.of("passwordActual", u.password())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("MFA_NO_DISPONIBLE"));
        conToken(t, "/api/auth/mfa/correo/inscribir", Map.of("passwordActual", u.password())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("MFA_NO_DISPONIBLE"));
        conToken(t, "/api/auth/mfa/totp/confirmar", Map.of("factorId", UUID.randomUUID().toString(), "codigo", "123456"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("MFA_NO_DISPONIBLE"));
        conToken(t, "/api/auth/mfa/codigos-recuperacion/regenerar", Map.of("passwordActual", u.password(), "codigo", "123456"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("MFA_NO_DISPONIBLE"));
        pub("/api/auth/mfa/verificar", Map.of("desafioId", UUID.randomUUID().toString(), "codigo", "123456")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("MFA_NO_DISPONIBLE"));
        pub("/api/auth/mfa/reenviar", Map.of("desafioId", UUID.randomUUID().toString())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("MFA_NO_DISPONIBLE"));
        // El estado es informativo: 200 con la disponibilidad real y sin factores
        mvc.perform(get("/api/auth/mfa/factores").header("Authorization", "Bearer " + t)).andExpect(status().isOk())
                .andExpect(jsonPath("$.disponibles.totp").value(false)).andExpect(jsonPath("$.disponibles.correo").value(false))
                .andExpect(jsonPath("$.factores.length()").value(0));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM factores_mfa WHERE usuario_id = ?", Integer.class, u.id()));
    }

    @Test
    void validaLaEntradaYExigeSesionEnLasOperacionesAutenticadas() throws Exception {
        pub("/api/auth/mfa/verificar", Map.of("desafioId", "no-es-uuid", "codigo", "123456")).andExpect(status().isBadRequest());
        pub("/api/auth/mfa/verificar", Map.of("desafioId", UUID.randomUUID().toString(), "codigo", "12ab56")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("VALIDACION_FALLIDA"));
        pub("/api/auth/mfa/reenviar", Map.of("otro", "x")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/mfa/factores")).andExpect(status().isUnauthorized());
        pub("/api/auth/mfa/totp/inscribir", Map.of("passwordActual", "x")).andExpect(status().isUnauthorized());
        pub("/api/auth/mfa/correo/inscribir", Map.of("passwordActual", "x")).andExpect(status().isUnauthorized());
    }
}
