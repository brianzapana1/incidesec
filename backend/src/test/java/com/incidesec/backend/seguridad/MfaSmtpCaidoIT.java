package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Error de transporte SMTP: el servidor de correo configurado no responde (puerto cerrado en loopback). El alta del OTP por correo debe
 * fallar de forma controlada (503 MFA_ENVIO_FALLIDO, sin detalles del servidor), dejar el factor revocado y el desafio invalido, y auditarlo.
 */
class MfaSmtpCaidoIT extends IntegracionBase {

    @DynamicPropertySource
    static void mfa(DynamicPropertyRegistry r) {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        r.add("incidesec.seguridad.mfa.correo-disponible", () -> "true");
        r.add("incidesec.mfa.secret", () -> Base64.getEncoder().encodeToString(k));
        r.add("spring.mail.host", () -> "localhost"); r.add("incidesec.mfa.captura-local", () -> "true"); // Mailpit/GreenMail declarados como captura local
        r.add("spring.mail.port", () -> "1"); // nadie escucha aqui
        r.add("spring.mail.properties.mail.smtp.auth", () -> "false");
        r.add("spring.mail.properties.mail.smtp.ssl.trust", () -> "localhost");
        r.add("spring.mail.properties.mail.smtp.connectiontimeout", () -> "1000");
    }

    /** Usuario con OTP por correo ACTIVO (el SMTP de esta clase esta caido) y su IP. */
    private UsuarioPrueba usuarioConOtp() {
        OrgPrueba org = crearOrg();
        jdbc.update("INSERT INTO politicas_autenticacion (organizacion_id, mfa_obligatorio, totp_permitido, correo_otp_permitido) VALUES (?, true, false, true)", org.id());
        UsuarioPrueba u = crearUsuario(org);
        jdbc.update("INSERT INTO factores_mfa (organizacion_id, usuario_id, tipo, estado, confirmado_at) VALUES (?, ?, 'CORREO', 'ACTIVO', now())", org.id(), u.id());
        return u;
    }

    @Test
    void contrasenaCorrectaConSmtpCaido_noAgotaElCupoDeDesafios_yElTopeDeEnviosFallidosDevuelveLaEsperaReal() throws Exception {
        UsuarioPrueba u = usuarioConOtp();
        String ip = ipAleatoria();
        // 20 fallos de infraestructura (mas que los 5 desafios por ventana): todos 503, ninguno es 429 ni cuenta como clave incorrecta.
        for (int i = 0; i < 20; i++) {
            login(u.dominio(), u.correo(), u.password(), ip).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.codigo").value("MFA_ENVIO_FALLIDO"));
        }
        // El 21 alcanza el tope independiente: 429 con la espera REAL de la ventana (15 min), no el 60 fijo de antes.
        String espera = login(u.dominio(), u.correo(), u.password(), ip).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.codigo").value("DEMASIADOS_INTENTOS")).andReturn().getResponse().getHeader("Retry-After");
        long seg = Long.parseLong(espera);
        assertTrue(seg > 60 && seg <= 15 * 60, "Retry-After real de la ventana de 15 min, no 60 fijo: " + seg);
        // Un rechazo durante el bloqueo no renueva la ventana: la espera no crece.
        String despues = login(u.dominio(), u.correo(), u.password(), ip).andExpect(status().isTooManyRequests()).andReturn().getResponse().getHeader("Retry-After");
        assertTrue(Long.parseLong(despues) <= seg, "el bloqueo no se renueva por rechazar");
        // Otro usuario (otra organizacion) no se ve afectado por el bloqueo de este.
        UsuarioPrueba otro = usuarioConOtp();
        login(otro.dominio(), otro.correo(), otro.password(), ipAleatoria()).andExpect(status().isServiceUnavailable());
    }

    @Test
    void contrasenaIncorrectaSigueLimitadaPorFuerzaBruta_independienteDelSmtp() throws Exception {
        UsuarioPrueba u = usuarioConOtp();
        String ip = ipAleatoria();
        int intentos = 0;
        while (intentos < 50) {
            int s = login(u.dominio(), u.correo(), "mala-" + intentos, ip).andReturn().getResponse().getStatus();
            if (s == 429) break;
            assertEquals(401, s);
            intentos++;
        }
        assertTrue(intentos < 50, "la clave incorrecta debe terminar en 429");
    }

    @Test
    void siElSmtpNoResponde_respondeControladoRevocaElFactorYAudita() throws Exception {
        OrgPrueba org = crearOrg();
        jdbc.update("INSERT INTO politicas_autenticacion (organizacion_id, mfa_obligatorio, totp_permitido, correo_otp_permitido) VALUES (?, false, false, true)", org.id());
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);
        String cuerpo = mvc.perform(MockMvcRequestBuilders.post("/api/auth/mfa/correo/inscribir").header("X-Incidesec-Token-Mode", "body")
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("passwordActual", u.password()))).with(r -> { r.setRemoteAddr(ipAleatoria()); return r; }))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("MFA_ENVIO_FALLIDO"))
                .andReturn().getResponse().getContentAsString();
        assertFalse(cuerpo.toLowerCase().contains("connect") || cuerpo.contains("localhost") || cuerpo.contains("1025"), "no debe filtrar detalles del servidor");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM factores_mfa WHERE usuario_id = ? AND estado IN ('PENDIENTE','ACTIVO')", Integer.class, u.id()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'MFA_ENVIO_FALLIDO'", Integer.class, org.id()));
    }
}
