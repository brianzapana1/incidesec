package com.incidesec.backend.seguridad.seguridad;

import java.io.IOException;
import java.util.List;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.incidesec.backend.seguridad.config.SecurityConfig;
import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.servicio.TokenService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Antes de AuthorizationFilter. 1) Para peticiones no seguras con cookie (y login/MFA publicos) verifica Origin y, con sesion,
 * el token CSRF (403 ORIGEN_NO_PERMITIDO / CSRF_INVALIDO). 2) Autentica por la cookie de sesion. El modo laboratorio (Bearer o
 * cabecera X-Incidesec-Token-Mode: body, solo con bearer-habilitado) queda exento de Origin/CSRF: no usa cookies.
 * No es un bean (se instancia en SecurityConfig) para que Spring Boot no lo registre tambien como filtro de servlet.
 */
public class SesionCookieFilter extends OncePerRequestFilter {

    private final SesionAutenticador autenticador;
    private final SesionCookies cookies;
    private final boolean bearerHabilitado;
    private final List<String> origenes;

    public SesionCookieFilter(SesionAutenticador autenticador, SesionCookies cookies, SeguridadProperties props) {
        this.autenticador = autenticador;
        this.cookies = cookies;
        this.bearerHabilitado = props.sesion().bearerHabilitado();
        this.origenes = props.cors().origins().stream().map(String::trim).toList();
    }

    /** Plataforma e invitaciones tienen su propio filtro (PlataformaSesionFilter): una sesion de organizacion no participa ahi. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String r = req.getRequestURI();
        return r.startsWith("/api/plataforma/") || r.startsWith("/api/invitaciones/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String auth = req.getHeader("Authorization");
        boolean bearer = bearerHabilitado && auth != null && auth.regionMatches(true, 0, "Bearer ", 0, 7);
        boolean laboratorio = bearer || (bearerHabilitado && "body".equalsIgnoreCase(req.getHeader(SesionCookies.CABECERA_MODO)));
        String token = bearer ? auth.substring(7).trim() : cookies.leer(req).orElse(null);
        String ruta = req.getRequestURI();
        boolean publica = "POST".equals(req.getMethod())
                && ("/api/auth/login".equals(ruta) || "/api/auth/mfa/verificar".equals(ruta) || "/api/auth/mfa/reenviar".equals(ruta));

        if (!laboratorio && !ProteccionCsrf.metodoSeguro(req.getMethod()) && ruta.startsWith("/api/") && (publica || token != null)) {
            if (!ProteccionCsrf.origenPermitido(req.getHeader("Origin"), req.getHeader("Referer"), origenes)) {
                SecurityConfig.escribir(res, 403, "ORIGEN_NO_PERMITIDO", "Origen no permitido.");
                return;
            }
            if (!publica && !ProteccionCsrf.valido(req.getHeader(SesionCookies.CABECERA_CSRF), token)) {
                SecurityConfig.escribir(res, 403, "CSRF_INVALIDO", "Token CSRF ausente o invalido.");
                return;
            }
        }
        // En las rutas publicas se ignora la sesion: una cookie caducada o revocada no debe impedir iniciar sesion de nuevo.
        if (!publica && TokenService.formaValida(token)) {
            autenticador.autenticar(token).ifPresent(a -> {
                var ctx = SecurityContextHolder.createEmptyContext();
                ctx.setAuthentication(a);
                SecurityContextHolder.setContext(ctx);
                req.setAttribute(SesionCookies.ATTR_VIA_COOKIE, !bearer);
            });
        }
        chain.doFilter(req, res);
    }
}
