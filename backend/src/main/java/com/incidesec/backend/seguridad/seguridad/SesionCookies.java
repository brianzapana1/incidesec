package com.incidesec.backend.seguridad.seguridad;

import java.time.Duration;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.servicio.ResultadoLogin;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Cookie de sesion (HttpOnly, SameSite=Strict, Path=/, SIN Domain; Secure salvo el modo local) y cookie XSRF-TOKEN legible por el
 * frontend. SameSite=Strict: el frontend debe servirse del MISMO sitio que la API (proxy de Vite en desarrollo; mismo dominio en
 * produccion). Valida la combinacion de propiedades al arrancar.
 */
@Component
public class SesionCookies {

    public static final String NOMBRE_SEGURO = "__Host-incidesec_sid";
    public static final String NOMBRE_LOCAL = "incidesec_sid";
    public static final String COOKIE_CSRF = "XSRF-TOKEN";
    public static final String CABECERA_CSRF = "X-XSRF-TOKEN";
    /** Cabecera de laboratorio: "body" pide el token tambien en el cuerpo (solo con incidesec.sesion.bearer-habilitado). */
    public static final String CABECERA_MODO = "X-Incidesec-Token-Mode";
    /** Atributo de peticion: la sesion se autentico por cookie (no por Bearer de laboratorio). */
    public static final String ATTR_VIA_COOKIE = "incidesec.sesion.via-cookie";

    private static final Pattern ORIGEN_LOCAL = Pattern.compile("^http://(localhost|127\\.0\\.0\\.1)(:\\d{1,5})?$");

    private final String nombre;
    private final boolean secure;
    private final boolean bearerHabilitado;

    public SesionCookies(SeguridadProperties props, Environment env) {
        this.nombre = validar(props, env.acceptsProfiles(Profiles.of("test")));
        this.secure = props.sesion().cookie().secure();
        this.bearerHabilitado = props.sesion().bearerHabilitado();
    }

    /** Devuelve el nombre efectivo de la cookie o lanza IllegalStateException (el arranque falla) con una combinacion invalida. */
    public static String validar(SeguridadProperties props, boolean perfilTest) {
        var s = props.sesion();
        boolean secure = s.cookie().secure();
        String n = s.cookie().nombre() == null || s.cookie().nombre().isBlank()
                ? (secure ? NOMBRE_SEGURO : NOMBRE_LOCAL) : s.cookie().nombre().trim();
        if (!n.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalStateException("incidesec.sesion.cookie.nombre no es un nombre de cookie valido.");
        }
        if (s.ttlMinutos() <= 0) {
            throw new IllegalStateException("incidesec.sesion.ttl-minutos debe ser mayor que 0.");
        }
        if (s.inactividadSegundos() <= 0) {
            throw new IllegalStateException("incidesec.sesion.inactividad-segundos debe ser mayor que 0.");
        }
        if (secure && !n.startsWith("__Host-")) {
            throw new IllegalStateException("Con incidesec.sesion.cookie.secure=true el nombre de la cookie debe empezar por __Host-.");
        }
        if (!secure && !s.modoLocal()) {
            throw new IllegalStateException(
                    "incidesec.sesion.cookie.secure=false solo se permite con incidesec.sesion.modo-local=true (desarrollo en http://localhost).");
        }
        if (!secure && n.startsWith("__Host-")) {
            throw new IllegalStateException("Una cookie sin Secure no puede llevar el prefijo __Host- (use incidesec_sid).");
        }
        if (s.modoLocal() && !props.cors().origins().stream().allMatch(o -> o != null && ORIGEN_LOCAL.matcher(o.trim()).matches())) {
            throw new IllegalStateException(
                    "incidesec.sesion.modo-local=true exige que incidesec.cors.origins sean solo http://localhost o http://127.0.0.1.");
        }
        if (s.bearerHabilitado() && !perfilTest) {
            throw new IllegalStateException("incidesec.sesion.bearer-habilitado es solo de laboratorio: exige el perfil 'test'.");
        }
        return n;
    }

    public String nombre() {
        return nombre;
    }

    public Optional<String> leer(HttpServletRequest req) {
        Cookie[] cs = req.getCookies();
        if (cs == null) return Optional.empty();
        for (Cookie c : cs) {
            if (nombre.equals(c.getName()) && c.getValue() != null && !c.getValue().isEmpty()) return Optional.of(c.getValue());
        }
        return Optional.empty();
    }

    /** Emite la cookie de sesion (HttpOnly) y la XSRF-TOKEN (legible) ligada a ese token. */
    public void emitir(HttpServletResponse res, String token, long maxAgeSegundos) {
        res.addHeader(HttpHeaders.SET_COOKIE, construir(nombre, token, true, maxAgeSegundos));
        res.addHeader(HttpHeaders.SET_COOKIE, construir(COOKIE_CSRF, ProteccionCsrf.token(token), false, maxAgeSegundos));
    }

    /** Borra ambas cookies (Max-Age=0, mismos atributos). */
    public void borrar(HttpServletResponse res) {
        res.addHeader(HttpHeaders.SET_COOKIE, construir(nombre, "", true, 0));
        res.addHeader(HttpHeaders.SET_COOKIE, construir(COOKIE_CSRF, "", false, 0));
    }

    /**
     * Pone las cookies si hay sesion emitida y devuelve el cuerpo. El token SOLO entra al cuerpo en modo laboratorio
     * (propiedad activa Y cabecera X-Incidesec-Token-Mode: body); en cualquier otro caso nunca sale del servidor salvo en la cookie.
     */
    public LoginResponse responder(HttpServletResponse res, ResultadoLogin r, String modo) {
        if (r.token() == null) return r.respuesta();
        emitir(res, r.token(), r.maxAgeSegundos());
        return bearerHabilitado && "body".equalsIgnoreCase(modo) ? r.respuesta().conToken(r.token()) : r.respuesta();
    }

    private String construir(String n, String valor, boolean httpOnly, long maxAge) {
        return ResponseCookie.from(n, valor).httpOnly(httpOnly).secure(secure).path("/").sameSite("Strict")
                .maxAge(Duration.ofSeconds(maxAge)).build().toString();
    }
}
