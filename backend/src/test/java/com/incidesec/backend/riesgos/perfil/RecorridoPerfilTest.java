package com.incidesec.backend.riesgos.perfil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.incidesec.backend.riesgos.perfil.BancoPerfil.Opcion;
import com.incidesec.backend.riesgos.perfil.BancoPerfil.Posicion;
import com.incidesec.backend.riesgos.perfil.BancoPerfil.Tipo;
import com.incidesec.backend.riesgos.perfil.BancoPerfil.Variante;
import com.incidesec.backend.riesgos.perfil.RecorridoPerfil.Estado;
import com.incidesec.backend.riesgos.perfil.RecorridoPerfil.Respuesta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Banco de 70 enunciados y motor de ramas del perfil de riesgo (unitaria, sin base de datos ni LLM). */
class RecorridoPerfilTest {

    private static Map<String, Set<String>> r(Object... pares) {
        Map<String, Set<String>> m = new HashMap<>();
        for (int i = 0; i < pares.length; i += 2) {
            m.put((String) pares[i], Set.of(((String) pares[i + 1]).split(",")));
        }
        return m;
    }

    /** Respuesta aleatoria valida (semilla fija): unica, multiple respetando exclusiones, o texto omitido. */
    private static Set<String> azar(Posicion p, Random rnd) {
        List<Opcion> o = p.opciones();
        if (p.tipo() == Tipo.TEXTO) {
            return Set.of();
        }
        if (p.tipo() == Tipo.UNICA) {
            return Set.of(o.get(rnd.nextInt(o.size())).codigo());
        }
        List<String> libres = o.stream().map(Opcion::codigo).filter(c -> !p.excluyentes().contains(c)).toList();
        List<String> excl = o.stream().map(Opcion::codigo).filter(p.excluyentes()::contains).toList();
        if (rnd.nextInt(4) == 0) {
            return Set.of(excl.get(rnd.nextInt(excl.size())));
        }
        Set<String> s = new HashSet<>();
        for (String c : libres) {
            if (rnd.nextBoolean()) {
                s.add(c);
            }
        }
        if (s.isEmpty()) {
            s.add(libres.get(rnd.nextInt(libres.size())));
        }
        return s;
    }

    @Test
    void estructura_20PosicionesY70EnunciadosUnicos() {
        List<Posicion> ps = BancoPerfil.POSICIONES;
        assertEquals(20, ps.size());
        for (int i = 0; i < 20; i++) {
            assertEquals(String.format("Q%02d", i + 1), ps.get(i).id());
            assertEquals(i + 1, ps.get(i).orden());
        }
        assertEquals(17, ps.stream().filter(Posicion::cerrada).count());
        assertEquals(Set.of("Q05", "Q19", "Q20"), new HashSet<>(ps.stream().filter(p -> p.tipo() == Tipo.TEXTO).map(Posicion::id).toList()));
        Map<String, Integer> porPosicion = new LinkedHashMap<>();
        Set<String> ids = new HashSet<>();
        for (Posicion p : ps) {
            porPosicion.put(p.id(), p.variantes().size());
            for (Variante v : p.variantes()) {
                assertTrue(ids.add(v.id()), "id repetido " + v.id());
                assertTrue(v.id().startsWith(p.id()));
                assertFalse(v.es().isBlank());
            }
            // el respaldo es la ultima variante: se cumple siempre (aunque no haya respuestas previas)
            assertTrue(p.variantes().get(p.variantes().size() - 1).cuando().prueba(Map.of()), p.id() + " sin respaldo");
        }
        assertEquals(70, ids.size());
        assertEquals(1, porPosicion.get("Q01"));
        assertEquals(1, porPosicion.get("Q05"));
        assertEquals(2, porPosicion.get("Q19"));
        assertEquals(2, porPosicion.get("Q20"));
        for (String q : List.of("Q02", "Q03", "Q04", "Q06", "Q07", "Q08", "Q09", "Q10", "Q11", "Q12", "Q13", "Q14", "Q15", "Q16", "Q17", "Q18")) {
            assertEquals(4, porPosicion.get(q), q);
        }
        for (Posicion p : ps) { // codigos de opcion unicos y exclusivos referidos validos
            Set<String> codigos = new HashSet<>();
            p.opciones().forEach(o -> assertTrue(codigos.add(o.codigo())));
            assertTrue(codigos.containsAll(p.excluyentes()));
        }
    }

