package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Criterio determinista wazuh-evidencia-tecnica-1: que SI y que NO crea un incidente automatico por si solo (sin IA 1, sin BD). */
class EvidenciaTecnicaWazuhTest {

    private static java.util.Optional<IncidenteAutomaticoWazuh.Evidencia> ev(String regla, String evento, String amenaza, int fallos) {
        return IncidenteAutomaticoWazuh.evidenciaTecnica(regla, evento, amenaza, fallos, "WIN-LAB");
    }

    @Test
    void cincoFallosDeAutenticacionDelMismoAgenteSonEvidencia() {
        var e = ev("60122", "4625", null, 5).orElseThrow();
        assertEquals("ACCESO_NO_AUTORIZADO", e.categoria());
        assertEquals("FALLOS_AUTENTICACION_REPETIDOS", e.codigo());
        assertTrue(e.texto().contains("no prueban un acceso exitoso"), "no afirma compromiso");
    }

    @Test
    void menosDeCincoFallosNoCreanIncidenteAunqueSeanRelevantes() {
        for (int n = 0; n < 5; n++) assertTrue(ev("60122", "4625", null, n).isEmpty(), "fallos=" + n);
    }

    @Test
    void unInicioDeSesionExitosoNoEsEvidenciaAunqueHayaMuchos() {
        assertTrue(ev("60106", "4624", null, 50).isEmpty());
        assertTrue(ev("67022", "4624", null, 50).isEmpty());
    }

    @Test
    void defenderConNombreDeAmenazaEsEvidenciaPeroUnEscaneoNo() {
        assertEquals("MALWARE", ev("62123", "1116", "Trojan:Win32/Test", 0).orElseThrow().categoria());
        assertTrue(ev("62107", "1000", null, 0).isEmpty(), "escaneo iniciado");
        assertTrue(ev("62128", "1150", " ", 0).isEmpty(), "sin nombre de amenaza");
    }

    @Test
    void scaCisNuncaEsEvidenciaAunqueLleveAmenazaOFallos() {
        assertTrue(ev("19007", null, "X", 9).isEmpty());
        assertTrue(ev("19008", "4625", null, 9).isEmpty());
    }

    @Test
    void altaSeveridadSolaNoEsEvidenciaTecnica() {
        assertTrue(ev("554", null, null, 0).isEmpty());
        assertTrue(ev("750", null, null, 0).isEmpty(), "cambio de registro aislado");
    }

    @Test
    void laReglaDeCorrelacionDeWazuhEsLaMismaEvidenciaYNoSeSumaALosEventosQueLaComponen() {
        var e = ev("60204", null, null, 0).orElseThrow();
        assertEquals("FALLOS_AUTENTICACION_REPETIDOS", e.codigo()); // misma clave de agrupacion que los 4625: un solo incidente
        assertTrue(e.texto().contains("no prueban un acceso exitoso"));
    }

    @Test
    void defenderDistingueDeteccionDeAccionYNoInterpretaElRestoDeEstados() {
        assertTrue(ev("62123", "1116", "Trojan:Win32/X", 0).orElseThrow().texto().contains("deteccion"));
        assertTrue(ev("62123", "1117", "Trojan:Win32/X", 0).orElseThrow().texto().contains("accion ejecutada"));
        assertTrue(ev("62123", "1119", "Trojan:Win32/X", 0).orElseThrow().texto().contains("no interpretado"));
    }
}
