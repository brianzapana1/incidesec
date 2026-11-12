package com.incidesec.backend.seguridad.mfa;

import java.util.Base64;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.config.SeguridadProperties;

/**
 * UNICA fuente de disponibilidad de los metodos de segundo factor por despliegue. Un metodo esta disponible solo si su
 * bandera (incidesec.seguridad.mfa.totp-disponible / correo-disponible) esta activa Y sus requisitos reales se cumplen;
 * si la bandera esta activa y falta un requisito, el arranque FALLA con un mensaje claro (nunca con el valor de la clave).
 * Con las banderas apagadas no se exige ninguna clave y las operaciones MFA responden 409 MFA_NO_DISPONIBLE.
 * Las dos claves (INCIDESEC_MFA_SECRET y INCIDESEC_MFA_TOTP_KEY) deben ser validas y distintas entre si.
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
        if (totp || correo) {
            this.claveHmac = claveDesdeBase64(secreto, "INCIDESEC_MFA_SECRET");
        } else {
            this.claveHmac = null;
        }
        if (totp) {
            String k = props.mfa().totpKey();
            byte[] bytes = claveDesdeBase64(k, "INCIDESEC_MFA_TOTP_KEY").getEncoded();
            if (bytes.length != 32) {
                throw new IllegalStateException("INCIDESEC_MFA_TOTP_KEY debe decodificar a exactamente 32 bytes (AES-256).");
            }
            if (k.trim().equals(secreto.trim())) {
                throw new IllegalStateException("INCIDESEC_MFA_TOTP_KEY debe ser distinta de INCIDESEC_MFA_SECRET.");
            }
            this.claveTotp = new SecretKeySpec(Base64.getDecoder().decode(k.trim()), "AES");
        } else {
            this.claveTotp = null;
        }
        if (correo && mail.getIfAvailable() == null) {
            throw new IllegalStateException("MFA por correo disponible pero no hay SMTP saliente configurado: defina SPRING_MAIL_HOST (y SPRING_MAIL_PORT).");
        }
    }

    /** Rechaza clave ausente, no Base64, menor de 32 bytes o degenerada (bytes repetidos / periodo corto). */
    public static SecretKey claveDesdeBase64(String base64, String nombre) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException("Falta " + nombre + " (Base64 de >= 32 bytes aleatorios).");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(nombre + " no es Base64 valido.");
        }
        if (bytes.length < 32) {
            throw new IllegalStateException(nombre + " debe decodificar a al menos 32 bytes.");
        }
        boolean[] vistos = new boolean[256];
        int distintos = 0;
        for (byte b : bytes) {
            if (!vistos[b & 0xff]) {
                vistos[b & 0xff] = true;
                distintos++;
            }
        }
        if (distintos < 8) {
            throw new IllegalStateException(nombre + " es degenerado (muy pocos valores distintos): genere uno aleatorio.");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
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

    /** Codigo del fallo de VerificacionSmtp al arrancar (null = verificado, captura local o sin verificar todavia). */
    private volatile String fallaSmtp;

    /**
     * SMTP real configurado pero rechazado al arrancar (credencial, TLS, conexion): se dejan de OFRECER e INSCRIBIR factores de correo.
     * correo() NO cambia: un factor de correo ya activo sigue exigiendose en el login y falla cerrado (MFA_ENVIO_FALLIDO); apagarlo
     * del todo haria que esas cuentas entraran solo con contrasena. Nunca se cambia a Mailpit.
     */
    void smtpNoVerificado(String codigo) {
        this.fallaSmtp = codigo;
    }

    /** El correo puede ofrecerse e inscribirse: el despliegue lo habilita y el SMTP no fue rechazado al arrancar. */
    public boolean correoInscribible() {
        return correo && fallaSmtp == null;
    }

    public String fallaSmtp() {
        return fallaSmtp;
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
