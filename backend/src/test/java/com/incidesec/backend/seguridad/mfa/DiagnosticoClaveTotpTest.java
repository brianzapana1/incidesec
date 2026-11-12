package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** Continuidad estricta de la clave TOTP solo para las organizaciones de laboratorio del estudiante (iniciar.ps1 lab). */
class DiagnosticoClaveTotpTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);

    @Test
    void factoresDeLasOrganizacionesProtegidasConOtraClaveAbortanSinTocarNada() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class), anyString())).thenReturn(2);
        var d = new DiagnosticoClaveTotp(null, jdbc, null, List.of(" Lab-Brian-A.example ", "lab-brian-b.example"));
        IllegalStateException e = assertThrows(IllegalStateException.class, d::exigirContinuidad);
        assertTrue(e.getMessage().contains("2 factor(es)") && e.getMessage().contains("lab-brian-a.example") && e.getMessage().contains("Importar"));
        verify(jdbc, never()).update(anyString(), any(Object[].class)); // diagnostico de solo lectura
    }

    @Test
    void sinFactoresDistintosOSinDominiosConfiguradosNoAborta() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class), anyString())).thenReturn(0);
        assertDoesNotThrow(() -> new DiagnosticoClaveTotp(null, jdbc, null, List.of("lab-brian-a.example")).exigirContinuidad());
        JdbcTemplate sinUso = mock(JdbcTemplate.class);
        assertDoesNotThrow(() -> new DiagnosticoClaveTotp(null, sinUso, null, List.of()).exigirContinuidad());
        verify(sinUso, never()).queryForObject(anyString(), eq(Integer.class), any(Object[].class), anyString());
    }
}
