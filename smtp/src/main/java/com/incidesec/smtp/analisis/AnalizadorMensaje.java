package com.incidesec.smtp.analisis;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Análisis local y acotado de un mensaje ya recibido (F4), solo con el JDK: cabeceras (RFC 5322), estructura MIME
 * (RFC 2045 y 2046), adjuntos y enlaces. Trabaja sobre los octetos guardados, sin modificarlos. Nunca ejecuta adjuntos,
 * nunca abre enlaces y nunca hace conexiones de red. No es un antivirus ni un detector completo de phishing: solo
 * produce {@link Indicador}es explicables. Ante una estructura inválida marca un indicador y sigue; nunca lanza por el
 * contenido del mensaje.
 */
public final class AnalizadorMensaje {

    public static final int MAX_CABECERAS = 200;
    public static final int MAX_PARTES = 100;
    public static final int MAX_PROFUNDIDAD = 5;
    public static final int MAX_ADJUNTOS = 50;
    /** RFC 2046 §5.1.1: un boundary tiene de 1 a 70 caracteres. */
    static final int MAX_BOUNDARY = 70;
    static final Set<String> EJECUTABLES = Set.of("exe", "com", "scr", "pif", "bat", "cmd", "js", "jse", "vbs", "vbe",
            "wsf", "wsh", "hta", "ps1", "msi", "msp", "jar", "lnk", "dll", "cpl", "reg", "iso", "img", "vhd", "apk");
    static final Set<String> MACROS = Set.of("docm", "dotm", "xlsm", "xltm", "xlam", "pptm", "potm", "ppsm", "sldm");
    /** Esquema http(s) y el anfitrión: un nombre, una IPv4 o una IPv6 entre corchetes. */
    private static final Pattern URL = Pattern.compile("(?i)\\bhttps?://(\\[[^\\]\\s]{1,64}\\]|[^\\s/:?#\"'<>\\[\\]]+)");
    /** Anfitrión numérico: IPv4 con puntos, entero decimal o hexadecimal (formas usadas para ocultar una IP). */
    private static final Pattern ANFITRION_NUMERICO = Pattern.compile("(?i)(0x[0-9a-f]+|[0-9]+)(\\.(0x[0-9a-f]+|[0-9]+)){0,3}");
    private static final Pattern NOMBRE_CABECERA = Pattern.compile("[\\x21-\\x39\\x3B-\\x7E]+");
    /** Alfabeto base64 (RFC 2045 §6.8) más los saltos y blancos que admite el transporte. */
    private static final Pattern BASE64 = Pattern.compile("[A-Za-z0-9+/=\\r\\n\\t ]*");

    /** Una cabecera desplegada: nombre en minúsculas y valor sin los saltos de plegado. */
    record Cabecera(String nombre, String valor) {
    }

    /** Cabeceras de una entidad (mensaje o parte) y el rango de su cuerpo dentro del mensaje. */
    record Seccion(List<Cabecera> cabeceras, int cuerpoInicio, int fin) {
        String valor(String nombre) {
            for (Cabecera c : cabeceras) {
                if (c.nombre().equals(nombre)) {
                    return c.valor();
                }
            }
            return null;
        }

        long cuantas(String nombre) {
            return cabeceras.stream().filter(c -> c.nombre().equals(nombre)).count();
        }
    }

    /** Acumulador mutable de un análisis; solo lo usa un hilo. */
    static final class Acumulado {
        final EnumSet<Indicador> indicadores = EnumSet.noneOf(Indicador.class);
        final List<Analisis.Adjunto> adjuntos = new ArrayList<>();
        int partes;
        int urls;
    }

    private AnalizadorMensaje() {
    }

