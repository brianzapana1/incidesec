package com.incidesec.backend.seguridad.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import com.incidesec.backend.seguridad.PropsTest;

class SecurityConfigTest {

    @Test
    void aceptaOrigenesExactosHttpsYLocalhost() {
        assertDoesNotThrow(() -> SecurityConfig.validarOrigenes(
                List.of("https://app.incidesec.bo", "http://localhost:5173", "http://127.0.0.1:3000", "https://panel.example.com:8443")));
    }

    @Test
    void rechazaComodinesRutasYHttpNoLocal() {
        for (String malo : List.of("*", "https://*.incidesec.bo", "null", "", " ", "http://app.incidesec.bo",
                "https://app.incidesec.bo/ruta", "https://app.incidesec.bo*", "ftp://x.example", "https://", "javascript:alert(1)")) {
            assertThrows(IllegalStateException.class, () -> SecurityConfig.validarOrigenes(List.of(malo)), "debia rechazar: " + malo);
        }
    }

    @Test
    void unSoloOrigenMaloInvalidaTodaLaLista() {
        assertThrows(IllegalStateException.class,
                () -> SecurityConfig.validarOrigenes(List.of("https://ok.example.com", "*")));
    }

    @Test
    void bcryptBaratoSoloSePermiteConElPerfilTest() {
        var config = new SecurityConfig();
        var props = PropsTest.props(); // bcryptStrength = 4
        var env = new MockEnvironment();
        env.setActiveProfiles("test");
        assertDoesNotThrow(() -> config.passwordEncoder(props, env));
    }

    @Test
    void sinPerfilTestElCostoBajoDeBcryptImpideArrancar() {
        var config = new SecurityConfig();
        assertThrows(IllegalStateException.class, () -> config.passwordEncoder(PropsTest.props(), new MockEnvironment()));
    }
}
