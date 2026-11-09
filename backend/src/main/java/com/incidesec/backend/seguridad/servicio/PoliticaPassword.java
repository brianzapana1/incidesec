package com.incidesec.backend.seguridad.servicio;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion;

/** Politica minima de contrasenas para cuentas nuevas. BCrypt solo usa los primeros 72 bytes. */
public final class PoliticaPassword {

    /** Minimo obligatorio del sistema (contrasena como unico factor): ninguna politica de organizacion puede bajarlo. */
    public static final int MINIMO_SISTEMA = 15;

    /**
     * Lista local y ACOTADA de claves comunes (no es una base de claves comprometidas): no se consulta ningun servicio externo
     * (p. ej. Have I Been Pwned). Sustituirla por una lista mayor o un servicio con k-anonimato es una mejora pendiente.
     */
    private static final Set<String> OBVIAS = Set.of("password1234", "contrasena123", "123456789012",
            "qwertyuiop12", "administrador", "adminadmin12", "changeme1234", "passwordpassword", "contrasena12345678",
            "1234567890123456", "qwertyuiopasdfgh", "administrator123", "letmeinletmein1", "123456789012345", "passwordpassword1");

    private PoliticaPassword() {
    }

    /**
     * Codigos de incumplimiento (LONGITUD, BYTES, PREDECIBLE, MAYUSCULA, MINUSCULA, NUMERO, SIMBOLO) segun los controles
     * minimos SIEMPRE activos (15 caracteres, 72 bytes UTF-8, no predecible) mas la politica de la organizacion.
     * Los minimos no se pueden relajar: la longitud efectiva es max(15, politica). Nunca incluye la contrasena.
     *
     * Algoritmo: PasswordEncoder = BCryptPasswordEncoder(incidesec.bcrypt-strength, >= 10 salvo perfil test). BCrypt solo
     * procesa los primeros 72 BYTES (no caracteres) de la entrada codificada en UTF-8: una clave con caracteres
     * multibyte alcanza el limite antes de 72 caracteres. Por eso se RECHAZA (BYTES) lo que supere 72 bytes en lugar de
     * truncarlo en silencio, para que dos claves distintas nunca produzcan el mismo hash.
     */
    public static List<String> motivos(String password, String correo, PoliticaAutenticacion politica) {
        List<String> m = new ArrayList<>();
        String p = password == null ? "" : password;
        if (p.length() < Math.max(MINIMO_SISTEMA, politica.getLongitudMinima())) m.add("LONGITUD");
        if (p.getBytes(StandardCharsets.UTF_8).length > 72) m.add("BYTES");
        String minusculas = p.toLowerCase(Locale.ROOT);
        boolean repetida = !p.isEmpty() && p.chars().distinct().count() == 1;
        if (repetida || OBVIAS.contains(minusculas) || (correo != null && !correo.isBlank() && minusculas.contains(correo.toLowerCase(Locale.ROOT)))) {
            m.add("PREDECIBLE");
        }
        if (politica.isExigirMayusculas() && p.chars().noneMatch(Character::isUpperCase)) m.add("MAYUSCULA");
        if (politica.isExigirMinusculas() && p.chars().noneMatch(Character::isLowerCase)) m.add("MINUSCULA");
        if (politica.isExigirNumeros() && p.chars().noneMatch(Character::isDigit)) m.add("NUMERO");
        if (politica.isExigirSimbolos() && p.chars().allMatch(c -> Character.isLetterOrDigit(c) || Character.isWhitespace(c))) m.add("SIMBOLO");
        return m;
    }

    /** @throws IllegalArgumentException con un mensaje seguro (no incluye la contrasena). */
    public static void validar(String password, String correo) {
        if (password == null || password.length() < MINIMO_SISTEMA) {
            throw new IllegalArgumentException("La contrasena debe tener al menos " + MINIMO_SISTEMA + " caracteres.");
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
