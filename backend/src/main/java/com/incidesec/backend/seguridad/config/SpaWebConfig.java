package com.incidesec.backend.seguridad.config;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Sirve el frontend compilado (React) desde el mismo origen que la API (despliegue cloud de demostracion: una sola URL HTTPS, sin CORS entre dos origenes).
 * Solo si incidesec.web.spa.habilitada=true; apagado por defecto, asi que el laboratorio y el desarrollo no cambian.
 * Reglas del respaldo SPA: una ruta sin extension que no empieza por api/ devuelve index.html (recarga directa de /riesgos/perfil, /incidentes/{id}...);
 * un archivo con extension inexistente y TODA ruta /api/** inexistente siguen siendo 404 (nunca se transforma un error de API en HTML).
 */
@Configuration
@ConditionalOnProperty(name = "incidesec.web.spa.habilitada", havingValue = "true")
public class SpaWebConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Los archivos con huella en el nombre (Vite) son inmutables: cache larga.
        registry.addResourceHandler("/assets/**").addResourceLocations("classpath:/static/assets/")
                .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable());
        registry.addResourceHandler("/**").addResourceLocations("classpath:/static/")
                .setCacheControl(CacheControl.noCache())
                .resourceChain(true).addResolver(new RespaldoSpa());
    }

    static final class RespaldoSpa extends PathResourceResolver {
        @Override
        protected Resource getResource(String ruta, Resource ubicacion) throws IOException {
            Resource r = ubicacion.createRelative(ruta);
            if (!ruta.isEmpty() && !ruta.endsWith("/") && r.exists() && r.isReadable()) {
                return r;
            }
            if (ruta.startsWith("api/") || ruta.equals("api") || ruta.contains(".")) {
                return null; // 404 real: API o archivo estatico inexistente
            }
            Resource indice = new ClassPathResource("static/index.html");
            return indice.exists() ? indice : null;
        }
    }
}
