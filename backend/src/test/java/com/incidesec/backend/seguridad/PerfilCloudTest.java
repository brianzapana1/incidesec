package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.Properties;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/** Perfil cloud (application-cloud.properties) leido como lo lee Spring: las barras invertidas de la expresion de proxies de confianza deben sobrevivir al formato .properties. */
class PerfilCloudTest {

    private Properties cargar() throws Exception {
        Properties p = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application-cloud.properties")) {
            p.load(in);
        }
        return p;
    }

    @Test
    void proxiesDeConfianza_soloRedPrivadaYLoopback_sinDepenerDeEscapesPerdidos() throws Exception {
        Pattern re = Pattern.compile(cargar().getProperty("server.tomcat.remoteip.internal-proxies"));
        for (String ok : new String[] { "127.0.0.1", "0:0:0:0:0:0:0:1", "10.201.3.4", "172.16.0.9", "172.31.255.1", "192.168.1.20" }) {
            assertTrue(re.matcher(ok).matches(), ok);
        }
        for (String no : new String[] { "8.8.8.8", "11.0.0.1", "172.32.0.1", "1270.0.0.1", "127x0x0x1", "203.0.113.9" }) {
            assertFalse(re.matcher(no).matches(), no);
        }
    }

    @Test
    void perfilCloud_arrancaConLoSeguro() throws Exception {
        Properties p = cargar();
        assertEquals("true", p.getProperty("incidesec.sesion.cookie.secure"));
        assertEquals("false", p.getProperty("incidesec.sesion.modo-local"));
        assertEquals("false", p.getProperty("incidesec.sesion.bearer-habilitado"));
        assertEquals("never", p.getProperty("server.error.include-stacktrace"));
        assertEquals("true", p.getProperty("incidesec.web.spa.habilitada"));
        assertEquals("true", p.getProperty("incidesec.evidencias.efimero"));
    }
}
