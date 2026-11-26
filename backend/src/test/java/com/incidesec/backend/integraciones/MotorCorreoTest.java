package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.MotorCorreo;
import com.incidesec.backend.integraciones.servicio.MotorCorreo.Clasificador;
import com.incidesec.backend.integraciones.servicio.MotorCorreo.Entrada;
import com.incidesec.backend.integraciones.servicio.MotorCorreo.Resultado;
import com.incidesec.backend.integraciones.servicio.MotorCorreo.Tipo;

/** motor-correo-v1 (doc 22 sec. 6): una prueba por fila de la tabla, en orden de prioridad. Sin Spring ni base de datos. */
class MotorCorreoTest {

    private static Clasificador c(String categoria) {
        return new Clasificador(categoria, false, true);
    }

    private static Entrada e(Set<String> isc, String dmarc, String accion, boolean truncado, Clasificador c, String l, String fallo, boolean permitir) {
        return new Entrada(isc, dmarc, accion, truncado, c, l, fallo, permitir);
    }

    /** Entrada sana: sin indicadores, DMARC PASS, accion ENTREGAR, modelo validado. */
    private static Entrada ok(String c, String l) {
        return e(Set.of(), "PASS", "ENTREGAR", false, c(c), l, null, false);
    }

    private static void esperar(Resultado r, Tipo tipo, String categoria, String veredicto, String... motivos) {
        assertEquals(tipo, r.tipo());
        assertEquals(categoria, r.categoria());
        assertEquals(veredicto, r.veredicto());
        assertEquals(List.of(motivos), r.motivos());
    }

    @Test
    void version() {
        assertEquals("motor-correo-v1", MotorCorreo.VERSION);
    }

    @Test
    void fila1AdjuntoPeligrosoBloqueaAunqueLasIaFallenOLleguenLegitimas() {
        for (String isc : List.of("ISC_ADJUNTO_EJECUTABLE", "ISC_ADJUNTO_MACROS", "ISC_DOBLE_EXTENSION")) {
            esperar(MotorCorreo.evaluar(e(Set.of(isc, "ISC_URL"), "PASS", "ENTREGAR", false, c("LEGITIMO"), "LEGITIMO", null, false)), Tipo.DECIDIDA,
                    "MALWARE_INDICIO", "BLOQUEAR", "TECNICO_ADJUNTO_PELIGROSO");
            esperar(MotorCorreo.evaluar(e(Set.of(isc), null, "ENTREGAR", false, null, null, "IA_NO_DISPONIBLE", false)), Tipo.DECIDIDA, "MALWARE_INDICIO", "BLOQUEAR",
                    "TECNICO_ADJUNTO_PELIGROSO");
            // incluso con modelo no validado, truncado o abstencion: la regla 1 va primero
            esperar(MotorCorreo.evaluar(e(Set.of(isc), "FAIL", "RETENER", true, new Clasificador(null, true, false), "INCIERTO", null, false)), Tipo.DECIDIDA,
                    "MALWARE_INDICIO", "BLOQUEAR", "TECNICO_ADJUNTO_PELIGROSO");
        }
    }

