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
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import org.springframework.security.authorization.AuthorizationDecision;

import com.incidesec.backend.seguridad.seguridad.SesionAuthentication;
import com.incidesec.backend.seguridad.seguridad.SesionJwtConverter;

import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(SeguridadProperties.class)
public class SecurityConfig {

    /** CSRF deshabilitado a proposito: API stateless con Authorization: Bearer, sin cookies de sesion. */
    @Bean
    SecurityFilterChain filtros(HttpSecurity http, SesionJwtConverter convertidor) throws Exception {
        AuthenticationEntryPoint noAutenticado = (req, res, ex) -> escribir(res, 401, "NO_AUTENTICADO", "Autenticacion requerida.");
        AccessDeniedHandler denegado = (req, res, ex) -> escribir(res, 403, "ACCESO_DENEGADO", "No tiene permiso para esta operacion.");
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/mfa/verificar", "/api/auth/mfa/reenviar").permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // /me, /logout y /password no exigen PERM_; el resto rechaza la sesion con la clave pendiente (403).
                        .requestMatchers("/api/auth/me", "/api/auth/logout", "/api/auth/password").authenticated()
                        // Inscripcion de MFA y su estado: tambien para la sesion restringida por MFA obligatorio, NO para la de
                        // contrasena pendiente. Regenerar codigos y revocar factores caen en anyRequest (solo sesion normal).
                        .requestMatchers("/api/auth/mfa/totp/**", "/api/auth/mfa/correo/**", "/api/auth/mfa/factores")
                        .access((auth, ctx) -> decision(auth.get(), SesionJwtConverter.CAMBIO_PASSWORD_PENDIENTE))
                        .anyRequest().access((auth, ctx) -> decision(auth.get(), SesionJwtConverter.CAMBIO_PASSWORD_PENDIENTE,
                                SesionJwtConverter.MFA_INSCRIPCION_PENDIENTE)))
                .exceptionHandling(e -> e.authenticationEntryPoint(noAutenticado).accessDeniedHandler(denegado))
                .oauth2ResourceServer(o -> o
                        .bearerTokenResolver(resolvedorSinRutasPublicas())
                        .jwt(j -> j.jwtAuthenticationConverter(convertidor))
                        .authenticationEntryPoint(noAutenticado)
                        .accessDeniedHandler(denegado));
        return http.build();
    }

    /** Autenticado con sesion de la aplicacion y SIN ninguna de las autoridades restringidas indicadas. */
    private static AuthorizationDecision decision(org.springframework.security.core.Authentication auth, String... restringidas) {
        return new AuthorizationDecision(auth instanceof SesionAuthentication s && s.isAuthenticated()
                && s.getAuthorities().stream().noneMatch(x -> List.of(restringidas).contains(x.getAuthority())));
    }

    /** En las rutas publicas se ignora Authorization: un token caducado o revocado no debe impedir iniciar sesion de nuevo. */
    private static BearerTokenResolver resolvedorSinRutasPublicas() {
        DefaultBearerTokenResolver base = new DefaultBearerTokenResolver();
        return req -> {
            String ruta = req.getRequestURI();
            boolean publica = "POST".equals(req.getMethod())
                    && ("/api/auth/login".equals(ruta) || "/api/auth/mfa/verificar".equals(ruta) || "/api/auth/mfa/reenviar".equals(ruta));
            return publica ? null : base.resolve(req);
        };
    }

    /** BCrypt barato (< 10) solo con el perfil "test": un perfil de produccion nunca debe arrancar con costo bajo. */
    @Bean
    PasswordEncoder passwordEncoder(SeguridadProperties props, Environment env) {
        if (props.bcryptStrength() < 10 && !env.acceptsProfiles(Profiles.of("test"))) {
            throw new IllegalStateException("incidesec.bcrypt-strength < 10 solo se permite con el perfil test.");
        }
        return new BCryptPasswordEncoder(props.bcryptStrength());
    }

    /** Lista blanca por propiedad; sin comodines ni credenciales. Una configuracion peligrosa impide el arranque. */
    @Bean("corsConfigurationSource") // Spring Security solo detecta este nombre: con otro, la configuracion CORS no se aplicaba
    CorsConfigurationSource cors(SeguridadProperties props) {
        validarOrigenes(props.cors().origins());
        CorsConfiguration c = new CorsConfiguration();
        c.setAllowedOrigins(props.cors().origins());
        c.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        c.setAllowedHeaders(List.of("Authorization", "Content-Type"));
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

    private static void escribir(HttpServletResponse res, int estado, String codigo, String mensaje) throws IOException {
        res.setStatus(estado);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        if (estado == 401) res.setHeader("WWW-Authenticate", "Bearer");
        res.getWriter().write("{\"codigo\":\"" + codigo + "\",\"mensaje\":\"" + mensaje + "\",\"timestamp\":\""
                + Instant.now() + "\",\"correlacion\":\"" + UUID.randomUUID() + "\"}");
    }
}