    /**
     * @param mensaje        contenido guardado (sin dot-stuffing, CR LF en cada línea)
     * @param remitenteSobre ruta de MAIL FROM; vacía para {@code <>}
     */
    public static Analisis analizar(byte[] mensaje, String remitenteSobre) {
        Acumulado a = new Acumulado();
        Seccion raiz = separar(mensaje, 0, mensaje.length, a);
        long froms = raiz.cuantas("from");
        if (froms == 0) {
            a.indicadores.add(Indicador.ISC_SIN_FROM);
        } else if (froms > 1) {
            a.indicadores.add(Indicador.ISC_FROM_MULTIPLE);
        }
        if (raiz.valor("date") == null) {
            a.indicadores.add(Indicador.ISC_SIN_DATE);
        }
        if (raiz.valor("message-id") == null) {
            a.indicadores.add(Indicador.ISC_SIN_MESSAGE_ID);
        }
        String dominioFrom = dominio(raiz.valor("from"));
        String dominioReplyTo = dominio(raiz.valor("reply-to"));
        if (dominioFrom != null && dominioReplyTo != null && !dominioFrom.equals(dominioReplyTo)) {
            a.indicadores.add(Indicador.ISC_REPLY_TO_DISTINTO);
        }
        String dominioSobre = dominio(remitenteSobre);
        if (dominioFrom != null && dominioSobre != null && !dominioFrom.equals(dominioSobre)) {
            a.indicadores.add(Indicador.ISC_REMITENTE_SOBRE_DISTINTO);
        }
        parte(mensaje, raiz, 0, a);
        int puntuacion = a.indicadores.stream().mapToInt(Indicador::peso).sum();
        // shortcut: asunto tal como llega (una palabra codificada RFC 2047 viaja sin decodificar); decodificarlo si hace falta mostrarlo legible
        return new Analisis(a.indicadores, puntuacion, a.partes, a.adjuntos, a.urls, raiz.valor("subject"), raiz.valor("message-id"));
    }

    /** Índice del CR de la siguiente secuencia CR LF a partir de {@code desde}, o {@code fin} si no hay. */
    private static int finDeLinea(byte[] m, int desde, int fin) {
        for (int i = desde; i + 1 < fin; i++) {
            if (m[i] == '\r' && m[i + 1] == '\n') {
                return i;
            }
        }
        return fin;
    }

    private static int siguienteLinea(int finLinea, int fin) {
        return Math.min(finLinea + 2, fin);
    }

    /**
     * Separa cabeceras y cuerpo de la entidad {@code [inicio, fin)}. Las cabeceras terminan en la primera línea vacía;
     * una línea sin la forma {@code nombre: valor} se marca y se toma como inicio del cuerpo.
     */
    static Seccion separar(byte[] m, int inicio, int fin, Acumulado a) {
        List<Cabecera> cabeceras = new ArrayList<>();
        StringBuilder actual = null;
        String nombre = null;
        int pos = inicio;
        while (pos < fin) {
            int fl = finDeLinea(m, pos, fin);
            String linea = new String(m, pos, fl - pos, StandardCharsets.ISO_8859_1);
            if (linea.isEmpty()) {
                pos = siguienteLinea(fl, fin);
                break;
            }
            if ((linea.charAt(0) == ' ' || linea.charAt(0) == '\t') && actual != null) {
                actual.append(linea); // plegado (RFC 5322 §2.2.3): se quita solo el CR LF
                pos = siguienteLinea(fl, fin);
                continue;
            }
            int dosPuntos = linea.indexOf(':');
            if (dosPuntos <= 0 || !NOMBRE_CABECERA.matcher(linea.substring(0, dosPuntos)).matches()) {
                // Revisión 2026-11-25 (NUEVO-01): se marca y se sigue leyendo; antes se cortaba aquí y un Content-Type
                // posterior quedaba sin ver. El indicador fuerza RETENER (suelo de ClasificadorPoliticas).
                a.indicadores.add(Indicador.ISC_CABECERA_MALFORMADA);
                pos = siguienteLinea(fl, fin);
                continue;
            }
            if (actual != null) {
                agregar(cabeceras, nombre, actual, a);
            }
            nombre = linea.substring(0, dosPuntos).toLowerCase(Locale.ROOT);
            actual = new StringBuilder(linea.substring(dosPuntos + 1));
            pos = siguienteLinea(fl, fin);
        }
        if (actual != null) {
            agregar(cabeceras, nombre, actual, a);
        }
        return new Seccion(cabeceras, Math.min(pos, fin), fin);
    }

    private static void agregar(List<Cabecera> cabeceras, String nombre, StringBuilder valor, Acumulado a) {
        if (cabeceras.size() >= MAX_CABECERAS) {
            a.indicadores.add(Indicador.ISC_LIMITE_ANALISIS);
            return;
        }
        cabeceras.add(new Cabecera(nombre, valor.toString().strip()));
    }

