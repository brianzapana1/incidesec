package com.incidesec.backend.riesgos.perfil;

import com.incidesec.backend.riesgos.perfil.BancoPerfil.Opcion;
import com.incidesec.backend.riesgos.perfil.BancoPerfil.Posicion;
import com.incidesec.backend.riesgos.perfil.BancoPerfil.RespuestaFaltante;
import com.incidesec.backend.riesgos.perfil.BancoPerfil.Tipo;
import com.incidesec.backend.riesgos.perfil.BancoPerfil.Variante;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Motor determinista del recorrido de 20 posiciones: elige la variante de cada posicion segun las respuestas anteriores,
 * valida respuestas y reconcilia un recorrido guardado cuando cambia una respuesta previa (las respuestas a variantes que dejan
 * de corresponder se invalidan; nunca se reutilizan como si fueran respuestas a otra pregunta). Sin persistencia, sin LLM.
 */
public final class RecorridoPerfil {

    /** Respuesta guardada: la variante a la que se respondio, los codigos elegidos y, en las posiciones de texto, el texto ('' = omitida y revisada). */
    public record Respuesta(String varianteId, Set<String> codigos, String texto) {
    }

    public enum Estado { ACEPTADA, PENDIENTE, INVALIDADA }

    /** Una posicion del recorrido; {@code variante} es null si todavia no se puede decidir (falta una respuesta previa). */
    public record Item(String posicion, Variante variante, Estado estado) {
    }

    /** {@code siguiente}: primera posicion no aceptada con variante decidida (null si el recorrido esta completo o bloqueado). */
    public record Resultado(List<Item> items, List<String> invalidadas, String siguiente, boolean completo) {
    }

    private RecorridoPerfil() {
    }

    /** Variante que corresponde a {@code p} con las respuestas anteriores; vacio si falta una respuesta de la que depende. */
    public static Optional<Variante> variante(Posicion p, Map<String, Set<String>> anteriores) {
        for (Variante v : p.variantes()) {
            try {
                if (v.cuando().prueba(anteriores)) {
                    return Optional.of(v);
                }
            } catch (RespuestaFaltante e) {
                return Optional.empty();
            }
        }
        throw new IllegalStateException("La posicion " + p.id() + " no tiene variante de respaldo");
    }

    /** Valida una respuesta contra la posicion. Lanza IllegalArgumentException con un mensaje sin eco del contenido del usuario. */
    public static void validar(Posicion p, Set<String> codigos, String texto) {
        if (p.tipo() == Tipo.TEXTO) {
            if (!codigos.isEmpty()) {
                throw new IllegalArgumentException("La posicion " + p.id() + " es de texto");
            }
            if (texto != null && (texto.length() > BancoPerfil.MAX_TEXTO || texto.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t'))) {
                throw new IllegalArgumentException("Texto no valido en " + p.id());
            }
            return;
        }
        if (texto != null && !texto.isEmpty()) {
            throw new IllegalArgumentException("La posicion " + p.id() + " no admite texto");
        }
        Set<String> validos = new LinkedHashSet<>();
        for (Opcion o : p.opciones()) {
            validos.add(o.codigo());
        }
        if (codigos.isEmpty() || !validos.containsAll(codigos)) {
            throw new IllegalArgumentException("Opcion no valida en " + p.id());
        }
        if (p.tipo() == Tipo.UNICA && codigos.size() != 1) {
            throw new IllegalArgumentException("Se espera una sola opcion en " + p.id());
        }
        if (codigos.size() > 1 && codigos.stream().anyMatch(p.excluyentes()::contains)) {
            throw new IllegalArgumentException("Opciones incompatibles en " + p.id());
        }
    }

    /**
     * Recorre las 20 posiciones en orden con las respuestas guardadas. Una respuesta se acepta solo si corresponde a la variante que hoy
     * toca (mismo {@code varianteId}) y es valida; si la variante cambio, queda INVALIDADA y se vuelve a preguntar. Una posicion cuya
     * variante depende de una respuesta pendiente queda sin variante (no se pregunta todavia).
     */
    public static Resultado reconciliar(Map<String, Respuesta> guardadas) {
        Map<String, Set<String>> aceptadas = new HashMap<>();
        List<Item> items = new ArrayList<>();
        List<String> invalidadas = new ArrayList<>();
        String siguiente = null;
        boolean completo = true;
        for (Posicion p : BancoPerfil.POSICIONES) {
            Optional<Variante> v = variante(p, aceptadas);
            Respuesta r = guardadas.get(p.id());
            if (v.isEmpty()) {
                completo = false;
                if (r != null) {
                    invalidadas.add(p.id());
                }
                items.add(new Item(p.id(), null, r != null ? Estado.INVALIDADA : Estado.PENDIENTE));
                continue;
            }
            boolean ok = r != null && v.get().id().equals(r.varianteId()) && validaSinExcepcion(p, r);
            if (ok) {
                // las posiciones de texto no alimentan condiciones; las cerradas si
                aceptadas.put(p.id(), p.cerrada() ? Set.copyOf(r.codigos()) : Set.of());
                items.add(new Item(p.id(), v.get(), Estado.ACEPTADA));
            } else {
                completo = false;
                if (r != null) {
                    invalidadas.add(p.id());
                }
                if (siguiente == null) {
                    siguiente = p.id();
                }
                items.add(new Item(p.id(), v.get(), r != null ? Estado.INVALIDADA : Estado.PENDIENTE));
            }
        }
        return new Resultado(List.copyOf(items), List.copyOf(invalidadas), siguiente, completo);
    }

    private static boolean validaSinExcepcion(Posicion p, Respuesta r) {
        try {
            validar(p, r.codigos(), r.texto());
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Contexto de Q05: solo la etiqueta de la opcion elegida en Q04 (nunca texto libre del usuario); si Q04 fue «ninguno» o «no sé»,
     * «su actividad principal».
     */
    public static String contextoQ05(Map<String, Set<String>> anteriores) {
        Set<String> q04 = anteriores.get("Q04");
        if (q04 == null || q04.size() != 1) {
            return "su actividad principal";
        }
        String codigo = q04.iterator().next();
        if (codigo.equals("NINGUNO") || codigo.equals("NO_SE")) {
            return "su actividad principal";
        }
        for (Opcion o : BancoPerfil.posicion("Q04").opciones()) {
            if (o.codigo().equals(codigo)) {
                return o.es();
            }
        }
        return "su actividad principal";
    }

    /** Copia ordenada util para pruebas y presentacion. */
    public static Map<String, Variante> variantesDe(Map<String, Set<String>> respuestasCompletas) {
        Map<String, Variante> r = new LinkedHashMap<>();
        Map<String, Set<String>> acum = new HashMap<>();
        for (Posicion p : BancoPerfil.POSICIONES) {
            Variante v = variante(p, acum).orElseThrow(() -> new IllegalStateException("Falta una respuesta previa para " + p.id()));
            r.put(p.id(), v);
            acum.put(p.id(), p.cerrada() ? respuestasCompletas.getOrDefault(p.id(), Set.of()) : Set.of());
        }
        return r;
    }
}
