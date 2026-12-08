package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;

/** El mensaje interno de autenticacion se reconoce por una referencia de un solo uso, NUNCA por el remitente. */
class InternoAutenticacionTest {

    @RegisterExtension
    static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort());

    @Test
    void referenciaDeUnSoloUsoLigadaAUnDestinatario() {
        var i = new InternoAutenticacion();
        String ref = i.reservar("Admin@Laboratorio-A.test");
        String asunto = "IncideSec: codigo de verificacion [ref:" + ref + "]";
        assertTrue(i.consumir(asunto, List.of("admin@laboratorio-a.test")));
        assertFalse(i.consumir(asunto, List.of("admin@laboratorio-a.test")), "repetir la misma referencia no se reconoce");
    }

    @Test
    void remitenteFalsificadoOReferenciaAjenaOOtroDestinatarioNoSeReconocen() {
        var i = new InternoAutenticacion();
        String ref = i.reservar("admin@laboratorio-a.test");
        assertFalse(i.consumir("IncideSec: codigo de verificacion", List.of("admin@laboratorio-a.test")), "sin referencia (p. ej. un atacante que solo falsifica el From)");
        assertFalse(i.consumir("IncideSec: codigo [ref:AAAAAAAAAAAAAAAAAAAAAA]", List.of("admin@laboratorio-a.test")), "referencia inventada");
        assertFalse(i.consumir("x [ref:" + ref + "]", List.of("otro@laboratorio-a.test")), "otro destinatario");
        assertFalse(i.consumir("x [ref:" + ref + "]", List.of("admin@laboratorio-a.test")), "la referencia ya se consumio al fallar (un solo intento)");
        String ref2 = i.reservar("admin@laboratorio-a.test");
        assertFalse(i.consumir("x [ref:" + ref2 + "]", List.of("admin@laboratorio-a.test", "otro@laboratorio-a.test")), "varios destinatarios");
    }

    @Test
    void elAsuntoSeLimpiaDeLaReferencia() {
        assertEquals("IncideSec: codigo de verificacion", InternoAutenticacion.asuntoSinReferencia("IncideSec: codigo de verificacion [ref:abcdefghijklmnopqrstuv]"));
    }

    @Test
    void elMailerPrivadoReservaLaReferenciaQueElEvaluadorReconoce() throws Exception {
        var interno = new InternoAutenticacion();
        var s = new JavaMailSenderImpl();
        s.setHost("localhost");
        s.setPort(greenMail.getSmtp().getPort());
        var mailer = new SmtpMfaMailer(new JavaMailSenderImpl(), "noreply@incidesec.test", false, s, "laboratorio-a.test", interno);
        mailer.enviar("admin@laboratorio-a.test", "135790", Duration.ofMinutes(10));
        String asunto = greenMail.getReceivedMessages()[0].getSubject();
        assertTrue(asunto.contains("[ref:"));
        assertFalse(asunto.contains("135790"), "el codigo nunca va en el asunto");
        assertTrue(interno.consumir(asunto, List.of("admin@laboratorio-a.test")));
    }
}
