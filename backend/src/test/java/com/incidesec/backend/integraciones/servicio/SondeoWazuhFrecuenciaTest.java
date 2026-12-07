package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.time.Instant;
import java.util.Properties;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Programable;

/** S96: un intervalo de 30 s debe cumplirse de verdad: la revision del planificador no puede ser mayor que el intervalo minimo permitido. */
class SondeoWazuhFrecuenciaTest {

    private static Programable p(int intervalo, Instant ultimo, int fallos) {
        return new Programable(UUID.randomUUID(), UUID.randomUUID(), intervalo, ultimo, fallos);
    }

    @Test
    void unaFuenteDe30SegundosVenceALos30SegundosYNoAntes() {
        Instant t = Instant.parse("2026-12-07T20:00:00Z");
        assertTrue(WazuhPullService.vencida(p(30, null, 0), t), "sin intento previo: se sondea");
        assertFalse(WazuhPullService.vencida(p(30, t.minusSeconds(29), 0), t));
        assertTrue(WazuhPullService.vencida(p(30, t.minusSeconds(30), 0), t));
        // tras un fallo la espera se duplica (backoff) y nunca baja del intervalo
        assertFalse(WazuhPullService.vencida(p(30, t.minusSeconds(59), 1), t));
        assertTrue(WazuhPullService.vencida(p(30, t.minusSeconds(60), 1), t));
        // otras fuentes con otro intervalo son independientes
        assertFalse(WazuhPullService.vencida(p(300, t.minusSeconds(120), 0), t));
    }

    @Test
    void laRevisionDelPlanificadorEsMenorQueElIntervaloMinimoDeUnaFuente() throws Exception {
        Properties pr = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
            pr.load(in);
        }
        long revisionMs = Long.parseLong(pr.getProperty("incidesec.integraciones.wazuh.sondeo-automatico-revision-ms").trim());
        assertTrue(revisionMs <= 10_000, "revision " + revisionMs + " ms: con 120000 un intervalo de 30 s se cumplia cada ~2,5 min");
        assertTrue(revisionMs * 3 <= FuenteValidador.intervalo("PULL", 30) * 1000L, "la revision debe ser una fraccion del intervalo minimo (30 s)");
    }
}