    @Test
    void recorridoAleatorio_siempre20PosicionesUnaVariantePorPosicionYSeAlcanzanLas70() {
        Random rnd = new Random(20261126L);
        Set<String> alcanzadas = new HashSet<>();
        for (int n = 0; n < 200_000; n++) {
            Map<String, Set<String>> acum = new HashMap<>();
            int preguntas = 0;
            int cerradas = 0;
            for (Posicion p : BancoPerfil.POSICIONES) {
                Variante v = RecorridoPerfil.variante(p, acum).orElseThrow();
                assertTrue(v.id().startsWith(p.id()));
                alcanzadas.add(v.id());
                preguntas++;
                if (p.cerrada()) {
                    cerradas++;
                }
                Set<String> resp = azar(p, rnd);
                if (p.cerrada()) {
                    RecorridoPerfil.validar(p, resp, null);
                }
                acum.put(p.id(), resp);
            }
            assertEquals(20, preguntas);
            assertEquals(17, cerradas);
        }
        Set<String> todas = new HashSet<>();
        BancoPerfil.POSICIONES.forEach(p -> p.variantes().forEach(v -> todas.add(v.id())));
        todas.removeAll(alcanzadas);
        assertTrue(todas.isEmpty(), "variantes inalcanzables: " + todas);
    }

    @Test
    void condicionesSolapadas_prioridadDeQ13() {
        Posicion q13 = BancoPerfil.posicion("Q13");
        assertEquals("Q13A", RecorridoPerfil.variante(q13, r("Q11", "GRAVE", "Q12", "PERDIDAS")).orElseThrow().id()); // A gana a B
        assertEquals("Q13A", RecorridoPerfil.variante(q13, r("Q11", "MOLESTIA", "Q12", "GRAVE_IRREV")).orElseThrow().id());
        assertEquals("Q13B", RecorridoPerfil.variante(q13, r("Q11", "PERDIDA_IMPORTANTE", "Q12", "FACIL")).orElseThrow().id()); // B gana a C
        assertEquals("Q13C", RecorridoPerfil.variante(q13, r("Q11", "MOLESTIA", "Q12", "NO_SE")).orElseThrow().id());
        assertEquals("Q13D", RecorridoPerfil.variante(q13, r("Q11", "NO_SE", "Q12", "NO_APLICA")).orElseThrow().id());
        Posicion q14 = BancoPerfil.posicion("Q14");
        assertEquals("Q14A", RecorridoPerfil.variante(q14, r("Q12", "PERDIDAS", "Q11", "GRAVE", "Q07", "SE_DETIENE")).orElseThrow().id());
        assertEquals("Q14B", RecorridoPerfil.variante(q14, r("Q12", "FACIL", "Q11", "GRAVE", "Q07", "SE_DETIENE")).orElseThrow().id());
        assertEquals("Q14C", RecorridoPerfil.variante(q14, r("Q12", "FACIL", "Q11", "MOLESTIA", "Q07", "PERDIDA_ESENCIAL")).orElseThrow().id());
        assertEquals("Q14D", RecorridoPerfil.variante(q14, r("Q12", "FACIL", "Q11", "MOLESTIA", "Q07", "PARTE")).orElseThrow().id());
        // Q15: «Q14 sin registros» no cambia la variante; la decide Q04
        assertEquals("Q15A", RecorridoPerfil.variante(BancoPerfil.posicion("Q15"), r("Q04", "CORREO", "Q14", "SIN_REGISTRO_NO_SE")).orElseThrow().id());
        assertEquals("Q15D", RecorridoPerfil.variante(BancoPerfil.posicion("Q15"), r("Q04", "NO_SE", "Q14", "NINGUN")).orElseThrow().id());
        // Q17C solo con «no aplica» y servicio contratado; con «no sé» cae en el respaldo
        Posicion q17 = BancoPerfil.posicion("Q17");
        assertEquals("Q17C", RecorridoPerfil.variante(q17, r("Q08", "NO_APLICA", "Q04", "SERVICIO_LINEA")).orElseThrow().id());
        assertEquals("Q17D", RecorridoPerfil.variante(q17, r("Q08", "NO_SE", "Q04", "SERVICIO_LINEA")).orElseThrow().id());
        // Q12C: documentos internos o produccion
        Posicion q12 = BancoPerfil.posicion("Q12");
        assertEquals("Q12C", RecorridoPerfil.variante(q12, r("Q10", "PUBLICA", "Q03", "PEDIDOS_PRODUCCION")).orElseThrow().id());
        assertEquals("Q12A", RecorridoPerfil.variante(q12, r("Q10", "INTERNOS,CUENTAS_PAGOS_CONTRATOS", "Q03", "PEDIDOS_PRODUCCION")).orElseThrow().id());
    }

