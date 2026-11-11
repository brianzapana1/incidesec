package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.ClaveApi;
import com.incidesec.backend.integraciones.servicio.LimitadorColector;

class ClaveApiTest {

    @Test
    void generaClavesUnicasConFormatoYHuellaSha256() {
        Set<String> vistas = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            ClaveApi.Generada k = ClaveApi.generar();
            assertTrue(vistas.add(k.completa()), "no debe repetirse");
            assertTrue(k.completa().matches("^isc_[A-Za-z0-9]{24}\\.[A-Za-z0-9_-]{43}$"), k.completa().length() + " caracteres");
            assertEquals(64, k.huella().length());
            assertTrue(k.huella().matches("^[0-9a-f]{64}$"));
            assertNotEquals(k.secreto(), k.huella());
            assertFalse(k.huella().contains(k.secreto()));
        }
    }

    @Test
    void analizaSoloLaFormaExactaYLaHuellaCoincideConElSecretoOriginal() {
        ClaveApi.Generada k = ClaveApi.generar();
        var p = ClaveApi.analizar(k.completa()).orElseThrow();
        assertEquals(k.identificadorPublico(), p.identificadorPublico());
        assertEquals(k.secreto(), p.secreto());
        assertTrue(ClaveApi.coincide(k.huella(), p.secreto()));
        assertFalse(ClaveApi.coincide(k.huella(), ClaveApi.generar().secreto()));
        for (String mala : new String[] { null, "", " ", "isc_", "isc_abc.def", k.completa() + "x", " " + k.completa(), k.completa().substring(4),
                "ISC_" + k.completa().substring(4), k.completa().replace('.', ':'), "Bearer " + k.completa(), k.completa() + "\n",
                "isc_" + k.identificadorPublico() + "." + k.secreto().substring(1), "x".repeat(500) }) {
            assertTrue(ClaveApi.analizar(mala).isEmpty(), "debe rechazar: " + mala);
        }
    }

    @Test
    void limitadorConcedeHastaElMaximoPorVentanaYSeReiniciaAlVencer() {
        Instant[] ahora = { Instant.parse("2026-11-10T12:00:00Z") };
        Clock reloj = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId z) { return this; }
            @Override public Instant instant() { return ahora[0]; }
        };
        LimitadorColector l = new LimitadorColector(3, 2, reloj);
        for (int i = 0; i < 3; i++) assertEquals(0, l.reservarCredencial("c1"));
        assertTrue(l.reservarCredencial("c1") > 0, "la cuarta peticion de la misma credencial se limita");
        assertEquals(0, l.reservarCredencial("c2"), "otra credencial tiene su propio cupo");
        assertEquals(0, l.esperaPorIp("1.1.1.1"));
        l.registrarFalloIp("1.1.1.1");
        l.registrarFalloIp("1.1.1.1");
        assertTrue(l.esperaPorIp("1.1.1.1") > 0, "tras 2 fallos la IP queda bloqueada");
        assertEquals(0, l.esperaPorIp("2.2.2.2"));
        assertTrue(l.permiteAuditarFallo("c1"));
        assertFalse(l.permiteAuditarFallo("c1"), "una sola auditoria por credencial y minuto");
        ahora[0] = ahora[0].plus(Duration.ofSeconds(61));
        assertEquals(0, l.reservarCredencial("c1"));
        assertEquals(0, l.esperaPorIp("1.1.1.1"));
    }
}
