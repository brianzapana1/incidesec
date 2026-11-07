package com.incidesec.backend.seguridad.servicio;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.config.SeguridadProperties;

/**
 * Solo existe si incidesec.bootstrap.enabled=true (apagado por defecto). No es un endpoint.
 * Antes de escribir comprueba la base EFECTIVA: solo se ejecuta si current_database() es exactamente
 * incidesec.bootstrap.bd-permitida (por defecto Incidesec_test), asi un bootstrap no llega a incidesec_dev por error.
 */
@Component
@ConditionalOnProperty(prefix = "incidesec.bootstrap", name = "enabled", havingValue = "true")
public class BootstrapRunner implements ApplicationRunner {

    private final BootstrapService servicio;
    private final SeguridadProperties props;
    private final JdbcTemplate jdbc;
    private final String bdPermitida;

    public BootstrapRunner(BootstrapService servicio, SeguridadProperties props, JdbcTemplate jdbc,
            @Value("${incidesec.bootstrap.bd-permitida:Incidesec_test}") String bdPermitida) {
        this.servicio = servicio;
        this.props = props;
        this.jdbc = jdbc;
        this.bdPermitida = bdPermitida;
    }

    @Override
    public void run(ApplicationArguments args) {
        String efectiva = jdbc.queryForObject("SELECT current_database()", String.class);
        if (!bdPermitida.equals(efectiva)) {
            throw new IllegalStateException("Bootstrap abortado: la base efectiva es '" + efectiva
                    + "' y solo se permite '" + bdPermitida + "'. No se escribio nada.");
        }
        servicio.ejecutar(props.bootstrap());
    }
}
