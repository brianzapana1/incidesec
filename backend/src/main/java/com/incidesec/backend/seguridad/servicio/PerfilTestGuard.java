package com.incidesec.backend.seguridad.servicio;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * El perfil "test" relaja BCrypt y los limites. Para que esos valores no se usen por accidente en otro entorno,
 * el perfil solo puede arrancar si la base efectiva es exactamente Incidesec_test.
 */
@Component
@Profile("test")
public class PerfilTestGuard implements ApplicationRunner {

    static final String BD_PERMITIDA = "Incidesec_test";

    private final JdbcTemplate jdbc;

    public PerfilTestGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        String efectiva = jdbc.queryForObject("SELECT current_database()", String.class);
        if (!BD_PERMITIDA.equals(efectiva)) {
            throw new IllegalStateException("El perfil 'test' solo puede usarse con la base " + BD_PERMITIDA
                    + " (base efectiva: " + efectiva + "). Arranque abortado.");
        }
    }
}
