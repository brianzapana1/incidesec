package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class GuardiaTotpLaboratorioTest {

    @Test
    void totpSoloSePermiteEnElPerfilDeLaboratorio() {
        assertDoesNotThrow(() -> GuardiaTotpLaboratorio.verificar(false, false)); // apagado: cualquier perfil
        assertDoesNotThrow(() -> GuardiaTotpLaboratorio.verificar(false, true));
        assertDoesNotThrow(() -> GuardiaTotpLaboratorio.verificar(true, true));
        assertThrows(IllegalStateException.class, () -> GuardiaTotpLaboratorio.verificar(true, false));
    }

    @Test
    void conEntornoRealElPerfilTestLoAutorizaYOtrosPerfilesNo() {
        MockEnvironment lab = new MockEnvironment();
        lab.setActiveProfiles("test");
        assertDoesNotThrow(() -> new GuardiaTotpLaboratorio(lab, true));
        assertThrows(IllegalStateException.class, () -> new GuardiaTotpLaboratorio(new MockEnvironment(), true)); // perfil por defecto (dev)
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class, () -> new GuardiaTotpLaboratorio(prod, true));
        assertDoesNotThrow(() -> new GuardiaTotpLaboratorio(prod, false));
    }

    @Test
    void stagingSoloConAutorizacionExplicitaCookieSecureYSinModoLocal() {
        MockEnvironment staging = new MockEnvironment();
        staging.setActiveProfiles("staging");
        assertThrows(IllegalStateException.class, () -> new GuardiaTotpLaboratorio(staging, true)); // sin autorizacion
        staging.setProperty("incidesec.seguridad.mfa.totp-autorizado-staging", "true");
        assertDoesNotThrow(() -> new GuardiaTotpLaboratorio(staging, true));
        staging.setProperty("incidesec.sesion.cookie.secure", "false");
        assertThrows(IllegalStateException.class, () -> new GuardiaTotpLaboratorio(staging, true));
        staging.setProperty("incidesec.sesion.cookie.secure", "true");
        staging.setProperty("incidesec.sesion.modo-local", "true");
        assertThrows(IllegalStateException.class, () -> new GuardiaTotpLaboratorio(staging, true));
        MockEnvironment ambos = new MockEnvironment(); // test + staging nunca (aunque TOTP este apagado)
        ambos.setActiveProfiles("test", "staging");
        assertThrows(IllegalStateException.class, () -> new GuardiaTotpLaboratorio(ambos, false));
        MockEnvironment prod = new MockEnvironment(); // la autorizacion no vale fuera de staging
        prod.setActiveProfiles("prod");
        prod.setProperty("incidesec.seguridad.mfa.totp-autorizado-staging", "true");
        assertThrows(IllegalStateException.class, () -> new GuardiaTotpLaboratorio(prod, true));
    }
}