    /** Recorre una entidad: multipart se divide en partes; cualquier otro tipo es una hoja. */
    private static void parte(byte[] m, Seccion s, int profundidad, Acumulado a) {
        if (a.partes >= MAX_PARTES) {
            a.indicadores.add(Indicador.ISC_LIMITE_ANALISIS);
            return;
        }
        a.partes++;
        // NUEVO-04: una entidad con dos Content-Type, Content-Disposition o Content-Transfer-Encoding es ambigua
        // (cada cliente puede elegir uno distinto).
        for (String unica : List.of("content-type", "content-disposition", "content-transfer-encoding")) {
            if (s.cuantas(unica) > 1) {
                a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
            }
        }
        String tipoCompleto = s.valor("content-type");
        String tipo = tipo(tipoCompleto);
        Map<String, String> parametros = parametros(tipoCompleto, a);
        if (tipo.equals("message/rfc822")) {
            // H-F4-03: un mensaje adjunto se analiza como otro mensaje (con su propio límite de profundidad).
            hoja(m, s, tipo, parametros, a);
            String cte = s.valor("content-transfer-encoding");
            String c = cte == null ? "7bit" : cte.strip().toLowerCase(Locale.ROOT);
            if (!Set.of("7bit", "8bit", "binary").contains(c)) {
                a.indicadores.add(Indicador.ISC_MIME_MALFORMADO); // RFC 2046 §5.2.1: solo identidades
            } else if (profundidad >= MAX_PROFUNDIDAD) {
                a.indicadores.add(Indicador.ISC_LIMITE_ANALISIS);
            } else {
                parte(m, separar(m, s.cuerpoInicio(), s.fin(), a), profundidad + 1, a);
            }
            return;
        }
        if (tipo.startsWith("multipart/")) {
            if (profundidad >= MAX_PROFUNDIDAD) {
                a.indicadores.add(Indicador.ISC_LIMITE_ANALISIS);
                return;
            }
            String boundary = parametros.get("boundary");
            if (boundary == null || boundary.isEmpty() || boundary.length() > MAX_BOUNDARY) {
                a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
                return;
            }
            for (int[] r : partesMultipart(m, s.cuerpoInicio(), s.fin(), boundary, a)) {
                parte(m, separar(m, r[0], r[1], a), profundidad + 1, a);
            }
            return;
        }
        hoja(m, s, tipo, parametros, a);
    }

    /**
     * Rangos de las partes de un multipart (RFC 2046 §5.1.1). El CR LF que precede a un delimitador pertenece al
     * delimitador. Sin delimitador de cierre, o sin ninguna parte, se marca MIME malformado.
     */
    static List<int[]> partesMultipart(byte[] m, int inicio, int fin, String boundary, Acumulado a) {
        String delimitador = "--" + boundary;
        List<int[]> rangos = new ArrayList<>();
        int abierta = -1;
        boolean cerrado = false;
        int pos = inicio;
        while (pos < fin) {
            int fl = finDeLinea(m, pos, fin);
            String linea = stripFinal(new String(m, pos, fl - pos, StandardCharsets.ISO_8859_1));
            boolean esCierre = linea.equals(delimitador + "--");
            if (esCierre || linea.equals(delimitador)) {
                if (abierta >= 0) {
                    rangos.add(new int[] {abierta, Math.max(abierta, pos - 2)});
                }
                if (esCierre) {
                    cerrado = true;
                    break;
                }
                abierta = siguienteLinea(fl, fin);
            }
            pos = siguienteLinea(fl, fin);
        }
        if (!cerrado) {
            a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
            if (abierta >= 0 && abierta < fin) {
                rangos.add(new int[] {abierta, fin});
            }
        }
        if (rangos.isEmpty()) {
            a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
        }
        return rangos;
    }

    /** RFC 2046 §5.1.1 permite espacios en blanco tras el delimitador («transport padding»). */
    private static String stripFinal(String s) {
        int i = s.length();
        while (i > 0 && (s.charAt(i - 1) == ' ' || s.charAt(i - 1) == '\t')) {
            i--;
        }
        return s.substring(0, i);
    }

