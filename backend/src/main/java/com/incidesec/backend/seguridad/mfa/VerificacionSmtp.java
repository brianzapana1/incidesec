package com.incidesec.backend.seguridad.mfa;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

/**
 * Al arrancar con OTP por correo y un SMTP REAL (no loopback), comprueba conexion, TLS y autenticacion SIN enviar ningun mensaje
 * (JavaMailSenderImpl.testConnection). Solo registra el resultado con un codigo estable; no detiene el arranque (el resto del sistema
 * sigue funcionando y el envio fallara con MFA_ENVIO_FALLIDO). iniciar.ps1 -SmtpReal muestra esta linea.
 */
@Component
public class VerificacionSmtp implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(VerificacionSmtp.class);

    private final JavaMailSender sender;
    private final boolean correoDisponible;
    private final MfaMailer mailer;

    public VerificacionSmtp(ObjectProvider<JavaMailSender> sender, MfaMailer mailer,
            @Value("${incidesec.seguridad.mfa.correo-disponible:false}") boolean correoDisponible) {
        this.sender = sender.getIfAvailable();
        this.mailer = mailer;
        this.correoDisponible = correoDisponible;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!correoDisponible || !(sender instanceof JavaMailSenderImpl s)) return;
        if (mailer.capturaLocal()) {
            log.warn("SMTP de LABORATORIO (captura local en {}:{}): los codigos NO llegan a buzones externos", s.getHost(), s.getPort());
            return;
        }
        try {
            s.testConnection();
            log.info("SMTP VERIFICADO: conexion, TLS y autenticacion aceptadas por {}:{} (no se envio ningun mensaje)", s.getHost(), s.getPort());
        } catch (Exception e) {
            log.warn("SMTP NO VERIFICADO codigo={} host={}:{}: el OTP por correo fallara hasta corregir la configuracion", SmtpMfaMailer.clasificar(e),
                    s.getHost(), s.getPort());
        }
    }
}
