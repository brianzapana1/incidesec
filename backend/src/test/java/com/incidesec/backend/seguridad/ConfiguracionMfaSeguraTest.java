package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.Test;

/**
 * Los valores POR DEFECTO de application.properties deben ser los seguros: MFA apagado (se habilita solo por configuracion local de
 * laboratorio), claves vacias (solo por entorno) y SMTP con STARTTLS obligatorio. Tambien: los scripts no guardan secretos en el repositorio.
 */
class ConfiguracionMfaSeguraTest {

    private static Properties props() throws Exception {
        Properties p = new Properties();
        try (InputStream in = ConfiguracionMfaSeguraTest.class.getResourceAsStream("/application.properties")) {
            p.load(in);
        }
        return p;
    }

    @Test
    void mfaVieneApagadoYSinClavesPorDefecto() throws Exception {
        Properties p = props();
        assertEquals("false", p.getProperty("incidesec.seguridad.mfa.totp-disponible"));
        assertEquals("false", p.getProperty("incidesec.seguridad.mfa.correo-disponible"));
        assertEquals("${INCIDESEC_MFA_SECRET:}", p.getProperty("incidesec.mfa.secret")); // solo por entorno, sin valor por defecto
        assertEquals("${INCIDESEC_MFA_TOTP_KEY:}", p.getProperty("incidesec.mfa.totp-key"));
    }

    @Test
    void elSmtpSalienteExigeStarttlsAutenticacionYVerificaElServidor() throws Exception {
        Properties p = props();
        String base = "spring.mail.properties.mail.smtp.";
        assertEquals("true", p.getProperty(base + "starttls.required"));
        assertEquals("true", p.getProperty(base + "starttls.enable"));
        assertEquals("true", p.getProperty(base + "auth"));
        assertEquals("true", p.getProperty(base + "ssl.checkserveridentity"));
        assertEquals("TLSv1.2 TLSv1.3", p.getProperty(base + "ssl.protocols"));
        assertTrue(Integer.parseInt(p.getProperty(base + "timeout")) <= 10000 && Integer.parseInt(p.getProperty(base + "connectiontimeout")) <= 10000);
        assertTrue(p.getProperty("spring.mail.host") == null, "el emisor solo existe si se define SPRING_MAIL_HOST");
    }

    @Test
    void elScriptDeLaboratorioNoLlevaSecretosNiActivaMfaObligatorio() throws Exception {
        String s = Files.readString(Path.of("scripts", "mfa-lab.ps1"));
        assertTrue(s.contains("ConvertFrom-SecureString") && s.contains("LOCALAPPDATA"));
        assertTrue(!s.matches("(?s).*[A-Za-z0-9+/]{43}=.*"), "no debe haber claves Base64 literales");
        // el script solo maneja claves: no toca politicas de la base ni la bandera de MFA obligatorio
        String bajo = s.toLowerCase();
        assertTrue(!bajo.contains("mfa_obligatorio") && !bajo.contains("politicas_autenticacion") && !bajo.contains("update ") && !bajo.contains("psql"), "el script no toca politicas");
        String i = Files.readString(Path.of("scripts", "iniciar.ps1"));
        assertTrue(i.contains("if ($Totp -and $Modo -ne 'lab')"), "-Totp solo existe en modo lab");
        // TOTP por defecto SOLO en lab (perfil test): dev nunca lo habilita; la continuidad estricta acompana al TOTP.
        assertTrue(i.contains("$conTotp = $Modo -eq 'lab' -and -not $SinTotp"), "TOTP por defecto solo en lab");
        assertTrue(i.contains("INCIDESEC_SEGURIDAD_MFA_DOMINIOS_CONTINUIDAD"));
        assertTrue(!i.toLowerCase().contains("mfa_obligatorio"), "el arranque no toca la politica de MFA obligatorio");
    }
}
