package com.incidesec.backend.organizaciones.servicio;

import org.springframework.http.HttpStatus;

import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Valida un logotipo por su CONTENIDO (firma binaria y cabecera), nunca por nombre ni Content-Type del cliente.
 * Solo PNG, JPEG y WebP; SVG, HTML y cualquier otro formato se rechazan. Lee dimensiones de la cabecera sin decodificar
 * la imagen completa (evita bombas de descompresion). No re-codifica: el archivo se guarda tal cual, por eso solo se
 * entrega con Content-Type fijo y nosniff.
 */
public final class LogoValidador {

    public static final int MAX_BYTES = 512 * 1024;
    public static final int MAX_LADO = 2048;

    public record Imagen(String mime, String extension, int ancho, int alto) {
    }

    private LogoValidador() {
    }

    public static Imagen analizar(byte[] b) {
        if (b == null || b.length == 0) throw invalido("El archivo esta vacio.");
        if (b.length > MAX_BYTES) throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "ARCHIVO_DEMASIADO_GRANDE",
                "El logotipo supera el tamano maximo permitido (" + (MAX_BYTES / 1024) + " KB).");
        Imagen i;
        if (esPng(b)) i = png(b);
        else if (esJpeg(b)) i = jpeg(b);
        else if (esWebp(b)) i = webp(b);
        else throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "TIPO_NO_PERMITIDO",
                "Formato no permitido. Use PNG, JPG o WebP.");
        if (i.ancho() < 1 || i.alto() < 1) throw invalido("Imagen invalida.");
        if (i.ancho() > MAX_LADO || i.alto() > MAX_LADO) throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "DIMENSIONES_NO_PERMITIDAS",
                "El logotipo no puede superar " + MAX_LADO + " x " + MAX_LADO + " pixeles.");
        return i;
    }

    private static ApiException invalido(String m) {
        return new ApiException(HttpStatus.BAD_REQUEST, "ARCHIVO_INVALIDO", m);
    }

    private static int u8(byte[] b, int i) { return b[i] & 0xFF; }
    private static int u16be(byte[] b, int i) { return (u8(b, i) << 8) | u8(b, i + 1); }
    private static int u16le(byte[] b, int i) { return u8(b, i) | (u8(b, i + 1) << 8); }
    private static int u24le(byte[] b, int i) { return u8(b, i) | (u8(b, i + 1) << 8) | (u8(b, i + 2) << 16); }

    private static boolean ascii(byte[] b, int desde, String s) {
        if (b.length < desde + s.length()) return false;
        for (int k = 0; k < s.length(); k++) if (b[desde + k] != (byte) s.charAt(k)) return false;
        return true;
    }

    private static boolean esPng(byte[] b) {
        return b.length >= 8 && u8(b, 0) == 0x89 && ascii(b, 1, "PNG") && u8(b, 4) == 0x0D && u8(b, 5) == 0x0A && u8(b, 6) == 0x1A && u8(b, 7) == 0x0A;
    }

    private static boolean esJpeg(byte[] b) {
        return b.length >= 4 && u8(b, 0) == 0xFF && u8(b, 1) == 0xD8 && u8(b, 2) == 0xFF;
    }

    private static boolean esWebp(byte[] b) {
        return ascii(b, 0, "RIFF") && ascii(b, 8, "WEBP");
    }

    private static Imagen png(byte[] b) {
        if (b.length < 24 || !ascii(b, 12, "IHDR")) throw invalido("PNG invalido.");
        long w = ((long) u16be(b, 16) << 16) | u16be(b, 18), h = ((long) u16be(b, 20) << 16) | u16be(b, 22);
        return new Imagen("image/png", "png", clamp(w), clamp(h));
    }

    private static Imagen jpeg(byte[] b) {
        int i = 2;
        while (i + 3 < b.length) {
            if (u8(b, i) != 0xFF) throw invalido("JPEG invalido.");
            int m = u8(b, i + 1);
            if (m == 0xFF) { i++; continue; } // relleno
            if (m == 0xD9 || m == 0xDA) break;
            if ((m >= 0xD0 && m <= 0xD7) || m == 0x01) { i += 2; continue; }
            int len = u16be(b, i + 2);
            if (len < 2) throw invalido("JPEG invalido.");
            boolean sof = m >= 0xC0 && m <= 0xCF && m != 0xC4 && m != 0xC8 && m != 0xCC;
            if (sof) {
                if (i + 9 > b.length) throw invalido("JPEG invalido.");
                return new Imagen("image/jpeg", "jpg", u16be(b, i + 7), u16be(b, i + 5));
            }
            i += 2 + len;
        }
        throw invalido("JPEG invalido.");
    }

    private static Imagen webp(byte[] b) {
        if (b.length < 30) throw invalido("WebP invalido.");
        if (ascii(b, 12, "VP8 ")) {
            if (u8(b, 23) != 0x9D || u8(b, 24) != 0x01 || u8(b, 25) != 0x2A) throw invalido("WebP invalido.");
            return new Imagen("image/webp", "webp", u16le(b, 26) & 0x3FFF, u16le(b, 28) & 0x3FFF);
        }
        if (ascii(b, 12, "VP8L")) {
            if (u8(b, 20) != 0x2F) throw invalido("WebP invalido.");
            int w = 1 + (u8(b, 21) | ((u8(b, 22) & 0x3F) << 8));
            int h = 1 + ((u8(b, 22) >> 6) | (u8(b, 23) << 2) | ((u8(b, 24) & 0x0F) << 10));
            return new Imagen("image/webp", "webp", w, h);
        }
        if (ascii(b, 12, "VP8X")) return new Imagen("image/webp", "webp", 1 + u24le(b, 24), 1 + u24le(b, 27));
        throw invalido("WebP invalido.");
    }

    private static int clamp(long v) {
        return v > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) v;
    }
}
