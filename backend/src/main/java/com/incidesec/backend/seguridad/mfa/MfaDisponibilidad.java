package com.incidesec.backend.seguridad.mfa;

import java.util.Base64;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.config.JwtConfig;
import com.incidesec.backend.seguridad.config.SeguridadProperties;

/**
 * UNICA fuente de disponibilidad de los metodos de segundo factor por despliegue. Un metodo esta disponible solo si su
 * bandera (incidesec.seguridad.mfa.totp-disponible / correo-disponible) esta activa Y sus requisitos reales se cumplen;
 * si la bandera esta activa y falta un requisito, el arranque FALLA con un mensaje claro (nunca con el valor de la clave).
 * Con las banderas apagadas no se exige ninguna clave y las operaciones MFA responden 409 MFA_NO_DISPONIBLE.
 */
@Component
public class MfaDisponibilidad {

    private final boolean totp;
    private final boolean correo;
    private final SecretKey claveHmac;
    private final SecretKey claveTotp;

    public MfaDisponibilidad(SeguridadProperties props, ObjectProvider<JavaMailSender> mail,
            @Value("${incidesec.seguridad.mfa.totp-disponible:false}") boolean totp,
            @Value("${incidesec.seguridad.mfa.correo-disponible:false}") boolean correo) {
        this.totp = totp;
        this.correo = correo;
        String secreto = props.mfa().secret();
        String jwt = String.valueOf(props.jwt().secret()).trim();
        if (totp || correo) {
            this.claveHmac = JwtConfig.claveDesdeBase64(secreto, "INCIDESEC_MFA_SECRET");
            if (secreto.trim().equals(jwt)) {
                throw new IllegalStateException("INCIDESEC_MFA_SECRET debe ser distinta de INCIDESEC_JWT_SECRET.");
            }
        } else {
            this.claveHmac = null;
        }
        if (totp) {
            String k = props.mfa().totpKey();
            byte[] bytes = JwtConfig.claveDesdeBase64(k, "INCIDESEC_MFA_TOTP_KEY").getEncoded();
            if (bytes.length != 32) {
                throw new IllegalStateException("INCIDESEC_MFA_TOTP_KEY debe decodificar a exactamente 32 bytes (AES-256).");
            }
            if (k.trim().equals(jwt) || k.trim().equals(secreto.trim())) {
                throw new IllegalStateException("INCIDESEC_MFA_TOTP_KEY debe ser distinta de INCIDESEC_JWT_SECRET y de INCIDESEC_MFA_SECRET.");
            }
            this.claveTotp = new SecretKeySpec(Base64.getDecoder().decode(k.trim()), "AES");
        } else {
            this.claveTotp = null;
        }
        if (correo && mail.getIfAvailable() == null) {
            throw new IllegalStateException("MFA por correo disponible pero no hay SMTP saliente configurado: defina SPRING_MAIL_HOST (y SPRING_MAIL_PORT).");
        }
    }

    public boolean totp() {
        return totp;
    }

    public boolean correo() {
        return correo;
    }

    public boolean alguno() {
        return totp || correo;
    }

    /** Clave HMAC (codigos de correo y de recuperacion). Solo existe si algun metodo esta disponible. */
    SecretKey claveHmac() {
        return claveHmac;
    }

    /** Clave AES-256 del secreto TOTP. Solo existe si TOTP esta disponible. */
    SecretKey claveTotp() {
        return claveTotp;
    }
}
