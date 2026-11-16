package com.incidesec.backend;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Activa las tareas @Scheduled: sondeo automatico de Wazuh, regla de notificaciones, correo de avisos y limpieza de sesiones. Cada tarea
 * conserva su propia bandera; esto solo enciende el planificador. Hasta 2026-11-15 @EnableScheduling existia unicamente dentro de
 * LimpiezaSesionesJob (apagado por defecto), de modo que fuera del perfil staging ninguna tarea programada llegaba a ejecutarse.
 * Las pruebas de integracion lo apagan (application-test.properties) e invocan las tareas directamente.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "incidesec.planificador.habilitado", havingValue = "true", matchIfMissing = true)
class Planificador {
}
