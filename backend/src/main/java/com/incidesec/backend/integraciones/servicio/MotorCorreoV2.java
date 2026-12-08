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
    /**
     * Politica de la organizacion asistida por IA (condicion sospechaIa), ya PUBLICADA y evaluada aqui, no en el gateway. accion: RETENER (sobre un mensaje LEGITIMO con
     * sospecha SOSPECHOSO/ALTA) o ENTREGAR (sobre una abstencion con sospecha NORMAL). remitentes/dmarc vacios = sin esa condicion. Nunca suaviza un BLOQUEAR ni SPAM/PHISHING.
     */
    public record ReglaIa(String codigo, int prioridad, String accion, Set<String> niveles, Set<String> remitentes, Set<String> dmarc) {
    }

    /**
     * pilotoControlado: con un modelo NO validado, una clase PHISHING o SPAM de IA 1 sin evidencia tecnica propia no bloquea ni descarta: retiene de forma
     * preventiva y liberable para revision humana (INCIERTA, motivo IA1_*_PILOTO, sin incidente automatico). Con modelo validado no cambia nada.
     */
    public record Entrada(Set<String> indicadores, String dmarc, String accionPolitica, boolean truncado, Clasificador clasificador, String falloClasificador,
            boolean permitirModeloNoValidado, String candidata, boolean entregarIncertidumbreBaja, String remitente, List<ReglaIa> reglasIa, boolean pilotoControlado,
            Double riesgoIa, Double riesgoMaximo) {

        /**
         * Sin la regla de abstencion con riesgo bajo (comportamiento anterior). riesgoIa = mayor puntaje de las clases PHISHING y SPAM del clasificador (null si no consta);
         * riesgoMaximo = tope configurado por el operador (null o <= 0 = regla apagada).
         */
        public Entrada(Set<String> indicadores, String dmarc, String accionPolitica, boolean truncado, Clasificador clasificador, String falloClasificador,
                boolean permitirModeloNoValidado, String candidata, boolean entregarIncertidumbreBaja, String remitente, List<ReglaIa> reglasIa, boolean pilotoControlado) {
            this(indicadores, dmarc, accionPolitica, truncado, clasificador, falloClasificador, permitirModeloNoValidado, candidata, entregarIncertidumbreBaja, remitente, reglasIa, pilotoControlado, null, null);
        }

        /** Sin modo piloto (comportamiento original). */
        public Entrada(Set<String> indicadores, String dmarc, String accionPolitica, boolean truncado, Clasificador clasificador, String falloClasificador,
                boolean permitirModeloNoValidado, String candidata, boolean entregarIncertidumbreBaja, String remitente, List<ReglaIa> reglasIa) {
            this(indicadores, dmarc, accionPolitica, truncado, clasificador, falloClasificador, permitirModeloNoValidado, candidata, entregarIncertidumbreBaja, remitente, reglasIa, false, null, null);
        }

        /** Sin politicas de IA ni remitente. */
        public Entrada(Set<String> indicadores, String dmarc, String accionPolitica, boolean truncado, Clasificador clasificador, String falloClasificador,
                boolean permitirModeloNoValidado, String candidata, boolean entregarIncertidumbreBaja) {
            this(indicadores, dmarc, accionPolitica, truncado, clasificador, falloClasificador, permitirModeloNoValidado, candidata, entregarIncertidumbreBaja, null, List.of());
        }

        /** Sin politica de entrega por incertidumbre: la abstencion siempre queda INCIERTA (comportamiento original). */
        public Entrada(Set<String> indicadores, String dmarc, String accionPolitica, boolean truncado, Clasificador clasificador, String falloClasificador,
                boolean permitirModeloNoValidado) {
            this(indicadores, dmarc, accionPolitica, truncado, clasificador, falloClasificador, permitirModeloNoValidado, null, false);
        }
    }

    /** Direccion del remitente en minusculas: acepta "Nombre <a@b.c>" y devuelve a@b.c. */
    static String direccion(String remitente) {
        if (remitente == null) return "";
        String r = remitente.strip();
        int a = r.lastIndexOf('<'), b = r.lastIndexOf('>');
        if (a >= 0 && b > a) r = r.substring(a + 1, b);
        return r.strip().toLowerCase(java.util.Locale.ROOT);
    }

    /** Primera politica de IA (por prioridad) con esa accion cuyas condiciones cumple el mensaje; las listas son O dentro de cada una y Y entre ellas. */
    static java.util.Optional<ReglaIa> reglaIa(Entrada e, SospechaCorreo.Nivel nivel, String accion) {
        String dir = direccion(e.remitente());
        return e.reglasIa().stream().filter(r -> r.accion().equals(accion) && r.niveles().contains(nivel.name())
                && (r.remitentes().isEmpty() || r.remitentes().stream().anyMatch(x -> x.startsWith("@") ? dir.endsWith(x) : dir.equals(x)))
                && (r.dmarc().isEmpty() || (e.dmarc() != null && r.dmarc().contains(e.dmarc())))).findFirst();
    }

    private static Resultado decide(String categoria, String veredicto, String... motivos) {
        return new Resultado(Tipo.DECIDIDA, categoria, veredicto, List.of(motivos));
    }

    private static Resultado retencionPreventiva(String motivo, boolean decidida) {
        return decidida ? new Resultado(Tipo.DECIDIDA, "INCIERTO", "RETENER_LIBERABLE", List.of(motivo)) : incierta(motivo);
    }

    private static Resultado incierta(String motivo) {
        return new Resultado(Tipo.INCIERTA, "INCIERTO", null, List.of(motivo));
    }

    /** Sin V14: la abstencion con politica RETENER queda INCIERTA (retenida, liberable, motivo POLITICA_RETENER). */
    public static Resultado evaluar(Entrada e) {
        return evaluar(e, false);
    }

    /**
     * @param decidirRetencionPorPolitica true SOLO si la base tiene V14 (evaluaciones_correo_check3 ampliada): la abstencion con politica RETENER queda DECIDIDA / INCIERTO / RETENER_LIBERABLE
     *        (categoria sin falsear, abstencion conservada). Propiedad incidesec.correo.evaluacion.retencion-por-politica-decide (por defecto false: sin V14 el INSERT violaria la restriccion).
     */
    public static Resultado evaluar(Entrada e, boolean decidirRetencionPorPolitica) {
        return evaluar(e, decidirRetencionPorPolitica, false);
    }

    /**
     * @param decidirRetencionPreventiva true SOLO si la base tiene V15 (check3 admite IA1_*_PILOTO): la retencion preventiva del piloto es una DECISION ejecutable
     *        (DECIDIDA / INCIERTO / RETENER_LIBERABLE): el SMTP la aplica como RETENIDO y aparece en Correo retenido. Sin V15 queda INCIERTA sin veredicto (el SMTP la mantiene
     *        PENDIENTE_EVALUACION: no se entrega, pero no es una decision). La categoria nunca se falsea.
     */
    public static Resultado evaluar(Entrada e, boolean decidirRetencionPorPolitica, boolean decidirRetencionPreventiva) {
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
        // 5. IA 1 se abstiene. Abstencion = incertidumbre estadistica, NO sospecha: por defecto queda INCIERTA (retenida, resoluble por una persona). Solo se entrega
        //    con la politica explicita "entregar por incertidumbre con sospecha baja" y TODAS estas condiciones (las precedentes ya exigen modelo admitido, analisis
        //    completo y sin indicador critico): clase candidata LEGITIMO, sospecha NORMAL sin puntos por la abstencion, sin DMARC FAIL y sin politica de retencion
        //    o advertencia. La falta de IA, el analisis incompleto, el truncado y la politica no sincronizada (451 antes de recibir) nunca llegan a esta rama.
        if (c.abstencion() || c.categoria() == null) {
            // Politica FIJA concluyente de retener (se evalua en el gateway sobre el remitente/dominio, sin depender de la clase): el mensaje YA esta retenido por la politica aunque IA 1 no pueda
            // decidir la CATEGORIA. La categoria sigue siendo INCIERTO y la abstencion se conserva (no se fuerza LEGITIMO/SPAM/PHISHING). El esquema actual (evaluaciones_correo_check3) solo admite
            // un veredicto RETENER_LIBERABLE con categoria LEGITIMO, por eso el resultado queda INCIERTA SIN veredicto pero con el motivo POLITICA_RETENER: sigue retenido, es liberable por una persona
            // autorizada y la interfaz y Nexo lo presentan como «retenido por politica», no como «sin decision». Una politica de ENTREGAR o ADVERTIR no es concluyente (nunca ablanda la incertidumbre).
            if ("RETENER".equals(e.accionPolitica())) {
                return decidirRetencionPorPolitica ? new Resultado(Tipo.DECIDIDA, "INCIERTO", "RETENER_LIBERABLE", List.of("ABSTENCION", "POLITICA_RETENER"))
                        : new Resultado(Tipo.INCIERTA, "INCIERTO", null, List.of("ABSTENCION", "POLITICA_RETENER"));
            }
            SospechaCorreo.Resultado sp = SospechaCorreo.calcular(e.indicadores(), e.dmarc(), null);
            if ("LEGITIMO".equals(e.candidata()) && sp.nivel() == SospechaCorreo.Nivel.NORMAL && "ENTREGAR".equals(e.accionPolitica()) && !"FAIL".equals(e.dmarc())) {
                var ia = reglaIa(e, sp.nivel(), "ENTREGAR");
                if (ia.isPresent()) return new Resultado(Tipo.DECIDIDA, "LEGITIMO", "ENTREGAR", List.of("ABSTENCION", "POLITICA_IA_ENTREGAR:" + ia.get().codigo()));
                if (e.entregarIncertidumbreBaja()) return new Resultado(Tipo.DECIDIDA, "LEGITIMO", "ENTREGAR", List.of("ABSTENCION", "ENTREGA_POR_INCERTIDUMBRE_SOSPECHA_BAJA"));
            }
            // S107.13: una abstencion NO es evidencia de phishing ni de spam. Con una politica de ENTREGAR, ninguna sospecha tecnica (indicadores ISC), sin DMARC FAIL y sin puntaje relevante de las clases
            // PHISHING/SPAM (menor que el tope explicito del operador) se entrega; la abstencion y el motivo quedan registrados y la categoria NO se finge. Cualquier indicio tecnico conserva la retencion.
            boolean sinSospecha = sp.nivel() == SospechaCorreo.Nivel.NORMAL && "ENTREGAR".equals(e.accionPolitica()) && !"FAIL".equals(e.dmarc());
            if (sinSospecha && e.riesgoMaximo() != null && e.riesgoMaximo() > 0 && e.riesgoIa() != null && e.riesgoIa() < e.riesgoMaximo()) {
                return decide("LEGITIMO", "ENTREGAR", "ABSTENCION", "ENTREGA_ABSTENCION_RIESGO_BAJO");
            }
            return sp.nivel() == SospechaCorreo.Nivel.NORMAL ? incierta("ABSTENCION")
                    : new Resultado(Tipo.INCIERTA, "INCIERTO", null, List.of("ABSTENCION", "SOSPECHA_" + sp.nivel().name()));
        }
        // 6. aplicar la clasificacion de IA 1 (y la politica de la organizacion si la clase es LEGITIMO)
        switch (c.categoria()) {
            case "PHISHING":
                // Piloto: la clase estadistica de un modelo no validado sin evidencia tecnica (sospecha tecnica < ALTA, sin sumar a IA 1) solo retiene, liberable y sin incidente.
                if (e.pilotoControlado() && !c.validado() && SospechaCorreo.calcular(e.indicadores(), e.dmarc(), null).nivel() != SospechaCorreo.Nivel.ALTA) {
                    return retencionPreventiva("IA1_PHISHING_PILOTO", decidirRetencionPreventiva);
                }
                return decide("PHISHING", "BLOQUEAR", "IA1_PHISHING");
            case "SPAM":
                if (e.pilotoControlado() && !c.validado()) return retencionPreventiva("IA1_SPAM_PILOTO", decidirRetencionPreventiva);
                return decide("SPAM", "RETENER_NO_LIBERABLE", "IA1_SPAM");
            case "LEGITIMO":
                boolean retener = "RETENER".equals(e.accionPolitica()), dmarc = "FAIL".equals(e.dmarc());
                if (retener || dmarc) {
                    List<String> m = new ArrayList<>();
                    if (retener) m.add("POLITICA_RETENER");
                    if (dmarc) m.add("DMARC_FAIL");
                    return new Resultado(Tipo.DECIDIDA, "LEGITIMO", "RETENER_LIBERABLE", List.copyOf(m));
                }
                var ia = reglaIa(e, SospechaCorreo.calcular(e.indicadores(), e.dmarc(), "LEGITIMO").nivel(), "RETENER");
                if (ia.isPresent()) return new Resultado(Tipo.DECIDIDA, "LEGITIMO", "RETENER_LIBERABLE", List.of("POLITICA_IA_RETENER:" + ia.get().codigo()));
                return decide("LEGITIMO", "ENTREGAR", "IA1_LEGITIMO");
            default:
                return incierta("SALIDA_INVALIDA"); // categoria fuera del contrato: nunca se interpreta
        }
    }
}
