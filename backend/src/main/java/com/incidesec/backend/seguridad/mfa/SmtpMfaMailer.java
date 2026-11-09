package com.incidesec.backend.seguridad.mfa;

import java.time.Duration;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.config.SeguridadProperties;

/**
 * Envia el codigo por SMTP saliente (spring.mail.* / variables SPRING_MAIL_HOST, SPRING_MAIL_PORT,
 * SPRING_MAIL_USERNAME, SPRING_MAIL_PASSWORD). El codigo solo viaja en el cuerpo; no se registra en logs.
 */
@Component
public class SmtpMfaMailer implements MfaMailer {

    private final JavaMailSender sender;
    private final String remitente;

    @Autowired
    public SmtpMfaMailer(ObjectProvider<JavaMailSender> sender, SeguridadProperties props) {
        // Sin SMTP configurado el bean existe igual (MfaDisponibilidad impide declarar disponible el correo sin remitente real).
        this.sender = sender.getIfAvailable();
        this.remitente = props.mfa().remitente();
    }

    /** Para pruebas con un JavaMailSender explicito. */
    public SmtpMfaMailer(JavaMailSender sender, String remitente) {
        this.sender = sender;
        this.remitente = remitente;
    }

    @Override
    public void enviar(String correoDestino, String codigo, Duration vigencia) {
        if (sender == null) {
            throw new MfaEnvioException("No hay servidor SMTP configurado", null);
        }
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(remitente);
        m.setTo(correoDestino);
        m.setSubject("IncideSec: codigo de verificacion");
        m.setText("Su codigo de verificacion es: " + codigo + "\n\nVence en " + vigencia.toMinutes()
                + " minutos y solo puede usarse una vez.\nSi usted no inicio esta operacion, ignore este mensaje y avise al administrador.");
        try {
            sender.send(m);
        } catch (RuntimeException e) {
            // No se propaga el mensaje original: podria contener direcciones o detalles del servidor.
            throw new MfaEnvioException("No se pudo entregar el correo al servidor SMTP (" + e.getClass().getSimpleName() + ")", e);
        }
    }
}
