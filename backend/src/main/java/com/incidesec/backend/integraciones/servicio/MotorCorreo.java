package com.incidesec.backend.integraciones.servicio;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Motor determinista {@code motor-correo-v1} (F8, doc 22 sec. 6). Funcion pura: sin BD, sin red y sin azar. La decision NO la toma un modelo: solo hay
 * veredicto cuando las dos IA coinciden o por la regla tecnica 1. Se evalua por prioridad y se detiene en la primera fila que aplica.
 * El resultado REINTENTAR (fila 2) lo traduce el proceso programado en reintentos con espera creciente; al agotarse queda INCIERTA.
 */
public final class MotorCorreo {

    public static final String VERSION = "motor-correo-v1";
    static final Set<String> ADJUNTO_PELIGROSO = Set.of("ISC_ADJUNTO_EJECUTABLE", "ISC_ADJUNTO_MACROS", "ISC_DOBLE_EXTENSION");
    static final Set<String> ANALISIS_INCOMPLETO = Set.of("ISC_CABECERA_MALFORMADA", "ISC_MIME_MALFORMADO", "ISC_LIMITE_ANALISIS", "ISC_ERROR_ANALISIS");

    private MotorCorreo() {
    }

    /** Resultado del clasificador (C). categoria null solo si se abstiene. validado: todos sus modelos estan VALIDADOS. */
    public record Clasificador(String categoria, boolean abstencion, boolean validado) {
    }

    /**
     * T = indicadores, dmarc (null = sin dato), accionPolitica, truncado. C = clasificador (null si no respondio). categoriaLlm = categoria de L (null si no
     * respondio). falloIa: IA_NO_DISPONIBLE o SALIDA_INVALIDA cuando alguna de las dos fallo (null = sin fallo; si falta C o L sin motivo, IA_NO_DISPONIBLE).
     */
    public record Entrada(Set<String> indicadores, String dmarc, String accionPolitica, boolean truncado, Clasificador clasificador, String categoriaLlm,
            String falloIa, boolean permitirModeloNoValidado) {
    }

    public enum Tipo { DECIDIDA, INCIERTA, REINTENTAR }

    /** categoria: la categoria final (INCIERTO si INCIERTA; null si REINTENTAR). veredicto solo si DECIDIDA. */
    public record Resultado(Tipo tipo, String categoria, String veredicto, List<String> motivos) {
    }

    private static Resultado decide(String categoria, String veredicto, String... motivos) {
        return new Resultado(Tipo.DECIDIDA, categoria, veredicto, List.of(motivos));
    }

    private static Resultado incierta(String motivo) {
        return new Resultado(Tipo.INCIERTA, "INCIERTO", null, List.of(motivo));
    }

    public static Resultado evaluar(Entrada e) {
        // 1. evidencia tecnica de bloqueo: ninguna respuesta de las IA (ni su fallo) la rebaja
        if (e.indicadores().stream().anyMatch(ADJUNTO_PELIGROSO::contains)) {
            return decide("MALWARE_INDICIO", "BLOQUEAR", "TECNICO_ADJUNTO_PELIGROSO");
        }
        // 2. falta una IA, error, tiempo agotado o salida fuera de esquema: reintento
        if (e.clasificador() == null || e.categoriaLlm() == null || e.falloIa() != null) {
            String motivo = "SALIDA_INVALIDA".equals(e.falloIa()) ? "SALIDA_INVALIDA" : "IA_NO_DISPONIBLE";
            return new Resultado(Tipo.REINTENTAR, null, null, List.of(motivo));
        }
        Clasificador c = e.clasificador();
        // 3. modelo no VALIDADO sin permiso explicito de laboratorio
        if (!c.validado() && !e.permitirModeloNoValidado()) return incierta("MODELO_NO_VALIDADO");
        // 4. analisis tecnico incompleto o mensaje truncado
        if (e.truncado() || e.indicadores().stream().anyMatch(ANALISIS_INCOMPLETO::contains)) return incierta("ENTRADA_INCOMPLETA");
        // 5. abstencion de C o L = INCIERTO
        if (c.abstencion() || c.categoria() == null || "INCIERTO".equals(e.categoriaLlm())) return incierta("ABSTENCION");
        // 6. las dos IA no coinciden (incluye L = MALWARE_INDICIO: C no tiene esa categoria)
        if (!c.categoria().equals(e.categoriaLlm())) return incierta("DESACUERDO");
        // 7 a 10. coinciden
        switch (c.categoria()) {
            case "PHISHING":
                return decide("PHISHING", "BLOQUEAR", "AMBAS_IA_PHISHING");
            case "SPAM":
                return decide("SPAM", "RETENER_NO_LIBERABLE", "AMBAS_IA_SPAM");
            case "LEGITIMO":
                boolean retener = "RETENER".equals(e.accionPolitica()), dmarc = "FAIL".equals(e.dmarc());
                if (retener || dmarc) {
                    List<String> m = new ArrayList<>();
                    if (retener) m.add("POLITICA_RETENER");
                    if (dmarc) m.add("DMARC_FAIL");
                    return new Resultado(Tipo.DECIDIDA, "LEGITIMO", "RETENER_LIBERABLE", List.copyOf(m));
                }
                return decide("LEGITIMO", "ENTREGAR", "AMBAS_IA_LEGITIMO");
            default:
                return incierta("SALIDA_INVALIDA"); // categoria fuera del contrato: nunca se interpreta
        }
    }
}
