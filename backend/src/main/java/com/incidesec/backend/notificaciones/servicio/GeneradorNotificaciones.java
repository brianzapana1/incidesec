package com.incidesec.backend.notificaciones.servicio;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.incidesec.backend.notificaciones.repositorio.NotificacionRepositorio;

/**
 * Planificador de la regla SENAL_RELEVANTE. APAGADO por defecto (INCIDESEC_NOTIFICACIONES_SENALES=true lo enciende): escribe en la base,
 * asi que nunca debe correr contra incidesec_dev. Va separado de la ingesta a proposito: un fallo aqui no revierte un lote de senales, y
 * la sentencia es idempotente, asi que un ciclo perdido se recupera en el siguiente. fixedDelay: no se solapa consigo mismo.
 * shortcut: una sola instancia del backend; con replicas la idempotencia evita duplicados pero ambas ejecutarian la consulta.
 */
@Component
@ConditionalOnProperty(name = "incidesec.notificaciones.senales-relevantes", havingValue = "true")
class GeneradorNotificaciones {

    private static final Logger log = LoggerFactory.getLogger(GeneradorNotificaciones.class);

    private final NotificacionService servicio;

    GeneradorNotificaciones(NotificacionService servicio, NotificacionRepositorio repo) {
        repo.prohibirBaseDeDesarrollo();
        this.servicio = servicio;
    }

    @Scheduled(initialDelayString = "${incidesec.notificaciones.revision-ms:60000}", fixedDelayString = "${incidesec.notificaciones.revision-ms:60000}")
    void revisar() {
        try {
            int n = servicio.generarSenalesRelevantes();
            if (n > 0) log.info("notificaciones: {} creadas por la regla SENAL_RELEVANTE", n);
        } catch (RuntimeException e) {
            log.warn("notificaciones: la regla SENAL_RELEVANTE fallo ({}); se reintenta en el siguiente ciclo", e.getClass().getSimpleName());
        }
    }
}
