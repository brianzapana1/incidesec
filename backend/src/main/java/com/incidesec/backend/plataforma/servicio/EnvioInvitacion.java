package com.incidesec.backend.plataforma.servicio;

import java.time.Duration;

import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** Envia la invitacion del ADMIN inicial. El enlace lleva el token en el FRAGMENTO (#): no viaja al servidor, a registros ni al Referer. */
public interface EnvioInvitacion {

    void enviar(String correo, String organizacion, String enlace, Duration vigencia);

    /** Misma ruta que el OTP: dominios privados por el SMTP propio (referencia de un solo uso, no pasa por la IA), el resto por el proveedor real; sin relay abierto. */
    static EnvioInvitacion porMailer(com.incidesec.backend.seguridad.mfa.MfaMailer mailer) {
        return (correo, organizacion, enlace, vigencia) -> {
            try {
                mailer.enviarTexto(correo, "IncideSec: active la cuenta de administrador de " + organizacion,
                        "Se registro la organizacion \"" + organizacion + "\" en IncideSec y usted figura como su administrador inicial.\n\n"
                                + "Para activar su cuenta abra este enlace y elija su contrasena (IncideSec nunca le enviara una contrasena):\n" + enlace
                                + "\n\nEl enlace vence en " + vigencia.toHours() + " horas y solo puede usarse una vez. Si no esperaba este mensaje, ignorelo.");
            } catch (com.incidesec.backend.seguridad.mfa.MfaEnvioException e) {
                throw new IllegalStateException("No se pudo entregar la invitacion (" + e.codigo() + ")"); // sin enlace ni destinatario
            }
        };
    }

    /** SMTP saliente existente (spring.mail.*, el mismo del OTP por correo). Los errores no incluyen el enlace ni el destinatario. */
    static EnvioInvitacion smtp(JavaMailSender sender, String remitente) {
        return (correo, organizacion, enlace, vigencia) -> {
            if (sender == null) throw new IllegalStateException("No hay servidor SMTP configurado");
            SimpleMailMessage m = new SimpleMailMessage();
            m.setFrom(remitente);
            m.setTo(correo);
            m.setSubject("IncideSec: active la cuenta de administrador de " + organizacion);
            m.setText("Se registro la organizacion \"" + organizacion + "\" en IncideSec y usted figura como su administrador inicial.\n\n"
                    + "Para activar su cuenta abra este enlace y elija su contrasena (IncideSec nunca le enviara una contrasena):\n" + enlace
                    + "\n\nEl enlace vence en " + vigencia.toHours() + " horas y solo puede usarse una vez. Si no esperaba este mensaje, ignorelo.");
            try {
                sender.send(m);
            } catch (RuntimeException e) {
                throw new IllegalStateException("No se pudo entregar la invitacion al servidor SMTP (" + e.getClass().getSimpleName() + ")");
            }
        };
    }
}
