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

    /**
     * Prosa, no un secreto: tras "clave es" o "Contraseña:" viene una palabra en minusculas o marcas de Markdown ("la clave es revisar",
     * "**Contraseña:** cambiela"). Solo se aplica a la SALIDA del modelo (2026-11-14: era la causa de [REDACTADO] en respuestas normales).
     * shortcut: un secreto de solo minusculas pasaria en la salida; el modelo no lo recibe porque la entrada usa la regla estricta.
     */
    private static final String PROSA = "(?![\\p{Ll}*_]+(?:[\\s.,;:!?)]|$))";

    private static List<Regla> reglas(String excepcion) {
        return List.of(
                new Regla(Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?(-----END [A-Z ]*PRIVATE KEY-----|$)"), MARCA),
                new Regla(Pattern.compile("otpauth://\\S+", Pattern.CASE_INSENSITIVE), MARCA),
                new Regla(Pattern.compile("(?i)\\b(bearer|basic)\\s+[A-Za-z0-9._~+/=-]{8,}"), "$1 " + MARCA),
                new Regla(Pattern.compile("\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{4,}"), MARCA),
                // (?i:) solo en la clave y el separador: con (?i) global, \p{Ll} de PROSA tambien aceptaria mayusculas
                new Regla(Pattern.compile("\\b((?i:password|passwd|pwd|contrase(?:n|ñ)a|clave|secret|secreto|token|api[_-]?key|apikey))\\b([\"']?\\s*[:=]\\s*|\\s+(?i:es)\\s+)"
                        + excepcion + "(\"[^\"]*\"|'[^']*'|\\S+)"), "$1$2" + MARCA),
                new Regla(Pattern.compile("\\b(?:sk|pk|rk|ghp|gho|xox[abp]|AKIA)[-_A-Za-z0-9]{12,}\\b"), MARCA),
                new Regla(Pattern.compile("\\b[0-9a-fA-F]{32,}\\b"), MARCA),
                new Regla(Pattern.compile("\\b[A-Za-z0-9+/]{40,}={0,2}"), MARCA));
    }

    private static final List<Regla> REGLAS = reglas(""), SALIDA = reglas(PROSA);

    private Redactor() {
    }

    /** Regla estricta: todo lo que ENTRA (pregunta, contexto, titulos) antes de guardarse o de llegar al modelo. */
    public static String redactar(String texto) {
        return aplicar(texto, REGLAS);
    }

    /** Texto que ESCRIBE el modelo: mismas reglas, salvo que la prosa tras "clave es" / "Contraseña:" no se tapa. */
    public static String redactarSalida(String texto) {
        return aplicar(texto, SALIDA);
    }

    private static String aplicar(String texto, List<Regla> reglas) {
        if (texto == null || texto.isEmpty()) return texto;
        String t = texto;
        for (Regla r : reglas) t = r.patron().matcher(t).replaceAll(r.reemplazo());
        return t;
    }
}
