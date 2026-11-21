package com.incidesec.backend.integraciones.config;

import java.io.IOException;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import com.incidesec.backend.integraciones.servicio.AutenticadorColector;
import com.incidesec.backend.integraciones.servicio.AutenticadorColector.ContextoColector;
import com.incidesec.backend.integraciones.servicio.ClaveApi;
import com.incidesec.backend.seguridad.config.SecurityConfig;
import com.incidesec.backend.seguridad.web.ApiException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Cadena de seguridad SEPARADA para {@code /api/ingesta/**} (colectores maquina a maquina). No lee la cookie de sesion ni el token CSRF
 * (no son para maquinas) y la cadena de la aplicacion web no autentica estas rutas: una sesion de navegador no sirve aqui y una clave de
 * API no sirve en el resto de la API. Sin estado, sin CORS (no es para navegadores). Limita el tamano del cuerpo ANTES de leerlo.
 */
@Configuration
public class ColectorSecurityConfig {

    public static final String AUTORIDAD = "COLECTOR_INGESTA";
    /** H-14: una clave de POLITICAS u ORDENES solo vale en su canal, y una de INGESTA solo para enviar eventos. */
    public static final String AUTORIDAD_POLITICAS = "COLECTOR_POLITICAS";
    public static final String AUTORIDAD_ORDENES = "COLECTOR_ORDENES";
    /** 100 eventos con metadatos de hasta 16 KiB cada uno caben con holgura. */
    public static final long MAX_CUERPO_BYTES = 2L * 1024 * 1024;

    /** Autenticacion de una peticion de colector. El principal es el {@link ContextoColector}; nunca contiene la clave. */
    static final class ColectorAuthentication extends AbstractAuthenticationToken {
        private final ContextoColector principal;

        ColectorAuthentication(ContextoColector principal) {
            super(List.of(new SimpleGrantedAuthority("COLECTOR_" + principal.ambito())));
            this.principal = principal;
            setAuthenticated(true);
        }

        @Override
        public Object getCredentials() {
            return null;
        }

        @Override
        public Object getPrincipal() {
            return principal;
        }
    }

    @Bean
    @Order(1)
    SecurityFilterChain cadenaColector(HttpSecurity http, AutenticadorColector autenticador) throws Exception {
        http.securityMatcher("/api/ingesta/**")
                .csrf(AbstractHttpConfigurer::disable)
                .cors(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/ingesta/correo/politicas", "/api/ingesta/correo/politicas/**").hasAuthority(AUTORIDAD_POLITICAS)
                        .requestMatchers("/api/ingesta/correo/ordenes", "/api/ingesta/correo/ordenes/**").hasAuthority(AUTORIDAD_ORDENES)
                        .anyRequest().hasAuthority(AUTORIDAD))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> SecurityConfig.escribir(res, 401, "CLAVE_API_INVALIDA", "Clave de API invalida."))
                        .accessDeniedHandler((req, res, ex) -> SecurityConfig.escribir(res, 403, "ACCESO_DENEGADO", "No tiene permiso para esta operacion.")))
                .addFilterBefore(new ColectorFilter(autenticador), AuthorizationFilter.class);
        return http.build();
    }

    /** Valida el tamano declarado del cuerpo y la clave de API; deja el contexto de seguridad solo para esta peticion. */
    static final class ColectorFilter extends OncePerRequestFilter {
        private final AutenticadorColector autenticador;

        ColectorFilter(AutenticadorColector autenticador) {
            this.autenticador = autenticador;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
            if (HttpMethod.OPTIONS.matches(req.getMethod())) {
                SecurityConfig.escribir(res, 403, "ACCESO_DENEGADO", "No tiene permiso para esta operacion.");
                return;
            }
            if (HttpMethod.POST.matches(req.getMethod())) {
                // Sin Content-Length no hay forma barata de acotar el cuerpo antes de leerlo: se exige.
                if (req.getHeader("Transfer-Encoding") != null) {
                    SecurityConfig.escribir(res, 411, "LONGITUD_REQUERIDA", "Se requiere la cabecera Content-Length.");
                    return;
                }
                long largo = req.getContentLengthLong();
                if (largo < 0) {
                    SecurityConfig.escribir(res, 411, "LONGITUD_REQUERIDA", "Se requiere la cabecera Content-Length.");
                    return;
                }
                if (largo > MAX_CUERPO_BYTES) {
                    SecurityConfig.escribir(res, 413, "CUERPO_DEMASIADO_GRANDE", "El cuerpo supera el maximo permitido.");
                    return;
                }
            }
            ContextoColector ctx;
            try {
                ctx = autenticador.autenticar(req.getHeader(ClaveApi.CABECERA), req.getRemoteAddr());
            } catch (org.springframework.dao.DataAccessException e) {
                SecurityConfig.escribir(res, 503, "COLECTOR_NO_DISPONIBLE", "Servicio no disponible.");
                return;
            } catch (ApiException e) {
                if (e.getReintentarEnSegundos() != null) res.setHeader("Retry-After", String.valueOf(e.getReintentarEnSegundos()));
                SecurityConfig.escribir(res, e.getEstado().value(), e.getCodigo(), e.getMessage());
                return;
            }
            SecurityContext contexto = SecurityContextHolder.createEmptyContext();
            contexto.setAuthentication(new ColectorAuthentication(ctx));
            SecurityContextHolder.setContext(contexto);
            try {
                chain.doFilter(req, res);
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
    }
}
