package com.incidesec.backend.integraciones.servicio;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Disparador del sondeo automatico de Wazuh (Fase B, 2026-11-14). Solo actua con el cliente PULL habilitado; revisa cada
 * incidesec.integraciones.wazuh.sondeo-automatico-revision-ms (5 s; antes 2 min, lo que impedia cumplir un intervalo de 30 s) que fuentes vencieron su intervalo. fixedDelay: nunca se solapa consigo
 * mismo; con un sondeo manual de la misma fuente en curso, esa fuente se omite (SONDEO_EN_CURSO). Se apaga con
 * INCIDESEC_WAZUH_SONDEO_AUTOMATICO=false. shortcut: una sola instancia del backend; con replicas, pg_try_advisory_lock por fuente.
 */
@Component
@ConditionalOnProperty(name = "incidesec.integraciones.wazuh.sondeo-automatico", havingValue = "true", matchIfMissing = true)
class SondeoWazuhProgramado {

    private final WazuhPullService pull;

    SondeoWazuhProgramado(WazuhPullService pull) {
        this.pull = pull;
    }

    @Scheduled(initialDelayString = "${incidesec.integraciones.wazuh.sondeo-automatico-revision-ms:5000}",
            fixedDelayString = "${incidesec.integraciones.wazuh.sondeo-automatico-revision-ms:5000}")
    void revisar() {
        pull.sondearProgramadas();
    }
}
