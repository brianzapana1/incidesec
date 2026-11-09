package com.incidesec.backend.seguridad.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.servicio.TokenService;

class ProteccionCsrfTest {

    static final List<String> LISTA = List.of("http://localhost:5173", "https://app.incidesec.example");

    @Test
    void metodosSegurosNoExigenProteccion() {
        for (String m : List.of("GET", "HEAD", "OPTIONS", "TRACE", "get")) assertTrue(ProteccionCsrf.metodoSeguro(m), m);
        for (String m : List.of("POST", "PUT", "PATCH", "DELETE")) assertFalse(ProteccionCsrf.metodoSeguro(m), m);
    }

    @Test
    void originDebeEstarEnLaListaExacta() {
        assertTrue(ProteccionCsrf.origenPermitido("http://localhost:5173", null, LISTA));
        assertTrue(ProteccionCsrf.origenPermitido("https://app.incidesec.example", "https://evil.example/x", LISTA), "Origin manda sobre Referer");
        assertFalse(ProteccionCsrf.origenPermitido("https://evil.example", null, LISTA));
        assertFalse(ProteccionCsrf.origenPermitido("null", null, LISTA));
        assertFalse(ProteccionCsrf.origenPermitido("http://localhost:5174", null, LISTA));
        assertFalse(ProteccionCsrf.origenPermitido("https://app.incidesec.example.evil.com", null, LISTA));
        assertFalse(ProteccionCsrf.origenPermitido("http://localhost:5173/", null, LISTA));
    }

    @Test
    void sinOriginSeUsaElOrigenDelReferer() {
        assertTrue(ProteccionCsrf.origenPermitido(null, "http://localhost:5173/pagina?x=1", LISTA));
        assertTrue(ProteccionCsrf.origenPermitido("", "https://APP.incidesec.example/a", LISTA));
        assertFalse(ProteccionCsrf.origenPermitido(null, "https://evil.example/http://localhost:5173/", LISTA));
        assertFalse(ProteccionCsrf.origenPermitido(null, "no es uri %%", LISTA));
        assertFalse(ProteccionCsrf.origenPermitido(null, "/relativo", LISTA));
    }

    @Test
    void sinOriginNiRefererSeRechaza() {
        assertFalse(ProteccionCsrf.origenPermitido(null, null, LISTA));
        assertFalse(ProteccionCsrf.origenPermitido(" ", " ", LISTA));
    }

    @Test
    void elTokenCsrfEstaLigadoALaSesionYEsDeterminista() {
        String s1 = TokenService.generar(), s2 = TokenService.generar();
        assertEquals(ProteccionCsrf.token(s1), ProteccionCsrf.token(s1));
        assertNotEquals(ProteccionCsrf.token(s1), ProteccionCsrf.token(s2));
        assertNotEquals(s1, ProteccionCsrf.token(s1));
        assertTrue(ProteccionCsrf.valido(ProteccionCsrf.token(s1), s1));
        assertFalse(ProteccionCsrf.valido(ProteccionCsrf.token(s2), s1), "token de otra sesion");
        assertFalse(ProteccionCsrf.valido(null, s1));
        assertFalse(ProteccionCsrf.valido("", s1));
        assertFalse(ProteccionCsrf.valido(s1, s1), "el token de sesion no sirve como token CSRF");
    }
}
