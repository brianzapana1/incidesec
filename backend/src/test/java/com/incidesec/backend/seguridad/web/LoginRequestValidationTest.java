package com.incidesec.backend.seguridad.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.web.dto.Dtos.LoginRequest;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

class LoginRequestValidationTest {

    private static final ValidatorFactory FABRICA = Validation.buildDefaultValidatorFactory();

    @AfterAll
    static void cerrar() {
        FABRICA.close();
    }

    private static int errores(LoginRequest r) {
        return FABRICA.getValidator().validate(r).size();
    }

    @Test
    void aceptaDominioOUuidPeroNoAmbosNiNinguno() {
        assertEquals(0, errores(new LoginRequest("empresa.example", null, "a@b.example", "x")));
        assertEquals(0, errores(new LoginRequest(null, UUID.randomUUID(), "a@b.example", "x")));
        assertEquals(1, errores(new LoginRequest("empresa.example", UUID.randomUUID(), "a@b.example", "x")));
        assertEquals(1, errores(new LoginRequest(null, null, "a@b.example", "x")));
        assertEquals(1, errores(new LoginRequest("  ", null, "a@b.example", "x")));
    }

    @Test
    void exigeCorreoYPasswordNoVaciosYConLimite() {
        assertTrue(errores(new LoginRequest("e.example", null, " ", "x")) > 0);
        assertTrue(errores(new LoginRequest("e.example", null, "a@b.example", "")) > 0);
        assertTrue(errores(new LoginRequest("e.example", null, "a@b.example", "x".repeat(129))) > 0);
        assertTrue(errores(new LoginRequest("e.example", null, "a".repeat(321), "x")) > 0);
    }
}
