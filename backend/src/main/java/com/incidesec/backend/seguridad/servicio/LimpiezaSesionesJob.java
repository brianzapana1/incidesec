package com.incidesec.backend.seguridad.servicio;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Apagado por defecto (incidesec.sesion.limpieza-activa=false). Corre una vez al dia. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "incidesec.sesion", name = "limpieza-activa", havingValue = "true")
public class LimpiezaSesionesJob {

    private static final Logger log = LoggerFactory.getLogger(LimpiezaSesionesJob.class);

    private final SesionService sesiones;

    public LimpiezaSesionesJob(SesionService sesiones) {
        this.sesiones = sesiones;
    }

    @Scheduled(cron = "${incidesec.sesion.limpieza-cron:0 30 3 * * *}")
    void limpiar() {
        log.info("Limpieza de sesiones vencidas: {} eliminadas", sesiones.limpiarVencidas(Instant.now()));
    }
}
