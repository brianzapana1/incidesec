package com.incidesec.backend.seguridad.servicio;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;

import com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion;

/**
 * Calculo CALENDARIO del vencimiento de contrasenas, en la zona horaria de la organizacion
 * (31 ene + 1 mes = 28/29 feb; 29 feb + 1 anio = 28 feb; un dia = mismo reloj local aunque cambie el horario de verano).
 */
public final class PoliticaVencimiento {

    private PoliticaVencimiento() {
    }

    public static Instant fechaVencimiento(Instant base, int valor, String unidad, ZoneId zona) {
        ZonedDateTime z = base.atZone(zona);
        ZonedDateTime v = switch (unidad) {
            case "DIAS" -> z.plusDays(valor);
            case "MESES" -> z.plusMonths(valor);
            case "ANIOS" -> z.plusYears(valor);
            default -> throw new IllegalArgumentException("Unidad de rotacion no valida");
        };
        return v.toInstant();
    }

    /**
     * Vencimiento de la contrasena de un usuario o vacio si no rota. Base = fecha del ultimo cambio; si es desconocida
     * (NULL, cuenta migrada) se usa la activacion de la rotacion: transicion controlada, no se inventa una fecha historica.
     */
    public static Optional<Instant> vencimiento(PoliticaAutenticacion p, Instant passwordCambiadaAt, ZoneId zona) {
        if (!p.isRotacionHabilitada()) return Optional.empty();
        Instant base = passwordCambiadaAt != null ? passwordCambiadaAt : p.getRotacionActivadaAt();
        if (base == null) return Optional.empty();
        return Optional.of(fechaVencimiento(base, p.getRotacionIntervaloValor(), p.getRotacionIntervaloUnidad(), zona));
    }

    public static boolean vencida(Instant vencimiento, Instant ahora) {
        return !ahora.isBefore(vencimiento);
    }

    /** Tiempo restante hasta el vencimiento (negativo si ya vencio). */
    public static Duration venceEn(Instant vencimiento, Instant ahora) {
        return Duration.between(ahora, vencimiento);
    }
}
