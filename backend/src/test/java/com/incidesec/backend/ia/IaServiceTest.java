package com.incidesec.backend.ia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.ia.servicio.ClienteIa;
import com.incidesec.backend.ia.servicio.IaServiceAcceso;
import com.incidesec.backend.ia.web.dto.IaDtos.DecisionRequest;
import com.incidesec.backend.seguridad.web.ApiException;

/** Reglas puras de la asistencia de IA (sin Spring ni PostgreSQL). */
class IaServiceTest {

    private static String validar(String decision, String motivo, Map<String, Object> mod, String tipo) {
        return IaServiceAcceso.validarDecision(new DecisionRequest(decision, motivo, mod), motivo, tipo);
    }

    @Test
    void decisionExigeMotivoYSalidaSegunElTipo() {
        assertNull(validar("ACEPTADA", null, null, "RESUMEN"));
        assertThrows(ApiException.class, () -> validar("RECHAZADA", "", null, "RESUMEN"));
        assertThrows(ApiException.class, () -> validar("MODIFICADA", "m", null, "RESUMEN"));
        assertThrows(ApiException.class, () -> validar("ACEPTADA", null, Map.of("x", 1), "RESUMEN"));
        assertEquals("{\"x\":1}", validar("MODIFICADA", "m", Map.of("x", 1), "RESUMEN"));
    }

    @Test
    void clasificacionModificadaSoloAceptaTaxonomiaV2() {
        assertEquals("{\"categoriaCanonica\":\"MALWARE\"}", validar("MODIFICADA", "m", Map.of("categoriaCanonica", "MALWARE"), "CLASIFICACION"));
        assertTrue(validar("MODIFICADA", "m", Map.of("estado", "EVIDENCIA_INSUFICIENTE"), "CLASIFICACION").contains("EVIDENCIA_INSUFICIENTE"));
        ApiException e = assertThrows(ApiException.class, () -> validar("MODIFICADA", "m", Map.of("categoriaCanonica", "SPAM"), "CLASIFICACION"));
        assertEquals("DECISION_INVALIDA", e.getCodigo());
        assertThrows(ApiException.class, () -> validar("MODIFICADA", "m", Map.of("estado", "ABSTENCION"), "CLASIFICACION"));
        assertThrows(ApiException.class, () -> validar("MODIFICADA", "m", Map.of("categoriaCanonica", "MALWARE", "extra", 1), "CLASIFICACION"));
        assertThrows(ApiException.class, () -> validar("MODIFICADA", "m", Map.of("x", "y".repeat(9000)), "RESUMEN"));
    }

    @Test
    void clienteSoloLoopbackYDeshabilitadoPorDefecto() {
        assertTrue(IaServiceAcceso.esLoopback("127.0.0.1") && IaServiceAcceso.esLoopback("localhost") && IaServiceAcceso.esLoopback("::1"));
        assertFalse(IaServiceAcceso.esLoopback("203.0.113.10"));
        assertThrows(IllegalStateException.class, () -> new ClienteIa(true, "http://203.0.113.10:8090", 1000, "t", 2, 100));
        assertThrows(IllegalStateException.class, () -> new ClienteIa(true, "http://127.0.0.1:8090", 1000, " ", 2, 100)); // sin token: no arranca
        // cloud: remoto solo con https:// Y la bandera; sin credenciales en la URL
        assertThrows(IllegalStateException.class, () -> new ClienteIa(true, "https://ia.ejemplo.test", 1000, "t", 2, 100, false));
        assertThrows(IllegalStateException.class, () -> new ClienteIa(true, "http://ia.ejemplo.test", 1000, "t", 2, 100, true));
        assertThrows(IllegalStateException.class, () -> new ClienteIa(true, "https://u:p@ia.ejemplo.test", 1000, "t", 2, 100, true));
        assertThrows(IllegalStateException.class, () -> new ClienteIa(true, "https://ia.ejemplo.test", 1000, "", 2, 100, true));
        assertTrue(new ClienteIa(true, "https://ia.ejemplo.test", 1000, "t", 2, 100, true).habilitada());
        ClienteIa apagado = new ClienteIa(false, "http://203.0.113.10:8090", 1000, "", 2, 100);
        ApiException e = assertThrows(ApiException.class, () -> apagado.get("/v1/estado"));
        assertEquals("IA_DESHABILITADA", e.getCodigo());
    }
}
