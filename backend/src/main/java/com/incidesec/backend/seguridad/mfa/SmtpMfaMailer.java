package com.incidesec.backend.seguridad.mfa;

import java.time.Duration;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.config.SeguridadProperties;

/**
 * Envia el codigo por SMTP saliente (spring.mail.* / variables SPRING_MAIL_HOST, SPRING_MAIL_PORT,
 * SPRING_MAIL_USERNAME, SPRING_MAIL_PASSWORD). El codigo solo viaja en el cuerpo; no se registra en logs.
 */
@Component
@ConditionalOnProperty(prefix = "incidesec.mfa", name = "enabled", havingValue = "true")
public class SmtpMfaMailer implements MfaMailer {

    private final JavaMailSender sender;
    private final String remitente;

    @Autowired
    public SmtpMfaMailer(ObjectProvider<JavaMailSender> sender, SeguridadProperties props) {
        this.sender = sender.getIfAvailable();
        if (this.sender == null) {
            throw new IllegalStateException("MFA habilitado pero no hay SMTP configurado: defina SPRING_MAIL_HOST (y SPRING_MAIL_PORT).");
        }
        this.remitente = props.mfa().remitente();
    }

    /** Para pruebas con un JavaMailSender explicito. */
    public SmtpMfaMailer(JavaMailSender sender, String remitente) {
        this.sender = sender;
        this.remitente = remitente;
    }

    @Override
    public void enviar(String correoDestino, String codigo, Duration vigencia) {
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(remitente);
        m.setTo(correoDestino);
        m.setSubject("IncideSec: codigo de verificacion");
        m.setText("Su codigo de verificacion es: " + codigo + "\n\nVence en " + vigencia.toMinutes()
                + " minutos y solo puede usarse una vez.\nSi usted no intento iniciar sesion, ignore este mensaje y avise al administrador.");
        try {
            sender.send(m);
        } catch (RuntimeException e) {
            // No se propaga el mensaje original: podria contener direcciones o detalles del servidor.
            throw new MfaEnvioException("No se pudo entregar el correo al servidor SMTP (" + e.getClass().getSimpleName() + ")", e);
        }
    }
}