    private static void hoja(byte[] m, Seccion s, String tipo, Map<String, String> parametrosTipo, Acumulado a) {
        if (tipo.equals("text/html")) {
            a.indicadores.add(Indicador.ISC_HTML);
        }
        String disposicion = s.valor("content-disposition");
        Map<String, String> parametrosDisp = parametros(disposicion, a);
        String nombre = nombreArchivo(parametrosDisp, parametrosTipo, a);
        // H-DOC-F5F7-05: filename (Content-Disposition) y name (Content-Type) distintos: cada cliente puede mostrar uno.
        // Se revisan los dos y la ambigüedad marca MIME malformado (suelo de retención).
        String nombreTipo = nombreArchivo(Map.of(), parametrosTipo, a);
        if (nombre != null && nombreTipo != null && !nombre.equalsIgnoreCase(nombreTipo)) {
            a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
            revisarExtensiones(nombreTipo.toLowerCase(Locale.ROOT), a);
        }
        boolean adjunto = tipo(disposicion).equals("attachment") || nombre != null;
        String codificacion = s.valor("content-transfer-encoding");
        byte[] contenido = decodificar(m, s.cuerpoInicio(), s.fin(),
                codificacion == null ? "7bit" : codificacion.strip().toLowerCase(Locale.ROOT), a);
        if (adjunto) {
            a.indicadores.add(Indicador.ISC_ADJUNTO);
            // NUEVO-02: la extensión se revisa siempre; el tope solo acota la lista que se guarda en el estado.
            revisarExtensiones(nombre == null ? "" : nombre.toLowerCase(Locale.ROOT), a);
            if (a.adjuntos.size() >= MAX_ADJUNTOS) {
                a.indicadores.add(Indicador.ISC_LIMITE_ANALISIS);
            } else {
                a.adjuntos.add(new Analisis.Adjunto(sanear(nombre), tipo, contenido.length, sha256(contenido)));
            }
        }
        if (tipo.startsWith("text/")) {
            contarEnlaces(new String(contenido, StandardCharsets.ISO_8859_1), a);
        }
    }

    static void revisarExtensiones(String nombre, Acumulado a) {
        // H-F4-04: «factura.exe:flujo» (flujo alternativo de NTFS) se revisa también por lo que hay antes de ':'.
        int dosPuntos = nombre.indexOf(':');
        if (dosPuntos > 0) {
            revisarExtensiones(nombre.substring(0, dosPuntos), a);
        }
        // H-F4-04: Windows ignora los puntos y espacios finales; «factura.exe.» se abre como «factura.exe».
        String limpio = nombre.replaceAll("[. \\t]+$", "");
        String[] trozos = limpio.split("\\.", -1);
        if (trozos.length < 2) {
            return;
        }
        String ultima = trozos[trozos.length - 1].strip();
        if (EJECUTABLES.contains(ultima)) {
            a.indicadores.add(Indicador.ISC_ADJUNTO_EJECUTABLE);
            if (trozos.length >= 3 && !trozos[trozos.length - 2].isEmpty()) {
                a.indicadores.add(Indicador.ISC_DOBLE_EXTENSION);
            }
        }
        if (MACROS.contains(ultima)) {
            a.indicadores.add(Indicador.ISC_ADJUNTO_MACROS);
        }
    }

    /** {@code filename} o {@code filename*} (RFC 2231) de Content-Disposition; si no, {@code name} de Content-Type. */
    static String nombreArchivo(Map<String, String> disposicion, Map<String, String> tipo) {
        return nombreArchivo(disposicion, tipo, new Acumulado());
    }

    /**
     * Como {@link #nombreArchivo(Map, Map)}, con continuaciones RFC 2231 §3 ({@code filename*0}, {@code filename*1*}...)
     * y palabras codificadas RFC 2047 (que muchos clientes usan en nombres aunque la norma no lo prevea ahí).
     */
    static String nombreArchivo(Map<String, String> disposicion, Map<String, String> tipo, Acumulado a) {
        for (Map<String, String> p : List.of(disposicion, tipo)) {
            String base = p == disposicion ? "filename" : "name";
            String continuado = continuaciones(p, base);
            if (continuado != null) {
                return continuado;
            }
            String extendido = p.get(base + "*");
            if (extendido != null) {
                int comilla = extendido.lastIndexOf('\'');
                return porcentaje(comilla >= 0 ? extendido.substring(comilla + 1) : extendido);
            }
            if (p.get(base) != null) {
                return palabrasCodificadas(p.get(base), a);
            }
        }
        return null;
    }

