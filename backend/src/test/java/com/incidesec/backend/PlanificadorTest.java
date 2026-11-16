package com.incidesec.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;

/** Sin el procesador de @Scheduled ninguna tarea programada corre (sondeo Wazuh, notificaciones): debe existir por defecto. */
class PlanificadorTest {

    private final ApplicationContextRunner contexto = new ApplicationContextRunner().withUserConfiguration(Planificador.class);

    @Test
    void elPlanificadorEstaEncendidoPorDefectoYSeApagaSoloDeFormaExplicita() {
        contexto.run(c -> assertEquals(1, c.getBeansOfType(ScheduledAnnotationBeanPostProcessor.class).size()));
        contexto.withPropertyValues("incidesec.planificador.habilitado=false")
                .run(c -> assertEquals(0, c.getBeansOfType(ScheduledAnnotationBeanPostProcessor.class).size()));
    }
}
