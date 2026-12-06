package com.incidesec.backend.integraciones.servicio;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Puntuacion de sospecha explicable de un correo (0-100), {@code sospecha-correo-v1}. Funcion pura y determinista que REUTILIZA las senales que ya produce el
 * motor (indicadores ISC_* del SMTP Java, DMARC y la clase decidida por IA 1); no es un motor paralelo ni una probabilidad.
 *
 * <p>No es el margen del clasificador (certeza estadistica), ni la severidad de una alerta, ni el riesgo 5x5 (impacto). Reglas:
 * una abstencion NO suma puntos (la incertidumbre estadistica no es sospecha); los indicadores correlacionados se agrupan y cada grupo aporta una sola vez
 * (su maximo) para no contar dos veces lo mismo; los indicadores criticos (adjunto peligroso) no se puntuan aqui porque el motor ya los bloquea antes.
 * Umbrales (laboratorio, NO validados con datos reales): NORMAL &lt; 25, SOSPECHOSO 25-59, ALTA &gt;= 60. Se eligen para que un correo con un solo
 * indicador leve (p. ej. enlace sin ISC_URL_IP) siga NORMAL y para que una clase PHISHING decidida por IA 1 sea siempre ALTA.
 */
public final class SospechaCorreo {

    public static final String VERSION = "sospecha-correo-v1";
    public static final int UMBRAL_SOSPECHOSO = 25;
    public static final int UMBRAL_ALTA = 60;

    public enum Nivel { NORMAL, SOSPECHOSO, ALTA }

    public record Motivo(String codigo, int puntos) {
    }

    public record Resultado(int puntos, Nivel nivel, List<Motivo> motivos) {
    }

    private SospechaCorreo() {
    }

    /** categoriaIa: clase DECIDIDA por IA 1 (null si se abstuvo o no respondio: no suma). */
    public static Resultado calcular(Set<String> indicadores, String dmarc, String categoriaIa) {
        List<Motivo> m = new ArrayList<>();
        int total = 0;
        // grupo identidad del remitente (indicadores correlacionados: cuenta el mas grave)
        total += maximo(m, indicadores, new String[][] { { "ISC_SIN_FROM", "25" }, { "ISC_FROM_MULTIPLE", "20" }, { "ISC_REMITENTE_SOBRE_DISTINTO", "15" }, { "ISC_REPLY_TO_DISTINTO", "15" } });
        // grupo contenido enlazado: URL con IP sustituye a "tiene enlaces"
        total += maximo(m, indicadores, new String[][] { { "ISC_URL_IP", "25" }, { "ISC_URL", "5" } });
        total += maximo(m, indicadores, new String[][] { { "ISC_ADJUNTO", "5" } });
        total += maximo(m, indicadores, new String[][] { { "ISC_HTML", "3" } });
        // grupo estructura del mensaje: cabeceras que todo correo legitimo trae
        int estructura = (indicadores.contains("ISC_SIN_MESSAGE_ID") ? 5 : 0) + (indicadores.contains("ISC_SIN_DATE") ? 5 : 0);
        if (estructura > 0) {
            m.add(new Motivo("ESTRUCTURA_INCOMPLETA", estructura));
            total += estructura;
        }
        if ("FAIL".equals(dmarc)) {
            m.add(new Motivo("DMARC_FAIL", 30));
            total += 30;
        }
        if ("PHISHING".equals(categoriaIa)) {
            m.add(new Motivo("IA1_PHISHING", 60));
            total += 60;
        } else if ("SPAM".equals(categoriaIa)) {
            m.add(new Motivo("IA1_SPAM", 40));
            total += 40;
        }
        total = Math.min(100, total);
        Nivel n = total >= UMBRAL_ALTA ? Nivel.ALTA : total >= UMBRAL_SOSPECHOSO ? Nivel.SOSPECHOSO : Nivel.NORMAL;
        return new Resultado(total, n, List.copyOf(m));
    }

    private static int maximo(List<Motivo> m, Set<String> indicadores, String[][] grupo) {
        int mejor = 0;
        String cod = null;
        for (String[] g : grupo) {
            int p = Integer.parseInt(g[1]);
            if (indicadores.contains(g[0]) && p > mejor) {
                mejor = p;
                cod = g[0];
            }
        }
        if (cod != null) m.add(new Motivo(cod, mejor));
        return mejor;
    }
}
