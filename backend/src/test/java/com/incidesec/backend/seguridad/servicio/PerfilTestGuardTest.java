package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class PerfilTestGuardTest {

    private PerfilTestGuard guardia(String baseEfectiva) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject("SELECT current_database()", String.class)).thenReturn(baseEfectiva);
        return new PerfilTestGuard(jdbc);
    }

    @Test
    void elPerfilTestSoloArrancaContraIncidesecTest() {
        assertDoesNotThrow(() -> guardia("Incidesec_test").run(null));
    }

    @Test
    void elPerfilTestAceptaUnaBaseDesechableDeReconstruccion() {
        assertDoesNotThrow(() -> guardia("incidesec_recon_a1b2c3d4").run(null));
    }

    @Test
    void elPerfilTestAbortaContraDevCualquierOtraBaseOMinusculas() {
        for (String otra : new String[] { "incidesec_dev", "incidesec_test", "postgres", "Incidesec_test_dev", "incidesec_staging", "incidesec_recon_abc", "incidesec_recon_abcdefghi", "INCIDESEC_RECON_abcd1234" }) {
            assertThrows(IllegalStateException.class, () -> guardia(otra).run(null), otra);
        }
    }
}
