package com.incidesec.backend.seguridad.entidad;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Marca de tiempo estrictamente creciente (resolucion de microsegundo, la de TIMESTAMPTZ) para registros cuyo ORDEN es parte de la
 * trazabilidad: auditoria y acciones de seguimiento. En Windows el reloj de la JVM avanza a saltos de hasta ~15 ms, asi que dos
 * eventos seguidos podian quedar con la misma marca y ordenarse al azar (hallazgo de AuthIT/SenalesIT, 2026-11-13). Nunca adelanta
 * la hora real mas de lo que exige el desempate.
 */
public final class MarcaTiempo {

    private static final AtomicLong ULTIMA_MICROS = new AtomicLong();

    private MarcaTiempo() {
    }

    // shortcut: monotona dentro de UNA JVM (monolito de una instancia); con varias replicas el orden fino requeriria una secuencia en BD.
    public static Instant siguiente() {
        long ahora = ChronoUnit.MICROS.between(Instant.EPOCH, Instant.now());
        long m = ULTIMA_MICROS.accumulateAndGet(ahora, (previa, actual) -> Math.max(previa + 1, actual));
        return Instant.EPOCH.plus(m, ChronoUnit.MICROS);
    }
}
