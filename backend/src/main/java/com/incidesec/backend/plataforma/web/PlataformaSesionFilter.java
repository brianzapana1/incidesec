package com.incidesec.backend.plataforma.web;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio.Admin;
import com.incidesec.backend.plataforma.servicio.PlataformaService;
import com.incidesec.backend.seguridad.config.SecurityConfig;
import com.incidesec.backend.seguridad.seguridad.ProteccionCsrf;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Sesion de PLATAFORMA (cookie propia, HttpOnly, SameSite=Strict) solo para /api/plataforma/**. Autoridad PLATAFORMA_SUPERADMIN, que
 * ningun endpoint de organizacion acepta (estos exigen una SesionAuthentication). CSRF: en metodos no seguros de /api/plataforma/** e
 * /api/invitaciones/** se exige Origin permitido y la cabecera personalizada X-Incidesec-Plataforma: 1 (un formulario de otro sitio no
 * puede enviarla sin pasar por CORS). No es un @Component: lo registra SecurityConfig (evita su registro duplicado como filtro de servlet).
 */
public class PlataformaSesionFilter extends OncePerRequestFilter {

    public static final String AUTORIDAD = "PLATAFORMA_SUPERADMIN";
    public static final String CABECERA = "X-Incidesec-Plataforma";
    public static final String ATTR_TOKEN = "incidesec.plataforma.token";

    private final PlataformaService servicio;
    private final List<String> origenes;
    private final boolean secure;

    public PlataformaSesionFilter(PlataformaService servicio, List<String> origenes, boolean secure) {
        this.servicio = servicio;
        this.origenes = origenes;
        this.secure = secure;
    }

    public String nombreCookie() {
        return secure ? "__Host-incidesec_plat" : "incidesec_plat";
    }

    public ResponseCookie cookie(String token, long segundos) {
        return ResponseCookie.from(nombreCookie(), token == null ? "" : token).httpOnly(true).secure(secure).sameSite("Strict").path("/")
                .maxAge(token == null ? 0 : segundos).build();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String r = req.getRequestURI();
        return !(r.startsWith("/api/plataforma/") || r.startsWith("/api/invitaciones/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        if (!ProteccionCsrf.metodoSeguro(req.getMethod())) {
            if (!ProteccionCsrf.origenPermitido(req.getHeader("Origin"), req.getHeader("Referer"), origenes)) {
                SecurityConfig.escribir(res, 403, "ORIGEN_NO_PERMITIDO", "Origen no permitido.");
                return;
            }
            if (!"1".equals(req.getHeader(CABECERA))) {
                SecurityConfig.escribir(res, 403, "CSRF_INVALIDO", "Falta la cabecera de la aplicacion.");
                return;
            }
        }
        if (req.getRequestURI().startsWith("/api/plataforma/")) {
            String token = Optional.ofNullable(req.getCookies()).stream().flatMap(Arrays::stream).filter(c -> nombreCookie().equals(c.getName()))
                    .map(Cookie::getValue).findFirst().orElse(null);
            Optional<Admin> admin = servicio.sesion(token);
            admin.ifPresent(a -> {
                var ctx = SecurityContextHolder.createEmptyContext();
                ctx.setAuthentication(new UsernamePasswordAuthenticationToken(a, null, List.of(new SimpleGrantedAuthority(AUTORIDAD))));
                SecurityContextHolder.setContext(ctx);
                req.setAttribute(ATTR_TOKEN, token);
            });
        }
        chain.doFilter(req, res);
    }
}
