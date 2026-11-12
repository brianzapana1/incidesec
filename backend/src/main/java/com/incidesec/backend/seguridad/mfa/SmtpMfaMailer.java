package com.incidesec.backend.seguridad.mfa;

import java.time.Duration;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.config.SeguridadProperties;

/**
 * Envia el codigo por SMTP saliente (spring.mail.* / variables SPRING_MAIL_HOST, SPRING_MAIL_PORT,
 * SPRING_MAIL_USERNAME, SPRING_MAIL_PASSWORD). El codigo solo viaja en el cuerpo; no se registra en logs.
 * Que send() termine sin error significa que el servidor SMTP ACEPTO el mensaje, no que llego al buzon. Con un host loopback
 * (Mailpit de laboratorio) el mensaje se queda en la maquina: {@link #capturaLocal()} lo informa para que la interfaz no diga "enviado".
 */
@Component
public class SmtpMfaMailer implements MfaMailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpMfaMailer.class);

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

    private String host() {
        return sender instanceof JavaMailSenderImpl i && i.getHost() != null ? i.getHost().trim().toLowerCase(Locale.ROOT) : "";
    }

    @Override
    public boolean capturaLocal() {
        String h = host();
        return h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1") || h.equals("[::1]");
    }

    @Override
    public void enviar(String correoDestino, String codigo, Duration vigencia) {
        if (sender == null) {
            throw new MfaEnvioException("SMTP_NO_CONFIGURADO", "No hay servidor SMTP configurado", null);
        }
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(remitente);
        m.setTo(correoDestino);
        m.setSubject("IncideSec: codigo de verificacion");
        m.setText("Su codigo de verificacion es: " + codigo + "\n\nVence en " + vigencia.toMinutes()
                + " minutos y solo puede usarse una vez.\nSi usted no inicio esta operacion, ignore este mensaje y avise al administrador.");
        String dominio = correoDestino == null || correoDestino.indexOf('@') < 0 ? "?" : correoDestino.substring(correoDestino.lastIndexOf('@') + 1);
        int puerto = sender instanceof JavaMailSenderImpl i ? i.getPort() : -1;
        try {
            sender.send(m);
        } catch (RuntimeException e) {
            // No se propaga el mensaje original: podria contener direcciones o detalles del servidor.
            String codigoFallo = clasificar(e);
            log.warn("Correo MFA: RECHAZADO por SMTP codigo={} host={} puerto={} destino=***@{}", codigoFallo, host(), puerto, dominio);
            throw new MfaEnvioException(codigoFallo, "No se pudo entregar el correo al servidor SMTP (" + e.getClass().getSimpleName() + ")", e);
        }
        // Metadatos sin secretos: ni codigo, ni usuario, ni contrasena, ni direccion completa.
        log.info("Correo MFA: ACEPTADO por SMTP host={} puerto={} destino=***@{} capturaLocal={} (aceptado no es entregado al buzon)", host(), puerto,
                dominio, capturaLocal());
    }

    /** Codigo estable del fallo segun la causa (auditoria y diagnostico); nunca el texto del servidor. */
    static String clasificar(Throwable e) {
        if (e instanceof org.springframework.mail.MailAuthenticationException) return "SMTP_AUTENTICACION";
        // MailSendException guarda las causas por mensaje (getCause() puede ser null)
        if (e instanceof org.springframework.mail.MailSendException s && s.getCause() == null) {
            for (Exception x : s.getMessageExceptions()) {
                String c = clasificar(x);
                if (!c.equals("SMTP_ERROR")) return c;
            }
        }
        for (Throwable c = e; c != null; c = c.getCause()) {
            String n = c.getClass().getName();
            if (n.endsWith("AuthenticationFailedException")) return "SMTP_AUTENTICACION";
            if (c instanceof javax.net.ssl.SSLException || n.contains("SSLHandshake")) return "SMTP_TLS";
            if (n.endsWith("AddressException")) return "SMTP_DESTINATARIO";
            if (n.endsWith("SendFailedException")) return "SMTP_RECHAZADO"; // destinatario, relay o politica del proveedor
            if (c instanceof java.net.ConnectException || c instanceof java.net.UnknownHostException || n.endsWith("MailConnectException")) return "SMTP_CONEXION";
            if (c instanceof java.net.SocketTimeoutException) return "SMTP_TIEMPO_AGOTADO";
        }
        return "SMTP_ERROR";
    }
}
