package com.incidesec.backend.seguridad.entidad;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class MarcaTiempoTest {

    @Test
    void marcasEstrictamenteCrecientesYUnicasAunConHilosYCercanasALaHoraReal() {
        Instant previa = MarcaTiempo.siguiente();
        for (int i = 0; i < 50_000; i++) {
            Instant m = MarcaTiempo.siguiente();
            assertTrue(m.isAfter(previa), "sin empates aunque el reloj no avance");
            previa = m;
        }
        Set<Instant> vistas = ConcurrentHashMap.newKeySet();
        IntStream.range(0, 20_000).parallel().forEach(i -> assertTrue(vistas.add(MarcaTiempo.siguiente()), "unica entre hilos"));
        assertTrue(Duration.between(Instant.now(), MarcaTiempo.siguiente()).abs().toMillis() < 1_000, "no se aleja de la hora real");
    }
}
