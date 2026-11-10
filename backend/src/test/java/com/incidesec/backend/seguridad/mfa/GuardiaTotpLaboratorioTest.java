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
}
