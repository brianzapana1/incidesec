package com.incidesec.backend.ia.config;

import java.io.IOException;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.OncePerRequestFilter;

import com.incidesec.backend.seguridad.config.SecurityConfig;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Limita el cuerpo JSON de /api/ia/* ANTES de que Spring MVC lo lea (Spring no acota JSON): una decision o consulta legitima ocupa pocos KiB.
 * Sin Content-Length (envio por trozos) no se puede acotar barato: se rechaza.
 */
@Configuration
public class LimiteCuerpoIaConfig {

    public static final long MAX_CUERPO_BYTES = 64 * 1024;

    @Bean
    FilterRegistrationBean<OncePerRequestFilter> limiteCuerpoIa() {
        FilterRegistrationBean<OncePerRequestFilter> r = new FilterRegistrationBean<>(new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
                if ("POST".equals(req.getMethod())) {
                    if (req.getHeader("Transfer-Encoding") != null) {
                        SecurityConfig.escribir(res, 411, "LONGITUD_REQUERIDA", "Se requiere la cabecera Content-Length.");
                        return;
                    }
                    if (req.getContentLengthLong() > MAX_CUERPO_BYTES) {
                        SecurityConfig.escribir(res, 413, "CUERPO_DEMASIADO_GRANDE", "El cuerpo supera el maximo permitido.");
                        return;
                    }
                }
                chain.doFilter(req, res);
            }
        });
        r.addUrlPatterns("/api/ia/*");
        r.setName("limiteCuerpoIa");
        return r;
    }
}
