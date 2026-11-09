package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;

import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Bootstrap;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Cors;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Jwt;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Login;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Mfa;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Sesion;

/** Reglas de arranque: banderas apagadas no exigen nada; encendidas exigen claves validas y distintas. */
class MfaDisponibilidadTest {

    private static String clave(int bytes) {
        byte[] k = new byte[bytes];
        new SecureRandom().nextBytes(k);
        return Base64.getEncoder().encodeToString(k);
    }

    private static SeguridadProperties props(String jwt, String secreto, String totpKey) {
        return new SeguridadProperties(new Jwt(jwt, null, 30), new Sesion(1800, false, 30), new Cors(List.of()),
                new Login(5, 20, 15, 10000, 30, 100), new Mfa(secreto, totpKey, 10, 5, 3, 30, "n@x.test"),
                new Bootstrap(false, null, null, null, null, null, null), 4);
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<JavaMailSender> correo(boolean hay) {
        ObjectProvider<JavaMailSender> p = mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(hay ? mock(JavaMailSender.class) : null);
        return p;
    }

    @Test
    void conBanderasApagadasNoExigeClavesNiSmtp() {
        MfaDisponibilidad d = new MfaDisponibilidad(props(clave(32), null, null), correo(false), false, false);
        assertFalse(d.totp());
        assertFalse(d.correo());
        assertFalse(d.alguno());
    }

    @Test
    void totpExigeClaveDe32BytesDistintaDeLasDemas() {
        String jwt = clave(32), mfa = clave(32), totp = clave(32);
        assertTrue(new MfaDisponibilidad(props(jwt, mfa, totp), correo(false), true, false).totp());
        IllegalStateException sinClave = assertThrows(IllegalStateException.class,
                () -> new MfaDisponibilidad(props(jwt, mfa, ""), correo(false), true, false));
        assertTrue(sinClave.getMessage().contains("INCIDESEC_MFA_TOTP_KEY"));
        assertThrows(IllegalStateException.class, () -> new MfaDisponibilidad(props(jwt, mfa, clave(48)), correo(false), true, false), "no son 32 bytes");
        assertThrows(IllegalStateException.class, () -> new MfaDisponibilidad(props(jwt, mfa, clave(16)), correo(false), true, false));
        assertThrows(IllegalStateException.class, () -> new MfaDisponibilidad(props(jwt, mfa, "no-es-base64!!"), correo(false), true, false));
        assertThrows(IllegalStateException.class, () -> new MfaDisponibilidad(props(jwt, mfa, jwt), correo(false), true, false), "igual a la clave JWT");
        assertThrows(IllegalStateException.class, () -> new MfaDisponibilidad(props(jwt, mfa, mfa), correo(false), true, false), "igual a MFA_SECRET");
        assertThrows(IllegalStateException.class, () -> new MfaDisponibilidad(props(jwt, jwt, totp), correo(false), true, false), "MFA_SECRET igual a JWT");
    }

    @Test
    void correoExigeSecretoValidoYUnJavaMailSenderReal() {
        String jwt = clave(32), mfa = clave(32);
        assertTrue(new MfaDisponibilidad(props(jwt, mfa, null), correo(true), false, true).correo());
        assertThrows(IllegalStateException.class, () -> new MfaDisponibilidad(props(jwt, mfa, null), correo(false), false, true), "sin SMTP");
        assertThrows(IllegalStateException.class, () -> new MfaDisponibilidad(props(jwt, "", null), correo(true), false, true), "sin secreto");
    }

    @Test
    void elMensajeDeErrorNuncaContieneLaClave() {
        String jwt = clave(32), mfa = clave(32), mala = clave(16);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> new MfaDisponibilidad(props(jwt, mfa, mala), correo(false), true, false));
        assertFalse(e.getMessage().contains(mala));
    }

    @Test
    void hmacDeCodigosEstaLigadoAlDesafioYALaClave() {
        String jwt = clave(32);
        MfaCripto a = new MfaCripto(new MfaDisponibilidad(props(jwt, clave(32), null), correo(true), false, true));
        MfaCripto otraClave = new MfaCripto(new MfaDisponibilidad(props(jwt, clave(32), null), correo(true), false, true));
        UUID d = UUID.randomUUID();
        assertEquals(a.hashCodigoCorreo(d, "123456"), a.hashCodigoCorreo(d, "123456"));
        assertNotEquals(a.hashCodigoCorreo(d, "123456"), a.hashCodigoCorreo(UUID.randomUUID(), "123456"));
        assertNotEquals(a.hashCodigoCorreo(d, "123456"), a.hashCodigoCorreo(d, "123457"));
        assertNotEquals(a.hashCodigoCorreo(d, "123456"), otraClave.hashCodigoCorreo(d, "123456"));
        assertEquals(a.hashRecuperacion("abcde-fghij"), a.hashRecuperacion("ABCDEFGHIJ"));
        assertNotEquals(a.relleno(), a.relleno());
        assertFalse(a.hashCodigoCorreo(d, "123456").contains("123456"));
    }
}
