package com.incidesec.backend.organizaciones;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;

/** Imagenes REALES generadas con ImageIO del JDK (no cabeceras sinteticas) para las pruebas de subida. */
final class ImagenesPrueba {

    private ImagenesPrueba() {
    }

    static BufferedImage lienzo(int ancho, int alto, int tipo) {
        BufferedImage bi = new BufferedImage(ancho, alto, tipo);
        var g = bi.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, ancho, alto);
        g.dispose();
        return bi;
    }

    static byte[] png(int ancho, int alto) {
        return codificar(lienzo(ancho, alto, BufferedImage.TYPE_INT_ARGB), "png");
    }

    static byte[] jpeg(int ancho, int alto) {
        return codificar(lienzo(ancho, alto, BufferedImage.TYPE_INT_RGB), "jpeg");
    }

    private static byte[] codificar(BufferedImage bi, String formato) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(bi, formato, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** JPEG con un segmento APP1/EXIF que contiene el texto indicado (simula metadatos privados, p. ej. GPS). */
    static byte[] jpegConExif(int ancho, int alto, String secreto) {
        byte[] j = jpeg(ancho, alto);
        byte[] carga = ("Exif\0\0" + secreto).getBytes(StandardCharsets.ISO_8859_1);
        int len = carga.length + 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(j, 0, 2); // SOI
        out.write(0xFF);
        out.write(0xE1);
        out.write(len >> 8);
        out.write(len & 0xFF);
        out.writeBytes(carga);
        out.write(j, 2, j.length - 2);
        return out.toByteArray();
    }

    /** PNG valido con texto arbitrario anexado tras IEND (archivo "polyglot"). */
    static byte[] pngConDatosAnexos(int ancho, int alto, String anexo) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(png(ancho, alto));
        out.writeBytes(anexo.getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private static void trozo(ByteArrayOutputStream out, String id, byte[] datos) {
        out.writeBytes(id.getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] { (byte) datos.length, (byte) (datos.length >> 8), (byte) (datos.length >> 16), (byte) (datos.length >> 24) });
        out.writeBytes(datos);
        if ((datos.length & 1) == 1) out.write(0);
    }

    /** WebP sin perdida sintetico (la sanitizacion de WebP trabaja sobre el contenedor RIFF, no decodifica) con EXIF y XMP. */
    static byte[] webpConMetadatos(int ancho, int alto, String secreto) {
        byte[] vp8l = new byte[10];
        vp8l[0] = 0x2F;
        int w = ancho - 1, h = alto - 1;
        vp8l[1] = (byte) w;
        vp8l[2] = (byte) (((w >> 8) & 0x3F) | ((h & 0x03) << 6));
        vp8l[3] = (byte) (h >> 2);
        vp8l[4] = (byte) ((h >> 10) & 0x0F);
        byte[] vp8x = new byte[10];
        vp8x[0] = 0x08 | 0x04; // banderas EXIF + XMP
        int cw = ancho - 1, ch = alto - 1;
        vp8x[4] = (byte) cw; vp8x[5] = (byte) (cw >> 8); vp8x[6] = (byte) (cw >> 16);
        vp8x[7] = (byte) ch; vp8x[8] = (byte) (ch >> 8); vp8x[9] = (byte) (ch >> 16);
        ByteArrayOutputStream cuerpo = new ByteArrayOutputStream();
        trozo(cuerpo, "VP8X", vp8x);
        trozo(cuerpo, "VP8L", vp8l);
        trozo(cuerpo, "EXIF", secreto.getBytes(StandardCharsets.ISO_8859_1));
        trozo(cuerpo, "XMP ", ("<x>" + secreto + "</x>").getBytes(StandardCharsets.ISO_8859_1));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("RIFF".getBytes(StandardCharsets.US_ASCII));
        int tam = 4 + cuerpo.size();
        out.writeBytes(new byte[] { (byte) tam, (byte) (tam >> 8), (byte) (tam >> 16), (byte) (tam >> 24) });
        out.writeBytes("WEBP".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(cuerpo.toByteArray());
        out.writeBytes("DATOS-ANEXOS-SECRETOS".getBytes(StandardCharsets.US_ASCII)); // tras el RIFF declarado
        return out.toByteArray();
    }
}
