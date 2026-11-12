package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.ServerSocket;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Bootstrap;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Cookie;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Cors;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Login;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Mfa;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Sesion;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Verificacion SMTP al arrancar contra un servidor SMTP LOCAL EN MEMORIA (GreenMail) con autenticacion real: credencial valida, credencial
 * incorrecta, proveedor desconectado y fallo TLS. Un fallo deja de ofrecer/inscribir el correo, sin secretos en el log. El servidor es
 * loopback, por eso el mailer se declara "no captura local" para ejercitar la rama de SMTP real (no se contacta ningun proveedor externo).
 */
class VerificacionSmtpTest {

    private static final String USUARIO = "remitente@proveedor.example";
    private static final String CLAVE = "clave-aplicacion-9f3Kq";

    @RegisterExtension
    static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort())
            .withConfiguration(GreenMailConfiguration.aConfig().withUser(USUARIO, CLAVE));

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(VerificacionSmtp.class);

    @BeforeEach
    void capturar() {
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void soltar() {
        logger.detachAppender(logs);
    }

    private static JavaMailSenderImpl smtp(int puerto, String clave) {
        JavaMailSenderImpl s = new JavaMailSenderImpl();
        s.setHost("localhost");
        s.setPort(puerto);
        s.setUsername(USUARIO);
        s.setPassword(clave);
        s.getJavaMailProperties().put("mail.smtp.auth", "true");
        s.getJavaMailProperties().put("mail.smtp.connectiontimeout", "2000");
        s.getJavaMailProperties().put("mail.smtp.timeout", "2000");
        return s;
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<JavaMailSender> proveedor(JavaMailSender s) {
        ObjectProvider<JavaMailSender> p = mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(s);
        return p;
    }

    private static MfaDisponibilidad disponibilidad(JavaMailSender s) {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        var props = new SeguridadProperties(new Sesion(1800, false, 30, 480, false, false, new Cookie(true, null)), new Cors(List.of()),
                new Login(5, 100, 15, 10000, 30, 100), new Mfa(Base64.getEncoder().encodeToString(k), null, 10, 5, 3, 30, "n@x.test", 100),
                new Bootstrap(false, null, null, null, null, null, null), 4);
        return new MfaDisponibilidad(props, proveedor(s), false, true);
    }

    /** Mailer que se declara SMTP real (no captura local) para ejercitar la verificacion. */
    private static MfaMailer real() {
        return (correo, codigo, vigencia) -> { };
    }

    private String verificar(JavaMailSenderImpl s, MfaMailer mailer, MfaDisponibilidad d) {
        new VerificacionSmtp(proveedor(s), mailer, d).afterSingletonsInstantiated();
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).collect(Collectors.joining("\n"));
    }

    @Test
    void credencialValida_verificado_yElCorreoSigueInscribible() {
        JavaMailSenderImpl s = smtp(greenMail.getSmtp().getPort(), CLAVE);
        MfaDisponibilidad d = disponibilidad(s);
        String log = verificar(s, real(), d);
        assertTrue(log.contains("SMTP VERIFICADO"), log);
        assertTrue(d.correoInscribible());
        assertNull(d.fallaSmtp());
        assertEquals(0, greenMail.getReceivedMessages().length, "la verificacion no envia ningun mensaje");
    }

    @Test
    void credencialIncorrecta_SMTP_AUTENTICACION_correoNoInscribible_sinSecretosEnLog() {
        JavaMailSenderImpl s = smtp(greenMail.getSmtp().getPort(), "clave-revocada-000");
        MfaDisponibilidad d = disponibilidad(s);
        String log = verificar(s, real(), d);
        assertEquals("SMTP_AUTENTICACION", d.fallaSmtp(), log);
        assertFalse(d.correoInscribible());
        assertTrue(d.correo(), "correo() no cambia: los factores de correo existentes siguen exigiendose y fallan cerrado");
        assertTrue(log.contains("SMTP NO VERIFICADO codigo=SMTP_AUTENTICACION"), log);
        assertFalse(log.contains("clave-revocada-000") || log.contains(CLAVE) || log.contains(USUARIO), log);
    }

    @Test
    void proveedorDesconectado_SMTP_CONEXION() throws Exception {
        int cerrado;
        try (ServerSocket x = new ServerSocket(0)) {
            cerrado = x.getLocalPort();
        }
        JavaMailSenderImpl s = smtp(cerrado, CLAVE);
        MfaDisponibilidad d = disponibilidad(s);
        verificar(s, real(), d);
        assertEquals("SMTP_CONEXION", d.fallaSmtp());
        assertFalse(d.correoInscribible());
    }

    @Test
    void falloTls_SMTP_TLS() {
        // TLS implicito (465) contra un servidor que habla SMTP en claro: el handshake falla como con un certificado/puerto equivocado.
        JavaMailSenderImpl s = smtp(greenMail.getSmtp().getPort(), CLAVE);
        s.getJavaMailProperties().put("mail.smtp.ssl.enable", "true");
        MfaDisponibilidad d = disponibilidad(s);
        verificar(s, real(), d);
        assertEquals("SMTP_TLS", d.fallaSmtp());
        assertFalse(d.correoInscribible());
    }

    @Test
    void mailpitSeleccionadoExplicitamente_noSeVerificaNiSeDeshabilita() {
        JavaMailSenderImpl s = smtp(1, CLAVE); // puerto inutil: con captura local no se intenta conectar
        MfaDisponibilidad d = disponibilidad(s);
        String log = verificar(s, new SmtpMfaMailer(s, "n@x.test"), d);
        assertTrue(log.contains("SMTP de LABORATORIO"), log);
        assertTrue(d.correoInscribible());
    }

    @Test
    void smtpRealNuncaEnviaADominiosReservadosDePrueba() {
        JavaMailSenderImpl s = smtp(greenMail.getSmtp().getPort(), CLAVE);
        s.setHost("127.0.0.2"); // loopback pero NO captura local declarada: se comporta como SMTP real
        var mailer = new SmtpMfaMailer(s, "n@x.test");
        for (String destino : List.of("ana@org-it.example", "b@x.test", "c@y.invalid", "d@example.com", "e@sub.example.org")) {
            MfaEnvioException e = assertThrows(MfaEnvioException.class, () -> mailer.enviar(destino, "123456", Duration.ofMinutes(10)));
            assertEquals("SMTP_DESTINO_RESERVADO", e.codigo());
        }
        assertFalse(SmtpMfaMailer.reservado("gmail.com"));
        assertFalse(SmtpMfaMailer.reservado("outlook.com"));
        assertFalse(SmtpMfaMailer.reservado("empresa.com.bo"));
        assertFalse(SmtpMfaMailer.reservado("examplecorp.com"));
        assertEquals(0, greenMail.getReceivedMessages().length);
    }
}
