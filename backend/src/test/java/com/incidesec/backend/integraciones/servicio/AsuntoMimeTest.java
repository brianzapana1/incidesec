package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** El asunto llega al backend en ASCII (palabras codificadas RFC 2047) y se guarda en Unicode: tildes y enie del espanol intactas. */
class AsuntoMimeTest {

    @Test
    void decodificaUtf8Base64YQuotedPrintable() {
        assertEquals("Reuni\u00f3n", CorreoNormalizador.decodificarMime("=?UTF-8?B?UmV1bmnDs24=?="));
        assertEquals("Reuni\u00f3n", CorreoNormalizador.decodificarMime("=?UTF-8?Q?Reuni=C3=B3n?="));
        assertEquals("Prueba \u00f1 uno", CorreoNormalizador.decodificarMime("=?ISO-8859-1?Q?Prueba_=F1_uno?="));
    }

    @Test
    void loQueNoEstaCodificadoOEsInvalidoSeConserva() {
        assertEquals("Reunion de seguimiento", CorreoNormalizador.decodificarMime("Reunion de seguimiento"));
        assertEquals("=?UTF-99?B?xxx?=", CorreoNormalizador.decodificarMime("=?UTF-99?B?xxx?="));
        assertNull(CorreoNormalizador.decodificarMime(null));
    }
}
