package com.incidesec.backend.seguridad.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Bootstrap;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Jwt;
import com.incidesec.backend.seguridad.web.dto.Dtos.CrearUsuarioRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginRequest;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/** Ni contrasenas ni secretos deben poder llegar a logs o mensajes por un toString() o una excepcion. */
class FugasDeSecretosTest {

    private static final String CLAVE = "clave-super-secreta-123";
    private static final String SECRETO_JWT = "c2VjcmV0by1qd3QtZGUtcHJ1ZWJhLXNpbi11c28tcmVhbA==";

    @Test
    void toStringDeLasPeticionesOcultaLaContrasena() {
        assertFalse(new LoginRequest("e.example", null, "a@b.example", CLAVE).toString().contains(CLAVE));
        assertFalse(new CrearUsuarioRequest("a@b.example", "A", CLAVE, List.of()).toString().contains(CLAVE));
    }

    @Test
    void toStringDeLaConfiguracionOcultaSecretoYContrasenaDeBootstrap() {
        var base = PropsTest.props(SECRETO_JWT, 30, 15, 10, 1800);
        var props = new SeguridadProperties(new Jwt(SECRETO_JWT, SECRETO_JWT, 30), base.sesion(), base.cors(), base.login(), base.mfa(),
                new Bootstrap(true, "e.example", null, "Org", "a@b.example", "Admin", CLAVE), 12);
        String texto = props.toString();
        assertFalse(texto.contains(SECRETO_JWT));
        assertFalse(texto.contains(CLAVE));
    }

    @Test
    void elErrorInesperadoNoRegistraElMensajeDeLaExcepcionNiLaDevuelveAlCliente() {
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            var respuesta = new GlobalExceptionHandler()
                    .inesperado(new RuntimeException("password=" + CLAVE + " correo=a@b.example"));
            assertEquals(500, respuesta.getStatusCode().value());
            assertEquals("ERROR_INTERNO", respuesta.getBody().codigo());
            assertFalse(respuesta.getBody().mensaje().contains(CLAVE));

            assertTrue(appender.list.size() >= 1);
            for (ILoggingEvent ev : appender.list) {
                String todo = ev.getFormattedMessage() + ev.getThrowableProxy();
                assertFalse(todo.contains(CLAVE), "el log contiene la contrasena");
                assertFalse(todo.contains("a@b.example"), "el log contiene el correo");
                assertTrue(ev.getThrowableProxy() == null, "no se debe volcar la traza completa");
            }
        } finally {
            logger.detachAppender(appender);
        }
    }

}
