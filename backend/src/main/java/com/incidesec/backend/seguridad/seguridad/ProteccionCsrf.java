package com.incidesec.backend.seguridad.seguridad;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;

/**
 * Logica pura (sin estado) de la proteccion CSRF para peticiones autenticadas por cookie.
 *
 * Token CSRF = base64url(SHA-256("incidesec-csrf|" + tokenDeSesion)). Esta LIGADO a la sesion: quien no conoce la cookie
 * HttpOnly de sesion no puede calcularlo (ni inyectando cookies desde un subdominio), y conocerlo no revela la sesion (hash de
 * 256 bits aleatorios). Rota junto con el token de sesion. El navegador lo lee de la cookie XSRF-TOKEN y lo reenvia en
 * X-XSRF-TOKEN; el servidor lo recalcula desde la cookie de sesion y compara en tiempo constante (doble envio ligado a la sesion).
 *
 * Login y verificacion MFA no tienen sesion previa (no hay token que ligar): quedan protegidos por la verificacion de Origin mas
 * la cookie SameSite=Strict (un sitio ajeno no puede enviar la cookie de sesion ni falsificar el Origin de un navegador).
 */
public final class ProteccionCsrf {

    private static final Set<String> METODOS_SEGUROS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private ProteccionCsrf() {
    }

    public static boolean metodoSeguro(String metodo) {
        return metodo == null || METODOS_SEGUROS.contains(metodo.toUpperCase(Locale.ROOT));
    }

    public static String token(String tokenSesion) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("incidesec-csrf|" + tokenSesion).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(h);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean valido(String cabecera, String tokenSesion) {
        if (cabecera == null || cabecera.isBlank() || tokenSesion == null) return false;
        return MessageDigest.isEqual(cabecera.getBytes(StandardCharsets.UTF_8), token(tokenSesion).getBytes(StandardCharsets.UTF_8));
    }

    /** Origin debe estar en la lista; si falta, se acepta un Referer cuyo origen lo este; sin ninguno de los dos, no. */
    public static boolean origenPermitido(String origin, String referer, Collection<String> permitidos) {
        if (origin != null && !origin.isBlank()) return permitidos.contains(origin.trim());
        if (referer == null || referer.isBlank()) return false;
        try {
            URI u = URI.create(referer.trim());
            if (u.getScheme() == null || u.getHost() == null) return false;
            String o = u.getScheme().toLowerCase(Locale.ROOT) + "://" + u.getHost().toLowerCase(Locale.ROOT)
                    + (u.getPort() >= 0 ? ":" + u.getPort() : "");
            return permitidos.contains(o);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
