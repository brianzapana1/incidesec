package com.incidesec.backend.evidencias.servicio;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;

import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Clasifica una evidencia por su CONTENIDO (firmas) y no por Content-Type ni extension del cliente. Tipos admitidos:
 * PDF, PNG, JPEG, WebP, captura de red (pcap/pcapng) y texto UTF-8 (txt, log, csv, json, eml). Cualquier otro formato
 * (ejecutables, scripts binarios, SVG/HTML como imagen, archivos comprimidos) se rechaza. Para el texto, la extension solo
 * decide el subtipo: el contenido debe ser UTF-8 valido sin bytes NUL. El archivo se guarda SIN modificar (cadena de custodia)
 * y se entrega siempre como descarga (application/octet-stream), por lo que el tipo detectado es informativo.
 */
public final class EvidenciaValidador {

    public static final long MAX_BYTES = 10L * 1024 * 1024;

    public record Tipo(String mime) {
    }

    private static final Map<String, String> TEXTO = Map.of(
            "txt", "text/plain", "log", "text/plain", "csv", "text/csv", "json", "application/json", "eml", "message/rfc822");

    /**
     * H-EVI-03: extensiones que Windows o un shell ejecutan al abrirlas. Una cabecera valida (%PDF-) no basta para aceptar «x.bat»: el archivo se
     * descarga con el nombre original. Se compara la ultima extension, sin puntos ni espacios finales (Windows los ignora: «x.bat.» es «x.bat»).
     */
    private static final java.util.Set<String> EJECUTABLES = java.util.Set.of("bat", "cmd", "com", "exe", "scr", "pif", "ps1", "psm1", "psd1", "vbs", "vbe",
            "js", "jse", "wsf", "wsh", "hta", "msi", "msp", "jar", "lnk", "reg", "sh", "dll", "cpl", "gadget", "apk", "appx", "msix", "inf", "scf");

    private EvidenciaValidador() {
    }

    public static Tipo analizar(byte[] b, String nombre) {
        if (b == null || b.length == 0) throw new ApiException(HttpStatus.BAD_REQUEST, "ARCHIVO_INVALIDO", "El archivo esta vacio.");
        if (b.length > MAX_BYTES) throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "ARCHIVO_DEMASIADO_GRANDE",
                "La evidencia supera el tamano maximo permitido (" + (MAX_BYTES / (1024 * 1024)) + " MB).");
        if (EJECUTABLES.contains(extension((nombre == null ? "" : nombre).replaceAll("[. ]+$", "")))) {
            throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "TIPO_NO_PERMITIDO", "La extension del nombre corresponde a un archivo ejecutable.");
        }
        if (empieza(b, "%PDF-")) return new Tipo("application/pdf");
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && empieza(b, 1, "PNG") && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return new Tipo("image/png");
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return new Tipo("image/jpeg");
        if (b.length >= 12 && empieza(b, "RIFF") && empieza(b, 8, "WEBP")) return new Tipo("image/webp");
        if (esPcap(b)) return new Tipo("application/vnd.tcpdump.pcap");
        String mimeTexto = TEXTO.get(extension(nombre));
        if (mimeTexto != null && esTextoUtf8(b)) return new Tipo(mimeTexto);
        throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "TIPO_NO_PERMITIDO",
                "Formato no permitido. Use PDF, PNG, JPG, WebP, pcap o texto (txt, log, csv, json, eml).");
    }

    /** Nombre seguro para mostrar: sin ruta, sin caracteres de control/formato, hasta 255 caracteres. */
    public static String nombreSeguro(String original) {
        String n = original == null ? "" : original;
        n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1);
        StringBuilder sb = new StringBuilder();
        n.codePoints().filter(c -> !Character.isISOControl(c) && Character.getType(c) != Character.FORMAT
                && Character.getType(c) != Character.LINE_SEPARATOR && Character.getType(c) != Character.PARAGRAPH_SEPARATOR
                && c != '"' && c != '<' && c != '>' && c != ':' && c != '|' && c != '?' && c != '*').forEach(sb::appendCodePoint);
        String limpio = sb.toString().trim();
        if (limpio.isEmpty() || limpio.equals(".") || limpio.equals("..")) limpio = "evidencia";
        // Por puntos de codigo (no unidades UTF-16): un par sustituto partido produciria texto invalido para PostgreSQL.
        return limpio.codePointCount(0, limpio.length()) > 255 ? limpio.substring(0, limpio.offsetByCodePoints(0, 255)) : limpio;
    }

    static String extension(String nombre) {
        String n = nombreSeguro(nombre);
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean empieza(byte[] b, String s) {
        return empieza(b, 0, s);
    }

    private static boolean empieza(byte[] b, int desde, String s) {
        if (b.length < desde + s.length()) return false;
        for (int k = 0; k < s.length(); k++) if (b[desde + k] != (byte) s.charAt(k)) return false;
        return true;
    }

    private static boolean esPcap(byte[] b) {
        if (b.length < 24) return false;
        int m = ((b[0] & 0xFF) << 24) | ((b[1] & 0xFF) << 16) | ((b[2] & 0xFF) << 8) | (b[3] & 0xFF);
        return m == 0xA1B2C3D4 || m == 0xD4C3B2A1 || m == 0xA1B23C4D || m == 0x4D3CB2A1 || m == 0x0A0D0D0A;
    }

    private static boolean esTextoUtf8(byte[] b) {
        for (byte x : b) if (x == 0) return false;
        try {
            StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(b));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }
}
