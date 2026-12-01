package com.incidesec.backend.integraciones.servicio;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * P-BD-10 / H-INT-08: unica via para rotar la clave maestra de las credenciales salientes (V7). Existe SOLO si el operador define
 * incidesec.integraciones.credenciales.recifrar.enabled=true (apagado por defecto; no es un endpoint). Procedimiento:
 * 1) clave nueva en INCIDESEC_CREDENCIALES_CLAVE y la anterior en INCIDESEC_CREDENCIALES_CLAVES_ANTERIORES; 2) arrancar una vez con la bandera;
 * 3) comprobar en el registro «recifradas=N» y volver a arrancar sin la bandera ni la clave anterior. Solo cuenta filas: nunca imprime claves ni secretos.
 * No altera el esquema: usa la misma operacion transaccional que ya cubre PrecongelacionBdTemporalIT con claves ficticias.
 */
@Component
@ConditionalOnProperty(prefix = "incidesec.integraciones.credenciales.recifrar", name = "enabled", havingValue = "true")
public class RecifradoRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RecifradoRunner.class);

    private final CredencialSalienteService credenciales;

    public RecifradoRunner(CredencialSalienteService credenciales) {
        this.credenciales = credenciales;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!credenciales.disponible()) {
            log.warn("recifrado omitido: no hay clave maestra vigente o la tabla V7 no esta disponible (recifradas=0)");
            return;
        }
        int n = credenciales.recifrarPendientes();
        log.info("recifrado de credenciales salientes terminado: recifradas={}. Retire la bandera y la clave anterior y reinicie.", n);
    }
}
