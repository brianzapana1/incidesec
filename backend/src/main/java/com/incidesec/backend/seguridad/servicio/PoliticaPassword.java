package com.incidesec.backend.seguridad.servicio;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/** Politica minima de contrasenas para cuentas nuevas. BCrypt solo usa los primeros 72 bytes. */
public final class PoliticaPassword {

    private static final Set<String> OBVIAS = Set.of("password1234", "contrasena123", "123456789012",
            "qwertyuiop12", "administrador", "adminadmin12", "changeme1234");

    private PoliticaPassword() {
    }

    /** @throws IllegalArgumentException con un mensaje seguro (no incluye la contrasena). */
    public static void validar(String password, String correo) {
        if (password == null || password.length() < 12) {
            throw new IllegalArgumentException("La contrasena debe tener al menos 12 caracteres.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("La contrasena no puede superar 72 bytes.");
        }
        String minusculas = password.toLowerCase(Locale.ROOT);
        boolean repetida = password.chars().distinct().count() == 1;
        if (repetida || OBVIAS.contains(minusculas) || (correo != null && minusculas.contains(correo.toLowerCase(Locale.ROOT)))) {
            throw new IllegalArgumentException("La contrasena es demasiado predecible.");
        }
    }
}