    /** Une {@code base*0[*]}, {@code base*1[*]}... en orden (RFC 2231 §3); {@code null} si no hay {@code base*0}. */
    private static String continuaciones(Map<String, String> p, String base) {
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < MAX_PARTES; i++) {
            String cifrado = p.get(base + "*" + i + "*");
            String plano = p.get(base + "*" + i);
            if (cifrado == null && plano == null) {
                return i == 0 ? null : r.toString();
            }
            if (cifrado != null) {
                String v = cifrado;
                if (i == 0) { // solo el primer trozo lleva charset'idioma'
                    int comilla = v.lastIndexOf('\'');
                    v = comilla >= 0 ? v.substring(comilla + 1) : v;
                }
                r.append(porcentaje(v));
            } else {
                r.append(plano);
            }
        }
        return r.toString();
    }

    private static final Pattern PALABRA_CODIFICADA = Pattern.compile("=\\?([^?\\s]{1,40})\\?([BbQq])\\?([^?\\s]*)\\?=");

    /**
     * Decodifica palabras {@code =?charset?B|Q?texto?=} (RFC 2047 §4). Un charset desconocido o una codificación
     * inválida marcan MIME malformado y dejan el texto como estaba.
     */
    static String palabrasCodificadas(String valor, Acumulado a) {
        Matcher mt = PALABRA_CODIFICADA.matcher(valor);
        if (!mt.find()) {
            return valor;
        }
        StringBuilder r = new StringBuilder();
        int ultimo = 0;
        do {
            String entre = valor.substring(ultimo, mt.start());
            if (!(ultimo > 0 && entre.isBlank())) { // RFC 2047 §6.2: el blanco entre dos palabras codificadas se ignora
                r.append(entre);
            }
            try {
                java.nio.charset.Charset cs = java.nio.charset.Charset.forName(mt.group(1));
                byte[] b = mt.group(2).equalsIgnoreCase("B") ? Base64.getDecoder().decode(mt.group(3))
                        : quotedPrintable(mt.group(3).replace('_', ' ').getBytes(StandardCharsets.ISO_8859_1), a);
                r.append(new String(b, cs));
            } catch (IllegalArgumentException e) { // charset o base64 inválidos (IllegalCharsetNameException incluida)
                a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
                r.append(mt.group());
            }
            ultimo = mt.end();
        } while (mt.find());
        r.append(valor.substring(ultimo));
        return r.toString();
    }

    private static String porcentaje(String s) {
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length() && hex(s.charAt(i + 1)) >= 0 && hex(s.charAt(i + 2)) >= 0) {
                r.append((char) (hex(s.charAt(i + 1)) * 16 + hex(s.charAt(i + 2))));
                i += 2;
            } else {
                r.append(c);
            }
        }
        return r.toString();
    }

    /** Nombre apto para el estado de la cola: solo {@code [A-Za-z0-9._-]}, como mucho 100 caracteres. */
    static String sanear(String nombre) {
        if (nombre == null) {
            return "";
        }
        String s = nombre.replaceAll("[^A-Za-z0-9._-]", "_");
        return s.length() > 100 ? s.substring(0, 100) : s;
    }

    /** Tipo en minúsculas sin parámetros; {@code text/plain} si falta (RFC 2045 §5.2). */
    static String tipo(String valor) {
        if (valor == null) {
            return "text/plain";
        }
        int pc = valor.indexOf(';');
        String t = (pc < 0 ? valor : valor.substring(0, pc)).strip().toLowerCase(Locale.ROOT);
        return t.isEmpty() ? "text/plain" : t;
    }

    /** Parámetros {@code ; nombre=valor} con valores simples o entre comillas (RFC 2045 §5.1); nombres en minúsculas. */
    static Map<String, String> parametros(String valor) {
        return parametros(valor, new Acumulado());
    }

    /** Como {@link #parametros(String)}; un parámetro repetido marca MIME malformado (NUEVO-04). */
    static Map<String, String> parametros(String valor, Acumulado a) {
        Map<String, String> r = new HashMap<>();
        if (valor == null) {
            return r;
        }
        int i = valor.indexOf(';');
        while (i >= 0 && i < valor.length()) {
            int igual = valor.indexOf('=', i + 1);
            if (igual < 0) {
                break;
            }
            String nombre = valor.substring(i + 1, igual).strip().toLowerCase(Locale.ROOT);
            int j = igual + 1;
            while (j < valor.length() && (valor.charAt(j) == ' ' || valor.charAt(j) == '\t')) {
                j++;
            }
            StringBuilder v = new StringBuilder();
            if (j < valor.length() && valor.charAt(j) == '"') {
                j++;
                while (j < valor.length() && valor.charAt(j) != '"') {
                    if (valor.charAt(j) == '\\' && j + 1 < valor.length()) {
                        j++;
                    }
                    v.append(valor.charAt(j));
                    j++;
                }
                j++; // comilla de cierre (o fin)
                i = valor.indexOf(';', Math.min(j, valor.length()));
            } else {
                int fin = valor.indexOf(';', j);
                v.append(valor, j, fin < 0 ? valor.length() : fin);
                i = fin;
            }
            if (!nombre.isEmpty() && r.putIfAbsent(nombre, v.toString().strip()) != null) {
                a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
            }
        }
        return r;
    }

    static byte[] decodificar(byte[] m, int inicio, int fin, String codificacion, Acumulado a) {
        byte[] bruto = Arrays.copyOfRange(m, inicio, Math.max(inicio, fin));
        switch (codificacion) {
            case "7bit", "8bit", "binary" -> {
                return bruto;
            }
            case "base64" -> {
                // El decodificador MIME del JDK IGNORA los caracteres ajenos al alfabeto: se comprueban antes.
                if (!BASE64.matcher(new String(bruto, StandardCharsets.ISO_8859_1)).matches()) {
                    a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
                    return bruto;
                }
                try {
                    return Base64.getMimeDecoder().decode(bruto);
                } catch (IllegalArgumentException e) {
                    a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
                    return bruto;
                }
            }
            case "quoted-printable" -> {
                return quotedPrintable(bruto, a);
            }
            default -> {
                a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
                return bruto;
            }
        }
    }

    /** Decodificación quoted-printable (RFC 2045 §6.7): {@code =XX} y saltos suaves {@code =} CR LF. */
    static byte[] quotedPrintable(byte[] b, Acumulado a) {
        ByteArrayOutputStream r = new ByteArrayOutputStream(b.length);
        for (int i = 0; i < b.length; i++) {
            if (b[i] != '=') {
                r.write(b[i]);
            } else if (i + 2 < b.length && b[i + 1] == '\r' && b[i + 2] == '\n') {
                i += 2;
            } else if (i + 2 < b.length && hex((char) b[i + 1]) >= 0 && hex((char) b[i + 2]) >= 0) {
                r.write(hex((char) b[i + 1]) * 16 + hex((char) b[i + 2]));
                i += 2;
            } else {
                a.indicadores.add(Indicador.ISC_MIME_MALFORMADO);
                r.write(b[i]);
            }
        }
        return r.toByteArray();
    }

    private static int hex(char c) {
        return Character.digit(c, 16);
    }

    private static void contarEnlaces(String texto, Acumulado a) {
        Matcher mt = URL.matcher(texto);
        while (mt.find()) {
            a.urls++;
            a.indicadores.add(Indicador.ISC_URL);
            String anfitrion = mt.group(1);
            if (anfitrion.startsWith("[") || ANFITRION_NUMERICO.matcher(anfitrion).matches()) {
                a.indicadores.add(Indicador.ISC_URL_IP);
            }
        }
    }

    /** Dominio en minúsculas de la última dirección {@code @} de una cabecera o ruta; {@code null} si no hay. */
    static String dominio(String valor) {
        if (valor == null) {
            return null;
        }
        String v = valor;
        int abre = v.lastIndexOf('<');
        int cierra = v.lastIndexOf('>');
        if (abre >= 0 && cierra > abre) {
            v = v.substring(abre + 1, cierra);
        }
        int arroba = v.lastIndexOf('@');
        if (arroba < 0 || arroba == v.length() - 1) {
            return null;
        }
        String d = v.substring(arroba + 1).strip().toLowerCase(Locale.ROOT);
        int corte = 0;
        while (corte < d.length() && (Character.isLetterOrDigit(d.charAt(corte)) || d.charAt(corte) == '.'
                || d.charAt(corte) == '-')) {
            corte++;
        }
        d = d.substring(0, corte);
        return d.isEmpty() ? null : d;
    }

    static String sha256(byte[] datos) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("el JDK no ofrece SHA-256", e);
        }
    }
}
