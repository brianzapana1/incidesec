package com.incidesec.smtp.destinatarios;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Antirrelay de F1: solo se aceptan los buzones de una lista explícita. Los dominios protegidos se
 * deducen de esa lista. Un destinatario de otro dominio es un intento de relay.
 * La comparación no distingue mayúsculas (simplificación de laboratorio; RFC 5321 permite que la
 * parte local las distinga).
 */
public final class PoliticaDestinatarios {

    public enum Decision { PERMITIDO, BUZON_DESCONOCIDO, RELAY_DENEGADO }

    private final Set<String> buzones;
    private final Set<String> dominios;

    public PoliticaDestinatarios(Set<String> permitidos) {
        this.buzones = permitidos.stream()
                .map(b -> b.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
        this.dominios = buzones.stream()
                .map(PoliticaDestinatarios::dominio)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** @param buzon dirección con sintaxis ya validada ({@code local@dominio}) */
    public Decision evaluar(String buzon) {
        String normalizado = buzon.toLowerCase(Locale.ROOT);
        if (buzones.contains(normalizado)) {
            return Decision.PERMITIDO;
        }
        return dominios.contains(dominio(normalizado)) ? Decision.BUZON_DESCONOCIDO : Decision.RELAY_DENEGADO;
    }

    private static String dominio(String buzon) {
        return buzon.substring(buzon.lastIndexOf('@') + 1);
    }
}
