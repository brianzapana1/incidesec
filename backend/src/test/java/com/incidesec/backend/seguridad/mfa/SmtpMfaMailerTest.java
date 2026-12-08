package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.ServerSocket;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;

import jakarta.mail.internet.MimeMessage;

/**
 * Prueba el adaptador SMTP contra un servidor SMTP LOCAL EN MEMORIA (GreenMail): demuestra que el mensaje se entrega
 * por SMTP a ese servidor. NO es una entrega a un buzon real de correo.
 */
class SmtpMfaMailerTest {

    @RegisterExtension
    static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort());

    private static JavaMailSenderImpl remitente(int puerto) {
        JavaMailSenderImpl s = new JavaMailSenderImpl();
        s.setHost("localhost");
        s.setPort(puerto);
        s.getJavaMailProperties().put("mail.smtp.connectiontimeout", "2000");
        s.getJavaMailProperties().put("mail.smtp.timeout", "2000");
        return s;
    }

    @Test
    void entregaElCodigoPorSmtpAlDestinatario() throws Exception {
        new SmtpMfaMailer(remitente(greenMail.getSmtp().getPort()), "noreply@incidesec.test")
                .enviar("ana@empresa.example", "482913", Duration.ofMinutes(10));

        MimeMessage[] recibidos = greenMail.getReceivedMessages();
        assertEquals(1, recibidos.length);
        assertEquals("ana@empresa.example", recibidos[0].getAllRecipients()[0].toString());
        assertEquals("noreply@incidesec.test", recibidos[0].getFrom()[0].toString());
        String cuerpo = GreenMailUtil.getBody(recibidos[0]);
        assertTrue(cuerpo.contains("482913"));
        assertTrue(cuerpo.contains("10 minutos"));
        assertFalse(recibidos[0].getSubject().contains("482913"), "el codigo no debe ir en el asunto");
    }

    @Test
    void siElServidorSmtpNoResponde_lanzaMfaEnvioException_sinFiltrarCodigoNiDestino() throws Exception {
        int puertoCerrado;
        try (ServerSocket s = new ServerSocket(0)) {
            puertoCerrado = s.getLocalPort();
        }
        var mailer = new SmtpMfaMailer(remitente(puertoCerrado), "noreply@incidesec.test");
        MfaEnvioException e = assertThrows(MfaEnvioException.class,
                () -> mailer.enviar("ana@empresa.example", "482913", Duration.ofMinutes(10)));
        assertFalse(e.getMessage().contains("482913"));
        assertFalse(e.getMessage().contains("ana@empresa.example"));
        assertEquals("SMTP_CONEXION", e.codigo());
    }

    @Test
    void clasificaElFalloSinUsarElTextoDelServidor() {
        assertEquals("SMTP_AUTENTICACION", SmtpMfaMailer.clasificar(new org.springframework.mail.MailAuthenticationException("535 5.7.8 credenciales")));
        assertEquals("SMTP_TLS", SmtpMfaMailer.clasificar(new org.springframework.mail.MailSendException("x",
                new jakarta.mail.MessagingException("x", new javax.net.ssl.SSLHandshakeException("PKIX path building failed")))));
        assertEquals("SMTP_RECHAZADO", SmtpMfaMailer.clasificar(new org.springframework.mail.MailSendException("x",
                new jakarta.mail.SendFailedException("550 usuario desconocido"))));
        assertEquals("SMTP_DESTINATARIO", SmtpMfaMailer.clasificar(new org.springframework.mail.MailSendException("x",
                new jakarta.mail.internet.AddressException("direccion mal formada"))));
        assertEquals("SMTP_TIEMPO_AGOTADO", SmtpMfaMailer.clasificar(new org.springframework.mail.MailSendException("x", new java.net.SocketTimeoutException())));
        assertEquals("SMTP_ERROR", SmtpMfaMailer.clasificar(new IllegalStateException("otro")));
    }

    @Test
    void soloUnHostLoopbackEsCapturaLocal() {
        assertTrue(new SmtpMfaMailer(remitente(1025), "noreply@incidesec.test").capturaLocal(), "Mailpit en localhost no entrega a buzones externos");
        JavaMailSenderImpl real = remitente(587);
        real.setHost("smtp.gmail.com");
        assertFalse(new SmtpMfaMailer(real, "noreply@incidesec.test").capturaLocal());
        assertFalse(new SmtpMfaMailer(remitente(25), "noreply@incidesec.test", false).capturaLocal(),
                "un relay real en localhost (p. ej. Postfix) sin la marca de Mailpit NO es captura local");
    }

    @Test
    void entregaPrivada_losDominiosDeLaboratorioVanPorElSmtpPropio_yNuncaPorElProveedorReal() throws Exception {
        // el SMTP "real" apunta a un puerto cerrado: si se usara, fallaria; el privado es GreenMail
        var real = remitente(1);
        var mailer = new SmtpMfaMailer(real, "noreply@incidesec.test", false, remitente(greenMail.getSmtp().getPort()), "Laboratorio-A.test, laboratorio-b.test");
        mailer.enviar("admin@laboratorio-a.test", "135790", Duration.ofMinutes(10));
        MimeMessage[] r = greenMail.getReceivedMessages();
        assertEquals(1, r.length);
        assertTrue(GreenMailUtil.getBody(r[0]).contains("135790"));
        assertFalse(mailer.capturaLocal(), "la entrega privada no se presenta como captura local");
    }

    @Test
    void entregaPrivada_otroDominioReservadoSigueRechazado_yElPrivadoCaidoNoSimulaEntrega() throws Exception {
        var mailer = new SmtpMfaMailer(remitente(1), "noreply@incidesec.test", false, remitente(greenMail.getSmtp().getPort()), "laboratorio-a.test");
        var e = assertThrows(MfaEnvioException.class, () -> mailer.enviar("x@otro.test", "111111", Duration.ofMinutes(10)));
        assertEquals("SMTP_DESTINO_RESERVADO", e.codigo());
        int cerrado;
        try (ServerSocket s = new ServerSocket(0)) {
            cerrado = s.getLocalPort();
        }
        var caido = new SmtpMfaMailer(remitente(1), "noreply@incidesec.test", false, remitente(cerrado), "laboratorio-a.test");
        var e2 = assertThrows(MfaEnvioException.class, () -> caido.enviar("admin@laboratorio-a.test", "222222", Duration.ofMinutes(10)));
        assertEquals("SMTP_CONEXION", e2.codigo());
        assertFalse(e2.getMessage().contains("222222"));
    }

    @Test
    void entregaPrivada_exigeLoopback_ySinConfiguracionEstaDesactivada() {
        assertThrows(IllegalStateException.class, () -> SmtpMfaMailer.crearPrivado("laboratorio-a.test", "smtp.gmail.com", 2530));
        assertEquals(null, SmtpMfaMailer.crearPrivado("", "127.0.0.1", 2530));
        assertEquals(null, SmtpMfaMailer.crearPrivado("laboratorio-a.test", "", 2530));
        assertTrue(SmtpMfaMailer.crearPrivado("laboratorio-a.test", "127.0.0.1", 2530) != null);
    }
}
