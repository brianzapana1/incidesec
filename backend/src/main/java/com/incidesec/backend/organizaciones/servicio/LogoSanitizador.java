package com.incidesec.backend.organizaciones.servicio;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

import org.springframework.http.HttpStatus;

import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Elimina metadatos y datos ajenos a la imagen antes de guardar un logotipo (privacidad: EXIF/GPS, comentarios, miniaturas,
 * datos anexos tras el final del archivo, "polyglots"). PNG y JPEG se decodifican y se vuelven a codificar con ImageIO del JDK
 * (sin dependencias nuevas; la decodificacion es segura porque las dimensiones ya se limitaron a 2048 x 2048 por cabecera).
 * WebP no tiene codec en el JDK: se reconstruye el contenedor RIFF conservando solo los trozos de imagen
 * (VP8, VP8L, VP8X sin banderas de metadatos, ALPH) y se rechazan los animados.
 * El SHA-256 que se guarda es el del archivo RESULTANTE, que es el que realmente se almacena y se sirve.
 */
public final class LogoSanitizador {

    static {
        ImageIO.setUseCache(false); // sin archivos temporales del sistema
    }

    private LogoSanitizador() {
    }

    public static byte[] sanear(byte[] original, LogoValidador.Imagen imagen) {
        byte[] salida = switch (imagen.mime()) {
            case "image/png" -> recodificar(original, imagen, "png");
            case "image/jpeg" -> recodificar(original, imagen, "jpeg");
            case "image/webp" -> limpiarWebp(original);
            default -> throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "TIPO_NO_PERMITIDO", "Formato no permitido. Use PNG, JPG o WebP.");
        };
        if (salida.length > LogoValidador.MAX_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "ARCHIVO_DEMASIADO_GRANDE",
                    "El logotipo supera el tamano maximo permitido (" + (LogoValidador.MAX_BYTES / 1024) + " KB).");
        }
        return salida;
    }

    private static ApiException invalido() {
        return new ApiException(HttpStatus.BAD_REQUEST, "ARCHIVO_INVALIDO", "El archivo no es una imagen valida.");
    }

    private static byte[] recodificar(byte[] original, LogoValidador.Imagen imagen, String formato) {
        try {
            BufferedImage bi;
            // Las dimensiones que declara el propio decodificador se comprueban ANTES de reservar memoria para los pixeles.
            try (var iis = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
                Iterator<javax.imageio.ImageReader> lectores = ImageIO.getImageReaders(iis);
                if (iis == null || !lectores.hasNext()) throw invalido();
                javax.imageio.ImageReader lector = lectores.next();
                try {
                    lector.setInput(iis, true, true);
                    int w = lector.getWidth(0), h = lector.getHeight(0);
                    if (w > LogoValidador.MAX_LADO || h > LogoValidador.MAX_LADO || w != imagen.ancho() || h != imagen.alto()) throw invalido();
                    bi = lector.read(0);
                } finally {
                    lector.dispose();
                }
            }
            if (bi == null) throw invalido();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (formato.equals("png")) {
                if (!ImageIO.write(bi, "png", out)) throw invalido();
            } else {
                BufferedImage rgb = bi;
                if (bi.getType() != BufferedImage.TYPE_INT_RGB && bi.getType() != BufferedImage.TYPE_3BYTE_BGR) {
                    rgb = new BufferedImage(bi.getWidth(), bi.getHeight(), BufferedImage.TYPE_INT_RGB);
                    var g = rgb.createGraphics();
                    g.drawImage(bi, 0, 0, java.awt.Color.WHITE, null);
                    g.dispose();
                }
                Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
                if (!writers.hasNext()) throw invalido();
                ImageWriter w = writers.next();
                try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
                    w.setOutput(ios);
                    ImageWriteParam p = w.getDefaultWriteParam();
                    p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    p.setCompressionQuality(0.92f);
                    w.write(null, new IIOImage(rgb, null, null), p); // sin metadatos
                } finally {
                    w.dispose();
                }
            }
            return out.toByteArray();
        } catch (IOException | RuntimeException e) {
            if (e instanceof ApiException a) throw a;
            throw invalido(); // CMYK, truncado, corrupto o con datos incoherentes
        }
    }

    private static int u32le(byte[] b, int i) {
        return (b[i] & 0xFF) | ((b[i + 1] & 0xFF) << 8) | ((b[i + 2] & 0xFF) << 16) | ((b[i + 3] & 0xFF) << 24);
    }

    private static String cuatro(byte[] b, int i) {
        return new String(b, i, 4, StandardCharsets.US_ASCII);
    }

    static byte[] limpiarWebp(byte[] b) {
        if (b.length < 20) throw invalido();
        long declarado = (u32le(b, 4) & 0xFFFFFFFFL) + 8;
        int fin = (int) Math.min(declarado, b.length); // lo que haya despues del RIFF declarado se descarta
        ByteArrayOutputStream cuerpo = new ByteArrayOutputStream();
        boolean imagen = false;
        int[] lienzo = null; // ancho y alto declarados por VP8X
        int pos = 12;
        while (pos + 8 <= fin) {
            String id = cuatro(b, pos);
            long len = u32le(b, pos + 4) & 0xFFFFFFFFL;
            long total = 8 + len + (len & 1);
            if (pos + 8 + len > fin) throw invalido();
            switch (id) {
                case "ANIM", "ANMF" -> throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "TIPO_NO_PERMITIDO",
                        "No se admiten WebP animados.");
                case "VP8 ", "VP8L" -> {
                    if (imagen) throw invalido();
                    imagen = true;
                    int[] d = dimensionesTrozo(b, pos + 8, (int) len, id);
                    if (d[0] < 1 || d[1] < 1 || d[0] > LogoValidador.MAX_LADO || d[1] > LogoValidador.MAX_LADO) {
                        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "DIMENSIONES_NO_PERMITIDAS",
                                "El logotipo no puede superar " + LogoValidador.MAX_LADO + " x " + LogoValidador.MAX_LADO + " pixeles.");
                    }
                    if (lienzo != null && (lienzo[0] != d[0] || lienzo[1] != d[1])) throw invalido(); // el lienzo VP8X debe coincidir con la imagen
                    escribir(cuerpo, b, pos, len);
                }
                case "VP8X" -> {
                    if (len < 10) throw invalido();
                    if ((b[pos + 8] & 0x02) != 0) throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "TIPO_NO_PERMITIDO",
                            "No se admiten WebP animados.");
                    lienzo = new int[] { 1 + ((b[pos + 12] & 0xFF) | ((b[pos + 13] & 0xFF) << 8) | ((b[pos + 14] & 0xFF) << 16)),
                            1 + ((b[pos + 15] & 0xFF) | ((b[pos + 16] & 0xFF) << 8) | ((b[pos + 17] & 0xFF) << 16)) };
                    byte[] copia = new byte[(int) len];
                    System.arraycopy(b, pos + 8, copia, 0, (int) len);
                    copia[0] = (byte) (copia[0] & ~(0x20 | 0x08 | 0x04)); // sin ICC, EXIF ni XMP
                    escribir(cuerpo, id, copia);
                }
                case "ALPH" -> escribir(cuerpo, b, pos, len);
                default -> { /* EXIF, XMP , ICCP y trozos desconocidos: se descartan */ }
            }
            pos += (int) total;
        }
        if (!imagen) throw invalido();
        byte[] c = cuerpo.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream(c.length + 12);
        out.writeBytes("RIFF".getBytes(StandardCharsets.US_ASCII));
        int tam = 4 + c.length;
        out.writeBytes(new byte[] { (byte) tam, (byte) (tam >> 8), (byte) (tam >> 16), (byte) (tam >> 24) });
        out.writeBytes("WEBP".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(c);
        return out.toByteArray();
    }

    /** Ancho y alto del trozo de imagen VP8 (con perdida) o VP8L (sin perdida); [0,0] si la cabecera no es valida. */
    private static int[] dimensionesTrozo(byte[] b, int datos, int len, String id) {
        if (id.equals("VP8L")) {
            if (len < 5 || (b[datos] & 0xFF) != 0x2F) throw invalido();
            int w = 1 + ((b[datos + 1] & 0xFF) | ((b[datos + 2] & 0x3F) << 8));
            int h = 1 + (((b[datos + 2] & 0xFF) >> 6) | ((b[datos + 3] & 0xFF) << 2) | ((b[datos + 4] & 0x0F) << 10));
            return new int[] { w, h };
        }
        if (len < 10 || (b[datos + 3] & 0xFF) != 0x9D || (b[datos + 4] & 0xFF) != 0x01 || (b[datos + 5] & 0xFF) != 0x2A) throw invalido();
        return new int[] { ((b[datos + 6] & 0xFF) | ((b[datos + 7] & 0xFF) << 8)) & 0x3FFF, ((b[datos + 8] & 0xFF) | ((b[datos + 9] & 0xFF) << 8)) & 0x3FFF };
    }

    private static void escribir(ByteArrayOutputStream out, byte[] b, int pos, long len) {
        out.write(b, pos, 8 + (int) len);
        if ((len & 1) == 1) out.write(0);
    }

    private static void escribir(ByteArrayOutputStream out, String id, byte[] datos) {
        out.writeBytes(id.getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] { (byte) datos.length, (byte) (datos.length >> 8), (byte) (datos.length >> 16), (byte) (datos.length >> 24) });
        out.writeBytes(datos);
        if ((datos.length & 1) == 1) out.write(0);
    }
}