    @Test
    void fila2FaltaUnaIaOFalloReintenta() {
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", false, null, "LEGITIMO", null, false)), Tipo.REINTENTAR, null, null, "IA_NO_DISPONIBLE");
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", false, c("SPAM"), null, null, false)), Tipo.REINTENTAR, null, null, "IA_NO_DISPONIBLE");
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", false, c("SPAM"), "SPAM", "IA_NO_DISPONIBLE", false)), Tipo.REINTENTAR, null, null, "IA_NO_DISPONIBLE");
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", false, c("SPAM"), null, "SALIDA_INVALIDA", false)), Tipo.REINTENTAR, null, null, "SALIDA_INVALIDA");
        // el fallo va antes que las filas 3 a 10
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", true, new Clasificador("SPAM", false, false), null, "IA_NO_DISPONIBLE", false)), Tipo.REINTENTAR, null,
                null, "IA_NO_DISPONIBLE");
    }

    @Test
    void fila3ModeloNoValidadoEsInciertaSalvoPermisoDeLaboratorio() {
        Clasificador borrador = new Clasificador("PHISHING", false, false);
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", false, borrador, "PHISHING", null, false)), Tipo.INCIERTA, "INCIERTO", null, "MODELO_NO_VALIDADO");
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", false, borrador, "LEGITIMO", null, false)), Tipo.INCIERTA, "INCIERTO", null, "MODELO_NO_VALIDADO");
        // con el permiso explicito se sigue a las demas filas
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", false, borrador, "PHISHING", null, true)), Tipo.DECIDIDA, "PHISHING", "BLOQUEAR", "AMBAS_IA_PHISHING");
    }

    @Test
    void fila4AnalisisIncompletoOTruncadoEsIncierta() {
        for (String isc : List.of("ISC_CABECERA_MALFORMADA", "ISC_MIME_MALFORMADO", "ISC_LIMITE_ANALISIS", "ISC_ERROR_ANALISIS")) {
            esperar(MotorCorreo.evaluar(e(Set.of(isc), "PASS", "ENTREGAR", false, c("LEGITIMO"), "LEGITIMO", null, false)), Tipo.INCIERTA, "INCIERTO", null,
                    "ENTRADA_INCOMPLETA");
        }
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", true, c("SPAM"), "SPAM", null, false)), Tipo.INCIERTA, "INCIERTO", null, "ENTRADA_INCOMPLETA");
        // un indicador ISC_ informativo no hace incompleta la entrada
        esperar(MotorCorreo.evaluar(e(Set.of("ISC_URL", "ISC_REPLY_TO_DISTINTO"), "PASS", "ENTREGAR", false, c("LEGITIMO"), "LEGITIMO", null, false)), Tipo.DECIDIDA,
                "LEGITIMO", "ENTREGAR", "AMBAS_IA_LEGITIMO");
    }

    @Test
    void fila5AbstencionDeCOIncertidumbreDeLEsIncierta() {
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", false, new Clasificador(null, true, true), "LEGITIMO", null, false)), Tipo.INCIERTA, "INCIERTO", null,
                "ABSTENCION");
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "ENTREGAR", false, new Clasificador("SPAM", true, true), "SPAM", null, false)), Tipo.INCIERTA, "INCIERTO", null,
                "ABSTENCION");
        esperar(MotorCorreo.evaluar(ok("LEGITIMO", "INCIERTO")), Tipo.INCIERTA, "INCIERTO", null, "ABSTENCION");
    }

    @Test
    void fila6DesacuerdoEsIncierto() {
        esperar(MotorCorreo.evaluar(ok("SPAM", "PHISHING")), Tipo.INCIERTA, "INCIERTO", null, "DESACUERDO");
        esperar(MotorCorreo.evaluar(ok("LEGITIMO", "SPAM")), Tipo.INCIERTA, "INCIERTO", null, "DESACUERDO");
        esperar(MotorCorreo.evaluar(ok("PHISHING", "LEGITIMO")), Tipo.INCIERTA, "INCIERTO", null, "DESACUERDO");
        esperar(MotorCorreo.evaluar(ok("PHISHING", "MALWARE_INDICIO")), Tipo.INCIERTA, "INCIERTO", null, "DESACUERDO"); // el LLM solo no decide
    }

    @Test
    void fila7AmbasPhishingBloquea() {
        esperar(MotorCorreo.evaluar(ok("PHISHING", "PHISHING")), Tipo.DECIDIDA, "PHISHING", "BLOQUEAR", "AMBAS_IA_PHISHING");
    }

    @Test
    void fila8AmbasSpamRetieneSinLiberar() {
        esperar(MotorCorreo.evaluar(ok("SPAM", "SPAM")), Tipo.DECIDIDA, "SPAM", "RETENER_NO_LIBERABLE", "AMBAS_IA_SPAM");
        // la politica de retener no convierte spam en liberable
        esperar(MotorCorreo.evaluar(e(Set.of(), "FAIL", "RETENER", false, c("SPAM"), "SPAM", null, false)), Tipo.DECIDIDA, "SPAM", "RETENER_NO_LIBERABLE", "AMBAS_IA_SPAM");
    }

    @Test
    void fila9LegitimoConPoliticaRetenerODmarcFailEsRetenerLiberable() {
        esperar(MotorCorreo.evaluar(e(Set.of(), "PASS", "RETENER", false, c("LEGITIMO"), "LEGITIMO", null, false)), Tipo.DECIDIDA, "LEGITIMO", "RETENER_LIBERABLE",
                "POLITICA_RETENER");
        esperar(MotorCorreo.evaluar(e(Set.of(), "FAIL", "ENTREGAR", false, c("LEGITIMO"), "LEGITIMO", null, false)), Tipo.DECIDIDA, "LEGITIMO", "RETENER_LIBERABLE",
                "DMARC_FAIL");
        esperar(MotorCorreo.evaluar(e(Set.of(), "FAIL", "RETENER", false, c("LEGITIMO"), "LEGITIMO", null, false)), Tipo.DECIDIDA, "LEGITIMO", "RETENER_LIBERABLE",
                "POLITICA_RETENER", "DMARC_FAIL");
    }

    @Test
    void fila10AmbasLegitimoEntrega() {
        esperar(MotorCorreo.evaluar(ok("LEGITIMO", "LEGITIMO")), Tipo.DECIDIDA, "LEGITIMO", "ENTREGAR", "AMBAS_IA_LEGITIMO");
        // ADVERTIR sigue entregando (la cabecera de advertencia la mantiene el SMTP); DMARC distinto de FAIL no retiene
        esperar(MotorCorreo.evaluar(e(Set.of(), "NONE", "ADVERTIR", false, c("LEGITIMO"), "LEGITIMO", null, false)), Tipo.DECIDIDA, "LEGITIMO", "ENTREGAR", "AMBAS_IA_LEGITIMO");
        esperar(MotorCorreo.evaluar(e(Set.of(), null, "ENTREGAR", false, c("LEGITIMO"), "LEGITIMO", null, false)), Tipo.DECIDIDA, "LEGITIMO", "ENTREGAR", "AMBAS_IA_LEGITIMO");
    }

    @Test
    void esDeterminista() {
        Entrada x = ok("PHISHING", "PHISHING");
        assertEquals(MotorCorreo.evaluar(x), MotorCorreo.evaluar(x));
        assertNull(MotorCorreo.evaluar(ok("SPAM", "PHISHING")).veredicto());
    }
}
