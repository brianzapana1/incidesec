package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.ClavesSecretas;

class ClavesSecretasTest {

    @Test
    void detectaNombresConApariencia() {
        for (String n : new String[] {"password", "Password", "dbPassword", "user_passwd", "pwd", "apiKey", "api_key", "api-key", "APIKEY",
                "secret", "clientSecret", "secretKey", "token", "authToken", "access_token", "Authorization", "bearer", "credentials",
                "privateKey", "private_key", "clave_secreta", "claveSecreta", "claveApi", "contrasena", "contrasenaActual", "cookie",
                "sessionId", "sesion_id", "llave", "jwt", "a\npassword", "DBPassword", "SMTPPassword", "APIToken", "APISecret", "ACCESSKEY",
                "contraseña", "Contraseña", "credenciales", "credencial_api", "clave", "Clave", "CLAVE", "claveAcceso", "clave_acceso", "key", "passphrase",
                // concatenados, mayusculas sin separador, palabras partidas y evasiones unicode (hallazgo A3 de la auditoria)
                "dbpassword", "clientsecret", "accesstoken", "apisecret", "clavesecreta", "SESSIONID", "APISECRET", "PassWord", "passWd",
                "pass_word", "pass-word", "pаssword", "ｐａｓｓｗｏｒｄ", "pass​word", "a".repeat(101)}) {
            assertTrue(ClavesSecretas.parece(n), n);
        }
    }

    @Test
    void aceptaIdentificadoresLegitimos() {
        for (String n : new String[] {"sesionesMaximas", "sesiones_maximas", "SesionesMaximas", "indice", "intervalo", "agent_id", "rule_level", "keyword",
                "monkey", "tokenizer_mode_x".replace("tokenizer", "modo"), "hostname", "sessions", "regla", "nivel", ""}) {
            assertFalse(ClavesSecretas.parece(n), n);
        }
        assertFalse(ClavesSecretas.parece(null));
    }
}
