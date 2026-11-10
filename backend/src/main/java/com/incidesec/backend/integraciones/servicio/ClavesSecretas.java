package com.incidesec.backend.integraciones.servicio;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Decide si el NOMBRE de un campo parece un secreto. Criterio CONSERVADOR (prefiere redactar de mas): "clave", "key", "claveAcceso",
 * "password", "apiKey", "token" y sus variantes (mayusculas, separadores, concatenacion, tildes, ancho completo) cuentan como secreto;
 * "sesionesMaximas" o "agent_id" no. Pasos: NFKC + NFD sin marcas ni caracteres de formato; una letra no ASCII restante (p. ej.
 * homoglifos cirilicos) hace sospechoso el nombre; se busca cada raiz como subcadena del nombre compactado (sin separadores) y, aparte,
 * palabras exactas y parejas de palabras del nombre separado por camelCase. Un nombre mayor a {@link #MAX_NOMBRE} no se analiza y se
 * trata como secreto. Efecto secundario aceptado: puede redactar nombres como "tokenizer" (preferible a guardar un secreto).
 * Nota: "claveAcceso" SI se trata como secreto (decision del estudiante); "sesionesMaximas" no.
 * Limite conocido: no inspecciona VALORES (un secreto bajo un nombre inocuo no se detecta).
 */
public final class ClavesSecretas {

    public static final int MAX_NOMBRE = 100;
    /** Raices buscadas como subcadena del nombre compactado en minusculas. */
    private static final List<String> RAICES = List.of("passw", "pwd", "secret", "token", "credential", "credencial", "contrasen", "bearer",
            "authoriz", "cookie", "apikey", "privatekey", "accesskey", "sessionid", "sesionid", "llave", "passphrase", "passcode",
            "clavesecreta", "claveprivada", "claveapi");
    private static final Set<String> EXACTAS = Set.of("clave", "key", "otp", "jwt", "pwd", "llave");
    private static final Map<String, Set<String>> PARES = Map.of("api", Set.of("key"), "private", Set.of("key"), "access", Set.of("key"),
            "secret", Set.of("key"), "session", Set.of("id"), "sesion", Set.of("id"));

    private ClavesSecretas() {
    }

    public static boolean parece(String nombre) {
        if (nombre == null) return false;
        if (nombre.length() > MAX_NOMBRE) return true;
        String n = Normalizer.normalize(Normalizer.normalize(nombre, Normalizer.Form.NFKC), Normalizer.Form.NFD).replaceAll("[\\p{M}\\p{Cf}]", "");
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (c > 127 && Character.isLetter(c)) return true;
        }
        String compacto = n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (RAICES.stream().anyMatch(compacto::contains)) return true;
        String[] p = Arrays.stream(n.replaceAll("([A-Z]+)([A-Z][a-z])", "$1_$2").replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                .toLowerCase(Locale.ROOT).split("[^a-z0-9]+")).filter(s -> !s.isEmpty()).toArray(String[]::new);
        for (int i = 0; i < p.length; i++) {
            if (EXACTAS.contains(p[i])) return true;
            if (i + 1 < p.length && PARES.getOrDefault(p[i], Set.of()).contains(p[i + 1])) return true;
        }
        return false;
    }
}
