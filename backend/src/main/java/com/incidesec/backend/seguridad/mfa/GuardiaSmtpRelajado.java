package com.incidesec.backend.seguridad.mfa;

import java.util.Locale;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * El SMTP de laboratorio (Mailpit en esta misma maquina) relaja tres cosas: confia en su certificado autofirmado
 * (mail.smtp.ssl.trust), no autentica (mail.smtp.auth=false) y/o no exige STARTTLS. Eso solo es aceptable contra loopback:
 * si alguna de esas relajaciones esta activa y el servidor SMTP NO es localhost/127.0.0.1/::1, el arranque FALLA, de modo que
 * el codigo de verificacion jamas viaje sin identidad verificada por la red hacia un proveedor real.
 * Un proveedor real usa los valores por defecto de application.properties (STARTTLS obligatorio, autenticacion y verificacion de identidad).
 */
@Component
public class GuardiaSmtpRelajado {

    public GuardiaSmtpRelajado(Environment env) {
        verificar(env.getProperty("spring.mail.host"),
                env.getProperty("spring.mail.properties.mail.smtp.ssl.trust"),
                env.getProperty("spring.mail.properties.mail.smtp.auth", "true"),
                env.getProperty("spring.mail.properties.mail.smtp.starttls.required", "true"),
                env.getProperty("spring.mail.properties.mail.smtp.ssl.enable", "false"));
        verificarIdentidad(env.getProperty("spring.mail.host"), env.getProperty("spring.mail.properties.mail.smtp.ssl.checkserveridentity", "true"));
    }

    /** Sin verificacion del nombre del servidor, un SMTP real podria suplantarse y recibir los codigos y la clave SMTP (auditoria M1). */
    static void verificarIdentidad(String host, String checkServerIdentity) {
        if (host == null || host.isBlank() || esLoopback(host)) return;
        if ("false".equalsIgnoreCase(checkServerIdentity)) {
            throw new IllegalStateException("mail.smtp.ssl.checkserveridentity=false solo se permite contra localhost: un SMTP real exige verificar la identidad del servidor.");
        }
    }

    static void verificar(String host, String trust, String auth, String starttlsRequerido, String tlsImplicito) {
        if (host == null || host.isBlank()) return; // sin SMTP configurado no hay nada que relajar
        boolean relajado = (trust != null && !trust.isBlank()) || "false".equalsIgnoreCase(auth) || ("false".equalsIgnoreCase(starttlsRequerido) && !"true".equalsIgnoreCase(tlsImplicito)); // con TLS implicito (465) STARTTLS no aplica
        if (relajado && !esLoopback(host)) {
            throw new IllegalStateException("La configuracion SMTP relajada (sin autenticacion, sin STARTTLS obligatorio o con certificado de confianza fijo) "
                    + "solo se permite contra localhost. Para un proveedor real use STARTTLS obligatorio, autenticacion y verificacion de identidad.");
        }
    }

    private static boolean esLoopback(String host) {
        String h = host.trim().toLowerCase(Locale.ROOT);
        return h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1") || h.equals("[::1]");
    }
}
