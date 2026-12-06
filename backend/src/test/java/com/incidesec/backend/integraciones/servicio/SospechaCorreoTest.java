package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.MotorCorreo.Clasificador;
import com.incidesec.backend.integraciones.servicio.MotorCorreo.Resultado;
import com.incidesec.backend.integraciones.servicio.MotorCorreo.Tipo;
import com.incidesec.backend.integraciones.servicio.SospechaCorreo.Nivel;

/** sospecha-correo-v1 y la rama de entrega por incertidumbre de motor-correo-v2 (casos limite, benignos y negativos). Sin BD ni red. */
class SospechaCorreoTest {

    @Test
    void sinSenalesEsNormalConCeroPuntosYLaAbstencionNoSuma() {
        var s = SospechaCorreo.calcular(Set.of(), "PASS", null);
        assertEquals(0, s.puntos());
        assertEquals(Nivel.NORMAL, s.nivel());
        assertTrue(s.motivos().isEmpty());
    }

    @Test
    void unEnlaceHtmlYAdjuntoComunesSiguenNormalPeroUnaUrlConIpEsSospechosa() {
        assertEquals(Nivel.NORMAL, SospechaCorreo.calcular(Set.of("ISC_URL", "ISC_HTML", "ISC_ADJUNTO"), "PASS", null).nivel());
        var s = SospechaCorreo.calcular(Set.of("ISC_URL", "ISC_URL_IP"), "PASS", null);
        assertEquals(25, s.puntos()); // ISC_URL_IP sustituye a ISC_URL: no se cuenta dos veces
        assertEquals(Nivel.SOSPECHOSO, s.nivel());
    }

    @Test
    void indicadoresCorrelacionadosDeIdentidadCuentanUnaVezElMasGrave() {
        var s = SospechaCorreo.calcular(Set.of("ISC_REPLY_TO_DISTINTO", "ISC_REMITENTE_SOBRE_DISTINTO"), "PASS", null);
        assertEquals(15, s.puntos());
        assertEquals(1, s.motivos().size());
    }

    @Test
    void dmarcFailMasIdentidadDistintaEsSospechosoYConPhishingDeIaEsAltaConTope100() {
        assertEquals(Nivel.SOSPECHOSO, SospechaCorreo.calcular(Set.of(), "FAIL", null).nivel());
        assertEquals(Nivel.SOSPECHOSO, SospechaCorreo.calcular(Set.of("ISC_REPLY_TO_DISTINTO"), "FAIL", null).nivel());
        assertEquals(Nivel.ALTA, SospechaCorreo.calcular(Set.of(), "PASS", "PHISHING").nivel());
        assertEquals(100, SospechaCorreo.calcular(Set.of("ISC_SIN_FROM", "ISC_URL_IP", "ISC_SIN_DATE", "ISC_SIN_MESSAGE_ID"), "FAIL", "PHISHING").puntos());
    }

    // ------------------------------------------------------------ entrega por incertidumbre (politica explicita)

    private static Resultado abst(boolean politica, String candidata, String accion, String dmarc, boolean truncado, boolean validado, String... isc) {
        return MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(isc), dmarc, accion, truncado, new Clasificador(null, true, validado), null, true, candidata, politica));
    }

    @Test
    void sinPoliticaLaAbstencionSigueIncierta() {
        Resultado r = abst(false, "LEGITIMO", "ENTREGAR", "PASS", false, true);
        assertEquals(Tipo.INCIERTA, r.tipo());
        assertEquals(java.util.List.of("ABSTENCION"), r.motivos());
    }

    @Test
    void conPoliticaYSospechaBajaSeEntregaConMotivoExplicito() {
        Resultado r = abst(true, "LEGITIMO", "ENTREGAR", "PASS", false, true, "ISC_HTML", "ISC_URL");
        assertEquals(Tipo.DECIDIDA, r.tipo());
        assertEquals("ENTREGAR", r.veredicto());
        assertEquals("LEGITIMO", r.categoria());
        assertEquals(java.util.List.of("ABSTENCION", "ENTREGA_POR_INCERTIDUMBRE_SOSPECHA_BAJA"), r.motivos());
    }

    @Test
    void conPoliticaPeroConCualquierCondicionAdversaNuncaSeEntrega() {
        assertEquals(Tipo.INCIERTA, abst(true, "SPAM", "ENTREGAR", "PASS", false, true).tipo()); // candidata no legitima
        assertEquals(Tipo.INCIERTA, abst(true, null, "ENTREGAR", "PASS", false, true).tipo()); // sin candidata
        assertEquals(Tipo.INCIERTA, abst(true, "LEGITIMO", "RETENER", "PASS", false, true).tipo()); // politica de retencion
        assertEquals(Tipo.INCIERTA, abst(true, "LEGITIMO", "ADVERTIR", "PASS", false, true).tipo());
        assertEquals(Tipo.INCIERTA, abst(true, "LEGITIMO", "ENTREGAR", "FAIL", false, true).tipo()); // DMARC fallo
        assertEquals(Tipo.INCIERTA, abst(true, "LEGITIMO", "ENTREGAR", "PASS", true, true).tipo()); // truncado
        assertEquals(Tipo.INCIERTA, abst(true, "LEGITIMO", "ENTREGAR", "PASS", false, true, "ISC_MIME_MALFORMADO").tipo()); // analisis incompleto
        Resultado sospechoso = abst(true, "LEGITIMO", "ENTREGAR", "PASS", false, true, "ISC_URL_IP");
        assertEquals(Tipo.INCIERTA, sospechoso.tipo());
        assertEquals(java.util.List.of("ABSTENCION", "SOSPECHA_SOSPECHOSO"), sospechoso.motivos()); // sigue retenida y resoluble
        Resultado critico = abst(true, "LEGITIMO", "ENTREGAR", "PASS", false, true, "ISC_ADJUNTO_EJECUTABLE");
        assertEquals("BLOQUEAR", critico.veredicto()); // la regla tecnica critica conserva su precedencia
    }

    @Test
    void sinIaOConModeloNoValidadoNoHayEntregaAutomatica() {
        assertEquals(Tipo.REINTENTAR, MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(), "PASS", "ENTREGAR", false, null, "IA_NO_DISPONIBLE", true, "LEGITIMO", true)).tipo());
        Resultado r = MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(), "PASS", "ENTREGAR", false, new Clasificador(null, true, false), null, false, "LEGITIMO", true));
        assertEquals(Tipo.INCIERTA, r.tipo());
        assertEquals(java.util.List.of("MODELO_NO_VALIDADO"), r.motivos());
    }
}
