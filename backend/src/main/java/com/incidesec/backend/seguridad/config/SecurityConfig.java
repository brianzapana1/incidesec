package com.incidesec.backend.seguridad.config;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import org.springframework.security.authorization.AuthorizationDecision;

import com.incidesec.backend.seguridad.seguridad.SesionAuthentication;
import com.incidesec.backend.seguridad.seguridad.SesionAutenticador;
import com.incidesec.backend.seguridad.seguridad.SesionCookieFilter;
import com.incidesec.backend.seguridad.seguridad.SesionCookies;

import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(SeguridadProperties.class)
public class SecurityConfig {

    /**
     * Sesion opaca por cookie HttpOnly. El CSRF de Spring queda deshabilitado a proposito: lo reemplaza SesionCookieFilter
     * (Origin + token CSRF ligado a la sesion, ver ProteccionCsrf), que corre antes de AuthorizationFilter.
     */
    @Bean
    SecurityFilterChain filtros(HttpSecurity http, SesionAutenticador autenticador, SesionCookies cookies, SeguridadProperties props,
            org.springframework.beans.factory.ObjectProvider<com.incidesec.backend.plataforma.web.PlataformaSesionFilter> plataforma, Environment env) throws Exception {
        boolean spa = env.getProperty("incidesec.web.spa.habilitada", Boolean.class, false);
        AuthenticationEntryPoint noAutenticado = (req, res, ex) -> escribir(res, 401, "NO_AUTENTICADO", "Autenticacion requerida.");
        AccessDeniedHandler denegado = (req, res, ex) -> escribir(res, 403, "ACCESO_DENEGADO", "No tiene permiso para esta operacion.");
        // Plataforma deshabilitada: sin controlador ni filtro, la ruta llega al dispatcher y responde 404 (la UI muestra "no habilitada").
        boolean conPlataforma = plataforma.getIfAvailable() != null;
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                // Ningun Referer sale de la API (enlaces de invitacion y rutas internas); Caddy lo repite en staging.
                .headers(h -> {
                    h.referrerPolicy(r -> r.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER));
                    if (spa) { // mismas cabeceras que el Caddyfile de staging: aqui no hay Caddy delante
                        h.contentSecurityPolicy(c -> c.policyDirectives("default-src 'self'; img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'"));
                        h.httpStrictTransportSecurity(s -> s.maxAgeInSeconds(31536000));
                        h.permissionsPolicyHeader(p -> p.policy("camera=(), microphone=(), geolocation=()"));
                    }
                })
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/mfa/verificar", "/api/auth/mfa/reenviar").permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/salud").permitAll()
                        // Frontend publico (solo con SPA habilitada): todo GET que NO sea /api/**; /api/** conserva su autorizacion
                        .requestMatchers((org.springframework.security.web.util.matcher.RequestMatcher) r -> spa && HttpMethod.GET.matches(r.getMethod()) && !r.getRequestURI().startsWith("/api/")).permitAll()
                        // Plano de plataforma (solo si incidesec.plataforma.habilitada=true; si no, estas rutas no existen): login propio con TOTP y
                        // activacion publica de invitaciones. El resto de /api/plataforma exige la sesion de plataforma, nunca una de organizacion.
                        .requestMatchers(HttpMethod.POST, "/api/plataforma/auth/login", "/api/plataforma/auth/inscribir", "/api/plataforma/auth/confirmar",
                                "/api/invitaciones/validar", "/api/invitaciones/aceptar").permitAll()
                        .requestMatchers("/api/plataforma/**").access((auth, ctx) -> new AuthorizationDecision(!conPlataforma || auth.get().getAuthorities()
                                .stream().anyMatch(g -> com.incidesec.backend.plataforma.web.PlataformaSesionFilter.AUTORIDAD.equals(g.getAuthority()))))
                        // /me, /logout y /password no exigen PERM_; el resto rechaza la sesion con la clave pendiente (403).
                        .requestMatchers("/api/auth/me", "/api/auth/logout", "/api/auth/password").authenticated()
                        // Inscripcion de MFA y su estado: tambien para la sesion restringida por MFA obligatorio, NO para la de
                        // contrasena pendiente. Regenerar codigos y revocar factores caen en anyRequest (solo sesion normal).
                        .requestMatchers("/api/auth/mfa/totp/**", "/api/auth/mfa/correo/**", "/api/auth/mfa/factores")
                        .access((auth, ctx) -> decision(auth.get(), SesionAutenticador.CAMBIO_PASSWORD_PENDIENTE))
                        .anyRequest().access((auth, ctx) -> decision(auth.get(), SesionAutenticador.CAMBIO_PASSWORD_PENDIENTE,
                                SesionAutenticador.MFA_INSCRIPCION_PENDIENTE)))
                .exceptionHandling(e -> e.authenticationEntryPoint(noAutenticado).accessDeniedHandler(denegado))
                .addFilterBefore(new SesionCookieFilter(autenticador, cookies, props), AuthorizationFilter.class);
        plataforma.ifAvailable(f -> http.addFilterBefore(f, AuthorizationFilter.class));
        return http.build();
    }

    /** Autenticado con sesion de la aplicacion y SIN ninguna de las autoridades restringidas indicadas. */
    private static AuthorizationDecision decision(org.springframework.security.core.Authentication auth, String... restringidas) {
        return new AuthorizationDecision(auth instanceof SesionAuthentication s && s.isAuthenticated()
                && s.getAuthorities().stream().noneMatch(x -> List.of(restringidas).contains(x.getAuthority())));
    }

    /** BCrypt barato (< 10) solo con el perfil "test": un perfil de produccion nunca debe arrancar con costo bajo. */
    @Bean
    PasswordEncoder passwordEncoder(SeguridadProperties props, Environment env) {
        if (props.bcryptStrength() < 10 && !env.acceptsProfiles(Profiles.of("test"))) {
            throw new IllegalStateException("incidesec.bcrypt-strength < 10 solo se permite con el perfil test.");
        }
        return new BCryptPasswordEncoder(props.bcryptStrength());
    }

    /** Lista blanca por propiedad; sin comodines; credenciales (cookies) solo para esos origenes. Una configuracion peligrosa impide el arranque. */
    @Bean("corsConfigurationSource") // Spring Security solo detecta este nombre: con otro, la configuracion CORS no se aplicaba
    CorsConfigurationSource cors(SeguridadProperties props) {
        validarOrigenes(props.cors().origins());
        CorsConfiguration c = new CorsConfiguration();
        c.setAllowedOrigins(props.cors().origins());
        c.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        c.setAllowedHeaders(List.of("Content-Type", SesionCookies.CABECERA_CSRF, "Authorization")); // Authorization: solo util en modo laboratorio
        c.setAllowCredentials(true); // solo para la lista blanca de arriba, nunca con "*"
        c.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource fuente = new UrlBasedCorsConfigurationSource();
        fuente.registerCorsConfiguration("/api/**", c);
        return fuente;
    }

    /** Solo origenes http(s) exactos: sin "*", sin patrones, sin rutas y sin http en hosts no locales. */
    static void validarOrigenes(List<String> origenes) {
        for (String o : origenes) {
            String s = o == null ? "" : o.trim();
            boolean forma = s.matches("^https?://[A-Za-z0-9.-]+(:\\d{1,5})?$");
            boolean local = s.matches("^http://(localhost|127\\.0\\.0\\.1)(:\\d{1,5})?$");
            if (!forma || (s.startsWith("http://") && !local)) {
                throw new IllegalStateException("incidesec.cors.origins contiene un origen no permitido (use https://dominio o http://localhost): se rechaza el arranque.");
            }
        }
    }

    public static void escribir(HttpServletResponse res, int estado, String codigo, String mensaje) throws IOException {
        res.setStatus(estado);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write("{\"codigo\":\"" + codigo + "\",\"mensaje\":\"" + mensaje + "\",\"timestamp\":\""
                + Instant.now() + "\",\"correlacion\":\"" + UUID.randomUUID() + "\"}");
    }
}
