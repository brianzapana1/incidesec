package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Method;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regresion del HTTP 500 de GET /api/ingesta/correo/ordenes/evaluaciones/estado (cuarta corrida F8, 2026-11-28): el metodo estaba en una transaccion de solo
 * lectura pero fuenteGateway() lee la fuente con SELECT ... FOR SHARE, que PostgreSQL rechaza en solo lectura ("cannot execute SELECT FOR SHARE in a read-only
 * transaction"). Un mock no reproduce el motor de PostgreSQL: esta prueba fija la causa (ningun metodo del gateway puede ser readOnly); la respuesta real la cubren
 * EvaluacionCorreoV2IT (INCIERTA, PENDIENTE, SIN_EVALUACION, aislamiento, 400/403) y la consulta del guion F8.
 */
class EvaluacionCorreoTransaccionTest {

    @Test
    void losMetodosQueBloqueanLaFuenteNoSonDeSoloLectura() throws Exception {
        for (String nombre : List.of("estados", "pendientes", "resultado", "recibir")) {
            Method m = null;
            for (Method c : EvaluacionCorreoService.class.getDeclaredMethods()) if (c.getName().equals(nombre)) m = c;
            assertNotNull(m, nombre);
            Transactional t = m.getAnnotation(Transactional.class);
            assertNotNull(t, nombre + " debe ser transaccional");
            assertFalse(t.readOnly(), nombre + " llama a fuenteGateway() (FOR SHARE): no puede ser readOnly");
        }
    }
}
