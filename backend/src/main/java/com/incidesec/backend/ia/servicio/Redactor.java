package com.incidesec.backend.ia.servicio;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Redaccion de secretos antes de enviar texto al LLM o guardarlo (politica minima, D-IA-20): contrasenas declaradas, tokens Bearer,
 * claves de API, JWT, claves privadas, URI otpauth/secretos TOTP y cadenas largas de alta entropia (hex >= 32, base64 >= 40).
 * No redacta datos de negocio (nombres, correos, dominios): el LLM es local y esos datos son los que el usuario ya puede ver.
 * shortcut: lista de patrones fija; ampliarla si el piloto encuentra otros formatos de secreto.
 */
public final class Redactor {

    static final String MARCA = "[REDACTADO]";

    private record Regla(Pattern patron, String reemplazo) {
    }

    private static final List<Regla> REGLAS = List.of(
            new Regla(Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?(-----END [A-Z ]*PRIVATE KEY-----|$)"), MARCA),
            new Regla(Pattern.compile("otpauth://\\S+", Pattern.CASE_INSENSITIVE), MARCA),
            new Regla(Pattern.compile("(?i)\\b(bearer|basic)\\s+[A-Za-z0-9._~+/=-]{8,}"), "$1 " + MARCA),
            new Regla(Pattern.compile("\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{4,}"), MARCA),
            new Regla(Pattern.compile("(?i)\\b(password|passwd|pwd|contrase(?:n|ñ)a|clave|secret|secreto|token|api[_-]?key|apikey)\\b([\"']?\\s*[:=]\\s*|\\s+es\\s+)(\"[^\"]*\"|'[^']*'|\\S+)"),
                    "$1$2" + MARCA),
            new Regla(Pattern.compile("\\b(?:sk|pk|rk|ghp|gho|xox[abp]|AKIA)[-_A-Za-z0-9]{12,}\\b"), MARCA),
            new Regla(Pattern.compile("\\b[0-9a-fA-F]{32,}\\b"), MARCA),
            new Regla(Pattern.compile("\\b[A-Za-z0-9+/]{40,}={0,2}"), MARCA));

    private Redactor() {
    }

    public static String redactar(String texto) {
        if (texto == null || texto.isEmpty()) return texto;
        String t = texto;
        for (Regla r : REGLAS) t = r.patron().matcher(t).replaceAll(r.reemplazo());
        return t;
    }
}