    @Test
    void faltaUnaRespuesta_noSeAsumeNada() {
        assertTrue(RecorridoPerfil.variante(BancoPerfil.posicion("Q02"), Map.of()).isEmpty()); // depende de Q01
        assertTrue(RecorridoPerfil.variante(BancoPerfil.posicion("Q13"), r("Q11", "NO_SE")).isEmpty()); // falta Q12 aunque Q11 ya diga algo
        assertTrue(RecorridoPerfil.variante(BancoPerfil.posicion("Q01"), Map.of()).isPresent());
    }

    @Test
    void validacion_opcionesExcluyentesTextoYLimites() {
        Posicion q10 = BancoPerfil.posicion("Q10");
        RecorridoPerfil.validar(q10, Set.of("CLIENTES", "TRABAJADORES"), null);
        RecorridoPerfil.validar(q10, Set.of("NO_SE"), null);
        assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q10, Set.of("NO_SE", "CLIENTES"), null)); // excluyente + otra
        assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q10, Set.of("NINGUNA", "NO_SE"), null));
        assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q10, Set.of(), null));
        assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q10, Set.of("INVENTADA"), null));
        Posicion q16 = BancoPerfil.posicion("Q16");
        RecorridoPerfil.validar(q16, Set.of("MFA", "CUENTA_PROPIA"), null);
        assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q16, Set.of("NINGUNO", "MFA"), null));
        Posicion q01 = BancoPerfil.posicion("Q01");
        assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q01, Set.of("COMERCIO", "SALUD"), null)); // unica
        assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q01, Set.of("COMERCIO"), "texto")); // cerrada sin texto
        Posicion q05 = BancoPerfil.posicion("Q05");
        RecorridoPerfil.validar(q05, Set.of(), null); // omitida
        RecorridoPerfil.validar(q05, Set.of(), "x".repeat(500));
        assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q05, Set.of(), "x".repeat(501)));
        assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q05, Set.of(), "a\u0000b"));
        assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q05, Set.of("COMERCIO"), ""));
        String mensaje = assertThrows(IllegalArgumentException.class, () -> RecorridoPerfil.validar(q05, Set.of(), "SECRETO".repeat(100))).getMessage();
        assertFalse(mensaje.contains("SECRETO"), "el error no repite lo escrito por el usuario");
    }

    private static Map<String, Respuesta> recorridoCompleto() {
        // Comercio, 1-5, vender/cobrar, equipo de trabajo ... un camino coherente (variantes A/B/C/D segun corresponda)
        Map<String, Set<String>> acum = new HashMap<>();
        Map<String, Respuesta> g = new LinkedHashMap<>();
        Map<String, String> elegido = Map.ofEntries(Map.entry("Q01", "COMERCIO"), Map.entry("Q02", "P1_5"), Map.entry("Q03", "VENDER_COBRAR"),
                Map.entry("Q04", "EQUIPO_TRABAJO"), Map.entry("Q06", "H1_4"), Map.entry("Q07", "ALT_TRABAJO"), Map.entry("Q08", "H_LE1"), Map.entry("Q09", "REORGANIZAR"),
                Map.entry("Q10", "CLIENTES,CUENTAS_PAGOS_CONTRATOS"), Map.entry("Q11", "PERDIDA_IMPORTANTE"), Map.entry("Q12", "PERDIDAS"), Map.entry("Q13", "PARTE_TERCEROS"),
                Map.entry("Q14", "UNO"), Map.entry("Q15", "REMOTO_PERSONAL"), Map.entry("Q16", "MFA,CUENTA_PROPIA"), Map.entry("Q17", "COMPROBADA"), Map.entry("Q18", "H1_4"));
        for (Posicion p : BancoPerfil.POSICIONES) {
            Variante v = RecorridoPerfil.variante(p, acum).orElseThrow();
            Set<String> c = p.cerrada() ? Set.of(elegido.get(p.id()).split(",")) : Set.of();
            g.put(p.id(), new Respuesta(v.id(), c, p.cerrada() ? null : ""));
            acum.put(p.id(), c);
        }
        return g;
    }

    @Test
    void reconciliar_recorridoCompletoYCambioDeUnaRespuestaPrevia() {
        Map<String, Respuesta> g = recorridoCompleto();
        var ok = RecorridoPerfil.reconciliar(g);
        assertTrue(ok.completo());
        assertTrue(ok.invalidadas().isEmpty());
        assertEquals(null, ok.siguiente());
        assertTrue(ok.items().stream().allMatch(i -> i.estado() == Estado.ACEPTADA));

        // Q03 pasa de «vender/cobrar» a «documentos»: cambian las variantes de Q04 (A -> D) y de Q10 (A -> D); Q02 y Q06 no dependen de Q03
        Map<String, Respuesta> cambiado = new LinkedHashMap<>(g);
        cambiado.put("Q03", new Respuesta("Q03A", Set.of("DOCUMENTOS"), null));
        var rr = RecorridoPerfil.reconciliar(cambiado);
        assertFalse(rr.completo());
        assertTrue(rr.invalidadas().containsAll(List.of("Q04", "Q10")), rr.invalidadas().toString());
        assertEquals("Q04", rr.siguiente());
        assertEquals(Estado.ACEPTADA, rr.items().get(1).estado()); // Q02 se conserva
        assertEquals(Estado.ACEPTADA, rr.items().get(2).estado()); // Q03 con su nueva respuesta
        // Q06 depende de Q04: sin Q04 no se puede decidir y su respuesta anterior no se conserva como si fuera de otra pregunta
        assertTrue(rr.invalidadas().contains("Q06"));
        assertEquals(null, rr.items().get(5).variante());
        // la ramificacion posterior reutiliza una respuesta solo si su variante no cambio: Q09/Q10 dependen de Q07/Q03
        assertTrue(rr.items().stream().noneMatch(i -> i.posicion().equals("Q10") && i.estado() == Estado.ACEPTADA));
    }

    @Test
    void reconciliar_respuestaDeVarianteDistintaOInvalidaNoSeAcepta() {
        Map<String, Respuesta> g = new LinkedHashMap<>(recorridoCompleto());
        g.put("Q10", new Respuesta("Q10A", Set.of("NO_SE", "CLIENTES"), null)); // excluyente mezclada
        var rr = RecorridoPerfil.reconciliar(g);
        assertTrue(rr.invalidadas().contains("Q10"));
        assertEquals("Q10", rr.siguiente());
        // un recorrido vacio pide la primera posicion y solo ella tiene variante
        var vacio = RecorridoPerfil.reconciliar(Map.of());
        assertEquals("Q01", vacio.siguiente());
        assertEquals(Estado.PENDIENTE, vacio.items().get(0).estado());
        assertEquals(null, vacio.items().get(1).variante());
        assertFalse(vacio.completo());
    }

    @Test
    void textoOmitidoCuentaComoPosicionRevisada_yNoSeInterpola() {
        Map<String, Respuesta> g = new LinkedHashMap<>(recorridoCompleto());
        g.remove("Q19"); // sin revisar: pendiente
        assertEquals("Q19", RecorridoPerfil.reconciliar(g).siguiente());
        g.put("Q19", new Respuesta("Q19B", Set.of(), "")); // omitida y revisada
        assertTrue(RecorridoPerfil.reconciliar(g).completo());
        // el contexto de Q05 sale solo de la opcion elegida en Q04 (etiqueta validada), nunca de texto libre
        assertEquals("Computadora o teléfono de trabajo", RecorridoPerfil.contextoQ05(r("Q04", "EQUIPO_TRABAJO")));
        assertEquals("su actividad principal", RecorridoPerfil.contextoQ05(r("Q04", "NO_SE")));
        assertEquals("su actividad principal", RecorridoPerfil.contextoQ05(r("Q04", "NINGUNO")));
        assertEquals("su actividad principal", RecorridoPerfil.contextoQ05(Map.of()));
        assertEquals("su actividad principal", RecorridoPerfil.contextoQ05(r("Q04", "INVENTADA")));
        List<String> enunciadosConPlaceholder = new ArrayList<>();
        BancoPerfil.POSICIONES.forEach(p -> p.variantes().forEach(v -> {
            if (v.es().contains("{") || v.es().contains("%s")) {
                enunciadosConPlaceholder.add(v.id());
            }
        }));
        assertTrue(enunciadosConPlaceholder.isEmpty(), "ningun enunciado interpola texto: " + enunciadosConPlaceholder);
    }
}
