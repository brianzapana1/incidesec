package com.incidesec.backend.seguridad.mfa;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

/**
 * Al arrancar con OTP por correo y un SMTP REAL (no loopback), comprueba conexion, TLS y autenticacion SIN enviar ningun mensaje
 * (JavaMailSenderImpl.testConnection). Si falla, registra un codigo estable y deja de OFRECER e INSCRIBIR el correo
 * ({@link MfaDisponibilidad#smtpNoVerificado}); no cambia a Mailpit ni detiene el resto del sistema. Corre ANTES de abrir el puerto HTTP (bloquea el arranque como maximo los timeouts SMTP, 5 s + 8 s). iniciar.ps1 lab muestra esta linea
 * antes de anunciar el servidor disponible. Nunca registra usuario ni contrasena.
 */
@Component
public class VerificacionSmtp implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(VerificacionSmtp.class);

    private final JavaMailSender sender;
    private final MfaMailer mailer;
    private final MfaDisponibilidad disp;

    public VerificacionSmtp(ObjectProvider<JavaMailSender> sender, MfaMailer mailer, MfaDisponibilidad disp) {
        this.sender = sender.getIfAvailable();
        this.mailer = mailer;
        this.disp = disp;
    }

    /** Antes de que arranque el servidor HTTP (fin de los singletons): ninguna inscripcion entra mientras se verifica (auditoria B10). */
    @Override
    public void afterSingletonsInstantiated() {
        if (!disp.correo() || !(sender instanceof JavaMailSenderImpl s)) return;
        if (mailer.capturaLocal()) {
            log.warn("SMTP de LABORATORIO (captura local en {}:{}): los codigos NO llegan a buzones externos", s.getHost(), s.getPort());
            return;
        }
        try {
            s.testConnection();
            log.info("SMTP VERIFICADO: conexion, TLS y autenticacion aceptadas por {}:{} (no se envio ningun mensaje)", s.getHost(), s.getPort());
        } catch (Exception e) {
            String codigo = SmtpMfaMailer.clasificar(e);
            disp.smtpNoVerificado(codigo);
            log.warn("SMTP NO VERIFICADO codigo={} host={}:{}: OTP por correo DESHABILITADO para nuevas inscripciones (los factores de correo"
                    + " existentes fallan cerrado; no se usa Mailpit)", codigo, s.getHost(), s.getPort());
        }
    }
}
