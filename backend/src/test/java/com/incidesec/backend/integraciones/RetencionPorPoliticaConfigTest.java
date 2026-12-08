package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/**
 * La propiedad se activa en el escenario por la VARIABLE DE ENTORNO INCIDESEC_CORREO_EVALUACION_RETENCION_POR_POLITICA_DECIDE (escenario-actualizar.ps1 -ConRetencionPorPolitica).
 * Esta prueba demuestra que Spring la resuelve con el nombre real de la propiedad que lee EvaluacionCorreoProgramado (@Value), y que sin la variable vale false.
 */
class RetencionPorPoliticaConfigTest {

    private static final String PROPIEDAD = "incidesec.correo.evaluacion.retencion-por-politica-decide";

    @Test
    void laVariableDeEntornoActivaLaPropiedadYSinEllaEsFalse() {
        var con = new StandardEnvironment();
        con.getPropertySources().replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource("test", Map.of("INCIDESEC_CORREO_EVALUACION_RETENCION_POR_POLITICA_DECIDE", "true")));
        assertEquals("true", con.resolvePlaceholders("${" + PROPIEDAD + ":false}"));
        var sin = new StandardEnvironment();
        sin.getPropertySources().replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, new SystemEnvironmentPropertySource("test", Map.of()));
        assertEquals("false", sin.resolvePlaceholders("${" + PROPIEDAD + ":false}"));
    }
}
