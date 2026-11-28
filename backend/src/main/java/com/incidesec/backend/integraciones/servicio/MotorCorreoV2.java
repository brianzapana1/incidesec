package com.incidesec.backend.integraciones.servicio;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.incidesec.backend.integraciones.servicio.MotorCorreo.Clasificador;
import com.incidesec.backend.integraciones.servicio.MotorCorreo.Resultado;
import com.incidesec.backend.integraciones.servicio.MotorCorreo.Tipo;

/**
 * Motor determinista {@code motor-correo-v2} (decision del propietario, 2026-11-28; sustituye el consenso de las dos IA de {@code motor-correo-v1}, que se
 * conserva sin cambios para trazabilidad). Funcion pura: sin BD, sin red y sin azar.
 *
 * <p>Responsabilidades: IA 1 (TF-IDF + LinearSVC) es la UNICA clasificacion que influye en la decision; el motor la aplica junto con las reglas tecnicas y la
 * politica de la organizacion; Nexo (IA 2) solo EXPLICA la decision ya tomada, de forma independiente y asincrona, y no puede vetarla ni cambiarla (no es
 * una entrada de este motor). Falla cerrado: si IA 1 no responde se reintenta, y si se abstiene, falla el analisis o el modelo no esta validado, el resultado es
 * INCIERTA (nunca ENTREGAR). Se evalua por prioridad y se detiene en la primera regla que aplica.
 */
public final class MotorCorreoV2 {

    public static final String VERSION = "motor-correo-v2";

    private MotorCorreoV2() {
    }

    /**
     * indicadores = ISC_* del servidor SMTP; dmarc (null = sin dato); accionPolitica; truncado; clasificador = respuesta de IA 1 (null si no respondio);
     * falloClasificador = SALIDA_INVALIDA u otro codigo cuando IA 1 fallo (null = sin fallo).
     */
    public record Entrada(Set<String> indicadores, String dmarc, String accionPolitica, boolean truncado, Clasificador clasificador, String falloClasificador,
            boolean permitirModeloNoValidado) {
    }

    private static Resultado decide(String categoria, String veredicto, String... motivos) {
        return new Resultado(Tipo.DECIDIDA, categoria, veredicto, List.of(motivos));
    }

    private static Resultado incierta(String motivo) {
        return new Resultado(Tipo.INCIERTA, "INCIERTO", null, List.of(motivo));
    }

    public static Resultado evaluar(Entrada e) {
        // 1. evidencia tecnica de bloqueo: ni IA 1 ni su fallo la rebajan
        if (e.indicadores().stream().anyMatch(MotorCorreo.ADJUNTO_PELIGROSO::contains)) {
            return decide("MALWARE_INDICIO", "BLOQUEAR", "TECNICO_ADJUNTO_PELIGROSO");
        }
        // 2. IA 1 no respondio o fallo: reintento con espera creciente (al agotarse queda INCIERTA); Nexo no interviene
        if (e.clasificador() == null || e.falloClasificador() != null) {
            return new Resultado(Tipo.REINTENTAR, null, null, List.of("SALIDA_INVALIDA".equals(e.falloClasificador()) ? "SALIDA_INVALIDA" : "IA_NO_DISPONIBLE"));
        }
        Clasificador c = e.clasificador();
        // 3. modelo no VALIDADO sin permiso explicito de laboratorio
        if (!c.validado() && !e.permitirModeloNoValidado()) return incierta("MODELO_NO_VALIDADO");
        // 4. analisis tecnico incompleto o mensaje truncado
        if (e.truncado() || e.indicadores().stream().anyMatch(MotorCorreo.ANALISIS_INCOMPLETO::contains)) return incierta("ENTRADA_INCOMPLETA");
        // 5. IA 1 se abstiene: sin certeza no se entrega
        if (c.abstencion() || c.categoria() == null) return incierta("ABSTENCION");
        // 6. aplicar la clasificacion de IA 1 (y la politica de la organizacion si la clase es LEGITIMO)
        switch (c.categoria()) {
            case "PHISHING":
                return decide("PHISHING", "BLOQUEAR", "IA1_PHISHING");
            case "SPAM":
                return decide("SPAM", "RETENER_NO_LIBERABLE", "IA1_SPAM");
            case "LEGITIMO":
                boolean retener = "RETENER".equals(e.accionPolitica()), dmarc = "FAIL".equals(e.dmarc());
                if (retener || dmarc) {
                    List<String> m = new ArrayList<>();
                    if (retener) m.add("POLITICA_RETENER");
                    if (dmarc) m.add("DMARC_FAIL");
                    return new Resultado(Tipo.DECIDIDA, "LEGITIMO", "RETENER_LIBERABLE", List.copyOf(m));
                }
                return decide("LEGITIMO", "ENTREGAR", "IA1_LEGITIMO");
            default:
                return incierta("SALIDA_INVALIDA"); // categoria fuera del contrato: nunca se interpreta
        }
    }
}
