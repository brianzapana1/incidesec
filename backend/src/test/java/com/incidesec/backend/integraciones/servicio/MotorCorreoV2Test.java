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
        for (String accion : new String[] { "ENTREGAR", "ADVERTIR" }) {
            Resultado r = ev(new Clasificador(null, true, true), null, accion, "PASS", false, false);
            assertEquals(Tipo.INCIERTA, r.tipo(), accion);
            assertEquals(null, r.veredicto());
            assertEquals(java.util.List.of("ABSTENCION"), r.motivos());
        }
        assertEquals(Tipo.INCIERTA, ev(new Clasificador("LEGITIMO", true, true), null, "ENTREGAR", "PASS", false, false).tipo()); // abstencion manda sobre la clase
    }

    /** S96: una politica fija concluyente de RETENER decide el tratamiento aunque IA 1 se abstenga; la categoria y la abstencion NO se falsean. */
    @Test
    void politicaRetenerConcluyenteDecideElTratamientoConAbstencionSinFalsearLaCategoria() {
        Resultado r = ev(new Clasificador(null, true, true), null, "RETENER", "NONE", false, false);
        assertEquals(Tipo.INCIERTA, r.tipo()); // el esquema solo admite RETENER_LIBERABLE con categoria LEGITIMO: no se falsea la categoria
        assertEquals("INCIERTO", r.categoria());
        assertEquals(null, r.veredicto());
        assertEquals(java.util.List.of("ABSTENCION", "POLITICA_RETENER"), r.motivos()); // el motivo de la politica distingue «retenido por politica» de «sin decision»
        // tambien cuando la clase candidata existe pero IA 1 se abstuvo
        assertEquals(java.util.List.of("ABSTENCION", "POLITICA_RETENER"), ev(new Clasificador("LEGITIMO", true, true), null, "RETENER", "PASS", false, false).motivos());
        // con V14 aplicada (propiedad activada) la misma situacion queda DECIDIDA / INCIERTO / RETENER_LIBERABLE sin falsear la categoria ni quitar la abstencion
        Resultado v14 = MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(), "NONE", "RETENER", false, new Clasificador(null, true, true), null, false), true);
        assertEquals(Tipo.DECIDIDA, v14.tipo());
        assertEquals("INCIERTO", v14.categoria());
        assertEquals("RETENER_LIBERABLE", v14.veredicto());
        assertEquals(java.util.List.of("ABSTENCION", "POLITICA_RETENER"), v14.motivos());
        // la propiedad NO relaja nada mas: sin politica de retener sigue INCIERTA y un adjunto peligroso sigue bloqueando
        assertEquals(Tipo.INCIERTA, MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(), "NONE", "ENTREGAR", false, new Clasificador(null, true, true), null, false), true).tipo());
        assertEquals("BLOQUEAR", MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of("ISC_ADJUNTO_EJECUTABLE"), "NONE", "RETENER", false, new Clasificador(null, true, true), null, false), true).veredicto());
        // sin la politica el motivo es solo la abstencion
        assertEquals(java.util.List.of("ABSTENCION"), ev(new Clasificador(null, true, true), null, "ENTREGAR", "NONE", false, false).motivos());
        // matriz: IA 1 decide con politica Retener -> la politica retiene siempre; SPAM y PHISHING conservan su tratamiento mas estricto
        assertEquals("RETENER_LIBERABLE", ev(ia1("LEGITIMO"), null, "RETENER", "PASS", false, false).veredicto());
        assertEquals("RETENER_NO_LIBERABLE", ev(ia1("SPAM"), null, "RETENER", "PASS", false, false).veredicto());
        assertEquals("BLOQUEAR", ev(ia1("PHISHING"), null, "RETENER", "PASS", false, false).veredicto());
        // sin politica de retener la abstencion sigue INCIERTA (no se entrega, resoluble por una persona)
        assertEquals(Tipo.INCIERTA, ev(new Clasificador(null, true, true), null, "ENTREGAR", "PASS", false, false).tipo());
        // lo que precede a la abstencion nunca lo rebaja una politica: adjunto peligroso, IA caida, modelo no validado, entrada incompleta, truncado
        assertEquals("BLOQUEAR", ev(new Clasificador(null, true, true), null, "RETENER", "PASS", false, false, "ISC_ADJUNTO_EJECUTABLE").veredicto());
        assertEquals(java.util.List.of("ENTRADA_INCOMPLETA"), ev(new Clasificador(null, true, true), null, "RETENER", "PASS", false, false, "ISC_MIME_MALFORMADO").motivos());
        assertEquals(Tipo.REINTENTAR, ev(null, null, "RETENER", "PASS", false, false).tipo());
        assertEquals(Tipo.INCIERTA, ev(new Clasificador(null, true, false), null, "RETENER", "PASS", false, false).tipo()); // modelo no validado sin permiso de laboratorio
        assertEquals(Tipo.INCIERTA, ev(new Clasificador(null, true, true), null, "RETENER", "PASS", true, false).tipo()); // truncado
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

    // ---- politicas asistidas por IA (sospechaIa): las aplica IncideSec, nunca suavizan un bloqueo ni una clase SPAM/PHISHING

    private static MotorCorreoV2.ReglaIa regla(String accion, Set<String> niveles, Set<String> remitentes, Set<String> dmarc) {
        return new MotorCorreoV2.ReglaIa("POL1", 10, accion, niveles, remitentes, dmarc);
    }

    private static Resultado conIa(Clasificador c, String dmarc, String remitente, MotorCorreoV2.ReglaIa regla, String candidata, String... isc) {
        return MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(isc), dmarc, "ENTREGAR", false, c, null, true, candidata, false, remitente, java.util.List.of(regla)));
    }

    @Test
    void politicaIaRetenerRetieneUnLegitimoSospechosoSoloSiElNivelYElRemitenteCoinciden() {
        var r = regla("RETENER", Set.of("SOSPECHOSO", "ALTA"), Set.of("@proveedor.bo"), Set.of());
        // enlace con IP (25 puntos) = SOSPECHOSO: IA 1 dice LEGITIMO pero la politica de la organizacion lo retiene
        Resultado x = conIa(ia1("LEGITIMO"), "PASS", "Ventas <ventas@proveedor.bo>", r, null, "ISC_URL_IP");
        assertEquals("RETENER_LIBERABLE", x.veredicto());
        assertEquals("LEGITIMO", x.categoria());
        assertEquals(java.util.List.of("POLITICA_IA_RETENER:POL1"), x.motivos());
        assertEquals("ENTREGAR", conIa(ia1("LEGITIMO"), "PASS", "otro@dominio.bo", r, null, "ISC_URL_IP").veredicto()); // otro remitente: no aplica
        assertEquals("ENTREGAR", conIa(ia1("LEGITIMO"), "PASS", "ventas@proveedor.bo", r, null).veredicto()); // sospecha NORMAL: no aplica
    }

    @Test
    void politicaIaNuncaSuavizaUnBloqueoNiUnaClaseSpamPhishing() {
        var r = regla("ENTREGAR", Set.of("NORMAL"), Set.of("@proveedor.bo"), Set.of("PASS"));
        assertEquals("BLOQUEAR", conIa(ia1("PHISHING"), "PASS", "a@proveedor.bo", r, null).veredicto());
        assertEquals("RETENER_NO_LIBERABLE", conIa(ia1("SPAM"), "PASS", "a@proveedor.bo", r, null).veredicto());
        assertEquals("BLOQUEAR", conIa(ia1("LEGITIMO"), "PASS", "a@proveedor.bo", r, null, "ISC_ADJUNTO_EJECUTABLE").veredicto()); // evidencia tecnica: ni IA 1 ni la politica la rebajan
    }

    @Test
    void politicaIaEntregarSoloAplicaALaAbstencionConCandidataLegitimaSospechaNormalYDmarcPass() {
        var r = regla("ENTREGAR", Set.of("NORMAL"), Set.of("@proveedor.bo"), Set.of("PASS"));
        var abst = new Clasificador(null, true, true);
        Resultado x = conIa(abst, "PASS", "ventas@proveedor.bo", r, "LEGITIMO");
        assertEquals("ENTREGAR", x.veredicto());
        assertEquals(java.util.List.of("ABSTENCION", "POLITICA_IA_ENTREGAR:POL1"), x.motivos());
        assertEquals(Tipo.INCIERTA, conIa(abst, "PASS", "otro@dominio.bo", r, "LEGITIMO").tipo()); // remitente fuera de la politica
        assertEquals(Tipo.INCIERTA, conIa(abst, "PASS", "ventas@proveedor.bo", r, "SPAM").tipo()); // la candidata no es LEGITIMO
        assertEquals(Tipo.INCIERTA, conIa(abst, "PASS", "ventas@proveedor.bo", r, "LEGITIMO", "ISC_URL_IP").tipo()); // sospecha SOSPECHOSO
        assertEquals(Tipo.INCIERTA, conIa(abst, "FAIL", "ventas@proveedor.bo", r, "LEGITIMO").tipo()); // DMARC FAIL
        assertEquals(Tipo.INCIERTA, conIa(abst, "NONE", "ventas@proveedor.bo", r, "LEGITIMO").tipo()); // DMARC NONE no es PASS
    }

    // ---- piloto controlado: un modelo NO validado que dice PHISHING/SPAM sin evidencia tecnica solo retiene (liberable, sin incidente)

    private static Resultado piloto(Clasificador c, boolean piloto, String... isc) {
        return MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(isc), "PASS", "ENTREGAR", false, c, null, true, null, false, "a@b.c", java.util.List.of(), piloto));
    }

    @Test
    void pilotoRetieneEnVezDeBloquearUnPhishingEstadisticoSinEvidenciaTecnica() {
        Clasificador noValidado = new Clasificador("PHISHING", false, false);
        Resultado r = piloto(noValidado, true);
        assertEquals(Tipo.INCIERTA, r.tipo());
        assertEquals(null, r.veredicto()); // sin veredicto BLOQUEAR: no crea incidente automatico
        assertEquals(java.util.List.of("IA1_PHISHING_PILOTO"), r.motivos());
        assertEquals("BLOQUEAR", piloto(noValidado, false).veredicto()); // sin piloto: comportamiento original
        assertEquals("BLOQUEAR", piloto(new Clasificador("PHISHING", false, true), true).veredicto()); // modelo VALIDADO: el piloto no interviene
        assertEquals("BLOQUEAR", piloto(noValidado, true, "ISC_SIN_FROM", "ISC_URL_IP", "ISC_SIN_MESSAGE_ID", "ISC_SIN_DATE").veredicto()); // evidencia tecnica propia (>= ALTA): bloquea
    }

    @Test
    void conV15LaRetencionPreventivaEsUnaDecisionEjecutableSinFalsearLaCategoria() {
        for (String cat : new String[] { "PHISHING", "SPAM" }) {
            Resultado r = MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(), "PASS", "ENTREGAR", false, new Clasificador(cat, false, false), null, true, null, false, "a@b.c",
                    java.util.List.of(), true), false, true);
            assertEquals(Tipo.DECIDIDA, r.tipo());
            assertEquals("INCIERTO", r.categoria()); // no se falsea LEGITIMO ni se inventa categoria
            assertEquals("RETENER_LIBERABLE", r.veredicto());
            assertEquals(java.util.List.of("IA1_" + cat + "_PILOTO"), r.motivos());
        }
        // con evidencia tecnica alta sigue bloqueando aunque V15 este activa
        Resultado b = MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of("ISC_SIN_FROM", "ISC_URL_IP", "ISC_SIN_MESSAGE_ID", "ISC_SIN_DATE"), "PASS", "ENTREGAR", false,
                new Clasificador("PHISHING", false, false), null, true, null, false, "a@b.c", java.util.List.of(), true), false, true);
        assertEquals("BLOQUEAR", b.veredicto());
    }

    @Test
    void pilotoRetieneUnSpamEstadisticoDeUnModeloNoValidadoYLoLiberaUnaPersona() {
        Resultado r = piloto(new Clasificador("SPAM", false, false), true);
        assertEquals(Tipo.INCIERTA, r.tipo());
        assertEquals(java.util.List.of("IA1_SPAM_PILOTO"), r.motivos());
        assertEquals("RETENER_NO_LIBERABLE", piloto(new Clasificador("SPAM", false, false), false).veredicto());
        assertEquals("ENTREGAR", piloto(new Clasificador("LEGITIMO", false, false), true).veredicto()); // LEGITIMO sigue su camino normal
        assertEquals("BLOQUEAR", MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of("ISC_ADJUNTO_EJECUTABLE"), "PASS", "ENTREGAR", false,
                new Clasificador("LEGITIMO", false, false), null, true, null, false, "a@b.c", java.util.List.of(), true)).veredicto()); // regla tecnica concluyente no se rebaja
    }

    // ---- S107.13: una abstencion NO es evidencia de amenaza; con riesgo bajo y sin indicios tecnicos se entrega, con cualquier indicio sigue retenida

    private static Resultado abst(String accion, String dmarc, Double riesgo, Double tope, String... isc) {
        return MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(isc), dmarc, accion, false, new Clasificador(null, true, false), null, true, "PHISHING", false, "ventas@lab.test",
                java.util.List.of(), true, riesgo, tope));
    }

    @Test
    void unaAbstencionSinIndiciosTecnicosYConPuntajeDeRiesgoBajoSeEntregaYLoDejaRegistrado() {
        Resultado r = abst("ENTREGAR", "NONE", 0.017771, 0.25); // el correo comercial real del propietario: ISC 0, puntajes -0,22 / -0,93 / +0,02
        assertEquals(Tipo.DECIDIDA, r.tipo());
        assertEquals("ENTREGAR", r.veredicto());
        assertEquals(java.util.List.of("ABSTENCION", "ENTREGA_ABSTENCION_RIESGO_BAJO"), r.motivos()); // la abstencion no se oculta
    }

    @Test
    void conIndiciosTecnicosFalloDeAutenticacionPuntajeAltoOPoliticaDistintaSigueRetenida() {
        assertEquals(Tipo.INCIERTA, abst("ENTREGAR", "NONE", 0.017771, 0.25, "ISC_URL_IP").tipo()); // indicio tecnico (sospecha moderada)
        assertEquals(java.util.List.of("ABSTENCION", "SOSPECHA_SOSPECHOSO"), abst("ENTREGAR", "NONE", 0.017771, 0.25, "ISC_URL_IP").motivos());
        assertEquals(Tipo.INCIERTA, abst("ENTREGAR", "FAIL", 0.017771, 0.25).tipo()); // DMARC fallido
        assertEquals(Tipo.INCIERTA, abst("ENTREGAR", "NONE", 0.40, 0.25).tipo()); // puntaje de phishing/spam relevante
        assertEquals(Tipo.INCIERTA, abst("ADVERTIR", "NONE", 0.017771, 0.25).tipo()); // la politica no es ENTREGAR
        assertEquals(Tipo.INCIERTA, abst("ENTREGAR", "NONE", null, 0.25).tipo()); // sin puntajes no se asume nada
        assertEquals(Tipo.INCIERTA, abst("ENTREGAR", "NONE", 0.017771, null).tipo()); // regla apagada
        assertEquals(Tipo.INCIERTA, abst("ENTREGAR", "NONE", 0.017771, 0.0).tipo()); // tope 0 = apagada
        assertEquals("RETENER_LIBERABLE", MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(Set.of(), "NONE", "RETENER", false, new Clasificador(null, true, false), null, true, null, false, null,
                java.util.List.of(), true, 0.0, 0.25), true).veredicto()); // una politica concluyente de retener manda sobre la regla
    }
}
