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
 * una de BD_PERMITIDAS (comparadas con equals): Incidesec_test (laboratorio) o incidesec_staging (demostracion privada para el tribunal,
 * base NUEVA creada con el SQL integrado; Hito P). Asi un bootstrap nunca llega a incidesec_dev ni a otra base por error.
 */
@Component
@ConditionalOnProperty(prefix = "incidesec.bootstrap", name = "enabled", havingValue = "true")
public class BootstrapRunner implements ApplicationRunner {

    /** Constantes (no configurables), como GuardiaBdPruebas y PerfilTestGuard. */
    static final java.util.Set<String> BD_PERMITIDAS = java.util.Set.of("Incidesec_test", "incidesec_staging");
    /**
     * Base DESECHABLE de la prueba de reconstruccion desde cero (backend/scripts/reconstruir-bd.ps1): nombre fijo con 8 caracteres aleatorios
     * en minusculas, creada vacia por el script y borrada al terminar. Ninguna base de trabajo puede llamarse asi por casualidad.
     */
    static final java.util.regex.Pattern BD_RECONSTRUCCION = java.util.regex.Pattern.compile("incidesec_recon_[a-z0-9]{8}");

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
        if (efectiva == null || !(BD_PERMITIDAS.contains(efectiva) || BD_RECONSTRUCCION.matcher(efectiva).matches())) {
            throw new IllegalStateException("Bootstrap abortado: la base efectiva es '" + efectiva
                    + "' y solo se permite Incidesec_test, incidesec_staging o una base de reconstruccion incidesec_recon_xxxxxxxx. No se escribio nada.");
        }
        servicio.ejecutar(props.bootstrap());
    }
}
