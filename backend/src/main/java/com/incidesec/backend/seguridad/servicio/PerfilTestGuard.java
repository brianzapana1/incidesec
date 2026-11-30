package com.incidesec.backend.seguridad.servicio;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * El perfil "test" relaja BCrypt y los limites. Para que esos valores no se usen por accidente en otro entorno,
 * el perfil solo puede arrancar si la base efectiva es exactamente Incidesec_test o una base DESECHABLE de reconstruccion incidesec_recon_xxxxxxxx (la misma que ya admite el
 * bootstrap, D-DB-55), que permite ejecutar Newman/Postman contra un entorno aislado sin tocar Incidesec_test.
 */
@Component
@Profile("test")
public class PerfilTestGuard implements ApplicationRunner {

    static final String BD_PERMITIDA = "Incidesec_test";
    static final java.util.regex.Pattern BD_DESECHABLE = java.util.regex.Pattern.compile("incidesec_recon_[a-z0-9]{8}");

    private final JdbcTemplate jdbc;

    public PerfilTestGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        String efectiva = jdbc.queryForObject("SELECT current_database()", String.class);
        if (!BD_PERMITIDA.equals(efectiva) && !(efectiva != null && BD_DESECHABLE.matcher(efectiva).matches())) {
            throw new IllegalStateException("El perfil 'test' solo puede usarse con la base " + BD_PERMITIDA
                    + " (base efectiva: " + efectiva + "). Arranque abortado.");
        }
    }
}
