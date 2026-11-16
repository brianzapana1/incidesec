package com.incidesec.backend.integraciones.servicio;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Barrido de ordenes de correo (H-13): cancela las vencidas (EXPIRADA) y alerta las EN_PROCESO atascadas. fixedDelay: no se solapa consigo mismo;
 * con varias instancias, expirar usa SKIP LOCKED y la alerta se deduplica en la auditoria. No escribe en incidesec_dev (base de desarrollo).
 * Se apaga con incidesec.correo.ordenes.barrido=false.
 */
@Component
@ConditionalOnProperty(name = "incidesec.correo.ordenes.barrido", havingValue = "true", matchIfMissing = true)
class OrdenesCorreoProgramado {

    private static final Logger LOG = LoggerFactory.getLogger(OrdenesCorreoProgramado.class);

    private final OrdenCorreoService ordenes;
    private final JdbcTemplate jdbc;

    OrdenesCorreoProgramado(OrdenCorreoService ordenes, JdbcTemplate jdbc) {
        this.ordenes = ordenes;
        this.jdbc = jdbc;
    }

    @Scheduled(initialDelayString = "${incidesec.correo.ordenes.barrido-ms:60000}", fixedDelayString = "${incidesec.correo.ordenes.barrido-ms:60000}")
    void barrer() {
        try {
            if ("incidesec_dev".equals(jdbc.queryForObject("SELECT current_database()", String.class))) return;
            int[] r = ordenes.barrer();
            if (r[0] + r[1] > 0) LOG.warn("Ordenes de correo: {} vencidas canceladas, {} EN_PROCESO atascadas senaladas", r[0], r[1]);
        } catch (RuntimeException e) {
            LOG.error("Barrido de ordenes de correo fallido: {}", e.getClass().getSimpleName()); // sin mensaje: puede traer datos
        }
    }
}
