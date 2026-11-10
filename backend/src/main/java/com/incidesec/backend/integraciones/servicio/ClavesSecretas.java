package com.incidesec.backend.integraciones.servicio;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Decide si el NOMBRE de un campo parece un secreto. Compara por palabras (camelCase, snake_case, guiones y puntos), no por
 * subcadena: "claveAcceso" o "sesionesMaximas" son legitimos; "apiKey", "password", "clave_secreta" o "authToken" no.
 * Limite conocido: no inspecciona VALORES (un secreto bajo un nombre inocuo no se detecta).
 */
public final class ClavesSecretas {

    private static final List<String> PREFIJOS = List.of("passw", "secret", "token", "credential", "credencial", "bearer", "authoriz", "contrasen", "cookie");
    private static final Set<String> EXACTAS = Set.of("pwd", "apikey", "llave", "privatekey", "passwd", "jwt", "otp");
    /** Pares consecutivos de palabras: primera -> segundas. */
    private static final java.util.Map<String, Set<String>> PARES = java.util.Map.of(
            "api", Set.of("key"), "private", Set.of("key"), "access", Set.of("key"), "secret", Set.of("key"),
            "clave", Set.of("secreta", "privada", "api"), "session", Set.of("id"), "sesion", Set.of("id"));

    private ClavesSecretas() {
    }

    public static boolean parece(String nombre) {
        if (nombre == null) return false;
        String sinTildes = java.text.Normalizer.normalize(nombre, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String[] p = Arrays.stream(sinTildes.replaceAll("([A-Z]+)([A-Z][a-z])", "$1_$2").replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                .toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(s -> !s.isEmpty()).toArray(String[]::new);
        for (int i = 0; i < p.length; i++) {
            String w = p[i];
            if (EXACTAS.contains(w) || PREFIJOS.stream().anyMatch(w::startsWith)) return true;
            if (i + 1 < p.length && PARES.getOrDefault(w, Set.of()).contains(p[i + 1])) return true;
        }
        return false;
    }
}
