package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.incidesec.backend.seguridad.PropsTest;

class BootstrapRunnerTest {

    BootstrapService servicio = mock(BootstrapService.class);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);

    private BootstrapRunner runner() {
        return new BootstrapRunner(servicio, PropsTest.props(15, 10), jdbc);
    }

    @Test
    void aborta_sinEscribirNada_siLaBaseEfectivaEsIncidesecDev() {
        when(jdbc.queryForObject("SELECT current_database()", String.class)).thenReturn("incidesec_dev");
        assertThrows(IllegalStateException.class, () -> runner().run(null));
        verify(servicio, never()).ejecutar(any());
    }

    @Test
    void laComparacionDeNombreDistingueMayusculas() {
        when(jdbc.queryForObject("SELECT current_database()", String.class)).thenReturn("incidesec_test");
        assertThrows(IllegalStateException.class, () -> runner().run(null));
        verify(servicio, never()).ejecutar(any());
    }

    @Test
    void staging_seAceptaSoloConSuNombreExacto() {
        when(jdbc.queryForObject("SELECT current_database()", String.class)).thenReturn("incidesec_staging");
        runner().run(null);
        verify(servicio).ejecutar(any());
        for (String otra : new String[] { "Incidesec_staging", "incidesec_staging2", "postgres", "incidesec_prod" }) {
            BootstrapService s = mock(BootstrapService.class);
            when(jdbc.queryForObject("SELECT current_database()", String.class)).thenReturn(otra);
            assertThrows(IllegalStateException.class, () -> new BootstrapRunner(s, PropsTest.props(15, 10), jdbc).run(null));
            verify(s, never()).ejecutar(any());
        }
    }

    @Test
    void ejecutaSoloSiLaBaseEfectivaCoincideExactamente() {
        when(jdbc.queryForObject("SELECT current_database()", String.class)).thenReturn("Incidesec_test");
        runner().run(null);
        verify(servicio).ejecutar(any());
    }
}
