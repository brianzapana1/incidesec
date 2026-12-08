package com.incidesec.backend.plataforma.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.mfa.MfaEnvioException;
import com.incidesec.backend.seguridad.mfa.MfaMailer;

class EnvioInvitacionTest {

    @Test
    void laInvitacionSaleConElEnlaceSoloEnElCuerpoYSinFiltrarloEnLosErrores() {
        List<String[]> enviados = new ArrayList<>();
        MfaMailer ok = new MfaMailer() {
            @Override
            public void enviar(String c, String codigo, Duration v) {
            }

            @Override
            public void enviarTexto(String destino, String asunto, String texto) {
                enviados.add(new String[] { destino, asunto, texto });
            }
        };
        EnvioInvitacion.porMailer(ok).enviar("admin@laboratorio-a.test", "Org A", "https://x.local/activar#t=SECRETO", Duration.ofHours(72));
        String[] m = enviados.get(0);
        assertEquals("admin@laboratorio-a.test", m[0]);
        assertFalse(m[1].contains("SECRETO"), "el enlace nunca va en el asunto");
        assertTrue(m[2].contains("https://x.local/activar#t=SECRETO") && m[2].contains("72 horas") && m[2].contains("\n"));

        MfaMailer falla = new MfaMailer() {
            @Override
            public void enviar(String c, String codigo, Duration v) {
            }

            @Override
            public void enviarTexto(String destino, String asunto, String texto) {
                throw new MfaEnvioException("SMTP_DESTINO_RESERVADO", "x", null);
            }
        };
        var e = assertThrows(IllegalStateException.class,
                () -> EnvioInvitacion.porMailer(falla).enviar("a@otro.test", "Org", "https://x.local/activar#t=SECRETO", Duration.ofHours(1)));
        assertFalse(e.getMessage().contains("SECRETO") || e.getMessage().contains("a@otro.test"), "sin enlace ni destinatario en el error");
        assertTrue(e.getMessage().contains("SMTP_DESTINO_RESERVADO"));
    }
}
