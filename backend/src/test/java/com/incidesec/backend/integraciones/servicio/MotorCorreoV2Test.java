package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.MotorCorreo.Clasificador;
import com.incidesec.backend.integraciones.servicio.MotorCorreo.Resultado;
import com.incidesec.backend.integraciones.servicio.MotorCorreo.Tipo;

/** motor-correo-v2: IA 1 decide, el motor aplica politicas y reglas tecnicas y falla cerrado; Nexo no es una entrada. Sin BD ni red. */
class MotorCorreoV2Test {

    private static Resultado ev(Clasificador c, String fallo, String accion, String dmarc, boolean truncado, boolean permitirNoValidado, String... isc) {
        return MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(isc), dmarc, accion, truncado, c, fallo, permitirNoValidado));
    }

    private static Clasificador ia1(String cat) {
        return new Clasificador(cat, false, true);
    }

    @Test
    void ia1LegitimoSeEntregaSalvoPoliticaRetenerODmarcFail() {
        Resultado r = ev(ia1("LEGITIMO"), null, "ENTREGAR", "PASS", false, false);
        assertEquals(Tipo.DECIDIDA, r.tipo());
        assertEquals("ENTREGAR", r.veredicto());
        assertEquals("LEGITIMO", r.categoria());
        assertEquals(java.util.List.of("IA1_LEGITIMO"), r.motivos());
        Resultado p = ev(ia1("LEGITIMO"), null, "RETENER", "PASS", false, false);
        assertEquals("RETENER_LIBERABLE", p.veredicto()); // la politica RETENER se respeta aunque IA 1 diga LEGITIMO
        assertEquals(java.util.List.of("POLITICA_RETENER"), p.motivos());
        Resultado d = ev(ia1("LEGITIMO"), null, "ENTREGAR", "FAIL", false, false);
        assertEquals("RETENER_LIBERABLE", d.veredicto());
        assertEquals(java.util.List.of("DMARC_FAIL"), d.motivos());
        assertEquals(java.util.List.of("POLITICA_RETENER", "DMARC_FAIL"), ev(ia1("LEGITIMO"), null, "RETENER", "FAIL", false, false).motivos());
    }

    @Test
    void ia1SpamSeRetieneSinLiberacionYPhishingSeBloquea() {
        Resultado s = ev(ia1("SPAM"), null, "ENTREGAR", "PASS", false, false);
        assertEquals("RETENER_NO_LIBERABLE", s.veredicto());
        assertEquals("SPAM", s.categoria());
        Resultado f = ev(ia1("PHISHING"), null, "ENTREGAR", "PASS", false, false);
        assertEquals("BLOQUEAR", f.veredicto());
        assertEquals("PHISHING", f.categoria());
        // una politica ENTREGAR nunca rebaja lo que IA 1 clasifica como riesgo
        assertEquals("BLOQUEAR", ev(ia1("PHISHING"), null, "ENTREGAR", "PASS", false, false).veredicto());
    }

    @Test
    void ia1AbstencionNoEntregaNuncaEsIncierta() {
        for (String accion : new String[] { "ENTREGAR", "ADVERTIR", "RETENER" }) {
            Resultado r = ev(new Clasificador(null, true, true), null, accion, "PASS", false, false);
            assertEquals(Tipo.INCIERTA, r.tipo(), accion);
            assertEquals(null, r.veredicto());
            assertEquals(java.util.List.of("ABSTENCION"), r.motivos());
        }
        assertEquals(Tipo.INCIERTA, ev(new Clasificador("LEGITIMO", true, true), null, "ENTREGAR", "PASS", false, false).tipo()); // abstencion manda sobre la clase
    }

    @Test
    void ia1NoDisponibleOSalidaInvalidaReintentaYNuncaEntrega() {
        Resultado n = ev(null, null, "ENTREGAR", "PASS", false, false);
        assertEquals(Tipo.REINTENTAR, n.tipo());
        assertEquals(java.util.List.of("IA_NO_DISPONIBLE"), n.motivos());
        assertEquals(java.util.List.of("SALIDA_INVALIDA"), ev(ia1("LEGITIMO"), "SALIDA_INVALIDA", "ENTREGAR", "PASS", false, false).motivos());
        assertEquals(Tipo.REINTENTAR, ev(ia1("LEGITIMO"), "IA_NO_DISPONIBLE", "ENTREGAR", "PASS", false, false).tipo());
    }

    @Test
    void adjuntoPeligrosoBloqueaSiempreAunqueIa1FalleSeAbstengaODigaLegitimo() {
        for (Clasificador c : new Clasificador[] { null, new Clasificador(null, true, true), ia1("LEGITIMO"), ia1("SPAM") }) {
            Resultado r = ev(c, c == null ? "IA_NO_DISPONIBLE" : null, "ENTREGAR", "PASS", false, false, "ISC_ADJUNTO_EJECUTABLE");
            assertEquals("BLOQUEAR", r.veredicto());
            assertEquals("MALWARE_INDICIO", r.categoria());
            assertEquals(java.util.List.of("TECNICO_ADJUNTO_PELIGROSO"), r.motivos());
        }
        assertEquals("BLOQUEAR", ev(ia1("LEGITIMO"), null, "ENTREGAR", "PASS", false, false, "ISC_ADJUNTO_MACROS").veredicto());
        assertEquals("BLOQUEAR", ev(ia1("LEGITIMO"), null, "ENTREGAR", "PASS", false, false, "ISC_DOBLE_EXTENSION").veredicto());
    }

    @Test
    void modeloNoValidadoYAnalisisIncompletoFallanCerrado() {
        Clasificador borrador = new Clasificador("LEGITIMO", false, false);
        assertEquals(java.util.List.of("MODELO_NO_VALIDADO"), ev(borrador, null, "ENTREGAR", "PASS", false, false).motivos());
        assertEquals("ENTREGAR", ev(borrador, null, "ENTREGAR", "PASS", false, true).veredicto()); // solo con el permiso explicito de laboratorio
        assertEquals(java.util.List.of("ENTRADA_INCOMPLETA"), ev(ia1("LEGITIMO"), null, "ENTREGAR", "PASS", true, false).motivos());
        assertEquals(java.util.List.of("ENTRADA_INCOMPLETA"), ev(ia1("LEGITIMO"), null, "ENTREGAR", "PASS", false, false, "ISC_MIME_MALFORMADO").motivos());
        assertEquals(java.util.List.of("SALIDA_INVALIDA"), ev(ia1("MALWARE_INDICIO"), null, "ENTREGAR", "PASS", false, false).motivos()); // categoria fuera del contrato
    }

    @Test
    void laVersionEsDistintaYElMotorV1SeConservaSinCambios() {
        assertEquals("motor-correo-v2", MotorCorreoV2.VERSION);
        assertEquals("motor-correo-v1", MotorCorreo.VERSION);
        // v1 sigue exigiendo consenso: con IA 2 en desacuerdo queda INCIERTA (regresion de trazabilidad)
        Resultado v1 = MotorCorreo.evaluar(new MotorCorreo.Entrada(Set.of(), "PASS", "ENTREGAR", false, ia1("LEGITIMO"), "PHISHING", null, false));
        assertNotNull(v1);
        assertEquals(java.util.List.of("DESACUERDO"), v1.motivos());
        // v2 NO recibe la categoria de Nexo: la misma clasificacion de IA 1 se entrega
        assertEquals("ENTREGAR", ev(ia1("LEGITIMO"), null, "ENTREGAR", "PASS", false, false).veredicto());
    }
}
