package com.incidesec.backend.incidentes.servicio;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Estados permitidos por el CHECK de la tabla incidentes y su maquina de transiciones.
 * NUEVO -> EN_REVISION | FALSO_POSITIVO; EN_REVISION -> EN_TRATAMIENTO | FALSO_POSITIVO;
 * EN_TRATAMIENTO -> CERRADO | EN_REVISION; CERRADO y FALSO_POSITIVO solo pueden reabrirse (EN_REVISION).
 */
public enum EstadoIncidente {
    NUEVO, EN_REVISION, EN_TRATAMIENTO, CERRADO, FALSO_POSITIVO;

    public Set<EstadoIncidente> siguientes() {
        return switch (this) {
            case NUEVO -> EnumSet.of(EN_REVISION, FALSO_POSITIVO);
            case EN_REVISION -> EnumSet.of(EN_TRATAMIENTO, FALSO_POSITIVO);
            case EN_TRATAMIENTO -> EnumSet.of(CERRADO, EN_REVISION);
            case CERRADO, FALSO_POSITIVO -> EnumSet.of(EN_REVISION);
        };
    }

    public boolean puedePasarA(EstadoIncidente destino) {
        return siguientes().contains(destino);
    }

    /** Estados finales: el incidente no admite ediciones ni nuevo responsable hasta reabrirlo. */
    public boolean esFinal() {
        return this == CERRADO || this == FALSO_POSITIVO;
    }

    public static Optional<EstadoIncidente> de(String valor) {
        if (valor == null) return Optional.empty();
        try {
            return Optional.of(valueOf(valor.trim()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
