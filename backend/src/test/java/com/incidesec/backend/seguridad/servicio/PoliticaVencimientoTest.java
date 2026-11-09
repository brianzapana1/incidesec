package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion;

class PoliticaVencimientoTest {

    static final ZoneId LA_PAZ = ZoneId.of("America/La_Paz");
    static final ZoneId UTC = ZoneId.of("UTC");

    private static Instant en(int a, int m, int d, int h, ZoneId z) {
        return ZonedDateTime.of(a, m, d, h, 0, 0, 0, z).toInstant();
    }

    @Test
    void unMesDesdeFinDeMesUsaElUltimoDiaDelMesSiguiente() {
        assertEquals(en(2027, 2, 28, 10, UTC), PoliticaVencimiento.fechaVencimiento(en(2027, 1, 31, 10, UTC), 1, "MESES", UTC));
        assertEquals(en(2028, 2, 29, 10, UTC), PoliticaVencimiento.fechaVencimiento(en(2028, 1, 31, 10, UTC), 1, "MESES", UTC)); // bisiesto
    }

    @Test
    void unAnioDesdeBisiestoCaeEl28DeFebrero() {
        assertEquals(en(2029, 2, 28, 8, UTC), PoliticaVencimiento.fechaVencimiento(en(2028, 2, 29, 8, UTC), 1, "ANIOS", UTC));
    }

    @Test
    void diasSumaDiasCalendarioEnLaZonaDeLaOrganizacion() {
        assertEquals(en(2026, 12, 9, 12, LA_PAZ), PoliticaVencimiento.fechaVencimiento(en(2026, 11, 9, 12, LA_PAZ), 30, "DIAS", LA_PAZ));
    }

    @Test
    void laZonaCambiaElDiaCalendarioDeLaBase() {
        // 31 ene 23:30 en La Paz (UTC-4) ya es 1 feb en UTC: +1 mes da fechas locales distintas (28 feb vs 1 mar).
        Instant base = ZonedDateTime.of(2027, 1, 31, 23, 30, 0, 0, LA_PAZ).toInstant();
        assertEquals(ZonedDateTime.of(2027, 2, 28, 23, 30, 0, 0, LA_PAZ).toInstant(), PoliticaVencimiento.fechaVencimiento(base, 1, "MESES", LA_PAZ));
        assertEquals(ZonedDateTime.of(2027, 3, 1, 3, 30, 0, 0, UTC).toInstant(), PoliticaVencimiento.fechaVencimiento(base, 1, "MESES", UTC));
    }

    @Test
    void unaDiaEnZonaConHorarioDeVeranoConservaLaHoraLocal() {
        ZoneId ny = ZoneId.of("America/New_York");
        Instant base = en(2027, 3, 13, 12, ny); // el 14 de marzo de 2027 adelantan el reloj
        assertEquals(en(2027, 3, 14, 12, ny), PoliticaVencimiento.fechaVencimiento(base, 1, "DIAS", ny));
    }

    @Test
    void unidadDesconocidaSeRechaza() {
        assertThrows(IllegalArgumentException.class, () -> PoliticaVencimiento.fechaVencimiento(Instant.now(), 1, "XX", UTC));
    }

    @Test
    void vencidaEnElInstanteExactoYVenceEn() {
        Instant v = Instant.parse("2027-01-01T00:00:00Z");
        assertTrue(PoliticaVencimiento.vencida(v, v));
        assertFalse(PoliticaVencimiento.vencida(v, v.minusSeconds(1)));
        assertEquals(Duration.ofHours(1), PoliticaVencimiento.venceEn(v, v.minusSeconds(3600)));
        assertTrue(PoliticaVencimiento.venceEn(v, v.plusSeconds(5)).isNegative());
    }

    @Test
    void sinRotacionNoHayVencimientoYUsaLaActivacionSiLaFechaEsDesconocida() {
        PoliticaAutenticacion p = PoliticaAutenticacion.porDefecto(UUID.randomUUID());
        assertEquals(Optional.empty(), PoliticaVencimiento.vencimiento(p, Instant.now(), UTC));
        p.setRotacionHabilitada(true);
        p.setRotacionIntervaloValor(30);
        p.setRotacionActivadaAt(Instant.parse("2027-01-01T00:00:00Z"));
        // fecha desconocida (NULL): base = activacion, no una fecha historica inventada
        assertEquals(Optional.of(Instant.parse("2027-01-31T00:00:00Z")), PoliticaVencimiento.vencimiento(p, null, UTC));
        // fecha conocida: tiene prioridad sobre la activacion
        assertEquals(Optional.of(Instant.parse("2026-12-31T00:00:00Z")), PoliticaVencimiento.vencimiento(p, Instant.parse("2026-12-01T00:00:00Z"), UTC));
    }
}
