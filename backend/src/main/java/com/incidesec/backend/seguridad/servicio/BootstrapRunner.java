package com.incidesec.backend.seguridad.servicio;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.config.SeguridadProperties;

/**
 * Solo existe si incidesec.bootstrap.enabled=true (apagado por defecto). No es un endpoint.
 * Antes de escribir comprueba la base EFECTIVA: solo se ejecuta si current_database() es exactamente
 * la constante BD_PERMITIDA (Incidesec_test, comparada con equals), asi un bootstrap no llega a incidesec_dev por error.
 */
@Component
@ConditionalOnProperty(prefix = "incidesec.bootstrap", name = "enabled", havingValue = "true")
public class BootstrapRunner implements ApplicationRunner {

    /** Constante (no configurable), como GuardiaBdPruebas y PerfilTestGuard. */
    static final String BD_PERMITIDA = "Incidesec_test";

    private final BootstrapService servicio;
    private final SeguridadProperties props;
    private final JdbcTemplate jdbc;

    public BootstrapRunner(BootstrapService servicio, SeguridadProperties props, JdbcTemplate jdbc) {
        this.servicio = servicio;
        this.props = props;
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        String efectiva = jdbc.queryForObject("SELECT current_database()", String.class);
        if (!BD_PERMITIDA.equals(efectiva)) {
            throw new IllegalStateException("Bootstrap abortado: la base efectiva es '" + efectiva
                    + "' y solo se permite '" + BD_PERMITIDA + "'. No se escribio nada.");
        }
        servicio.ejecutar(props.bootstrap());
    }
}
