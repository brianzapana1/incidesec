package com.incidesec.backend.riesgos.perfil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resumen DESCRIPTIVO de un recorrido completo del perfil (sin persistencia, sin LLM, sin numero de probabilidad ni de impacto).
 * Agrupa lo que la persona declaro por dimension (matriz posicion -> atributo de DISENO_PERFIL_RIESGO_ORGANIZACIONAL §2, propuesta no aprobada) y
 * marca como «no evaluable» la dimension cuyas posiciones clave solo tienen «no sé / no aplica» (esas respuestas no equivalen a riesgo bajo).
 * Las orientaciones son avisos de IncideSec derivados de respuestas concretas, para revision humana: no son una norma ni un nivel de riesgo.
 * Los textos libres (Q05, Q19, Q20) no entran en el resultado.
 */
public final class ResumenPerfil {

    public record Dimension(String dimension, boolean evaluable, Map<String, List<String>> declarado) {
    }

    public record Resultado(String versionBanco, List<Dimension> dimensiones, List<String> aConfirmar, List<String> orientaciones) {
    }

    /** dimension -> posiciones que la describen; las clave deciden si es evaluable. */
    private static final Map<String, List<String>> POSICIONES = new LinkedHashMap<>();
    private static final Map<String, List<String>> CLAVE = new LinkedHashMap<>();
    private static final Set<String> SIN_DATO = Set.of("NO_SE", "NO_APLICA", "SIN_REGISTRO_NO_SE");

    static {
        POSICIONES.put("DISPONIBILIDAD", List.of("Q02", "Q03", "Q04", "Q06", "Q07"));
        CLAVE.put("DISPONIBILIDAD", List.of("Q06", "Q07"));
        POSICIONES.put("INTEGRIDAD", List.of("Q08", "Q12"));
        CLAVE.put("INTEGRIDAD", List.of("Q08", "Q12"));
        POSICIONES.put("FINANCIERO", List.of("Q09"));
        CLAVE.put("FINANCIERO", List.of("Q09"));
        POSICIONES.put("CONFIDENCIALIDAD", List.of("Q10", "Q11"));
        CLAVE.put("CONFIDENCIALIDAD", List.of("Q11"));
        POSICIONES.put("TERCEROS", List.of("Q13"));
        CLAVE.put("TERCEROS", List.of("Q13"));
        POSICIONES.put("FACTORES_PROBABILIDAD", List.of("Q14", "Q15", "Q16"));
        CLAVE.put("FACTORES_PROBABILIDAD", List.of("Q14", "Q15", "Q16"));
        POSICIONES.put("CONTROLES", List.of("Q17", "Q18"));
        CLAVE.put("CONTROLES", List.of("Q17", "Q18"));
    }

    private ResumenPerfil() {
    }

    /** {@code respuestas}: posicion -> codigos elegidos (solo posiciones cerradas) de un recorrido COMPLETO y ya reconciliado. */
    public static Resultado resumir(Map<String, Set<String>> respuestas) {
        List<Dimension> dims = new ArrayList<>();
        for (var e : POSICIONES.entrySet()) {
            Map<String, List<String>> declarado = new LinkedHashMap<>();
            for (String q : e.getValue()) {
                Set<String> r = respuestas.get(q);
                if (r != null) {
                    declarado.put(q, r.stream().sorted().toList());
                }
            }
            boolean evaluable = CLAVE.get(e.getKey()).stream().anyMatch(q -> {
                Set<String> r = respuestas.get(q);
                return r != null && !r.isEmpty() && !SIN_DATO.containsAll(r);
            });
            dims.add(new Dimension(e.getKey(), evaluable, declarado));
        }
        List<String> confirmar = new ArrayList<>();
        for (var p : BancoPerfil.POSICIONES) {
            Set<String> r = respuestas.get(p.id());
            if (p.cerrada() && r != null && !r.isEmpty() && SIN_DATO.containsAll(r)) {
                confirmar.add(p.id());
            }
        }
        return new Resultado(BancoPerfil.VERSION, List.copyOf(dims), List.copyOf(confirmar), orientaciones(respuestas));
    }

    private static boolean alguna(Map<String, Set<String>> r, String q, String... codigos) {
        Set<String> s = r.get(q);
        if (s == null) {
            return false;
        }
        for (String c : codigos) {
            if (s.contains(c)) {
                return true;
            }
        }
        return false;
    }

    static List<String> orientaciones(Map<String, Set<String>> r) {
        List<String> o = new ArrayList<>();
        if (alguna(r, "Q17", "NO_PROBADA", "ANTIGUA_INCOMPLETA", "NO_EXISTE")) {
            o.add("PROBAR_RECUPERACION");
        }
        if (alguna(r, "Q18", "DIAS", "SIN_RESPONSABLE")) {
            o.add("DEFINIR_RESPONSABLE_RESPUESTA");
        }
        if (alguna(r, "Q16", "NINGUNO") || (r.containsKey("Q16") && !alguna(r, "Q16", "MFA"))) {
            o.add("REVISAR_PROTECCION_CUENTAS");
        }
        if (alguna(r, "Q15", "REMOTO_COMPARTIDA", "SIN_LOGIN", "NO_SABEMOS")) {
            o.add("REVISAR_ACCESOS");
        }
        return List.copyOf(o);
    }
}
