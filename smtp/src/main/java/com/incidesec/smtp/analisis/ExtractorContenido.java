package com.incidesec.smtp.analisis;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Contenido de UN mensaje para la consulta bajo demanda de IncideSec (F5; contrato {@code ContenidoMensaje} del backend).
 * Solo lectura y como TEXTO: nada se ejecuta, ningún enlace se abre y los adjuntos se describen (nombre, tipo, tamaño),
 * nunca se copian. Todos los tamaños se acotan aquí con los topes del contrato; si algo se recorta, {@code truncado}.
 */
public final class ExtractorContenido {

    /** Cabeceras que se muestran (lista blanca; el resto, como Received o las de autenticación, no). */
    static final List<String> CABECERAS = List.of("from", "to", "cc", "reply-to", "subject", "date", "message-id");
    static final int MAX_TEXTO = 200_000;
    static final int MAX_HTML = 400_000;
    static final int MAX_URLS = 200;
    static final int MAX_ADJUNTOS = 50;
    private static final Pattern URL = Pattern.compile("(?i)\\bhttps?://[^\\s<>\"'()]{1,1990}");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}\\p{Cf}\\p{Zl}\\p{Zp}&&[^\\n\\t]]");

    public record Adjunto(String nombre, String tipo, long tamano) {
    }

    public record Contenido(Map<String, String> cabeceras, String texto, String html, List<String> urls, List<Adjunto> adjuntos,
                            boolean truncado) {
    }

    private static final class Estado {
        final AnalizadorMensaje.Acumulado a = new AnalizadorMensaje.Acumulado();
        StringBuilder texto;
        StringBuilder html;
        final Set<String> urls = new LinkedHashSet<>();
        final List<Adjunto> adjuntos = new ArrayList<>();
        boolean truncado;
    }

    private ExtractorContenido() {
    }

    public static Contenido extraer(byte[] m) {
        Estado e = new Estado();
        AnalizadorMensaje.Seccion raiz = AnalizadorMensaje.separar(m, 0, m.length, e.a);
        Map<String, String> cab = new LinkedHashMap<>();
        for (String n : CABECERAS) {
            String v = raiz.valor(n);
            if (v != null) {
                String limpio = CONTROL.matcher(AnalizadorMensaje.palabrasCodificadas(v, e.a)).replaceAll(" ").replace('\n', ' ');
                if (limpio.length() > 2000) {
                    limpio = limpio.substring(0, 2000);
                    e.truncado = true;
                }
                cab.put(n, limpio);
            }
        }
        recorrer(m, raiz, 0, e);
        return new Contenido(cab, e.texto == null ? null : e.texto.toString(), e.html == null ? null : e.html.toString(),
                List.copyOf(e.urls), List.copyOf(e.adjuntos), e.truncado);
    }

    private static void recorrer(byte[] m, AnalizadorMensaje.Seccion s, int profundidad, Estado e) {
        if (e.a.partes++ >= AnalizadorMensaje.MAX_PARTES || profundidad > AnalizadorMensaje.MAX_PROFUNDIDAD) {
            e.truncado = true;
            return;
        }
        String tc = s.valor("content-type");
        String tipo = AnalizadorMensaje.tipo(tc);
        Map<String, String> pt = AnalizadorMensaje.parametros(tc);
        if (tipo.startsWith("multipart/")) {
            String b = pt.get("boundary");
            if (b == null || b.isEmpty() || b.length() > AnalizadorMensaje.MAX_BOUNDARY) {
                e.truncado = true;
                return;
            }
            for (int[] r : AnalizadorMensaje.partesMultipart(m, s.cuerpoInicio(), s.fin(), b, e.a)) {
                recorrer(m, AnalizadorMensaje.separar(m, r[0], r[1], e.a), profundidad + 1, e);
            }
            return;
        }
        String disp = s.valor("content-disposition");
        String nombre = AnalizadorMensaje.nombreArchivo(AnalizadorMensaje.parametros(disp), pt, e.a);
        String cte = s.valor("content-transfer-encoding");
        byte[] datos = AnalizadorMensaje.decodificar(m, s.cuerpoInicio(), s.fin(),
                cte == null ? "7bit" : cte.strip().toLowerCase(Locale.ROOT), e.a);
        boolean adjunto = AnalizadorMensaje.tipo(disp).equals("attachment") || nombre != null || !tipo.startsWith("text/");
        if (adjunto) {
            if (e.adjuntos.size() >= MAX_ADJUNTOS) {
                e.truncado = true;
            } else {
                String n = nombre == null || nombre.isBlank() ? "(sin nombre)" : CONTROL.matcher(nombre).replaceAll("_");
                e.adjuntos.add(new Adjunto(n.length() > 255 ? n.substring(0, 255) : n, tipo.length() > 120 ? tipo.substring(0, 120) : tipo,
                        datos.length));
            }
            return;
        }
        String t = new String(datos, juego(pt.get("charset")));
        urls(t, e);
        if (tipo.equals("text/html")) {
            e.html = anexar(e.html, t, MAX_HTML, e);
        } else {
            e.texto = anexar(e.texto, t, MAX_TEXTO, e);
        }
    }

    private static StringBuilder anexar(StringBuilder actual, String t, int max, Estado e) {
        StringBuilder s = actual == null ? new StringBuilder() : actual.append("\n");
        String limpio = CONTROL.matcher(t.replace("\r\n", "\n")).replaceAll("");
        int cabe = Math.max(0, max - s.length());
        if (limpio.length() > cabe) {
            e.truncado = true;
            limpio = limpio.substring(0, cabe);
        }
        return s.append(limpio);
    }

    private static void urls(String t, Estado e) {
        Matcher mt = URL.matcher(t);
        while (mt.find()) {
            if (e.urls.size() >= MAX_URLS) {
                e.truncado = true;
                return;
            }
            e.urls.add(mt.group());
        }
    }

    private static Charset juego(String nombre) {
        try {
            return nombre == null ? StandardCharsets.US_ASCII : Charset.forName(nombre.strip());
        } catch (IllegalArgumentException ex) {
            return StandardCharsets.ISO_8859_1; // juego desconocido: se muestra octeto a octeto, nunca falla
        }
    }
}
