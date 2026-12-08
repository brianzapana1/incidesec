package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;

/** Cada dominio privado tiene SU SMTP (Laboratorio A y Mayecy son servidores distintos); la autorizacion la da la tabla de rutas, no el sufijo .test. */
class RutasPrivadasMailerTest {

    @RegisterExtension
    static GreenMailExtension laboratorio = new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort());
    @RegisterExtension
    static GreenMailExtension mayecy = new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort());

    private SmtpMfaMailer mailer(InternoAutenticacion interno) {
        String rutas = "laboratorio-a.test=127.0.0.1:" + laboratorio.getSmtp().getPort() + ", mayecy.test=127.0.0.1:" + mayecy.getSmtp().getPort();
        return new SmtpMfaMailer(new JavaMailSenderImpl(), "noreply@incidesec.test", false, SmtpMfaMailer.construirRutas("", "", 0, rutas), interno);
    }

    @Test
    void cadaDominioVaASuPropioSmtpYNuncaAlOtro() throws Exception {
        var interno = new InternoAutenticacion();
        var m = mailer(interno);
        m.enviar("admin@mayecy.test", "246810", Duration.ofMinutes(10));
        m.enviarTexto("admin@laboratorio-a.test", "IncideSec: invitacion", "enlace https://x.local/activar#t=SECRETO");
        assertEquals(1, mayecy.getReceivedMessages().length);
        assertEquals(1, laboratorio.getReceivedMessages().length);
        assertEquals("admin@mayecy.test", mayecy.getReceivedMessages()[0].getAllRecipients()[0].toString());
        assertEquals("admin@laboratorio-a.test", laboratorio.getReceivedMessages()[0].getAllRecipients()[0].toString());
        assertTrue(interno.consumir(mayecy.getReceivedMessages()[0].getSubject(), List.of("admin@mayecy.test")));
        assertTrue(!interno.consumir(laboratorio.getReceivedMessages()[0].getSubject(), List.of("admin@mayecy.test")), "la referencia es de UN destinatario");
    }

    @Test
    void unDominioTestSinRutaNoSeEnrutaPorElSufijo() {
        var m = mailer(new InternoAutenticacion());
        var e = assertThrows(MfaEnvioException.class, () -> m.enviarTexto("alguien@otra-empresa.test", "x", "y"));
        assertEquals("SMTP_DESTINO_RESERVADO", e.codigo());
    }

    @Test
    void laConfiguracionRechazaHostsNoLoopbackFormatosInvalidosYDominiosRepetidos() {
        assertThrows(IllegalStateException.class, () -> SmtpMfaMailer.construirRutas("", "", 0, "mayecy.test=10.0.0.5:2531"));
        assertThrows(IllegalStateException.class, () -> SmtpMfaMailer.construirRutas("", "", 0, "mayecy.test"));
        assertThrows(IllegalStateException.class, () -> SmtpMfaMailer.construirRutas("", "", 0, "a.test=127.0.0.1:2530,a.test=127.0.0.1:2531"));
        assertEquals(2, SmtpMfaMailer.construirRutas("a.test", "127.0.0.1", 2530, "b.test=127.0.0.1:2531").size(), "forma antigua + rutas nuevas conviven");
    }
}
