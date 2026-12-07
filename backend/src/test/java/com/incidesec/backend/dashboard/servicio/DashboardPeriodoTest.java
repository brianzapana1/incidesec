package com.incidesec.backend.dashboard.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Periodo;
import com.incidesec.backend.seguridad.web.ApiException;

/** Los periodos se calculan en la zona de la organizacion: «hoy» no es el dia UTC. */
class DashboardPeriodoTest {

    private static final ZoneId LA_PAZ = ZoneId.of("America/La_Paz"); // UTC-4 todo el ano
    // 2026-12-03 22:00 en La Paz = 2026-12-04 02:00 UTC (jueves)
    private static final Instant AHORA = Instant.parse("2026-12-04T02:00:00Z");

    @Test
    void hoyEsElDiaLocalYNoElDiaUtc() {
        Periodo p = DashboardService.periodo("HOY", null, null, LA_PAZ, AHORA);
        assertEquals(Instant.parse("2026-12-03T04:00:00Z"), p.desde());
        assertEquals(Instant.parse("2026-12-04T04:00:00Z"), p.hasta());
        assertEquals("HORA", p.granularidad());
    }

    @Test
    void laSemanaVaDeLunesADomingoLocal() {
        Periodo p = DashboardService.periodo("SEMANA", null, null, LA_PAZ, AHORA);
        assertEquals(Instant.parse("2026-11-30T04:00:00Z"), p.desde()); // lunes 30-nov 00:00 local
        assertEquals(Instant.parse("2026-12-07T04:00:00Z"), p.hasta());
        assertEquals("DIA", p.granularidad());
    }

    @Test
    void elMesEmpiezaElDiaUnoLocal_aunqueEnUtcYaSeaOtroMes() {
        // 2026-12-01 01:00 UTC = 2026-11-30 21:00 en La Paz: todavia es noviembre local
        Periodo p = DashboardService.periodo("MES", null, null, LA_PAZ, Instant.parse("2026-12-01T01:00:00Z"));
        assertEquals(Instant.parse("2026-11-01T04:00:00Z"), p.desde());
        assertEquals(Instant.parse("2026-12-01T04:00:00Z"), p.hasta());
    }

    @Test
    void personalizadoIncluyeAmbosExtremosYValida() {
        Periodo p = DashboardService.periodo("PERSONALIZADO", LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-07"), LA_PAZ, AHORA);
        assertEquals(Instant.parse("2026-12-01T04:00:00Z"), p.desde());
        assertEquals(Instant.parse("2026-12-08T04:00:00Z"), p.hasta());
        assertThrows(ApiException.class, () -> DashboardService.periodo("PERSONALIZADO", null, null, LA_PAZ, AHORA));
        assertThrows(ApiException.class, () -> DashboardService.periodo("PERSONALIZADO", LocalDate.parse("2026-12-07"), LocalDate.parse("2026-12-01"), LA_PAZ, AHORA));
        assertThrows(ApiException.class, () -> DashboardService.periodo("PERSONALIZADO", LocalDate.parse("2025-01-01"), LocalDate.parse("2026-12-01"), LA_PAZ, AHORA));
        assertThrows(ApiException.class, () -> DashboardService.periodo("ANIO", null, null, LA_PAZ, AHORA));
    }

    @Test
    void elPeriodoAnteriorTieneLaMismaDuracionYTermina_dondeEmpiezaElActual() {
        for (String c : new String[] { "HOY", "SEMANA", "MES" }) {
            Periodo p = DashboardService.periodo(c, null, null, LA_PAZ, AHORA);
            Periodo a = DashboardService.anterior(p, LA_PAZ);
            assertEquals(p.desde(), a.hasta(), c);
            assertEquals(p.granularidad(), a.granularidad(), c);
        }
        Periodo mes = DashboardService.periodo("MES", null, null, LA_PAZ, AHORA);
        assertEquals(Instant.parse("2026-11-01T04:00:00Z"), DashboardService.anterior(mes, LA_PAZ).desde()); // 1-nov local: mes calendario previo, no 30 dias
        Periodo libre = DashboardService.periodo("PERSONALIZADO", LocalDate.parse("2026-11-10"), LocalDate.parse("2026-11-19"), LA_PAZ, AHORA); // 10 dias
        Periodo antLibre = DashboardService.anterior(libre, LA_PAZ);
        assertEquals(Instant.parse("2026-10-31T04:00:00Z"), antLibre.desde());
        assertEquals(libre.desde(), antLibre.hasta());
    }
}
