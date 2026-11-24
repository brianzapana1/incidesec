package com.incidesec.smtp.destinatarios;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Antirrelay de F1: solo se aceptan los buzones de una lista explícita. Los dominios protegidos se
 * deducen de esa lista. Un destinatario de otro dominio es un intento de relay.
 * <p>
 * Equivalencia de laboratorio: el dominio no distingue mayúsculas (RFC 5321 §2.4) y, por decisión del
 * catálogo, la parte local tampoco (RFC 5321 permite que la distinga; L-09). Cada dirección permitida
 * se resuelve a su <b>identidad canónica</b>: la dirección tal como figura en la configuración.
 */
public final class PoliticaDestinatarios {

    public enum Decision { PERMITIDO, BUZON_DESCONOCIDO, RELAY_DENEGADO }

    /** Clave de equivalencia (en minúsculas) → identidad canónica configurada. */
    private final Map<String, String> buzones;
    private final Set<String> dominios;

    /**
     * @param permitidos direcciones con sintaxis válida
     * @throws IllegalStateException si dos direcciones son equivalentes según la política
     */
    public PoliticaDestinatarios(Set<String> permitidos) {
        this.buzones = permitidos.stream()
                .collect(Collectors.toUnmodifiableMap(PoliticaDestinatarios::clave, Function.identity()));
        this.dominios = buzones.keySet().stream()
                .map(PoliticaDestinatarios::dominio)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** @param buzon dirección con sintaxis ya validada ({@code local@dominio}) */
    public Decision evaluar(String buzon) {
        String normalizado = clave(buzon);
        if (buzones.containsKey(normalizado)) {
            return Decision.PERMITIDO;
        }
        return dominios.contains(dominio(normalizado)) ? Decision.BUZON_DESCONOCIDO : Decision.RELAY_DENEGADO;
    }

    /** @return la identidad canónica del buzón, o {@code null} si la dirección no está permitida */
    public String buzonCanonico(String buzon) {
        return buzones.get(clave(buzon));
    }

    /** Clave de equivalencia del catálogo de laboratorio. */
    public static String clave(String buzon) {
        return buzon.toLowerCase(Locale.ROOT);
    }

    private static String dominio(String buzon) {
        return buzon.substring(buzon.lastIndexOf('@') + 1);
    }
}
